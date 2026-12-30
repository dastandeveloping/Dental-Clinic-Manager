package com.dastan.dentalclinics

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val galleryLayouts = listOf("GRID" to "Grid", "COMPACT" to "Compact grid", "MASONRY" to "Masonry", "FILMSTRIP" to "Filmstrip", "LARGE" to "Large cards", "COMPARE" to "Side-by-side")
private val gallerySorts = listOf("NEWEST" to "Newest first", "OLDEST" to "Oldest first", "NAME" to "Name A–Z", "TYPE" to "Treatment type", "STAGE" to "Treatment stage")

@Composable
internal fun PatientGallery(patientCode: String, attachments: List<PatientAttachment>, dao: ClinicDao,
    onAddDocuments: () -> Unit, onAddPhotos: () -> Unit, onAddFolder: () -> Unit,
    onOpenDocument: (PatientAttachment) -> Unit, onDeleteOriginal: (PatientAttachment) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("patient_gallery_preferences", Context.MODE_PRIVATE) }
    val collections by dao.patientGalleryCollections(patientCode).collectAsState(initial = emptyList())
    var collectionId by remember(patientCode) { mutableIntStateOf(0) }
    val idsFlow = remember(collectionId) { if (collectionId == 0) flowOf(emptyList()) else dao.galleryAttachmentIds(collectionId) }
    val linkedIds by idsFlow.collectAsState(initial = emptyList())
    val prefKey = "gallery_${patientCode}_${if (collectionId == 0) "main" else collectionId}"
    var layout by remember(prefKey) { mutableStateOf(prefs.getString("${prefKey}_layout", "GRID") ?: "GRID") }
    var mode by remember(prefKey) { mutableStateOf(prefs.getString("${prefKey}_mode", "PHOTOS") ?: "PHOTOS") }
    var sort by remember(prefKey) { mutableStateOf(prefs.getString("${prefKey}_sort", "NEWEST") ?: "NEWEST") }
    var selected by remember(patientCode) { mutableStateOf(setOf<Int>()) }
    var layoutMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var collectionMenu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var collectionName by remember { mutableStateOf("") }
    var viewerIndex by remember { mutableIntStateOf(-1) }
    var editing by remember { mutableStateOf<PatientAttachment?>(null) }
    var treatmentType by remember { mutableStateOf("") }
    var treatmentStage by remember { mutableStateOf("") }
    var deletePending by remember { mutableStateOf<List<PatientAttachment>?>(null) }

    fun persist(key: String, value: String) { prefs.edit().putString("${prefKey}_${key}", value).apply() }
    val filtered = attachments.filter { collectionId == 0 || it.id in linkedIds }
    val photos = when (sort) {
        "OLDEST" -> filtered.sortedBy { it.addedAt }
        "NAME" -> filtered.sortedBy { it.displayName.lowercase() }
        "TYPE" -> filtered.sortedWith(compareBy<PatientAttachment> { it.treatmentType.lowercase() }.thenByDescending { it.addedAt })
        "STAGE" -> filtered.sortedWith(compareBy<PatientAttachment> { it.treatmentStage.lowercase() }.thenByDescending { it.addedAt })
        else -> filtered.sortedByDescending { it.addedAt }
    }
    val selectedItems = attachments.filter { it.id in selected }
    val viewer = photos.getOrNull(viewerIndex)

    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Patient gallery", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${attachments.size} originals · patient ${patientCode}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (collectionId != 0) TextButton(onClick = { collectionId = 0; mode = "COLLECTIONS"; selected = emptySet(); persist("mode", mode) }) { Text("Collections") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FilterChip(mode == "PHOTOS", { mode = "PHOTOS"; persist("mode", mode) }, label = { Text("Photos") })
                    FilterChip(mode == "COLLECTIONS", { mode = "COLLECTIONS"; persist("mode", mode) }, label = { Text("Collections") })
                    FilterChip(mode == "SELECT", { mode = "SELECT"; persist("mode", mode) }, label = { Text("Select") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Button(onClick = onAddPhotos, modifier = Modifier.weight(1f)) { Text("＋ Photos") }
                    OutlinedButton(onClick = onAddDocuments, modifier = Modifier.weight(1f)) { Text("＋ Files") }
                }
                OutlinedButton(onClick = onAddFolder, modifier = Modifier.fillMaxWidth()) { Text("Browse phone albums / folders") }
                if (mode != "COLLECTIONS") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box {
                            OutlinedButton(onClick = { layoutMenu = true }) { Text("Layout: ${galleryLayouts.firstOrNull { it.first == layout }?.second ?: "Grid"}") }
                            DropdownMenu(layoutMenu, { layoutMenu = false }) {
                                galleryLayouts.forEach { option -> DropdownMenuItem(text = { Text(option.second) }, onClick = { layout = option.first; persist("layout", layout); layoutMenu = false }) }
                            }
                        }
                        Box {
                            OutlinedButton(onClick = { sortMenu = true }) { Text("Sort") }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                gallerySorts.forEach { option -> DropdownMenuItem(text = { Text(option.second) }, onClick = { sort = option.first; persist("sort", sort); sortMenu = false }) }
                            }
                        }
                    }
                    if (mode == "SELECT" || selected.isNotEmpty()) {
                        Text("${selected.size} selected", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box {
                                OutlinedButton(enabled = selected.isNotEmpty(), onClick = { collectionMenu = true }) { Text(if (collectionId == 0) "Add to collection" else "Remove") }
                                DropdownMenu(collectionMenu, { collectionMenu = false }) {
                                    if (collectionId != 0) {
                                        DropdownMenuItem(text = { Text("Remove from collection only") }, onClick = {
                                            selected.forEach { id -> scope.launch(Dispatchers.IO) { dao.removeGalleryCollectionItem(collectionId, id) } }
                                            selected = emptySet(); collectionMenu = false
                                        })
                                    } else {
                                        collections.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = {
                                            val ids = selected.toList()
                                            scope.launch(Dispatchers.IO) { ids.forEach { dao.addGalleryCollectionItem(PatientGalleryCollectionItem(collectionId = c.id, attachmentId = it)) } }
                                            selected = emptySet(); collectionMenu = false
                                        }) }
                                        DropdownMenuItem(text = { Text("＋ New collection") }, onClick = { creating = true; collectionMenu = false })
                                    }
                                }
                            }
                            OutlinedButton(enabled = selected.isNotEmpty(), onClick = {
                                val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                    type = if (selectedItems.all { it.mimeType.startsWith("image/") }) "image/*" else "*/*"
                                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(selectedItems.map { Uri.parse(it.uri) }))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(Intent.createChooser(send, "Share patient files")) }
                            }) { Text("Share") }
                            TextButton(enabled = selected.isNotEmpty(), onClick = { deletePending = selectedItems }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }

        if (mode == "COLLECTIONS") {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ New collection") }
            if (collections.isEmpty()) Text("Collections group photos without moving or duplicating original files.")
            collections.forEach { c ->
                val count by dao.galleryAttachmentIds(c.id).collectAsState(initial = emptyList())
                Card(onClick = { collectionId = c.id; mode = "PHOTOS"; persist("mode", mode) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(c.name, fontWeight = FontWeight.SemiBold); Text("${count.size} linked originals", style = MaterialTheme.typography.bodySmall) }
                        TextButton(onClick = { scope.launch(Dispatchers.IO) { dao.clearGalleryCollectionItems(c.id); dao.deletePatientGalleryCollection(c.id) } }) { Text("Delete collection") }
                    }
                }
            }
        } else if (photos.isEmpty()) {
            Text(if (collectionId == 0) "No photos or documents yet." else "No files in this collection yet.")
        } else when (layout) {
            "FILMSTRIP" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos, key = { it.id }) { p -> PatientGalleryCard(p, p.id in selected, false, 220.dp, 170.dp,
                    { photoClick(p, mode, selected, { selected = it }, photos, { viewerIndex = it }, onOpenDocument) },
                    { selected = selected + p.id; mode = "SELECT"; persist("mode", mode) },
                    { editing = p; treatmentType = p.treatmentType; treatmentStage = p.treatmentStage }) }
            }
            "LARGE" -> LazyColumn(modifier = Modifier.heightIn(max = 680.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos, key = { it.id }) { p -> PatientGalleryCard(p, p.id in selected, false, null, 235.dp,
                    { photoClick(p, mode, selected, { selected = it }, photos, { viewerIndex = it }, onOpenDocument) },
                    { selected = selected + p.id; mode = "SELECT"; persist("mode", mode) },
                    { editing = p; treatmentType = p.treatmentType; treatmentStage = p.treatmentStage }) }
            }
            "MASONRY" -> LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(2), modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
                verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                staggeredItems(photos, key = { it.id }) { p -> PatientGalleryCard(p, p.id in selected, false, null, if (p.id % 2 == 0) 205.dp else 145.dp,
                    { photoClick(p, mode, selected, { selected = it }, photos, { viewerIndex = it }, onOpenDocument) },
                    { selected = selected + p.id; mode = "SELECT"; persist("mode", mode) },
                    { editing = p; treatmentType = p.treatmentType; treatmentStage = p.treatmentStage }) }
            }
            else -> LazyVerticalGrid(GridCells.Fixed(if (layout == "COMPACT") 3 else 2), modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                gridItems(photos, key = { it.id }) { p -> PatientGalleryCard(p, p.id in selected, layout == "COMPACT", null,
                    if (layout == "COMPACT") 95.dp else if (layout == "COMPARE") 190.dp else 160.dp,
                    { photoClick(p, mode, selected, { selected = it }, photos, { viewerIndex = it }, onOpenDocument) },
                    { selected = selected + p.id; mode = "SELECT"; persist("mode", mode) },
                    { editing = p; treatmentType = p.treatmentType; treatmentStage = p.treatmentStage }) }
            }
        }
    }

    if (creating) AlertDialog(onDismissRequest = { creating = false }, title = { Text("New collection") },
        text = { OutlinedTextField(collectionName, { collectionName = it }, label = { Text("Collection name") }, singleLine = true) },
        confirmButton = { TextButton(enabled = collectionName.isNotBlank(), onClick = {
            val name = collectionName.trim(); val ids = selected.toList(); creating = false; collectionName = ""
            scope.launch(Dispatchers.IO) {
                val newId = dao.addPatientGalleryCollection(PatientGalleryCollection(patientCode = patientCode, name = name)).toInt()
                ids.forEach { dao.addGalleryCollectionItem(PatientGalleryCollectionItem(collectionId = newId, attachmentId = it)) }
            }
            selected = emptySet()
        }) { Text("Create") } }, dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } })

    editing?.let { p -> AlertDialog(onDismissRequest = { editing = null }, title = { Text("Photo details") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(treatmentType, { treatmentType = it }, label = { Text("Treatment type") }, singleLine = true)
            OutlinedTextField(treatmentStage, { treatmentStage = it }, label = { Text("Treatment stage") }, singleLine = true)
        } },
        confirmButton = { TextButton(onClick = { val updated = p.copy(treatmentType = treatmentType.trim(), treatmentStage = treatmentStage.trim()); editing = null; scope.launch(Dispatchers.IO) { dao.updateAttachment(updated) } }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }) }

    deletePending?.let { chosen -> AlertDialog(onDismissRequest = { deletePending = null }, title = { Text("Delete original files?") },
        text = { Text("This deletes ${chosen.size} selected files from this patient. Removing a collection link alone does not delete an original file.") },
        confirmButton = { TextButton(onClick = {
            deletePending = null; selected = emptySet(); mode = "PHOTOS"; persist("mode", mode)
            chosen.forEach { p -> scope.launch(Dispatchers.IO) { dao.removeGalleryLinksForAttachment(p.id); onDeleteOriginal(p) } }
        }) { Text("Delete originals", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deletePending = null }) { Text("Cancel") } }) }

    if (viewer != null && viewer.mimeType.startsWith("image/")) Dialog(onDismissRequest = { viewerIndex = -1 },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(8.dp), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(viewer.displayName, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { viewerIndex = -1 }) { Text("Close") }
                }
                PatientGalleryImage(viewer.uri, Modifier.fillMaxWidth().weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = viewerIndex > 0, onClick = { viewerIndex-- }) { Text("Previous") }
                    Text("${viewerIndex + 1} / ${photos.size}")
                    TextButton(enabled = viewerIndex < photos.lastIndex, onClick = { viewerIndex++ }) { Text("Next") }
                }
                if (selectedItems.size > 1) LazyRow { items(selectedItems) { PatientGalleryImage(it.uri, Modifier.size(110.dp)) } }
            }
        }
    }
}

private fun photoClick(p: PatientAttachment, mode: String, selected: Set<Int>, setSelected: (Set<Int>) -> Unit,
    photos: List<PatientAttachment>, openViewer: (Int) -> Unit, openDocument: (PatientAttachment) -> Unit) {
    if (mode == "SELECT" || selected.isNotEmpty()) setSelected(if (p.id in selected) selected - p.id else selected + p.id)
    else if (p.mimeType.startsWith("image/")) openViewer(photos.indexOf(p)) else openDocument(p)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PatientGalleryCard(p: PatientAttachment, selected: Boolean, compact: Boolean, width: androidx.compose.ui.unit.Dp?,
    imageHeight: androidx.compose.ui.unit.Dp, onClick: () -> Unit, onLongClick: () -> Unit, onEdit: () -> Unit) {
    Card(Modifier.then(if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
        .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
        Column {
            Box {
                if (p.mimeType.startsWith("image/")) PatientGalleryImage(p.uri, Modifier.fillMaxWidth().height(imageHeight))
                else Box(Modifier.fillMaxWidth().height(imageHeight).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text("📄", style = MaterialTheme.typography.headlineLarge) }
                if (selected) Surface(Modifier.align(Alignment.TopEnd).padding(6.dp), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) { Text("✓", Modifier.padding(7.dp), color = MaterialTheme.colorScheme.onPrimary) }
            }
            if (!compact) Column(Modifier.fillMaxWidth().padding(8.dp)) {
                Text(p.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Text(java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(p.addedAt)), style = MaterialTheme.typography.labelSmall)
                val tags = listOf(p.treatmentType, p.treatmentStage).filter { it.isNotBlank() }.joinToString(" · ")
                if (tags.isNotBlank()) Text(tags, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = onEdit, contentPadding = PaddingValues(0.dp)) { Text("Edit details", style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
private fun PatientGalleryImage(uri: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val parsed = Uri.parse(uri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val sample = if (maxOf(bounds.outWidth, bounds.outHeight) > 1400) (maxOf(bounds.outWidth, bounds.outHeight) / 1100).coerceAtLeast(1) else 1
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    if (bitmap != null) Image(bitmap!!, contentDescription = "Patient photo", modifier.clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text("Loading photo…", style = MaterialTheme.typography.bodySmall) }
}
