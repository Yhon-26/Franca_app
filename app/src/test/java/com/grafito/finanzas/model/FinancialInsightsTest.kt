package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class FinancialInsightsTest {
    private val zone = ZoneId.of("America/Lima")
    private val today = LocalDate.of(2026, 3, 15)
    private fun time(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun row(day: LocalDate, amount: Long = 1990, note: String = "Música") =
        TransactionEntity(day.toEpochDay(), EntryType.EXPENSE, amount, 1, categoryId = 1,
            note = note, occurredAt = time(day))
    private val base = FinanceState(categories = listOf(CategoryEntity(1, "Comidas", "")))
    private fun inspect(rows: List<TransactionEntity>, limit: Long? = null, day: LocalDate = today) =
        financialInsights(base.copy(transactions = rows), limit, day, zone)

    @Test fun comparesEqualDaysAtMonthEnd() {
        val end = today.withDayOfMonth(31)
        val result = inspect(listOf(row(end, 5000), row(today, 12300), row(today.minusMonths(1), 10000)), day = end)
        assertEquals(28, result.comparableDays)
        assertEquals(23L, result.changes.single().percent)
        assertEquals(2300L, result.changes.single().difference)
        assertEquals(17300L, result.spent)
        assertNull(result.projection)
    }

    @Test fun futureIncomeAndTransfersStayOut() {
        val day = row(today)
        val result = inspect(listOf(day.copy(type = EntryType.TRANSFER), day.copy(type = EntryType.INCOME),
            row(today.plusDays(1)), row(today.minusMonths(1))))
        assertEquals(0L, result.spent)
        assertTrue(result.changes.isEmpty())
        assertNull(result.projection)
    }

    @Test fun firstDayStrictlyAboveBudget() {
        val result = inspect(listOf(row(today, 15000)), 20000)
        assertEquals(31000L, result.projection)
        assertEquals(today.withDayOfMonth(21), result.crossing)
        for (limit in listOf(null, 10000L, 31000L)) assertNull(inspect(listOf(row(today, 15000)), limit).crossing)
        assertNull(inspect(listOf(row(today.withDayOfMonth(1))), 3000, today.withDayOfMonth(6)).projection)
    }

    @Test fun smallPurchasesUseCentsAndNeverMutateTheLedger() {
        val data = inspect(listOf(row(today, 1000), row(today, 1001), row(today, 503), row(today, 499)))
        assertEquals(2002L, data.smallTotal)
        assertEquals(501L, data.reduction(25))
        assertEquals(1001L, data.reduction(50))
        assertEquals(3003L, data.spent)
    }

    @Test fun requiresThreeConsecutiveChargesInOneAccount() {
        val rows = (0L..2L).map { row(today.minusMonths(it)) }
        assertEquals(today.plusMonths(1), inspect(rows).payments.single().next)
        for (invalid in listOf(rows.drop(1), rows + rows.last(), rows.map { it.copy(note = "Pago con Yape") },
            rows.drop(1) + row(today, 2000), rows.drop(1) + row(today).copy(accountId = 2),
            rows.drop(1) + row(today.minusDays(4)), rows.take(2) + row(today.minusMonths(3)))) {
            assertTrue(inspect(invalid).payments.isEmpty())
        }
        val existing = CalendarEvent(title = "Música", day = today.toEpochDay(), cents = 1990, account = 1,
            interval = 1, monthly = true)
        assertTrue(financialInsights(base.copy(transactions = rows, events = listOf(existing)), null, today, zone).payments.isEmpty())
    }

    @Test fun goalAdvancesAreNetOfWithdrawals() {
        val goal = Goal(accountId = 1, name = "Laptop", target = 50000, history = listOf(
            Contribution(10000, time(today.minusMonths(1))), Contribution(5000, time(today)),
            Contribution(-1000, time(today)), Contribution(8000, time(today.plusDays(1)))))
        val result = financialInsights(base.copy(goals = listOf(goal, goal.copy(paused = true))), null, today, zone)
        assertEquals(4000L, result.advances.single().net)
        assertEquals(14000L, result.advances.single().saved)
    }
}
