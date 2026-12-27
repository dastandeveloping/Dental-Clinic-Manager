package com.dastan.dentalclinics

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal data class TeamMemberRecord(
    val id: String,
    val clinicId: String,
    val userId: String,
    val role: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val specialty: String,
    val active: Boolean
)

internal data class ClinicInvitationRecord(
    val id: String,
    val clinicId: String,
    val role: String,
    val email: String,
    val fullName: String,
    val expiresAt: String,
    val redeemedAt: String?,
    val revokedAt: String?
)

internal data class JoinRequestRecord(
    val id: String,
    val clinicId: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val specialty: String,
    val status: String
)

internal data class TeamSnapshot(
    val members: List<TeamMemberRecord>,
    val invitations: List<ClinicInvitationRecord>,
    val joinRequests: List<JoinRequestRecord>
)

internal data class DeviceTransferRequest(
    val userId: String,
    val fullName: String,
    val email: String,
    val clinicNames: List<String>,
    val currentDeviceLabel: String,
    val pendingDeviceLabel: String,
    val requestedAt: String
)

internal data class InviteLinkResult(
    val token: String,
    val appLink: String,
    val webLink: String
)

internal data class DirectDentistCredentials(
    val fullName: String,
    val phone: String,
    val loginIdentifier: String,
    val temporaryPassword: String
)

internal fun normalizePhoneForAuth(raw: String): String {
    val cleaned = raw.trim().replace(Regex("[\\s().-]"), "")
    val digits = cleaned.filter { it.isDigit() }
    val e164 = when {
        cleaned.startsWith("+") -> "+$digits"
        digits.startsWith("00964") -> "+${digits.drop(2)}"
        digits.startsWith("964") -> "+$digits"
        digits.startsWith("0") -> "+964${digits.drop(1)}"
        else -> throw IllegalArgumentException("Enter an Iraqi phone number beginning with 07 or an international number beginning with +.")
    }
    require(Regex("^\\+[1-9][0-9]{7,14}$").matches(e164)) {
        "Enter a valid phone number including its country code."
    }
    return e164
}

internal object ClinicTeamApi {
    const val WEB_PORTAL_BASE = "https://dastandeveloping.github.io/Dental-Clinic-Manager/"
    const val APP_INVITE_SCHEME = "dentalclinics://invite"

    fun buildAppInviteLink(token: String): String =
        "$APP_INVITE_SCHEME?token=${URLEncoder.encode(token.trim(), "UTF-8")}"

    fun buildWebInviteLink(token: String): String =
        "$WEB_PORTAL_BASE?invite=${URLEncoder.encode(token.trim(), "UTF-8")}"

    private fun execute(
        path: String,
        method: String,
        accessToken: String,
        body: JSONObject? = null
    ): String {
        if (!SupabaseConfig.isConfigured) {
            throw IllegalStateException("Supabase is not configured.")
        }
        val conn = (URL(SupabaseConfig.URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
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
                val errMsg = runCatching {
                    val obj = JSONObject(text)
                    obj.optString("error").ifBlank {
                        obj.optString("message").ifBlank { obj.optString("msg") }
                    }
                }.getOrDefault("")
                throw IllegalStateException(errMsg.ifBlank { "Request failed (HTTP $code)" })
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    fun fetchSnapshot(session: SupabaseSession, clinicId: String): TeamSnapshot {
        val enc = URLEncoder.encode(clinicId, "UTF-8")
        val memberArr = JSONArray(
            execute(
                "/rest/v1/clinic_memberships?clinic_id=eq.$enc&select=id,clinic_id,user_id,role,full_name,email,phone,specialty,active&order=created_at.asc",
                "GET",
                session.accessToken
            )
        )
        val members = buildList {
            for (i in 0 until memberArr.length()) {
                val o = memberArr.optJSONObject(i) ?: continue
                add(
                    TeamMemberRecord(
                        id = o.optString("id"),
                        clinicId = o.optString("clinic_id"),
                        userId = o.optString("user_id"),
                        role = o.optString("role", "DENTIST"),
                        fullName = o.optString("full_name"),
                        email = o.optString("email"),
                        phone = o.optString("phone"),
                        specialty = o.optString("specialty"),
                        active = o.optBoolean("active", true)
                    )
                )
            }
        }

        val invArr = runCatching {
            JSONArray(
                execute(
                    "/rest/v1/clinic_invitations?clinic_id=eq.$enc&select=id,clinic_id,role,email,full_name,expires_at,redeemed_at,revoked_at&order=created_at.desc&limit=50",
                    "GET",
                    session.accessToken
                )
            )
        }.getOrDefault(JSONArray())
        val invitations = buildList {
            for (i in 0 until invArr.length()) {
                val o = invArr.optJSONObject(i) ?: continue
                add(
                    ClinicInvitationRecord(
                        id = o.optString("id"),
                        clinicId = o.optString("clinic_id"),
                        role = o.optString("role", "DENTIST"),
                        email = o.optString("email"),
                        fullName = o.optString("full_name"),
                        expiresAt = o.optString("expires_at"),
                        redeemedAt = o.optString("redeemed_at").takeIf { it.isNotBlank() && it != "null" },
                        revokedAt = o.optString("revoked_at").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }

        val reqArr = runCatching {
            JSONArray(
                execute(
                    "/rest/v1/clinic_join_requests?clinic_id=eq.$enc&select=id,clinic_id,full_name,email,phone,specialty,status&order=created_at.desc&limit=50",
                    "GET",
                    session.accessToken
                )
            )
        }.getOrDefault(JSONArray())
        val requests = buildList {
            for (i in 0 until reqArr.length()) {
                val o = reqArr.optJSONObject(i) ?: continue
                add(
                    JoinRequestRecord(
                        id = o.optString("id"),
                        clinicId = o.optString("clinic_id"),
                        fullName = o.optString("full_name"),
                        email = o.optString("email"),
                        phone = o.optString("phone"),
                        specialty = o.optString("specialty"),
                        status = o.optString("status", "PENDING")
                    )
                )
            }
        }

        return TeamSnapshot(members = members, invitations = invitations, joinRequests = requests)
    }

    fun addDentistDirect(
        session: SupabaseSession,
        clinicId: String,
        fullName: String,
        phone: String,
        email: String,
        specialty: String
    ): DirectDentistCredentials {
        val normalizedPhone = normalizePhoneForAuth(phone)
        val payload = JSONObject()
            .put("clinic_id", clinicId)
            .put("full_name", fullName.trim())
            .put("phone", normalizedPhone)
            .put("email", email.trim().lowercase())
            .put("specialty", specialty.trim())
        val response = JSONObject(
            execute("/functions/v1/add-clinic-dentist", "POST", session.accessToken, payload)
        )
        val error = response.optString("error")
        if (error.isNotBlank()) throw IllegalStateException(error)
        val password = response.optString("temporary_password")
        if (password.isBlank()) throw IllegalStateException("The account was created without returning its one-time password. Contact the application owner.")
        return DirectDentistCredentials(
            fullName = fullName.trim(),
            phone = response.optString("phone", normalizedPhone),
            loginIdentifier = response.optString("login_identifier", normalizedPhone),
            temporaryPassword = password
        )
    }

    fun sendDirectInvite(
        session: SupabaseSession,
        clinicId: String,
        role: String,
        fullName: String,
        email: String,
        phone: String,
        specialty: String
    ) {
        val payload = JSONObject()
            .put("clinic_id", clinicId)
            .put("role", role)
            .put("full_name", fullName.trim())
            .put("email", email.trim().lowercase())
            .put("phone", phone.trim())
            .put("specialty", specialty.trim())
        val res = JSONObject(
            execute("/functions/v1/invite-clinic-member", "POST", session.accessToken, payload)
        )
        val err = res.optString("error")
        if (err.isNotBlank()) throw IllegalStateException(err)
    }

    fun createInviteLink(
        session: SupabaseSession,
        clinicId: String,
        expiresHours: Int = 72
    ): InviteLinkResult {
        val payload = JSONObject()
            .put("clinic_id", clinicId)
            .put("expires_hours", expiresHours)
        val res = JSONObject(
            execute("/functions/v1/create-invitation-link", "POST", session.accessToken, payload)
        )
        val err = res.optString("error")
        if (err.isNotBlank()) throw IllegalStateException(err)
        val token = res.optString("token")
        if (token.isBlank()) throw IllegalStateException("No invitation token was returned.")
        return InviteLinkResult(
            token = token,
            appLink = buildAppInviteLink(token),
            webLink = buildWebInviteLink(token)
        )
    }

    /**
     * Attempts to redeem an invitation token directly via the Supabase Edge Function
     * using only the public anon/publishable key.
     */
    fun acceptInvitation(
        token: String,
        fullName: String,
        email: String,
        password: String,
        phone: String = "",
        specialty: String = "",
        deviceId: String,
        deviceLabel: String
    ) {
        if (!SupabaseConfig.isConfigured) {
            throw IllegalStateException("Supabase is not configured.")
        }
        val payload = JSONObject()
            .put("token", token.trim())
            .put("full_name", fullName.trim())
            .put("email", email.trim().lowercase())
            .put("password", password)
            .put("phone", phone.trim())
            .put("specialty", specialty.trim())
            .put("device_id", deviceId.trim().lowercase())
            .put("device_label", deviceLabel.trim().take(120))
        val response = JSONObject(
            execute(
                path = "/functions/v1/accept-invitation",
                method = "POST",
                accessToken = SupabaseConfig.PUBLISHABLE_KEY,
                body = payload
            )
        )
        if (!response.optBoolean("accepted", false)) {
            throw IllegalStateException(response.optString("message").ifBlank { "Invitation was not accepted." })
        }
    }

    fun updateMemberProfile(
        session: SupabaseSession,
        membershipId: String,
        fullName: String,
        phone: String,
        specialty: String
    ) {
        val enc = URLEncoder.encode(membershipId, "UTF-8")
        val payload = JSONObject()
            .put("full_name", fullName.trim())
            .put("phone", phone.trim())
            .put("specialty", specialty.trim())
        execute(
            path = "/rest/v1/clinic_memberships?id=eq.$enc",
            method = "PATCH",
            accessToken = session.accessToken,
            body = payload
        )
    }

    fun revokeInvitation(session: SupabaseSession, invitationId: String) {
        val payload = JSONObject().put("p_invitation_id", invitationId)
        execute("/rest/v1/rpc/revoke_clinic_invitation", "POST", session.accessToken, payload)
    }

    fun reviewJoinRequest(session: SupabaseSession, requestId: String, approve: Boolean) {
        val payload = JSONObject()
            .put("p_request_id", requestId)
            .put("p_approve", approve)
            .put("p_decision_note", if (approve) "Approved in Android app" else "Rejected in Android app")
        execute("/rest/v1/rpc/review_clinic_join_request", "POST", session.accessToken, payload)
    }


    fun updateOwnerClinicName(session: SupabaseSession, clinicId: String, clinicName: String) {
        require(session.isOwner) { "Only the application owner can rename clinics." }
        val name = clinicName.trim()
        require(name.isNotBlank() && name.length <= 160) { "Enter a clinic name (1–160 characters)." }
        val encodedId = URLEncoder.encode(clinicId, "UTF-8")
        val payload = JSONObject().put("name", name)
        execute(
            "/rest/v1/clinics?id=eq.$encodedId",
            "PATCH",
            session.accessToken,
            payload
        )
    }

    fun createOwnerClinic(session: SupabaseSession, clinicName: String): String {
        val name = clinicName.trim()
        require(session.isOwner) { "Only the application owner can create clinics." }
        require(name.isNotBlank() && name.length <= 160) { "Enter a clinic name (1–160 characters)." }
        val payload = JSONObject()
            .put("p_name", name)
            .put("p_manager_user_id", session.userId)
            .put("p_full_name", "Application Owner")
            .put("p_email", session.email)
            .put("p_phone", "")
            .put("p_specialty", "Owner")
        val raw = execute("/rest/v1/rpc/create_clinic_for_owner", "POST", session.accessToken, payload).trim()
        val id = raw.trim('"')
        if (!id.matches(Regex("[0-9a-fA-F-]{36}"))) {
            throw IllegalStateException("The clinic was created but Supabase did not return a valid clinic ID.")
        }
        return id
    }

    fun fetchPendingDeviceTransfers(session: SupabaseSession): List<DeviceTransferRequest> {
        require(session.isOwner) { "Only the application owner can view device-change requests." }
        val response = JSONObject(
            execute(
                "/functions/v1/owner-manage-device-transfers",
                "POST",
                session.accessToken,
                JSONObject().put("action", "list")
            )
        )
        val rows = response.optJSONArray("requests") ?: JSONArray()
        return buildList {
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                val names = item.optJSONArray("clinic_names") ?: JSONArray()
                add(
                    DeviceTransferRequest(
                        userId = item.optString("user_id"),
                        fullName = item.optString("full_name", "Dentist"),
                        email = item.optString("email"),
                        clinicNames = buildList {
                            for (j in 0 until names.length()) {
                                names.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                            }
                        },
                        currentDeviceLabel = item.optString("current_device_label"),
                        pendingDeviceLabel = item.optString("pending_device_label"),
                        requestedAt = item.optString("pending_requested_at")
                    )
                )
            }
        }
    }

    fun approveDeviceTransfer(session: SupabaseSession, userId: String) {
        require(session.isOwner) { "Only the application owner can approve device changes." }
        val response = JSONObject(
            execute(
                "/functions/v1/owner-manage-device-transfers",
                "POST",
                session.accessToken,
                JSONObject().put("action", "approve").put("user_id", userId)
            )
        )
        if (!response.optBoolean("approved", false)) {
            throw IllegalStateException(response.optString("error").ifBlank { "Could not approve device transfer." })
        }
    }

    fun setMemberActive(session: SupabaseSession, membershipId: String, active: Boolean) {
        val payload = JSONObject()
            .put("p_membership_id", membershipId)
            .put("p_active", active)
        execute("/rest/v1/rpc/set_clinic_member_active_scoped", "POST", session.accessToken, payload)
    }
}
