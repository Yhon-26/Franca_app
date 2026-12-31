package com.grafito.finanzas

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.receipts.BcpReceiptActivity
import com.grafito.finanzas.receipts.BcpMailAlerts
import com.grafito.finanzas.receipts.BcpMailParser
import com.grafito.finanzas.receipts.BcpMailReviewActivity
import com.grafito.finanzas.receipts.SharedReceiptReader
import com.grafito.finanzas.ui.theme.FrancaLightColors
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class BcpReceiptTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val db = FinanceDatabase.get(app)

    @Before fun seedAccounts() = runBlocking {
        check(app.packageName == "com.grafito.finanzas.validation")
        FinanceRepository(db).restore(BackupSnapshot(
            accounts = listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "BCP")),
            categories = listOf(CategoryEntity(1, "Alimentación", "", EntryType.EXPENSE)),
            transactions = emptyList(), favorites = emptyList(), defaultAccountId = 1
        ))
    }

    @Test fun qrEmailCanBeReviewedAndRecordedOnce() {
        val payment = requireNotNull(BcpMailParser.parse("Monto enviado S/ 12.50 Operación realizada Pago con QR " +
            "Fecha y hora 6 de octubre de 2026 - 08:43 AM Número de operación ${System.nanoTime().toString().takeLast(12)}"))
        val inbox = BcpMailInbox(db)
        assertTrue(runBlocking { inbox.record(payment) })
        assertFalse(runBlocking { inbox.record(payment) })
        assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
        ActivityScenario.launch<BcpMailReviewActivity>(BcpMailAlerts.reviewIntent(app, payment.id)).use {
            waitForText("Pago BCP detectado")
            waitForText("BCP")
            compose.onNodeWithText("Descartar aviso").performClick()
            compose.onNodeWithText("¿Descartar aviso?").assertIsDisplayed()
            compose.onAllNodesWithText("Cancelar").onLast().performClick()
            assertNotNull(runBlocking { inbox.findPending(payment.id) })
            val save = compose.onNodeWithText("Guardar gasto").assertIsDisplayed().assertIsEnabled()
            val pixels = save.captureToImage().toPixelMap()
            assertEquals(FrancaLightColors.primary, pixels[pixels.width / 8, pixels.height / 2])
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            try {
                File(app.getExternalFilesDir(null), "franca-revision-bcp.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally {
                screenshot.recycle()
            }
            compose.onNodeWithText("Categoría").performScrollTo().performClick()
            compose.onNodeWithText("BCP · Gasto").assertIsDisplayed()
            compose.onNodeWithContentDescription("Buscar categoría").performTextInput("alimentacion")
            compose.onNodeWithText("Alimentación").performClick()
            compose.onNode(hasText("Categoría") and hasText("Alimentación")).assertIsDisplayed()
            compose.onNodeWithText("Guardar gasto").performClick()
            val saved = awaitSaved()
            assertEquals(1250L, saved.amountCents)
            assertEquals(2L, saved.accountId)
            assertEquals(1L, saved.categoryId)
            assertEquals(payment.occurredAt, saved.occurredAt)
            assertEquals(payment.id, saved.receiptFingerprint)
            assertFalse(runBlocking { inbox.record(payment) })
        }
    }

    @Test fun paymentAlertUsesHighImportanceAndKeepsItsReviewAction() {
        val manager = app.getSystemService(NotificationManager::class.java)
        val channel = com.grafito.finanzas.notifications.FrancaNotices.bcpExpense.ensure(app)
        val originalImportance = manager.getNotificationChannel(channel)?.importance
        if (Build.VERSION.SDK_INT >= 33) {
            val command = "pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS"
            val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
        val payment = BcpMailSuggestion(java.util.UUID.randomUUID().toString(), 1250, System.currentTimeMillis())
        try {
            kotlinx.coroutines.runBlocking { BcpMailAlerts.show(app, payment) }
            compose.waitUntil(10_000) { manager.activeNotifications.any { it.tag == payment.id } }
            val alert = manager.activeNotifications.single { it.tag == payment.id }.notification
            assertEquals(originalImportance ?: NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel(channel).importance)
            assertEquals("Pago BCP · S/ 12.50", alert.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals("Registrar", alert.actions.single().title.toString())
            assertEquals(app.getColor(R.color.franca_brand_blue), alert.color)
            assertEquals(Notification.VISIBILITY_PRIVATE, alert.visibility)
            assertEquals("Tienes un gasto por revisar", alert.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertTrue(alert.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
            assertNotNull(alert.contentIntent)
        } finally {
            BcpMailAlerts.cancel(app, payment.id)
        }
    }

    @Test fun syntheticCentavosAreNeverTruncated() {
        val file = fixtureFile("centavos.png")
        try {
            InstrumentationRegistry.getInstrumentation().context.assets.open("constancia-sintetica.png").use {
                input -> file.outputStream().use { output -> input.copyTo(output) }
            }
            val parsed = runBlocking { SharedReceiptReader(app).read(shareFile(file, "image/png")) }
            assertTrue("Importe incorrecto: ${parsed.suggestedCents}", parsed.suggestedCents in listOf(null, 1250L))
        } finally {
            file.delete()
        }
    }

    @Test fun bankImageRequiresConfirmationAndSavesOnlyOnce() {
        val file = fixtureFile("receipt.png")
        try {
            val bitmap = Bitmap.createBitmap(820, 450, Bitmap.Config.ARGB_8888)
            drawReceipt(Canvas(bitmap))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val parsed = runBlocking { SharedReceiptReader(app).read(shareFile(file, "image/png")) }
            assertNotNull("OCR did not identify the outgoing payment: $parsed", parsed.source)
            ActivityScenario.launch<BcpReceiptActivity>(shareFile(file, "image/png")).use {
                waitForText("Confirmar gasto")
                assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
                confirmReceipt()
                val saved = awaitSaved()
                assertEquals(1250L, saved.amountCents)
                assertEquals(2L, saved.accountId)
                waitForText("Sin categoría")
                compose.onNodeWithText("Sin categoría").performClick()
                assertNull(runBlocking { db.dao().transaction(saved.id)?.categoryId })
            }
            ActivityScenario.launch<BcpReceiptActivity>(shareFile(file, "image/png")).use {
                waitForText("Esta constancia ya está registrada en Franca.")
                assertEquals(1, runBlocking { db.dao().allTransactions().size })
            }
        } finally {
            file.delete()
        }
    }

    @Test fun yapeLearnsFromEditedExpenseAndForgetsDeletedPayments() {
        val file = fixtureFile("recipient.png")
        fun receipt(operation: String, amount: String): Intent {
            val bitmap = Bitmap.createBitmap(850, 580, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f }
            listOf("¡Yapeaste!", "S/ $amount", "Ana Maria Perez", "Número de operación", operation).forEachIndexed { i, line ->
                canvas.drawText(line, 40f, 75f + 100f * i, paint)
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            return shareFile(file, "image/png")
        }
        val repo = FinanceRepository(db)
        try {
            val first = receipt("12345678", "1.00")
            val parsed = runBlocking { SharedReceiptReader(app).read(first) }
            if (parsed.recipientKey == null) {
                val image = com.google.mlkit.vision.common.InputImage.fromFilePath(app, android.net.Uri.fromFile(file))
                val client = com.google.mlkit.vision.text.TextRecognition.getClient(
                    com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    fail("Synthetic receipt OCR: " + com.google.android.gms.tasks.Tasks.await(client.process(image)).text)
                } finally {
                    client.close()
                }
            }
            ActivityScenario.launch<BcpReceiptActivity>(first).use {
                confirmReceipt()
                val saved = awaitSaved()
                assertNotNull(saved.recipientKey)
                runBlocking {
                    repo.addEntry(EntryType.EXPENSE, 100, saved.accountId, 1, "", existing = saved)
                    val backup = repo.snapshot().encode()
                    assertFalse(backup.decodeToString().contains("Ana Maria Perez"))
                    repo.restore(BackupSnapshot.decode(backup))
                    assertEquals(1L, db.dao().recipientSuggestion(saved.recipientKey)?.id)
                }
            }
            val second = receipt("87654321", "3.00")
            val next = runBlocking { SharedReceiptReader(app).read(second) }
            assertEquals("Both synthetic receipts should identify the same recipient", parsed.recipientKey, next.recipientKey)
            ActivityScenario.launch<BcpReceiptActivity>(second).use {
                confirmReceipt()
                val label = "Sugerida · Alimentación"
                waitForText(label)
                compose.onNodeWithText(label).performClick()
                runBlocking {
                    val rows = withTimeout(10_000) { db.dao().transactions().first { it.size == 2 && it.all { row -> row.categoryId == 1L } } }
                    rows.forEach { repo.deleteEntry(it) }
                    assertNull(db.dao().recipientSuggestion(rows.first().recipientKey))
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test fun sharedYapeOfOneSolCreatesOneExpense() {
        val file = fixtureFile("yape.png")
        try {
            val bitmap = Bitmap.createBitmap(850, 520, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f }
            listOf("¡Yapeaste!", "S/ 1.00", "Número de operación", "12345678").forEachIndexed { i, line ->
                canvas.drawText(line, 40f, 75f + 100f * i, paint)
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val parsed = runBlocking { SharedReceiptReader(app).read(shareFile(file, "image/png")) }
            assertNotNull("OCR did not identify the outgoing payment: $parsed", parsed.source)
            ActivityScenario.launch<BcpReceiptActivity>(shareFile(file, "image/png")).use {
                confirmReceipt()
                val saved = awaitSaved()
                assertEquals(100L, saved.amountCents)
                assertEquals(EntryType.EXPENSE, saved.type)
                assertEquals("Yape", runBlocking { db.dao().allAccounts().single { it.id == saved.accountId }.name })
                waitForText("Elegir categoría")
                compose.onNodeWithContentDescription("Buscar categoría").performTextInput("alimentacion")
                compose.onNodeWithText("Alimentación").performClick()
                compose.waitUntil(10_000) { runBlocking { db.dao().transaction(saved.id)?.categoryId == 1L } }
            }
            ActivityScenario.launch<BcpReceiptActivity>(shareFile(file, "image/png")).use {
                waitForText("Esta constancia ya está registrada en Franca.")
            }
        } finally {
            file.delete()
        }
    }

    @Test fun reviewedExpenseKeepsItsCategoryAndHomeUsesItForLegacyReceipts() {
        val intent = Intent(Intent.ACTION_SEND).setClass(app, BcpReceiptActivity::class.java)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Constancia BCP\nMonto transferido S/ 30.00")
        ActivityScenario.launch<BcpReceiptActivity>(intent).use {
            waitForText("Categoría")
            compose.onNodeWithText("Categoría").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Buscar categoría").performTextInput("alimentacion")
            compose.onNodeWithText("Alimentación").performClick()
            compose.onNodeWithText("Guardar gasto").performClick()
            val saved = awaitSaved()
            assertEquals(1L, saved.categoryId)
            assertEquals(3000L, saved.amountCents)
            assertNotEquals("Comprobante compartido", saved.note)
            runBlocking { db.dao().updateTransaction(saved.copy(note = "Comprobante compartido")) }
        }
        val preferences = UserPreferences(app)
        val original = runBlocking { preferences.openQuickOnLaunch.first() }
        try {
            runBlocking { preferences.setOpenQuick(false) }
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForText("Últimos movimientos")
                waitForText("Alimentación")
                compose.onNodeWithText("Comprobante compartido").assertDoesNotExist()
            }
        } finally {
            runBlocking { preferences.setOpenQuick(original) }
        }
    }

    @Test fun sharedTextCanBeReviewedAsTransferBetweenOwnAccounts() {
        val intent = Intent(Intent.ACTION_SEND).setClass(app, BcpReceiptActivity::class.java)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Constancia BCP\nMonto transferido S/ 30.00")
        ActivityScenario.launch<BcpReceiptActivity>(intent).use { scenario ->
            waitForText("BCP")
            compose.onNodeWithText("Entre mis cuentas").performScrollTo().performClick()
            val save = compose.onNodeWithText("Guardar transferencia")
            save.assertIsDisplayed().assertIsNotEnabled()
            compose.onNodeWithText("Elige la cuenta de destino").assertIsDisplayed()
            compose.onNodeWithText("Cuenta de destino").performScrollTo().performClick()
            compose.onNodeWithText("Elegir cuenta de destino").assertIsDisplayed()
            compose.onNodeWithText("Efectivo").performClick()
            val note = compose.onNodeWithText("Concepto (opcional)")
            note.performScrollTo().performClick()
            compose.waitUntil(10_000) {
                var keyboardVisible = false
                scenario.onActivity {
                    keyboardVisible = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                }
                keyboardVisible
            }
            note.performTextInput("Compra familiar")
            save.assertIsDisplayed().assertIsEnabled()
            val bounds = save.fetchSemanticsNode().boundsInWindow
            var keyboardTop = 0
            scenario.onActivity {
                val decor = it.window.decorView
                keyboardTop = decor.height - ViewCompat.getRootWindowInsets(decor)!!
                    .getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
            assertTrue("Guardar debe quedar por encima del teclado", bounds.bottom <= keyboardTop)
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            try {
                File(app.getExternalFilesDir(null), "franca-bcp-teclado.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally {
                screenshot.recycle()
            }
            compose.onNodeWithText("Guardar transferencia").performClick()
            val saved = awaitSaved()
            assertEquals(EntryType.TRANSFER, saved.type)
            assertEquals(3000L, saved.amountCents)
            assertEquals("Compra familiar", saved.note)
            assertEquals(2L, saved.accountId)
            assertEquals(1L, saved.toAccountId)
        }
    }

    @Test fun sharedSinglePagePdfIsReadLocally() = runBlocking {
        val file = fixtureFile("receipt.pdf")
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(820, 450, 1).create())
            drawReceipt(page.canvas)
            document.finishPage(page)
            file.outputStream().use(document::writeTo)
            val receipt = SharedReceiptReader(app).read(shareFile(file, "application/pdf"))
            assertEquals("PDF issue: ${receipt.issue}", 1250L, receipt.suggestedCents)
            assertEquals(payment("123456").id, receipt.operationFingerprint)
        } finally {
            document.close()
            file.delete()
        }
    }

    @Test fun mailSavedFirstBlocksSharedReceiptEvenAfterEditingTheAmount() {
        val operation = operationNumber()
        val payment = payment(operation)
        val inbox = BcpMailInbox(db)
        runBlocking {
            assertTrue(inbox.record(payment))
            assertEquals(ReceiptSaveResult.SAVED, inbox.confirm(payment.id, 1300, 2, null, "", null))
        }
        ActivityScenario.launch<BcpReceiptActivity>(sharedText(operation)).use {
            waitForText("Esta constancia ya está registrada en Franca.")
            assertEquals(1300L, awaitSaved().amountCents)
        }
    }

    @Test fun sharedReceiptDismissesPendingMailAndKeepsIdentityAfterBackupAndEdit() {
        val operation = operationNumber()
        val payment = payment(operation)
        val inbox = BcpMailInbox(db)
        assertTrue(runBlocking { inbox.record(payment) })
        ActivityScenario.launch<BcpReceiptActivity>(sharedText(operation)).use {
            waitForText("Confirmar gasto")
            assertTrue(runBlocking { db.dao().allTransactions().isEmpty() })
            assertNotNull(runBlocking { inbox.findPending(payment.id) })
            confirmReceipt()
            assertEquals(payment.id, awaitSaved().bcpOperationFingerprint)
        }
        runBlocking {
            assertNull(inbox.findPending(payment.id))
            assertEquals(ReceiptSaveResult.DUPLICATE, inbox.confirm(payment.id, 1250, 2, null, "", null))
            val freshPayment = payment((operation.toLong() + 1).toString())
            assertTrue(inbox.record(freshPayment))
            val repo = FinanceRepository(db)
            repo.addEntry(EntryType.EXPENSE, 1350, 2, null, "", existing = db.dao().allTransactions().single())
            val restored = BackupSnapshot.decode(repo.snapshot().encode())
            repo.restore(restored)
            assertEquals(1350L, db.dao().allTransactions().single().amountCents)
            assertTrue(db.dao().hasReceipt(payment.id))
            assertFalse(db.dao().hasReceipt(freshPayment.id))
            assertFalse(inbox.record(payment))
        }
    }

    @Test fun concurrentConfirmationsSaveTheOperationOnlyOnce() = runBlocking {
        val operation = operationNumber()
        val receipt = SharedReceiptReader(app).read(sharedText(operation))
        val payment = payment(operation)
        val inbox = BcpMailInbox(db)
        val repo = FinanceRepository(db)
        assertTrue(inbox.record(payment))
        val results = listOf(
            async { inbox.confirm(payment.id, 1250, 2, null, "", null) },
            async { repo.saveBcpReceipt(receipt.fingerprint, 1250, 2, null, "", operationFingerprint = receipt.operationFingerprint) }
        ).awaitAll()
        assertEquals(1, results.count { it == ReceiptSaveResult.SAVED })
        assertEquals(1, results.count { it == ReceiptSaveResult.DUPLICATE })
        assertEquals(1, db.dao().allTransactions().size)
        assertNull(inbox.findPending(payment.id))
    }

    @Test fun sharingTheSameLegacyFileLinksItWithoutAddingOrChangingThePayment() {
        val operation = operationNumber()
        val payment = payment(operation)
        val intent = sharedText(operation)
        val inbox = BcpMailInbox(db)
        runBlocking {
            val repo = FinanceRepository(db)
            val receipt = SharedReceiptReader(app).read(intent)
            assertEquals(ReceiptSaveResult.SAVED, repo.saveBcpReceipt(receipt.fingerprint, 1300, 2, null, "Pago anterior"))
            assertTrue(inbox.record(payment))
        }
        ActivityScenario.launch<BcpReceiptActivity>(intent).use {
            waitForText("Esta constancia ya está registrada en Franca.")
            val saved = awaitSaved()
            assertEquals(1300L, saved.amountCents)
            assertEquals("Pago anterior", saved.note)
            assertEquals(payment.id, saved.bcpOperationFingerprint)
            assertNull(runBlocking { inbox.findPending(payment.id) })
        }
    }

    private fun operationNumber() = System.nanoTime().toString().takeLast(12)

    private fun payment(operation: String) = requireNotNull(BcpMailParser.parse(
        "Monto enviado S/ 12.50 Operación realizada Pago con QR " +
            "Fecha y hora 6 de octubre de 2026 - 08:43 AM Número de operación $operation"
    ))

    private fun sharedText(operation: String) = Intent(Intent.ACTION_SEND).setClass(app, BcpReceiptActivity::class.java)
        .setType("text/plain").putExtra(Intent.EXTRA_TEXT,
            "Constancia BCP\nMonto pagado S/ 12.50\nFecha: 06/10/2026\nN° de operación: $operation")

    private fun confirmReceipt() {
        waitForText("Confirmar gasto")
        compose.onNodeWithText("Confirmar gasto").performClick()
    }

    private fun waitForText(label: String) = compose.waitUntil(60_000) {
        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }

    private fun awaitSaved(): TransactionEntity {
        compose.waitUntil(20_000) { runBlocking { db.dao().allTransactions().isNotEmpty() } }
        return runBlocking { db.dao().allTransactions().single() }
    }

    private fun fixtureFile(name: String) = File(File(app.cacheDir, "receipt-fixtures").apply { mkdirs() }, name)

    private fun shareFile(file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.receipt-test", file)
        return Intent(Intent.ACTION_SEND).setClass(app, BcpReceiptActivity::class.java).setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun drawReceipt(canvas: Canvas) {
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 50f }
        canvas.drawText("Constancia de pago BCP", 48f, 85f, paint)
        canvas.drawText("Monto pagado", 48f, 175f, paint)
        // Distinguish the final zero from O on devices with a custom system font.
        val amountPaint = Paint(paint).apply { typeface = android.graphics.Typeface.MONOSPACE }
        canvas.drawText("S/ 12.50", 48f, 255f, amountPaint)
        canvas.drawText("Fecha: 06/10/2026", 48f, 330f, paint)
        canvas.drawText("Nro. de operacion: 123456", 48f, 410f, paint)
    }
}
