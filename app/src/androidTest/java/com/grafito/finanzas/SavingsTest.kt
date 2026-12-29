package com.grafito.finanzas

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

class SavingsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName == "com.grafito.finanzas.validation")
    }
    private val repo get() = FinanceDatabase.get(app).repository
    private val today = LocalDate.now().toEpochDay()
    private val trip = Goal(accountId = 1, name = "Viaje", target = 200000, icon = "✈️",
        created = today - 20, deadline = today + 60, history = listOf(Contribution(40000)))
    private fun seed(vararg goals: Goal, dark: Boolean = false) = runBlocking {
        val prefs = UserPreferences(app)
        prefs.setOpenQuick(false)
        prefs.setDarkAppearance(dark)
        prefs.setHomeLayout(HomeLayout().moved(HomeSection.GOALS, -3))
        repo.restore(BackupSnapshot(listOf(AccountEntity(1, "Efectivo", 80000)), emptyList(),
            listOf(TransactionEntity(1, EntryType.INCOME, 350000, 1),
                TransactionEntity(2, EntryType.EXPENSE, 180000, 1)), emptyList(), 1, goals = goals.toList()))
        ui.activityRule.scenario.recreate()
        waitFor("Saldo total")
    }

    @After fun resetSimulatedLayout() = runBlocking {
        UserPreferences(app).setHomeLayout(HomeLayout())
        UserPreferences(app).setDarkAppearance(false)
    }

    private fun waitFor(label: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(label: String) {
        waitFor(label)
        val node = ui.onAllNodesWithText(label).onLast()
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }

    private fun open() {
        ui.onNodeWithContentDescription("Abrir metas de ahorro").performClick()
        waitFor("Reservado · " + Money.format(runBlocking { repo.snapshot().goals.sumOf { it.reserved } }))
        tap(if (runBlocking { repo.snapshot().goals.isEmpty() }) "Nueva meta" else "Viaje")
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        android.os.SystemClock.sleep(450)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val scaled = Bitmap.createScaledBitmap(screenshot, 420, screenshot.height * 420 / screenshot.width, true)
        File(app.getExternalFilesDir(null), "$name.png").outputStream().use {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun upgrade() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("upgrade") == "true")
        waitFor("Saldo total")
        val previous = runBlocking { repo.snapshot() }
        assertEquals(listOf(1250L, 20000L), previous.transactions.sortedBy { it.id }.map { it.amountCents })
        assertTrue(previous.goals.isEmpty())
        assertEquals(listOf("Efectivo", "Yape"), previous.accounts.map { it.name })
    }

    @Test fun creation() {
        seed()
        open()
        tap("Viaje")
        capture("meta-formulario")
        tap("Objetivo")
        for (digit in "2000") ui.onNodeWithContentDescription(digit.toString()).performClick()
        capture("meta-pad")
        tap("Aplicar importe")
        tap("Ahorro inicial (opcional)")
        ui.waitUntil(10000) { ui.onNodeWithContentDescription("Monto").isDisplayed() }
        ui.onNodeWithContentDescription("Monto").performTextReplacement("400")
        tap("Aplicar importe")
        ui.onNodeWithText("Guardar meta").assertIsDisplayed()
        capture("meta-teclado")
        tap("Guardar meta")
        waitFor("Mi ahorro")
        tap("Pausar")
        waitFor("Reactivar")
        capture("meta-pausa")
        tap("Reactivar")
        tap("Editar")
        ui.onNodeWithText("Nombre").performTextReplacement("Cusco")
        tap("Guardar meta")
        waitFor("Cusco")
        tap("Eliminar")
        tap("Eliminar meta")
        ui.waitUntil(5000) { runBlocking { repo.snapshot().goals.isEmpty() } }
    }

    @Test fun highlights() {
        seed(trip, trip.copy(id = java.util.UUID.randomUUID().toString(), name = "Laptop", icon = "💻", color = 2, target = 400000))
        waitFor("Viaje")
        capture("meta-inicio")
        tap("Viaje")
        waitFor("Plan de ahorro")
        capture("meta-plan")
    }

    @Test fun reserves() {
        seed(trip)
        open()
        tap("Aportar o retirar")
        tap("S/ 50")
        tap("Confirmar importe")
        waitFor("Mi ahorro")
        capture("meta-aportes")
        val updated = runBlocking { repo.snapshot().goals.single() }
        assertEquals(45000L, updated.saved)
        tap("Aportar o retirar")
        tap("Retirar")
        tap("S/ 10")
        tap("Confirmar importe")
        waitFor("Mi ahorro")
        runBlocking {
            val current = repo.snapshot().goals.single()
            assertEquals(44000L, current.saved)
            assertNotNull(repo.changeGoal(updated, current))
            assertNotNull(repo.changeGoal(null, Goal(accountId = 1, name = "Laptop", target = 400000,
                history = listOf(Contribution(206001)))))
            assertNotNull(repo.changeGoal(current, current.copy(history = listOf(Contribution(-1)))))
            val correction = current.copy(history = current.history.dropLast(1) + Contribution(-2000))
            assertNull(repo.changeGoal(current, correction))
            assertEquals(43000L, repo.snapshot().goals.single().saved)
            assertNull(repo.changeGoal(correction, correction.copy(history = correction.history.dropLast(1))))
            assertEquals(45000L, repo.snapshot().goals.single().saved)
            assertEquals(2, repo.snapshot().transactions.size)
        }
    }

    @Test fun budgetCap() {
        val full = trip.copy(target = 300000, history = listOf(Contribution(249900)))
        seed(full)
        runBlocking {
            val month = java.time.YearMonth.now()
            repo.setMonthlyBudget(month, 10000000)
        }
        val card = ui.onNode(hasText("Disponible para hoy") and hasText("S/ 1.00"))
        ui.waitUntil(10000) { card.isDisplayed() }
        assertEquals(2, runBlocking { repo.snapshot().transactions.size })
        capture("meta-presupuesto")
    }

    @Test fun projection() {
        seed(trip.copy(deadline = today - 1), dark = true)
        open()
        waitFor("Vas por detrás del plazo previsto.")
        ui.onAllNodesWithText("Plazo vencido", substring = true).onLast().assertExists()
        capture("meta-oscura")
        assertEquals(5000L, ManualVoice.savingsAmount("cincuenta soles"))
        assertNull(ManualVoice.savingsAmount("50 o 100"))
    }

    @Test fun milestones() {
        seed(trip.copy(history = emptyList(), target = 40000))
        open()
        for (percent in listOf(25, 50, 75)) {
            tap("Aportar o retirar")
            tap("S/ 100")
            tap("Confirmar importe")
            waitFor("¡Llegaste al $percent %!")
            tap("Continuar")
        }
    }

    @Test fun completion() {
        seed(trip.copy(target = 50000))
        open()
        tap("Aportar o retirar")
        tap("S/ 100")
        tap("Confirmar importe")
        waitFor("Continuar")
        capture("meta-logro")
        tap("Continuar")
        tap("Archivar y liberar reserva")
        ui.waitUntil(5000) { runBlocking { repo.snapshot().goals.single().archived } }
        assertEquals(0L, runBlocking { repo.snapshot().goals.single().reserved })
    }

    @Test fun reopen() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("reopen") == "true")
        waitFor("Viaje")
        assertEquals(40000L, runBlocking { repo.snapshot().goals.single().saved })
    }

    @Test fun backup() {
        seed(trip)
        runBlocking {
            val original = repo.snapshot()
            val password = "prueba-local-123".toCharArray()
            val encrypted = BackupCipher.encrypt(original.encode(), password)
            repo.restore(original.copy(goals = emptyList()))
            repo.restore(BackupSnapshot.decode(BackupCipher.decrypt(encrypted, password)))
            assertEquals(original.goals, repo.snapshot().goals)
        }
        ui.activityRule.scenario.recreate()
        waitFor("Viaje")
    }
}
