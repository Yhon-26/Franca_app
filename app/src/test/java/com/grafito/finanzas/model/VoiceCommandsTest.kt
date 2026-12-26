package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*

class VoiceCommandsTest {
    private val today = LocalDate.of(2026, 4, 13)
    private val last = TransactionEntity(2, EntryType.EXPENSE, 1250, 2, occurredAt = 99)
    private val goal = Goal(accountId = 1, name = "Mi nueva laptop", target = 6000)
    private val data = FinanceState(accounts = listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "Yape")),
        defaultAccountId = 1, categories = listOf(CategoryEntity(1, "Transporte", ""), CategoryEntity(2, "Alimentación", "")),
        goals = listOf(goal), balances = mapOf(1L to 5000L, 2L to 2500L),
        transactions = listOf(last.copy(id = 1), last, last.copy(id = 3, type = EntryType.INCOME)))
    private fun parse(phrase: String, state: FinanceState = data) = VoiceCommands.parse(phrase, state, today = today)

    @Test fun twoExpenses() {
        for (phrase in listOf("Gasté 15 en almuerzo y 3 en pasaje", "Gasté quince soles en almuerzo y tres soles en pasaje")) {
            val rows = (parse(phrase) as VoiceCommand.PairOfExpenses).rows
            assertEquals(listOf(1500L, 300L), rows.map { it.cents })
            assertEquals(listOf(2L, 1L), rows.map { it.category })
            assertTrue(rows.all { it.day == today && it.account == 1L })
        }
        val rows = (parse("Ayer gasté 12 en taxi con Yape y 8 en comida en efectivo") as VoiceCommand.PairOfExpenses).rows
        assertTrue(rows.all { it.day == today.minusDays(1) })
        assertEquals(listOf(2L, 1L), rows.map { it.account })
    }

    @Test fun preserveSingleAndRejectUnclear() {
        assertNull(parse("Gasté treinta y cinco en taxi"))
        assertNull(parse("Gasté diez soles y veinte céntimos en taxi"))
        for (phrase in listOf("Gasté 15 y 3", "Gasté 15 en taxi y recibí 3", "Gasté 15 en taxi y 3 en comida y 8 en taxi",
            "Corrige mi último gasto a 18 o 20", "Ahorra 90 para mi laptop", "Cuánto tengo en una cuenta inexistente")) {
            assertTrue(phrase, parse(phrase) is VoiceCommand.Guidance)
        }
    }

    @Test fun correctionAndBalance() {
        assertEquals(VoiceCommand.Correction(last, 1800), parse("Corrige mi último gasto a dieciocho soles"))
        assertEquals(VoiceCommand.Balance("Yape", 2500), parse("¿Cuánto tengo en Yape?"))
        assertTrue(parse("Corrige mi último gasto a 18", data.copy(transactions = emptyList())) is VoiceCommand.Guidance)
    }

    @Test fun savingsNeedOneGoal() {
        assertEquals(VoiceCommand.Saving(goal, 2000), parse("Ahorra 20 soles para mi laptop"))
        assertTrue(parse("Ahorra veinte para laptop", data.copy(goals = listOf(goal, goal.copy(name = "Laptop gris")))) is VoiceCommand.Guidance)
        assertTrue(parse("Ahorra veinte para laptop", data.copy(goals = listOf(goal.copy(paused = true)))) is VoiceCommand.Guidance)
    }

    @Test fun reminderIsOnlyADraft() {
        val draft = (parse("Recuérdame pagar internet el viernes") as VoiceCommand.Reminder).event
        assertEquals("Internet", draft.title)
        assertEquals(today.plusDays(4).toEpochDay(), draft.day)
        assertEquals(0L, draft.cents)
        assertEquals(0, draft.lead)
    }
}
