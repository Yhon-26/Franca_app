package com.grafito.finanzas

import android.app.Application
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only in a disposable validation install. The host stops the process at the marker. */
class StorageRecoveryTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName == "com.grafito.finanzas.validation")
    }

    @Test fun limitedDatabaseRejectsGrowthWithoutLosingBalance() {
        val db = FinanceDatabase.get(app)
        runBlocking {
            db.initialize()
            val before = db.repository.snapshot()
            assertTrue(before.accounts.isNotEmpty())
            val sql = db.openHelper.writableDatabase
            val previous = sql.maximumSize
            try {
                var writeError: Throwable? = null
                val transactionError = runCatching {
                    db.withTransaction {
                        // SQLite puede reutilizar páginas libres de los historiales de estrés.
                        val free = sql.query("PRAGMA freelist_count").use { it.moveToFirst(); it.getLong(0) }
                        val bytes = (free + 16) * sql.pageSize
                        require(bytes in 1..64_000_000L)
                        sql.setMaximumSize(sql.pageSize)
                        try {
                            sql.execSQL("UPDATE accounts SET name=hex(zeroblob($bytes)) WHERE id=(SELECT min(id) FROM accounts)")
                        } catch (failure: Exception) {
                            writeError = failure
                            throw failure
                        }
                        error("Quota was not reached")
                    }
                }.exceptionOrNull()
                val failure = writeError ?: transactionError
                assertTrue(failure.toString(), generateSequence(failure) { it.cause }.any {
                    it.javaClass.simpleName == "SQLiteFullException" || it.message?.contains("database or disk is full") == true
                })
            } finally {
                sql.setMaximumSize(previous)
            }
            val after = db.repository.snapshot()
            assertEquals(before.accounts, after.accounts)
            assertEquals(before.transactions, after.transactions)
        }
    }

    @Test fun interruptedWrite() {
        val mode = InstrumentationRegistry.getArguments().getString("storagePhase")
        assumeTrue(mode == "write" || mode == "verify")
        val db = FinanceDatabase.get(app)
        val marker = app.filesDir.resolve("pending-038")
        val baseline = AccountEntity(1, "Control", 12345L, createdAt = 1_700_000_000_000L)
        runBlocking {
            if (mode == "write") {
                marker.delete()
                db.repository.restore(BackupSnapshot(listOf(baseline), emptyList(), emptyList(), emptyList(), 1))
                db.withTransaction {
                    db.dao().insertAccount(AccountEntity(2, "Sin confirmar"))
                    marker.writeText("ready")
                    delay(60_000)
                    error("El host no interrumpió el proceso")
                }
            } else {
                assertEquals("ready", marker.readText())
                assertEquals(listOf(baseline), db.dao().allAccounts())
                assertTrue(marker.delete())
            }
        }
    }
}
