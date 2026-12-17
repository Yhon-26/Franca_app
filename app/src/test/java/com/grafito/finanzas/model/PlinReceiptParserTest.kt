package com.grafito.finanzas.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlinReceiptParserTest {
    private val income = "Te plinearon S/ 1.00"
    private val expense = "Plineaste S/ 1.00 a Persona E Prueba C"

    @Test fun distinguishesDirectionsForSameAmount() {
        assertEquals(PlinReceiptParser.Payment(100, false), PlinReceiptParser.read(listOf(income, income)))
        assertEquals(PlinReceiptParser.Payment(100, true), PlinReceiptParser.read(listOf(expense, expense)))
        assertNull(PlinReceiptParser.read(listOf(income, expense)))
    }

    @Test fun acceptsInterbankIncomeWithSenderAndNoSpaceAfterCurrency() {
        val named = "Ana María Pérez Ruiz te plineó S/1.00"
        val expected = PlinReceiptParser.Payment(100, false)
        assertEquals(expected, PlinReceiptParser.read(listOf(named)))
        assertEquals(expected, PlinReceiptParser.read(listOf(income, named)))
        assertEquals(expected, PlinReceiptParser.read(listOf("Ana P. te plineo S/ 1,00")))
        assertNull(PlinReceiptParser.read(listOf("Ana no te plineó S/1.00")))
        assertNull(PlinReceiptParser.read(listOf("Ana te plineó S/1.00 pendiente")))
        assertNull(PlinReceiptParser.read(listOf(named, expense)))
    }

    @Test fun acceptsLocalAmountsAndExpandedText() {
        assertEquals(PlinReceiptParser.Payment(1250, false), PlinReceiptParser.read(listOf("Te plinearon S/12,50")))
        assertEquals(PlinReceiptParser.Payment(123450, true),
            PlinReceiptParser.read(listOf("Plineaste S/ 1,234.50 a José M.", "Plineaste S/1,234.50")))
    }

    @Test fun acceptsBlankPreviewAndLineBreaksWithoutMergingMultiplePayments() {
        val expanded = "Ana Pérez\nte plineó\u202fS/ 1.00"
        assertEquals(PlinReceiptParser.Payment(100, false), PlinReceiptParser.read(listOf(" ", expanded)))
        assertNull(PlinReceiptParser.read(listOf("$income\n$expense")))
        assertNull(PlinReceiptParser.read(listOf("", " ")))
    }

    @Test fun rejectsOtherMessagesAndConflictingAmounts() {
        assertNull(PlinReceiptParser.read(listOf(income, "Te plinearon S/ 2.00")))
        assertNull(PlinReceiptParser.read(listOf(expense, "Plineaste S/ 2.00 a Ana")))
        listOf("Te plinearon S/ 0.00", "Te plinearon S/ 1.00 pendiente",
            "Te plinearon S/ 1.00 y S/ 2.00", "Te plinearon S/ 1.001",
            "Plineaste S/ 1.00 a Ana S/ 2.00", "Plineaste S/ 1.00 a Ana pendiente",
            "Plineaste S/ 0", "Pagaste S/ 1.00", "Plin enviado · S/ 1.00").forEach {
            assertNull(PlinReceiptParser.read(listOf(it)))
        }
    }
}
