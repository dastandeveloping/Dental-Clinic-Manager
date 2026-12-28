package com.dastan.dentalclinics

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ClinicBackupPreview(
    val exportedAt: String,
    val clinicName: String,
    val patientsCount: Int,
    val appointmentsCount: Int,
    val invoicesCount: Int,
    val paymentsCount: Int,
    val treatmentsCount: Int,
    val odontogramCount: Int,
    val rawJson: String
)

internal data class ClinicRestoreSummary(
    val patientsAdded: Int,
    val appointmentsAdded: Int,
    val invoicesAdded: Int,
    val paymentsAdded: Int,
    val servicesAdded: Int,
    val treatmentsAdded: Int,
    val odontogramAdded: Int
)

/**
 * $0/month full clinic backup & restore using Android's zero-permission
 * Storage Access Framework (works natively with Google Drive, Files, etc.).
 * Keeps photos/videos separate (Media ZIP export) so backups stay tiny and fast.
 */
internal object ClinicBackupManager {
    private const val BACKUP_FORMAT_VERSION = 1

    fun suggestedFileName(clinicName: String): String {
        val safeClinic = clinicName.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifBlank { "Clinic" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "DentalClinics-$safeClinic-Backup-$stamp.json"
    }

    suspend fun exportToJsonString(
        dao: ClinicDao,
        clinicName: String
    ): ClinicBackupPreview {
        val patients = dao.allPatientsList()
        val appointments = dao.allAppointmentsList()
        val invoices = dao.allInvoicesList()
        val lineItems = dao.allInvoiceLineItemsList()
        val discounts = dao.allInvoiceDiscountsList()
        val payments = dao.allPaymentsList()
        val services = dao.allInvoiceServicesList()
        val treatments = dao.allTreatmentsList()
        val odontogram = dao.allOdontogramEntriesList()
        val rates = dao.allDailyExchangeRatesList()
        val exportedAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        val lineItemsByInvoice = lineItems.groupBy { it.invoiceId }
        val discountsByInvoice = discounts.groupBy { it.invoiceId }

        val root = JSONObject().apply {
            put("app", "DentalClinics")
            put("formatVersion", BACKUP_FORMAT_VERSION)
            put("clinicName", clinicName)
            put("exportedAt", exportedAt)
            put("patients", JSONArray().apply {
                patients.forEach { p ->
                    put(
                        JSONObject()
                            .put("code", p.code)
                            .put("name", p.name)
                            .put("phone", p.phone)
                            .put("age", p.age)
                            .put("dateOfBirth", p.dateOfBirth)
                            .put("gender", p.gender)
                            .put("preferredLanguage", p.preferredLanguage)
                            .put("phone2", p.phone2)
                            .put("specialty", p.specialty)
                            .put("medicalHistory", p.medicalHistory)
                            .put("notes", p.notes)
                            .put("archived", p.archived)
                            .put("lastModified", p.lastModified)
                    )
                }
            })
            put("appointments", JSONArray().apply {
                appointments.forEach { a ->
                    put(
                        JSONObject()
                            .put("patientName", a.patientName)
                            .put("patientCode", a.patientCode)
                            .put("date", a.date)
                            .put("time", a.time)
                            .put("reason", a.reason)
                            .put("status", a.status)
                            .put("performedToday", a.performedToday)
                            .put("nextVisitPlan", a.nextVisitPlan)
                            .put("seen", a.seen)
                            .put("reminderPaid", a.reminderPaid)
                    )
                }
            })
            put("invoices", JSONArray().apply {
                invoices.forEach { inv ->
                    put(
                        JSONObject()
                            .put("invoiceNumber", inv.invoiceNumber)
                            .put("patientName", inv.patientName)
                            .put("patientCode", inv.patientCode)
                            .put("serviceDescription", inv.serviceDescription)
                            .put("totalAmount", inv.totalAmount)
                            .put("currency", inv.currency)
                            .put("date", inv.date)
                            .put("note", inv.note)
                            .put("finalized", inv.finalized)
                            .put("locked", inv.locked)
                            .put("lineItems", JSONArray().apply {
                                lineItemsByInvoice[inv.id].orEmpty().forEach { li ->
                                    put(
                                        JSONObject()
                                            .put("serviceName", li.serviceName)
                                            .put("serviceDate", li.serviceDate)
                                            .put("toothReference", li.toothReference)
                                            .put("status", li.status)
                                            .put("price", li.price)
                                            .put("currency", li.currency)
                                            .put("discountType", li.discountType)
                                            .put("discountValue", li.discountValue)
                                    )
                                }
                            })
                            .put("discounts", JSONArray().apply {
                                discountsByInvoice[inv.id].orEmpty().forEach { d ->
                                    put(
                                        JSONObject()
                                            .put("currency", d.currency)
                                            .put("discountType", d.discountType)
                                            .put("discountValue", d.discountValue)
                                    )
                                }
                            })
                    )
                }
            })
            put("payments", JSONArray().apply {
                val invoiceNumberById = invoices.associate { it.id to it.invoiceNumber }
                payments.forEach { pay ->
                    put(
                        JSONObject()
                            .put("patientName", pay.patientName)
                            .put("amount", pay.amount)
                            .put("currency", pay.currency)
                            .put("date", pay.date)
                            .put("note", pay.note)
                            .put("invoiceNumber", pay.invoiceId?.let { invoiceNumberById[it] }.orEmpty())
                            .put("receiptNumber", pay.receiptNumber)
                    )
                }
            })
            put("invoiceServices", JSONArray().apply {
                services.forEach { s ->
                    put(
                        JSONObject()
                            .put("name", s.name)
                            .put("standardPrice", s.standardPrice)
                            .put("currency", s.currency)
                            .put("active", s.active)
                    )
                }
            })
            put("treatments", JSONArray().apply {
                treatments.forEach { t ->
                    put(
                        JSONObject()
                            .put("patientName", t.patientName)
                            .put("title", t.title)
                            .put("details", t.details)
                            .put("status", t.status)
                    )
                }
            })
            put("odontogram", JSONArray().apply {
                odontogram.forEach { o ->
                    put(
                        JSONObject()
                            .put("patientCode", o.patientCode)
                            .put("toothNumber", o.toothNumber)
                            .put("surface", o.surface)
                            .put("condition", o.condition)
                            .put("updatedAt", o.updatedAt)
                    )
                }
            })
            put("exchangeRates", JSONArray().apply {
                rates.forEach { r ->
                    put(
                        JSONObject()
                            .put("date", r.date)
                            .put("currency", r.currency)
                            .put("rateToIqd", r.rateToIqd)
                    )
                }
            })
        }

        val jsonText = root.toString(2)
        return ClinicBackupPreview(
            exportedAt = exportedAt,
            clinicName = clinicName,
            patientsCount = patients.size,
            appointmentsCount = appointments.size,
            invoicesCount = invoices.size,
            paymentsCount = payments.size,
            treatmentsCount = treatments.size,
            odontogramCount = odontogram.size,
            rawJson = jsonText
        )
    }

    suspend fun exportToUri(
        context: Context,
        dao: ClinicDao,
        destination: Uri,
        clinicName: String,
        clinicId: String? = null
    ): ClinicBackupPreview {
        val preview = exportToJsonString(dao, clinicName)
        val out = context.contentResolver.openOutputStream(destination, "w")
            ?: error("Unable to open the selected backup location.")
        out.use { it.write(preview.rawJson.toByteArray(Charsets.UTF_8)) }

        saveLastBackupStamp(context, clinicId, preview.exportedAt)
        return preview
    }

    fun readPreviewFromJson(raw: String): ClinicBackupPreview {
        val root = JSONObject(raw.trim())
        require(root.has("patients") || root.has("appointments") || root.has("invoices")) {
            "This file does not look like a DentalClinics backup."
        }
        return ClinicBackupPreview(
            exportedAt = root.optString("exportedAt", "Unknown date"),
            clinicName = root.optString("clinicName", "Clinic"),
            patientsCount = root.optJSONArray("patients")?.length() ?: 0,
            appointmentsCount = root.optJSONArray("appointments")?.length() ?: 0,
            invoicesCount = root.optJSONArray("invoices")?.length() ?: 0,
            paymentsCount = root.optJSONArray("payments")?.length() ?: 0,
            treatmentsCount = root.optJSONArray("treatments")?.length() ?: 0,
            odontogramCount = root.optJSONArray("odontogram")?.length() ?: 0,
            rawJson = raw
        )
    }

    fun readPreview(context: Context, source: Uri): ClinicBackupPreview {
        val raw = context.contentResolver.openInputStream(source)?.bufferedReader()?.use { it.readText() }
            ?: error("Unable to read the selected backup file.")
        return readPreviewFromJson(raw)
    }

    suspend fun restoreFromPreview(dao: ClinicDao, preview: ClinicBackupPreview): ClinicRestoreSummary {
        val root = JSONObject(preview.rawJson)

        // 1. Patients (skip duplicate patient codes to protect local edits)
        val existingCodes = dao.allPatientCodes().mapTo(mutableSetOf()) { it.uppercase(Locale.US) }
        var patientsAdded = 0
        root.optJSONArray("patients")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val code = o.optString("code").trim().uppercase(Locale.US)
                val name = o.optString("name").trim()
                if (code.isBlank() || name.isBlank() || code in existingCodes) continue
                runCatching {
                    dao.addPatient(
                        Patient(
                            code = code,
                            name = name,
                            phone = o.optString("phone"),
                            age = o.optString("age"),
                            dateOfBirth = o.optString("dateOfBirth"),
                            gender = o.optString("gender"),
                            preferredLanguage = o.optString("preferredLanguage", "En"),
                            phone2 = o.optString("phone2"),
                            specialty = o.optString("specialty", "General"),
                            medicalHistory = o.optString("medicalHistory"),
                            notes = o.optString("notes"),
                            archived = o.optBoolean("archived", false),
                            lastModified = o.optLong("lastModified", System.currentTimeMillis())
                        )
                    )
                }.onSuccess {
                    existingCodes.add(code)
                    patientsAdded++
                }
            }
        }

        // 2. Appointments (deduplicate by patient + date + time + reason)
        val existingApptKeys = dao.allAppointmentsList().mapTo(mutableSetOf()) {
            "${it.patientName.trim().lowercase(Locale.US)}|${it.date}|${it.time}|${it.reason.trim().lowercase(Locale.US)}"
        }
        var appointmentsAdded = 0
        root.optJSONArray("appointments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("patientName").trim()
                val date = o.optString("date").trim()
                val time = o.optString("time").trim()
                val reason = o.optString("reason").trim()
                val key = "${name.lowercase(Locale.US)}|$date|$time|${reason.lowercase(Locale.US)}"
                if (name.isBlank() || date.isBlank() || key in existingApptKeys) continue
                runCatching {
                    dao.addAppointment(
                        Appointment(
                            patientName = name,
                            patientCode = o.optString("patientCode"),
                            date = date,
                            time = time,
                            reason = reason,
                            status = o.optString("status", "Scheduled"),
                            performedToday = o.optString("performedToday"),
                            nextVisitPlan = o.optString("nextVisitPlan"),
                            seen = o.optBoolean("seen", false),
                            reminderPaid = o.optBoolean("reminderPaid", false)
                        )
                    )
                }.onSuccess {
                    existingApptKeys.add(key)
                    appointmentsAdded++
                }
            }
        }

        // 3. Invoices + line items + discounts
        val existingInvoices = dao.allInvoicesList()
        val invoiceIdByNumber = existingInvoices.associate { it.invoiceNumber to it.id }.toMutableMap()
        var invoicesAdded = 0
        root.optJSONArray("invoices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val number = o.optString("invoiceNumber").trim()
                if (number.isBlank() || number in invoiceIdByNumber) continue
                val lineArr = o.optJSONArray("lineItems") ?: JSONArray()
                val lines = buildList {
                    for (j in 0 until lineArr.length()) {
                        val li = lineArr.optJSONObject(j) ?: continue
                        add(
                            InvoiceLineItem(
                                invoiceId = 0,
                                serviceName = li.optString("serviceName"),
                                serviceDate = li.optString("serviceDate"),
                                toothReference = li.optString("toothReference"),
                                status = li.optString("status", "Planned"),
                                price = li.optString("price", "0"),
                                currency = li.optString("currency", "IQD"),
                                discountType = li.optString("discountType", "NONE"),
                                discountValue = li.optString("discountValue", "0")
                            )
                        )
                    }
                }
                val discArr = o.optJSONArray("discounts") ?: JSONArray()
                val discounts = buildList {
                    for (j in 0 until discArr.length()) {
                        val d = discArr.optJSONObject(j) ?: continue
                        add(
                            InvoiceCurrencyDiscount(
                                invoiceId = 0,
                                currency = d.optString("currency", "IQD"),
                                discountType = d.optString("discountType", "NONE"),
                                discountValue = d.optString("discountValue", "0")
                            )
                        )
                    }
                }
                runCatching {
                    dao.createInvoiceWithLineItems(
                        invoice = Invoice(
                            invoiceNumber = number,
                            patientName = o.optString("patientName"),
                            patientCode = o.optString("patientCode"),
                            serviceDescription = o.optString("serviceDescription"),
                            totalAmount = o.optString("totalAmount", "0"),
                            currency = o.optString("currency", "IQD"),
                            date = o.optString("date"),
                            note = o.optString("note"),
                            finalized = o.optBoolean("finalized", true),
                            locked = o.optBoolean("locked", false)
                        ),
                        items = lines,
                        discounts = discounts
                    )
                }.onSuccess { newId ->
                    invoiceIdByNumber[number] = newId.toInt()
                    invoicesAdded++
                }
            }
        }

        // 4. Payments
        val existingPaymentKeys = dao.allPaymentsList().mapTo(mutableSetOf()) {
            if (it.receiptNumber.isNotBlank()) "R:${it.receiptNumber}"
            else "${it.patientName}|${it.amount}|${it.currency}|${it.date}|${it.note}"
        }
        var paymentsAdded = 0
        root.optJSONArray("payments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val receipt = o.optString("receiptNumber").trim()
                val patientName = o.optString("patientName").trim()
                val amount = o.optString("amount").trim()
                val currency = o.optString("currency", "IQD").trim()
                val date = o.optString("date").trim()
                val note = o.optString("note").trim()
                val key = if (receipt.isNotBlank()) "R:$receipt" else "$patientName|$amount|$currency|$date|$note"
                if (key in existingPaymentKeys) continue
                val invoiceNumber = o.optString("invoiceNumber").trim()
                runCatching {
                    dao.addPayment(
                        Payment(
                            patientName = patientName,
                            amount = amount,
                            currency = currency,
                            date = date,
                            note = note,
                            invoiceId = invoiceNumber.takeIf { it.isNotBlank() }?.let { invoiceIdByNumber[it] },
                            receiptNumber = receipt
                        )
                    )
                }.onSuccess {
                    existingPaymentKeys.add(key)
                    paymentsAdded++
                }
            }
        }

        // 5. Invoice Services
        val existingServices = dao.allInvoiceServicesList().mapTo(mutableSetOf()) { it.name.trim().lowercase(Locale.US) }
        var servicesAdded = 0
        root.optJSONArray("invoiceServices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name").trim()
                if (name.isBlank() || name.lowercase(Locale.US) in existingServices) continue
                runCatching {
                    dao.addInvoiceService(
                        InvoiceService(
                            name = name,
                            standardPrice = o.optString("standardPrice", "0"),
                            currency = o.optString("currency", "IQD"),
                            active = o.optBoolean("active", true)
                        )
                    )
                }.onSuccess {
                    existingServices.add(name.lowercase(Locale.US))
                    servicesAdded++
                }
            }
        }

        // 6. Treatments
        val existingTreatmentKeys = dao.allTreatmentsList().mapTo(mutableSetOf()) {
            "${it.patientName.trim().lowercase(Locale.US)}|${it.title.trim().lowercase(Locale.US)}|${it.details.trim().lowercase(Locale.US)}"
        }
        var treatmentsAdded = 0
        root.optJSONArray("treatments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val patientName = o.optString("patientName").trim()
                val title = o.optString("title").trim()
                val details = o.optString("details").trim()
                val key = "${patientName.lowercase(Locale.US)}|${title.lowercase(Locale.US)}|${details.lowercase(Locale.US)}"
                if (title.isBlank() || key in existingTreatmentKeys) continue
                runCatching {
                    dao.addTreatment(
                        Treatment(
                            patientName = patientName,
                            title = title,
                            details = details,
                            status = o.optString("status", "Planned")
                        )
                    )
                }.onSuccess {
                    existingTreatmentKeys.add(key)
                    treatmentsAdded++
                }
            }
        }

        // 7. Odontogram entries
        val existingOdontoKeys = dao.allOdontogramEntriesList().mapTo(mutableSetOf()) {
            "${it.patientCode.uppercase(Locale.US)}|${it.toothNumber}|${it.surface}"
        }
        var odontogramAdded = 0
        root.optJSONArray("odontogram")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val code = o.optString("patientCode").trim().uppercase(Locale.US)
                val tooth = o.optString("toothNumber").trim()
                val surface = o.optString("surface").trim()
                val key = "$code|$tooth|$surface"
                if (code.isBlank() || tooth.isBlank() || key in existingOdontoKeys) continue
                runCatching {
                    dao.saveOdontogramEntry(
                        OdontogramEntry(
                            patientCode = code,
                            toothNumber = tooth,
                            surface = surface,
                            condition = o.optString("condition"),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }.onSuccess {
                    existingOdontoKeys.add(key)
                    odontogramAdded++
                }
            }
        }

        // 8. Daily exchange rates
        root.optJSONArray("exchangeRates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val date = o.optString("date").trim()
                val currency = o.optString("currency", "USD").trim()
                val rate = o.optString("rateToIqd").trim()
                if (date.isBlank() || rate.isBlank()) continue
                runCatching {
                    dao.saveDailyExchangeRate(DailyExchangeRate(date = date, currency = currency, rateToIqd = rate))
                }
            }
        }

        return ClinicRestoreSummary(
            patientsAdded = patientsAdded,
            appointmentsAdded = appointmentsAdded,
            invoicesAdded = invoicesAdded,
            paymentsAdded = paymentsAdded,
            servicesAdded = servicesAdded,
            treatmentsAdded = treatmentsAdded,
            odontogramAdded = odontogramAdded
        )
    }

    fun saveLastBackupStamp(context: Context, clinicId: String?, exportedAt: String) {
        val key = "last_drive_backup_at_${sanitizeClinicStorageKey(clinicId)}"
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .putString(key, exportedAt)
            .apply()
    }

    fun getLastBackupStamp(context: Context, clinicId: String? = null): String? {
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val clinicKey = sanitizeClinicStorageKey(clinicId)
        val scoped = prefs.getString("last_drive_backup_at_$clinicKey", null)
        if (!scoped.isNullOrBlank()) return scoped
        return if (clinicKey == "default") prefs.getString("last_drive_backup_at", null) else null
    }
}
