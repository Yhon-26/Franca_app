package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.*
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

internal data class CategoryChange(val category: CategoryEntity, val current: Long, val previous: Long,
    val rows: List<TransactionEntity>) {
    val difference = current - previous
    val percent = (abs(difference) * 100.0 / previous).roundToLong()
}

internal data class MonthlyPayment(val name: String, val next: LocalDate, val rows: List<TransactionEntity>)
internal data class GoalAdvance(val goal: Goal, val net: Long, val saved: Long)

internal data class FinancialInsights(
    val today: LocalDate, val spent: Long, val limit: Long?, val projection: Long?, val crossing: LocalDate?,
    val comparableDays: Int, val changes: List<CategoryChange>, val small: List<TransactionEntity>,
    val payments: List<MonthlyPayment>, val advances: List<GoalAdvance>, val expenses: List<TransactionEntity>
) {
    val smallTotal = small.sumOf { it.amountCents }
    fun reduction(percent: Int): Long {
        require(percent in 0..100)
        return (smallTotal * percent + 50) / 100
    }
}

private val genericPayments = setOf("pago", "comprobante compartido", "pago con yape", "pago con plin",
    "pago con bcp", "pago bcp", "yape", "plin", "conciliacion", "gasto", "otros", "transferencia")

internal fun financialInsights(data: FinanceState, limit: Long?, today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault()): FinancialInsights {
    val month = YearMonth.from(today)
    val previous = month.minusMonths(1)
    val days = minOf(previous.lengthOfMonth(), today.dayOfMonth)
    fun LocalDate.start() = atStartOfDay(zone).toInstant().toEpochMilli()
    val since = month.minusMonths(3).atDay(1).start()
    val first = month.atDay(1).start()
    val end = today.plusDays(1).start()
    val previousRange = previous.atDay(1).start() until previous.atDay(days).plusDays(1).start()
    val currentRange = first until month.atDay(days).plusDays(1).start()
    val history = data.transactions.filter { it.type == EntryType.EXPENSE && it.occurredAt in since until end }
        .sortedByDescending { it.occurredAt }
    val current = history.takeWhile { it.occurredAt >= first }
    val spent = current.sumOf { it.amountCents }
    val budget = limit?.takeIf { it > 0 }
    val projection = if (today.dayOfMonth >= 7 && today.dayOfMonth < month.lengthOfMonth() && current.isNotEmpty())
        spent * month.lengthOfMonth() / today.dayOfMonth else null
    val crossing = if (projection != null && budget != null && spent in 1..budget && projection > budget)
        month.atDay((budget * today.dayOfMonth / spent + 1).toInt()) else null

    val categories = data.categories.associateBy { it.id }
    val changes = history.filter { it.occurredAt in previousRange || it.occurredAt in currentRange }
        .groupBy { it.categoryId }.mapNotNull { (id, rows) ->
            val category = categories[id] ?: return@mapNotNull null
            val prior = rows.filter { it.occurredAt < first }.sumOf { it.amountCents }
            val now = rows.filter { it.occurredAt >= first }.sumOf { it.amountCents }
            if (prior == 0L || now == 0L || prior == now) null else CategoryChange(category, now, prior, rows)
        }.sortedByDescending { abs(it.difference) }

    val scheduled = data.events.filter { !it.cancelled && !it.income && it.interval > 0 && (it.untilDay == null ||
        it.untilDay >= today.toEpochDay()) }.map { it.account to categoryNameKey(it.title) }.toSet()
    val payments = history.filter { it.note.isNotBlank() }
        .groupBy { it.accountId to categoryNameKey(it.note) }.mapNotNull { (key, rows) ->
            if (key.second.length < 3 || key.second in genericPayments || key in scheduled ||
                rows.size !in 3..4 || rows.map { it.amountCents }.distinct().size != 1 ||
                rows.mapNotNull { it.recipientKey }.distinct().size > 1) return@mapNotNull null
            val dates = rows.map { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
            if (!dates.zipWithNext().all { (a, b) -> ChronoUnit.MONTHS.between(YearMonth.from(b), YearMonth.from(a)) == 1L })
                return@mapNotNull null
            val monthEnd = dates.all { it.lengthOfMonth() - it.dayOfMonth <= 1 }
            if (!monthEnd && dates.maxOf { it.dayOfMonth } - dates.minOf { it.dayOfMonth } > 2) return@mapNotNull null
            val next = if (monthEnd) YearMonth.from(dates.first()).plusMonths(1).atEndOfMonth()
                else dates.first().plusMonths(1)
            if (next < today) null else MonthlyPayment(rows.first().note.trim(), next, rows)
        }.sortedBy { it.next }
    val advances = data.goals.filterNot { it.paused || it.archived }.mapNotNull { goal ->
        val net = goal.history.filter { it.at in first until end }.sumOf { it.cents }
        if (net <= 0) null else GoalAdvance(goal, net, goal.history.filter { it.at < end }.sumOf { it.cents })
    }.sortedByDescending { it.net }
    return FinancialInsights(today, spent, budget, projection, crossing, days, changes,
        current.filter { it.amountCents in 1..1000 }, payments, advances, current)
}
