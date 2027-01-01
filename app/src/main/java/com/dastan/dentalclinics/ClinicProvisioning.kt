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

internal const val DEFAULT_TRIAL_DAYS = 14
internal const val DAY_IN_MILLIS = 86_400_000L
internal const val DEFAULT_INCLUDED_DENTIST_SEATS = 1

internal enum class ClinicCategory {
    OWNER_OWNED,
    CUSTOMER
}

internal enum class ClinicPlanMode {
    TRIAL_14_DAYS,
    CUSTOM_DAYS,
    UNLIMITED
}

internal enum class EffectiveClinicAccess {
    OWNER_PERMANENT,
    TRIALING,
    ACTIVE,
    UNLIMITED,
    EXPIRED_READ_ONLY,
    SUSPENDED_READ_ONLY
}

internal data class ClinicAccessMetadata(
    val clinicId: String,
    val category: ClinicCategory = ClinicCategory.CUSTOMER,
    val planMode: ClinicPlanMode = ClinicPlanMode.TRIAL_14_DAYS,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val expiresAtMillis: Long? = null,
    val serverStatus: String = "TRIALING",
    val createdBy: String = "OWNER",
    val includedDentistSeats: Int = DEFAULT_INCLUDED_DENTIST_SEATS,
    val extraDentistSeats: Int = 0,
    val extraSeatFeeAmount: String = "",
    val extraSeatFeeCurrency: String = "USD"
) {
    val isOwnerOwned: Boolean
        get() = category == ClinicCategory.OWNER_OWNED || serverStatus.equals("OWNER_PERMANENT", true)

    val isUnlimited: Boolean
        get() = isOwnerOwned || planMode == ClinicPlanMode.UNLIMITED || serverStatus.equals("UNLIMITED", true)

    val maxDentistSeats: Int
        get() = totalDentistSeats(includedDentistSeats, extraDentistSeats)
}

internal fun totalDentistSeats(includedSeats: Int, extraSeats: Int): Int =
    includedSeats.coerceAtLeast(1) + extraSeats.coerceAtLeast(0)

internal fun canAddDentistSeat(
    activeMemberCount: Int,
    maxDentistSeats: Int,
    isOwner: Boolean,
    isOwnerClinic: Boolean = false
): Boolean = isOwner || isOwnerClinic || activeMemberCount < maxDentistSeats.coerceAtLeast(1)

internal fun canCreateMultipleClinics(isOwner: Boolean): Boolean = isOwner

internal fun formatExtraSeatFee(amount: String, currency: String): String {
    val cleanAmount = amount.trim()
    if (cleanAmount.isBlank()) return ""
    val cleanCurrency = currency.trim().uppercase(Locale.US).ifBlank { "USD" }
    return "$cleanAmount $cleanCurrency"
}

internal fun buildOwnerOwnedClinicMetadata(
    clinicId: String,
    nowMillis: Long = System.currentTimeMillis()
): ClinicAccessMetadata = ClinicAccessMetadata(
    clinicId = clinicId,
    category = ClinicCategory.OWNER_OWNED,
    planMode = ClinicPlanMode.UNLIMITED,
    startedAtMillis = nowMillis,
    expiresAtMillis = null,
    serverStatus = "OWNER_PERMANENT",
    createdBy = "OWNER",
    includedDentistSeats = DEFAULT_INCLUDED_DENTIST_SEATS,
    extraDentistSeats = 0,
    extraSeatFeeAmount = "",
    extraSeatFeeCurrency = "USD"
)

private val DEFAULT_OWNER_CLINIC_NAMES = setOf(
    "dr dastan ali",
    "q clinic"
)

internal fun isKnownOwnerClinicName(clinicName: String): Boolean {
    val normalized = clinicName
        .trim()
        .replace(".", "")
        .replace(Regex("\\s+"), " ")
        .lowercase(Locale.US)
    return normalized in DEFAULT_OWNER_CLINIC_NAMES
}

internal fun resolveClinicCategory(
    serverCategory: String,
    serverStatus: String,
    cachedCategory: ClinicCategory?,
    clinicName: String = ""
): ClinicCategory = when {
    serverCategory.equals(ClinicCategory.OWNER_OWNED.name, true) ||
        serverStatus.equals("OWNER_PERMANENT", true) -> ClinicCategory.OWNER_OWNED
    serverCategory.equals(ClinicCategory.CUSTOMER.name, true) -> ClinicCategory.CUSTOMER
    isKnownOwnerClinicName(clinicName) -> ClinicCategory.OWNER_OWNED
    cachedCategory != null -> cachedCategory
    else -> ClinicCategory.CUSTOMER
}

internal fun buildClinicAccessMetadata(
    clinicId: String,
    planMode: ClinicPlanMode,
    customDays: Int? = null,
    createdBy: String = "OWNER",
    nowMillis: Long = System.currentTimeMillis(),
    includedDentistSeats: Int = DEFAULT_INCLUDED_DENTIST_SEATS,
    extraDentistSeats: Int = 0,
    extraSeatFeeAmount: String = "",
    extraSeatFeeCurrency: String = "USD"
): ClinicAccessMetadata {
    val safeIncluded = includedDentistSeats.coerceIn(1, 50)
    val safeExtra = extraDentistSeats.coerceIn(0, 200)
    val safeFee = extraSeatFeeAmount.trim()
    val safeCurrency = extraSeatFeeCurrency.trim().uppercase(Locale.US).ifBlank { "USD" }
    return when (planMode) {
        ClinicPlanMode.TRIAL_14_DAYS -> ClinicAccessMetadata(
            clinicId = clinicId,
            planMode = ClinicPlanMode.TRIAL_14_DAYS,
            startedAtMillis = nowMillis,
            expiresAtMillis = nowMillis + DEFAULT_TRIAL_DAYS * DAY_IN_MILLIS,
            serverStatus = "TRIALING",
            createdBy = createdBy,
            includedDentistSeats = safeIncluded,
            extraDentistSeats = safeExtra,
            extraSeatFeeAmount = safeFee,
            extraSeatFeeCurrency = safeCurrency
        )
        ClinicPlanMode.CUSTOM_DAYS -> {
            val safeDays = (customDays ?: DEFAULT_TRIAL_DAYS).coerceIn(1, 3650)
            ClinicAccessMetadata(
                clinicId = clinicId,
                planMode = ClinicPlanMode.CUSTOM_DAYS,
                startedAtMillis = nowMillis,
                expiresAtMillis = nowMillis + safeDays * DAY_IN_MILLIS,
                serverStatus = "ACTIVE",
                createdBy = createdBy,
                includedDentistSeats = safeIncluded,
                extraDentistSeats = safeExtra,
                extraSeatFeeAmount = safeFee,
                extraSeatFeeCurrency = safeCurrency
            )
        }
        ClinicPlanMode.UNLIMITED -> ClinicAccessMetadata(
            clinicId = clinicId,
            planMode = ClinicPlanMode.UNLIMITED,
            startedAtMillis = nowMillis,
            expiresAtMillis = null,
            serverStatus = "ACTIVE",
            createdBy = createdBy,
            includedDentistSeats = safeIncluded,
            extraDentistSeats = safeExtra,
            extraSeatFeeAmount = safeFee,
            extraSeatFeeCurrency = safeCurrency
        )
    }
}

internal fun buildCustomerTrialMetadata(
    clinicId: String,
    nowMillis: Long = System.currentTimeMillis()
): ClinicAccessMetadata = buildClinicAccessMetadata(
    clinicId = clinicId,
    planMode = ClinicPlanMode.TRIAL_14_DAYS,
    createdBy = "CUSTOMER",
    nowMillis = nowMillis,
    includedDentistSeats = DEFAULT_INCLUDED_DENTIST_SEATS,
    extraDentistSeats = 0
)

internal fun computeEffectiveAccess(
    meta: ClinicAccessMetadata,
    nowMillis: Long = System.currentTimeMillis()
): EffectiveClinicAccess {
    if (meta.isOwnerOwned) return EffectiveClinicAccess.OWNER_PERMANENT
    val status = meta.serverStatus.trim().uppercase(Locale.US)
    if (status == "SUSPENDED") return EffectiveClinicAccess.SUSPENDED_READ_ONLY
    if (status == "EXPIRED" || status == "READ_ONLY") return EffectiveClinicAccess.EXPIRED_READ_ONLY
    if (meta.isUnlimited) return EffectiveClinicAccess.UNLIMITED
    val expiresAt = meta.expiresAtMillis
    if (expiresAt != null && nowMillis >= expiresAt) {
        return EffectiveClinicAccess.EXPIRED_READ_ONLY
    }
    return when (status) {
        "ACTIVE" -> EffectiveClinicAccess.ACTIVE
        else -> EffectiveClinicAccess.TRIALING
    }
}

internal fun computeRemainingDays(
    meta: ClinicAccessMetadata,
    nowMillis: Long = System.currentTimeMillis()
): Int? {
    if (meta.isOwnerOwned || meta.isUnlimited) return null
    val expiresAt = meta.expiresAtMillis ?: return null
    val remainingMs = expiresAt - nowMillis
    if (remainingMs <= 0L) return 0
    return ((remainingMs + DAY_IN_MILLIS - 1L) / DAY_IN_MILLIS).toInt()
}

/**
 * Policy invariant: expired clinics ALWAYS retain all local and cloud records.
 * They transition to read-only access for new syncs until renewed or extended.
 */
internal fun shouldRetainClinicData(access: EffectiveClinicAccess): Boolean = true

internal fun isAccessReadOnly(access: EffectiveClinicAccess): Boolean =
    access == EffectiveClinicAccess.EXPIRED_READ_ONLY || access == EffectiveClinicAccess.SUSPENDED_READ_ONLY

internal fun formatExpiryDate(millis: Long?): String {
    if (millis == null) return ""
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(millis))
}

internal fun millisToIsoUtc(millis: Long): String {
    return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(millis))
}

internal fun parseIsoToMillis(iso: String?): Long? {
    val clean = iso?.trim().orEmpty()
    if (clean.isBlank() || clean == "null") return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd"
    )
    val normalized = clean.replace(Regex("(\\+\\d{2}:\\d{2}|Z)$")) { m -> m.value }
    for (pattern in patterns) {
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = true
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(normalized)?.time
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return null
}

/**
 * Persists clinic trial/custom/unlimited metadata locally so expiry status
 * stays accurate offline and across restarts even if optional server columns vary.
 */
internal object ClinicAccessStore {
    private const val PREFS_NAME = "clinic_access_metadata"

    fun save(context: Context, meta: ClinicAccessMetadata) {
        val json = JSONObject()
            .put("clinicId", meta.clinicId)
            .put("category", meta.category.name)
            .put("planMode", meta.planMode.name)
            .put("startedAtMillis", meta.startedAtMillis)
            .put("serverStatus", meta.serverStatus)
            .put("createdBy", meta.createdBy)
            .put("includedDentistSeats", meta.includedDentistSeats)
            .put("extraDentistSeats", meta.extraDentistSeats)
            .put("extraSeatFeeAmount", meta.extraSeatFeeAmount)
            .put("extraSeatFeeCurrency", meta.extraSeatFeeCurrency)
        if (meta.expiresAtMillis != null) {
            json.put("expiresAtMillis", meta.expiresAtMillis)
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("meta_${meta.clinicId}", json.toString())
            .apply()
    }

    fun load(context: Context, clinicId: String): ClinicAccessMetadata? {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("meta_$clinicId", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val category = runCatching {
                ClinicCategory.valueOf(obj.optString("category", ClinicCategory.CUSTOMER.name))
            }.getOrDefault(ClinicCategory.CUSTOMER)
            val mode = runCatching {
                ClinicPlanMode.valueOf(obj.optString("planMode", ClinicPlanMode.TRIAL_14_DAYS.name))
            }.getOrDefault(ClinicPlanMode.TRIAL_14_DAYS)
            ClinicAccessMetadata(
                clinicId = obj.optString("clinicId", clinicId),
                category = category,
                planMode = mode,
                startedAtMillis = obj.optLong("startedAtMillis", System.currentTimeMillis()),
                expiresAtMillis = if (obj.has("expiresAtMillis") && !obj.isNull("expiresAtMillis")) {
                    obj.optLong("expiresAtMillis")
                } else {
                    null
                },
                serverStatus = obj.optString("serverStatus", "TRIALING"),
                createdBy = obj.optString("createdBy", "OWNER"),
                includedDentistSeats = obj.optInt("includedDentistSeats", DEFAULT_INCLUDED_DENTIST_SEATS).coerceAtLeast(1),
                extraDentistSeats = obj.optInt("extraDentistSeats", 0).coerceAtLeast(0),
                extraSeatFeeAmount = obj.optString("extraSeatFeeAmount", ""),
                extraSeatFeeCurrency = obj.optString("extraSeatFeeCurrency", "USD")
            )
        }.getOrNull()
    }

    fun saveLocalClinicList(context: Context, clinic: AuthorizedClinic) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = loadAllClinics(context).toMutableList()
        val index = existing.indexOfFirst { it.id == clinic.id }
        if (index >= 0) existing[index] = clinic else existing.add(clinic)
        val arr = JSONArray()
        existing.forEach { c ->
            arr.put(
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
        prefs.edit().putString("known_clinics", arr.toString()).apply()
    }

    fun loadAllClinics(context: Context): List<AuthorizedClinic> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("known_clinics", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AuthorizedClinic(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            role = o.optString("role", "OWNER"),
                            subscriptionStatus = o.optString("subscriptionStatus", "TRIALING"),
                            expiresAtMillis = if (o.has("expiresAtMillis") && !o.isNull("expiresAtMillis")) {
                                o.optLong("expiresAtMillis")
                            } else {
                                null
                            },
                            isUnlimited = o.optBoolean("isUnlimited", false),
                            isOwnerClinic = o.optBoolean("isOwnerClinic", false),
                            includedDentistSeats = o.optInt("includedDentistSeats", DEFAULT_INCLUDED_DENTIST_SEATS).coerceAtLeast(1),
                            extraDentistSeats = o.optInt("extraDentistSeats", 0).coerceAtLeast(0),
                            extraSeatFeeAmount = o.optString("extraSeatFeeAmount", ""),
                            extraSeatFeeCurrency = o.optString("extraSeatFeeCurrency", "USD")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

internal data class CreatedClinicResult(
    val clinic: AuthorizedClinic,
    val metadata: ClinicAccessMetadata,
    val inviteSent: Boolean,
    val note: String
)

internal sealed class CustomerRegistrationResult {
    data class SignedIn(val session: SupabaseSession, val metadata: ClinicAccessMetadata) : CustomerRegistrationResult()
    data class NeedsEmailConfirmation(val email: String, val clinicName: String) : CustomerRegistrationResult()
}

internal object ClinicProvisioningApi {
    private fun execute(
        path: String,
        method: String,
        accessToken: String? = null,
        body: JSONObject? = null,
        prefer: String? = null
    ): String {
        if (!SupabaseConfig.isConfigured) {
            throw IllegalStateException("Supabase is not configured.")
        }
        val conn = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 25000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Accept", "application/json")
            if (!accessToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            if (!prefer.isNullOrBlank()) {
                setRequestProperty("Prefer", prefer)
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching {
                    val obj = JSONObject(text)
                    obj.optString("message").ifBlank {
                        obj.optString("msg").ifBlank {
                            obj.optString("error_description").ifBlank { obj.optString("error") }
                        }
                    }
                }.getOrDefault("")
                throw IllegalStateException(msg.ifBlank { "Request failed (HTTP $code)" })
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun upsertSubscriptionRow(accessToken: String, meta: ClinicAccessMetadata) {
        val statusValue = if (meta.isOwnerOwned) "OWNER_PERMANENT" else meta.serverStatus
        val seatPayload = JSONObject()
            .put("clinic_id", meta.clinicId)
            .put("status", statusValue)
            .put("clinic_category", meta.category.name)
            .put("plan_type", meta.planMode.name)
            .put("included_dentist_seats", meta.includedDentistSeats)
            .put("extra_dentist_seats", meta.extraDentistSeats)
            .put("extra_seat_fee_amount", meta.extraSeatFeeAmount)
            .put("extra_seat_fee_currency", meta.extraSeatFeeCurrency)
            .apply {
                if (!meta.isOwnerOwned && meta.expiresAtMillis != null) {
                    put("trial_ends_at", millisToIsoUtc(meta.expiresAtMillis))
                    put("expires_at", millisToIsoUtc(meta.expiresAtMillis))
                }
            }
        val seatAttempt = runCatching {
            execute(
                path = "/rest/v1/clinic_subscriptions?on_conflict=clinic_id",
                method = "POST",
                accessToken = accessToken,
                body = seatPayload,
                prefer = "resolution=merge-duplicates,return=minimal"
            )
        }
        if (seatAttempt.isSuccess) return

        val richPayload = JSONObject()
            .put("clinic_id", meta.clinicId)
            .put("status", if (meta.isOwnerOwned) "ACTIVE" else meta.serverStatus)
            .put("plan_type", meta.planMode.name)
            .apply {
                if (!meta.isOwnerOwned && meta.expiresAtMillis != null) {
                    put("trial_ends_at", millisToIsoUtc(meta.expiresAtMillis))
                    put("expires_at", millisToIsoUtc(meta.expiresAtMillis))
                }
            }
        val richAttempt = runCatching {
            execute(
                path = "/rest/v1/clinic_subscriptions?on_conflict=clinic_id",
                method = "POST",
                accessToken = accessToken,
                body = richPayload,
                prefer = "resolution=merge-duplicates,return=minimal"
            )
        }
        if (richAttempt.isFailure) {
            // Gracefully fall back to the core schema columns (clinic_id, status).
            val minimalPayload = JSONObject()
                .put("clinic_id", meta.clinicId)
                .put("status", if (meta.isOwnerOwned) "ACTIVE" else meta.serverStatus)
            runCatching {
                execute(
                    path = "/rest/v1/clinic_subscriptions?on_conflict=clinic_id",
                    method = "POST",
                    accessToken = accessToken,
                    body = minimalPayload,
                    prefer = "resolution=merge-duplicates,return=minimal"
                )
            }
        }
    }

    fun createOwnerClinic(
        context: Context,
        session: SupabaseSession,
        clinicName: String,
        managerName: String,
        managerEmail: String,
        managerPhone: String,
        managerSpecialty: String,
        planMode: ClinicPlanMode,
        customDays: Int?,
        category: ClinicCategory = ClinicCategory.CUSTOMER,
        includedDentistSeats: Int = DEFAULT_INCLUDED_DENTIST_SEATS,
        extraDentistSeats: Int = 0,
        extraSeatFeeAmount: String = "",
        extraSeatFeeCurrency: String = "USD"
    ): CreatedClinicResult {
        val cleanClinic = clinicName.trim()
        require(cleanClinic.isNotBlank()) { "Clinic name is required." }

        val clinicId = if (category == ClinicCategory.OWNER_OWNED) {
            // Platform-owner clinics must be created through the owner-only RPC.
            // Direct INSERT is intentionally denied by clinics table privileges/RLS.
            val rpcBody = JSONObject()
                .put("p_name", cleanClinic)
                .put("p_manager_user_id", session.userId)
                .put("p_full_name", managerName.trim().ifBlank { cleanClinic })
                .put("p_email", managerEmail.trim().lowercase(Locale.US))
                .put("p_phone", managerPhone.trim())
                .put("p_specialty", managerSpecialty.trim())
            val rpcResult = execute(
                path = "/rest/v1/rpc/create_clinic_for_owner",
                method = "POST",
                accessToken = session.accessToken,
                body = rpcBody
            )
            rpcResult.trim().trim('"').takeIf { it.isNotBlank() && it != "null" }
                ?: throw IllegalStateException("Owner clinic creation did not return a clinic ID.")
        } else {
            val clinicBody = JSONObject().put("name", cleanClinic)
            val createdRaw = execute(
                path = "/rest/v1/clinics",
                method = "POST",
                accessToken = session.accessToken,
                body = clinicBody,
                prefer = "return=representation"
            )
            val createdObj = JSONArray(createdRaw).optJSONObject(0)
                ?: throw IllegalStateException("Clinic creation did not return a clinic record.")
            createdObj.optString("id").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Clinic ID was missing from server response.")
        }

        val meta = if (category == ClinicCategory.OWNER_OWNED) {
            buildOwnerOwnedClinicMetadata(clinicId = clinicId)
        } else {
            buildClinicAccessMetadata(
                clinicId = clinicId,
                planMode = planMode,
                customDays = customDays,
                createdBy = "OWNER",
                includedDentistSeats = includedDentistSeats,
                extraDentistSeats = extraDentistSeats,
                extraSeatFeeAmount = extraSeatFeeAmount,
                extraSeatFeeCurrency = extraSeatFeeCurrency
            )
        }
        upsertSubscriptionRow(session.accessToken, meta)
        ClinicAccessStore.save(context, meta)

        var inviteSent = false
        var note = ""
        if (managerEmail.isNotBlank() && managerEmail.contains("@")) {
            val inviteRes = runCatching {
                ClinicTeamApi.sendDirectInvite(
                    session = session,
                    clinicId = clinicId,
                    role = "MANAGER",
                    fullName = managerName.ifBlank { cleanClinic },
                    email = managerEmail,
                    phone = managerPhone,
                    specialty = managerSpecialty
                )
            }
            if (inviteRes.isSuccess) {
                inviteSent = true
            } else {
                note = inviteRes.exceptionOrNull()?.localizedMessage.orEmpty()
            }
        }

        val authorized = AuthorizedClinic(
            id = clinicId,
            name = cleanClinic,
            role = "OWNER",
            subscriptionStatus = meta.serverStatus,
            expiresAtMillis = meta.expiresAtMillis,
            isUnlimited = meta.isUnlimited,
            isOwnerClinic = meta.isOwnerOwned,
            includedDentistSeats = meta.includedDentistSeats,
            extraDentistSeats = meta.extraDentistSeats,
            extraSeatFeeAmount = meta.extraSeatFeeAmount,
            extraSeatFeeCurrency = meta.extraSeatFeeCurrency
        )
        ClinicAccessStore.saveLocalClinicList(context, authorized)

        return CreatedClinicResult(
            clinic = authorized,
            metadata = meta,
            inviteSent = inviteSent,
            note = note
        )
    }

    fun updateClinicAccess(
        context: Context,
        session: SupabaseSession,
        clinicId: String,
        planMode: ClinicPlanMode,
        customDays: Int?,
        category: ClinicCategory = ClinicCategory.CUSTOMER,
        includedDentistSeats: Int = DEFAULT_INCLUDED_DENTIST_SEATS,
        extraDentistSeats: Int = 0,
        extraSeatFeeAmount: String = "",
        extraSeatFeeCurrency: String = "USD"
    ): ClinicAccessMetadata {
        val meta = if (category == ClinicCategory.OWNER_OWNED) {
            buildOwnerOwnedClinicMetadata(clinicId = clinicId)
        } else {
            buildClinicAccessMetadata(
                clinicId = clinicId,
                planMode = planMode,
                customDays = customDays,
                createdBy = "OWNER",
                includedDentistSeats = includedDentistSeats,
                extraDentistSeats = extraDentistSeats,
                extraSeatFeeAmount = extraSeatFeeAmount,
                extraSeatFeeCurrency = extraSeatFeeCurrency
            )
        }
        upsertSubscriptionRow(session.accessToken, meta)
        ClinicAccessStore.save(context, meta)
        return meta
    }

    fun markClinicExpiredRetainingData(
        context: Context,
        session: SupabaseSession,
        clinicId: String
    ): ClinicAccessMetadata {
        val existing = ClinicAccessStore.load(context, clinicId)
        require(existing?.isOwnerOwned != true) {
            "Owner clinics have permanent access and cannot be expired."
        }
        val meta = (existing ?: buildClinicAccessMetadata(clinicId, ClinicPlanMode.TRIAL_14_DAYS)).copy(
            serverStatus = "READ_ONLY",
            expiresAtMillis = System.currentTimeMillis() - 1000L
        )
        upsertSubscriptionRow(session.accessToken, meta)
        ClinicAccessStore.save(context, meta)
        return meta
    }

    /**
     * Customer-facing clinic self-registration with a 14-day trial.
     * Creates the user account via Supabase Auth, provisions the clinic, assigns
     * the MANAGER membership, and starts the 14-day trial subscription.
     */
    fun registerCustomerClinic(
        context: Context,
        clinicName: String,
        managerName: String,
        email: String,
        password: String,
        phone: String,
        specialty: String
    ): CustomerRegistrationResult {
        val cleanClinic = clinicName.trim()
        val cleanName = managerName.trim()
        val cleanEmail = email.trim().lowercase(Locale.US)
        require(cleanClinic.isNotBlank() && cleanName.isNotBlank() && cleanEmail.contains("@") && password.length >= 6) {
            "Complete clinic name, manager name, valid email, and password (6+ characters)."
        }

        val signupBody = JSONObject()
            .put("email", cleanEmail)
            .put("password", password)
            .put(
                "data",
                JSONObject()
                    .put("full_name", cleanName)
                    .put("clinic_name", cleanClinic)
                    .put("phone", phone.trim())
                    .put("specialty", specialty.trim())
            )

        val signupJson = JSONObject(
            execute("/auth/v1/signup", "POST", body = signupBody)
        )
        val accessToken = signupJson.optString("access_token")
        val refreshToken = signupJson.optString("refresh_token")
        val userObj = signupJson.optJSONObject("user")
        val userId = userObj?.optString("id").orEmpty()

        if (accessToken.isBlank() || userId.isBlank()) {
            return CustomerRegistrationResult.NeedsEmailConfirmation(
                email = cleanEmail,
                clinicName = cleanClinic
            )
        }

        // Try dedicated RPC first if deployed, then fallback to direct REST tables.
        val rpcClinicId = runCatching {
            val rpcBody = JSONObject()
                .put("p_clinic_name", cleanClinic)
                .put("p_full_name", cleanName)
                .put("p_phone", phone.trim())
                .put("p_specialty", specialty.trim())
                .put("p_trial_days", DEFAULT_TRIAL_DAYS)
            val res = execute("/rest/v1/rpc/create_customer_clinic_trial", "POST", accessToken, rpcBody)
            res.trim().trim('"').takeIf { it.isNotBlank() && it != "null" && !it.startsWith("{") }
                ?: runCatching { JSONObject(res).optString("clinic_id").ifBlank { JSONObject(res).optString("id") } }.getOrNull()
        }.getOrNull()

        val clinicId = if (!rpcClinicId.isNullOrBlank()) {
            rpcClinicId
        } else {
            val clinicRaw = execute(
                path = "/rest/v1/clinics",
                method = "POST",
                accessToken = accessToken,
                body = JSONObject().put("name", cleanClinic),
                prefer = "return=representation"
            )
            val obj = JSONArray(clinicRaw).optJSONObject(0)
                ?: throw IllegalStateException("Could not create clinic workspace.")
            val newId = obj.optString("id")
            if (newId.isBlank()) throw IllegalStateException("Clinic ID was missing.")

            val memberBody = JSONObject()
                .put("clinic_id", newId)
                .put("user_id", userId)
                .put("role", "MANAGER")
                .put("full_name", cleanName)
                .put("email", cleanEmail)
                .put("phone", phone.trim())
                .put("specialty", specialty.trim())
                .put("active", true)
            execute(
                path = "/rest/v1/clinic_memberships",
                method = "POST",
                accessToken = accessToken,
                body = memberBody,
                prefer = "return=minimal"
            )
            newId
        }

        val meta = buildCustomerTrialMetadata(clinicId = clinicId)
        upsertSubscriptionRow(accessToken, meta)
        ClinicAccessStore.save(context, meta)

        val authorized = AuthorizedClinic(
            id = clinicId,
            name = cleanClinic,
            role = "MANAGER",
            subscriptionStatus = "TRIALING",
            expiresAtMillis = meta.expiresAtMillis,
            isUnlimited = false
        )
        ClinicAccessStore.saveLocalClinicList(context, authorized)

        val expiresIn = signupJson.optLong("expires_in", 3600L)
        val expiresAt = signupJson.optLong("expires_at", System.currentTimeMillis() / 1000L + expiresIn)
        val session = SupabaseSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = userId,
            email = cleanEmail,
            isOwner = false,
            activeClinicId = clinicId,
            clinics = listOf(authorized),
            expiresAtSeconds = expiresAt
        )
        return CustomerRegistrationResult.SignedIn(session = session, metadata = meta)
    }

    fun fetchSubscriptionMetadata(context: Context, session: SupabaseSession, clinicId: String): ClinicAccessMetadata {
        val enc = URLEncoder.encode(clinicId, "UTF-8")
        val cached = ClinicAccessStore.load(context, clinicId)
        val serverRow = runCatching {
            val arr = JSONArray(
                execute(
                    "/rest/v1/clinic_subscriptions?clinic_id=eq.$enc&select=*",
                    "GET",
                    session.accessToken
                )
            )
            arr.optJSONObject(0)
        }.getOrNull()
        if (serverRow == null) {
            return cached ?: buildClinicAccessMetadata(clinicId, ClinicPlanMode.TRIAL_14_DAYS)
        }
        val status = serverRow.optString("status", cached?.serverStatus ?: "TRIALING")
        val planRaw = serverRow.optString("plan_type", "")
        val categoryRaw = serverRow.optString("clinic_category", "")
        val clinicName = session.clinics.firstOrNull { it.id == clinicId }?.name.orEmpty()
        val category = resolveClinicCategory(
            serverCategory = categoryRaw,
            serverStatus = status,
            cachedCategory = cached?.category,
            clinicName = clinicName
        )
        if (category == ClinicCategory.OWNER_OWNED) {
            return buildOwnerOwnedClinicMetadata(
                clinicId = clinicId,
                nowMillis = cached?.startedAtMillis ?: System.currentTimeMillis()
            ).also { ClinicAccessStore.save(context, it) }
        }
        val parsedExpiry = parseIsoToMillis(serverRow.optString("expires_at"))
            ?: parseIsoToMillis(serverRow.optString("trial_ends_at"))
            ?: cached?.expiresAtMillis
        val mode = when {
            planRaw.equals("UNLIMITED", true) -> ClinicPlanMode.UNLIMITED
            planRaw.equals("CUSTOM_DAYS", true) -> ClinicPlanMode.CUSTOM_DAYS
            planRaw.equals("TRIAL_14_DAYS", true) -> ClinicPlanMode.TRIAL_14_DAYS
            cached != null -> cached.planMode
            else -> ClinicPlanMode.TRIAL_14_DAYS
        }
        val includedSeats = serverRow.optInt("included_dentist_seats", 0)
            .takeIf { it > 0 } ?: cached?.includedDentistSeats ?: DEFAULT_INCLUDED_DENTIST_SEATS
        val extraSeats = if (serverRow.has("extra_dentist_seats") && !serverRow.isNull("extra_dentist_seats")) {
            serverRow.optInt("extra_dentist_seats", 0).coerceAtLeast(0)
        } else {
            cached?.extraDentistSeats ?: 0
        }
        val feeAmount = serverRow.optString("extra_seat_fee_amount", "")
            .ifBlank { cached?.extraSeatFeeAmount.orEmpty() }
        val feeCurrency = serverRow.optString("extra_seat_fee_currency", "")
            .ifBlank { cached?.extraSeatFeeCurrency ?: "USD" }
        return ClinicAccessMetadata(
            clinicId = clinicId,
            category = category,
            planMode = mode,
            startedAtMillis = cached?.startedAtMillis ?: System.currentTimeMillis(),
            expiresAtMillis = if (mode == ClinicPlanMode.UNLIMITED) null else parsedExpiry,
            serverStatus = status,
            createdBy = cached?.createdBy ?: "OWNER",
            includedDentistSeats = includedSeats,
            extraDentistSeats = extraSeats,
            extraSeatFeeAmount = feeAmount,
            extraSeatFeeCurrency = feeCurrency
        ).also { ClinicAccessStore.save(context, it) }
    }
}
