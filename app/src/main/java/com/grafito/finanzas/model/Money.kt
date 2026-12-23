package com.grafito.finanzas.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** Los importes se guardan SIEMPRE como centavos enteros, nunca como Double. */
object Money {
    const val MAX_CENTS = 99_999_999_999L
    private val amountPattern = Regex("\\d{1,9}(\\.\\d{1,2})?")
    private val formatter = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale.forLanguageTag("es-PE")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    fun parse(text: String): Long? {
        val normalized = text.trim().replace(',', '.')
        if (!amountPattern.matches(normalized)) return null
        return try {
            val cents = BigDecimal(normalized).multiply(BigDecimal(100))
                .setScale(0, RoundingMode.UNNECESSARY).longValueExact()
            cents.takeIf { it > 0 }
        } catch (_: ArithmeticException) { null }
    }

    internal fun spoken(cents: Long): String {
        // Work with the quotient and remainder separately, including negative balances.
        val soles = kotlin.math.abs(cents / 100)
        val fraction = kotlin.math.abs(cents % 100)
        return buildString {
            if (cents < 0) append("menos ")
            append(soles)
            append(if (soles == 1L) " sol" else " soles")
            if (fraction != 0L) {
                append(" con ").append(fraction)
                append(if (fraction == 1L) " céntimo" else " céntimos")
            }
        }
    }

    fun format(cents: Long): String = "S/ ${formatter.get()!!.format(BigDecimal.valueOf(cents, 2))}"
}
