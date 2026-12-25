package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.components.pressFeedback
import com.grafito.finanzas.ui.components.rememberPressSource
import com.grafito.finanzas.ui.components.expandArrow
import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Path
import com.grafito.finanzas.ui.components.amountChange
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import com.grafito.finanzas.ui.components.FrancaPages
import com.grafito.finanzas.ui.components.LocalPageActive
import com.grafito.finanzas.ui.components.MovementRow
import com.grafito.finanzas.ui.components.SectionTitle
import com.grafito.finanzas.ui.components.categoryIcon
import com.grafito.finanzas.ui.theme.francaBrand
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreen(
    layout: HomeLayout,
    onCalendar: (CalendarEvent?) -> Unit,
    onDebts: () -> Unit,
    onGoals: (String?) -> Unit,
    data: FinanceState,
    pendingYape: PendingYapeState,
    budget: SmartBudget?, onBudget: () -> Unit,
    highlightedEntryId: Long?,
    modifier: Modifier = Modifier,
    showYapeInbox: Boolean,
    reviewingYape: Boolean,
    onOpenYapeInbox: () -> Unit,
    onCloseYapeInbox: () -> Unit,
    onRetryYapeInbox: () -> Unit,
    onReviewYape: (String) -> Unit,
    onOpenYapeSettings: () -> Unit,
    onOpenBcpSettings: () -> Unit,
    onOpenAccounts: () -> Unit,
    onNewFavorite: () -> Unit,
    onSeeAll: () -> Unit,
    onSelect: (TransactionEntity) -> Unit,
    onFavorite: (FavoriteEntity) -> Unit
) {
    val homeScroll = rememberScrollState()
    val previousLayout = remember { mutableStateOf(layout) }
    androidx.compose.runtime.LaunchedEffect(layout) {
        if (previousLayout.value != layout) homeScroll.scrollTo(0)
        previousLayout.value = layout
    }
    FrancaPages(showYapeInbox, modifier, forward = { _, to -> to }, detail = true) { detail ->
        val page = Modifier
        if (detail) {
            BackHandler(enabled = LocalPageActive.current && !reviewingYape, onBack = onCloseYapeInbox)
            YapePendingScreen(pendingYape, page, onCloseYapeInbox, onReviewYape, onRetryYapeInbox)
            return@FrancaPages
        }

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val month = YearMonth.from(today)
        val (incomes, expenses) = if (month == data.homeMonth && zone == data.homeZone) {
            data.homeIncome to data.homeExpenses
        } else {
            // Only a month or timezone change while Franca is open can make the overview older.
            remember(data.transactions, month, zone) {
                val totals = FinanceMath.monthlyTotals(data.transactions, FinanceMath.monthRange(month, zone))
                totals.income to totals.expenses
            }
        }
        val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }
        val categories = remember(data.categories) { data.categories.associateBy { it.id } }

        Column(
            page.fillMaxSize().verticalScroll(homeScroll).padding(top = 10.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BalanceCard(data.accounts, data.balances, incomes, expenses, layout.compact, data.goals.sumOf { it.reserved }, onOpenAccounts)

                if (budget != null && budget.today == today) BudgetWarning(budget, onBudget)
                val notices = (pendingYape as? PendingYapeState.Available)?.notices.orEmpty()
                if (notices.isNotEmpty() || pendingYape == PendingYapeState.Failed) {
                    SectionTitle(stringResource(R.string.home_avisos_de_pagos))
                }
                notices.firstOrNull()?.let { latest ->
                    HomePendingYape(latest, notices.size) {
                        if (notices.size == 1) onReviewYape(latest.id) else onOpenYapeInbox()
                    }
                }
                if (pendingYape == PendingYapeState.Failed) YapePendingLoadError(onRetryYapeInbox)
            }
            layout.order.filterNot { it in layout.hidden }.forEach { section ->
                key(section) {
                    when (section) {
                        HomeSection.BUDGET -> if (budget != null && budget.today == today) {
                            Box(Modifier.padding(horizontal = 20.dp)) {
                                DailyBudgetCard(budget, data.available, onBudget)
                            }
                        }
                        HomeSection.SHORTCUTS -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.padding(horizontal = 20.dp)) { SectionTitle(stringResource(R.string.home_atajos), "+ Nuevo", onNewFavorite) }
                            if (data.favorites.isNotEmpty()) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(data.favorites, key = { it.id }) { favorite ->
                                        val account = accounts[favorite.accountId ?: data.defaultAccountId] ?: data.accounts.firstOrNull()
                                        FavoriteTile(favorite, account, categories[favorite.categoryId]) { onFavorite(favorite) }
                                    }
                                }
                            }
                        }
                        HomeSection.RECENT -> Column(Modifier.padding(horizontal = 20.dp)) {
                            val recent = remember(data.transactions, layout.recentCount) { data.transactions.take(layout.recentCount) }
                            SectionTitle(stringResource(R.string.home_ultimos_movimientos), "Ver todos", onSeeAll)
                            Spacer(Modifier.height(6.dp))
                            if (recent.isEmpty()) {
                                EmptyRecentMovements()
                            } else {
                                recent.forEachIndexed { index, entry ->
                                    key(entry.id) {
                                        val date = remember(entry.occurredAt, today, zone) { homeDate(entry.occurredAt, today, zone) }
                                        MovementRow(entry, categories[entry.categoryId], accounts, date,
                                            highlighted = highlightedEntryId == entry.id) { onSelect(entry) }
                                    }
                                    if (index != recent.lastIndex) HorizontalDivider(Modifier.padding(start = 52.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                        HomeSection.CALENDAR -> Upcoming(data, today, onCalendar)
                        HomeSection.DEBTS -> DebtHighlights(data.debts, onDebts)
                        HomeSection.GOALS -> GoalHighlights(data, onGoals)
                        HomeSection.SETUP -> Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PaymentSetup(onOpenYapeSettings, onOpenBcpSettings)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentSetup(onOpenYapeSettings: () -> Unit, onOpenBcpSettings: () -> Unit) {
    SectionTitle("Configurar avisos")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2
    ) {
        AssistChip(onClick = onOpenYapeSettings, label = { Text(stringResource(R.string.payments_configure_yape)) })
        AssistChip(onClick = onOpenBcpSettings, label = { Text(stringResource(R.string.payments_configure_bcp)) })
    }
}

@Composable
private fun HomePendingYape(latest: YapeSuggestion, count: Int, onClick: () -> Unit) {
    val title = when {
        count == 1 && latest.suggestedTransfer -> "¿Transferencia entre tus cuentas?"
        count == 1 -> "${latest.provider} por revisar"
        count < 20 -> "$count pagos por revisar"
        else -> "Pagos por revisar"
    }
    val direction = if (latest.suggestedTransfer) latest.route else if (latest.outgoing) "Enviado" else "Recibido"
    val detail = if (count == 1) remember(direction, latest.amountCents) {
        "$direction · ${Money.format(latest.amountCents)}"
    } else "Elige cuál revisar"
    val icon = when {
        count > 1 -> Icons.Outlined.ListAlt
        latest.outgoing -> Icons.Outlined.NorthEast
        else -> Icons.Outlined.SouthWest
    }
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeIcon(icon, Modifier.size(40.dp), 20.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun EmptyRecentMovements() {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.home_aun_no_tienes_movimientos), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.home_registra_un_gasto_un_ingreso_o_una_transferencia),
                Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Start
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BalanceCard(
    accounts: List<AccountEntity>,
    balances: Map<Long, Long>,
    income: Long,
    expense: Long,
    compact: Boolean,
    reserved: Long = 0,
    onOpenAccounts: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val brand = MaterialTheme.francaBrand
    val spaced = Arrangement.spacedBy(12.dp)
    val cents = remember(balances) { balances.values.sum() }
    val total = remember(cents) { Money.format(cents) }
    val spoken = remember(cents) { "Saldo total, " + Money.spoken(cents) }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).balanceBackground().padding(horizontal = 19.dp, vertical = 16.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
            Text(stringResource(R.string.home_saldo_total), color = brand.onBalance, style = MaterialTheme.typography.labelLarge)
            Text(total, color = brand.onBalance, modifier = Modifier.fillMaxWidth().amountChange(total),
                maxLines = if (LocalDensity.current.fontScale > 1.3f && total.length > 12) 2 else 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 36.sp, stepSize = 1.sp),
                style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = (-1).sp))
        }
        if (reserved > 0) {
            Text("Disponible ${Money.format(cents - reserved)} · Reservado ${Money.format(reserved)}",
                color = brand.onBalance, style = MaterialTheme.typography.bodyMedium)
        }
        if (compact) return@Column
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.semantics { stateDescription = if (expanded) "Expandido" else "Contraído" },
            colors = ButtonDefaults.textButtonColors(contentColor = brand.onBalance),
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)
        ) {
            Text(if (expanded) "Ocultar saldos por cuenta" else "Ver saldos por cuenta")
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ExpandMore, null, Modifier.expandArrow(expanded))
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(235), expandFrom = Alignment.Top) + fadeIn(tween(165)),
            exit = shrinkVertically(tween(190), shrinkTowards = Alignment.Top) + fadeOut(tween(120))
        ) {
            Column(Modifier.fillMaxWidth()) {
                accounts.take(3).forEach { account ->
                    Text(account.name, color = brand.onBalance, style = MaterialTheme.typography.bodyMedium)
                    val balance = balances.getValue(account.id)
                    val formatted = remember(balance) { Money.format(balance) }
                    Text(formatted, color = brand.onBalance,
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (accounts.size > 3) {
                    TextButton(onClick = onOpenAccounts, colors = ButtonDefaults.textButtonColors(contentColor = brand.onBalance)) {
                        Text(stringResource(R.string.home_ver_todas_las_cuentas))
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(bottom = 10.dp), color = brand.onBalance.copy(alpha = 0.28f))
        Text(stringResource(R.string.home_este_mes), color = brand.onBalance, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = spaced, verticalArrangement = spaced,
            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2
        ) {
            BalanceTotal("Ingresos", income, Icons.Outlined.SouthWest, Modifier.widthIn(min = 106.dp).weight(1f))
            BalanceTotal("Gastos", expense, Icons.Outlined.NorthEast, Modifier.widthIn(min = 106.dp).weight(1f))
        }
    }
}

@Composable
private fun BalanceTotal(label: String, amount: Long, icon: ImageVector, modifier: Modifier) {
    val onBalance = MaterialTheme.francaBrand.onBalance
    val formatted = remember(amount) { Money.format(amount) }
    val description = remember(label, amount) { "$label del mes, " + Money.spoken(amount) }
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(22.dp).background(onBalance.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = onBalance, modifier = Modifier.size(16.dp))
            }
            Text(label, color = onBalance, style = MaterialTheme.typography.labelLarge)
        }
        Text(formatted, modifier = Modifier.amountChange(formatted), color = onBalance, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
internal fun Modifier.balanceBackground(): Modifier {
    val brand = MaterialTheme.francaBrand
    return drawWithCache {
        val w = size.width
        val h = size.height
        val surface = Brush.linearGradient(listOf(brand.balanceStart, brand.balanceEnd),
            start = Offset(0f, h), end = Offset(w, 0f))
        // Echo the open arch and dots in Franca’s mark, clear of the balance.
        val arches = List(6) { i ->
            val x = w * (.56f + .046f * i)
            Path().apply {
                moveTo(x, h * .68f)
                lineTo(x, h * .49f)
                cubicTo(x, h * .12f, w * .86f, -h * .17f + i * h * .065f, w * 1.17f, h * (.03f + i * .036f))
            }
        }
        val ink = Brush.verticalGradient(0f to Color.White.copy(alpha = .27f), .65f to Color.Transparent)
        val stroke = Stroke(1.4.dp.toPx())
        onDrawBehind {
            drawRect(surface)
            arches.forEach { drawPath(it, ink, style = stroke) }
            for (row in 0..2) for (col in 0..(2 - row)) {
                drawCircle(brand.onBalance.copy(alpha = .54f - .11f * row), 1.7.dp.toPx(),
                    Offset(w - (26 + col * 12).dp.toPx(), h * .34f + (row * 12).dp.toPx()))
            }
        }
    }
}

@Composable
private fun FavoriteTile(favorite: FavoriteEntity, account: AccountEntity?, category: CategoryEntity?, onRegister: () -> Unit) {
    val press = rememberPressSource()
    val action = "Usar atajo " + favorite.title
    val amountAndAccount = remember(favorite.amountCents, account?.name) {
        Money.format(favorite.amountCents) + (account?.let { " · " + it.name } ?: "")
    }
    val icon = remember(category?.name) { category?.let(::categoryIcon) ?: Icons.Outlined.StarOutline }
    Surface(
        modifier = Modifier.widthIn(min = 140.dp, max = 228.dp).heightIn(min = 76.dp)
            .pressFeedback(press, .04f).clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = press, indication = ripple(), role = Role.Button, onClick = onRegister)
            .semantics { contentDescription = action },
        color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HomeIcon(icon, Modifier.size(32.dp), 18.dp)
            Column(Modifier.weight(1f, fill = false)) {
                Text(favorite.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(amountAndAccount,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private val homeDayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))
private val homeTimeFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun homeDate(time: Long, today: LocalDate, zone: ZoneId): String {
    val entry = Instant.ofEpochMilli(time).atZone(zone)
    return if (entry.toLocalDate() == today) "Hoy ${homeTimeFormat.format(entry)}" else homeDayFormat.format(entry)
}

@Composable
private fun HomeIcon(icon: ImageVector, modifier: Modifier, iconSize: Dp) {
    Box(modifier.background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(iconSize))
    }
}
