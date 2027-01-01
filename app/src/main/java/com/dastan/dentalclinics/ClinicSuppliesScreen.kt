package com.dastan.dentalclinics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClinicSuppliesPage(
    items: List<ClinicSupply>,
    onSave: suspend (ClinicSupply) -> Unit,
    onDelete: suspend (ClinicSupply) -> Unit
) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<ClinicSupply?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ClinicSupply?>(null) }
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val soon = remember {
        val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, 30) }
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }
    val finished = items.count { it.quantity <= 0.0 }
    val low = items.count { it.quantity > 0.0 && it.quantity <= it.minimumQuantity }
    val expired = items.count { it.expiryDate.isNotBlank() && it.expiryDate < today }
    val expiring = items.count { it.expiryDate.isNotBlank() && it.expiryDate >= today && it.expiryDate <= soon }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(L("Clinic Supplies"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(L("Shared inventory for everyone in this clinic"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SupplyMetric(L("Finished"), finished, MaterialTheme.colorScheme.error, Modifier.weight(1f))
            SupplyMetric(L("Low stock"), low, Color(0xFFD97706), Modifier.weight(1f))
            SupplyMetric(L("Expired"), expired, MaterialTheme.colorScheme.error, Modifier.weight(1f))
            SupplyMetric(L("Expiring"), expiring, Color(0xFFD97706), Modifier.weight(1f))
        }
        Button(onClick = { editing = null; showEditor = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text(L("Add supply"))
        }
        if (items.isEmpty()) {
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Inventory2, null, modifier = Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
                Text(L("No supplies added yet"), fontWeight = FontWeight.SemiBold)
                Text(L("Add materials to track stock and expiration dates."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { item ->
                val expiredItem = item.expiryDate.isNotBlank() && item.expiryDate < today
                val expiringItem = item.expiryDate.isNotBlank() && item.expiryDate >= today && item.expiryDate <= soon
                val status = when {
                    item.quantity <= 0.0 -> L("Finished — buy now")
                    expiredItem -> L("Expired — do not use")
                    expiringItem -> L("Near expiry")
                    item.quantity <= item.minimumQuantity -> L("Low stock — consider buying")
                    else -> L("In stock")
                }
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, fontWeight = FontWeight.Bold)
                                Text("${item.category} · ${item.quantity} ${item.unit}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { editing = item; showEditor = true }) { Icon(Icons.Outlined.Edit, L("Edit")) }
                            IconButton(onClick = { pendingDelete = item }) { Icon(Icons.Outlined.Delete, L("Delete")) }
                        }
                        Text(status, color = when { item.quantity <= 0.0 || expiredItem -> MaterialTheme.colorScheme.error; expiringItem || item.quantity <= item.minimumQuantity -> Color(0xFFD97706); else -> Color(0xFF16845B) }, fontWeight = FontWeight.SemiBold)
                        Text("${L("Minimum stock")}: ${item.minimumQuantity} ${item.unit}")
                        if (item.expiryDate.isNotBlank()) Text("${L("Expiry")}: ${item.expiryDate}")
                        if (item.supplier.isNotBlank()) Text("${L("Supplier")}: ${item.supplier}")
                        if (item.note.isNotBlank()) Text(item.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (showEditor) SupplyEditorDialog(editing, onDismiss = { showEditor = false }, onSave = {
        scope.launch { onSave(it); showEditor = false }
    })
    pendingDelete?.let { item ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text(L("Delete supply?")) },
            text = { Text(L("This will permanently remove this supply record. Continue?")) },
            confirmButton = { TextButton(onClick = { scope.launch { onDelete(item); pendingDelete = null } }) { Text(L("Delete")) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(L("Cancel")) } })
    }
}

@Composable
private fun SupplyMetric(label: String, count: Int, color: Color, modifier: Modifier = Modifier) {
    Card(modifier) { Column(Modifier.padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), color = color, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    } }
}

@Composable
private fun SupplyEditorDialog(item: ClinicSupply?, onDismiss: () -> Unit, onSave: (ClinicSupply) -> Unit) {
    var name by remember(item?.id) { mutableStateOf(item?.name.orEmpty()) }
    var category by remember(item?.id) { mutableStateOf(item?.category ?: "General") }
    var quantity by remember(item?.id) { mutableStateOf(item?.quantity?.toString() ?: "0") }
    var unit by remember(item?.id) { mutableStateOf(item?.unit ?: "pcs") }
    var minimum by remember(item?.id) { mutableStateOf(item?.minimumQuantity?.toString() ?: "1") }
    var expiry by remember(item?.id) { mutableStateOf(item?.expiryDate.orEmpty()) }
    var supplier by remember(item?.id) { mutableStateOf(item?.supplier.orEmpty()) }
    var note by remember(item?.id) { mutableStateOf(item?.note.orEmpty()) }
    var warning by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (item == null) L("Add supply") else L("Edit supply")) },
        text = { Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).then(Modifier), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text(L("Material name")) }, singleLine = true)
            OutlinedTextField(category, { category = it }, label = { Text(L("Category")) }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(quantity, { quantity = it }, label = { Text(L("Quantity")) }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(unit, { unit = it }, label = { Text(L("Unit")) }, modifier = Modifier.weight(1f), singleLine = true)
            }
            OutlinedTextField(minimum, { minimum = it }, label = { Text(L("Minimum stock alert")) }, singleLine = true)
            OutlinedTextField(expiry, { expiry = it }, label = { Text(L("Expiry date (YYYY-MM-DD)")) }, singleLine = true)
            OutlinedTextField(supplier, { supplier = it }, label = { Text(L("Supplier")) }, singleLine = true)
            OutlinedTextField(note, { note = it }, label = { Text(L("Notes")) })
            if (warning) Text(L("Enter a material name and valid non-negative quantities."), color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(onClick = {
            val q = quantity.toDoubleOrNull(); val m = minimum.toDoubleOrNull()
            if (name.isBlank() || q == null || m == null || q < 0 || m < 0 || (expiry.isNotBlank() && !expiry.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))) warning = true
            else onSave(ClinicSupply(id = item?.id ?: 0, name = name.trim(), category = category.trim().ifBlank { "General" }, quantity = q, unit = unit.trim().ifBlank { "pcs" }, minimumQuantity = m, expiryDate = expiry.trim(), supplier = supplier.trim(), note = note.trim()))
        }) { Text(L("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } })
}
