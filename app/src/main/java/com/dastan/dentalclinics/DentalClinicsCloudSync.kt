package com.dastan.dentalclinics

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class CloudPatientRecord(
    val id: String? = null,
    val clinicId: String,
    val patientCode: String,
    val fullName: String,
    val dateOfBirth: String = "",
    val phone: String = "",
    val secondPhone: String = "",
    val email: String = "",
    val gender: String = "",
    val address: String = "",
    val notes: String = "",
    val assignedDentistId: String = ""
)

internal data class CloudAppointmentRecord(
    val id: String? = null,
    val clinicId: String,
    val patientId: String? = null,
    val patientName: String,
    val title: String,
    val startsAtIso: String,
    val durationMinutes: Int = 30,
    val status: String = "SCHEDULED",
    val notes: String = ""
)

internal data class CloudInvoiceRecord(
    val id: String? = null,
    val clinicId: String,
    val patientId: String? = null,
    val patientName: String,
    val description: String,
    val currency: String = "IQD",
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val status: String = "UNPAID",
    val notes: String = "",
    val issuedAtIso: String
)

internal data class CloudClinicSummary(
    val clinicId: String,
    val patientCount: Int,
    val upcomingAppointmentsCount: Int,
    val subscriptionStatus: String
)

internal data class CloudSyncResult(
    val patientsSent: Int,
    val patientsAdded: Int,
    val patientsUpdated: Int,
    val appointmentsSent: Int,
    val appointmentsAdded: Int,
    val invoicesSent: Int,
    val invoicesAdded: Int
)

/**
 * Lightweight, low-egress Supabase REST client for syncing text-only
 * DentalClinics records (patients, appointments, invoices).
 * Patient photos and videos stay local / in Google Drive backups so the
 * Supabase Free tier remains $0/month.
 */
internal object DentalClinicsCloudSync {
    private val isoUtcFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun normalizeGenderForCloud(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "MALE", "M" -> "MALE"
        "FEMALE", "F" -> "FEMALE"
        "OTHER" -> "OTHER"
        else -> ""
    }

    fun formatGenderForLocal(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "MALE" -> "Male"
        "FEMALE" -> "Female"
        "OTHER" -> "Other"
        else -> ""
    }

    fun normalizeIsoDateOrNull(raw: String): String? {
        val trimmed = raw.trim()
        return if (trimmed.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) trimmed else null
    }

    fun localDateTimeToIso(date: String, time: String): String {
        val cleanDate = date.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
            ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val rawTime = time.trim()
        val hhmm = when {
            rawTime.matches(Regex("\\d{2}:\\d{2}")) -> "$rawTime:00"
            rawTime.matches(Regex("\\d{1}:\\d{2}")) -> "0$rawTime:00"
            rawTime.matches(Regex("\\d{2}:\\d{2}:\\d{2}")) -> rawTime
            else -> "09:00:00"
        }
        return "${cleanDate}T${hhmm}Z"
    }

    fun isoToLocalDateAndTime(iso: String): Pair<String, String> {
        val clean = iso.trim()
        val date = if (clean.length >= 10) clean.substring(0, 10) else ""
        val time = if (clean.length >= 16 && clean[10] == 'T') clean.substring(11, 16) else "09:00"
        return date to time
    }

    fun normalizeAppointmentStatusForCloud(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "CONFIRMED" -> "CONFIRMED"
        "COMPLETED", "DONE" -> "COMPLETED"
        "CANCELLED", "CANCELED" -> "CANCELLED"
        "NO_SHOW", "NO SHOW" -> "NO_SHOW"
        else -> "SCHEDULED"
    }

    fun formatAppointmentStatusForLocal(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "CONFIRMED" -> "Confirmed"
        "COMPLETED" -> "Completed"
        "CANCELLED" -> "Cancelled"
        "NO_SHOW" -> "No Show"
        else -> "Scheduled"
    }

    private fun execute(
        path: String,
        method: String,
        accessToken: String,
        body: String? = null,
        prefer: String? = null
    ): String {
        if (!SupabaseConfig.isConfigured) {
            throw IllegalStateException("Supabase is not configured. Add SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.")
        }
        val conn = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 25000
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
                val msg = runCatching {
                    val obj = JSONObject(text)
                    obj.optString("message").ifBlank { obj.optString("error").ifBlank { obj.optString("msg") } }
                }.getOrDefault("")
                throw IllegalStateException(
                    "Cloud sync failed (HTTP $code): ${msg.ifBlank { text.take(180) }}"
                )
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    fun fetchPatients(session: SupabaseSession, clinicId: String): List<CloudPatientRecord> {
        val encoded = URLEncoder.encode(clinicId, "UTF-8")
        val raw = execute(
            "/rest/v1/clinic_patients?clinic_id=eq.$encoded&archived_at=is.null&select=id,clinic_id,patient_code,full_name,date_of_birth,phone,second_phone,email,gender,address,notes,assigned_user_id&order=updated_at.desc&limit=500",
            "GET",
            session.accessToken
        )
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    CloudPatientRecord(
                        id = obj.optString("id").takeIf { it.isNotBlank() && it != "null" },
                        clinicId = obj.optString("clinic_id"),
                        patientCode = obj.optString("patient_code"),
                        fullName = obj.optString("full_name"),
                        dateOfBirth = obj.optString("date_of_birth").takeIf { it != "null" }.orEmpty(),
                        phone = obj.optString("phone"),
                        secondPhone = obj.optString("second_phone"),
                        email = obj.optString("email"),
                        gender = obj.optString("gender"),
                        address = obj.optString("address"),
                        notes = obj.optString("notes"),
                        assignedDentistId = obj.optString("assigned_user_id").takeUnless { it == "null" }.orEmpty()
                    )
                )
            }
        }
    }

    fun upsertPatient(session: SupabaseSession, patient: CloudPatientRecord) {
        val payload = JSONObject()
            .put("clinic_id", patient.clinicId)
            .put("patient_code", patient.patientCode.trim().uppercase(Locale.US))
            .put("full_name", patient.fullName.trim().take(180))
            .put("phone", patient.phone.trim())
            .put("second_phone", patient.secondPhone.trim())
            .put("email", patient.email.trim())
            .put("gender", normalizeGenderForCloud(patient.gender))
            .put("address", patient.address.trim())
            .put("notes", patient.notes.trim())
            .put("assigned_user_id", patient.assignedDentistId.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("created_by", session.userId)
        normalizeIsoDateOrNull(patient.dateOfBirth)?.let { payload.put("date_of_birth", it) }
        execute(
            "/rest/v1/clinic_patients?on_conflict=clinic_id,patient_code",
            "POST",
            session.accessToken,
            body = payload.toString(),
            prefer = "resolution=merge-duplicates,return=minimal"
        )
    }

    fun fetchAppointments(session: SupabaseSession, clinicId: String): List<CloudAppointmentRecord> {
        val encoded = URLEncoder.encode(clinicId, "UTF-8")
        val raw = execute(
            "/rest/v1/clinic_appointments?clinic_id=eq.$encoded&deleted_at=is.null&select=id,clinic_id,patient_id,patient_name,title,starts_at,duration_minutes,status,notes&order=starts_at.desc&limit=500",
            "GET",
            session.accessToken
        )
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    CloudAppointmentRecord(
                        id = obj.optString("id").takeIf { it.isNotBlank() && it != "null" },
                        clinicId = obj.optString("clinic_id"),
                        patientId = obj.optString("patient_id").takeIf { it.isNotBlank() && it != "null" },
                        patientName = obj.optString("patient_name"),
                        title = obj.optString("title"),
                        startsAtIso = obj.optString("starts_at"),
                        durationMinutes = obj.optInt("duration_minutes", 30),
                        status = obj.optString("status", "SCHEDULED"),
                        notes = obj.optString("notes")
                    )
                )
            }
        }
    }

    fun insertAppointment(session: SupabaseSession, appt: CloudAppointmentRecord) {
        val payload = JSONObject()
            .put("clinic_id", appt.clinicId)
            .put("patient_name", appt.patientName.trim().ifBlank { "Patient" }.take(180))
            .put("title", appt.title.trim().ifBlank { "Dental visit" }.take(180))
            .put("starts_at", appt.startsAtIso)
            .put("duration_minutes", appt.durationMinutes.coerceIn(5, 480))
            .put("status", normalizeAppointmentStatusForCloud(appt.status))
            .put("notes", appt.notes.trim())
            .put("created_by", session.userId)
        if (!appt.patientId.isNullOrBlank()) payload.put("patient_id", appt.patientId)
        execute(
            "/rest/v1/clinic_appointments",
            "POST",
            session.accessToken,
            body = payload.toString(),
            prefer = "return=minimal"
        )
    }

    fun updateAppointmentStatus(session: SupabaseSession, remoteId: String, status: String) {
        val encoded = URLEncoder.encode(remoteId, "UTF-8")
        val payload = JSONObject().put("status", normalizeAppointmentStatusForCloud(status))
        execute(
            "/rest/v1/clinic_appointments?id=eq.$encoded",
            "PATCH",
            session.accessToken,
            body = payload.toString(),
            prefer = "return=minimal"
        )
    }

    fun fetchInvoices(session: SupabaseSession, clinicId: String): List<CloudInvoiceRecord> {
        val encoded = URLEncoder.encode(clinicId, "UTF-8")
        val raw = execute(
            "/rest/v1/clinic_invoices?clinic_id=eq.$encoded&deleted_at=is.null&select=id,clinic_id,patient_id,patient_name,description,currency,total_amount,paid_amount,status,notes,issued_at&order=issued_at.desc&limit=500",
            "GET",
            session.accessToken
        )
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    CloudInvoiceRecord(
                        id = obj.optString("id").takeIf { it.isNotBlank() && it != "null" },
                        clinicId = obj.optString("clinic_id"),
                        patientId = obj.optString("patient_id").takeIf { it.isNotBlank() && it != "null" },
                        patientName = obj.optString("patient_name"),
                        description = obj.optString("description"),
                        currency = obj.optString("currency", "IQD").uppercase(Locale.US),
                        totalAmount = obj.optDouble("total_amount", 0.0),
                        paidAmount = obj.optDouble("paid_amount", 0.0),
                        status = obj.optString("status", "UNPAID"),
                        notes = obj.optString("notes"),
                        issuedAtIso = obj.optString("issued_at")
                    )
                )
            }
        }
    }

    fun insertInvoice(session: SupabaseSession, invoice: CloudInvoiceRecord) {
        val safeCurrency = if (invoice.currency.equals("USD", true)) "USD" else "IQD"
        val total = invoice.totalAmount.coerceAtLeast(0.0)
        val paid = invoice.paidAmount.coerceIn(0.0, total)
        val status = when {
            total > 0.0 && paid >= total -> "PAID"
            paid > 0.0 -> "PARTIAL"
            else -> "UNPAID"
        }
        val payload = JSONObject()
            .put("clinic_id", invoice.clinicId)
            .put("patient_name", invoice.patientName.trim().ifBlank { "Patient" }.take(180))
            .put("description", invoice.description.trim().ifBlank { "Dental service" }.take(240))
            .put("currency", safeCurrency)
            .put("total_amount", total)
            .put("paid_amount", paid)
            .put("status", status)
            .put("notes", invoice.notes.trim())
            .put("issued_at", invoice.issuedAtIso.ifBlank { isoUtcFormat.format(Date()) })
            .put("created_by", session.userId)
        if (!invoice.patientId.isNullOrBlank()) payload.put("patient_id", invoice.patientId)
        execute(
            "/rest/v1/clinic_invoices",
            "POST",
            session.accessToken,
            body = payload.toString(),
            prefer = "return=minimal"
        )
    }

    fun updateInvoiceAmounts(session: SupabaseSession, remoteId: String, totalAmount: Double, paidAmount: Double) {
        val encoded = URLEncoder.encode(remoteId, "UTF-8")
        val total = totalAmount.coerceAtLeast(0.0)
        val paid = paidAmount.coerceIn(0.0, total)
        val status = when {
            total > 0.0 && paid >= total -> "PAID"
            paid > 0.0 -> "PARTIAL"
            else -> "UNPAID"
        }
        val payload = JSONObject()
            .put("total_amount", total)
            .put("paid_amount", paid)
            .put("status", status)
        execute(
            "/rest/v1/clinic_invoices?id=eq.$encoded",
            "PATCH",
            session.accessToken,
            body = payload.toString(),
            prefer = "return=minimal"
        )
    }

    /**
     * Full text-only bidirectional sync for the active clinic:
     * Patients, Appointments, and Invoices.
     * Avoids duplicates by matching on patient_code, appointment signature, and invoice number/signature.
     */
    suspend fun syncAllForClinic(
        context: Context,
        session: SupabaseSession,
        clinicId: String,
        dao: ClinicDao,
        uploadLocalChanges: Boolean = true
    ): CloudSyncResult {
        // 1. Patients
        val localPatients = dao.allPatientsList()
        var patientsSent = 0
        if (uploadLocalChanges) localPatients.filter { !it.archived }.forEach { p ->
            upsertPatient(
                session,
                CloudPatientRecord(
                    clinicId = clinicId,
                    patientCode = p.code,
                    fullName = p.name,
                    dateOfBirth = p.dateOfBirth,
                    phone = p.phone,
                    secondPhone = p.phone2,
                    gender = p.gender,
                    notes = p.notes,
                    assignedDentistId = p.assignedDentistId
                )
            )
            patientsSent++
        }
        val remotePatients = fetchPatients(session, clinicId)
        val localByCode = localPatients.associateBy { it.code.uppercase(Locale.US) }.toMutableMap()
        val remotePatientIdByCode = mutableMapOf<String, String>()
        val remotePatientIdByName = mutableMapOf<String, String>()
        var patientsAdded = 0
        var patientsUpdated = 0

        remotePatients.forEach { r ->
            val code = r.patientCode.trim().uppercase(Locale.US)
            if (!r.id.isNullOrBlank()) {
                if (code.isNotBlank()) remotePatientIdByCode[code] = r.id
                if (r.fullName.isNotBlank()) remotePatientIdByName[r.fullName.trim().lowercase(Locale.US)] = r.id
            }
            if (code.isBlank() || r.fullName.isBlank()) return@forEach
            val existing = localByCode[code]
            if (existing == null) {
                dao.addPatient(
                    Patient(
                        code = code,
                        name = r.fullName.trim(),
                        dateOfBirth = r.dateOfBirth,
                        phone = r.phone.trim(),
                        phone2 = r.secondPhone.trim(),
                        gender = formatGenderForLocal(r.gender),
                        notes = r.notes.trim(),
                        assignedDentistId = r.assignedDentistId
                    )
                )
                patientsAdded++
            } else {
                val mergedDob = existing.dateOfBirth.ifBlank { r.dateOfBirth }
                val mergedPhone = existing.phone.ifBlank { r.phone.trim() }
                val mergedPhone2 = existing.phone2.ifBlank { r.secondPhone.trim() }
                val mergedGender = existing.gender.ifBlank { formatGenderForLocal(r.gender) }
                val mergedNotes = existing.notes.ifBlank { r.notes.trim() }
                val mergedAssignedDentistId = existing.assignedDentistId.ifBlank { r.assignedDentistId }
                if (
                    mergedDob != existing.dateOfBirth ||
                    mergedPhone != existing.phone ||
                    mergedPhone2 != existing.phone2 ||
                    mergedGender != existing.gender ||
                    mergedNotes != existing.notes ||
                    mergedAssignedDentistId != existing.assignedDentistId
                ) {
                    dao.updatePatient(
                        existing.copy(
                            dateOfBirth = mergedDob,
                            phone = mergedPhone,
                            phone2 = mergedPhone2,
                            gender = mergedGender,
                            notes = mergedNotes,
                            assignedDentistId = mergedAssignedDentistId,
                            lastModified = System.currentTimeMillis()
                        )
                    )
                    patientsUpdated++
                }
            }
        }

        // 2. Appointments (keyed by patientName + startsAtDate + startsAtTime + title)
        val localAppointments = dao.allAppointmentsList()
        val remoteAppointments = fetchAppointments(session, clinicId)
        val remoteApptByKey = mutableMapOf<String, CloudAppointmentRecord>()
        remoteAppointments.forEach { r ->
            val (d, t) = isoToLocalDateAndTime(r.startsAtIso)
            val key = "${r.patientName.trim().lowercase(Locale.US)}|$d|$t|${r.title.trim().lowercase(Locale.US)}"
            remoteApptByKey[key] = r
        }
        var appointmentsSent = 0
        if (uploadLocalChanges) localAppointments.forEach { a ->
            val title = a.reason.ifBlank { "Dental visit" }
            val key = "${a.patientName.trim().lowercase(Locale.US)}|${a.date.trim()}|${a.time.trim()}|${title.trim().lowercase(Locale.US)}"
            val existingRemote = remoteApptByKey[key]
            if (existingRemote == null) {
                val noteParts = listOfNotNull(
                    a.patientCode.takeIf { it.isNotBlank() }?.let { "Code: $it" },
                    a.performedToday.takeIf { it.isNotBlank() }?.let { "Done: $it" },
                    a.nextVisitPlan.takeIf { it.isNotBlank() }?.let { "Next: $it" }
                ).joinToString(" | ")
                insertAppointment(
                    session,
                    CloudAppointmentRecord(
                        clinicId = clinicId,
                        patientId = remotePatientIdByCode[a.patientCode.uppercase(Locale.US)]
                            ?: remotePatientIdByName[a.patientName.trim().lowercase(Locale.US)],
                        patientName = a.patientName,
                        title = title,
                        startsAtIso = localDateTimeToIso(a.date, a.time),
                        status = a.status,
                        notes = noteParts
                    )
                )
                appointmentsSent++
            } else if (!existingRemote.id.isNullOrBlank()) {
                val localStatusCloud = normalizeAppointmentStatusForCloud(a.status)
                if (localStatusCloud == "COMPLETED" && existingRemote.status != "COMPLETED") {
                    updateAppointmentStatus(session, existingRemote.id, localStatusCloud)
                    appointmentsSent++
                }
            }
        }
        val localApptKeys = localAppointments.mapTo(mutableSetOf()) { a ->
            val title = a.reason.ifBlank { "Dental visit" }
            "${a.patientName.trim().lowercase(Locale.US)}|${a.date.trim()}|${a.time.trim()}|${title.trim().lowercase(Locale.US)}"
        }
        var appointmentsAdded = 0
        remoteAppointments.forEach { r ->
            val (d, t) = isoToLocalDateAndTime(r.startsAtIso)
            val key = "${r.patientName.trim().lowercase(Locale.US)}|$d|$t|${r.title.trim().lowercase(Locale.US)}"
            if (key !in localApptKeys) {
                val matchedCode = localByCode.values.firstOrNull {
                    it.name.equals(r.patientName.trim(), ignoreCase = true)
                }?.code.orEmpty()
                dao.addAppointment(
                    Appointment(
                        patientName = r.patientName.trim(),
                        patientCode = matchedCode,
                        date = d,
                        time = t,
                        reason = r.title.trim(),
                        status = formatAppointmentStatusForLocal(r.status)
                    )
                )
                appointmentsAdded++
            }
        }

        // 3. Invoices (keyed by invoiceNumber marker inside notes: [REF:INV-...])
        val localInvoices = dao.allInvoicesList()
        val localLineItems = dao.allInvoiceLineItemsList()
        val localDiscounts = dao.allInvoiceDiscountsList()
        val localPayments = dao.allPaymentsList()
        val remoteInvoices = fetchInvoices(session, clinicId)
        val remoteByRef = mutableMapOf<String, CloudInvoiceRecord>()
        remoteInvoices.forEach { r ->
            val match = Regex("\\[REF:([^\\]]+)\\]").find(r.notes)
            val ref = match?.groupValues?.getOrNull(1)?.trim()
                ?: "${r.patientName.trim().lowercase(Locale.US)}|${r.description.trim().lowercase(Locale.US)}|${r.issuedAtIso.take(10)}"
            remoteByRef[ref] = r
        }
        var invoicesSent = 0
        if (uploadLocalChanges) localInvoices.forEach { inv ->
            val totals = invoiceTotalsByCurrency(inv.id, localLineItems, localDiscounts)
            val primaryCurrency = if (inv.currency.equals("USD", true)) "USD" else "IQD"
            val total = totals[primaryCurrency] ?: (inv.totalAmount.toDoubleOrNull() ?: 0.0)
            val paid = localPayments.filter { it.invoiceId == inv.id && it.currency.equals(primaryCurrency, true) }
                .sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
            val existingRemote = remoteByRef[inv.invoiceNumber]
            if (existingRemote == null) {
                val noteWithRef = listOfNotNull(
                    "[REF:${inv.invoiceNumber}]",
                    inv.patientCode.takeIf { it.isNotBlank() }?.let { "Code: $it" },
                    inv.note.takeIf { it.isNotBlank() }
                ).joinToString(" ")
                insertInvoice(
                    session,
                    CloudInvoiceRecord(
                        clinicId = clinicId,
                        patientId = remotePatientIdByCode[inv.patientCode.uppercase(Locale.US)]
                            ?: remotePatientIdByName[inv.patientName.trim().lowercase(Locale.US)],
                        patientName = inv.patientName,
                        description = inv.serviceDescription.ifBlank { "Dental service" },
                        currency = primaryCurrency,
                        totalAmount = total,
                        paidAmount = paid,
                        notes = noteWithRef,
                        issuedAtIso = localDateTimeToIso(inv.date, "12:00")
                    )
                )
                invoicesSent++
            } else if (!existingRemote.id.isNullOrBlank()) {
                val clampedPaid = paid.coerceIn(0.0, total.coerceAtLeast(0.0))
                if (kotlin.math.abs(existingRemote.paidAmount - clampedPaid) > 0.01 ||
                    kotlin.math.abs(existingRemote.totalAmount - total) > 0.01
                ) {
                    updateInvoiceAmounts(session, existingRemote.id, total, clampedPaid)
                    invoicesSent++
                }
            }
        }
        val localInvoiceNumbers = localInvoices.mapTo(mutableSetOf()) { it.invoiceNumber }
        var invoicesAdded = 0
        remoteInvoices.forEach { r ->
            val ref = Regex("\\[REF:([^\\]]+)\\]").find(r.notes)?.groupValues?.getOrNull(1)?.trim()
                ?: "CLOUD-${r.id?.take(8) ?: r.issuedAtIso.take(10)}"
            if (ref !in localInvoiceNumbers) {
                val matchedCode = localByCode.values.firstOrNull {
                    it.name.equals(r.patientName.trim(), ignoreCase = true)
                }?.code.orEmpty()
                val date = isoToLocalDateAndTime(r.issuedAtIso).first
                val cleanNote = r.notes.replace(Regex("\\[REF:[^\\]]+\\]\\s*"), "").trim()
                val lineItem = InvoiceLineItem(
                    invoiceId = 0,
                    serviceName = r.description.ifBlank { "Dental service" },
                    serviceDate = date,
                    status = if (r.status == "PAID") "Completed" else "Planned",
                    price = "%.2f".format(Locale.US, r.totalAmount),
                    currency = if (r.currency.equals("USD", true)) "USD" else "IQD"
                )
                dao.createInvoiceWithLineItems(
                    invoice = Invoice(
                        invoiceNumber = ref,
                        patientName = r.patientName.trim(),
                        patientCode = matchedCode,
                        serviceDescription = r.description.ifBlank { "Dental service" },
                        totalAmount = "%.2f".format(Locale.US, r.totalAmount),
                        currency = if (r.currency.equals("USD", true)) "USD" else "IQD",
                        date = date,
                        note = cleanNote
                    ),
                    items = listOf(lineItem),
                    discounts = emptyList()
                )
                invoicesAdded++
            }
        }

        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val nowStamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        prefs.edit().putString("last_cloud_sync_$clinicId", nowStamp).apply()

        return CloudSyncResult(
            patientsSent = patientsSent,
            patientsAdded = patientsAdded,
            patientsUpdated = patientsUpdated,
            appointmentsSent = appointmentsSent,
            appointmentsAdded = appointmentsAdded,
            invoicesSent = invoicesSent,
            invoicesAdded = invoicesAdded
        )
    }

    fun getLastSyncStamp(context: Context, clinicId: String): String? {
        return context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .getString("last_cloud_sync_$clinicId", null)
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
