package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.*
import java.time.temporal.TemporalAdjusters

internal data class CalendarReply(val message: String, val draft: CalendarEvent? = null, val editing: Due? = null)

internal fun calendarPhrase(phrase: String, data: FinanceState, today: LocalDate): CalendarReply? {
    val text = categoryNameKey(phrase).trim('¿', '?', '.', '¡', '!')
    if (text.length !in 2..180 || Regex("""\b(no|cancela|dolares|euros|menos)\b""").containsMatchIn(text)) return null
    val days = listOf("lunes","martes","miercoles","jueves","viernes","sabado","domingo")
    val weekday = days.indexOfFirst { it in text }
    val last = "ultimo dia" in text
    val number = Regex("""\b(?:dia|el) (\d{1,2})\b""").find(text)?.groupValues?.get(1)?.toInt()
    val day = when {
        "manana" in text -> today.plusDays(1)
        last -> today.with(TemporalAdjusters.lastDayOfMonth())
        weekday >= 0 -> today.with(TemporalAdjusters.next(DayOfWeek.of(weekday + 1)))
        number != null -> {
            if (number !in 1..31) return null
            val month = if (number < today.dayOfMonth) YearMonth.from(today).plusMonths(1) else YearMonth.from(today)
            month.atDay(minOf(number, month.lengthOfMonth()))
        }
        else -> today
    }
    if ("cuanto" in text && ("tendre" in text || "saldo" in text)) {
        val projected = forecast(data, today, YearMonth.from(day)).days.getValue(day.toEpochDay())
        return CalendarReply("Disponible previsto el $day · ${Money.format(projected)}")
    }
    if ("esta semana" in text || "suscripciones" in text) {
        val subs = "suscripciones" in text
        val until = today.plusDays(if (subs) 90 else 7L - today.dayOfWeek.value)
        val due = occurrences(data.events, (data.calendarEntries ?: data.transactions).associateBy { it.id }, today.toEpochDay(), until.toEpochDay(), data.goals)
            .filter { !it.event.income && it.left > 0 && (!subs || it.event.parent != null) }
        return CalendarReply("Pendiente · ${Money.format(due.sumOf { it.left })}\n" + due.take(6).joinToString("\n") {
            "${it.event.title} · ${Money.format(it.left)}"
        })
    }
    if (text.startsWith("pospon")) {
        val due = forecast(data, today, YearMonth.from(today)).next.firstOrNull {
            categoryNameKey(it.event.title) in text
        } ?: return CalendarReply("Indica el nombre de un evento pendiente.")
        return CalendarReply("Revisa la nueva fecha.", due.event.copy(day = day.toEpochDay()), due)
    }
    val monthly = last || "cada mes" in text || "mensual" in text
    val weekly = weekday >= 0 && ("todos" in text || "cada" in text)
    val income = "sueldo" in text || "recibo mi" in text || "cobro" in text
    val withoutDate = text.replace(Regex("""\b(?:dia|el) \d{1,2}\b"""), "")
    val units = Regex("""\b\d+(?:[.,]\d{1,2})?\b""").findAll(withoutDate).toList()
    if (units.size > 1) return null
    val amount = units.firstOrNull()?.value?.let(Money::parse) ?: 0
    val stop = setOf("programa","programar","recuerdame","el","la","los","las","mi","de","del","pagar","pago",
        "recibo","cada","mes","mensual","todos","ultimo","dia","soles","sol","por","para","manana","hoy","en")
    val label = withoutDate.split(' ').filter { it !in stop && it !in days && it.none(Char::isDigit) }.joinToString(" ").trim()
    if (label.isBlank()) return null
    val account = data.accounts.find { categoryNameKey(it.name) in text }?.id ?: data.defaultAccountId ?: return null
    val draft = CalendarEvent(title = label.take(64).replaceFirstChar { it.uppercase() }, day = day.toEpochDay(),
        cents = amount, account = account, income = income, lead = if ("recuerdame" in text) 0 else -1,
        interval = when { monthly -> 1; weekly -> 7; else -> 0 }, monthly = monthly, lastDay = last)
    return CalendarReply(if (amount == 0L) "¿Cuál es el importe de ${draft.title}?" else "Revisa el evento.", draft)
}
