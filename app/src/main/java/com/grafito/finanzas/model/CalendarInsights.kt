package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.*
import java.time.format.TextStyle
import java.util.Locale

internal data class Insight(val text: String, val suggestion: CalendarEvent? = null)

internal fun calendarInsights(data: FinanceState, today: LocalDate): List<Insight> = buildList {
    val zone = ZoneId.systemDefault()
    val since = today.minusMonths(6).atStartOfDay(zone).toInstant().toEpochMilli()
    val history = data.transactions.filter { it.occurredAt >= since && it.type != EntryType.TRANSFER }
    fun date(row: TransactionEntity) = Instant.ofEpochMilli(row.occurredAt).atZone(zone).toLocalDate()
    val recurring = history.filter { it.note.isNotBlank() }.groupBy {
        Triple(it.accountId, it.type, categoryNameKey(it.note))
    }
    val known = data.events.map { categoryNameKey(it.title) }.toSet()
    for ((key, rows) in recurring) {
        if (rows.size < 3 || rows.size > 7) continue
        val sorted = rows.sortedBy { it.occurredAt }
        if (!sorted.zipWithNext().all { (a, b) -> date(b).toEpochDay() - date(a).toEpochDay() in 24..36 }) continue
        val last = sorted.last()
        val title = last.note.take(64)
        val average = sorted.dropLast(1).sumOf { it.amountCents } / (sorted.size - 1)
        val income = last.type == EntryType.INCOME
        if (!income && last.amountCents > average) {
            add(Insight("$title subió ${(last.amountCents - average) * 100 / average} % frente al promedio anterior de ${Money.format(average)}."))
        }
        if (key.third in known) continue
        val usual = sorted.map { date(it).dayOfMonth }.sorted()[sorted.size / 2]
        var month = YearMonth.from(date(last)).plusMonths(1)
        while (month.atDay(minOf(usual, month.lengthOfMonth())) < today) month = month.plusMonths(1)
        val next = month.atDay(minOf(usual, month.lengthOfMonth()))
        val kind = if (income) "Cobro habitual" else "Posible suscripción o pago fijo"
        add(Insight("$kind · $title. ${rows.size} movimientos cerca del día $usual.",
            CalendarEvent(title = title, day = next.toEpochDay(), cents = last.amountCents, account = last.accountId,
                category = last.categoryId, income = income, estimate = true, interval = 1, monthly = true)))
    }
    val costs = history.filter { it.type == EntryType.EXPENSE }
    if (costs.size >= 5) {
        val peak = costs.groupBy { date(it).dayOfWeek }.maxBy { it.value.sumOf { row -> row.amountCents } }.key
        add(Insight("El ${peak.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("es-PE"))} acumula más gastos en los últimos seis meses."))
    }
    val future = forecast(data, today, YearMonth.from(today.plusDays(30)))
    val start = today.toEpochDay()
    val weeks = future.next.filter { !it.event.income && it.event.day in start..start + 27 }.groupBy { (it.event.day - start) / 7 }
    weeks.maxByOrNull { it.value.sumOf { row -> row.left } }?.let { (index, bills) ->
        add(Insight("Mayor carga de pagos desde el ${today.plusWeeks(index)} · ${Money.format(bills.sumOf { it.left })} en siete días."))
    }
    val current = forecast(data, today, YearMonth.from(today))
    if (future.risk != null) add(Insight("Revisa tus compromisos antes del ${LocalDate.ofEpochDay(future.risk)}. El saldo proyectado baja de cero."))
    val margin = current.days.values.min()
    val goal = data.goals.firstOrNull { !it.paused && !it.archived && it.saved < it.target }
    if (goal != null && margin > 0 && current.risk == null) {
        val extra = minOf(margin / 10, goal.target - goal.saved)
        if (extra > 0) add(Insight("Para ${goal.name} podrías apartar ${Money.format(extra)}, hasta el 10 % del mínimo previsto este mes."))
    }
    current.days.maxByOrNull { it.value }?.takeIf { it.value > 0 && current.risk == null }?.let {
        add(Insight("Mayor saldo previsto este mes el ${LocalDate.ofEpochDay(it.key)}. Revisa los pagos posteriores antes de comprar."))
    }
}
