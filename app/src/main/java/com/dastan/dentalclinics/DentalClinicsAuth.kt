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
import androidx.compose.material.icons.outlined.AddBusiness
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
    val expiresAtMillis: Long? = null,
    val isUnlimited: Boolean = false,
    val isOwnerClinic: Boolean = false,
    val includedDentistSeats: Int = DEFAULT_INCLUDED_DENTIST_SEATS,
    val extraDentistSeats: Int = 0,
    val extraSeatFeeAmount: String = "",
    val extraSeatFeeCurrency: String = "USD"
) {
    val maxDentistSeats: Int
        get() = totalDentistSeats(includedDentistSeats, extraDentistSeats)

    fun effectiveAccess(nowMillis: Long = System.currentTimeMillis()): EffectiveClinicAccess {
        val mode = when {
            isOwnerClinic || isUnlimited -> ClinicPlanMode.UNLIMITED
            subscriptionStatus.equals("ACTIVE", true) -> ClinicPlanMode.CUSTOM_DAYS
            else -> ClinicPlanMode.TRIAL_14_DAYS
        }
        return computeEffectiveAccess(
            ClinicAccessMetadata(
                clinicId = id,
                category = if (isOwnerClinic) ClinicCategory.OWNER_OWNED else ClinicCategory.CUSTOMER,
                planMode = mode,
                expiresAtMillis = if (isOwnerClinic) null else expiresAtMillis,
                serverStatus = if (isOwnerClinic) "OWNER_PERMANENT" else subscriptionStatus,
                includedDentistSeats = includedDentistSeats,
                extraDentistSeats = extraDentistSeats,
                extraSeatFeeAmount = extraSeatFeeAmount,
                extraSeatFeeCurrency = extraSeatFeeCurrency
            ),
            nowMillis = nowMillis
        )
    }

    fun remainingDays(nowMillis: Long = System.currentTimeMillis()): Int? {
        if (isOwnerClinic || isUnlimited) return null
        val exp = expiresAtMillis ?: return null
        val diff = exp - nowMillis
        if (diff <= 0L) return 0
        return ((diff + DAY_IN_MILLIS - 1L) / DAY_IN_MILLIS).toInt()
    }
}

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
        get() = !isOwner && activeClinic?.let { !it.isOwnerClinic && isAccessReadOnly(it.effectiveAccess()) } == true
}

internal class AuthDeniedException(message: String) : IllegalStateException(message)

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

internal fun upsertClinicInActiveSession(context: Context, clinic: AuthorizedClinic, selectIt: Boolean = false) {
    val current = ActiveCloudSession.current ?: return
    val updatedList = current.clinics.toMutableList()
    val idx = updatedList.indexOfFirst { it.id == clinic.id }
    if (idx >= 0) updatedList[idx] = clinic else updatedList.add(clinic)
    val updated = current.copy(
        clinics = updatedList,
        activeClinicId = if (selectIt) clinic.id else current.activeClinicId.ifBlank { clinic.id }
    )
    ActiveCloudSession.current = updated
    EncryptedSessionStore(context).save(updated)
}

internal class EncryptedSessionStore(context: Context) {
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
                    .put("isUnlimited", c.isUnlimited)
                    .put("isOwnerClinic", c.isOwnerClinic)
                    .put("includedDentistSeats", c.includedDentistSeats)
                    .put("extraDentistSeats", c.extraDentistSeats)
                    .put("extraSeatFeeAmount", c.extraSeatFeeAmount)
                    .put("extraSeatFeeCurrency", c.extraSeatFeeCurrency)
                    .apply { if (c.expiresAtMillis != null) put("expiresAtMillis", c.expiresAtMillis) }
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
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain)
        val packed = cipher.iv + encrypted
        prefs.edit().putString("payload", Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun read(): SupabaseSession? {
        val payload = prefs.getString("payload", null) ?: return null
        return runCatching {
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
                    val name = obj.optString("name")
                    val storedStatus = obj.optString("subscriptionStatus", "TRIALING")
                    val storedIsOwner = obj.optBoolean("isOwnerClinic", false) ||
                        storedStatus.equals("OWNER_PERMANENT", true) ||
                        isKnownOwnerClinicName(name)
                    add(
                        AuthorizedClinic(
                            id = obj.optString("id"),
                            name = name,
                            role = obj.optString("role", "DENTIST"),
                            subscriptionStatus = if (storedIsOwner) "OWNER_PERMANENT" else storedStatus,
                            expiresAtMillis = if (storedIsOwner) {
                                null
                            } else if (obj.has("expiresAtMillis") && !obj.isNull("expiresAtMillis")) {
                                obj.optLong("expiresAtMillis")
                            } else {
                                null
                            },
                            isUnlimited = storedIsOwner || obj.optBoolean("isUnlimited", false),
                            isOwnerClinic = storedIsOwner,
                            includedDentistSeats = obj.optInt("includedDentistSeats", DEFAULT_INCLUDED_DENTIST_SEATS).coerceAtLeast(1),
                            extraDentistSeats = obj.optInt("extraDentistSeats", 0).coerceAtLeast(0),
                            extraSeatFeeAmount = obj.optString("extraSeatFeeAmount", ""),
                            extraSeatFeeCurrency = obj.optString("extraSeatFeeCurrency", "USD")
                        )
                    )
                }
            }
            SupabaseSession(
                accessToken = json.getString("access"),
                refreshToken = json.getString("refresh"),
                userId = json.getString("user"),
                email = json.optString("email"),
                isOwner = json.optBoolean("isOwner", false),
                activeClinicId = json.optString("activeClinicId"),
                clinics = clinics,
                expiresAtSeconds = json.getLong("expires")
            )
        }.getOrElse {
            clear()
            null
        }
    }

    fun clear() {
        prefs.edit().remove("payload").apply()
    }
}

internal object SupabaseMultiRoleAuth {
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

    private fun loadAuthorizedAccess(context: Context, base: SupabaseSession): SupabaseSession {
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
            .put("device_id", ClinicDeviceIdentity.id())
            .put("device_label", ClinicDeviceIdentity.label())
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

        val subMap = runCatching {
            val subs = JSONArray(
                request("/rest/v1/clinic_subscriptions?select=*", "GET", base.accessToken)
            )
            buildMap {
                for (i in 0 until subs.length()) {
                    val obj = subs.optJSONObject(i) ?: continue
                    val cid = obj.optString("clinic_id")
                    put(cid, obj)
                }
            }
        }.getOrDefault(emptyMap())

        val clinics = buildList {
            for (i in 0 until clinicRows.length()) {
                val c = clinicRows.optJSONObject(i) ?: continue
                val id = c.optString("id")
                val role = if (isOwner) "OWNER" else roleByClinic[id] ?: continue
                val clinicName = c.optString("name", "Clinic")
                val subObj = subMap[id]
                val cachedMeta = ClinicAccessStore.load(context, id)
                val status = subObj?.optString("status", "")?.ifBlank { null }
                    ?: cachedMeta?.serverStatus ?: "TRIALING"
                val planType = subObj?.optString("plan_type", "")?.ifBlank { null }
                    ?: cachedMeta?.planMode?.name.orEmpty()
                val categoryRaw = subObj?.optString("clinic_category", "").orEmpty()
                val resolvedCategory = resolveClinicCategory(
                    serverCategory = categoryRaw,
                    serverStatus = status,
                    cachedCategory = cachedMeta?.category,
                    clinicName = clinicName
                )
                val isOwnerOwned = resolvedCategory == ClinicCategory.OWNER_OWNED
                if (isOwnerOwned && cachedMeta?.isOwnerOwned != true) {
                    ClinicAccessStore.save(
                        context,
                        buildOwnerOwnedClinicMetadata(
                            clinicId = id,
                            nowMillis = cachedMeta?.startedAtMillis ?: System.currentTimeMillis()
                        )
                    )
                }
                val exp = if (isOwnerOwned) null else subObj?.let {
                    parseIsoToMillis(it.optString("expires_at"))
                        ?: parseIsoToMillis(it.optString("trial_ends_at"))
                } ?: cachedMeta?.expiresAtMillis
                val includedSeats = subObj?.optInt("included_dentist_seats", 0)
                    ?.takeIf { it > 0 } ?: cachedMeta?.includedDentistSeats ?: DEFAULT_INCLUDED_DENTIST_SEATS
                val extraSeats = if (subObj != null && subObj.has("extra_dentist_seats") && !subObj.isNull("extra_dentist_seats")) {
                    subObj.optInt("extra_dentist_seats", 0).coerceAtLeast(0)
                } else {
                    cachedMeta?.extraDentistSeats ?: 0
                }
                val feeAmount = subObj?.optString("extra_seat_fee_amount", "")?.ifBlank { null }
                    ?: cachedMeta?.extraSeatFeeAmount.orEmpty()
                val feeCurrency = subObj?.optString("extra_seat_fee_currency", "")?.ifBlank { null }
                    ?: cachedMeta?.extraSeatFeeCurrency ?: "USD"
                add(
                    AuthorizedClinic(
                        id = id,
                        name = c.optString("name", "Clinic"),
                        role = role,
                        subscriptionStatus = if (isOwnerOwned) "OWNER_PERMANENT" else status,
                        expiresAtMillis = exp,
                        isUnlimited = isOwnerOwned || planType.equals("UNLIMITED", true),
                        isOwnerClinic = isOwnerOwned,
                        includedDentistSeats = includedSeats,
                        extraDentistSeats = extraSeats,
                        extraSeatFeeAmount = feeAmount,
                        extraSeatFeeCurrency = feeCurrency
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

    fun refreshForApi(context: Context, current: SupabaseSession): SupabaseSession {
        if (current.expiresAtSeconds > System.currentTimeMillis() / 1000L + 120L) return current
        val body = JSONObject().put("refresh_token", current.refreshToken)
        val refreshed = parseTokenResponse(
            JSONObject(request("/auth/v1/token?grant_type=refresh_token", "POST", body = body)),
            fallbackUserId = current.userId,
            fallbackEmail = current.email
        ).copy(activeClinicId = current.activeClinicId)
        val verified = loadAuthorizedAccess(context, refreshed).copy(activeClinicId = current.activeClinicId)
        EncryptedSessionStore(context).save(verified)
        ActiveCloudSession.current = verified
        return verified
    }

    fun signIn(context: Context, email: String, password: String): SupabaseSession {
        require(email.isNotBlank() && password.isNotBlank()) { "Enter your email and password." }
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val rawSession = parseTokenResponse(
            JSONObject(request("/auth/v1/token?grant_type=password", "POST", body = body))
        )
        return loadAuthorizedAccess(context, rawSession)
    }

    fun restoreOrRefresh(context: Context, store: EncryptedSessionStore): Pair<SupabaseSession?, Boolean> {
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
            val verified = loadAuthorizedAccess(context, session)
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

@Composable
internal fun ClinicApp() {
    val context = LocalContext.current
    val store = remember { EncryptedSessionStore(context) }
    val scope = rememberCoroutineScope()
    var appLanguage by remember { mutableStateOf(CurrentAppLanguage.load(context)) }
    var session by remember { mutableStateOf<SupabaseSession?>(null) }
    var offlineMode by remember { mutableStateOf(false) }
    var checkingSession by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var showCreateClinicDialog by remember { mutableStateOf(false) }

    val direction = if (appLanguage == AppLanguage.ENGLISH) {
        androidx.compose.ui.unit.LayoutDirection.Ltr
    } else {
        androidx.compose.ui.unit.LayoutDirection.Rtl
    }

    LaunchedEffect(Unit) {
        val restored = withContext(Dispatchers.IO) {
            runCatching { SupabaseMultiRoleAuth.restoreOrRefresh(context, store) }
        }
        restored.onSuccess { (loaded, isOffline) ->
            session = loaded
            offlineMode = isOffline
            ActiveCloudSession.current = loaded
        }.onFailure {
            store.clear()
            session = null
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
                                L("Read-only mode: all clinic data is safely retained. Renew or extend access to sync new changes.")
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
                        onLogout = {
                            val token = activeSession.accessToken
                            scope.launch(Dispatchers.IO) {
                                SupabaseMultiRoleAuth.signOutServerSide(token)
                            }
                            store.clear()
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
                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it; errorMessage = null },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    label = { Text(L("Email address")) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Email,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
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

                                infoMessage?.let { msg ->
                                    Spacer(Modifier.height(14.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.VerifiedUser,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                msg,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(20.dp))
                                Button(
                                    onClick = {
                                        busy = true
                                        errorMessage = null
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) {
                                                runCatching { SupabaseMultiRoleAuth.signIn(context, email, password) }
                                            }
                                            result.onSuccess { verified ->
                                                store.save(verified)
                                                session = verified
                                                offlineMode = false
                                                ActiveCloudSession.current = verified
                                                password = ""
                                            }.onFailure {
                                                errorMessage = it.localizedMessage
                                                    ?: "Sign-in failed. Check your connection and credentials."
                                            }
                                            busy = false
                                        }
                                    },
                                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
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
                                            L("Sign in securely"),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = {
                                        infoMessage = null
                                        errorMessage = null
                                        showCreateClinicDialog = true
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("open_customer_register_clinic_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.AddBusiness,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        L("Create your clinic (14-day trial)"),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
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
                                if (showCreateClinicDialog) {
                                    CustomerClinicRegistrationDialog(
                                        onDismiss = { showCreateClinicDialog = false },
                                        onSignedIn = { verified ->
                                            showCreateClinicDialog = false
                                            store.save(verified)
                                            session = verified
                                            offlineMode = false
                                            ActiveCloudSession.current = verified
                                            password = ""
                                            errorMessage = null
                                            infoMessage = null
                                        },
                                        onNeedsConfirmation = { registeredEmail, clinicName ->
                                            showCreateClinicDialog = false
                                            email = registeredEmail
                                            errorMessage = null
                                            infoMessage = "$clinicName: ${lStr("Account created. Confirm your email address, then sign in to start your 14-day trial.")}"
                                        }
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
                            L("Offline-ready clinic workspace. Start a new clinic with a 14-day trial or sign in with your invited account. Data is safely retained after expiry."),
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
