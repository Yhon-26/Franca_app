package com.grafito.finanzas.model

import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import java.io.InputStream
import java.text.Normalizer
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlin.math.abs

internal data class StatementRow(val day: LocalDate, val description: String, val cents: Long) {
    fun draft(account: Long, zone: ZoneId = ZoneId.systemDefault()) = TransactionEntity(
        type = if (cents > 0) EntryType.INCOME else EntryType.EXPENSE,
        amountCents = abs(cents), accountId = account, note = description,
        occurredAt = day.atStartOfDay(zone).toInstant().toEpochMilli())
}

private val marks = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\d]+")
private fun String.keyText() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(marks, "").replace(separators, " ").trim()

internal object StatementCsv {
    private val date = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val amount = Regex("""([+-]?)\s*(?:S/\.?\s*)?([+-]?)(\d{1,9}(?:[.,]\d{1,2})?|\d{1,3}(?:,\d{3}){1,2}\.\d{2})""")
    fun read(input: InputStream, today: LocalDate = LocalDate.now()): List<StatementRow> {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(bytes.size() + count <= 1_048_576) { "El CSV debe pesar como máximo 1 MB." }
            bytes.write(buffer, 0, count)
        }
        val text = bytes.toString("UTF-8").removePrefix("\uFEFF")
        require('\uFFFD' !in text && '\u0000' !in text) { "Guarda el CSV en UTF-8." }
        val lines = text.lineSequence().withIndex().filter { it.value.isNotBlank() }.iterator()
        require(lines.hasNext()) { "El archivo está vacío." }
        val header = lines.next().value
        val separator = if (';' in header) ';' else ','
        val names = fields(header, separator)?.map { it.keyText() }.orEmpty()
        require(names.size == 3 && names.toSet() == setOf("fecha", "descripcion", "monto")) {
            "Usa las columnas Fecha, Descripción y Monto."
        }
        val rows = mutableListOf<StatementRow>()
        for ((index, line) in lines) {
            require(rows.size < 3000) { "El máximo es de 3000 movimientos." }
            fun invalid(): Nothing = throw IllegalArgumentException("Revisa la fila " + (index + 1) + " del CSV.")
            val values = fields(line, separator)?.takeIf { it.size == 3 } ?: invalid()
            fun value(name: String) = values[names.indexOf(name)]
            val raw = value("fecha")
            val day = try { LocalDate.parse(raw, if ('/' in raw) date else DateTimeFormatter.ISO_LOCAL_DATE) }
                catch (_: DateTimeException) { invalid() }
            if (day.year < 1900 || day > today) invalid()
            val description = value("descripcion")
            if (description.isBlank() || description.length > 160) invalid()
            val (_, before, after, number) = amount.matchEntire(value("monto").uppercase())?.groupValues ?: invalid()
            if (before.isNotEmpty() && after.isNotEmpty()) invalid()
            val cents = Money.parse(if ('.' in number) number.replace(",", "") else number) ?: invalid()
            rows += StatementRow(day, description, if (before + after == "-") -cents else cents)
        }
        require(rows.isNotEmpty()) { "El CSV no contiene movimientos." }
        return rows
    }

    private fun fields(line: String, separator: Char): List<String>? {
        val values = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var closed = false
        var i = 0
        while (i < line.length) {
            val c = line[i++]
            when {
                quoted && c == '"' && line.getOrNull(i) == '"' -> { field.append('"'); i++ }
                quoted && c == '"' -> { quoted = false; closed = true }
                quoted -> field.append(c)
                c == separator -> {
                    if (values.size >= 2) return null
                    values += field.toString().trim()
                    field.clear()
                    closed = false
                }
                closed && !c.isWhitespace() -> return null
                c == '"' && field.isBlank() && !closed -> quoted = true
                c == '"' -> return null
                else -> field.append(c)
            }
        }
        return if (quoted) null else values + field.toString().trim()
    }
}

internal enum class Finding { MISSING, OTHER_ACCOUNT, DUPLICATE, CHECK, ONLY_LOCAL, REPEATED_ROW }
internal data class ReviewItem(val kind: Finding, val row: StatementRow, val entry: TransactionEntity? = null,
    val original: TransactionEntity? = null)
internal data class Review(val matched: Int, val items: List<ReviewItem>)

internal fun reconcile(account: Long, entries: List<TransactionEntity>, rows: List<StatementRow>,
    zone: ZoneId = ZoneId.systemDefault()): Review {
    data class Key(val day: LocalDate, val amount: Long)
    data class Line(val key: Key, val note: String, val entry: TransactionEntity)
    val own = mutableListOf<Line>()
    val elsewhere = mutableMapOf<Pair<Key, String>, Line>()
    for (e in entries) {
        val day = Instant.ofEpochMilli(e.occurredAt).atZone(zone).toLocalDate()
        val incoming = e.type == EntryType.INCOME || e.type == EntryType.TRANSFER && e.toAccountId == account
        val line = Line(Key(day, if (incoming) e.amountCents else -e.amountCents), e.note.keyText(), e)
        if (e.accountId == account || e.toAccountId == account) own += line
        else if (e.type != EntryType.TRANSFER && line.note.isNotEmpty()) elsewhere[line.key to line.note] = line
    }
    val items = mutableListOf<ReviewItem>()
    val used = mutableSetOf<Long>()
    val exact = own.groupBy { it.key to it.note }
    val remaining = rows.indices.toMutableSet()
    val groups = rows.map { Key(it.day, it.cents) to it.description.keyText() }
    val counts = groups.groupingBy { it }.eachCount()
    // Reserve exact matches first so an ambiguous payment cannot consume a better match.
    for ((group, indices) in rows.indices.groupBy { groups[it] }) {
        if (group.second.isBlank()) continue
        for ((i, line) in indices.zip(exact[group].orEmpty())) {
            used += line.entry.id
            remaining.remove(i)
        }
    }
    val matched = used.size
    val candidates = own.filterNot { it.entry.id in used }.groupBy { it.key }.mapValues { ArrayDeque(it.value) }
    for (i in remaining) {
        val group = groups[i]
        val candidate = candidates[group.first]?.removeFirstOrNull()
        val other = elsewhere[group]
        when {
            candidate != null -> {
                used += candidate.entry.id
                items += ReviewItem(Finding.CHECK, rows[i], candidate.entry)
            }
            counts.getValue(group) > 1 -> items += ReviewItem(Finding.REPEATED_ROW, rows[i])
            other != null -> items += ReviewItem(Finding.OTHER_ACCOUNT, rows[i], other.entry)
            else -> items += ReviewItem(Finding.MISSING, rows[i])
        }
    }
    val first = rows.minOfOrNull { it.day }
    val last = rows.maxOfOrNull { it.day }
    for (line in own) {
        if (line.entry.id in used) continue
        val e = line.entry
        val row = StatementRow(line.key.day, e.note, line.key.amount)
        val group = line.key to line.note
        val same = exact.getValue(group)
        val original = same.first().entry
        val duplicate = e.id != original.id && e.type == original.type && e.toAccountId == original.toAccountId &&
            (line.note.isNotBlank() || abs(e.occurredAt - original.occurredAt) <= 120_000)
        if (duplicate) items += ReviewItem(Finding.DUPLICATE, row, e, original)
        else if (first != null && last != null && row.day in first..last) items += ReviewItem(Finding.ONLY_LOCAL, row, e)
    }
    return Review(matched, items)
}
