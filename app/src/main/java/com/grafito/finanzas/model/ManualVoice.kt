package com.grafito.finanzas.model

import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.categoryNameKey
import java.time.LocalDate

internal data class SpokenMovement(
    val type: String, val cents: Long, val account: Long?, val destination: Long?,
    val category: Long?, val concept: String, val day: LocalDate
)

internal object ManualVoice {
    private val small = "cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte veintiuno veintidos veintitres veinticuatro veinticinco veintiseis veintisiete veintiocho veintinueve".split(" ")
    private val tens = "treinta cuarenta cincuenta sesenta setenta ochenta noventa".split(" ")
    private val hundreds = "ciento doscientos trescientos cuatrocientos quinientos seiscientos setecientos ochocientos novecientos".split(" ")
    private val numbers = buildMap {
        small.forEachIndexed { i, s -> put(s, i) }
        put("un", 1)
        put("veintiun", 21)
        put("cien", 100)
        tens.forEachIndexed { i, s -> put(s, (i + 3) * 10) }
        hundreds.forEachIndexed { i, s -> put(s, (i + 1) * 100) }
    }
    private val tokens = Regex("""\d+(?:[.,]\d+)*|[\p{L}]+""")
    private val expense = Regex("""\b(gaste|pague|compre|gasto|pago|yapee|plinee)\b""")
    private val income = Regex("""\b(me pagaron|me pago|me depositaron|me yapearon|me plinearon|me devolvieron|recibi|cobre|ingreso|vendi|gane)\b""")
    private val transfer = Regex("""\b(transferi|transferencia|pase|movi|traspase)\b""")
    private val unsafe = Regex("""\b(no|cancelar|cancela|menos|manana|dolares|euros|quiza|o|hace|semana|mes|enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre)\b""")
    private val weekdays = listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")
    private val connectors = setOf("por", "con", "en", "de", "del", "desde", "a", "al", "hacia", "para", "la", "el", "mi", "cuenta", "usando")

    private fun amount(words: List<String>, at: Int): Pair<Long, Int>? {
        var index = at
        fun current() = words.getOrNull(index)
        fun integer(): Int? {
            val first = current() ?: return null
            val base = first.toIntOrNull() ?: numbers[first] ?: return null
            index++
            var value = base
            if (first in hundreds && (numbers[current()] ?: 100) in 1..99) {
                value += numbers.getValue(words[index++])
            }
            if (words[index - 1] in tens && current() == "y" && (numbers[words.getOrNull(index + 1)] ?: 0) in 1..9) {
                index++
                value += numbers.getValue(words[index++])
            }
            return value
        }
        val first = words[at]
        val decimal = first.contains('.') || first.contains(',')
        var cents = if (decimal) {
            index++
            Money.parse(first) ?: return null
        } else {
            val units = integer() ?: return null
            if (current() in listOf("centimo", "centimos", "centavos")) {
                return if (units in 1..99) units.toLong() to index + 1 else null
            }
            units * 100L
        }
        if (current() in listOf("sol", "soles")) index++
        if (!decimal && current() in listOf("con", "y", "punto", "coma") &&
            (words.getOrNull(index + 1)?.let { it in numbers || it.first().isDigit() } == true)) {
            val separator = words[index++]
            val fraction = words[index]
            val part = integer()?.takeIf { it in 0..99 } ?: return null
            val currency = current() in listOf("centimo", "centimos", "centavos")
            if ((separator == "y" && !currency) || (separator == "con" && current() == "soles")) return null
            cents += if (!currency && separator in listOf("punto", "coma") && part < 10 && !fraction.startsWith("0")) part * 10 else part
            if (currency || current() == "soles") index++
        }
        return if (cents in 1..Money.MAX_CENTS) cents to index else null
    }

    fun savingsAmount(phrase: String): Long? {
        if (phrase.length !in 1..80 || '-' in phrase) return null
        val words = tokens.findAll(phrase).map { categoryNameKey(it.value) }.toList()
        return amount(words, 0)?.takeIf { it.second == words.size }?.first
    }

    fun parse(phrase: String, data: FinanceState, today: LocalDate = LocalDate.now()): SpokenMovement? {
        if (phrase.length !in 1..180 || '-' in phrase || '$' in phrase) return null
        val raw = tokens.findAll(phrase).map { it.value }.toList()
        val words = raw.map(::categoryNameKey)
        val text = words.joinToString(" ")
        if (unsafe.containsMatchIn(text)) return null
        val incoming = income.containsMatchIn(text)
        val outgoing = expense.containsMatchIn(text.replace("me pago", ""))
        val internal = transfer.containsMatchIn(text)
        if (listOf(incoming, outgoing, internal).count { it } > 1) return null
        val type = when {
            internal -> EntryType.TRANSFER
            incoming -> EntryType.INCOME
            else -> EntryType.EXPENSE
        }
        val dates = words.filter { it in weekdays || it in listOf("ayer", "anteayer", "hoy") }
        if (dates.size > 1) return null
        val day = when (val date = dates.singleOrNull()) {
            "ayer" -> today.minusDays(1)
            "anteayer" -> today.minusDays(2)
            null, "hoy" -> today
            else -> today.minusDays(((today.dayOfWeek.value - 1 - weekdays.indexOf(date) + 7) % 7).toLong())
        }
        fun isNumber(i: Int): Boolean {
            val word = words[i]
            if (word == "un") return words.getOrNull(i + 1) in listOf("sol", "centimo")
            return word.first().isDigit() || word in numbers
        }
        val start = words.indices.firstOrNull(::isNumber) ?: return null
        val (cents, end) = amount(words, start) ?: return null
        val used = (start until end).toMutableSet()
        if (words.getOrNull(start - 1) == "s") used.add(start - 1)
        if (words.indices.any { it !in used && (isNumber(it) ||
                words[it] in listOf("mil", "millon", "millones", "soles", "centimos")) }) return null

        val implied = when {
            words.any { it == "yapearon" || it == "yapee" } -> "Yape"
            words.any { it == "plinearon" || it == "plinee" } -> "Plin"
            else -> null
        }
        val accounts = data.accounts.groupBy { categoryNameKey(it.name) }.toMutableMap()
        for (alias in listOf("plin", "interbank")) {
            if (alias !in accounts) accounts[if (alias == "plin") "interbank" else "plin"]?.let { accounts[alias] = it }
        }
        val names = accounts.keys.sortedByDescending { it.length }.map { it to tokens.findAll(it).map { token -> token.value }.toList() }
        val found = mutableListOf<Pair<Int, Long>>()
        for (i in words.indices) {
            if (i in used) continue
            val match = names.firstOrNull { (_, parts) -> parts.isNotEmpty() && parts.indices.all { words.getOrNull(i + it) == parts[it] } }
            if (match != null) {
                val id = accounts[match.first]?.singleOrNull()?.id ?: return null
                found.add(i to id)
                used.addAll(i until i + match.second.size)
            } else if (words[i] in listOf("plin", "interbank", "yape", "efectivo", "bcp")) return null
        }
        if (implied != null) {
            val provider = VoiceCategory.account(implied, data.accounts) ?: return null
            if (found.isEmpty()) found.add(0 to provider.id)
            else if (found.first().second != provider.id) return null
        }
        if (internal) {
            if (found.size != 2 || found[0].second == found[1].second) return null
            val between = words.subList(found[0].first + 1, found[1].first)
            val forward = between.any { it in listOf("a", "hacia", "al") }
            val reverse = between.any { it in listOf("desde", "de") }
            if (forward == reverse) return null
            if (reverse) found.reverse()
        } else if (found.size > 1) return null

        // Some Spanish dictation models split "gasté" into "gas de". Require a separate
        // recognized concept after the amount and an explicit account to avoid dropping "gas".
        if (start == 2 && words.take(2) == listOf("gas", "de") && type == EntryType.EXPENSE &&
            words.getOrNull(end) == "en" && found.singleOrNull()?.first?.let { it > end + 1 } == true) {
            val subject = words.subList(end + 1, found.single().first).dropLastWhile { it in connectors }
            if (subject.isNotEmpty() && VoiceCategory.interpret(subject.joinToString(" "), true, data.categories) is VoiceIntent.Record) {
                used.addAll(0..1)
            }
        }
        val remaining = words.indices.filter { it !in used && words[it] !in dates }
        val detail = remaining.filterNot {
            words[it] in listOf("me", "pagaron", "depositaron", "yapearon", "plinearon", "registra", "registrar", "anota", "pasado") ||
                expense.matches(words[it]) || income.matches(words[it]) || transfer.matches(words[it])
        }.dropWhile { words[it] in connectors }.dropLastWhile { words[it] in connectors }
            .joinToString(" ") { raw[it] }.replaceFirstChar { it.uppercase() }
        val intent = VoiceCategory.interpret(detail, !incoming, data.categories)
        val category = (intent as? VoiceIntent.Record)?.category?.id.takeUnless { internal }
        val concept = (intent as? VoiceIntent.Record)?.concept ?: detail
        return SpokenMovement(type, cents, found.firstOrNull()?.second, found.getOrNull(1)?.second, category, concept, day)
    }
}
