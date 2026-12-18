package com.grafito.finanzas.model

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class SmartBudgetTest {
    private val zone = ZoneId.of("America/Lima")
    private val today = LocalDate.of(2026, 3, 18)
    private fun expense(date: LocalDate, cents: Long, id: Long? = 1L) =
        BudgetExpense(id, cents, date.atStartOfDay(zone).toInstant().toEpochMilli())
    private fun budget(vararg rows: BudgetExpense, limit: Long? = null, date: LocalDate = today) =
        SmartBudget.calculate(date, zone, rows.toList(), mapOf(1L to "Transporte", 2L to "Alimentación"), limit)

    @Test fun ignoresMissingMonthsAndNeedsTwoComparisons() {
        val now = expense(today, 20_000)
        val last = expense(today.minusMonths(1), 10_000)
        val result = budget(now, last, expense(today.minusMonths(4), 1_000))
        assertTrue(result.alerts.isEmpty())
        assertNull(result.suggested)
        val two = budget(now, last, expense(today.minusMonths(3), 6_000))
        assertEquals(8_000L, two.suggested)
        assertEquals(12_000L, two.alerts.single().excess)
        assertEquals(2, two.alerts.single().months)
    }

    @Test fun comparesTheSameDaysButSuggestsFromFullMonths() {
        val result = budget(expense(today.minusMonths(2), 8_000), expense(today.minusMonths(1), 8_000),
            expense(today.minusMonths(1).plusDays(1), 40_000), expense(today, 10_000),
            expense(today, 1_200, null), expense(today.plusDays(1), 40_000))
        assertEquals(28_000L, result.suggested)
        assertEquals(11_200L, result.spent)
        assertEquals(2_000L, result.alerts.single().excess)
        assertEquals(8_000L, result.alerts.single().average)
    }

    @Test fun bothThresholdsMustBeReached() {
        fun check(mean: Long, spent: Long) = budget(expense(today.minusMonths(2), mean),
            expense(today.minusMonths(1), mean), expense(today, spent)).alerts.isNotEmpty()
        assertFalse(check(1_000, 2_999))
        assertFalse(check(10_000, 12_499))
        assertTrue(check(10_000, 12_500))
        assertTrue(check(1_000, 3_000))
    }

    @Test fun limitsAndProjectionUseWholeCents() {
        fun at(value: Long) = budget(expense(today, value), limit = 10_000)
        assertEquals(0, at(7999).level)
        assertEquals(80, at(8000).level)
        assertEquals(100, at(10000).level)
        assertEquals(100, at(10001).level)
        assertEquals(142L, at(8000).daily)
        assertEquals(0L, at(10001).daily)
        assertEquals(13_777L, at(8000).forecast)
        assertNull(budget(date = today.withDayOfMonth(6)).forecast)
        assertNull(budget(date = today.withDayOfMonth(31)).forecast)
    }

    @Test fun leapDayAndMonthEndsAreClampedToTheLocalCalendar() {
        val end = LocalDate.of(2024, 3, 31)
        val result = budget(expense(end.minusMonths(1), 10000), expense(end.minusMonths(2), 10000),
            expense(end, 12500), date = end, limit = 15000)
        assertEquals(2500L, result.daily)
        assertEquals(10000L, result.alerts.single().average)
    }
}
