package com.grafito.finanzas.model

import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DailySummaryTest {
    private val evening = DailySchedule(true, 1200)
    private val now = ZonedDateTime.of(2026, 12, 31, 20, 0, 0, 0, ZoneId.of("America/Lima"))

    private val weekly = DailySchedule(true, 1260, weekly = true)

    @Test fun weekStartsOnMondayAcrossYearsAndRollsOverAfterSunday() {
        val sunday = now.plusDays(3).withHour(21)
        assertEquals(now.minusDays(3).toLocalDate(), sunday.toLocalDate().weekStart())
        assertEquals(sunday, weekly.next(now))
        assertEquals(sunday, weekly.next(sunday.minusSeconds(1)))
        assertEquals(sunday.plusWeeks(1), weekly.next(sunday))
        assertEquals("9:00 p. m.", weekly.label)
    }

    @Test fun onlySundayIsEligibleAndLateDeliveryPreservesTheCutoff() {
        val sunday = now.plusDays(3).withHour(21)
        val day = sunday.toLocalDate()
        assertFalse(weekly.due(day, sunday.minusSeconds(1)))
        assertFalse(weekly.due(day.minusDays(1), sunday.minusDays(1)))
        assertTrue(weekly.due(day, sunday.plusHours(5)))
        assertEquals(sunday, weekly.cutoff(day, sunday.plusHours(5)))
        assertFalse(weekly.due(day, sunday.plusHours(9)))
        assertFalse(weekly.copy(enabled = false).due(day, sunday))
    }

    @Test fun weeklyPreviewIgnoresOtherWeeksAndLaterSundaySpending() {
        val sunday = now.plusDays(3).withHour(21)
        val start = sunday.minusDays(6).withHour(0).toInstant().toEpochMilli()
        val end = sunday.toInstant().toEpochMilli()
        val entries = listOf(
            TransactionEntity(4, EntryType.EXPENSE, 300, 1, occurredAt = end + 1),
            TransactionEntity(3, EntryType.EXPENSE, 500, 1, occurredAt = end),
            TransactionEntity(2, EntryType.INCOME, 2000, 1, occurredAt = start),
            TransactionEntity(1, EntryType.EXPENSE, 100, 1, occurredAt = start - 1))
        val totals = DailySummary.fromLedger(FinanceState(transactions = entries, balances = mapOf(1L to 1100L)),
            sunday.toLocalDate().weekStart(), sunday, sunday.toLocalDate())
        assertEquals(2, totals.count)
        assertEquals(1500L, totals.net)
        assertEquals(1400L, totals.total)
    }

    @Test fun usesLocalEveningAndRollsOverAtYearEnd() {
        assertEquals("8:00 p. m.", evening.label)
        assertEquals(now, evening.next(now.minusSeconds(1)))
        assertEquals(now.plusDays(1), evening.next(now))
        assertEquals("12:00 a. m.", DailySchedule(true, 0).label)
        assertEquals("12:15 p. m.", DailySchedule(true, 735).label)
    }

    @Test fun delayedDeliveryKeepsItsDateAndRejectsStaleOrEarlyRuns() {
        val day = now.toLocalDate()
        assertFalse(evening.due(day, now.minusMinutes(1)))
        assertTrue(evening.due(day, now))
        assertTrue(evening.due(day, now.plusHours(5)))
        assertFalse(evening.due(day, now.plusHours(10)))
        assertFalse(evening.copy(enabled = false).due(day, now))
    }

    @Test fun scheduleFollowsLocalClockAcrossDaylightSaving() {
        val before = ZonedDateTime.of(2026, 3, 7, 21, 0, 0, 0, ZoneId.of("America/New_York"))
        assertEquals(20, evening.next(before).hour)
        assertEquals(22, java.time.Duration.between(before, evening.next(before)).toHours())
    }

    @Test fun separatesDailyNetFromTotalAndGroupsTheLargestCategory() {
        fun row(type: String, cents: Long, category: Long?) =
            TransactionEntity(type = type, amountCents = cents, accountId = 1, categoryId = category)
        val result = DailySummary.calculate(12000, listOf(
            row(EntryType.INCOME, 8500, null), row(EntryType.EXPENSE, 1000, 2),
            row(EntryType.EXPENSE, 1500, 2), row(EntryType.EXPENSE, 1700, 1),
            row(EntryType.TRANSFER, 5000, null), row(EntryType.EXPENSE, 300, null)),
            mapOf(1L to "Transporte", 2L to "Alimentación"))
        assertEquals(4000, result.net)
        assertEquals(16000, result.total)
        assertEquals(5, result.count)
        assertEquals(2500, result.leadingAmount)
        assertEquals("Alimentación", result.leadingCategory)
    }

    @Test fun emptyDayKeepsTheBalanceAndDoesNotInventACategory() {
        val summary = DailySummary.calculate(-500, emptyList(), emptyMap())
        assertEquals(0, summary.net)
        assertEquals(-500, summary.total)
        assertNull(summary.leadingCategory)
    }
}
