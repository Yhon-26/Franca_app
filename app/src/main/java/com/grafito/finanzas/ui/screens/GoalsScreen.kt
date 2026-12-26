package com.grafito.finanzas.ui.screens

import android.app.DatePickerDialog
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val templates = listOf("🎯" to "Personalizada", "✈️" to "Viaje", "🛟" to "Emergencias",
    "💻" to "Tecnología", "🎓" to "Estudios", "🏠" to "Vivienda", "🚗" to "Vehículo")
// Stored symbols remain compatible with existing savings and backups.
internal fun goalIcon(symbol: String) = when (symbol) {
    "✈️" -> Icons.Outlined.Flight
    "🛟" -> Icons.Outlined.HealthAndSafety
    "💻" -> Icons.Outlined.Laptop
    "🎓" -> Icons.Outlined.School
    "🏠" -> Icons.Outlined.Home
    "🚗" -> Icons.Outlined.DirectionsCar
    else -> Icons.Outlined.Savings
}
private val colors = listOf(Color(0xFF246BFF), Color(0xFF009B79), Color(0xFF9759E5), Color(0xFFE98221))
private val priorities = listOf("Baja", "Media", "Alta")
private fun Long.dateLabel() = LocalDate.ofEpochDay(this).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
private fun Long.inputAmount() = toBigDecimal().movePointLeft(2).toPlainString()

@Composable
internal fun GoalHighlights(data: FinanceState, open: (String?) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Metas de ahorro", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            FilledTonalButton({ open(if (data.goals.isEmpty()) "new" else null) }) { Text(if (data.goals.isEmpty()) "Crear meta" else "Ver todas") }
        }
        data.goals.filter { it.featured && !it.archived }.forEach { goal ->
            GoalCard(goal) { open(goal.id) }
        }
    }
}

@Composable
private fun GoalCard(goal: Goal, open: () -> Unit) {
    val progress by animateFloatAsState(goal.saved.toFloat() / goal.target, label = "Avance")
    val days = goal.deadline?.minus(LocalDate.now().toEpochDay())
    val status = when {
        goal.archived -> "Archivada"
        goal.saved == goal.target -> "¡Meta cumplida!"
        goal.paused -> "En pausa"
        days == null -> "Sin fecha límite"
        days < 0 -> "Plazo vencido"
        days == 0L -> "Vence hoy"
        else -> "Quedan $days días"
    }
    Card(onClick = open, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanIcon(goalIcon(goal.icon))
                Spacer(Modifier.width(10.dp))
                Text(goal.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text("${goal.saved * 100 / goal.target} %", fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp),
                color = colors[goal.color], drawStopIndicator = {})
            Text("${Money.format(goal.saved)} de ${Money.format(goal.target)}", style = MaterialTheme.typography.titleMedium)
            Text(if (goal.saved == goal.target) status else "$status · Faltan ${Money.format(goal.target - goal.saved)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private enum class Page { LIST, EDIT, DETAIL, ENTRY }

@Composable
internal fun GoalsDialog(data: FinanceState, budget: SmartBudget?, initial: String,
    change: suspend (Goal?, Goal?) -> String?, close: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(initial) }
    var page by rememberSaveable { mutableStateOf(when (initial) {
        "" -> Page.LIST
        "new" -> Page.EDIT
        else -> Page.DETAIL
    }) }
    var index by rememberSaveable { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var milestone by remember { mutableIntStateOf(0) }
    val goal = data.goals.find { it.id == selected }
    var achieved by remember { mutableStateOf<Goal?>(null) }
    val scope = rememberCoroutineScope()
    fun back() {
        if (busy) return
        error = null
        when (page) {
            Page.LIST -> close()
            Page.EDIT, Page.ENTRY -> page = if (goal == null) Page.LIST else Page.DETAIL
            Page.DETAIL -> page = Page.LIST
        }
    }
    fun save(old: Goal?, next: Goal?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                error = change(old, next)
                if (error == null) {
                    selected = next?.id.orEmpty()
                    page = if (next == null || next.archived) Page.LIST else Page.DETAIL
                    if (next != null && next.saved > (old?.saved ?: 0)) {
                        achieved = next
                        milestone = listOf(100, 75, 50, 25).firstOrNull {
                            next.saved * 100 >= next.target * it && (old?.saved ?: 0) * 100 < next.target * it
                        } ?: 0
                    }
                }
            } finally { busy = false }
        }
    }
    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val title = when (page) {
                        Page.LIST -> "Metas de ahorro"
                        Page.EDIT -> if (goal == null) "Nueva meta" else "Editar meta"
                        Page.DETAIL -> "Mi ahorro"
                        Page.ENTRY -> if (index < 0) "Nuevo aporte" else "Corregir registro"
                    }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    IconButton(::back) { Icon(Icons.Outlined.Close, "Cerrar") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                key(page, selected) {
                    val body = if (page == Page.EDIT) Modifier else Modifier.verticalScroll(rememberScrollState())
                    Column(Modifier.weight(1f).then(body).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (page) {
                            Page.LIST -> {
                                PlanSummary("Disponible · ${Money.format(data.available)}",
                                    "Reservado · ${Money.format(data.goals.sumOf { it.reserved })}")
                                Button({
                                    selected = ""
                                    page = Page.EDIT
                                }, Modifier.fillMaxWidth()) { Text("Nueva meta") }
                                data.goals.forEach { item ->
                                    GoalCard(item) {
                                        selected = item.id
                                        page = Page.DETAIL
                                    }
                                }
                            }
                            Page.EDIT -> GoalEditor(data, goal) { save(goal, it) }
                            Page.DETAIL -> if (goal != null) {
                                GoalDetail(goal, data, budget, { page = Page.EDIT }, {
                                    index = it
                                    page = Page.ENTRY
                                }) { save(goal, it) }
                            }
                            Page.ENTRY -> if (goal != null) ContributionEditor(goal, index) { save(goal, it) }
                        }
                    }
                }
            }
        }
    }
    if (milestone > 0) AlertDialog(onDismissRequest = { milestone = 0 },
        title = { Text(if (milestone == 100) "¡Meta cumplida!" else "¡Llegaste al $milestone %!") },
        text = { Text("${achieved?.name.orEmpty()} · ${Money.format(achieved?.saved ?: 0)} ahorrados") },
        confirmButton = { TextButton({ milestone = 0 }) { Text("Continuar") } })
}

@Composable
private fun ColumnScope.GoalEditor(data: FinanceState, goal: Goal?, save: (Goal) -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(goal?.name.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(goal?.target?.inputAmount().orEmpty()) }
    var start by rememberSaveable { mutableStateOf("") }
    var icon by rememberSaveable { mutableStateOf(goal?.icon ?: "🎯") }
    var color by rememberSaveable { mutableIntStateOf(goal?.color ?: 0) }
    var priority by rememberSaveable { mutableIntStateOf(goal?.priority ?: 1) }
    var account by rememberSaveable { mutableStateOf(goal?.accountId ?: data.defaultAccountId) }
    var deadline by rememberSaveable { mutableStateOf(goal?.deadline) }
    var featured by rememberSaveable { mutableStateOf(goal?.featured ?: true) }
    var reminder by rememberSaveable { mutableStateOf(goal?.reminder ?: false) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            templates.forEach { (symbol, label) ->
                PlanChip(icon == symbol, {
                    if (name.isBlank() || templates.any { it.second == name }) name = if (symbol == "🎯") "" else label
                    icon = symbol
                }, { Text(label) }, leadingIcon = { Icon(goalIcon(symbol), null, Modifier.size(18.dp)) })
            }
        }
        PlanText("Nombre", name, Icons.Outlined.Edit) { name = it.take(40) }
        PlanAmount("Objetivo", target) { target = it }
        if (goal == null) PlanAmount("Ahorro inicial (opcional)", start, optional = true) { start = it }
        Text("Cuenta de origen")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            data.accounts.forEach {
                PlanChip(account == it.id, { account = it.id }, { Text(it.name) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({
                val day = deadline?.let(LocalDate::ofEpochDay) ?: LocalDate.now()
                DatePickerDialog(context, { _, y, m, d -> deadline = LocalDate.of(y, m + 1, d).toEpochDay() },
                    day.year, day.monthValue - 1, day.dayOfMonth).apply {
                    datePicker.minDate = System.currentTimeMillis()
                    show()
                }
            }) { Text(deadline?.dateLabel() ?: "Añadir fecha límite") }
            if (deadline != null) TextButton({ deadline = null }) { Text("Quitar") }
        }
        Text("Prioridad")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            priorities.forEachIndexed { i, label -> PlanChip(priority == i, { priority = i }, { Text(label) }) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Azul", "Verde", "Violeta", "Ámbar").forEachIndexed { i, label ->
                PlanChip(color == i, { color = i }, { Text(label) },
                    leadingIcon = { Box(Modifier.size(14.dp).background(colors[i], androidx.compose.foundation.shape.CircleShape)) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Destacar en Inicio", Modifier.weight(1f))
            Switch(featured, { featured = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recordar en el resumen diario si está activo", Modifier.weight(1f))
            Switch(reminder, { reminder = it })
        }
    }
    val amount = Money.parse(target)
    val initial = if (start.isBlank() || start.matches(Regex("0([.,]0{1,2})?"))) 0L else Money.parse(start)
    val id = account
    Button({
        if (id != null && amount != null && initial != null) {
            val base = goal ?: Goal(accountId = id, name = name, target = amount,
                history = if (initial > 0) listOf(Contribution(initial)) else emptyList())
            save(base.copy(name = name.trim(), accountId = id, target = amount, icon = icon,
                color = color, priority = priority, deadline = deadline, featured = featured, reminder = reminder))
        }
    }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = name.isNotBlank() && id != null && amount != null && initial != null &&
        amount >= (goal?.saved ?: initial)) { Text("Guardar meta") }
}

@Composable
private fun GoalDetail(goal: Goal, data: FinanceState, budget: SmartBudget?, edit: () -> Unit,
    entry: (Int) -> Unit, save: (Goal?) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    GoalCard(goal) { if (!goal.archived) edit() }
    Text("${data.accounts.find { it.id == goal.accountId }?.name} · Prioridad ${priorities[goal.priority]}")
    if (!goal.archived) {
        if (!goal.paused) {
            Button({ entry(-1) }, Modifier.fillMaxWidth()) { Text("Aportar o retirar") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(edit) { Text("Editar") }
            if (goal.saved == goal.target) {
                TextButton({ save(goal.copy(archived = true)) }) { Text("Archivar y liberar reserva") }
            } else {
                TextButton({ save(goal.copy(paused = !goal.paused)) }) { Text(if (goal.paused) "Reactivar" else "Pausar") }
            }
            TextButton({ confirm = true }) { Text("Eliminar") }
        }
        if (!goal.paused && goal.saved < goal.target) SavingsPlan(goal, data, budget)
    } else {
        TextButton({ confirm = true }) { Text("Eliminar") }
    }
    Text("Historial", style = MaterialTheme.typography.titleMedium)
    val dates = goal.history.map { java.time.Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate() }
    Text("Días con aportes · ${dates.filterIndexed { i, _ -> goal.history[i].cents > 0 }.distinct().size}")
    goal.history.indices.reversed().forEach { i ->
        TextButton({ entry(i) }, enabled = !goal.archived && !goal.paused) {
            Text("${dates[i].toEpochDay().dateLabel()}   ·   ${Money.format(goal.history[i].cents)}")
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("¿Eliminar la meta y su historial?") },
        text = { Text("Se liberará la reserva de ${Money.format(goal.reserved)}.") },
        confirmButton = { TextButton({ confirm = false; save(null) }) { Text("Eliminar meta") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
}

@Composable
private fun ContributionEditor(goal: Goal, index: Int, save: (Goal) -> Unit) {
    val old = goal.history.getOrNull(index)
    var amount by rememberSaveable { mutableStateOf(old?.cents?.let { kotlin.math.abs(it).inputAmount() }.orEmpty()) }
    var withdraw by rememberSaveable { mutableStateOf((old?.cents ?: 0) < 0) }
    var confirm by remember { mutableStateOf(false) }
    Text("${goal.name} · ${Money.format(goal.saved)}")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanChip(!withdraw, { withdraw = false }, { Text("Aportar") })
        PlanChip(withdraw, { withdraw = true }, { Text("Retirar") })
    }
    PlanAmount("Importe", amount) { amount = it }
    Row(verticalAlignment = Alignment.CenterVertically) {
        listOf(10, 50, 100).forEach { TextButton({ amount = it.toString() }) { Text("S/ $it") } }
        ManualVoiceButton(true, false, {}) { phrase ->
            val cents = ManualVoice.savingsAmount(phrase)
            if (cents != null) amount = cents.inputAmount()
            cents != null
        }
    }
    val cents = Money.parse(amount)
    val delta = if (withdraw) -(cents ?: 0) else cents ?: 0
    val result = goal.saved - (old?.cents ?: 0) + delta
    Text("Reserva resultante · ${Money.format(result)}")
    if (result !in 0..goal.target) Text("El importe supera la reserva o el objetivo.", color = MaterialTheme.colorScheme.error)
    Button({
        val history = goal.history.toMutableList()
        if (old == null) history.add(Contribution(delta)) else history[index] = old.copy(cents = delta)
        save(goal.copy(history = history))
    }, Modifier.fillMaxWidth(), enabled = cents != null && result in 0..goal.target) { Text("Confirmar importe") }
    if (old != null) TextButton({ confirm = true }) { Text("Eliminar registro") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("¿Eliminar este registro?") },
        confirmButton = { TextButton({
            confirm = false
            save(goal.copy(history = goal.history.filterIndexed { i, _ -> i != index }))
        }) { Text("Sí, eliminar") } })
}

@Composable
private fun SavingsPlan(goal: Goal, data: FinanceState, budget: SmartBudget?) {
    val today = LocalDate.now().toEpochDay()
    val remaining = goal.target - goal.saved
    val days = goal.deadline?.minus(today)
    val age = today - goal.created + 1
    val active = data.goals.filter { !it.paused && !it.archived && it.saved < it.target }
    val free = (data.balances[goal.accountId] ?: 0) - data.goals.filter { it.accountId == goal.accountId }.sumOf { it.reserved }
    val monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val deposited = remember(data.goals, monthStart) {
        data.goals.sumOf { item -> item.history.filter { it.at >= monthStart }.sumOf { it.cents } }.coerceAtLeast(0)
    }
    val margin = (data.homeIncome - data.homeExpenses - deposited - (budget?.remaining ?: 0))
        .coerceIn(0, data.available.coerceAtLeast(0))
    val weight = active.sumOf { it.priority + 1 }.coerceAtLeast(1)
    val accountWeight = active.filter { it.accountId == goal.accountId }.sumOf { it.priority + 1 }.coerceAtLeast(1)
    val perUnit = minOf(free.coerceAtLeast(0) / accountWeight, margin / weight)
    val share = minOf(remaining, perUnit * (goal.priority + 1))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Plan de ahorro", style = MaterialTheme.typography.titleMedium)
            if (days != null && days >= 0) {
                fun rate(period: Int) = Money.format((remaining * minOf(period.toLong(), days + 1) + days) / (days + 1))
                Text("${rate(1)} al día · ${rate(7)} por semana")
                Text("${rate(30)} cada 30 días")
            }
            if (goal.saved > 0 && age > 1) {
                val duration = (remaining * age + goal.saved - 1) / goal.saved
                if (duration < 365000) Text("Al ritmo actual · ${(today + duration).dateLabel()}")
                if (days != null && duration > days) Text("Vas por detrás del plazo previsto.")
            } else Text("La proyección necesita al menos dos días y un saldo positivo.")
            Text("Aporte sugerido · ${Money.format(share)}", fontWeight = FontWeight.Bold)
            Text("Según el balance del mes, el presupuesto pendiente, la prioridad y el saldo libre.",
                style = MaterialTheme.typography.bodySmall)
            val maximum = minOf(free, remaining)
            if (maximum > 0) {
                var fraction by remember(maximum) { mutableFloatStateOf(0f) }
                val extra = (fraction.toDouble() * maximum).toLong()
                Text("Simular aporte · ${Money.format(extra)}")
                Slider(fraction, { fraction = it })
                Text("Te faltarían ${Money.format(remaining - extra)}")
            }
        }
    }
}
