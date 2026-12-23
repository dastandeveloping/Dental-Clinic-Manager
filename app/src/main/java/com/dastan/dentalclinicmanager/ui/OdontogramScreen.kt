package com.dastan.dentalclinicmanager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dastan.dentalclinicmanager.OdontogramEntry
import com.dastan.dentalclinicmanager.Patient
import com.dastan.dentalclinicmanager.ui.theme.DangerRed
import com.dastan.dentalclinicmanager.ui.theme.Navy
import com.dastan.dentalclinicmanager.ui.theme.Teal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OdontogramPage(
    patient: Patient,
    entries: List<OdontogramEntry>,
    onBack: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: (OdontogramEntry) -> Unit
) {
    var selectedTooth by remember { mutableStateOf("11") }
    var selectedSurface by remember { mutableStateOf("Whole tooth") }
    var condition by remember { mutableStateOf("Healthy") }

    val permanentUpper = remember { (18 downTo 11).map(Int::toString) + (21..28).map(Int::toString) }
    val permanentLower = remember { (48 downTo 41).map(Int::toString) + (31..38).map(Int::toString) }
    val primaryUpper = remember { (55 downTo 51).map(Int::toString) + (61..65).map(Int::toString) }
    val primaryLower = remember { (85 downTo 81).map(Int::toString) + (71..75).map(Int::toString) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("odontogram_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Text("Patient")
                }
                Text(patient.code, color = Teal, fontWeight = FontWeight.Bold)
            }
            Text(
                "Dental chart · ${patient.name}",
                color = Navy,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Select a tooth, surface and condition, then save the finding.",
                color = Color.Gray
            )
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Whole tooth", "M", "D", "B", "L", "O/I").forEach { value ->
                        FilterChip(
                            selected = selectedSurface == value,
                            onClick = { selectedSurface = value },
                            label = { Text(value) }
                        )
                    }
                }
                Text("Condition")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "Healthy",
                        "Caries",
                        "Restoration",
                        "Missing",
                        "Crown",
                        "Root canal",
                        "Planned treatment",
                        "Completed treatment"
                    ).chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { value ->
                                FilterChip(
                                    selected = condition == value,
                                    onClick = { condition = value },
                                    label = { Text(value) }
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = { onSave(selectedTooth, selectedSurface, condition) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_tooth_finding_button")
                ) {
                    Text("Save tooth finding")
                }
            }
        }
        item {
            ProfileSection("Saved findings (${entries.size})") {
                if (entries.isEmpty()) Text("No findings saved yet.")
                entries.forEach { entry ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${entry.toothNumber} · ${entry.surface}: ${entry.condition}",
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onDelete(entry) }) {
                            Text("Delete", color = DangerRed)
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Clinical documentation aid only. Confirm findings clinically before treatment.",
                color = Color.Gray,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ToothRow(
    teeth: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        teeth.forEach { tooth ->
            val active = tooth == selected
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable { onSelect(tooth) },
                shape = RoundedCornerShape(6.dp),
                color = if (active) Teal else Color.White,
                border = BorderStroke(1.dp, if (active) Navy else Color.LightGray)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        tooth,
                        color = if (active) Color.White else Navy,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
