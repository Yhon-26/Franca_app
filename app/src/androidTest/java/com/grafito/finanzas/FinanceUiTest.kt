package com.grafito.finanzas

import android.app.Notification
import android.app.NotificationManager
import com.grafito.finanzas.notifications.BudgetMonitor
import com.grafito.finanzas.notifications.DailySummaryWorker
import com.grafito.finanzas.model.DailySchedule
import androidx.work.WorkManager
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import java.time.ZonedDateTime
import android.app.Activity
import android.app.Application
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityNodeInfo
import android.net.Uri
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.FinanceMath
import com.grafito.finanzas.model.HomeLayout
import com.grafito.finanzas.model.HomeSection
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.ui.screens.reportMonthLabel
import com.grafito.finanzas.ui.theme.FrancaLightColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.io.File
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

/** Runs only in the separate .validation application; never clears the user's debug installation. */
class FinanceUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var repository: FinanceRepository
    private val fixture = object : ExternalResource() {
        override fun before() = runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            check(app.packageName.endsWith(".validation"))
            repository = FinanceRepository(FinanceDatabase.get(app))
            repository.restore(BackupSnapshot(
                listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "Yape", 10_000)),
                listOf(CategoryEntity(1, "Transporte", "", EntryType.EXPENSE), CategoryEntity(2, "Ventas", "", EntryType.INCOME)),
                emptyList(), emptyList(), 2))
            UserPreferences(app).setOpenQuick(false)
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    @Before
    fun waitForInitialData() {
        val balance = compose.onNodeWithText("Saldo total")
        compose.waitUntil(10_000) { balance.isDisplayed() }
    }

    private fun withHomeLayout(test: (Application, UserPreferences) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.homeLayout.first() }
        try {
            test(app, prefs)
        } finally {
            runBlocking { prefs.setHomeLayout(original) }
        }
    }

    private fun editHome() {
        compose.onNodeWithContentDescription("Personalizar Inicio").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Guardar diseño").isDisplayed() }
        compose.waitForIdle()
    }

    @Test fun homeDesignPersistsAndLimitsRecentRows() = withHomeLayout { app, prefs ->
        val now = System.currentTimeMillis()
        runBlocking {
            repository.restore(repository.snapshot().copy(transactions = (1L..8L).map {
                TransactionEntity(it, EntryType.EXPENSE, 100, 2, categoryId = 1, note = "Viaje $it", occurredAt = now - it * 60000)
            }))
        }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Viaje 1").fetchSemanticsNodes().isNotEmpty() }
        editHome()
        compose.onNodeWithText("Compacta").performClick()
        compose.onNodeWithContentDescription("Mostrar Atajos").performClick()
        repeat(2) {
            compose.onNodeWithContentDescription("Mover Últimos movimientos").performClick()
            compose.onNodeWithText("Subir").performClick()
        }
        compose.onNodeWithTag("home-sections").performScrollToKey("count")
        compose.onNodeWithText("3").performScrollTo().performClick()
        compose.onNodeWithText("3").assertIsSelected()
        compose.waitForIdle()
        capturePreview(app, "inicio-editor.png")
        compose.onNodeWithText("Guardar diseño").performClick()
        compose.waitUntil(5000) { runBlocking { prefs.homeLayout.first().compact } }
        val layout = runBlocking { prefs.homeLayout.first() }
        assertEquals(HomeSection.RECENT, layout.order.first())
        assertEquals(setOf(HomeSection.SHORTCUTS), layout.hidden)
        assertEquals(3, layout.recentCount)
        compose.activityRule.scenario.recreate()
        waitForInitialData()
        compose.onNodeWithText("Ver saldos por cuenta").assertDoesNotExist()
        compose.onNodeWithText("Viaje 3").assertIsDisplayed()
        compose.onNodeWithText("Viaje 4").assertDoesNotExist()
        Thread.sleep(600)
        capturePreview(app, "inicio-personalizado.png")
        compose.onNodeWithText("Ver todos").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Viaje 4").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(8, runBlocking { repository.snapshot().transactions.size })
    }

    @Test fun homeDesignCancelAndReset() = withHomeLayout { _, prefs ->
        val custom = HomeLayout(compact = true, recentCount = 10).toggle(HomeSection.SETUP)
        runBlocking { prefs.setHomeLayout(custom) }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Ver saldos por cuenta").fetchSemanticsNodes().isEmpty() }
        editHome()
        compose.onNodeWithText("Completa").performClick()
        compose.onNodeWithContentDescription("Cancelar cambios").performClick()
        compose.onNodeWithText("Guardar diseño").assertDoesNotExist()
        assertEquals(custom, runBlocking { prefs.homeLayout.first() })
        editHome()
        compose.onNodeWithTag("home-sections").performScrollToKey("count")
        compose.onNodeWithText("Restablecer diseño").performScrollTo().performClick()
        compose.onNodeWithText("Guardar diseño").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Ver saldos por cuenta").isDisplayed() }
        assertEquals(HomeLayout(), runBlocking { prefs.homeLayout.first() })
    }

    @Test fun homeDarkDesignKeepsDraftAndTenRows() = withHomeLayout { app, prefs ->
        val dark = runBlocking { prefs.darkAppearance.first() }
        try {
            val now = System.currentTimeMillis()
            runBlocking {
                prefs.setDarkAppearance(true)
                repository.restore(repository.snapshot().copy(transactions = (1L..11L).map {
                    TransactionEntity(it, EntryType.EXPENSE, 250, 2, categoryId = 1, note = "Taxi $it", occurredAt = now - it * 60000)
                }))
            }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Taxi 5").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Taxi 6").assertDoesNotExist()
            editHome()
            compose.onNodeWithTag("home-sections").performScrollToKey("count")
            compose.onNodeWithText("10").performScrollTo().performClick()
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10000) { compose.onNodeWithText("Guardar diseño").isDisplayed() }
            compose.onNodeWithTag("home-sections").performScrollToKey("count")
            compose.onNodeWithText("10").performScrollTo().assertIsSelected()
            assertEquals(5, runBlocking { prefs.homeLayout.first().recentCount })
            compose.waitForIdle()
            capturePreview(app, "inicio-oscuro.png")
            compose.onNodeWithText("Guardar diseño").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Taxi 10").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Taxi 10").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Taxi 11").assertDoesNotExist()
        } finally { runBlocking { prefs.setDarkAppearance(dark) } }
    }

    @Test fun homeDragChangesOrder() = withHomeLayout { _, prefs ->
        editHome()
        compose.onNodeWithContentDescription("Mover Atajos").performTouchInput {
            swipe(center, center.copy(y = center.y - height * 1.45f), durationMillis = 450)
        }
        compose.onNodeWithText("Guardar diseño").performClick()
        compose.waitUntil(5000) { !compose.onNodeWithText("Guardar diseño").isDisplayed() }
        assertEquals(HomeSection.SHORTCUTS, runBlocking { prefs.homeLayout.first().order.first() })
    }

    @Test fun homeHiddenSectionsKeepPendingPayments() = withHomeLayout { app, prefs ->
        runBlocking {
            prefs.setHomeLayout(HomeLayout(hidden = HomeSection.entries.toSet()))
            val id = java.util.UUID.randomUUID().toString().replace("-", "").repeat(2)
            assertTrue(YapeInbox(FinanceDatabase.get(app)).record(YapeSuggestion(id, 1250, System.currentTimeMillis())))
        }
        compose.waitUntil(5000) { compose.onNodeWithText("Yape por revisar").isDisplayed() }
        compose.onNodeWithText("Saldo total").assertIsDisplayed()
        compose.onNodeWithText("Configurar Yape y Plin").assertDoesNotExist()
        compose.onNodeWithText("Últimos movimientos").assertDoesNotExist()
        compose.onNodeWithText("Yape por revisar").performClick()
        compose.onNodeWithText("Revisar ingreso de Yape").assertIsDisplayed()
    }

    private fun openActions() {
        val plus = compose.onNodeWithContentDescription("Registrar movimiento")
        compose.waitUntil(10000) { plus.isDisplayed() }
        plus.performTouchInput { longClick() }
        compose.waitUntil(10000) { compose.onNodeWithText("Franca Voz").isDisplayed() }
    }

    @Test fun quickActionsOpenAndDismissWithoutRegistering() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = UserPreferences(app)
        val dark = runBlocking { prefs.darkAppearance.first() }
        try {
            openActions()
            compose.onNodeWithText("Importar comprobante").assertIsDisplayed()
            Thread.sleep(400)
            capturePreview(app, "diseno-menu.png")
            compose.onNodeWithContentDescription("Cerrar acciones rápidas").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Franca Voz").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("Guardar gasto").assertDoesNotExist()
            runBlocking { prefs.setDarkAppearance(true) }
            compose.onNodeWithContentDescription("Movimientos").performClick()
            openActions()
            Thread.sleep(400)
            capturePreview(app, "diseno-menu-oscuro.png")
            androidx.test.espresso.Espresso.pressBack()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Franca Voz").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("Movimientos").assertIsSelected()
            openActions()
            compose.onNode(isDialog()).performTouchInput { click(androidx.compose.ui.geometry.Offset(12f, 80f)) }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Franca Voz").fetchSemanticsNodes().isEmpty() }
            openRegisterWhenReady()
            compose.onNodeWithText("Guardar gasto").assertIsDisplayed()
            assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
        } finally { runBlocking { prefs.setDarkAppearance(dark) } }
    }

    @Test fun quickTransferWithOneAccountOpensAccountsWithoutSaving() {
        runBlocking {
            val snapshot = repository.snapshot()
            repository.restore(snapshot.copy(accounts = snapshot.accounts.take(1), defaultAccountId = 1))
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("S/ 100.00").fetchSemanticsNodes().isEmpty() }
        openActions()
        compose.onNodeWithText("Transferencia").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Mis cuentas").isDisplayed() }
        compose.onNodeWithText("Guardar transferencia").assertDoesNotExist()
        assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
    }

    @Test fun quickActionsSaveEachMovementOnlyOnce() {
        fun save(label: String, button: String, value: String, count: Int) {
            openActions()
            compose.onNodeWithText(label).performClick()
            val field = compose.onNodeWithContentDescription("Monto")
            compose.waitUntil(10000) { field.isDisplayed() }
            field.performTextInput(value)
            compose.onNodeWithText(button).assertIsEnabled().performClick()
            compose.waitUntil(10000) { runBlocking { repository.snapshot().transactions.size == count } }
            compose.waitUntil(10000) { compose.onAllNodesWithText(button).fetchSemanticsNodes().isEmpty() }
        }
        save("Registrar gasto", "Guardar gasto", "12.50", 1)
        save("Registrar ingreso", "Guardar ingreso", "200", 2)
        save("Transferencia", "Guardar transferencia", "50", 3)
        val entries = runBlocking { repository.snapshot().transactions.sortedBy { it.id } }
        assertEquals(listOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER), entries.map { it.type })
        assertEquals(listOf(1250L, 20000L, 5000L), entries.map { it.amountCents })
        assertEquals(2L, entries.last().accountId)
        assertEquals(1L, entries.last().toAccountId)
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitUntil(10000) { runBlocking { repository.snapshot().transactions.size == 2 } }
    }

    @Test fun quickReceiptUsesSystemPickerAndLocalReader() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = File(File(app.cacheDir, "receipt-fixtures").apply { mkdirs() }, "menu.png")
        val bitmap = Bitmap.createBitmap(820, 450, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 50f }
        canvas.drawText("Monto pagado", 48f, 160f, paint)
        canvas.drawText("S/ 12.50", 48f, 250f, paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.receipt-test", file)
        Intents.init()
        try {
            Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
                ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
            openActions()
            compose.onNodeWithText("Importar comprobante").performClick()
            compose.waitUntil(25000) { compose.onNodeWithText("Guardar gasto").isDisplayed() }
            Intents.intended(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            compose.onNodeWithText("12.50").assertExists()
            assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
            compose.onNodeWithText("Cancelar").performClick()
        } finally { Intents.release(); file.delete() }
    }

    private fun openRegisterWhenReady() {
        val register = compose.onNodeWithContentDescription("Registrar movimiento")
        compose.waitUntil(10_000) { register.isDisplayed() }
        register.performClick()
    }

    @Test fun darkAppearanceIsOptionalAndPersistsAcrossRecreation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val preferences = UserPreferences(app)
        val previous = runBlocking { preferences.darkAppearance.first() }

        fun checkSystemBars(light: Boolean) = compose.runOnIdle {
            val window = compose.activity.window
            val insets = WindowCompat.getInsetsController(window, window.decorView)
            assertEquals(light, insets.isAppearanceLightStatusBars)
            assertEquals(light, insets.isAppearanceLightNavigationBars)
        }

        try {
            runBlocking { preferences.setDarkAppearance(false) }
            compose.onNodeWithContentDescription("Ajustes").performClick()
            compose.onNodeWithText("Apariencia").performClick()
            val light = compose.onNodeWithText("Claro")
            val dark = compose.onNodeWithText("Oscuro")

            light.assertIsSelected()
            checkSystemBars(light = true)

            dark.performClick()
            compose.waitUntil(5_000) { runBlocking { preferences.darkAppearance.first() } }
            dark.assertIsSelected()
            checkSystemBars(light = false)

            compose.activityRule.scenario.recreate()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Oscuro") and isSelected()).fetchSemanticsNodes().isNotEmpty()
            }
            checkSystemBars(light = false)

            light.performClick()
            compose.waitUntil(5_000) { !runBlocking { preferences.darkAppearance.first() } }
            light.assertIsSelected()
            checkSystemBars(light = true)
        } finally {
            runBlocking { preferences.setDarkAppearance(previous) }
        }
    }

    @Test fun interfaceSoundSettingSurvivesRecreation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.interfaceSounds.first() }
        runBlocking { prefs.setInterfaceSounds(true) }
        try {
            compose.onNodeWithContentDescription("Ajustes").performClick()
            compose.onNodeWithText("Versión " + BuildConfig.VERSION_NAME).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Sonido y avisos").performScrollTo().performClick()
            val switch = compose.onNodeWithText("Sonidos en la app")
            switch.assertIsOn().performClick()
            compose.waitUntil(5_000) { !runBlocking { prefs.interfaceSounds.first() } }
            compose.activityRule.scenario.recreate()
            switch.assertIsOff()
            compose.onNodeWithText("Escuchar confirmación").assertDoesNotExist()
        } finally {
            runBlocking { prefs.setInterfaceSounds(original) }
        }
    }

    @Test fun deletingThenSavingShowsOnlyTheLatestTopNotice() {
        runBlocking { repository.addEntry(EntryType.EXPENSE, 250, 1, null, "Pasaje de prueba") }
        val original = compose.onNodeWithText("Pasaje de prueba")
        compose.waitUntil(10_000) { original.isDisplayed() }
        fun deleteExpense() {
            original.performScrollTo().performClick()
            compose.onNodeWithText("Eliminar movimiento").performScrollTo().performClick()
            compose.onNodeWithText("Eliminar").performClick()
            val deleted = compose.onNodeWithText("Movimiento eliminado")
            compose.waitUntil(10_000) { deleted.isDisplayed() }
            assertTrue(deleted.fetchSemanticsNode().boundsInWindow.bottom <
                compose.onNodeWithText("Saldo total").fetchSemanticsNode().boundsInWindow.top)
        }

        deleteExpense()
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitUntil(10_000) { original.isDisplayed() }
        deleteExpense()
        openRegisterWhenReady()
        compose.onNodeWithText("Ingreso").performClick()
        compose.onNodeWithContentDescription("Monto").performTextInput("4.00")
        compose.onNodeWithText("Guardar ingreso").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Ingreso guardado").isDisplayed() }
        compose.onNodeWithText("Movimiento eliminado").assertDoesNotExist()
        compose.onAllNodesWithText("Deshacer").assertCountEquals(1)
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("Deshacer").assertDoesNotExist()
        assertEquals(EntryType.INCOME, runBlocking { repository.snapshot().transactions.single().type })

        runBlocking { repository.addEntry(EntryType.EXPENSE, 250, 1, null, "Pasaje de prueba") }
        compose.waitUntil(10_000) { original.isDisplayed() }
        deleteExpense()
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("Movimiento eliminado").assertDoesNotExist()
        compose.onNodeWithText("Deshacer").assertDoesNotExist()
    }

    @Test fun balanceExpansionMovesSmoothlyAndReversesWithoutChangingMoney() {
        val toggle = compose.onNodeWithText("Ver saldos por cuenta")
        val monthly = compose.onNodeWithText("Ingresos")
        val start = monthly.fetchSemanticsNode().boundsInWindow.top
        compose.mainClock.autoAdvance = false
        try {
            toggle.performClick()
            compose.mainClock.advanceTimeBy(112)
            val middle = monthly.fetchSemanticsNode().boundsInWindow.top
            compose.mainClock.advanceTimeBy(350)
            val end = monthly.fetchSemanticsNode().boundsInWindow.top
            assertTrue(end > start)
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                assertTrue("Balance expansion: $start, $middle, $end", middle > start && middle < end)
            }
            compose.onNodeWithText("Ocultar saldos por cuenta").performClick()
            compose.mainClock.advanceTimeBy(96)
            toggle.performClick()
            compose.mainClock.advanceTimeBy(380)
            assertEquals(end, monthly.fetchSemanticsNode().boundsInWindow.top, 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("Ocultar saldos por cuenta").performClick()
        compose.onNodeWithText("S/ 100.00").assertIsDisplayed()
        assertEquals(start, monthly.fetchSemanticsNode().boundsInWindow.top, 1f)
        assertTrue(historyEntries().isEmpty())
    }

    @Test fun walletPressShrinksThenCancelRestoresWithoutOpeningRegister() {
        compose.onNodeWithContentDescription("Cuentas").performClick()
        val action = compose.onNodeWithText("Registrar")
        val label = compose.onNodeWithText("Registrar", useUnmergedTree = true)
        val original = label.fetchSemanticsNode().boundsInWindow.width
        action.performTouchInput { down(center) }
        try {
            compose.mainClock.advanceTimeBy(300)
            val pressed = label.fetchSemanticsNode().boundsInWindow.width
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                assertTrue("Expected pressed label narrower: $pressed / $original", pressed < original - 1f)
            }
        } finally {
            action.performTouchInput { cancel() }
        }
        compose.waitForIdle()
        assertEquals(original, label.fetchSemanticsNode().boundsInWindow.width, 1f)
        compose.onNodeWithContentDescription("Monto").assertDoesNotExist()
        action.performClick()
        compose.onNodeWithText("Desde Yape").assertIsDisplayed()
        compose.onNodeWithContentDescription("Monto").performTextInput("2.50")
        val save = compose.onNodeWithText("Guardar gasto")
        save.performTouchInput { down(center); advanceEventTime(150); cancel() }
        save.assertIsEnabled()
        assertTrue(historyEntries().isEmpty())
    }

    @Test fun undoRingAdvancesAndExplicitCloseKeepsTheExpense() {
        openRegisterWhenReady()
        compose.onNodeWithContentDescription("Monto").performTextInput("6.50")
        compose.onNodeWithText("Guardar gasto").performClick()
        val notice = compose.onNodeWithText("Gasto guardado")
        compose.waitUntil(10000) { notice.isDisplayed() }
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun sample(name: String, millis: Long) {
            compose.mainClock.advanceTimeBy(millis)
            compose.waitForIdle()
            Thread.sleep(120)
            capturePreview(app, name)
        }
        sample("micro-inicio.png", 120)
        sample("micro-aviso.png", 1750)
        compose.onNodeWithText("Deshacer").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar aviso").performClick()
        notice.assertDoesNotExist()
        compose.onNodeWithText("Deshacer").assertDoesNotExist()
        compose.onNodeWithText("S/ 93.50").assertIsDisplayed()
        assertEquals(650L, historyEntries().single().amountCents)
    }

    @Test fun savedMovementShowsDismissibleFeedbackAndCanBeUndone() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun saveExpense() {
            openRegisterWhenReady()
            compose.onNodeWithContentDescription("Monto").performTextInput("1.50")
            compose.onNodeWithText("Guardar gasto").performClick()
        }

        saveExpense()
        val notice = compose.onNodeWithText("Gasto guardado")
        compose.waitUntil(10_000) { notice.isDisplayed() }
        compose.onNodeWithText("Deshacer").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.isEmpty() } }

        saveExpense()
        compose.waitUntil(10_000) { notice.isDisplayed() }
        compose.onNodeWithText("Deshacer").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar aviso").assertIsDisplayed()
        assertTrue(notice.fetchSemanticsNode().boundsInWindow.bottom <
            compose.onNodeWithText("Saldo total").fetchSemanticsNode().boundsInWindow.top)
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { image ->
            try {
                File(app.getExternalFilesDir(null), "franca-aviso-guardado.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally {
                image.recycle()
            }
        }
        compose.mainClock.advanceTimeBy(5_000)
        notice.assertDoesNotExist()
        compose.onNodeWithContentDescription("Cerrar aviso").assertDoesNotExist()
        assertEquals(1, runBlocking { repository.snapshot().transactions.size })
    }

    private fun checkFormAnchors(close: String, save: String, name: String, types: Boolean) {
        val header = compose.onNodeWithContentDescription(close)
        val key = compose.onNodeWithContentDescription("5")
        val submit = compose.onNodeWithText(save)
        compose.waitUntil(10000) { header.isDisplayed() && key.isDisplayed() && submit.isDisplayed() }
        compose.waitForIdle()
        val anchors = listOf(header, key, submit) + if (types) listOf(compose.onNodeWithText("Ingreso")) else emptyList()
        fun positions() = anchors.map { it.fetchSemanticsNode().boundsInWindow.top }
        val initial = positions()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val start = header.fetchSemanticsNode().boundsInWindow
        val pad = key.fetchSemanticsNode().boundsInWindow
        val distance = pad.top - start.bottom
        val x = pad.center.x - start.left
        val y = distance * .72f
        listOf(true, false).forEach { upward ->
            header.performTouchInput {
                val from = if (upward) y else distance * .46f
                down(androidx.compose.ui.geometry.Offset(x, from))
                for (step in 1..15) {
                    moveTo(androidx.compose.ui.geometry.Offset(x, from + (if (upward) -1 else 1) * y * step / 15), 20)
                }
            }
            val during = try {
                compose.waitForIdle()
                capturePreview(app, "$name-$upward.png")
                positions()
            } finally {
                header.performTouchInput { up() }
            }
            assertEquals("Posiciones durante el arrastre ($name, arriba=$upward)", initial, during)
            assertEquals(initial, positions())
        }
    }

    @Test fun registerStaysAnchoredDuringDrag() {
        compose.onNodeWithContentDescription("Movimientos").performClick()
        openRegisterWhenReady()
        compose.onNodeWithContentDescription("5").performClick()
        checkFormAnchors("Cerrar registro", "Guardar gasto", "registro", true)
        compose.onNodeWithContentDescription("Monto").performScrollTo().assertTextContains("5")
        assertTrue(historyEntries().isEmpty())
    }

    @Test fun changedMovementCannotBeOverwrittenByOldForm() {
        val original = gestureHistory().first { it.note == "Taxi de prueba" }
        compose.onNodeWithText("Taxi de prueba").performClick()
        compose.onNodeWithContentDescription("Monto").assertTextContains("12.50")
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) { compose.onNodeWithText("Guardar cambios").isDisplayed() }
        val fresh = runBlocking { requireNotNull(repository.addEntry(original.type, 2200, original.accountId,
            original.categoryId, "Taxi corregido", original)) }
        compose.waitUntil(10000) { compose.onAllNodesWithText("Guardar cambios").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Guardar gasto").assertDoesNotExist()
        assertNull(runBlocking { repository.addEntry(original.type, 1200, original.accountId, original.categoryId,
            "Versión antigua", original) })
        assertEquals(fresh, historyEntries().single { it.id == original.id })
    }

    @Test fun editStaysAnchoredDuringDrag() {
        val entries = gestureHistory()
        compose.onNodeWithText("Taxi de prueba").performClick()
        checkFormAnchors("Cerrar registro", "Guardar cambios", "edicion", true)
        compose.onNodeWithText("Eliminar movimiento").performScrollTo().assertIsDisplayed()
        val amount = compose.onNodeWithContentDescription("Monto")
        amount.assertTextContains("12.50")
        compose.onNodeWithContentDescription("Borrar dígito").performClick()
        compose.waitUntil(5000) { amount.isDisplayed() }
        amount.assertTextContains("12.5")
        compose.onNodeWithContentDescription("9").performClick()
        amount.assertIsDisplayed().assertTextContains("12.59")
        capturePreview(ApplicationProvider.getApplicationContext(), "edicion-monto.png")
        compose.onNodeWithContentDescription("Cerrar registro").performClick()
        assertEquals(entries, historyEntries())
    }

    @Test fun transferStaysAnchoredDuringDrag() {
        openActions()
        compose.onNodeWithText("Transferencia").performClick()
        checkFormAnchors("Cerrar transferencia", "Guardar transferencia", "transferencia", false)
        assertTrue(historyEntries().isEmpty())
    }

    @Test fun widgetOpensRegisterAndPreservesDraft() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val view = compose.runOnIdle {
            com.grafito.finanzas.widgets.FrancaWidget.render(context,
                com.grafito.finanzas.widgets.QuickWidget::class.java, 5, null, false)
                .apply(context, android.widget.FrameLayout(context))
        }
        compose.runOnIdle { view.findViewById<android.view.View>(R.id.widget_register).performClick() }
        compose.waitUntil(12000) { compose.onNodeWithText("Guardar gasto").isDisplayed() }
        compose.onNodeWithContentDescription("5").performClick()
        compose.runOnIdle { view.findViewById<android.view.View>(R.id.widget_register).performClick() }
        compose.onNodeWithContentDescription("Monto").assertTextContains("5")
        assertTrue(historyEntries().isEmpty())
    }

    @Test fun customPadEditsDecimalsAndSavesOnce() {
        openRegisterWhenReady()
        fun key(label: String) = compose.onNodeWithContentDescription(label)
        fun tap(label: String) = key(label).assertIsDisplayed().performTouchInput { click() }
        val amount = key("Monto")
        val save = compose.onNodeWithText("Guardar gasto")
        tap("Separador decimal")
        tap("0")
        tap("0")
        amount.assertTextContains("0.00")
        save.assertIsNotEnabled()
        key("Borrar dígito").performTouchInput { longClick() }
        amount.assertTextContains("")
        for (digit in listOf("1", "2", "Separador decimal", "5", "9")) tap(digit)
        key("Separador decimal").assertIsNotEnabled()
        key("3").assertIsNotEnabled()
        tap("Borrar dígito")
        tap("0")
        amount.assertTextContains("12.50")
        tap("Ocultar teclado")
        key("Borrar dígito").assertDoesNotExist()
        tap("Mostrar teclado")
        amount.assertTextContains("12.50")
        save.assertIsDisplayed().assertIsEnabled()
        capturePreview(ApplicationProvider.getApplicationContext(), "registro-teclado.png")
        save.performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.isNotEmpty() } }
        val entry = runBlocking { repository.snapshot().transactions.single() }
        assertEquals(1250L, entry.amountCents)
        assertEquals(2L, entry.accountId)
    }

    @Test fun padReplacesSelectionAndRestoresDraftInDarkTheme() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.darkAppearance.first() }
        try {
            runBlocking { prefs.setDarkAppearance(true) }
            openRegisterWhenReady()
            val field = compose.onNodeWithContentDescription("Monto")
            field.performTextInput("123.45")
            field.performTextInputSelection(androidx.compose.ui.text.TextRange(1, 2))
            compose.onNodeWithContentDescription("8").performClick()
            field.assertTextContains("183.45")
            compose.onNodeWithText("Ingreso").performClick()
            compose.activityRule.scenario.recreate()
            field.assertTextContains("183.45")
            compose.onNodeWithText("Guardar ingreso").assertIsDisplayed()
            compose.onNodeWithContentDescription("Borrar dígito").assertIsDisplayed()
            Thread.sleep(450)
            capturePreview(app, "registro-teclado-oscuro.png")
            compose.onNodeWithContentDescription("Borrar monto").performClick()
            compose.onNodeWithText("Guardar ingreso").assertIsNotEnabled()
            assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
        } finally {
            runBlocking { prefs.setDarkAppearance(original) }
        }
    }

    @Test fun amountOnlyUsesDefaultAccountAndUndoRestoresBalance() {
        compose.onNodeWithText("Aún no tienes movimientos").assertIsDisplayed()
        compose.onNodeWithText("Configurar Yape y Plin").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Saldo total").performScrollTo()
        openRegisterWhenReady()
        compose.onNodeWithText("Desde Yape").assertIsDisplayed()
        compose.onNodeWithText("Nota (opcional)").assertDoesNotExist()
        compose.onNodeWithContentDescription("Monto").performTextInput("1.50")
        compose.onNodeWithText("Guardar gasto").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.size == 1 } }
        val entry = runBlocking { repository.snapshot().transactions.single() }
        assertEquals(150, entry.amountCents)
        assertEquals(2, entry.accountId)
        assertNull(entry.categoryId)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Deshacer").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Aún no tienes movimientos").assertDoesNotExist()
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.isEmpty() } }
        compose.onNodeWithText("Aún no tienes movimientos").assertIsDisplayed()
    }

    @Test fun incomeCanChooseAnotherAccountAndCategoryAndSaveANote() {
        openRegisterWhenReady()
        compose.onNodeWithText("Ingreso").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Monto").performTextInput("12.50")
        compose.onNodeWithText("A Yape").assertHasClickAction().performClick()
        compose.onNodeWithText("Yape").assertIsSelected()
        compose.onNodeWithText("Efectivo").performClick()
        compose.onNodeWithText("A Efectivo").assertIsDisplayed()
        compose.onNodeWithText("Categoría").performClick()
        compose.onNodeWithText("Registrar · Ingreso").assertIsDisplayed()
        compose.onNodeWithText("Sin categoría").assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver al formulario").performClick()
        compose.onNodeWithContentDescription("Monto").assertTextContains("12.50")
        compose.onNodeWithText("Categoría").performClick()
        compose.onNodeWithContentDescription("Buscar categoría").performTextInput("VÉNT")
        compose.onNodeWithText("Ventas").performClick()
        compose.onNodeWithText("Categoría").performClick()
        compose.onNodeWithText("Sin categoría").performClick()
        compose.onNodeWithText("Opcional").assertIsDisplayed()
        compose.onNodeWithText("Categoría").performClick()
        compose.onNodeWithText("Ventas").performClick()
        compose.onNodeWithText("Añadir nota").performScrollTo().performClick()
        compose.onNodeWithText("Nota (opcional)").performScrollTo().performTextInput("Pedido")
        compose.onNodeWithText("Guardar ingreso").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.size == 1 } }
        val entry = runBlocking { repository.snapshot().transactions.single() }
        assertEquals(EntryType.INCOME, entry.type)
        assertEquals(1L, entry.accountId)
        assertEquals(2L, entry.categoryId)
        assertEquals(1250L, entry.amountCents)
        assertEquals("Pedido", entry.note)
    }

    @Test fun shortcutPrefillsADraftAndOnlySavesOnConfirmation() {
        runBlocking {
            val initial = repository.snapshot()
            val now = System.currentTimeMillis()
            repository.restore(initial.copy(
                accounts = listOf(AccountEntity(1, "Efectivo", 135_000), AccountEntity(2, "Yape", 796_208), AccountEntity(3, "BCP")),
                categories = listOf(CategoryEntity(1, "Transporte", ""), CategoryEntity(2, "Alimentación", ""),
                    CategoryEntity(3, "Sueldo", "", EntryType.INCOME)),
                transactions = listOf(
                    TransactionEntity(1, EntryType.EXPENSE, 1000, 2, categoryId = 2, note = "Menú", occurredAt = now),
                    TransactionEntity(2, EntryType.EXPENSE, 150, 1, categoryId = 1, note = "Pasaje", occurredAt = now - 60_000),
                    TransactionEntity(3, EntryType.INCOME, 320_000, 3, categoryId = 3, occurredAt = now - 120_000)
                ),
                favorites = listOf(
                    FavoriteEntity(1, "Café", 500, 2, 1),
                    FavoriteEntity(2, "Pasaje", 350, 1, 1)
                )
            ))
        }
        compose.onNodeWithContentDescription("Inicio").assertIsSelected()
        compose.waitUntil(10_000) { compose.onNodeWithText(Money.format(1_250_058)).isDisplayed() }
        compose.onNodeWithText("+ Nuevo").performClick()
        compose.onNodeWithText("Nuevo atajo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Monto").performTextInput("15.00")
        compose.onNodeWithText("Categoría").performClick()
        compose.onNodeWithText("Alimentación").performClick()
        compose.onNodeWithText("Nombre del atajo (opcional)").performScrollTo().performTextInput("Almuerzo")
        compose.onNodeWithText("Guardar atajo").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().favorites.any { it.title == "Almuerzo" } } }
        val afterCreate = runBlocking { repository.snapshot() }
        assertEquals(3, afterCreate.transactions.size)
        assertEquals(2L, afterCreate.favorites.single { it.title == "Almuerzo" }.accountId)
        compose.onNodeWithText("Almuerzo").assertIsDisplayed()
        compose.onNodeWithText("${Money.format(1500)} · Yape").assertIsDisplayed()
        compose.onNodeWithContentDescription("Usar atajo Almuerzo").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Monto").assertTextContains("15.00")
        compose.onNodeWithText("Desde Yape").assertIsDisplayed()
        compose.onNodeWithText("Alimentación").assertIsDisplayed()
        compose.onNodeWithContentDescription("Nota").assertTextContains("Almuerzo")
        compose.onNodeWithText("Ya es un atajo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar registro").performClick()
        assertEquals(3, runBlocking { repository.snapshot().transactions.size })
        compose.onNodeWithContentDescription("Usar atajo Almuerzo").performClick()
        compose.onNodeWithText("Editar").performClick()
        compose.onNodeWithContentDescription("Monto").performTextReplacement("17.50")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithContentDescription("Monto").assertTextContains("17.50")
        compose.onNodeWithText("Guardar gasto").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.any { it.note == "Almuerzo" } } }
        val afterSave = runBlocking { repository.snapshot() }
        val saved = afterSave.transactions.single { it.note == "Almuerzo" }
        assertEquals(1750L, saved.amountCents)
        assertEquals(2L, saved.accountId)
        assertEquals(2L, saved.categoryId)
        assertEquals(afterCreate.favorites, afterSave.favorites)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Deshacer").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.size == 3 } }
    }

    @Test fun backupPickerPasswordPreviewAndRestoreComplete() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = File(app.cacheDir, "ui-roundtrip.grafito")
        val uri = Uri.fromFile(file)
        val secret = "contraseña-ficticia-123"
        Intents.init()
        try {
            Intents.intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
            Intents.intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
            compose.onNodeWithContentDescription("Ajustes").performClick()
            val backups = compose.onNodeWithText("Copias de seguridad")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Copias de seguridad").fetchSemanticsNodes().isNotEmpty() }
            backups.performScrollTo().performClick()
            compose.onNodeWithText("Crear copia cifrada").performScrollTo().performClick()
            compose.onNodeWithText("Contraseña de la copia").performTextInput(secret)
            compose.onNodeWithText("Repetir contraseña").performTextInput(secret)
            compose.onNodeWithText("Elegir dónde guardar").performClick()
            compose.waitUntil(60_000) { compose.onAllNodesWithText("Copia cifrada guardada.", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(file.exists())
            assertFalse(file.readText().contains("Yape"))
            runBlocking { repository.addAccount("Temporal", 123) }
            compose.onNodeWithText("Restaurar una copia").performScrollTo().performClick()
            compose.onNodeWithText("Contraseña de la copia").performTextInput(secret)
            compose.onNodeWithText("Revisar copia").performClick()
            compose.waitUntil(60_000) { compose.onAllNodesWithText("Revisar restauración").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(3, runBlocking { repository.snapshot().accounts.size })
            compose.onNodeWithText("Se descartarán los avisos pendientes de Yape, Plin y BCP.").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Reemplazar y restaurar").performClick()
            compose.waitUntil(10_000) { runBlocking { repository.snapshot().accounts.size == 2 } }
            assertEquals(2L, runBlocking { repository.snapshot().defaultAccountId })
            compose.onNodeWithContentDescription("Volver a Ajustes").performClick()
            compose.onNodeWithText("Detección de pagos").performScrollTo().assertIsDisplayed()
        } finally { Intents.release(); file.delete() }
    }

    @Test fun tabsRestoreScrollAndSettingsPageAcrossNavigationAndRecreation() {
        runBlocking {
            val initial = repository.snapshot()
            val now = System.currentTimeMillis()
            repository.restore(initial.copy(
                transactions = List(5) { index ->
                    TransactionEntity(index + 1L, EntryType.EXPENSE, 1250, 2, categoryId = 1,
                        note = "Gasto de prueba ${index + 1}", occurredAt = now - index * 60_000L)
                }
            ))
        }
        compose.onNodeWithText("Ver saldos por cuenta").performClick()
        val recent = compose.onNodeWithText("Gasto de prueba 5")
        val homeScroll = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                hasAnyDescendant(hasText("Últimos movimientos"))
        )
        fun homeOffset(): Float =
            homeScroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

        recent.performScrollTo().assertIsDisplayed()
        val offset = homeOffset()
        assertTrue(offset > 0f)
        compose.onNodeWithContentDescription("Cuentas").performClick().assertIsSelected()
        compose.onNodeWithText("Mis cuentas").assertIsDisplayed()
        compose.onNodeWithContentDescription("Inicio").performClick().assertIsSelected()
        recent.assertIsDisplayed()
        assertEquals(offset, homeOffset(), 1f)

        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.onNode(hasText("Yape y Plin") and hasText("Notificaciones y comprobantes")).performClick()
        compose.onNodeWithText("Leer notificaciones").assertIsDisplayed()
        compose.onNodeWithContentDescription("Reportes").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.onNodeWithText("Leer notificaciones").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Leer notificaciones").assertIsDisplayed()
        compose.onNodeWithContentDescription("Inicio").performClick().assertIsSelected()
        recent.assertIsDisplayed()
        assertEquals(offset, homeOffset(), 1f)
    }

    @Test fun navigationAndAmountDraftSurviveRecreation() {
        for (tab in listOf("Movimientos", "Reportes", "Inicio", "Cuentas")) {
            val destination = compose.onNodeWithContentDescription(tab)
            destination.performClick().assertIsSelected()
            for (name in listOf("Movimientos", "Reportes", "Inicio", "Cuentas")) {
                compose.onNodeWithContentDescription(name).assertWidthIsAtLeast(androidx.compose.ui.unit.Dp(48f))
                    .assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
            }
            val config = compose.activity.resources.configuration
            val label = compose.onNode(hasText(tab) and hasAnyAncestor(hasContentDescription(tab)), useUnmergedTree = true)
            if (config.screenWidthDp >= 320 && config.fontScale <= 1.15f) label.assertIsDisplayed()
            else label.assertDoesNotExist()
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Mis cuentas").assertIsDisplayed()
        compose.onNodeWithContentDescription("Opciones de Efectivo").performClick()
        compose.onNodeWithText("Registrar movimiento").performClick()
        compose.onNodeWithText("Desde Efectivo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Monto").performTextInput("12.50")
        compose.activityRule.scenario.recreate()
        compose.onNode(hasText("Registrar") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertIsDisplayed()
        compose.onNodeWithText("Desde Efectivo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Monto").assertTextContains("12.50")
        assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
    }

    @Test fun tabTransitionCanReverseBeforeFinishing() {
        val reports = compose.onNodeWithContentDescription("Reportes")
        val title = compose.onNode(hasText("Reportes") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        reports.performClick()
        val resting = title.fetchSemanticsNode().boundsInWindow
        compose.onNodeWithContentDescription("Inicio").performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            reports.performClick()
            compose.mainClock.advanceTimeBy(96)
            val moving = title.fetchSemanticsNode().boundsInWindow
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                assertTrue("Expected horizontal travel: $moving vs $resting", moving.left > resting.left + 1f)
            }
            assertEquals(resting.top, moving.top, 1f)
            compose.onNodeWithText("Saldo total").assertDoesNotExist()
            for (name in listOf("Inicio", "Cuentas", "Movimientos", "Cuentas", "Inicio")) {
                compose.onNodeWithContentDescription(name).performClick()
                compose.mainClock.advanceTimeBy(64)
            }
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithContentDescription("Inicio").assertIsSelected()
        compose.onNodeWithText("Saldo total").assertIsDisplayed()
        title.assertDoesNotExist()
        assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
    }

    @Test fun accountHistoryBackAndSettingsCloseReturnToOrigin() {
        compose.onNodeWithContentDescription("Cuentas").performClick()
        compose.onNodeWithText("Historial").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Movimientos").assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Cuentas").assertIsSelected()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.onNodeWithContentDescription("Cerrar ajustes").performClick()
        compose.onNodeWithContentDescription("Cuentas").assertIsSelected()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Inicio").assertIsSelected()
    }

    @Test fun settingsSectionsReturnToOverview() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        for ((label, file) in listOf("Apariencia" to "tema", "Yape y Plin" to "yape", "BCP" to "bcp",
            "Sonido y avisos" to "sonido", "Cuenta predeterminada" to "cuenta", "Mis atajos" to "atajos",
            "Copias de seguridad" to "copias", "Privacidad" to "privacidad")) {
            compose.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
            compose.onNodeWithContentDescription("Volver a Ajustes").assertIsDisplayed()
            compose.waitForIdle()
            capturePreview(app, "ajuste-$file.png")
            compose.onNodeWithContentDescription("Volver a Ajustes").performClick()
            compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed()
        }
    }

    @Test fun readerRequiresExplicitConsentAndCanBeRevoked() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".validation"))
        val prefs = UserPreferences(app)
        runBlocking { prefs.setYapeCapture(false) }
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.onNode(hasText("Yape y Plin") and hasText("Notificaciones y comprobantes")).performClick()
        val toggle = compose.onNodeWithContentDescription("Leer notificaciones de Yape y Plin")
        try {
            toggle.performClick()
            compose.onNodeWithText("Seguir a mano").performClick()
            assertEquals(0L, runBlocking { prefs.yapeCaptureSince() })
            toggle.performClick()
            compose.onNodeWithText("Aceptar y activar").performClick()
            compose.waitUntil(10_000) { runCatching { toggle.assertIsEnabled().assertIsOn() }.isSuccess }
            assertTrue(runBlocking { prefs.yapeCaptureSince() > 0 })
            toggle.performClick()
            compose.waitUntil(10_000) { runCatching { toggle.assertIsEnabled().assertIsOff() }.isSuccess }
            assertEquals(0L, runBlocking { prefs.yapeCaptureSince() })
        } finally {
            runBlocking { prefs.setYapeCapture(false) }
        }
    }

    @Test fun privacyPolicyIsReadableOffline() {
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.onNode(hasText("Privacidad") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("Política de privacidad").performScrollTo().performClick()
        compose.onNodeWithText("Copias y eliminación").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()
        compose.onNodeWithText("Ayuda y soporte").performScrollTo().performClick()
        compose.onNodeWithText("¿Cómo empiezo?").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("¿Cómo borro mis datos?").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("¿Cómo informo de un problema?").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()
    }

    @Test fun settingsBackReturnsThroughBothLevels() {
        compose.onNodeWithContentDescription("Cuentas").performClick()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        compose.onNode(hasText("Yape y Plin") and hasText("Notificaciones y comprobantes")).performClick()
        compose.onNodeWithText("Leer notificaciones").assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Yape y Plin").assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Mis cuentas").assertIsDisplayed()
    }

    @Test fun reportsTabShowsItsFinalLayoutImmediatelyAndRendersTheEmptyState() {
        val heading = compose.onNode(hasText("Reportes") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription("Reportes").performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
            val enteringTop = heading.fetchSemanticsNode().boundsInWindow.top
            compose.mainClock.advanceTimeBy(250)
            val settledTop = heading.fetchSemanticsNode().boundsInWindow.top
            assertEquals("El título debe aparecer en su destino al cambiar de pestaña", settledTop, enteringTop, 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        val emptyState = compose.onNodeWithText("Sin gastos en este mes")
        compose.waitUntil(10_000) { emptyState.isDisplayed() }
        compose.onNodeWithText("Los gastos de este periodo aparecerán aquí por categoría.").assertIsDisplayed()
    }

    private fun openInteractiveReport() {
        val month = YearMonth.now()
        fun date(day: Int) = month.atDay(day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runBlocking {
            val before = repository.snapshot()
            repository.restore(before.copy(categories = listOf(
                CategoryEntity(1, "Transporte", "", EntryType.EXPENSE),
                CategoryEntity(2, "Ventas", "", EntryType.INCOME),
                CategoryEntity(3, "Comida", "", EntryType.EXPENSE),
                CategoryEntity(4, "Hogar", "", EntryType.EXPENSE)),
                transactions = listOf(
                    TransactionEntity(1, EntryType.INCOME, 180000, 2, categoryId = 2, note = "Pedido simulado", occurredAt = date(1)),
                    TransactionEntity(2, EntryType.EXPENSE, 24000, 1, categoryId = 3, note = "Mercado", occurredAt = date(3)),
                    TransactionEntity(3, EntryType.EXPENSE, 12000, 2, categoryId = 1, note = "Taxi simulado", occurredAt = date(8)),
                    TransactionEntity(4, EntryType.EXPENSE, 8000, 2, categoryId = 4, note = "Luz", occurredAt = date(14)),
                    TransactionEntity(5, EntryType.EXPENSE, 4000, 1, note = "Varios", occurredAt = date(18)),
                    TransactionEntity(6, EntryType.TRANSFER, 100000, 2, toAccountId = 1, occurredAt = date(9))
                )))
        }
        compose.onNodeWithContentDescription("Reportes").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("S/ 1,320.00").isDisplayed() }
    }

    // Distintas versiones de Android usan espacios distintos antes de %.
    private fun ringLabel(category: String, share: Double): String {
        val percentage = NumberFormat.getPercentInstance(Locale.forLanguageTag("es-PE")).apply { maximumFractionDigits = 1 }
        return "$category · ${percentage.format(share)}"
    }

    @Test fun reportRingRespondsToTouchesAndRetainsSelection() {
        openInteractiveReport()
        val ring = compose.onNodeWithContentDescription("Distribución de gastos")
        ring.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(ringLabel("Comida", 0.50)).assertIsDisplayed()
        Thread.sleep(400)
        capturePreview(ApplicationProvider.getApplicationContext(), "reporte-categorias.png")
        ring.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .23f, height * .77f)) }
        compose.onNodeWithText(ringLabel("Transporte", 0.25)).assertIsDisplayed()
        compose.onNodeWithText("Ver movimientos").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Taxi simulado").isDisplayed() }
        compose.onNodeWithText("Mercado").assertDoesNotExist()
        compose.onNodeWithContentDescription("Volver a Reportes").performClick()
        compose.onNodeWithText(ringLabel("Transporte", 0.25)).assertIsDisplayed()
        ring.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .40f, height * .13f)) }
        compose.onNodeWithText("Ver movimientos").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Varios").isDisplayed() }
        compose.onNodeWithText("Taxi simulado").assertDoesNotExist()
    }

    @Test fun reportTotalsOpenOnlyMatchingEntries() {
        openInteractiveReport()
        compose.onNodeWithText("Ingresos").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Pedido simulado").isDisplayed() }
        compose.onNodeWithText("Mercado").assertDoesNotExist()
        compose.onNodeWithText("Transferencia").assertDoesNotExist()
        compose.onNodeWithContentDescription("Volver a Reportes").performClick()
        compose.onNodeWithText("Gastos").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Mercado").isDisplayed() }
        compose.onNodeWithText("Varios").assertIsDisplayed()
        compose.onNodeWithText("Pedido simulado").assertDoesNotExist()
        compose.onNodeWithText("Transferencia").assertDoesNotExist()
    }

    @Test fun reportRefreshesAfterEditingAnExpenseInDarkMode() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.darkAppearance.first() }
        try {
            runBlocking { prefs.setDarkAppearance(true) }
            openInteractiveReport()
            compose.onNodeWithText("Ver movimientos").performScrollTo().performClick()
            val market = compose.onNodeWithText("Mercado")
            compose.waitUntil(10000) { market.isDisplayed() }
            market.performClick()
            compose.onNodeWithContentDescription("Monto").performTextReplacement("360.00")
            compose.onNodeWithText("Guardar cambios").performClick()
            compose.waitUntil(10000) { historyEntries().single { it.id == 2L }.amountCents == 36000L }
            compose.waitUntil(10000) { compose.onAllNodesWithText("Guardar cambios").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("Volver a Reportes").performClick()
            compose.waitUntil(10000) { compose.onNodeWithText("S/ 1,200.00").isDisplayed() }
            compose.onNodeWithText("S/ 600.00").assertIsDisplayed()
            val share = ringLabel("Comida", 0.60)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(share))
            compose.onNodeWithText(share).performScrollTo().assertIsDisplayed()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Días 1 a 7"))
            compose.onNodeWithContentDescription("Días 1 a 7").performScrollTo().assertIsSelected()
            compose.onNodeWithContentDescription("Ver gastos de la semana").performScrollTo()
            compose.onNodeWithText("Del 1 al 7").assertIsDisplayed()
            compose.onNode(hasText("S/ 360.00") and hasContentDescription("Ver gastos de la semana")).assertIsDisplayed()
            Thread.sleep(500)
            capturePreview(app, "reporte-oscuro.png")
        } finally {
            runBlocking { prefs.setDarkAppearance(original) }
        }
    }

    @Test fun reportBarsOpenOnlySelectedDaysAndHandleZero() {
        openInteractiveReport()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasContentDescription("Días 8 a 14"))
        val second = compose.onNodeWithContentDescription("Días 8 a 14")
        second.performScrollTo().performClick().assertIsSelected()
        val detail = compose.onNodeWithContentDescription("Ver gastos de la semana")
        detail.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("S/ 200.00").assertIsDisplayed()
        Thread.sleep(400)
        capturePreview(ApplicationProvider.getApplicationContext(), "reporte-semanas.png")
        detail.performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Taxi simulado").isDisplayed() }
        compose.onNodeWithText("Luz").assertIsDisplayed()
        compose.onNodeWithText("Varios").assertDoesNotExist()
        compose.onNodeWithText("Mercado").assertDoesNotExist()
        compose.onNodeWithText("Transferencia").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) { compose.onNodeWithText("Luz").isDisplayed() }
        compose.onNodeWithContentDescription("Volver a Reportes").performClick()
        list.performScrollToNode(hasContentDescription("Días 8 a 14"))
        second.assertIsSelected()
        compose.onNodeWithContentDescription("Días 22 a 28").performClick()
        compose.onNodeWithText("Sin gastos en estos días").performScrollTo().assertIsNotEnabled()
        detail.assertDoesNotExist()
    }

    @Test fun reportsSelectMonthAndShowOnlyExpensesInTheSelectedCategory() {
        val zone = ZoneId.systemDefault()
        val current = YearMonth.now(zone)
        val previous = current.minusMonths(1)
        val thisMonth = current.atDay(1).atTime(10, 30).atZone(zone).toInstant().toEpochMilli()
        val lastMonth = previous.atDay(1).atTime(10, 30).atZone(zone).toInstant().toEpochMilli()
        runBlocking {
            val original = repository.snapshot()
            repository.restore(original.copy(transactions = listOf(
                TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Pasaje en bus", occurredAt = thisMonth),
                TransactionEntity(2, EntryType.EXPENSE, 3750, 1, categoryId = 1, note = "Movilidad al trabajo", occurredAt = thisMonth),
                TransactionEntity(3, EntryType.EXPENSE, 3000, 1, note = "Panadería", occurredAt = thisMonth),
                TransactionEntity(4, EntryType.INCOME, 100000, 2, categoryId = 2, note = "Venta del mes", occurredAt = thisMonth),
                TransactionEntity(5, EntryType.TRANSFER, 50000, 2, toAccountId = 1, occurredAt = thisMonth),
                TransactionEntity(6, EntryType.EXPENSE, 9000, 1, categoryId = 1, note = "Taxi del mes pasado", occurredAt = lastMonth),
                TransactionEntity(7, EntryType.INCOME, 20000, 2, categoryId = 2, occurredAt = lastMonth)
            )))
        }
        compose.onNodeWithContentDescription("Reportes").performClick()
        val balance = compose.onNodeWithText(Money.format(92000))
        compose.waitUntil(10_000) { balance.isDisplayed() }
        compose.onNodeWithText(reportMonthLabel(current)).assertIsDisplayed()
        compose.onNodeWithText(Money.format(100000)).assertIsDisplayed()
        compose.onNode(hasText("Gastos") and hasText(Money.format(8000))).assertIsDisplayed()
        val percent = NumberFormat.getPercentInstance(Locale.forLanguageTag("es-PE")).apply { maximumFractionDigits = 1 }
        val reportList = compose.onNode(hasScrollToIndexAction())
        fun openRow(name: String): SemanticsNodeInteraction {
            val matcher = hasText(name) and SemanticsMatcher("Abrir movimientos de la categoría") {
                SemanticsActions.OnClick in it.config && it.config[SemanticsActions.OnClick].label == "Ver movimientos de $name"
            }
            reportList.performScrollToNode(matcher)
            return compose.onNode(matcher)
        }
        val instructions = "Selecciona una categoría para ver sus movimientos."
        reportList.performScrollToNode(hasText(instructions))
        compose.onNodeWithText(instructions).assertIsDisplayed()
        openRow("Transporte").assert(hasText(percent.format(0.625))).assertIsDisplayed()
        openRow("Sin categoría").assert(hasText(percent.format(0.375))).assertIsDisplayed()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            File(compose.activity.getExternalFilesDir(null), "franca-reportes.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }


        val categoryRow = openRow("Transporte")
        categoryRow.assertHasClickAction()
        assertEquals("Ver movimientos de Transporte", categoryRow.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        categoryRow.performScrollTo().performClick()
        val pasaje = compose.onNodeWithText("Pasaje en bus")
        compose.waitUntil(10_000) { pasaje.isDisplayed() }
        compose.onNodeWithText("Movilidad al trabajo").assertIsDisplayed()
        compose.onNodeWithText("Panadería").assertDoesNotExist()
        compose.onNodeWithText("Taxi del mes pasado").assertDoesNotExist()
        compose.onNodeWithText("Transferencia").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Transporte · ${reportMonthLabel(current)}").assertIsDisplayed()
        compose.waitUntil(10_000) { pasaje.isDisplayed() }
        compose.onNodeWithText("Cuenta").performClick()
        compose.onNodeWithText("Yape").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Sin resultados").isDisplayed() }
        compose.onNodeWithText("Transporte · ${reportMonthLabel(current)}").assertIsDisplayed()
        compose.onNodeWithText("Limpiar filtros").performClick()
        compose.waitUntil(10_000) { pasaje.isDisplayed() }
        compose.onNodeWithText("Taxi del mes pasado").assertDoesNotExist()
        pasaje.performTouchInput { swipeLeft() }
        compose.onNodeWithText("¿Eliminar movimiento?").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        pasaje.assertIsDisplayed()
        val drillDown = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            File(compose.activity.getExternalFilesDir(null), "franca-reportes-movimientos.png").outputStream().use {
                drillDown.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            drillDown.recycle()
        }
        compose.onNodeWithContentDescription("Volver a Reportes").performClick()
        compose.onNodeWithContentDescription("Mes anterior").performClick()
        compose.onNodeWithText(reportMonthLabel(previous)).assertIsDisplayed()
        val previousBalance = compose.onNodeWithText(Money.format(11000))
        compose.waitUntil(10_000) { previousBalance.isDisplayed() }
        openRow("Transporte").performClick()
        val taxi = compose.onNodeWithText("Taxi del mes pasado")
        compose.waitUntil(10_000) { taxi.isDisplayed() }
        pasaje.assertDoesNotExist()
        compose.onNodeWithContentDescription("Volver a Reportes").performClick()

        compose.onNodeWithText(reportMonthLabel(previous)).performClick()
        compose.onNodeWithText("Elegir mes").assertIsDisplayed()
        if (previous.year != current.year) compose.onNodeWithContentDescription("Año siguiente").performClick()
        val currentName = current.month.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("es-PE"))
        compose.onNodeWithContentDescription("$currentName ${current.year}").performClick()
        compose.waitUntil(10_000) { balance.isDisplayed() }
        openRow("Sin categoría").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Panadería").isDisplayed() }
        pasaje.assertDoesNotExist()
    }

    private fun gestureHistory(extra: Int = 0): List<TransactionEntity> {
        val now = System.currentTimeMillis() - 60_000
        val entries = listOf(
            TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Taxi de prueba",
                occurredAt = now, receiptFingerprint = "a".repeat(64)),
            TransactionEntity(2, EntryType.INCOME, 8000, 2, categoryId = 2, note = "Venta de prueba", occurredAt = now - 1000),
            TransactionEntity(3, EntryType.TRANSFER, 3000, 2, toAccountId = 1, occurredAt = now - 2000)
        ) + List(extra) { TransactionEntity(4L + it, EntryType.EXPENSE, 100, 1, note = "Pasaje $it", occurredAt = now - 3000 - it) }
        runBlocking { repository.restore(repository.snapshot().copy(transactions = entries)) }
        compose.onNodeWithContentDescription("Movimientos").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Taxi de prueba").isDisplayed() }
        return entries
    }

    private fun historyEntries() = runBlocking { repository.snapshot().transactions.sortedBy { it.id } }

    @Test fun accessibleActionsReorderHomeWithoutDragging() = withHomeLayout { _, prefs ->
        compose.onNodeWithContentDescription("Saldo total, 100 soles").assertIsDisplayed()
        compose.onNodeWithText("Ver saldos por cuenta")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Contraído")).performClick()
        compose.onNodeWithText("Ocultar saldos por cuenta")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expandido"))
        editHome()
        val handle = compose.onNodeWithContentDescription("Mover Atajos")
        handle.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Posición 2 de ${HomeSection.entries.size}"))
        val actions = handle.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle {
            assertTrue(actions.single { it.label == "Subir" }.action())
        }
        handle.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Posición 1 de ${HomeSection.entries.size}"))
        compose.onNodeWithText("Guardar diseño").performClick()
        compose.waitUntil(5000) { runBlocking { prefs.homeLayout.first().order.first() == HomeSection.SHORTCUTS } }
    }

    @Test fun movementDescriptionsAndActionsDistinguishTransfers() {
        val entries = gestureHistory()
        val expense = compose.onNodeWithContentDescription("Gasto, 12 soles con 50 céntimos, Taxi de prueba", substring = true)
        expense.assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithContentDescription("Ingreso, 80 soles, Venta de prueba", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Transferencia, 30 soles, De Yape a Efectivo", substring = true)
            .assertIsDisplayed().assertHasClickAction()
        val actions = expense.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle {
            assertTrue(actions.single { it.label == "Opciones del movimiento" }.action())
        }
        compose.onNodeWithText("Repetir movimiento").assertIsDisplayed()
        assertEquals(entries, historyEntries())
    }

    @Test fun historyWindowsAllowGoingBackWithoutLosingRows() {
        val original = gestureHistory(250)
        val list = compose.onNode(hasScrollToIndexAction())
        for (index in listOf(51, 101, 151, 201)) {
            compose.waitUntil(15_000) {
                list.performScrollToIndex(index)
                compose.onNodeWithText("Pasaje ${index - 5}").isDisplayed()
            }
        }
        compose.onNodeWithText("Ver movimientos anteriores").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Pasaje 197").isDisplayed() }
        compose.onNodeWithText("Ver movimientos más recientes").performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Taxi de prueba").isDisplayed() }
        assertEquals(original, historyEntries())
    }

    @Test fun searchLargeHistoryAcrossTabs() {
        val original = gestureHistory(4997)
        val snapshot = runBlocking { repository.snapshot() }
        val accounts = snapshot.accounts.associateBy { it.id }
        val categories = snapshot.categories.associateBy { it.id }
        val index = com.grafito.finanzas.model.MovementSearch(original, accounts, categories)
        fun timedSearch(): Long {
            val start = System.nanoTime()
            val matches = index.filter("pasaje 4996", null)
            val elapsed = System.nanoTime() - start
            assertEquals("Pasaje 4996", matches.single().note)
            return elapsed
        }
        val first = timedSearch()
        val median = List(7) { timedSearch() }.sorted()[3]
        val app = ApplicationProvider.getApplicationContext<Application>()
        File(app.getExternalFilesDir(null), "search-times.txt").writeText(
            "rows=${original.size}, firstUs=${first / 1000}, warmMedianUs=${median / 1000}"
        )
        val search = compose.onNodeWithText("Buscar movimiento")
        search.performTextInput("pasaje 4996")
        search.performImeAction()
        compose.waitUntil(15000) { compose.onNodeWithText("Pasaje 4996").isDisplayed() }
        compose.onNodeWithContentDescription("Inicio").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Saldo total").isDisplayed() }
        compose.onNodeWithContentDescription("Movimientos").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Pasaje 4996").isDisplayed() }
        search.performTextReplacement("12,50")
        search.performImeAction()
        compose.waitUntil(10000) { compose.onNodeWithText("Taxi de prueba").isDisplayed() }
        assertEquals(original, historyEntries())
    }

    @Test fun smallAndVerticalDragsLeaveHistoryIntact() {
        val original = gestureHistory(24)
        val row = compose.onNodeWithText("Taxi de prueba")
        row.performTouchInput { swipe(center, center.copy(x = center.x + width * .13f), 180) }
        compose.onNodeWithText("Editar movimiento").assertDoesNotExist()
        row.performTouchInput { swipe(center, center.copy(x = center.x - width * .13f), 180) }
        compose.onNodeWithText("¿Eliminar movimiento?").assertDoesNotExist()
        row.performTouchInput {
            val start = center.copy(x = width * .12f)
            down(start)
            moveTo(center.copy(x = width * .88f), 120)
            moveTo(start, 120)
            up()
        }
        compose.onNodeWithText("Editar movimiento").assertDoesNotExist()
        compose.onNodeWithText("¿Eliminar movimiento?").assertDoesNotExist()
        val before = row.fetchSemanticsNode().boundsInWindow
        row.performTouchInput { swipe(center, center.copy(y = center.y - width * .32f, x = center.x + width * .04f), 480) }
        compose.waitForIdle()
        compose.onNodeWithText("Editar movimiento").assertDoesNotExist()
        compose.onNodeWithText("¿Eliminar movimiento?").assertDoesNotExist()
        val after = row.fetchSemanticsNode().boundsInWindow
        assertTrue("Expected scrolling: $before -> $after", after.top < before.top - before.height / 2)
        assertEquals(original, historyEntries())
    }

    @Test fun rightSwipeEditsExpenseAndOpensTransferDetails() {
        val original = gestureHistory()
        compose.onNodeWithText("Taxi de prueba").performTouchInput { swipeRight() }
        compose.onNodeWithText("Editar movimiento").assertIsDisplayed()
        compose.onNodeWithContentDescription("Monto").assertTextContains("12.50").performTextReplacement("14.50")
        compose.onNodeWithText("Guardar cambios").performClick()
        compose.waitUntil(10_000) { historyEntries().first().amountCents == 1450L }
        compose.onNodeWithText("Transferencia").performScrollTo().performTouchInput { swipeRight() }
        compose.onNodeWithText("Desde").assertIsDisplayed()
        compose.onNodeWithText("Hacia").assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()
        assertEquals(original.map { if (it.id == 1L) it.copy(amountCents = 1450L) else it }, historyEntries())
    }

    @Test fun leftSwipeRequiresConfirmationAndUndoRestoresAccounts() {
        val original = gestureHistory()
        for (transfer in listOf(false, true)) {
            val row = compose.onNodeWithText(if (transfer) "Transferencia" else "Venta de prueba")
            val prompt = compose.onNodeWithText(if (transfer) "¿Eliminar transferencia?" else "¿Eliminar movimiento?")
            row.performScrollTo().performTouchInput { swipeLeft() }
            prompt.assertIsDisplayed()
            assertEquals(original, historyEntries())
            compose.onNodeWithText("Cancelar").performClick()
            assertEquals(original, historyEntries())
            row.performTouchInput { swipeLeft() }
            prompt.assertIsDisplayed()
            if (transfer) {
                Thread.sleep(450)
                capturePreview(ApplicationProvider.getApplicationContext(), "historial-confirmar.png")
            }
            compose.onNodeWithText("Eliminar").performClick()
            compose.waitUntil(10_000) { historyEntries().size == 2 }
            assertEquals(original.filterNot { it.id == if (transfer) 3L else 2L }, historyEntries())
            compose.onNodeWithText("Deshacer").performClick()
            compose.waitUntil(10_000) { historyEntries() == original && row.isDisplayed() }
        }
    }

    @Test fun longPressRepeatsWithoutCopyingReceiptOrSavingEarly() {
        val original = gestureHistory()
        val row = compose.onNodeWithText("Taxi de prueba")
        row.performTouchInput { longClick() }
        compose.onNodeWithText("Opciones").assertIsDisplayed()
        Thread.sleep(450)
        capturePreview(ApplicationProvider.getApplicationContext(), "historial-opciones.png")
        compose.onNodeWithText("Repetir movimiento").performClick()
        compose.onNodeWithContentDescription("Monto").assertTextContains("12.50")
        compose.onNodeWithContentDescription("Cerrar registro").performClick()
        assertEquals(original, historyEntries())
        row.performTouchInput { longClick() }
        compose.onNodeWithText("Repetir movimiento").performClick()
        compose.onNodeWithText("Guardar gasto").performClick()
        compose.waitUntil(10_000) { historyEntries().size == 4 }
        val copy = historyEntries().last()
        assertTrue(copy.occurredAt > original.first().occurredAt)
        assertEquals(original.first().copy(id = copy.id, occurredAt = copy.occurredAt, receiptFingerprint = null), copy)
        assertEquals(original, historyEntries().take(3))
    }

    @Test fun historyOpensFromHomeAndFindsMovementsByAmountAccountAndCategory() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Ver todos").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Ver todos").performScrollTo().performClick()
        val heading = compose.onNode(hasText("Movimientos") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.waitUntil(10_000) { heading.isDisplayed() }
        compose.onNodeWithContentDescription("Movimientos").assertIsSelected()
        compose.onNodeWithText("Aún no tienes movimientos").assertIsDisplayed()
        openRegisterWhenReady()
        compose.onNodeWithText("Registrar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar registro").performClick()

        val zone = ZoneId.systemDefault()
        val today = System.currentTimeMillis()
        val yesterday = LocalDate.now(zone).minusDays(1).atTime(16, 30).atZone(zone).toInstant().toEpochMilli()
        runBlocking {
            val original = repository.snapshot()
            repository.restore(original.copy(transactions = listOf(
                TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Pasaje al trabajo", occurredAt = today),
                TransactionEntity(2, EntryType.INCOME, 11250, 2, categoryId = 2, note = "Yape recibido", occurredAt = today - 60_000),
                TransactionEntity(3, EntryType.TRANSFER, 3000, 2, toAccountId = 1, note = "Para gastos", occurredAt = yesterday),
                TransactionEntity(4, EntryType.EXPENSE, 4760, 1, note = "Mercado", occurredAt = yesterday - 60_000)
            )))
        }
        val expense = compose.onNodeWithText("Pasaje al trabajo")
        val income = compose.onNodeWithText("Yape recibido")
        val transfer = compose.onNodeWithText("Transferencia")
        compose.waitUntil(10_000) { expense.isDisplayed() && transfer.isDisplayed() }
        compose.onNodeWithText("Hoy ·", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Ayer ·", substring = true).assertIsDisplayed()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            File(compose.activity.getExternalFilesDir(null), "franca-movimientos.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }

        val search = compose.onNodeWithText("Buscar movimiento")
        search.performTextInput("12,50")
        search.performImeAction()
        compose.waitUntil(10_000) { expense.isDisplayed() && !income.isDisplayed() }
        expense.performClick()
        compose.onNodeWithText("Editar movimiento").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar registro").performClick()

        search.performTextReplacement("Transporte")
        search.performImeAction()
        compose.waitUntil(10_000) { expense.isDisplayed() && !transfer.isDisplayed() }
        search.performTextReplacement("Yape")
        search.performImeAction()
        compose.waitUntil(10_000) { income.isDisplayed() && transfer.isDisplayed() && !expense.isDisplayed() }
        compose.onNodeWithText("Transferencias").performClick().assertIsSelected()
        compose.waitUntil(10_000) { transfer.isDisplayed() && !income.isDisplayed() }
        compose.activityRule.scenario.recreate()
        search.assertTextContains("Yape")
        compose.onNodeWithText("Transferencias").assertIsSelected()
        compose.waitUntil(10_000) { transfer.isDisplayed() }
        transfer.performClick()
        compose.onNodeWithText("Desde").assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()

        search.performTextReplacement("sin coincidencias")
        search.performImeAction()
        compose.waitUntil(10_000) { compose.onNodeWithText("Sin resultados").isDisplayed() }
        compose.onNodeWithText("Limpiar búsqueda y filtros").performClick()
        compose.onNodeWithText("Todos").assertIsSelected()
        compose.waitUntil(10_000) { expense.isDisplayed() && income.isDisplayed() }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun historyCombinesAccountTypeAndPeriodAndRestoresThemAfterRecreation() {
        val zone = ZoneId.systemDefault()
        val thisMonth = YearMonth.now(zone)
        val previous = thisMonth.minusMonths(1)
        fun time(month: YearMonth, day: Int) = month.atDay(day).atTime(22, 30).atZone(zone).toInstant().toEpochMilli()
        runBlocking {
            val original = repository.snapshot()
            repository.restore(original.copy(transactions = listOf(
                TransactionEntity(1, EntryType.EXPENSE, 1250, 2, categoryId = 1, note = "Taxi con Yape", occurredAt = time(previous, 12)),
                TransactionEntity(2, EntryType.EXPENSE, 3500, 1, note = "Compra en efectivo", occurredAt = time(previous, 12)),
                TransactionEntity(3, EntryType.EXPENSE, 1850, 2, note = "Café de este mes", occurredAt = time(thisMonth, 8)),
                TransactionEntity(4, EntryType.TRANSFER, 5000, 1, toAccountId = 2, occurredAt = time(previous, 10))
            )))
        }
        compose.onNodeWithContentDescription("Movimientos").performClick().assertIsSelected()
        val taxi = compose.onNodeWithText("Taxi con Yape")
        val cash = compose.onNodeWithText("Compra en efectivo")
        val cafe = compose.onNodeWithText("Café de este mes")
        val transfer = compose.onNodeWithText("Transferencia")
        compose.waitUntil(10_000) { cafe.isDisplayed() }

        compose.onNodeWithText("Fecha").performClick()
        compose.onNodeWithText("Mes pasado").performClick()
        compose.onNodeWithText("Cuenta").performClick()
        compose.onNodeWithText("Yape").performClick()
        compose.waitUntil(10_000) { taxi.isDisplayed() && transfer.isDisplayed() }
        cash.assertDoesNotExist()
        cafe.assertDoesNotExist()
        compose.onNodeWithText("Gastos").performClick()
        compose.waitUntil(10_000) { !transfer.isDisplayed() }

        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Fecha · Mes pasado").assertIsSelected()
        compose.onNodeWithText("Cuenta · Yape").assertIsSelected()
        compose.onNodeWithText("Gastos").assertIsSelected()
        compose.waitUntil(10_000) { taxi.isDisplayed() }
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            File(compose.activity.getExternalFilesDir(null), "franca-filtros-movimientos.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }

        compose.onNodeWithText("Fecha · Mes pasado").performClick()
        compose.onNodeWithText("Rango personalizado").performScrollTo().performClick()
        compose.onNodeWithText("Aplicar fechas").assertIsNotEnabled()
        val dateFormatter = DatePickerDefaults.dateFormatter()
        for (day in listOf(2, 8)) {
            val millis = thisMonth.atDay(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val label = requireNotNull(dateFormatter.formatDate(millis, Locale.getDefault(), forContentDescription = true))
            compose.onNode(hasText(label, substring = true) and hasClickAction()).performClick()
        }
        compose.onNodeWithText("Aplicar fechas").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { cafe.isDisplayed() }
        taxi.assertDoesNotExist()
        compose.onNodeWithContentDescription("Limpiar filtros").assertIsDisplayed().performClick()
        compose.onNodeWithText("Fecha").assertIsNotSelected()
        compose.onNodeWithText("Cuenta").assertIsNotSelected()
        compose.onNodeWithText("Todos").assertIsSelected()
    }

    // Interactive microphone test, opt in with -e manualVoice expense|income|transfer.
    @Test fun twoExpensesByRealVoice() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("voicePair") == "true")
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking {
            val current = repository.snapshot()
            repository.restore(current.copy(categories = current.categories.filterNot { it.name == "Alimentación" } +
                CategoryEntity(90000, "Alimentación", "")))
        }
        openActions()
        compose.onNodeWithText("Franca Voz").performClick()
        compose.waitUntil(150000) { compose.onNodeWithText("Guardar dos gastos").isDisplayed() }
        Thread.sleep(500)
        capturePreview(app, "voz3-dos.png")
        compose.waitUntil(120000) { historyEntries().size == 2 }
        val saved = historyEntries().sortedBy { it.amountCents }
        assertEquals(listOf(300L, 1500L), saved.map { it.amountCents })
        assertEquals(listOf(1L, 90000L), saved.map { it.categoryId })
        assertTrue(saved.all { it.accountId == 2L && it.type == EntryType.EXPENSE })
    }

    @Test fun manualVoiceOnDevice() {
        val scenario = InstrumentationRegistry.getArguments().getString("manualVoice")
        org.junit.Assume.assumeTrue(scenario in listOf("expense", "income", "transfer"))
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".validation"))
        val expected = when (scenario) {
            "expense" -> EntryType.EXPENSE
            "income" -> EntryType.INCOME
            else -> EntryType.TRANSFER
        }
        if (InstrumentationRegistry.getArguments().getString("fromWidget") == "true") {
            compose.runOnIdle {
                com.grafito.finanzas.widgets.FrancaWidget.render(app,
                    com.grafito.finanzas.widgets.DailyWidget::class.java, 6, null, false)
                    .apply(app, android.widget.FrameLayout(app))
                    .findViewById<android.view.View>(R.id.widget_voice).performClick()
            }
        } else if (InstrumentationRegistry.getArguments().getString("quickMenu") == "true") {
            openActions()
            compose.onNodeWithText("Franca Voz").performClick()
        } else openRegisterWhenReady()
        val dao = FinanceDatabase.get(app).dao()
        compose.waitUntil(180_000) {
            Thread.sleep(100)
            runBlocking { dao.transactions().first().isNotEmpty() }
        }
        val item = runBlocking { repository.snapshot().transactions.single() }
        assertEquals(expected, item.type)
        when (scenario) {
            "expense" -> {
                assertEquals(1500L, item.amountCents)
                assertEquals(1L, item.accountId)
                assertEquals(1L, item.categoryId)
                assertTrue(item.note.contains("taxi", ignoreCase = true))
            }
            "income" -> {
                assertEquals(20000L, item.amountCents)
                assertEquals(2L, item.accountId)
                assertEquals(2L, item.categoryId)
            }
            else -> {
                assertEquals(5000L, item.amountCents)
                assertEquals(2L, item.accountId)
                assertEquals(1L, item.toAccountId)
            }
        }
    }

    private fun prepareDailySummary(): NotificationManager {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".validation"))
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        val now = ZonedDateTime.now()
        val start = now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli()
        runBlocking {
            UserPreferences(app).markSummaryDay(now.toLocalDate().minusDays(2).toEpochDay())
            val initial = repository.snapshot()
            repository.restore(initial.copy(transactions = listOf(
                TransactionEntity(1, EntryType.EXPENSE, 1500, 1, categoryId = 1, note = "Ayer", occurredAt = start - 1),
                TransactionEntity(2, EntryType.INCOME, 8500, 2, categoryId = 2, note = "Venta de libros", occurredAt = start),
                TransactionEntity(3, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Taxi al trabajo", occurredAt = start),
                TransactionEntity(4, EntryType.TRANSFER, 5000, 2, toAccountId = 1, note = "Entre cuentas", occurredAt = start),
                TransactionEntity(5, EntryType.EXPENSE, 9000, 1, categoryId = 1, note = "Mañana",
                    occurredAt = now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli())
            )))
        }
        return app.getSystemService(NotificationManager::class.java).also { it.cancel(DailySummaryWorker.ID) }
    }

    private fun NotificationManager.dailyNotice() = activeNotifications.firstOrNull { it.id == DailySummaryWorker.ID }?.notification

    @Test fun dailySummaryWorkerShowsRealNotificationAndFiltersTheDay() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = prepareDailySummary()
        val prefs = UserPreferences(app)
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val minute = now.hour * 60 + now.minute
        val work = WorkManager.getInstance(app)
        val previous = runBlocking { prefs.dailySummary.first() }
        try {
            runBlocking { prefs.setSummarySchedule(DailySchedule(true, minute)) }
            val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
                .setInputData(workDataOf(DailySummaryWorker.DAY to today.toEpochDay(), DailySummaryWorker.MINUTE to minute)).build()
            work.enqueue(request).result.get()
            compose.waitUntil(20_000) { manager.dailyNotice() != null }
            val notice = requireNotNull(manager.dailyNotice())
            val text = notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            for (value in listOf("Ingresos S/ 85.00", "Gastos S/ 12.50", "Balance del día · S/ 72.50",
                    "Saldo total · S/ 157.50", "Transporte · S/ 12.50")) assertTrue(text, value in text)
            assertFalse(notice.publicVersion.extras.toString().contains("S/"))
            assertTrue(work.getWorkInfosByTag(DailySummaryWorker.TAG).get().any { !it.state.isFinished })
            notice.contentIntent.send()
            val open = compose.onNodeWithText("Ver movimientos")
            compose.waitUntil(10_000) { open.isDisplayed() }
            checkDailyPreview(app, "resumen-diario.png")
            open.performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("Taxi al trabajo").isDisplayed() }
            compose.onNodeWithText("Venta de libros").assertExists()
            compose.onNodeWithText("Ayer").assertDoesNotExist()
            compose.onNodeWithText("Mañana").assertDoesNotExist()
            manager.cancel(DailySummaryWorker.ID)
            runBlocking {
                DailySummaryWorker.deliver(app, today, now)
                kotlinx.coroutines.delay(500)
                assertNull(manager.dailyNotice())
            }
        } finally {
            runBlocking { prefs.setSummarySchedule(previous) }
            manager.cancel(DailySummaryWorker.ID)
        }
    }

    private fun checkDailyPreview(app: Application, name: String) {
        try {
            compose.waitUntil(10_000) { compose.onNodeWithText("Balance del día").isDisplayed() }
            compose.onNodeWithText("S/ 157.50").assertIsDisplayed()
        } finally {
            compose.waitForIdle()
            Thread.sleep(500)
            capturePreview(app, name)
        }
    }

    @Test fun dailySummaryPreviewAndSwitchSurviveRecreation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        prepareDailySummary()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.dailySummary.first() }
        try {
            runBlocking { prefs.setSummarySchedule(DailySchedule(true, 1200)) }
            compose.onNodeWithContentDescription("Ajustes").performClick()
            compose.onNodeWithText("Sonido y avisos").performScrollTo().performClick()
            val toggle = compose.onNodeWithText("Resumen diario")
            compose.waitUntil(10_000) { toggle.isDisplayed() }
            toggle.assertIsOn()
            compose.onNodeWithText("8:00 p. m.").assertExists()
            capturePreview(app, "horario-resumen.png")
            compose.onNodeWithText("Ver resumen de hoy").performScrollTo().performClick()
            checkDailyPreview(app, "vista-resumen.png")
            compose.onNodeWithText("Cerrar").performClick()
            toggle.performClick()
            compose.waitUntil(5000) { !runBlocking { prefs.dailySummary.first().enabled } }
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) { toggle.isDisplayed() }
            toggle.assertIsOff()
            compose.onNodeWithText("Hora del aviso").assertDoesNotExist()
            compose.waitUntil(10_000) {
                WorkManager.getInstance(app).getWorkInfosByTag(DailySummaryWorker.TAG).get().all { it.state.isFinished }
            }
        } finally {
            runBlocking { prefs.setSummarySchedule(original) }
        }
    }

    @Test fun lateSummaryUsesPreviousDateAndProtectsLockedAmounts() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = prepareDailySummary()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.dailySummary.first() }
        val now = ZonedDateTime.now().withHour(2).withMinute(0)
        val yesterday = now.toLocalDate().minusDays(1)
        try {
            runBlocking {
                prefs.setSummarySchedule(DailySchedule(true, 1200))
                val summary = DailySummaryWorker.load(app, yesterday, now)
                assertEquals(-1500L, summary.net)
                assertEquals(8500L, summary.total)
                prefs.setAppLock(true)
                DailySummaryWorker.deliver(app, yesterday, now)
            }
            compose.waitUntil(10_000) { manager.dailyNotice() != null }
            val text = requireNotNull(manager.dailyNotice()).extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            assertFalse(text.contains("S/"))
            assertFalse(text.contains("Transporte"))
            assertTrue(text.contains("Abre Franca"))
        } finally {
            runBlocking {
                prefs.setAppLock(false)
                prefs.setSummarySchedule(original)
            }
            manager.cancel(DailySummaryWorker.ID)
        }
    }

    private fun simulatedSunday() = ZonedDateTime.now()
        .with(java.time.temporal.TemporalAdjusters.previous(java.time.DayOfWeek.SUNDAY))
        .withHour(21).withMinute(0).withSecond(0).withNano(0)

    private fun prepareWeek(sunday: ZonedDateTime): NotificationManager {
        val manager = prepareDailySummary()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val start = sunday.minusDays(6).withHour(0).toInstant().toEpochMilli()
        val end = sunday.toInstant().toEpochMilli()
        runBlocking {
            UserPreferences(app).markSummaryDay(sunday.minusWeeks(1).toLocalDate().toEpochDay(), weekly = true)
            repository.restore(repository.snapshot().copy(transactions = listOf(
                TransactionEntity(1, EntryType.EXPENSE, 1500, 1, categoryId = 1, note = "Anterior", occurredAt = start - 1),
                TransactionEntity(2, EntryType.INCOME, 30000, 2, categoryId = 2, note = "Venta del lunes", occurredAt = start),
                TransactionEntity(3, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Taxi", occurredAt = start + 1000),
                TransactionEntity(4, EntryType.TRANSFER, 5000, 2, toAccountId = 1, note = "Entre cuentas", occurredAt = end - 1000),
                TransactionEntity(5, EntryType.EXPENSE, 3000, 1, categoryId = 1, note = "Viaje del domingo", occurredAt = end),
                TransactionEntity(6, EntryType.EXPENSE, 9000, 1, categoryId = 1, note = "Después del corte", occurredAt = end + 60000)
            )))
        }
        manager.cancel(DailySummaryWorker.WEEK_ID)
        return manager
    }

    private fun NotificationManager.weekNotice() =
        activeNotifications.firstOrNull { it.id == DailySummaryWorker.WEEK_ID }?.notification

    @Test fun weeklyNoticeOpensMatchingWeek() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sunday = simulatedSunday()
        val manager = prepareWeek(sunday)
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.weeklySummary.first() }
        try {
            runBlocking {
                prefs.setSummarySchedule(DailySchedule(true, 1260, true))
                DailySummaryWorker.deliver(app, sunday.toLocalDate(), sunday.plusHours(5), true)
            }
            compose.waitUntil(10000) { manager.weekNotice() != null }
            val notice = requireNotNull(manager.weekNotice())
            val text = notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            for (value in listOf("Ingresos S/ 300.00", "Gastos S/ 42.50", "Balance semanal · S/ 257.50",
                "Saldo total · S/ 342.50", "Transporte · S/ 42.50")) assertTrue(text, value in text)
            assertFalse(notice.publicVersion.extras.toString().contains("S/"))
            notice.contentIntent.send()
            compose.waitUntil(10000) { compose.onNodeWithText("Balance semanal").isDisplayed() }
            compose.onNodeWithText("S/ 342.50").assertIsDisplayed()
            compose.onNodeWithText("Hasta las 9:00 p. m.").assertExists()
            Thread.sleep(500)
            capturePreview(app, "resumen-semanal.png")
            compose.onNodeWithText("Ver movimientos").performClick()
            compose.waitUntil(10000) { compose.onNodeWithText("Viaje del domingo").isDisplayed() }
            compose.onNodeWithText("Venta del lunes").assertExists()
            compose.onNodeWithText("Después del corte").assertDoesNotExist()
            compose.onNodeWithText("Anterior").assertDoesNotExist()
        } finally {
            runBlocking { prefs.setSummarySchedule(original) }
            manager.cancel(DailySummaryWorker.WEEK_ID)
        }
    }

    @Test fun weeklySettingsAndPreviewAreIndependent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        prepareDailySummary()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.weeklySummary.first() }
        val daily = runBlocking { prefs.dailySummary.first() }
        try {
            runBlocking { prefs.setSummarySchedule(DailySchedule(true, 1260, true)) }
            compose.onNodeWithContentDescription("Ajustes").performClick()
            compose.onNodeWithText("Sonido y avisos").performScrollTo().performClick()
            val toggle = compose.onNodeWithText("Resumen semanal")
            compose.waitUntil(10000) { toggle.isDisplayed() }
            toggle.assertIsOn()
            compose.onNodeWithText("9:00 p. m.").assertExists()
            compose.onNodeWithText("Cada domingo").assertExists()
            val preview = compose.onNodeWithText("Ver esta semana")
            preview.performScrollTo()
            Thread.sleep(500)
            capturePreview(app, "horario-semanal.png")
            preview.performClick()
            compose.waitUntil(10000) { compose.onNodeWithText("Balance semanal").isDisplayed() }
            compose.onNodeWithText("S/ 157.50").assertIsDisplayed()
            compose.onNodeWithText("Cerrar").performClick()
            toggle.performClick()
            compose.waitUntil(5000) { !runBlocking { prefs.weeklySummary.first().enabled } }
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10000) { toggle.isDisplayed() }
            toggle.assertIsOff()
            compose.onNodeWithText("Cada domingo").assertDoesNotExist()
            assertEquals(daily, runBlocking { prefs.dailySummary.first() })
            val work = WorkManager.getInstance(app)
            compose.waitUntil(10000) {
                work.getWorkInfosByTag(DailySummaryWorker.WEEK_TAG).get().all { it.state.isFinished }
            }
            assertTrue(work.getWorkInfosByTag(DailySummaryWorker.TAG).get().any { !it.state.isFinished })
        } finally {
            runBlocking { prefs.setSummarySchedule(original) }
        }
    }

    @Test fun weeklyPrivacyAndDeduplicationPreserveDailyNotice() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sunday = simulatedSunday()
        val day = sunday.toLocalDate()
        val manager = prepareWeek(sunday)
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.weeklySummary.first() }
        try {
            runBlocking {
                prefs.setSummarySchedule(DailySchedule(true, 1260, true))
                prefs.markSummaryDay(day.minusDays(1).toEpochDay())
                prefs.setAppLock(true)
                DailySummaryWorker.deliver(app, day, sunday)
                DailySummaryWorker.deliver(app, day, sunday, true)
            }
            compose.waitUntil(10000) { manager.weekNotice() != null && manager.dailyNotice() != null }
            val text = requireNotNull(manager.weekNotice()).extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            assertFalse(text.contains("S/"))
            assertFalse(text.contains("Transporte"))
            assertTrue(text.contains("resumen semanal"))
            manager.cancel(DailySummaryWorker.WEEK_ID)
            compose.waitUntil(5000) { manager.weekNotice() == null }
            runBlocking { DailySummaryWorker.deliver(app, day, sunday.plusMinutes(10), true) }
            assertNull(manager.weekNotice())
            assertNotNull(manager.dailyNotice())
        } finally {
            runBlocking {
                prefs.setAppLock(false)
                prefs.setSummarySchedule(original)
            }
            manager.cancel(DailySummaryWorker.ID)
            manager.cancel(DailySummaryWorker.WEEK_ID)
        }
    }

    @Test fun homeDailyBudgetUpdatesAndIgnoresTransfers() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val days = month.lengthOfMonth() - today.dayOfMonth + 1
        val last = today.minusWeeks(1)
        val prior = if (YearMonth.from(last) == month) 2500L else 0L
        fun stamp(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runBlocking {
            val initial = repository.snapshot()
            repository.restore(initial.copy(budgets = listOf(MonthlyBudgetEntity(month.toString(), 5000L * days + prior)),
                transactions = listOf(
                    TransactionEntity(1, EntryType.INCOME, 150000, 2, categoryId = 2, occurredAt = stamp(today)),
                    TransactionEntity(2, EntryType.EXPENSE, 2500, 1, categoryId = 1, note = "Taxi", occurredAt = stamp(last)),
                    TransactionEntity(3, EntryType.TRANSFER, 30000, 2, toAccountId = 1, occurredAt = stamp(today)),
                    TransactionEntity(4, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Pasaje", occurredAt = stamp(today))
                )))
        }
        val current = compose.onNode(hasText("Disponible para hoy") and hasText("S/ 37.50"))
        compose.waitUntil(10000) { current.isDisplayed() }
        compose.onNodeWithText("Esta semana · S/ 12.50 · 50 % menos").assertIsDisplayed()
        capturePreview(app, "inicio-inteligente.png")
        val extra = runBlocking { requireNotNull(repository.addEntry(EntryType.EXPENSE, 4000, 1, 1, "Taxi")) }
        compose.waitUntil(10000) { compose.onNodeWithText("Gastaste S/ 52.50 de S/ 50.00").isDisplayed() }
        compose.onNode(hasText("Disponible para hoy") and hasText("S/ 0.00")).assertIsDisplayed()
        runBlocking { repository.deleteEntry(extra) }
        compose.waitUntil(10000) { current.isDisplayed() }
        current.performClick()
        compose.onNodeWithText("Ver presupuesto").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Disponible para hoy · S/ 37.50").isDisplayed() }
    }

    @Test fun homeDailyPlanEstimatesAndRemovesPaidBills() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val month = YearMonth.now()
        fun bill(id: Long) = TransactionEntity(id, EntryType.EXPENSE, 1500, 2, note = "Internet",
            occurredAt = month.minusMonths(id).atEndOfMonth().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        runBlocking {
            repository.restore(repository.snapshot().copy(transactions = listOf(bill(1), bill(2)),
                budgets = listOf(MonthlyBudgetEntity(month.toString(), (month.lengthOfMonth() - LocalDate.now().dayOfMonth + 1) * 10000L))))
        }
        val card = compose.onNodeWithText("Disponible para hoy")
        compose.waitUntil(10000) { card.isDisplayed() && compose.onAllNodesWithText("S/ 70.00").fetchSemanticsNodes().size == 2 }
        card.performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Posibles pagos del mes").isDisplayed() }
        compose.onNodeWithText("S/ 55.00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("El saldo de tus cuentas limita lo disponible.").assertExists()
        Thread.sleep(400)
        capturePreview(app, "inicio-estimacion.png")
        runBlocking { repository.addEntry(EntryType.EXPENSE, 1500, 2, null, "Internet") }
        compose.waitUntil(10000) { compose.onAllNodesWithText("Posibles pagos del mes").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("S/ 55.00").fetchSemanticsNodes().size == 2 }
    }

    @Test fun homeOffersMonthlySetupWithoutCreatingABudget() {
        val start = compose.onNodeWithText("Configurar presupuesto diario")
        compose.waitUntil(10000) { start.isDisplayed() }
        start.performClick()
        compose.onNodeWithText("Definir límite mensual").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Definir presupuesto").isDisplayed() }
        assertTrue(runBlocking { repository.snapshot().budgets.isEmpty() })
    }

    private fun prepareBudgetAlerts(): NotificationManager {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName.endsWith(".validation"))
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        app.getSharedPreferences("budget_alerts", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        return app.getSystemService(NotificationManager::class.java).also { it.cancel(BudgetMonitor.ID) }
    }

    private fun NotificationManager.budgetNotice() = activeNotifications.firstOrNull { it.id == BudgetMonitor.ID }?.notification

    @Test fun smartCategoryOpensMatchingMovementsAndRespectsCorrections() {
        val manager = prepareBudgetAlerts()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val zone = ZoneId.systemDefault()
        val month = YearMonth.now(zone)
        fun date(ago: Long) = month.minusMonths(ago).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val current = TransactionEntity(4, EntryType.EXPENSE, 14_000, 1, categoryId = 1, note = "Taxi al trabajo", occurredAt = date(0))
        runBlocking {
            val initial = repository.snapshot()
            repository.restore(initial.copy(transactions = listOf(
                current.copy(id = 1, amountCents = 8_000, occurredAt = date(3)),
                current.copy(id = 2, amountCents = 10_000, occurredAt = date(2)),
                current.copy(id = 3, amountCents = 12_000, occurredAt = date(1)), current,
                TransactionEntity(5, EntryType.INCOME, 90000, 2, categoryId = 2, occurredAt = date(0)),
                TransactionEntity(6, EntryType.TRANSFER, 50000, 2, toAccountId = 1, occurredAt = date(0))
            )))
        }
        val home = compose.onNodeWithText("Transporte · S/ 40.00 más de lo habitual")
        compose.waitUntil(15_000) { home.isDisplayed() && manager.budgetNotice() != null }
        val notice = requireNotNull(manager.budgetNotice())
        assertTrue(notice.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("S/ 40.00"))
        assertFalse(notice.publicVersion.extras.toString().contains("Transporte"))
        capturePreview(app, "presupuesto-inicio.png")
        notice.contentIntent.send()
        val detail = compose.onNodeWithText("Transporte · S/ 40.00 más")
        compose.waitUntil(12_000) { detail.isDisplayed() }
        compose.onNodeWithText("Promedio de 3 meses anteriores · S/ 100.00").assertIsDisplayed()
        capturePreview(app, "presupuesto-detalle.png")
        compose.onNodeWithText("Usar promedio").performClick()
        compose.onNodeWithText("100.00").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        assertTrue(runBlocking { repository.snapshot().budgets.isEmpty() })
        detail.performClick()
        compose.waitUntil(10_000) { compose.onNodeWithText("Taxi al trabajo").isDisplayed() }
        compose.onNodeWithText("Transporte · ${reportMonthLabel(month)}").assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver a Reportes").performClick()
        runBlocking { repository.addEntry(EntryType.EXPENSE, 9500, 1, 1, "Taxi", existing = current) }
        compose.waitUntil(10_000) { manager.budgetNotice() == null && !detail.isDisplayed() }
    }

    @Test fun budgetThresholdsAreNotRepeatedAndUndoClearsTheNotice() {
        val manager = prepareBudgetAlerts()
        val month = YearMonth.now()
        val expense = runBlocking {
            repository.setMonthlyBudget(month, 10000)
            requireNotNull(repository.addEntry(EntryType.EXPENSE, 8000, 1, 1, "Pasajes"))
        }
        fun message() = manager.budgetNotice()?.extras?.getCharSequence(Notification.EXTRA_TEXT).toString()
        compose.waitUntil(12_000) { message().contains("80 %") }
        assertTrue(message().contains("S/ 20.00"))
        val home = compose.onNodeWithText("Quedan S/ 20.00 para el mes")
        home.performClick()
        val daily = hasText("Disponible para hoy ·", substring = true)
        compose.waitUntil(10_000) { compose.onNodeWithText("Balance del mes").isDisplayed() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(daily)
        compose.onNode(daily).assertIsDisplayed()
        manager.cancel(BudgetMonitor.ID)
        val nearLimit = runBlocking {
            val changed = requireNotNull(repository.addEntry(EntryType.EXPENSE, 8500, 1, 1, "Pasajes", existing = expense))
            kotlinx.coroutines.delay(2200)
            changed
        }
        assertNull(manager.budgetNotice())
        val atLimit = runBlocking { requireNotNull(repository.addEntry(EntryType.EXPENSE, 10000, 1, 1, "Pasajes", existing = nearLimit)) }
        compose.waitUntil(10_000) { message().contains("Alcanzaste") }
        val edited = runBlocking { requireNotNull(repository.addEntry(EntryType.EXPENSE, 11300, 1, 1, "Pasajes", existing = atLimit)) }
        compose.waitUntil(10_000) { message().contains("S/ 13.00") }
        runBlocking { repository.deleteEntry(edited) }
        compose.waitUntil(10_000) { manager.budgetNotice() == null }
        assertTrue(runBlocking { repository.snapshot().transactions.isEmpty() })
    }

    @Test fun reportsSaveMonthlyBudgetAndKeepItInTheEncryptedExport() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val month = YearMonth.now(ZoneId.systemDefault()).toString()
        runBlocking {
            val initial = repository.snapshot()
            repository.restore(initial.copy(transactions = listOf(
                TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Pasaje"),
                TransactionEntity(2, EntryType.INCOME, 12300, 2, categoryId = 2, note = "Venta")
            ), favorites = listOf(FavoriteEntity(1, "Pasaje", 1250, 1, 1))))
        }
        val dashboard = compose.onNodeWithContentDescription("Usar atajo Pasaje")
        compose.waitUntil(10_000) { dashboard.isDisplayed() }
        capturePreview(app, "franca-inicio.png")

        compose.onNodeWithContentDescription("Reportes").performClick()
        val list = compose.onNode(hasScrollToIndexAction())
        val balance = compose.onNodeWithText("Balance del mes")
        compose.waitUntil(10_000) { balance.isDisplayed() }
        list.performScrollToNode(hasText("Gastos por semana"))
        compose.onNodeWithText("Gastos por semana").assertIsDisplayed()
        list.performScrollToNode(hasText("Definir presupuesto"))
        compose.onNodeWithText("Definir presupuesto").performClick()
        compose.onNodeWithText("Límite de gasto (S/)").performTextInput("100")
        compose.onNodeWithText("Guardar").performClick()
        val editBudget = compose.onNodeWithText("Editar presupuesto")
        compose.waitUntil(10_000) { editBudget.isDisplayed() }
        val saved = runBlocking { repository.snapshot() }
        assertEquals(listOf(MonthlyBudgetEntity(month, 10_000)), saved.budgets)
        val password = "presupuesto-de-prueba".toCharArray()
        val encrypted = BackupCipher.encrypt(saved.encode(), password)
        assertEquals(saved.budgets, BackupSnapshot.decode(BackupCipher.decrypt(encrypted, password)).budgets)
        list.performScrollToNode(hasText("Disponible ·", substring = true))
        compose.onNodeWithText("Disponible ·", substring = true).assertIsDisplayed()
        capturePreview(app, "franca-presupuesto.png")
    }

    @Test fun accessibilityFocusOpensAndDismissesRegisterWithoutSaving() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun control(label: String): AccessibilityNodeInfo {
            // Compose exposes virtual descendants. Query them directly, including merged buttons.
            fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                if (node.isVisibleToUser && node.contentDescription?.toString() == label) return node
                for (index in 0 until node.childCount) {
                    val child = node.getChild(index) ?: continue
                    find(child)?.let { return it }
                }
                return null
            }
            var control: AccessibilityNodeInfo? = null
            compose.waitUntil(10_000) {
                val root = automation.rootInActiveWindow
                val node = root?.takeIf { it.packageName == "com.grafito.finanzas.validation" }
                    ?.let(::find)
                control = generateSequence(node) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
                control != null
            }
            return requireNotNull(control)
        }
        fun activate(label: String) {
            val node = control(label)
            assertTrue(label, node.isAccessibilityFocused ||
                node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS))
            assertTrue(label, node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            compose.waitForIdle()
        }
        val original = automation.serviceInfo
        try {
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
            }
            val manager = compose.activity.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
            compose.waitUntil(5000) { manager.isTouchExplorationEnabled }
            activate("Registrar movimiento")
            control("Dictar movimiento")
            activate("Cerrar registro")
            control("Registrar movimiento")
            assertTrue(historyEntries().isEmpty())
        } finally {
            automation.serviceInfo = original
        }
    }

    @Test fun visualTourWithPopulatedAccountsAndDarkTheme() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val play = InstrumentationRegistry.getArguments().getString("playAssets") == "true"
        if (play) exportPlayBrand(app)
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.darkAppearance.first() }
        val now = System.currentTimeMillis()
        val month = YearMonth.now()
        val days = month.lengthOfMonth() - LocalDate.now().dayOfMonth + 1
        val yesterday = LocalDate.now().minusDays(1).atTime(17, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val extras = if (play && LocalDate.now().dayOfMonth > 1) listOf(
            TransactionEntity(4, EntryType.EXPENSE, 7200, 2, categoryId = 3, note = "Mercado", occurredAt = yesterday),
            TransactionEntity(5, EntryType.EXPENSE, 4900, 2, categoryId = 4, note = "Internet", occurredAt = yesterday - 3600000),
            TransactionEntity(6, EntryType.EXPENSE, 2450, 2, categoryId = 1, note = "Taxi", occurredAt = yesterday - 7200000)
        ) else emptyList()
        fun capture(name: String) {
            compose.waitForIdle()
            Thread.sleep(550)
            capturePreview(app, "diseno-$name.png")
        }
        try {
            runBlocking {
                prefs.setDarkAppearance(false)
                val snapshot = repository.snapshot()
                repository.restore(snapshot.copy(
                    categories = if (!play) snapshot.categories else listOf(
                        CategoryEntity(1, "Transporte", ""), CategoryEntity(2, "Ventas", "", EntryType.INCOME),
                        CategoryEntity(3, "Alimentación", ""), CategoryEntity(4, "Servicios", "")),
                    transactions = extras + listOf(
                        TransactionEntity(1, EntryType.INCOME, 185000, 2, categoryId = 2, note = "Venta de libros", occurredAt = if (extras.isEmpty()) now - 3000 else yesterday - 10800000),
                        TransactionEntity(2, EntryType.TRANSFER, 25000, 2, toAccountId = 1, occurredAt = now - 2000),
                        TransactionEntity(3, EntryType.EXPENSE, 1850, 1, categoryId = 1, note = "Taxi al trabajo", occurredAt = now - 1000)
                    ), favorites = listOf(FavoriteEntity(1, "Pasaje", 350, 1, 1), FavoriteEntity(2, "Taxi", 1500, categoryId = 1, accountId = 2)),
                    budgets = listOf(MonthlyBudgetEntity(month.toString(), 5500L * days + extras.sumOf { it.amountCents }))))
            }
            compose.waitUntil(10000) { compose.onNodeWithText("S/ 36.50").isDisplayed() }
            capture("inicio")
            runBlocking { prefs.setDarkAppearance(true) }
            capture("oscuro")
            runBlocking { prefs.setDarkAppearance(false) }
            compose.onNodeWithText("Ver saldos por cuenta").performClick()
            compose.onNodeWithText("Ocultar saldos por cuenta").assertExists().performClick()
            for ((tab, name) in listOf("Movimientos" to "historial", "Cuentas" to "cuentas", "Reportes" to "reportes", "Ajustes" to "ajustes")) {
                compose.onNodeWithContentDescription(tab).performClick()
                capture(name)
            }
            compose.onNodeWithContentDescription("Inicio").performClick()
            openRegisterWhenReady()
            compose.onNodeWithContentDescription("Monto").performTextInput("19.50")
            capture("registro")
            compose.onNodeWithText("Guardar gasto").performClick()
            compose.waitUntil(10000) { compose.onNodeWithText("S/ 17.00").isDisplayed() }
            compose.onNodeWithText("Deshacer").performClick()
            compose.waitUntil(10000) { compose.onNodeWithText("S/ 36.50").isDisplayed() }
        } finally {
            runBlocking { prefs.setDarkAppearance(original) }
        }
    }

    private fun capturePreview(app: Application, name: String) {
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        try {
            File(app.getExternalFilesDir(null), name).outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            image.recycle()
        }
    }

    private fun openCenter(fromReports: Boolean = false): Application {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val today = LocalDate.now()
        val first = today.withDayOfMonth(1)
        fun time(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val expenses = listOf(
            TransactionEntity(1, EntryType.EXPENSE, 12300, 2, categoryId = 1, note = "Taxi actual", occurredAt = time(first)),
            TransactionEntity(2, EntryType.EXPENSE, 10000, 2, categoryId = 1, note = "Taxi anterior", occurredAt = time(first.minusMonths(1))),
            TransactionEntity(3, EntryType.TRANSFER, 9000, 2, toAccountId = 1, occurredAt = time(first))
        ) + (0L..2L).map {
            TransactionEntity(10 + it, EntryType.EXPENSE, 1990, 2, note = "Música", occurredAt = time(first.minusMonths(it)))
        } + (1L..4L).map {
            TransactionEntity(20 + it, EntryType.EXPENSE, 750, 1, note = "Café $it", occurredAt = time(today))
        }
        runBlocking {
            val current = repository.snapshot()
            repository.restore(current.copy(accounts = current.accounts.map { it.copy(openingBalanceCents = 120000) },
                transactions = expenses, goals = listOf(Goal(accountId = 1, name = "Mi laptop", target = 80000, icon = "💻",
                    history = listOf(Contribution(20000, time(first.minusMonths(1))), Contribution(6000, time(first)), Contribution(-1000, time(today))))),
                budgets = listOf(MonthlyBudgetEntity(YearMonth.from(today).toString(), 18000))))
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("Café 4").fetchSemanticsNodes().isNotEmpty() }
        if (fromReports) {
            compose.onNodeWithContentDescription("Reportes").performClick()
            compose.waitUntil(6000) { compose.onNodeWithContentDescription("Centro de inteligencia financiera").isDisplayed() }
            compose.onNodeWithContentDescription("Centro de inteligencia financiera").performClick()
        } else {
            compose.onNodeWithContentDescription("Franca Inteligente").performClick()
            compose.onNodeWithText("Centro de inteligencia financiera").performClick()
        }
        compose.waitUntil(10000) { compose.onNode(hasText("S/ 172.90") and hasAnyAncestor(isDialog())).isDisplayed() }
        compose.waitUntil(10000) { compose.onNodeWithText("Presupuesto · S/ 180.00").isDisplayed() }
        return app
    }

    @Test fun centerComparesAndSimulates() {
        val app = openCenter()
        Thread.sleep(550)
        capturePreview(app, "centro-resumen.png")
        compose.onNodeWithText("Subió 23 %").assertIsDisplayed()
        compose.onNodeWithText("Comparar movimientos").performScrollTo().performClick()
        compose.onNode(hasText("Taxi actual") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("Taxi anterior") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText("Volver al resumen").performClick()
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Ver gastos del mes")))
            .performScrollToNode(hasText("Ahorro posible · S/ 7.50"))
        compose.onNodeWithText("Ahorro posible · S/ 7.50").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("50 %").performScrollTo().performClick()
        compose.onNodeWithText("Ahorro posible · S/ 15.00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ver gastos pequeños").performScrollTo().performClick()
        compose.onNodeWithText("Movimientos · 4").assertIsDisplayed()
        assertEquals(10, historyEntries().size)
        assertEquals(25000L, runBlocking { repository.snapshot().goals.single().saved })
    }

    @Test fun centerPaymentsAndGoalsDark() {
        val prefs = UserPreferences(ApplicationProvider.getApplicationContext<Application>())
        val original = runBlocking { prefs.darkAppearance.first() }
        try {
            runBlocking { prefs.setDarkAppearance(true) }
            val app = openCenter(true)
            val list = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(isDialog()))
            list.performScrollToNode(hasText("Te faltan S/ 550.00"))
            compose.onNodeWithText("+S/ 50.00").assertIsDisplayed()
            compose.onNodeWithText("Te faltan S/ 550.00").assertIsDisplayed()
            Thread.sleep(450)
            capturePreview(app, "centro-oscuro.png")
            list.performScrollToNode(hasText("Revisar pagos"))
            compose.onNodeWithText("Revisar pagos").performClick()
            compose.onNodeWithText("Movimientos · 3").assertIsDisplayed()
            compose.onNodeWithContentDescription("Cerrar centro").performClick()
            compose.onNodeWithContentDescription("Reportes").assertIsSelected()
        } finally { runBlocking { prefs.setDarkAppearance(original) } }
    }

    @Test fun centerEmptyAndRefresh() {
        compose.onNodeWithContentDescription("Franca Inteligente").performClick()
        compose.onNodeWithText("Centro de inteligencia financiera").performClick()
        compose.waitUntil(8000) { compose.onNodeWithText("Aún no hay datos de este mes").isDisplayed() }
        runBlocking { repository.addEntry(EntryType.EXPENSE, 550, 2, 1, "Pasaje") }
        compose.waitUntil(8000) { compose.onNode(hasText("S/ 5.50") and hasAnyAncestor(isDialog())).isDisplayed() }
        compose.onNodeWithText("Aún no hay datos de este mes").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cerrar centro").performClick()
        compose.onNodeWithText("¿Qué quieres saber?").assertIsDisplayed()
    }

    private fun openQuestions(): Application {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val now = System.currentTimeMillis()
        runBlocking {
            val current = repository.snapshot()
            repository.restore(current.copy(categories = current.categories.filterNot { it.name == "Alimentación" } + CategoryEntity(90000, "Alimentación", ""),
                transactions = listOf(
                    TransactionEntity(1, EntryType.EXPENSE, 1250, 2, categoryId = 1, note = "Taxi simulado", occurredAt = now),
                    TransactionEntity(2, EntryType.EXPENSE, 1800, 1, categoryId = 90000, note = "Almuerzo", occurredAt = now),
                    TransactionEntity(3, EntryType.TRANSFER, 5000, 2, toAccountId = 1, occurredAt = now))))
        }
        compose.waitUntil(10000) { compose.onNodeWithContentDescription("Franca Inteligente").isDisplayed() }
        compose.waitForIdle()
        compose.waitUntil(10000) { compose.onNodeWithText("S/ 69.50").isDisplayed() }
        Thread.sleep(400)
        capturePreview(app, "smart-home.png")
        compose.onNodeWithContentDescription("Franca Inteligente").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("¿Qué quieres saber?").isDisplayed() }
        return app
    }

    @Test fun askByTextAndSuggestion() {
        val app = openQuestions()
        Thread.sleep(400)
        capturePreview(app, "smart-ask.png")
        compose.onNodeWithText("¿Cuánto gasté en comida este mes?").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("S/ 18.00").isDisplayed() }
        compose.onNodeWithText("Ver preguntas").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("¿Cuánto gasté hoy?")
        compose.onNodeWithContentDescription("Enviar pregunta").performClick()
        compose.waitUntil(5000) { compose.onNode(hasText("S/ 30.50") and hasAnyAncestor(isDialog())).isDisplayed() }
        Thread.sleep(400)
        capturePreview(app, "smart-result.png")
        compose.onNodeWithContentDescription("Cerrar preguntas").performClick()
        assertEquals(3, historyEntries().size)
    }

    @Test fun askTransportAndUnknown() {
        openQuestions()
        compose.onNodeWithText("Muéstrame todos mis pagos de transporte").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("S/ 12.50").isDisplayed() }
        compose.onNode(hasSetTextAction()).performTextInput("Borra mis gastos")
        compose.onNodeWithContentDescription("Enviar pregunta").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Necesito más detalle").isDisplayed() }
        assertEquals(3, historyEntries().size)
    }

    @Test fun askWithRealVoice() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("questionsVoice") == "true")
        val app = openQuestions()
        compose.waitUntil(150000) { compose.onNode(hasText("S/ 30.50") and hasAnyAncestor(isDialog())).isDisplayed() }
        Thread.sleep(400)
        capturePreview(app, "smart-dictation.png")
        assertEquals(3, historyEntries().size)
    }

    private fun openReconciliation() {
        compose.onNodeWithContentDescription("Cuentas").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Conciliar").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Conciliar").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Saldo real").isDisplayed() }
    }

    @Test fun reconcileExpenseWithConfirmation() {
        openReconciliation()
        compose.onNodeWithText("Saldo real").performClick()
        for (digit in listOf("8", "5")) compose.onNodeWithContentDescription(digit).performClick()
        compose.onNodeWithText("Aplicar importe").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("En Franca sobran S/ 15.00").isDisplayed() }
        capturePreview(ApplicationProvider.getApplicationContext(), "conciliar.png")
        compose.onNodeWithText("Revisar gasto por diferencia").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Guardar gasto").isDisplayed() }
        assertTrue(historyEntries().isEmpty())
        compose.onNodeWithText("Guardar gasto").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Los saldos coinciden").isDisplayed() }
        val saved = historyEntries().single()
        assertEquals(1500L, saved.amountCents)
        assertEquals(2L, saved.accountId)
        assertEquals(EntryType.EXPENSE, saved.type)
    }

    @Test fun reconcileZeroAndCancel() {
        openReconciliation()
        compose.onNodeWithText("Saldo real").performClick()
        compose.onNodeWithContentDescription("0").performClick()
        compose.onNodeWithText("Aplicar importe").performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("En Franca sobran S/ 100.00").isDisplayed() }
        compose.onNodeWithContentDescription("Cerrar conciliación").performClick()
        assertTrue(historyEntries().isEmpty())
    }

    @Test fun reconcileDuplicatesStayUntouched() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val row = TransactionEntity(1, EntryType.EXPENSE, 1250, 2, categoryId = 1, note = "Taxi doble")
        runBlocking { repository.restore(repository.snapshot().copy(transactions = listOf(row, row.copy(id = 2)))) }
        openReconciliation()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Posible duplicado").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Posible duplicado").performScrollTo()
        capturePreview(app, "conciliar-doble.png")
        compose.onNodeWithContentDescription("Cerrar conciliación").performClick()
        assertEquals(2, historyEntries().size)
    }

    @Test fun reconcileImportedFileOnDevice() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("filePicker") == "true")
        openReconciliation()
        compose.onNodeWithText("Importar estado de cuenta").performClick()
        // DocumentsUI temporarily owns the window, so Compose has no active roots.
        compose.waitUntil(150000) {
            runCatching { compose.onAllNodesWithText("Posible movimiento faltante").fetchSemanticsNodes().isNotEmpty() }
                .getOrDefault(false)
        }
        compose.waitForIdle()
        Thread.sleep(500) // Let the system picker finish its closing animation.
        capturePreview(ApplicationProvider.getApplicationContext(), "conciliar-csv.png")
        compose.onNodeWithText("Revisar como nuevo").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Guardar gasto").isDisplayed() }
        assertTrue(historyEntries().isEmpty())
        compose.onNodeWithText("Guardar gasto").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("1 de 1 filas coinciden.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        val saved = historyEntries().single()
        assertEquals(1250L, saved.amountCents)
        assertEquals(2L, saved.accountId)
        assertEquals("Taxi simulado", saved.note)
        assertEquals(java.time.LocalDate.of(2026, 4, 15), java.time.Instant.ofEpochMilli(saved.occurredAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }

    private fun openWallet() {
        val now = System.currentTimeMillis()
        runBlocking {
            repository.restore(repository.snapshot().copy(
                accounts = listOf(AccountEntity(1, "Efectivo", 35000), AccountEntity(2, "Yape", 68000),
                    AccountEntity(3, "Plin", 25000), AccountEntity(4, "BCP", 150000)),
                transactions = listOf(
                    TransactionEntity(1, EntryType.EXPENSE, 1250, 1, categoryId = 1, note = "Taxi simulado", occurredAt = now),
                    TransactionEntity(2, EntryType.INCOME, 8000, 2, categoryId = 2, note = "Venta por Yape", occurredAt = now - 1000),
                    TransactionEntity(3, EntryType.TRANSFER, 3000, 2, toAccountId = 3, occurredAt = now - 2000)
                ), defaultAccountId = 2))
        }
        compose.onNodeWithContentDescription("Cuentas").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("S/ 2,847.50").isDisplayed() }
    }

    private fun walletRow(name: String) = compose.onNode(hasText(name) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

    @Test fun walletSwipeAndPrivacySurviveRecreation() {
        openWallet()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = UserPreferences(app)
        val original = runBlocking { prefs.darkAppearance.first() }
        try {
            runBlocking { prefs.setDarkAppearance(false) }
            walletRow("Yape").assertIsSelected()
            val cards = compose.onNodeWithContentDescription("Tarjetas de cuentas")
            Thread.sleep(450)
            capturePreview(app, "billetera-claro.png")
            cards.performTouchInput { swipeLeft(startX = width * .8f, endX = width * .2f, durationMillis = 360) }
            walletRow("Plin").assertIsSelected()
            compose.onNodeWithContentDescription("Ocultar saldos").performClick()
            compose.onNodeWithText("S/ 2,847.50").assertDoesNotExist()
            compose.onNodeWithText("S/ 280.00").assertDoesNotExist()
            compose.onNodeWithText("Saldo inicial · S/ 250.00").assertDoesNotExist()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithContentDescription("Mostrar saldos").assertIsDisplayed()
            walletRow("Plin").assertIsSelected()
            compose.onNodeWithContentDescription("Mostrar saldos").performClick()
            compose.onNodeWithContentDescription("Inicio").performClick()
            compose.onNodeWithContentDescription("Cuentas").performClick()
            walletRow("Plin").assertIsSelected()
            runBlocking { prefs.setDarkAppearance(true) }
            compose.waitUntil(5000) {
                var dark = false
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val window = compose.activity.window
                    dark = !WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
                }
                dark
            }
            compose.waitForIdle()
            Thread.sleep(400)
            capturePreview(app, "billetera-oscuro.png")
            cards.performTouchInput { swipeRight(startX = width * .2f, endX = width * .8f, durationMillis = 360) }
            walletRow("Yape").assertIsSelected()
            assertEquals(2L, runBlocking { repository.snapshot().defaultAccountId })
        } finally {
            runBlocking { prefs.setDarkAppearance(original) }
        }
    }

    @Test fun walletActionsUseSelectedAccountAndHistoryIncludesBothSides() {
        openWallet()
        scrollToWalletAccount("Plin")
        walletRow("Plin").assertIsDisplayed().performClick()
        // Selecting a row returns the list to the pager, recycling offscreen rows.
        scrollToWalletAccount("Plin")
        walletRow("Plin").assertIsSelected()
        compose.onNode(hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(0)
        capturePreview(ApplicationProvider.getApplicationContext(), "conciliar-billetera.png")
        compose.onNodeWithText("Conciliar").performClick()
        compose.onNodeWithText("Plin · S/ 280.00").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar conciliación").performClick()
        compose.onNodeWithText("Registrar").performClick()
        compose.onNodeWithText("Desde Plin").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar registro").performClick()
        compose.onNodeWithText("Transferir").performClick()
        compose.onNode(hasText("Cuenta de origen") and hasText("Plin")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar transferencia").performClick()
        compose.onNodeWithText("Historial").performClick()
        compose.onNodeWithText("Cuenta · Plin").assertIsSelected()
        compose.waitUntil(10000) { compose.onNodeWithText("Transferencia").isDisplayed() }
        compose.onNodeWithText("Venta por Yape").assertDoesNotExist()
        compose.onNodeWithText("Taxi simulado").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cuentas").performClick()
        scrollToWalletAccount("Yape")
        walletRow("Yape").assertIsDisplayed().performClick()
        compose.onNodeWithText("Historial").performClick()
        compose.onNodeWithText("Cuenta · Yape").assertIsSelected()
        compose.waitUntil(10000) { compose.onNodeWithText("Venta por Yape").isDisplayed() }
        compose.onNodeWithText("Transferencia").assertIsDisplayed()
        compose.onNodeWithText("Taxi simulado").assertDoesNotExist()
        assertEquals(3, historyEntries().size)
        compose.onNodeWithContentDescription("Inicio").performClick()
        compose.onNodeWithText("Ver todos").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Taxi simulado").isDisplayed() }
        compose.onNodeWithText("Venta por Yape").assertIsDisplayed()
    }

    private fun scrollToWalletAccount(name: String) {
        compose.onNode(hasScrollToIndexAction() and hasScrollAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @Test fun removingActiveCardFallsBackToDefaultWithoutChangingIt() {
        openWallet()
        scrollToWalletAccount("BCP")
        walletRow("BCP").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Registrar").isDisplayed() }
        scrollToWalletAccount("BCP")
        walletRow("BCP").assertIsSelected()
        compose.onNodeWithContentDescription("Opciones de BCP").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Eliminar cuenta").isDisplayed() }
        compose.onNodeWithText("Eliminar cuenta").performClick()
        compose.onNodeWithText("Eliminar").performClick()
        compose.waitUntil(10000) { runBlocking { repository.snapshot().accounts.size == 3 } }
        scrollToWalletAccount("Yape")
        walletRow("Yape").assertIsSelected()
        compose.onNode(hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(0)
        compose.onNodeWithText("Registrar").performScrollTo().performClick()
        compose.onNodeWithText("Desde Yape").assertIsDisplayed()
        assertEquals(2L, runBlocking { repository.snapshot().defaultAccountId })
    }

    @Test fun walletKeepsSelectionWhenAnotherAccountIsDeleted() {
        openWallet()
        scrollToWalletAccount("Plin")
        walletRow("Plin").assertIsDisplayed().performClick()
        scrollToWalletAccount("BCP")
        compose.onNodeWithContentDescription("Opciones de BCP").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithText("Eliminar cuenta").isDisplayed() }
        compose.onNodeWithText("Eliminar cuenta").performClick()
        compose.onNodeWithText("Eliminar").performClick()
        compose.waitUntil(10000) { runBlocking { repository.snapshot().accounts.size == 3 } }
        scrollToWalletAccount("Plin")
        walletRow("Plin").assertIsSelected()
        compose.onNode(hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(0)
        compose.onNodeWithText("S/ 1,347.50").performScrollTo().assertIsDisplayed()
    }

    @Test fun walletCanJumpToAnAccountFarBelowTheCards() {
        runBlocking {
            repository.restore(repository.snapshot().copy(
                accounts = (1L..20L).map { AccountEntity(it, "Ahorro $it", 1000L) }, defaultAccountId = 1))
        }
        compose.onNodeWithContentDescription("Cuentas").performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("S/ 200.00").isDisplayed() }
        compose.onNode(hasScrollToIndexAction() and hasScrollAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToIndex(19)
        walletRow("Ahorro 20").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Registrar").isDisplayed() }
        compose.onNodeWithText("20 de 20").assertIsDisplayed()
        compose.onNodeWithText("Registrar").performClick()
        compose.onNodeWithText("Desde Ahorro 20").assertIsDisplayed()
        assertEquals(1L, runBlocking { repository.snapshot().defaultAccountId })
    }

    @Test fun walletCanCreateTransferAndRemoveAccountsFromTheCardMenu() {
        compose.onNodeWithContentDescription("Cuentas").performClick()
        compose.onNodeWithText("Nueva cuenta").performClick()
        compose.onNodeWithText("Nombre · Ej.: Yape, BCP").performTextInput("BCP")
        compose.onNodeWithText("Saldo inicial (S/)").performTextInput("3200")
        compose.onNodeWithText("Crear").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().accounts.size == 3 } }
        val before = runBlocking { repository.snapshot() }
        val bcp = before.accounts.single { it.name == "BCP" }
        scrollToWalletAccount("BCP")
        compose.onNodeWithContentDescription("Opciones de BCP").performScrollTo().performClick()
        compose.onNode(hasText("Transferir") and hasAnyAncestor(isPopup())).performClick()
        compose.onNode(hasText("Cuenta de origen") and hasText("BCP")).assertIsDisplayed()
        compose.onNodeWithText("Cuenta de destino").performClick()
        compose.onNodeWithText("Elegir cuenta de destino").assertIsDisplayed()
        compose.onNode(hasText("Efectivo") and hasAnyAncestor(isDialog()) and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).assertIsSelected().performClick()
        compose.onNodeWithContentDescription("Monto").performScrollTo().performTextInput("12.50")
        compose.onNodeWithText("Guardar transferencia").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.size == 1 } }
        val after = runBlocking { repository.snapshot() }
        val transfer = after.transactions.single()
        assertEquals(EntryType.TRANSFER, transfer.type)
        assertEquals(bcp.id, transfer.accountId)
        assertEquals(1L, transfer.toAccountId)
        assertEquals(1250L, transfer.amountCents)
        assertEquals(before.accounts.sumOf { it.openingBalanceCents },
            FinanceMath.accountBalances(after.accounts, after.transactions).values.sum())

        compose.onNodeWithContentDescription("Inicio").performClick()
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("Transferencia registrada").assertDoesNotExist()
        compose.onNodeWithText("Transferencia").performClick()
        compose.onNodeWithText("Desde").assertIsDisplayed()
        compose.onNodeWithText("Hacia").assertIsDisplayed()
        compose.onNodeWithText("BCP").assertIsDisplayed()
        compose.onNodeWithText("Efectivo").assertIsDisplayed()
        val close = compose.onNodeWithText("Cerrar")
        val closePixels = close.captureToImage().toPixelMap()
        assertEquals(FrancaLightColors.primary, closePixels[closePixels.width / 5, closePixels.height / 2])
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            File(compose.activity.getExternalFilesDir(null), "franca-detalle-transferencia.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }
        close.performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText("Transferencia").performClick()
        compose.onNodeWithContentDescription("Eliminar transferencia").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.isEmpty() } }
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().transactions.size == 1 } }
        compose.onNodeWithContentDescription("Cuentas").performClick()

        compose.onNodeWithContentDescription("Opciones de Yape").performScrollTo().performClick()
        compose.onNodeWithText("Eliminar cuenta").performClick()
        compose.onNodeWithText("Eliminar Yape").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(3, runBlocking { repository.snapshot().accounts.size })
        compose.onNodeWithContentDescription("Opciones de Yape").performScrollTo().performClick()
        compose.onNodeWithText("Eliminar cuenta").performClick()
        compose.onNodeWithText("Eliminar").performClick()
        compose.waitUntil(10_000) { runBlocking { repository.snapshot().accounts.none { it.name == "Yape" } } }
    }
}
