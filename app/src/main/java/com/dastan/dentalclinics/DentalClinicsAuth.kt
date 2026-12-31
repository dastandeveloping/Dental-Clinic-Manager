package com.dastan.dentalclinics

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.OffsetDateTime
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class AuthorizedClinic(
    val id: String,
    val name: String,
    val role: String,
    val subscriptionStatus: String = "TRIALING",
    val accessType: String = "STANDARD_TRIAL",
    val trialEndsAt: String? = null,
    val accessEndsAt: String? = null
)

internal data class ClinicRegistrationOutcome(
    val session: SupabaseSession?,
    val requiresEmailConfirmation: Boolean
)

internal data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val isOwner: Boolean,
    val activeClinicId: String,
    val clinics: List<AuthorizedClinic>,
    val expiresAtSeconds: Long
) {
    val activeClinic: AuthorizedClinic?
        get() = clinics.firstOrNull { it.id == activeClinicId } ?: clinics.firstOrNull()

    val isReadOnly: Boolean
        get() {
            val clinic = activeClinic ?: return false
            return !isOwner && effectiveClinicSubscriptionStatus(
                accessType = clinic.accessType,
                storedStatus = clinic.subscriptionStatus,
                trialEndsAt = clinic.trialEndsAt,
                accessEndsAt = clinic.accessEndsAt
            ) in setOf("READ_ONLY", "SUSPENDED")
        }
}

internal class AuthDeniedException(message: String) : IllegalStateException(message)

/**
 * Resolves a clinic's effective access from server-owned subscription fields.
 * Owner grants are time-bounded or permanent; the standard customer trial is 14 days.
 */
internal fun effectiveClinicSubscriptionStatus(
    accessType: String,
    storedStatus: String,
    trialEndsAt: String?,
    accessEndsAt: String?,
    nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
): String {
    fun isFuture(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        val expiry = runCatching { Instant.parse(value).epochSecond }
            .recoverCatching { OffsetDateTime.parse(value).toEpochSecond() }
            .getOrNull() ?: return false
        return expiry > nowEpochSeconds
    }

    return when (accessType.uppercase()) {
        "OWNER_UNLIMITED" -> "ACTIVE"
        "OWNER_CUSTOM" -> if (isFuture(accessEndsAt)) "ACTIVE" else "READ_ONLY"
        "STANDARD_TRIAL" -> if (isFuture(trialEndsAt)) "TRIALING" else "READ_ONLY"
        else -> when (storedStatus.uppercase()) {
            "ACTIVE", "SUSPENDED" -> storedStatus.uppercase()
            else -> if (isFuture(trialEndsAt)) "TRIALING" else "READ_ONLY"
        }
    }
}

internal object ActiveCloudSession {
    @Volatile
    var current: SupabaseSession? = null
}

internal fun persistActiveClinicSelection(context: Context, clinicId: String) {
    val current = ActiveCloudSession.current ?: return
    if (current.clinics.none { it.id == clinicId }) return
    val updated = current.copy(activeClinicId = clinicId)
    ActiveCloudSession.current = updated
    EncryptedSessionStore(context).save(updated)
}

private class EncryptedSessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("supabase_session", Context.MODE_PRIVATE)
    private val alias = "dentalclinics_supabase_session_key"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun save(session: SupabaseSession) {
        val clinicsArray = JSONArray()
        session.clinics.forEach { c ->
            clinicsArray.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("role", c.role)
                    .put("subscriptionStatus", c.subscriptionStatus)
                    .put("accessType", c.accessType)
                    .put("trialEndsAt", c.trialEndsAt)
                    .put("accessEndsAt", c.accessEndsAt)
            )
        }
        val plain = JSONObject().apply {
            put("access", session.accessToken)
            put("refresh", session.refreshToken)
            put("user", session.userId)
            put("email", session.email)
            put("isOwner", session.isOwner)
            put("activeClinicId", session.activeClinicId)
            put("clinics", clinicsArray)
            put("expires", session.expiresAtSeconds)
        }.toString().toByteArray(StandardCharsets.UTF_8)
        prefs.edit()
            .putString("payload", encodeEncrypted(plain))
            .putString("saved_${session.userId}", encodeEncrypted(plain))
            .apply()
    }

    private fun encodeEncrypted(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
    }

    private fun decodeEncrypted(payload: String): SupabaseSession {
        val packed = Base64.decode(payload, Base64.NO_WRAP)
        require(packed.size > 12) { "Invalid saved session" }
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val json = JSONObject(String(cipher.doFinal(encrypted), StandardCharsets.UTF_8))
        val clinicsArr = json.optJSONArray("clinics") ?: JSONArray()
        val clinics = buildList {
            for (i in 0 until clinicsArr.length()) {
                val obj = clinicsArr.optJSONObject(i) ?: continue
                add(
                    AuthorizedClinic(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        role = obj.optString("role", "DENTIST"),
                        subscriptionStatus = obj.optString("subscriptionStatus", "TRIALING"),
                        accessType = obj.optString("accessType", "STANDARD_TRIAL"),
                        trialEndsAt = obj.optString("trialEndsAt").takeUnless { it.isBlank() || it == "null" },
                        accessEndsAt = obj.optString("accessEndsAt").takeUnless { it.isBlank() || it == "null" }
                    )
                )
            }
        }
        return SupabaseSession(
            accessToken = json.getString("access"),
            refreshToken = json.getString("refresh"),
            userId = json.getString("user"),
            email = json.optString("email"),
            isOwner = json.optBoolean("isOwner", false),
            activeClinicId = json.optString("activeClinicId"),
            clinics = clinics,
            expiresAtSeconds = json.getLong("expires")
        )
    }

    fun read(): SupabaseSession? {
        val payload = prefs.getString("payload", null) ?: return null
        return runCatching { decodeEncrypted(payload) }.getOrElse {
            clear()
            null
        }
    }

    fun savedSessions(): List<SupabaseSession> =
        prefs.all.entries
            .filter { it.key.startsWith("saved_") && it.value is String }
            .mapNotNull { entry -> runCatching { decodeEncrypted(entry.value as String) }.getOrNull() }
            .distinctBy { it.userId }

    fun removeSaved(userId: String) {
        prefs.edit().remove("saved_$userId").apply()
    }

    fun clear() {
        prefs.edit().remove("payload").apply()
    }
}

internal fun refreshDentalClinicsCloudSession(context: Context, session: SupabaseSession): SupabaseSession =
    SupabaseMultiRoleAuth.refreshForCloudSync(context, session)

private object SupabaseMultiRoleAuth {
    fun request(
        path: String,
        method: String,
        accessToken: String? = null,
        body: JSONObject? = null
    ): String {
        if (!SupabaseConfig.isConfigured) {
            throw IOException("Supabase is not configured. Add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.")
        }
        val connection = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Accept", "application/json")
            if (accessToken != null) setRequestProperty("Authorization", "Bearer $accessToken")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use {
                    it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
                }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching {
                    val error = JSONObject(response)
                    error.optString("msg").ifBlank {
                        error.optString("message").ifBlank {
                            error.optString("error_description").ifBlank { error.optString("error") }
                        }
                    }
                }.getOrDefault("").ifBlank { "Supabase request failed (HTTP $status)." }
                if (status == 401 || status == 403 || status == 400 && message.contains("refresh", ignoreCase = true)) {
                    throw AuthDeniedException(message)
                }
                throw IllegalStateException(message)
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun parseTokenResponse(
        json: JSONObject,
        fallbackUserId: String = "",
        fallbackEmail: String = ""
    ): SupabaseSession {
        val userObj = json.optJSONObject("user")
        val userId = userObj?.optString("id").orEmpty().ifBlank {
            fallbackUserId.ifBlank { throw AuthDeniedException("Supabase did not return account identity.") }
        }
        val email = userObj?.optString("email").orEmpty().ifBlank { fallbackEmail }
        val expiresIn = json.optLong("expires_in", 3600L)
        val expiresAt = json.optLong("expires_at", System.currentTimeMillis() / 1000L + expiresIn)
        return SupabaseSession(
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            userId = userId,
            email = email,
            isOwner = false,
            activeClinicId = "",
            clinics = emptyList(),
            expiresAtSeconds = expiresAt
        )
    }

    private fun loadAuthorizedAccess(base: SupabaseSession, deviceId: String, deviceLabel: String): SupabaseSession {
        val user = JSONObject(request("/auth/v1/user", "GET", base.accessToken))
        val authenticatedId = user.optString("id")
        val authenticatedEmail = user.optString("email").ifBlank { base.email }
        if (authenticatedId.isBlank() || !authenticatedId.equals(base.userId, ignoreCase = true)) {
            throw AuthDeniedException("The Supabase session identity could not be verified.")
        }
        val userMetadata = user.optJSONObject("user_metadata")
        if (userMetadata?.optBoolean("dentalclinics_clinic_registration_pending", false) == true) {
            request("/functions/v1/complete-clinic-registration", "POST", base.accessToken, JSONObject())
        }
        val deviceCheck = JSONObject()
            .put("device_id", deviceId)
            .put("device_label", deviceLabel)
        request("/functions/v1/check-device-binding", "POST", base.accessToken, deviceCheck)

        val encodedId = URLEncoder.encode(authenticatedId, "UTF-8")

        val ownerRows = JSONArray(
            request("/rest/v1/app_owners?user_id=eq.$encodedId&select=user_id", "GET", base.accessToken)
        )
        val isOwner = ownerRows.length() > 0

        val memberRows = JSONArray(
            request(
                "/rest/v1/clinic_memberships?user_id=eq.$encodedId&active=eq.true&select=clinic_id,role",
                "GET",
                base.accessToken
            )
        )
        val roleByClinic = mutableMapOf<String, String>()
        for (i in 0 until memberRows.length()) {
            val row = memberRows.optJSONObject(i) ?: continue
            roleByClinic[row.optString("clinic_id")] = row.optString("role", "DENTIST")
        }

        if (!isOwner && roleByClinic.isEmpty()) {
            throw AuthDeniedException("Your account is not yet assigned to an active clinic. Ask your clinic Manager for approval.")
        }

        val clinicRows = JSONArray(
            request("/rest/v1/clinics?select=id,name&order=created_at.asc", "GET", base.accessToken)
        )

        val subs = JSONArray(
            request(
                "/rest/v1/clinic_subscriptions?select=clinic_id,status,access_type,trial_ends_at,access_ends_at",
                "GET",
                base.accessToken
            )
        )
        val subscriptionByClinic = buildMap<String, JSONObject> {
            for (i in 0 until subs.length()) {
                val obj = subs.optJSONObject(i) ?: continue
                put(obj.optString("clinic_id"), obj)
            }
        }

        val clinics = buildList {
            for (i in 0 until clinicRows.length()) {
                val c = clinicRows.optJSONObject(i) ?: continue
                val id = c.optString("id")
                val role = if (isOwner) "OWNER" else roleByClinic[id] ?: continue
                val subscription = subscriptionByClinic[id]
                val accessType = subscription?.optString("access_type", "STANDARD_TRIAL") ?: "STANDARD_TRIAL"
                val storedStatus = subscription?.optString("status", "READ_ONLY") ?: "READ_ONLY"
                val trialEndsAt = subscription?.optString("trial_ends_at")?.takeUnless { it.isBlank() || it == "null" }
                val accessEndsAt = subscription?.optString("access_ends_at")?.takeUnless { it.isBlank() || it == "null" }
                add(
                    AuthorizedClinic(
                        id = id,
                        name = c.optString("name", "Clinic"),
                        role = role,
                        subscriptionStatus = effectiveClinicSubscriptionStatus(accessType, storedStatus, trialEndsAt, accessEndsAt),
                        accessType = accessType,
                        trialEndsAt = trialEndsAt,
                        accessEndsAt = accessEndsAt
                    )
                )
            }
        }

        val activeId = clinics.firstOrNull { it.id == base.activeClinicId }?.id
            ?: clinics.firstOrNull()?.id.orEmpty()

        return base.copy(
            email = authenticatedEmail,
            isOwner = isOwner,
            activeClinicId = activeId,
            clinics = clinics
        )
    }

    fun signIn(identifier: String, password: String, deviceId: String, deviceLabel: String): SupabaseSession {
        require(identifier.isNotBlank() && password.isNotBlank()) { "Enter your email or phone number and password." }
        val input = identifier.trim()
        val body = if (input.contains("@")) {
            JSONObject().put("email", input.lowercase()).put("password", password)
        } else {
            JSONObject().put("phone", normalizePhoneForAuth(input)).put("password", password)
        }
        val rawSession = parseTokenResponse(
            JSONObject(request("/auth/v1/token?grant_type=password", "POST", body = body)),
            fallbackEmail = input
        )
        return loadAuthorizedAccess(rawSession, deviceId, deviceLabel)
    }

    fun registerClinic(
        clinicName: String,
        managerName: String,
        email: String,
        phone: String,
        password: String,
        deviceId: String,
        deviceLabel: String
    ): ClinicRegistrationOutcome {
        val name = clinicName.trim()
        val fullName = managerName.trim()
        val normalizedEmail = email.trim().lowercase()
        require(name.isNotBlank() && name.length <= 160) { "Enter a clinic name (1–160 characters)." }
        require(fullName.isNotBlank() && fullName.length <= 160) { "Enter the Manager's full name." }
        require(normalizedEmail.matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) { "Enter a valid email address." }
        require(password.length in 8..128) { "Choose a password with at least 8 characters." }
        require(phone.length <= 40) { "Phone number is too long." }

        val metadata = JSONObject()
            .put("full_name", fullName)
            .put("phone", phone.trim())
            .put("dentalclinics_clinic_name", name)
            .put("dentalclinics_clinic_registration_pending", true)
        val body = JSONObject()
            .put("email", normalizedEmail)
            .put("password", password)
            .put("data", metadata)
        val signup = JSONObject(request("/auth/v1/signup", "POST", body = body))
        if (signup.optString("access_token").isBlank()) {
            return ClinicRegistrationOutcome(session = null, requiresEmailConfirmation = true)
        }
        val raw = parseTokenResponse(signup, fallbackEmail = normalizedEmail)
        val verified = loadAuthorizedAccess(raw, deviceId, deviceLabel)
        return ClinicRegistrationOutcome(session = verified, requiresEmailConfirmation = false)
    }

    fun restoreOrRefresh(store: EncryptedSessionStore, deviceId: String, deviceLabel: String): Pair<SupabaseSession?, Boolean> {
        val cached = store.read() ?: return Pair(null, false)
        return try {
            var session = cached
            if (session.expiresAtSeconds <= System.currentTimeMillis() / 1000L + 90L) {
                val body = JSONObject().put("refresh_token", session.refreshToken)
                val refreshed = parseTokenResponse(
                    JSONObject(request("/auth/v1/token?grant_type=refresh_token", "POST", body = body)),
                    fallbackUserId = session.userId,
                    fallbackEmail = session.email
                )
                session = refreshed.copy(activeClinicId = cached.activeClinicId)
            }
            val verified = loadAuthorizedAccess(session, deviceId, deviceLabel)
            store.save(verified)
            Pair(verified, false)
        } catch (denied: AuthDeniedException) {
            store.clear()
            throw denied
        } catch (_: IOException) {
            // Keep encrypted session alive when offline so clinics can continue working.
            Pair(cached, true)
        } catch (_: Exception) {
            // Preserve session on transient server/timeout errors rather than forcing re-login.
            Pair(cached, true)
        }
    }

    fun refreshAuthorizedAccess(base: SupabaseSession, deviceId: String, deviceLabel: String): SupabaseSession =
        loadAuthorizedAccess(base, deviceId, deviceLabel)

    private val cloudRefreshLock = Any()

    /**
     * Refreshes and persists the Supabase session before cloud sync retries.
     * Clinic membership and device binding are revalidated with the new JWT.
     */
    fun refreshForCloudSync(context: Context, base: SupabaseSession): SupabaseSession =
        synchronized(cloudRefreshLock) {
            val active = ActiveCloudSession.current
            if (active != null && active.userId != base.userId) {
                throw AuthDeniedException("The signed-in account changed. Please retry synchronization.")
            }
            val source = active?.takeIf { it.userId == base.userId } ?: base
            try {
                val refreshed = parseTokenResponse(
                    JSONObject(
                        request(
                            "/auth/v1/token?grant_type=refresh_token",
                            "POST",
                            body = JSONObject().put("refresh_token", source.refreshToken)
                        )
                    ),
                    fallbackUserId = source.userId,
                    fallbackEmail = source.email
                ).copy(
                    isOwner = source.isOwner,
                    activeClinicId = source.activeClinicId,
                    clinics = source.clinics
                )
                val authorized = loadAuthorizedAccess(
                    refreshed,
                    ClinicDeviceIdentity.id(),
                    ClinicDeviceIdentity.label()
                )
                EncryptedSessionStore(context.applicationContext).save(authorized)
                ActiveCloudSession.current = authorized
                authorized
            } catch (denied: AuthDeniedException) {
                throw IllegalStateException(
                    "Your cloud session expired and could not be renewed. Please sign in again. Your local data is preserved.",
                    denied
                )
            }
        }

    fun signOutServerSide(accessToken: String?) {
        if (accessToken.isNullOrBlank()) return
        val securedLogout = runCatching {
            request("/functions/v1/end-device-session", "POST", accessToken, JSONObject())
        }
        if (securedLogout.isFailure) {
            runCatching { request("/auth/v1/logout?scope=local", "POST", accessToken) }
        }
    }
}

internal fun refreshOwnerSessionAfterClinicChange(
    context: Context,
    preferredClinicId: String? = null
): SupabaseSession {
    val current = ActiveCloudSession.current ?: throw IllegalStateException("Sign in as the application owner first.")
    require(current.isOwner) { "Only the application owner can create clinics." }
    val refreshed = SupabaseMultiRoleAuth.refreshAuthorizedAccess(
        current.copy(activeClinicId = preferredClinicId ?: current.activeClinicId),
        ClinicDeviceIdentity.id(),
        ClinicDeviceIdentity.label()
    )
    ActiveCloudSession.current = refreshed
    EncryptedSessionStore(context).save(refreshed)
    return refreshed
}

@Composable
internal fun ClinicApp() {
    val context = LocalContext.current
    val store = remember { EncryptedSessionStore(context) }
    val scope = rememberCoroutineScope()
    var appLanguage by remember { mutableStateOf(CurrentAppLanguage.load(context)) }
    var session by remember { mutableStateOf<SupabaseSession?>(null) }
    var savedAccounts by remember { mutableStateOf<List<SupabaseSession>>(emptyList()) }
    var offlineMode by remember { mutableStateOf(false) }
    var checkingSession by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var registeringClinic by remember { mutableStateOf(false) }
    var newClinicName by remember { mutableStateOf("") }
    var managerFullName by remember { mutableStateOf("") }
    var managerPhone by remember { mutableStateOf("") }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val direction = if (appLanguage == AppLanguage.ENGLISH) {
        androidx.compose.ui.unit.LayoutDirection.Ltr
    } else {
        androidx.compose.ui.unit.LayoutDirection.Rtl
    }

    LaunchedEffect(Unit) {
        val restored = withContext(Dispatchers.IO) {
            runCatching {
                SupabaseMultiRoleAuth.restoreOrRefresh(store, ClinicDeviceIdentity.id(), ClinicDeviceIdentity.label())
            }
        }
        savedAccounts = store.savedSessions()
        restored.onSuccess { (loaded, isOffline) ->
            session = loaded
            offlineMode = isOffline
            ActiveCloudSession.current = loaded
        }.onFailure {
            store.clear()
            session = null
            savedAccounts = store.savedSessions()
            ActiveCloudSession.current = null
            errorMessage = it.localizedMessage ?: "Your session expired. Please sign in again."
        }
        checkingSession = false
    }

    val isDark = remember(context) {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .getBoolean("dark_mode", false)
    }
    DentalClinicsTheme(darkTheme = isDark) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides direction,
            LocalAppLanguage provides appLanguage
        ) {
            val activeSession = session
            if (activeSession != null) {
                Column(Modifier.fillMaxSize()) {
                    if (offlineMode || activeSession.isReadOnly) {
                        val bg = if (activeSession.isReadOnly) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                        val fg = if (activeSession.isReadOnly) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(bg)
                                .statusBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (activeSession.isReadOnly) {
                                    Icons.Outlined.WarningAmber
                                } else {
                                    Icons.Outlined.CloudOff
                                },
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(18.dp)
                            )
                            val label = if (activeSession.isReadOnly) {
                                L("Read-only plan: renew subscription to sync new changes.")
                            } else {
                                L("Offline mode · Using verified encrypted session")
                            }
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = fg,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    ClinicAppContent(
                        onSwitchAccount = {
                            store.clear()
                            savedAccounts = store.savedSessions()
                            session = null
                            offlineMode = false
                            ActiveCloudSession.current = null
                            password = ""
                            confirmPassword = ""
                            errorMessage = null
                            infoMessage = null
                        },
                        onLogout = {
                            val token = activeSession.accessToken
                            scope.launch(Dispatchers.IO) {
                                SupabaseMultiRoleAuth.signOutServerSide(token)
                            }
                            store.clear()
                            store.removeSaved(activeSession.userId)
                            savedAccounts = store.savedSessions()
                            session = null
                            offlineMode = false
                            ActiveCloudSession.current = null
                            password = ""
                            errorMessage = null
                        }
                    )
                }
                return@CompositionLocalProvider
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Full-bleed gradient header with subtle decorative shapes
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .background(clinicHeroGradient())
                ) {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .offset(x = (-50).dp, y = (-40).dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                    )
                    Box(
                        modifier = Modifier
                            .size(140.dp)
                            .align(Alignment.BottomEnd)
                            .offset(x = 40.dp, y = 20.dp)
                            .clip(CircleShape)
                            .background(ClinicTealLight.copy(alpha = 0.14f))
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .safeDrawingPadding()
                        .imePadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Pill language selector
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.padding(top = 4.dp, bottom = 22.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                AppLanguage.ENGLISH to "EN",
                                AppLanguage.KURDISH to "کوردی",
                                AppLanguage.ARABIC to "عربي"
                            ).forEach { (choice, label) ->
                                val selected = appLanguage == choice
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) Color.White else Color.Transparent,
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            appLanguage = choice
                                            CurrentAppLanguage.save(context, choice)
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) ClinicNavy else Color.White.copy(alpha = 0.9f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    BrandLogoBadge(size = 68.dp, cornerRadius = 20.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        L("DentalClinics"),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L("Owner, Manager & Dentist Sign-In"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(22.dp))

                    // Elevated modern sign-in card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(28.dp)
                            ),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        shadowElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (checkingSession) {
                                Spacer(Modifier.height(20.dp))
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.height(20.dp))
                            } else {
                                if (registeringClinic) {
                                    OutlinedTextField(
                                        value = newClinicName,
                                        onValueChange = { newClinicName = it; errorMessage = null },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        label = { Text(L("Clinic name *")) },
                                        singleLine = true
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = managerFullName,
                                        onValueChange = { managerFullName = it; errorMessage = null },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        label = { Text(L("Manager full name *")) },
                                        singleLine = true
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = managerPhone,
                                        onValueChange = { managerPhone = it; errorMessage = null },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        label = { Text(L("Phone (optional)")) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                }
                                if (!registeringClinic && savedAccounts.isNotEmpty()) {
                                    Text(L("Switch to a saved account"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    savedAccounts.forEach { saved ->
                                        val clinicLabel = saved.clinics.firstOrNull()?.name
                                            ?: if (saved.isOwner) "Owner account" else "Clinic account"
                                        OutlinedButton(
                                            onClick = {
                                                busy = true
                                                errorMessage = null
                                                scope.launch {
                                                    val attempt = withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            store.save(saved)
                                                            SupabaseMultiRoleAuth.restoreOrRefresh(store, ClinicDeviceIdentity.id(), ClinicDeviceIdentity.label())
                                                        }
                                                    }
                                                    attempt.onSuccess { (loaded, isOffline) ->
                                                        if (loaded != null) {
                                                            session = loaded
                                                            offlineMode = isOffline
                                                            ActiveCloudSession.current = loaded
                                                            savedAccounts = store.savedSessions()
                                                            password = ""
                                                        } else {
                                                            store.removeSaved(saved.userId)
                                                            savedAccounts = store.savedSessions()
                                                            errorMessage = "This saved account needs you to sign in again."
                                                        }
                                                    }.onFailure {
                                                        store.removeSaved(saved.userId)
                                                        savedAccounts = store.savedSessions()
                                                        errorMessage = it.localizedMessage ?: "Unable to switch to this account."
                                                    }
                                                    busy = false
                                                }
                                            },
                                            enabled = !busy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("${clinicLabel} · ${saved.email.ifBlank { saved.userId.take(8) }}")
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                }
                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it; errorMessage = null; infoMessage = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    label = { Text(L(if (registeringClinic) "Email address *" else "Email or phone number")) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Email,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = if (registeringClinic) KeyboardType.Email else KeyboardType.Text),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                                        unfocusedBorderColor = Color(0xFFCAD6E2)
                                    )
                                )
                                Spacer(Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it; errorMessage = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    label = { Text(L("Password")) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    singleLine = true,
                                    visualTransformation = if (showPassword) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { showPassword = !showPassword }) {
                                            Icon(
                                                imageVector = if (showPassword) {
                                                    Icons.Outlined.VisibilityOff
                                                } else {
                                                    Icons.Outlined.Visibility
                                                },
                                                contentDescription = L(if (showPassword) "Hide" else "Show"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                                        unfocusedBorderColor = Color(0xFFCAD6E2)
                                    )
                                )
                                if (registeringClinic) {
                                    Spacer(Modifier.height(12.dp))
                                    OutlinedTextField(
                                        value = confirmPassword,
                                        onValueChange = { confirmPassword = it; errorMessage = null },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        label = { Text(L("Confirm password *")) },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation()
                                    )
                                }

                                infoMessage?.let { msg ->
                                    Spacer(Modifier.height(14.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            msg,
                                            modifier = Modifier.padding(12.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }

                                errorMessage?.let { msg ->
                                    Spacer(Modifier.height(14.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.ErrorOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                L(msg),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }

                                val canSubmitAuth = if (registeringClinic) {
                                    newClinicName.isNotBlank() && managerFullName.isNotBlank() &&
                                        email.contains("@") && password.length >= 8 &&
                                        confirmPassword.isNotBlank() && managerPhone.length <= 40
                                } else {
                                    email.isNotBlank() && password.isNotBlank()
                                }
                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = {
                                        busy = true
                                        errorMessage = null
                                        infoMessage = null
                                        scope.launch {
                                            if (registeringClinic && password != confirmPassword) {
                                                errorMessage = lStr("The passwords do not match.")
                                                busy = false
                                            } else {
                                                val result = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        if (registeringClinic) {
                                                            SupabaseMultiRoleAuth.registerClinic(
                                                                clinicName = newClinicName,
                                                                managerName = managerFullName,
                                                                email = email,
                                                                phone = managerPhone,
                                                                password = password,
                                                                deviceId = ClinicDeviceIdentity.id(),
                                                                deviceLabel = ClinicDeviceIdentity.label()
                                                            )
                                                        } else {
                                                            ClinicRegistrationOutcome(
                                                                session = SupabaseMultiRoleAuth.signIn(
                                                                    email,
                                                                    password,
                                                                    ClinicDeviceIdentity.id(),
                                                                    ClinicDeviceIdentity.label()
                                                                ),
                                                                requiresEmailConfirmation = false
                                                            )
                                                        }
                                                    }
                                                }
                                                result.onSuccess { outcome ->
                                                    val verified = outcome.session
                                                    if (verified != null) {
                                                        store.save(verified)
                                                        savedAccounts = store.savedSessions()
                                                        session = verified
                                                        offlineMode = false
                                                        ActiveCloudSession.current = verified
                                                        password = ""
                                                        confirmPassword = ""
                                                        infoMessage = null
                                                    } else {
                                                        email = email.trim()
                                                        password = ""
                                                        confirmPassword = ""
                                                        registeringClinic = false
                                                        infoMessage = lStr("Check your email and confirm your address. Then sign in with your email and password to finish setting up your clinic and Manager account.")
                                                    }
                                                }.onFailure {
                                                    errorMessage = it.localizedMessage
                                                        ?: if (registeringClinic) "Clinic registration failed. Please try again." else "Sign-in failed. Check your connection and credentials."
                                                }
                                                busy = false
                                            }
                                        }
                                    },
                                    enabled = !busy && canSubmitAuth,
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ClinicTeal,
                                        contentColor = Color.White,
                                        disabledContainerColor = Color(0xFFE3E9EF),
                                        disabledContentColor = Color(0xFF8493A3)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                ) {
                                    if (busy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.5.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Text(
                                            L(if (registeringClinic) "Create clinic & Manager account" else "Sign in securely"),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                TextButton(
                                    onClick = {
                                        registeringClinic = !registeringClinic
                                        errorMessage = null
                                        infoMessage = null
                                        password = ""
                                        confirmPassword = ""
                                    },
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Text(
                                        L(if (registeringClinic) "Back to sign in" else "Register a new clinic"),
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                val incomingToken by PendingInviteBridge.token.collectAsState()
                                var showInviteDialog by remember { mutableStateOf(false) }
                                LaunchedEffect(incomingToken) {
                                    if (!incomingToken.isNullOrBlank()) showInviteDialog = true
                                }
                                TextButton(
                                    onClick = { showInviteDialog = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Link,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        L("Join clinic with invite link"),
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (showInviteDialog) {
                                    JoinWithInviteDialog(
                                        initialInput = incomingToken.orEmpty(),
                                        onDismiss = {
                                            showInviteDialog = false
                                            PendingInviteBridge.clear()
                                        },
                                        onAccepted = { invitedEmail ->
                                            showInviteDialog = false
                                            email = invitedEmail
                                            errorMessage = null
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .padding(horizontal = 8.dp)
                            .navigationBarsPadding(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Text(
                            L("Register a new customer clinic and start a 14-day trial, or join an existing clinic using a single-use invitation link. Google Drive backup can use a separate Google account."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Start
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
