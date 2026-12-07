package com.grafito.finanzas

import android.app.UiAutomation
import android.content.ComponentName
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.receipts.BcpGmailSettings
import com.grafito.finanzas.receipts.BcpGmailSync
import com.grafito.finanzas.receipts.BcpGmailWorker
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class BcpMailControlTest {
    @Test fun disablingMailCancelsChecksAndPreservesMovements() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(context.packageName == "com.grafito.finanzas.validation")
        val settings = BcpGmailSettings(context)
        check(settings.connection.first().email == null)
        val manager = WorkManager.getInstance(context)
        val ledger = FinanceDatabase.get(context).dao().allTransactions()
        try {
            BcpGmailSync.stop(context)
            settings.connect("validation@example.invalid")
            val manual = OneTimeWorkRequestBuilder<BcpGmailWorker>().setInitialDelay(1, TimeUnit.DAYS).build()
            val periodic = PeriodicWorkRequestBuilder<BcpGmailWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(1, TimeUnit.DAYS).build()
            manager.enqueueUniqueWork(BcpGmailSync.MANUAL, ExistingWorkPolicy.REPLACE, manual)
            manager.enqueueUniquePeriodicWork(BcpGmailSync.PERIODIC, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, periodic)
            withTimeout(15_000) {
                while (manager.getWorkInfoById(manual.id).get(10, TimeUnit.SECONDS)?.state != WorkInfo.State.ENQUEUED ||
                    manager.getWorkInfoById(periodic.id).get(10, TimeUnit.SECONDS)?.state != WorkInfo.State.ENQUEUED) delay(50)
            }
            BcpGmailSync.disconnect(context)
            withTimeout(15_000) {
                while (manager.getWorkInfoById(manual.id).get(10, TimeUnit.SECONDS)?.state != WorkInfo.State.CANCELLED ||
                    manager.getWorkInfoById(periodic.id).get(10, TimeUnit.SECONDS)?.state != WorkInfo.State.CANCELLED) delay(50)
            }
            assertNull(settings.connection.first().email)
            assertEquals(ledger, FinanceDatabase.get(context).dao().allTransactions())
        } finally {
            withContext(NonCancellable) {
                BcpGmailSync.disconnect(context)
            }
        }
        Unit
    }
}
