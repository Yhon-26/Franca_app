package com.grafito.finanzas.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.model.DailySchedule
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.notifications.DailySummaryWorker
import java.io.IOException
import java.time.LocalDate
import java.time.ZonedDateTime
import com.grafito.finanzas.model.DailySummary
import com.grafito.finanzas.model.weekStart
import com.grafito.finanzas.model.FinanceState
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
private fun summarySchedule(prefs: UserPreferences, weekly: Boolean): DailySchedule? {
    val flow = remember(prefs, weekly) { prefs.summarySchedule(weekly).catch { if (it is IOException) emit(DailySchedule(false, 1200, weekly)) else throw it } }
    return flow.collectAsStateWithLifecycle(initialValue = null).value
}

@Composable
internal fun SummarySettings(data: FinanceState, prefs: UserPreferences) {
    val daily = summarySchedule(prefs, false)
    val weekly = summarySchedule(prefs, true)
    daily?.let { SummaryRow(data, prefs, it) }
    weekly?.let { SummaryRow(data, prefs, it) }
    val manager = LocalContext.current.getSystemService(android.app.NotificationManager::class.java)
    var blocked by remember { mutableStateOf(emptySet<Boolean>()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(manager) {
        val disabled = !manager.areNotificationsEnabled()
        blocked = setOf(false, true).filterTo(mutableSetOf()) {
            disabled || manager.getNotificationChannel(DailySummaryWorker.tag(it))?.importance == android.app.NotificationManager.IMPORTANCE_NONE
        }
        onPauseOrDispose { }
    }
    val missing = listOfNotNull(daily, weekly).filter { it.enabled && it.weekly in blocked }
    if (missing.isNotEmpty()) {
        val summary = if (missing.size == 2) "los resúmenes diario y semanal" else if (missing.first().weekly) "el resumen semanal" else "el resumen diario"
        Text("Para recibir $summary, activa las notificaciones en «Permisos de avisos».", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SummaryRow(data: FinanceState, prefs: UserPreferences, setting: DailySchedule) {
    val weekly = setting.weekly
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun save(value: DailySchedule) {
        scope.launch {
            try {
                prefs.setSummarySchedule(value)
                failed = false
            } catch (_: IOException) {
                failed = true
            }
        }
    }
    SettingsRows {
        SettingsRow(Icons.Outlined.CalendarToday, DailySummaryWorker.heading(weekly),
            modifier = Modifier.toggleable(value = setting.enabled, role = Role.Switch) { save(setting.copy(enabled = it)) },
            summary = if (weekly) "De lunes a domingo" else "Ingresos, gastos y saldo") {
            Switch(checked = setting.enabled, onCheckedChange = null)
        }
        if (setting.enabled) {
            SettingsDivider()
            SettingsLink(Icons.Outlined.AccessTime, if (weekly) "Cada domingo" else "Hora del aviso", setting.label) { editing = true }
        }
        SettingsDivider()
        SettingsLink(Icons.Outlined.Visibility, if (weekly) "Ver esta semana" else "Ver resumen de hoy", null) { preview = true }
    }
    if (editing) DisposableEffect(context) {
        val picker = TimePickerDialog(context, { _, hour, minute ->
            save(setting.copy(minute = hour * 60 + minute))
        }, setting.time.hour, setting.time.minute, android.text.format.DateFormat.is24HourFormat(context))
        picker.setOnDismissListener { editing = false }
        picker.show()
        onDispose { picker.dismiss() }
    }
    if (failed) Text("No pudimos guardar el horario. Vuelve a intentarlo.", color = MaterialTheme.colorScheme.error)
    if (preview) SummaryDialog(data, LocalDate.now(), weekly, onClose = { preview = false })
}

@Composable
internal fun SummaryDialog(data: FinanceState, day: LocalDate, weekly: Boolean, cutoffMinute: Int? = null, onClose: () -> Unit, onHistory: (() -> Unit)? = null) {
    val start = if (weekly) day.weekStart() else day
    val cutoff = cutoffMinute?.let { DailySchedule(true, it, weekly = true) }
    val totals = remember(data, start, day, cutoffMinute) {
        val now = ZonedDateTime.now()
        DailySummary.fromLedger(data, start, cutoff?.cutoff(day, now) ?: now, day)
    }
    AlertDialog(onDismissRequest = onClose,
        title = { Text(if (weekly) "Semana del ${DailySummaryWorker.rangeLabel(start, day)}" else "Resumen · ${day.format(DailySummaryWorker.dateFormat)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (cutoff != null) Text("Hasta las ${cutoff.label}", style = MaterialTheme.typography.labelMedium)
                if (totals.count == 0) Text("Sin ingresos ni gastos")
                SummaryLine("Ingresos", totals.income)
                SummaryLine("Gastos", totals.expenses)
                HorizontalDivider()
                SummaryLine(if (weekly) "Balance semanal" else "Balance del día", totals.net)
                totals.leadingCategory?.let {
                    Text("Mayor gasto por categoría", style = MaterialTheme.typography.labelMedium)
                    SummaryLine(it, totals.leadingAmount)
                }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("Saldo total", style = MaterialTheme.typography.labelLarge)
                        Text(Money.format(totals.total), style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        },
        confirmButton = {
            if (onHistory != null) TextButton(onClick = onHistory) { Text("Ver movimientos") }
            else TextButton(onClick = onClose) { Text("Cerrar") }
        },
        dismissButton = { if (onHistory != null) TextButton(onClick = onClose) { Text("Cerrar") } })
}

@Composable
private fun SummaryLine(label: String, cents: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        Text(Money.format(cents), style = MaterialTheme.typography.titleSmall)
    }
}
