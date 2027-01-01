package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.LocalDate
import java.time.YearMonth

internal fun Due.matches(data: FinanceState): List<TransactionEntity> {
    if (left <= 0 || event.goalId != null) return emptyList()
    val used = data.events.flatMap { it.ids() }.toSet()
    val rejected = event.rejected.split(',').toSet()
    val prior = data.events.filter { categoryNameKey(it.title) == categoryNameKey(event.title) }
        .flatMap { it.ids() }.toSet()
    val recipients = (data.calendarEntries ?: data.transactions).filter { it.id in prior }.mapNotNull { it.recipientKey }.toSet()
    val type = if (event.income) EntryType.INCOME else EntryType.EXPENSE
    val title = categoryNameKey(event.title)
    return data.transactions.asSequence().filter {
        it.id !in used && it.id.toString() !in rejected && it.accountId == event.account && it.type == type &&
            it.amountCents <= left
    }.mapNotNull { row ->
        val day = java.time.Instant.ofEpochMilli(row.occurredAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val gap = kotlin.math.abs(day.toEpochDay() - event.day)
        if (gap > 14) return@mapNotNull null
        val merchant = title in categoryNameKey(row.note) || row.recipientKey in recipients
        val category = event.category != null && event.category == row.categoryId
        if (!merchant && !category && (gap > 3 || row.amountCents != left)) return@mapNotNull null
        var score = 14 - gap.toInt()
        if (merchant) score += 20
        if (category) score += 5
        if (row.amountCents == left) score += 15
        row to score
    }.sortedByDescending { it.second }.take(3).map { it.first }.toList()
}

data class Forecast(val days: Map<Long, Long>, val income: Long, val spending: Long,
    val overdue: Long, val uncertain: Long, val risk: Long?, val next: List<Due>)

fun forecast(data: FinanceState, today: LocalDate, month: YearMonth): Forecast {
    val start = today.toEpochDay()
    val end = maxOf(start, month.atEndOfMonth().toEpochDay())
    val earliest = data.events.minOfOrNull { it.day } ?: start
    val pending = occurrences(data.events, (data.calendarEntries ?: data.transactions).associateBy { it.id }, minOf(start, earliest), maxOf(end, start + 90), data.goals)
        .filter { it.left > 0 }
    val through = pending.filter { it.event.day <= end }
    val overdue = through.filter { it.event.day < start && !it.event.income }.sumOf { it.left }
    // A late paycheck is excluded until received or rescheduled.
    val upcoming = through.filter { it.event.day >= start }
    val changes = upcoming.groupBy { it.event.day }
    var cash = data.available - overdue
    var risk = start.takeIf { cash < 0 }
    val days = linkedMapOf<Long, Long>()
    for (day in start..end) {
        changes[day]?.forEach {
            cash += if (it.event.income) it.left else -it.left
            if (cash < 0 && risk == null) risk = day
        }
        if (day >= month.atDay(1).toEpochDay()) days[day] = cash
    }
    return Forecast(days, upcoming.filter { it.event.income }.sumOf { it.left },
        upcoming.filterNot { it.event.income }.sumOf { it.left }, overdue,
        through.filter { it.event.estimate && (it.event.day >= start || !it.event.income) }
            .sumOf { if (it.event.income) it.left else -it.left }, risk, pending)
}
