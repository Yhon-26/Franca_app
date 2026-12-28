package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ManualVoiceTest {
    private val today = LocalDate.of(2026, 1, 1)
    private val data = FinanceState(
        accounts = listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "Yape"), AccountEntity(3, "Interbank")),
        categories = listOf(CategoryEntity(1, "Transporte", "", EntryType.EXPENSE),
            CategoryEntity(2, "Alimentación", "", EntryType.EXPENSE), CategoryEntity(3, "Ventas", "", EntryType.INCOME),
            CategoryEntity(4, "Salud", "", EntryType.EXPENSE)))
    private fun parse(text: String) = ManualVoice.parse(text, data, today)

    @Test fun expense() {
        assertEquals(SpokenMovement(EntryType.EXPENSE, 1500, 1, null, 2, "Almuerzo", today),
            parse("Gasté 15 soles en almuerzo en efectivo."))
        assertEquals(500L, parse("Cinco soles de pasaje en efectivo")?.cents)
        assertEquals(1L, parse("Gasté 5 soles en un taxi")?.category)
    }

    @Test fun splitExpenseVerbNeedsASeparateRecognizedConcept() {
        val taxi = SpokenMovement(EntryType.EXPENSE, 1500, 1, null, 1, "Taxi", today)
        assertEquals(taxi, parse("Gas de 15 soles en taxi en efectivo"))
        assertEquals(taxi, parse("Gasté quince soles en taxi en efectivo"))
        assertEquals("Gas", parse("Gas de 15 soles en efectivo")?.concept)
        assertEquals("Gas", parse("Pagué 15 soles de gas en efectivo")?.concept)
        assertEquals("Gas de en casa", parse("Gas de 15 soles en casa en efectivo")?.concept)
    }

    @Test fun dates() {
        assertEquals(SpokenMovement(EntryType.EXPENSE, 3500, null, null, 4, "Farmacia", today.minusDays(1)),
            parse("Ayer gasté treinta y cinco soles en farmacia"))
        assertEquals(today.minusDays(3), parse("El lunes pagué 25 en taxi")?.day)
        assertEquals(today.minusDays(2), parse("Anteayer pagué S/ 12.50 de pasaje")?.day)
    }

    @Test fun income() {
        assertEquals(SpokenMovement(EntryType.INCOME, 20000, 2, null, 3, "Venta de libros", today),
            parse("Me pagaron doscientos soles por Yape por la venta de libros"))
        assertEquals(EntryType.INCOME, parse("Me pagaron 200 soles por Yape")?.type)
        assertEquals(EntryType.INCOME, parse("Me pagó 10 en efectivo")?.type)
    }

    @Test fun recognizesImplicitWalletAndRejectsContradictions() {
        assertEquals(2L, parse("Me yapearon 20 soles")?.account)
        assertEquals(3L, parse("Plineé veinte soles en taxi")?.account)
        assertNull(parse("Me yapearon 15 en efectivo"))
        assertNull(parse("Pagué 10 soles con 20 soles"))
    }

    @Test fun internalTransfers() {
        assertEquals(SpokenMovement(EntryType.TRANSFER, 10000, 3, 2, null, "", today),
            parse("Transferí 100 soles de Interbank a Yape"))
        assertEquals(3L, parse("Pasé 20 soles de Yape a Plin")?.destination)
        assertEquals(2L, parse("Transferí 10 a Plin desde Yape")?.account)
    }

    @Test fun decimals() {
        for (phrase in listOf("12.50", "12,50", "doce soles con cincuenta céntimos", "12 punto 5", "12 soles con 50")) {
            assertEquals(phrase, 1250L, parse("Gasté $phrase en taxi")?.cents)
        }
        assertEquals(5L, parse("Pagué cinco céntimos")?.cents)
        assertEquals(12345L, parse("Pagué ciento veintitrés soles con 45 céntimos")?.cents)
    }

    @Test fun rejectsAmbiguityAndMissingAmounts() {
        for (phrase in listOf("Cancelar", "No gasté 10", "Gasté 10 o 20", "Gasté 0 soles", "Gasté -5",
            "Gasté 1.234 soles", "Pagué 15 dólares", "Mañana gastaré 50", "Gasté 100 en Yape y Plin",
            "Transferí 50 a Yape", "Pasé 10 de Yape a Yape", "Pagué 20 y recibí 30", "Gasté 10 en BCP",
            "Gasté 15 y 20", "Ayer hoy gasté 15", "Gasté dos mil soles", "Gasté un montón")) {
            assertNull(phrase, parse(phrase))
        }
    }
}
