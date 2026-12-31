package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaTiming

import com.grafito.finanzas.ui.theme.FrancaSize

import com.grafito.finanzas.model.available

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.R
import com.grafito.finanzas.ui.components.amountChange
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.model.FinanceMath
import com.grafito.finanzas.model.FinanceState
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.SmartBudget
import com.grafito.finanzas.model.MonthlyReport
import com.grafito.finanzas.model.MonthlyTotals
import com.grafito.finanzas.model.ReportSelection
import com.grafito.finanzas.model.ReportScope
import com.grafito.finanzas.model.SpendingTrend
import com.grafito.finanzas.ui.components.ScreenTitle
import com.grafito.finanzas.ui.components.categoryIcon
import com.grafito.finanzas.ui.components.FrancaPages
import com.grafito.finanzas.ui.components.LocalPageActive
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val reportLocale = Locale.forLanguageTag("es-PE")
private val reportPercentFormat = ThreadLocal.withInitial {
    NumberFormat.getPercentInstance(reportLocale).apply { maximumFractionDigits = 1 }
}
private val reportMonthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", reportLocale)

internal fun reportMonthLabel(month: YearMonth): String =
    month.format(reportMonthFormat).replaceFirstChar { it.titlecase(reportLocale) }

internal data class ReportRequest(val month: YearMonth, val zone: ZoneId, val today: LocalDate)
internal data class ReportOverview(val report: MonthlyReport, val trend: SpendingTrend)

@Composable
internal fun ReportsScreen(
    data: FinanceState,
    modifier: Modifier = Modifier,
    highlightedEntryId: Long? = null,
    navigationCache: ScreenResultCache<ReportRequest, ReportOverview>? = null,
    budget: SmartBudget? = null,
    prioritizeBudget: Boolean = false,
    actions: HistoryActions,
    onSelect: (TransactionEntity) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val currentMonth = YearMonth.from(today)
    val latestEntryMonth = remember(data.transactions, zone) {
        // Room delivers the ledger newest first, including when a movement is edited.
        data.transactions.firstOrNull()?.occurredAt?.let { YearMonth.from(Instant.ofEpochMilli(it).atZone(zone)) }
    }
    val latestMonth = maxOf(currentMonth, latestEntryMonth ?: currentMonth)
    var savedMonth by rememberSaveable { mutableStateOf(currentMonth.toString()) }
    var showMonths by rememberSaveable { mutableStateOf(false) }
    var showMovements by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var scope by rememberSaveable { mutableStateOf(ReportScope.CATEGORY) }
    val month = YearMonth.parse(savedMonth)
    var weekStart by rememberSaveable(savedMonth) { mutableIntStateOf(1) }
    var sliceId by rememberSaveable(savedMonth) { mutableStateOf<Long?>(null) }
    fun openReport(next: ReportScope, category: Long? = null) {
        scope = next
        categoryId = category
        showMovements = true
    }
    val scroll = rememberLazyListState()
    FrancaPages(showMovements, modifier, forward = { _, to -> to }, detail = true) { detail ->
        val page = Modifier
        if (detail) {
            BackHandler(enabled = LocalPageActive.current) { showMovements = false }
            HistoryScreen(
                data = data,
                modifier = page,
                highlightedEntryId = highlightedEntryId,
                reportSelection = ReportSelection(month, scope, categoryId, weekStart),
                actions = actions,
                onBackToReport = { showMovements = false },
                onSelect = onSelect
            )
            return@FrancaPages
        }

        val categories = remember(data.categories) { data.categories.associateBy { it.id } }
        val cache = navigationCache ?: remember(data.revision, data.transactions) { ScreenResultCache() }
        val request = ReportRequest(month, zone, today)
        val overview = key(cache, request) {
            produceState(cache[request]) {
                if (value == null) {
                    value = withContext(Dispatchers.Default) {
                        val rows = data.archive?.periodEntries(
                            FinanceMath.monthRange(month.minusMonths(1), zone).first,
                            FinanceMath.monthRange(month, zone).last
                        ) ?: data.transactions
                        ReportOverview(
                            FinanceMath.monthlyReport(rows, FinanceMath.monthRange(month, zone)),
                            FinanceMath.spendingTrend(rows, month, zone, today)
                        )
                    }.also { cache.put(request, it) }
                }
            }.value
        }
        LazyColumn(
            page.fillMaxSize(),
            state = scroll,
            contentPadding = PaddingValues(horizontal = FrancaSize.gutter, vertical = 18.dp)
        ) {
            item(key = "period") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ScreenTitle(stringResource(R.string.nav_reports))
                    MonthControl(
                        month, canAdvance = month < latestMonth,
                        onPrevious = { savedMonth = month.minusMonths(1).toString() },
                        onNext = { savedMonth = month.plusMonths(1).toString() },
                        onChoose = { showMonths = true }
                    )
                }
            }
            if (overview == null) {
                item(key = "loading") { FrancaSkeleton(SkeletonLayout.SUMMARY, Modifier.padding(top = 14.dp)) }
            } else {
                val (report, trend) = overview
                item(key = "summary") {
                    MonthlyBalance(report.totals, Modifier.padding(top = 14.dp)) { openReport(it) }
                }
                val insights = budget?.takeIf { it.month == month && month == currentMonth }
                val prominent = (prioritizeBudget && month == currentMonth) || insights != null && (insights.alerts.isNotEmpty() || insights.suggested != null || insights.level > 0)
                if (prominent) {
                    item(key = "smart-budget") {
                        MonthlyBudget(month, report.totals.expenses, data.available, Modifier.padding(top = 14.dp), insights)
                    }
                    items(insights?.alerts.orEmpty(), key = { "alert-${it.category}" }) { alert ->
                        CategoryWarning(alert) {
                            openReport(ReportScope.CATEGORY, alert.category)
                        }
                    }
                }
                item(key = "categories-heading") {
                    Column(Modifier.padding(top = 26.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.reports_gastos_por_categoria), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (report.expensesByCategory.isNotEmpty()) {
                            Text(stringResource(R.string.reports_selecciona_una_categoria_para_ver_sus_movimientos),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (report.expensesByCategory.isEmpty()) {
                    item(key = "empty-expenses") { EmptySpending() }
                }
                if (report.expensesByCategory.isNotEmpty()) {
                    item(key = "distribution") {
                        CategoryRing(report, categories, sliceId, onPick = { sliceId = it }) {
                            openReport(ReportScope.CATEGORY, it)
                        }
                    }
                }
                itemsIndexed(report.expensesByCategory, key = { _, it -> it.categoryId ?: "uncategorized" },
                    contentType = { _, _ -> "category" }) { index, spending ->
                    val category = categories[spending.categoryId]
                    CategoryReportRow(
                        name = category?.name ?: "Sin categoría",
                        cents = spending.cents,
                        accent = chartColor(index),
                        share = spending.cents.toDouble() / report.totals.expenses,
                        icon = category?.let(::categoryIcon) ?: Icons.AutoMirrored.Outlined.ReceiptLong
                    ) {
                        openReport(ReportScope.CATEGORY, spending.categoryId)
                    }
                    HorizontalDivider(Modifier.padding(start = 50.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
                item(key = "trend") {
                    SpendingTrendCard(trend, Modifier.padding(top = 22.dp), weekStart, { weekStart = it }) {
                        openReport(ReportScope.WEEK)
                    }
                }
                if (!prominent) item(key = "budget") {
                    MonthlyBudget(month, report.totals.expenses, data.available, Modifier.padding(top = 18.dp), insights)
                }
            }
        }

        if (showMonths) {
            MonthPicker(
                month, latestMonth,
                onChoose = { savedMonth = it.toString(); showMonths = false },
                onClose = { showMonths = false }
            )
        }
    }
}

@Composable
private fun MonthControl(
    month: YearMonth,
    canAdvance: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onChoose: () -> Unit
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevious) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.reports_mes_anterior), tint = MaterialTheme.colorScheme.primary)
            }
            TextButton(onClick = onChoose, modifier = Modifier.weight(1f)) {
                Text(reportMonthLabel(month), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = onNext, enabled = canAdvance,
                colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.reports_mes_siguiente))
            }
        }
    }
}

@Composable
private fun MonthPicker(month: YearMonth, latestMonth: YearMonth, onChoose: (YearMonth) -> Unit, onClose: () -> Unit) {
    var year by rememberSaveable { mutableIntStateOf(month.year) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.reports_elegir_mes)) },
        containerColor = MaterialTheme.colorScheme.surface,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { year-- }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.reports_ano_anterior))
                    }
                    Text(year.toString(), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    IconButton(onClick = { year++ }, enabled = year < latestMonth.year) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.reports_ano_siguiente))
                    }
                }
                (1..12).chunked(3).forEach { months ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        months.forEach { number ->
                            val item = YearMonth.of(year, number)
                            val name = item.month.getDisplayName(TextStyle.FULL, reportLocale)
                            val shortName = item.month.getDisplayName(TextStyle.SHORT, reportLocale)
                                .removeSuffix(".").replaceFirstChar { it.titlecase(reportLocale) }
                            FilterChip(
                                selected = item == month,
                                onClick = { onChoose(item) },
                                enabled = item <= latestMonth,
                                label = { Text(shortName) },
                                modifier = Modifier.weight(1f).semantics { contentDescription = "$name $year" }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun MonthlyBalance(totals: MonthlyTotals, modifier: Modifier, onOpen: (ReportScope) -> Unit) {
    val balance = totals.income - totals.expenses
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.reports_balance_del_mes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Money.format(balance), Modifier.fillMaxWidth().amountChange(balance.toString()),
                    autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 32.sp, stepSize = 1.sp),
                    maxLines = 2, style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                    color = when {
                        balance < 0 -> MaterialTheme.colorScheme.error
                        balance > 0 -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurface
                    })
            }
            val total = totals.income.toDouble() + totals.expenses
            if (total > 0) {
                val share by androidx.compose.animation.core.animateFloatAsState(
                    (totals.income / total).toFloat(), androidx.compose.animation.core.tween(FrancaTiming.detail), label = "Ingresos y gastos")
                val colors = MaterialTheme.colorScheme
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)) {
                    val split = size.width * share
                    drawRect(colors.tertiary, size = size.copy(width = split))
                    drawRect(colors.error, topLeft = androidx.compose.ui.geometry.Offset(split, 0f),
                        size = size.copy(width = size.width - split))
                }
            }
            MonthlyAmounts(totals, onOpen)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthlyAmounts(totals: MonthlyTotals, onOpen: (ReportScope) -> Unit) {
    val largeText = LocalDensity.current.fontScale >= 1.3f
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        maxItemsInEachRow = if (largeText) 1 else 2
    ) {
        val column = Modifier.widthIn(min = 126.dp).weight(1f)
        MonthlyAmount("Ingresos", totals.income, Icons.Outlined.SouthWest, MaterialTheme.colorScheme.tertiary, column) { onOpen(ReportScope.INCOME) }
        MonthlyAmount("Gastos", totals.expenses, Icons.Outlined.NorthEast, MaterialTheme.colorScheme.error, column) { onOpen(ReportScope.EXPENSE) }
    }
}

@Composable
private fun MonthlyAmount(label: String, cents: Long, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = FrancaSize.touch).clip(MaterialTheme.shapes.small)
        .clickable(enabled = cents > 0, role = Role.Button, onClickLabel = "Ver $label", onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (cents > 0) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(16.dp), tint = color)
        }
        Text(Money.format(cents), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), color = color)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryReportRow(name: String, cents: Long, accent: Color, share: Double, icon: ImageVector, onClick: () -> Unit) {
    val shareLabel = remember(share) {
        val format = checkNotNull(reportPercentFormat.get())
        if (share < 0.001) "< ${format.format(0.001)}" else format.format(share)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = "Ver movimientos de $name", onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val largeText = LocalDensity.current.fontScale >= 1.3f
            val amount = remember(cents) { Money.format(cents) }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                maxItemsInEachRow = if (largeText) 1 else 2
            ) {
                Text(name, Modifier.widthIn(min = 76.dp).weight(1f),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(amount, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant)) {
                    val width by androidx.compose.animation.core.animateFloatAsState(share.coerceIn(0.0, 1.0).toFloat(),
                        androidx.compose.animation.core.tween(320), label = "Gasto por categoría")
                    Box(Modifier.fillMaxWidth(width).fillMaxHeight().background(accent))
                }
                Text(shareLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun EmptySpending() {
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.reports_sin_gastos_en_este_mes), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(stringResource(R.string.reports_los_gastos_de_este_periodo_apareceran_aqui_por),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


@Composable
private fun SpendingTrendCard(trend: SpendingTrend, modifier: Modifier, weekStart: Int, onPick: (Int) -> Unit, onOpen: () -> Unit) {
    val previous = trend.previousExpense
    val change = trend.comparedExpense - previous
    val percent = remember(change, previous) {
        if (previous == 0L) "" else checkNotNull(reportPercentFormat.get()).format(kotlin.math.abs(change.toDouble()) / previous)
    }
    val comparison = when {
        previous == 0L -> stringResource(R.string.reports_no_previous_expenses)
        change > 0 -> stringResource(R.string.reports_more_spending, percent)
        change < 0 -> stringResource(R.string.reports_less_spending, percent)
        else -> stringResource(R.string.reports_same_spending)
    }
    val range = trend.throughDay?.let { stringResource(R.string.reports_comparison_through, it) } ?: stringResource(R.string.reports_full_months)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.reports_comparacion_con_el_mes_anterior), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(comparison, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.reports_comparison_values, range, Money.format(trend.comparedExpense), Money.format(previous)),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.reports_gastos_por_semana), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            WeeklyBars(trend.weeks, weekStart, onPick, onOpen)
        }
    }
}

@Composable
private fun MonthlyBudget(month: YearMonth, expenses: Long, balance: Long, modifier: Modifier, insights: SmartBudget?) {
    val context = LocalContext.current.applicationContext
    val db = remember(context) { FinanceDatabase.get(context) }
    val flow = remember(db, month) { db.dao().monthlyBudget(month.toString()) }
    val budget by flow.collectAsStateWithLifecycle(initialValue = null)
    var editing by rememberSaveable(month) { mutableStateOf(false) }
    var amount by rememberSaveable(month) { mutableStateOf("") }
    var failed by rememberSaveable(month) { mutableStateOf(false) }
    var saving by remember(month) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun update(cents: Long?) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                db.repository.setMonthlyBudget(month, cents)
                editing = false
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
        }
    }

    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.reports_presupuesto_del_mes), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            val limit = budget
            if (limit != null) {
                TextButton(onClick = {
                    amount = java.math.BigDecimal.valueOf(limit, 2).toPlainString()
                    failed = false
                    editing = true
                }) { Text(stringResource(R.string.budget_edit)) }
                val remaining = limit - expenses
                Text(stringResource(R.string.budget_usage, Money.format(expenses), Money.format(limit)))
                LinearProgressIndicator(
                    progress = { (expenses.toDouble() / limit).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (remaining < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Text(if (remaining < 0) stringResource(R.string.budget_over, Money.format(-remaining)) else stringResource(R.string.budget_available, Money.format(remaining)),
                    color = if (remaining < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (insights != null && insights.limit == limit) {
                val suggested = insights.suggested
                if (limit == null && suggested != null) {
                    Text("Promedio de ${insights.historyMonths} meses anteriores · ${Money.format(suggested)}",
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = {
                        amount = java.math.BigDecimal.valueOf(suggested, 2).toPlainString()
                        failed = false
                        editing = true
                    }) { Text("Usar promedio") }
                } else if (limit != null) {
                    val forecast = insights.forecast
                    if (expenses < limit) {
                        Text("Disponible para hoy · ${Money.format(insights.availableToday(balance) ?: 0)}",
                            style = MaterialTheme.typography.titleSmall)
                        Text("Promedio restante · ${Money.format(insights.daily ?: 0)} al día",
                            style = MaterialTheme.typography.bodyMedium)
                        if (forecast != null && forecast > limit) {
                            Text("A este ritmo cerrarías el mes en ${Money.format(forecast)}, ${Money.format(forecast - limit)} por encima del límite.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (limit == null) {
                TextButton(onClick = {
                    amount = ""
                    failed = false
                    editing = true
                }) { Text(stringResource(R.string.budget_define)) }
            }
        }
    }
    if (editing) {
        val cents = Money.parse(amount)
        AlertDialog(
            onDismissRequest = { if (!saving) editing = false }, title = { Text(stringResource(R.string.reports_presupuesto_del_mes)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it.take(12); failed = false },
                        label = { Text(stringResource(R.string.reports_limite_de_gasto_s)) }, singleLine = true, enabled = !saving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (budget != null) TextButton(onClick = { update(null) }, enabled = !saving) { Text(stringResource(R.string.reports_quitar_presupuesto)) }
                    if (failed) Text(stringResource(R.string.reports_no_se_pudo_guardar_el_presupuesto), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton(onClick = { update(cents) }, enabled = !saving && cents != null) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { editing = false }, enabled = !saving) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}
