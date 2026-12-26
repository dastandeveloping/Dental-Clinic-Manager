package com.dastan.dentalclinics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun ClinicCalculatorPage() {
    var expression by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("0") }
    var evaluated by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    fun format(value: Double): String =
        if (!value.isFinite()) "Error"
        else BigDecimal.valueOf(if (abs(value) < 1e-10) 0.0 else value)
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
        Box(
            Modifier.fillMaxWidth().weight(1.5f).padding(horizontal = 26.dp, vertical = 12.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    expression,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.End
                )
                Text(
                    result,
                    color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.End,
                    maxLines = 1
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 34.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("◷", fontSize = 27.sp, color = MaterialTheme.colorScheme.onBackground)
            Text("▤", fontSize = 25.sp, color = MaterialTheme.colorScheme.onBackground)
            Text("√x", fontSize = 23.sp, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
        Column(
            Modifier.fillMaxWidth().weight(5f).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            rows.forEach { rowKeys ->
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowKeys.forEach { key ->
                        val op = key in setOf("−", "×", "÷", "+")
                        val equals = key == "="
                        val circle = op || equals
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Surface(
                                modifier = Modifier.size(if (circle) 58.dp else 56.dp).clickable { press(key) },
                                shape = if (circle) CircleShape else RoundedCornerShape(50),
                                color = when {
                                    equals -> ClinicTeal
                                    op -> Color(0xFFF0444D)
                                    else -> Color.Transparent
                                },
                                shadowElevation = if (circle) 1.dp else 0.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        key,
                                        color = if (circle) Color.White else MaterialTheme.colorScheme.onBackground,
                                        fontSize = if (key == "()" || key == "±") 22.sp else 27.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CurrencyConverterPage() {
    var usd by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("170000") }
    var converterTab by remember { mutableIntStateOf(0) }
    var iqdAmount by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            L("Currency converter"),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineSmall
        )
        PrimaryTabRow(selectedTabIndex = converterTab) {
            listOf("USD → IQD", "IQD → USD", "100 USD rate").forEachIndexed { index, label ->
                Tab(
                    selected = converterTab == index,
                    onClick = { converterTab = index },
                    text = { Text(label, maxLines = 1) }
                )
            }
        }
        Text(
            L("Set the market rate in the third tab. Conversions use that rate."),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        when (converterTab) {
            0 -> {
                Field(L("Amount in USD"), usd) { usd = it }
                val baseRate = rate.toDoubleOrNull() ?: 0.0
                val converted = (usd.toDoubleOrNull() ?: 0.0) * baseRate / 100.0
                Text(
                    L("IQD result: ") + "%,.0f".format(Locale.US, converted),
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    L("Based on 100 USD = ") + "%,.0f IQD".format(Locale.US, baseRate),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            1 -> {
                Field(L("Amount in IQD"), iqdAmount) { iqdAmount = it }
                val baseRate = rate.toDoubleOrNull() ?: 0.0
                val converted = if (baseRate > 0.0) (iqdAmount.toDoubleOrNull() ?: 0.0) * 100.0 / baseRate else 0.0
                Text(
                    L("USD result: ") + "%.2f".format(Locale.US, converted),
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            }
            else -> {
                Field(L("100 USD equals how many IQD?"), rate) { rate = it }
                Text(
                    L("Current rate: 100 USD = ") + "%,.0f IQD".format(Locale.US, rate.toDoubleOrNull() ?: 0.0),
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
    }
}
