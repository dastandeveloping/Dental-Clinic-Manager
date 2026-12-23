package com.dastan.dentalclinicmanager

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal data class CloudPatientRecord(
    val id: String? = null,
    val clinicId: String,
    val patientCode: String,
    val fullName: String,
    val phone: String = "",
    val secondPhone: String = "",
    val email: String = "",
    val gender: String = "",
    val address: String = "",
    val notes: String = ""
)

internal data class CloudClinicSummary(
    val clinicId: String,
    val patientCount: Int,
    val upcomingAppointmentsCount: Int,
    val subscriptionStatus: String
)

/**
 * Lightweight Supabase REST client for syncing DentalClinics Android records
 * with the same PostgreSQL tables used by the web portal (no extra Gradle deps).
 */
internal object DentalClinicsCloudSync {
    private fun execute(
        path: String,
        method: String,
        accessToken: String,
        body: String? = null,
        prefer: String? = null
    ): String {
        val conn = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            if (prefer != null) setRequestProperty("Prefer", prefer)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Cloud sync failed (HTTP $code): $text")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    fun fetchPatients(session: SupabaseSession, clinicId: String): List<CloudPatientRecord> {
        val encoded = URLEncoder.encode(clinicId, "UTF-8")
        val raw = execute(
            "/rest/v1/clinic_patients?clinic_id=eq.$encoded&archived_at=is.null&select=id,clinic_id,patient_code,full_name,phone,second_phone,email,gender,address,notes&order=created_at.desc&limit=500",
            "GET",
            session.accessToken
        )
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    CloudPatientRecord(
                        id = obj.optString("id"),
                        clinicId = obj.optString("clinic_id"),
                        patientCode = obj.optString("patient_code"),
                        fullName = obj.optString("full_name"),
                        phone = obj.optString("phone"),
                        secondPhone = obj.optString("second_phone"),
                        email = obj.optString("email"),
                        gender = obj.optString("gender"),
                        address = obj.optString("address"),
                        notes = obj.optString("notes")
                    )
                )
            }
        }
    }

    fun upsertPatient(session: SupabaseSession, patient: CloudPatientRecord) {
        val payload = JSONObject()
            .put("clinic_id", patient.clinicId)
            .put("patient_code", patient.patientCode.trim().uppercase())
            .put("full_name", patient.fullName.trim())
            .put("phone", patient.phone.trim())
            .put("second_phone", patient.secondPhone.trim())
            .put("email", patient.email.trim())
            .put("gender", patient.gender)
            .put("address", patient.address.trim())
            .put("notes", patient.notes.trim())
            .put("created_by", session.userId)
        execute(
            "/rest/v1/clinic_patients?on_conflict=clinic_id,patient_code",
            "POST",
            session.accessToken,
            body = payload.toString(),
            prefer = "resolution=merge-duplicates,return=minimal"
        )
    }

    fun fetchSummary(session: SupabaseSession, clinicId: String): CloudClinicSummary {
        val encoded = URLEncoder.encode(clinicId, "UTF-8")
        val patients = JSONArray(
            execute(
                "/rest/v1/clinic_patients?clinic_id=eq.$encoded&archived_at=is.null&select=id",
                "GET",
                session.accessToken
            )
        )
        val appts = JSONArray(
            execute(
                "/rest/v1/clinic_appointments?clinic_id=eq.$encoded&deleted_at=is.null&status=in.(SCHEDULED,CONFIRMED)&select=id",
                "GET",
                session.accessToken
            )
        )
        val subStatus = runCatching {
            val subs = JSONArray(
                execute(
                    "/rest/v1/clinic_subscriptions?clinic_id=eq.$encoded&select=status",
                    "GET",
                    session.accessToken
                )
            )
            if (subs.length() > 0) subs.getJSONObject(0).optString("status", "TRIALING") else "TRIALING"
        }.getOrDefault("TRIALING")

        return CloudClinicSummary(
            clinicId = clinicId,
            patientCount = patients.length(),
            upcomingAppointmentsCount = appts.length(),
            subscriptionStatus = subStatus
        )
    }
}
