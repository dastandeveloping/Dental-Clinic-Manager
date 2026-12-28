package com.dastan.dentalclinics

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MedicalInformation
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal enum class AttachmentCategory(val storageKey: String, val labelKey: String) {
    XRAY("XRAY", "X-Ray"),
    PHOTO("PHOTO", "Photo"),
    DOCUMENT("DOCUMENT", "Document");

    companion object {
        fun fromStorage(raw: String?): AttachmentCategory = when (raw?.trim()?.uppercase(Locale.US)) {
            "XRAY", "X-RAY", "X_RAY" -> XRAY
            "DOCUMENT", "DOC", "FILE", "PDF" -> DOCUMENT
            else -> PHOTO
        }
    }
}

internal fun todayIsoDate(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

internal fun attachmentDateLabel(item: PatientAttachment): String {
    if (item.capturedDate.isNotBlank()) return item.capturedDate
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(item.addedAt))
}

internal fun attachmentCategoryOf(item: PatientAttachment): AttachmentCategory =
    AttachmentCategory.fromStorage(item.category)

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")

internal fun isImageAttachment(item: PatientAttachment): Boolean {
    if (item.mimeType.startsWith("image/", ignoreCase = true)) return true
    val ext = item.displayName.substringAfterLast('.', "").lowercase(Locale.US)
    return ext in IMAGE_EXTENSIONS
}

internal fun guessAttachmentCategory(displayName: String, mimeType: String): AttachmentCategory {
    val lower = displayName.lowercase(Locale.US)
    val xrayKeywords = listOf(
        "xray", "x-ray", "x_ray", "opg", "panoram", "cbct",
        "periapical", "bitewing", "ceph", "radiograph"
    )
    if (xrayKeywords.any { lower.contains(it) }) return AttachmentCategory.XRAY
    if (mimeType.startsWith("image/", ignoreCase = true)) return AttachmentCategory.PHOTO
    val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
    if (ext in IMAGE_EXTENSIONS) return AttachmentCategory.PHOTO
    return AttachmentCategory.DOCUMENT
}

internal fun clinicMediaDir(context: Context, clinicId: String?, patientCode: String): File {
    val clinicKey = sanitizeClinicStorageKey(clinicId)
    val safeCode = patientCode.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "patient" }
    return File(context.filesDir, "patient_media/$clinicKey/$safeCode").apply { mkdirs() }
}

internal fun createClinicMediaFile(
    context: Context,
    clinicId: String?,
    patientCode: String,
    fileName: String
): Pair<File, Uri> {
    val dir = clinicMediaDir(context, clinicId, patientCode)
    val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank {
        "DRV_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg"
    }
    var file = File(dir, safeName)
    if (file.exists()) {
        val base = safeName.substringBeforeLast('.', safeName)
        val ext = safeName.substringAfterLast('.', "")
        val suffix = UUID.randomUUID().toString().take(6)
        file = File(dir, if (ext.isNotBlank()) "${base}_$suffix.$ext" else "${base}_$suffix")
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return file to uri
}

internal fun createCameraCaptureTarget(
    context: Context,
    patientCode: String,
    clinicId: String? = null
): Pair<File, Uri> {
    val dir = clinicMediaDir(context, clinicId, patientCode)
    val file = File(dir, "IMG_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return file to uri
}

/**
 * Copies picked images into app-private per-clinic storage so in-app thumbnails and the
 * zoom viewer always load reliably even if gallery permissions expire or the
 * original copy is deleted from the phone's gallery.
 */
internal fun copyImageToInternalStorage(
    context: Context,
    sourceUri: Uri,
    patientCode: String,
    mimeType: String,
    clinicId: String? = null,
    maxBytes: Long = 25L * 1024L * 1024L
): Uri? = runCatching {
    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        ?.takeIf { it.isNotBlank() } ?: "jpg"
    val dir = clinicMediaDir(context, clinicId, patientCode)
    val dest = File(dir, "MED_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$ext")
    context.contentResolver.openInputStream(sourceUri)?.use { input ->
        FileOutputStream(dest).use { output ->
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    output.close()
                    dest.delete()
                    return null
                }
                output.write(buffer, 0, read)
            }
        }
    } ?: return null
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
}.getOrNull()

internal fun deleteInternalMediaFileIfOwned(context: Context, uriString: String) {
    runCatching {
        val uri = Uri.parse(uriString)
        if (uri.authority == "${context.packageName}.fileprovider") {
            val segments = uri.pathSegments
            // Supports both patient_media/<clinicKey>/<patientCode>/<file> (4+)
            // and legacy patient_media/<patientCode>/<file> (3).
            if (segments.size >= 3 && segments[0] == "patient_media") {
                val file = File(context.filesDir, segments.joinToString("/"))
                val canonicalRoot = File(context.filesDir, "patient_media").canonicalPath
                if (file.canonicalPath.startsWith(canonicalRoot) && file.exists()) {
                    file.delete()
                }
            }
        } else if (uri.scheme == "file") {
            val path = uri.path ?: return
            val file = File(path)
            val canonicalRoot = File(context.filesDir, "patient_media").canonicalPath
            if (file.canonicalPath.startsWith(canonicalRoot) && file.exists()) {
                file.delete()
            }
        }
    }
}

private fun calculateInSampleSize(width: Int, height: Int, maxDimPx: Int): Int {
    var sample = 1
    var w = width
    var h = height
    while (w > maxDimPx || h > maxDimPx) {
        w /= 2
        h /= 2
        sample *= 2
    }
    return sample.coerceAtLeast(1)
}

internal fun loadOrientedBitmap(context: Context, uriString: String, maxDimPx: Int): ImageBitmap? = runCatching {
    val uri = Uri.parse(uriString)
    val resolver = context.contentResolver

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleOpts = BitmapFactory.Options().apply {
        inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sampleOpts) }
        ?: return null

    val rotationDegrees = runCatching {
        resolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)

    val finalBitmap = if (rotationDegrees != 0f) {
        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
            if (it !== decoded) decoded.recycle()
        }
    } else {
        decoded
    }
    finalBitmap.asImageBitmap()
}.getOrNull()

private val XRAY_INVERT_MATRIX = ColorMatrix(
    floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    )
)

@Composable
internal fun PatientMediaSection(
    patientCode: String,
    attachments: List<PatientAttachment>,
    onTakeCamera: (AttachmentCategory) -> Unit,
    onPickImages: (AttachmentCategory) -> Unit,
    onPickDocuments: () -> Unit,
    onPickFolder: () -> Unit,
    onOpenDocumentExternal: (PatientAttachment) -> Unit,
    onUpdateAttachment: (PatientAttachment) -> Unit,
    onDeleteAttachment: (PatientAttachment) -> Unit
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf<String>("ALL") }
    var viewingIndex by remember { mutableStateOf<Int?>(null) }
    var editingItem by remember { mutableStateOf<PatientAttachment?>(null) }
    var pendingDelete by remember { mutableStateOf<PatientAttachment?>(null) }

    val xrayCount = attachments.count { attachmentCategoryOf(it) == AttachmentCategory.XRAY }
    val photoCount = attachments.count { attachmentCategoryOf(it) == AttachmentCategory.PHOTO }
    val docCount = attachments.count { attachmentCategoryOf(it) == AttachmentCategory.DOCUMENT }

    val filtered = remember(attachments, selectedFilter) {
        when (selectedFilter) {
            AttachmentCategory.XRAY.storageKey -> attachments.filter { attachmentCategoryOf(it) == AttachmentCategory.XRAY }
            AttachmentCategory.PHOTO.storageKey -> attachments.filter { attachmentCategoryOf(it) == AttachmentCategory.PHOTO }
            AttachmentCategory.DOCUMENT.storageKey -> attachments.filter { attachmentCategoryOf(it) == AttachmentCategory.DOCUMENT }
            else -> attachments
        }
    }
    val viewerItems = remember(filtered) { filtered.filter { isImageAttachment(it) } }
    val defaultCaptureCategory = if (selectedFilter == AttachmentCategory.XRAY.storageKey) {
        AttachmentCategory.XRAY
    } else {
        AttachmentCategory.PHOTO
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "${L("Linked to patient ID")} $patientCode · ${L("View X-rays & photos directly inside the app.")}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Category tabs with counts
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                Triple("ALL", L("All"), attachments.size),
                Triple(AttachmentCategory.XRAY.storageKey, L("X-Ray"), xrayCount),
                Triple(AttachmentCategory.PHOTO.storageKey, L("Photo"), photoCount),
                Triple(AttachmentCategory.DOCUMENT.storageKey, L("Document"), docCount)
            ).forEach { (key, label, count) ->
                val selected = selectedFilter == key
                val bg = when {
                    selected && key == AttachmentCategory.XRAY.storageKey -> ClinicTeal
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val fg = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = bg,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { selectedFilter = key }
                        .testTag("media_filter_$key")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "$label ($count)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Capture & import actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onTakeCamera(defaultCaptureCategory) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ClinicTeal, contentColor = Color.White),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("media_camera_button")
            ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(L("Camera"), fontWeight = FontWeight.Bold, maxLines = 1)
            }
            FilledTonalButton(
                onClick = { onPickImages(AttachmentCategory.XRAY) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("media_add_xray_button")
            ) {
                Icon(Icons.Outlined.MedicalInformation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(L("X-Ray"), fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onPickImages(AttachmentCategory.PHOTO) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("media_add_photo_button")
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(L("Photo"), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            OutlinedButton(
                onClick = onPickDocuments,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("media_add_doc_button")
            ) {
                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(L("Files"), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        OutlinedButton(
            onClick = onPickFolder,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(L("Import existing Gallery folder"), maxLines = 1)
        }

        if (filtered.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    L("No items in this category yet. Use Camera, X-Ray, Photo, or Files to add records."),
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val rows = filtered.chunked(2)
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { item ->
                        val isImg = isImageAttachment(item)
                        AttachmentGridCard(
                            item = item,
                            isImage = isImg,
                            modifier = Modifier.weight(1f),
                            onOpen = {
                                if (isImg) {
                                    val idx = viewerItems.indexOfFirst { it.id == item.id }
                                    if (idx >= 0) viewingIndex = idx
                                } else {
                                    onOpenDocumentExternal(item)
                                }
                            },
                            onEdit = { editingItem = item },
                            onDelete = { pendingDelete = item }
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        Text(
            L("Stored on this device and included in ZIP backups."),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Full-screen in-app zoomable photo / X-ray viewer
    val activeIdx = viewingIndex
    if (activeIdx != null && viewerItems.isNotEmpty()) {
        val safeIdx = activeIdx.coerceIn(0, viewerItems.lastIndex)
        InAppMediaViewerDialog(
            items = viewerItems,
            initialIndex = safeIdx,
            onDismiss = { viewingIndex = null },
            onEdit = { item -> editingItem = item },
            onShare = { item ->
                runCatching {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = if (item.mimeType.isNotBlank()) item.mimeType else "image/*"
                        putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, item.displayName))
                }
            },
            onDelete = { item ->
                pendingDelete = item
            }
        )
    }

    editingItem?.let { item ->
        EditAttachmentDialog(
            item = item,
            onDismiss = { editingItem = null },
            onSave = { updated ->
                editingItem = null
                onUpdateAttachment(updated)
            }
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(L("Delete media?"), fontWeight = FontWeight.Bold) },
            text = {
                Text("${item.displayName}\n${L("This removes the record from this patient profile.")}")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    onClick = {
                        val target = item
                        pendingDelete = null
                        if (viewerItems.size <= 1) viewingIndex = null
                        onDeleteAttachment(target)
                    }
                ) {
                    Text(L("Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(L("Cancel"))
                }
            }
        )
    }
}

@Composable
private fun AttachmentGridCard(
    item: PatientAttachment,
    isImage: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val category = attachmentCategoryOf(item)
    val badgeBg = when (category) {
        AttachmentCategory.XRAY -> ClinicTeal
        AttachmentCategory.PHOTO -> MaterialTheme.colorScheme.primary
        AttachmentCategory.DOCUMENT -> Color(0xFF475569)
    }
    var thumbnail by remember(item.uri) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(item.uri) { mutableStateOf(false) }

    LaunchedEffect(item.uri, isImage) {
        if (isImage) {
            failed = false
            val loaded = withContext(Dispatchers.IO) {
                loadOrientedBitmap(context, item.uri, maxDimPx = 420)
            }
            thumbnail = loaded
            failed = loaded == null
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("attachment_card_${item.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.1f)
                    .background(
                        if (category == AttachmentCategory.XRAY) Color(0xFF0E1720)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isImage && thumbnail != null) {
                    Image(
                        bitmap = thumbnail!!,
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isImage && !failed) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = ClinicTeal
                    )
                } else if (isImage) {
                    Icon(
                        Icons.Outlined.BrokenImage,
                        contentDescription = L("Image unavailable"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(
                        Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Category badge
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        L(category.labelKey),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    item.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    attachmentDateLabel(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (item.note.isNotBlank()) {
                    Text(
                        item.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClinicTeal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = L("Edit details"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = L("Delete"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InAppMediaViewerDialog(
    items: List<PatientAttachment>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onEdit: (PatientAttachment) -> Unit,
    onShare: (PatientAttachment) -> Unit,
    onDelete: (PatientAttachment) -> Unit
) {
    val context = LocalContext.current
    var currentIndex by remember(items.size) { mutableIntStateOf(initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) }
    val safeIndex = currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val current = items.getOrNull(safeIndex) ?: return
    val category = attachmentCategoryOf(current)

    var scale by remember(current.id) { mutableFloatStateOf(1f) }
    var offset by remember(current.id) { mutableStateOf(Offset.Zero) }
    var invertColors by remember(current.id) { mutableStateOf(false) }
    var fullBitmap by remember(current.uri) { mutableStateOf<ImageBitmap?>(null) }
    var loading by remember(current.uri) { mutableStateOf(true) }

    LaunchedEffect(current.uri) {
        loading = true
        fullBitmap = withContext(Dispatchers.IO) {
            loadOrientedBitmap(context, current.uri, maxDimPx = 1920)
        }
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0F14))
        ) {
            // Zoomable & pannable image canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(current.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(current.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            if (nextScale <= 1.01f) {
                                offset = Offset.Zero
                            } else {
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-1200f, 1200f),
                                    y = (offset.y + pan.y).coerceIn(-1200f, 1200f)
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    loading -> CircularProgressIndicator(color = ClinicTealLight)
                    fullBitmap != null -> Image(
                        bitmap = fullBitmap!!,
                        contentDescription = current.displayName,
                        contentScale = ContentScale.Fit,
                        colorFilter = if (invertColors) ColorFilter.colorMatrix(XRAY_INVERT_MATRIX) else null,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.BrokenImage,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            L("Unable to preview this image inside the app."),
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = L("Close"), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "${L(category.labelKey)} · ${safeIndex + 1} / ${items.size}",
                        color = ClinicTealLight,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        current.displayName,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { invertColors = !invertColors }) {
                    Icon(
                        Icons.Outlined.Contrast,
                        contentDescription = L("Invert X-ray colors"),
                        tint = if (invertColors) ClinicTealLight else Color.White
                    )
                }
                if (scale > 1.05f) {
                    IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                        Icon(Icons.Outlined.ZoomOutMap, contentDescription = L("Reset zoom"), tint = Color.White)
                    }
                }
            }

            // Previous / Next arrows for browsing right inside the app
            if (items.size > 1) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 10.dp)
                ) {
                    IconButton(
                        enabled = safeIndex > 0,
                        onClick = { currentIndex = (safeIndex - 1).coerceAtLeast(0) }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = L("Previous"),
                            tint = if (safeIndex > 0) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                ) {
                    IconButton(
                        enabled = safeIndex < items.lastIndex,
                        onClick = { currentIndex = (safeIndex + 1).coerceAtMost(items.lastIndex) }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = L("Next"),
                            tint = if (safeIndex < items.lastIndex) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            // Bottom metadata & actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    buildString {
                        append(attachmentDateLabel(current))
                        if (current.note.isNotBlank()) append(" · ${current.note}")
                    },
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = { onEdit(current) }) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L("Edit"), color = Color.White)
                    }
                    TextButton(onClick = { onShare(current) }) {
                        Icon(Icons.Outlined.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L("Share"), color = Color.White)
                    }
                    TextButton(onClick = { onDelete(current) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, tint = Color(0xFFFF8A80), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L("Delete"), color = Color(0xFFFF8A80))
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditAttachmentDialog(
    item: PatientAttachment,
    onDismiss: () -> Unit,
    onSave: (PatientAttachment) -> Unit
) {
    var category by remember(item.id) { mutableStateOf(attachmentCategoryOf(item)) }
    var displayName by remember(item.id) { mutableStateOf(item.displayName) }
    var capturedDate by remember(item.id) { mutableStateOf(attachmentDateLabel(item)) }
    var note by remember(item.id) { mutableStateOf(item.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L("Edit media details"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(L("Category"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AttachmentCategory.entries.forEach { choice ->
                        val selected = category == choice
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                if (choice == AttachmentCategory.XRAY) ClinicTeal else MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { category = choice }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    L(choice.labelKey),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(L("Title / file name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = capturedDate,
                    onValueChange = { capturedDate = it },
                    label = { Text(L("Date (YYYY-MM-DD)")) },
                    placeholder = { Text(todayIsoDate()) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(L("Note / tooth # (optional)")) },
                    placeholder = { Text("PA #16 · Before treatment") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = displayName.isNotBlank(),
                onClick = {
                    onSave(
                        item.copy(
                            category = category.storageKey,
                            displayName = displayName.trim(),
                            capturedDate = capturedDate.trim().ifBlank { todayIsoDate() },
                            note = note.trim()
                        )
                    )
                }
            ) {
                Text(L("Save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(L("Cancel"))
            }
        }
    )
}
