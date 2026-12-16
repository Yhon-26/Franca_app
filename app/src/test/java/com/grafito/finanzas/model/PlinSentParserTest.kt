package com.grafito.finanzas.model

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class PlinSentParserTest {
    private val receipt = listOf("Plineo exitoso", "S/", "1", "Persona de prueba",
        "15 Dic 2026 · 08:40 PM", "Celular", "999 999 999 - Plin", "Cuenta de cargo",
        "Cuenta de prueba", "Código de operación", "01234567", "Compartir", "Volver a Plin")

    @Test fun parsesSeparateAmountAndPeruvianTime() {
        val payment = requireNotNull(PlinSentParser.read(receipt))
        assertEquals(100L, payment.cents)
        assertEquals(Instant.parse("2026-12-16T01:40:00Z").toEpochMilli(), payment.time)
        assertTrue(payment.fingerprint.matches(Regex("[0-9a-f]{64}")))
        val decimal = receipt.map { if (it == "1") "12,50" else it }
        assertEquals(1250L, PlinSentParser.read(decimal)?.cents)
    }

    @Test fun identifiesAnOperationAcrossRepeatedFrames() {
        val original = requireNotNull(PlinSentParser.read(receipt))
        assertEquals(original, PlinSentParser.read(receipt - "Compartir"))
        val another = receipt.map { if (it == "01234567") "01234568" else it }
        assertNotEquals(original.fingerprint, PlinSentParser.read(another)?.fingerprint)
    }

    @Test fun rejectsUnconfirmedIncompleteOrAmbiguousScreens() {
        for (field in listOf("Plineo exitoso", "S/", "1", "01234567", "15 Dic 2026 · 08:40 PM", "Volver a Plin")) {
            assertNull(PlinSentParser.read(receipt - field))
        }
        assertNull(PlinSentParser.read(receipt + receipt))
        assertNull(PlinSentParser.read(receipt + "S/ 10"))
    }
}
