package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.R
import com.grafito.finanzas.ui.components.amountChange
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.grafito.finanzas.ui.components.pressFeedback
import com.grafito.finanzas.ui.components.rememberPressSource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import com.grafito.finanzas.ui.components.ScreenTitle
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen(
    data: FinanceState, modifier: Modifier = Modifier,
    onDebts: () -> Unit,
    onReconcile: (Long) -> Unit,
    onQuickAdd: (Long) -> Unit,
    onHistory: (Long) -> Unit,
    onAddAccount: suspend (String, Long) -> Boolean,
    onTransfer: suspend (Long, Long, Long, String) -> Boolean,
    onDeleteAccount: (AccountEntity) -> Unit
) {
    var createDialog by rememberSaveable { mutableStateOf(false) }
    var transferSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    val balances = if (data.balances.isNotEmpty() || data.accounts.isEmpty()) data.balances
    else remember(data.accounts, data.transactions) { FinanceMath.accountBalances(data.accounts, data.transactions) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var hidden by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf(data.defaultAccountId) }
    val accounts = data.accounts
    if (accounts.isEmpty()) return
    val accountIds = remember(accounts) { accounts.map { it.id } }
    val pager = key(accountIds) {
        val start = accountIds.indexOf(selectedId).takeIf { it >= 0 }
            ?: accountIds.indexOf(data.defaultAccountId).coerceAtLeast(0)
        rememberPagerState(initialPage = start) { accounts.size }
    }
    val selected = accounts[pager.currentPage.coerceIn(accounts.indices)]
    val ready = !pager.isScrollInProgress
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(pager, pager.settledPage) {
        val id = accounts.getOrNull(pager.settledPage)?.id ?: return@LaunchedEffect
        if (selectedId != null && selectedId != id) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        selectedId = id
    }
    val total = remember(balances, hidden) { walletAmount(balances.values.sum(), hidden) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)
    ) {
        item(key = "wallet") {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.accounts_mis_cuentas), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium)
                    TextButton(onClick = { createDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.accounts_nueva_cuenta))
                    }
                }
                Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_saldo_total), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge)
                        WalletAmount(total, MaterialTheme.colorScheme.onSurface, 32)
                    }
                    IconButton(onClick = { hidden = !hidden }) {
                        Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            if (hidden) "Mostrar saldos" else "Ocultar saldos", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                // Replace the pager and its item provider together when the account order changes.
                key(pager) {
                    HorizontalPager(
                        state = pager,
                        contentPadding = PaddingValues(horizontal = if (accounts.size > 1) 26.dp else 20.dp),
                        pageSpacing = 10.dp,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Tarjetas de cuentas" }
                    ) { index ->
                        val account = accounts[index]
                        WalletCard(account, balances.getValue(account.id), hidden, account.id == data.defaultAccountId,
                            modifier = Modifier.graphicsLayer {
                                val distance = kotlin.math.abs(pager.getOffsetDistanceInPages(index)).coerceAtMost(1f)
                                scaleY = 1f - .1f * distance
                                alpha = 1f - .32f * distance
                            })
                    }
                }
                if (accounts.size > 1) WalletIndicator(accounts.size, pager.currentPage)
                else Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WalletButton("Registrar", Icons.Outlined.PostAdd, ready, primary = true) { onQuickAdd(selected.id) }
                    if (accounts.size > 1) WalletButton("Transferir", Icons.Outlined.SwapHoriz, ready) {
                        transferSourceId = selected.id
                    }
                    WalletButton("Historial", Icons.AutoMirrored.Outlined.ReceiptLong, ready) { onHistory(selected.id) }
                    WalletButton("Conciliar", Icons.Outlined.CheckCircle, ready) { onReconcile(selected.id) }
                }
                Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                    RegisterRow("Deudas y préstamos", Icons.Outlined.SwapHoriz, true, onClick = onDebts)
                }
                Text("Todas las cuentas", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        itemsIndexed(accounts, key = { _, account -> account.id }) { index, account ->
            WalletRow(account, walletAmount(balances.getValue(account.id), hidden), selected.id == account.id,
                canTransfer = accounts.size >= 2,
                onSelect = {
                    scope.launch {
                        if (listState.firstVisibleItemIndex > 0) {
                            listState.scrollToItem(0)
                            pager.scrollToPage(index)
                        } else {
                            launch { listState.animateScrollToItem(0) }
                            pager.animateScrollToPage(index)
                        }
                    }
                },
                onRegister = { onQuickAdd(account.id) },
                onTransfer = { transferSourceId = account.id }, onDelete = { deleteAccountId = account.id })
        }
        item(key = "footer") {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.accounts_las_cuentas_se_registran_manualmente_en_franca),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (createDialog) NewAccountSheet(onAddAccount, onDismiss = { createDialog = false })
    val transferSource = transferSourceId?.let { id -> data.accounts.find { it.id == id } }
    if (transferSource != null && data.accounts.size >= 2) {
        TransferSheet(data.accounts, transferSource.id, onTransfer, onDismiss = { transferSourceId = null })
    }
    deleteAccountId?.let { id -> data.accounts.find { it.id == id } }?.let { account ->
        AlertDialog(
            onDismissRequest = { deleteAccountId = null },
            title = { Text("Eliminar ${account.name}") },
            text = { Text(stringResource(R.string.accounts_solo_se_pueden_eliminar_cuentas_sin_movimientos_y)) },
            confirmButton = { TextButton(onClick = { onDeleteAccount(account); deleteAccountId = null }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteAccountId = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewAccountSheet(onCreate: suspend (String, Long) -> Boolean, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var opening by rememberSaveable { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val parsed = if (opening.isBlank() || opening.matches(Regex("0+([.,]00?)?"))) 0L else Money.parse(opening)
    ModalBottomSheet(
        onDismissRequest = { if (!submitting) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !submitting || it != SheetValue.Hidden }),
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = { RegisterSheetHandle() }
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.82f).imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenTitle(stringResource(R.string.accounts_crear_cuenta))
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40); failed = false },
                    modifier = Modifier.fillMaxWidth(), enabled = !submitting,
                    label = { Text(stringResource(R.string.accounts_nombre_ej_yape_bcp)) }, singleLine = true
                )
                OutlinedTextField(
                    value = opening, onValueChange = { opening = it.take(16); failed = false },
                    modifier = Modifier.fillMaxWidth(), enabled = !submitting, isError = parsed == null,
                    label = { Text(stringResource(R.string.accounts_saldo_inicial_s)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Text(stringResource(R.string.accounts_el_saldo_inicial_es_el_dinero_que_ya),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (failed) Text(stringResource(R.string.accounts_revisa_el_nombre_y_el_saldo_inicial), color = MaterialTheme.colorScheme.error)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Button(
                    onClick = {
                        if (parsed != null && !submitting) {
                            submitting = true
                            scope.launch {
                                try {
                                    if (onCreate(name, parsed)) onDismiss() else failed = true
                                } finally {
                                    submitting = false
                                }
                            }
                        }
                    },
                    enabled = !submitting && name.isNotBlank() && parsed != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.action_create)) }
                TextButton(onClick = onDismiss, enabled = !submitting, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}

private enum class WalletStyle(val icon: ImageVector, val start: Color, val end: Color) {
    CASH(Icons.Outlined.Payments, Color(0xFF074B4E), Color(0xFF007467)),
    YAPE(Icons.Outlined.AccountBalanceWallet, Color(0xFF381369), Color(0xFF762FB3)),
    PLIN(Icons.Outlined.AccountBalanceWallet, Color(0xFF003B61), Color(0xFF007385)),
    BANK(Icons.Outlined.AccountBalance, Color(0xFF0A205B), Color(0xFF234DE2)),
    OTHER(Icons.Outlined.AccountBalanceWallet, Color(0xFF19203E), Color(0xFF495887))
}

private fun walletStyle(name: String): WalletStyle {
    val key = name.trim().lowercase(Locale.ROOT)
    return when {
        "yape" in key -> WalletStyle.YAPE
        "plin" in key -> WalletStyle.PLIN
        "efectivo" in key || key == "caja" -> WalletStyle.CASH
        listOf("bcp", "banco", "interbank", "bbva", "scotiabank").any { it in key } -> WalletStyle.BANK
        else -> WalletStyle.OTHER
    }
}

private fun walletAmount(cents: Long, hidden: Boolean) = if (hidden) "S/ ••••" else Money.format(cents)

@Composable
private fun WalletAmount(value: String, color: Color, size: Int) {
    BasicText(value, modifier = Modifier.amountChange(value),
        style = MaterialTheme.typography.headlineMedium.copy(color = color, fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum", lineHeight = TextUnit.Unspecified),
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = size.sp, stepSize = 1.sp),
        maxLines = 1)
}

@Composable
private fun WalletCard(account: AccountEntity, balance: Long, hidden: Boolean, main: Boolean, modifier: Modifier) {
    val style = remember(account.name) { walletStyle(account.name) }
    val shape = RoundedCornerShape(26.dp)
    Column(modifier.fillMaxWidth().heightIn(min = 186.dp).clip(shape)
        .background(Brush.linearGradient(listOf(style.start, style.end)))
        .drawWithCache {
            // Fine curved lines stay on the right edge, away from the amount.
            val paths = List(17) { i ->
                val step = i * size.width * .018f
                Path().apply {
                    moveTo(size.width * .43f + step, size.height * 1.1f)
                    cubicTo(size.width * .85f + step, size.height * .85f,
                        size.width * .51f + step, size.height * .15f,
                        size.width * .95f + step, -size.height * .1f)
                }
            }
            val stroke = Stroke(width = .8.dp.toPx())
            onDrawBehind {
                paths.forEach { drawPath(it, Color.White.copy(alpha = .15f), style = stroke) }
            }
        }.padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(Color.White.copy(alpha = .17f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(style.icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(account.name, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (main) Text("Principal", Modifier.background(Color.Black.copy(alpha = .22f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
        Column(Modifier.padding(top = 16.dp)) {
            Text("Saldo de la cuenta", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .9f))
            WalletAmount(walletAmount(balance, hidden), Color.White, 34)
        }
        Text("Saldo inicial · ${walletAmount(account.openingBalanceCents, hidden)}", Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .9f))
    }
}

@Composable
private fun WalletIndicator(count: Int, current: Int) {
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        if (count > 8) Text("${current + 1} de $count", style = MaterialTheme.typography.labelMedium)
        else repeat(count) { index ->
            val width by animateDpAsState(if (index == current) 20.dp else 6.dp, label = "Cuenta activa")
            Box(Modifier.size(width, 6.dp).background(if (index == current) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
    }
}

@Composable
private fun RowScope.WalletButton(label: String, icon: ImageVector, enabled: Boolean,
                                 primary: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val press = rememberPressSource()
    Surface(onClick = onClick, enabled = enabled, interactionSource = press,
        modifier = Modifier.weight(1f).pressFeedback(press, .05f),
        shape = RoundedCornerShape(18.dp), color = if (primary) colors.primary else colors.secondaryContainer,
        contentColor = if (primary) colors.onPrimary else colors.onSecondaryContainer) {
        Column(Modifier.padding(vertical = 11.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun WalletRow(account: AccountEntity, amount: String, selected: Boolean, canTransfer: Boolean,
                      onSelect: () -> Unit, onRegister: () -> Unit, onTransfer: () -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val style = remember(account.name) { walletStyle(account.name) }
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.primary.copy(alpha = .1f) else colors.surface, label = "Selección")
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp)
        .clip(RoundedCornerShape(18.dp)).background(fill), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).background(style.end, CircleShape), contentAlignment = Alignment.Center) {
                Icon(style.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Text(amount, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Outlined.CheckCircle, "Cuenta seleccionada", tint = colors.primary, modifier = Modifier.size(20.dp))
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Outlined.MoreHoriz, contentDescription = "Opciones de ${account.name}", tint = colors.onSurfaceVariant)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.action_register_movement)) },
                    onClick = { menuOpen = false; onRegister() }, leadingIcon = { Icon(Icons.Outlined.PostAdd, null) })
                DropdownMenuItem(text = { Text(stringResource(R.string.accounts_transferir)) },
                    onClick = { menuOpen = false; onTransfer() }, enabled = canTransfer,
                    leadingIcon = { Icon(Icons.Outlined.SwapHoriz, null) })
                DropdownMenuItem(text = { Text(stringResource(R.string.accounts_eliminar_cuenta), color = colors.error) },
                    onClick = { menuOpen = false; onDelete() },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) })
            }
        }
    }
}
