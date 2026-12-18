package com.grafito.finanzas.data

import java.security.MessageDigest
import kotlin.math.abs

internal object OwnTransfers {
    private const val WINDOW = 30_000L
    private val sender = Regex("""^(.+?) te (?:plineo|envio|yapeo) """)
    private val recipient = Regex("""^Plineaste\s+S/\s*[\d.,]+\s+a\s+(.+)$""", RegexOption.IGNORE_CASE)

    // Interbank abbreviates middle names while Yape usually gives first name and surname.
    fun partyKey(bodies: List<String>, plin: Boolean, outgoing: Boolean): String? {
        val pattern = if (outgoing) recipient else sender
        return bodies.mapNotNull { body ->
            val text = categoryNameKey(body).removePrefix("yape!").trim()
            val name = pattern.find(text)?.groupValues?.get(1) ?: return@mapNotNull null
            val words = name.replace(".", "").split(" ")
            val surname = if (plin && words.size == 4) words[2] else words.getOrNull(1)
            if (words.first().length < 2 || surname == null || surname.length < 2) return@mapNotNull null
            MessageDigest.getInstance("SHA-256")
                .digest("franca:${words.first()}:$surname".toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
        }.distinct().singleOrNull()
    }

    fun group(rows: List<YapeSuggestion>): List<YapeSuggestion> {
        val pending = rows.filter { it.pending }
        val sent = pending.filter { it.outgoing && it.provider == "Plin" }
        val received = pending.filter { !it.outgoing && it.provider == "Yape" }
        val partners = mutableMapOf<String, YapeSuggestion>()
        val known = rows.filter { it.ownTransfer }.mapNotNullTo(mutableSetOf()) { it.partyKey }
        fun matches(a: YapeSuggestion, b: YapeSuggestion) =
            a.amountCents == b.amountCents && abs(a.receivedAt - b.receivedAt) <= WINDOW &&
                (a.partyKey == null || b.partyKey == null || a.partyKey == b.partyKey)

        for (expense in sent) {
            val income = received.singleOrNull { matches(expense, it) } ?: continue
            if (sent.singleOrNull { matches(it, income) } == null) continue
            partners[expense.id] = income
            if (expense.partyKey != null && expense.partyKey == income.partyKey) known.add(expense.partyKey)
        }
        val hidden = partners.values.mapTo(hashSetOf()) { it.id }
        return pending.filterNot { it.id in hidden }.map { notice ->
            notice.copy(
                counterpart = partners[notice.id],
                fromYape = notice.provider == "Plin" && !notice.outgoing && notice.partyKey != null && notice.partyKey in known
            )
        }
    }
}
