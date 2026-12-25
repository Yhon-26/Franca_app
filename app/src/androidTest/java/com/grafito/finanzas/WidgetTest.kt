package com.grafito.finanzas

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.widgets.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.*

class WidgetTest {
    private val app = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName.endsWith(".validation"))
    }
    private val db = FinanceDatabase.get(app)
    private val prefs = UserPreferences(app)
    private val providers = listOf(BalanceWidget::class.java, QuickWidget::class.java, DailyWidget::class.java)
    private val day = LocalDate.of(2026, 4, 21)
    private val sample = WidgetAmounts(245060, 8750, 1250)

    @Test fun totalsExcludeTransfersAndReserveSavings() = runBlocking {
        val now = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        db.repository.restore(BackupSnapshot(
            listOf(AccountEntity(1, "Efectivo", 20000), AccountEntity(2, "Yape")), emptyList(),
            listOf(TransactionEntity(1, EntryType.EXPENSE, 1250, 1, occurredAt = now),
                TransactionEntity(2, EntryType.TRANSFER, 2000, 1, toAccountId = 2, occurredAt = now)),
            emptyList(), 1, budgets = listOf(MonthlyBudgetEntity("2026-04", 100000)),
            goals = listOf(Goal(accountId = 1, name = "Viaje", target = 15000, history = listOf(Contribution(12000))))))
        assertEquals(WidgetAmounts(18750, 6750, 1250), FrancaWidget.amounts(db, day))
        assertEquals(WidgetAmounts(18750, null, 0), FrancaWidget.amounts(db, day.plusMonths(1)))
    }

    @Test fun lockClearsVisibilityForAllInstances() = runBlocking {
        prefs.setAppLock(false)
        try {
            prefs.widgetVisibility(11, true)
            prefs.widgetVisibility(12, true)
            prefs.widgetVisibility(11, true)
            assertEquals(setOf("12"), prefs.widgetPrivacy().second)
            prefs.setAppLock(true)
            prefs.widgetVisibility(11, true)
            assertTrue(prefs.widgetPrivacy().second.isEmpty())
        } finally { prefs.setAppLock(false) }
        assertTrue(prefs.widgetPrivacy().second.isEmpty())
    }

    @Test fun providersAreInstalled() {
        val installed = AppWidgetManager.getInstance(app).installedProviders.map { it.provider }
        providers.forEach { assertTrue(it.simpleName, ComponentName(app, it) in installed) }
    }

    @Test fun compactSizesKeepBalanceVisibleAfterResize() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((index, provider) in providers.withIndex()) {
                val height = listOf(110, 132, 190)[index]
                val density = app.resources.displayMetrics.density
                val view = FrancaWidget.render(app, provider, 42, sample, false, height).apply(app, FrameLayout(app))
                fun spec(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
                view.measure(spec(if (index == 0) 110 else 250), spec(height))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                val balance = view.findViewById<TextView>(R.id.widget_balance)
                assertTrue(provider.simpleName, balance.top >= 0 && balance.bottom <= (balance.parent as View).height)
                val label = view.findViewById<View>(R.id.widget_balance_label)
                FrancaWidget.render(app, provider, 42, sample, false, 240).reapply(app, view)
                assertEquals(View.VISIBLE, label.visibility)
            }
        }
    }

    @Test fun renderThreeSizesAndLockedState() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val density = app.resources.displayMetrics.density
            fun px(dp: Int) = (density * dp).toInt()
            for ((index, provider) in providers.withIndex()) {
                for (locked in listOf(false, true)) {
                    val parent = FrameLayout(app)
                    val view = FrancaWidget.render(app, provider, 42, sample, locked).apply(app, parent)
                    val width = px(if (index == 0) 158 else 330)
                    val height = px(if (index == 2) 230 else 158)
                    fun spec(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
                    view.measure(spec(width), spec(height))
                    view.layout(0, 0, width, height)
                    val balance = view.findViewById<TextView>(R.id.widget_balance)
                    assertEquals(if (locked) "S/ ••••" else "S/ 2,450.60", balance.text.toString())
                    assertTrue(balance.height > 0)
                    if (index > 0) {
                        assertTrue(view.findViewById<View>(R.id.widget_register).hasOnClickListeners())
                        assertTrue(view.findViewById<View>(R.id.widget_voice).hasOnClickListeners())
                    }
                    if (index == 2) {
                        assertEquals(if (locked) "S/ ••••" else "S/ 87.50", view.findViewById<TextView>(R.id.widget_left).text.toString())
                        assertEquals(if (locked) "S/ ••••" else "S/ 12.50", view.findViewById<TextView>(R.id.widget_spent).text.toString())
                    }
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(bitmap))
                    File(app.getExternalFilesDir(null), "widget-$index-$locked.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    bitmap.recycle()
                }
            }
        }
    }
}
