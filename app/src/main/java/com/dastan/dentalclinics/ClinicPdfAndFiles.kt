package com.dastan.dentalclinics

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun PatientMediaExportPage(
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
                            Icon(
                                Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(end = 10.dp)
                            )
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
            Text(L(if (busy) "Preparing archive…" else "Export All Patient Media (.ZIP)"))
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

internal data class PatientFolderFile(
    val displayName: String,
    val uri: Uri,
    val mimeType: String
)

internal fun collectPatientFolderDocuments(
    context: Context,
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

internal fun saveInvoicePdf(
    context: Context,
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
