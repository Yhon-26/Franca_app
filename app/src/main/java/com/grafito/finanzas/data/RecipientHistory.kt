package com.grafito.finanzas.data

import java.security.MessageDigest

internal object RecipientHistory {
    data class Recipient(val key: String, val merchantName: String? = null)
    private val recipient = Regex("""^plineaste s/ *[\d.,]+ a (.+)$""", RegexOption.IGNORE_CASE)
    private val label = Regex("""^(?:comercio|nombre del comercio|establecimiento|destinatario|enviado a|nombre del destinatario|para|a) *:?\s+(.+)$""")
    private val amount = Regex("""^(?:monto(?: enviado| pagado)? *:? *)?s */\.? *[\d.,]+$""")
    private val metadata = Regex("""^(?:codigo|nro|numero|fecha|hora|datos|operacion|compartir|yapeaste|yapeo|mensaje|destino|entidad|celular|telefono|ir a|volver|cerrar|banco|cuenta|origen|pago|monto|comprobante)\b""")
    private val namePattern = Regex("""[\p{L}\d][\p{L}\d .&'’*-]{2,89}""")

    // Keep the full visible name distinct from the abbreviated key used to pair transfers.
    private fun identify(provider: String, name: String): Recipient? {
        val merchant = Merchant.identify(name)
        if (merchant != null) return Recipient(hash("merchant:${merchant.identity}"), merchant.displayName)
        if (name.contains("...") || name.contains('…')) return null
        val clean = categoryNameKey(name).trimEnd('.', '!')
        if (!namePattern.matches(clean) || clean.count { it.isLetter() } < 3 ||
            clean.contains("***") || clean.count { it.isDigit() } >= 6) return null
        if (provider == "yape" && (metadata.containsMatchIn(clean) || clean.first().isDigit() ||
                clean in setOf("yape", "bcp", "plin"))) return null
        return Recipient(hash("recipient:$provider:$clean"))
    }

    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    fun visibleMerchant(note: String, recipientKey: String?): String? {
        val merchant = Merchant.identify(note) ?: return null
        return merchant.displayName.takeIf { hash("merchant:${merchant.identity}") == recipientKey }
    }

    fun plin(bodies: List<String>) = plinRecipient(bodies)?.key
    fun plinRecipient(bodies: List<String>): Recipient? = bodies.mapNotNull {
        recipient.matchEntire(it.trim().replace(Regex("""[\s\p{Z}]+"""), " "))?.groupValues?.get(1)?.let { name -> identify("plin", name) }
    }.distinctBy { it.key }.singleOrNull()

    fun yape(lines: List<String>) = yapeRecipient(lines)?.key
    fun yapeRecipient(lines: List<String>): Recipient? {
        val raw = lines.map { it.trim().replace(Regex("""[\s\p{Z}]+"""), " ") }.filter(String::isNotBlank)
        val text = raw.map(::categoryNameKey)
        val explicit = text.mapIndexedNotNull { index, line ->
            val name = label.matchEntire(line)?.groups?.get(1)?.let { raw[index].substring(it.range.first) }
                ?: if (line.trimEnd(':') in setOf("comercio", "nombre del comercio", "establecimiento", "destinatario", "enviado a", "para", "a"))
                    raw.getOrNull(index + 1) else null
            name?.let { identify("yape", it) }
        }.distinctBy { it.key }
        if (explicit.isNotEmpty()) return explicit.singleOrNull()
        val index = text.indices.firstOrNull { i ->
            amount.matches(text[i]) || (i > 0 && text[i - 1] in setOf("s/", "s/.") && amount.matches("s/ " + text[i]))
        } ?: return null
        val name = raw.getOrNull(index + 1) ?: return null
        return identify("yape", name)
    }

    // Five recent choices, with greater weight for corrections and no guess on disagreement.
    fun predict(recent: List<Long>): Long? {
        val choices = recent.take(5)
        val latest = choices.firstOrNull() ?: return null
        var support = 0
        var total = 0
        choices.forEachIndexed { index, category ->
            val weight = 5 - index
            if (category == latest) support += weight
            total += weight
        }
        return latest.takeIf { support * 2 > total && (choices.size == 1 || choices.count { it == latest } >= 2) }
    }
}

internal suspend fun FinanceDao.recipientSuggestion(key: String?): CategoryEntity? {
    if (key == null) return null
    val id = RecipientHistory.predict(recentRecipientCategories(key)) ?: return null
    return allCategories().firstOrNull { it.id == id && it.type == EntryType.EXPENSE }
}
