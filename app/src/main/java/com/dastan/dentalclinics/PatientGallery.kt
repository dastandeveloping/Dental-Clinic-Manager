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

private enum class PatientGalleryLayout(val label: String) {
    GRID("Grid"), COMPACT("Compact grid"), MASONRY("Masonry"),
    FILMSTRIP("Filmstrip"), LARGE("Large cards"), COMPARE("Side-by-side")
}

private enum class PatientGallerySort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name A–Z"),
    TYPE("Treatment type"), STAGE("Treatment stage")
}

@Composable
internal fun PatientGallery(
    patientCode: String,
    attachments: List<PatientAttachment>,
    dao: ClinicDao,
    onAddDocuments: () -> Unit,
    onAddPhotos: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenDocument: (PatientAttachment) -> Unit,
    onDeleteOriginal: (PatientAttachment) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("patient_gallery_preferences", Context.MODE_PRIVATE) }
    val collections by dao.patientGalleryCollections(patientCode).collectAsState(initial = emptyList())
    var openedCollection by remember(patientCode) { mutableIntStateOf(0) }
    val idsFlow = remember(openedCollection) { if (openedCollection == 0) flowOf(emptyList()) else dao.galleryAttachmentIds(openedCollection) }
    val collectionIds by idsFlow.collectAsState(initial = emptyList())
    val prefKey = "patient_${patientCode}_${if (openedCollection == 0) "main" else openedCollection}"
    var layout by remember(prefKey) { mutableStateOf(prefs.getString("${prefKey}_layout", "GRID") ?: "GRID") }
    var mode by remember(prefKey) { mutableStateOf(prefs.getString("${prefKey}_mode", "PHOTOS") ?: "PHOTOS") }
    var sort by remember(prefKey) { mutableStateOf(prefs.getString("${prefKey}_sort", "NEWEST") ?: "NEWEST") }
    var selected by remember(patientCode) { mutableStateOf(setOf<Int>()) }
    var layoutMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var collectionMenu by remember { mutableStateOf(false) }
    var createDialog by remember { mutableStateOf(false) }
    var newCollectionName by remember { mutableStateOf("") }
    var viewerIndex by remember { mutableIntStateOf(-1) }
    var editing by remember { mutableStateOf<PatientAttachment?>(null) }
    var editType by remember { mutableStateOf("") }
    var editStage by remember { mutableStateOf("") }
    var deletePending by remember { mutableStateOf<List<PatientAttachment>?>(null) }

    fun savePref(name: String, value: String) { prefs.edit().putString("${prefKey}_${name}", value).apply() }
    val scoped = attachments.filter { openedCollection == 0 || it.id in collectionIds }
    val sorted = when (sort) {
        "OLDEST" -> scoped.sortedBy { it.addedAt }
        "NAME" -> scoped.sortedBy { it.displayName.lowercase() }
        "TYPE" -> scoped.sortedWith(compareBy<PatientAttachment> { it.treatmentType.lowercase() }.thenByDescending { it.addedAt })
        "STAGE" -> scoped.sortedWith(compareBy<PatientAttachment> { it.treatmentStage.lowercase() }.thenByDescending { it.addedAt })
        else -> scoped.sortedByDescending { it.addedAt }
    }
    val selectedItems = attachments.filter { it.id in selected }
    val viewer = sorted.getOrNull(viewerIndex)

    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Patient gallery", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${attachments.size} original file(s) · patient ${patientCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (openedCollection != 0) TextButton(onClick = {
                        openedCollection = 0; selected = emptySet(); mode = "COLLECTIONS"; savePref("mode", mode)
                    }) { Text("Collections") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FilterChip(selected = mode == "PHOTOS", onClick = { mode = "PHOTOS"; savePref("mode", mode) }, label = { Text("Photos") })
                    FilterChip(selected = mode == "COLLECTIONS", onClick = { mode = "COLLECTIONS"; savePref("mode", mode) }, label = { Text("Collections") })
                    FilterChip(selected = mode == "SELECT", onClick = { mode = "SELECT"; savePref("mode", mode) }, label = { Text("Select") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Button(onClick = onAddPhotos, modifier = Modifier.weight(1f)) { Text("＋ Photos") }
                    OutlinedButton(onClick = onAddDocuments, modifier = Modifier.weight(1f)) { Text("＋ Files") }
                }
                OutlinedButton(onClick = onAddFolder, modifier = Modifier.fillMaxWidth()) { Text("Browse phone albums / folders") }
                if (mode != "COLLECTIONS") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box {
                            OutlinedButton(onClick = { layoutMenu = true }) {
                                Text("Layout: ${PatientGalleryLayout.values().firstOrNull { it.name == layout }?.label ?: "Grid"}")
                            }
                            DropdownMenu(expanded = layoutMenu, onDismissRequest = { layoutMenu = false }) {
                                PatientGalleryLayout.values().forEach { option ->
                                    DropdownMenuItem(text = { Text(option.label) }, onClick = { layout = option.name; savePref("layout", layout); layoutMenu = false })
                                }
                            }
                        }
                        Box {
                            OutlinedButton(onClick = { sortMenu = true }) { Text("Sort") }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                PatientGallerySort.values().forEach { option ->
                                    DropdownMenuItem(text = { Text(option.label) }, onClick = { sort = option.name; savePref("sort", sort); sortMenu = false })
                                }
                            }
                        }
                        Text("${sorted.size}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (mode == "SELECT" || selected.isNotEmpty()) {
                        Text("${selected.size} selected", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box {
                                OutlinedButton(enabled = selected.isNotEmpty(), onClick = { collectionMenu = true }) {
                                    Text(if (openedCollection == 0) "Add to collection" else "Remove")
                                }
                                DropdownMenu(expanded = collectionMenu, onDismissRequest = { collectionMenu = false }) {
                                    if (openedCollection != 0) {
                                        DropdownMenuItem(text = { Text("Remove from this collection only") }, onClick = {
                                            selected.forEach { id -> scope.launch(Dispatchers.IO) { dao.removeGalleryCollectionItem(openedCollection, id) } }
                                            selected = emptySet(); collectionMenu = false
                                        })
                                    } else {
                                        collections.forEach { collection ->
                                            DropdownMenuItem(text = { Text(collection.name) }, onClick = {
                                                val ids = selected.toList()
                                                scope.launch(Dispatchers.IO) { ids.forEach { dao.addGalleryCollectionItem(PatientGalleryCollectionItem(collectionId = collection.id, attachmentId = it)) } }
                                                selected = emptySet(); collectionMenu = false
                                            })
                                        }
                                        DropdownMenuItem(text = { Text("＋ New collection") }, onClick = { createDialog = true; collectionMenu = false })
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
            Button(onClick = { createDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ Create collection") }
            if (collections.isEmpty()) Text("Collections group original files without copying or moving them.")
            collections.forEach { collection ->
                val itemIds by dao.galleryAttachmentIds(collection.id).collectAsState(initial = emptyList())
                Card(onClick = { openedCollection = collection.id; mode = "PHOTOS"; savePref("mode", mode) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(collection.name, fontWeight = FontWeight.SemiBold)
                            Text("${itemIds.size} linked original file(s)", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = {
                            scope.launch(Dispatchers.IO) { dao.clearGalleryCollectionItems(collection.id); dao.deletePatientGalleryCollection(collection.id) }
                        }) { Text("Delete collection") }
                    }
                }
            }
        } else if (sorted.isEmpty()) {
            Text(if (openedCollection == 0) "No photos or documents yet." else "This collection is empty.")
        } else {
            when (layout) {
                "FILMSTRIP" -> LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    items(sorted, key = { it.id }) { item ->
                        PatientGalleryCard(item, selected.contains(item.id), false, 230.dp, 170.dp,
                            onClick = { if (mode == "SELECT" || selected.isNotEmpty()) selected = if (selected.contains(item.id)) selected - item.id else selected + item.id else if (item.mimeType.startsWith("image/")) viewerIndex = sorted.indexOf(item) else onOpenDocument(item) },
                            onLongClick = { selected = selected + item.id; mode = "SELECT"; savePref("mode", mode) },
                            onEdit = { editing = item; editType = item.treatmentType; editStage = item.treatmentStage })
                    }
                }
                "LARGE" -> LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.heightIn(max = 680.dp)) {
                    items(sorted, key = { it.id }) { item ->
                        PatientGalleryCard(item, selected.contains(item.id), false, null, 235.dp,
                            onClick = { if (mode == "SELECT" || selected.isNotEmpty()) selected = if (selected.contains(item.id)) selected - item.id else selected + item.id else if (item.mimeType.startsWith("image/")) viewerIndex = sorted.indexOf(item) else onOpenDocument(item) },
                            onLongClick = { selected = selected + item.id; mode = "SELECT"; savePref("mode", mode) },
                            onEdit = { editing = item; editType = item.treatmentType; editStage = item.treatmentStage })
                    }
                }
                "MASONRY" -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2), modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
                    verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    staggeredItems(sorted, key = { it.id }) { item ->
                        PatientGalleryCard(item, selected.contains(item.id), false, null, if (item.id % 2 == 0) 205.dp else 145.dp,
                            onClick = { if (mode == "SELECT" || selected.isNotEmpty()) selected = if (selected.contains(item.id)) selected - item.id else selected + item.id else if (item.mimeType.startsWith("image/")) viewerIndex = sorted.indexOf(item) else onOpenDocument(item) },
                            onLongClick = { selected = selected + item.id; mode = "SELECT"; savePref("mode", mode) },
                            onEdit = { editing = item; editType = item.treatmentType; editStage = item.treatmentStage })
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (layout == "COMPACT") 3 else 2),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gridItems(sorted, key = { it.id }) { item ->
                        val compact = layout == "COMPACT"
                        val cardHeight = if (compact) 95.dp else if (layout == "COMPARE") 190.dp else 160.dp
                        PatientGalleryCard(item, selected.contains(item.id), compact, null, cardHeight,
                            onClick = { if (mode == "SELECT" || selected.isNotEmpty()) selected = if (selected.contains(item.id)) selected - item.id else selected + item.id else if (item.mimeType.startsWith("image/")) viewerIndex = sorted.indexOf(item) else onOpenDocument(item) },
                            onLongClick = { selected = selected + item.id; mode = "SELECT"; savePref("mode", mode) },
                            onEdit = { editing = item; editType = item.treatmentType; editStage = item.treatmentStage })
                    }
                }
            }
        }
    }

    if (createDialog) AlertDialog(
        onDismissRequest = { createDialog = false },
        title = { Text("New collection") },
        text = { OutlinedTextField(value = newCollectionName, onValueChange = { newCollectionName = it }, label = { Text("Collection name") }, singleLine = true) },
        confirmButton = { TextButton(enabled = newCollectionName.isNotBlank(), onClick = {
            val name = newCollectionName.trim(); val chosen = selected.toList()
            createDialog = false; newCollectionName = ""
            scope.launch(Dispatchers.IO) {
                val id = dao.addPatientGalleryCollection(PatientGalleryCollection(patientCode = patientCode, name = name)).toInt()
                chosen.forEach { dao.addGalleryCollectionItem(PatientGalleryCollectionItem(collectionId = id, attachmentId = it)) }
            }
            selected = emptySet()
        }) { Text("Create") } },
        dismissButton = { TextButton(onClick = { createDialog = false }) { Text("Cancel") } }
    )

    editing?.let { item -> AlertDialog(
        onDismissRequest = { editing = null },
        title = { Text("Photo details") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = editType, onValueChange = { editType = it }, label = { Text("Treatment type") }, singleLine = true)
            OutlinedTextField(value = editStage, onValueChange = { editStage = it }, label = { Text("Treatment stage") }, singleLine = true)
        } },
        confirmButton = { TextButton(onClick = {
            val updated = item.copy(treatmentType = editType.trim(), treatmentStage = editStage.trim())
            editing = null
            scope.launch(Dispatchers.IO) { dao.updateAttachment(updated) }
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
    ) }

    deletePending?.let { deleteItems -> AlertDialog(
        onDismissRequest = { deletePending = null },
        title = { Text("Delete original file(s)?") },
        text = { Text("This permanently removes ${deleteItems.size} selected file record(s) from this patient's gallery. Removing a photo from a collection does not delete its original.") },
        confirmButton = { TextButton(onClick = {
            deletePending = null
            deleteItems.forEach { item -> scope.launch(Dispatchers.IO) {
                dao.removeGalleryLinksForAttachment(item.id)
                onDeleteOriginal(item)
            } }
            selected = emptySet(); mode = "PHOTOS"; savePref("mode", mode)
        }) { Text("Delete originals", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deletePending = null }) { Text("Cancel") } }
    ) }

    if (viewer != null && viewer.mimeType.startsWith("image/")) Dialog(
        onDismissRequest = { viewerIndex = -1 },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(8.dp), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(viewer.displayName, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { viewerIndex = -1 }) { Text("Close") }
                }
                PatientGalleryImage(viewer.uri, Modifier.fillMaxWidth().weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = viewerIndex > 0, onClick = { viewerIndex-- }) { Text("Previous") }
                    Text("${viewerIndex + 1} / ${sorted.size}")
                    TextButton(enabled = viewerIndex < sorted.lastIndex, onClick = { viewerIndex++ }) { Text("Next") }
                }
                if (selectedItems.size > 1) {
                    Text("Selected comparison")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(selectedItems) { file -> PatientGalleryImage(file.uri, Modifier.size(width = 110.dp, height = 90.dp)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PatientGalleryCard(
    item: PatientAttachment, selected: Boolean, compact: Boolean, width: androidx.compose.ui.unit.Dp?,
    imageHeight: androidx.compose.ui.unit.Dp, onClick: () -> Unit, onLongClick: () -> Unit, onEdit: () -> Unit
) {
    Card(
        modifier = Modifier.then(if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column {
            Box {
                if (item.mimeType.startsWith("image/")) PatientGalleryImage(item.uri, Modifier.fillMaxWidth().height(imageHeight))
                else Box(Modifier.fillMaxWidth().height(imageHeight).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Text("📄", style = MaterialTheme.typography.headlineLarge)
                }
                if (selected) Surface(Modifier.align(Alignment.TopEnd).padding(6.dp), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
                    Text("✓", Modifier.padding(horizontal = 8.dp, vertical = 3.dp), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
            if (!compact) Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text(java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(item.addedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val tags = listOf(item.treatmentType, item.treatmentStage).filter { it.isNotBlank() }.joinToString(" · ")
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
                val longest = maxOf(bounds.outWidth, bounds.outHeight)
                val sample = if (longest > 1400) (longest / 1100).coerceAtLeast(1) else 1
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    if (bitmap != null) Image(bitmap = bitmap!!, contentDescription = "Patient photo", modifier = modifier.clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text("Loading photo…", style = MaterialTheme.typography.bodySmall) }
}
