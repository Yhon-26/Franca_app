package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import com.grafito.finanzas.ui.components.MovementRow
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val spanish = Locale.forLanguageTag("es-PE")
internal fun LocalDate.label(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, spanish)).replaceFirstChar { it.titlecase(spanish) }
private fun Long.localDay() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
private val markers = mapOf(EntryType.INCOME to Color(0xFF009C70), EntryType.EXPENSE to Color(0xFFE24959),
    EntryType.TRANSFER to Color(0xFF397AFF), "Ahorro" to Color(0xFF177C95),
    "Pendiente" to Color(0xFFFF921D), "Estimado" to Color.Gray)

@Composable
internal fun Upcoming(data: FinanceState, today: LocalDate, open: (CalendarEvent?) -> Unit) {
    val list = remember(data.calendarEntries, data.transactions, data.events, data.goals, today) {
        if (data.events.isEmpty()) emptyList() else forecast(data, today, YearMonth.from(today)).next
    }
    val start = today.toEpochDay()
    val bills = list.filterNot { it.event.income }
    val next = list.firstOrNull { it.event.income && it.event.day >= start }
    Column(Modifier.padding(horizontal = FrancaSize.gutter), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Próximos pagos", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            FilledTonalButton({ open(null) }) { Text("Calendario financiero") }
        }
        if (bills.isNotEmpty() || next != null) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                (bills.take(3) + listOfNotNull(next)).forEach { due ->
                    val e = due.event
                    Row(Modifier.fillMaxWidth().clickable { open(e) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlanIcon(if (e.income) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, fontWeight = FontWeight.Bold)
                            val timing = when (val days = e.day - start) {
                                0L -> "Hoy"
                                1L -> "Mañana"
                                else -> if (days < 0) "Vencido hace ${-days} días" else "En $days días"
                            }
                            Text(if (e.income) "Próximo ingreso · $timing" else timing, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(Money.format(due.left), color = if (e.income) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
                HorizontalDivider()
                Text("Próximos 7 días · ${Money.format(bills.filter { it.event.day in start..start + 6 }.sumOf { it.left })}",
                    Modifier.padding(14.dp), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun ForecastPanel(data: FinanceState, month: YearMonth, today: LocalDate) {
    val result = remember(data.revision, data.events, data.transactions, data.goals, data.balances, month, today) {
        forecast(data, today, month)
    }
    val values = result.days.values.toList()
    var index by remember(result) { mutableIntStateOf(values.lastIndex) }
    val color = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 12.dp)) {
        Text("Disponible al ${month.atEndOfMonth().label("dd/MM")}", style = MaterialTheme.typography.titleMedium)
        Text(Money.format(values.last()), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = color)
        Text("Desde hoy · incluye importes estimados", style = MaterialTheme.typography.bodySmall)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text("${LocalDate.ofEpochDay(result.days.keys.elementAt(index)).label("d MMM")} · ${Money.format(values[index])}")
                Canvas(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(112.dp)) {
                    val low = minOf(values.min(), 0)
                    val high = maxOf(values.max(), 1)
                    fun point(i: Int, amount: Long) = androidx.compose.ui.geometry.Offset(
                        size.width * i / values.lastIndex.coerceAtLeast(1),
                        size.height * ((high.toDouble() - amount) / (high.toDouble() - low)).toFloat())
                    drawLine(color.copy(alpha = .4f), point(0,0), point(values.lastIndex,0), 1.dp.toPx())
                    for (i in 1..values.lastIndex) drawLine(color, point(i - 1, values[i - 1]), point(i, values[i]), 3.dp.toPx())
                    drawCircle(color, 5.dp.toPx(), point(index, values[index]))
                }
                if (values.size > 1) Slider(index.toFloat(), { index = kotlin.math.round(it).toInt() },
                    valueRange = 0f..values.lastIndex.toFloat(), steps = values.size - 2)
            }
        }
        listOf("Saldo actual" to data.balances.values.sum(), "En metas" to data.goals.sumOf { it.reserved },
            "Pagos vencidos" to result.overdue, "Ingresos previstos" to result.income,
            "Pagos previstos" to result.spending, "Parte estimada del balance" to result.uncertain,
            "Margen mínimo previsto" to values.min().coerceAtLeast(0)).forEach { (title, amount) ->
            Row {
                Text(title, Modifier.weight(1f))
                Text(Money.format(amount), fontWeight = FontWeight.Bold)
            }
        }
        result.risk?.let { Text("Riesgo de saldo negativo el ${LocalDate.ofEpochDay(it).label("dd/MM/yyyy")}",
            color = MaterialTheme.colorScheme.error) }
        Text("Los cobros vencidos se excluyen hasta que los recibas o reprogrames.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun FinancialCalendar(data: FinanceState, submit: suspend (CalendarChange) -> Boolean, request: android.content.Intent?, clearRequest: () -> Unit, onAdd: (Long) -> Unit, onSelect: (TransactionEntity) -> Unit, close: () -> Unit) {
    val today = LocalDate.now()
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) { UserPreferences(context) }
    val enabled by preferences.insightsEnabled.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    var insights by rememberSaveable { mutableStateOf(false) }
    var epoch by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val day = LocalDate.ofEpochDay(epoch)
    val month = YearMonth.from(day)
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Due?>(null) }
    var reply by remember { mutableStateOf<CalendarReply?>(null) }
    var draft by remember { mutableStateOf<CalendarEvent?>(null) }
    val linked = data.calendarEntries ?: data.transactions
    val ledger = remember(linked) { linked.associateBy { it.id } }
    val markerLabels = listOf("Ingreso", "Gasto", "Transferencia", "Ahorro", "Pendiente", "Estimado")
    val planned = remember(data.events, ledger, month, data.goals) {
        occurrences(data.events, ledger, month.atDay(1).minusDays(7).toEpochDay(),
            month.atEndOfMonth().plusDays(7).toEpochDay(), data.goals).groupBy { LocalDate.ofEpochDay(it.event.day) }
    }
    LaunchedEffect(request) {
        if (request != null) {
            val date = request.getLongExtra("date", today.toEpochDay())
            if (date in 0..365241L) {
                epoch = date
                val found = occurrences(data.events, ledger, date, date, data.goals).find { it.event.id == request.getStringExtra("target") }
                if (found != null) {
                    editing = found
                    draft = if (request.getStringExtra("mode") == "postpone")
                        found.event.copy(day = maxOf(date, today.toEpochDay()) + 1) else found.event
                }
            }
            clearRequest()
        }
    }
    val zone = ZoneId.systemDefault()
    val visible = if (data.archive == null) data.transactions else key(month, zone, data.revision) {
        produceState<List<TransactionEntity>?>(null) {
            val start = month.atDay(1).minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = month.atEndOfMonth().plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            value = data.archive.periodEntries(start, end)
        }.value
    }
    if (visible == null) {
        Dialog(close) { CircularProgressIndicator() }
        return
    }
    val entries = remember(visible, zone) { visible.groupBy { it.occurredAt.localDay() } }
    val savings = remember(data.goals) {
        data.goals.flatMap { goal -> goal.history.map { it.at.localDay() to (goal.name to it.cents) } }
            .groupBy({ it.first }, { it.second })
    }
    val totals = remember(visible, month, zone) {
        FinanceMath.monthlyTotals(visible, FinanceMath.monthRange(month, ZoneId.systemDefault()))
    }
    val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    fun move(step: Long) {
        epoch = (if (mode == 1) day.plusWeeks(step) else day.plusMonths(step)).toEpochDay()
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = FrancaSize.gap)) {
                val tools: @Composable RowScope.() -> Unit = {
                    ManualVoiceButton(true, false, {}, "Programa el alquiler de 900 soles cada mes",
                        "Dictar evento o consulta", "Indica un evento o pregunta por tus pagos.") { phrase ->
                        val answer = calendarPhrase(phrase, data, today)
                        if (answer?.draft != null && answer.draft.cents > 0) {
                            editing = answer.editing
                            draft = answer.draft
                        } else reply = answer
                        answer != null
                    }
                    IconButton({ insights = !insights }) { Icon(Icons.Outlined.Lightbulb, "Sugerencias") }
                    TextButton({ epoch = today.toEpochDay(); insights = false }) { Text("Hoy") }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stacked = maxWidth < 332.dp || LocalDensity.current.fontScale > 1.1f
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Calendario", Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.headlineSmall)
                            if (!stacked) tools()
                            IconButton(close) { Icon(Icons.Outlined.Close, "Cerrar calendario") }
                        }
                        if (stacked) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically, content = tools)
                    }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Mes", "Semana", "Agenda", "Saldo").forEachIndexed { i, label ->
                        PlanChip(mode == i && !insights, { mode = i; insights = false }, { Text(label) })
                    }
                }
                LazyColumn(Modifier.weight(1f).pointerInput(day, mode) {
                    var offset = 0f
                    detectHorizontalDragGestures(onDragStart = { offset = 0f }, onDragEnd = {
                        if (kotlin.math.abs(offset) > 64.dp.toPx()) move(if (offset < 0) 1 else -1)
                    }) { _, delta -> offset += delta }
                }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ move(-1) }) { Icon(Icons.Outlined.ChevronLeft, "Anterior") }
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                AnimatedContent(day.label("MMMM yyyy"), label = "Mes") { Text(it, style = MaterialTheme.typography.titleLarge) }
                            }
                            IconButton({ move(1) }) { Icon(Icons.Outlined.ChevronRight, "Siguiente") }
                        }
                        PlanSummary("Ingresos · ${Money.format(totals.income)}", "Gastos · ${Money.format(totals.expenses)}", compact = true)
                    }
                    if (insights) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Sugerencias", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Switch(enabled, { scope.launch { preferences.setInsights(it) } })
                            }
                            if (enabled) {
                                val tips by produceState<List<Insight>>(emptyList(), data, today) {
                                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                        val since = today.minusMonths(6).atStartOfDay(zone).toInstant().toEpochMilli()
                                        val rows = data.archive?.periodEntries(since, Long.MAX_VALUE) ?: data.transactions
                                        calendarInsights(data.copy(transactions = rows), today)
                                    }
                                }
                                tips.take(20).forEach { tip ->
                                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Column(Modifier.padding(12.dp)) {
                                            Text(tip.text)
                                            tip.suggestion?.let { event ->
                                                TextButton({ editing = null; draft = event }) { Text("Revisar propuesta") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        return@LazyColumn
                    }
                    if (mode == 3) {
                        item {
                            if (month < YearMonth.from(today)) Text("Selecciona el mes actual o uno futuro.")
                            else ForecastPanel(data, month, today)
                        }
                        return@LazyColumn
                    }
                    if (mode != 2) item {
                        val first = if (mode == 1) day else month.atDay(1)
                        val monday = first.minusDays(first.dayOfWeek.value - 1L)
                        val rows = if (mode == 1) 1 else (first.dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val cell = maxOf(FrancaSize.touch, 36.dp * LocalDensity.current.fontScale)
                            val gridWidth = maxOf(maxWidth, cell * 7)
                            val gridScroll = rememberScrollState()
                            val overflow = with(LocalDensity.current) { (gridWidth - maxWidth).roundToPx() }
                            LaunchedEffect(day.dayOfWeek, gridWidth, maxWidth) {
                                gridScroll.scrollTo(overflow * (day.dayOfWeek.value - 1) / 6)
                            }
                            Column(Modifier.horizontalScroll(gridScroll).width(gridWidth)) {
                                Row {
                                    listOf("Lu","Ma","Mi","Ju","Vi","Sá","Do").forEach {
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it, style = MaterialTheme.typography.labelMedium) }
                                    }
                                }
                                repeat(rows) { week ->
                                    Row {
                                        repeat(7) { index ->
                                            val date = monday.plusDays(week * 7L + index)
                                            val types = entries[date].orEmpty().map { it.type }.toMutableSet()
                                            if (date in savings) types.add("Ahorro")
                                            planned[date]?.filter { it.left > 0 }?.forEach {
                                                types.add(if (it.event.goalId != null) "Ahorro" else if (it.event.estimate) "Estimado" else "Pendiente")
                                            }
                                            val descriptions = types.map { markerLabels[markers.keys.indexOf(it)] }
                                            val selected = date == day
                                            val palette = MaterialTheme.colorScheme
                                            val ink = when {
                                                selected -> palette.onPrimary
                                                YearMonth.from(date) != month -> palette.onSurfaceVariant
                                                else -> palette.onSurface
                                            }
                                            Column(Modifier.weight(1f).heightIn(min = cell).selectable(selected, role = Role.RadioButton) { epoch = date.toEpochDay() }
                                                .semantics { contentDescription = date.label("d MMMM yyyy") + " " + descriptions.joinToString() },
                                                horizontalAlignment = Alignment.CenterHorizontally) {
                                                Box(Modifier.size(cell - 12.dp).background(if (selected) palette.primary else Color.Transparent, CircleShape)
                                                    .then(if (date == today) Modifier.border(1.dp, palette.primary, CircleShape) else Modifier),
                                                    contentAlignment = Alignment.Center) { Text(date.dayOfMonth.toString(), color = ink) }
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    types.forEach { Box(Modifier.size(5.dp).background(markers.getValue(it), CircleShape)) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (mode != 2) item {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            markerLabels.forEachIndexed { i, label ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).background(markers.values.elementAt(i), CircleShape))
                                    Text(label, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    val days = if (mode == 2) (1..month.lengthOfMonth()).map(month::atDay)
                        .filter { it in entries || it in savings || it in planned || it == day } else listOf(day)
                    days.forEach { date ->
                        item { Text(date.label("EEEE d 'de' MMMM"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                        items(planned[date].orEmpty()) { due ->
                            val event = due.event
                            RegisterRow(event.title, if (event.income) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                                true, value = Money.format(event.cents),
                                description = "${event.timeText()} · ${due.status(today.toEpochDay())}") {
                                editing = due
                                draft = event
                            }
                            if (due.paid > 0) Text("Restante · ${Money.format(due.left)}")
                        }
                        items(entries[date].orEmpty(), key = { it.id }) { entry ->
                            MovementRow(entry, categories[entry.categoryId], accounts, date.label("dd/MM")) { onSelect(entry) }
                        }
                        items(savings[date].orEmpty()) { (name, amount) -> Text("Ahorro · $name   ${Money.format(amount)}") }
                        if (date !in entries && date !in savings && date !in planned) item { Text("Sin movimientos", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (day <= today) OutlinedButton({ onAdd(epoch) }, Modifier.weight(1f)) { Text("Registrar el ${day.label("dd/MM")}") }
                    Button({
                        editing = null
                        draft = CalendarEvent(title = "", day = epoch, cents = 0, account = data.defaultAccountId ?: data.accounts.first().id)
                    }, Modifier.weight(1f)) { Text("Programar") }
                }
                reply?.let { answer ->
                    AlertDialog(onDismissRequest = { reply = null }, title = { Text("Franca Voz") },
                        text = { Text(answer.message) },
                        confirmButton = { TextButton({
                            editing = null
                            draft = answer.draft
                            reply = null
                        }) { Text(if (answer.draft != null) "Completar" else "Cerrar") } },
                        dismissButton = {
                            answer.draft?.let { event ->
                                ManualVoiceButton(true, false, {}, "Cincuenta soles", "Dictar importe", "Indica solo el importe.") {
                                    val cents = ManualVoice.savingsAmount(it)
                                    if (cents != null) {
                                        editing = null
                                        draft = event.copy(cents = cents)
                                        reply = null
                                    }
                                    cents != null
                                }
                            }
                        })
                }
                draft?.let { EventEditor(data, editing, it, submit) { draft = null } }
            }
        }
    }
}
