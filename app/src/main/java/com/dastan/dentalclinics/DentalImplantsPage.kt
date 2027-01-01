package com.dastan.dentalclinics

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DentalImplantsPage(
    patients: List<Patient>,
    dao: ClinicDao,
    attachments: List<PatientAttachment>,
    onBack: () -> Unit,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cases by remember(dao) { dao.allImplantCases() }.collectAsState(initial = emptyList())
    var selectedPatient by remember { mutableStateOf<Patient?>(null) }
    var showNewCase by remember { mutableStateOf(false) }
    var implantSystem by remember { mutableStateOf("") }
    var implantModel by remember { mutableStateOf("") }
    var site by remember { mutableStateOf("") }
    var diameter by remember { mutableStateOf("") }
    var length by remember { mutableStateOf("") }
    var surgeryDate by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var notes by remember { mutableStateOf("") }
    var stageForCase by remember { mutableStateOf<ImplantCase?>(null) }
    var stageName by remember { mutableStateOf("Planned") }
    var stageDate by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var stageNotes by remember { mutableStateOf("") }
    var picturePatient by remember { mutableStateOf<Patient?>(null) }
    val picturePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        val patient = picturePatient
        if (patient != null) scope.launch {
            uris.forEach { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                dao.addAttachment(PatientAttachment(
                    patientCode = patient.code,
                    displayName = "Implant photo ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}",
                    uri = uri.toString(),
                    mimeType = context.contentResolver.getType(uri) ?: "image/*",
                    category = "IMPLANT",
                    capturedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                ))
            }
            onChanged()
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Dental Implants", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onBack) { Text("Back") }
        }
        Text("Patients in the Implants category are listed automatically. Existing patient profiles are reused.")
        if (patients.isEmpty()) {
            Text("No active patients are currently categorized as Implants.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(patients, key = { it.code }) { patient ->
                    val patientCases = cases.filter { it.patientCode == patient.code }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${patient.name} · ${patient.code}", style = MaterialTheme.typography.titleMedium)
                            Text("Implant cases: ${patientCases.size}")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    selectedPatient = patient
                                    implantSystem = ""; implantModel = ""; site = ""; diameter = ""; length = ""
                                    surgeryDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                    notes = ""; showNewCase = true
                                }) { Text("Add implant") }
                                OutlinedButton(onClick = { picturePatient = patient; picturePicker.launch(arrayOf("image/*")) }) { Text("Add pictures") }
                            }
                            val patientPhotos = attachments.filter { it.patientCode == patient.code && (it.category.equals("IMPLANT", true) || it.category.equals("PHOTO", true)) }
                            if (patientPhotos.isNotEmpty()) Text("Patient pictures: ${patientPhotos.size}")
                            patientCases.forEach { item ->
                                HorizontalDivider()
                                Text("${item.toothSite.ifBlank { "Site not specified" }} · ${item.implantSystem} ${item.implantModel}", style = MaterialTheme.typography.titleSmall)
                                Text("Size: Ø ${item.diameterMm.ifBlank { "—" }} mm × ${item.lengthMm.ifBlank { "—" }} mm")
                                Text("Placement date: ${item.placementDate}")
                                if (item.notes.isNotBlank()) Text(item.notes)
                                TextButton(onClick = {
                                    stageForCase = item
                                    stageName = "Planned"
                                    stageDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                    stageNotes = ""
                                }) { Text("Add treatment stage") }
                                val stageList by remember(dao, item.id) { dao.implantStages(item.id) }.collectAsState(initial = emptyList())
                                stageList.forEach { st ->
                                    Text("• ${st.stage} — ${st.stageDate}${if (st.notes.isBlank()) "" else " · ${st.notes}"}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showNewCase && selectedPatient != null) {
        AlertDialog(
            onDismissRequest = { showNewCase = false },
            title = { Text("New implant case · ${selectedPatient!!.code}") },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedTextField(implantSystem, { implantSystem = it }, label = { Text("Implant system / manufacturer") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(implantModel, { implantModel = it }, label = { Text("Implant model") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(site, { site = it }, label = { Text("Tooth / site (FDI)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(diameter, { diameter = it }, label = { Text("Diameter (mm)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(length, { length = it }, label = { Text("Length (mm)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(surgeryDate, { surgeryDate = it }, label = { Text("Placement date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(notes, { notes = it }, label = { Text("Clinical notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                }
            },
            confirmButton = {
                TextButton(enabled = implantSystem.isNotBlank() && site.isNotBlank() && surgeryDate.isNotBlank(), onClick = {
                    val patient = selectedPatient!!
                    scope.launch {
                        dao.addImplantCase(ImplantCase(patientCode = patient.code, implantSystem = implantSystem.trim(), implantModel = implantModel.trim(), toothSite = site.trim(), diameterMm = diameter.trim(), lengthMm = length.trim(), placementDate = surgeryDate.trim(), notes = notes.trim()))
                        onChanged()
                        showNewCase = false
                    }
                }) { Text("Save case") }
            },
            dismissButton = { TextButton(onClick = { showNewCase = false }) { Text("Cancel") } }
        )
    }
    if (stageForCase != null) {
        val stageOptions = listOf("Planned", "Implant placed / surgery completed", "Healing / osseointegration", "Abutment placement", "Final restoration", "Completed")
        AlertDialog(
            onDismissRequest = { stageForCase = null },
            title = { Text("Record treatment stage") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    var expanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                        OutlinedTextField(stageName, {}, readOnly = true, label = { Text("Stage") }, modifier = Modifier.menuAnchor().fillMaxWidth())
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            stageOptions.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { stageName = option; expanded = false }) }
                        }
                    }
                    OutlinedTextField(stageDate, { stageDate = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(stageNotes, { stageNotes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                }
            },
            confirmButton = {
                TextButton(enabled = stageDate.isNotBlank(), onClick = {
                    val target = stageForCase!!
                    scope.launch {
                        dao.addImplantStage(ImplantStage(implantCaseId = target.id, stage = stageName, stageDate = stageDate.trim(), notes = stageNotes.trim()))
                        onChanged()
                        stageForCase = null
                    }
                }) { Text("Save stage") }
            },
            dismissButton = { TextButton(onClick = { stageForCase = null }) { Text("Cancel") } }
        )
    }
}
