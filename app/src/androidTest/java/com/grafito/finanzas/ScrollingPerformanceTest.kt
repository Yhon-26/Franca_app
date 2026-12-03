package com.grafito.finanzas

import android.app.UiAutomation
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.data.UserPreferences
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.math.ceil

class ScrollingPerformanceTest {
    @Test
    @SdkSuppress(minSdkVersion = 31)
    fun measureAccountEntryAndScrolling() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("francaScrollPerf") == "true")
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(context.packageName == "com.grafito.finanzas.validation")
        val database = FinanceDatabase.get(context)
        val repository = database.repository
        val preferences = UserPreferences(context)
        val (original, openQuick) = runBlocking {
            database.initialize()
            repository.snapshot() to preferences.openQuickOnLaunch.first()
        }
        val now = System.currentTimeMillis()
        val accounts = List(120) { index ->
            AccountEntity(id = index + 1L, name = "Cuenta de prueba ${index + 1}", openingBalanceCents = 10_000)
        }
        val entries = List(6_000) { index ->
            TransactionEntity(
                id = index + 1L, type = EntryType.EXPENSE, amountCents = 100L + index,
                accountId = accounts[index % accounts.size].id, note = "Movimiento de prueba ${index + 1}",
                occurredAt = now - index * 90_000L
            )
        }

        try {
            runBlocking {
                repository.restore(original.copy(
                    accounts = accounts, transactions = entries, favorites = emptyList(), defaultAccountId = 1
                ))
                preferences.setOpenQuick(false)
            }
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun openAccounts(): Double {
                    val start = SystemClock.elapsedRealtimeNanos()
                    tap(automation, "Cuentas")
                    waitForNode(automation, "Mis cuentas")
                    return (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                }
                waitForNode(automation, "Ver saldos por cuenta")
                openAccounts()
                val entriesMs = List(5) {
                    tap(automation, "Inicio")
                    waitForNode(automation, "Ver saldos por cuenta")
                    openAccounts()
                }.sorted()
                Log.i("FrancaScrollPerf", String.format(Locale.ROOT,
                    "accounts_entry n=%d median=%.2fms", entriesMs.size, entriesMs[entriesMs.size / 2]))
                measureScroll(automation, scenario, "accounts_scroll")

                tap(automation, "Movimientos")
                waitForNode(automation, "Movimiento de prueba 1")
                measureScroll(automation, scenario, "history_scroll")
            }
        } finally {
            runBlocking {
                repository.restore(original)
                preferences.setOpenQuick(openQuick)
            }
        }
    }

    private fun runInput(automation: UiAutomation, command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun tap(automation: UiAutomation, description: String) {
        val target = waitForNode(automation, description, matchDescription = true)
        runInput(automation, "input touchscreen tap ${target.centerX()} ${target.centerY()}")
    }

    private fun waitForNode(automation: UiAutomation, label: String, matchDescription: Boolean = false): Rect {
        val limit = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < limit) {
            val root = automation.rootInActiveWindow
            if (root != null) {
                val nodes = ArrayDeque<AccessibilityNodeInfo>()
                nodes.addLast(root)
                while (nodes.isNotEmpty()) {
                    val node = nodes.removeFirst()
                    val value = if (matchDescription) node.contentDescription else node.text
                    if (node.isVisibleToUser && value?.toString() == label) {
                        val bounds = Rect()
                        node.getBoundsInScreen(bounds)
                        if (!bounds.isEmpty) return bounds
                    }
                    for (index in 0 until node.childCount) node.getChild(index)?.let(nodes::addLast)
                }
            }
            SystemClock.sleep(50)
        }
        error("La pantalla no mostró $label.")
    }

    private fun measureScroll(automation: UiAutomation, scenario: ActivityScenario<MainActivity>, route: String) {
        val bounds = Rect()
        scenario.onActivity { bounds.set(it.windowManager.currentWindowMetrics.bounds) }
        val x = bounds.centerX()
        val upper = (bounds.top + bounds.height() * 0.28f).toInt()
        val lower = (bounds.top + bounds.height() * 0.76f).toInt()
        fun swipe(up: Boolean) {
            val from = if (up) lower else upper
            val to = if (up) upper else lower
            runInput(automation, "input touchscreen swipe $x $from $x $to 500")
            SystemClock.sleep(300)
        }
        swipe(up = true)
        swipe(up = false)

        val thread = HandlerThread("FrancaFrameMetrics").apply { start() }
        val frameDurations = mutableListOf<Long>()
        val layoutDurations = mutableListOf<Long>()
        val renderSyncDurations = mutableListOf<Long>()
        val gpuDurations = mutableListOf<Long>()
        var slow = 0
        var dropped = 0
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, skipped ->
            dropped += skipped
            val duration = frame.getMetric(FrameMetrics.TOTAL_DURATION)
            val deadline = frame.getMetric(FrameMetrics.DEADLINE)
            if (duration > 0) {
                frameDurations.add(duration)
                layoutDurations.add(frame.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION).coerceAtLeast(0))
                renderSyncDurations.add(frame.getMetric(FrameMetrics.SYNC_DURATION).coerceAtLeast(0))
                frame.getMetric(FrameMetrics.GPU_DURATION).takeIf { it > 0 }?.let(gpuDurations::add)
                if (deadline > 0 && duration > deadline) slow++
            }
        }
        scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        try {
            repeat(8) { index -> swipe(up = index % 2 == 0) }
        } finally {
            scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
            thread.quitSafely()
            thread.join()
        }
        assertTrue("Se deben capturar cuadros de $route", frameDurations.size >= 20)
        fun p95(samples: MutableList<Long>): Double {
            if (samples.isEmpty()) return -1.0
            samples.sort()
            return samples[ceil(samples.size * 0.95).toInt() - 1] / 1_000_000.0
        }
        Log.i("FrancaScrollPerf", String.format(Locale.ROOT,
            "%s frames=%d p95=%.2fms layout_p95=%.2fms sync_p95=%.2fms gpu_p95=%.2fms deadline_misses=%d dropped_reports=%d",
            route, frameDurations.size, p95(frameDurations), p95(layoutDurations),
            p95(renderSyncDurations), p95(gpuDurations), slow, dropped))
    }
}
