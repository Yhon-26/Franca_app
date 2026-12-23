package com.grafito.finanzas.model

import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibleMoneyTest {
    @Test fun speaksWholeSolesAndFractions() {
        assertEquals("0 soles", Money.spoken(0))
        assertEquals("1 sol", Money.spoken(100))
        assertEquals("1 sol con 1 céntimo", Money.spoken(101))
        assertEquals("menos 0 soles con 5 céntimos", Money.spoken(-5))
        assertEquals("menos 12 soles con 50 céntimos", Money.spoken(-1250))
    }

    @Test fun numericShortcutsStillMatchNotesAndMultipleTerms() {
        val first = TransactionEntity(1, EntryType.EXPENSE, 1250, 1, note = "Café", occurredAt = 1)
        val second = first.copy(id = 2, amountCents = 300, note = "Bus 12.50")
        val search = MovementSearch(listOf(first, second), emptyMap(), emptyMap())
        assertEquals(listOf(first, second), search.filter("12.50", null))
        assertEquals(listOf(first), search.filter("12.50 cafe", null))
        assertEquals(listOf(second), search.filter("12 bus 3", null))
        assertEquals(emptyList<TransactionEntity>(), search.filter("12 bus 4", null))
    }
}
