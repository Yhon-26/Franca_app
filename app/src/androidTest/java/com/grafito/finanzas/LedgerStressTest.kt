package com.grafito.finanzas

import android.app.Application
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.FinanceMath
import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerStressTest {
    // Only for an isolated, disposable installation before external cold-start measurements.
    @Test fun seedColdStart() {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue(args.getString("seedCold") == "true")
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName == "com.grafito.finanzas.validation")
        runBlocking {
            val db = FinanceDatabase.get(app)
            db.initialize()
            UserPreferences(app).setOpenQuick(false)
            val now = System.currentTimeMillis()
            val rows = List(100_000) {
                TransactionEntity(it + 1L, EntryType.EXPENSE, 100, 1,
                    note = "Simulado $it", occurredAt = now - it * 3600000L)
            }
            FinanceRepository(db).restore(BackupSnapshot(
                listOf(AccountEntity(1, "Efectivo")), emptyList(), rows, emptyList(), 1
            ))
            assertEquals(-10_000_000L, db.dao().balanceFor(1).balance)
        }
    }

    @Test fun tiedPagesTransfersAndEncryptedRestore() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        check(app.packageName == "com.grafito.finanzas.validation")
        val db = FinanceDatabase.get(app)
        db.initialize()
        val dao = db.dao()
        val repo = FinanceRepository(db)
        val initial = repo.snapshot()
        try {
            val accounts = listOf(AccountEntity(1, "Uno", 100), AccountEntity(2, "Dos", 900))
            val rows = List(10_000) {
                TransactionEntity(it + 1L, EntryType.TRANSFER, 5, 1, 2, occurredAt = 5000L)
            }
            repo.restore(BackupSnapshot(accounts, emptyList(), rows, emptyList(), 1))
            assertEquals(rows.reversed(), dao.periodEntries(5000, 5000))
            assertEquals(rows.reversed(), dao.accountEntries(2))
            assertTrue(dao.accountEntries(999).isEmpty())
            check(dao.periodEntries(0, 4999).isEmpty())
            val first = dao.page(0, 5000, null, 50)
            assertEquals(rows.reversed().drop(50).take(50), dao.page(0, 5000, first.last().id, 50))
            db.withTransaction {
                rows.take(500).forEach { dao.updateTransaction(it.copy(amountCents = 10)) }
                rows.takeLast(500).forEach { dao.deleteTransaction(it) }
            }
            coroutineScope {
                repeat(40) { launch(Dispatchers.IO) { checkNotNull(repo.transfer(10, 2, 1, "Prueba")) } }
            }
            val snapshot = repo.snapshot()
            assertEquals(9540, snapshot.transactions.size)
            val expected = FinanceMath.accountBalances(accounts, snapshot.transactions)
            assertEquals(expected, dao.balances().associate { it.id to it.balance })
            assertEquals(expected.getValue(1), dao.balanceFor(1).balance)
            val password = "solo-pruebas-039".toCharArray()
            val encrypted = BackupCipher.encrypt(snapshot.encode(), password.copyOf())
            val decoded = BackupSnapshot.decode(BackupCipher.decrypt(encrypted, password))
            repo.restore(decoded)
            assertEquals(snapshot.transactions, dao.allTransactions())
            assertEquals(expected, dao.balances().associate { it.id to it.balance })
        } finally {
            repo.restore(initial)
        }
    }
}
