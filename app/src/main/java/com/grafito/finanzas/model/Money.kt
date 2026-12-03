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

    fun format(cents: Long): String = "S/ ${formatter.get()!!.format(BigDecimal.valueOf(cents, 2))}"
}
