package com.dastan.dentalclinics

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Supported clinical tooth numbering systems.
 * Database entries remain canonically stored in FDI (ISO 3950) so switching
 * numbering systems never breaks or duplicates patient history.
 */
internal enum class ToothNumberingSystem(val label: String) {
    FDI("FDI"),
    UNIVERSAL("Universal"),
    PALMER("Palmer")
}

private val FDI_TO_UNIVERSAL: Map<String, String> = mapOf(
    // Permanent upper right -> upper left (18..11, 21..28) -> (1..16)
    "18" to "1", "17" to "2", "16" to "3", "15" to "4", "14" to "5", "13" to "6", "12" to "7", "11" to "8",
    "21" to "9", "22" to "10", "23" to "11", "24" to "12", "25" to "13", "26" to "14", "27" to "15", "28" to "16",
    // Permanent lower left -> lower right (38..31, 41..48) -> (17..32)
    "38" to "17", "37" to "18", "36" to "19", "35" to "20", "34" to "21", "33" to "22", "32" to "23", "31" to "24",
    "41" to "25", "42" to "26", "43" to "27", "44" to "28", "45" to "29", "46" to "30", "47" to "31", "48" to "32",
    // Primary upper right -> upper left (55..51, 61..65) -> (A..J)
    "55" to "A", "54" to "B", "53" to "C", "52" to "D", "51" to "E",
    "61" to "F", "62" to "G", "63" to "H", "64" to "I", "65" to "J",
    // Primary lower left -> lower right (75..71, 81..85) -> (K..T)
    "75" to "K", "74" to "L", "73" to "M", "72" to "N", "71" to "O",
    "81" to "P", "82" to "Q", "83" to "R", "84" to "S", "85" to "T"
)

internal fun formatToothNumber(fdiCode: String, system: ToothNumberingSystem): String {
    val clean = fdiCode.trim()
    return when (system) {
        ToothNumberingSystem.FDI -> clean
        ToothNumberingSystem.UNIVERSAL -> FDI_TO_UNIVERSAL[clean] ?: clean
        ToothNumberingSystem.PALMER -> {
            if (clean.length != 2 || !clean.all { it.isDigit() }) return clean
            val q = clean[0]
            val pos = clean[1] - '0'
            val primaryLetters = listOf('A', 'B', 'C', 'D', 'E')
            val symbol = when (q) {
                '1', '2', '3', '4' -> pos.toString()
                '5', '6', '7', '8' -> primaryLetters.getOrNull(pos - 1)?.toString() ?: pos.toString()
                else -> return clean
            }
            when (q) {
                '1', '5' -> "$symbol┘"
                '2', '6' -> "└$symbol"
                '4', '8' -> "$symbol┐"
                '3', '7' -> "┌$symbol"
                else -> clean
            }
        }
    }
}

private enum class ToothMorphology { INCISOR, CANINE, PREMOLAR, MOLAR }

private fun toothMorphologyForFdi(fdiCode: String): ToothMorphology {
    val pos = fdiCode.lastOrNull()?.digitToIntOrNull() ?: return ToothMorphology.INCISOR
    val isPrimary = fdiCode.firstOrNull() in setOf('5', '6', '7', '8')
    return if (isPrimary) {
        when (pos) {
            1, 2 -> ToothMorphology.INCISOR
            3 -> ToothMorphology.CANINE
            else -> ToothMorphology.MOLAR
        }
    } else {
        when (pos) {
            1, 2 -> ToothMorphology.INCISOR
            3 -> ToothMorphology.CANINE
            4, 5 -> ToothMorphology.PREMOLAR
            else -> ToothMorphology.MOLAR
        }
    }
}

private fun isUpperArch(fdiCode: String): Boolean =
    fdiCode.firstOrNull() in setOf('1', '2', '5', '6')

private fun conditionColor(condition: String): Color = when (condition) {
    "Caries" -> Color(0xFFDC2626)
    "Restoration" -> Color(0xFF2563EB)
    "Missing" -> Color(0xFF64748B)
    "Crown" -> Color(0xFFD97706)
    "Root canal" -> Color(0xFF9333EA)
    "Planned treatment" -> Color(0xFF0D9488)
    "Completed treatment" -> Color(0xFF16A34A)
    else -> Color(0xFFF5F3ED) // Healthy ivory enamel
}

private fun toothTypeName(fdiCode: String): String = when (toothMorphologyForFdi(fdiCode)) {
    ToothMorphology.INCISOR -> "Incisor"
    ToothMorphology.CANINE -> "Canine"
    ToothMorphology.PREMOLAR -> "Premolar"
    ToothMorphology.MOLAR -> "Molar"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OdontogramPage(
    patient: Patient,
    entries: List<OdontogramEntry>,
    onBack: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: (OdontogramEntry) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("app_settings", Context.MODE_PRIVATE) }
    var numberingSystem by remember {
        mutableStateOf(
            runCatching {
                ToothNumberingSystem.valueOf(
                    prefs.getString("tooth_numbering_system", ToothNumberingSystem.FDI.name)
                        ?: ToothNumberingSystem.FDI.name
                )
            }.getOrDefault(ToothNumberingSystem.FDI)
        )
    }
    var showPrimary by remember { mutableStateOf(false) }
    var selectedTooth by remember { mutableStateOf("11") }
    var selectedSurface by remember { mutableStateOf("Whole tooth") }
    var condition by remember { mutableStateOf("Healthy") }

    val permanentUpper = remember { (18 downTo 11).map { it.toString() } + (21..28).map { it.toString() } }
    val permanentLower = remember { (48 downTo 41).map { it.toString() } + (31..38).map { it.toString() } }
    val primaryUpper = remember { (55 downTo 51).map { it.toString() } + (61..65).map { it.toString() } }
    val primaryLower = remember { (85 downTo 81).map { it.toString() } + (71..75).map { it.toString() } }

    val upperArch = if (showPrimary) primaryUpper else permanentUpper
    val lowerArch = if (showPrimary) primaryLower else permanentLower

    val entriesByTooth = remember(entries) { entries.groupBy { it.toothNumber } }
    val selectedToothEntries = entriesByTooth[selectedTooth].orEmpty()
    val conditionsList = remember {
        listOf(
            "Healthy",
            "Caries",
            "Restoration",
            "Missing",
            "Crown",
            "Root canal",
            "Planned treatment",
            "Completed treatment"
        )
    }
    val surfacesList = remember { listOf("Whole tooth", "M", "D", "B", "L", "O/I") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = L("Back"),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            L("Dental Chart"),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${patient.name} · ${patient.code}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Numbering System & Dentition Toggle
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        L("Tooth numbering system"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ToothNumberingSystem.entries.forEachIndexed { index, system ->
                            SegmentedButton(
                                selected = numberingSystem == system,
                                onClick = {
                                    numberingSystem = system
                                    prefs.edit().putString("tooth_numbering_system", system.name).apply()
                                },
                                shape = SegmentedButtonDefaults.itemShape(index, ToothNumberingSystem.entries.size)
                            ) {
                                Text(system.label, maxLines = 1)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showPrimary,
                            onClick = {
                                showPrimary = false
                                if (selectedTooth !in permanentUpper && selectedTooth !in permanentLower) {
                                    selectedTooth = "11"
                                }
                            },
                            label = { Text(L("Permanent teeth")) }
                        )
                        FilterChip(
                            selected = showPrimary,
                            onClick = {
                                showPrimary = true
                                if (selectedTooth !in primaryUpper && selectedTooth !in primaryLower) {
                                    selectedTooth = "51"
                                }
                            },
                            label = { Text(L("Primary teeth")) }
                        )
                    }
                }
            }
        }

        // Realistic Anatomical Dental Arch Chart
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            L("Upper arch"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            L("Tap any tooth"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Upper arch
                            AnatomicalToothArchRow(
                                teeth = upperArch,
                                selectedTooth = selectedTooth,
                                entriesByTooth = entriesByTooth,
                                numberingSystem = numberingSystem,
                                upper = true,
                                onSelect = { selectedTooth = it }
                            )
                            // Subtle gingival midline divider
                            Box(
                                modifier = Modifier
                                    .width((upperArch.size * 48).dp)
                                    .height(2.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color(0xFFEA8A97).copy(alpha = 0.6f),
                                                ClinicTeal.copy(alpha = 0.6f),
                                                Color(0xFFEA8A97).copy(alpha = 0.6f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            // Lower arch
                            AnatomicalToothArchRow(
                                teeth = lowerArch,
                                selectedTooth = selectedTooth,
                                entriesByTooth = entriesByTooth,
                                numberingSystem = numberingSystem,
                                upper = false,
                                onSelect = { selectedTooth = it }
                            )
                        }
                    }

                    Text(
                        L("Lower arch"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )

                    // Compact condition color legend
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        conditionsList.drop(1).forEach { cond ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(conditionColor(cond))
                                )
                                Text(
                                    L(cond),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Selected Tooth Inspector with Interactive 5-Surface Diagram
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Zoomed anatomical preview of selected tooth
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(width = 76.dp, height = 96.dp)
                        ) {
                            AnatomicalToothCanvas(
                                fdiCode = selectedTooth,
                                upper = isUpperArch(selectedTooth),
                                toothEntries = selectedToothEntries,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp)
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${L("Tooth")} ${formatToothNumber(selectedTooth, numberingSystem)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${L(toothTypeName(selectedTooth))} · FDI $selectedTooth",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${L("Surface")}: ${L(selectedSurface)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Surface chips
                    Text(
                        L("Surface"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        surfacesList.forEach { surface ->
                            FilterChip(
                                selected = selectedSurface == surface,
                                onClick = { selectedSurface = surface },
                                label = { Text(L(surface)) }
                            )
                        }
                    }

                    // Condition chips with color dots
                    Text(
                        L("Condition"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        conditionsList.forEach { value ->
                            FilterChip(
                                selected = condition == value,
                                onClick = { condition = value },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(conditionColor(value))
                                    )
                                },
                                label = { Text(L(value)) }
                            )
                        }
                    }

                    Button(
                        onClick = { onSave(selectedTooth, selectedSurface, condition) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                    ) {
                        Text(L("Save tooth finding"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Saved Findings List
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${L("Saved findings")} (${entries.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (entries.isEmpty()) {
                        Text(
                            L("No findings saved yet."),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    entries.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(conditionColor(entry.condition))
                            )
                            Text(
                                "${formatToothNumber(entry.toothNumber, numberingSystem)} · ${L(entry.surface)}: ${L(entry.condition)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onDelete(entry) }) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = L("Delete"),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                L("Clinical documentation aid only. Confirm findings clinically before treatment."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun AnatomicalToothArchRow(
    teeth: List<String>,
    selectedTooth: String,
    entriesByTooth: Map<String, List<OdontogramEntry>>,
    numberingSystem: ToothNumberingSystem,
    upper: Boolean,
    onSelect: (String) -> Unit
) {
    val half = teeth.size / 2
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = if (upper) Alignment.Bottom else Alignment.Top
    ) {
        teeth.forEachIndexed { idx, fdi ->
            if (idx == half) {
                // Midline gap between right and left quadrants
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .height(82.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .height(64.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
            }
            val active = fdi == selectedTooth
            val toothEntries = entriesByTooth[fdi].orEmpty()
            val displayLabel = formatToothNumber(fdi, numberingSystem)
            val widthDp = when (toothMorphologyForFdi(fdi)) {
                ToothMorphology.MOLAR -> 44.dp
                ToothMorphology.PREMOLAR -> 38.dp
                ToothMorphology.CANINE -> 36.dp
                ToothMorphology.INCISOR -> 36.dp
            }

            Column(
                modifier = Modifier
                    .width(widthDp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        else Color.Transparent
                    )
                    .clickable { onSelect(fdi) }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (upper) {
                    Text(
                        displayLabel,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
                AnatomicalToothCanvas(
                    fdiCode = fdi,
                    upper = upper,
                    toothEntries = toothEntries,
                    selected = active,
                    modifier = Modifier
                        .width(widthDp - 4.dp)
                        .height(58.dp)
                )
                if (!upper) {
                    Text(
                        displayLabel,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AnatomicalToothCanvas(
    fdiCode: String,
    upper: Boolean,
    toothEntries: List<OdontogramEntry>,
    selected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val morphology = remember(fdiCode) { toothMorphologyForFdi(fdiCode) }
    val wholeEntry = toothEntries.firstOrNull { it.surface == "Whole tooth" }
    val hasRootCanal = toothEntries.any { it.condition == "Root canal" }
    val isMissing = toothEntries.any { it.condition == "Missing" }
    val primaryFill = wholeEntry?.condition?.takeIf { it != "Healthy" && it != "Missing" }
        ?.let { conditionColor(it) }
    val hasAnySurfaceFinding = toothEntries.any { it.surface != "Whole tooth" && it.condition != "Healthy" }
    val surfaceAccent = toothEntries.lastOrNull { it.surface != "Whole tooth" && it.condition != "Healthy" }
        ?.condition?.let { conditionColor(it) }

    val outlineColor = when {
        selected -> ClinicTeal
        isMissing -> Color(0xFF94A3B8)
        else -> Color(0xFF64748B)
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val alpha = if (isMissing) 0.28f else 1f

        val rootBrush = Brush.verticalGradient(
            colors = if (hasRootCanal) {
                listOf(Color(0xFFC084FC).copy(alpha = alpha), Color(0xFF9333EA).copy(alpha = alpha))
            } else {
                listOf(Color(0xFFE7DFCF).copy(alpha = alpha), Color(0xFFCFC3AC).copy(alpha = alpha))
            }
        )
        val crownBrush = if (primaryFill != null) {
            Brush.verticalGradient(
                listOf(primaryFill.copy(alpha = alpha * 0.85f), primaryFill.copy(alpha = alpha))
            )
        } else {
            Brush.verticalGradient(
                listOf(Color(0xFFFFFFFF).copy(alpha = alpha), Color(0xFFEAE5DA).copy(alpha = alpha))
            )
        }

        val rootPath = buildRootPath(w, h, morphology, upper)
        val crownPath = buildCrownPath(w, h, morphology, upper)

        drawPath(path = rootPath, brush = rootBrush)
        drawPath(
            path = rootPath,
            color = outlineColor.copy(alpha = alpha * 0.9f),
            style = Stroke(width = if (selected) 2.2f else 1.4f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )

        if (hasRootCanal && !isMissing) {
            drawRootCanalLines(w, h, morphology, upper)
        }

        drawPath(path = crownPath, brush = crownBrush)
        drawPath(
            path = crownPath,
            color = outlineColor.copy(alpha = alpha),
            style = Stroke(width = if (selected) 2.8f else 1.7f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )

        // Subtle crown specular highlight for realistic enamel sheen
        if (!isMissing) {
            val hlY = if (upper) h * 0.72f else h * 0.28f
            drawCircle(
                color = Color.White.copy(alpha = 0.45f),
                radius = w * 0.1f,
                center = Offset(w * 0.36f, hlY)
            )
        }

        // Surface finding indicator dot on crown
        if (hasAnySurfaceFinding && surfaceAccent != null && !isMissing) {
            val dotY = if (upper) h * 0.76f else h * 0.24f
            drawCircle(
                color = surfaceAccent,
                radius = w * 0.17f,
                center = Offset(w * 0.5f, dotY)
            )
            drawCircle(
                color = Color.White,
                radius = w * 0.17f,
                center = Offset(w * 0.5f, dotY),
                style = Stroke(width = 1.6f)
            )
        }

        // Missing tooth X overlay
        if (isMissing) {
            drawLine(
                color = Color(0xFFDC2626),
                start = Offset(w * 0.18f, h * 0.18f),
                end = Offset(w * 0.82f, h * 0.82f),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFDC2626),
                start = Offset(w * 0.82f, h * 0.18f),
                end = Offset(w * 0.18f, h * 0.82f),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun buildRootPath(w: Float, h: Float, morphology: ToothMorphology, upper: Boolean): Path {
    fun y(frac: Float): Float = if (upper) h * frac else h * (1f - frac)
    return Path().apply {
        when (morphology) {
            ToothMorphology.MOLAR -> {
                // Multi-rooted silhouette (3 roots upper, 2 roots lower)
                moveTo(w * 0.18f, y(0.56f))
                quadraticTo(w * 0.12f, y(0.28f), w * 0.24f, y(0.08f))
                quadraticTo(w * 0.34f, y(0.04f), w * 0.38f, y(0.32f))
                if (upper) {
                    quadraticTo(w * 0.44f, y(0.06f), w * 0.5f, y(0.04f))
                    quadraticTo(w * 0.56f, y(0.06f), w * 0.62f, y(0.32f))
                } else {
                    quadraticTo(w * 0.5f, y(0.42f), w * 0.62f, y(0.32f))
                }
                quadraticTo(w * 0.66f, y(0.04f), w * 0.76f, y(0.08f))
                quadraticTo(w * 0.88f, y(0.28f), w * 0.82f, y(0.56f))
                close()
            }
            ToothMorphology.PREMOLAR -> {
                moveTo(w * 0.26f, y(0.55f))
                quadraticTo(w * 0.22f, y(0.24f), w * 0.34f, y(0.08f))
                quadraticTo(w * 0.44f, y(0.06f), w * 0.5f, y(0.30f))
                quadraticTo(w * 0.56f, y(0.06f), w * 0.66f, y(0.08f))
                quadraticTo(w * 0.78f, y(0.24f), w * 0.74f, y(0.55f))
                close()
            }
            ToothMorphology.CANINE -> {
                moveTo(w * 0.28f, y(0.54f))
                quadraticTo(w * 0.26f, y(0.22f), w * 0.5f, y(0.03f))
                quadraticTo(w * 0.74f, y(0.22f), w * 0.72f, y(0.54f))
                close()
            }
            ToothMorphology.INCISOR -> {
                moveTo(w * 0.28f, y(0.56f))
                quadraticTo(w * 0.29f, y(0.24f), w * 0.5f, y(0.07f))
                quadraticTo(w * 0.71f, y(0.24f), w * 0.72f, y(0.56f))
                close()
            }
        }
    }
}

private fun buildCrownPath(w: Float, h: Float, morphology: ToothMorphology, upper: Boolean): Path {
    fun y(frac: Float): Float = if (upper) h * frac else h * (1f - frac)
    return Path().apply {
        when (morphology) {
            ToothMorphology.MOLAR -> {
                moveTo(w * 0.16f, y(0.54f))
                quadraticTo(w * 0.06f, y(0.68f), w * 0.12f, y(0.86f))
                quadraticTo(w * 0.24f, y(0.97f), w * 0.36f, y(0.89f))
                quadraticTo(w * 0.5f, y(0.97f), w * 0.64f, y(0.89f))
                quadraticTo(w * 0.76f, y(0.97f), w * 0.88f, y(0.86f))
                quadraticTo(w * 0.94f, y(0.68f), w * 0.84f, y(0.54f))
                quadraticTo(w * 0.5f, y(0.49f), w * 0.16f, y(0.54f))
                close()
            }
            ToothMorphology.PREMOLAR -> {
                moveTo(w * 0.22f, y(0.53f))
                quadraticTo(w * 0.10f, y(0.70f), w * 0.18f, y(0.88f))
                quadraticTo(w * 0.34f, y(0.97f), w * 0.5f, y(0.88f))
                quadraticTo(w * 0.66f, y(0.97f), w * 0.82f, y(0.88f))
                quadraticTo(w * 0.90f, y(0.70f), w * 0.78f, y(0.53f))
                quadraticTo(w * 0.5f, y(0.48f), w * 0.22f, y(0.53f))
                close()
            }
            ToothMorphology.CANINE -> {
                moveTo(w * 0.24f, y(0.52f))
                quadraticTo(w * 0.12f, y(0.70f), w * 0.22f, y(0.83f))
                quadraticTo(w * 0.5f, y(0.99f), w * 0.78f, y(0.83f))
                quadraticTo(w * 0.88f, y(0.70f), w * 0.76f, y(0.52f))
                quadraticTo(w * 0.5f, y(0.47f), w * 0.24f, y(0.52f))
                close()
            }
            ToothMorphology.INCISOR -> {
                moveTo(w * 0.24f, y(0.54f))
                quadraticTo(w * 0.14f, y(0.70f), w * 0.18f, y(0.90f))
                quadraticTo(w * 0.5f, y(0.96f), w * 0.82f, y(0.90f))
                quadraticTo(w * 0.86f, y(0.70f), w * 0.76f, y(0.54f))
                quadraticTo(w * 0.5f, y(0.49f), w * 0.24f, y(0.54f))
                close()
            }
        }
    }
}

private fun DrawScope.drawRootCanalLines(w: Float, h: Float, morphology: ToothMorphology, upper: Boolean) {
    fun y(frac: Float): Float = if (upper) h * frac else h * (1f - frac)
    val strokeColor = Color(0xFF581C87)
    when (morphology) {
        ToothMorphology.MOLAR -> {
            drawLine(strokeColor, Offset(w * 0.27f, y(0.14f)), Offset(w * 0.36f, y(0.58f)), strokeWidth = 2f)
            drawLine(strokeColor, Offset(w * 0.73f, y(0.14f)), Offset(w * 0.64f, y(0.58f)), strokeWidth = 2f)
            if (upper) {
                drawLine(strokeColor, Offset(w * 0.5f, y(0.10f)), Offset(w * 0.5f, y(0.58f)), strokeWidth = 2f)
            }
        }
        ToothMorphology.PREMOLAR -> {
            drawLine(strokeColor, Offset(w * 0.38f, y(0.15f)), Offset(w * 0.44f, y(0.58f)), strokeWidth = 2f)
            drawLine(strokeColor, Offset(w * 0.62f, y(0.15f)), Offset(w * 0.56f, y(0.58f)), strokeWidth = 2f)
        }
        else -> {
            drawLine(strokeColor, Offset(w * 0.5f, y(0.12f)), Offset(w * 0.5f, y(0.60f)), strokeWidth = 2.2f)
        }
    }
}
