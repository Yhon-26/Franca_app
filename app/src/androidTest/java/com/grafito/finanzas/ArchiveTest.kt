package com.grafito.finanzas

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.FinanceMath
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArchiveTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName == "com.grafito.finanzas.validation")
    }
    private val pass get() = "solo-datos-simulados".toCharArray()

    @Test fun restoreEachSize() = runBlocking {
        val db = FinanceDatabase.get(app)
        db.initialize()
        val repo = FinanceRepository(db)
        val files = BackupFiles(app.contentResolver, repo)
        val original = repo.snapshot()
        val file = app.cacheDir.resolve("archive-test.franca")
        val uri = Uri.fromFile(file)
        try {
            val base = BackupSnapshot(
                listOf(AccountEntity(1, "Uno", 80000), AccountEntity(2, "Dos", 50000)),
                original.categories, emptyList(), listOf(FavoriteEntity(1, "Taxi", 100, null, 1)), 1,
                budgets = listOf(MonthlyBudgetEntity("2026-12", 50000)),
                goals = listOf(Goal(accountId = 1, name = "Viaje", target = 20000)),
                events = listOf(CalendarEvent(title = "Pago", day = 21000, cents = 1200, account = 1)),
                debts = listOf(Debt(person = "Simulada", receivable = false, principal = 12000))
            )
            for (size in listOf(1000, 10000, 50000, 100000)) {
                val rows = List(size) { i ->
                    val type = listOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER)[i % 3]
                    TransactionEntity(i + 1L, type, 100 + i.toLong(), 1, if (i % 3 == 2) 2 else null,
                        note = if (i == 0) "ñ".repeat(160) else "Simulado $i",
                        occurredAt = 1700000000000L + i / 3,
                        receiptFingerprint = if (i == 0) "a".repeat(64) else null)
                }
                repo.restore(base.copy(transactions = rows))
                val start = android.os.SystemClock.elapsedRealtime()
                files.export(uri, pass)
                repo.restore(base)
                val decoded = files.preview(uri, pass)
                assertTrue(db.dao().allTransactions().isEmpty())
                files.restore(decoded)
                val actual = repo.snapshot()
                assertEquals(base.copy(transactions = rows.asReversed()), actual.copy(createdAt = base.createdAt))
                assertEquals(FinanceMath.accountBalances(base.accounts, rows), db.dao().balances().associate { it.id to it.balance })
                Log.i("FrancaArchive", "size=$size bytes=${file.length()} ms=${android.os.SystemClock.elapsedRealtime() - start}")
            }
        } finally {
            file.delete()
            repo.restore(original)
        }
    }

    @Test fun notePrefilterPreservesUnicodeAndFallbacks() = runBlocking {
        val db = FinanceDatabase.get(app)
        db.initialize()
        val repo = FinanceRepository(db)
        val original = repo.snapshot()
        try {
            val account = AccountEntity(1, "Ahorro")
            val notes = listOf("CAFÉ", "cafe", "Cafe\u0301", "otra", "café ☕", "pago de café")
            val rows = notes.mapIndexed { i, note ->
                TransactionEntity(i + 1L, EntryType.EXPENSE, 123, 1, note = note, occurredAt = 1)
            }
            repo.restore(BackupSnapshot(listOf(account), emptyList(), rows, emptyList(), 1))
            val search = com.grafito.finanzas.model.MovementSearch(rows.reversed(), mapOf(1L to account), emptyMap())
            for (query in listOf("ahorro", "gasto", "1,23", "té")) assertNull(search.notePattern(query))
            val candidates = db.dao().noteCandidates(0, 1, null, checkNotNull(search.notePattern("café")))
            assertEquals(search.filter("café", null), search.filter("café", null, candidates = candidates))
        } finally { repo.restore(original) }
    }

    @Test fun legacyAndFailures() = runBlocking {
        val db = FinanceDatabase.get(app)
        db.initialize()
        val repo = FinanceRepository(db)
        val files = BackupFiles(app.contentResolver, repo)
        val original = repo.snapshot()
        val file = app.cacheDir.resolve("legacy-test.franca")
        val uri = Uri.fromFile(file)
        try {
            file.writeBytes(BackupCipher.encrypt(original.encode(), pass))
            assertEquals(original, files.preview(uri, pass))
            val payload = BackupArchive.pack(original)
            val valid = BackupCipher.encrypt(payload, pass)
            file.writeBytes(valid)
            assertTrue(runCatching { files.preview(uri, "otra-clave-simulada".toCharArray()) }.isFailure)
            for (bad in listOf(valid.copyOf(valid.size - 1),
                valid.clone().apply { this[lastIndex] = (last().toInt() xor 1).toByte() },
                BackupCipher.encrypt(payload.copyOf(payload.size - 6), pass))) {
                file.writeBytes(bad)
                assertTrue(runCatching { files.preview(uri, pass) }.isFailure)
            }
            assertTrue(runCatching { files.restore(original.copy(defaultAccountId = -1)) }.isFailure)
            assertEquals(original, repo.snapshot().copy(createdAt = original.createdAt))
        } finally { file.delete() }
    }
}
