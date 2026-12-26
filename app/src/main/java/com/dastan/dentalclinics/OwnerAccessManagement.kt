package com.dastan.dentalclinics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
import java.nio.charset.StandardCharsets

private data class OwnerClinicAccessRow(
    val clinicId: String,
    val clinicName: String,
    val status: String,
    val accessType: String,
    val trialEndsAt: String,
    val accessEndsAt: String,
    val accessNote: String,
    val platformExempt: Boolean
)

private object OwnerClinicAccessApi {
    private fun request(session: SupabaseSession, path: String, method: String, body: JSONObject? = null): String {
        val connection = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching {
                    val json = JSONObject(response)
                    json.optString("message").ifBlank { json.optString("details").ifBlank { json.optString("hint") } }
                }.getOrDefault("").ifBlank { "Owner access request failed (HTTP $code)." }
                throw IllegalStateException(message)
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    fun fetch(session: SupabaseSession): List<OwnerClinicAccessRow> {
        check(session.isOwner) { "Only the platform owner can manage special access." }
        val clinics = JSONArray(request(
            session,
            "/rest/v1/clinics?select=id,name,created_at&order=created_at.asc",
            "GET"
        ))
        val subscriptions = JSONArray(request(
            session,
            "/rest/v1/clinic_subscriptions?select=clinic_id,status,access_type,trial_ends_at,access_ends_at,platform_exempt",
            "GET"
        ))
        val notes = JSONArray(request(
            session,
            "/rest/v1/clinic_access_notes?select=clinic_id,note",
            "GET"
        ))
        val noteByClinic = buildMap<String, String> {
            for (i in 0 until notes.length()) {
                val row = notes.optJSONObject(i) ?: continue
                put(row.optString("clinic_id"), row.optString("note"))
            }
        }
        val byClinic = buildMap<String, JSONObject> {
            for (i in 0 until subscriptions.length()) {
                val row = subscriptions.optJSONObject(i) ?: continue
                put(row.optString("clinic_id"), row)
            }
        }
        return buildList {
            for (i in 0 until clinics.length()) {
                val clinic = clinics.optJSONObject(i) ?: continue
                val id = clinic.optString("id")
                val sub = byClinic[id]
                add(
                    OwnerClinicAccessRow(
                        clinicId = id,
                        clinicName = clinic.optString("name", "Clinic"),
                        status = sub?.optString("status", "TRIALING") ?: "TRIALING",
                        accessType = sub?.optString("access_type", "STANDARD_TRIAL") ?: "STANDARD_TRIAL",
                        trialEndsAt = sub?.optString("trial_ends_at").orEmpty(),
                        accessEndsAt = sub?.optString("access_ends_at").orEmpty(),
                        accessNote = noteByClinic[id].orEmpty(),
                        platformExempt = sub?.optBoolean("platform_exempt", false) ?: false
                    )
                )
            }
        }
    }

    fun grant(session: SupabaseSession, clinicId: String, accessType: String, days: Int?, note: String) {
        check(session.isOwner) { "Only the platform owner can grant special access." }
        val body = JSONObject()
            .put("p_clinic_id", clinicId)
            .put("p_access_type", accessType)
            .put("p_note", note.take(500))
        if (days != null) body.put("p_duration_days", days) else body.put("p_duration_days", JSONObject.NULL)
        request(session, "/rest/v1/rpc/owner_set_clinic_access", "POST", body)
    }

    fun revoke(session: SupabaseSession, clinicId: String) {
        check(session.isOwner) { "Only the platform owner can revoke special access." }
        request(
            session,
            "/rest/v1/rpc/owner_revoke_clinic_access",
            "POST",
            JSONObject().put("p_clinic_id", clinicId)
        )
    }
}

@Composable
internal fun OwnerAccessManagementPanel(session: SupabaseSession) {
    if (!session.isOwner) return

    val scope = rememberCoroutineScope()
    var clinics by remember { mutableStateOf<List<OwnerClinicAccessRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var busyClinicId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { OwnerClinicAccessApi.fetch(session) }
            }
            result.onSuccess { clinics = it }
                .onFailure { error = it.localizedMessage ?: "Unable to load clinic access." }
            loading = false
        }
    }

    fun perform(clinicId: String, action: suspend () -> Unit) {
        busyClinicId = clinicId
        error = null
        notice = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { action() } }
            result.onSuccess {
                notice = "Clinic access updated."
                refresh()
            }.onFailure {
                error = it.localizedMessage ?: "Unable to update clinic access."
            }
            busyClinicId = null
        }
    }

    LaunchedEffect(session.userId) { refresh() }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Special Access Management", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("Platform-owner controls · customer clinics only", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = { refresh() }, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                }
            }
            Text(
                "Grant selected clinics extra time or permanent free access. Your platform-owner account remains permanently exempt.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            if (loading && clinics.isEmpty()) {
                CircularProgressIndicator()
            } else if (clinics.isEmpty()) {
                Text("No clinics found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                clinics.forEach { clinic ->
                    HorizontalDivider()
                    var days by remember(clinic.clinicId) { mutableStateOf("365") }
                    var note by remember(clinic.clinicId) { mutableStateOf(clinic.accessNote) }
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(clinic.clinicName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Access: ${clinic.accessType.replace('_', ' ')} · ${clinic.status}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        if (clinic.platformExempt) {
                            Text(
                                "Platform-owner clinic · permanently exempt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            if (clinic.accessType == "OWNER_UNLIMITED") {
                                Text("Unlimited access · no expiry", style = MaterialTheme.typography.bodySmall)
                            } else if (clinic.accessType == "OWNER_CUSTOM") {
                                Text("Special access ends: ${clinic.accessEndsAt.take(10)}", style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text("Standard 14-day trial ends: ${clinic.trialEndsAt.take(10)}", style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedTextField(
                                value = days,
                                onValueChange = { days = it.filter { ch -> ch.isDigit() }.take(5) },
                                label = { Text("Custom access days") },
                                supportingText = { Text("Example: 365 = one year; maximum 36500 days.") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = note,
                                onValueChange = { note = it.take(500) },
                                label = { Text("Private note (e.g. Family / Friend)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val count = days.toIntOrNull()
                                        if (count == null || count !in 1..36500) {
                                            error = "Enter a duration between 1 and 36500 days."
                                        } else {
                                            perform(clinic.clinicId) {
                                                OwnerClinicAccessApi.grant(session, clinic.clinicId, "CUSTOM_DAYS", count, note)
                                            }
                                        }
                                    },
                                    enabled = busyClinicId == null
                                ) { Text("Grant days") }
                                FilledTonalButton(
                                    onClick = {
                                        perform(clinic.clinicId) {
                                            OwnerClinicAccessApi.grant(session, clinic.clinicId, "UNLIMITED", null, note)
                                        }
                                    },
                                    enabled = busyClinicId == null
                                ) { Text("Unlimited") }
                            }
                            if (clinic.accessType == "OWNER_CUSTOM" || clinic.accessType == "OWNER_UNLIMITED") {
                                OutlinedButton(
                                    onClick = {
                                        perform(clinic.clinicId) { OwnerClinicAccessApi.revoke(session, clinic.clinicId) }
                                    },
                                    enabled = busyClinicId == null,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Revoke special access") }
                            }
                        }
                        if (busyClinicId == clinic.clinicId) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                                Text("Saving access…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
