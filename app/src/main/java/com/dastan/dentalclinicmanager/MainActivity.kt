import android.os.Bundle
import android.app.Activity
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale

private val Navy = Color(0xFF163B63)
private val Teal = Color(0xFF36AFA3)
private val Sage = Color(0xFF91AA91)
private val Ivory = Color(0xFFF6F7F2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    var selectedPatient by remember { mutableStateOf<Patient?>(null) }

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val patient = selectedPatient
        if (uri != null && patient != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) { }
            scope.launch {
                dao.addAttachment(
                    PatientAttachment(
                        patientCode = patient.code,
                        displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Patient document",
                        uri = uri.toString(),
                        mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    )
                )
            }
        }
    }

    val patients by dao.patients().collectAsState(initial = emptyList())
    val appointments by dao.appointments().collectAsState(initial = emptyList())
    val payments by dao.payments().collectAsState(initial = emptyList())
    val invoices by dao.invoices().collectAsState(initial = emptyList())
    val treatments by dao.treatments().collectAsState(initial = emptyList())
    val patientAttachments by dao.attachments().collectAsState(initial = emptyList())

    BackHandler {
        when {
            showExitDialog -> showExitDialog = false
            showPatientDialog -> showPatientDialog = false
            showEditPatientDialog -> showEditPatientDialog = false
            showAppointmentDialog -> showAppointmentDialog = false
            showInvoiceDialog -> showInvoiceDialog = false
            paymentInvoice != null -> paymentInvoice = null
            screen != "home" -> screen = "home"
            else -> showExitDialog = true
        }
    }

    val direction = if (language == AppLanguage.ENGLISH) LayoutDirection.Ltr else LayoutDirection.Rtl
    val strings: (String) -> String = { tr(language, it) }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Navy,
            secondary = Teal,
            tertiary = Sage,
            background = Ivory,
            surface = Color.White
        ),
        typography = Typography()
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Scaffold(
                containerColor = Ivory,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(strings("app"), color = Color.White, fontWeight = FontWeight.Bold)
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = Color.White) {
                        listOf(
                            "home" to "home",
                            "patients" to "patients",
                            "appointments" to "appointments",
                            "payments" to "payments"
                        ).forEach { (route, label) ->
                            NavigationBarItem(
                                selected = screen == route,
                                onClick = { screen = route },
                                icon = { Text(navSymbol(route)) },
                                label = { Text(strings(label), maxLines = 1) }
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
                            onAddPatient = { showPatientDialog = true },
                            onAddAppointment = { showAppointmentDialog = true }
                        )
                        "patients" -> PatientPage(
                            strings = strings, patients = patients,
                            onAdd = { showPatientDialog = true },
                            onOpen = { selectedPatient = it; screen = "patientDetail" }
                        )
                        "patientDetail" -> selectedPatient?.let { patient ->
                            PatientProfilePage(
                                s = strings,
                                patient = patient,
                                appointments = appointments.filter { it.patientCode == patient.code },
                                invoices = invoices.filter { it.patientCode == patient.code },
                                payments = payments.filter { payment ->
                                    payment.invoiceId?.let { invoiceId -> invoices.any { it.id == invoiceId && it.patientCode == patient.code } } == true ||
                                        (payment.invoiceId == null && payment.patientName == patient.name)
                                },
                                treatments = treatments.filter { it.patientName == patient.name },
                                attachments = patientAttachments.filter { it.patientCode == patient.code },
                                onBack = { screen = "patients" },
                                onEditPatient = { showEditPatientDialog = true },
                                onCreateInvoice = { showInvoiceDialog = true },
                                onRecordInvoicePayment = { paymentInvoice = it },
                                onOpenOdontogram = { screen = "odontogram" },
                                onAddAttachment = { attachmentPicker.launch(arrayOf("image/*", "application/pdf", "*/*")) },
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
                            OdontogramPage(
                                patient = patient,
                                entries = dao.odontogram(patient.code).collectAsState(initial = emptyList()).value,
                                onBack = { screen = "patientDetail" },
                                onSave = { tooth, surface, condition ->
                                    scope.launch {
                                        dao.clearOdontogramSurface(patient.code, tooth, surface)
                                        dao.saveOdontogramEntry(OdontogramEntry(patientCode = patient.code, toothNumber = tooth, surface = surface, condition = condition))
                                    }
                                },
                                onDelete = { entry -> scope.launch { dao.deleteOdontogramEntry(entry.id) } }
                            )
                        }
                        "appointments" -> AppointmentPage(
                            strings, appointments,
                            onAdd = { showAppointmentDialog = true },
                            onOpenPatient = { patientCode ->
                                patients.firstOrNull { it.code == patientCode }?.let { patient ->
                                    selectedPatient = patient
                                    screen = "patientDetail"
                                }
                            },
                            onComplete = { scope.launch { dao.updateAppointmentStatus(it.id, "Completed") } },
                            onToggleSeen = { item -> scope.launch { dao.updateAppointmentSeen(item.id, !item.seen) } },
                            onToggleReminderPaid = { item -> scope.launch { dao.updateAppointmentReminderPaid(item.id, !item.reminderPaid) } },
                            onDelete = { scope.launch { dao.deleteAppointment(it.id) } }
                        )
                        "payments" -> PaymentPage(strings, payments)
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
            confirmButton = { TextButton(onClick = { showExitDialog = false; (context as? Activity)?.finish() }) { Text("Exit") } },
            dismissButton = { TextButton(onClick = { showExitDialog = false }) { Text("Stay") } }
        )
    }

    if (showPatientDialog) {
        PatientDialog(strings, patients, onDismiss = { showPatientDialog = false }) { firstName, middleName, lastName, phone, phone2, dob, specialty, history, notes ->
            scope.launch {
                try {
                    val patientName = listOf(firstName, middleName, lastName).joinToString(" ") { it.trim() }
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
                    android.util.Log.e("PatientRegistration", "Failed to save patient", error)
                    patientSaveError = "${error.javaClass.simpleName}: ${error.message ?: "No error details"}"
                }
            }
        }
    }

    if (showEditPatientDialog) {
        selectedPatient?.let { patient ->
            EditPatientDialog(patient = patient, onDismiss = { showEditPatientDialog = false }) { firstName, middleName, lastName, phone, phone2, dob, specialty, history, notes ->
                scope.launch {
                    try {
                        val updatedName = listOf(firstName, middleName, lastName).joinToString(" ") { it.trim() }
                        dao.updatePatient(patient.copy(name = updatedName, phone = phone.trim(), phone2 = phone2.trim(),
                            dateOfBirth = dob.trim(), age = calculateAge(dob), specialty = specialty,
                            medicalHistory = history.trim(), notes = notes.trim()))
                        dao.updatePatientNameReferences(patient.code, patient.name, updatedName)
                        selectedPatient = patient.copy(name = updatedName, phone = phone.trim(), phone2 = phone2.trim(),
                            dateOfBirth = dob.trim(), age = calculateAge(dob), specialty = specialty,
                            medicalHistory = history.trim(), notes = notes.trim())
                        showEditPatientDialog = false
                    } catch (error: Exception) {
                        patientSaveError = "${error.javaClass.simpleName}: ${error.message ?: "Unable to update patient"}"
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
        AppointmentDialog(strings, patients, onDismiss = { showAppointmentDialog = false }) { name, code, date, time, reason, performed, nextPlan ->
            scope.launch { dao.addAppointment(Appointment(patientName = name, patientCode = code, date = date, time = time, reason = reason, performedToday = performed, nextVisitPlan = nextPlan)) }
            showAppointmentDialog = false
        }
    }


    if (showInvoiceDialog) {
        InvoiceDialog(strings, patients, initialPatientCode = selectedPatient?.code, onDismiss = { showInvoiceDialog = false }) { patient, service, amount, currency, date, note ->
            scope.launch {
                val nextNumber = "INV-${System.currentTimeMillis()}"
                dao.addInvoice(Invoice(invoiceNumber = nextNumber, patientName = patient.name, patientCode = patient.code,
                    serviceDescription = service, totalAmount = amount, currency = currency, date = date, note = note))
            }
            showInvoiceDialog = false
        }
    }

    paymentInvoice?.let { invoice ->
        val paidForInvoice = payments.filter { it.invoiceId == invoice.id }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val outstanding = ((invoice.totalAmount.toDoubleOrNull() ?: 0.0) - paidForInvoice).coerceAtLeast(0.0)
        InvoicePaymentDialog(invoice = invoice, outstanding = outstanding, onDismiss = { paymentInvoice = null }) { amount, date, note ->
            scope.launch {
                dao.addPayment(Payment(patientName = invoice.patientName, amount = amount, currency = invoice.currency,
                    date = date, note = note, invoiceId = invoice.id, receiptNumber = "R-${System.currentTimeMillis()}"))
            }
            paymentInvoice = null
        }
    }

    if (showTreatmentDialog) {
        TreatmentDialog(strings, patients, onDismiss = { showTreatmentDialog = false }) { name, title, details ->
            scope.launch { dao.addTreatment(Treatment(patientName = name, title = title, details = details)) }
            showTreatmentDialog = false
        }
    }
}

private fun navSymbol(route: String) = when (route) {
    "home" -> "⌂"
    "patients" -> "♙"
    "appointments" -> "▦"
    "payments" -> "¤"
    "invoices" -> "▤"
    else -> "✚"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard(
    strings: (String) -> String,
    patientsCount: Int,
    appointmentsCount: Int,
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
    onPatients: () -> Unit,
    onAppointments: () -> Unit,
    onAddPatient: () -> Unit,
    onAddAppointment: () -> Unit
) {
    Text(strings("home"), style = MaterialTheme.typography.headlineMedium, color = Navy, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
    Card(
        colors = CardDefaults.cardColors(containerColor = Navy),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(strings("app"), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
            ) { Text(choice.second) }
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(strings("home"), fontWeight = FontWeight.SemiBold, color = Navy)
    Spacer(Modifier.height(8.dp))
    ActionCard("＋  ${strings("addPatient")}", onAddPatient)
    ActionCard("＋  ${strings("addAppointment")}", onAddAppointment)
    ActionCard(strings("patients"), onPatients)
    ActionCard(strings("appointments"), onAppointments)
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = Teal, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = Navy)
        }
    }
}

@Composable
private fun ActionCard(label: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Navy, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PatientPage(
    strings: (String) -> String,
    patients: List<Patient>,
    onAdd: () -> Unit,
    onOpen: (Patient) -> Unit
) {
    val context = LocalContext.current
    val categories = listOf("General Dentistry", "Orthodontics", "Implants", "Endodontics", "Restorative", "Crowns & Bridges", "Periodontal", "Pediatric", "Cosmetic")
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(strings("patients"), strings("addPatient"), onAdd)
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Search name, patient code, or phone number") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") }
        )
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + categories) { category ->
                FilterChip(selected = selectedCategory == category, onClick = { selectedCategory = category }, label = { Text(category) })
            }
        }
        val filtered = patients.filter { patient ->
            val patientCategories = patient.specialty.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val matchesQuery = query.isBlank() || patient.name.contains(query, true) || patient.code.contains(query, true) || patient.phone.contains(query.filter { it.isDigit() || it == '+' }, true) || patient.phone2.contains(query.filter { it.isDigit() || it == '+' }, true)
            val matchesCategory = selectedCategory == "All" || patientCategories.any { it.equals(selectedCategory, true) || (selectedCategory == "Implants" && it.equals("Dental Implant", true)) }
            matchesQuery && matchesCategory
        }
        if (filtered.isEmpty()) EmptyMessage(if (patients.isEmpty()) strings("emptyPatients") else "No matching patients")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { patient ->
                Card(modifier = Modifier.fillMaxWidth().clickable { onOpen(patient) }, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(patient.name, color = Navy, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(patient.code, color = Teal, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = {
                            val number = patient.phone.ifBlank { patient.phone2 }
                            if (number.isNotBlank()) runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
                        }, enabled = patient.phone.isNotBlank() || patient.phone2.isNotBlank()) {
                            Icon(Icons.Filled.Call, contentDescription = "Call patient", tint = Teal)
                        }
                        IconButton(onClick = {
                            val number = patient.phone.ifBlank { patient.phone2 }.filter { it.isDigit() || it == '+' }
                            if (number.isNotBlank()) {
                                val waNumber = number.replace("+", "")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber"))) }
                            }
                        }, enabled = patient.phone.isNotBlank() || patient.phone2.isNotBlank()) {
                            Icon(Icons.Filled.Chat, contentDescription = "WhatsApp", tint = Teal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PatientProfilePage(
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("← ${s("patients")}") }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(patient.code, color = Teal, fontWeight = FontWeight.Bold); TextButton(onClick = onEditPatient) { Text("Edit") } }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Navy), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text(patient.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (patient.phone.isNotBlank()) CopyablePhone(patient.phone, "Primary")
                    if (patient.phone2.isNotBlank()) CopyablePhone(patient.phone2, "Secondary")
                    if (patient.age.isNotBlank()) Text("${s("age")}: ${patient.age}", color = Color.White)
                }
            }
        }
        item {
            Button(onClick = onOpenOdontogram, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Teal)) {
                Text("Open interactive dental chart / Odontogram")
            }
        }
        item { ProfileSection("Medical record") {
            if (patient.medicalHistory.isBlank() && patient.notes.isBlank()) Text("No medical information recorded yet.")
            if (patient.medicalHistory.isNotBlank()) Text("${s("history")}: ${patient.medicalHistory}")
            if (patient.notes.isNotBlank()) Text("${s("notes")}: ${patient.notes}")
        } }
        item { ProfileSection("Visits (${appointments.size})") {
            if (appointments.isEmpty()) Text("No visits recorded.")
            appointments.forEach { Text("${it.date} • ${it.time} — ${it.reason} (${it.status})") }
        } }
        item { ProfileSection("Treatment plans (${treatments.size})") {
            if (treatments.isEmpty()) Text("No treatment plans recorded.")
            treatments.forEach { Text("${it.title}: ${it.details} — ${it.status}") }
        } }
        item { ProfileSection("Invoices (${invoices.size})") {
            Button(onClick = onCreateInvoice, colors = ButtonDefaults.buttonColors(containerColor = Teal)) { Text("＋ Create invoice") }
            if (invoices.isEmpty()) Text("No invoices for this patient yet.")
            invoices.sortedByDescending { it.id }.forEach { invoice ->
                val invoicePayments = payments.filter { it.invoiceId == invoice.id }
                val paid = invoicePayments.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
                val total = invoice.totalAmount.toDoubleOrNull() ?: 0.0
                val remaining = (total - paid).coerceAtLeast(0.0)
                Card(colors = CardDefaults.cardColors(containerColor = Ivory), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(invoice.invoiceNumber, color = Navy, fontWeight = FontWeight.Bold)
                        Text("${invoice.date} • ${invoice.serviceDescription}")
                        Text("Total: ${invoice.totalAmount} ${invoice.currency}")
                        Text("Paid: ${"%.2f".format(Locale.US, paid)} ${invoice.currency}")
                        Text("Remaining: ${"%.2f".format(Locale.US, remaining)} ${invoice.currency}", color = if (remaining <= 0.000001) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                        Text(if (remaining <= 0.000001) "PAID" else "UNPAID", color = if (remaining <= 0.000001) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                        if (remaining > 0.000001) Button(onClick = { onRecordInvoicePayment(invoice) }) { Text("Record payment / issue receipt") }
                    }
                }
            }
        } }
        item { ProfileSection("Payments (${payments.size})") {
            if (payments.isEmpty()) Text("No payments recorded.")
            payments.forEach { Text("${it.amount} ${it.currency} • ${it.date} ${it.note}") }
        } }
        item { ProfileSection("Patient documents (${attachments.size})") {
            Text("Files added here stay linked to patient ID ${patient.code}.", color = Sage)
            Button(onClick = onAddAttachment, colors = ButtonDefaults.buttonColors(containerColor = Teal)) {
                Text("＋ Add photo / X-ray / PDF / document")
            }
            if (attachments.isEmpty()) Text("No documents uploaded yet.")
            attachments.forEach { file ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onOpenAttachment(file) }, modifier = Modifier.weight(1f)) {
                        Text(file.displayName, maxLines = 2)
                    }
                    TextButton(onClick = { onDeleteAttachment(file) }) { Text("Delete", color = Color(0xFFB3261E)) }
                }
            }
        } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OdontogramPage(
    patient: Patient,
    entries: List<OdontogramEntry>,
    onBack: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: (OdontogramEntry) -> Unit
) {
    var selectedTooth by remember { mutableStateOf("11") }
    var selectedSurface by remember { mutableStateOf("Whole tooth") }
    var condition by remember { mutableStateOf("Healthy") }
    val permanentUpper = (18 downTo 11).map { it.toString() } + (21..28).map { it.toString() }
    val permanentLower = (48 downTo 41).map { it.toString() } + (31..38).map { it.toString() }
    val primaryUpper = (55 downTo 51).map { it.toString() } + (61..65).map { it.toString() }
    val primaryLower = (85 downTo 81).map { it.toString() } + (71..75).map { it.toString() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onBack) { Text("← Patient") }
                Text(patient.code, color = Teal, fontWeight = FontWeight.Bold)
            }
            Text("Dental chart · ${patient.name}", color = Navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Select a tooth, surface and condition, then save the finding.", color = Color.Gray)
        }
        item { Text("Permanent teeth", fontWeight = FontWeight.Bold, color = Navy) }
        item { ToothRow(permanentUpper, selectedTooth) { selectedTooth = it } }
        item { ToothRow(permanentLower, selectedTooth) { selectedTooth = it } }
        item { Text("Primary teeth", fontWeight = FontWeight.Bold, color = Navy) }
        item { ToothRow(primaryUpper, selectedTooth) { selectedTooth = it } }
        item { ToothRow(primaryLower, selectedTooth) { selectedTooth = it } }
        item {
            ProfileSection("Record finding · Tooth $selectedTooth") {
                Text("Surface")
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Whole tooth", "M", "D", "B", "L", "O/I").forEach { value ->
                        FilterChip(selected = selectedSurface == value, onClick = { selectedSurface = value }, label = { Text(value) })
                    }
                }
                Text("Condition")
                Column {
                    listOf("Healthy", "Caries", "Restoration", "Missing", "Crown", "Root canal", "Planned treatment", "Completed treatment").chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { value ->
                                FilterChip(selected = condition == value, onClick = { condition = value }, label = { Text(value) })
                            }
                        }
                    }
                }
                Button(onClick = { onSave(selectedTooth, selectedSurface, condition) }, modifier = Modifier.fillMaxWidth()) { Text("Save tooth finding") }
            }
        }
        item { ProfileSection("Saved findings (${entries.size})") {
            if (entries.isEmpty()) Text("No findings saved yet.")
            entries.forEach { entry ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${entry.toothNumber} · ${entry.surface}: ${entry.condition}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { onDelete(entry) }) { Text("Delete") }
                }
            }
        } }
        item { Text("Clinical documentation aid only. Confirm findings clinically before treatment.", color = Color.Gray, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun ToothRow(teeth: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        teeth.forEach { tooth ->
            val active = tooth == selected
            Surface(
                modifier = Modifier.weight(1f).height(42.dp).clickable { onSelect(tooth) },
                shape = RoundedCornerShape(6.dp),
                color = if (active) Teal else Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (active) Navy else Color.LightGray)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(tooth, color = if (active) Color.White else Navy, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ProfileSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = Navy, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppointmentPage(
    s: (String) -> String,
    appointments: List<Appointment>,
    onAdd: () -> Unit,
    onOpenPatient: (String) -> Unit,
    onComplete: (Appointment) -> Unit,
    onToggleSeen: (Appointment) -> Unit,
    onToggleReminderPaid: (Appointment) -> Unit,
    onDelete: (Appointment) -> Unit
) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var selectedDate by remember { mutableStateOf(today) }
    var search by remember { mutableStateOf("") }
    var selectedView by remember { mutableStateOf("list") }
    var visibleMonth by remember {
        mutableStateOf(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) })
    }
    var showMonthYearPicker by remember { mutableStateOf(false) }
    var draftMonth by remember { mutableIntStateOf(visibleMonth.get(Calendar.MONTH)) }
    var draftYear by remember { mutableStateOf(visibleMonth.get(Calendar.YEAR).toString()) }
    var monthMenuExpanded by remember { mutableStateOf(false) }

    fun dateCalendar(value: String): Calendar {
        val parsed = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(value)
        }.getOrNull()
        return Calendar.getInstance().apply {
            if (parsed != null) time = parsed
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun updateSelectedDate(value: String) {
        selectedDate = value
        visibleMonth = dateCalendar(value).apply { set(Calendar.DAY_OF_MONTH, 1) }
    }

    fun shiftSelectedDay(amount: Int) {
        val next = dateCalendar(selectedDate)
        next.add(Calendar.DAY_OF_MONTH, amount)
        updateSelectedDate(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(next.time))
    }

    fun shiftMonth(amount: Int) {
        val current = dateCalendar(selectedDate)
        val wantedDay = current.get(Calendar.DAY_OF_MONTH)
        current.set(Calendar.DAY_OF_MONTH, 1)
        current.add(Calendar.MONTH, amount)
        val lastDay = current.getActualMaximum(Calendar.DAY_OF_MONTH)
        current.set(Calendar.DAY_OF_MONTH, minOf(wantedDay, lastDay))
        updateSelectedDate(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(current.time))
    }

    val searchedAppointments = appointments.filter { item ->
        search.isBlank() ||
            item.patientName.contains(search.trim(), ignoreCase = true) ||
            item.patientCode.contains(search.trim(), ignoreCase = true)
    }
    val appointmentsByDate = searchedAppointments.groupBy { it.date }
    val selectedAppointments = appointmentsByDate[selectedDate].orEmpty()
        .sortedWith(compareBy<Appointment> { it.time })

    val monthYear = visibleMonth.get(Calendar.YEAR)
    val monthIndex = visibleMonth.get(Calendar.MONTH)
    val monthTitle = remember(monthYear, monthIndex) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(visibleMonth.time)
    }
    val calendarCells = remember(monthYear, monthIndex) {
        val first = Calendar.getInstance().apply {
            set(Calendar.YEAR, monthYear)
            set(Calendar.MONTH, monthIndex)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val offset = first.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
        val daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        (0 until 42).map { index ->
            val day = index - offset + 1
            if (day in 1..daysInMonth) {
                String.format(Locale.US, "%04d-%02d-%02d", monthYear, monthIndex + 1, day)
            } else null
        }
    }

    val selectedLabel = remember(selectedDate) {
        runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(selectedDate)?.let {
                SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(it)
            } ?: selectedDate
        }.getOrDefault(selectedDate)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(s("appointments"), s("addAppointment"), onAdd)

        // The three view controls intentionally sit above the shared search field.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple("list", "☷", "List"),
                Triple("grid", "▦", "Grid"),
                Triple("calendar", "▣", "Calendar")
            ).forEach { (view, glyph, label) ->
                val active = selectedView == view
                Card(
                    modifier = Modifier.weight(1f).clickable { selectedView = view },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (active) Color(0xFFDDF4E8) else Color(0xFFF2F4F1)
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        if (active) 1.5.dp else 0.5.dp,
                        if (active) Teal else Color(0xFFE1E5E1)
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(glyph, color = Navy, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            label,
                            color = Navy,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                        if (active && view == "list") {
                            Text("Default", color = Color(0xFF247A50), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search patient name or code") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") }
        )

        when (selectedView) {
            "list" -> {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Appointments", color = Navy, fontWeight = FontWeight.Bold)
                        Text(selectedLabel, color = Sage, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { updateSelectedDate(today) }) { Text("Today") }
                }
                Text(
                    "${selectedAppointments.size} appointments",
                    color = Navy,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                if (selectedAppointments.isEmpty()) {
                    EmptyMessage("No appointments for this date.")
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 12.dp)
                    ) {
                        selectedAppointments.forEach { appointment ->
                            AppointmentRecordCard(
                                s = s,
                                appointment = appointment,
                                onOpenPatient = onOpenPatient,
                                onComplete = onComplete,
                                onToggleSeen = onToggleSeen,
                                onToggleReminderPaid = onToggleReminderPaid,
                                onDelete = onDelete
                            )
                        }
                    }
                }
            }

            "grid" -> {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Selected day", color = Navy, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { updateSelectedDate(today) }) { Text("Today") }
                }
                key(selectedDate) {
                    DatePickerField(
                        label = "Choose appointment date",
                        value = selectedDate,
                        onValueChange = { updateSelectedDate(it) }
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { shiftSelectedDay(-1) }) { Text("‹ Previous day") }
                    Text(selectedDate, color = Navy, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { shiftSelectedDay(1) }) { Text("Next day ›") }
                }
                Text(
                    "${selectedAppointments.size} appointments",
                    color = Navy,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                if (selectedAppointments.isEmpty()) {
                    EmptyMessage("No appointments for this date.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        selectedAppointments.forEach { appointment ->
                            AppointmentRecordCard(
                                s = s,
                                appointment = appointment,
                                onOpenPatient = onOpenPatient,
                                onComplete = onComplete,
                                onToggleSeen = onToggleSeen,
                                onToggleReminderPaid = onToggleReminderPaid,
                                onDelete = onDelete,
                                compact = true
                            )
                        }
                    }
                }
            }

            else -> {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = {
                        draftMonth = monthIndex
                        draftYear = monthYear.toString()
                        showMonthYearPicker = true
                    }) {
                        Text("$monthTitle  ▾", color = Navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { shiftMonth(-1) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("‹", style = MaterialTheme.typography.titleLarge)
                        }
                        Spacer(Modifier.width(4.dp))
                        OutlinedButton(onClick = { shiftMonth(1) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("›", style = MaterialTheme.typography.titleLarge)
                        }
                        TextButton(onClick = { updateSelectedDate(today) }) { Text("Today") }
                    }
                }

                val weekdays = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
                Row(Modifier.fillMaxWidth()) {
                    weekdays.forEach { day ->
                        Text(
                            day,
                            modifier = Modifier.weight(1f).padding(vertical = 7.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = Navy,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                for (week in 0 until 6) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (weekday in 0 until 7) {
                            val date = calendarCells[week * 7 + weekday]
                            if (date == null) {
                                Box(Modifier.weight(1f).height(76.dp))
                            } else {
                                val dayAppointments = appointmentsByDate[date].orEmpty().sortedBy { it.time }
                                val isSelected = date == selectedDate
                                val dayNumber = date.substring(8, 10).toInt()
                                Card(
                                    modifier = Modifier.weight(1f).height(76.dp).clickable {
                                        updateSelectedDate(date)
                                    },
                                    shape = RoundedCornerShape(7.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = when {
                                            isSelected -> Color(0xFFDDF4E8)
                                            dayAppointments.isNotEmpty() -> Color(0xFFF0F7F2)
                                            else -> Color.White
                                        }
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (isSelected) 2.dp else 0.5.dp,
                                        if (isSelected) Teal else Color(0xFFE3E7E3)
                                    )
                                ) {
                                    Column(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 4.dp)) {
                                        Text(
                                            dayNumber.toString(),
                                            color = if (isSelected) Navy else Color.DarkGray,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        dayAppointments.take(2).forEach { appointment ->
                                            Text(
                                                appointment.time,
                                                color = Color(0xFF247A50),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        }
                                        if (dayAppointments.size > 2) {
                                            Text(
                                                "+${dayAppointments.size - 2}",
                                                color = Color(0xFF247A50),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    "$selectedLabel • ${selectedAppointments.size} appointments",
                    color = Navy,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                )
                if (selectedAppointments.isEmpty()) {
                    EmptyMessage("No appointments for this date.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                        selectedAppointments.forEach { appointment ->
                            AppointmentRecordCard(
                                s = s,
                                appointment = appointment,
                                onOpenPatient = onOpenPatient,
                                onComplete = onComplete,
                                onToggleSeen = onToggleSeen,
                                onToggleReminderPaid = onToggleReminderPaid,
                                onDelete = onDelete,
                                compact = true
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMonthYearPicker) {
        AlertDialog(
            onDismissRequest = { showMonthYearPicker = false },
            title = { Text("Choose month and year") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box {
                        OutlinedButton(onClick = { monthMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(SimpleDateFormat("MMMM", Locale.getDefault()).format(
                                Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.MONTH, draftMonth) }.time
                            ))
                        }
                        DropdownMenu(
                            expanded = monthMenuExpanded,
                            onDismissRequest = { monthMenuExpanded = false }
                        ) {
                            (0..11).forEach { month ->
                                DropdownMenuItem(
                                    text = { Text(SimpleDateFormat("MMMM", Locale.getDefault()).format(
                                        Calendar.getInstance().apply { set(Calendar.MONTH, month) }.time
                                    )) },
                                    onClick = {
                                        draftMonth = month
                                        monthMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = draftYear,
                        onValueChange = { draftYear = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val year = draftYear.toIntOrNull()
                    if (year != null && year in 1900..2200) {
                        val currentDay = dateCalendar(selectedDate).get(Calendar.DAY_OF_MONTH)
                        val target = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, draftMonth)
                            set(Calendar.DAY_OF_MONTH, 1)
                            set(Calendar.HOUR_OF_DAY, 0)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                            set(Calendar.DAY_OF_MONTH, minOf(currentDay, getActualMaximum(Calendar.DAY_OF_MONTH)))
                        }
                        updateSelectedDate(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(target.time))
                    }
                    showMonthYearPicker = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showMonthYearPicker = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AppointmentRecordCard(
    s: (String) -> String,
    appointment: Appointment,
    onOpenPatient: (String) -> Unit,
    onComplete: (Appointment) -> Unit,
    onToggleSeen: (Appointment) -> Unit,
    onToggleReminderPaid: (Appointment) -> Unit,
    onDelete: (Appointment) -> Unit,
    compact: Boolean = false
) {
    var confirmDelete by remember(appointment.id) { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(if (compact) 11.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    appointment.patientName,
                    color = Navy,
                    fontWeight = FontWeight.Bold,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).clickable { onOpenPatient(appointment.patientCode) }
                )
                Text(appointment.time, color = Teal, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
            Text("${appointment.date}  •  ${s("code")}: ${appointment.patientCode}")
            if (!compact || appointment.reason.isNotBlank()) {
                if (appointment.reason.isNotBlank()) Text("${s("reason")}: ${appointment.reason}")
            }
            if (appointment.performedToday.isNotBlank()) Text("Done: ${appointment.performedToday}")
            if (appointment.nextVisitPlan.isNotBlank()) Text("Next visit: ${appointment.nextVisitPlan}")
            Text("${s("status")}: ${statusLabel(s, appointment.status)}")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(
                    onClick = { onToggleSeen(appointment) },
                    label = { Text(if (appointment.seen) "● Seen" else "○ Not seen") }
                )
                AssistChip(
                    onClick = { onToggleReminderPaid(appointment) },
                    label = { Text(if (appointment.reminderPaid) "● Reminder: Paid" else "○ Reminder: Unpaid") },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (appointment.reminderPaid) Color(0xFFE4F4EA) else Color(0xFFF3F0E9),
                        labelColor = if (appointment.reminderPaid) Color(0xFF167447) else Color(0xFF665C4E)
                    )
                )
            }
            Row {
                if (appointment.status != "Completed") {
                    TextButton(onClick = { onComplete(appointment) }) { Text(s("markCompleted")) }
                }
                TextButton(onClick = { confirmDelete = true }) {
                    Text(s("delete"), color = Color(0xFFB3261E))
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete appointment?") },
            text = { Text("This appointment will be removed. Continue?") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(appointment) }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PaymentPage(s: (String) -> String, payments: List<Payment>) {
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }
    val filtered = payments.filter { item ->
        (fromDate.isBlank() || item.date >= fromDate) && (toDate.isBlank() || item.date <= toDate)
    }.sortedByDescending { it.date }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(s("payments"), style = MaterialTheme.typography.headlineSmall, color = Navy, fontWeight = FontWeight.Bold)
        Text("Payment history · read only", color = Sage)
        DatePickerField("From", fromDate) { fromDate = it }
        DatePickerField("To", toDate) { toDate = it }
        TextButton(onClick = { fromDate = ""; toDate = "" }) { Text("Clear date filter") }
        if (filtered.isEmpty()) EmptyMessage(s("emptyPayments"))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.patientName, color = Navy, fontWeight = FontWeight.Bold)
                        Text("${item.amount} ${item.currency}  •  ${item.date}")
                        if (item.note.isNotBlank()) Text(item.note)
                        if (item.receiptNumber.isNotBlank()) Text("Receipt: ${item.receiptNumber}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoicePage(
    invoices: List<Invoice>,
    payments: List<Payment>,
    onAdd: () -> Unit,
    onAddPayment: (Invoice) -> Unit
) {
    PageHeader("Invoices", "Create invoice", onAdd)
    if (invoices.isEmpty()) EmptyMessage("No invoices yet")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(invoices, key = { it.id }) { invoice ->
            val paid = payments.filter { it.invoiceId == invoice.id }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
            val total = invoice.totalAmount.toDoubleOrNull() ?: 0.0
            val remaining = (total - paid).coerceAtLeast(0.0)
            val isPaid = remaining <= 0.000001
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(invoice.invoiceNumber, color = Navy, fontWeight = FontWeight.Bold)
                    Text(invoice.patientName + " · " + invoice.patientCode)
                    Text(invoice.serviceDescription)
                    Text("Date: ${invoice.date}")
                    Text("Total: ${invoice.totalAmount} ${invoice.currency}")
                    Text("Paid: ${"%.2f".format(Locale.US, paid)} ${invoice.currency}")
                    Text("Remaining: ${"%.2f".format(Locale.US, remaining)} ${invoice.currency}", color = if (isPaid) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                    Text(if (isPaid) "PAID" else "UNPAID", color = if (isPaid) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                    if (!isPaid) Button(onClick = { onAddPayment(invoice) }) { Text("Record payment / issue receipt") }
                    payments.filter { it.invoiceId == invoice.id }.forEach { payment ->
                        Text("Receipt ${payment.receiptNumber}: ${payment.amount} ${payment.currency} · ${payment.date}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (invoice.note.isNotBlank()) Text(invoice.note, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun InvoiceDialog(
    s: (String) -> String,
    patients: List<Patient>,
    initialPatientCode: String?,
    onDismiss: () -> Unit,
    onSave: (Patient, String, String, String, String, String) -> Unit
) {
    var patientCode by remember { mutableStateOf(initialPatientCode ?: patients.firstOrNull()?.code ?: "") }
    val patient = patients.firstOrNull { it.code == patientCode }
    var service by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("IQD") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create invoice") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (patients.isEmpty()) Text("Add a patient before creating an invoice")
                else if (initialPatientCode != null) {
                    Text("Patient: ${patient?.name ?: "Selected patient"} (${initialPatientCode})")
                } else patients.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = patientCode == item.code, onClick = { patientCode = item.code })
                        Text("${item.name} (${item.code})")
                    }
                }
                Field("Service / treatment", service) { service = it }
                Field("Total amount", amount) { amount = it }
                Field("Currency", currency) { currency = it.uppercase() }
                DatePickerField("Invoice date", date) { date = it }
                Field("Notes", note) { note = it }
            }
        },
        confirmButton = { TextButton(enabled = patient != null && service.isNotBlank() && (amount.toDoubleOrNull() ?: 0.0) > 0 && date.isNotBlank(), onClick = { patient?.let { onSave(it, service, amount, currency, date, note) } }) { Text("Save invoice") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun InvoicePaymentDialog(
    invoice: Invoice,
    outstanding: Double,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record payment · ${invoice.invoiceNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("${invoice.patientName} · ${invoice.patientCode}")
                Text("Invoice total: ${invoice.totalAmount} ${invoice.currency}")
                Text("Outstanding: ${"%.2f".format(Locale.US, outstanding)} ${invoice.currency}")
                Field("Payment amount", amount) { amount = it }
                DatePickerField("Payment date", date) { date = it }
                Field("Payment note / method", note) { note = it }
            }
        },
        confirmButton = { TextButton(enabled = (amount.toDoubleOrNull() ?: 0.0) > 0 && (amount.toDoubleOrNull() ?: 0.0) <= outstanding && date.isNotBlank(), onClick = { onSave(amount, date, note) }) { Text("Save and issue receipt") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun TreatmentPage(s: (String) -> String, treatments: List<Treatment>, onAdd: () -> Unit) {
    PageHeader(s("treatments"), s("addTreatment"), onAdd)
    if (treatments.isEmpty()) EmptyMessage(s("emptyTreatments"))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(treatments, key = { it.id }) { item ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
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

@Composable
private fun PageHeader(title: String, action: String, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Navy, fontWeight = FontWeight.Bold)
        Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = Teal)) { Text("+") }
    }
    Text(action, color = Navy, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun EmptyMessage(message: String) {
    Text(message, color = Sage, modifier = Modifier.padding(vertical = 12.dp))
}

private fun statusLabel(s: (String) -> String, status: String) = when (status) {
    "Completed" -> s("completed")
    "Cancelled" -> s("cancelled")
    "No-show" -> s("noshow")
    else -> s("scheduled")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditPatientDialog(
    patient: Patient,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String) -> Unit
) {
    val parts = remember(patient.id) { patient.name.trim().split(Regex("\\s+")) }
    var first by remember { mutableStateOf(parts.firstOrNull().orEmpty()) }
    var middle by remember { mutableStateOf(if (parts.size > 2) parts.subList(1, parts.size - 1).joinToString(" ") else "") }
    var last by remember { mutableStateOf(parts.lastOrNull().orEmpty()) }
    var phone by remember { mutableStateOf(patient.phone) }
    var phone2 by remember { mutableStateOf(patient.phone2) }
    var dob by remember { mutableStateOf(patient.dateOfBirth) }
    val categories = listOf("General Dentistry", "Orthodontics", "Implants", "Endodontics", "Restorative", "Crowns & Bridges", "Periodontal", "Pediatric", "Cosmetic")
    var selected by remember { mutableStateOf(patient.specialty.split(",").map { it.trim() }.filter { it.isNotBlank() && categories.any { c -> c.equals(it, true) } }.toSet()) }
    var custom by remember { mutableStateOf(patient.specialty.split(",").map { it.trim() }.filter { v -> v.isNotBlank() && categories.none { it.equals(v, true) } }) }
    var customInput by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(patient.medicalHistory) }
    var notes by remember { mutableStateOf(patient.notes) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Edit patient · ${patient.code}") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("First name *", first) { first = it }
                Field("Middle name", middle) { middle = it }
                Field("Last name *", last) { last = it }
                Field("Primary phone", phone) { phone = it }
                Field("Secondary phone", phone2) { phone2 = it }
                DatePickerField(label = "Date of birth", value = dob, onValueChange = { dob = it })
                Text("Treatment categories", color = Navy, fontWeight = FontWeight.SemiBold)
                categories.forEach { category -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = category in selected, onCheckedChange = { checked -> selected = if (checked) selected + category else selected - category })
                    Text(category)
                } }
                custom.forEach { Text("✓ $it", color = Teal) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = customInput, onValueChange = { customInput = it }, label = { Text("Custom category") }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { val v = customInput.trim(); if (v.isNotBlank() && (categories + custom).none { it.equals(v, true) }) custom = custom + v; customInput = "" }) { Text("Add") }
                }
                Field("Medical history", history) { history = it }
                Field("Notes", notes) { notes = it }
                Text("Patient code remains unchanged: ${patient.code}", color = Teal)
            }
        },
        confirmButton = { TextButton(enabled = first.isNotBlank() && last.isNotBlank() && (selected.isNotEmpty() || custom.isNotEmpty()), onClick = { onSave(first, middle, last, phone, phone2, dob, (selected + custom).joinToString(", "), history, notes) }) { Text("Save changes") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PatientDialog(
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
    val allCategories = listOf("General Dentistry", "Orthodontics", "Implants", "Endodontics", "Restorative", "Crowns & Bridges", "Periodontal", "Pediatric", "Cosmetic")
    var selectedCategories by remember { mutableStateOf(setOf("General Dentistry")) }
    var customCategory by remember { mutableStateOf("") }
    var customCategories by remember { mutableStateOf(listOf<String>()) }
    val specialty = (selectedCategories + customCategories).joinToString(", ")
    var history by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var duplicateWarning by remember { mutableStateOf(false) }
    val fullName = listOf(firstName, middleName, lastName).joinToString(" ") { it.trim() }.trim()
    val duplicateMatches = existingPatients.filter { old ->
        val sameName = old.name.equals(fullName, ignoreCase = true)
        val newPhones = listOf(phone, phone2).map { it.filter(Char::isDigit) }.filter { it.isNotBlank() }
        val oldPhones = listOf(old.phone, old.phone2).map { it.filter(Char::isDigit) }.filter { it.isNotBlank() }
        sameName || newPhones.any { it in oldPhones }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addPatient")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field("First name *", firstName) { firstName = it }
                Field("Middle name *", middleName) { middleName = it }
                Field("Last name *", lastName) { lastName = it }
                Field("Primary contact number", phone) { phone = it }
                Field("Secondary contact number", phone2) { phone2 = it }
                DatePickerField(label = "Date of birth", value = dob, onValueChange = { dob = it })
                Field("Or enter birthday (YYYY-MM-DD)", dob) { dob = it }
                Text("Age will be calculated automatically", color = Teal, style = MaterialTheme.typography.bodySmall)
                Text("Treatment categories (select all that apply)", color = Navy, fontWeight = FontWeight.SemiBold)
                allCategories.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = category in selectedCategories, onCheckedChange = { checked ->
                            selectedCategories = if (checked) selectedCategories + category else selectedCategories - category
                        })
                        Text(category)
                    }
                }
                customCategories.forEach { category -> Text("✓ $category", color = Teal) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = customCategory, onValueChange = { customCategory = it }, label = { Text("Custom category") }, modifier = Modifier.weight(1f), singleLine = true)
                    TextButton(onClick = {
                        val value = customCategory.trim()
                        if (value.isNotBlank() && (allCategories + customCategories).none { it.equals(value, true) }) customCategories = customCategories + value
                        customCategory = ""
                    }) { Text("Add") }
                }
                Field(s("history"), history) { history = it }
                Field(s("notes"), notes) { notes = it }
                if (duplicateWarning) {
                    Text("Possible duplicate found. Shared family phone numbers and identical names are allowed. Existing records will not be changed.", color = Color(0xFFB26A00), fontWeight = FontWeight.SemiBold)
                    duplicateMatches.forEach { Text("${it.name} · ${it.code}", color = Navy) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = firstName.isNotBlank() && middleName.isNotBlank() && lastName.isNotBlank() && selectedCategories.isNotEmpty() || (firstName.isNotBlank() && middleName.isNotBlank() && lastName.isNotBlank() && customCategories.isNotEmpty()), onClick = {
                if (duplicateMatches.isNotEmpty() && !duplicateWarning) duplicateWarning = true
                else onSave(firstName, middleName, lastName, phone, phone2, dob, specialty, history, notes)
            }) { Text(if (duplicateWarning) "Continue registration" else s("save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s("cancel")) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppointmentDialog(
    s: (String) -> String,
    patients: List<Patient>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String) -> Unit
) {
    var selectedName by remember { mutableStateOf(patients.firstOrNull()?.name ?: "") }
    var selectedCode by remember { mutableStateOf(patients.firstOrNull()?.code ?: "") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var time by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.US).format(Date())) }
    var reason by remember { mutableStateOf("") }
    var performed by remember { mutableStateOf("") }
    var nextPlan by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addAppointment")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (patients.isEmpty()) {
                    Text("Register a patient before booking an appointment.")
                } else {
                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                        OutlinedTextField(
                            value = selectedName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(s("choosePatient")) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            patients.forEach { patient ->
                                DropdownMenuItem(
                                    text = { Text(patient.name) },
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
        dismissButton = { TextButton(onClick = onDismiss) { Text(s("cancel")) } }
    )
}

@Composable
private fun PaymentDialog(
    s: (String) -> String,
    patients: List<Patient>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(patients.firstOrNull()?.name ?: "") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("IQD") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addPayment")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(s("choosePatient"), name) { name = it }
                Field(s("amount"), amount) { amount = it }
                Field(s("currency"), currency) { currency = it.uppercase() }
                DatePickerField(label = s("date"), value = date, onValueChange = { date = it })
                Field(s("notes"), note) { note = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && amount.isNotBlank() && date.isNotBlank(), onClick = { onSave(name, amount, currency, date, note) }) { Text(s("save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s("cancel")) } }
    )
}

@Composable
private fun TreatmentDialog(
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
        confirmButton = { TextButton(enabled = name.isNotBlank() && title.isNotBlank(), onClick = { onSave(name, title, details) }) { Text(s("save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s("cancel")) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerField(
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
        Text("📅  $label: $value")
    }

    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        onValueChange(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis)))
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
private fun TimePickerField(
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
        Text("🕒  $label: $value")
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
                    onValueChange(String.format(Locale.US, "%02d:%02d", timeState.hour, timeState.minute))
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
private fun Field(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
}



private fun generatePatientCode(existingCodes: Set<String>): String {
    for (letter in 'A'..'Z') {
        for (number in 1..9999) {
            val candidate = "$letter${number.toString().padStart(4, '0')}"
            if (candidate !in existingCodes) return candidate
        }
    }
    throw IllegalStateException("Patient code range A0001-Z9999 is exhausted")
}

private fun calculateAge(dateOfBirth: String): String {
    return runCatching {
        val birth = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(dateOfBirth) ?: return ""
        val today = java.util.Calendar.getInstance()
        val dob = java.util.Calendar.getInstance().apply { time = birth }
        var age = today.get(java.util.Calendar.YEAR) - dob.get(java.util.Calendar.YEAR)
        if (today.get(java.util.Calendar.DAY_OF_YEAR) < dob.get(java.util.Calendar.DAY_OF_YEAR)) age--
        age.coerceAtLeast(0).toString()
    }.getOrDefault("")
}

@Composable
private fun CopyablePhone(number: String, label: String, textColor: Color = Navy) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val digitsForCarrier = number.filter { it.isDigit() }
        val carrier = when {
            digitsForCarrier.startsWith("075") -> "Korek"
            digitsForCarrier.startsWith("077") -> "Asiacell"
            else -> ""
        }
        val carrierColor = when (carrier) {
            "Korek" -> Color(0xFF477FB8)
            "Asiacell" -> Color(0xFFE56B70)
            else -> textColor
        }
        Column(Modifier.weight(1f)) {
            Text("$label: $number", color = textColor)
            if (carrier.isNotBlank()) Text(carrier, color = carrierColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        IconButton(onClick = {
            val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            runCatching { context.startActivity(intent) }
        }) {
            Icon(Icons.Default.Call, contentDescription = "Open phone dialer", tint = Teal)
        }
        IconButton(onClick = {
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Phone number", number))
        }) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy phone number", tint = Navy)
        }
        IconButton(onClick = {
            val rawDigits = number.filter { it.isDigit() }
            val digits = when {
                rawDigits.startsWith("00964") -> rawDigits.removePrefix("00")
                rawDigits.startsWith("964") -> rawDigits
                rawDigits.startsWith("0") -> "964" + rawDigits.drop(1)
                rawDigits.startsWith("7") -> "964$rawDigits"
                else -> rawDigits
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits"))
            runCatching { context.startActivity(intent) }
        }) {
            Icon(Icons.Default.Chat, contentDescription = "Open WhatsApp chat", tint = Color(0xFF25D366))
        }
    }
}
