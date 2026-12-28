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

class DebtTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName == "com.grafito.finanzas.validation")
    }
    private val repo get() = FinanceDatabase.get(app).repository
    private val today = LocalDate.now().toEpochDay()
    private val ana = Debt(person = "Ana", receivable = true, principal = 12550, due = today + 3, concept = "Viaje")
    private val leo = Debt(person = "Leo", receivable = false, principal = 8000, due = today - 1, concept = "Entradas")
    private fun seed(vararg loans: Debt, dark: Boolean = false) = runBlocking {
        val prefs = UserPreferences(app)
        prefs.setOpenQuick(false)
        prefs.setDarkAppearance(dark)
        prefs.setHomeLayout(HomeLayout().moved(HomeSection.DEBTS, -HomeSection.entries.indexOf(HomeSection.DEBTS)))
        repo.restore(BackupSnapshot(listOf(AccountEntity(1, "Efectivo", 80000)), emptyList(),
            listOf(TransactionEntity(1, EntryType.EXPENSE, 1000, 1)), emptyList(), 1, debts = loans.toList()))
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

    private fun capture(name: String) {
        ui.waitForIdle()
        android.os.SystemClock.sleep(450)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val scaled = Bitmap.createScaledBitmap(screenshot, 420, screenshot.height * 420 / screenshot.width, true)
        File(app.getExternalFilesDir(null), "$name.png").outputStream().use {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun checkLedger() = runBlocking {
        val snapshot = repo.snapshot()
        assertEquals(80000L, snapshot.accounts.single().openingBalanceCents)
        assertEquals(1000L, snapshot.transactions.single().amountCents)
    }

    private fun amount(field: String, text: String) {
        tap(field)
        waitFor("Aplicar importe")
        text.forEach { digit ->
            ui.onNodeWithContentDescription(if (digit == '.') "Separador decimal" else digit.toString()).performClick()
        }
        tap("Aplicar importe")
    }

    @Test fun creationFromWallet() {
        seed()
        ui.onNodeWithContentDescription("Cuentas").performClick()
        tap("Deudas y préstamos")
        tap("Nueva deuda o préstamo")
        tap("Debo")
        ui.onNodeWithText("Persona").performTextInput("Leo")
        amount("Importe original", "80.50")
        capture("deuda-nueva")
        tap("Guardar registro")
        waitFor("Leo")
        ui.waitUntil(5000) { runBlocking { repo.snapshot().debts.singleOrNull()?.principal == 8050L } }
        assertFalse(runBlocking { repo.snapshot().debts.single().receivable })
        checkLedger()
    }

    @Test fun partialThenSettle() {
        seed(ana, leo)
        tap("Ver detalle")
        waitFor("Leo")
        ui.onNodeWithText("Saldadas").assertIsDisplayed()
        capture("deudas")
        tap("Pagar")
        ui.onNodeWithText("Ana").assertDoesNotExist()
        tap("Cobrar")
        ui.onNodeWithText("Leo").assertDoesNotExist()
        tap("Ana")
        tap("Registrar abono")
        amount("Importe del abono", "25.50")
        waitFor("Quedará pendiente · S/ 100.00")
        capture("deuda-abono")
        tap("Guardar abono")
        waitFor("Pendientes")
        tap("Ana")
        waitFor("Abonado · S/ 25.50")
        tap("Registrar abono")
        tap("Todo lo pendiente")
        tap("Guardar abono")
        waitFor("Saldadas")
        tap("Ana")
        waitFor("Saldada")
        tap("Deshacer último")
        tap("Confirmar")
        waitFor("Pendientes")
        assertEquals(10000L, runBlocking { repo.snapshot().debts.single { it.id == ana.id }.remaining })
        checkLedger()
    }

    @Test fun overpaymentAndRemoval() {
        seed(leo, dark = true)
        tap("Ver detalle")
        tap("Leo")
        tap("Registrar abono")
        amount("Importe del abono", "81")
        ui.onNodeWithText("Guardar abono").assertIsNotEnabled()
        capture("deuda-limite")
        ui.onNodeWithContentDescription("Cerrar deudas").performClick()
        tap("Eliminar")
        tap("Cancelar")
        tap("Eliminar")
        tap("Confirmar")
        waitFor("Pendientes")
        assertTrue(runBlocking { repo.snapshot().debts.isEmpty() })
        checkLedger()
    }

    @Test fun backupAndConflictingChanges() {
        seed(ana, leo)
        runBlocking {
            val paid = ana.pay(500)
            assertTrue(repo.changeDebt(ana, paid))
            assertFalse(repo.changeDebt(ana, paid))
            val snapshot = repo.snapshot()
            val password = "prueba-local-123".toCharArray()
            val backup = BackupCipher.encrypt(snapshot.encode(), password)
            val legacy = org.json.JSONObject(String(snapshot.encode())).apply { remove("debts") }
            repo.restore(BackupSnapshot.decode(legacy.toString().toByteArray()))
            assertTrue(repo.snapshot().debts.isEmpty())
            repo.restore(BackupSnapshot.decode(BackupCipher.decrypt(backup, password)))
            assertEquals(snapshot.debts, repo.snapshot().debts)
        }
        checkLedger()
    }
}
