package com.grafito.finanzas.model

import org.junit.Assert.*
import org.junit.Test

class PlinReceiptParserTest {
    @Test fun onlyInterbankReceivedChannel() {
        val channel = "ibk_plin_received_channel"
        assertTrue(PlinReceiptParser.accepts("pe.com.interbank.mobilebanking", channel))
        assertFalse(PlinReceiptParser.accepts("other", channel))
        assertFalse(PlinReceiptParser.accepts("pe.com.interbank.mobilebanking", "other"))
    }

    @Test fun extractsOnePaymentFromBothNotificationBodies() {
        val text = "Te plinearon S/ 1.00"
        assertEquals(100L, PlinReceiptParser.amountCents(listOf(text, text)))
        assertEquals(1250L, PlinReceiptParser.amountCents(listOf("Te plinearon S/12,50")))
        assertNull(PlinReceiptParser.amountCents(listOf(text, "Te plinearon S/ 2.00")))
    }

    @Test fun rejectsOtherMessages() {
        listOf("Plineaste S/ 1.00", "Te plinearon S/ 0.00", "Te plinearon S/ 1.00 pendiente",
            "Te plinearon S/ 1.00 y S/ 2.00", "Te plinearon S/ 1.001").forEach {
            assertNull(PlinReceiptParser.amountCents(listOf(it)))
        }
    }
}
