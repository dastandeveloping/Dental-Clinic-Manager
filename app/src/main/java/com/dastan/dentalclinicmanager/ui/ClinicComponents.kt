package com.dastan.dentalclinicmanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dastan.dentalclinicmanager.ui.theme.CarrierAsiacellRed
import com.dastan.dentalclinicmanager.ui.theme.CarrierKorekBlue
import com.dastan.dentalclinicmanager.ui.theme.Navy
import com.dastan.dentalclinicmanager.ui.theme.Sage
import com.dastan.dentalclinicmanager.ui.theme.Teal
import com.dastan.dentalclinicmanager.ui.theme.WhatsAppGreen
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val DENTAL_CATEGORIES = listOf(
    "General Dentistry",
    "Orthodontics",
    "Implants",
    "Endodontics",
    "Restorative",
    "Crowns & Bridges",
    "Periodontal",
    "Pediatric",
    "Cosmetic"
)

fun generatePatientCode(existingCodes: Set<String>): String {
    for (letter in 'A'..'Z') {
        for (number in 1..9999) {
            val candidate = "$letter${number.toString().padStart(4, '0')}"
            if (candidate !in existingCodes) return candidate
        }
    }
    throw IllegalStateException("Patient code range A0001-Z9999 is exhausted")
}

fun calculateAge(dateOfBirth: String): String {
    return runCatching {
        val birth = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { isLenient = false }
            .parse(dateOfBirth) ?: return ""
        val today = Calendar.getInstance()
        val dob = Calendar.getInstance().apply { time = birth }
        var age = today.get(Calendar.YEAR) - dob.get(Calendar.YEAR)
        if (today.get(Calendar.DAY_OF_YEAR) < dob.get(Calendar.DAY_OF_YEAR)) age--
        age.coerceAtLeast(0).toString()
    }.getOrDefault("")
}

fun statusLabel(s: (String) -> String, status: String) = when (status) {
    "Completed" -> s("completed")
    "Cancelled" -> s("cancelled")
    "No-show" -> s("noshow")
    else -> s("scheduled")
}

fun normalizeIraqiWhatsApp(number: String): String {
    val rawDigits = number.filter { it.isDigit() }
    return when {
        rawDigits.startsWith("00964") -> rawDigits.removePrefix("00")
        rawDigits.startsWith("964") -> rawDigits
        rawDigits.startsWith("0") -> "964" + rawDigits.drop(1)
        rawDigits.startsWith("7") -> "964$rawDigits"
        else -> rawDigits
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium,
                color = Teal,
                fontWeight = FontWeight.Bold
            )
            Text(label, style = MaterialTheme.typography.bodySmall, color = Navy)
        }
    }
}

@Composable
fun ActionCard(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .testTag(testTag)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Navy, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun ProfileSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                title,
                color = Navy,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            content()
        }
    }
}

@Composable
fun PageHeader(
    title: String,
    action: String,
    testTag: String,
    onAdd: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = Navy,
            fontWeight = FontWeight.Bold
        )
        Button(
            onClick = onAdd,
            colors = ButtonDefaults.buttonColors(containerColor = Teal),
            modifier = Modifier.testTag(testTag)
        ) {
            Icon(Icons.Filled.Add, contentDescription = action)
        }
    }
    Text(action, color = Navy, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
}

@Composable
fun EmptyMessage(message: String) {
    Text(message, color = Sage, modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(value)?.time
        }.getOrNull() ?: System.currentTimeMillis()
    )

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            Icons.Filled.CalendarToday,
            contentDescription = null,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(if (value.isNotBlank()) "$label: $value" else label)
    }

    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        onValueChange(
                            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))
                        )
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = dateState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    val initialParts = value.split(":")
    val initialHour = initialParts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9
    val initialMinute = initialParts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    val timeState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true
    )

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            Icons.Filled.Schedule,
            contentDescription = null,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text("$label: $value")
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(label) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = timeState)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onValueChange(
                        String.format(Locale.US, "%02d:%02d", timeState.hour, timeState.minute)
                    )
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CopyablePhone(
    number: String,
    label: String,
    textColor: Color = Color.White,
    copyIconTint: Color = Color.White
) {
    val context = LocalContext.current
    val digitsForCarrier = number.filter { it.isDigit() }
    val carrier = when {
        digitsForCarrier.startsWith("075") -> "Korek"
        digitsForCarrier.startsWith("077") -> "Asiacell"
        else -> ""
    }
    val carrierColor = when (carrier) {
        "Korek" -> CarrierKorekBlue
        "Asiacell" -> CarrierAsiacellRed
        else -> textColor
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("$label: $number", color = textColor)
            if (carrier.isNotBlank()) {
                Text(
                    carrier,
                    color = carrierColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        IconButton(onClick = {
            val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            runCatching { context.startActivity(intent) }
        }) {
            Icon(Icons.Filled.Call, contentDescription = "Open phone dialer", tint = Teal)
        }
        IconButton(onClick = {
            val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Phone number", number))
        }) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = "Copy phone number",
                tint = copyIconTint
            )
        }
        IconButton(onClick = {
            val digits = normalizeIraqiWhatsApp(number)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits"))
            runCatching { context.startActivity(intent) }
        }) {
            Icon(
                Icons.Filled.Chat,
                contentDescription = "Open WhatsApp chat",
                tint = WhatsAppGreen
            )
        }
    }
}
