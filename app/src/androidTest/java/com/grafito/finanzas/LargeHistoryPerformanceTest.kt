package com.grafito.finanzas

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.BackupSnapshot
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.FinanceRepository
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.model.FinanceMath
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.MovementSearch
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.ceil

/** Opt in with am instrument -e francaLargeHistory true -e class com.grafito.finanzas.LargeHistoryPerformanceTest. */
class LargeHistoryPerformanceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun openSearchAndChangeMonthWithLargeHistory() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("francaLargeHistory") == "true")
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(context.packageName == "com.grafito.finanzas.validation")
        val database = FinanceDatabase.get(context)
        val repository = FinanceRepository(database)
        val preferences = UserPreferences(context)
        val (original, openQuick) = runBlocking {
            database.initialize()
            repository.snapshot() to preferences.openQuickOnLaunch.first()
        }

        val zone = ZoneId.systemDefault()
        val current = YearMonth.now(zone)
        val currentRange = FinanceMath.monthRange(current, zone)
        val previousRange = FinanceMath.monthRange(current.minusMonths(1), zone)
        val accounts = listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "Yape"))
        val categories = listOf(
            CategoryEntity(101, "Gastos de referencia", "", EntryType.EXPENSE),
            CategoryEntity(102, "Comparación de gastos", "", EntryType.EXPENSE),
            CategoryEntity(103, "Historial de prueba", "", EntryType.EXPENSE)
        )
        val total = InstrumentationRegistry.getArguments().getString("historySize", "25000")!!.toInt()
        require(total in setOf(1_000, 10_000, 25_000, 50_000, 100_000))
        Log.i("FrancaHistoryPerf", "history_size=$total")
        val entries = List(total - 2) { index ->
            val month = current.minusMonths(2L + index / 800)
            TransactionEntity(index + 1L, EntryType.EXPENSE, 1250L, index % 2 + 1L, categoryId = 103,
                note = if (index == (total - 3) / 800 * 800) "Archivo remoto quetzal" else "Consumo archivado número $index",
                occurredAt = FinanceMath.monthRange(month, zone).first + index % 800 * 60_000L)
        } + listOf(
            TransactionEntity(total - 1L, EntryType.EXPENSE, 2040, 1, categoryId = 102,
                note = "Compra focolima", occurredAt = previousRange.first + 60_000),
            TransactionEntity(total.toLong(), EntryType.EXPENSE, 1550, 2, categoryId = 101,
                note = "Movimiento reciente de prueba", occurredAt = currentRange.first + 60_000)
        )

        try {
            runBlocking {
                repository.restore(BackupSnapshot(accounts, categories, entries, emptyList(), 1))
                preferences.setOpenQuick(false)
            }
            val dao = database.dao()
            val all = runBlocking { dao.allTransactions() }
            assertEquals(total, all.size)
            runBlocking {
                assertEquals(FinanceMath.accountBalances(accounts, all), dao.balances().associate { it.id to it.balance })
                assertEquals(FinanceMath.monthlyTotals(all, currentRange), dao.totals(currentRange.first, currentRange.last))
                assertEquals(entries.map { it.id }.sorted(), all.map { it.id }.sorted())
            }
            measure("room_dashboard", 15) {
                runBlocking {
                    check(dao.page(Long.MIN_VALUE, Long.MAX_VALUE, null, 51).size == 51)
                    dao.balances()
                    dao.totals(currentRange.first, currentRange.last)
                    dao.latestExpense()
                }
            }
            val accountMap = accounts.associateBy { it.id }
            val categoryMap = categories.associateBy { it.id }
            measure("room_read_all", 15) { check(runBlocking { dao.allTransactions() }.size == all.size) }
            val searchIndex = MovementSearch(all, accountMap, categoryMap)
            measure("search_first", 1, warmup = 0) {
                check(searchIndex.filter("focolima", null).single().id == total - 1L)
            }
            measure("search_logic", 15) {
                check(searchIndex.filter("focolima", null).single().id == total - 1L)
            }
            measure("search_fresh_index", 5, warmup = 0) {
                val fresh = MovementSearch(all, accountMap, categoryMap)
                check(fresh.filter("focolima", null).single().id == total - 1L)
            }
            measure("report_logic", 15) {
                check(FinanceMath.monthlyReport(all, previousRange).totals.expenses == 2040L)
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                val history = compose.onNodeWithContentDescription("Movimientos")
                val reports = compose.onNodeWithContentDescription("Reportes")
                val home = compose.onNodeWithContentDescription("Inicio")
                val search = compose.onNode(hasSetTextAction() and hasText("Buscar movimiento"))
                fun awaitText(text: String) = compose.waitUntil(45_000) { compose.onNodeWithText(text).isDisplayed() }
                awaitText("Saldo total")
                measure("ui_open_history", 7, before = {
                    home.performClick()
                    awaitText("Saldo total")
                }) {
                    history.performClick()
                    awaitText("Movimiento reciente de prueba")
                }
                val list = compose.onNode(hasScrollToIndexAction())
                list.performScrollToIndex(52)
                compose.waitUntil(15_000) {
                    list.performScrollToIndex(60)
                    compose.onNodeWithText("Consumo archivado número 745").isDisplayed()
                }
                list.performScrollToIndex(0)
                measure("ui_search", 7, before = {
                    search.performTextReplacement("")
                    awaitText("Movimiento reciente de prueba")
                }) {
                    search.performTextReplacement("focolima")
                    awaitText("Compra focolima")
                }
                measure("ui_search_archive", 1, warmup = 0) {
                    search.performTextReplacement("quetzal")
                    awaitText("Archivo remoto quetzal")
                }
                // La categoría puede quedar fuera del área visible. Esperar el total del mes.
                fun expenses(cents: Long) = compose.onNode(hasText("Gastos") and hasText(Money.format(cents)))
                reports.performClick()
                compose.waitUntil(45_000) { expenses(1550).isDisplayed() }
                measure("ui_switch_report_month", 7, before = {
                    if (expenses(2040).isDisplayed()) {
                        compose.onNodeWithContentDescription("Mes siguiente").performClick()
                    }
                    compose.waitUntil(45_000) { expenses(1550).isDisplayed() }
                }) {
                    compose.onNodeWithContentDescription("Mes anterior").performClick()
                    compose.waitUntil(45_000) { expenses(2040).isDisplayed() }
                }
            }
        } finally {
            runBlocking {
                repository.restore(original)
                preferences.setOpenQuick(openQuick)
            }
        }
    }

    private fun measure(name: String, samples: Int, warmup: Int = 2, before: () -> Unit = {}, action: () -> Unit) {
        repeat(warmup) { before(); action() }
        val millis = List(samples) {
            before()
            val start = SystemClock.elapsedRealtimeNanos()
            action()
            (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
        }.sorted()
        Log.i("FrancaHistoryPerf", String.format(Locale.ROOT,
            "%s n=%d median=%.2fms p90=%.2fms", name, samples, millis[samples / 2], millis[ceil(samples * 0.9).toInt() - 1]))
    }
}
