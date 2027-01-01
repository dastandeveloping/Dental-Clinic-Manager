package com.dastan.dentalclinics

import android.os.Bundle
import android.app.Activity
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
        PendingInviteBridge.setFromUriOrRaw(intent?.dataString)
        enableEdgeToEdge()
        setContent { ClinicApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PendingInviteBridge.setFromUriOrRaw(intent.dataString)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClinicAppContent(
    onLogout: () -> Unit,
    vm: ClinicViewModel = viewModel()
) {
    val context = LocalContext.current
    val dao by vm.daoFlow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val syncUi by vm.syncState.collectAsStateWithLifecycle()

    val language = ui.language
    CurrentAppLanguage.current = language
    fun changeAppLanguage(value: AppLanguage) = vm.setLanguage(value)
    val isDarkMode = ui.isDarkMode
    fun changeThemeMode(value: Boolean) = vm.setDarkMode(value)

    val clinicAccountSettings = remember { context.getSharedPreferences("clinic_accounts", android.content.Context.MODE_PRIVATE) }
    var showLanguageMenu by remember { mutableStateOf(false) }
    val screen = ui.currentScreen
    fun setScreen(next: String) = vm.navigate(next)
    var showPatientDialog by remember { mutableStateOf(false) }
    var showEditPatientDialog by remember { mutableStateOf(false) }
    var patientSaveError by remember { mutableStateOf<String?>(null) }
    var showAppointmentDialog by remember { mutableStateOf(false) }
    var editingAppointment by remember { mutableStateOf<Appointment?>(null) }
    var showTreatmentDialog by remember { mutableStateOf(false) }
    var showInvoiceDialog by remember { mutableStateOf(false) }
    var paymentInvoice by remember { mutableStateOf<Invoice?>(null) }
    var showInvoiceServiceDialog by remember { mutableStateOf(false) }
    var editingInvoiceService by remember { mutableStateOf<InvoiceService?>(null) }
    var invoicePdfTarget by remember { mutableStateOf<Invoice?>(null) }
    var invoicePdfStatus by remember { mutableStateOf<String?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showOwnerCreateClinicDialog by remember { mutableStateOf(false) }
    var ownerCreateResultMessage by remember { mutableStateOf<String?>(null) }
    val sessionVersion = ui.sessionVersion
    val showSwitchClinicDialog = ui.showSwitchClinicDialog
    val activeSession = remember(sessionVersion) { ActiveCloudSession.current }
    val activeClinicId = activeSession?.activeClinic?.id
    val selectedPatient = ui.selectedPatient

    // Silent scheduled Google Drive backup check (WhatsApp-style).
    // Runs only if this clinic already linked a Gmail, schedule is due, and Play Services
    // grants a token silently without interrupting the user with a popup.
    LaunchedEffect(activeClinicId, dao) {
        val clinicTitle = activeSession?.activeClinic?.name ?: "DentalClinic"
        val driveCfg = ClinicDriveBackupStore.load(context, activeClinicId, clinicTitle)
        if (!driveCfg.isConnected) return@LaunchedEffect
        if (!isDriveBackupDue(driveCfg.schedule, driveCfg.lastBackupAtMillis)) return@LaunchedEffect
        if (!isInternetConnected(context)) return@LaunchedEffect
        if (driveCfg.wifiOnly && !isWifiConnected(context)) return@LaunchedEffect
        val outcome = GoogleDriveAuthHelper.authorize(context, driveCfg.connectedEmail)
        if (outcome is DriveAuthOutcome.Authorized) {
            runCatching {
                GoogleDriveBackupClient.backUpClinicNow(
                    context = context,
                    accessToken = outcome.accessToken,
                    clinicId = activeClinicId,
                    clinicName = clinicTitle,
                    email = driveCfg.connectedEmail,
                    dao = dao,
                    onProgress = {}
                )
            }
        }
    }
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

    var pendingMediaCategory by remember { mutableStateOf(AttachmentCategory.PHOTO) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFilePath by remember { mutableStateOf<String?>(null) }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val patient = selectedPatient
        val uri = pendingCameraUri
        val filePath = pendingCameraFilePath
        pendingCameraUri = null
        pendingCameraFilePath = null
        if (success && patient != null && uri != null) {
            val category = pendingMediaCategory
            scope.launch {
                val dateLabel = todayIsoDate()
                val labelPrefix = if (category == AttachmentCategory.XRAY) "X-Ray" else "Photo"
                dao.addAttachment(
                    PatientAttachment(
                        patientCode = patient.code,
                        displayName = "$labelPrefix $dateLabel",
                        uri = uri.toString(),
                        mimeType = "image/jpeg",
                        category = category.storageKey,
                        capturedDate = dateLabel
                    )
                )
            }
        } else if (!filePath.isNullOrBlank()) {
            runCatching { java.io.File(filePath).delete() }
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
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Patient document"
                    val category = guessAttachmentCategory(name, mime)
                    val savedUri = if (mime.startsWith("image/", true)) {
                        withContext(Dispatchers.IO) {
                            copyImageToInternalStorage(context, uri, patient.code, mime, clinicId = activeClinicId)
                        } ?: uri
                    } else uri
                    dao.addAttachment(
                        PatientAttachment(
                            patientCode = patient.code,
                            displayName = name,
                            uri = savedUri.toString(),
                            mimeType = mime,
                            category = category.storageKey,
                            capturedDate = todayIsoDate()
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
        val chosenCategory = pendingMediaCategory
        if (patient != null && uris.isNotEmpty()) {
            scope.launch {
                uris.forEach { uri ->
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) { }
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    val rawName = uri.lastPathSegment?.substringAfterLast('/')
                        ?: if (chosenCategory == AttachmentCategory.XRAY) "X-Ray" else "Photo"
                    val savedUri = if (mime.startsWith("image/", true)) {
                        withContext(Dispatchers.IO) {
                            copyImageToInternalStorage(context, uri, patient.code, mime, clinicId = activeClinicId)
                        } ?: uri
                    } else uri
                    val resolvedCategory = if (mime.startsWith("video/", true)) {
                        AttachmentCategory.DOCUMENT
                    } else {
                        chosenCategory
                    }
                    dao.addAttachment(
                        PatientAttachment(
                            patientCode = patient.code,
                            displayName = rawName,
                            uri = savedUri.toString(),
                            mimeType = mime,
                            category = resolvedCategory.storageKey,
                            capturedDate = todayIsoDate()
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
                    val category = guessAttachmentCategory(file.displayName, file.mimeType)
                    val savedUri = if (file.mimeType.startsWith("image/", true)) {
                        withContext(Dispatchers.IO) {
                            copyImageToInternalStorage(context, file.uri, patient.code, file.mimeType, clinicId = activeClinicId)
                        } ?: file.uri
                    } else file.uri
                    dao.addAttachment(
                        PatientAttachment(
                            patientCode = patient.code,
                            displayName = file.displayName,
                            uri = savedUri.toString(),
                            mimeType = file.mimeType,
                            category = category.storageKey,
                            capturedDate = todayIsoDate()
                        )
                    )
                }
            }
        }
    }

    val patients by remember(dao) { dao.patients() }.collectAsState(initial = emptyList())
    val archivedPatients by remember(dao) { dao.archivedPatients() }.collectAsState(initial = emptyList())
    val appointments by remember(dao) { dao.appointments() }.collectAsState(initial = emptyList())
    val payments by remember(dao) { dao.payments() }.collectAsState(initial = emptyList())
    val invoices by remember(dao) { dao.invoices() }.collectAsState(initial = emptyList())
    val invoiceServices by remember(dao) { dao.invoiceServices() }.collectAsState(initial = emptyList())
    val invoiceLineItems by remember(dao) { dao.allInvoiceLineItems() }.collectAsState(initial = emptyList())
    val invoiceDiscounts by remember(dao) { dao.allInvoiceCurrencyDiscounts() }.collectAsState(initial = emptyList())
    val treatments by remember(dao) { dao.treatments() }.collectAsState(initial = emptyList())
    val patientAttachments by remember(dao) { dao.attachments() }.collectAsState(initial = emptyList())
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { destination: Uri? ->
        if (destination != null) {
            val clinicTitle = activeSession?.activeClinic?.name ?: "DentalClinic"
            vm.exportBackup(destination, clinicTitle, activeClinicId)
        }
    }
    val backupRestorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { source: Uri? ->
        if (source != null) {
            vm.loadBackupPreview(source)
        }
    }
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
            showOwnerCreateClinicDialog -> showOwnerCreateClinicDialog = false
            showSwitchClinicDialog -> vm.setShowSwitchClinicDialog(false)
            showPatientDialog -> showPatientDialog = false
            showEditPatientDialog -> showEditPatientDialog = false
            showAppointmentDialog -> showAppointmentDialog = false
            showInvoiceDialog -> showInvoiceDialog = false
            showInvoiceServiceDialog -> showInvoiceServiceDialog = false
            paymentInvoice != null -> paymentInvoice = null
            screen == "patientDetail" -> vm.closePatient()
            screen == "team" || screen == "backup" || screen == "reports" || screen == "settings" -> setScreen("more")
            screen != "home" -> setScreen("home")
            else -> showExitDialog = true
        }
    }

    val direction = if (language == AppLanguage.ENGLISH) LayoutDirection.Ltr else LayoutDirection.Rtl
    val strings: (String) -> String = { tr(language, it) }

    DentalClinicsTheme(darkTheme = isDarkMode) {
        CompositionLocalProvider(LocalLayoutDirection provides direction, LocalAppLanguage provides language) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BrandLogoBadge(size = 32.dp, cornerRadius = 9.dp)
                                Text(
                                    strings("app"),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            if (activeSession != null && activeSession.clinics.size > 1) {
                                IconButton(
                                    onClick = { vm.setShowSwitchClinicDialog(true) },
                                    modifier = Modifier.testTag("topbar_switch_clinic_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SwapHoriz,
                                        contentDescription = L("Switch clinic"),
                                        tint = Color.White
                                    )
                                }
                            }
                            IconButton(onClick = { changeThemeMode(!isDarkMode) }) {
                                Icon(
                                    imageVector = if (isDarkMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = if (isDarkMode) L("Light mode") else L("Dark mode"),
                                    tint = Color.White
                                )
                            }
                            Box {
                                IconButton(onClick = { showLanguageMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = L("Language"),
                                        tint = Color.White
                                    )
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
                                            text = {
                                                Text(
                                                    label,
                                                    fontWeight = if (language == choice) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                changeAppLanguage(choice)
                                                showLanguageMenu = false
                                            },
                                            leadingIcon = {
                                                if (language == choice) {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.secondary
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = onLogout) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                                    contentDescription = L("Sign out"),
                                    tint = Color.White
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = ClinicNavy,
                            titleContentColor = Color.White,
                            actionIconContentColor = Color.White
                        )
                    )
                },
                bottomBar = {
                    if (screen !in setOf("calculator", "currencyConverter", "clinicSetup")) {
                        Column {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                listOf(
                                    Triple("home", "Home", Icons.Filled.Home to Icons.Outlined.Home),
                                    Triple("patients", "Patients", Icons.Filled.People to Icons.Outlined.People),
                                    Triple("appointments", "Appointments", Icons.Filled.CalendarMonth to Icons.Outlined.CalendarMonth),
                                    Triple("more", "More", Icons.Filled.GridView to Icons.Outlined.GridView)
                                ).forEach { (route, label, icons) ->
                                    val selected = screen == route ||
                                        (route == "more" && screen in setOf("team", "payments", "media", "reports", "backup", "settings", "clinicAccounts", "servicePrices", "supplies"))
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { setScreen(route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) icons.first else icons.second,
                                                contentDescription = L(label)
                                            )
                                        },
                                        label = {
                                            Text(
                                                L(label),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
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
                            onComplete = { setScreen("home") }
                        )
                        "clinicAccounts" -> ClinicAccountsPage(
                            prefs = clinicAccountSettings,
                            sessionVersion = sessionVersion,
                            onSessionChanged = { vm.bumpSessionVersion() },
                            onOpenTeam = { setScreen("team") }
                        )
                        "home" -> Dashboard(
                            strings = strings,
                            patientsCount = patients.size,
                            appointmentsCount = appointments.size,
                            activeClinic = activeSession?.activeClinic,
                            canSwitchClinic = (activeSession?.clinics?.size ?: 0) > 1,
                            onSwitchClinic = {
                                if ((activeSession?.clinics?.size ?: 0) > 1) {
                                    vm.setShowSwitchClinicDialog(true)
                                } else {
                                    setScreen("team")
                                }
                            },
                            onOpenTeam = { setScreen("team") },
                            onOpenBackup = { setScreen("backup") },
                            onPatients = { setScreen("patients") },
                            onAppointments = { setScreen("appointments") },
                            onAddPatient = { showPatientDialog = true },
                            onAddAppointment = { showAppointmentDialog = true }
                        )
                        "team" -> ClinicTeamScreen(
                            sessionVersion = sessionVersion,
                            onSessionChanged = { vm.bumpSessionVersion() },
                            onBack = { setScreen("more") }
                        )
                        "backup" -> ClinicBackupScreen(
                            clinicId = activeClinicId,
                            clinicName = activeSession?.activeClinic?.name ?: "DentalClinic",
                            dao = dao,
                            totalMediaCount = patientAttachments.size,
                            patientsCount = patients.size + archivedPatients.size,
                            appointmentsCount = appointments.size,
                            invoicesCount = invoices.size,
                            paymentsCount = payments.size,
                            lastBackupAt = remember(ui.backupVersion, activeClinicId) { ClinicBackupManager.getLastBackupStamp(context, activeClinicId) },
                            lastSyncAt = syncUi.lastSyncAt,
                            busy = ui.backupBusy,
                            statusMessage = ui.backupStatus,
                            statusIsError = ui.backupIsError,
                            restorePreview = ui.backupRestorePreview,
                            onExportBackup = {
                                val clinicTitle = activeSession?.activeClinic?.name ?: "DentalClinic"
                                backupExportLauncher.launch(ClinicBackupManager.suggestedFileName(clinicTitle))
                            },
                            onPickRestoreFile = {
                                backupRestorePicker.launch(arrayOf("application/json", "text/*", "*/*"))
                            },
                            onConfirmRestore = { preview -> vm.confirmRestoreBackup(preview) },
                            onDismissRestore = { vm.dismissRestorePreview() },
                            onDriveDataChanged = { vm.markLocalDataChanged() },
                            onOpenMediaExport = { setScreen("media") },
                            onBack = { setScreen("more") }
                        )
                        "reports" -> ClinicReportsScreen(
                            clinicName = activeSession?.activeClinic?.name ?: "DentalClinics",
                            patients = patients,
                            archivedPatientsCount = archivedPatients.size,
                            appointments = appointments,
                            invoices = invoices,
                            invoiceLineItems = invoiceLineItems,
                            invoiceDiscounts = invoiceDiscounts,
                            payments = payments,
                            onBack = { setScreen("more") }
                        )
                        "settings" -> ClinicSettingsScreen(
                            isDarkMode = isDarkMode,
                            language = language,
                            activeClinic = activeSession?.activeClinic,
                            lastBackupAt = remember(ui.backupVersion, activeClinicId) { ClinicBackupManager.getLastBackupStamp(context, activeClinicId) },
                            lastSyncAt = syncUi.lastSyncAt,
                            onToggleDarkMode = { changeThemeMode(it) },
                            onChangeLanguage = { changeAppLanguage(it) },
                            onOpenBackup = { setScreen("backup") },
                            onOpenTeam = { setScreen("team") },
                            onOpenClinicAccounts = { setScreen("clinicAccounts") },
                            onBack = { setScreen("more") }
                        )
                        "patients" -> PatientPage(
                            strings = strings,
                            patients = patients,
                            archivedPatients = archivedPatients,
                            onAdd = { showPatientDialog = true },
                            onImport = { patientJsonPicker.launch(arrayOf("application/json", "text/*", "*/*")) },
                            onArchive = { p -> scope.launch { dao.archivePatient(p.id); vm.markLocalDataChanged() } },
                            onRestore = { p -> scope.launch { dao.restorePatient(p.id); vm.markLocalDataChanged() } },
                            onOpen = { vm.openPatient(it) }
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
                                onBack = { vm.closePatient() },
                                onEditPatient = { showEditPatientDialog = true },
                                onCreateInvoice = { showInvoiceDialog = true },
                                onRecordInvoicePayment = { paymentInvoice = it },
                                onToggleInvoiceLock = { item -> scope.launch { dao.setInvoiceLocked(item.id, !item.locked) } },
                                onExportInvoicePdf = { item ->
                                    invoicePdfTarget = item
                                    invoicePdfLauncher.launch("${item.invoiceNumber}.pdf")
                                },
                                onOpenOdontogram = { setScreen("odontogram") },
                                onTakeCamera = { category ->
                                    pendingMediaCategory = category
                                    val (file, uri) = createCameraCaptureTarget(context, patient.code, clinicId = activeClinicId)
                                    pendingCameraFilePath = file.absolutePath
                                    pendingCameraUri = uri
                                    runCatching { cameraCaptureLauncher.launch(uri) }
                                        .onFailure {
                                            pendingCameraUri = null
                                            pendingCameraFilePath = null
                                            runCatching { file.delete() }
                                        }
                                },
                                onPickImages = { category ->
                                    pendingMediaCategory = category
                                    galleryAlbumPicker.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                                onAddAttachment = { attachmentPicker.launch(arrayOf("application/pdf", "image/*", "*/*")) },
                                onAddFolder = { patientFolderPicker.launch(null) },
                                onOpenAttachment = { attachment ->
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(Uri.parse(attachment.uri), attachment.mimeType)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                                onUpdateAttachment = { updated ->
                                    scope.launch { dao.updateAttachment(updated) }
                                },
                                onDeleteAttachment = { target ->
                                    scope.launch {
                                        dao.deleteAttachment(target.id)
                                        withContext(Dispatchers.IO) {
                                            deleteInternalMediaFileIfOwned(context, target.uri)
                                        }
                                    }
                                }
                            )
                            }
                        }
                        "odontogram" -> selectedPatient?.let { patient ->
                            OdontogramPage(
                                patient = patient,
                                entries = remember(dao, patient.code) { dao.odontogram(patient.code) }.collectAsState(initial = emptyList()).value,
                                onBack = { setScreen("patientDetail") },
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
                            onComplete = { scope.launch { dao.updateAppointmentStatus(it.id, "Completed"); vm.markLocalDataChanged() } },
                            onToggleSeen = { item -> scope.launch { dao.updateAppointmentSeen(item.id, !item.seen) } },
                            onToggleReminderPaid = { item -> scope.launch { dao.updateAppointmentReminderPaid(item.id, !item.reminderPaid) } },
                            onDelete = { scope.launch { dao.deleteAppointment(it.id); vm.markLocalDataChanged() } },
                            onEdit = { editingAppointment = it },
                            onOpenPatient = { code ->
                                patients.firstOrNull { it.code == code }?.let { patient ->
                                    vm.openPatient(patient)
                                }
                            }
                        )
                        "more" -> MorePage(
                            activeClinic = activeSession?.activeClinic,
                            isOwner = activeSession?.isOwner == true,
                            allClinics = activeSession?.clinics.orEmpty(),
                            syncUi = syncUi,
                            syncEnabled = activeSession != null && activeSession.activeClinic != null && !activeSession.isReadOnly,
                            onAddClinic = { showOwnerCreateClinicDialog = true },
                            onSwitchClinic = {
                                if ((activeSession?.clinics?.size ?: 0) > 1) {
                                    vm.setShowSwitchClinicDialog(true)
                                } else {
                                    setScreen("team")
                                }
                            },
                            onSyncPatients = { vm.syncNow() },
                            onTeam = { setScreen("team") },
                            onBackup = { setScreen("backup") },
                            onReports = { setScreen("reports") },
                            onSettings = { setScreen("settings") },
                            onPayments = { setScreen("payments") },
                            onMediaExport = { setScreen("media") },
                            onServicePrices = { setScreen("servicePrices") },
                            onCalculator = { setScreen("calculator") },
                            onCurrencyConverter = { setScreen("currencyConverter") },
                            onClinicAccounts = { setScreen("clinicAccounts") }
                        )
                        "supplies" -> ClinicSuppliesPage(
                            items = dao.clinicSupplies().collectAsState(initial = emptyList()).value,
                            onSave = { item -> dao.saveClinicSupply(item); vm.markLocalDataChanged() },
                            onDelete = { item -> dao.deleteClinicSupply(item.id); vm.markLocalDataChanged() }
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

    if (showSwitchClinicDialog && activeSession != null) {
        ClinicSwitcherDialog(
            clinics = activeSession.clinics,
            activeClinicId = activeSession.activeClinic?.id.orEmpty(),
            onDismiss = { vm.setShowSwitchClinicDialog(false) },
            onAddClinic = if (activeSession.isOwner) {
                {
                    vm.setShowSwitchClinicDialog(false)
                    showOwnerCreateClinicDialog = true
                }
            } else null,
            onSelect = { chosen ->
                persistActiveClinicSelection(context, chosen.id)
                vm.setShowSwitchClinicDialog(false)
                vm.bumpSessionVersion()
            }
        )
    }

    if (showOwnerCreateClinicDialog && activeSession?.isOwner == true) {
        OwnerCreateClinicDialog(
            session = activeSession,
            onDismiss = { showOwnerCreateClinicDialog = false },
            onCreated = { created ->
                showOwnerCreateClinicDialog = false
                vm.bumpSessionVersion()
                ownerCreateResultMessage = buildString {
                    append("${created.clinic.name} — ${lStr("Clinic created.")}")
                    if (created.inviteSent) {
                        append("\n${lStr("Manager invitation sent.")}")
                    } else if (created.note.isNotBlank()) {
                        append("\n${created.note}")
                    }
                }
            }
        )
    }

    ownerCreateResultMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { ownerCreateResultMessage = null },
            title = { Text(L("Clinic Created")) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { ownerCreateResultMessage = null }) { Text(L("Done")) }
            },
            dismissButton = {
                TextButton(onClick = {
                    ownerCreateResultMessage = null
                    setScreen("clinicAccounts")
                }) { Text(L("Manage Clinics")) }
            }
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
                    vm.markLocalDataChanged()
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
                        val updatedPatient = patient.copy(
                            name = updatedName,
                            phone = phone.trim(),
                            phone2 = phone2.trim(),
                            dateOfBirth = dob.trim(),
                            age = calculateAge(dob),
                            gender = gender,
                            preferredLanguage = preferredLanguage,
                            specialty = specialty,
                            medicalHistory = history.trim(),
                            notes = notes.trim()
                        )
                        dao.updatePatient(updatedPatient)
                        dao.updatePatientNameReferences(patient.code, patient.name, updatedName)
                        vm.updateSelectedPatient(updatedPatient)
                        vm.markLocalDataChanged()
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

    editingAppointment?.let { appointment ->
        EditAppointmentDateTimeDialog(
            appointment = appointment,
            onDismiss = { editingAppointment = null },
            onSave = { date, time ->
                scope.launch {
                    dao.updateAppointmentDateTime(appointment.id, date, time)
                    vm.markLocalDataChanged()
                }
                editingAppointment = null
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
                setScreen("patients")
                showPatientDialog = true
            }
        ) { name, code, date, time, reason, performed, nextPlan ->
            scope.launch {
                dao.addAppointment(Appointment(patientName = name, patientCode = code, date = date, time = time, reason = reason, performedToday = performed, nextVisitPlan = nextPlan))
                vm.markLocalDataChanged()
            }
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
                    vm.markLocalDataChanged()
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
                vm.markLocalDataChanged()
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
private fun MorePage(
    activeClinic: AuthorizedClinic?,
    isOwner: Boolean,
    allClinics: List<AuthorizedClinic>,
    syncUi: SyncUiState,
    syncEnabled: Boolean,
    onAddClinic: () -> Unit,
    onSwitchClinic: () -> Unit,
    onSyncPatients: () -> Unit,
    onTeam: () -> Unit,
    onBackup: () -> Unit,
    onReports: () -> Unit,
    onSettings: () -> Unit,
    onPayments: () -> Unit,
    onMediaExport: () -> Unit,
    onServicePrices: () -> Unit,
    onCalculator: () -> Unit,
    onCurrencyConverter: () -> Unit,
    onClinicAccounts: () -> Unit
) {
    val syncBusy = syncUi.status is SyncStatus.Syncing
    val lastSyncAt = syncUi.lastSyncAt
    val syncMessage = when (val st = syncUi.status) {
        is SyncStatus.Synced -> st.message
        is SyncStatus.Error -> st.message
        is SyncStatus.PendingOffline -> "${st.pendingChanges} ${L("pending changes queued — will auto-sync when online.")}"
        SyncStatus.Syncing -> L("Syncing records with cloud...")
        SyncStatus.Idle -> if (syncUi.pendingChanges > 0) "${syncUi.pendingChanges} ${L("local changes ready to sync.")}" else null
    }
    val syncIsError = syncUi.status is SyncStatus.Error

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            L("More"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold
        )
        Text(
            L("Clinic tools and management"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))

        // Platform Owner card to add/switch clinics or manage customer buyers
        if (isOwner) {
            OwnerDashboardClinicsCard(
                clinics = allClinics,
                onAddClinic = onAddClinic,
                onManageClinics = onClinicAccounts,
                onSwitchClinic = if (allClinics.size > 1) onSwitchClinic else null
            )
        }

        // Cloud Sync & Backup card moved from Dashboard into More
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ClinicTeal.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (syncMessage != null && !syncIsError) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync,
                            contentDescription = null,
                            tint = ClinicTeal,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            L("Cloud Sync"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            buildString {
                                append(activeClinic?.name ?: L("Offline local workspace"))
                                if (!lastSyncAt.isNullOrBlank()) append(" · $lastSyncAt")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = onSyncPatients,
                        enabled = syncEnabled && !syncBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        if (syncBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else {
                            Text(L("Sync All"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                OutlinedButton(
                    onClick = onBackup,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L("Backup to Google Drive"), maxLines = 1)
                }
                syncMessage?.let { msg ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (syncIsError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (syncIsError) MaterialTheme.colorScheme.error else ClinicTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (syncIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        ActionCard(L("Backup & Restore (Google Drive)"), onBackup, Icons.Outlined.Backup, ClinicTeal)
        ActionCard(L("Clinic Reports & Analytics"), onReports, Icons.Outlined.Analytics, Color(0xFF16A34A))
        ActionCard(L("Team & Invitations"), onTeam, Icons.Outlined.Groups, Color(0xFF2563EB))
        ActionCard(L("Payments · read only"), onPayments, Icons.Outlined.Payments, Color(0xFF0D9488))
        ActionCard(L("Clinic Supplies & Inventory"), onSupplies, Icons.Outlined.Inventory2, Color(0xFF0F766E))\n        ActionCard(L("Service price list"), onServicePrices, Icons.Outlined.ReceiptLong, Color(0xFF4F46E5))
        ActionCard(L("Calculator"), onCalculator, Icons.Outlined.Calculate, Color(0xFF7C3AED))
        ActionCard(L("Currency converter"), onCurrencyConverter, Icons.Outlined.CurrencyExchange, Color(0xFFD97706))
        ActionCard(L("Patient Media Export"), onMediaExport, Icons.Outlined.PermMedia, Color(0xFF0891B2))
        ActionCard(L("Settings & Preferences"), onSettings, Icons.Outlined.Settings, Color(0xFF475569))
        ActionCard(L("Clinic accounts & profiles"), onClinicAccounts, Icons.Outlined.ManageAccounts, ClinicNavy)
        Spacer(Modifier.height(8.dp))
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
        title = { Text(L(if (initial == null) "Add service" else "Edit service")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Field(L("Service name"), name) { name = it }
                Field(L("Standard price"), price) { price = it }
                var currencyExpanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { currencyExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(L(if (currency == "USD") "USD · US Dollar ($)" else "IQD · Iraqi Dinar (د.ع)"))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard(
    strings: (String) -> String,
    patientsCount: Int,
    appointmentsCount: Int,
    activeClinic: AuthorizedClinic?,
    canSwitchClinic: Boolean,
    onSwitchClinic: () -> Unit,
    onOpenTeam: () -> Unit,
    onOpenBackup: () -> Unit,
    onPatients: () -> Unit,
    onAppointments: () -> Unit,
    onAddPatient: () -> Unit,
    onAddAppointment: () -> Unit
) {
    val todayLabel = remember {
        SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    L("Welcome back"),
                    color = MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    activeClinic?.name?.ifBlank { strings("home") } ?: strings("home"),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    localizeMonthYear(todayLabel, LocalAppLanguage.current),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            BrandLogoBadge(size = 52.dp, cornerRadius = 15.dp, showBorder = false)
        }

        // Modern gradient hero overview banner with active clinic pill + embedded glass stat tiles
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(clinicHeroGradient())
        ) {
            Box(
                modifier = Modifier
                    .size(130.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 34.dp, y = (-34).dp)
                    .clip(CircleShape)
                    .background(ClinicTealLight.copy(alpha = 0.16f))
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (activeClinic != null) {
                    Surface(
                        onClick = onSwitchClinic,
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.minimumInteractiveComponentSize().heightIn(min = 36.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Business,
                                contentDescription = null,
                                tint = ClinicTealLight,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "${activeClinic.name} · ${activeClinic.role}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 200.dp)
                            )
                            if (canSwitchClinic) {
                                Icon(
                                    Icons.Outlined.SwapHoriz,
                                    contentDescription = L("Switch clinic"),
                                    tint = ClinicTealLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    L("Switch"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClinicTealLight,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            L("CLINIC OVERVIEW"),
                            color = ClinicTealLight,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            L("Your clinic at a glance"),
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            L("Keep patient care and today's schedule organised."),
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.MedicalServices,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HeroStatTile(L("Patients"), patientsCount.toString(), Icons.Outlined.People, Modifier.weight(1f))
                    HeroStatTile(L("Appointments"), appointmentsCount.toString(), Icons.Outlined.CalendarMonth, Modifier.weight(1f))
                }
            }
        }

        // Retained-data read-only warning banner when clinic plan/trial has expired
        if (activeClinic != null && isAccessReadOnly(activeClinic.effectiveAccess())) {
            ClinicDataRetainedBanner(
                clinic = activeClinic,
                onOpenBackup = onOpenBackup
            )
        }

        Text(
            L("Quick actions"),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleMedium
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onAddPatient,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    Icons.Filled.PersonAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(L("Patient"), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            FilledTonalButton(
                onClick = onAddAppointment,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Icon(
                    Icons.Outlined.EventAvailable,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(L("Appointment"), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }

        Text(
            L("Clinic workspace"),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleMedium
        )
        ActionCard(L("View patients"), onPatients, Icons.Outlined.People, ClinicNavy)
        ActionCard(L("View appointments"), onAppointments, Icons.Outlined.CalendarMonth, ClinicTeal)
        ActionCard(L("Team & Invitations"), onOpenTeam, Icons.Outlined.Groups, Color(0xFF2563EB))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun HeroStatTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(
                    value,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold
            )
            Text(
                L(label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ActionCard(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PatientPage(
    strings: (String) -> String,
    patients: List<Patient>,
    archivedPatients: List<Patient>,
    onAdd: () -> Unit,
    onImport: () -> Unit,
    onArchive: (Patient) -> Unit,
    onRestore: (Patient) -> Unit,
    onOpen: (Patient) -> Unit
) {
    val context = LocalContext.current
    val categories = listOf("General Dentistry", "Orthodontics", "Implants", "Endodontics", "Restorative", "Crowns & Bridges", "Periodontal", "Pediatric", "Cosmetic")
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var sortMode by remember { mutableStateOf("code_asc") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    val sourceList = if (showArchived) archivedPatients else patients
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeader(strings("patients"), strings("addPatient"), onAdd)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !showArchived,
                onClick = { showArchived = false },
                label = { Text("${L("Active")} (${patients.size})") }
            )
            FilterChip(
                selected = showArchived,
                onClick = { showArchived = true },
                label = { Text("${L("Archived")} (${archivedPatients.size})") }
            )
            Spacer(Modifier.weight(1f))
            Box {
                OutlinedButton(onClick = { sortMenuExpanded = true }) {
                    Text(L("Sort"))
                }
                DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                    DropdownMenuItem(text = { Text(L("A to Z")) }, onClick = { sortMode = "name_asc"; sortMenuExpanded = false })
                    DropdownMenuItem(text = { Text(L("Z to A")) }, onClick = { sortMode = "name_desc"; sortMenuExpanded = false })
                    DropdownMenuItem(text = { Text(L("Code Ascending")) }, onClick = { sortMode = "code_asc"; sortMenuExpanded = false })
                    DropdownMenuItem(text = { Text(L("Code Descending")) }, onClick = { sortMode = "code_desc"; sortMenuExpanded = false })
                    DropdownMenuItem(text = { Text(L("Date Modified")) }, onClick = { sortMode = "modified"; sortMenuExpanded = false })
                }
            }
        }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(L("Import Patient Data (JSON)"))
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, placeholder = { Text(L("Search patients")) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") }
        )
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + categories) { category ->
                FilterChip(selected = selectedCategory == category, onClick = { selectedCategory = category }, label = { Text(L(category)) })
            }
        }
        val filtered = sourceList.filter { patient ->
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
        if (filtered.isEmpty()) EmptyMessage(if (showArchived) L("No archived patients") else if (patients.isEmpty()) strings("emptyPatients") else L("No matching patients"))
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
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "WhatsApp", tint = MaterialTheme.colorScheme.secondary)
                        }
                        IconButton(onClick = {
                            if (showArchived) onRestore(patient) else onArchive(patient)
                        }) {
                            Icon(
                                imageVector = if (showArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                contentDescription = if (showArchived) L("Restore patient") else L("Archive patient"),
                                tint = if (showArchived) ClinicTeal else MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
    onTakeCamera: (AttachmentCategory) -> Unit,
    onPickImages: (AttachmentCategory) -> Unit,
    onAddAttachment: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenAttachment: (PatientAttachment) -> Unit,
    onUpdateAttachment: (PatientAttachment) -> Unit,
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
                Text(L("Dental Chart"))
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
        item { ProfileSection("X-Rays, Photos & Documents (${attachments.size})") {
            PatientMediaSection(
                patientCode = patient.code,
                attachments = attachments,
                onTakeCamera = onTakeCamera,
                onPickImages = onPickImages,
                onPickDocuments = onAddAttachment,
                onPickFolder = onAddFolder,
                onOpenDocumentExternal = onOpenAttachment,
                onUpdateAttachment = onUpdateAttachment,
                onDeleteAttachment = onDeleteAttachment
            )
        } }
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
    onEdit: (Appointment) -> Unit,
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
                Text(if (selectedDate == today) L("Today") else selectedDate,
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
                SimpleDateFormat("MMMM yyyy", Locale.US).format(monthCalendar.time)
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
                            onDelete, onEdit, onOpenPatient, { item ->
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
                                    onDelete, onEdit, onOpenPatient, { item ->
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
                            onDelete, onEdit, onOpenPatient, { item ->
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
                                    onDelete, onEdit, { code ->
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
    onEdit: (Appointment) -> Unit,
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
                TextButton(onClick = { onEdit(appointment) }) { Text(L("Edit")) }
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
                                }) { Text(L(if (line.discountType == "PERCENT") "Percent %" else if (line.discountType == "FIXED") "Fixed amount" else "No discount")) }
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
    Text(L(action), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun EmptyMessage(message: String) {
    Text(L(message), color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(vertical = 12.dp))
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
            }) { Text(if (duplicateWarning) L("Continue registration") else s("save")) }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditAppointmentDateTimeDialog(
    appointment: Appointment,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var date by remember(appointment.id) { mutableStateOf(appointment.date) }
    var time by remember(appointment.id) { mutableStateOf(appointment.time) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L("Edit appointment date and time")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appointment.patientName, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                DatePickerField(label = L("Date"), value = date, onValueChange = { date = it })
                TimePickerField(label = L("Time"), value = time, onValueChange = { time = it })
            }
        },
        confirmButton = {
            TextButton(enabled = date.isNotBlank() && time.isNotBlank(), onClick = { onSave(date, time) }) { Text(L("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } }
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
internal fun Field(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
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
            clipboard.setPrimaryClip(ClipData.newPlainText(lStr("Phone number"), number))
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
            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Open WhatsApp chat", tint = Color(0xFF25D366))
        }
        IconButton(onClick = { openViberChat(context, number) }) {
            Text("V", color = Color(0xFF7360F2), fontWeight = FontWeight.ExtraBold)
        }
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
