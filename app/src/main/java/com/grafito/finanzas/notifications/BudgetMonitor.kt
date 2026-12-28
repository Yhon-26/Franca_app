package com.grafito.finanzas.notifications

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.content.edit
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.grafito.finanzas.MainActivity
import com.grafito.finanzas.R
import com.grafito.finanzas.data.FinanceDao
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.SmartBudget
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** One observer for the application database, including expenses saved from a notification. */
internal class BudgetMonitor(private val dao: FinanceDao) {
    private val current = MutableStateFlow<SmartBudget?>(null)
    val state = current.asStateFlow()
    private val calendar = MutableStateFlow(LocalDate.now() to ZoneId.systemDefault())

    fun refreshDate() {
        val zone = ZoneId.systemDefault()
        calendar.value = LocalDate.now(zone) to zone
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(context: Context) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            while (isActive) {
                refreshDate()
                val (day, zone) = calendar.value
                delay((day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(1000))
            }
        }
        calendar.flatMapLatest { (day, zone) ->
            val month = YearMonth.from(day)
            val start = month.minusMonths(3).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            combine(dao.budgetExpenses(start, end), dao.categories(), dao.monthlyBudget(month.toString())) { rows, categories, limit ->
                SmartBudget.calculate(day, zone, rows, categories.associate { it.id to it.name }, limit)
            }
        }.retryWhen { _, _ -> delay(30_000); true }
            .onEach { current.value = it }
            .launchIn(scope)
        scope.launch {
            combine(state.filterNotNull(), UserPreferences(context).appLockEnabled) { budget, locked -> budget to locked }
                .distinctUntilChanged().collectLatest { (budget, locked) ->
                    delay(1200)
                    try {
                        publish(context, budget, locked)
                    } catch (_: SecurityException) {
                        // Android notification permissions can change between the check and delivery.
                    }
                }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun publish(context: Context, budget: SmartBudget, locked: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val prefs = context.getSharedPreferences("budget_alerts", Context.MODE_PRIVATE)
        val month = budget.month.toString()
        val seen = if (prefs.getString("month", null) == month)
            prefs.getStringSet("seen", emptySet()).orEmpty() else emptySet()
        val messages = linkedMapOf<String, String>()
        val limit = budget.limit
        if (limit != null && budget.level > 0) {
            messages["limit-${budget.level}"] = when {
                budget.spent > limit -> "Superaste tu presupuesto en ${Money.format(budget.spent - limit)}"
                budget.spent == limit -> "Alcanzaste tu presupuesto del mes"
                else -> "Usaste al menos el 80 % de tu presupuesto. Quedan ${Money.format(limit - budget.spent)}"
            }
        }
        budget.alerts.forEach { item ->
            messages["category-${item.category}"] = "${item.name} · ${Money.format(item.excess)} más de lo habitual a esta fecha"
        }
        if (messages.isEmpty()) {
            manager.cancel(ID)
            return
        }
        if (!manager.areNotificationsEnabled()) return
        val existing = manager.activeNotifications.firstOrNull { it.id == ID && it.tag == null }
        val newKeys = messages.keys - seen
        if (newKeys.isEmpty() && existing == null) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Presupuestos", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
            .setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val summary = "Revisa tus gastos del mes en Reportes"
        val text = if (locked) summary else messages.values.take(3).joinToString("\n")
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_franca_notification)
            .setColor(ContextCompat.getColor(context, R.color.franca_brand_blue))
            .setContentTitle("Presupuesto del mes")
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true)
            .setOnlyAlertOnce(true).setSilent(newKeys.isEmpty())
            .setTimeoutAfter(24 * 60 * 60 * 1000L)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_franca_notification).setContentTitle(summary).build())
            .build()
        PrivateNotices.post(context, null, ID, notification, alreadyPrivate = locked)
        val recorded = seen + messages.keys + if (budget.level == 100) setOf("limit-80") else emptySet()
        prefs.edit {
            putString("month", month)
            putStringSet("seen", recorded)
        }
    }

    companion object {
        const val OPEN = "com.grafito.finanzas.OPEN_BUDGET"
        const val CHANNEL = "franca_budgets"
        const val ID = 4207
    }
}
