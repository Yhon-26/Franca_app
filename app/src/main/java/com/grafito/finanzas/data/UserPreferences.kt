package com.grafito.finanzas.data

import android.content.Context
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

internal val Context.financePreferences by preferencesDataStore(name = "grafito_preferences")

class UserPreferences(private val context: Context) {
    private val darkAppearanceKey = booleanPreferencesKey("dark_appearance")
    private val dailyEnabled = booleanPreferencesKey("daily_summary_enabled")
    private val dailyMinute = androidx.datastore.preferences.core.intPreferencesKey("daily_summary_minute")
    private val lastSummary = longPreferencesKey("last_daily_summary")
    private val appLockKey = booleanPreferencesKey("app_lock_enabled")
    private val openQuickKey = booleanPreferencesKey("open_quick_on_launch")
    private val interfaceSoundsKey = booleanPreferencesKey("interface_sounds")
    private val yapeSince = longPreferencesKey("yape_capture_since")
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

    internal val dailySummary = context.financePreferences.data.map {
        com.grafito.finanzas.model.DailySchedule(it[dailyEnabled] ?: true, it[dailyMinute] ?: 1200)
    }.distinctUntilChanged()

    internal suspend fun setDailySummary(value: com.grafito.finanzas.model.DailySchedule) {
        context.financePreferences.edit {
            it[dailyEnabled] = value.enabled
            it[dailyMinute] = value.minute
        }
    }

    internal suspend fun lastSummaryDay() = context.financePreferences.data.first()[lastSummary]
    internal suspend fun markSummaryDay(day: Long) {
        context.financePreferences.edit { it[lastSummary] = day }
    }

    val appLockEnabled: Flow<Boolean> = context.financePreferences.data.map { it[appLockKey] ?: false }
    suspend fun setAppLock(enabled: Boolean) {
        context.financePreferences.edit { it[appLockKey] = enabled }
        if (enabled) context.getSystemService(android.app.NotificationManager::class.java)
            .cancel(com.grafito.finanzas.notifications.DailySummaryWorker.ID)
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

    suspend fun setYapeCapture(enabled: Boolean) {
        context.financePreferences.edit {
            it[yapeSince] = if (enabled) System.currentTimeMillis() else 0L
            lastIncomeRead(it)?.let { time -> it[incomeReadAt] = time }
            it.remove(yapeLastStatus)
            it.remove(yapeLastTime)
        }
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
