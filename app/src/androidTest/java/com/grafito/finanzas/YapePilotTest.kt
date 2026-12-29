package com.grafito.finanzas

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.ComponentName
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.ui.theme.FrancaLightColors
import com.grafito.finanzas.model.FinanceMath
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.VoiceCategory
import com.grafito.finanzas.model.VoiceIntent
import com.grafito.finanzas.notifications.YapeAlerts
import com.grafito.finanzas.notifications.processPaymentNotice
import com.grafito.finanzas.notifications.FrancaNotices
import com.grafito.finanzas.notifications.YapeNotificationListener
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

class YapePilotTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var app: Application
    private lateinit var db: FinanceDatabase
    private lateinit var prefs: UserPreferences
    private lateinit var notifications: NotificationManager
    private val listener = "com.grafito.finanzas.validation/com.grafito.finanzas.notifications.YapeNotificationListener"

    private fun assertSaveButtonUsesFrancaBlue(label: String) {
        val pixels = compose.onNodeWithText(label).captureToImage().toPixelMap()
        assertEquals(FrancaLightColors.primary, pixels[pixels.width / 8, pixels.height / 2])
    }

    private fun shell(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }
    }

    private val fixture = object : ExternalResource() {
        override fun before(): Unit = runBlocking {
            app = ApplicationProvider.getApplicationContext()
            check(app.packageName == "com.grafito.finanzas.validation")
            db = FinanceDatabase.get(app)
            prefs = UserPreferences(app)
            notifications = app.getSystemService(NotificationManager::class.java)
            FinanceRepository(db).restore(BackupSnapshot(
                accounts = listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "Yape")),
                categories = listOf(CategoryEntity(21, "Ventas", "", EntryType.INCOME), CategoryEntity(22, "Transporte", "", EntryType.EXPENSE)),
                transactions = emptyList(), favorites = emptyList(), defaultAccountId = 1
            ))
            prefs.setOpenQuick(false)
            prefs.setYapeCapture(false)
            if (Build.VERSION.SDK_INT >= 33) shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
            shell("cmd notification disallow_listener $listener")
            notifications.createNotificationChannel(NotificationChannel("fixture", "Avisos de prueba", NotificationManager.IMPORTANCE_DEFAULT))
            withTimeout(15_000) { YapeNotificationListener.connected.first { !it } }
            Unit
        }

        override fun after() {
            notifications.cancelAll()
            shell("cmd notification disallow_listener $listener")
            runBlocking { prefs.setYapeCapture(false) }
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    // Process only the validation app's own posted notification, without access to the user's inbox.
    private fun postFixture(id: Int, notification: Notification) {
        check(!YapeNotificationListener.connected.value)
        notifications.notify(id, notification)
        compose.waitUntil(5000) { notifications.activeNotifications.any { it.id == id && it.tag == null } }
        val event = notifications.activeNotifications.single { it.id == id && it.tag == null }
        check(event.packageName == app.packageName)
        runBlocking { app.processPaymentNotice(event, this, prefs) }
    }

    private fun voiceNotice(outgoing: Boolean): YapeSuggestion {
        runBlocking {
            FinanceRepository(db).addAccount("Interbank", 0)
            prefs.setYapeCapture(true)
        }
        val message = if (outgoing) "Plineaste S/ 3.50 a Ana Maria Perez"
            else "Persona de prueba te envió un pago por S/12,50. El cód. de seguridad es:000."
        postFixture(754, Notification.Builder(app, "fixture")
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("Prueba de Franca Voz").setContentText(message).build())
        val notice = runBlocking { withTimeout(15_000) { YapeInbox(db).pending.first { it.size == 1 }.single() } }
        assertEquals(outgoing, notice.outgoing)
        assertEquals(if (outgoing) "Plin" else "Yape", notice.provider)
        awaitAction(notice.id, "🎙️ Dictar")
        return notice
    }

    private fun verifyVoice(outgoing: Boolean, expected: String) = runBlocking {
        val entry = withTimeout(120_000) { db.dao().transactions().first { it.isNotEmpty() }.single() }
        assertEquals(if (outgoing) 350L else 1250L, entry.amountCents)
        assertEquals(if (outgoing) EntryType.EXPENSE else EntryType.INCOME, entry.type)
        assertEquals(if (outgoing) "Interbank" else "Yape", db.dao().allAccounts().single { it.id == entry.accountId }.name)
        assertEquals(if (outgoing) 22L else 21L, entry.categoryId)
        assertEquals(categoryNameKey(expected), categoryNameKey(entry.note))
        assertEquals(outgoing, entry.recipientKey != null)
        assertTrue(YapeInbox(db).pending.first().isEmpty())
    }

    private fun simulatedSpeech(outgoing: Boolean, expected: String, vararg phrases: String) {
        val notice = voiceNotice(outgoing)
        runBlocking {
            val categories = db.dao().allCategories()
            val account = requireNotNull(VoiceCategory.account(notice.provider, db.dao().allAccounts()))
            var concept: String? = null
            for (phrase in phrases) {
                when (val answer = VoiceCategory.interpret(phrase, outgoing, categories, concept)) {
                    is VoiceIntent.AskCategory -> {
                        concept = answer.concept
                        assertTrue(db.dao().allTransactions().isEmpty())
                    }
                    is VoiceIntent.Record -> assertNotNull(YapeInbox(db).confirmForReview(notice.id,
                        account.id, notice.amountCents, answer.category.id, null, concept = answer.concept))
                    else -> fail("Unexpected response: $answer")
                }
            }
        }
        verifyVoice(outgoing, expected)
    }

    @Test fun conversationalPlin() = simulatedSpeech(true, "Taxi al trabajo", "Fue un taxi al trabajo")
    @Test fun conversationalYape() = simulatedSpeech(false, "Venta de libros", "Me pagaron por la venta de libros")
    @Test fun conversationalFollowUp() = simulatedSpeech(true, "Carrera al aeropuerto",
        "Fue una carrera al aeropuerto", "Transporte")

    @Test fun aSinglePendingYapeOpensTheReviewDirectly() {
        val notice = sentSuggestion().copy(amountCents = 4250, outgoing = false)
        assertTrue(runBlocking { YapeInbox(db).record(notice) })
        val pending = compose.onNodeWithText("Yape por revisar")
        compose.waitUntil(10_000) { pending.isDisplayed() }
        pending.performClick()
        compose.onNodeWithText("Revisar ingreso de Yape").assertIsDisplayed()
        compose.onNodeWithText("Monto en soles").performTextReplacement("36.50")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Revisar ingreso de Yape").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("36.50")).assertIsDisplayed()
        assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
        compose.onNodeWithContentDescription("Cerrar revisión").performClick()
        pending.assertIsDisplayed()
    }

    @Test fun homeLetsYouChooseYapeAndUndoRestoresTheOriginalNotice() {
        val inbox = YapeInbox(db)
        val newest = sentSuggestion()
        val older = sentSuggestion().copy(
            amountCents = 500,
            receivedAt = newest.receivedAt - 60_000,
            outgoing = false
        )
        runBlocking {
            assertTrue(inbox.record(older))
            assertTrue(inbox.record(newest))
        }
        val pending = compose.onNodeWithText("2 pagos por revisar")
        compose.waitUntil(10_000) { pending.isDisplayed() }
        pending.performClick()

        compose.onNodeWithText("Pagos por revisar").assertIsDisplayed()
        val received = compose.onNode(hasText("Yape recibido") and hasText(Money.format(older.amountCents)))
        val sent = compose.onNode(hasText("Yape enviado") and hasText(Money.format(newest.amountCents)))
        received.assertIsDisplayed()
        sent.assertIsDisplayed()
        assertTrue(sent.fetchSemanticsNode().boundsInWindow.top < received.fetchSemanticsNode().boundsInWindow.top)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            File(app.getExternalFilesDir(null), "franca-bandeja-yape.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }

        received.performClick()
        compose.onNodeWithText("Revisar ingreso de Yape").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cerrar revisión").performClick()
        received.assertIsDisplayed()

        sent.performClick()
        compose.onNodeWithText("Revisar Yape enviado").assertIsDisplayed()
        assertSaveButtonUsesFrancaBlue("Guardar gasto")
        compose.onNodeWithText("Monto en soles").performTextReplacement("15.20")
        compose.onNodeWithText("Guardar gasto").performClick()

        val savedNotice = compose.onNodeWithText("Gasto guardado")
        compose.waitUntil(10_000) { savedNotice.isDisplayed() && received.isDisplayed() }
        sent.assertDoesNotExist()
        runBlocking {
            val saved = db.dao().allTransactions().single()
            assertEquals(newest.id, saved.receiptFingerprint)
            assertEquals(1520L, saved.amountCents)
            assertEquals(older, inbox.pending.first().single())
        }
        compose.onNodeWithText("Deshacer").performClick()
        compose.waitUntil(10_000) { sent.isDisplayed() }
        runBlocking {
            assertTrue(db.dao().allTransactions().isEmpty())
            assertEquals(listOf(newest, older), inbox.pending.first())
            assertFalse(inbox.record(newest))
        }
        compose.onNodeWithContentDescription("Volver a Inicio").performClick()
        pending.assertIsDisplayed()
    }

    private fun prepareMerchantPayments(): Long {
        val bank = runBlocking {
            FinanceRepository(db).addAccount("Interbank", 0)
            db.dao().insertCategory(CategoryEntity(23, "Compras", ""))
            db.dao().insertCategory(CategoryEntity(24, "Alimentación", ""))
            prefs.setYapeCapture(true)
            db.dao().allAccounts().single { it.name == "Interbank" }.id
        }
        return bank
    }

    private fun merchantPayment(id: Int, name: String, soles: Int): YapeSuggestion {
        postFixture(id, Notification.Builder(app, "fixture")
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentText("Plineaste S/ $soles.00 a $name").build())
        val notice = runBlocking { withTimeout(15_000) {
            YapeInbox(db).pending.first { rows -> rows.any { it.amountCents == soles * 100L } }
                .single { it.amountCents == soles * 100L }
        } }
        compose.waitUntil(10_000) { notifications.activeNotifications.any { it.tag == notice.id } }
        return notice
    }

    @Test fun merchantLearnsAcrossBranchesAndUndoRestoresAlert() {
        val bank = prepareMerchantPayments()
        val inbox = YapeInbox(db)
        val first = merchantPayment(761, "Tambo+ - Tienda 34", 5)
        assertEquals("Tambo", first.merchantName)
        awaitAction(first.id, "Registrar")
        runBlocking {
            assertNull(inbox.suggestedCategory(first))
            assertTrue(inbox.confirm(first.id, bank, 500, 23))
            assertEquals("Tambo", db.dao().allTransactions().single().note)
        }
        YapeAlerts.cancel(app, first.id)
        val second = merchantPayment(762, "TAMBO MIRAFLORES", 9)
        assertEquals(first.recipientKey, second.recipientKey)
        val alert = notifications.activeNotifications.single { it.tag == second.id }.notification
        assertEquals("Plin · Tambo · S/ 9.00", alert.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Categoría sugerida · Compras", alert.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        awaitAction(second.id, "✓ Compras").actionIntent.send()
        val undo = awaitAction(second.id, "Deshacer")
        val rows = runBlocking { db.dao().allTransactions() }
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.categoryId == 23L && it.note == "Tambo" && it.accountId == bank })
        undo.actionIntent.send()
        awaitAction(second.id, "✓ Compras")
        assertEquals(1, runBlocking { db.dao().allTransactions().size })
        val other = merchantPayment(763, "OXXO #123", 11)
        awaitAction(other.id, "Registrar")
        assertEquals("OXXO", other.merchantName)
        assertNull(runBlocking { inbox.suggestedCategory(other) })
    }

    @Test fun restaurantSharesHistoryWithYapeAndRespectsCorrections() {
        val bank = prepareMerchantPayments()
        val first = merchantPayment(764, "Pollería El Sol - Sede Norte", 18)
        val inbox = YapeInbox(db)
        runBlocking {
            assertNotNull(inbox.confirmForReview(first.id, bank, 1800, 24, null, concept = "Almuerzo con mamá"))
            assertEquals("Almuerzo con mamá", db.dao().allTransactions().single().note)
            val receipt = com.grafito.finanzas.receipts.SharedReceiptReader(app).fromText("b".repeat(64),
                "¡Yapeaste!\nS/ 25.00\nPolleria El Sol Sucursal Sur\nNúmero de operación\n12345678")
            assertEquals("Polleria El Sol Sucursal Sur", receipt.merchantName)
            assertEquals(first.recipientKey, receipt.recipientKey)
            assertEquals(24L, db.dao().recipientSuggestion(receipt.recipientKey)?.id)
            val repo = FinanceRepository(db)
            assertEquals(ReceiptSaveResult.SAVED, repo.saveSharedExpense(receipt.fingerprint,
                requireNotNull(receipt.operationFingerprint), 2500, "Yape", first.receivedAt + 1,
                receipt.recipientKey, receipt.merchantName))
            assertEquals(1, db.dao().categorizeSharedExpense(receipt.fingerprint, 23))
            assertNull(inbox.suggestedCategory(first))
            val entry = db.dao().allTransactions().first()
            assertEquals(receipt.merchantName, entry.note)
            repo.addEntry(EntryType.EXPENSE, 2500, entry.accountId, 24, entry.note, existing = entry)
            repo.restore(BackupSnapshot.decode(repo.snapshot().encode()))
            assertEquals(24L, db.dao().recipientSuggestion(first.recipientKey)?.id)
        }
        val next = merchantPayment(765, "Pollería El Sol", 22)
        awaitAction(next.id, "✓ Alimentación")
    }

    private fun learnedPlin(): Pair<YapeSuggestion, Notification> {
        val inbox = YapeInbox(db)
        val account = runBlocking {
            FinanceRepository(db).addAccount("Interbank", 0)
            prefs.setYapeCapture(true)
            db.dao().allAccounts().single { it.name == "Interbank" }.id
        }
        fun pay(id: Int, amount: String): YapeSuggestion {
            postFixture(id, Notification.Builder(app, "fixture")
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentText("Plineaste S/ $amount a Ana Maria Perez").build())
            return runBlocking { withTimeout(15_000) { inbox.pending.first { it.size == 1 }.single() } }
        }
        val first = pay(741, "1.00")
        runBlocking {
            assertNotNull(first.recipientKey)
            assertNull(inbox.suggestedCategory(first))
            assertTrue(inbox.confirm(first.id, account, 100, 22))
        }
        val second = pay(742, "3.00")
        compose.waitUntil(15_000) { notifications.activeNotifications.any { it.tag == second.id } }
        val alert = notifications.activeNotifications.single { it.tag == second.id }.notification
        assertEquals("Categoría sugerida · Transporte", alert.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(1, runBlocking { db.dao().allTransactions().size })
        assertEquals(listOf("✓ Transporte", "🎙️ Dictar", "Editar"), alert.actions.map { it.title.toString() })
        return second to alert
    }

    private fun awaitAction(id: String, label: String): Notification.Action {
        fun find() = notifications.activeNotifications.singleOrNull { it.tag == id }
            ?.notification?.actions?.firstOrNull { it.title.toString() == label }
        compose.waitUntil(10_000) { find() != null }
        return requireNotNull(find())
    }

    @Test fun quickExpenseSavesOnceAndUndoRestoresBalanceAndAlert() {
        val (second, alert) = learnedPlin()
        val action = alert.actions.first().actionIntent
        action.send()
        action.send()
        val undo = awaitAction(second.id, "Deshacer")
        val inbox = YapeInbox(db)
        fun checkBalance(count: Int, balance: Long) = runBlocking {
            val entries = db.dao().allTransactions()
            val accounts = db.dao().allAccounts()
            val bank = accounts.single { it.name == "Interbank" }.id
            assertEquals(count, entries.size)
            assertTrue(entries.all { it.accountId == bank && it.categoryId == 22L && it.recipientKey == second.recipientKey })
            assertEquals(balance, FinanceMath.accountBalances(accounts, entries).getValue(bank))
            assertEquals(count, db.dao().recentRecipientCategories(requireNotNull(second.recipientKey)).size)
        }
        checkBalance(2, -400L)
        assertNull(runBlocking { inbox.findPending(second.id) })
        undo.actionIntent.send()
        val restored = awaitAction(second.id, "✓ Transporte")
        assertNotEquals(action, restored.actionIntent)
        checkBalance(1, -100L)
        assertEquals(second, runBlocking { inbox.findPending(second.id) })
        restored.actionIntent.send()
        awaitAction(second.id, "Deshacer")
        checkBalance(2, -400L)
    }

    @Test fun changedHistoryInvalidatesQuickAction() {
        val (second, alert) = learnedPlin()
        runBlocking {
            val first = db.dao().allTransactions().single()
            FinanceRepository(db).addEntry(EntryType.EXPENSE, 100, first.accountId, null, "", existing = first)
        }
        alert.actions.first().actionIntent.send()
        awaitAction(second.id, "Registrar")
        assertEquals(1, runBlocking { db.dao().allTransactions().size })
        assertNotNull(runBlocking { YapeInbox(db).findPending(second.id) })
    }

    @Test fun quickUndoNeverDeletesAnEditedExpense() {
        val (second, alert) = learnedPlin()
        alert.actions.first().actionIntent.send()
        val undo = awaitAction(second.id, "Deshacer")
        runBlocking {
            val saved = db.dao().allTransactions().first()
            FinanceRepository(db).addEntry(EntryType.EXPENSE, 350, saved.accountId, 22, "Taxi", existing = saved)
        }
        undo.actionIntent.send()
        compose.waitUntil(10_000) { notifications.activeNotifications.none { it.tag == second.id } }
        assertEquals("Taxi", runBlocking { db.dao().allTransactions().first().note })
    }

    @Test fun appLockInvalidatesQuickAction() {
        val (second, alert) = learnedPlin()
        try {
            runBlocking { prefs.setAppLock(true) }
            alert.actions.first().actionIntent.send()
            compose.waitUntil(10_000) { notifications.activeNotifications.none { it.tag == second.id } }
            assertEquals(1, runBlocking { db.dao().allTransactions().size })
        } finally {
            runBlocking { prefs.setAppLock(false) }
        }
    }

    @Test fun plinSuggestsOnlyAfterConfirmedExpense() {
        val (second, alert) = learnedPlin()
        alert.actions.last().actionIntent.send()
        val label = "Sugerida · Transporte"
        compose.waitUntil(10_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(label).performClick()
        compose.onNodeWithText("Guardar gasto").performClick()
        runBlocking {
            val saved = withTimeout(10_000) { db.dao().transactions().first { it.size == 2 } }
            assertTrue(saved.all { it.categoryId == 22L && it.recipientKey == second.recipientKey })
        }
    }

    @Test fun ownTransferCombinesAlertsAndSavesBothDirectionsOnce() {
        runBlocking {
            FinanceRepository(db).addAccount("Interbank", 0)
            prefs.setYapeCapture(true)
        }
        shell("cmd notification allow_listener $listener")
        runBlocking { withTimeout(15_000) { YapeNotificationListener.connected.first { it } } }
        fun publish(id: Int, message: String) {
            notifications.notify(id, Notification.Builder(app, "fixture")
                .setSmallIcon(android.R.drawable.stat_notify_more).setContentText(message).build())
        }
        publish(721, "Ana María Pérez Ríos te plineó S/1.00")
        publish(722, "Yape! ANA PEREZ te envió un pago por S/ 1")
        runBlocking { withTimeout(10_000) { db.yapeSuggestions().pending().first { it.size == 2 } } }
        publish(723, "Plineaste S/ 1.00 a Ana M Pérez R")
        fun alerts() = notifications.activeNotifications.filter { it.tag != null && it.id == 1 }
        fun title(alert: android.service.notification.StatusBarNotification) =
            alert.notification.extras.getString(Notification.EXTRA_TITLE).orEmpty()
        compose.waitUntil(15_000) {
            val titles = alerts().map(::title)
            titles.size == 2 && titles.any { it.startsWith("Plin → Yape") } && titles.any { it.startsWith("Yape → Plin") }
        }
        val inbox = YapeInbox(db)
        val pair = runBlocking { inbox.pending.first().single { it.outgoing } }
        assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
        assertTrue(alerts().all { it.notification.actions.single().title.toString() == "Revisar transferencia" })
        alerts().single { title(it).startsWith("Plin → Yape") }.notification.contentIntent.send()
        val confirm = compose.onNodeWithText("Confirmar transferencia")
        compose.waitUntil(10_000) { confirm.isDisplayed() }
        confirm.performClick()
        compose.waitUntil(10_000) { alerts().size == 1 }
        val bank = runBlocking { db.dao().allAccounts().single { it.name == "Interbank" }.id }
        runBlocking {
            val entry = db.dao().allTransactions().single()
            assertEquals(EntryType.TRANSFER, entry.type)
            assertEquals(bank, entry.accountId)
            assertEquals(2L, entry.toAccountId)
            assertNull(inbox.findPending(pair.id))
            assertNull(inbox.findPending(requireNotNull(pair.counterpart).id))
            assertFalse(inbox.confirm(pair.id, bank, 100))
        }
        compose.waitUntil(10_000) { !confirm.isDisplayed() }
        alerts().single().notification.contentIntent.send()
        compose.waitUntil(10_000) { confirm.isDisplayed() }
        confirm.performClick()
        compose.waitUntil(10_000) { alerts().isEmpty() }
        val entries = runBlocking { db.dao().allTransactions() }
        assertEquals(2, entries.size)
        assertTrue(entries.all { it.type == EntryType.TRANSFER && it.amountCents == 100L && it.categoryId == null })
        assertTrue(entries.any { it.accountId == 2L && it.toAccountId == bank })
    }

    @Test fun pairedTransferCanBeUndoneAndCannotConsumeAChangedMatch() = runBlocking {
        val inbox = YapeInbox(db)
        // Closed IDs survive restore for deduplication. Use a new pair for each run.
        val original = sentSuggestion()
        val sent = original.copy(id = YapeSuggestion.PLIN_PREFIX + original.id)
        val income = original.copy(id = sentSuggestion().id, outgoing = false)
        assertTrue(inbox.record(sent))
        assertTrue(inbox.record(income))
        assertFalse(inbox.record(sent))
        assertFalse(inbox.record(income))
        assertNull(inbox.confirmForReview(sent.id, 1, 1250, null, 2, "wrong"))
        val saved = requireNotNull(inbox.confirmForReview(sent.id, 1, 1250, null, 2, income.id))
        assertTrue(inbox.pending.first().isEmpty())
        assertTrue(inbox.undoConfirmation(saved))
        assertFalse(inbox.undoConfirmation(saved))
        assertEquals(income.id, inbox.pending.first().single().counterpart?.id)
        assertEquals(2, db.yapeSuggestions().pending().first().size)
        assertTrue(db.dao().allTransactions().isEmpty())
        assertTrue(inbox.confirm(sent.id, 1, 1250))
        assertEquals(income, inbox.pending.first().single())
    }

    @Test fun refreshRecoversVisiblePaymentsAndRespectsReviewedOnes() {
        fun publish(id: Int, text: String) {
            notifications.notify(id, Notification.Builder(app, "fixture")
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentText(text).build())
        }
        publish(710, "Te plinearon S/ 99.00")
        compose.waitUntil(5_000) { notifications.activeNotifications.any { it.id == 710 } }
        runBlocking { prefs.setYapeCapture(true) }
        publish(711, "Persona de prueba te plineó S/1.00")
        compose.waitUntil(5_000) { notifications.activeNotifications.any { it.id == 711 } }
        assertTrue(runBlocking { db.yapeSuggestions().pending().first().isEmpty() })
        shell("cmd notification allow_listener $listener")
        runBlocking { withTimeout(15_000) { YapeNotificationListener.connected.first { it } } }
        runBlocking { withTimeout(10_000) { db.yapeSuggestions().pending().first { it.size == 1 } } }
        publish(712, "Plineaste S/ 1.00 a Persona de prueba")
        publish(713, "Persona de prueba te envió un pago por S/12,50.")
        val dao = db.yapeSuggestions()
        fun awaitPayments() = runBlocking { withTimeout(15_000) { dao.pending().first { it.size == 3 } } }
        val original = awaitPayments()
        assertEquals(setOf("Plin recibido", "Plin enviado", "Yape recibido"), original.map { it.label }.toSet())
        assertEquals(listOf(100L, 100L, 1250L), original.map { it.amountCents }.sorted())
        // Simulate lost delivery in the isolated validation database while the listener stays bound.
        runBlocking { dao.prune(Long.MAX_VALUE) }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        val recovered = awaitPayments()
        assertEquals(original.map { it.id }.toSet(), recovered.map { it.id }.toSet())
        val inbox = YapeInbox(db)
        val income = recovered.single { it.label == "Yape recibido" }
        val sent = recovered.single { it.outgoing }
        runBlocking {
            assertTrue(inbox.confirm(income.id, 2, income.amountCents, 21))
            assertEquals(1, inbox.discard(sent.id))
            prefs.reportYapeStatus(prefs.yapeCaptureSince(), "checking", income.receivedAt)
        }
        YapeNotificationListener.requestConnection(app)
        runBlocking {
            withTimeout(10_000) { prefs.yapeCapture.first { it.lastStatus == "duplicate" } }
            assertEquals("Plin recibido", dao.pending().first().single().label)
            assertEquals(1, db.dao().allTransactions().size)
        }
    }

    @Test fun receivesNewPaymentAfterRemovingFrancaTask() {
        runBlocking { prefs.setYapeCapture(true) }
        shell("cmd notification allow_listener $listener")
        runBlocking { withTimeout(15_000) { YapeNotificationListener.connected.first { it } } }
        val scheduler = androidx.work.WorkManager.getInstance(app)
        compose.waitUntil(10_000) {
            scheduler.getWorkInfosForUniqueWork("yape_notification_listener_recovery").get().any { !it.state.isFinished }
        }
        compose.activityRule.scenario.onActivity { it.finishAndRemoveTask() }
        val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
        while (compose.activityRule.scenario.state != androidx.lifecycle.Lifecycle.State.DESTROYED) {
            check(android.os.SystemClock.elapsedRealtime() < deadline) { "La actividad de Franca sigue abierta" }
            Thread.sleep(50)
        }
        notifications.notify(734, Notification.Builder(app, "fixture")
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("Confirmación de pago").setContentText("Persona de prueba te envió un pago por S/12,50.").build())
        val pending = runBlocking { withTimeout(15_000) { db.yapeSuggestions().pending().first { it.isNotEmpty() } } }
        val lastRead = runBlocking { withTimeout(10_000) { prefs.yapeCapture.first { it.lastStatus == "detected" } } }
        assertEquals(pending.single().receivedAt, lastRead.lastIncomeReadAt)
        runBlocking { prefs.reportYapeStatus(lastRead.enabledSince, "unrecognized", pending.single().receivedAt + 1) }
        assertEquals(lastRead.lastIncomeReadAt, runBlocking { prefs.yapeCapture.first().lastIncomeReadAt })
        assertEquals(1250L, pending.single().amountCents)
        assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
    }

    @Test fun activeNotificationIsRecoveredOnConnectionAndSavedOnlyOnce() {
        val channel = FrancaNotices.yapeIncome.ensure(app)
        val originalImportance = notifications.getNotificationChannel(channel)?.importance
        val settings = compose.onNodeWithContentDescription("Ajustes")
        compose.waitUntil(10_000) { settings.isDisplayed() }
        settings.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val link = compose.onNodeWithText("Notificaciones y comprobantes")
        compose.waitUntil(10_000) { link.isDisplayed() }
        link.performScrollTo().performClick()
        compose.onNodeWithText("Ayuda y diagnóstico").assertDoesNotExist()
        compose.onNodeWithText("HyperOS", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Ajustes de batería").assertDoesNotExist()
        compose.onNodeWithContentDescription("Leer notificaciones de Yape y Plin").performClick()
        assertEquals(0L, runBlocking { prefs.yapeCaptureSince() })
        compose.onNodeWithText("Aceptar y activar").performClick()
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithContentDescription("Leer notificaciones de Yape y Plin").assertIsOn().assertIsEnabled() }.isSuccess
        }
        assertTrue(runBlocking { prefs.yapeCaptureSince() > 0 })
        val time = System.currentTimeMillis()
        fun publish(message: String) {
            notifications.notify(731, Notification.Builder(app, "fixture")
                .setSmallIcon(android.R.drawable.stat_notify_more).setWhen(time)
                .setContentTitle("Confirmación de pago").setContentText(message).build())
        }
        publish("Persona de prueba te envió un pago por S/12,50. El cód. de seguridad es:000.")
        compose.waitUntil(10_000) { notifications.activeNotifications.any { it.id == 731 } }
        assertTrue(runBlocking { db.yapeSuggestions().pending().first().isEmpty() })
        shell("cmd notification allow_listener $listener")
        runBlocking { withTimeout(15_000) { YapeNotificationListener.connected.first { it } } }
        val pending = runBlocking { withTimeout(10_000) { db.yapeSuggestions().pending().first { it.isNotEmpty() } } }
        val suggestion = pending.single()
        assertEquals(1250L, suggestion.amountCents)
        compose.onNodeWithText("Pagos por revisar").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Revisar").performScrollTo().performClick()
        compose.onNodeWithText("Revisar ingreso de Yape").assertIsDisplayed()
        assertSaveButtonUsesFrancaBlue("Guardar ingreso")
        compose.onNodeWithContentDescription("Cerrar revisión").performClick()
        assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
        compose.waitUntil(10_000) { incomeAlerts().isNotEmpty() }
        val alert = incomeAlerts().single()
        assertEquals(originalImportance ?: NotificationManager.IMPORTANCE_HIGH,
            notifications.getNotificationChannel(channel).importance)
        assertEquals(suggestion.id, alert.tag)
        assertEquals(Notification.VISIBILITY_PRIVATE, alert.notification.visibility)
        assertEquals("Yape recibido · S/ 12.50", alert.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(app.getColor(R.color.franca_brand_blue), alert.notification.color)
        assertTrue(alert.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertTrue(alert.notification.actions.first().title.toString().contains("Dictar"))
        val review = alert.notification.actions.last()
        assertEquals("Registrar", review.title.toString())
        assertFalse(runBlocking { YapeInbox(db).confirm(suggestion.id, 2, 1250, 22) })
        alert.notification.contentIntent.send()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Revisar ingreso de Yape").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Cerrar revisión").performClick()
        assertEquals(suggestion.id, runBlocking { db.yapeSuggestions().pending().first() }.single().id)

        review.actionIntent.send()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Revisar ingreso de Yape").fetchSemanticsNodes().isNotEmpty() }
        assertSaveButtonUsesFrancaBlue("Guardar ingreso")
        compose.onNode(hasText("Cuenta de destino") and hasText("Yape")).assertIsDisplayed()
        compose.onNodeWithText("Categoría").performScrollTo().performClick()
        compose.onNodeWithText("Transporte").assertDoesNotExist()
        compose.onNodeWithContentDescription("Buscar categoría").performTextInput("venta")
        compose.onNode(hasText("Ventas") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performScrollTo().performClick()
        compose.onNodeWithText("Guardar ingreso").performClick()
        val saved = runBlocking { withTimeout(10_000) { db.dao().transactions().first { it.isNotEmpty() } } }.single()
        assertEquals(1250L, saved.amountCents)
        assertEquals(2L, saved.accountId)
        assertEquals(EntryType.INCOME, saved.type)
        assertEquals(21L, saved.categoryId)
        compose.waitUntil(10_000) { incomeAlerts().isEmpty() }
        assertFalse(runBlocking { YapeInbox(db).confirm(pending.single().id, 2, 1250) })
        publish("Persona de prueba te envió un pago por S/12,50. Aviso actualizado.")
        runBlocking { withTimeout(10_000) { prefs.yapeCapture.first { it.lastStatus == "duplicate" } } }
        publish("Enviaste un yapeo por S/12,50.")
        runBlocking { withTimeout(10_000) { prefs.yapeCapture.first { it.lastStatus == "unrecognized" } } }
        assertTrue(runBlocking { db.yapeSuggestions().pending().first().isEmpty() })
        assertEquals(1, runBlocking { db.dao().allTransactions().size })
        assertTrue(incomeAlerts().isEmpty())
    }

    @Test fun tappingAlertCanSaveAnInternalTransferWithoutChangingTotalBalance() {
        val suggestion = YapeSuggestion("transfer-test-" + System.nanoTime(), 1250, System.currentTimeMillis())
        val inbox = YapeInbox(db)
        runBlocking {
            assertTrue(inbox.record(suggestion))
            assertFalse(inbox.confirm(suggestion.id, 2, 1250, otherAccountId = 2))
        }
        kotlinx.coroutines.runBlocking { YapeAlerts.show(app, suggestion) }
        compose.waitUntil(10_000) { incomeAlerts().any { it.tag == suggestion.id } }
        incomeAlerts().single { it.tag == suggestion.id }.notification.contentIntent.send()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Revisar ingreso de Yape").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Entre mis cuentas").performScrollTo().performClick()
        compose.onNodeWithText("Guardar transferencia").assertIsNotEnabled()
        compose.onNodeWithText("Elige la otra cuenta").assertIsDisplayed()
        compose.onNodeWithText("Sin categoría").assertDoesNotExist()
        compose.onNodeWithText("Cuenta de origen").performScrollTo().performClick()
        compose.onNodeWithText("Elegir cuenta de origen").assertIsDisplayed()
        compose.onNodeWithText("Efectivo").performClick()
        compose.onNodeWithText("Guardar transferencia").performClick()
        val saved = runBlocking { withTimeout(10_000) { db.dao().transactions().first { it.isNotEmpty() } } }.single()
        assertEquals(EntryType.TRANSFER, saved.type)
        assertEquals(1L, saved.accountId)
        assertEquals(2L, saved.toAccountId)
        assertEquals(1250L, saved.amountCents)
        assertNull(saved.categoryId)
        assertEquals(0L, FinanceMath.accountBalances(runBlocking { db.dao().allAccounts() }, listOf(saved)).values.sum())
        assertFalse(runBlocking { inbox.confirm(suggestion.id, 2, 1250, otherAccountId = 1) })
    }

    @Test fun sentAlertOpensExpenseReviewAndSavesOnce() {
        val channel = FrancaNotices.yapeSent.ensure(app)
        val originalImportance = notifications.getNotificationChannel(channel)?.importance
        val suggestion = sentSuggestion()
        val inbox = YapeInbox(db)
        runBlocking {
            assertTrue(inbox.record(suggestion))
            assertFalse(inbox.record(suggestion))
            assertFalse(inbox.confirm(suggestion.id, 2, 1250, categoryId = 21))
        }
        kotlinx.coroutines.runBlocking { YapeAlerts.show(app, suggestion) }
        compose.waitUntil(10_000) { notifications.activeNotifications.any { it.tag == suggestion.id } }
        val alert = notifications.activeNotifications.single { it.tag == suggestion.id }
        assertEquals(channel, alert.notification.channelId)
        assertEquals(originalImportance ?: NotificationManager.IMPORTANCE_HIGH,
            notifications.getNotificationChannel(channel).importance)
        assertEquals("Yape enviado · S/ 12.50", alert.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Registrar", alert.notification.actions.last().title.toString())
        assertEquals(app.getColor(R.color.franca_brand_blue), alert.notification.color)
        assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
        alert.notification.contentIntent.send()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Revisar Yape enviado").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Cuenta de origen") and hasText("Yape")).assertIsDisplayed()
        compose.onNodeWithText("Guardar gasto").performClick()
        val saved = runBlocking { withTimeout(10_000) { db.dao().transactions().first { it.isNotEmpty() } } }.single()
        assertEquals(EntryType.EXPENSE, saved.type)
        assertEquals(2L, saved.accountId)
        assertEquals(1250L, saved.amountCents)
        assertEquals(suggestion.id, saved.receiptFingerprint)
        assertFalse(runBlocking { inbox.confirm(suggestion.id, 2, 1250) })
    }

    @Test fun sentSuggestionMovesMoneyFromYapeToMyOtherAccount() = runBlocking {
        val suggestion = sentSuggestion()
        val inbox = YapeInbox(db)
        assertTrue(inbox.record(suggestion))
        assertTrue(inbox.confirm(suggestion.id, 2, 1250, otherAccountId = 1))
        val saved = db.dao().allTransactions().single()
        assertEquals(EntryType.TRANSFER, saved.type)
        assertEquals(2L, saved.accountId)
        assertEquals(1L, saved.toAccountId)
        assertEquals(0L, FinanceMath.accountBalances(db.dao().allAccounts(), listOf(saved)).values.sum())
    }

    private fun sentSuggestion() =
        YapeSuggestion(java.util.UUID.randomUUID().toString().replace("-", "").repeat(2), 1250, System.currentTimeMillis(), outgoing = true)

    private fun incomeAlerts() = notifications.activeNotifications.filter {
        FrancaNotices.yapeIncome.matches(it.notification.channelId) &&
            it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
    }
}
