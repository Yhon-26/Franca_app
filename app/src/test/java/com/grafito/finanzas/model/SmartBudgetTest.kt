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

    @Test fun spendsAgainstOpeningAllowanceWithoutCountingTodayTwice() {
        val result = budget(expense(today.minusDays(1), 10_000), expense(today, 1250), limit = 80_000)
        assertEquals(14, result.daysLeft)
        assertEquals(5_000L, result.todayLimit)
        assertEquals(3_750L, result.availableToday(90_000))
        assertEquals(1_000L, result.availableToday(1_000))
        assertEquals(0L, result.availableToday(-500))
        assertEquals(68_750L, result.remaining)
        assertNull(budget(expense(today, 100)).availableToday(500))
    }

    @Test fun nextDayRedistributesTheRemainderAndNeverShowsNegativeAmounts() {
        val rows = arrayOf(expense(today, 5700), expense(today.plusDays(2), 1000))
        assertEquals(0L, budget(*rows, limit = 14_000).availableToday(9999))
        assertEquals(638L, budget(*rows, limit = 14_000, date = today.plusDays(1)).availableToday(9999))
        assertEquals(0L, budget(*rows, limit = 100).availableToday(9999))
        val leap = LocalDate.of(2024, 2, 29)
        assertEquals(870L, budget(expense(leap, 130), limit = 1000, date = leap).availableToday(2000))
    }

    @Test fun comparesOnlyMatchingWeekdaysAcrossYearBoundary() {
        val first = LocalDate.of(2026, 1, 1)
        val result = budget(expense(first, 500), expense(first.minusDays(3), 300),
            expense(first.minusDays(5), 600), expense(first.minusDays(7), 200),
            expense(first.minusDays(10), 150), expense(first.plusDays(1), 500), date = first).home
        assertEquals(800L, result.weekSpent)
        assertEquals(350L, result.previousWeek)
        assertEquals(500L, result.todaySpent)
    }

    @Test fun comparesSameNumberOfDaysInShorterMonths() {
        val day = LocalDate.of(2026, 3, 31)
        val result = budget(expense(day, 400), expense(day.minusDays(3), 150),
            expense(day.minusMonths(1), 300), date = day).home
        assertEquals(28, result.comparableDays)
        assertEquals(150L, result.comparableMonth)
        assertEquals(300L, result.previousMonth)
    }

    @Test fun estimatesOnlyUnpaidRecurringExpensesWithoutChangingTheAllowance() {
        val first = expense(today.minusMonths(2).plusDays(2), 2000).copy(note = "Teléfono")
        val second = expense(today.minusMonths(1).plusDays(2), 2000).copy(note = "telefono")
        val result = budget(first, second, limit = 14_000)
        assertEquals(1000L, result.availableToday(10000))
        assertEquals(today.plusDays(2), result.home.upcoming.single().date)
        assertEquals(2000L, result.home.pending)
        assertEquals(0L, budget(first, second, expense(today, 2100).copy(note = "Teléfono")).home.pending)
        assertEquals(0L, budget(first, second.copy(amountCents = 2200)).home.pending)
        assertEquals(0L, budget(first, second, second).home.pending)
    }

    @Test fun leapDayAndMonthEndsAreClampedToTheLocalCalendar() {
        val end = LocalDate.of(2024, 3, 31)
        val result = budget(expense(end.minusMonths(1), 10000), expense(end.minusMonths(2), 10000),
            expense(end, 12500), date = end, limit = 15000)
        assertEquals(2500L, result.daily)
        assertEquals(10000L, result.alerts.single().average)
    }
}
