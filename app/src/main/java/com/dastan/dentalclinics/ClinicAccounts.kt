package com.dastan.dentalclinics

import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal data class ClinicAccount(
    val id: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val specialty: String,
    val role: String,
    val active: Boolean
)

@Composable
internal fun ClinicSetupPage(
    prefs: SharedPreferences,
    onComplete: () -> Unit
) {
    // When authenticated via Supabase, skip legacy local-only onboarding automatically.
    val cloudClinic = ActiveCloudSession.current?.activeClinic
    LaunchedEffect(cloudClinic?.id) {
        if (cloudClinic != null) {
            prefs.edit()
                .putString("clinic_name", cloudClinic.name)
                .putBoolean("clinic_setup_complete", true)
                .apply()
            onComplete()
        }
    }

    var clinicName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("General Dentistry") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            L("Welcome to DentalClinics"),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(L("Set up your clinic workspace to get started."))
        OutlinedTextField(clinicName, { clinicName = it }, label = { Text(L("Clinic name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        HorizontalDivider()
        Text(L("Manager profile"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(ownerName, { ownerName = it }, label = { Text(L("Full name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(email, { email = it }, label = { Text(L("Email address")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(phone, { phone = it }, label = { Text(L("Phone number")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(specialty, { specialty = it }, label = { Text(L("Professional title / specialty")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        error?.let { Text(L(it), color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                if (clinicName.isBlank() || ownerName.isBlank() || email.isBlank()) {
                    error = "Clinic name, full name and email are required."
                } else {
                    prefs.edit()
                        .putString("clinic_name", clinicName.trim())
                        .putString("local_owner_id", UUID.randomUUID().toString())
                        .putString("local_owner_name", ownerName.trim())
                        .putBoolean("clinic_setup_complete", true)
                        .apply()
                    onComplete()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
        ) { Text(L("Create clinic and Manager")) }
    }
}

/**
 * Displays verified clinic accounts backed directly by Supabase `clinic_memberships`.
 * Local SharedPreferences account authoring has been replaced with server-side roles.
 */
@Composable
internal fun ClinicAccountsPage(
    prefs: SharedPreferences,
    sessionVersion: Int = 0,
    onOpenTeam: () -> Unit = {},
    onSessionChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember(sessionVersion) { ActiveCloudSession.current }
    val activeClinic = session?.activeClinic
    val canManage = session != null && (session.isOwner || activeClinic?.role == "MANAGER")

    var members by remember { mutableStateOf<List<TeamMemberRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var editingMember by remember { mutableStateOf<TeamMemberRecord?>(null) }
    var avatarRefresh by remember { mutableIntStateOf(0) }

    fun loadMembers() {
        val currentSession = ActiveCloudSession.current ?: return
        val clinicId = currentSession.activeClinic?.id ?: return
        loading = true
        errorMessage = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ClinicTeamApi.fetchSnapshot(currentSession, clinicId).members }
            }
            result.onSuccess {
                members = it
            }.onFailure {
                errorMessage = it.localizedMessage ?: lStr("Unable to load clinic memberships.")
            }
            loading = false
        }
    }

    LaunchedEffect(activeClinic?.id, sessionVersion) {
        if (session != null && activeClinic != null) {
            loadMembers()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    L("Clinic accounts"),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    activeClinic?.name ?: (prefs.getString("clinic_name", "DentalClinics") ?: "DentalClinics"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (activeClinic != null) {
                IconButton(onClick = { loadMembers() }, enabled = !loading) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = L("Refresh"),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        session?.takeIf { it.isOwner }?.let { ownerSession ->
            OwnerClinicManagementPanel(
                session = ownerSession,
                onSessionChanged = onSessionChanged
            )
            OwnerAccessManagementPanel(session = ownerSession)
            OwnerDeviceTransferPanel(
                session = ownerSession,
                sessionVersion = sessionVersion
            )
        }

        // Cloud verification badge
        Surface(
            color = if (activeClinic != null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (activeClinic != null) Icons.Outlined.VerifiedUser else Icons.Outlined.CloudOff,
                    contentDescription = null,
                    tint = if (activeClinic != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    if (activeClinic != null) {
                        L("Synced with Supabase memberships. Roles and access are enforced server-side across all devices.")
                    } else {
                        L("Sign in online to view verified clinic memberships and manage roles across devices.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (activeClinic != null) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeClinic != null) {
            FilledTonalButton(
                onClick = onOpenTeam,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(L("Invite Dentists & Manage Team"), fontWeight = FontWeight.SemiBold)
            }
        }

        if (loading && members.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
            }
        }

        errorMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    msg,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (members.isNotEmpty()) {
            members.forEach { member ->
                val memberKey = member.userId.ifBlank { member.id }
                val cached = remember(memberKey, avatarRefresh) {
                    LocalDentistProfileCache.load(context, memberKey)
                }
                val displayName = cached?.fullName?.ifBlank { member.fullName } ?: member.fullName
                val displayPhone = cached?.phone?.ifBlank { member.phone } ?: member.phone
                val displaySpecialty = cached?.specialty?.ifBlank { member.specialty } ?: member.specialty
                val canEditThis = canManage || (session != null && member.userId == session.userId)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DentistAvatar(
                            memberKey = memberKey,
                            displayName = displayName.ifBlank { member.email },
                            avatarVersion = avatarRefresh,
                            size = 46.dp
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                displayName.ifBlank { member.email },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${member.role} · ${if (member.active) L("Active profile") else L("Inactive profile")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (member.active) ClinicTeal else MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                            if (member.email.isNotBlank()) {
                                Text(member.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (displayPhone.isNotBlank() || displaySpecialty.isNotBlank()) {
                                Text(
                                    listOf(displaySpecialty, displayPhone).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (canEditThis) {
                            IconButton(onClick = { editingMember = member }) {
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = L("Edit dentist profile"),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (canManage && session != null && member.userId != session.userId) {
                            Switch(
                                checked = member.active,
                                onCheckedChange = { newActive ->
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            runCatching { ClinicTeamApi.setMemberActive(session, member.id, newActive) }
                                        }
                                        res.onSuccess {
                                            loadMembers()
                                        }.onFailure {
                                            errorMessage = it.localizedMessage ?: lStr("Failed to update member status.")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        } else if (activeClinic != null && !loading && errorMessage == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.CloudDone, contentDescription = null, tint = ClinicTeal, modifier = Modifier.size(18.dp))
                Text(L("No clinic memberships returned yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    editingMember?.let { target ->
        EditDentistProfileDialog(
            member = target,
            session = session,
            onDismiss = { editingMember = null },
            onSaved = {
                editingMember = null
                avatarRefresh++
                loadMembers()
            }
        )
    }
}


@Composable
private fun OwnerClinicManagementPanel(
    session: SupabaseSession,
    onSessionChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showForm by remember { mutableStateOf(false) }
    var clinicName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var editingClinicId by remember { mutableStateOf<String?>(null) }
    var editingClinicName by remember { mutableStateOf("") }
    var renameBusy by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(L("My Clinics"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        L("Create and manage your own clinics without customer trial or subscription limits."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    session.clinics.size.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            session.clinics.forEach { clinic ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(clinic.name, fontWeight = FontWeight.SemiBold)
                            val clinicAccessLabel = when (clinic.accessType) {
                                "OWNER_UNLIMITED" -> L("Permanent owner clinic")
                                "OWNER_CUSTOM" -> L("Owner-managed special access")
                                else -> L("Customer clinic")
                            }
                            Text(
                                clinicAccessLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (clinic.id == session.activeClinic?.id) {
                            Text(
                                L("Current"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(
                            onClick = {
                                editingClinicId = clinic.id
                                editingClinicName = clinic.name
                                feedback = null
                            }
                        ) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = L("Rename clinic"),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                if (editingClinicId == clinic.id) {
                    OutlinedTextField(
                        value = editingClinicName,
                        onValueChange = { editingClinicName = it.take(160) },
                        label = { Text(L("Clinic name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { editingClinicId = null; editingClinicName = "" },
                            enabled = !renameBusy,
                            modifier = Modifier.weight(1f)
                        ) { Text(L("Cancel")) }
                        Button(
                            onClick = {
                                renameBusy = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            ClinicTeamApi.updateOwnerClinicName(session, clinic.id, editingClinicName)
                                            refreshOwnerSessionAfterClinicChange(context, session.activeClinicId)
                                        }
                                    }
                                    result.onSuccess {
                                        editingClinicId = null
                                        editingClinicName = ""
                                        feedbackIsError = false
                                        feedback = lStr("Clinic name updated.")
                                        onSessionChanged()
                                    }.onFailure {
                                        feedbackIsError = true
                                        feedback = it.localizedMessage ?: lStr("Could not rename clinic.")
                                    }
                                    renameBusy = false
                                }
                            },
                            enabled = !renameBusy && editingClinicName.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (renameBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text(L("Save name"))
                        }
                    }
                }
            }

            if (showForm) {
                OutlinedTextField(
                    value = clinicName,
                    onValueChange = { clinicName = it.take(160); feedback = null },
                    label = { Text(L("New clinic name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showForm = false; clinicName = ""; feedback = null },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text(L("Cancel")) }
                    Button(
                        onClick = {
                            if (clinicName.isBlank()) {
                                feedbackIsError = true
                                feedback = lStr("Enter a clinic name.")
                            } else {
                                busy = true
                                feedback = null
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val id = ClinicTeamApi.createOwnerClinic(session, clinicName)
                                            refreshOwnerSessionAfterClinicChange(context, id)
                                            id
                                        }
                                    }
                                    result.onSuccess {
                                        clinicName = ""
                                        showForm = false
                                        feedbackIsError = false
                                        feedback = lStr("Clinic created successfully.")
                                        onSessionChanged()
                                    }.onFailure {
                                        feedbackIsError = true
                                        feedback = it.localizedMessage ?: lStr("Could not create clinic.")
                                    }
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy && clinicName.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(L("Create Clinic"))
                    }
                }
            } else {
                Button(
                    onClick = { showForm = true; feedback = null },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) { Text(L("+ Create New Clinic")) }
            }

            feedback?.let {
                Text(
                    it,
                    color = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun OwnerDeviceTransferPanel(
    session: SupabaseSession,
    sessionVersion: Int
) {
    val scope = rememberCoroutineScope()
    var requests by remember { mutableStateOf<List<DeviceTransferRequest>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var busyUserId by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    fun loadRequests() {
        loading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ClinicTeamApi.fetchPendingDeviceTransfers(session) }
            }
            result.onSuccess {
                requests = it
                feedback = null
            }.onFailure {
                feedbackIsError = true
                feedback = it.localizedMessage ?: lStr("Could not load device-change requests.")
            }
            loading = false
        }
    }

    LaunchedEffect(session.userId, sessionVersion) {
        loadRequests()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L("Device Change Requests"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        L("Approve a dentist's new phone here. Their previous phone will be blocked."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { loadRequests() }, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = L("Refresh"))
                }
            }
            if (loading && requests.isEmpty()) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else if (requests.isEmpty()) {
                Text(
                    L("No pending device-change requests."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                requests.forEach { request ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(request.fullName, fontWeight = FontWeight.SemiBold)
                            if (request.email.isNotBlank()) {
                                Text(request.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (request.clinicNames.isNotEmpty()) {
                                Text(
                                    request.clinicNames.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Text(
                                "${request.currentDeviceLabel.ifBlank { lStr("Current phone") }}  →  ${request.pendingDeviceLabel.ifBlank { lStr("New phone") }}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = {
                                    busyUserId = request.userId
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching { ClinicTeamApi.approveDeviceTransfer(session, request.userId) }
                                        }
                                        result.onSuccess {
                                            feedbackIsError = false
                                            feedback = "${request.fullName}: ${lStr("new phone approved")}."
                                            loadRequests()
                                        }.onFailure {
                                            feedbackIsError = true
                                            feedback = it.localizedMessage ?: lStr("Could not approve device change.")
                                        }
                                        busyUserId = null
                                    }
                                },
                                enabled = busyUserId == null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (busyUserId == request.userId) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Text(L("Approve New Phone"))
                            }
                        }
                    }
                }
            }
            feedback?.let {
                Text(
                    it,
                    color = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
