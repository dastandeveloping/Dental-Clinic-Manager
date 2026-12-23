package com.dastan.dentalclinicmanager.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.dastan.dentalclinicmanager.Appointment
import com.dastan.dentalclinicmanager.Invoice
import com.dastan.dentalclinicmanager.Patient
import com.dastan.dentalclinicmanager.PatientAttachment
import com.dastan.dentalclinicmanager.Payment
import com.dastan.dentalclinicmanager.Treatment
import com.dastan.dentalclinicmanager.ui.theme.DangerRed
import com.dastan.dentalclinicmanager.ui.theme.Ivory
import com.dastan.dentalclinicmanager.ui.theme.Navy
import com.dastan.dentalclinicmanager.ui.theme.Sage
import com.dastan.dentalclinicmanager.ui.theme.StatusPaidText
import com.dastan.dentalclinicmanager.ui.theme.Teal
import com.dastan.dentalclinicmanager.ui.theme.WhatsAppGreen
import java.util.Locale

@Composable
fun PatientPage(
    strings: (String) -> String,
    patients: List<Patient>,
    onAdd: () -> Unit,
    onOpen: (Patient) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }

    val filtered = remember(patients, query, selectedCategory) {
        val phoneQuery = query.filter { it.isDigit() || it == '+' }
        patients.filter { patient ->
            val patientCategories = patient.specialty.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val matchesQuery = query.isBlank() ||
                patient.name.contains(query, ignoreCase = true) ||
                patient.code.contains(query, ignoreCase = true) ||
                (phoneQuery.isNotBlank() && (
                    patient.phone.contains(phoneQuery, ignoreCase = true) ||
                        patient.phone2.contains(phoneQuery, ignoreCase = true)
                    ))
            val matchesCategory = selectedCategory == "All" || patientCategories.any {
                it.equals(selectedCategory, ignoreCase = true) ||
                    (selectedCategory == "Implants" && it.equals("Dental Implant", ignoreCase = true))
            }
            matchesQuery && matchesCategory
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(strings("patients"), strings("addPatient"), "add_patient_button", onAdd)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("patient_search_input"),
            singleLine = true,
            label = { Text("Search name, patient code, or phone number") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") }
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + DENTAL_CATEGORIES) { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                    label = { Text(category) }
                )
            }
        }
        if (filtered.isEmpty()) {
            EmptyMessage(if (patients.isEmpty()) strings("emptyPatients") else "No matching patients")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { patient ->
                val hasPhone = patient.phone.isNotBlank() || patient.phone2.isNotBlank()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("patient_card_${patient.code}")
                        .clickable { onOpen(patient) },
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                patient.name,
                                color = Navy,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                patient.code,
                                color = Teal,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(
                            onClick = {
                                val number = patient.phone.ifBlank { patient.phone2 }
                                if (number.isNotBlank()) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
                                        )
                                    }
                                }
                            },
                            enabled = hasPhone
                        ) {
                            Icon(
                                Icons.Filled.Call,
                                contentDescription = "Call patient",
                                tint = if (hasPhone) Teal else Sage
                            )
                        }
                        IconButton(
                            onClick = {
                                val number = patient.phone.ifBlank { patient.phone2 }
                                if (number.isNotBlank()) {
                                    val waNumber = normalizeIraqiWhatsApp(number)
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber"))
                                        )
                                    }
                                }
                            },
                            enabled = hasPhone
                        ) {
                            Icon(
                                Icons.Filled.Chat,
                                contentDescription = "WhatsApp",
                                tint = if (hasPhone) WhatsAppGreen else Sage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PatientProfilePage(
    s: (String) -> String,
    patient: Patient,
    appointments: List<Appointment>,
    invoices: List<Invoice>,
    payments: List<Payment>,
    treatments: List<Treatment>,
    attachments: List<PatientAttachment>,
    onBack: () -> Unit,
    onEditPatient: () -> Unit,
    onCreateInvoice: () -> Unit,
    onRecordInvoicePayment: (Invoice) -> Unit,
    onOpenOdontogram: () -> Unit,
    onAddAttachment: () -> Unit,
    onOpenAttachment: (PatientAttachment) -> Unit,
    onDeleteAttachment: (PatientAttachment) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("back_to_patients_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Text(s("patients"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(patient.code, color = Teal, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = onEditPatient,
                        modifier = Modifier.testTag("edit_patient_button")
                    ) {
                        Text("Edit")
                    }
                }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = Navy),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        patient.name,
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (patient.specialty.isNotBlank()) {
                        Text(
                            patient.specialty,
                            color = Teal,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (patient.phone.isNotBlank()) {
                        CopyablePhone(patient.phone, "Primary", textColor = Color.White)
                    }
                    if (patient.phone2.isNotBlank()) {
                        CopyablePhone(patient.phone2, "Secondary", textColor = Color.White)
                    }
                    if (patient.age.isNotBlank()) {
                        Text("${s("age")}: ${patient.age}", color = Color.White)
                    }
                }
            }
        }
        item {
            Button(
                onClick = onOpenOdontogram,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_odontogram_button"),
                colors = ButtonDefaults.buttonColors(containerColor = Teal)
            ) {
                Text("Open interactive dental chart / Odontogram")
            }
        }
        item {
            ProfileSection("Medical record") {
                if (patient.medicalHistory.isBlank() && patient.notes.isBlank()) {
                    Text("No medical information recorded yet.")
                }
                if (patient.medicalHistory.isNotBlank()) {
                    Text("${s("history")}: ${patient.medicalHistory}")
                }
                if (patient.notes.isNotBlank()) {
                    Text("${s("notes")}: ${patient.notes}")
                }
            }
        }
        item {
            ProfileSection("Visits (${appointments.size})") {
                if (appointments.isEmpty()) Text("No visits recorded.")
                appointments.forEach {
                    Text("${it.date} • ${it.time} — ${it.reason} (${it.status})")
                }
            }
        }
        item {
            ProfileSection("Treatment plans (${treatments.size})") {
                if (treatments.isEmpty()) Text("No treatment plans recorded.")
                treatments.forEach {
                    Text("${it.title}: ${it.details} — ${it.status}")
                }
            }
        }
        item {
            ProfileSection("Invoices (${invoices.size})") {
                Button(
                    onClick = onCreateInvoice,
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.testTag("create_patient_invoice_button")
                ) {
                    Text("＋ Create invoice")
                }
                if (invoices.isEmpty()) Text("No invoices for this patient yet.")
                invoices.sortedByDescending { it.id }.forEach { invoice ->
                    val invoicePayments = payments.filter { it.invoiceId == invoice.id }
                    val paid = invoicePayments.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
                    val total = invoice.totalAmount.toDoubleOrNull() ?: 0.0
                    val remaining = (total - paid).coerceAtLeast(0.0)
                    val isPaid = remaining <= 0.000001
                    val statusColor = if (isPaid) StatusPaidText else DangerRed
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Ivory),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(invoice.invoiceNumber, color = Navy, fontWeight = FontWeight.Bold)
                            Text("${invoice.date} • ${invoice.serviceDescription}")
                            Text("Total: ${invoice.totalAmount} ${invoice.currency}")
                            Text("Paid: ${"%.2f".format(Locale.US, paid)} ${invoice.currency}")
                            Text(
                                "Remaining: ${"%.2f".format(Locale.US, remaining)} ${invoice.currency}",
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (isPaid) "PAID" else "UNPAID",
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                            if (!isPaid) {
                                Button(onClick = { onRecordInvoicePayment(invoice) }) {
                                    Text("Record payment / issue receipt")
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            ProfileSection("Payments (${payments.size})") {
                if (payments.isEmpty()) Text("No payments recorded.")
                payments.forEach {
                    Text("${it.amount} ${it.currency} • ${it.date} ${it.note}")
                }
            }
        }
        item {
            ProfileSection("Patient documents (${attachments.size})") {
                Text(
                    "Files added here stay linked to patient ID ${patient.code}.",
                    color = Sage
                )
                Button(
                    onClick = onAddAttachment,
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.testTag("add_attachment_button")
                ) {
                    Text("＋ Add photo / X-ray / PDF / document")
                }
                if (attachments.isEmpty()) Text("No documents uploaded yet.")
                attachments.forEach { file ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onOpenAttachment(file) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(file.displayName, maxLines = 2)
                        }
                        TextButton(onClick = { onDeleteAttachment(file) }) {
                            Text("Delete", color = DangerRed)
                        }
                    }
                }
            }
        }
    }
}
