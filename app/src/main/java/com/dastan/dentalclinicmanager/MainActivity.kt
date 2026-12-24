package com.dastan.dentalclinicmanager

import android.os.Bundle
import android.app.Activity
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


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

    val appSettings = remember { context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE) }
    var language by remember {
        mutableStateOf(
            runCatching {
                AppLanguage.valueOf(appSettings.getString("app_language", AppLanguage.ENGLISH.name) ?: AppLanguage.ENGLISH.name)
            }.getOrDefault(AppLanguage.ENGLISH)
        )
    }
    CurrentAppLanguage.current = language
    fun changeAppLanguage(value: AppLanguage) {
        language = value
        CurrentAppLanguage.save(context, value)
    }
    var isDarkMode by remember { mutableStateOf(appSettings.getBoolean("dark_mode", false)) }
    fun changeThemeMode(value: Boolean) {
        isDarkMode = value
        appSettings.edit().putBoolean("dark_mode", value).apply()
    }
    val clinicAccountSettings = remember { context.getSharedPreferences("clinic_accounts", android.content.Context.MODE_PRIVATE) }
    var showLanguageMenu by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(if (clinicAccountSettings.getBoolean("clinic_setup_complete", false)) "home" else "clinicSetup") }
    var showPatientDialog by remember { mutableStateOf(false) }
    var showEditPatientDialog by remember { mutableStateOf(false) }
    var patientSaveError by remember { mutableStateOf<String?>(null) }
    var showAppointmentDialog by remember { mutableStateOf(false) }
    var showTreatmentDialog by remember { mutableStateOf(false) }
    var showInvoiceDialog by remember { mutableStateOf(false) }
    var paymentInvoice by remember { mutableStateOf<Invoice?>(null) }
    var showInvoiceServiceDialog by remember { mutableStateOf(false) }
    var editingInvoiceService by remember { mutableStateOf<InvoiceService?>(null) }
    var invoicePdfTarget by remember { mutableStateOf<Invoice?>(null) }
    var invoicePdfStatus by remember { mutableStateOf<String?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }
    var selectedPatient by remember { mutableStateOf<Patient?>(null) }
    var importPreview by remember { mutableStateOf<List<Patient>?>(null) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    val patientJsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Cannot read selected file") }
            }
            readResult.onSuccess { raw ->
                runCatching {
                    val root = raw.trim()
                    val array = when {
                        root.startsWith("[") -> org.json.JSONArray(root)
                        root.startsWith("{") -> org.json.JSONObject(root).optJSONArray("patients") ?: error("JSON object must contain a 'patients' array")
                        else -> error("Invalid JSON file")
                    }
                    val parsed = buildList {
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            val code = item.optString("code").trim().uppercase()
                            val name = item.optString("name").trim()
                            if (code.matches(Regex("[A-Z][0-9]{3}")) && name.isNotBlank()) add(
                                Patient(
                                    code = code, name = name,
                                    phone = item.optString("phone"), age = item.optString("age"),
                                    dateOfBirth = item.optString("dateOfBirth"), gender = item.optString("gender"),
                                    preferredLanguage = item.optString("preferredLanguage", "En"),
                                    phone2 = item.optString("phone2"), specialty = item.optString("specialty", "General"),
                                    medicalHistory = item.optString("medicalHistory"), notes = item.optString("notes"),
                                    archived = item.optBoolean("archived", false)
                                )
                            )
                        }
                    }
                    if (parsed.isEmpty()) error("No valid patients found. Each needs a name and code such as A001.")
                    importPreview = parsed
                    importMessage = null
                }.onFailure { importMessage = it.localizedMessage ?: "Invalid patient data" }
            }.onFailure { importMessage = it.localizedMessage ?: "Unable to read file" }
        }
    }

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        val patient = selectedPatient
        if (patient != null && uris.isNotEmpty()) {
            scope.launch {
                uris.forEach { uri ->
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) { }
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
    }

    val galleryAlbumPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris: List<Uri> ->
        val patient = selectedPatient
        if (patient != null && uris.isNotEmpty()) {
            scope.launch {
                uris.forEach { uri ->
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) { }
                    dao.addAttachment(
                        PatientAttachment(
                            patientCode = patient.code,
                            displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Gallery photo",
                            uri = uri.toString(),
                            mimeType = context.contentResolver.getType(uri) ?: "image/*"
                        )
                    )
                }
            }
        }
    }

    // Allows importing a real Gallery folder from shared storage (for example,
    // DCIM or Pictures). The relative folder path is retained in displayName.
    val patientFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { folderUri: Uri? ->
        val patient = selectedPatient
        if (folderUri != null && patient != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    folderUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) { }
            scope.launch {
                val files = withContext(Dispatchers.IO) {
                    collectPatientFolderDocuments(context, folderUri)
                }
                files.forEach { file ->
                    dao.addAttachment(
                        PatientAttachment(
                            patientCode = patient.code,
                            displayName = file.displayName,
                            uri = file.uri.toString(),
                            mimeType = file.mimeType
                        )
                    )
                }
            }
        }
    }

    val patients by dao.patients().collectAsState(initial = emptyList())
    val appointments by dao.appointments().collectAsState(initial = emptyList())
    val payments by dao.payments().collectAsState(initial = emptyList())
    val invoices by dao.invoices().collectAsState(initial = emptyList())
    val invoiceServices by dao.invoiceServices().collectAsState(initial = emptyList())
    val invoiceLineItems by dao.allInvoiceLineItems().collectAsState(initial = emptyList())
    val invoiceDiscounts by dao.allInvoiceCurrencyDiscounts().collectAsState(initial = emptyList())
    val treatments by dao.treatments().collectAsState(initial = emptyList())
    val patientAttachments by dao.attachments().collectAsState(initial = emptyList())
    val mediaToExport = patientAttachments.filter {
        it.mimeType.startsWith("image/", ignoreCase = true) || it.mimeType.startsWith("video/", ignoreCase = true)
    }
    var mediaExportStatus by remember { mutableStateOf<String?>(null) }
    var mediaExportBusy by remember { mutableStateOf(false) }
    var lastMediaExportUri by remember { mutableStateOf<Uri?>(null) }
    val invoicePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destination: Uri? ->
        val invoice = invoicePdfTarget
        if (destination != null && invoice != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        saveInvoicePdf(
                            context = context,
                            destination = destination,
                            invoice = invoice,
                            items = invoiceLineItems.filter { it.invoiceId == invoice.id },
                            discounts = invoiceDiscounts.filter { it.invoiceId == invoice.id },
                            payments = payments.filter { it.invoiceId == invoice.id }
                        )
                    }
                }
                result.onSuccess {
                    invoicePdfStatus = "Invoice PDF saved. Open it from the selected folder to print or share."
                }.onFailure {
                    invoicePdfStatus = "PDF export failed: ${it.localizedMessage ?: "Unknown error"}"
                }
            }
        }
        invoicePdfTarget = null
    }

    val mediaExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { destination: Uri? ->
        if (destination != null) {
            mediaExportBusy = true
            mediaExportStatus = "Creating patient media archive…"
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        var copied = 0
                        var skipped = 0
                        val output = context.contentResolver.openOutputStream(destination, "w")
                            ?: error("Cannot open the selected destination")
                        ZipOutputStream(output).use { zip ->
                            zip.putNextEntry(ZipEntry("README.txt"))
                            zip.write("Dental Clinic Manager patient media export\nFolders are grouped by patient code.\n".toByteArray())
                            zip.closeEntry()
                            mediaToExport.forEach { attachment ->
                                val imageFile = attachment.mimeType.startsWith("image/", true)
                                val folder = if (imageFile) "Photos" else "Videos"
                                val originalName = attachment.displayName.substringAfterLast('/').ifBlank { "media_${attachment.id}" }
                                val safeName = originalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                val ext = if (safeName.contains('.')) "" else if (imageFile) ".jpg" else ".mp4"
                                val input = runCatching { context.contentResolver.openInputStream(Uri.parse(attachment.uri)) }.getOrNull()
                                if (input == null) skipped++ else input.use { source ->
                                    zip.putNextEntry(ZipEntry("${attachment.patientCode}/$folder/${attachment.id}_$safeName$ext"))
                                    source.copyTo(zip)
                                    zip.closeEntry()
                                    copied++
                                }
                            }
                        }
                        copied to skipped
                    }
                }
                mediaExportBusy = false
                result.onSuccess { counts ->
                    lastMediaExportUri = destination
                    mediaExportStatus = "Export complete: ${counts.first} files included" +
                        if (counts.second > 0) ", ${counts.second} unavailable files skipped." else "."
                }.onFailure { failure ->
                    mediaExportStatus = "Export failed: ${failure.localizedMessage ?: "Unable to create archive"}"
                }
            }
        }
    }

    BackHandler {
        when {
            screen == "clinicSetup" -> Unit
            showExitDialog -> showExitDialog = false
            showPatientDialog -> showPatientDialog = false
            showEditPatientDialog -> showEditPatientDialog = false
            showAppointmentDialog -> showAppointmentDialog = false
            showInvoiceDialog -> showInvoiceDialog = false
            showInvoiceServiceDialog -> showInvoiceServiceDialog = false
            paymentInvoice != null -> paymentInvoice = null
            screen != "home" -> screen = "home"
            else -> showExitDialog = true
        }
    }

    val direction = if (language == AppLanguage.ENGLISH) LayoutDirection.Ltr else LayoutDirection.Rtl
    val strings: (String) -> String = { tr(language, it) }

    MaterialTheme(
        colorScheme = if (isDarkMode) {
            darkColorScheme(
                primary = Color(0xFFA9D1F5),
                secondary = Color(0xFF79BCEB),
                tertiary = Color(0xFFB6D5ED),
                background = Color(0xFF101C2A),
                surface = Color(0xFF192A3B),
                onPrimary = Color(0xFF17324A),
                onSecondary = Color(0xFF17324A),
                onBackground = Color(0xFFEAF4FC),
                onSurface = Color(0xFFEAF4FC),
                onSurfaceVariant = Color(0xFFB9CAD9),
                outline = Color(0xFF52697D),
                surfaceVariant = Color(0xFF263C50)
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF4B91CF),
                secondary = Color(0xFF79BCEB),
                tertiary = Color(0xFF8DB8D8),
                background = Color(0xFFF7FBFF),
                surface = Color.White,
                onPrimary = Color.White,
                onBackground = Color(0xFF243B53),
                onSurface = Color(0xFF243B53),
                onSurfaceVariant = Color(0xFF60758A),
                outline = Color(0xFFDCE8F3),
                surfaceVariant = Color(0xFFEDF5FC)
            )
        },
        typography = Typography()
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides direction, LocalAppLanguage provides language) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(strings("app"), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                        },
                        actions = {
                            IconButton(onClick = { changeThemeMode(!isDarkMode) }) {
                                Text(if (isDarkMode) "☀️" else "🌙", style = MaterialTheme.typography.titleLarge)
                            }
                            Box {
                                IconButton(onClick = { showLanguageMenu = true }) {
                                    Text("🌐", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge)
                                }
                                DropdownMenu(
                                    expanded = showLanguageMenu,
                                    onDismissRequest = { showLanguageMenu = false }
                                ) {
                                    listOf(
                                        AppLanguage.ENGLISH to "English",
                                        AppLanguage.KURDISH to "کوردی",
                                        AppLanguage.ARABIC to "العربية"
                                    ).forEach { (choice, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                changeAppLanguage(choice)
                                                showLanguageMenu = false
                                            },
                                            leadingIcon = {
                                                if (language == choice) Text("✓")
                                            }
                                        )
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = MaterialTheme.colorScheme.onPrimary, actionIconContentColor = MaterialTheme.colorScheme.onPrimary)
                    )
                },
                bottomBar = {
                    if (screen !in setOf("calculator", "currencyConverter", "clinicSetup")) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        listOf(
                            "home" to "Home",
                            "patients" to "Patients",
                            "appointments" to "Appointments",
                            "more" to "More"
                        ).forEach { (route, label) ->
                            NavigationBarItem(
                                selected = screen == route || (route == "more" && screen in setOf("payments", "media", "reports", "backup", "settings", "clinicAccounts")),
                                onClick = { screen = route },
                                icon = { Text(navSymbol(route)) },
                                label = { Text(L(label), maxLines = 1) }
                            )
                        }
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(
                            horizontal = if (screen in setOf("calculator", "currencyConverter")) 0.dp else 16.dp,
                            vertical = if (screen in setOf("calculator", "currencyConverter")) 0.dp else 12.dp
                        )
                ) {
                    when (screen) {
                        "clinicSetup" -> ClinicSetupPage(
                            prefs = clinicAccountSettings,
                            onComplete = { screen = "home" }
                        )
                        "clinicAccounts" -> ClinicAccountsPage(prefs = clinicAccountSettings)
                        "home" -> Dashboard(
                            strings = strings,
                            patientsCount = patients.size,
                            appointmentsCount = appointments.size,
                            onPatients = { screen = "patients" },
                            onAppointments = { screen = "appointments" },
                            onAddPatient = { showPatientDialog = true },
                            onAddAppointment = { showAppointmentDialog = true }
                        )
                        "patients" -> PatientPage(
                            strings = strings, patients = patients,
                            onAdd = { showPatientDialog = true },
                            onImport = { patientJsonPicker.launch(arrayOf("application/json", "text/*", "*/*")) },
                            onOpen = { selectedPatient = it; screen = "patientDetail" }
                        )
                        "patientDetail" -> selectedPatient?.let { patient ->
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalAppLanguage provides AppLanguage.ENGLISH) {
                            PatientProfilePage(
                                s = strings,
                                patient = patient,
                                appointments = appointments.filter { it.patientCode == patient.code },
                                invoices = invoices.filter { it.patientCode == patient.code },
                                invoiceLineItems = invoiceLineItems,
                                invoiceDiscounts = invoiceDiscounts,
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
                                onToggleInvoiceLock = { item -> scope.launch { dao.setInvoiceLocked(item.id, !item.locked) } },
                                onExportInvoicePdf = { item ->
                                    invoicePdfTarget = item
                                    invoicePdfLauncher.launch("${item.invoiceNumber}.pdf")
                                },
                                onOpenOdontogram = { screen = "odontogram" },
                                onAddAttachment = { attachmentPicker.launch(arrayOf("image/*", "application/pdf", "*/*")) },
                                onAddFromGallery = { galleryAlbumPicker.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                    )
                                ) },
                                onAddFolder = { patientFolderPicker.launch(null) },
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
                        "appointments", "agenda" -> AppointmentPage(
                            strings, appointments, patients,
                            onAdd = { showAppointmentDialog = true },
                            onComplete = { scope.launch { dao.updateAppointmentStatus(it.id, "Completed") } },
                            onToggleSeen = { item -> scope.launch { dao.updateAppointmentSeen(item.id, !item.seen) } },
                            onToggleReminderPaid = { item -> scope.launch { dao.updateAppointmentReminderPaid(item.id, !item.reminderPaid) } },
                            onDelete = { scope.launch { dao.deleteAppointment(it.id) } },
                            onOpenPatient = { code ->
                                patients.firstOrNull { it.code == code }?.let { patient ->
                                    selectedPatient = patient
                                    screen = "patientDetail"
                                }
                            }
                        )
                        "more" -> MorePage(
                            onPayments = { screen = "payments" },
                            onMediaExport = { screen = "media" },
                            onServicePrices = { screen = "servicePrices" },
                            onCalculator = { screen = "calculator" },
                            onCurrencyConverter = { screen = "currencyConverter" },
                            onClinicAccounts = { screen = "clinicAccounts" }
                        )
                        "servicePrices" -> InvoiceServicePage(
                            services = invoiceServices,
                            onAdd = { editingInvoiceService = null; showInvoiceServiceDialog = true },
                            onEdit = { editingInvoiceService = it; showInvoiceServiceDialog = true },
                            onArchive = { service -> scope.launch { dao.archiveInvoiceService(service.id) } }
                        )
                        "calculator" -> ClinicCalculatorPage()
                        "currencyConverter" -> CurrencyConverterPage()
                        "payments" -> PaymentPage(strings, payments)
                        "media" -> PatientMediaExportPage(
                            attachments = mediaToExport,
                            status = mediaExportStatus,
                            busy = mediaExportBusy,
                            onExport = {
                                mediaExportStatus = null
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                mediaExportLauncher.launch("Dental-Clinic-Patient-Media-$stamp.zip")
                            },
                            onOpen = {
                                lastMediaExportUri?.let { uri ->
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, "application/zip")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(Intent.createChooser(intent, "Open patient media archive")) }
                                        .onFailure { mediaExportStatus = "Archive saved. Open it from the folder where you saved it." }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    importMessage?.let { message ->
        AlertDialog(onDismissRequest = { importMessage = null }, title = { Text(L("Patient import")) },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { importMessage = null }) { Text(L("OK")) } })
    }
    importPreview?.let { preview ->
        val existingCodes = patients.map { it.code }.toSet()
        val newCount = preview.count { it.code !in existingCodes }
        val duplicateCount = preview.size - newCount
        AlertDialog(
            onDismissRequest = { importPreview = null },
            title = { Text(L("Preview patient import")) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text("${L("Patients")}: ${preview.size}")
                    Text("+$newCount · $duplicateCount")
                    preview.take(20).forEach { Text("${it.code} · ${it.name}", style = MaterialTheme.typography.bodySmall) }
                    if (preview.size > 20) Text("And ${preview.size - 20} more…")
                    Text(L("Existing patient codes will be skipped. Existing records will not be overwritten."), color = MaterialTheme.colorScheme.tertiary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val codes = dao.allPatientCodes().toMutableSet()
                        var added = 0
                        var skipped = 0
                        preview.forEach { item ->
                            if (item.code in codes) skipped++
                            else runCatching { dao.addPatient(item) }
                                .onSuccess { codes.add(item.code); added++ }
                                .onFailure { skipped++ }
                        }
                        importPreview = null
                        importMessage = "Import complete: $added added, $skipped skipped."
                    }
                }) { Text(L("Import new patients")) }
            },
            dismissButton = { TextButton(onClick = { importPreview = null }) { Text(L("Cancel")) } }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(L("Exit Dental Clinic Manager?")) },
            text = { Text(L("Are you sure you want to close the app?")) },
            confirmButton = { TextButton(onClick = { showExitDialog = false; (context as? Activity)?.finish() }) { Text(L("Exit")) } },
            dismissButton = { TextButton(onClick = { showExitDialog = false }) { Text(L("Stay")) } }
        )
    }

    if (showPatientDialog) {
        PatientDialog(strings, patients, onDismiss = { showPatientDialog = false }) { firstName, middleName, lastName, phone, phone2, dob, gender, preferredLanguage, specialty, history, notes ->
            scope.launch {
                try {
                    val patientName = listOf(firstName, middleName, lastName).joinToString(" ") { it.trim() }
                    val existingPatientCodes = dao.allPatientCodes().toSet()
                    dao.addPatient(
                        Patient(
                            code = generatePatientCode(existingPatientCodes),
                            name = patientName,
                            phone = phone.trim(),
                            age = calculateAge(dob),
                            dateOfBirth = dob.trim(),
                            gender = gender,
                            preferredLanguage = preferredLanguage,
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
            EditPatientDialog(patient = patient, onDismiss = { showEditPatientDialog = false }) { firstName, middleName, lastName, phone, phone2, dob, gender, preferredLanguage, specialty, history, notes ->
                scope.launch {
                    try {
                        val updatedName = listOf(firstName, middleName, lastName).joinToString(" ") { it.trim() }
                        dao.updatePatient(patient.copy(name = updatedName, phone = phone.trim(), phone2 = phone2.trim(),
                            dateOfBirth = dob.trim(), age = calculateAge(dob), gender = gender, preferredLanguage = preferredLanguage, specialty = specialty,
                            medicalHistory = history.trim(), notes = notes.trim()))
                        dao.updatePatientNameReferences(patient.code, patient.name, updatedName)
                        selectedPatient = patient.copy(name = updatedName, phone = phone.trim(), phone2 = phone2.trim(),
                            dateOfBirth = dob.trim(), age = calculateAge(dob), gender = gender, preferredLanguage = preferredLanguage, specialty = specialty,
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
            title = { Text(L("Patient could not be saved")) },
            text = { Text(L(errorMessage)) },
            confirmButton = {
                TextButton(onClick = { patientSaveError = null }) { Text(L("OK")) }
            }
        )
    }

    if (showAppointmentDialog) {
        AppointmentDialog(
            s = strings,
            patients = patients,
            onDismiss = { showAppointmentDialog = false },
            onRegisterPatient = {
                showAppointmentDialog = false
                screen = "patients"
                showPatientDialog = true
            }
        ) { name, code, date, time, reason, performed, nextPlan ->
            scope.launch { dao.addAppointment(Appointment(patientName = name, patientCode = code, date = date, time = time, reason = reason, performedToday = performed, nextVisitPlan = nextPlan)) }
            showAppointmentDialog = false
        }
    }


    if (showInvoiceDialog) {
        InvoiceDialog(
            s = strings,
            patients = patients,
            services = invoiceServices,
            initialPatientCode = selectedPatient?.code,
            onDismiss = { showInvoiceDialog = false }
        ) { patient, draftLines, date, note, invoiceDiscountPercent ->
            scope.launch {
                runCatching {
                    val normalizedLines = draftLines.map { item ->
                        InvoiceLineItem(
                            invoiceId = 0,
                            serviceName = item.serviceName.trim(),
                            serviceDate = item.serviceDate,
                            toothReference = item.toothReference.trim(),
                            status = item.status.trim().ifBlank { "Planned" },
                            price = item.price.trim(),
                            currency = item.currency.trim().uppercase(),
                            discountType = item.discountType,
                            discountValue = item.discountValue.trim().ifBlank { "0" }
                        )
                    }
                    val firstCurrency = normalizedLines.first().currency
                    val firstCurrencyTotal = normalizedLines.filter { it.currency == firstCurrency }
                        .sumOf { invoiceLineNet(it) }
                    val netLegacyTotal = (firstCurrencyTotal * (1.0 - invoiceDiscountPercent / 100.0)).coerceAtLeast(0.0)
                    val nextNumber = "INV-${System.currentTimeMillis()}"
                    val currencyDiscounts = normalizedLines.map { it.currency }.distinct().mapNotNull { currency ->
                        if (invoiceDiscountPercent <= 0.0) null else InvoiceCurrencyDiscount(
                            invoiceId = 0,
                            currency = currency,
                            discountType = "PERCENT",
                            discountValue = invoiceDiscountPercent.toString()
                        )
                    }
                    dao.createInvoiceWithLineItems(
                        invoice = Invoice(
                            invoiceNumber = nextNumber,
                            patientName = patient.name,
                            patientCode = patient.code,
                            serviceDescription = normalizedLines.joinToString(", ") { it.serviceName },
                            totalAmount = "%.2f".format(Locale.US, netLegacyTotal),
                            currency = firstCurrency,
                            date = date,
                            note = note
                        ),
                        items = normalizedLines,
                        discounts = currencyDiscounts
                    )
                }.onFailure { error ->
                    invoicePdfStatus = "Invoice could not be saved: ${error.localizedMessage ?: "Database error"}"
                }
            }
            showInvoiceDialog = false
        }
    }

    if (showInvoiceServiceDialog) {
        InvoiceServiceDialog(
            initial = editingInvoiceService,
            onDismiss = { showInvoiceServiceDialog = false; editingInvoiceService = null }
        ) { name, price, currency ->
            scope.launch {
                val editing = editingInvoiceService
                if (editing == null) dao.addInvoiceService(InvoiceService(name = name, standardPrice = price, currency = currency))
                else dao.updateInvoiceService(editing.copy(name = name, standardPrice = price, currency = currency))
            }
            showInvoiceServiceDialog = false
            editingInvoiceService = null
        }
    }

    paymentInvoice?.let { invoice ->
        val totals = invoiceTotalsByCurrency(
            invoice.id,
            invoiceLineItems,
            invoiceDiscounts
        )
        val balances = invoiceBalancesByCurrency(
            invoice.id,
            totals,
            payments
        )
        InvoicePaymentDialog(
            invoice = invoice,
            balances = balances,
            onDismiss = { paymentInvoice = null }
        ) { amount, currency, date, note ->
            scope.launch {
                dao.addPayment(
                    Payment(
                        patientName = invoice.patientName,
                        amount = amount,
                        currency = currency,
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

    invoicePdfStatus?.let { message ->
        AlertDialog(
            onDismissRequest = { invoicePdfStatus = null },
            title = { Text(L("Invoice")) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { invoicePdfStatus = null }) { Text(L("OK")) } }
        )
    }

    if (showTreatmentDialog) {
        TreatmentDialog(strings, patients, onDismiss = { showTreatmentDialog = false }) { name, title, details ->
            scope.launch { dao.addTreatment(Treatment(patientName = name, title = title, details = details)) }
            showTreatmentDialog = false
        }
    }
}

@Composable
private fun PatientMediaExportPage(
    attachments: List<PatientAttachment>,
    status: String?,
    busy: Boolean,
    onExport: () -> Unit,
    onOpen: () -> Unit
) {
    val grouped = attachments.groupBy { it.patientCode }.toSortedMap()
    val photoCount = attachments.count { it.mimeType.startsWith("image/", true) }
    val videoCount = attachments.size - photoCount
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(L("Patient Media Export"), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(L("Package all photos and videos attached to patient profiles into one ZIP, separated into folders by patient code."), color = MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MediaCountCard(L("Patients"), grouped.size.toString(), Modifier.weight(1f))
            MediaCountCard(L("Photos"), photoCount.toString(), Modifier.weight(1f))
            MediaCountCard(L("Videos"), videoCount.toString(), Modifier.weight(1f))
        }
        if (attachments.isEmpty()) Text(L("No patient photos or videos are currently attached to patient profiles."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            Text(L("Included patient folders"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(grouped.entries.toList()) { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("📁", modifier = Modifier.padding(end = 10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.key, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text("${entry.value.count { it.mimeType.startsWith("image/", true) }} photos · ${entry.value.count { it.mimeType.startsWith("video/", true) }} videos", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        status?.let { Text(it, color = if (it.startsWith("Export failed")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary) }
        Button(onClick = onExport, enabled = attachments.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Preparing archive…" else "Export All Patient Media (.ZIP)")
        }
        OutlinedButton(onClick = onOpen, enabled = status?.startsWith("Export complete") == true, modifier = Modifier.fillMaxWidth()) {
            Text(L("Open Exported Media Archive"))
        }
        Text(L("Original attachments remain untouched. Files the app cannot read are skipped and counted."), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MediaCountCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private data class PatientFolderFile(
    val displayName: String,
    val uri: Uri,
    val mimeType: String
)

private fun collectPatientFolderDocuments(
    context: android.content.Context,
    treeUri: Uri,
    maxFiles: Int = 3000
): List<PatientFolderFile> {
    val resolver = context.contentResolver
    val output = mutableListOf<PatientFolderFile>()
    val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        ?: return emptyList()

    fun readDisplayName(documentUri: Uri, fallback: String): String = runCatching {
        resolver.query(
            documentUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else fallback
        } ?: fallback
    }.getOrDefault(fallback)

    val rootName = readDisplayName(
        DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId),
        rootId.substringAfterLast(':').ifBlank { "Selected folder" }
    )

    fun walk(parentId: String, relativePath: String, depth: Int) {
        if (depth > 20 || output.size >= maxFiles) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        runCatching {
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null, null, null
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext() && output.size < maxFiles) {
                    val childId = cursor.getString(idColumn) ?: continue
                    val name = cursor.getString(nameColumn) ?: "Document"
                    val mime = cursor.getString(mimeColumn) ?: "application/octet-stream"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(childId, "$relativePath/$name", depth + 1)
                    } else {
                        val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        output.add(PatientFolderFile("$relativePath/$name", documentUri, mime))
                    }
                }
            }
        }
    }

    walk(rootId, rootName, 0)
    return output
}

private fun saveInvoicePdf(
    context: android.content.Context,
    destination: Uri,
    invoice: Invoice,
    items: List<InvoiceLineItem>,
    discounts: List<InvoiceCurrencyDiscount>,
    payments: List<Payment>
) {
    val document = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
    var page = document.startPage(pageInfo)
    var canvas = page.canvas
    var y = 48f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 11f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    fun writeLine(value: String, bold: Boolean = false) {
        if (y > 790f) {
            document.finishPage(page)
            page = document.startPage(pageInfo)
            canvas = page.canvas
            y = 48f
        }
        paint.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        val maxChars = 88
        value.chunked(maxChars).forEach { part ->
            if (y > 790f) {
                document.finishPage(page)
                page = document.startPage(pageInfo)
                canvas = page.canvas
                y = 48f
            }
            canvas.drawText(part, 40f, y, paint)
            y += 19f
        }
    }
    try {
        writeLine("DENTAL CLINIC - INVOICE", true)
        writeLine("Invoice: ${invoice.invoiceNumber}", true)
        writeLine("Patient: ${invoice.patientName} (${invoice.patientCode})")
        writeLine("Invoice date: ${invoice.date}")
        writeLine("")
        writeLine("SERVICE DETAILS", true)
        items.forEach { item ->
            val tooth = item.toothReference.ifBlank { "—" }
            writeLine("${item.serviceName} | ${item.serviceDate} | Tooth: $tooth | ${item.status}")
            writeLine("Price: ${item.price} ${item.currency} | Discount: ${item.discountValue} ${item.discountType}")
        }
        writeLine("")
        writeLine("TOTALS BY CURRENCY", true)
        val totals = invoiceTotalsByCurrency(invoice.id, items, discounts)
        totals.forEach { (currency, total) ->
            val paid = payments.filter { it.currency.equals(currency, true) }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
            writeLine("Total: ${"%.2f".format(Locale.US, total)} $currency")
            writeLine("Paid: ${"%.2f".format(Locale.US, paid)} $currency")
            writeLine("Balance: ${"%.2f".format(Locale.US, (total - paid).coerceAtLeast(0.0))} $currency")
        }
        writeLine("")
        writeLine("PAYMENT RECEIPTS", true)
        if (payments.isEmpty()) writeLine("No payments recorded.")
        payments.sortedBy { it.date }.forEach { payment ->
            writeLine("${payment.receiptNumber} | ${payment.date} | ${payment.amount} ${payment.currency} | ${payment.note}")
        }
        if (invoice.note.isNotBlank()) {
            writeLine("")
            writeLine("Notes: ${invoice.note}")
        }
        document.finishPage(page)
        val output = context.contentResolver.openOutputStream(destination, "w")
            ?: error("Cannot open the selected PDF destination")
        output.use { document.writeTo(it) }
    } finally {
        runCatching { document.close() }
    }
}

@Composable
private fun MorePage(
    onPayments: () -> Unit,
    onMediaExport: () -> Unit,
    onServicePrices: () -> Unit,
    onCalculator: () -> Unit,
    onCurrencyConverter: () -> Unit,
    onClinicAccounts: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(L("More"), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(L("Clinic tools and management"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ActionCard(L("Payments · read only"), onPayments)
        ActionCard(L("Service price list"), onServicePrices)
        ActionCard(L("Calculator"), onCalculator)
        ActionCard(L("Currency converter"), onCurrencyConverter)
        ActionCard(L("Patient Media Export"), onMediaExport)
        ActionCard(L("Clinic accounts & profiles"), onClinicAccounts)
    }
}

@Composable
private fun InvoiceServicePage(
    services: List<InvoiceService>,
    onAdd: () -> Unit,
    onEdit: (InvoiceService) -> Unit,
    onArchive: (InvoiceService) -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(L("Service price list"), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(L("Prices are selectable while creating an invoice. Existing invoice prices remain unchanged."))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(L("＋ Add service")) }
        if (services.isEmpty()) EmptyMessage(L("No active services yet. Add your first service."))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(services, key = { it.id }) { service ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(service.name, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("${service.standardPrice} ${service.currency}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onEdit(service) }) { Text(L("Edit")) }
                            TextButton(onClick = { onArchive(service) }) { Text(L("Archive"), color = Color(0xFFB3261E)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoiceServiceDialog(
    initial: InvoiceService?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var price by remember(initial?.id) { mutableStateOf(initial?.standardPrice.orEmpty()) }
    var currency by remember(initial?.id) { mutableStateOf(initial?.currency ?: "IQD") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add service" else "Edit service") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Field(L("Service name"), name) { name = it }
                Field(L("Standard price"), price) { price = it }
                var currencyExpanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { currencyExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (currency == "USD") "USD · US Dollar ($)" else "IQD · Iraqi Dinar (د.ع)")
                    }
                    DropdownMenu(expanded = currencyExpanded, onDismissRequest = { currencyExpanded = false }) {
                        DropdownMenuItem(text = { Text(L("IQD · Iraqi Dinar (د.ع)")) }, onClick = { currency = "IQD"; currencyExpanded = false })
                        DropdownMenuItem(text = { Text("USD · US Dollar ($)") }, onClick = { currency = "USD"; currencyExpanded = false })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (price.toDoubleOrNull() ?: 0.0) > 0 && currency.isNotBlank(),
                onClick = { onSave(name.trim(), price.trim(), currency.trim().uppercase()) }) { Text(L("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } }
    )
}

@Composable
private fun ClinicCalculatorPage() {
    var expression by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("0") }
    var evaluated by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var usd by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("170000") }
    var showConverter by remember { mutableStateOf(false) }
    var converterTab by remember { mutableIntStateOf(0) }
    var iqdAmount by remember { mutableStateOf("") }

    fun format(value: Double): String =
        if (!value.isFinite()) "Error"
        else java.math.BigDecimal.valueOf(if (kotlin.math.abs(value) < 1e-10) 0.0 else value)
            .stripTrailingZeros().toPlainString()

    fun calculate(source: String): Double {
        class Parser(private val input: String) {
            var p = 0
            fun spaces() { while (p < input.length && input[p].isWhitespace()) p++ }
            fun take(c: Char): Boolean {
                spaces()
                if (p < input.length && input[p] == c) { p++; return true }
                return false
            }
            fun parse(): Double {
                val v = expression()
                spaces()
                require(p == input.length && v.isFinite()) { "Invalid calculation" }
                return v
            }
            fun expression(): Double {
                var v = term()
                while (true) {
                    if (take('+')) v += term()
                    else if (take('-')) v -= term()
                    else return v
                }
            }
            fun term(): Double {
                var v = factor()
                while (true) {
                    if (take('*')) v *= factor()
                    else if (take('/')) {
                        val d = factor()
                        require(d != 0.0) { "Cannot divide by zero" }
                        v /= d
                    } else return v
                }
            }
            fun factor(): Double {
                val sign = if (take('-')) -1.0 else { take('+'); 1.0 }
                var v = primary() * sign
                while (take('%')) v /= 100.0
                return v
            }
            fun primary(): Double {
                if (take('(')) {
                    val v = expression()
                    require(take(')')) { "Missing bracket" }
                    return v
                }
                spaces()
                val start = p
                var dot = false
                while (p < input.length) {
                    val ch = input[p]
                    if (ch.isDigit()) p++
                    else if (ch == '.' && !dot) { dot = true; p++ }
                    else break
                }
                require(p > start) { "Enter a number" }
                return input.substring(start, p).toDouble()
            }
        }
        return Parser(source.replace('×', '*').replace('÷', '/').replace('−', '-')).parse()
    }

    fun press(key: String) {
        when (key) {
            "AC", "C" -> { expression = ""; result = "0"; evaluated = false; error = false }
            "⌫" -> {
                if (evaluated || error) { expression = ""; result = "0"; evaluated = false; error = false }
                else if (expression.isNotEmpty()) {
                    expression = expression.dropLast(1)
                    if (expression.isBlank()) result = "0"
                    else runCatching { format(calculate(expression)) }.onSuccess { result = it }
                }
            }
            "()" -> {
                if (evaluated || error) { expression = ""; result = "0"; evaluated = false; error = false }
                val opens = expression.count { it == '(' }
                val closes = expression.count { it == ')' }
                expression += if (expression.isNotEmpty() && expression.last().isDigit() && opens == closes) ")" else "("
                runCatching { format(calculate(expression)) }.onSuccess { result = it }
            }
            "±" -> {
                if (evaluated && result != "Error") expression = result
                val split = expression.indexOfLast { it in "+−×÷(" } + 1
                val tail = expression.substring(split)
                expression = if (tail.startsWith("-")) expression.removeRange(split, split + 1)
                    else expression.substring(0, split) + "-" + tail
                evaluated = false
                error = false
                runCatching { format(calculate(expression)) }.onSuccess { result = it }
            }
            "%" -> {
                if (evaluated) expression = result
                expression += "%"
                evaluated = false
                runCatching { format(calculate(expression)) }.onSuccess { result = it }
            }
            "=" -> if (expression.isNotBlank()) {
                runCatching { format(calculate(expression)) }
                    .onSuccess { result = it; evaluated = true; error = false }
                    .onFailure { result = "Error"; evaluated = true; error = true }
            }
            "+", "−", "×", "÷" -> {
                if (error) { expression = ""; result = "0"; error = false }
                if (evaluated) expression = result
                evaluated = false
                val last = expression.lastOrNull()
                if (last == null) { if (key == "−") expression = "-" }
                else if (last in "+−×÷") expression = expression.dropLast(1) + key
                else expression += key
                runCatching { format(calculate(expression)) }.onSuccess { result = it }
            }
            "." -> {
                if (evaluated || error) { expression = ""; result = "0"; evaluated = false; error = false }
                val start = expression.indexOfLast { it in "+−×÷()%(" } + 1
                if (!expression.substring(start).contains('.')) {
                    expression += if (expression.isEmpty() || expression.last() in "+−×÷(") "0." else "."
                }
            }
            else -> {
                if (evaluated || error) { expression = ""; result = "0"; evaluated = false; error = false }
                expression += key
                runCatching { format(calculate(expression)) }.onSuccess { result = it }
            }
        }
    }


    val rows = listOf(
        listOf("C", "()", "%", "−"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "÷"),
        listOf("1", "2", "3", "+"),
        listOf("±", "0", ".", "=")
    )
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxWidth().weight(1.5f).padding(horizontal = 26.dp, vertical = 12.dp), contentAlignment = Alignment.BottomEnd) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(expression, color = Color(0xFF777777), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.End)
                Text(result, color = if (error) Color.Red else Color(0xFF171717), style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Normal, textAlign = TextAlign.End, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 34.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            Text("◷", fontSize = 27.sp, color = Color(0xFF202124))
            Text("▤", fontSize = 25.sp, color = Color(0xFF202124))
            Text("√x", fontSize = 23.sp, color = Color(0xFF202124), fontWeight = FontWeight.Medium)
        }
        Divider(color = Color(0xFFE8E8E8), thickness = 1.dp)
        Column(Modifier.fillMaxWidth().weight(5f).padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            rows.forEach { rowKeys ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    rowKeys.forEach { key ->
                        val op = key in setOf("−", "×", "÷", "+")
                        val equals = key == "="
                        val circle = op || equals
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Surface(
                                modifier = Modifier.size(if (circle) 58.dp else 56.dp).clickable { press(key) },
                                shape = if (circle) CircleShape else RoundedCornerShape(50),
                                color = when { equals -> Color(0xFF3296C8); op -> Color(0xFFF0444D); else -> Color.Transparent },
                                shadowElevation = if (circle) 1.dp else 0.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(key, color = if (circle) Color.White else Color(0xFF171717),
                                        fontSize = if (key == "()" || key == "±") 22.sp else 27.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencyConverterPage() {
    var usd by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("170000") }
    var converterTab by remember { mutableIntStateOf(0) }
    var iqdAmount by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(L("Currency converter"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
        TabRow(selectedTabIndex = converterTab) {
            listOf("USD → IQD", "IQD → USD", "100 USD rate").forEachIndexed { index, label ->
                Tab(selected = converterTab == index, onClick = { converterTab = index }, text = { Text(label, maxLines = 1) })
            }
        }
        Text(L("Set the market rate in the third tab. Conversions use that rate."), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        when (converterTab) {
            0 -> {
                Field(L("Amount in USD"), usd) { usd = it }
                val baseRate = rate.toDoubleOrNull() ?: 0.0
                val converted = (usd.toDoubleOrNull() ?: 0.0) * baseRate / 100.0
                Text(L("IQD result: ") + "%,.0f".format(Locale.US, converted), color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text(L("Based on 100 USD = ") + "%,.0f IQD".format(Locale.US, baseRate), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            1 -> {
                Field(L("Amount in IQD"), iqdAmount) { iqdAmount = it }
                val baseRate = rate.toDoubleOrNull() ?: 0.0
                val converted = if (baseRate > 0.0) (iqdAmount.toDoubleOrNull() ?: 0.0) * 100.0 / baseRate else 0.0
                Text(L("USD result: ") + "%.2f".format(Locale.US, converted), color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            }
            else -> {
                Field(L("100 USD equals how many IQD?"), rate) { rate = it }
                Text(L("Current rate: 100 USD = ") + "%,.0f IQD".format(Locale.US, rate.toDoubleOrNull() ?: 0.0), color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

private fun navSymbol(route: String) = when (route) {
    "home" -> "⌂"
    "patients" -> "♙"
    "appointments" -> "▦"
    "more" -> "⋯"
    "payments" -> "¤"
    "media" -> "▣"
    "invoices" -> "▤"
    else -> "✚"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard(
    strings: (String) -> String,
    patientsCount: Int,
    appointmentsCount: Int,
    onPatients: () -> Unit,
    onAppointments: () -> Unit,
    onAddPatient: () -> Unit,
    onAddAppointment: () -> Unit
) {
    val todayLabel = remember {
        SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(L("Welcome back"), color = MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(strings("home"), style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                Text(localizeMonthYear(todayLabel, LocalAppLanguage.current), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.13f)
            ) {
                Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    Text("🦷", style = MaterialTheme.typography.headlineLarge)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(L("Your clinic at a glance"), color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(L("Keep patient care and today's schedule organised."),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f),
                        style = MaterialTheme.typography.bodySmall)
                    Text(L("CLINIC OVERVIEW"), color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Text("✦", color = MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.displaySmall)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard(L("Patients"), patientsCount.toString(), Modifier.weight(1f))
            StatCard(L("Appointments"), appointmentsCount.toString(), Modifier.weight(1f))
        }

        Text(L("Quick actions"), fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onAddPatient,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = RoundedCornerShape(15.dp)
            ) { Text(L("＋  Patient")) }
            OutlinedButton(
                onClick = onAddAppointment,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = RoundedCornerShape(15.dp)
            ) { Text(L("＋  Appointment")) }
        }

        Text(L("Clinic workspace"), fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleMedium)
        ActionCard(L("👥   View patients"), onPatients)
        ActionCard(L("▦   View appointments"), onAppointments)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
            Text(L(label), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ActionCard(label: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
            Text("›", color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PatientPage(
    strings: (String) -> String,
    patients: List<Patient>,
    onAdd: () -> Unit,
    onImport: () -> Unit,
    onOpen: (Patient) -> Unit
) {
    val context = LocalContext.current
    val categories = listOf("General Dentistry", "Orthodontics", "Implants", "Endodontics", "Restorative", "Crowns & Bridges", "Periodontal", "Pediatric", "Cosmetic")
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var sortMode by remember { mutableStateOf("code_asc") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(strings("patients"), strings("addPatient"), onAdd)
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text(L("📂  Import Patient Data (JSON)")) }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, placeholder = { Text(L("Search patients")) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") }
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            OutlinedButton(onClick = { sortMenuExpanded = true }) {
                Text(L("Sort"))
                Spacer(Modifier.width(4.dp))
                Text("▾")
            }
            DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                DropdownMenuItem(text = { Text(L("A to Z")) }, onClick = { sortMode = "name_asc"; sortMenuExpanded = false })
                DropdownMenuItem(text = { Text(L("Z to A")) }, onClick = { sortMode = "name_desc"; sortMenuExpanded = false })
                DropdownMenuItem(text = { Text(L("Code Ascending")) }, onClick = { sortMode = "code_asc"; sortMenuExpanded = false })
                DropdownMenuItem(text = { Text(L("Code Descending")) }, onClick = { sortMode = "code_desc"; sortMenuExpanded = false })
                DropdownMenuItem(text = { Text(L("Date Modified")) }, onClick = { sortMode = "modified"; sortMenuExpanded = false })
            }
        }
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + categories) { category ->
                FilterChip(selected = selectedCategory == category, onClick = { selectedCategory = category }, label = { Text(L(category)) })
            }
        }
        val filtered = patients.filter { patient ->
            val patientCategories = patient.specialty.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val matchesQuery = query.isBlank() || patient.name.contains(query, true) || patient.code.contains(query, true) || patient.phone.contains(query.filter { it.isDigit() || it == '+' }, true) || patient.phone2.contains(query.filter { it.isDigit() || it == '+' }, true)
            val matchesCategory = selectedCategory == "All" || patientCategories.any { it.equals(selectedCategory, true) || (selectedCategory == "Implants" && it.equals("Dental Implant", true)) }
            matchesQuery && matchesCategory
        }.let { matches ->
            when (sortMode) {
                "name_asc" -> matches.sortedWith(compareBy<Patient> { it.name.trim().lowercase(Locale.US) }.thenBy { it.code.uppercase(Locale.US) })
                "name_desc" -> matches.sortedWith(compareByDescending<Patient> { it.name.trim().lowercase(Locale.US) }.thenBy { it.code.uppercase(Locale.US) })
                "code_desc" -> matches.sortedWith(compareByDescending<Patient> { it.code.trim().uppercase(Locale.US) }.thenBy { it.name.trim().lowercase(Locale.US) })
                "modified" -> matches.sortedWith(compareByDescending<Patient> { it.lastModified }.thenBy { it.name.trim().lowercase(Locale.US) })
                else -> matches.sortedWith(compareBy<Patient> { it.code.trim().uppercase(Locale.US) }.thenBy { it.name.trim().lowercase(Locale.US) })
            }
        }
        if (filtered.isEmpty()) EmptyMessage(if (patients.isEmpty()) strings("emptyPatients") else "No matching patients")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { patient ->
                Card(modifier = Modifier.fillMaxWidth().clickable { onOpen(patient) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(patient.name, color = MaterialTheme.colorScheme.primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
                            Text(patient.code, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = {
                            val number = patient.phone.ifBlank { patient.phone2 }
                            if (number.isNotBlank()) runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
                        }, enabled = patient.phone.isNotBlank() || patient.phone2.isNotBlank()) {
                            Icon(Icons.Filled.Call, contentDescription = "Call patient", tint = MaterialTheme.colorScheme.secondary)
                        }
                        IconButton(onClick = {
                            val number = patient.phone.ifBlank { patient.phone2 }.filter { it.isDigit() || it == '+' }
                            if (number.isNotBlank()) {
                                val waNumber = number.replace("+", "")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber"))) }
                            }
                        }, enabled = patient.phone.isNotBlank() || patient.phone2.isNotBlank()) {
                            Icon(Icons.Filled.Chat, contentDescription = "WhatsApp", tint = MaterialTheme.colorScheme.secondary)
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
    invoiceLineItems: List<InvoiceLineItem>,
    invoiceDiscounts: List<InvoiceCurrencyDiscount>,
    payments: List<Payment>,
    treatments: List<Treatment>,
    attachments: List<PatientAttachment>,
    onBack: () -> Unit,
    onEditPatient: () -> Unit,
    onCreateInvoice: () -> Unit,
    onRecordInvoicePayment: (Invoice) -> Unit,
    onToggleInvoiceLock: (Invoice) -> Unit,
    onExportInvoicePdf: (Invoice) -> Unit,
    onOpenOdontogram: () -> Unit,
    onAddAttachment: () -> Unit,
    onAddFromGallery: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenAttachment: (PatientAttachment) -> Unit,
    onDeleteAttachment: (PatientAttachment) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("← ${s("patients")}") }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(patient.code, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold); TextButton(onClick = onEditPatient) { Text(L("Edit")) } }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text(patient.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (patient.phone.isNotBlank()) CopyablePhone(patient.phone, "Primary")
                    if (patient.phone2.isNotBlank()) CopyablePhone(patient.phone2, "Secondary")
                    if (patient.age.isNotBlank()) Text("${s("age")}: ${patient.age}", color = Color.White)
                    if (patient.gender.isNotBlank()) {
                        val genderColor = if (patient.gender == "Male") Color(0xFF2466C4) else Color(0xFFC43C62)
                        val genderIcon = if (patient.gender == "Male") "♂" else "♀"
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(30.dp).background(genderColor.copy(alpha = 0.20f), CircleShape), contentAlignment = Alignment.Center) {
                                Text(genderIcon, color = genderColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(patient.gender, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val languageColor = when (patient.preferredLanguage) {
                        "Ku" -> Color(0xFF16834A)
                        "Ar" -> Color(0xFFB87516)
                        else -> Color(0xFF2466C4)
                    }
                    Box(Modifier.padding(top = 6.dp).size(34.dp).background(languageColor.copy(alpha = 0.20f), CircleShape), contentAlignment = Alignment.Center) {
                        Text(patient.preferredLanguage, color = languageColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            Button(onClick = onOpenOdontogram, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)) {
                Text("Open interactive dental chart / Odontogram")
            }
        }
        item { ProfileSection("Medical record") {
            if (patient.medicalHistory.isBlank() && patient.notes.isBlank()) Text("No medical information recorded yet.")
            if (patient.medicalHistory.isNotBlank()) Text("${s("history")}: ${patient.medicalHistory}")
            if (patient.notes.isNotBlank()) Text("${s("notes")}: ${patient.notes}")
        } }
        item { ProfileSection("Next appointment") {
            val upcoming = appointments.filter { it.date >= SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) && it.status != "Completed" }
                .sortedWith(compareBy<Appointment> { it.date }.thenBy { it.time }).firstOrNull()
            if (upcoming == null) Text("No upcoming appointment.")
            else {
                Text("${upcoming.date} • ${upcoming.time}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (upcoming.reason.isNotBlank()) Text(upcoming.reason)
                Text("Status: ${upcoming.status}")
            }
        } }
        item { ProfileSection("Visit history (${appointments.size})") {
            if (appointments.isEmpty()) Text("No visits recorded.")
            appointments.sortedWith(compareByDescending<Appointment> { it.date }.thenByDescending { it.time })
                .forEach { Text("${it.date} • ${it.time} — ${it.reason} (${it.status})") }
        } }
        item { ProfileSection("Treatment plans (${treatments.size})") {
            if (treatments.isEmpty()) Text("No treatment plans recorded.")
            treatments.forEach { Text("${it.title}: ${it.details} — ${it.status}") }
        } }
        item { ProfileSection("Invoices (${invoices.size})") {
            Button(onClick = onCreateInvoice, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)) { Text("＋ Create invoice") }
            if (invoices.isEmpty()) Text("No invoices for this patient yet.")
            invoices.sortedByDescending { it.id }.forEach { invoice ->
                val invoicePayments = payments.filter { it.invoiceId == invoice.id }
                val invoiceItems = invoiceLineItems.filter { it.invoiceId == invoice.id }
                val totals = invoiceTotalsByCurrency(invoice.id, invoiceLineItems, invoiceDiscounts)
                val balances = invoiceBalancesByCurrency(invoice.id, totals, payments)
                var confirmUnlock by remember(invoice.id) { mutableStateOf(false) }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(invoice.invoiceNumber, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text(if (invoice.locked) "LOCKED" else "OPEN", color = if (invoice.locked) Color(0xFFB3261E) else MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                        }
                        Text("${invoice.date} • ${invoiceItems.size} service(s)")
                        invoiceItems.forEach { line ->
                            val lineValue = invoiceLineNet(line)
                            Text("• ${line.serviceName}  |  ${line.serviceDate}  |  ${line.price} ${line.currency}", fontWeight = FontWeight.SemiBold)
                            val discountText = if (line.discountType == "NONE") "" else " · discount ${line.discountValue}${if (line.discountType == "PERCENT") "%" else " ${line.currency}"}"
                            Text("  Tooth: ${line.toothReference.ifBlank { "—" }} · ${line.status} · Net ${"%.2f".format(Locale.US, lineValue)} ${line.currency}$discountText", style = MaterialTheme.typography.bodySmall)
                        }
                        totals.forEach { (currency, total) ->
                            val paid = invoicePayments.filter { it.currency.equals(currency, true) }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
                            val remaining = (total - paid).coerceAtLeast(0.0)
                            Text("Total: ${"%.2f".format(Locale.US, total)} ${currency}")
                            Text("Paid: ${"%.2f".format(Locale.US, paid)} ${currency}")
                            Text("Remaining: ${"%.2f".format(Locale.US, remaining)} ${currency}", color = if (remaining <= 0.000001) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                            Text(if (remaining <= 0.000001) "PAID" else "UNPAID", color = if (remaining <= 0.000001) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                        }
                        if (invoice.note.isNotBlank()) Text(invoice.note)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { onExportInvoicePdf(invoice) }, modifier = Modifier.weight(1f)) { Text("Save / Print PDF") }
                            OutlinedButton(onClick = {
                                if (invoice.locked && invoicePayments.isNotEmpty()) confirmUnlock = true
                                else onToggleInvoiceLock(invoice)
                            }, modifier = Modifier.weight(1f)) { Text(if (invoice.locked) "Unlock" else "Lock") }
                        }
                        val dueCurrencies = balances.filterValues { it > 0.000001 }
                        if (dueCurrencies.isNotEmpty()) Button(onClick = { onRecordInvoicePayment(invoice) }, modifier = Modifier.fillMaxWidth()) { Text("Record installment / receipt") }
                        invoicePayments.sortedByDescending { it.date }.forEach { payment ->
                            Text("Receipt ${payment.receiptNumber}: ${payment.amount} ${payment.currency} · ${payment.date}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (confirmUnlock) {
                    AlertDialog(
                        onDismissRequest = { confirmUnlock = false },
                        title = { Text("Unlock invoice?") },
                        text = { Text("This invoice already has recorded payments. Unlocking does not delete payment history, but changes to the invoice can affect its outstanding balance. Continue only after reviewing its receipts.") },
                        confirmButton = {
                            TextButton(onClick = { confirmUnlock = false; onToggleInvoiceLock(invoice) }) { Text("Unlock invoice") }
                        },
                        dismissButton = { TextButton(onClick = { confirmUnlock = false }) { Text("Keep locked") } }
                    )
                }
            }
        } }
        item { ProfileSection("Payments (${payments.size})") {
            if (payments.isEmpty()) Text("No payments recorded.")
            payments.forEach { Text("${it.amount} ${it.currency} • ${it.date} ${it.note}") }
        } }
        item { ProfileSection("Patient documents (${attachments.size})") {
            Text("Files added here stay linked to patient ID ${patient.code}.", color = MaterialTheme.colorScheme.tertiary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddAttachment, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)) {
                    Text("＋ Add documents")
                }
                OutlinedButton(onClick = onAddFromGallery, modifier = Modifier.weight(1f)) {
                    Text("＋ Gallery albums")
                }
            }
            OutlinedButton(onClick = onAddFolder, modifier = Modifier.fillMaxWidth()) {
                Text("＋ Import existing Gallery folder")
            }
            if (attachments.isEmpty()) Text("No documents uploaded yet.")
            attachments.forEach { file ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onOpenAttachment(file) }, modifier = Modifier.weight(1f)) {
                        Text(file.displayName, maxLines = 2)
                    }
                    TextButton(onClick = { onDeleteAttachment(file) }) { Text(L("Delete"), color = Color(0xFFB3261E)) }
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
                TextButton(onClick = onBack) { Text(L("← Patient")) }
                Text(patient.code, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
            }
            Text("${L("Dental Clinic Manager")} · ${patient.name}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(L("Select a tooth, surface and condition, then save the finding."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { Text(L("Permanent teeth"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        item { ToothRow(permanentUpper, selectedTooth) { selectedTooth = it } }
        item { ToothRow(permanentLower, selectedTooth) { selectedTooth = it } }
        item { Text(L("Primary teeth"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        item { ToothRow(primaryUpper, selectedTooth) { selectedTooth = it } }
        item { ToothRow(primaryLower, selectedTooth) { selectedTooth = it } }
        item {
            ProfileSection("Record finding · Tooth $selectedTooth") {
                Text(L("Surface"))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Whole tooth", "M", "D", "B", "L", "O/I").forEach { value ->
                        FilterChip(selected = selectedSurface == value, onClick = { selectedSurface = value }, label = { Text(value) })
                    }
                }
                Text(L("Condition"))
                Column {
                    listOf("Healthy", "Caries", "Restoration", "Missing", "Crown", "Root canal", "Planned treatment", "Completed treatment").chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { value ->
                                FilterChip(selected = condition == value, onClick = { condition = value }, label = { Text(value) })
                            }
                        }
                    }
                }
                Button(onClick = { onSave(selectedTooth, selectedSurface, condition) }, modifier = Modifier.fillMaxWidth()) { Text(L("Save tooth finding")) }
            }
        }
        item { ProfileSection("Saved findings (${entries.size})") {
            if (entries.isEmpty()) Text(L("No findings saved yet."))
            entries.forEach { entry ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${entry.toothNumber} · ${L(entry.surface)}: ${L(entry.condition)}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { onDelete(entry) }) { Text(L("Delete")) }
                }
            }
        } }
        item { Text(L("Clinical documentation aid only. Confirm findings clinically before treatment."), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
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
                color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(tooth, color = if (active) Color.White else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ProfileSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AppointmentPage(
    s: (String) -> String,
    appointments: List<Appointment>,
    patients: List<Patient>,
    onAdd: () -> Unit,
    onComplete: (Appointment) -> Unit,
    onToggleSeen: (Appointment) -> Unit,
    onToggleReminderPaid: (Appointment) -> Unit,
    onDelete: (Appointment) -> Unit,
    onOpenPatient: (String) -> Unit
) {
    val context = LocalContext.current
    // Deliberately use a fresh mode key so a previously selected calendar mode cannot reappear.
    var view by remember { mutableStateOf("daily_list_v2") }
    var query by remember { mutableStateOf("") }
    var selectedDate by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var expandedDate by remember { mutableStateOf<String?>(null) }
    var datePickerReturnView by remember { mutableStateOf("daily_list_v2") }
    var returnAfterDatePick by remember { mutableStateOf(false) }
    var showAppointmentDatePicker by remember { mutableStateOf(false) }
    var messageAppointment by remember { mutableStateOf<Appointment?>(null) }
    var messageDraft by remember { mutableStateOf("") }
    var messageChannel by remember { mutableStateOf("WhatsApp") }
    var followUpHours by remember { mutableStateOf("24") }
    var dentistWhatsApp by remember { mutableStateOf("") }
    val messagePrefs = remember { context.getSharedPreferences("patient_messaging", android.content.Context.MODE_PRIVATE) }
    val pendingFollowUps = remember {
        androidx.compose.runtime.mutableStateListOf<String>().apply {
            addAll(messagePrefs.getStringSet("pending_followups", emptySet()) ?: emptySet())
        }
    }
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    var displayedYear by remember { mutableIntStateOf(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) }
    var displayedMonth by remember { mutableIntStateOf(java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)) }
    val activeDate = selectedDate
    val dateAppointments = appointments
        .filter { it.date == activeDate }
        .filter { item ->
            val q = query.trim()
            q.isBlank() || item.patientName.contains(q, true) ||
                item.patientCode.contains(q, true) || item.reason.contains(q, true) ||
                item.performedToday.contains(q, true) || item.nextVisitPlan.contains(q, true)
        }
        .sortedWith(compareBy<Appointment> { it.time }.thenBy { it.patientName })

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(L("Appointments"), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(L("Manage your daily schedule"), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)) {
                Text(L("＋  New appointment"))
            }
        }

        // Three separate icon-only view controls; List is the default.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple("daily_list_v2", "☷", "List view"),
                Triple("grid", "▦", "Grid view"),
                Triple("calendar", "▣", "Calendar view")
            ).forEach { (key, symbol, description) ->
                val selected = view == key
                androidx.compose.material3.Surface(
                    onClick = { returnAfterDatePick = false; view = key },
                    modifier = Modifier.size(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f) else Color.Transparent,
                    border = androidx.compose.foundation.BorderStroke(
                        if (selected) 1.5.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            symbol,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(L("Search name, patient code or treatment")) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search appointments") },
            shape = RoundedCornerShape(12.dp)
        )

        // Compact date selector shared by List, Grid and Calendar views.
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (selectedDate == today) "Today" else selectedDate,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("${dateAppointments.size} ${L("Appointments")}",
                    color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(
                onClick = { showAppointmentDatePicker = true },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(L("▦  Choose date"))
            }
        }

        if (view == "calendar") {
            val monthLabel = remember(displayedYear, displayedMonth) {
                val monthCalendar = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.YEAR, displayedYear)
                    set(java.util.Calendar.MONTH, displayedMonth)
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                }
                localizeMonthYear(SimpleDateFormat("MMMM yyyy", Locale.US).format(monthCalendar.time), LocalAppLanguage.current)
            }
            val firstWeekday = remember(displayedYear, displayedMonth) {
                java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.YEAR, displayedYear)
                    set(java.util.Calendar.MONTH, displayedMonth)
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                }.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.SUNDAY
            }
            val daysInMonth = remember(displayedYear, displayedMonth) {
                java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.YEAR, displayedYear)
                    set(java.util.Calendar.MONTH, displayedMonth)
                }.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
            }
            val calendarCells = (0 until 42).map { index ->
                val day = index - firstWeekday + 1
                if (day in 1..daysInMonth) day else null
            }
            val monthAppointments = appointments.filter { item ->
                item.date.startsWith(String.format(Locale.US, "%04d-%02d", displayedYear, displayedMonth + 1)) &&
                    (query.isBlank() || item.patientName.contains(query.trim(), true) ||
                        item.patientCode.contains(query.trim(), true))
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(localizeMonthYear(monthLabel, LocalAppLanguage.current), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = {
                                val c = java.util.Calendar.getInstance().apply {
                                    set(java.util.Calendar.YEAR, displayedYear)
                                    set(java.util.Calendar.MONTH, displayedMonth)
                                    add(java.util.Calendar.MONTH, -1)
                                }
                                displayedYear = c.get(java.util.Calendar.YEAR)
                                displayedMonth = c.get(java.util.Calendar.MONTH)
                            }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("‹") }
                            Spacer(Modifier.width(6.dp))
                            OutlinedButton(onClick = {
                                val c = java.util.Calendar.getInstance().apply {
                                    set(java.util.Calendar.YEAR, displayedYear)
                                    set(java.util.Calendar.MONTH, displayedMonth)
                                    add(java.util.Calendar.MONTH, 1)
                                }
                                displayedYear = c.get(java.util.Calendar.YEAR)
                                displayedMonth = c.get(java.util.Calendar.MONTH)
                            }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("›") }
                            TextButton(onClick = {
                                val c = java.util.Calendar.getInstance()
                                displayedYear = c.get(java.util.Calendar.YEAR)
                                displayedMonth = c.get(java.util.Calendar.MONTH)
                                selectedDate = today
                                if (returnAfterDatePick) {
                                    view = datePickerReturnView
                                    returnAfterDatePick = false
                                }
                            }) { Text(L("Today"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { weekday ->
                            Text(L(weekday), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                items(6) { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        (0 until 7).forEach { weekday ->
                            val day = calendarCells[week * 7 + weekday]
                            val dateString = day?.let { String.format(Locale.US, "%04d-%02d-%02d", displayedYear, displayedMonth + 1, it) }
                            val dayItems = if (dateString == null) emptyList() else monthAppointments.filter { it.date == dateString }
                            val selected = dateString != null && dateString == selectedDate
                            Card(
                                modifier = Modifier.weight(1f).heightIn(min = 76.dp).combinedClickable(
                                    enabled = day != null,
                                    onClick = {
                                        if (dateString != null) {
                                            selectedDate = dateString
                                            if (returnAfterDatePick) {
                                                view = datePickerReturnView
                                                returnAfterDatePick = false
                                            }
                                        }
                                    },
                                    onLongClick = { if (dateString != null) expandedDate = dateString }
                                ),
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    if (selected) 2.dp else 0.7.dp,
                                    if (selected) MaterialTheme.colorScheme.secondary else Color(0xFFE0E3E5)
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selected) Color(0xFFDDF3EA) else Color.White
                                )
                            ) {
                                Column(Modifier.fillMaxWidth().padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    if (day != null) {
                                        Text(day.toString(), color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                        if (dayItems.isNotEmpty()) {
                                            Text("${dayItems.size}", color = MaterialTheme.colorScheme.secondary,
                                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                            dayItems.take(2).forEach { appt ->
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Box(Modifier.size(5.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(50)))
                                                    Text(appt.time, color = Color(0xFF26765F), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                                }
                                            }
                                            if (dayItems.size > 2) {
                                                Text("+${dayItems.size - 2}", color = Color(0xFF26765F),
                                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Text("${L("Appointments")} $selectedDate · ${dateAppointments.size}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                if (dateAppointments.isEmpty()) {
                    item {
                        EmptyMessage(if (query.isBlank()) "No appointments for this day." else "No matching appointments.")
                    }
                } else {
                    items(dateAppointments, key = { it.id }) { appointment ->
                        AppointmentCard(
                            appointment, patients.firstOrNull { it.code == appointment.patientCode }, s, onComplete, onToggleSeen, onToggleReminderPaid,
                            onDelete, onOpenPatient, { item ->
                                messageAppointment = item
                                messageDraft = appointmentReminderMessage(item.patientName, item.date, item.time, patients.firstOrNull { it.code == item.patientCode }?.preferredLanguage ?: "En")
                                dentistWhatsApp = messagePrefs.getString("dentist_whatsapp", "") ?: ""
                            }, Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            if (dateAppointments.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    EmptyMessage(if (query.isBlank()) "No appointments for this day." else "No matching appointments.")
                }
            } else if (view == "grid") {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    dateAppointments.chunked(2).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { appointment ->
                                AppointmentCard(
                                    appointment, patients.firstOrNull { it.code == appointment.patientCode }, s, onComplete, onToggleSeen, onToggleReminderPaid,
                                    onDelete, onOpenPatient, { item ->
                                        messageAppointment = item
                                        messageDraft = appointmentReminderMessage(item.patientName, item.date, item.time, patients.firstOrNull { it.code == item.patientCode }?.preferredLanguage ?: "En")
                                        dentistWhatsApp = messagePrefs.getString("dentist_whatsapp", "") ?: ""
                                    }, Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(dateAppointments, key = { it.id }) { appointment ->
                        AppointmentCard(
                            appointment, patients.firstOrNull { it.code == appointment.patientCode }, s, onComplete, onToggleSeen, onToggleReminderPaid,
                            onDelete, onOpenPatient, { item ->
                                messageAppointment = item
                                messageDraft = appointmentReminderMessage(item.patientName, item.date, item.time, patients.firstOrNull { it.code == item.patientCode }?.preferredLanguage ?: "En")
                                dentistWhatsApp = messagePrefs.getString("dentist_whatsapp", "") ?: ""
                            }, Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    val overdueFollowUps = pendingFollowUps.filter { raw ->
        runCatching { org.json.JSONObject(raw).optLong("dueAt") <= System.currentTimeMillis() }.getOrDefault(false)
    }
    if (overdueFollowUps.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Patient follow-ups due (${overdueFollowUps.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    overdueFollowUps.forEach { raw ->
                        val item = org.json.JSONObject(raw)
                        Text("${item.optString("patientName")} · ${item.optString("appointmentDate")} ${item.optString("appointmentTime")}")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = {
                                pendingFollowUps.remove(raw)
                                messagePrefs.edit().putStringSet("pending_followups", pendingFollowUps.toSet()).apply()
                            }) { Text(L("Mark replied")) }
                            TextButton(onClick = {
                                val number = toIraqiWhatsAppNumber(messagePrefs.getString("dentist_whatsapp", "") ?: "")
                                val text = "Follow-up needed: ${item.optString("patientName")} has not replied to the appointment reminder for ${item.optString("appointmentDate")} at ${item.optString("appointmentTime")}."
                                val uri = Uri.parse("https://wa.me/${number.filter { it.isDigit() }}?text=" + Uri.encode(text))
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            }) { Text(L("WhatsApp me")) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { }) { Text(L("Close")) } }
        )
    }

    messageAppointment?.let { appointment ->
        val patient = patients.firstOrNull { it.code == appointment.patientCode }
        val patientPhone = patient?.phone?.takeIf { it.isNotBlank() } ?: patient?.phone2.orEmpty()
        AlertDialog(
            onDismissRequest = { messageAppointment = null },
            title = { Text("Message ${appointment.patientName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(L("Choose messaging app"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = messageChannel == "WhatsApp", onClick = { messageChannel = "WhatsApp" }, label = { Text(L("WhatsApp")) })
                        FilterChip(selected = messageChannel == "Viber", onClick = { messageChannel = "Viber" }, label = { Text(L("Viber")) })
                    }
                    Text("Patient phone: ${patientPhone.ifBlank { "Not registered" }}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = messageDraft, onValueChange = { messageDraft = it }, label = { Text(L("Custom message")) }, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6)
                    OutlinedTextField(value = followUpHours, onValueChange = { followUpHours = it.filter(Char::isDigit).take(3) }, label = { Text(L("Remind me after (hours)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = dentistWhatsApp, onValueChange = { dentistWhatsApp = it }, label = { Text(L("Your WhatsApp number (with country code)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    Text(L("After sending, return here and tap “I sent it” to start the no-reply timer."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        val number = toIraqiWhatsAppNumber(patientPhone)
                        if (number.isNotBlank() && messageDraft.isNotBlank()) {
                            messagePrefs.edit().putString("dentist_whatsapp", dentistWhatsApp).apply()
                            if (messageChannel == "WhatsApp") {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=" + Uri.encode(messageDraft)))
                                runCatching { context.startActivity(intent) }.onFailure {
                                    android.widget.Toast.makeText(context, lStr("Could not open WhatsApp. Check the phone number and app installation."), android.widget.Toast.LENGTH_LONG).show()
                                }
                            } else {
                                openViberChat(context, patientPhone, messageDraft)
                            }
                        }
                    }) { Text("${L(messageChannel)}") }
                    TextButton(onClick = {
                        val hours = followUpHours.toLongOrNull()?.coerceIn(1, 720) ?: 24L
                        val dueAt = System.currentTimeMillis() + hours * 60L * 60L * 1000L
                        val record = org.json.JSONObject().apply {
                            put("appointmentId", appointment.id); put("patientCode", appointment.patientCode)
                            put("patientName", appointment.patientName); put("patientPhone", patientPhone)
                            put("appointmentDate", appointment.date); put("appointmentTime", appointment.time)
                            put("channel", messageChannel); put("message", messageDraft)
                            put("sentAt", System.currentTimeMillis()); put("dueAt", dueAt); put("status", "Awaiting reply")
                        }.toString()
                        pendingFollowUps.add(record)
                        messagePrefs.edit().putStringSet("pending_followups", pendingFollowUps.toSet()).putString("dentist_whatsapp", dentistWhatsApp).apply()
                        messageAppointment = null
                    }) { Text(L("I sent it · Start follow-up")) }
                }
            },
            dismissButton = { TextButton(onClick = { messageAppointment = null }) { Text(L("Cancel")) } }
        )
    }

    if (showAppointmentDatePicker) {
        val initialMillis = runCatching {
            val parts = selectedDate.split("-").map { it.toInt() }
            java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.US).apply {
                clear()
                set(parts[0], parts[1] - 1, parts[2], 12, 0, 0)
            }.timeInMillis
        }.getOrElse { System.currentTimeMillis() }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showAppointmentDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val utcCalendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.US).apply {
                            timeInMillis = millis
                        }
                        selectedDate = String.format(
                            Locale.US, "%04d-%02d-%02d",
                            utcCalendar.get(java.util.Calendar.YEAR),
                            utcCalendar.get(java.util.Calendar.MONTH) + 1,
                            utcCalendar.get(java.util.Calendar.DAY_OF_MONTH)
                        )
                        displayedYear = utcCalendar.get(java.util.Calendar.YEAR)
                        displayedMonth = utcCalendar.get(java.util.Calendar.MONTH)
                    }
                    showAppointmentDatePicker = false
                }) { Text(L("Show appointments")) }
            },
            dismissButton = {
                TextButton(onClick = { showAppointmentDatePicker = false }) { Text(L("Cancel")) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    expandedDate?.let { previewDate ->
        val previewAppointments = appointments
            .filter { it.date == previewDate }
            .filter { item ->
                val q = query.trim()
                q.isBlank() || item.patientName.contains(q, true) ||
                    item.patientCode.contains(q, true) || item.reason.contains(q, true) ||
                    item.performedToday.contains(q, true) || item.nextVisitPlan.contains(q, true)
            }
            .sortedWith(compareBy<Appointment> { it.time }.thenBy { it.patientName })

        Popup(
            alignment = Alignment.Center,
            onDismissRequest = { expandedDate = null }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 540.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 18.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(previewDate, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge)
                            Text("${previewAppointments.size} ${L("Appointments")}", color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { expandedDate = null }) { Text(L("Close")) }
                    }
                    if (previewAppointments.isEmpty()) {
                        EmptyMessage(if (query.isBlank()) "No appointments for this day." else "No matching appointments.")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 450.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(previewAppointments, key = { it.id }) { appointment ->
                                AppointmentCard(
                                    appointment, patients.firstOrNull { it.code == appointment.patientCode }, s, onComplete, onToggleSeen, onToggleReminderPaid,
                                    onDelete, { code ->
                                        expandedDate = null
                                        onOpenPatient(code)
                                    }, { item ->
                                messageAppointment = item
                                messageDraft = appointmentReminderMessage(item.patientName, item.date, item.time, patients.firstOrNull { it.code == item.patientCode }?.preferredLanguage ?: "En")
                                dentistWhatsApp = messagePrefs.getString("dentist_whatsapp", "") ?: ""
                            }, Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppointmentCard(
    appointment: Appointment,
    patient: Patient?,
    s: (String) -> String,
    onComplete: (Appointment) -> Unit,
    onToggleSeen: (Appointment) -> Unit,
    onToggleReminderPaid: (Appointment) -> Unit,
    onDelete: (Appointment) -> Unit,
    onOpenPatient: (String) -> Unit,
    onMessage: (Appointment) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    onClick = { onOpenPatient(appointment.patientCode) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        appointment.patientName,
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Text(
                    appointment.time,
                    modifier = Modifier.widthIn(min = 54.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            }
            Text("${appointment.date}  ·  Patient ID: ${appointment.patientCode}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            patient?.phone?.takeIf { it.isNotBlank() }?.let { CopyablePhone(it, "Phone") }
            patient?.phone2?.takeIf { it.isNotBlank() }?.let { CopyablePhone(it, "Phone 2") }
            if (appointment.reason.isNotBlank()) {
                Text("${L("Treatment plans")}: ${appointment.reason}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
            }
            if (appointment.performedToday.isNotBlank()) {
                Text("${L("Treatment performed today")}: ${appointment.performedToday}", style = MaterialTheme.typography.bodySmall)
            }
            if (appointment.nextVisitPlan.isNotBlank()) {
                Text("${L("Plan for next appointment")}: ${appointment.nextVisitPlan}", style = MaterialTheme.typography.bodySmall)
            }
            Text("${L("Status")}: ${statusLabel(s, appointment.status)}",
                color = if (appointment.status == "Completed") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.weight(1f).clickable { onToggleSeen(appointment) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (appointment.seen) Color(0xFFE1F3E8) else Color(0xFFF1F2F3),
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (appointment.seen) Color(0xFF4B9B69) else Color(0xFF9AA1A8))
                ) {
                    Text(
                        if (appointment.seen) "● Seen" else "○ Not seen",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 9.dp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = if (appointment.seen) Color(0xFF287447) else Color(0xFF42484E)
                    )
                }
                Surface(
                    modifier = Modifier.weight(1f).clickable { onToggleReminderPaid(appointment) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (appointment.reminderPaid) Color(0xFFE1F3E8) else Color(0xFFFCE8E6),
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (appointment.reminderPaid) Color(0xFF4B9B69) else Color(0xFFCB625B))
                ) {
                    Text(
                        if (appointment.reminderPaid) "● Paid" else "○ Unpaid",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 9.dp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = if (appointment.reminderPaid) Color(0xFF287447) else Color(0xFFB3261E)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onMessage(appointment) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                    Text(L("✉ Message"), maxLines = 1)
                }
                if (appointment.status != "Completed") {
                    TextButton(onClick = { onComplete(appointment) }) { Text(s("markCompleted")) }
                }
                var confirmDelete by remember(appointment.id) { mutableStateOf(false) }
                TextButton(onClick = { confirmDelete = true }) {
                    Text(s("delete"), color = Color(0xFFB3261E))
                }
                if (confirmDelete) AlertDialog(
                    onDismissRequest = { confirmDelete = false },
                    title = { Text(L("Delete appointment?")) },
                    text = { Text(L("This appointment will be removed. Continue?")) },
                    confirmButton = {
                        TextButton(onClick = { confirmDelete = false; onDelete(appointment) }) { Text(L("Delete")) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDelete = false }) { Text(L("Cancel")) }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentPage(s: (String) -> String, payments: List<Payment>) {
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }
    val filtered = payments.filter { item ->
        (fromDate.isBlank() || item.date >= fromDate) && (toDate.isBlank() || item.date <= toDate)
    }.sortedByDescending { it.date }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(s("payments"), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(L("Payment history · read only"), color = MaterialTheme.colorScheme.tertiary)
        DatePickerField(L("From"), fromDate) { fromDate = it }
        DatePickerField(L("To"), toDate) { toDate = it }
        TextButton(onClick = { fromDate = ""; toDate = "" }) { Text(L("Clear date filter")) }
        if (filtered.isEmpty()) EmptyMessage(s("emptyPayments"))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(item.patientName, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
    PageHeader(L("Invoices"), "Create invoice", onAdd)
    if (invoices.isEmpty()) EmptyMessage(L("No invoices yet"))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(invoices, key = { it.id }) { invoice ->
            val paid = payments.filter { it.invoiceId == invoice.id }.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
            val total = invoice.totalAmount.toDoubleOrNull() ?: 0.0
            val remaining = (total - paid).coerceAtLeast(0.0)
            val isPaid = remaining <= 0.000001
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(invoice.invoiceNumber, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(invoice.patientName + " · " + invoice.patientCode)
                    Text(invoice.serviceDescription)
                    Text("${L("Invoice date")}: ${invoice.date}")
                    Text("${L("Price")}: ${invoice.totalAmount} ${invoice.currency}")
                    Text("${L("PAID")}: ${"%.2f".format(Locale.US, paid)} ${invoice.currency}")
                    Text("Remaining: ${"%.2f".format(Locale.US, remaining)} ${invoice.currency}", color = if (isPaid) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                    Text(L(if (isPaid) "PAID" else "UNPAID"), color = if (isPaid) Color(0xFF167447) else Color(0xFFB3261E), fontWeight = FontWeight.Bold)
                    if (!isPaid) Button(onClick = { onAddPayment(invoice) }) { Text(L("Record payment / issue receipt")) }
                    payments.filter { it.invoiceId == invoice.id }.forEach { payment ->
                        Text("Receipt ${payment.receiptNumber}: ${payment.amount} ${payment.currency} · ${payment.date}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (invoice.note.isNotBlank()) Text(invoice.note, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private data class InvoiceDraftLine(
    val serviceName: String = "",
    val serviceDate: String,
    val toothReference: String = "",
    val status: String = "Planned",
    val price: String = "",
    val currency: String = "IQD",
    val discountType: String = "NONE",
    val discountValue: String = "0"
)

private fun invoiceLineNet(item: InvoiceLineItem): Double {
    val base = (item.price.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val discount = (item.discountValue.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val amount = when (item.discountType.uppercase()) {
        "PERCENT" -> base * (1.0 - discount.coerceAtMost(100.0) / 100.0)
        "FIXED" -> base - discount
        else -> base
    }
    return amount.coerceAtLeast(0.0)
}

private fun invoiceTotalsByCurrency(
    invoiceId: Int,
    items: List<InvoiceLineItem>,
    discounts: List<InvoiceCurrencyDiscount>
): Map<String, Double> {
    val result = mutableMapOf<String, Double>()
    items.filter { it.invoiceId == invoiceId }.groupBy { it.currency.uppercase() }.forEach { (currency, rows) ->
        val subtotal = rows.sumOf { invoiceLineNet(it) }
        val discount = discounts.firstOrNull { it.invoiceId == invoiceId && it.currency.equals(currency, true) }
        val value = (discount?.discountValue?.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        val total = when (discount?.discountType?.uppercase()) {
            "PERCENT" -> subtotal * (1.0 - value.coerceAtMost(100.0) / 100.0)
            "FIXED" -> subtotal - value
            else -> subtotal
        }
        result[currency] = total.coerceAtLeast(0.0)
    }
    return result
}

private fun invoiceBalancesByCurrency(
    invoiceId: Int,
    totals: Map<String, Double>,
    payments: List<Payment>
): Map<String, Double> {
    val paid = payments.filter { it.invoiceId == invoiceId }.groupBy { it.currency.uppercase() }
        .mapValues { (_, rows) -> rows.sumOf { it.amount.toDoubleOrNull() ?: 0.0 } }
    return totals.mapValues { (currency, total) -> (total - (paid[currency] ?: 0.0)).coerceAtLeast(0.0) }
}

@Composable
private fun InvoiceDialog(
    s: (String) -> String,
    patients: List<Patient>,
    services: List<InvoiceService>,
    initialPatientCode: String?,
    onDismiss: () -> Unit,
    onSave: (Patient, List<InvoiceDraftLine>, String, String, Double) -> Unit
) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var patientCode by remember { mutableStateOf(initialPatientCode ?: patients.firstOrNull()?.code.orEmpty()) }
    val patient = patients.firstOrNull { it.code == patientCode }
    val lines = remember { mutableStateListOf(InvoiceDraftLine(serviceDate = today)) }
    var invoiceDate by remember { mutableStateOf(today) }
    var note by remember { mutableStateOf("") }
    var invoiceDiscount by remember { mutableStateOf("0") }
    val discountPercent = (invoiceDiscount.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val validLines = lines.filter { it.serviceName.isNotBlank() && (it.price.toDoubleOrNull() ?: 0.0) > 0 && it.currency.isNotBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L("Create multi-service invoice")) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(L("Patient"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                var patientMenu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { patientMenu = true }, modifier = Modifier.fillMaxWidth(), enabled = patients.isNotEmpty()) {
                        Text(patient?.let { "${it.name} · ${it.code}" } ?: "Select patient")
                    }
                    DropdownMenu(expanded = patientMenu, onDismissRequest = { patientMenu = false }) {
                        patients.forEach { item ->
                            DropdownMenuItem(
                                text = { Text("${item.name} · ${item.code}") },
                                onClick = { patientCode = item.code; patientMenu = false }
                            )
                        }
                    }
                }
                Text(L("Service line items"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                lines.forEachIndexed { index, line ->
                    var catalogueExpanded by remember(index) { mutableStateOf(false) }
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${L("Service name")} ${index + 1}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                if (lines.size > 1) TextButton(onClick = { lines.removeAt(index) }) { Text(L("Remove"), color = Color(0xFFB3261E)) }
                            }
                            if (services.isNotEmpty()) {
                                Box {
                                    OutlinedButton(onClick = { catalogueExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(L("Choose from price list")) }
                                    DropdownMenu(expanded = catalogueExpanded, onDismissRequest = { catalogueExpanded = false }) {
                                        services.forEach { service ->
                                            DropdownMenuItem(
                                                text = { Text("${service.name} · ${service.standardPrice} ${service.currency}") },
                                                onClick = {
                                                    lines[index] = lines[index].copy(
                                                        serviceName = service.name,
                                                        price = service.standardPrice,
                                                        currency = service.currency
                                                    )
                                                    catalogueExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Field(L("Service / treatment"), line.serviceName) { lines[index] = lines[index].copy(serviceName = it) }
                            DatePickerField(L("Service date"), line.serviceDate) { lines[index] = lines[index].copy(serviceDate = it) }
                            Field(L("Tooth reference (optional)"), line.toothReference) { lines[index] = lines[index].copy(toothReference = it) }
                            Field(L("Status (e.g. Planned / Completed)"), line.status) { lines[index] = lines[index].copy(status = it) }
                            var currencyExpanded by remember(index) { mutableStateOf(false) }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { Field(L("Price"), line.price) { lines[index] = lines[index].copy(price = it) } }
                                Box(Modifier.weight(1f)) {
                                    OutlinedButton(onClick = { currencyExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                        Text(if (line.currency == "USD") "USD · $" else "IQD · د.ع")
                                    }
                                    DropdownMenu(expanded = currencyExpanded, onDismissRequest = { currencyExpanded = false }) {
                                        DropdownMenuItem(text = { Text(L("IQD · Iraqi Dinar (د.ع)")) }, onClick = {
                                            lines[index] = lines[index].copy(currency = "IQD"); currencyExpanded = false
                                        })
                                        DropdownMenuItem(text = { Text("USD · US Dollar ($)") }, onClick = {
                                            lines[index] = lines[index].copy(currency = "USD"); currencyExpanded = false
                                        })
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(L("Discount"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = {
                                    lines[index] = lines[index].copy(discountType = if (line.discountType == "PERCENT") "FIXED" else "PERCENT")
                                }) { Text(if (line.discountType == "PERCENT") "Percent %" else if (line.discountType == "FIXED") "Fixed amount" else "No discount") }
                                Box(Modifier.weight(1f)) {
                                    Field(L("Discount value"), line.discountValue) { lines[index] = lines[index].copy(discountValue = it) }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { lines.add(InvoiceDraftLine(serviceDate = today)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(L("＋ Add another service"))
                }
                Field(L("Invoice discount (%) applied separately per currency"), invoiceDiscount) { invoiceDiscount = it }
                Text(L("Preview (separate currencies)"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                validLines.groupBy { it.currency.uppercase() }.forEach { (currency, currencyLines) ->
                    val subtotal = currencyLines.sumOf { row ->
                        val base = row.price.toDoubleOrNull() ?: 0.0
                        val disc = (row.discountValue.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                        when (row.discountType) {
                            "PERCENT" -> base * (1.0 - disc.coerceAtMost(100.0) / 100.0)
                            "FIXED" -> (base - disc).coerceAtLeast(0.0)
                            else -> base
                        }
                    }
                    val total = subtotal * (1.0 - discountPercent / 100.0)
                    Text("${currency}: ${"%.2f".format(Locale.US, subtotal)} − invoice discount = ${"%.2f".format(Locale.US, total)}", fontWeight = FontWeight.SemiBold)
                }
                DatePickerField(L("Invoice date"), invoiceDate) { invoiceDate = it }
                Field(L("Invoice notes"), note) { note = it }
                if (patients.isEmpty()) Text(L("Add a patient before creating an invoice."), color = Color(0xFFB3261E))
                if (validLines.size != lines.size) Text(L("Complete each service name, positive price and currency before saving."), color = Color(0xFFB3261E))
            }
        },
        confirmButton = {
            TextButton(
                enabled = patient != null && validLines.isNotEmpty() && validLines.size == lines.size && invoiceDate.isNotBlank(),
                onClick = { patient?.let { onSave(it, validLines, invoiceDate, note, discountPercent) } }
            ) { Text(L("Save invoice")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } }
    )
}



@Composable
private fun InvoicePaymentDialog(
    invoice: Invoice,
    balances: Map<String, Double>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    val currencies = balances.keys.sorted()
    var currency by remember { mutableStateOf(currencies.firstOrNull() ?: invoice.currency) }
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var note by remember { mutableStateOf("") }
    var currencyExpanded by remember { mutableStateOf(false) }
    val outstanding = balances[currency] ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${L("Record payment / issue receipt")} · ${invoice.invoiceNumber}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("${invoice.patientName} · ${invoice.patientCode}")
                Text(L("Choose the currency being paid:"))
                Box {
                    OutlinedButton(onClick = { currencyExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(currency) }
                    DropdownMenu(expanded = currencyExpanded, onDismissRequest = { currencyExpanded = false }) {
                        currencies.forEach { item ->
                            DropdownMenuItem(text = { Text(item) }, onClick = { currency = item; currencyExpanded = false })
                        }
                    }
                }
                Text("Outstanding: ${"%.2f".format(Locale.US, outstanding)} ${currency}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Field(L("Payment amount"), amount) { amount = it }
                DatePickerField(L("Payment date"), date) { date = it }
                Field(L("Payment note / method"), note) { note = it }
                balances.forEach { (code, value) ->
                    Text("${code}: ${"%.2f".format(Locale.US, value)} remaining", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = outstanding > 0.000001 && (amount.toDoubleOrNull() ?: 0.0) > 0 &&
                    (amount.toDoubleOrNull() ?: 0.0) <= outstanding + 0.000001 && date.isNotBlank(),
                onClick = { onSave(amount, currency, date, note) }
            ) { Text(L("Save installment / receipt")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } }
    )
}



@Composable
private fun TreatmentPage(s: (String) -> String, treatments: List<Treatment>, onAdd: () -> Unit) {
    PageHeader(s("treatments"), s("addTreatment"), onAdd)
    if (treatments.isEmpty()) EmptyMessage(s("emptyTreatments"))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(treatments, key = { it.id }) { item ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text(item.patientName, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
        Text(L(title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)) { Text("+") }
    }
    Text(action, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun EmptyMessage(message: String) {
    Text(message, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(vertical = 12.dp))
}

private fun statusLabel(s: (String) -> String, status: String) = when (status) {
    "Completed" -> s("completed")
    "Cancelled" -> s("cancelled")
    "No-show" -> s("noshow")
    else -> s("scheduled")
}

@Composable
private fun GenderSelector(value: String, onValueChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(L("Gender *"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Male", "Female").forEach { option ->
                val selected = value == option
                val male = option == "Male"
                val genderColor = if (male) Color(0xFF2466C4) else Color(0xFFC43C62)
                val genderIcon = if (male) "♂" else "♀"
                Row(
                    modifier = Modifier.weight(1f)
                        .background(
                            genderColor.copy(alpha = if (selected) 0.18f else 0.06f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onValueChange(option) }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { onValueChange(option) },
                        colors = RadioButtonDefaults.colors(selectedColor = genderColor)
                    )
                    Box(
                        Modifier.size(28.dp).background(genderColor.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(genderIcon, color = genderColor, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(L(option), color = genderColor, fontWeight = FontWeight.SemiBold)
                    if (selected) {
                        Spacer(Modifier.weight(1f))
                        Text("✓", color = genderColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreferredLanguageSelector(value: String, onValueChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(L("Patient WhatsApp language *"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("Ku", "Kurdish", Color(0xFF16834A)),
                Triple("En", "English", Color(0xFF2466C4)),
                Triple("Ar", "Arabic", Color(0xFFB87516))
            ).forEach { (code, label, color) ->
                val selected = value == code
                Column(
                    modifier = Modifier.weight(1f)
                        .background(
                            color.copy(alpha = if (selected) 0.17f else 0.05f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onValueChange(code) }
                        .padding(vertical = 9.dp, horizontal = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(code, color = color, fontWeight = FontWeight.Bold)
                    Text(label, color = color, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    if (selected) Text("✓", color = color, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditPatientDialog(
    patient: Patient,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String, String, String) -> Unit
) {
    val parts = remember(patient.id) { patient.name.trim().split(Regex("\\s+")) }
    var first by remember { mutableStateOf(parts.firstOrNull().orEmpty()) }
    var middle by remember { mutableStateOf(if (parts.size > 2) parts.subList(1, parts.size - 1).joinToString(" ") else "") }
    var last by remember { mutableStateOf(parts.lastOrNull().orEmpty()) }
    var phone by remember { mutableStateOf(patient.phone) }
    var phone2 by remember { mutableStateOf(patient.phone2) }
    var dob by remember { mutableStateOf(patient.dateOfBirth) }
    var gender by remember { mutableStateOf(patient.gender) }
    var preferredLanguage by remember { mutableStateOf(patient.preferredLanguage) }
    val categories = listOf("General Dentistry", "Orthodontics", "Implants", "Endodontics", "Restorative", "Crowns & Bridges", "Periodontal", "Pediatric", "Cosmetic")
    var selected by remember { mutableStateOf(patient.specialty.split(",").map { it.trim() }.filter { it.isNotBlank() && categories.any { c -> c.equals(it, true) } }.toSet()) }
    var custom by remember { mutableStateOf(patient.specialty.split(",").map { it.trim() }.filter { v -> v.isNotBlank() && categories.none { it.equals(v, true) } }) }
    var customInput by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(patient.medicalHistory) }
    var notes by remember { mutableStateOf(patient.notes) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("${L("Edit")} · ${patient.code}") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field(L("First name *"), first) { first = it }
                Field(L("Middle name"), middle) { middle = it }
                Field(L("Last name *"), last) { last = it }
                Field(L("Primary phone"), phone) { phone = it }
                Field(L("Secondary phone"), phone2) { phone2 = it }
                DatePickerField(label = L("Date of birth"), value = dob, onValueChange = { dob = it })
                GenderSelector(value = gender, onValueChange = { gender = it })
                PreferredLanguageSelector(value = preferredLanguage, onValueChange = { preferredLanguage = it })
                Text(L("Treatment categories"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                categories.forEach { category -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = category in selected, onCheckedChange = { checked -> selected = if (checked) selected + category else selected - category })
                    Text(L(category))
                } }
                custom.forEach { Text("✓ $it", color = MaterialTheme.colorScheme.secondary) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = customInput, onValueChange = { customInput = it }, label = { Text(L("Custom category")) }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { val v = customInput.trim(); if (v.isNotBlank() && (categories + custom).none { it.equals(v, true) }) custom = custom + v; customInput = "" }) { Text(L("Add")) }
                }
                Field(L("Medical history"), history) { history = it }
                Field(L("Notes"), notes) { notes = it }
                Text("Patient code remains unchanged: ${patient.code}", color = MaterialTheme.colorScheme.secondary)
            }
        },
        confirmButton = { TextButton(enabled = first.isNotBlank() && last.isNotBlank() && gender.isNotBlank() && preferredLanguage.isNotBlank() && (selected.isNotEmpty() || custom.isNotEmpty()), onClick = { onSave(first, middle, last, phone, phone2, dob, gender, preferredLanguage, (selected + custom).joinToString(", "), history, notes) }) { Text(L("Save changes")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PatientDialog(
    s: (String) -> String,
    existingPatients: List<Patient>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String, String, String) -> Unit
) {
    var firstName by remember { mutableStateOf("") }
    var middleName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var phone2 by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var preferredLanguage by remember { mutableStateOf("") }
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
                Field(L("First name *"), firstName) { firstName = it }
                Field(L("Middle name *"), middleName) { middleName = it }
                Field(L("Last name *"), lastName) { lastName = it }
                Field(L("Primary contact number"), phone) { phone = it }
                Field(L("Secondary contact number"), phone2) { phone2 = it }
                DatePickerField(label = L("Date of birth"), value = dob, onValueChange = { dob = it })
                GenderSelector(value = gender, onValueChange = { gender = it })
                PreferredLanguageSelector(value = preferredLanguage, onValueChange = { preferredLanguage = it })
                Field(L("Or enter birthday (YYYY-MM-DD)"), dob) { dob = it }
                Text(L("Age will be calculated automatically"), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
                Text(L("Treatment categories (select all that apply)"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                allCategories.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = category in selectedCategories, onCheckedChange = { checked ->
                            selectedCategories = if (checked) selectedCategories + category else selectedCategories - category
                        })
                        Text(L(category))
                    }
                }
                customCategories.forEach { category -> Text("✓ $category", color = MaterialTheme.colorScheme.secondary) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = customCategory, onValueChange = { customCategory = it }, label = { Text(L("Custom category")) }, modifier = Modifier.weight(1f), singleLine = true)
                    TextButton(onClick = {
                        val value = customCategory.trim()
                        if (value.isNotBlank() && (allCategories + customCategories).none { it.equals(value, true) }) customCategories = customCategories + value
                        customCategory = ""
                    }) { Text(L("Add")) }
                }
                Field(s("history"), history) { history = it }
                Field(s("notes"), notes) { notes = it }
                if (duplicateWarning) {
                    Text("Possible duplicate found. Shared family phone numbers and identical names are allowed. Existing records will not be changed.", color = Color(0xFFB26A00), fontWeight = FontWeight.SemiBold)
                    duplicateMatches.forEach { Text("${it.name} · ${it.code}", color = MaterialTheme.colorScheme.primary) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = firstName.isNotBlank() && middleName.isNotBlank() && lastName.isNotBlank() && gender.isNotBlank() && preferredLanguage.isNotBlank() && (selectedCategories.isNotEmpty() || customCategories.isNotEmpty()), onClick = {
                if (duplicateMatches.isNotEmpty() && !duplicateWarning) duplicateWarning = true
                else onSave(firstName, middleName, lastName, phone, phone2, dob, gender, preferredLanguage, specialty, history, notes)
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
    onRegisterPatient: () -> Unit,
    onSave: (String, String, String, String, String, String, String) -> Unit
) {
    var patientQuery by remember { mutableStateOf("") }
    var selectedPatient by remember { mutableStateOf<Patient?>(null) }
    var showMatches by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var time by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.US).format(Date())) }
    var reason by remember { mutableStateOf("") }
    var performed by remember { mutableStateOf("") }
    var nextPlan by remember { mutableStateOf("") }

    val normalizedQuery = patientQuery.trim()
    val queryDigits = normalizedQuery.filter { it.isDigit() }
    val matchingPatients = remember(patients, normalizedQuery) {
        if (normalizedQuery.isBlank()) emptyList()
        else {
            val terms = normalizedQuery.split(Regex("\\s+")).filter { it.isNotBlank() }
            patients.filter { patient ->
                val nameMatch = terms.all { term ->
                    patient.name.split(Regex("\\s+")).any { part -> part.contains(term, ignoreCase = true) }
                }
                val codeMatch = patient.code.contains(normalizedQuery, ignoreCase = true)
                val phoneMatch = queryDigits.isNotEmpty() && listOf(patient.phone, patient.phone2).any { phone ->
                    phone.filter { it.isDigit() }.contains(queryDigits)
                }
                nameMatch || codeMatch || phoneMatch
            }.take(30)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s("addAppointment")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = if (selectedPatient != null) selectedPatient!!.name else patientQuery,
                    onValueChange = {
                        patientQuery = it
                        selectedPatient = null
                        showMatches = true
                    },
                    label = { Text(s("choosePatient")) },
                    placeholder = { Text(L("Type name, patient code or phone")) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search patients") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (selectedPatient != null) {
                    Text(
                        "Selected: ${selectedPatient!!.name} · ${selectedPatient!!.code}",
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = {
                        selectedPatient = null
                        patientQuery = ""
                        showMatches = false
                    }) { Text(L("Change patient")) }
                } else if (showMatches && normalizedQuery.isNotBlank()) {
                    if (matchingPatients.isEmpty()) {
                        Text(L("No matching patient found."), color = Color(0xFFB3261E))
                        TextButton(onClick = onRegisterPatient) { Text(L("＋ Register new patient")) }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 176.dp)
                                .verticalScroll(rememberScrollState())
                                .background(Color(0xFFF5F3F7), RoundedCornerShape(10.dp))
                                .padding(4.dp)
                        ) {
                            matchingPatients.forEach { patient ->
                                TextButton(
                                    onClick = {
                                        selectedPatient = patient
                                        patientQuery = patient.name
                                        showMatches = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(patient.name, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${patient.code}  ·  ${patient.phone}${if (patient.phone2.isNotBlank()) "  ·  ${patient.phone2}" else ""}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (patients.isEmpty()) {
                    Text(L("No patients registered yet."))
                    TextButton(onClick = onRegisterPatient) { Text(L("＋ Register new patient")) }
                }
                DatePickerField(label = s("date"), value = date, onValueChange = { date = it })
                TimePickerField(label = s("time"), value = time, onValueChange = { time = it })
                Field(s("reason"), reason) { reason = it }
                Field(L("Treatment performed today"), performed) { performed = it }
                Field(L("Plan for next appointment"), nextPlan) { nextPlan = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedPatient != null && date.isNotBlank() && time.isNotBlank(),
                onClick = {
                    selectedPatient?.let { patient ->
                        onSave(patient.name, patient.code, date, time, reason, performed, nextPlan)
                    }
                }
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
        Text("📅  ${L(label)}: $value")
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
                }) { Text(L("OK")) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(L("Cancel")) }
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
        Text("🕒  ${L(label)}: $value")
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
                }) { Text(L("OK")) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(L("Cancel")) }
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
        for (number in 1..999) {
            val candidate = "$letter${number.toString().padStart(3, '0')}"
            if (candidate !in existingCodes) return candidate
        }
    }
    throw IllegalStateException("Patient code range A001-Z999 is exhausted")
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
private fun CopyablePhone(number: String, label: String, textColor: Color = MaterialTheme.colorScheme.primary) {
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
            digitsForCarrier.startsWith("078") -> "Zain"
            else -> ""
        }
        val carrierColor = when (carrier) {
            "Korek" -> Color(0xFF477FB8)
            "Asiacell" -> Color(0xFFE56B70)
            "Zain" -> Color(0xFF00A651)
            else -> textColor
        }
        Column(Modifier.weight(1f)) {
            Text("${L(label)}: $number", color = textColor)
            if (carrier == "Zain") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.zain_iraq_logo),
                        contentDescription = "Zain Iraq",
                        modifier = Modifier.size(24.dp)
                    )
                    Text(L("Zain Iraq"), color = carrierColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            } else if (carrier.isNotBlank()) {
                Text(L(carrier), color = carrierColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
        IconButton(onClick = {
            val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            runCatching { context.startActivity(intent) }
        }) {
            Icon(Icons.Default.Call, contentDescription = "Open phone dialer", tint = MaterialTheme.colorScheme.secondary)
        }
        IconButton(onClick = {
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(L("Phone number"), number))
        }) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy phone number", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = {
            val digits = toIraqiWhatsAppNumber(number)
            if (digits.isNotBlank()) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits"))
                runCatching { context.startActivity(intent) }.onFailure {
                    android.widget.Toast.makeText(context, lStr("Could not open WhatsApp. Check the phone number and app installation."), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }) {
            Icon(Icons.Default.Chat, contentDescription = "Open WhatsApp chat", tint = Color(0xFF25D366))
        }
        IconButton(onClick = { openViberChat(context, number) }) {
            Text("V", color = Color(0xFF7360F2), fontWeight = FontWeight.ExtraBold)
        }
    }
}


private fun toIraqiWhatsAppNumber(value: String): String {
    val trimmed = value.trim()
    val digits = trimmed.filter { it.isDigit() }
    if (digits.isBlank()) return ""
    return when {
        trimmed.startsWith("+") -> digits
        digits.startsWith("00") -> digits.removePrefix("00")
        digits.startsWith("964") -> digits
        digits.startsWith("0") -> "964" + digits.drop(1)
        digits.startsWith("7") -> "964$digits"
        else -> digits
    }
}

private fun appointmentReminderMessage(name: String, date: String, time: String, language: String): String = when (language) {
    "Ku" -> "سڵاو $name، بیرخستنەوەیەکە بۆ وادەی ددانپزیشکیت لە $date کاتژمێر $time. تکایە ئاگادارمان بکەرەوە کە دەتوانیت بێیت یان نا. سوپاس."
    "Ar" -> "مرحباً $name، نود تذكيرك بموعدك لدى طبيب الأسنان بتاريخ $date الساعة $time. يرجى إبلاغنا إذا كنت تستطيع الحضور. شكراً لك."
    else -> "Hello $name, this is a reminder of your dental appointment on $date at $time. Please let us know if you can attend. Thank you!"
}

private fun openViberChat(context: android.content.Context, phone: String, message: String? = null) {
    val normalized = toIraqiWhatsAppNumber(phone)
    if (normalized.isBlank()) {
        android.widget.Toast.makeText(context, lStr("Patient phone number is missing or invalid."), android.widget.Toast.LENGTH_LONG).show()
        return
    }
    val international = "+$normalized"
    val chatIntent = Intent(Intent.ACTION_VIEW, Uri.parse("viber://chat?number=" + Uri.encode(international)))
    runCatching { context.startActivity(chatIntent) }.onFailure {
        if (!message.isNullOrBlank()) {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "$international\n$message")
            }
            runCatching { context.startActivity(Intent.createChooser(shareIntent, "Continue with Viber")) }.onFailure {
                android.widget.Toast.makeText(context, lStr("Viber is not available. Install Viber or check the phone number."), android.widget.Toast.LENGTH_LONG).show()
            }
        } else {
            android.widget.Toast.makeText(context, lStr("Viber could not open this number. Check that Viber is installed."), android.widget.Toast.LENGTH_LONG).show()
        }
    }
}

// Patient Editing APK release trigger: package version 2.3.3 / code 16.
