package com.grafito.finanzas.data

import android.content.Context
import com.grafito.finanzas.model.HomeLayout
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val Context.financePreferences by preferencesDataStore(name = "grafito_preferences")

private val captureGate = Mutex()

class UserPreferences(private val context: Context) {
    private val insightsKey = booleanPreferencesKey("calendar_insights")
    internal val insightsEnabled = context.financePreferences.data.map { it[insightsKey] ?: true }
    internal suspend fun setInsights(enabled: Boolean) {
        context.financePreferences.edit { it[insightsKey] = enabled }
    }

    private val homeLayoutKey = stringPreferencesKey("home_layout")
    internal val homeLayout = context.financePreferences.data
        .map { HomeLayout.decode(it[homeLayoutKey]) }.distinctUntilChanged()

    internal suspend fun setHomeLayout(value: HomeLayout) {
        context.financePreferences.edit { it[homeLayoutKey] = value.encode() }
    }

    private val darkAppearanceKey = booleanPreferencesKey("dark_appearance")
    private val weeklyEnabled = booleanPreferencesKey("weekly_summary_enabled")
    private val weeklyMinute = androidx.datastore.preferences.core.intPreferencesKey("weekly_summary_minute")
    private val lastWeek = longPreferencesKey("last_weekly_summary")
    private val dailyEnabled = booleanPreferencesKey("daily_summary_enabled")
    private val dailyMinute = androidx.datastore.preferences.core.intPreferencesKey("daily_summary_minute")
    private val lastSummary = longPreferencesKey("last_daily_summary")
    private val visibleWidgets = androidx.datastore.preferences.core.stringSetPreferencesKey("visible_widgets")
    internal suspend fun widgetPrivacy(): Pair<Boolean, Set<String>> {
        val prefs = context.financePreferences.data.first()
        return (prefs[appLockKey] ?: false) to prefs[visibleWidgets].orEmpty()
    }

    internal suspend fun widgetVisibility(id: Int, toggle: Boolean) {
        context.financePreferences.edit { prefs ->
            val visible = prefs[visibleWidgets].orEmpty()
            val key = id.toString()
            prefs[visibleWidgets] = if (toggle && prefs[appLockKey] != true && key !in visible)
                visible + key else visible - key
        }
    }

    private val appLockKey = booleanPreferencesKey("app_lock_enabled")
    private val openQuickKey = booleanPreferencesKey("open_quick_on_launch")
    private val interfaceSoundsKey = booleanPreferencesKey("interface_sounds")
    private val yapeSince = longPreferencesKey("yape_capture_consent_v2")
    private val yapeLastStatus = stringPreferencesKey("yape_capture_last_status")
    private val yapeLastTime = longPreferencesKey("yape_capture_last_time")
    private val incomeReadAt = longPreferencesKey("yape_income_read_at")
    private val sentReadAt = longPreferencesKey("plin_sent_read_at")

    private fun lastIncomeRead(prefs: Preferences): Long? = prefs[incomeReadAt]
        ?: prefs[yapeLastTime]?.takeIf { prefs[yapeLastStatus] in setOf("detected", "duplicate") }

    val darkAppearance: Flow<Boolean> = context.financePreferences.data
        .map { it[darkAppearanceKey] ?: false }
        .distinctUntilChanged()

    suspend fun setDarkAppearance(enabled: Boolean) {
        context.financePreferences.edit { it[darkAppearanceKey] = enabled }
    }

    internal val weeklySummary = context.financePreferences.data.map {
        com.grafito.finanzas.model.DailySchedule(it[weeklyEnabled] ?: true, it[weeklyMinute] ?: 1260, weekly = true)
    }.distinctUntilChanged()

    internal fun summarySchedule(weekly: Boolean) = if (weekly) weeklySummary else dailySummary

    internal val dailySummary = context.financePreferences.data.map {
        com.grafito.finanzas.model.DailySchedule(it[dailyEnabled] ?: true, it[dailyMinute] ?: 1200)
    }.distinctUntilChanged()

    internal suspend fun setSummarySchedule(value: com.grafito.finanzas.model.DailySchedule) {
        context.financePreferences.edit {
            it[if (value.weekly) weeklyEnabled else dailyEnabled] = value.enabled
            it[if (value.weekly) weeklyMinute else dailyMinute] = value.minute
        }
    }

    internal suspend fun lastSummaryDay(weekly: Boolean = false) =
        context.financePreferences.data.first()[if (weekly) lastWeek else lastSummary]
    internal suspend fun markSummaryDay(day: Long, weekly: Boolean = false) {
        context.financePreferences.edit { it[if (weekly) lastWeek else lastSummary] = day }
    }

    val appLockEnabled: Flow<Boolean> = context.financePreferences.data.map { it[appLockKey] ?: false }
    suspend fun setAppLock(enabled: Boolean) {
        com.grafito.finanzas.notifications.PrivateNotices.changeLock(context, enabled) {
            context.financePreferences.edit {
                it[appLockKey] = enabled
                if (enabled) it.remove(visibleWidgets)
            }
        }
        com.grafito.finanzas.widgets.FrancaWidget.refresh(context.applicationContext)
    }

    val openQuickOnLaunch: Flow<Boolean> = context.financePreferences.data.map { it[openQuickKey] ?: true }
    val interfaceSounds: Flow<Boolean> = context.financePreferences.data.map { it[interfaceSoundsKey] ?: true }
    suspend fun setOpenQuick(value: Boolean) {
        context.financePreferences.edit { it[openQuickKey] = value }
    }

    suspend fun setInterfaceSounds(enabled: Boolean) {
        context.financePreferences.edit { it[interfaceSoundsKey] = enabled }
    }

    val yapeCapture: Flow<YapeCaptureStatus> = context.financePreferences.data.map {
        YapeCaptureStatus(it[yapeSince] ?: 0, it[yapeLastStatus], it[yapeLastTime], lastIncomeRead(it), it[sentReadAt])
    }

    suspend fun setYapeCapture(enabled: Boolean): Unit = captureGate.withLock {
        context.financePreferences.edit {
            it[yapeSince] = if (enabled) System.currentTimeMillis() else 0L
            it.remove(longPreferencesKey("yape_capture_since"))
            if (!enabled) {
                it.remove(incomeReadAt)
                it.remove(sentReadAt)
            }
            it.remove(yapeLastStatus)
            it.remove(yapeLastTime)
        }
    }

    internal suspend fun recordIfEnabled(session: Long, inbox: YapeInbox, item: YapeSuggestion): Boolean? =
        captureGate.withLock {
            if (session <= 0L || yapeCaptureSince() != session) null else inbox.record(item)
        }

    internal suspend fun yapeCaptureSince(): Long = yapeCapture.first().enabledSince

    internal suspend fun reportYapeStatus(session: Long, status: String, time: Long, outgoing: Boolean = false) {
        context.financePreferences.edit {
            if (session <= 0 || it[yapeSince] != session) return@edit
            if (outgoing) {
                if (status == "detected" || status == "duplicate") {
                    it[sentReadAt] = maxOf(it[sentReadAt] ?: 0L, time)
                }
                return@edit
            }
            val previous = lastIncomeRead(it)
            if (status == "detected" || status == "duplicate") {
                it[incomeReadAt] = maxOf(previous ?: 0, time)
            } else if (previous != null) {
                it[incomeReadAt] = previous
            }
            if (time >= (it[yapeLastTime] ?: 0)) {
                it[yapeLastStatus] = status
                it[yapeLastTime] = time
            }
        }
    }
}

data class YapeCaptureStatus(
    val enabledSince: Long = 0,
    val lastStatus: String? = null,
    val lastTime: Long? = null,
    val lastIncomeReadAt: Long? = null,
    val lastSentReadAt: Long? = null
)
