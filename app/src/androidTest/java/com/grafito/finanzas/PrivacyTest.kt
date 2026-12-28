package com.grafito.finanzas

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.notifications.YapeAlerts
import com.grafito.finanzas.receipts.BcpMailAlerts
import com.grafito.finanzas.receipts.SharedReceiptReader
import com.grafito.finanzas.ui.screens.VoiceConsent
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class PrivacyTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName == "com.grafito.finanzas.validation")
    }

    @Test fun voiceRequiresChoice() {
        var external: Boolean? = null
        ui.setContent { VoiceConsent({ external = null }) { external = it } }
        ui.runOnIdle { assertNull(external) }
        ui.onNodeWithText("Solo en el teléfono").performClick()
        ui.runOnIdle { assertEquals(false, external) }
        ui.onNodeWithText("Permitir servicio de Android").performClick()
        ui.runOnIdle { assertEquals(true, external) }
        ui.onNodeWithText("Cancelar").performClick()
        ui.runOnIdle { assertNull(external) }
    }

    @Test fun lockedPaymentsHaveNoDetailsOrActions() = runBlocking {
        val prefs = UserPreferences(app)
        val manager = app.getSystemService(NotificationManager::class.java)
        val id = UUID.randomUUID().toString()
        val mail = BcpMailSuggestion("mail-$id", 1250, System.currentTimeMillis())
        val item = YapeSuggestion(id, 1250, mail.occurredAt, merchantName = "Comercio de prueba")
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        try {
            prefs.setAppLock(false)
            YapeAlerts.show(app, item)
            withTimeout(5000) { while (manager.activeNotifications.none { it.tag == id }) delay(50) }
            prefs.setAppLock(true)
            withTimeout(5000) { while (manager.activeNotifications.any { it.tag == id }) delay(50) }
            YapeAlerts.show(app, item, CategoryEntity(1, "Secreto", ""), 1L)
            assertTrue(BcpMailAlerts.show(app, mail))
            for (tag in listOf(id, mail.id)) {
                withTimeout(5000) { while (manager.activeNotifications.none { it.tag == tag }) delay(50) }
                val notice = manager.activeNotifications.single { it.tag == tag }.notification
                assertEquals("Franca", notice.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
                assertEquals("Abre Franca para revisar el aviso", notice.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
                assertTrue(notice.actions.isNullOrEmpty())
                assertNotNull(notice.contentIntent)
            }
        } finally {
            manager.cancelAll()
            prefs.setAppLock(false)
        }
    }

    @Test fun disabledCaptureRejectsInFlightPayment() = runBlocking {
        val prefs = UserPreferences(app)
        val inbox = YapeInbox(FinanceDatabase.get(app))
        prefs.setYapeCapture(true)
        val session = prefs.yapeCaptureSince()
        prefs.setYapeCapture(false)
        val item = YapeSuggestion(UUID.randomUUID().toString(), 1200L, System.currentTimeMillis())
        assertNull(prefs.recordIfEnabled(session, inbox, item))
        assertNull(inbox.findPending(item.id))
        assertNull(prefs.recordIfEnabled(0L, inbox, item))
    }

    @Test fun discardMinimizesAndPrunes() = runBlocking {
        val db = FinanceDatabase.get(app)
        val key = UUID.randomUUID().toString()
        val time = System.currentTimeMillis()
        val dao = db.yapeSuggestions()
        dao.insert(YapeSuggestion(key, 100, time, partyKey = "a", recipientKey = "b", merchantName = "c"))
        assertEquals(1, dao.dismiss(key))
        db.openHelper.readableDatabase.query("SELECT * FROM yape_suggestions WHERE id = ?", arrayOf(key)).use {
            assertTrue(it.moveToFirst())
            for (name in listOf("partyKey","recipientKey","merchantName")) assertTrue(it.isNull(it.getColumnIndexOrThrow(name)))
            assertEquals(0L, it.getLong(it.getColumnIndexOrThrow("amountCents")))
        }
        val old = time - 8 * 86400000L
        db.bcpMailSuggestions().insert(BcpMailSuggestion(key, 0, old, false))
        dao.insert(YapeSuggestion("old-$key", 100, old))
        db.initialize()
        assertNull(dao.findPending("old-$key"))
        db.openHelper.readableDatabase.query("SELECT * FROM bcp_mail_suggestions WHERE id = ?", arrayOf(key)).use {
            assertFalse(it.moveToFirst())
        }
    }

    @Test fun cleanupPreservesFreshAndUnrelatedFiles() {
        val old = File.createTempFile("franca-receipt-", ".pdf", app.cacheDir)
        val fresh = File.createTempFile("franca-receipt-", ".pdf", app.cacheDir)
        val other = File.createTempFile("other-", ".pdf", app.cacheDir)
        try {
            assertTrue(old.setLastModified(1000))
            assertTrue(other.setLastModified(1000))
            SharedReceiptReader.cleanOrphanedPdfs(app)
            assertFalse(old.exists())
            assertTrue(fresh.exists() && other.exists())
        } finally {
            listOf(old, fresh, other).forEach { it.delete() }
        }
    }
}
