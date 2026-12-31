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
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.ui.platform.testTag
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
    onSessionChanged: () -> Unit = {},
    onOpenTeam: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember(sessionVersion) { ActiveCloudSession.current }
    val activeClinic = session?.activeClinic
    val canManage = session != null && (session.isOwner || activeClinic?.role == "MANAGER")

    var members by remember { mutableStateOf<List<TeamMemberRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var ownerStatusMessage by remember { mutableStateOf<String?>(null) }
    var editingMember by remember { mutableStateOf<TeamMemberRecord?>(null) }
    var showCreateClinicDialog by remember { mutableStateOf(false) }
    var createClinicInitialCategory by remember { mutableStateOf(ClinicCategory.OWNER_OWNED) }
    var editingClinicAccess by remember { mutableStateOf<AuthorizedClinic?>(null) }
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

        if (session?.isOwner == true) {
            val myClinics = session.clinics.filter { it.isOwnerClinic }
            val customerClinics = session.clinics.filterNot { it.isOwnerClinic }

            ownerStatusMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        msg,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            // Card 1: Owner's own clinics (permanent free access, unlimited dentists)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.2.dp, ClinicTeal.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Verified,
                                    contentDescription = null,
                                    tint = ClinicTeal,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    L("Platform Owner"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ClinicTeal
                                )
                            }
                            Text(
                                L("My Clinics (Permanent)"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                createClinicInitialCategory = ClinicCategory.OWNER_OWNED
                                showCreateClinicDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("accounts_add_my_clinic_button")
                        ) {
                            Icon(Icons.Outlined.AddBusiness, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L("My Clinic"), fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    Text(
                        L("Your own dental clinics. Permanent free access, never expire, and include unlimited dentists."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (myClinics.isEmpty()) {
                        Text(
                            L("No personal clinics marked yet. Tap Add New Clinic → My Clinic, or tap settings on an existing clinic to mark it as yours."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        myClinics.forEach { clinic ->
                            OwnerClinicCardRow(
                                clinic = clinic,
                                isCurrent = clinic.id == activeClinic?.id,
                                onEdit = { editingClinicAccess = clinic },
                                onSwitch = {
                                    persistActiveClinicSelection(context, clinic.id)
                                    ownerStatusMessage = "${lStr("Switched to")} ${clinic.name}"
                                    onSessionChanged()
                                }
                            )
                        }
                    }
                }
            }

            // Card 2: External customer clinics (future buyers who purchase or trial the app)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                L("App buyers & trials"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                L("Customer Clinics"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Button(
                            onClick = {
                                createClinicInitialCategory = ClinicCategory.CUSTOMER
                                showCreateClinicDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("accounts_add_clinic_button")
                        ) {
                            Icon(Icons.Outlined.AddBusiness, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L("Add New Clinic"), fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    Text(
                        L("External clinics that buy or try DentalClinics. 14-day trial by default, custom duration or unlimited, 1 clinic per buyer, extra dentists for an additional fee. Expired clinics keep all data."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (customerClinics.isEmpty()) {
                        Text(
                            L("No customer clinics yet. Create one when a new buyer purchases or tries the app."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        customerClinics.forEach { clinic ->
                            OwnerClinicCardRow(
                                clinic = clinic,
                                isCurrent = clinic.id == activeClinic?.id,
                                onEdit = { editingClinicAccess = clinic },
                                onSwitch = {
                                    persistActiveClinicSelection(context, clinic.id)
                                    ownerStatusMessage = "${lStr("Switched to")} ${clinic.name}"
                                    onSessionChanged()
                                }
                            )
                        }
                    }
                }
            }
        }

        if (activeClinic != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClinicAccessBadge(activeClinic)
                DentistSeatBadge(activeClinic)
            }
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

    if (showCreateClinicDialog && session != null) {
        OwnerCreateClinicDialog(
            session = session,
            initialCategory = createClinicInitialCategory,
            onDismiss = { showCreateClinicDialog = false },
            onCreated = { created ->
                showCreateClinicDialog = false
                ownerStatusMessage = buildString {
                    append("${created.clinic.name} — ${lStr("Clinic created.")}")
                    if (created.inviteSent) {
                        append(" ${lStr("Manager invitation sent.")}")
                    } else if (created.note.isNotBlank()) {
                        append(" ${created.note}")
                    }
                }
                onSessionChanged()
            }
        )
    }

    editingClinicAccess?.let { target ->
        if (session != null) {
            OwnerEditClinicAccessDialog(
                clinic = target,
                session = session,
                onDismiss = { editingClinicAccess = null },
                onUpdated = { updated ->
                    editingClinicAccess = null
                    ownerStatusMessage = when {
                        updated.isOwnerClinic -> "${updated.name}: ${lStr("Moved to My Clinics (Permanent access).")}"
                        isAccessReadOnly(updated.effectiveAccess()) -> "${updated.name}: ${lStr("Marked expired. All clinic data is retained.")}"
                        else -> "${updated.name}: ${lStr("Clinic access updated.")}"
                    }
                    onSessionChanged()
                }
            )
        }
    }
}

@Composable
private fun OwnerClinicCardRow(
    clinic: AuthorizedClinic,
    isCurrent: Boolean,
    onEdit: () -> Unit,
    onSwitch: () -> Unit
) {
    val feeLabel = formatExtraSeatFee(clinic.extraSeatFeeAmount, clinic.extraSeatFeeCurrency)
    Surface(
        color = when {
            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            clinic.isOwnerClinic -> ClinicTeal.copy(alpha = 0.08f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = when {
            isCurrent -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            clinic.isOwnerClinic -> BorderStroke(1.dp, ClinicTeal.copy(alpha = 0.35f))
            else -> null
        },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Outlined.Business,
                    contentDescription = null,
                    tint = if (clinic.isOwnerClinic) ClinicTeal else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        clinic.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ClinicAccessBadge(clinic)
                        DentistSeatBadge(clinic)
                    }
                    if (!clinic.isOwnerClinic) {
                        val exp = formatExpiryDate(clinic.expiresAtMillis)
                        if ((!clinic.isUnlimited && exp.isNotBlank()) || feeLabel.isNotBlank()) {
                            Text(
                                buildString {
                                    if (!clinic.isUnlimited && exp.isNotBlank()) append(exp)
                                    if (feeLabel.isNotBlank()) {
                                        if (isNotEmpty()) append(" · ")
                                        append("${L("Extra dentist fee")}: $feeLabel")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_clinic_access_${clinic.id}")
                ) {
                    Icon(
                        Icons.Outlined.Settings,
                        contentDescription = L("Manage clinic access"),
                        tint = if (clinic.isOwnerClinic) ClinicTeal else MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (isCurrent) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ClinicTeal.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = ClinicTeal,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                L("Current clinic"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ClinicTeal
                            )
                        }
                    }
                } else {
                    FilledTonalButton(
                        onClick = onSwitch,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("switch_to_clinic_${clinic.id}")
                    ) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L("Switch to this clinic"), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}
