package com.dastan.dentalclinics

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal fun invoiceLineNet(item: InvoiceLineItem): Double {
    val base = (item.price.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val discount = (item.discountValue.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val amount = when (item.discountType.uppercase(Locale.US)) {
        "PERCENT" -> base * (1.0 - discount.coerceAtMost(100.0) / 100.0)
        "FIXED" -> base - discount
        else -> base
    }
    return amount.coerceAtLeast(0.0)
}

internal fun invoiceTotalsByCurrency(
    invoiceId: Int,
    items: List<InvoiceLineItem>,
    discounts: List<InvoiceCurrencyDiscount>
): Map<String, Double> {
    val result = mutableMapOf<String, Double>()
    items.filter { it.invoiceId == invoiceId }
        .groupBy { it.currency.uppercase(Locale.US) }
        .forEach { (currency, rows) ->
            val subtotal = rows.sumOf { invoiceLineNet(it) }
            val discount = discounts.firstOrNull { it.invoiceId == invoiceId && it.currency.equals(currency, true) }
            val value = (discount?.discountValue?.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
            val total = when (discount?.discountType?.uppercase(Locale.US)) {
                "PERCENT" -> subtotal * (1.0 - value.coerceAtMost(100.0) / 100.0)
                "FIXED" -> subtotal - value
                else -> subtotal
            }
            result[currency] = total.coerceAtLeast(0.0)
        }
    return result
}

internal fun invoiceBalancesByCurrency(
    invoiceId: Int,
    totals: Map<String, Double>,
    payments: List<Payment>
): Map<String, Double> {
    val paid = payments.filter { it.invoiceId == invoiceId }
        .groupBy { it.currency.uppercase(Locale.US) }
        .mapValues { (_, rows) -> rows.sumOf { it.amount.toDoubleOrNull() ?: 0.0 } }
    return totals.mapValues { (currency, total) -> (total - (paid[currency] ?: 0.0)).coerceAtLeast(0.0) }
}

internal fun generatePatientCode(existingCodes: Set<String>): String {
    for (letter in 'A'..'Z') {
        for (number in 1..999) {
            val candidate = "$letter${number.toString().padStart(3, '0')}"
            if (candidate !in existingCodes) return candidate
        }
    }
    throw IllegalStateException("Patient code range A001-Z999 is exhausted")
}

internal fun calculateAge(dateOfBirth: String, referenceYear: Int? = null, referenceDayOfYear: Int? = null): String {
    return runCatching {
        val birth = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(dateOfBirth) ?: return ""
        val today = Calendar.getInstance()
        val dob = Calendar.getInstance().apply { time = birth }
        val currentYear = referenceYear ?: today.get(Calendar.YEAR)
        val currentDay = referenceDayOfYear ?: today.get(Calendar.DAY_OF_YEAR)
        var age = currentYear - dob.get(Calendar.YEAR)
        if (currentDay < dob.get(Calendar.DAY_OF_YEAR)) age--
        age.coerceAtLeast(0).toString()
    }.getOrDefault("")
}

internal fun toIraqiWhatsAppNumber(value: String): String {
    val trimmed = value.trim()
    val digits = trimmed.filter { it.isDigit() }
    if (digits.isBlank()) return ""
    return when {
        trimmed.startsWith("+") -> digits
        digits.startsWith("00") -> digits.removePrefix("00")
        digits.startsWith("964") -> digits
        digits.startsWith("0") -> "964" + digits.drop(1)
        digits.startsWith("7") -> "964$digits"
        else -> digits
    }
}
