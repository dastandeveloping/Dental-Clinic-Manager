package com.dastan.dentalclinics

import android.content.Intent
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ClinicBackupScreen(
    clinicId: String?,
    clinicName: String,
    dao: ClinicDao,
    totalMediaCount: Int,
    patientsCount: Int,
    appointmentsCount: Int,
    invoicesCount: Int,
    paymentsCount: Int,
    lastBackupAt: String?,
    lastSyncAt: String?,
    busy: Boolean,
    statusMessage: String?,
    statusIsError: Boolean,
    restorePreview: ClinicBackupPreview?,
    onExportBackup: () -> Unit,
    onPickRestoreFile: () -> Unit,
    onConfirmRestore: (ClinicBackupPreview) -> Unit,
    onDismissRestore: () -> Unit,
    onDriveDataChanged: () -> Unit,
    onOpenMediaExport: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SubScreenHeader(title = L("Backup & Restore"), onBack = onBack)

        // Backup hero banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(clinicHeroGradient())
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Backup,
                            contentDescription = null,
                            tint = ClinicTealLight,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            L("Cloud & Device Backup"),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            L("Save a complete copy of your clinic data to Google Drive or your device."),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    BackupMiniStat(L("Patients"), patientsCount.toString(), Modifier.weight(1f))
                    BackupMiniStat(L("Visits"), appointmentsCount.toString(), Modifier.weight(1f))
                    BackupMiniStat(L("Invoices"), invoicesCount.toString(), Modifier.weight(1f))
                    BackupMiniStat(L("Payments"), paymentsCount.toString(), Modifier.weight(1f))
                }
            }
        }

        // Status message
        statusMessage?.let { msg ->
            Surface(
                color = if (statusIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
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
            }
        }

        // WhatsApp-style per-clinic Google Drive Backup (separate Gmail & folder per clinic)
        GoogleDriveClinicBackupCard(
            clinicId = clinicId,
            clinicName = clinicName,
            dao = dao,
            totalMediaCount = totalMediaCount,
            onDataChanged = onDriveDataChanged
        )

        // Manual File Export / Restore Card (Fallback)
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
                Text(
                    L("Manual File Backup (.json)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    L("Choose Google Drive inside the Android save dialog to store a full backup file of your patients, appointments, invoices, payments, treatments, and odontogram charts."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!lastBackupAt.isNullOrBlank()) {
                    InfoPillRow(Icons.Outlined.CloudDone, "${L("Last backup")}: $lastBackupAt", ClinicTeal)
                }
                if (!lastSyncAt.isNullOrBlank()) {
                    InfoPillRow(Icons.Outlined.CloudUpload, "${L("Last cloud sync")}: $lastSyncAt", ClinicNavy)
                }
                Button(
                    onClick = onExportBackup,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Save Backup to Google Drive / Files"), fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onPickRestoreFile,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L("Restore from Backup File"), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Media ZIP tip card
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.FolderZip, contentDescription = null, tint = Color(0xFF0891B2))
                    Text(
                        L("Media & X-Ray Archive"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    L("Photos and videos are stored locally on your device. Export them anytime as a ZIP folder to Google Drive."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onOpenMediaExport,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L("Open Patient Media Export (.ZIP)"), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    restorePreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onDismissRestore,
            title = { Text(L("Restore clinic backup?"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${preview.clinicName} · ${preview.exportedAt}", fontWeight = FontWeight.SemiBold)
                    Text("${L("Patients")}: ${preview.patientsCount}")
                    Text("${L("Appointments")}: ${preview.appointmentsCount}")
                    Text("${L("Invoices")}: ${preview.invoicesCount}")
                    Text("${L("Payments")}: ${preview.paymentsCount}")
                    Text("${L("Treatments")}: ${preview.treatmentsCount}")
                    Text("${L("Odontogram entries")}: ${preview.odontogramCount}")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L("Existing records will be kept safe. Only missing records will be added."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            confirmButton = {
                Button(onClick = { onConfirmRestore(preview) }) {
                    Text(L("Restore now"))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRestore) {
                    Text(L("Cancel"))
                }
            }
        )
    }
}

@Composable
internal fun ClinicReportsScreen(
    clinicName: String,
    patients: List<Patient>,
    archivedPatientsCount: Int,
    appointments: List<Appointment>,
    invoices: List<Invoice>,
    invoiceLineItems: List<InvoiceLineItem>,
    invoiceDiscounts: List<InvoiceCurrencyDiscount>,
    payments: List<Payment>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    val stats = remember(patients, archivedPatientsCount, appointments, invoices, invoiceLineItems, invoiceDiscounts, payments) {
        var billedUsd = 0.0
        var billedIqd = 0.0
        var balanceUsd = 0.0
        var balanceIqd = 0.0
        invoices.forEach { inv ->
            val totals = invoiceTotalsByCurrency(inv.id, invoiceLineItems, invoiceDiscounts)
            val balances = invoiceBalancesByCurrency(inv.id, totals, payments)
            billedUsd += totals["USD"] ?: 0.0
            billedIqd += totals["IQD"] ?: 0.0
            balanceUsd += balances["USD"] ?: 0.0
            balanceIqd += balances["IQD"] ?: 0.0
        }
        val collectedUsd = payments.filter { it.currency.equals("USD", true) }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val collectedIqd = payments.filter { it.currency.equals("IQD", true) }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val todayAppointments = appointments.count { it.date == today }
        val upcomingAppointments = appointments.count { it.date >= today && !it.status.equals("Completed", true) }
        val completedAppointments = appointments.count { it.status.equals("Completed", true) }

        ClinicReportStats(
            billedUsd = billedUsd,
            billedIqd = billedIqd,
            collectedUsd = collectedUsd,
            collectedIqd = collectedIqd,
            balanceUsd = balanceUsd,
            balanceIqd = balanceIqd,
            todayAppointments = todayAppointments,
            upcomingAppointments = upcomingAppointments,
            completedAppointments = completedAppointments
        )
    }

    fun fmtUsd(v: Double): String = "$${"%,.2f".format(Locale.US, v)}"
    fun fmtIqd(v: Double): String = "${"%,.0f".format(Locale.US, v)} IQD"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SubScreenHeader(
                title = L("Clinic Reports"),
                onBack = onBack,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val summary = buildString {
                        appendLine("$clinicName - Clinic Summary ($today)")
                        appendLine("Active patients: ${patients.size} (Archived: $archivedPatientsCount)")
                        appendLine("Appointments: ${appointments.size} total | ${stats.todayAppointments} today | ${stats.upcomingAppointments} upcoming | ${stats.completedAppointments} completed")
                        appendLine("Invoices: ${invoices.size}")
                        appendLine("USD -> Billed: ${fmtUsd(stats.billedUsd)} | Collected: ${fmtUsd(stats.collectedUsd)} | Unpaid: ${fmtUsd(stats.balanceUsd)}")
                        appendLine("IQD -> Billed: ${fmtIqd(stats.billedIqd)} | Collected: ${fmtIqd(stats.collectedIqd)} | Unpaid: ${fmtIqd(stats.balanceIqd)}")
                    }
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, summary)
                    }
                    context.startActivity(Intent.createChooser(share, "Share clinic report"))
                }
            ) {
                Icon(Icons.Outlined.Share, contentDescription = L("Share report"), tint = MaterialTheme.colorScheme.primary)
            }
        }

        // Revenue hero card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(clinicHeroGradient())
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Analytics, contentDescription = null, tint = ClinicTealLight)
                    Text(
                        L("TOTAL COLLECTED"),
                        style = MaterialTheme.typography.labelSmall,
                        color = ClinicTealLight,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    BackupMiniStat("USD", fmtUsd(stats.collectedUsd), Modifier.weight(1f))
                    BackupMiniStat("IQD", fmtIqd(stats.collectedIqd), Modifier.weight(1f))
                }
            }
        }

        // Currency breakdown cards
        CurrencyReportCard(
            title = L("USD · US Dollar"),
            billed = fmtUsd(stats.billedUsd),
            collected = fmtUsd(stats.collectedUsd),
            unpaid = fmtUsd(stats.balanceUsd),
            accent = Color(0xFF0D9488)
        )
        CurrencyReportCard(
            title = L("IQD · Iraqi Dinar"),
            billed = fmtIqd(stats.billedIqd),
            collected = fmtIqd(stats.collectedIqd),
            unpaid = fmtIqd(stats.balanceIqd),
            accent = Color(0xFF2563EB)
        )

        // Patients & Visits summary
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ReportMetricCard(
                label = L("Active patients"),
                value = patients.size.toString(),
                subLabel = "${L("Archived")}: $archivedPatientsCount",
                icon = Icons.Outlined.People,
                accent = ClinicNavy,
                modifier = Modifier.weight(1f)
            )
            ReportMetricCard(
                label = L("Today's visits"),
                value = stats.todayAppointments.toString(),
                subLabel = "${L("Upcoming")}: ${stats.upcomingAppointments}",
                icon = Icons.Outlined.CalendarMonth,
                accent = ClinicTeal,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ReportMetricCard(
                label = L("Completed visits"),
                value = stats.completedAppointments.toString(),
                subLabel = "${L("Total")}: ${appointments.size}",
                icon = Icons.Outlined.CheckCircle,
                accent = Color(0xFF16A34A),
                modifier = Modifier.weight(1f)
            )
            ReportMetricCard(
                label = L("Invoices issued"),
                value = invoices.size.toString(),
                subLabel = "${L("Payments")}: ${payments.size}",
                icon = Icons.Outlined.Payments,
                accent = Color(0xFF7C3AED),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(12.dp))
    }
}

private data class ClinicReportStats(
    val billedUsd: Double,
    val billedIqd: Double,
    val collectedUsd: Double,
    val collectedIqd: Double,
    val balanceUsd: Double,
    val balanceIqd: Double,
    val todayAppointments: Int,
    val upcomingAppointments: Int,
    val completedAppointments: Int
)

@Composable
internal fun ClinicSettingsScreen(
    isDarkMode: Boolean,
    language: AppLanguage,
    activeClinic: AuthorizedClinic?,
    lastBackupAt: String?,
    lastSyncAt: String?,
    onToggleDarkMode: (Boolean) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit,
    onOpenBackup: () -> Unit,
    onOpenTeam: () -> Unit,
    onOpenClinicAccounts: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SubScreenHeader(title = L("Settings"), onBack = onBack)

        // Appearance & Language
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(L("Dark mode"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                L("Comfortable contrast for low-light rooms"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(checked = isDarkMode, onCheckedChange = onToggleDarkMode)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Language, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(L("Language"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        AppLanguage.ENGLISH to "EN",
                        AppLanguage.KURDISH to "کوردی",
                        AppLanguage.ARABIC to "عربي"
                    ).forEachIndexed { idx, (choice, label) ->
                        SegmentedButton(
                            selected = language == choice,
                            onClick = { onChangeLanguage(choice) },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3)
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }
        }

        // Cloud Sync Status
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    L("Cloud Storage & Sync"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (activeClinic != null) {
                        "${activeClinic.name} · ${activeClinic.role} · ${activeClinic.subscriptionStatus}"
                    } else {
                        L("Offline local workspace")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    L("Patient records, appointments, and invoices sync across devices via the cloud. Photos and videos stay on your device and in Google Drive ZIP backups."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!lastSyncAt.isNullOrBlank()) {
                    InfoPillRow(Icons.Outlined.CloudDone, "${L("Last cloud sync")}: $lastSyncAt", ClinicTeal)
                }
                if (!lastBackupAt.isNullOrBlank()) {
                    InfoPillRow(Icons.Outlined.Backup, "${L("Last backup")}: $lastBackupAt", ClinicNavy)
                }
            }
        }

        // Shortcuts
        SettingsRowCard(L("Backup & Restore"), L("Export or restore via Google Drive"), Icons.Outlined.Backup, ClinicTeal, onOpenBackup)
        SettingsRowCard(L("Team & Invitations"), L("Manage dentists & invite links"), Icons.Outlined.Groups, Color(0xFF2563EB), onOpenTeam)
        SettingsRowCard(L("Clinic accounts & profiles"), L("Local clinic profile setup"), Icons.Outlined.ManageAccounts, ClinicNavy, onOpenClinicAccounts)

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SubScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = L("Back"),
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BackupMiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.14f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun InfoPillRow(icon: ImageVector, text: String, tint: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CurrencyReportCard(
    title: String,
    billed: String,
    collected: String,
    unpaid: String,
    accent: Color
) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(L("Billed"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(billed, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(L("Collected"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(collected, fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(L("Unpaid"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(unpaid, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ReportMetricCard(
    label: String,
    value: String,
    subLabel: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subLabel, style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SettingsRowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
