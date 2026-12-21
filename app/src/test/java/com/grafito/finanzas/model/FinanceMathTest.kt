package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class FinanceMathTest {
    @Test fun interactiveReportsExcludeTransfersAndPreserveUncategorizedExpenses() {
        val month = YearMonth.of(2028, 2)
        val zone = ZoneId.of("America/Lima")
        val time = FinanceMath.monthRange(month, zone).first
        val entries = listOf(
            TransactionEntity(1, EntryType.INCOME, 4100, 1, occurredAt = time),
            TransactionEntity(2, EntryType.EXPENSE, 700, 1, occurredAt = time),
            TransactionEntity(3, EntryType.EXPENSE, 200, 1, categoryId = 1, occurredAt = time),
            TransactionEntity(4, EntryType.TRANSFER, 900, 1, 2, occurredAt = time),
            TransactionEntity(5, EntryType.INCOME, 200, 1, occurredAt = time - 1))
        fun ids(scope: ReportScope) = FinanceMath.reportEntries(entries, ReportSelection(month, scope), zone).map { it.id }
        assertEquals(listOf(1L), ids(ReportScope.INCOME))
        assertEquals(listOf(2L, 3L), ids(ReportScope.EXPENSE))
        assertEquals(listOf(2L), ids(ReportScope.CATEGORY))
    }

    @Test fun weeklyDetailsReconcileWithChartAcrossShortAndLeapMonths() {
        val zone = ZoneId.of("America/Lima")
        for (month in listOf(YearMonth.of(2027, 2), YearMonth.of(2028, 2), YearMonth.of(2027, 4), YearMonth.of(2027, 12))) {
            val entries = (0..month.lengthOfMonth() + 1).map { day ->
                val start = month.atDay(1).plusDays(day - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
                TransactionEntity(day + 1L, EntryType.EXPENSE, 100L + day, 1, occurredAt = start)
            }
            val weeks = FinanceMath.spendingTrend(entries, month, zone, month.atEndOfMonth()).weeks
            val details = weeks.flatMap { week ->
                val selection = ReportSelection(month, ReportScope.WEEK, firstDay = week.firstDay)
                val rows = FinanceMath.reportEntries(entries, selection, zone)
                assertEquals(week.lastDay, selection.lastDay)
                assertEquals(week.cents, rows.sumOf { it.amountCents })
                rows
            }
            assertEquals(entries.drop(1).dropLast(1), details)
        }
    }

    @Test fun transfersPreserveTotalAndOpeningIsNotIncome() {
        val cash = AccountEntity(1, "Efectivo", 10_000)
        val yape = AccountEntity(2, "Yape", 2_000)
        val entries = listOf(
            TransactionEntity(1, EntryType.INCOME, 5_000, 1),
            TransactionEntity(2, EntryType.EXPENSE, 150, 1),
            TransactionEntity(3, EntryType.TRANSFER, 3_000, 1, 2))
        val balances = FinanceMath.accountBalances(listOf(cash, yape), entries)
        assertEquals(mapOf(1L to 11_850L, 2L to 5_000L), balances)
        assertEquals(16_850L, balances.values.sum())
        assertEquals(MonthlyTotals(5_000, 150), FinanceMath.monthlyTotals(entries, Long.MIN_VALUE..Long.MAX_VALUE))
    }

    @Test fun monthBoundaryUsesLocalYearAndMonth() {
        val january = FinanceMath.monthRange(YearMonth.of(2027, 1), ZoneId.of("America/Lima"))
        val start = ZonedDateTime.parse("2027-01-01T00:00:00-05:00").toInstant().toEpochMilli()
        val nextMonth = ZonedDateTime.parse("2027-02-01T00:00:00-05:00").toInstant().toEpochMilli()
        val entries = listOf(
            TransactionEntity(type = EntryType.INCOME, amountCents = 100, accountId = 1, occurredAt = start - 1),
            TransactionEntity(type = EntryType.INCOME, amountCents = 200, accountId = 1, occurredAt = start),
            TransactionEntity(type = EntryType.EXPENSE, amountCents = 300, accountId = 1, occurredAt = nextMonth - 1),
            TransactionEntity(type = EntryType.EXPENSE, amountCents = 400, accountId = 1, occurredAt = nextMonth)
        )
        assertEquals(MonthlyTotals(200, 300), FinanceMath.monthlyTotals(entries, january))
    }

    @Test fun monthlyReportTotalsReconcileWithCategoryDetails() {
        val range = FinanceMath.monthRange(YearMonth.of(2027, 2), ZoneId.of("America/Lima"))
        val entries = listOf(
            TransactionEntity(1, EntryType.EXPENSE, 500, 1, categoryId = 1, occurredAt = range.first),
            TransactionEntity(2, EntryType.EXPENSE, 750, 1, categoryId = 1, occurredAt = range.last),
            TransactionEntity(3, EntryType.EXPENSE, 300, 1, occurredAt = range.first),
            TransactionEntity(4, EntryType.INCOME, 2000, 1, categoryId = 2, occurredAt = range.first),
            TransactionEntity(5, EntryType.TRANSFER, 800, 1, toAccountId = 2, occurredAt = range.first),
            TransactionEntity(6, EntryType.EXPENSE, 100, 1, categoryId = 1, occurredAt = range.first - 1),
            TransactionEntity(7, EntryType.EXPENSE, 100, 1, occurredAt = range.last + 1)
        )
        val report = FinanceMath.monthlyReport(entries, range)
        assertEquals(MonthlyTotals(2000, 1550), report.totals)
        assertEquals(listOf(CategorySpending(1L, 1250), CategorySpending(null, 300)), report.expensesByCategory)
        assertEquals(listOf(1L, 2L), FinanceMath.reportExpenses(entries, range, 1).map { it.id })
        assertEquals(listOf(3L), FinanceMath.reportExpenses(entries, range, null).map { it.id })
    }

    @Test fun trendComparesEquivalentDaysAndKeepsLocalWeekBoundaries() {
        val zone = ZoneId.of("America/Lima")
        val march = YearMonth.of(2028, 3)
        fun expense(month: YearMonth, day: Int, cents: Long, type: String = EntryType.EXPENSE) =
            TransactionEntity(type = type, amountCents = cents, accountId = 1,
                occurredAt = month.atDay(day).atStartOfDay(zone).toInstant().toEpochMilli())
        val prior = march.minusMonths(1)
        val entries = listOf(
            expense(prior, 7, 1_500), expense(prior, 8, 500), expense(prior, 29, 700),
            expense(march, 7, 2_000), expense(march, 8, 1_000), expense(march, 31, 900),
            expense(march, 6, 6_000, EntryType.INCOME)
        )
        val trend = FinanceMath.spendingTrend(entries, march, zone, LocalDate.of(2028, 3, 8))
        assertEquals(8, trend.throughDay)
        assertEquals(3_000L, trend.comparedExpense)
        assertEquals(2_000L, trend.previousExpense)
        assertEquals(listOf(2_000L, 1_000L, 0L, 0L, 900L), trend.weeks.map { it.cents })
        assertEquals(SpendingWeek(29, 31, 900), trend.weeks.last())
        val shorterPrevious = FinanceMath.spendingTrend(entries, march, zone, LocalDate.of(2028, 3, 31))
        assertEquals(29, shorterPrevious.throughDay)
        assertEquals(3_000L, shorterPrevious.comparedExpense)
        assertEquals(2_700L, shorterPrevious.previousExpense)

        val completed = FinanceMath.spendingTrend(entries, march, zone, LocalDate.of(2028, 4, 1))
        assertNull(completed.throughDay)
        assertEquals(3_900L, completed.comparedExpense)
        assertEquals(2_700L, completed.previousExpense)
    }
}
