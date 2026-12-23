package com.dastan.dentalclinicmanager

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dastan.dentalclinicmanager.ui.AppointmentDialog
import com.dastan.dentalclinicmanager.ui.AppointmentPage
import com.dastan.dentalclinicmanager.ui.Dashboard
import com.dastan.dentalclinicmanager.ui.EditPatientDialog
import com.dastan.dentalclinicmanager.ui.InvoiceDialog
import com.dastan.dentalclinicmanager.ui.InvoicePage
import com.dastan.dentalclinicmanager.ui.InvoicePaymentDialog
import com.dastan.dentalclinicmanager.ui.OdontogramPage
import com.dastan.dentalclinicmanager.ui.PatientDialog
import com.dastan.dentalclinicmanager.ui.PatientPage
import com.dastan.dentalclinicmanager.ui.PatientProfilePage
import com.dastan.dentalclinicmanager.ui.PaymentPage
import com.dastan.dentalclinicmanager.ui.TreatmentDialog
import com.dastan.dentalclinicmanager.ui.TreatmentPage
import com.dastan.dentalclinicmanager.ui.calculateAge
import com.dastan.dentalclinicmanager.ui.generatePatientCode
import com.dastan.dentalclinicmanager.ui.theme.DentalClinicTheme
import com.dastan.dentalclinicmanager.ui.theme.Ivory
import com.dastan.dentalclinicmanager.ui.theme.Navy
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClinicApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClinicApp() {
    val context = LocalContext.current
    val database = remember { ClinicDatabase.get(context) }
    val dao = remember { database.clinicDao() }
    val scope = rememberCoroutineScope()

    var language by remember { mutableStateOf(AppLanguage.ENGLISH) }
    var screen by remember { mutableStateOf("home") }
    var showPatientDialog by remember { mutableStateOf(false) }
    var showEditPatientDialog by remember { mutableStateOf(false) }
    var patientSaveError by remember { mutableStateOf<String?>(null) }
    var showAppointmentDialog by remember { mutableStateOf(false) }
    var showTreatmentDialog by remember { mutableStateOf(false) }
    var showInvoiceDialog by remember { mutableStateOf(false) }
    var paymentInvoice by remember { mutableStateOf<Invoice?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }
    var selectedPatientId by remember { mutableStateOf<Int?>(null) }

    val patients by dao.patients().collectAsStateWithLifecycle(initialValue = emptyList())
    val appointments by dao.appointments().collectAsStateWithLifecycle(initialValue = emptyList())
    val payments by dao.payments().collectAsStateWithLifecycle(initialValue = emptyList())
    val invoices by dao.invoices().collectAsStateWithLifecycle(initialValue = emptyList())
    val treatments by dao.treatments().collectAsStateWithLifecycle(initialValue = emptyList())
    val patientAttachments by dao.attachments().collectAsStateWithLifecycle(initialValue = emptyList())

    val selectedPatient = remember(patients, selectedPatientId) {
        selectedPatientId?.let { id -> patients.firstOrNull { it.id == id } }
    }

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val patient = selectedPatient
        if (uri != null && patient != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            scope.launch {
                dao.addAttachment(
                    PatientAttachment(
                        patientCode = patient.code,
                        displayName = uri.lastPathSegment?.substringAfterLast('/')
                            ?: "Patient document",
                        uri = uri.toString(),
                        mimeType = context.contentResolver.getType(uri)
                            ?: "application/octet-stream"
                    )
                )
            }
        }
    }

    BackHandler {
        when {
            showExitDialog -> showExitDialog = false
            showPatientDialog -> showPatientDialog = false
            showEditPatientDialog -> showEditPatientDialog = false
            showAppointmentDialog -> showAppointmentDialog = false
            showInvoiceDialog -> showInvoiceDialog = false
            showTreatmentDialog -> showTreatmentDialog = false
            paymentInvoice != null -> paymentInvoice = null
            screen == "odontogram" -> screen = "patientDetail"
            screen == "patientDetail" -> screen = "patients"
            screen != "home" -> screen = "home"
            else -> showExitDialog = true
        }
    }

    val direction = if (language == AppLanguage.ENGLISH) LayoutDirection.Ltr else LayoutDirection.Rtl
    val strings: (String) -> String = { tr(language, it) }

    DentalClinicTheme {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Scaffold(
                containerColor = Ivory,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                strings("app"),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = Color.White) {
                        val navItems = listOf(
                            Triple("home", Icons.Filled.Home, Icons.Outlined.Home),
                            Triple("patients", Icons.Filled.People, Icons.Outlined.People),
                            Triple("appointments", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
                            Triple("payments", Icons.Filled.Payments, Icons.Outlined.Payments)
                        )
                        navItems.forEach { (route, selectedIcon, unselectedIcon) ->
                            val isSelected = screen == route ||
                                (route == "patients" && (screen == "patientDetail" || screen == "odontogram"))
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { screen = route },
                                modifier = Modifier.testTag("nav_$route"),
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) selectedIcon else unselectedIcon,
                                        contentDescription = strings(route)
                                    )
                                },
                                label = {
                                    Text(
                                        strings(route),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    when (screen) {
                        "home" -> Dashboard(
                            strings = strings,
                            patientsCount = patients.size,
                            appointmentsCount = appointments.size,
                            language = language,
                            onLanguage = { language = it },
                            onPatients = { screen = "patients" },
                            onAppointments = { screen = "appointments" },
                            onInvoices = { screen = "invoices" },
                            onTreatments = { screen = "treatments" },
                            onAddPatient = { showPatientDialog = true },
                            onAddAppointment = { showAppointmentDialog = true }
                        )

                        "patients" -> PatientPage(
                            strings = strings,
                            patients = patients,
                            onAdd = { showPatientDialog = true },
                            onOpen = {
                                selectedPatientId = it.id
                                screen = "patientDetail"
                            }
                        )

                        "patientDetail" -> selectedPatient?.let { patient ->
                            PatientProfilePage(
                                s = strings,
                                patient = patient,
                                appointments = appointments.filter { it.patientCode == patient.code },
                                invoices = invoices.filter { it.patientCode == patient.code },
                                payments = payments.filter { payment ->
                                    payment.invoiceId?.let { invoiceId ->
                                        invoices.any { it.id == invoiceId && it.patientCode == patient.code }
                                    } == true || (payment.invoiceId == null && payment.patientName == patient.name)
                                },
                                treatments = treatments.filter { it.patientName == patient.name },
                                attachments = patientAttachments.filter { it.patientCode == patient.code },
                                onBack = { screen = "patients" },
                                onEditPatient = { showEditPatientDialog = true },
                                onCreateInvoice = { showInvoiceDialog = true },
                                onRecordInvoicePayment = { paymentInvoice = it },
                                onOpenOdontogram = { screen = "odontogram" },
                                onAddAttachment = {
                                    attachmentPicker.launch(arrayOf("image/*", "application/pdf", "*/*"))
                                },
                                onOpenAttachment = { attachment ->
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(Uri.parse(attachment.uri), attachment.mimeType)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                                onDeleteAttachment = { scope.launch { dao.deleteAttachment(it.id) } }
                            )
                        }

                        "odontogram" -> selectedPatient?.let { patient ->
                            val entries by dao.odontogram(patient.code)
                                .collectAsStateWithLifecycle(initialValue = emptyList())
                            OdontogramPage(
                                patient = patient,
                                entries = entries,
                                onBack = { screen = "patientDetail" },
                                onSave = { tooth, surface, condition ->
                                    scope.launch {
                                        dao.clearOdontogramSurface(patient.code, tooth, surface)
                                        dao.saveOdontogramEntry(
                                            OdontogramEntry(
                                                patientCode = patient.code,
                                                toothNumber = tooth,
                                                surface = surface,
                                                condition = condition
                                            )
                                        )
                                    }
                                },
                                onDelete = { entry ->
                                    scope.launch { dao.deleteOdontogramEntry(entry.id) }
                                }
                            )
                        }

                        "appointments" -> AppointmentPage(
                            s = strings,
                            appointments = appointments,
                            onAdd = { showAppointmentDialog = true },
                            onComplete = {
                                scope.launch { dao.updateAppointmentStatus(it.id, "Completed") }
                            },
                            onToggleSeen = { item ->
                                scope.launch { dao.updateAppointmentSeen(item.id, !item.seen) }
                            },
                            onToggleReminderPaid = { item ->
                                scope.launch {
                                    dao.updateAppointmentReminderPaid(item.id, !item.reminderPaid)
                                }
                            },
                            onDelete = { scope.launch { dao.deleteAppointment(it.id) } }
                        )

                        "payments" -> PaymentPage(s = strings, payments = payments)

                        "invoices" -> InvoicePage(
                            s = strings,
                            invoices = invoices,
                            payments = payments,
                            onAdd = { showInvoiceDialog = true },
                            onAddPayment = { paymentInvoice = it }
                        )

                        "treatments" -> TreatmentPage(
                            s = strings,
                            treatments = treatments,
                            onAdd = { showTreatmentDialog = true }
                        )
                    }
                }
            }
        }
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Exit Dental Clinic Manager?") },
            text = { Text("Are you sure you want to close the app?") },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    (context as? Activity)?.finish()
                }) { Text("Exit") }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) { Text("Stay") }
            }
        )
    }

    if (showPatientDialog) {
        PatientDialog(
            s = strings,
            existingPatients = patients,
            onDismiss = { showPatientDialog = false }
        ) { firstName, middleName, lastName, phone, phone2, dob, specialty, history, notes ->
            scope.launch {
                try {
                    val patientName = listOf(firstName, middleName, lastName)
                        .joinToString(" ") { it.trim() }
                    dao.addPatient(
                        Patient(
                            code = generatePatientCode(patients.map { it.code }.toSet()),
                            name = patientName,
                            phone = phone.trim(),
                            age = calculateAge(dob),
                            dateOfBirth = dob.trim(),
                            phone2 = phone2.trim(),
                            specialty = specialty,
                            medicalHistory = history.trim(),
                            notes = notes.trim()
                        )
                    )
                    patientSaveError = null
                    showPatientDialog = false
                } catch (error: Exception) {
                    Log.e("PatientRegistration", "Failed to save patient", error)
                    patientSaveError =
                        "${error.javaClass.simpleName}: ${error.message ?: "No error details"}"
                }
            }
        }
    }

    if (showEditPatientDialog) {
        selectedPatient?.let { patient ->
            EditPatientDialog(
                patient = patient,
                onDismiss = { showEditPatientDialog = false }
            ) { firstName, middleName, lastName, phone, phone2, dob, specialty, history, notes ->
                scope.launch {
                    try {
                        val updatedName = listOf(firstName, middleName, lastName)
                            .filter { it.isNotBlank() }
                            .joinToString(" ") { it.trim() }
                        dao.updatePatient(
                            patient.copy(
                                name = updatedName,
                                phone = phone.trim(),
                                phone2 = phone2.trim(),
                                dateOfBirth = dob.trim(),
                                age = calculateAge(dob),
                                specialty = specialty,
                                medicalHistory = history.trim(),
                                notes = notes.trim()
                            )
                        )
                        dao.updatePatientNameReferences(patient.code, patient.name, updatedName)
                        showEditPatientDialog = false
                    } catch (error: Exception) {
                        patientSaveError =
                            "${error.javaClass.simpleName}: ${error.message ?: "Unable to update patient"}"
                    }
                }
            }
        }
    }

    patientSaveError?.let { errorMessage ->
        AlertDialog(
            onDismissRequest = { patientSaveError = null },
            title = { Text("Patient could not be saved") },
            text = { Text(errorMessage) },
            confirmButton = {
                TextButton(onClick = { patientSaveError = null }) { Text("OK") }
            }
        )
    }

    if (showAppointmentDialog) {
        AppointmentDialog(
            s = strings,
            patients = patients,
            onDismiss = { showAppointmentDialog = false }
        ) { name, code, date, time, reason, performed, nextPlan ->
            scope.launch {
                dao.addAppointment(
                    Appointment(
                        patientName = name,
                        patientCode = code,
                        date = date,
                        time = time,
                        reason = reason,
                        performedToday = performed,
                        nextVisitPlan = nextPlan
                    )
                )
            }
            showAppointmentDialog = false
        }
    }

    if (showInvoiceDialog) {
        InvoiceDialog(
            patients = patients,
            initialPatientCode = if (screen == "patientDetail") selectedPatient?.code else null,
            onDismiss = { showInvoiceDialog = false }
        ) { patient, service, amount, currency, date, note ->
            scope.launch {
                val nextNumber = "INV-${System.currentTimeMillis()}"
                dao.addInvoice(
                    Invoice(
                        invoiceNumber = nextNumber,
                        patientName = patient.name,
                        patientCode = patient.code,
                        serviceDescription = service,
                        totalAmount = amount,
                        currency = currency,
                        date = date,
                        note = note
                    )
                )
            }
            showInvoiceDialog = false
        }
    }

    paymentInvoice?.let { invoice ->
        val paidForInvoice = payments
            .filter { it.invoiceId == invoice.id }
            .sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val outstanding =
            ((invoice.totalAmount.toDoubleOrNull() ?: 0.0) - paidForInvoice).coerceAtLeast(0.0)
        InvoicePaymentDialog(
            invoice = invoice,
            outstanding = outstanding,
            onDismiss = { paymentInvoice = null }
        ) { amount, date, note ->
            scope.launch {
                dao.addPayment(
                    Payment(
                        patientName = invoice.patientName,
                        amount = amount,
                        currency = invoice.currency,
                        date = date,
                        note = note,
                        invoiceId = invoice.id,
                        receiptNumber = "R-${System.currentTimeMillis()}"
                    )
                )
            }
            paymentInvoice = null
        }
    }

    if (showTreatmentDialog) {
        TreatmentDialog(
            s = strings,
            patients = patients,
            onDismiss = { showTreatmentDialog = false }
        ) { name, title, details ->
            scope.launch {
                dao.addTreatment(Treatment(patientName = name, title = title, details = details))
            }
            showTreatmentDialog = false
        }
    }
}
