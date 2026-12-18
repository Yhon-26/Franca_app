package com.grafito.finanzas.model

import com.grafito.finanzas.data.OwnTransfers
import com.grafito.finanzas.data.YapeSuggestion
import org.junit.Assert.*
import org.junit.Test

class OwnTransfersTest {
    private val sent = YapeSuggestion("plin-a", 100, 60_000, outgoing = true,
        partyKey = OwnTransfers.partyKey(listOf("Plineaste S/ 1.00 a Ana M Pérez R"), true, true))
    private val income = YapeSuggestion("b", 100, 59_000,
        partyKey = OwnTransfers.partyKey(listOf("Yape! ANA PEREZ te envió un pago por S/ 1"), false, false))
    private val reverse = YapeSuggestion("plin-c", 450, 12_000,
        partyKey = OwnTransfers.partyKey(listOf("Ana María Pérez Ríos te plineó S/4.50"), true, false))

    @Test fun pairsInEitherOrderAndRecognizesReversePaymentIndependently() {
        assertNotNull(sent.partyKey)
        assertEquals(sent.partyKey, income.partyKey)
        assertEquals(sent.partyKey, reverse.partyKey)
        for (rows in listOf(listOf(sent, income, reverse), listOf(reverse, income, sent))) {
            val result = OwnTransfers.group(rows)
            assertEquals(2, result.size)
            assertEquals(income, result.single { it.outgoing }.counterpart)
            assertTrue(result.single { !it.outgoing }.fromYape)
        }
    }

    @Test fun refusesAmbiguousUnrelatedOrLatePairs() {
        for (rows in listOf(listOf(sent, income, income.copy(id = "c")),
            listOf(sent, sent.copy(id = "plin-d"), income), listOf(sent, income.copy(amountCents = 101)),
            listOf(sent, income.copy(partyKey = "different")), listOf(sent, income.copy(receivedAt = 90_001)),
            listOf(sent, reverse.copy(receivedAt = 60_000, amountCents = 100)))) {
            assertEquals(rows, OwnTransfers.group(rows))
        }
    }

    @Test fun recognizesOnlyKnownSendersForSingleIncomingPlin() {
        val confirmed = sent.copy(ownTransfer = true, pending = false)
        assertFalse(OwnTransfers.group(listOf(reverse)).single().fromYape)
        assertTrue(OwnTransfers.group(listOf(confirmed, reverse)).single().fromYape)
        assertFalse(OwnTransfers.group(listOf(confirmed, reverse.copy(partyKey = null))).single().fromYape)
    }
}
