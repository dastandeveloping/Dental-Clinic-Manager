package com.dastan.dentalclinicmanager

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
    val subscriptionStatus: String = "TRIALING"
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
        get() = !isOwner && activeClinic?.subscriptionStatus in setOf("READ_ONLY", "SUSPENDED")
}

internal class AuthDeniedException(message: String) : IllegalStateException(message)

internal object ActiveCloudSession {
    @Volatile
    var current: SupabaseSession? = null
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
                    add(
                        AuthorizedClinic(
                            id = obj.optString("id"),
                            name = obj.optString("name"),
                            role = obj.optString("role", "DENTIST"),
                            subscriptionStatus = obj.optString("subscriptionStatus", "TRIALING")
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

private object SupabaseMultiRoleAuth {
    fun request(
        path: String,
        method: String,
        accessToken: String? = null,
        body: JSONObject? = null
    ): String {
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

    private fun loadAuthorizedAccess(base: SupabaseSession): SupabaseSession {
        val user = JSONObject(request("/auth/v1/user", "GET", base.accessToken))
        val authenticatedId = user.optString("id")
        val authenticatedEmail = user.optString("email").ifBlank { base.email }
        if (authenticatedId.isBlank() || !authenticatedId.equals(base.userId, ignoreCase = true)) {
            throw AuthDeniedException("The Supabase session identity could not be verified.")
        }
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

        val subStatusByClinic = runCatching {
            val subs = JSONArray(
                request("/rest/v1/clinic_subscriptions?select=clinic_id,status", "GET", base.accessToken)
            )
            buildMap {
                for (i in 0 until subs.length()) {
                    val obj = subs.optJSONObject(i) ?: continue
                    put(obj.optString("clinic_id"), obj.optString("status", "TRIALING"))
                }
            }
        }.getOrDefault(emptyMap())

        val clinics = buildList {
            for (i in 0 until clinicRows.length()) {
                val c = clinicRows.optJSONObject(i) ?: continue
                val id = c.optString("id")
                val role = if (isOwner) "OWNER" else roleByClinic[id] ?: continue
                add(
                    AuthorizedClinic(
                        id = id,
                        name = c.optString("name", "Clinic"),
                        role = role,
                        subscriptionStatus = subStatusByClinic[id] ?: "TRIALING"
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

    fun signIn(email: String, password: String): SupabaseSession {
        require(email.isNotBlank() && password.isNotBlank()) { "Enter your email and password." }
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val rawSession = parseTokenResponse(
            JSONObject(request("/auth/v1/token?grant_type=password", "POST", body = body))
        )
        return loadAuthorizedAccess(rawSession)
    }

    fun restoreOrRefresh(store: EncryptedSessionStore): Pair<SupabaseSession?, Boolean> {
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
            val verified = loadAuthorizedAccess(session)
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
        runCatching { request("/auth/v1/logout", "POST", accessToken) }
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

    val direction = if (appLanguage == AppLanguage.ENGLISH) {
        androidx.compose.ui.unit.LayoutDirection.Ltr
    } else {
        androidx.compose.ui.unit.LayoutDirection.Rtl
    }

    LaunchedEffect(Unit) {
        val restored = withContext(Dispatchers.IO) {
            runCatching { SupabaseMultiRoleAuth.restoreOrRefresh(store) }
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

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides direction,
        LocalAppLanguage provides appLanguage
    ) {
        val activeSession = session
        if (activeSession != null) {
            Column(Modifier.fillMaxSize()) {
                if (offlineMode || activeSession.isReadOnly) {
                    val bg = if (activeSession.isReadOnly) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
                    val fg = if (activeSession.isReadOnly) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val label = if (activeSession.isReadOnly) {
                            L("Read-only plan: renew subscription to sync new changes.")
                        } else {
                            L("Offline mode · Using verified encrypted session")
                        }
                        Text(label, style = MaterialTheme.typography.labelMedium, color = fg)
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

        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 20.dp)
                ) {
                    listOf(
                        AppLanguage.ENGLISH to "EN",
                        AppLanguage.KURDISH to "کوردی",
                        AppLanguage.ARABIC to "عربي"
                    ).forEach { (choice, label) ->
                        val selected = appLanguage == choice
                        TextButton(
                            onClick = {
                                appLanguage = choice
                                CurrentAppLanguage.save(context, choice)
                            }
                        ) {
                            Text(
                                label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    L("DentalClinics"),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    L("Owner, Manager & Dentist Sign-In"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                if (checkingSession || busy) {
                    CircularProgressIndicator()
                } else {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; errorMessage = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(L("Email address")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; errorMessage = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(L("Password")) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(L(if (showPassword) "Hide" else "Show"))
                            }
                        }
                    )
                    Spacer(Modifier.height(16.dp))
                    errorMessage?.let {
                        Text(L(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                    }
                    Button(
                        onClick = {
                            busy = true
                            errorMessage = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching { SupabaseMultiRoleAuth.signIn(email, password) }
                                }
                                result.onSuccess { verified ->
                                    store.save(verified)
                                    session = verified
                                    offlineMode = false
                                    ActiveCloudSession.current = verified
                                    password = ""
                                }.onFailure {
                                    errorMessage = it.localizedMessage ?: "Sign-in failed. Check your connection and credentials."
                                }
                                busy = false
                            }
                        },
                        enabled = email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(L("Sign in securely")) }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    L("Offline-ready clinic workspace synced with your DentalClinics web portal. Public registration is disabled."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
