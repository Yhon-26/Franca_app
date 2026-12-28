package com.grafito.finanzas.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import com.grafito.finanzas.R
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.SmartBudget
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class BalanceWidget : FrancaWidget()
class QuickWidget : FrancaWidget()
class DailyWidget : FrancaWidget()

internal data class WidgetAmounts(val total: Long, val available: Long?, val spent: Long, val limit: Long?)

internal data class DailyMeter(val label: String, val fraction: Float, val color: Int) {
    fun image(): Bitmap {
        val bitmap = createBitmap(900, 18)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0x40FFFFFF
        canvas.drawRoundRect(0f, 0f, 900f, 18f, 9f, 9f, paint)
        if (fraction > 0f) {
            paint.color = color
            canvas.drawRoundRect(0f, 0f, (900f * fraction).coerceAtLeast(18f), 18f, 9f, 9f, paint)
        }
        return bitmap
    }

    companion object {
        fun from(amounts: WidgetAmounts?, mask: String): DailyMeter {
            val neutral = 0xFFE1EAFF.toInt()
            val exhausted = 0xFFFFABA5.toInt()
            if (amounts == null) return DailyMeter(mask, 0f, neutral)
            val limit = amounts.limit ?: return DailyMeter("Sin presupuesto", 0f, neutral)
            if (amounts.spent > limit) return DailyMeter("Excedido", 1f, exhausted)
            if (amounts.spent == limit) return DailyMeter("Agotado", 1f, exhausted)
            val ratio = amounts.spent.toDouble() / limit
            val color = if (ratio >= 0.8) 0xFFFFD575.toInt() else 0xFF70F3CD.toInt()
            val percent = (ratio * 100 + 1e-9).toInt().coerceIn(0, 99)
            val label = if (percent == 0 && amounts.spent > 0) "<1 % usado" else "$percent % usado"
            return DailyMeter(label, ratio.toFloat(), color)
        }
    }
}

open class FrancaWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in listOf(TOGGLE, AppWidgetManager.ACTION_APPWIDGET_UPDATE,
                AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED, AppWidgetManager.ACTION_APPWIDGET_DELETED,
                AppWidgetManager.ACTION_APPWIDGET_RESTORED)) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        val app = context.applicationContext
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        scope.launch {
            try {
                if (action == TOGGLE || action == AppWidgetManager.ACTION_APPWIDGET_DELETED) {
                    if (id >= 0) UserPreferences(app).widgetVisibility(id, action == TOGGLE)
                }
                refresh(app)
            } finally { pending.finish() }
        }
    }

    companion object {
        const val LAUNCH = "com.grafito.finanzas.widgets.Launch"
        private const val TOGGLE = "com.grafito.finanzas.widgets.PRIVACY"
        private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        private val gate = Mutex()
        private val providers = listOf(BalanceWidget::class.java, QuickWidget::class.java, DailyWidget::class.java)

        fun observe(context: Context, database: FinanceDatabase) {
            database.invalidationTracker.addObserver(object : InvalidationTracker.Observer(
                "accounts", "transactions", "monthly_budgets", "savings") {
                override fun onInvalidated(tables: Set<String>) {
                    scope.launch { refresh(context) }
                }
            })
            scope.launch { refresh(context) }
        }

        internal suspend fun amounts(database: FinanceDatabase, date: LocalDate = LocalDate.now()): WidgetAmounts =
            database.withTransaction {
                val dao = database.dao()
                val zone = ZoneId.systemDefault()
                val month = YearMonth.from(date)
                val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val total = dao.allAccounts().sumOf { it.openingBalanceCents } + dao.netBefore(Long.MAX_VALUE)
                val reserved = dao.allGoals().sumOf { it.reserved }
                val budget = SmartBudget.calculate(date, zone, dao.budgetExpenses(start, end).first(),
                    emptyMap(), dao.monthlyBudget(month.toString()).first())
                WidgetAmounts(total, budget.availableToday(total - reserved), budget.home.todaySpent, budget.todayLimit)
            }

        internal suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
            try {
                updateInstalled(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w("FrancaWidget", "No se pudieron actualizar los widgets")
            }
        }

        private suspend fun updateInstalled(context: Context) {
            gate.withLock {
                val manager = AppWidgetManager.getInstance(context) ?: return@withLock
                val installed = providers.flatMap { provider ->
                    manager.getAppWidgetIds(ComponentName(context, provider)).map { id -> id to provider }
                }
                if (installed.isEmpty()) return@withLock
                val (locked, visible) = runCatching { UserPreferences(context).widgetPrivacy() }
                    .getOrDefault(true to emptySet())
                val values = if (!locked && installed.any { it.first.toString() in visible }) {
                    runCatching { amounts(FinanceDatabase.get(context)) }.getOrNull()
                } else null
                for ((id, provider) in installed) {
                    val shown = values.takeIf { id.toString() in visible }
                    val options = manager.getAppWidgetOptions(id)
                    val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                    manager.updateAppWidget(id, render(context, provider, id, shown, locked, height))
                }
            }
        }

        internal fun launchIntent(context: Context, action: String) = Intent(action)
            .setComponent(ComponentName(context.packageName, LAUNCH))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        internal fun render(context: Context, provider: Class<out FrancaWidget>, id: Int,
                            values: WidgetAmounts?, locked: Boolean, height: Int = 0): RemoteViews {
            val full = provider == DailyWidget::class.java
            val actions = provider != BalanceWidget::class.java
            val layout = when {
                full -> R.layout.widget_daily_preview
                actions -> R.layout.widget_quick_preview
                else -> R.layout.widget_balance_preview
            }
            val amounts = values.takeUnless { locked }
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            fun open(action: String) = PendingIntent.getActivity(context, id, launchIntent(context, action), flags)
            return RemoteViews(context.packageName, layout).apply {
                setOnClickPendingIntent(R.id.widget_root, open("home"))
                setImageViewResource(R.id.widget_eye, when {
                    locked -> R.drawable.widget_lock
                    amounts == null -> R.drawable.widget_hidden
                    else -> R.drawable.widget_eye
                })
                setContentDescription(R.id.widget_eye, when {
                    locked -> "Abrir Franca protegida"
                    amounts == null -> "Mostrar importes"
                    else -> "Ocultar importes"
                })
                setOnClickPendingIntent(R.id.widget_eye, if (locked) open("home") else
                    PendingIntent.getBroadcast(context, id, Intent(context, provider).setAction(TOGGLE)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), flags))
                val mask = context.getString(R.string.widget_mask)
                setTextViewText(R.id.widget_balance, amounts?.let { Money.format(it.total) } ?: mask)
                if (full) {
                    val meter = DailyMeter.from(amounts, context.getString(R.string.widget_private))
                    setTextViewTextSize(R.id.widget_balance_label, TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextViewText(R.id.widget_status, meter.label)
                    setTextColor(R.id.widget_status, meter.color)
                    setImageViewBitmap(R.id.widget_progress, meter.image())
                    val short = height in 1 until 215
                    setViewVisibility(R.id.widget_budget_row, if (short) View.GONE else View.VISIBLE)
                    setContentDescription(R.id.widget_progress, if (short)
                        context.getString(R.string.widget_budget) + ", " + meter.label else null)
                    setTextViewText(R.id.widget_left, if (amounts == null) mask else
                        amounts.available?.let(Money::format) ?: "Sin presupuesto")
                    setTextViewText(R.id.widget_spent, amounts?.let { Money.format(it.spent) } ?: mask)
                }
                if (actions) {
                    setTextViewCompoundDrawablesRelative(R.id.widget_register, R.drawable.widget_plus, 0, 0, 0)
                    setTextViewCompoundDrawablesRelative(R.id.widget_voice, R.drawable.widget_mic, 0, 0, 0)
                    setOnClickPendingIntent(R.id.widget_register, open("register"))
                    setOnClickPendingIntent(R.id.widget_voice, open("voice"))
                }
                val compact = height in 1 until (if (full) 240 else if (actions) 152 else 106)
                setViewVisibility(R.id.widget_balance_label, if (compact) View.GONE else View.VISIBLE)
            }
        }
    }
}
