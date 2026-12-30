package com.dastan.dentalclinics

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val GOOGLE_DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
private const val DRIVE_ROOT_FOLDER_NAME = "DentalClinics"
private const val DRIVE_BACKUP_SUBFOLDER = "Backup"
private const val DRIVE_BACKUP_FILE_NAME = "clinic_backup.json"
private const val DRIVE_FOLDER_MIME = "application/vnd.google-apps.folder"
private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
private const val MULTIPART_THRESHOLD_BYTES = 4L * 1024L * 1024L

internal enum class DriveBackupSchedule(val storageKey: String, val labelKey: String, val intervalMillis: Long) {
    MANUAL("MANUAL", "Manual", Long.MAX_VALUE),
    DAILY("DAILY", "Daily", 24L * 60L * 60L * 1000L),
    WEEKLY("WEEKLY", "Weekly", 7L * 24L * 60L * 60L * 1000L);

    companion object {
        fun fromStorage(raw: String?): DriveBackupSchedule =
            entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

internal data class ClinicDriveBackupSettings(
    val clinicId: String?,
    val clinicName: String,
    val connectedEmail: String = "",
    val schedule: DriveBackupSchedule = DriveBackupSchedule.MANUAL,
    val wifiOnly: Boolean = true,
    val lastBackupAtMillis: Long? = null,
    val lastBackupAtLabel: String? = null,
    val lastBackupSummary: String = "",
    val backedUpMediaCount: Int = 0
) {
    val isConnected: Boolean get() = connectedEmail.isNotBlank()
    val folderDisplayPath: String get() = "$DRIVE_ROOT_FOLDER_NAME/${driveFolderNameForClinic(clinicName, clinicId)}"
}

internal data class DriveBackupRunResult(
    val email: String,
    val jsonUploaded: Boolean,
    val mediaUploaded: Int,
    val mediaSkipped: Int,
    val mediaFailed: Int,
    val totalBackedUpCount: Int,
    val folderPath: String,
    val timestampMillis: Long,
    val timestampLabel: String
)

internal data class DriveRestoreRunResult(
    val recordsRestored: ClinicRestoreSummary?,
    val mediaDownloaded: Int,
    val mediaSkipped: Int,
    val mediaFailed: Int
)

internal sealed class DriveAuthOutcome {
    data class Authorized(val accessToken: String, val result: AuthorizationResult) : DriveAuthOutcome()
    data class NeedsResolution(val result: AuthorizationResult) : DriveAuthOutcome()
    data class Failed(val message: String, val code: Int? = null) : DriveAuthOutcome()
}

/**
 * Pure helper generating a unique, Drive-safe folder name per clinic so
 * different clinics (e.g., "Dr Dastan Ali" and "Q Clinic") never mix files.
 */
internal fun driveFolderNameForClinic(clinicName: String, clinicId: String?): String {
    val cleanName = clinicName
        .trim()
        .replace(Regex("[/\\\\:*?\"<>|]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(48)
        .ifBlank { "Clinic" }
    val key = sanitizeClinicStorageKey(clinicId)
    val shortId = if (key == "default") "local" else key.replace("_", "").take(8).ifBlank { "clinic" }
    return "$cleanName [$shortId]"
}

internal fun escapeDriveQueryLiteral(value: String): String =
    value.replace("\\", "\\\\").replace("'", "\\'")

internal fun isDriveBackupDue(
    schedule: DriveBackupSchedule,
    lastBackupAtMillis: Long?,
    nowMillis: Long = System.currentTimeMillis()
): Boolean {
    if (schedule == DriveBackupSchedule.MANUAL) return false
    if (lastBackupAtMillis == null || lastBackupAtMillis <= 0L) return true
    return (nowMillis - lastBackupAtMillis) >= schedule.intervalMillis
}

internal fun isWifiConnected(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    return runCatching {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }.getOrDefault(false)
}

internal fun isInternetConnected(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    return runCatching {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)
}

private fun shortHash(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
    return bytes.take(8).joinToString("") { "%02x".format(it) }
}

private fun trimUtf8(value: String, maxBytes: Int): String {
    if (value.isEmpty() || maxBytes <= 0) return ""
    var end = value.length
    while (end > 0) {
        val candidate = value.substring(0, end)
        if (candidate.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) return candidate
        end--
    }
    return ""
}

/**
 * Per-clinic Google Drive backup configuration and incremental upload manifest.
 * Every clinic stores its own Gmail address, schedule, Wi-Fi preference, cached
 * Drive folder ID, and list of already-uploaded X-rays/photos.
 */
internal object ClinicDriveBackupStore {
    private const val PREFS_NAME = "clinic_google_drive_backup"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun key(clinicId: String?, field: String): String =
        "clinic_${sanitizeClinicStorageKey(clinicId)}_$field"

    private fun manifestKey(clinicId: String?, email: String): String =
        "manifest_${sanitizeClinicStorageKey(clinicId)}_${shortHash(email.trim().lowercase(Locale.US))}"

    fun load(context: Context, clinicId: String?, clinicName: String): ClinicDriveBackupSettings {
        val p = prefs(context)
        val email = p.getString(key(clinicId, "email"), "").orEmpty()
        val lastMs = p.getLong(key(clinicId, "last_ms"), 0L).takeIf { it > 0L }
        val manifest = if (email.isNotBlank()) readManifest(context, clinicId, email) else JSONObject()
        return ClinicDriveBackupSettings(
            clinicId = clinicId,
            clinicName = clinicName,
            connectedEmail = email,
            schedule = DriveBackupSchedule.fromStorage(p.getString(key(clinicId, "schedule"), "MANUAL")),
            wifiOnly = p.getBoolean(key(clinicId, "wifi_only"), true),
            lastBackupAtMillis = lastMs,
            lastBackupAtLabel = p.getString(key(clinicId, "last_label"), null),
            lastBackupSummary = p.getString(key(clinicId, "last_summary"), "").orEmpty(),
            backedUpMediaCount = manifest.length()
        )
    }

    fun saveConnectedEmail(context: Context, clinicId: String?, email: String) {
        val clean = email.trim()
        val p = prefs(context)
        val previous = p.getString(key(clinicId, "email"), "").orEmpty()
        val editor = p.edit().putString(key(clinicId, "email"), clean)
        if (!previous.equals(clean, ignoreCase = true)) {
            editor.remove(key(clinicId, "folder_id"))
        }
        editor.apply()
    }

    fun saveSchedule(context: Context, clinicId: String?, schedule: DriveBackupSchedule) {
        prefs(context).edit().putString(key(clinicId, "schedule"), schedule.storageKey).apply()
    }

    fun saveWifiOnly(context: Context, clinicId: String?, wifiOnly: Boolean) {
        prefs(context).edit().putBoolean(key(clinicId, "wifi_only"), wifiOnly).apply()
    }

    fun saveLastBackupResult(
        context: Context,
        clinicId: String?,
        timestampMillis: Long,
        timestampLabel: String,
        summary: String
    ) {
        prefs(context).edit()
            .putLong(key(clinicId, "last_ms"), timestampMillis)
            .putString(key(clinicId, "last_label"), timestampLabel)
            .putString(key(clinicId, "last_summary"), summary)
            .apply()
        ClinicBackupManager.saveLastBackupStamp(context, clinicId, timestampLabel)
    }

    fun getCachedFolderId(context: Context, clinicId: String?, email: String): String? {
        val p = prefs(context)
        val savedEmail = p.getString(key(clinicId, "folder_email"), "").orEmpty()
        if (!savedEmail.equals(email.trim(), ignoreCase = true)) return null
        return p.getString(key(clinicId, "folder_id"), null)?.takeIf { it.isNotBlank() }
    }

    fun saveCachedFolderId(context: Context, clinicId: String?, email: String, folderId: String) {
        prefs(context).edit()
            .putString(key(clinicId, "folder_email"), email.trim())
            .putString(key(clinicId, "folder_id"), folderId)
            .apply()
    }

    fun readManifest(context: Context, clinicId: String?, email: String): JSONObject {
        val raw = prefs(context).getString(manifestKey(clinicId, email), null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    fun writeManifest(context: Context, clinicId: String?, email: String, manifest: JSONObject) {
        prefs(context).edit().putString(manifestKey(clinicId, email), manifest.toString()).apply()
    }

    fun disconnect(context: Context, clinicId: String?) {
        val p = prefs(context)
        p.edit()
            .remove(key(clinicId, "email"))
            .remove(key(clinicId, "folder_id"))
            .remove(key(clinicId, "folder_email"))
            .remove(key(clinicId, "last_summary"))
            .apply()
    }
}

internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Computes the SHA-1 fingerprint of the currently installed APK signing certificate
 * (debug, release, or Play-signed) so the app owner can register the exact SHA-1
 * in Google Cloud Console without guessing or running command-line tools.
 */
internal fun getAppSigningSha1(context: Context): String? = runCatching {
    val pm = context.packageManager
    val sigBytes = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        val info = pm.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        )
        val signingInfo = info.signingInfo ?: return null
        val certs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }
        certs?.firstOrNull()?.toByteArray()
    } else {
        @Suppress("DEPRECATION")
        val info = pm.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SIGNATURES
        )
        @Suppress("DEPRECATION")
        info.signatures?.firstOrNull()?.toByteArray()
    } ?: return null

    MessageDigest.getInstance("SHA-1")
        .digest(sigBytes)
        .joinToString(":") { "%02X".format(it) }
}.getOrNull()

internal data class DriveAuthFailureInfo(
    val message: String,
    val code: Int? = null,
    val showSetupHelp: Boolean = false
)

internal fun shouldShowDriveSetupHelp(message: String?): Boolean {
    if (message.isNullOrBlank()) return false
    val lower = message.lowercase(Locale.US)
    return lower.contains("sha-1") ||
        lower.contains("cloud console") ||
        lower.contains("code 10") ||
        lower.contains("code 12500") ||
        lower.contains("code 0") ||
        lower.contains("cancelled") ||
        lower.contains("closed without granting") ||
        lower.contains("not yet registered")
}

internal fun formatDriveAuthError(error: Throwable, statusCode: Int?): DriveAuthFailureInfo = when (statusCode) {
    10 -> DriveAuthFailureInfo(
        message = "Google Drive OAuth is not registered for this app signature (code 10). Add the package name and SHA-1 below to an Android OAuth Client in Google Cloud Console with Drive API enabled.",
        code = 10,
        showSetupHelp = true
    )
    7 -> DriveAuthFailureInfo(
        message = "Network error while contacting Google Drive (code 7). Check your internet connection and try again.",
        code = 7
    )
    8 -> DriveAuthFailureInfo(
        message = "Google Play Services hit a temporary internal error (code 8). Try again in a moment.",
        code = 8
    )
    16 -> DriveAuthFailureInfo(
        message = "Google Drive authorization was cancelled (code 16). If the permission screen closed immediately, check the app SHA-1 and OAuth test users in Google Cloud Console.",
        code = 16,
        showSetupHelp = true
    )
    12500 -> DriveAuthFailureInfo(
        message = "Google Drive sign-in failed (code 12500). Check that Google Drive API is enabled, the OAuth consent screen is configured, and this app's SHA-1 is registered in Google Cloud Console.",
        code = 12500,
        showSetupHelp = true
    )
    12501 -> DriveAuthFailureInfo(
        message = "Google Drive authorization was cancelled (code 12501). If you did not cancel, verify this app's SHA-1 and OAuth consent screen test users in Google Cloud Console.",
        code = 12501,
        showSetupHelp = true
    )
    else -> {
        val codeSuffix = if (statusCode != null) " (code $statusCode)" else ""
        val detail = error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "Unable to connect Google Drive right now"
        DriveAuthFailureInfo(
            message = "$detail$codeSuffix",
            code = statusCode,
            showSetupHelp = statusCode != null
        )
    }
}

/**
 * In-app Google Play Services AuthorizationClient wrapper.
 * Lets each clinic manager authorize ANY Gmail account on their phone
 * (separate from their DentalClinics registration email) using least-privilege
 * drive.file access. Zero client secrets are embedded in the APK.
 */
internal object GoogleDriveAuthHelper {
    private val scopes = listOf(Scope(GOOGLE_DRIVE_FILE_SCOPE))

    fun createAccountPickerIntent(currentEmail: String? = null): Intent {
        val selected = currentEmail?.takeIf { it.contains("@") }?.let { Account(it, "com.google") }
        return AccountManager.newChooseAccountIntent(
            selected,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null
        )
    }

    suspend fun authorize(context: Context, email: String): DriveAuthOutcome =
        suspendCancellableCoroutine { cont ->
            val clientContext = context.findActivity() ?: context
            val requestBuilder = AuthorizationRequest.builder()
                .setRequestedScopes(scopes)
            if (email.isNotBlank()) {
                requestBuilder.setAccount(Account(email.trim(), "com.google"))
            }
            Identity.getAuthorizationClient(clientContext)
                .authorize(requestBuilder.build())
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    val token = result.accessToken
                    when {
                        result.hasResolution() -> cont.resume(DriveAuthOutcome.NeedsResolution(result))
                        !token.isNullOrBlank() -> cont.resume(DriveAuthOutcome.Authorized(token, result))
                        else -> cont.resume(DriveAuthOutcome.Failed("Google Drive did not return an access token."))
                    }
                }
                .addOnFailureListener { error ->
                    if (!cont.isActive) return@addOnFailureListener
                    val apiCode = (error as? ApiException)?.statusCode
                    val info = formatAuthError(error, apiCode)
                    cont.resume(DriveAuthOutcome.Failed(info.message, info.code))
                }
        }

    /**
     * Always parses [data] with AuthorizationClient even when [resultCode] is RESULT_CANCELED,
     * because Google Play Services frequently embeds the real ApiException status code
     * (such as 10 DEVELOPER_ERROR or 12500 SIGN_IN_FAILED) inside the cancelled intent.
     */
    fun extractTokenFromIntent(
        context: Context,
        data: Intent?,
        resultCode: Int
    ): Result<String> {
        val clientContext = context.findActivity() ?: context
        if (data != null) {
            try {
                val result = Identity.getAuthorizationClient(clientContext)
                    .getAuthorizationResultFromIntent(data)
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    return Result.success(token)
                }
                if (resultCode != Activity.RESULT_OK) {
                    return Result.failure(
                        IllegalStateException(
                            "Google Drive authorization was cancelled before granting access."
                        )
                    )
                }
                return Result.failure(
                    IllegalStateException("Google Drive authorization did not return an access token.")
                )
            } catch (e: ApiException) {
                val info = formatAuthError(e, e.statusCode)
                return Result.failure(IllegalStateException(info.message, e))
            } catch (t: Throwable) {
                return Result.failure(t)
            }
        }
        return Result.failure(
            IllegalStateException(
                "Google Drive closed without granting access. If you did not cancel, verify this app's SHA-1 and package name in Google Cloud Console (code $resultCode)."
            )
        )
    }

    fun clearTokenBestEffort(context: Context, token: String) {
        if (token.isBlank()) return
        val clientContext = context.findActivity() ?: context
        runCatching {
            val req = ClearTokenRequest.builder().setToken(token).build()
            Identity.getAuthorizationClient(clientContext).clearToken(req)
        }
    }

    fun revokeBestEffort(context: Context, email: String) {
        if (email.isBlank()) return
        val clientContext = context.findActivity() ?: context
        runCatching {
            val req = RevokeAccessRequest.builder()
                .setAccount(Account(email.trim(), "com.google"))
                .setScopes(scopes)
                .build()
            Identity.getAuthorizationClient(clientContext).revokeAccess(req)
        }
    }

    fun shouldShowSetupHelp(message: String?): Boolean = shouldShowDriveSetupHelp(message)

    internal fun formatAuthError(error: Throwable, statusCode: Int?): DriveAuthFailureInfo =
        formatDriveAuthError(error, statusCode)
}

private class DriveUnauthorizedException(message: String) : IllegalStateException(message)

private data class DriveRemoteFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val appProperties: Map<String, String>
)

private data class LocalMediaMeta(
    val sizeBytes: Long,
    val displayName: String,
    val lastModified: Long
)

/**
 * Direct Google Drive REST API v3 client for WhatsApp-style per-clinic backups.
 * Organizes each clinic under:
 *   DentalClinics/<ClinicName> [<shortClinicId>]/
 *       Backup/clinic_backup.json
 *       <PatientCode>/<image_or_xray_or_doc>
 */
internal object GoogleDriveBackupClient {

    private fun readResponse(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.use { input ->
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
        }.orEmpty()
        if (code == 401) {
            throw DriveUnauthorizedException("Google Drive session expired. Please reconnect your Gmail account.")
        }
        if (code !in 200..299) {
            val detail = runCatching {
                JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            throw IllegalStateException(
                "Google Drive error (HTTP $code): ${detail.ifBlank { body.take(180) }}"
            )
        }
        return body
    }

    private fun openDriveConnection(
        url: String,
        method: String,
        accessToken: String,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 45_000
    ): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = connectTimeoutMs
        readTimeout = readTimeoutMs
        setRequestProperty("Authorization", "Bearer $accessToken")
        setRequestProperty("Accept", "application/json")
    }

    fun fetchAccountEmail(accessToken: String): String {
        val conn = openDriveConnection(
            "$DRIVE_API_BASE/about?fields=user(emailAddress,displayName)",
            "GET",
            accessToken
        )
        try {
            val json = JSONObject(readResponse(conn))
            return json.optJSONObject("user")?.optString("emailAddress").orEmpty().trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun findFolderId(accessToken: String, name: String, parentId: String?): String? {
        val escapedName = escapeDriveQueryLiteral(name)
        val parentClause = if (parentId.isNullOrBlank()) "'root' in parents" else "'${escapeDriveQueryLiteral(parentId)}' in parents"
        val q = "name = '$escapedName' and mimeType = '$DRIVE_FOLDER_MIME' and $parentClause and trashed = false"
        val encodedQ = URLEncoder.encode(q, "UTF-8")
        val url = "$DRIVE_API_BASE/files?q=$encodedQ&fields=files(id,name)&pageSize=5&spaces=drive"
        val conn = openDriveConnection(url, "GET", accessToken)
        try {
            val files = JSONObject(readResponse(conn)).optJSONArray("files") ?: return null
            return files.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        } finally {
            conn.disconnect()
        }
    }

    private fun createFolder(accessToken: String, name: String, parentId: String?): String {
        val meta = JSONObject().apply {
            put("name", name)
            put("mimeType", DRIVE_FOLDER_MIME)
            if (!parentId.isNullOrBlank()) {
                put("parents", JSONArray().put(parentId))
            }
        }
        val conn = openDriveConnection("$DRIVE_API_BASE/files?fields=id", "POST", accessToken).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            conn.outputStream.use { it.write(meta.toString().toByteArray(StandardCharsets.UTF_8)) }
            return JSONObject(readResponse(conn)).getString("id")
        } finally {
            conn.disconnect()
        }
    }

    private fun ensureFolder(accessToken: String, name: String, parentId: String?): String =
        findFolderId(accessToken, name, parentId) ?: createFolder(accessToken, name, parentId)

    private fun folderExists(accessToken: String, folderId: String): Boolean {
        val conn = openDriveConnection(
            "$DRIVE_API_BASE/files/${URLEncoder.encode(folderId, "UTF-8")}?fields=id,trashed",
            "GET",
            accessToken
        )
        return try {
            val code = conn.responseCode
            if (code == 401) throw DriveUnauthorizedException("Google Drive session expired.")
            if (code !in 200..299) return false
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            !JSONObject(body).optBoolean("trashed", false)
        } finally {
            conn.disconnect()
        }
    }

    private fun ensureClinicRootFolder(
        context: Context,
        accessToken: String,
        clinicId: String?,
        clinicName: String,
        email: String
    ): String {
        val cached = ClinicDriveBackupStore.getCachedFolderId(context, clinicId, email)
        if (!cached.isNullOrBlank() && folderExists(accessToken, cached)) {
            return cached
        }
        val appRootId = ensureFolder(accessToken, DRIVE_ROOT_FOLDER_NAME, null)
        val clinicFolderName = driveFolderNameForClinic(clinicName, clinicId)
        val clinicFolderId = ensureFolder(accessToken, clinicFolderName, appRootId)
        ClinicDriveBackupStore.saveCachedFolderId(context, clinicId, email, clinicFolderId)
        return clinicFolderId
    }

    private fun findFileByName(accessToken: String, name: String, parentId: String): String? {
        val escapedName = escapeDriveQueryLiteral(name)
        val escapedParent = escapeDriveQueryLiteral(parentId)
        val q = "name = '$escapedName' and '$escapedParent' in parents and trashed = false"
        val url = "$DRIVE_API_BASE/files?q=${URLEncoder.encode(q, "UTF-8")}&fields=files(id,name)&pageSize=5&spaces=drive"
        val conn = openDriveConnection(url, "GET", accessToken)
        try {
            val files = JSONObject(readResponse(conn)).optJSONArray("files") ?: return null
            return files.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        } finally {
            conn.disconnect()
        }
    }

    private fun listChildren(accessToken: String, parentId: String): List<DriveRemoteFile> {
        val results = mutableListOf<DriveRemoteFile>()
        var pageToken: String? = null
        val escapedParent = escapeDriveQueryLiteral(parentId)
        val q = URLEncoder.encode("'$escapedParent' in parents and trashed = false", "UTF-8")
        do {
            val pageParam = if (!pageToken.isNullOrBlank()) "&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}" else ""
            val url = "$DRIVE_API_BASE/files?q=$q&fields=nextPageToken,files(id,name,mimeType,appProperties)&pageSize=100$pageParam"
            val conn = openDriveConnection(url, "GET", accessToken)
            try {
                val json = JSONObject(readResponse(conn))
                val arr = json.optJSONArray("files")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        if (id.isBlank()) continue
                        val propsObj = obj.optJSONObject("appProperties")
                        val props = buildMap<String, String> {
                            propsObj?.keys()?.forEach { k ->
                                put(k, propsObj.optString(k))
                            }
                        }
                        results.add(
                            DriveRemoteFile(
                                id = id,
                                name = obj.optString("name"),
                                mimeType = obj.optString("mimeType"),
                                appProperties = props
                            )
                        )
                    }
                }
                pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
            } finally {
                conn.disconnect()
            }
        } while (pageToken != null)
        return results
    }

    private fun uploadMultipartBytes(
        accessToken: String,
        existingFileId: String?,
        metadata: JSONObject,
        mimeType: String,
        bytes: ByteArray
    ): String {
        val boundary = "dc_boundary_${UUID.randomUUID().toString().replace("-", "")}"
        val isUpdate = !existingFileId.isNullOrBlank()
        val endpoint = if (isUpdate) {
            "$DRIVE_UPLOAD_BASE/files/${URLEncoder.encode(existingFileId, "UTF-8")}?uploadType=multipart&fields=id"
        } else {
            "$DRIVE_UPLOAD_BASE/files?uploadType=multipart&fields=id"
        }
        val conn = openDriveConnection(endpoint, if (isUpdate) "PATCH" else "POST", accessToken, readTimeoutMs = 90_000).apply {
            doOutput = true
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }
        try {
            conn.outputStream.use { out ->
                val header = buildString {
                    append("--$boundary\r\n")
                    append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                    append(metadata.toString())
                    append("\r\n--$boundary\r\n")
                    append("Content-Type: $mimeType\r\n\r\n")
                }
                out.write(header.toByteArray(StandardCharsets.UTF_8))
                out.write(bytes)
                out.write("\r\n--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8))
            }
            return JSONObject(readResponse(conn)).getString("id")
        } finally {
            conn.disconnect()
        }
    }

    private fun uploadResumableStream(
        accessToken: String,
        metadata: JSONObject,
        mimeType: String,
        contentLength: Long,
        openStream: () -> InputStream?
    ): String {
        val initConn = openDriveConnection(
            "$DRIVE_UPLOAD_BASE/files?uploadType=resumable&fields=id",
            "POST",
            accessToken
        ).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("X-Upload-Content-Type", mimeType)
            if (contentLength > 0L) {
                setRequestProperty("X-Upload-Content-Length", contentLength.toString())
            }
        }
        val uploadUrl = try {
            initConn.outputStream.use { it.write(metadata.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = initConn.responseCode
            if (code == 401) throw DriveUnauthorizedException("Google Drive session expired.")
            if (code !in 200..299) {
                val err = initConn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Could not start Google Drive upload (HTTP $code): ${err.take(160)}")
            }
            initConn.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                ?: error("Google Drive did not return an upload session URL.")
        } finally {
            initConn.disconnect()
        }

        val stream = openStream() ?: error("Unable to open local file for upload.")
        val uploadConn = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 15_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Content-Type", mimeType)
            if (contentLength > 0L) {
                setFixedLengthStreamingMode(contentLength)
            } else {
                setChunkedStreamingMode(64 * 1024)
            }
        }
        try {
            stream.use { input ->
                uploadConn.outputStream.use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            return JSONObject(readResponse(uploadConn)).getString("id")
        } finally {
            uploadConn.disconnect()
        }
    }

    private fun downloadTextFile(accessToken: String, fileId: String): String {
        val url = "$DRIVE_API_BASE/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media"
        val conn = openDriveConnection(url, "GET", accessToken, readTimeoutMs = 60_000)
        try {
            return readResponse(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadBinaryToFile(accessToken: String, fileId: String, destFile: File) {
        val url = "$DRIVE_API_BASE/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media"
        val conn = openDriveConnection(url, "GET", accessToken, readTimeoutMs = 90_000)
        try {
            val code = conn.responseCode
            if (code == 401) throw DriveUnauthorizedException("Google Drive session expired.")
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Download failed (HTTP $code): ${err.take(160)}")
            }
            conn.inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun inspectLocalMedia(context: Context, uriString: String): LocalMediaMeta? = runCatching {
        val uri = Uri.parse(uriString)
        var size = -1L
        var name = ""
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE, OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx).orEmpty()
            }
        }
        // Verify stream can actually be opened before counting it as uploadable
        if (size <= 0L) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.available().toLong() } ?: return null
            if (bytes > 0L) size = bytes
        }
        LocalMediaMeta(sizeBytes = size, displayName = name, lastModified = 0L)
    }.getOrNull()

    private fun buildDriveFileName(attachment: PatientAttachment, localName: String): String {
        val base = attachment.displayName
            .ifBlank { localName }
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
            .ifBlank { "media_${attachment.id}" }
        val hasExt = base.substringAfterLast('.', "").let { it.length in 2..5 && it != base }
        if (hasExt) return base
        val ext = when {
            attachment.mimeType.contains("png", true) -> "png"
            attachment.mimeType.contains("webp", true) -> "webp"
            attachment.mimeType.contains("pdf", true) -> "pdf"
            attachment.mimeType.contains("mp4", true) -> "mp4"
            attachment.mimeType.startsWith("image/", true) -> "jpg"
            else -> "bin"
        }
        return "$base.$ext"
    }

    /**
     * WhatsApp-style incremental backup for a single clinic:
     * 1. Uploads latest JSON snapshot into DentalClinics/<Clinic>/Backup/clinic_backup.json
     * 2. Uploads only new/changed patient X-rays, photos, and documents into DentalClinics/<Clinic>/<PatientCode>/
     */
    suspend fun backUpClinicNow(
        context: Context,
        accessToken: String,
        clinicId: String?,
        clinicName: String,
        email: String,
        dao: ClinicDao,
        onProgress: (String) -> Unit
    ): DriveBackupRunResult = withContext(Dispatchers.IO) {
        val folderPath = "$DRIVE_ROOT_FOLDER_NAME/${driveFolderNameForClinic(clinicName, clinicId)}"
        onProgress(lStr("Preparing clinic Drive folder…"))
        val clinicFolderId = ensureClinicRootFolder(context, accessToken, clinicId, clinicName, email)
        val backupFolderId = ensureFolder(accessToken, DRIVE_BACKUP_SUBFOLDER, clinicFolderId)

        // 1. Upload/update clinic JSON backup snapshot
        onProgress(lStr("Backing up clinic records…"))
        val jsonPreview = ClinicBackupManager.exportToJsonString(dao, clinicName)
        val jsonBytes = jsonPreview.rawJson.toByteArray(StandardCharsets.UTF_8)
        val existingJsonId = findFileByName(accessToken, DRIVE_BACKUP_FILE_NAME, backupFolderId)
        val jsonMeta = JSONObject().apply {
            put("name", DRIVE_BACKUP_FILE_NAME)
            if (existingJsonId == null) {
                put("parents", JSONArray().put(backupFolderId))
            }
            put("appProperties", JSONObject().apply {
                put("app", "dentalclinics")
                put("clinic_id", sanitizeClinicStorageKey(clinicId))
                put("kind", "clinic_json")
            })
        }
        uploadMultipartBytes(accessToken, existingJsonId, jsonMeta, "application/json", jsonBytes)

        // 2. Incrementally upload patient X-rays, photos & documents
        val attachments = dao.allAttachmentsList()
        val manifest = ClinicDriveBackupStore.readManifest(context, clinicId, email)
        val patientFolderCache = mutableMapOf<String, String>()
        var uploaded = 0
        var skipped = 0
        var failed = 0

        attachments.forEachIndexed { index, item ->
            val meta = inspectLocalMedia(context, item.uri)
            if (meta == null) {
                failed++
                return@forEachIndexed
            }
            val fingerprint = "${item.uri}|${meta.sizeBytes}"
            val sourceKey = shortHash("${sanitizeClinicStorageKey(clinicId)}|${item.patientCode}|${item.displayName}|${meta.sizeBytes}|${item.addedAt}")
            if (manifest.has(fingerprint)) {
                skipped++
                return@forEachIndexed
            }

            onProgress("${lStr("Uploading media")} ${index + 1} / ${attachments.size}")
            runCatching {
                val safeCode = item.patientCode.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "GENERAL" }
                val patientFolderId = patientFolderCache.getOrPut(safeCode) {
                    ensureFolder(accessToken, safeCode, clinicFolderId)
                }
                val fileName = buildDriveFileName(item, meta.displayName)
                val mimeType = item.mimeType.ifBlank { "application/octet-stream" }
                val appProps = JSONObject().apply {
                    put("app", "dentalclinics")
                    put("clinic_id", trimUtf8(sanitizeClinicStorageKey(clinicId), 60))
                    put("patient_code", trimUtf8(safeCode, 40))
                    put("category", trimUtf8(item.category.ifBlank { "PHOTO" }, 20))
                    put("captured_date", trimUtf8(attachmentDateLabel(item), 20))
                    put("note", trimUtf8(item.note, 90))
                    put("local_name", trimUtf8(item.displayName, 90))
                    put("mime_type", trimUtf8(mimeType, 60))
                    put("source_key", sourceKey)
                }
                val fileMeta = JSONObject().apply {
                    put("name", fileName)
                    put("parents", JSONArray().put(patientFolderId))
                    put("appProperties", appProps)
                }
                val uri = Uri.parse(item.uri)
                val driveId = if (meta.sizeBytes in 1..MULTIPART_THRESHOLD_BYTES) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to read file")
                    uploadMultipartBytes(accessToken, null, fileMeta, mimeType, bytes)
                } else {
                    uploadResumableStream(accessToken, fileMeta, mimeType, meta.sizeBytes) {
                        context.contentResolver.openInputStream(uri)
                    }
                }
                manifest.put(fingerprint, driveId)
                ClinicDriveBackupStore.writeManifest(context, clinicId, email, manifest)
                uploaded++
            }.onFailure {
                if (it is DriveUnauthorizedException) throw it
                failed++
            }
        }

        val nowMs = System.currentTimeMillis()
        val label = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(nowMs))
        val summary = "${lStr("Records saved")} · ↑$uploaded ${lStr("new")} · $skipped ${lStr("already backed up")}" +
            if (failed > 0) " · $failed ${lStr("skipped")}" else ""
        ClinicDriveBackupStore.saveLastBackupResult(context, clinicId, nowMs, label, summary)

        DriveBackupRunResult(
            email = email,
            jsonUploaded = true,
            mediaUploaded = uploaded,
            mediaSkipped = skipped,
            mediaFailed = failed,
            totalBackedUpCount = manifest.length(),
            folderPath = folderPath,
            timestampMillis = nowMs,
            timestampLabel = label
        )
    }

    /**
     * Restores clinic records + missing X-rays/photos/documents from this clinic's
     * own Google Drive folder into its isolated local database & media directory.
     */
    suspend fun restoreClinicFromDrive(
        context: Context,
        accessToken: String,
        clinicId: String?,
        clinicName: String,
        email: String,
        dao: ClinicDao,
        onProgress: (String) -> Unit
    ): DriveRestoreRunResult = withContext(Dispatchers.IO) {
        onProgress(lStr("Finding clinic backup on Google Drive…"))
        val appRootId = findFolderId(accessToken, DRIVE_ROOT_FOLDER_NAME, null)
            ?: error("No DentalClinics backup folder found in this Google Drive account.")
        val clinicFolderName = driveFolderNameForClinic(clinicName, clinicId)
        val clinicFolderId = findFolderId(accessToken, clinicFolderName, appRootId)
            ?: error("No backup folder found for $clinicName in this Google Drive account.")

        val children = listChildren(accessToken, clinicFolderId)
        var recordsSummary: ClinicRestoreSummary? = null

        // 1. Restore JSON clinic records first
        val backupFolder = children.firstOrNull {
            it.mimeType == DRIVE_FOLDER_MIME && it.name.equals(DRIVE_BACKUP_SUBFOLDER, ignoreCase = true)
        }
        if (backupFolder != null) {
            val jsonFile = listChildren(accessToken, backupFolder.id)
                .firstOrNull { it.name == DRIVE_BACKUP_FILE_NAME }
            if (jsonFile != null) {
                onProgress(lStr("Restoring clinic records…"))
                val rawJson = downloadTextFile(accessToken, jsonFile.id)
                val preview = ClinicBackupManager.readPreviewFromJson(rawJson)
                recordsSummary = ClinicBackupManager.restoreFromPreview(dao, preview)
            }
        }

        // 2. Restore missing patient media files with original category, date & note
        val existingAttachments = dao.allAttachmentsList()
        val existingKeys = existingAttachments.mapTo(mutableSetOf()) {
            "${it.patientCode.uppercase(Locale.US)}|${it.displayName.lowercase(Locale.US)}|${it.capturedDate}"
        }
        val patientFolders = children.filter {
            it.mimeType == DRIVE_FOLDER_MIME && !it.name.equals(DRIVE_BACKUP_SUBFOLDER, ignoreCase = true)
        }

        var downloaded = 0
        var skipped = 0
        var failed = 0
        val manifest = ClinicDriveBackupStore.readManifest(context, clinicId, email)

        val remoteMedia = mutableListOf<Pair<String, DriveRemoteFile>>()
        patientFolders.forEach { folder ->
            val files = listChildren(accessToken, folder.id)
                .filter { it.mimeType != DRIVE_FOLDER_MIME }
            files.forEach { file ->
                remoteMedia.add(folder.name to file)
            }
        }

        remoteMedia.forEachIndexed { index, (folderCode, file) ->
            val patientCode = file.appProperties["patient_code"]?.takeIf { it.isNotBlank() } ?: folderCode
            val displayName = file.appProperties["local_name"]?.takeIf { it.isNotBlank() } ?: file.name
            val capturedDate = file.appProperties["captured_date"].orEmpty()
            val dedupeKey = "${patientCode.uppercase(Locale.US)}|${displayName.lowercase(Locale.US)}|$capturedDate"
            if (dedupeKey in existingKeys) {
                skipped++
                return@forEachIndexed
            }

            onProgress("${lStr("Downloading media")} ${index + 1} / ${remoteMedia.size}")
            val (destFile, destUri) = createClinicMediaFile(context, clinicId, patientCode, file.name)
            runCatching {
                downloadBinaryToFile(accessToken, file.id, destFile)
                val mimeType = file.appProperties["mime_type"]?.takeIf { it.isNotBlank() } ?: file.mimeType
                val category = AttachmentCategory.fromStorage(file.appProperties["category"]).storageKey
                val note = file.appProperties["note"].orEmpty()
                dao.addAttachment(
                    PatientAttachment(
                        patientCode = patientCode,
                        displayName = displayName,
                        uri = destUri.toString(),
                        mimeType = mimeType,
                        category = category,
                        note = note,
                        capturedDate = capturedDate.ifBlank { todayIsoDate() }
                    )
                )
                existingKeys.add(dedupeKey)
                val fingerprint = "$destUri|${destFile.length()}"
                manifest.put(fingerprint, file.id)
                ClinicDriveBackupStore.writeManifest(context, clinicId, email, manifest)
                downloaded++
            }.onFailure {
                runCatching { destFile.delete() }
                if (it is DriveUnauthorizedException) throw it
                failed++
            }
        }

        DriveRestoreRunResult(
            recordsRestored = recordsSummary,
            mediaDownloaded = downloaded,
            mediaSkipped = skipped,
            mediaFailed = failed
        )
    }
}
