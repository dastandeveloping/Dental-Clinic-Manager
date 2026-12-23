package com.dastan.dentalclinicmanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dastan.dentalclinicmanager.Invoice
import com.dastan.dentalclinicmanager.Patient
import com.dastan.dentalclinicmanager.ui.theme.Navy
import com.dastan.dentalclinicmanager.ui.theme.Teal
import com.dastan.dentalclinicmanager.ui.theme.WarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PatientDialog(
    s: (String) -> String,
    existingPatients: List<Patient>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String) -> Unit
) {
    var firstName by remember { mutableStateOf("") }
    var middleName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var phone2 by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf("") }
    var selectedCategories by remember { mutableStateOf(setOf("General Dentistry")) }
    var customCategory by remember { mutableStateOf("") }
    var customCategories by remember { mutableStateOf(listOf<String>()) }
    val specialty = (selectedCategories + customCategories).joinToString(", ")
    var history by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var duplicateWarning by remember { mutableStateOf(false) }

    val fullName = listOf(firstName, middleName, lastName).joinToString(" ") { it.trim() }.trim()
    val duplicateMatches = remember(fullName, phone, phone2, existingPatients) {
        existingPatients.filter { old ->
            val sameName = fullName.isNotBlank() && old.name.equals(fullName, ignoreCase = true)
            val newPhones = listOf(phone, phone2)
                .map { it.filter(Char::isDigit) }
                .filter { it.isNotBlank() }
            val oldPhones = listOf(old.phone, old.phone2)
                .map { it.filter(Char::isDigit) }
                .filter { it.isNotBlank() }
            sameName || newPhones.any { it in oldPhones }
        }
    }

    val canSave = firstName.isNotBlank() &&
        middleName.isNotBlank() &&
        lastName.isNotBlank() &&
        (selectedCategories.isNotEmpty() || customCategories.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addPatient")) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field("First name *", firstName, Modifier.testTag("patient_first_name")) { firstName = it }
                Field("Middle name *", middleName, Modifier.testTag("patient_middle_name")) { middleName = it }
                Field("Last name *", lastName, Modifier.testTag("patient_last_name")) { lastName = it }
                Field("Primary contact number", phone) { phone = it }
                Field("Secondary contact number", phone2) { phone2 = it }
                DatePickerField(label = "Date of birth", value = dob, onValueChange = { dob = it })
                Field("Or enter birthday (YYYY-MM-DD)", dob) { dob = it }
                Text(
                    "Age will be calculated automatically",
                    color = Teal,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Treatment categories (select all that apply)",
                    color = Navy,
                    fontWeight = FontWeight.SemiBold
                )
                DENTAL_CATEGORIES.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = category in selectedCategories,
                            onCheckedChange = { checked ->
                                selectedCategories = if (checked) selectedCategories + category
                                else selectedCategories - category
                            }
                        )
                        Text(category)
                    }
                }
                customCategories.forEach { category -> Text("✓ $category", color = Teal) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customCategory,
                        onValueChange = { customCategory = it },
                        label = { Text("Custom category") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    TextButton(onClick = {
                        val value = customCategory.trim()
                        if (value.isNotBlank() &&
                            (DENTAL_CATEGORIES + customCategories).none { it.equals(value, true) }
                        ) {
                            customCategories = customCategories + value
                        }
                        customCategory = ""
                    }) { Text("Add") }
                }
                Field(s("history"), history) { history = it }
                Field(s("notes"), notes) { notes = it }
                if (duplicateWarning) {
                    Text(
                        "Possible duplicate found. Shared family phone numbers and identical names are allowed. Existing records will not be changed.",
                        color = WarningAmber,
                        fontWeight = FontWeight.SemiBold
                    )
                    duplicateMatches.forEach { Text("${it.name} · ${it.code}", color = Navy) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                modifier = Modifier.testTag("save_patient_button"),
                onClick = {
                    if (duplicateMatches.isNotEmpty() && !duplicateWarning) {
                        duplicateWarning = true
                    } else {
                        onSave(
                            firstName,
                            middleName,
                            lastName,
                            phone,
                            phone2,
                            dob,
                            specialty,
                            history,
                            notes
                        )
                    }
                }
            ) {
                Text(if (duplicateWarning) "Continue registration" else s("save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s("cancel")) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPatientDialog(
    patient: Patient,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String) -> Unit
) {
    val parts = remember(patient.id) { patient.name.trim().split(Regex("\\s+")) }
    var first by remember { mutableStateOf(parts.firstOrNull().orEmpty()) }
    var middle by remember {
        mutableStateOf(if (parts.size > 2) parts.subList(1, parts.size - 1).joinToString(" ") else "")
    }
    var last by remember {
        mutableStateOf(if (parts.size > 1) parts.lastOrNull().orEmpty() else "")
    }
    var phone by remember { mutableStateOf(patient.phone) }
    var phone2 by remember { mutableStateOf(patient.phone2) }
    var dob by remember { mutableStateOf(patient.dateOfBirth) }
    var selected by remember {
        mutableStateOf(
            patient.specialty.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() && DENTAL_CATEGORIES.any { c -> c.equals(it, true) } }
                .toSet()
        )
    }
    var custom by remember {
        mutableStateOf(
            patient.specialty.split(",")
                .map { it.trim() }
                .filter { v -> v.isNotBlank() && DENTAL_CATEGORIES.none { it.equals(v, true) } }
        )
    }
    var customInput by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(patient.medicalHistory) }
    var notes by remember { mutableStateOf(patient.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit patient · ${patient.code}") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field("First name *", first) { first = it }
                Field("Middle name", middle) { middle = it }
                Field("Last name *", last) { last = it }
                Field("Primary phone", phone) { phone = it }
                Field("Secondary phone", phone2) { phone2 = it }
                DatePickerField(label = "Date of birth", value = dob, onValueChange = { dob = it })
                Text("Treatment categories", color = Navy, fontWeight = FontWeight.SemiBold)
                DENTAL_CATEGORIES.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = category in selected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + category else selected - category
                            }
                        )
                        Text(category)
                    }
                }
                custom.forEach { Text("✓ $it", color = Teal) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { customInput = it },
                        label = { Text("Custom category") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    TextButton(onClick = {
                        val v = customInput.trim()
                        if (v.isNotBlank() && (DENTAL_CATEGORIES + custom).none { it.equals(v, true) }) {
                            custom = custom + v
                        }
                        customInput = ""
                    }) { Text("Add") }
                }
                Field("Medical history", history) { history = it }
                Field("Notes", notes) { notes = it }
                Text("Patient code remains unchanged: ${patient.code}", color = Teal)
            }
        },
        confirmButton = {
            TextButton(
                enabled = first.isNotBlank() &&
                    last.isNotBlank() &&
                    (selected.isNotEmpty() || custom.isNotEmpty()),
                onClick = {
                    onSave(
                        first,
                        middle,
                        last,
                        phone,
                        phone2,
                        dob,
                        (selected + custom).joinToString(", "),
                        history,
                        notes
                    )
                }
            ) { Text("Save changes") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppointmentDialog(
    s: (String) -> String,
    patients: List<Patient>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String) -> Unit
) {
    var selectedName by remember { mutableStateOf(patients.firstOrNull()?.name ?: "") }
    var selectedCode by remember { mutableStateOf(patients.firstOrNull()?.code ?: "") }
    var date by remember {
        mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
    }
    var time by remember {
        mutableStateOf(SimpleDateFormat("HH:mm", Locale.US).format(Date()))
    }
    var reason by remember { mutableStateOf("") }
    var performed by remember { mutableStateOf("") }
    var nextPlan by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addAppointment")) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (patients.isEmpty()) {
                    Text("Register a patient before booking an appointment.")
                } else {
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = !expanded }
                    ) {
                        OutlinedTextField(
                            value = selectedName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(s("choosePatient")) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            patients.forEach { patient ->
                                DropdownMenuItem(
                                    text = { Text("${patient.name} (${patient.code})") },
                                    onClick = {
                                        selectedName = patient.name
                                        selectedCode = patient.code
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                DatePickerField(label = s("date"), value = date, onValueChange = { date = it })
                TimePickerField(label = s("time"), value = time, onValueChange = { time = it })
                Field(s("reason"), reason) { reason = it }
                Field("Treatment performed today", performed) { performed = it }
                Field("Plan for next appointment", nextPlan) { nextPlan = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = patients.isNotEmpty() && date.isNotBlank() && time.isNotBlank(),
                onClick = { onSave(selectedName, selectedCode, date, time, reason, performed, nextPlan) }
            ) { Text(s("save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s("cancel")) }
        }
    )
}

@Composable
fun InvoiceDialog(
    patients: List<Patient>,
    initialPatientCode: String?,
    onDismiss: () -> Unit,
    onSave: (Patient, String, String, String, String, String) -> Unit
) {
    var patientCode by remember {
        mutableStateOf(initialPatientCode ?: patients.firstOrNull()?.code ?: "")
    }
    val patient = patients.firstOrNull { it.code == patientCode }
    var service by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("IQD") }
    var date by remember {
        mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
    }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create invoice") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (patients.isEmpty()) {
                    Text("Add a patient before creating an invoice")
                } else if (initialPatientCode != null) {
                    Text("Patient: ${patient?.name ?: "Selected patient"} ($initialPatientCode)")
                } else {
                    patients.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = patientCode == item.code,
                                onClick = { patientCode = item.code }
                            )
                            Text("${item.name} (${item.code})")
                        }
                    }
                }
                Field("Service / treatment", service) { service = it }
                Field("Total amount", amount) { amount = it }
                Field("Currency", currency) { currency = it.uppercase(Locale.US) }
                DatePickerField("Invoice date", date) { date = it }
                Field("Notes", note) { note = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = patient != null &&
                    service.isNotBlank() &&
                    (amount.toDoubleOrNull() ?: 0.0) > 0 &&
                    date.isNotBlank(),
                onClick = {
                    patient?.let { onSave(it, service, amount, currency, date, note) }
                }
            ) { Text("Save invoice") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun InvoicePaymentDialog(
    invoice: Invoice,
    outstanding: Double,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var amount by remember { mutableStateOf("") }
    var date by remember {
        mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
    }
    var note by remember { mutableStateOf("") }
    val parsedAmount = amount.toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record payment · ${invoice.invoiceNumber}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text("${invoice.patientName} · ${invoice.patientCode}")
                Text("Invoice total: ${invoice.totalAmount} ${invoice.currency}")
                Text("Outstanding: ${"%.2f".format(Locale.US, outstanding)} ${invoice.currency}")
                Field("Payment amount", amount) { amount = it }
                DatePickerField("Payment date", date) { date = it }
                Field("Payment note / method", note) { note = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsedAmount > 0 && parsedAmount <= outstanding + 0.000001 && date.isNotBlank(),
                onClick = { onSave(amount, date, note) }
            ) { Text("Save and issue receipt") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun TreatmentDialog(
    s: (String) -> String,
    patients: List<Patient>,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(patients.firstOrNull()?.name ?: "") }
    var title by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addTreatment")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(s("choosePatient"), name) { name = it }
                Field(s("title"), title) { title = it }
                Field(s("details"), details) { details = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && title.isNotBlank(),
                onClick = { onSave(name, title, details) }
            ) { Text(s("save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s("cancel")) }
        }
    )
}
