package com.grafito.finanzas.ui.screens

import android.app.NotificationManager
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
import com.grafito.finanzas.model.FinanceState
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
internal fun DailySummarySettings(data: FinanceState) {
    val context = LocalContext.current
    val app = context.applicationContext
    val prefs = remember(app) { UserPreferences(app) }
    val flow = remember(prefs) { prefs.dailySummary.catch { if (it is IOException) emit(DailySchedule(false, 1200)) else throw it } }
    val schedule by flow.collectAsStateWithLifecycle(initialValue = null)
    val setting = schedule ?: return
    val scope = rememberCoroutineScope()
    var preview by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun save(value: DailySchedule) {
        scope.launch {
            try {
                prefs.setDailySummary(value)
                failed = false
            } catch (_: IOException) {
                failed = true
            }
        }
    }
    SettingsRows {
        SettingsRow(Icons.Outlined.CalendarToday, "Resumen diario",
            modifier = Modifier.toggleable(value = setting.enabled, role = Role.Switch) { save(setting.copy(enabled = it)) },
            summary = "Ingresos, gastos y saldo") {
            Switch(checked = setting.enabled, onCheckedChange = null)
        }
        if (setting.enabled) {
            SettingsDivider()
            SettingsLink(Icons.Outlined.AccessTime, "Hora del aviso", setting.label) { editing = true }
        }
        SettingsDivider()
        SettingsLink(Icons.Outlined.Visibility, "Ver resumen de hoy", null) { preview = true }
    }
    if (editing) DisposableEffect(context) {
        val picker = TimePickerDialog(context, { _, hour, minute ->
            save(setting.copy(minute = hour * 60 + minute))
        }, setting.time.hour, setting.time.minute, android.text.format.DateFormat.is24HourFormat(context))
        picker.setOnDismissListener { editing = false }
        picker.show()
        onDispose { picker.dismiss() }
    }
    val manager = app.getSystemService(NotificationManager::class.java)
    if (setting.enabled && (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(DailySummaryWorker.TAG)?.importance == NotificationManager.IMPORTANCE_NONE)) {
        Text("Activa el resumen en Permisos de avisos.", style = MaterialTheme.typography.bodySmall)
    }
    if (failed) Text("No se pudo guardar el horario.", color = MaterialTheme.colorScheme.error)
    if (preview) DailySummaryDialog(data, LocalDate.now(), onClose = { preview = false })
}

@Composable
internal fun DailySummaryDialog(data: FinanceState, day: LocalDate, onClose: () -> Unit, onHistory: (() -> Unit)? = null) {
    val totals = remember(data, day) { DailySummary.fromLedger(data, day, ZonedDateTime.now()) }
    AlertDialog(onDismissRequest = onClose,
        title = { Text("Resumen · ${day.format(DailySummaryWorker.dateFormat)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (totals.count == 0) Text("Sin ingresos ni gastos")
                SummaryLine("Ingresos", totals.income)
                SummaryLine("Gastos", totals.expenses)
                HorizontalDivider()
                SummaryLine("Balance del día", totals.net)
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
