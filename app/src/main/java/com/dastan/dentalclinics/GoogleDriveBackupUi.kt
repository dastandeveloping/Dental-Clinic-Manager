package com.dastan.dentalclinics

import android.accounts.AccountManager
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PendingDriveAction { CONNECT, BACKUP, RESTORE }

/**
 * WhatsApp-style per-clinic Google Drive backup card.
 * Each clinic chooses its own Gmail account (independent of login email),
 * saves into its own Drive folder, supports incremental uploads, restore,
 * Daily/Weekly schedule, and Wi-Fi only preference.
 */
@Composable
internal fun GoogleDriveClinicBackupCard(
    clinicId: String?,
    clinicName: String,
    dao: ClinicDao,
    totalMediaCount: Int,
    onDataChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var settings by remember(clinicId, clinicName) {
        mutableStateOf(ClinicDriveBackupStore.load(context, clinicId, clinicName))
    }
    var busy by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var showDisconnectDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var pendingEmail by remember { mutableStateOf("") }
    var pendingAction by remember { mutableStateOf<PendingDriveAction?>(null) }

    LaunchedEffect(clinicId, clinicName) {
        settings = ClinicDriveBackupStore.load(context, clinicId, clinicName)
        statusMessage = null
        progressText = null
    }

    fun reloadSettings() {
        settings = ClinicDriveBackupStore.load(context, clinicId, clinicName)
    }

    fun executeWithToken(action: PendingDriveAction, emailHint: String, accessToken: String) {
        scope.launch {
            busy = true
            statusMessage = null
            statusIsError = false
            runCatching {
                val resolvedEmail = if (emailHint.isNotBlank()) {
                    emailHint
                } else {
                    withContext(Dispatchers.IO) { GoogleDriveBackupClient.fetchAccountEmail(accessToken) }
                }
                if (resolvedEmail.isNotBlank()) {
                    ClinicDriveBackupStore.saveConnectedEmail(context, clinicId, resolvedEmail)
                }
                val finalEmail = resolvedEmail.ifBlank { settings.connectedEmail }
                when (action) {
                    PendingDriveAction.CONNECT -> {
                        progressText = null
                        reloadSettings()
                        val display = finalEmail.ifBlank { "Google Drive" }
                        statusMessage = "${lStr("Connected to")} $display"
                        statusIsError = false
                    }
                    PendingDriveAction.BACKUP -> {
                        if (!isInternetConnected(context)) {
                            error(lStr("No internet connection. Connect to Wi-Fi or mobile data and try again."))
                        }
                        if (settings.wifiOnly && !isWifiConnected(context)) {
                            error(lStr("Wi-Fi only is enabled. Connect to Wi-Fi or turn off the toggle to back up on mobile data."))
                        }
                        val result = GoogleDriveBackupClient.backUpClinicNow(
                            context = context,
                            accessToken = accessToken,
                            clinicId = clinicId,
                            clinicName = clinicName,
                            email = finalEmail,
                            dao = dao,
                            onProgress = { msg -> progressText = msg }
                        )
                        reloadSettings()
                        onDataChanged()
                        statusMessage = buildString {
                            append("${lStr("Drive backup complete")} · ↑${result.mediaUploaded} ${lStr("new")}")
                            if (result.mediaSkipped > 0) append(" · ${result.mediaSkipped} ${lStr("already backed up")}")
                            if (result.mediaFailed > 0) append(" · ${result.mediaFailed} ${lStr("skipped")}")
                        }
                        statusIsError = false
                    }
                    PendingDriveAction.RESTORE -> {
                        if (!isInternetConnected(context)) {
                            error(lStr("No internet connection. Connect to Wi-Fi or mobile data and try again."))
                        }
                        val result = GoogleDriveBackupClient.restoreClinicFromDrive(
                            context = context,
                            accessToken = accessToken,
                            clinicId = clinicId,
                            clinicName = clinicName,
                            email = finalEmail,
                            dao = dao,
                            onProgress = { msg -> progressText = msg }
                        )
                        reloadSettings()
                        onDataChanged()
                        val rec = result.recordsRestored
                        val recText = if (rec != null) {
                            "+${rec.patientsAdded} ${lStr("Patients")}, +${rec.appointmentsAdded} ${lStr("Visits")}, +${rec.invoicesAdded} ${lStr("Invoices")}"
                        } else {
                            lStr("Records checked")
                        }
                        statusMessage = "${lStr("Restore complete")}: $recText · ↓${result.mediaDownloaded} ${lStr("media files")}"
                        statusIsError = false
                    }
                }
            }.onFailure { err ->
                if (err.message?.contains("expired", ignoreCase = true) == true) {
                    GoogleDriveAuthHelper.clearTokenBestEffort(context, accessToken)
                }
                statusMessage = err.localizedMessage ?: lStr("Google Drive request failed.")
                statusIsError = true
            }
            busy = false
            progressText = null
            pendingAction = null
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val action = pendingAction ?: PendingDriveAction.CONNECT
        val emailHint = pendingEmail.ifBlank { settings.connectedEmail }
        val tokenRes = GoogleDriveAuthHelper.extractTokenFromIntent(
            context = context,
            data = activityResult.data,
            resultCode = activityResult.resultCode
        )
        tokenRes.onSuccess { token ->
            executeWithToken(action, emailHint, token)
        }.onFailure { err ->
            busy = false
            progressText = null
            pendingAction = null
            statusMessage = err.localizedMessage ?: lStr("Unable to authorize Google Drive.")
            statusIsError = true
        }
    }

    fun startAuthorizedAction(action: PendingDriveAction, email: String) {
        pendingAction = action
        pendingEmail = email
        busy = true
        statusMessage = null
        progressText = lStr("Authorizing Google Drive…")
        scope.launch {
            when (val outcome = GoogleDriveAuthHelper.authorize(context, email)) {
                is DriveAuthOutcome.Authorized -> {
                    executeWithToken(action, email, outcome.accessToken)
                }
                is DriveAuthOutcome.NeedsResolution -> {
                    val intentSender = outcome.result.pendingIntent?.intentSender
                    if (intentSender != null) {
                        runCatching {
                            consentLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                        }.onFailure { err ->
                            busy = false
                            progressText = null
                            pendingAction = null
                            statusMessage = err.localizedMessage ?: lStr("Unable to open Google Drive permission screen.")
                            statusIsError = true
                        }
                    } else {
                        busy = false
                        progressText = null
                        pendingAction = null
                        statusMessage = lStr("Google Drive permission screen is unavailable.")
                        statusIsError = true
                    }
                }
                is DriveAuthOutcome.Failed -> {
                    busy = false
                    progressText = null
                    pendingAction = null
                    statusMessage = outcome.message
                    statusIsError = true
                }
            }
        }
    }

    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val chosenEmail = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME).orEmpty().trim()
            if (chosenEmail.isNotBlank()) {
                startAuthorizedAction(PendingDriveAction.CONNECT, chosenEmail)
            }
        }
    }

    fun openAccountPicker() {
        runCatching {
            accountPickerLauncher.launch(
                GoogleDriveAuthHelper.createAccountPickerIntent(settings.connectedEmail.ifBlank { null })
            )
        }.onFailure {
            // Fallback directly to Play Services authorization screen if AccountManager picker is unavailable
            startAuthorizedAction(PendingDriveAction.CONNECT, "")
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = if (settings.isConnected) 1.5.dp else 1.dp,
            color = if (settings.isConnected) ClinicTeal.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (settings.isConnected) ClinicTeal.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (settings.isConnected) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = if (settings.isConnected) ClinicTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        L("Google Drive Backup"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "$clinicName · ${L("Separate Gmail & folder per clinic")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Dedicated Drive folder pill
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = ClinicTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        settings.folderDisplayPath,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Connected Gmail row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Outlined.AccountCircle,
                    contentDescription = null,
                    tint = if (settings.isConnected) ClinicTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        if (settings.isConnected) settings.connectedEmail else L("Not connected"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (settings.isConnected) {
                            "${L("Backed up")}: ${settings.backedUpMediaCount} / $totalMediaCount ${L("media files")}"
                        } else {
                            L("Pick any Gmail on this phone — separate from your login email.")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!settings.lastBackupAtLabel.isNullOrBlank()) {
                InfoPillRow(
                    Icons.Outlined.CloudUpload,
                    "${L("Last backup")}: ${settings.lastBackupAtLabel}",
                    ClinicTeal
                )
            }
            if (settings.lastBackupSummary.isNotBlank()) {
                Text(
                    settings.lastBackupSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Live progress banner
            if (busy && !progressText.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            progressText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Result / Error banner
            statusMessage?.let { msg ->
                val showSetupInfo = statusIsError && GoogleDriveAuthHelper.shouldShowSetupHelp(msg)
                val sha1 = remember(showSetupInfo) { if (showSetupInfo) getAppSigningSha1(context) else null }
                var sha1Copied by remember(msg) { mutableStateOf(false) }

                Surface(
                    color = if (statusIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (statusIsError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (showSetupInfo && !sha1.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        "${L("Package")}: ${context.packageName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "${L("App SHA-1")}: $sha1",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(
                                        onClick = {
                                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                                as? android.content.ClipboardManager
                                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("App SHA-1", sha1))
                                            sha1Copied = true
                                        },
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .heightIn(min = 48.dp)
                                            .testTag("drive_copy_sha1_button")
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (sha1Copied) L("Copied") else L("Copy SHA-1"))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Primary actions
            if (settings.isConnected) {
                Button(
                    onClick = { startAuthorizedAction(PendingDriveAction.BACKUP, settings.connectedEmail) },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = ClinicTeal, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("drive_backup_now_button")
                ) {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L("Back up now"), fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { showRestoreDialog = true },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("drive_restore_button")
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L("Restore"), maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { openAccountPicker() },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("drive_change_gmail_button")
                    ) {
                        Text(L("Change Gmail"), maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = { openAccountPicker() },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = ClinicTeal, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("drive_connect_gmail_button")
                ) {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L("Connect Gmail for Drive Backup"), fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // WhatsApp-style schedule & Wi-Fi only
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    L("Automatic backup schedule"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val schedules = DriveBackupSchedule.entries
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    schedules.forEachIndexed { index, choice ->
                        SegmentedButton(
                            selected = settings.schedule == choice,
                            onClick = {
                                ClinicDriveBackupStore.saveSchedule(context, clinicId, choice)
                                reloadSettings()
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = schedules.size),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(L(choice.labelKey), maxLines = 1)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Wifi, contentDescription = null, tint = ClinicTeal, modifier = Modifier.size(18.dp))
                        Text(
                            L("Back up over Wi-Fi only"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Switch(
                        checked = settings.wifiOnly,
                        onCheckedChange = { checked ->
                            ClinicDriveBackupStore.saveWifiOnly(context, clinicId, checked)
                            reloadSettings()
                        }
                    )
                }
            }

            if (settings.isConnected) {
                TextButton(
                    onClick = { showDisconnectDialog = true },
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L("Disconnect Gmail"))
                }
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text(L("Restore from Google Drive?"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "${L("This checks")} ${settings.folderDisplayPath} ${L("and adds any missing patients, appointments, invoices, X-rays, and photos into")} $clinicName. ${L("Existing records on this device will stay safe.")}"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreDialog = false
                        startAuthorizedAction(PendingDriveAction.RESTORE, settings.connectedEmail)
                    }
                ) {
                    Text(L("Restore now"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text(L("Cancel"))
                }
            }
        )
    }

    if (showDisconnectDialog) {
        AlertDialog(
            onDismissRequest = { showDisconnectDialog = false },
            title = { Text(L("Disconnect Google Drive?"), fontWeight = FontWeight.Bold) },
            text = {
                Text("${L("Only")} $clinicName ${L("will be disconnected. Files already saved in Google Drive will not be deleted.")}")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    onClick = {
                        val oldEmail = settings.connectedEmail
                        showDisconnectDialog = false
                        GoogleDriveAuthHelper.revokeBestEffort(context, oldEmail)
                        ClinicDriveBackupStore.disconnect(context, clinicId)
                        reloadSettings()
                        statusMessage = lStr("Disconnected Google Drive for this clinic.")
                        statusIsError = false
                    }
                ) {
                    Text(L("Disconnect"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectDialog = false }) {
                    Text(L("Cancel"))
                }
            }
        )
    }
}
