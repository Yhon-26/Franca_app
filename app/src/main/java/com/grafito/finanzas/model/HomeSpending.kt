package com.grafito.finanzas.model

import com.grafito.finanzas.data.categoryNameKey
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

internal data class UpcomingExpense(val concept: String, val date: LocalDate, val amount: Long)

internal data class HomeSpending(
    val todaySpent: Long, val weekSpent: Long, val previousWeek: Long,
    val comparableMonth: Long, val previousMonth: Long, val comparableDays: Int,
    val upcoming: List<UpcomingExpense>
) {
    val pending = upcoming.sumOf { it.amount }

    companion object {
        fun calculate(today: LocalDate, zone: ZoneId, expenses: List<BudgetExpense>): HomeSpending {
            val month = YearMonth.from(today)
            val previous = month.minusMonths(1)
            val days = minOf(today.dayOfMonth, previous.lengthOfMonth())
            val week = today.weekStart()
            fun LocalDate.start() = atStartOfDay(zone).toInstant().toEpochMilli()
            val weekStart = week.start()
            val previousWeekRange = week.minusWeeks(1).start() until today.minusWeeks(1).plusDays(1).start()
            val dayStart = today.start()
            val end = today.plusDays(1).start()
            val comparable = month.atDay(1).start() until month.atDay(days).plusDays(1).start()
            val comparison = previous.atDay(1).start() until previous.atDay(days).plusDays(1).start()
            var day = 0L
            var currentWeek = 0L
            var priorWeek = 0L
            var currentMonth = 0L
            var priorMonth = 0L
            val concepts = mutableMapOf<Pair<String, Long?>, MutableList<BudgetExpense>>()
            val oldest = month.minusMonths(2).atDay(1).start()
            for (expense in expenses) {
                val time = expense.occurredAt
                val amount = expense.amountCents
                if (amount <= 0 || time >= end) continue
                if (time >= dayStart) day += amount
                if (time >= weekStart) currentWeek += amount
                if (time in previousWeekRange) priorWeek += amount
                if (time in comparable) currentMonth += amount
                if (time in comparison) priorMonth += amount
                if (time >= oldest && expense.note.isNotBlank()) {
                    val key = categoryNameKey(expense.note)
                    if (key.length >= 3) concepts.getOrPut(key to expense.categoryId) { mutableListOf() }.add(expense)
                }
            }
            // A single matching payment in each of the last two months, not yet seen this month.
            val upcoming = concepts.values.mapNotNull { rows ->
                if (rows.size != 2) return@mapNotNull null
                val (older, recent) = rows.sortedBy { it.occurredAt }
                fun BudgetExpense.date() = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate()
                val a = older.date()
                val b = recent.date()
                if (YearMonth.from(a) != previous.minusMonths(1) || YearMonth.from(b) != previous ||
                    older.amountCents != recent.amountCents) return@mapNotNull null
                val atEnd = a.dayOfMonth == a.lengthOfMonth() && b.dayOfMonth == b.lengthOfMonth()
                if (!atEnd && abs(a.dayOfMonth - b.dayOfMonth) > 2) return@mapNotNull null
                val due = if (atEnd) month.atEndOfMonth() else b.plusMonths(1)
                if (due < today) return@mapNotNull null
                UpcomingExpense(recent.note.trim(), due, recent.amountCents)
            }.sortedBy { it.date }
            return HomeSpending(day, currentWeek, priorWeek, currentMonth, priorMonth, days, upcoming)
        }
    }
}
