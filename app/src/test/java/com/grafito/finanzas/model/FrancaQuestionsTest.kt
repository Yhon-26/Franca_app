package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class FrancaQuestionsTest {
    private val today = LocalDate.of(2026, 3, 2)
    private val zone = ZoneId.of("America/Lima")
    private fun time(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private val payment = TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1,
        note = "Taxi", occurredAt = time(today), recipientKey = "private")
    private val data = FinanceState(
        accounts = listOf(AccountEntity(1, "Yape"), AccountEntity(2, "Interbank")),
        balances = mapOf(1L to 5000L, 2L to 2000L),
        categories = listOf(CategoryEntity(1, "Transporte", ""), CategoryEntity(2, "Alimentación", "")),
        transactions = listOf(payment, payment.copy(id = 2, amountCents = 2000, categoryId = 2, accountId = 2,
            occurredAt = time(today.minusDays(1))), payment.copy(id = 3, occurredAt = time(today.minusDays(2))),
            payment.copy(id = 4, type = EntryType.INCOME, amountCents = 6000, categoryId = null),
            payment.copy(id = 5, type = EntryType.TRANSFER, amountCents = 5000, toAccountId = 2),
            payment.copy(id = 6, occurredAt = time(today.plusDays(1)))))
    private fun ask(text: String, state: FinanceState = data, budget: SmartBudget? = null) =
        FrancaQuestions.answer(text, state, budget, today, zone)

    @Test fun categoriesAndDates() {
        assertEquals("S/ 20.00", ask("¿Cuánto gasté en comida este mes?").value)
        assertEquals("S/ 25.00", ask("Muéstrame todos mis pagos de transporte").value)
        assertEquals("S/ 12.50", ask("Cuánto gasté el mes pasado").value)
        assertEquals("S/ 20.00", ask("Gastos con Plin ayer").value)
        assertEquals("S/ 12.50", ask("¿Cuánto gasté esta semana?").value)
        assertEquals("S/ 60.00", ask("¿Cuánto recibí esta semana?").value)
        assertEquals("S/ 50.00", ask("¿Cuál es mi saldo en Yape?").value)
    }

    @Test fun privateRecipientAndMerchant() {
        val result = ask("¿A quién le he yapeado más dinero?")
        assertEquals("S/ 25.00", result.value)
        assertFalse(result.title.contains("private"))
        assertFalse(result.title.contains("Taxi"))
        val key = RecipientHistory.plin(listOf("Plineaste S/ 12.50 a Tambo"))
        val shop = payment.copy(note = "Tambo", recipientKey = key)
        assertEquals("Tambo", ask("¿A quién le he yapeado más dinero?", data.copy(transactions = listOf(shop))).title)
        assertEquals("Sin destinatarios", ask("¿A quién le he yapeado más dinero?",
            data.copy(transactions = listOf(payment.copy(recipientKey = null)))).value)
    }

    @Test fun budgetsAndSavings() {
        val budget = SmartBudget.calculate(today, zone, emptyList(), emptyMap(), 30000)
        val state = data.copy(goals = listOf(Goal(accountId = 1, name = "Viaje", target = 5000, history = listOf(Contribution(4500)))))
        assertEquals("S/ 25.00", ask("¿Cuánto puedo gastar hasta fin de mes?", state, budget).value)
        assertEquals("S/ 10.00", ask("¿Cuánto puedo gastar hoy?", state, budget).value)
        assertEquals("Sin presupuesto", ask("¿Cuánto puedo gastar hoy?").value)
        assertEquals("S/ 0.00", ask("Disponible hoy", state.copy(balances = emptyMap()), budget).value)
    }

    @Test fun alertsOrLargestCategory() {
        val budget = SmartBudget.calculate(today, zone, emptyList(), emptyMap(), null)
        val q = "¿En qué estoy gastando demasiado?"
        assertEquals("Alimentación", ask(q).title)
        assertTrue(ask(q).detail.contains("no indica"))
        assertEquals("Transporte", ask(q, data, budget.copy(alerts =
            listOf(SpendingAlert(1, "Transporte", 4500, 1500, 2)))).title)
    }

    @Test fun unknownFiltersAndAmbiguity() {
        for (q in listOf("borra mis gastos", "¿Cuánto gasté en joyería?", "Gastos en transporte y comida",
                "Cuánto gasté en joyería con Yape", "Gastos de ayer y hoy", "Gastos de enero", "Cuánto gasté en Yape y Plin", "Hola"))
            assertEquals(q, "Necesito más detalle", ask(q).value)
        assertEquals("S/ 0.00", ask("¿Cuánto gasté hoy?", data.copy(transactions = emptyList())).value)
    }
}
