package com.grafito.finanzas.model

import com.grafito.finanzas.data.RecipientHistory
import org.junit.Assert.*
import org.junit.Test

class RecipientHistoryTest {
    private fun plin(name: String) = RecipientHistory.plin(listOf("Plineaste S/ 10.00 a $name"))
    private fun yape(name: String) = RecipientHistory.yape(listOf("¡Yapeaste!", "S/ 3.50", name, "Número de operación"))

    @Test fun namesAreNormalizedAndSeparatedByProvider() {
        val key = requireNotNull(plin("Ana María Pérez"))
        assertEquals(64, key.length)
        assertEquals(key, RecipientHistory.plin(listOf("Plineaste S/ 2.00 a ANA  MARIA PEREZ")))
        assertNotEquals(key, plin("Ana María Pérez R"))
        assertNotEquals(key, yape("Ana María Pérez"))
        assertNotEquals(yape("Ana Maria Perez"), yape("Ana Maria PerezZ"))
        assertEquals(requireNotNull(yape("Ana María Pérez")), yape("Destinatario: ANA MARIA PEREZ"))
    }

    @Test fun skipsUnusableRecipients() {
        listOf("Número de operación", "Fecha y hora", "17 dic. 2026", "12345678", "Yape").forEach { assertNull(yape(it)) }
        assertNull(plin("Ana..."))
        assertNull(RecipientHistory.plin(listOf("Ana Pérez te plineó S/1.00")))
        assertNull(RecipientHistory.yape(listOf("Para: Ana", "Para: Rosa")))
    }

    @Test fun requiresRecentConsistentChoices() {
        assertNull(RecipientHistory.predict(emptyList()))
        assertEquals(1L, RecipientHistory.predict(listOf(1L)))
        assertNull(RecipientHistory.predict(listOf(2L, 1L, 1L)))
        assertEquals(2L, RecipientHistory.predict(listOf(2L, 2L, 1L, 1L, 1L)))
        assertNull(RecipientHistory.predict(listOf(2L, 1L, 1L, 2L, 1L)))
    }
}
