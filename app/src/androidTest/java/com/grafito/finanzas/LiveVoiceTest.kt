package com.grafito.finanzas

import android.app.Application
import android.app.NotificationManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.notifications.YapeAlerts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

// Opt-in manual test. No Compose test clock while Android handles real speech callbacks.
class LiveVoiceTest {
    @Test fun liveVoiceOnSimulatedPayment() {
        val scenario = InstrumentationRegistry.getArguments().getString("dictado")
        assumeTrue(scenario in listOf("taxi", "venta", "carrera"))
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName == "com.grafito.finanzas.validation")
        val db = FinanceDatabase.get(app)
        val outgoing = scenario != "venta"
        val account = AccountEntity(1, if (outgoing) "Interbank" else "Yape")
        val category = if (outgoing) CategoryEntity(22, "Transporte", "")
            else CategoryEntity(21, "Ventas", "", EntryType.INCOME)
        val id = (if (outgoing) "plin-" else "") + SystemClock.elapsedRealtime().toString().padStart(64, '0')
        val notice = YapeSuggestion(id, if (outgoing) 350L else 1250L, System.currentTimeMillis(),
            outgoing = outgoing, recipientKey = if (outgoing) "a".repeat(64) else null)
        val expected = when (scenario) {
            "venta" -> "Venta de libros"
            "carrera" -> "Carrera al aeropuerto"
            else -> "Taxi al trabajo"
        }
        runBlocking {
            FinanceRepository(db).restore(BackupSnapshot(accounts = listOf(account), categories = listOf(category),
                transactions = emptyList(), favorites = emptyList(), defaultAccountId = 1))
            val inbox = YapeInbox(db)
            assertTrue(inbox.record(notice))
            app.getSystemService(NotificationManager::class.java).cancelAll()
            kotlinx.coroutines.runBlocking { YapeAlerts.show(app, notice) }
            try {
                val saved = withTimeout(150_000) { db.dao().transactions().first { it.isNotEmpty() }.single() }
                assertEquals(notice.amountCents, saved.amountCents)
                assertEquals(category.type, saved.type)
                assertEquals(account.id, saved.accountId)
                assertEquals(category.id, saved.categoryId)
                assertEquals(categoryNameKey(expected), categoryNameKey(saved.note))
                assertEquals(notice.recipientKey, saved.recipientKey)
                assertNull(inbox.findPending(id))
                delay(5500)
                assertEquals(saved, db.dao().allTransactions().single())
                assertFalse(app.getSystemService(NotificationManager::class.java).activeNotifications.any { it.tag == id })
            } finally {
                YapeAlerts.cancel(app, id)
            }
        }
    }
}
