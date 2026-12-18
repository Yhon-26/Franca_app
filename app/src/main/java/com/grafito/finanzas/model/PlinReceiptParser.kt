package com.grafito.finanzas.model

internal object PlinReceiptParser {
    data class Payment(val cents: Long, val outgoing: Boolean)

    private const val AMOUNT = """S/ *(\d+(?:[.,]\d{1,2})?|\d{1,3}(?:,\d{3})+\.\d{2})"""
    private const val PERSON = """[\p{L}\p{M}\d*][\p{L}\p{M}\d* .’'…-]*"""
    private val spaces = Regex("""[\s\p{Z}]+""")
    private val received = Regex(
        """(?:Te +plinearon|(?:$PERSON +)?te +pline[óo]) +$AMOUNT[.!]?""",
        RegexOption.IGNORE_CASE
    )
    private val sent = Regex(
        """Plineaste +$AMOUNT(?: +a +[\p{L}\p{M}\d*][\p{L}\p{M}\d* .’'…&+#°º–—-]*)?[.!]?""",
        RegexOption.IGNORE_CASE
    )
    private val unsuccessful = Regex("""\b(no|pendiente|rechazado|anulado|revertido|fallido)\b""", RegexOption.IGNORE_CASE)

    fun read(bodies: List<String>): Payment? {
        val payments = bodies.filterNot { it.isBlank() }.map { body ->
            val text = spaces.replace(body, " ").trim()
            if (unsuccessful.containsMatchIn(text)) return null
            val income = received.matchEntire(text)
            val match = income ?: sent.matchEntire(text) ?: return null
            val amount = match.groupValues[1]
            val cents = Money.parse(if ('.' in amount) amount.replace(",", "") else amount) ?: return null
            Payment(cents, outgoing = income == null)
        }
        return payments.distinct().singleOrNull()
    }
}
