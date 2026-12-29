package com.grafito.finanzas

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import com.grafito.finanzas.ui.screens.*
import com.grafito.finanzas.ui.theme.FrancaTheme
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class VoiceCommandDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>().also { check(it.packageName.endsWith(".validation")) }
    private val repo = FinanceRepository(FinanceDatabase.get(app))
    private val last = TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Taxi", recipientKey = "a".repeat(64))
    private val goal = Goal(accountId = 1, name = "Laptop", target = 15000)
    private val data = FinanceState(accounts = listOf(AccountEntity(1, "Yape", 10000)), defaultAccountId = 1,
        transactions = listOf(last), goals = listOf(goal), balances = mapOf(1L to 8750L),
        categories = listOf(CategoryEntity(1, "Transporte", ""), CategoryEntity(2, "Alimentación", "")))
    // Let Compose v2 dispatch the save continuation before reading through the same repository mutex.
    private val confirmed = AtomicBoolean()
    private fun awaitConfirmation() = compose.waitUntil(10_000) { confirmed.get() }

    private fun snapshot() = runBlocking { repo.snapshot() }

    @Before fun seed() = runBlocking {
        repo.restore(BackupSnapshot(data.accounts, data.categories, data.transactions, emptyList(), 1, goals = data.goals))
    }

    private fun dictate(phrase: String) {
        val speech: suspend () -> String? = { phrase }
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                CompositionLocalProvider(LocalManualSpeech provides speech) {
                    QuickAddSheet(data, editing = null, onDismiss = {}, onDelete = {},
                        confirmVoice = { command -> repo.confirmVoice(command).also { confirmed.set(true) } },
                        onSave = { _, _, _, _, _, _, _, _, _ -> error("Se esperaba revisión") })
                }
            }
        }
        compose.onNodeWithContentDescription("Dictar movimiento").performClick()
    }

    @Test fun dictatedQuestionIncludesExpensesOnlyAndDoesNotWrite() {
        val now = System.currentTimeMillis()
        val rows = listOf(last.copy(occurredAt = now),
            last.copy(id = 2, amountCents = 1800, occurredAt = now, categoryId = 2, note = "Almuerzo"),
            last.copy(id = 3, amountCents = 5000, occurredAt = now, type = EntryType.TRANSFER, toAccountId = 2))
        val state = data.copy(transactions = rows, accounts = data.accounts + AccountEntity(2, "Efectivo"))
        val speech: suspend () -> String? = { "¿Cuánto gasté hoy?" }
        val before = snapshot().transactions
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                CompositionLocalProvider(LocalManualSpeech provides speech) {
                    QuestionsDialog(state, null, {}, {})
                }
            }
        }
        compose.onNodeWithContentDescription("Dictar pregunta").assertHasClickAction().performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("S/ 30.50").isDisplayed() }
        assertEquals(before, snapshot().transactions)
    }

    @Test fun batchConfirmationAndRollback() {
        val phrase = "Gasté 15 en almuerzo y 3 en pasaje"
        val pair = VoiceCommands.parse(phrase, data) as VoiceCommand.PairOfExpenses
        val invalid = pair.copy(rows = listOf(pair.rows.first(), pair.rows.last().copy(account = 999L)))
        assertTrue(runCatching { runBlocking { repo.confirmVoice(invalid) } }.isFailure)
        assertEquals(listOf(last), snapshot().transactions)
        dictate(phrase)
        compose.onNodeWithText("Total · S/ 18.00").assertIsDisplayed()
        assertEquals(1, snapshot().transactions.size)
        compose.onNodeWithText("Guardar dos gastos").performClick()
        awaitConfirmation()
        assertTrue(snapshot().transactions.size == 3)
        assertEquals(listOf(300L, 1250L, 1500L), snapshot().transactions.map { it.amountCents }.sorted())
    }

    @Test fun correctionPreservesOriginalAndRejectsStaleData() {
        val phrase = "Corrige mi último gasto a 18 soles"
        dictate(phrase)
        assertEquals(last, snapshot().transactions.single())
        compose.onNodeWithText("Confirmar corrección").performClick()
        awaitConfirmation()
        assertTrue(snapshot().transactions.single().amountCents == 1800L)
        assertEquals(last.copy(amountCents = 1800), snapshot().transactions.single())
        val stale = VoiceCommand.Correction(last, 2000)
        assertNotNull(runBlocking { repo.confirmVoice(stale) })
        assertEquals(1800L, snapshot().transactions.single().amountCents)
    }

    @Test fun savingOnlyReservesMoney() {
        dictate("Ahorra 20 soles para mi laptop")
        assertEquals(0L, snapshot().goals.single().saved)
        compose.onNodeWithText("Confirmar aporte").performClick()
        awaitConfirmation()
        assertTrue(snapshot().goals.single().saved == 2000L)
        assertEquals(listOf(last), snapshot().transactions)
        val updated = snapshot().goals.single()
        assertNotNull(runBlocking { repo.confirmVoice(VoiceCommand.Saving(updated, 9000)) })
    }

    @Test fun readOnlyBalance() {
        dictate("¿Cuánto tengo en Yape?")
        compose.onNodeWithText("Saldo · Yape").assertIsDisplayed()
        compose.onNodeWithText("S/ 87.50").assertIsDisplayed()
        compose.onNodeWithText("Entendido").performClick()
        assertEquals(listOf(last), snapshot().transactions)
    }

    @Test fun reminderRequiresAmount() {
        dictate("Recuérdame pagar internet el viernes")
        compose.onNodeWithText("Guardar evento").assertIsNotEnabled()
        compose.onNodeWithText("Importe previsto").performScrollTo().performClick()
        compose.onNodeWithContentDescription("6").performClick()
        compose.onNodeWithContentDescription("0").performClick()
        compose.onNodeWithText("Aplicar importe").performClick()
        assertTrue(snapshot().events.isEmpty())
        compose.onNodeWithText("Guardar evento").performClick()
        awaitConfirmation()
        assertTrue(snapshot().events.size == 1)
        val event = snapshot().events.single()
        assertEquals("Internet", event.title)
        assertEquals(0, event.lead)
        assertEquals(6000L, event.cents)
        assertEquals(listOf(last), snapshot().transactions)
    }
}
