package com.dastan.dentalclinics

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DentistAvatar(
    memberKey: String,
    displayName: String,
    avatarVersion: Int = 0,
    size: Dp = 44.dp
) {
    val context = LocalContext.current
    val bitmap = remember(memberKey, avatarVersion) { DentistAvatarStore.load(context, memberKey) }
    val initials = remember(displayName) {
        displayName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifBlank { "DR" }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            Text(
                text = initials,
                style = if (size >= 64.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun EditDentistProfileDialog(
    member: TeamMemberRecord,
    session: SupabaseSession?,
    onDismiss: () -> Unit,
    onSaved: (updatedMessage: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val memberKey = member.userId.ifBlank { member.id }
    val cached = remember(memberKey) { LocalDentistProfileCache.load(context, memberKey) }

    var fullName by remember { mutableStateOf(cached?.fullName?.ifBlank { member.fullName } ?: member.fullName) }
    var phone by remember { mutableStateOf(cached?.phone?.ifBlank { member.phone } ?: member.phone) }
    var specialty by remember { mutableStateOf(cached?.specialty?.ifBlank { member.specialty } ?: member.specialty) }
    var avatarVersion by remember { mutableIntStateOf(0) }
    var hasPhoto by remember { mutableStateOf(DentistAvatarStore.load(context, memberKey) != null) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val saved = DentistAvatarStore.saveFromUri(context, memberKey, uri)
            if (saved) {
                hasPhoto = true
                avatarVersion++
                errorMessage = null
            } else {
                errorMessage = lStr("Could not save selected photo.")
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(L("Edit dentist profile"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DentistAvatar(
                    memberKey = memberKey,
                    displayName = fullName.ifBlank { member.email },
                    avatarVersion = avatarVersion,
                    size = 78.dp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasPhoto) L("Change photo") else L("Add photo"))
                    }
                    if (hasPhoto) {
                        OutlinedButton(
                            onClick = {
                                DentistAvatarStore.remove(context, memberKey)
                                hasPhoto = false
                                avatarVersion++
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = L("Remove photo"),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Text(
                    L("Profile photo is optional and stored on this device."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; errorMessage = null },
                    label = { Text(L("Full name")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = specialty,
                    onValueChange = { specialty = it },
                    label = { Text(L("Specialty")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(L("Phone number")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (fullName.isBlank()) {
                        errorMessage = lStr("Full name is required.")
                        return@Button
                    }
                    busy = true
                    errorMessage = null
                    LocalDentistProfileCache.save(context, memberKey, fullName, phone, specialty)
                    scope.launch {
                        if (session != null && member.id.isNotBlank()) {
                            val remoteRes = withContext(Dispatchers.IO) {
                                runCatching {
                                    ClinicTeamApi.updateMemberProfile(
                                        session = session,
                                        membershipId = member.id,
                                        fullName = fullName,
                                        phone = phone,
                                        specialty = specialty
                                    )
                                }
                            }
                            busy = false
                            if (remoteRes.isSuccess) {
                                onSaved(lStr("Profile saved."))
                            } else {
                                onSaved(lStr("Saved on this device."))
                            }
                        } else {
                            busy = false
                            onSaved(lStr("Profile saved."))
                        }
                    }
                },
                enabled = !busy
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(L("Save changes"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(L("Cancel")) }
        }
    )
}

@Composable
internal fun JoinWithInviteDialog(
    initialInput: String,
    onDismiss: () -> Unit,
    onAccepted: (email: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var inviteInput by remember(initialInput) { mutableStateOf(initialInput) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var showWebFallback by remember { mutableStateOf(false) }

    val extractedToken = remember(inviteInput) { extractInviteTokenFromInput(inviteInput) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text(L("Join clinic with invite"), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = inviteInput,
                    onValueChange = { inviteInput = it; feedback = null; showWebFallback = false },
                    label = { Text(L("Invite link or code")) },
                    placeholder = { Text("dentalclinics://invite?token=...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; feedback = null },
                    label = { Text(L("Full name")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; feedback = null },
                    label = { Text(L("Email address")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; feedback = null },
                    label = { Text(L("Password")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(L("Phone (optional)")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = specialty,
                    onValueChange = { specialty = it },
                    label = { Text(L("Specialty (optional)")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                feedback?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            msg,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                if (showWebFallback && !extractedToken.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = {
                            val webUrl = ClinicTeamApi.buildWebInviteLink(extractedToken)
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Open invite in browser"))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val token = extractedToken
                    if (token.isNullOrBlank()) {
                        feedback = lStr("Paste a valid invite link or code.")
                        return@Button
                    }
                    if (fullName.isBlank() || !email.contains("@") || password.length < 6) {
                        feedback = lStr("Enter your full name, valid email, and password (6+ characters).")
                        return@Button
                    }
                    busy = true
                    feedback = null
                    showWebFallback = false
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                ClinicTeamApi.acceptInvitation(
                                    token = token,
                                    fullName = fullName,
                                    email = email,
                                    password = password,
                                    phone = phone,
                                    specialty = specialty,
                                    deviceId = ClinicDeviceIdentity.id(),
                                    deviceLabel = ClinicDeviceIdentity.label()
                                )
                            }
                        }
                        busy = false
                        res.onSuccess {
                            PendingInviteBridge.clear()
                            android.widget.Toast.makeText(
                                context,
                                lStr("Your account is created. Check your email if confirmation is required, then sign in. The clinic Manager must approve your request."),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                            onAccepted(email.trim())
                        }.onFailure { err ->
                            feedback = err.localizedMessage ?: lStr("Could not accept invite directly.")
                            showWebFallback = true
                        }
                    }
                },
                enabled = !busy
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(L("Accept invite"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(L("Cancel")) }
        }
    )
}
