package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.model.FinanceState
import com.grafito.finanzas.model.FinanceMath
import com.grafito.finanzas.model.ReportSelection
import com.grafito.finanzas.model.ReportScope
import com.grafito.finanzas.model.MovementDateFilter
import com.grafito.finanzas.model.MovementSearch
import com.grafito.finanzas.ui.components.MovementRow
import com.grafito.finanzas.ui.components.ScreenTitle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val historyLocale = Locale.forLanguageTag("es-PE")
private val shortDate = DateTimeFormatter.ofPattern("d MMM", historyLocale)
private val dateWithYear = DateTimeFormatter.ofPattern("d MMM yyyy", historyLocale)
private val movementTime = DateTimeFormatter.ofPattern("HH:mm", historyLocale)
private enum class HistoryFilterPanel { ACCOUNT, DATE, RANGE }

private val movementFilters = listOf(
    null to "Todos",
    EntryType.EXPENSE to "Gastos",
    EntryType.INCOME to "Ingresos",
    EntryType.TRANSFER to "Transferencias"
)

internal data class HistoryRequest(
    val query: String, val type: String?, val accountId: Long?, val period: LongRange?,
    val zone: ZoneId, val report: ReportSelection?
)

// Scoped to one immutable snapshot. Switching tabs can reuse the normalized search fields.
internal class HistoryCache(data: FinanceState) {
    val accounts by lazy { data.accounts.associateBy { it.id } }
    val categories by lazy { data.categories.associateBy { it.id } }
    val search by lazy { MovementSearch(data.transactions, accounts, categories) }
    val results = ScreenResultCache<HistoryRequest, Map<LocalDate, List<TransactionEntity>>>()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryScreen(
    data: FinanceState,
    modifier: Modifier = Modifier,
    highlightedEntryId: Long? = null,
    reportSelection: ReportSelection? = null,
    initialAccountId: Long? = null,
    initialDay: Long? = null,
    initialEndDay: Long? = initialDay,
    initialCutoff: Int? = null,
    onBackToReport: () -> Unit = {},
    navigationCache: HistoryCache? = null,
    actions: HistoryActions,
    onSelect: (TransactionEntity) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var accountId by rememberSaveable { mutableStateOf(initialAccountId) }
    var dateFilter by rememberSaveable { mutableStateOf(if (initialDay == null) MovementDateFilter.ALL else MovementDateFilter.CUSTOM) }
    var startDay by rememberSaveable { mutableStateOf(initialDay) }
    var cutoffMinute by rememberSaveable { mutableStateOf(initialCutoff) }
    var endDay by rememberSaveable { mutableStateOf(initialEndDay) }
    var panel by rememberSaveable { mutableStateOf<HistoryFilterPanel?>(null) }
    val focus = LocalFocusManager.current
    val history = navigationCache ?: remember(data.revision, data.transactions, data.accounts, data.categories) { HistoryCache(data) }
    val accounts = history.accounts
    val categories = history.categories
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val hasMovements = data.transactions.isNotEmpty()
    val selectedAccount = accounts[accountId]
    val startDate = startDay?.let(LocalDate::ofEpochDay)
    val endDate = endDay?.let(LocalDate::ofEpochDay)
    val cutoff = cutoffMinute?.let { com.grafito.finanzas.model.DailySchedule(true, it, weekly = true) }
    val range = if (reportSelection == null) dateFilter.range(today, zone, startDate, endDate) else null
    val period = if (range != null && endDate != null && cutoff != null) {
        range.first..endDate.atTime(cutoff.time).atZone(zone).toInstant().toEpochMilli()
    } else range
    val hasExtraFilters = selectedAccount != null || period != null

    fun clearFilters() {
        type = null
        accountId = null
        cutoffMinute = null
        dateFilter = MovementDateFilter.ALL
        startDay = null
        endDay = null
    }
    val settledQuery by produceState(query, query) {
        if (query.isNotBlank()) delay(80)
        value = query
    }
    val cache = history.results
    val request = HistoryRequest(settledQuery, type, selectedAccount?.id, period, zone, reportSelection)
    // Small, unfiltered histories fit in the first frame. Keep searches and large lists off the UI thread.
    // Retain only the keyset boundaries of earlier windows, never their full rows.
    var anchors by rememberSaveable(request, cache) { mutableStateOf(longArrayOf()) }
    var limit by rememberSaveable(request, anchors) { mutableIntStateOf(50) }
    var more by remember(cache, request, anchors) { mutableStateOf(false) }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var resetScroll by remember { mutableStateOf(false) }
    LaunchedEffect(anchors) {
        if (resetScroll) {
            scroll.scrollToItem(0)
            resetScroll = false
        }
    }
    val grouped = if (data.archive != null) key(cache, request, anchors) {
        val plain = request.query.isBlank() && request.type == null && request.accountId == null &&
            request.report == null && request.period == null && anchors.isEmpty()
        val initial = remember {
            if (plain) data.transactions.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
            else null
        }
        produceState<Map<LocalDate, List<TransactionEntity>>?>(initial) {
            val bounds = request.report?.let { FinanceMath.monthRange(it.month, zone) }
                ?: request.period ?: Long.MIN_VALUE..Long.MAX_VALUE
            val matches = ArrayList<TransactionEntity>()
            val pattern = history.search.notePattern(request.query)
            val anchorTime = anchors.getOrNull(anchors.size - 2)
            val anchorId = anchors.lastOrNull()
            if (plain) matches.addAll(data.transactions)
            var cursor = matches.lastOrNull()
            var done = false
            snapshotFlow { limit }.collect { target ->
                withContext(Dispatchers.Default) {
                    if (plain && target == data.transactions.size) {
                        more = true
                        return@withContext
                    }
                    while (!done && matches.size <= target) {
                        ensureActive()
                        val count = if (request.query.isBlank() && request.type == null &&
                            request.accountId == null && request.report == null) 51 else 750
                        val end = cursor?.occurredAt ?: anchorTime ?: bounds.last
                        val before = cursor?.id ?: anchorId
                        val batch = if (pattern == null) data.archive.page(bounds.first, end, before, count)
                            else data.archive.noteCandidates(bounds.first, end, before, pattern)
                        cursor = batch.lastOrNull()
                        done = batch.size < count
                        val rows = request.report?.let { FinanceMath.reportEntries(batch, it, zone) } ?: batch
                        matches += MovementSearch(rows, accounts, categories).filter(
                            request.query, request.type, request.accountId, request.period
                        ) { ensureActive() }
                        if (matches.isNotEmpty() && value == null) {
                            value = matches.take(target).groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
                        }
                    }
                    value = matches.take(target).groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
                    more = matches.size > target
                }
            }
        }
    }.value else if (data.transactions.size <= 64 && settledQuery.isBlank() && type == null &&
        selectedAccount == null && period == null && reportSelection == null) {
        remember(cache, request) {
            cache[request] ?: data.transactions.groupBy {
                Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate()
            }.also { cache.put(request, it) }
        }
    } else key(cache, request) {
        produceState(cache[request], request) {
            value = cache[request] ?: withContext(Dispatchers.Default) {
                val entries = if (reportSelection == null) data.transactions else FinanceMath.reportEntries(
                    data.transactions, reportSelection, zone
                )
                val matches = history.search.filter(request.query, request.type, request.accountId, request.period, entries) { ensureActive() }
                // Consecutive movements usually share a local day. Convert the boundaries once per day.
                var day = LocalDate.ofEpochDay(0)
                var dayStart = 0L
                var nextDayStart = 0L
                var index = 0
                matches.groupBy { entry ->
                    if (index++ % 128 == 0) ensureActive()
                    val seconds = Math.floorDiv(entry.occurredAt, 1000L)
                    if (seconds < dayStart || seconds >= nextDayStart) {
                        day = Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate()
                        dayStart = day.atStartOfDay(zone).toEpochSecond()
                        nextDayStart = day.plusDays(1).atStartOfDay(zone).toEpochSecond()
                    }
                    day
                }
            }.also { cache.put(request, it) }
        }
    }.value

    var selected by remember { mutableStateOf<TransactionEntity?>(null) }
    var deleting by remember { mutableStateOf(false) }
    fun showActions(item: TransactionEntity, confirm: Boolean) {
        focus.clearFocus()
        deleting = confirm
        selected = item
    }
    selected?.let { item ->
        val route = listOfNotNull(accounts[item.accountId]?.name, accounts[item.toAccountId]?.name).joinToString(" → ")
        val concept = item.note.ifBlank { categories[item.categoryId]?.name.orEmpty() }
        val date = Instant.ofEpochMilli(item.occurredAt).atZone(zone)
        val description = listOf(concept, route, dateWithYear.format(date), movementTime.format(date))
            .filter { it.isNotBlank() }.joinToString(" · ")
        HistoryActionDialog(item, description, deleting,
            onDismiss = { selected = null },
            onOpen = { selected = null; onSelect(item) },
            onRepeat = { selected = null; actions.repeat(item) },
            onRequestDelete = { deleting = true },
            onConfirm = {
                if (selected == item && deleting) {
                    selected = null
                    actions.delete(item)
                }
            })
    }

    LazyColumn(
        modifier.fillMaxSize().imePadding(), state = scroll,
        contentPadding = PaddingValues(start = FrancaSize.gutter, end = FrancaSize.gutter, top = 18.dp, bottom = 24.dp)
    ) {
        item(key = "controls", contentType = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (anchors.isNotEmpty()) {
                    TextButton(onClick = {
                        resetScroll = true
                        anchors = anchors.copyOf(anchors.size - 2)
                    }) { Text("Ver movimientos más recientes") }
                }
                if (reportSelection == null) {
                    ScreenTitle(stringResource(R.string.nav_movements))
                } else {
                    val category = when (reportSelection.scope) {
                        ReportScope.CATEGORY -> categories[reportSelection.categoryId]?.name ?: "Sin categoría"
                        ReportScope.INCOME -> "Ingresos"
                        ReportScope.EXPENSE -> "Gastos"
                        ReportScope.WEEK -> "Gastos del ${reportSelection.firstDay} al ${reportSelection.lastDay}"
                    }
                    ReportHistoryHeading(category, reportMonthLabel(reportSelection.month), onBackToReport)
                }
                if (hasMovements) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(120) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.history_buscar_movimiento)) },
                        placeholder = { Text(stringResource(R.string.history_importe_cuenta_o_categoria)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        trailingIcon = if (query.isNotEmpty()) {
                            { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.category_limpiar_busqueda)) } }
                        } else null,
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })
                    )
                    HistoryFilterControls(
                        account = selectedAccount,
                        periodLabel = period?.let { movementPeriodLabel(dateFilter, startDate, endDate) + (cutoff?.let { " · ${it.label}" } ?: "") },
                        showDateFilter = reportSelection == null,
                        onDate = { focus.clearFocus(); panel = HistoryFilterPanel.DATE },
                        onAccount = { focus.clearFocus(); panel = HistoryFilterPanel.ACCOUNT },
                        onClear = if (hasExtraFilters && grouped?.isEmpty() != true) { { clearFilters(); focus.clearFocus() } } else null
                    )
                    if (reportSelection == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        movementFilters.forEach { (filter, label) ->
                            val selected = type == filter
                            FilterChip(
                                selected = selected,
                                onClick = { type = filter; focus.clearFocus() },
                                label = { Text(label) },
                                shape = MaterialTheme.shapes.small,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedContainerColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.surface
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                        }
                    }
                }
            }
        }

        when {
            !hasMovements && reportSelection == null -> item(key = "first-movement", contentType = "first-movement") {
                HistoryMessage(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = "Aún no tienes movimientos",
                    description = "Toca + para registrar un gasto o ingreso en soles. Aquí podrás revisarlo y corregirlo.",
                    actionLabel = null,
                    onAction = null
                )
            }
            grouped == null -> item(key = "loading", contentType = "loading") {
                FrancaSkeleton(SkeletonLayout.MOVEMENTS, Modifier.padding(top = 16.dp))
            }
            grouped.isEmpty() -> item(key = "no-results", contentType = "no-results") {
                val description = when {
                    hasExtraFilters -> "Prueba con otros filtros o quítalos para ampliar los resultados."
                    query.isNotBlank() -> "Prueba con otro importe, cuenta o concepto."
                    reportSelection != null -> "Ya no hay movimientos en esta selección."
                    else -> "Aún no tienes movimientos de este tipo."
                }
                val actionLabel = when {
                    query.isNotBlank() && (reportSelection == null || hasExtraFilters) -> "Limpiar búsqueda y filtros"
                    hasExtraFilters -> "Limpiar filtros"
                    reportSelection == null -> "Ver todos"
                    query.isNotBlank() -> "Limpiar búsqueda"
                    else -> "Volver a Reportes"
                }
                HistoryMessage(
                    icon = Icons.Outlined.SearchOff,
                    title = "Sin resultados",
                    description = description,
                    actionLabel = actionLabel,
                    onAction = {
                        if (reportSelection != null && query.isBlank() && !hasExtraFilters) onBackToReport() else {
                            query = ""
                            clearFilters()
                            focus.clearFocus()
                        }
                    }
                )
            }
            else -> grouped.forEach { (day, entries) ->
                item(key = "day-$day", contentType = "day") {
                    HistoryDayHeading(day, today)
                }
                itemsIndexed(entries, key = { _, entry -> entry.id }, contentType = { _, _ -> "movement" }) { index, entry ->
                    val time = remember(entry.occurredAt, zone) {
                        movementTime.format(Instant.ofEpochMilli(entry.occurredAt).atZone(zone))
                    }
                    HistoryGestureRow(entry,
                        onOpen = { onSelect(entry) },
                        onOptions = { showActions(entry, false) },
                        onDelete = { showActions(entry, true) }
                    ) { accessibility ->
                        MovementRow(
                            entry, categories[entry.categoryId], accounts, time,
                            highlighted = highlightedEntryId == entry.id,
                            showCategory = true, modifier = accessibility, onOptions = { showActions(entry, false) }
                        ) { onSelect(entry) }
                    }
                    if (index != entries.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 52.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
        if (more && limit >= 200 && grouped != null) item(key = "older") {
            TextButton(onClick = {
                val last = grouped.values.last().last()
                resetScroll = true
                anchors = anchors + longArrayOf(last.occurredAt, last.id)
            }) { Text("Ver movimientos anteriores") }
        } else if (more) item(key = "load-more-$limit") {
            LaunchedEffect(Unit) { more = false; limit += 50 }
            androidx.compose.material3.CircularProgressIndicator()
        }
    }

    when (panel) {
        HistoryFilterPanel.ACCOUNT -> HistoryAccountPicker(data.accounts, selectedAccount?.id, onDismiss = { panel = null }) {
            accountId = it
            panel = null
        }
        HistoryFilterPanel.DATE -> HistoryPeriodPicker(dateFilter, onDismiss = { panel = null }) {
            if (it == MovementDateFilter.CUSTOM) panel = HistoryFilterPanel.RANGE else {
                cutoffMinute = null
                dateFilter = it
                panel = null
            }
        }
        HistoryFilterPanel.RANGE -> HistoryRangePicker(startDate, endDate, today, onDismiss = { panel = HistoryFilterPanel.DATE }) { start, end ->
            cutoffMinute = null
            startDay = start.toEpochDay()
            endDay = end.toEpochDay()
            dateFilter = MovementDateFilter.CUSTOM
            panel = null
        }
        null -> Unit
    }
}

@Composable
private fun ReportHistoryHeading(category: String, monthLabel: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalIconButton(onClick = onBack, shape = MaterialTheme.shapes.small) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.history_volver_a_reportes))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.nav_movements), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text("$category · $monthLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HistoryDayHeading(day: LocalDate, today: LocalDate) {
    val date = day.format(if (day.year == today.year) shortDate else dateWithYear)
    val title = when (day) {
        today -> "Hoy · $date"
        today.minusDays(1) -> "Ayer · $date"
        else -> date
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun HistoryMessage(
    icon: ImageVector,
    title: String,
    description: String,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction, contentPadding = PaddingValues(end = 12.dp)) { Text(actionLabel) }
            }
        }
    }
}
