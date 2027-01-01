package com.dastan.dentalclinics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Patterns
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ClinicTeamScreen(
    sessionVersion: Int,
    onSessionChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember(sessionVersion) { ActiveCloudSession.current }
    val activeClinic = session?.activeClinic
    val canManage = session != null && (session.isOwner || activeClinic?.role == "MANAGER")

    var snapshot by remember { mutableStateOf<TeamSnapshot?>(null) }
    var loading by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var showSwitchClinicDialog by remember { mutableStateOf(false) }

    // Manager tools: shareable link, direct account creation, or email invitation.
    var inviteTab by remember { mutableIntStateOf(0) } // 0 = Link, 1 = Direct Add, 2 = Email invitation
    var inviteName by remember { mutableStateOf("") }
    var inviteEmail by remember { mutableStateOf("") }
    var invitePhone by remember { mutableStateOf("") }
    var inviteSpecialty by remember { mutableStateOf("") }
    var inviteRole by remember { mutableStateOf("DENTIST") }
    var inviteBusy by remember { mutableStateOf(false) }
    var generatedInvite by remember { mutableStateOf<InviteLinkResult?>(null) }
    var createdCredentials by remember { mutableStateOf<DirectDentistCredentials?>(null) }
    var editingMember by remember { mutableStateOf<TeamMemberRecord?>(null) }
    var avatarRefresh by remember { mutableIntStateOf(0) }

    fun loadTeam() {
        val cachedSession = ActiveCloudSession.current ?: return
        loading = true
        feedback = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val currentSession = SupabaseMultiRoleAuth.refreshForApi(context, cachedSession)
                    val clinicId = currentSession.activeClinic?.id
                        ?: throw IllegalStateException("No active clinic is selected.")
                    ClinicTeamApi.fetchSnapshot(currentSession, clinicId)
                }
            }
            result.onSuccess {
                snapshot = it
            }.onFailure {
                feedbackIsError = true
                feedback = it.localizedMessage ?: lStr("Could not load clinic team.")
            }
            loading = false
        }
    }

    LaunchedEffect(activeClinic?.id, sessionVersion) {
        if (session != null && activeClinic != null) {
            loadTeam()
        }
    }

    if (session == null || activeClinic == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                L("Team & Invitations"),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                L("Sign in online to manage your clinic team and invite dentists."),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onBack) { Text(L("Back")) }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = L("Back"),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    L("Team & Invitations"),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { loadTeam() }, enabled = !loading) {
                Icon(
                    Icons.Outlined.Refresh,
                    contentDescription = L("Refresh"),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Active clinic card + switcher
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(clinicHeroGradient())
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Business,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        activeClinic.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${if (session.isOwner) "OWNER" else activeClinic.role}  ·  ${activeClinic.subscriptionStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClinicTealLight,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (session.clinics.size > 1) {
                    FilledTonalButton(
                        onClick = { showSwitchClinicDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White.copy(alpha = 0.2f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            Icons.Outlined.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(L("Switch"), maxLines = 1)
                    }
                }
            }
        }

        // Status feedback banner
        feedback?.let { msg ->
            Surface(
                color = if (feedbackIsError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (feedbackIsError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (feedbackIsError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }
            }
        }

        // Invite card (Managers & Owners only)
        if (canManage) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            if (session.isOwner) L("Invite Manager or Dentist") else L("Invite Dentist"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf(L("Invite Link"), L("Direct Add"), L("Email Invite")).forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = inviteTab == idx,
                                onClick = { inviteTab = idx; feedback = null; generatedInvite = null; createdCredentials = null },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                                icon = {
                                    Icon(
                                        imageVector = when (idx) {
                                            0 -> Icons.Outlined.Link
                                            1 -> Icons.Outlined.PersonAdd
                                            else -> Icons.Outlined.Email
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            ) { Text(label, maxLines = 1) }
                        }
                    }

                    when (inviteTab) {
                        0 -> Text(
                            L("Create a shareable link. The dentist registers with their own email and password, then waits for your approval. Each link can be used once and is bound to the first device."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        1 -> {
                            Text(
                                L("Create the Dentist account now. Full name and phone are required; email and specialty are optional. Share the one-time password with the Dentist privately."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = inviteName,
                                onValueChange = { inviteName = it },
                                label = { Text(L("Full name *")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = invitePhone,
                                onValueChange = { invitePhone = it },
                                label = { Text(L("Phone number *")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = inviteEmail,
                                onValueChange = { inviteEmail = it },
                                label = { Text(L("Email address (optional)")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = inviteSpecialty,
                                onValueChange = { inviteSpecialty = it },
                                label = { Text(L("Specialty (optional)")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        else -> {
                            if (session.isOwner) {
                                Text(L("Assign role"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    listOf("DENTIST" to L("Dentist"), "MANAGER" to L("Manager")).forEachIndexed { idx, option ->
                                        SegmentedButton(
                                            selected = inviteRole == option.first,
                                            onClick = { inviteRole = option.first; feedback = null },
                                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2)
                                        ) { Text(option.second, maxLines = 1) }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = inviteName,
                                onValueChange = { inviteName = it },
                                label = { Text(L("Full name *")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = inviteEmail,
                                onValueChange = { inviteEmail = it },
                                label = { Text(L("Email address *")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = invitePhone,
                                onValueChange = { invitePhone = it },
                                label = { Text(L("Phone (optional)")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = inviteSpecialty,
                                onValueChange = { inviteSpecialty = it },
                                label = { Text(L("Specialty (optional)")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    val validOptionalEmail = inviteEmail.isBlank() ||
                        Patterns.EMAIL_ADDRESS.matcher(inviteEmail.trim()).matches()
                    val canSubmit = !inviteBusy && when (inviteTab) {
                        0 -> true
                        1 -> inviteName.isNotBlank() && invitePhone.isNotBlank() && validOptionalEmail
                        else -> inviteName.isNotBlank() &&
                            Patterns.EMAIL_ADDRESS.matcher(inviteEmail.trim()).matches()
                    }

                    Button(
                        onClick = {
                            inviteBusy = true
                            feedback = null
                            generatedInvite = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val freshSession = SupabaseMultiRoleAuth.refreshForApi(context, session)
                                        val freshClinicId = freshSession.activeClinic?.id
                                            ?: throw IllegalStateException("No active clinic is selected.")
                                        when (inviteTab) {
                                            0 -> Pair(
                                                ClinicTeamApi.createInviteLink(session = freshSession, clinicId = freshClinicId),
                                                null as DirectDentistCredentials?
                                            )
                                            1 -> Pair(
                                                null as InviteLinkResult?,
                                                ClinicTeamApi.addDentistDirect(
                                                    session = freshSession,
                                                    clinicId = freshClinicId,
                                                    fullName = inviteName,
                                                    phone = invitePhone,
                                                    email = inviteEmail,
                                                    specialty = inviteSpecialty
                                                )
                                            )
                                            else -> {
                                                ClinicTeamApi.sendDirectInvite(
                                                    session = freshSession,
                                                    clinicId = freshClinicId,
                                                    role = if (freshSession.isOwner) inviteRole else "DENTIST",
                                                    fullName = inviteName,
                                                    email = inviteEmail,
                                                    phone = invitePhone,
                                                    specialty = inviteSpecialty
                                                )
                                                Pair(null, null)
                                            }
                                        }
                                    }
                                }
                                res.onSuccess { (linkResult, credentials) ->
                                    feedbackIsError = false
                                    generatedInvite = linkResult
                                    createdCredentials = credentials
                                    feedback = when (inviteTab) {
                                        0 -> lStr("Single-use invite link ready (expires in 72h). Share it privately.")
                                        1 -> lStr("Dentist account created. Copy the temporary password now; it is shown only once.")
                                        else -> lStr("Email invitation sent or existing account assigned.")
                                    }
                                    inviteName = ""
                                    inviteEmail = ""
                                    invitePhone = ""
                                    inviteSpecialty = ""
                                    loadTeam()
                                }.onFailure {
                                    feedbackIsError = true
                                    feedback = it.localizedMessage ?: lStr("Invitation failed.")
                                }
                                inviteBusy = false
                            }
                        },
                        enabled = canSubmit,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                    ) {
                        if (inviteBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(
                                when (inviteTab) {
                                    0 -> L("Generate invite link")
                                    1 -> L("Create Dentist account")
                                    else -> L("Send invitation")
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    createdCredentials?.let { credentials ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(L("New Dentist login details"), fontWeight = FontWeight.Bold)
                                Text("${L("Dentist")}: ${credentials.fullName}")
                                Text("${L("Login with phone")}: ${credentials.loginIdentifier}")
                                Text("${L("Temporary password")}: ${credentials.temporaryPassword}", fontWeight = FontWeight.Bold)
                                FilledTonalButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val details = "${credentials.fullName}\nLogin: ${credentials.loginIdentifier}\nTemporary password: ${credentials.temporaryPassword}"
                                        cm.setPrimaryClip(ClipData.newPlainText("DentalClinics Dentist Login", details))
                                        Toast.makeText(context, lStr("Login details copied"), Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(L("Copy login details"))
                                }
                                Text(
                                    L("Ask the Dentist to sign in with this phone number and change the temporary password after the first login."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Generated single-use direct app link + web fallback box
                    generatedInvite?.let { invite ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    L("Direct app link"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    invite.appLink,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${L("Web link")}: ${invite.webLink}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("DentalClinics Invite", invite.appLink))
                                            Toast.makeText(context, lStr("Invite link copied"), Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(L("Copy"))
                                    }
                                    Button(
                                        onClick = {
                                            val shareText = buildString {
                                                appendLine("You're invited to join ${activeClinic.name} on DentalClinics.")
                                                appendLine()
                                                appendLine("Open in app:")
                                                appendLine(invite.appLink)
                                                appendLine()
                                                appendLine("Or open in browser:")
                                                append(invite.webLink)
                                            }
                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                            }
                                            context.startActivity(Intent.createChooser(share, lStr("Share")))
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(L("Share"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (loading && snapshot == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
            }
        }

        val pendingRequests = snapshot?.joinRequests?.filter { it.status == "PENDING" }.orEmpty()
        if (pendingRequests.isNotEmpty() && canManage) {
            Text(
                "${L("Pending requests")} (${pendingRequests.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            pendingRequests.forEach { req ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(req.fullName, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(req.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (req.specialty.isNotBlank() || req.phone.isNotBlank()) {
                            Text(
                                listOf(req.specialty, req.phone).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val r = withContext(Dispatchers.IO) {
                                            runCatching { ClinicTeamApi.reviewJoinRequest(session, req.id, true) }
                                        }
                                        r.onSuccess {
                                            feedbackIsError = false
                                            feedback = "${req.fullName} — ${lStr("Approved")}"
                                            loadTeam()
                                        }.onFailure {
                                            feedbackIsError = true
                                            feedback = it.localizedMessage ?: lStr("Approval failed.")
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text(L("Approve")) }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val r = withContext(Dispatchers.IO) {
                                            runCatching { ClinicTeamApi.reviewJoinRequest(session, req.id, false) }
                                        }
                                        r.onSuccess {
                                            feedbackIsError = false
                                            feedback = "${req.fullName} — ${lStr("Rejected")}"
                                            loadTeam()
                                        }.onFailure {
                                            feedbackIsError = true
                                            feedback = it.localizedMessage ?: lStr("Action failed.")
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text(L("Reject")) }
                        }
                    }
                }
            }
        }

        val activeInvites = snapshot?.invitations?.filter { it.redeemedAt == null && it.revokedAt == null }.orEmpty()
        if (activeInvites.isNotEmpty() && canManage) {
            Text(
                "${L("Active invitations")} (${activeInvites.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            activeInvites.forEach { inv ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                inv.fullName.ifBlank { inv.email.ifBlank { L("Open Dentist Invite") } },
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${inv.role} · ${L("Expires")} ${inv.expiresAt.take(10)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                val r = withContext(Dispatchers.IO) {
                                    runCatching { ClinicTeamApi.revokeInvitation(session, inv.id) }
                                }
                                r.onSuccess {
                                    feedbackIsError = false
                                    feedback = lStr("Invitation revoked.")
                                    loadTeam()
                                }.onFailure {
                                    feedbackIsError = true
                                    feedback = it.localizedMessage ?: lStr("Could not revoke invite.")
                                }
                            }
                        }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = L("Revoke"),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Team roster
        val members = snapshot?.members.orEmpty()
        Text(
            "${L("Team members")} (${members.size})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (members.isEmpty() && !loading) {
            Text(
                L("No team members found for this clinic yet."),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        members.forEach { member ->
            val memberKey = member.userId.ifBlank { member.id }
            val cachedProfile = remember(memberKey, avatarRefresh) {
                LocalDentistProfileCache.load(context, memberKey)
            }
            val displayName = cachedProfile?.fullName?.ifBlank { member.fullName } ?: member.fullName
            val displayPhone = cachedProfile?.phone?.ifBlank { member.phone } ?: member.phone
            val displaySpecialty = cachedProfile?.specialty?.ifBlank { member.specialty } ?: member.specialty
            val canEditThis = canManage || member.userId == session.userId

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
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
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            member.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            listOf(member.role, displaySpecialty, displayPhone)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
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
                    if (canManage && member.userId != session.userId) {
                        Switch(
                            checked = member.active,
                            onCheckedChange = { newActive ->
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) {
                                        runCatching { ClinicTeamApi.setMemberActive(session, member.id, newActive) }
                                    }
                                    r.onSuccess {
                                        feedbackIsError = false
                                        feedback = "${displayName.ifBlank { member.email }} — ${lStr("Updated")}"
                                        loadTeam()
                                    }.onFailure {
                                        feedbackIsError = true
                                        feedback = it.localizedMessage ?: lStr("Update failed.")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    editingMember?.let { target ->
        EditDentistProfileDialog(
            member = target,
            session = session,
            onDismiss = { editingMember = null },
            onSaved = { msg ->
                editingMember = null
                avatarRefresh++
                feedbackIsError = false
                feedback = msg
                loadTeam()
            }
        )
    }

    if (showSwitchClinicDialog) {
        ClinicSwitcherDialog(
            clinics = session.clinics,
            activeClinicId = activeClinic.id,
            onDismiss = { showSwitchClinicDialog = false },
            onSelect = { chosen ->
                persistActiveClinicSelection(context, chosen.id)
                showSwitchClinicDialog = false
                onSessionChanged()
            }
        )
    }
}

@Composable
internal fun ClinicSwitcherDialog(
    clinics: List<AuthorizedClinic>,
    activeClinicId: String,
    onDismiss: () -> Unit,
    onAddClinic: (() -> Unit)? = null,
    onSelect: (AuthorizedClinic) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L("Switch clinic"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                clinics.forEachIndexed { index, clinic ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(clinic) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = clinic.id == activeClinicId,
                            onClick = { onSelect(clinic) }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(clinic.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${clinic.role} · ${clinic.subscriptionStatus}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (index < clinics.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onAddClinic != null) {
                    TextButton(onClick = onAddClinic) { Text(L("Add clinic")) }
                }
                TextButton(onClick = onDismiss) { Text(L("Close")) }
            }
        }
    )
}
