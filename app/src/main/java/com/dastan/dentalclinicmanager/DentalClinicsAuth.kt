package com.dastan.dentalclinicmanager

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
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

private data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val expiresAtSeconds: Long
)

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
        val plain = JSONObject().apply {
            put("access", session.accessToken)
            put("refresh", session.refreshToken)
            put("user", session.userId)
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
            SupabaseSession(
                accessToken = json.getString("access"),
                refreshToken = json.getString("refresh"),
                userId = json.getString("user"),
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

private object SupabaseOwnerAuth {
    private fun request(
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
                }.getOrDefault("")
                throw IllegalStateException(message.ifBlank { "Supabase request failed (HTTP $status)." })
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun parseSession(json: JSONObject, fallbackUserId: String? = null): SupabaseSession {
        val userId = json.optJSONObject("user")?.optString("id").orEmpty().ifBlank {
            fallbackUserId ?: throw IllegalStateException("Supabase did not return the account identity.")
        }
        val expiresIn = json.optLong("expires_in", 3600L)
        val expiresAt = json.optLong("expires_at", System.currentTimeMillis() / 1000L + expiresIn)
        return SupabaseSession(
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            userId = userId,
            expiresAtSeconds = expiresAt
        )
    }

    private fun verifyOwner(session: SupabaseSession): SupabaseSession {
        val user = JSONObject(request("/auth/v1/user", "GET", session.accessToken))
        val authenticatedId = user.optString("id")
        if (authenticatedId.isBlank() || !authenticatedId.equals(session.userId, ignoreCase = true)) {
            throw IllegalStateException("The Supabase session identity could not be verified.")
        }
        val encodedId = URLEncoder.encode(authenticatedId, "UTF-8")
        val rows = JSONArray(
            request(
                "/rest/v1/app_owners?user_id=eq.$encodedId&select=user_id",
                "GET",
                session.accessToken
            )
        )
        if (rows.length() == 0) {
            throw IllegalStateException("This account is not authorized as the DentalClinics Application Owner.")
        }
        return session
    }

    fun signIn(email: String, password: String): SupabaseSession {
        require(email.isNotBlank() && password.isNotBlank()) { "Enter your email and password." }
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val session = parseSession(
            JSONObject(request("/auth/v1/token?grant_type=password", "POST", body = body))
        )
        return try {
            verifyOwner(session)
        } catch (error: Exception) {
            throw error
        }
    }

    fun restoreOrRefresh(store: EncryptedSessionStore): SupabaseSession? {
        var session = store.read() ?: return null
        if (session.expiresAtSeconds <= System.currentTimeMillis() / 1000L + 90L) {
            val body = JSONObject().put("refresh_token", session.refreshToken)
            session = parseSession(
                JSONObject(request("/auth/v1/token?grant_type=refresh_token", "POST", body = body)),
                session.userId
            )
        }
        session = verifyOwner(session)
        store.save(session)
        return session
    }
}

@Composable
internal fun ClinicApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { EncryptedSessionStore(context) }
    val scope = rememberCoroutineScope()
    var authenticated by remember { mutableStateOf(false) }
    var checkingSession by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val restored = withContext(Dispatchers.IO) {
            runCatching { SupabaseOwnerAuth.restoreOrRefresh(store) }
        }
        restored.onSuccess { authenticated = it != null }
            .onFailure {
                store.clear()
                errorMessage = it.localizedMessage ?: "Your session expired. Please sign in again."
            }
        checkingSession = false
    }

    if (authenticated) {
        ClinicAppContent(
            onLogout = {
                store.clear()
                authenticated = false
                password = ""
                errorMessage = null
            }
        )
        return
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
            Text(
                "DentalClinics",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text("Application Owner sign-in", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(24.dp))
            if (checkingSession || busy) {
                CircularProgressIndicator()
            } else {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMessage = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Email address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMessage = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Spacer(Modifier.height(16.dp))
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                }
                Button(
                    onClick = {
                        busy = true
                        errorMessage = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { SupabaseOwnerAuth.signIn(email, password) }
                            }
                            result.onSuccess {
                                store.save(it)
                                authenticated = true
                                password = ""
                            }.onFailure {
                                errorMessage = it.localizedMessage ?: "Sign-in failed. Check your connection and credentials."
                            }
                            busy = false
                        }
                    },
                    enabled = email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Sign in securely") }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Access is restricted to accounts authorized by the application owner. Public registration is disabled.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
