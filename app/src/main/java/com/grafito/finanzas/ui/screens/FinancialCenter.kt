package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.model.*
import com.grafito.finanzas.ui.components.*
import com.grafito.finanzas.ui.theme.francaBrand
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.*

private val shortDate = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-PE"))
private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("es-PE"))

@Composable
internal fun FinancialCenter(data: FinanceState, budget: SmartBudget?, close: () -> Unit) {
    val today = LocalDate.now()
    val limit = budget?.takeIf { it.today == today }?.limit
    val insights by key(data.revision, data.transactions, data.goals, data.categories, data.events, today, limit) {
        produceState<FinancialInsights?>(null) {
            value = withContext(Dispatchers.Default) {
                val zone = java.time.ZoneId.systemDefault()
                val start = today.withDayOfMonth(1).minusMonths(3).atStartOfDay(zone).toInstant().toEpochMilli()
                val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
                val rows = data.archive?.periodEntries(start, end) ?: data.transactions
                financialInsights(data.copy(transactions = rows), limit, today, zone)
            }
        }
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.safeDrawingPadding().padding(vertical = 8.dp)) {
                RegisterHeader("Inteligencia financiera", "Cerrar centro", close)
                val info = insights
                if (info == null) FrancaSkeleton(SkeletonLayout.SUMMARY)
                else CenterList(info, data)
            }
        }
    }
}

@Composable
private fun CenterList(info: FinancialInsights, data: FinanceState) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val month = info.today.format(monthName)
    val prior = info.today.minusMonths(1).format(monthName)
    var percent by rememberSaveable { mutableIntStateOf(25) }
    val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val dates = remember { DateTimeFormatter.ofPattern("dd/MM/yy").withZone(ZoneId.systemDefault()) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    fun toggle(id: String) {
        expanded = if (expanded == id) null else id
    }
    val evidence = when (expanded) {
        "small" -> info.small
        "total" -> info.expenses
        else -> info.changes.find { "change-" + it.category.id == expanded }?.rows
            ?: info.payments.find { "payment-" + it.rows.first().id == expanded }?.rows
    }
    if (evidence != null) {
        androidx.activity.compose.BackHandler { expanded = null }
        Column(Modifier.fillMaxSize()) {
            TextButton({ expanded = null }, Modifier.padding(horizontal = 12.dp)) {
                Text("Volver al resumen")
            }
            Text("Movimientos · " + evidence.size, Modifier.padding(horizontal = FrancaSize.gutter), style = type.titleMedium)
            LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)) {
                items(evidence, key = { it.id }) { entry ->
                    var detail by remember { mutableStateOf(false) }
                    val instant = Instant.ofEpochMilli(entry.occurredAt)
                    MovementRow(entry, categories[entry.categoryId], accounts, dates.format(instant), showCategory = true) {
                        detail = !detail
                    }
                    AnimatedVisibility(detail) {
                        Text(listOfNotNull(entry.note.ifBlank { null }, categories[entry.categoryId]?.name,
                            accounts[entry.accountId]?.name, dates.format(instant)).joinToString(" · "),
                            Modifier.padding(10.dp), style = type.bodyMedium)
                    }
                }
            }
        }
        return
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("overview") { Overview(info) { toggle("total") } }
        if (info.expenses.isEmpty() && info.payments.isEmpty() && info.advances.isEmpty()) {
            item {
                InsightBlock(Icons.Outlined.Insights, "Aún no hay datos de este mes", "", colors.primary) {
                    Text("Registra un gasto o un aporte para ver cómo cambia tu mes.")
                }
            }
        }
        if (info.changes.isNotEmpty()) {
            item { SectionHeading("Cambios por categoría", "Del 1 al ${info.comparableDays} de $month y $prior") }
            items(info.changes, key = { "change-" + it.category.id }) { change ->
                val rising = change.difference > 0
                val pct = if (change.percent == 0L) "<1" else change.percent.toString()
                InsightBlock(categoryIcon(change.category), change.category.name,
                    (if (rising) "Subió " else "Bajó ") + "$pct %",
                    if (rising) colors.error else colors.tertiary) {
                    Text(Money.format(abs(change.difference)) + (if (rising) " más" else " menos") + " que en $prior.")
                    val peak = maxOf(change.current, change.previous)
                    MonthLine(month, change.current, peak, true)
                    MonthLine(prior, change.previous, peak, false)
                    TextButton({ toggle("change-" + change.category.id) }) { Text("Comparar movimientos") }
                }
            }
        }
        if (info.small.size >= 3) item("small") {
            InsightBlock(Icons.Outlined.Savings, "Gastos pequeños", Money.format(info.smallTotal), colors.primary) {
                Text("${info.small.size} gastos de hasta S/ 10 este mes. Simula cuánto liberarías al reducirlos.")
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in listOf(10, 25, 50)) PlanChip(option == percent, { percent = option }, { Text("$option %") })
                }
                val amount = Money.format(info.reduction(percent))
                Text("Ahorro posible · $amount", Modifier.amountChange(amount), color = colors.primary,
                    style = type.titleMedium, fontWeight = FontWeight.Bold)
                TextButton({ toggle("small") }) { Text("Ver gastos pequeños") }
            }
        }
        if (info.payments.isNotEmpty()) {
            item { SectionHeading("Pagos recurrentes", "Estimaciones según tus últimos pagos") }
            items(info.payments, key = { "payment-" + it.rows.first().id }) { payment ->
                val row = payment.rows.first()
                InsightBlock(Icons.Outlined.Repeat, payment.name, Money.format(row.amountCents), colors.primary) {
                    Text("Posible suscripción · ${payment.rows.size} meses seguidos en " + accounts[row.accountId]?.name.orEmpty())
                    Text("Próximo pago estimado el " + payment.next.format(shortDate) + ".")
                    TextButton({ toggle("payment-" + row.id) }) { Text("Revisar pagos") }
                }
            }
        }
        if (info.advances.isNotEmpty()) {
            item { SectionHeading("Avance de metas", "Aportes de $month menos retiros") }
            items(info.advances, key = { it.goal.id }) { advance ->
                val goal = advance.goal
                InsightBlock(goalIcon(goal.icon), goal.name, "+" + Money.format(advance.net), colors.primary) {
                    val progress by animateFloatAsState(advance.saved.toFloat() / goal.target, label = "Meta")
                    LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().height(7.dp), drawStopIndicator = {})
                    Text(Money.format(advance.saved) + " de " + Money.format(goal.target))
                    Text(if (advance.saved >= goal.target) "¡Meta cumplida!" else "Te faltan " + Money.format(goal.target - advance.saved))
                }
            }
        }
        item {
            Text("Solo se analizan tus registros en este dispositivo. Las transferencias entre cuentas no cuentan como gastos.",
                color = colors.onSurfaceVariant, style = type.bodySmall)
        }
    }
}

@Composable
private fun Overview(info: FinancialInsights, open: () -> Unit) {
    val type = MaterialTheme.typography
    val ink = MaterialTheme.francaBrand.onBalance
    val cap = info.limit
    val forecast = info.projection
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).balanceBackground().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Gastado hasta el " + info.today.format(shortDate), color = ink, style = type.titleSmall)
        Text(Money.format(info.spent), color = ink, style = type.headlineLarge, fontWeight = FontWeight.Bold)
        if (cap != null) {
            val fraction by animateFloatAsState((info.spent.toFloat() / cap).coerceIn(0f, 1f), label = "Presupuesto")
            LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth().height(7.dp), color = ink,
                trackColor = ink.copy(alpha = .25f), drawStopIndicator = {})
            Text("Presupuesto · " + Money.format(cap), color = ink, style = type.titleSmall)
        }
        val note = when {
            cap != null && info.spent > cap -> "Superaste el presupuesto por " + Money.format(info.spent - cap) + "."
            cap != null && info.spent == cap -> "Alcanzaste el límite de este mes."
            info.crossing != null -> "A este ritmo superarías tu presupuesto el " + info.crossing.format(shortDate) + "."
            forecast != null -> "A este ritmo cerrarías el mes con " + Money.format(forecast) + " en gastos."
            cap != null -> "Quedan " + Money.format(cap - info.spent) + " de tu presupuesto."
            else -> "Configura tu presupuesto en Reportes para comparar tu ritmo de gasto."
        }
        Text(note, color = ink, style = type.bodyMedium)
        if (info.expenses.isNotEmpty()) TextButton(open, colors = ButtonDefaults.textButtonColors(contentColor = ink),
            contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Ver gastos del mes") }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InsightBlock(icon: ImageVector, title: String, metric: String, tint: androidx.compose.ui.graphics.Color,
    content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(FrancaSize.divider, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PlanIcon(icon)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(metric, color = tint, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) { content() }
        }
    }
}

@Composable
private fun MonthLine(month: String, value: Long, peak: Long, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(value.toFloat() / peak, label = "Comparación")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(month, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        LinearProgressIndicator({ progress }, Modifier.weight(1.4f).height(7.dp),
            color = if (current) colors.primary else colors.onSurfaceVariant, drawStopIndicator = {})
        Text(Money.format(value), style = MaterialTheme.typography.labelLarge)
    }
}
