package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

internal fun Long.decimalText() = toBigDecimal().movePointLeft(2).toPlainString()
internal fun CalendarEvent.timeText() = LocalTime.of(minute / 60, minute % 60).toString()

@Composable
private fun Options(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
internal fun EventEditor(data: FinanceState, before: Due?, seed: CalendarEvent,
    submit: suspend (CalendarChange) -> Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(seed.title) }
    var amount by rememberSaveable { mutableStateOf(if (seed.cents == 0L) "" else seed.cents.decimalText()) }
    var date by rememberSaveable { mutableLongStateOf(seed.day) }
    var minute by rememberSaveable { mutableIntStateOf(seed.minute) }
    var account by rememberSaveable { mutableLongStateOf(seed.account) }
    var category by rememberSaveable { mutableStateOf(seed.category) }
    var saving by rememberSaveable { mutableStateOf(seed.goalId != null) }
    var goalId by rememberSaveable { mutableStateOf(seed.goalId) }
    val goal = data.goals.find { it.id == goalId }
    var income by rememberSaveable { mutableStateOf(seed.income) }
    var notes by rememberSaveable { mutableStateOf(seed.notes) }
    var estimate by rememberSaveable { mutableStateOf(seed.estimate) }
    var priority by rememberSaveable { mutableIntStateOf(seed.priority) }
    var lead by rememberSaveable { mutableStateOf(seed.lead.takeIf { it >= 0 }?.toString().orEmpty()) }
    var partial by rememberSaveable { mutableStateOf(before?.left?.decimalText().orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<CalendarChange?>(null) }
    var series by remember { mutableStateOf(SeriesScope.ONE) }
    var repeatMode by rememberSaveable { mutableIntStateOf(if (seed.monthly && seed.interval == 1) 4 else if (seed.interval == 7) 2 else 0) }
    var custom by rememberSaveable { mutableStateOf("") }
    var lastDay by rememberSaveable { mutableStateOf(seed.lastDay) }
    val interval = if (repeatMode == 9) custom.toIntOrNull() ?: 0 else listOf(0,1,7,15,1,2,3,6,12)[repeatMode]
    val day = LocalDate.ofEpochDay(date)
    fun save(change: CalendarChange) {
        if (busy) return
        busy = true
        scope.launch {
            error = !submit(change)
            busy = false
            if (!error) close()
        }
    }
    Dialog({ if (!busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (before == null) "Nuevo evento" else "Detalle del evento", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge)
                    IconButton(close, enabled = !busy) { Icon(Icons.Outlined.Close, "Cerrar") }
                }
                if (error) Text("Revisa los datos o vuelve a abrir el evento.", color = MaterialTheme.colorScheme.error)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (before != null && before.left > 0) {
                        val matches = key(before, data.revision, data.events, data.transactions) {
                            produceState<List<com.grafito.finanzas.data.TransactionEntity>>(emptyList()) {
                                val zone = java.time.ZoneId.systemDefault()
                                val date = LocalDate.ofEpochDay(before.event.day)
                                val start = date.minusDays(14).atStartOfDay(zone).toInstant().toEpochMilli()
                                val end = date.plusDays(15).atStartOfDay(zone).toInstant().toEpochMilli() - 1
                                val rows = data.archive?.periodEntries(start, end) ?: data.transactions
                                value = before.matches(data.copy(transactions = rows))
                            }.value
                        }
                        matches.forEach { row ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("Posible coincidencia", style = MaterialTheme.typography.titleMedium)
                                    val dateLabel = java.time.Instant.ofEpochMilli(row.occurredAt).atZone(java.time.ZoneId.systemDefault())
                                        .toLocalDate().label("dd/MM")
                                    Text("$dateLabel · ${row.note} · ${Money.format(row.amountCents)}")
                                    Options {
                                        TextButton({ pending = CalendarChange(before, seed, payment = row.amountCents, match = row) }) {
                                            Text("Vincular")
                                        }
                                        TextButton({
                                            val ignored = (seed.rejected.split(',').filter { it.isNotEmpty() } + row.id.toString()).joinToString(",")
                                            save(CalendarChange(before, seed.copy(rejected = ignored)))
                                        }) { Text("Descartar") }
                                    }
                                }
                            }
                        }
                        Text("Pendiente · ${Money.format(before.left)}", style = MaterialTheme.typography.titleMedium)
                        PlanAmount("Importe a confirmar", partial) { partial = it }
                        val payment = Money.parse(partial)
                        Button({ pending = CalendarChange(before, seed, payment = payment) }, Modifier.fillMaxWidth(),
                            enabled = payment != null && payment <= before.left && !busy) {
                            Text(if (seed.goalId != null) "Confirmar aporte" else if (seed.income) "Registrar cobro" else "Registrar pago")
                        }
                        HorizontalDivider()
                    }
                    Options {
                        listOf("Gasto", "Ingreso").forEachIndexed { i, label ->
                            PlanChip(!saving && income == (i == 1), { income = i == 1; category = null; saving = false; goalId = null }, { Text(label) },
                                enabled = seed.links.isEmpty())
                        }
                        PlanChip(saving, { saving = true; income = false; category = null },
                            { Text("Meta") }, enabled = seed.links.isEmpty())
                        PlanChip(estimate, { estimate = !estimate }, { Text("Estimado") })
                    }
                    if (before == null) Options {
                        listOf("Sueldo", "Alquiler", "Agua", "Electricidad", "Internet", "Telefonía", "Netflix",
                            "Spotify", "Gimnasio", "Educación", "Seguros", "Préstamos", "Ahorro").forEach { template ->
                            PlanChip(name == template, {
                                name = template
                                saving = template == "Ahorro"
                                goalId = null
                                income = template == "Sueldo"
                                category = null
                                repeatMode = 4
                            }, { Text(template) })
                        }
                    }
                    PlanText("Concepto", name, Icons.Outlined.Edit) { name = it.take(64) }
                    PlanAmount("Importe previsto", amount) { amount = it }
                    Options {
                        OutlinedButton({
                            DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d).toEpochDay() },
                                day.year, day.monthValue - 1, day.dayOfMonth).show()
                        }) { Text(day.label("dd/MM/yyyy")) }
                        OutlinedButton({
                            TimePickerDialog(context, { _, h, m -> minute = h * 60 + m }, minute / 60, minute % 60, true).show()
                        }) { Text(LocalTime.of(minute / 60, minute % 60).toString()) }
                        TextButton({ date++ }) { Text("+1 día") }
                    }
                    if (before == null || (seed.parent == null && seed.links.isEmpty())) {
                        Text("Repetición")
                        Options {
                            listOf("Una vez", "Diaria", "Semanal", "Quincenal", "Mensual", "Bimestral",
                                "Trimestral", "Semestral", "Anual", "Personalizada").forEachIndexed { i, label ->
                                PlanChip(repeatMode == i, { repeatMode = i }, { Text(label) })
                            }
                        }
                        if (repeatMode == 9) {
                            OutlinedTextField(custom, { custom = it.filter(Char::isDigit).take(3) }, label = { Text("Cada cuántos días") })
                        }
                        if (repeatMode in 4..8) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(lastDay, { lastDay = it })
                                Text("Último día del mes")
                            }
                        }
                    }
                    if (seed.parent != null) {
                        Text("Aplicar cambios a")
                        Options {
                            listOf("Solo esta fecha", "Esta y siguientes", "Toda la serie").forEachIndexed { i, label ->
                                PlanChip(series.ordinal == i, { series = SeriesScope.entries[i] }, { Text(label) })
                            }
                        }
                    }
                    if (saving) {
                        Text("Selecciona una meta activa")
                        Options {
                            data.goals.filter { !it.paused && !it.archived && it.saved < it.target }.forEach { item ->
                                PlanChip(goalId == item.id, {
                                    goalId = item.id
                                    account = item.accountId
                                    name = "Ahorro · ${item.name}"
                                }, { Text(item.name) }, enabled = seed.links.isEmpty())
                            }
                        }
                        if (goal != null) Text("Faltan ${Money.format(goal.target - goal.saved)}")
                    } else {
                        Text("Cuenta")
                        Options {
                            data.accounts.forEach {
                                PlanChip(account == it.id, { account = it.id }, { Text(it.name) }, enabled = seed.links.isEmpty())
                            }
                        }
                        Text("Categoría")
                        Options {
                            PlanChip(category == null, { category = null }, { Text("Sin categoría") })
                            data.categories.filter { it.type == (if (income) EntryType.INCOME else EntryType.EXPENSE) }.forEach {
                                PlanChip(category == it.id, { category = it.id }, { Text(it.name) })
                            }
                        }
                    }
                    Text("Prioridad")
                    Options {
                        listOf("Baja", "Media", "Alta").forEachIndexed { i, label ->
                            PlanChip(priority == i, { priority = i }, { Text(label) })
                        }
                    }
                    PlanText("Notas", notes, Icons.Outlined.Description) { notes = it.take(160) }
                    OutlinedTextField(lead, { lead = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Avisar días antes · 0 el mismo día") })
                    Options {
                        listOf(-1, 0, 1, 3, 7).forEach { days ->
                            PlanChip((lead.toIntOrNull() ?: -1) == days,
                                { lead = if (days < 0) "" else days.toString() },
                                { Text(when (days) { -1 -> "Sin aviso"; 0 -> "El día"; 1 -> "1 día"; else -> "$days días" }) })
                        }
                    }
                    if (lead.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        val permission = androidx.activity.compose.rememberLauncherForActivityResult(
                            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
                        TextButton({ permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) { Text("Permitir avisos de Franca") }
                    }
                    if (before != null) {
                        Options {
                            TextButton({ save(CalendarChange(null, seed.copy(id = UUID.randomUUID().toString(),
                                parent = null, links = "", rejected = "", cancelled = false, day = date, slot = date))) }) { Text("Duplicar") }
                            TextButton({ pending = CalendarChange(before, seed.copy(cancelled = !seed.cancelled), series) }) {
                                Text(if (seed.cancelled) "Reactivar" else "Cancelar evento")
                            }
                            TextButton({ pending = CalendarChange(before, null, series) }) { Text("Eliminar") }
                        }
                    }
                }
                val value = Money.parse(amount)
                Button({
                    if (value != null) save(CalendarChange(before, seed.copy(title = name.trim(), day = date,
                        slot = if (before == null) date else seed.slot, minute = minute, cents = value, income = income,
                        goalId = goalId, interval = interval, monthly = repeatMode in 4..8, lastDay = lastDay && repeatMode in 4..8,
                        category = category, account = account, priority = priority, estimate = estimate,
                        notes = notes, lead = lead.toIntOrNull() ?: -1), series))
                }, Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = FrancaSize.action), enabled = !busy && name.isNotBlank() && value != null &&
                    (!saving || goal != null) && (repeatMode != 9 || interval in 1..365) && value >= (before?.paid ?: 0) && (lead.toIntOrNull() ?: -1) <= 365) { Text("Guardar evento") }
            }
        }
    }
    pending?.let { operation ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(seed.title) },
            text = { Text(if (operation.match != null) "¿Vincular el movimiento existente sin volver a registrarlo?" else operation.payment?.let { "¿Registrar ${Money.format(it)} en tu saldo ahora?" }
                ?: "¿Aplicar el cambio al calendario? Los movimientos registrados se conservan.") },
            confirmButton = { TextButton({ pending = null; save(operation) }) { Text("Confirmar") } },
            dismissButton = { TextButton({ pending = null }) { Text("Volver") } })
    }
}
