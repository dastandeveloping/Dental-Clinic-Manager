package com.dastan.dentalclinics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddBusiness
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ClinicAccessBadge(
    clinic: AuthorizedClinic,
    modifier: Modifier = Modifier
) {
    val access = clinic.effectiveAccess()
    val days = clinic.remainingDays()
    val (bg, fg, label) = when (access) {
        EffectiveClinicAccess.OWNER_PERMANENT -> Triple(
            ClinicTeal.copy(alpha = 0.16f),
            ClinicTeal,
            L("My Clinic · Permanent")
        )
        EffectiveClinicAccess.UNLIMITED -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            L("Unlimited access")
        )
        EffectiveClinicAccess.TRIALING -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            if (days != null) "${L("Trial")} · ${days}d" else L("14-day trial")
        )
        EffectiveClinicAccess.ACTIVE -> Triple(
            ClinicTeal.copy(alpha = 0.14f),
            ClinicTeal,
            if (days != null) "${L("Active")} · ${days}d" else L("Active")
        )
        EffectiveClinicAccess.EXPIRED_READ_ONLY -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            L("Expired · Data retained")
        )
        EffectiveClinicAccess.SUSPENDED_READ_ONLY -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            L("Read-only · Data retained")
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = when (access) {
                    EffectiveClinicAccess.OWNER_PERMANENT -> Icons.Outlined.Verified
                    EffectiveClinicAccess.UNLIMITED -> Icons.Outlined.AllInclusive
                    EffectiveClinicAccess.EXPIRED_READ_ONLY,
                    EffectiveClinicAccess.SUSPENDED_READ_ONLY -> Icons.Outlined.WarningAmber
                    else -> Icons.Outlined.Schedule
                },
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DentistSeatBadge(
    clinic: AuthorizedClinic,
    activeCount: Int? = null,
    modifier: Modifier = Modifier
) {
    val total = clinic.maxDentistSeats
    val text = if (clinic.isOwnerClinic) {
        L("Unlimited dentists")
    } else if (activeCount != null) {
        "$activeCount / $total ${L("dentist seats")}"
    } else if (clinic.extraDentistSeats > 0) {
        "$total ${L("dentist seats")} (+${clinic.extraDentistSeats})"
    } else {
        "$total ${L("dentist seat")}"
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.Outlined.Groups,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun ClinicDataRetainedBanner(
    clinic: AuthorizedClinic,
    onOpenBackup: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${clinic.name} · ${L("Expired · Data retained")}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = L("Your clinic records are safely retained in read-only mode. Renew or extend access to sync new updates."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            if (onOpenBackup != null) {
                OutlinedButton(
                    onClick = onOpenBackup,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L("Export Backup"), maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun OwnerDashboardClinicsCard(
    clinics: List<AuthorizedClinic>,
    onAddClinic: () -> Unit,
    onManageClinics: () -> Unit,
    onSwitchClinic: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val myClinicsCount = clinics.count { it.isOwnerClinic }
    val customerClinics = clinics.filterNot { it.isOwnerClinic }
    val expiredCount = customerClinics.count { isAccessReadOnly(it.effectiveAccess()) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.AddBusiness,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        L("Platform Owner"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        L("My Clinics & App Buyers"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "$myClinicsCount ${L("My Clinics (Permanent)")} · ${customerClinics.size} ${L("Customer Clinics (Buyers)")}" +
                            if (expiredCount > 0) " · $expiredCount ${L("expired")}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (clinics.size > 1 && onSwitchClinic != null) {
                OutlinedButton(
                    onClick = onSwitchClinic,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("owner_switch_clinic_button")
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${L("Switch clinic")} (${clinics.size})",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddClinic,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("owner_add_clinic_button")
                ) {
                    Icon(Icons.Outlined.AddBusiness, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L("Add New Clinic"), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = onManageClinics,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 50.dp)
                        .testTag("owner_manage_clinics_button")
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L("Manage"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DentistSeatsConfigSection(
    includedSeats: Int,
    extraSeats: Int,
    feeAmount: String,
    feeCurrency: String,
    onIncludedSeatsChange: (Int) -> Unit,
    onExtraSeatsChange: (Int) -> Unit,
    onFeeAmountChange: (String) -> Unit,
    onFeeCurrencyChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            L("Dentist seats & additional fee"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            L("Each customer account gets 1 clinic. Add extra dentists per clinic for an additional fee."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(L("Included dentists"), style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onIncludedSeatsChange((includedSeats - 1).coerceAtLeast(1)) },
                    enabled = includedSeats > 1
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = L("Decrease included dentists"))
                }
                Text(
                    includedSeats.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { onIncludedSeatsChange((includedSeats + 1).coerceAtMost(50)) }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = L("Increase included dentists"))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(L("Additional dentist seats"), style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onExtraSeatsChange((extraSeats - 1).coerceAtLeast(0)) },
                    enabled = extraSeats > 0
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = L("Decrease extra dentists"))
                }
                Text(
                    extraSeats.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { onExtraSeatsChange((extraSeats + 1).coerceAtMost(200)) }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = L("Increase extra dentists"))
                }
            }
        }
        Text(
            "${L("Total allowed dentists")}: ${totalDentistSeats(includedSeats, extraSeats)}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = feeAmount,
                onValueChange = { raw -> onFeeAmountChange(raw.filter { it.isDigit() || it == '.' }.take(12)) },
                label = { Text(L("Extra dentist fee")) },
                placeholder = { Text("25") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            listOf("USD", "IQD").forEach { curr ->
                val selected = feeCurrency.equals(curr, ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onFeeCurrencyChange(curr) }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            curr,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanDurationSelector(
    selectedMode: ClinicPlanMode,
    customDaysInput: String,
    onSelectMode: (ClinicPlanMode) -> Unit,
    onCustomDaysChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            L("Clinic access duration"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                ClinicPlanMode.TRIAL_14_DAYS to L("14-day trial"),
                ClinicPlanMode.CUSTOM_DAYS to L("Custom days"),
                ClinicPlanMode.UNLIMITED to L("Unlimited")
            ).forEach { (mode, label) ->
                val selected = selectedMode == mode
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectMode(mode) }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        when (selectedMode) {
            ClinicPlanMode.TRIAL_14_DAYS -> {
                Text(
                    L("Default 14-day trial. Data is safely retained if the trial expires."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ClinicPlanMode.CUSTOM_DAYS -> {
                OutlinedTextField(
                    value = customDaysInput,
                    onValueChange = { raw -> onCustomDaysChange(raw.filter { it.isDigit() }.take(4)) },
                    label = { Text(L("Duration in days")) },
                    placeholder = { Text("30") },
                    leadingIcon = { Icon(Icons.Outlined.CalendarToday, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_duration_days_input")
                )
                Text(
                    L("Special customer clinic with custom duration (1–3650 days)."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ClinicPlanMode.UNLIMITED -> {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AllInclusive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            L("Special customer clinic with unlimited access and no expiry date."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClinicCategorySelector(
    selectedCategory: ClinicCategory,
    onSelectCategory: (ClinicCategory) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            L("Clinic type"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                ClinicCategory.OWNER_OWNED to L("My Clinic"),
                ClinicCategory.CUSTOMER to L("Customer Clinic")
            ).forEach { (cat, label) ->
                val selected = selectedCategory == cat
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                        if (cat == ClinicCategory.OWNER_OWNED) ClinicTeal else MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectCategory(cat) }
                        .testTag(if (cat == ClinicCategory.OWNER_OWNED) "category_owner_owned" else "category_customer")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (cat == ClinicCategory.OWNER_OWNED) Icons.Outlined.Verified else Icons.Outlined.Business,
                            contentDescription = null,
                            tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (selectedCategory == ClinicCategory.OWNER_OWNED) {
            Surface(
                color = ClinicTeal.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Verified,
                        contentDescription = null,
                        tint = ClinicTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        L("Your own clinic. Permanent free access, never expires, and includes unlimited dentists."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Business,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        L("For an external clinic that buys or tries the app. 1 clinic per buyer, 14-day trial by default, and extra dentists for an additional fee."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
internal fun OwnerCreateClinicDialog(
    session: SupabaseSession,
    initialCategory: ClinicCategory = ClinicCategory.OWNER_OWNED,
    onDismiss: () -> Unit,
    onCreated: (CreatedClinicResult) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var clinicName by remember { mutableStateOf("") }
    var clinicCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var planMode by remember { mutableStateOf(ClinicPlanMode.TRIAL_14_DAYS) }
    var customDaysInput by remember { mutableStateOf("30") }
    var includedSeats by remember { mutableStateOf(DEFAULT_INCLUDED_DENTIST_SEATS) }
    var extraSeats by remember { mutableStateOf(0) }
    var feeAmount by remember { mutableStateOf("") }
    var feeCurrency by remember { mutableStateOf("USD") }
    var managerName by remember { mutableStateOf("") }
    var managerEmail by remember { mutableStateOf("") }
    var managerPhone by remember { mutableStateOf("") }
    var managerSpecialty by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val customDaysValid = clinicCategory == ClinicCategory.OWNER_OWNED ||
        planMode != ClinicPlanMode.CUSTOM_DAYS ||
        ((customDaysInput.toIntOrNull() ?: 0) in 1..3650)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = {
            Icon(
                Icons.Outlined.AddBusiness,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(L("Add New Clinic"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    L("Choose My Clinic for your own permanent free clinic, or Customer Clinic for a clinic buying or trying the app."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ClinicCategorySelector(
                    selectedCategory = clinicCategory,
                    onSelectCategory = { clinicCategory = it; errorMessage = null }
                )
                OutlinedTextField(
                    value = clinicName,
                    onValueChange = { clinicName = it; errorMessage = null },
                    label = { Text(L("Clinic name")) },
                    leadingIcon = { Icon(Icons.Outlined.Business, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("owner_clinic_name_input")
                )

                if (clinicCategory == ClinicCategory.CUSTOMER) {
                    PlanDurationSelector(
                        selectedMode = planMode,
                        customDaysInput = customDaysInput,
                        onSelectMode = { planMode = it; errorMessage = null },
                        onCustomDaysChange = { customDaysInput = it; errorMessage = null }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    DentistSeatsConfigSection(
                        includedSeats = includedSeats,
                        extraSeats = extraSeats,
                        feeAmount = feeAmount,
                        feeCurrency = feeCurrency,
                        onIncludedSeatsChange = { includedSeats = it },
                        onExtraSeatsChange = { extraSeats = it },
                        onFeeAmountChange = { feeAmount = it },
                        onFeeCurrencyChange = { feeCurrency = it }
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text(
                    L("Clinic Manager invite (optional)"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = managerName,
                    onValueChange = { managerName = it },
                    label = { Text(L("Manager full name")) },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = managerEmail,
                    onValueChange = { managerEmail = it },
                    label = { Text(L("Manager email")) },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = managerPhone,
                    onValueChange = { managerPhone = it },
                    label = { Text(L("Phone number")) },
                    leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = managerSpecialty,
                    onValueChange = { managerSpecialty = it },
                    label = { Text(L("Professional title / specialty")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (clinicCategory == ClinicCategory.CUSTOMER) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                L("Expired customer clinics always retain all patient and clinic data in read-only mode."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                errorMessage?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && clinicName.isNotBlank() && customDaysValid,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_owner_create_clinic_button"),
                onClick = {
                    busy = true
                    errorMessage = null
                    val parsedDays = customDaysInput.toIntOrNull()
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                ClinicProvisioningApi.createOwnerClinic(
                                    context = context,
                                    session = session,
                                    clinicName = clinicName,
                                    managerName = managerName,
                                    managerEmail = managerEmail,
                                    managerPhone = managerPhone,
                                    managerSpecialty = managerSpecialty,
                                    planMode = planMode,
                                    customDays = parsedDays,
                                    category = clinicCategory,
                                    includedDentistSeats = includedSeats,
                                    extraDentistSeats = extraSeats,
                                    extraSeatFeeAmount = feeAmount,
                                    extraSeatFeeCurrency = feeCurrency
                                )
                            }
                        }
                        busy = false
                        res.onSuccess { created ->
                            upsertClinicInActiveSession(context, created.clinic, selectIt = false)
                            onCreated(created)
                        }.onFailure { err ->
                            errorMessage = err.localizedMessage ?: lStr("Could not create clinic.")
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(L("Create Clinic"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(L("Cancel"))
            }
        }
    )
}

@Composable
internal fun OwnerEditClinicAccessDialog(
    clinic: AuthorizedClinic,
    session: SupabaseSession,
    onDismiss: () -> Unit,
    onUpdated: (AuthorizedClinic) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var clinicCategory by remember(clinic.id) {
        mutableStateOf(if (clinic.isOwnerClinic) ClinicCategory.OWNER_OWNED else ClinicCategory.CUSTOMER)
    }
    var planMode by remember(clinic.id) {
        mutableStateOf(
            when {
                clinic.isUnlimited -> ClinicPlanMode.UNLIMITED
                clinic.subscriptionStatus.equals("ACTIVE", true) -> ClinicPlanMode.CUSTOM_DAYS
                else -> ClinicPlanMode.TRIAL_14_DAYS
            }
        )
    }
    var customDaysInput by remember(clinic.id) {
        mutableStateOf((clinic.remainingDays()?.takeIf { it > 0 } ?: 30).toString())
    }
    var includedSeats by remember(clinic.id) { mutableStateOf(clinic.includedDentistSeats) }
    var extraSeats by remember(clinic.id) { mutableStateOf(clinic.extraDentistSeats) }
    var feeAmount by remember(clinic.id) { mutableStateOf(clinic.extraSeatFeeAmount) }
    var feeCurrency by remember(clinic.id) { mutableStateOf(clinic.extraSeatFeeCurrency) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val customDaysValid = clinicCategory == ClinicCategory.OWNER_OWNED ||
        planMode != ClinicPlanMode.CUSTOM_DAYS ||
        ((customDaysInput.toIntOrNull() ?: 0) in 1..3650)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(clinic.name, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClinicAccessBadge(clinic)
                    val expiry = formatExpiryDate(clinic.expiresAtMillis)
                    if (!clinic.isOwnerClinic && !clinic.isUnlimited && expiry.isNotBlank()) {
                        Text(
                            expiry,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                ClinicCategorySelector(
                    selectedCategory = clinicCategory,
                    onSelectCategory = { clinicCategory = it; errorMessage = null }
                )

                if (clinicCategory == ClinicCategory.CUSTOMER) {
                    PlanDurationSelector(
                        selectedMode = planMode,
                        customDaysInput = customDaysInput,
                        onSelectMode = { planMode = it; errorMessage = null },
                        onCustomDaysChange = { customDaysInput = it; errorMessage = null }
                    )

                    HorizontalDivider()
                    DentistSeatsConfigSection(
                        includedSeats = includedSeats,
                        extraSeats = extraSeats,
                        feeAmount = feeAmount,
                        feeCurrency = feeCurrency,
                        onIncludedSeatsChange = { includedSeats = it },
                        onExtraSeatsChange = { extraSeats = it },
                        onFeeAmountChange = { feeAmount = it },
                        onFeeCurrencyChange = { feeCurrency = it }
                    )

                    HorizontalDivider()

                    OutlinedButton(
                        onClick = {
                            busy = true
                            errorMessage = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        ClinicProvisioningApi.markClinicExpiredRetainingData(context, session, clinic.id)
                                    }
                                }
                                busy = false
                                res.onSuccess { meta ->
                                    val updated = clinic.copy(
                                        subscriptionStatus = meta.serverStatus,
                                        expiresAtMillis = meta.expiresAtMillis,
                                        isUnlimited = false,
                                        isOwnerClinic = false
                                    )
                                    ClinicAccessStore.saveLocalClinicList(context, updated)
                                    upsertClinicInActiveSession(context, updated, selectIt = false)
                                    onUpdated(updated)
                                }.onFailure { err ->
                                    errorMessage = err.localizedMessage ?: lStr("Could not update clinic access.")
                                }
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            L("Mark expired (retain data)"),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                errorMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && customDaysValid,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                    busy = true
                    errorMessage = null
                    val parsedDays = customDaysInput.toIntOrNull()
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                ClinicProvisioningApi.updateClinicAccess(
                                    context = context,
                                    session = session,
                                    clinicId = clinic.id,
                                    planMode = planMode,
                                    customDays = parsedDays,
                                    category = clinicCategory,
                                    includedDentistSeats = includedSeats,
                                    extraDentistSeats = extraSeats,
                                    extraSeatFeeAmount = feeAmount,
                                    extraSeatFeeCurrency = feeCurrency
                                )
                            }
                        }
                        busy = false
                        res.onSuccess { meta ->
                            val updated = clinic.copy(
                                subscriptionStatus = meta.serverStatus,
                                expiresAtMillis = meta.expiresAtMillis,
                                isUnlimited = meta.isUnlimited,
                                isOwnerClinic = meta.isOwnerOwned,
                                includedDentistSeats = meta.includedDentistSeats,
                                extraDentistSeats = meta.extraDentistSeats,
                                extraSeatFeeAmount = meta.extraSeatFeeAmount,
                                extraSeatFeeCurrency = meta.extraSeatFeeCurrency
                            )
                            ClinicAccessStore.saveLocalClinicList(context, updated)
                            upsertClinicInActiveSession(context, updated, selectIt = false)
                            onUpdated(updated)
                        }.onFailure { err ->
                            errorMessage = err.localizedMessage ?: lStr("Could not update clinic access.")
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(L("Save Access"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(L("Cancel"))
            }
        }
    )
}

@Composable
internal fun CustomerClinicRegistrationDialog(
    onDismiss: () -> Unit,
    onSignedIn: (SupabaseSession) -> Unit,
    onNeedsConfirmation: (email: String, clinicName: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var clinicName by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val canSubmit = clinicName.isNotBlank() &&
        fullName.isNotBlank() &&
        email.contains("@") &&
        password.length >= 6 &&
        !busy

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = {
            Icon(
                Icons.Outlined.AddBusiness,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = { Text(L("Create your clinic"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            L("Includes a 14-day trial (1 clinic, 1 dentist seat). Extra dentists can be added for an additional fee. All clinic data is safely retained after expiry."),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                OutlinedTextField(
                    value = clinicName,
                    onValueChange = { clinicName = it; errorMessage = null },
                    label = { Text(L("Clinic name")) },
                    leadingIcon = { Icon(Icons.Outlined.Business, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_clinic_name_input")
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it; errorMessage = null },
                    label = { Text(L("Full name")) },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_manager_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMessage = null },
                    label = { Text(L("Email address")) },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_email_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMessage = null },
                    label = { Text(L("Password")) },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = L(if (showPassword) "Hide" else "Show")
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_password_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(L("Phone number")) },
                    leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = specialty,
                    onValueChange = { specialty = it },
                    label = { Text(L("Professional title / specialty")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorMessage?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSubmit,
                colors = ButtonDefaults.buttonColors(containerColor = ClinicNavy, contentColor = Color.White),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_customer_register_clinic_button"),
                onClick = {
                    busy = true
                    errorMessage = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                ClinicProvisioningApi.registerCustomerClinic(
                                    context = context,
                                    clinicName = clinicName,
                                    managerName = fullName,
                                    email = email,
                                    password = password,
                                    phone = phone,
                                    specialty = specialty
                                )
                            }
                        }
                        busy = false
                        res.onSuccess { outcome ->
                            when (outcome) {
                                is CustomerRegistrationResult.SignedIn -> onSignedIn(outcome.session)
                                is CustomerRegistrationResult.NeedsEmailConfirmation ->
                                    onNeedsConfirmation(outcome.email, outcome.clinicName)
                            }
                        }.onFailure { err ->
                            errorMessage = err.localizedMessage ?: lStr("Could not register clinic.")
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(L("Start 14-day trial"), fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(L("Cancel"))
            }
        }
    )
}
