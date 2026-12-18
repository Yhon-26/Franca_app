package com.grafito.finanzas.data

import java.security.MessageDigest

internal object RecipientHistory {
    private val recipient = Regex("""^plineaste s/ *[\d.,]+ a (.+)$""")
    private val label = Regex("""^(?:destinatario|enviado a|nombre del destinatario|para|a) *:?\s+(.+)$""")
    private val amount = Regex("""^(?:monto(?: enviado| pagado)? *:? *)?s */\.? *[\d.,]+$""")
    private val metadata = Regex("""^(?:codigo|nro|numero|fecha|hora|datos|operacion|compartir|yapeaste|yapeo|mensaje|destino|entidad|celular|telefono|ir a|volver|cerrar|banco|cuenta|origen|pago|monto|comprobante)\b""")
    private val namePattern = Regex("""[\p{L}\d][\p{L}\d .&'’*-]{2,89}""")

    // Keep the full visible name distinct from the abbreviated key used to pair transfers.
    private fun key(provider: String, name: String): String? {
        if (name.contains("...") || name.contains('…')) return null
        val clean = name.trim().trimEnd('.', '!')
        if (!namePattern.matches(clean) || clean.count { it.isLetter() } < 3 ||
            clean.contains("***") || clean.count { it.isDigit() } >= 6) return null
        if (provider == "yape" && (metadata.containsMatchIn(clean) || clean.first().isDigit() ||
                clean in setOf("yape", "bcp", "plin"))) return null
        return MessageDigest.getInstance("SHA-256").digest("recipient:$provider:$clean".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun plin(bodies: List<String>): String? = bodies.mapNotNull {
        recipient.matchEntire(categoryNameKey(it))?.groupValues?.get(1)?.let { name -> key("plin", name) }
    }.distinct().singleOrNull()

    fun yape(lines: List<String>): String? {
        val text = lines.map(::categoryNameKey).filter(String::isNotBlank)
        val explicit = text.mapIndexedNotNull { index, line ->
            val name = label.matchEntire(line)?.groupValues?.get(1)
                ?: if (line.trimEnd(':') in setOf("destinatario", "enviado a", "para", "a"))
                    text.getOrNull(index + 1) else null
            name?.let { key("yape", it) }
        }.distinct()
        if (explicit.isNotEmpty()) return explicit.singleOrNull()
        val index = text.indices.firstOrNull { i ->
            amount.matches(text[i]) || (i > 0 && text[i - 1] in setOf("s/", "s/.") && amount.matches("s/ " + text[i]))
        } ?: return null
        val name = text.getOrNull(index + 1) ?: return null
        return key("yape", name)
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
