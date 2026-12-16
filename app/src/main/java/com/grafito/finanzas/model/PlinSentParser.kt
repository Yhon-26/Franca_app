package com.grafito.finanzas.model

import java.security.MessageDigest
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

internal object PlinSentParser {
    data class Payment(val cents: Long, val time: Long, val fingerprint: String)

    private val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    private val date = Regex("""(\d{1,2}) ([a-z]{3})\.? (\d{4}) · (\d{1,2}):([0-5]\d) (am|pm)""")
    private val code = Regex("""\d{6,16}""")
    private val amount = Regex("""\d+(?:[.,]\d{1,2})?|\d{1,3}(?:,\d{3})+\.\d{2}""")

    fun read(lines: List<String>): Payment? {
        if (lines.count { it == "Plineo exitoso" } != 1 || "Volver a Plin" !in lines) return null
        val currency = lines.indices.singleOrNull { lines[it].startsWith("S/") } ?: return null
        val value = lines[currency].removePrefix("S/").trim().ifEmpty {
            lines.getOrNull(currency + 1) ?: return null
        }
        if (!amount.matches(value)) return null
        val cents = Money.parse(if ('.' in value) value.replace(",", "") else value) ?: return null
        if (lines.getOrNull(currency + 2)?.matches(amount) == true) return null
        val index = lines.indices.singleOrNull { lines[it] == "Código de operación" } ?: return null
        val operation = lines.getOrNull(index + 1)?.takeIf(code::matches) ?: return null
        val stamp = lines.mapNotNull { date.matchEntire(it.lowercase(Locale.ROOT)) }.singleOrNull() ?: return null
        val (day, month, year, hour, minute, period) = stamp.destructured
        if (hour.toInt() !in 1..12) return null
        val hour24 = hour.toInt() % 12 + if (period == "pm") 12 else 0
        val localDate = try {
            LocalDate.of(year.toInt(), months.indexOf(month.replace("set", "sep")) + 1, day.toInt())
        } catch (_: DateTimeException) {
            return null
        }
        val time = localDate.atTime(hour24, minute.toInt()).atZone(ZoneId.of("America/Lima"))
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest("interbank:plin:$localDate:$operation".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return Payment(cents, time.toInstant().toEpochMilli(), fingerprint)
    }
}
