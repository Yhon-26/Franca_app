package com.grafito.finanzas.model

import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.data.categoryNameKey
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

private val decimalAmount = Regex("(?:[0-9]{1,9}|[0-9]{1,3}(?:[.,][0-9]{3})+)[.,][0-9]{1,2}")

private data class MovementSearchTerm(val text: String, val cents: Long?, val isWholeNumber: Boolean)

// Append directly to the index. Keep the full Unicode normalizer for other scripts,
// combining marks and non-ASCII separators. Terms never contain spaces.
private fun StringBuilder.appendSearchNote(note: String) {
    val start = length
    for (ch in note) {
        append(when (ch) {
            in 'A'..'Z' -> ch.lowercaseChar()
            in ' '..'~' -> ch
            'á', 'Á' -> 'a'
            'é', 'É' -> 'e'
            'í', 'Í' -> 'i'
            'ó', 'Ó' -> 'o'
            'ú', 'Ú', 'ü', 'Ü' -> 'u'
            'ñ', 'Ñ' -> 'n'
            else -> {
                setLength(start)
                append(categoryNameKey(note))
                return
            }
        })
    }
}

internal class MovementSearch(
    private val transactions: List<TransactionEntity>,
    accounts: Map<Long, AccountEntity>,
    categories: Map<Long, CategoryEntity>
) {
    private val fields = ConcurrentHashMap<Long, String>()
    private val accountNames by lazy { accounts.mapValues { categoryNameKey(it.value.name) } }
    private val categoryNames by lazy { categories.mapValues { categoryNameKey(it.value.name) } }

    // A word absent from all other searchable fields has to occur in the note.
    fun notePattern(query: String): String? {
        val word = categoryNameKey(query).split(' ').filter {
            it.length in 3..32 && it.all { ch -> ch in 'a'..'z' }
        }.maxByOrNull { it.length } ?: return null
        if (word in "ingreso gasto transferencia" || accountNames.values.any { word in it } ||
            categoryNames.values.any { word in it }) return null
        return buildString {
            append('*')
            word.forEach { ch ->
                append('[').append(ch).append(ch.uppercaseChar())
                append(when (ch) {
                    'a' -> "áÁ"
                    'e' -> "éÉ"
                    'i' -> "íÍ"
                    'o' -> "óÓ"
                    'u' -> "úÚüÜ"
                    'n' -> "ñÑ"
                    else -> ""
                })
                append(']')
            }
            append('*')
        }
    }

    fun filter(
        query: String,
        type: String?,
        accountId: Long? = null,
        period: LongRange? = null,
        candidates: List<TransactionEntity> = transactions,
        checkCancellation: () -> Unit = {}
    ): List<TransactionEntity> {
        val terms = categoryNameKey(query).replace("s/", " ").split(' ').filter(String::isNotEmpty).map { text ->
            val amount = text.trimStart('+', '-', '−')
            val cents = if (decimalAmount.matches(amount)) {
                val separator = maxOf(amount.lastIndexOf('.'), amount.lastIndexOf(','))
                Money.parse(amount.substring(0, separator).filter(Char::isDigit) + "." + amount.substring(separator + 1))
            } else null
            MovementSearchTerm(text, cents, text.all { it in '0'..'9' })
        }
        if (terms.isEmpty() && type == null && accountId == null && period == null) return candidates

        return buildList {
            candidates.forEachIndexed { index, entry ->
                if (index % 128 == 0) checkCancellation()
                if (type != null && entry.type != type) return@forEachIndexed
                if (period != null && entry.occurredAt !in period) return@forEachIndexed
                if (accountId != null && accountId != entry.accountId && accountId != entry.toAccountId) return@forEachIndexed
                if (terms.isEmpty() || matches(entry, terms)) add(entry)
            }
        }
    }

    private fun matches(entry: TransactionEntity, terms: List<MovementSearchTerm>): Boolean {
        var text: String? = null
        var wholeAmount: String? = null
        for (term in terms) {
            if (term.cents == entry.amountCents) continue
            if (term.isWholeNumber) {
                val soles = wholeAmount ?: (entry.amountCents / 100).toString().also { wholeAmount = it }
                if (term.text in soles) continue
            }
            // Numbers can also be part of a note or account name.
            val searchable = text ?: searchableText(entry).also { text = it }
            if (term.text !in searchable) return false
        }
        return true
    }

    private fun searchableText(entry: TransactionEntity): String =
        fields.getOrPut(entry.id) {
            val typeName = when (entry.type) {
                EntryType.INCOME -> "ingreso"
                EntryType.TRANSFER -> "transferencia"
                else -> "gasto"
            }
            buildString {
                append(typeName)
                append(' ')
                appendSearchNote(entry.note)
                accountNames[entry.accountId]?.let { append(' '); append(it) }
                entry.toAccountId?.let(accountNames::get)?.let { append(' '); append(it) }
                categoryNames[entry.categoryId]?.let { append(' '); append(it) }
            }
        }
}

internal enum class MovementDateFilter {
    ALL, TODAY, THIS_MONTH, LAST_MONTH, CUSTOM;

    fun range(today: LocalDate, zone: ZoneId, start: LocalDate?, end: LocalDate?): LongRange? = when (this) {
        ALL -> null
        TODAY -> localDateRange(today, today, zone)
        THIS_MONTH -> FinanceMath.monthRange(YearMonth.from(today), zone)
        LAST_MONTH -> FinanceMath.monthRange(YearMonth.from(today).minusMonths(1), zone)
        CUSTOM -> if (start != null && end != null && start <= end) localDateRange(start, end, zone) else null
    }

    private fun localDateRange(start: LocalDate, endInclusive: LocalDate, zone: ZoneId): LongRange =
        start.atStartOfDay(zone).toInstant().toEpochMilli() until
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
