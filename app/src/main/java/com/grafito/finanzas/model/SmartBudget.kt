package com.grafito.finanzas.model

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class BudgetExpense(val categoryId: Long?, val amountCents: Long, val occurredAt: Long, val note: String = "")

internal data class SpendingAlert(val category: Long, val name: String, val spent: Long, val average: Long, val months: Int) {
    val excess get() = spent - average
}

internal data class SmartBudget(
    val today: LocalDate, val spent: Long, val limit: Long?, val suggested: Long?, val historyMonths: Int,
    val alerts: List<SpendingAlert>, val home: HomeSpending
) {
    val month: YearMonth = YearMonth.from(today)
    val daysLeft = month.lengthOfMonth() - today.dayOfMonth + 1
    val remaining = limit?.let { (it - spent).coerceAtLeast(0) }
    val todayLimit = limit?.let { (it - (spent - home.todaySpent)).coerceAtLeast(0) / daysLeft }
    fun availableToday(balance: Long): Long? = todayLimit?.let {
        minOf(it - home.todaySpent, balance).coerceAtLeast(0)
    }
    val daily = remaining?.div(daysLeft)
    val forecast = if (today.dayOfMonth >= 7 && today.dayOfMonth < month.lengthOfMonth())
        spent * month.lengthOfMonth() / today.dayOfMonth else null
    val level = when {
        limit == null -> 0
        spent >= limit -> 100
        spent * 5 >= limit * 4 -> 80
        else -> 0
    }

    companion object {
        // Compare elapsed days only. A month without records is not evidence of zero spending.
        fun calculate(today: LocalDate, zone: ZoneId, expenses: List<BudgetExpense>,
                      names: Map<Long, String>, limit: Long?): SmartBudget {
            val months = List(4) { YearMonth.from(today).minusMonths(it.toLong()) }
            val ranges = months.map { FinanceMath.monthRange(it, zone) }
            val cutoffs = months.map {
                it.atDay(minOf(today.dayOfMonth, it.lengthOfMonth())).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            }
            val totals = LongArray(4)
            val byCategory = mutableMapOf<Long, LongArray>()
            for (row in expenses) {
                val index = ranges.indexOfFirst { row.occurredAt in it }
                if (index < 0 || row.amountCents <= 0 || (index == 0 && row.occurredAt >= cutoffs[0])) continue
                totals[index] += row.amountCents
                val id = row.categoryId ?: continue
                if (row.occurredAt < cutoffs[index]) {
                    byCategory.getOrPut(id) { LongArray(4) }[index] += row.amountCents
                }
            }
            val alerts = byCategory.mapNotNull { (id, amounts) ->
                val previous = amounts.drop(1).filter { it > 0 }
                val name = names[id] ?: return@mapNotNull null
                if (previous.size < 2) return@mapNotNull null
                val mean = (previous.sum() + previous.size / 2) / previous.size
                val extra = amounts[0] - mean
                if (extra < 2_000 || extra * 4 < mean) return@mapNotNull null
                SpendingAlert(id, name, amounts[0], mean, previous.size)
            }.sortedByDescending { it.excess }
            val history = totals.drop(1).filter { it > 0 }
            val suggested = if (history.size >= 2) ((history.sum() + history.size / 2) / history.size)
                .takeIf { it in 1..Money.MAX_CENTS } else null
            return SmartBudget(today, totals[0], limit, suggested, history.size, alerts,
                HomeSpending.calculate(today, zone, expenses))
        }
    }
}
