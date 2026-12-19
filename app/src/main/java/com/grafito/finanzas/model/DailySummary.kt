package com.grafito.finanzas.model

import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun LocalDate.weekStart(): LocalDate = with(java.time.DayOfWeek.MONDAY)

internal data class DailySchedule(val enabled: Boolean, val minute: Int, val weekly: Boolean = false) {
    init { require(minute in 0..1439) }
    val time: LocalTime get() = LocalTime.of(minute / 60, minute % 60)
    val label: String get() = time.format(DateTimeFormatter.ofPattern("h:mm", Locale.ROOT)) +
        if (time.hour < 12) " a. m." else " p. m."

    fun next(now: ZonedDateTime): ZonedDateTime {
        if (weekly) {
            val sunday = now.toLocalDate().weekStart().plusDays(6)
            val target = sunday.atTime(time).atZone(now.zone)
            return if (target.isAfter(now)) target else sunday.plusWeeks(1).atTime(time).atZone(now.zone)
        }
        val today = now.toLocalDate().atTime(time).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }

    fun cutoff(day: LocalDate, now: ZonedDateTime): ZonedDateTime =
        if (weekly) minOf(now, day.atTime(time).atZone(now.zone)) else now

    fun due(day: LocalDate, now: ZonedDateTime): Boolean {
        if (weekly && day.dayOfWeek != java.time.DayOfWeek.SUNDAY) return false
        val target = day.atTime(time).atZone(now.zone)
        return enabled && !now.isBefore(target) && now.isBefore(day.plusDays(1).atTime(6, 0).atZone(now.zone))
    }
}

internal data class DailySummary(
    val income: Long, val expenses: Long, val total: Long, val count: Int,
    val leadingCategory: String?, val leadingAmount: Long
) {
    val net get() = income - expenses

    companion object {
        fun fromLedger(data: FinanceState, day: LocalDate, now: ZonedDateTime, endDay: LocalDate = day): DailySummary {
            val start = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
            val through = minOf(now.toInstant().toEpochMilli(),
                endDay.plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli() - 1)
            // The ledger is newest first. Rewind the balance to midnight, including future entries.
            var opening = data.balances.values.sum()
            val entries = mutableListOf<TransactionEntity>()
            for (entry in data.transactions) {
                if (entry.occurredAt < start) break
                when (entry.type) {
                    EntryType.INCOME -> opening -= entry.amountCents
                    EntryType.EXPENSE -> opening += entry.amountCents
                    else -> continue
                }
                if (entry.occurredAt <= through) entries.add(entry)
            }
            return calculate(opening, entries.sortedBy { it.id }, data.categories.associate { it.id to it.name })
        }

        fun calculate(opening: Long, entries: List<TransactionEntity>, names: Map<Long, String>): DailySummary {
            var income = 0L
            var expenses = 0L
            var count = 0
            val spending = mutableMapOf<Long?, Long>()
            for (entry in entries) {
                when (entry.type) {
                    EntryType.INCOME -> income += entry.amountCents
                    EntryType.EXPENSE -> {
                        expenses += entry.amountCents
                        spending[entry.categoryId] = (spending[entry.categoryId] ?: 0) + entry.amountCents
                    }
                    else -> continue
                }
                count++
            }
            val top = spending.maxByOrNull { it.value }
            return DailySummary(income, expenses, opening + income - expenses, count,
                top?.let { names[it.key] ?: "Sin categoría" }, top?.value ?: 0)
        }
    }
}
