package com.grafito.finanzas.model

internal object PlinReceiptParser {
    fun accepts(packageName: String, channel: String?) =
        packageName == "pe.com.interbank.mobilebanking" && channel == "ibk_plin_received_channel"

    private val received = Regex(
        """Te +plinearon +S/ *(\d+(?:[.,]\d{1,2})?|\d{1,3}(?:,\d{3})+\.\d{2})[.!]?""",
        RegexOption.IGNORE_CASE
    )

    fun amountCents(bodies: List<String>): Long? {
        val amounts = bodies.map { body ->
            val match = received.matchEntire(body.replace('\u00a0', ' ').trim()) ?: return null
            val amount = match.groupValues[1]
            Money.parse(if ('.' in amount) amount.replace(",", "") else amount) ?: return null
        }
        return amounts.distinct().singleOrNull()
    }
}
