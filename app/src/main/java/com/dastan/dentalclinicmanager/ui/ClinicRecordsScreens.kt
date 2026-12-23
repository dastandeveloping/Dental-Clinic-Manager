package com.dastan.dentalclinicmanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dastan.dentalclinicmanager.AppLanguage
import com.dastan.dentalclinicmanager.Appointment
import com.dastan.dentalclinicmanager.Invoice
import com.dastan.dentalclinicmanager.Payment
import com.dastan.dentalclinicmanager.Treatment
import com.dastan.dentalclinicmanager.ui.theme.DangerRed
import com.dastan.dentalclinicmanager.ui.theme.Navy
import com.dastan.dentalclinicmanager.ui.theme.Sage
import com.dastan.dentalclinicmanager.ui.theme.StatusPaidBg
import com.dastan.dentalclinicmanager.ui.theme.StatusPaidText
import com.dastan.dentalclinicmanager.ui.theme.StatusUnpaidBg
import com.dastan.dentalclinicmanager.ui.theme.StatusUnpaidText
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dashboard(
    strings: (String) -> String,
    patientsCount: Int,
    appointmentsCount: Int,
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
    onPatients: () -> Unit,
    onAppointments: () -> Unit,
    onInvoices: () -> Unit,
    onTreatments: () -> Unit,
    onAddPatient: () -> Unit,
    onAddAppointment: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            strings("home"),
            style = MaterialTheme.typography.headlineMedium,
            color = Navy,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(14.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Navy),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    strings("app"),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(strings("totalPatients"), patientsCount.toString(), Modifier.weight(1f))
                    StatCard(strings("today"), appointmentsCount.toString(), Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(strings("language"), fontWeight = FontWeight.SemiBold, color = Navy)
        Spacer(Modifier.height(6.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val choices = listOf(
                AppLanguage.ENGLISH to "English",
                AppLanguage.KURDISH to "کوردی",
                AppLanguage.ARABIC to "العربية"
            )
            choices.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = language == choice.first,
                    onClick = { onLanguage(choice.first) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = choices.size)
                ) {
                    Text(choice.second)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(strings("home"), fontWeight = FontWeight.SemiBold, color = Navy)
        Spacer(Modifier.height(8.dp))
        ActionCard("＋  ${strings("addPatient")}", "dash_add_patient", onAddPatient)
        ActionCard("＋  ${strings("addAppointment")}", "dash_add_appointment", onAddAppointment)
        ActionCard(strings("patients"), "dash_patients", onPatients)
        ActionCard(strings("appointments"), "dash_appointments", onAppointments)
        ActionCard(strings("invoices"), "dash_invoices", onInvoices)
        ActionCard(strings("treatments"), "dash_treatments", onTreatments)
    }
}

@Composable
fun AppointmentPage(
    s: (String) -> String,
    appointments: List<Appointment>,
    onAdd: () -> Unit,
    onComplete: (Appointment) -> Unit,
    onToggleSeen: (Appointment) -> Unit,
    onToggleReminderPaid: (Appointment) -> Unit,
    onDelete: (Appointment) -> Unit
) {
    Column {
        PageHeader(s("appointments"), s("addAppointment"), "add_appointment_button", onAdd)
        if (appointments.isEmpty()) EmptyMessage(s("emptyAppointments"))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(appointments, key = { it.id }) { appointment ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Text(
                            appointment.patientName,
                            color = Navy,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("${appointment.date}  •  ${appointment.time}")
                        Text("${s("code")}: ${appointment.patientCode}")
                        if (appointment.reason.isNotBlank()) {
                            Text("${s("reason")}: ${appointment.reason}")
                        }
                        Text("${s("status")}: ${statusLabel(s, appointment.status)}")
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = { onToggleSeen(appointment) },
                                label = { Text(if (appointment.seen) "● Seen" else "○ Not seen") }
                            )
                            AssistChip(
                                onClick = { onToggleReminderPaid(appointment) },
                                label = {
                                    Text(
                                        if (appointment.reminderPaid) "● Reminder: Paid"
                                        else "○ Reminder: Unpaid"
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = if (appointment.reminderPaid) StatusPaidBg
                                    else StatusUnpaidBg,
                                    labelColor = if (appointment.reminderPaid) StatusPaidText
                                    else StatusUnpaidText
                                )
                            )
                        }
                        Row {
                            if (appointment.status != "Completed") {
                                TextButton(onClick = { onComplete(appointment) }) {
                                    Text(s("markCompleted"))
                                }
                            }
                            var confirmDelete by remember(appointment.id) { mutableStateOf(false) }
                            TextButton(onClick = { confirmDelete = true }) {
                                Text(s("delete"), color = DangerRed)
                            }
                            if (confirmDelete) {
                                AlertDialog(
                                    onDismissRequest = { confirmDelete = false },
                                    title = { Text("Delete appointment?") },
                                    text = { Text("This appointment will be removed. Continue?") },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            confirmDelete = false
                                            onDelete(appointment)
                                        }) { Text("Delete") }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { confirmDelete = false }) {
                                            Text("Cancel")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentPage(s: (String) -> String, payments: List<Payment>) {
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }
    val filtered = remember(payments, fromDate, toDate) {
        payments.filter { item ->
            (fromDate.isBlank() || item.date >= fromDate) &&
                (toDate.isBlank() || item.date <= toDate)
        }.sortedByDescending { it.date }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            s("payments"),
            style = MaterialTheme.typography.headlineSmall,
            color = Navy,
            fontWeight = FontWeight.Bold
        )
        Text("Payment history · read only", color = Sage)
        DatePickerField("From", fromDate) { fromDate = it }
        DatePickerField("To", toDate) { toDate = it }
        TextButton(onClick = { fromDate = ""; toDate = "" }) {
            Text("Clear date filter")
        }
        if (filtered.isEmpty()) EmptyMessage(s("emptyPayments"))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.patientName, color = Navy, fontWeight = FontWeight.Bold)
                        Text("${item.amount} ${item.currency}  •  ${item.date}")
                        if (item.note.isNotBlank()) Text(item.note)
                        if (item.receiptNumber.isNotBlank()) {
                            Text(
                                "Receipt: ${item.receiptNumber}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InvoicePage(
    s: (String) -> String,
    invoices: List<Invoice>,
    payments: List<Payment>,
    onAdd: () -> Unit,
    onAddPayment: (Invoice) -> Unit
) {
    Column {
        PageHeader(s("invoices"), "Create invoice", "add_invoice_button", onAdd)
        if (invoices.isEmpty()) EmptyMessage("No invoices yet")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(invoices, key = { it.id }) { invoice ->
                val invoicePayments = payments.filter { it.invoiceId == invoice.id }
                val paid = invoicePayments.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
                val total = invoice.totalAmount.toDoubleOrNull() ?: 0.0
                val remaining = (total - paid).coerceAtLeast(0.0)
                val isPaid = remaining <= 0.000001
                val statusColor = if (isPaid) StatusPaidText else DangerRed
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(invoice.invoiceNumber, color = Navy, fontWeight = FontWeight.Bold)
                        Text("${invoice.patientName} · ${invoice.patientCode}")
                        Text(invoice.serviceDescription)
                        Text("Date: ${invoice.date}")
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
                            Button(onClick = { onAddPayment(invoice) }) {
                                Text("Record payment / issue receipt")
                            }
                        }
                        invoicePayments.forEach { payment ->
                            Text(
                                "Receipt ${payment.receiptNumber}: ${payment.amount} ${payment.currency} · ${payment.date}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (invoice.note.isNotBlank()) {
                            Text(invoice.note, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TreatmentPage(
    s: (String) -> String,
    treatments: List<Treatment>,
    onAdd: () -> Unit
) {
    Column {
        PageHeader(s("treatments"), s("addTreatment"), "add_treatment_button", onAdd)
        if (treatments.isEmpty()) EmptyMessage(s("emptyTreatments"))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(treatments, key = { it.id }) { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.patientName, color = Navy, fontWeight = FontWeight.Bold)
                        Text(item.title, fontWeight = FontWeight.SemiBold)
                        Text(item.details)
                        Text("${s("status")}: ${s("planned")}")
                    }
                }
            }
        }
    }
}
