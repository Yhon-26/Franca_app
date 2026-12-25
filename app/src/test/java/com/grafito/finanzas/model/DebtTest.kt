package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import org.junit.Assert.*
import org.junit.Test

class DebtTest {
    private val loan = Debt(person = "Ana", receivable = true, principal = 12550)

    @Test fun exactCents() {
        val updated = loan.pay(2550)
        assertEquals(10000L, updated.remaining)
        assertEquals(0L, updated.pay(10000).remaining)
        assertEquals(12550L, loan.remaining)
    }

    @Test fun rejectsOverpaymentAndInvalidRecords() {
        for (amount in listOf(-1L, 0L, 12551L)) assertTrue(runCatching { loan.pay(amount) }.isFailure)
        for (bad in listOf(loan.copy(person = " "), loan.copy(principal = 0), loan.copy(due = -1),
            loan.copy(payments = listOf(Contribution(12551))))) assertTrue(runCatching { bad.validate() }.isFailure)
    }

    @Test fun pendingAmountsNeverChangeAvailableMoney() {
        val state = FinanceState(balances = mapOf(1L to 1000L), debts = listOf(loan, loan.copy(receivable = false).pay(50)))
        assertEquals(1000L, state.available)
    }
}
