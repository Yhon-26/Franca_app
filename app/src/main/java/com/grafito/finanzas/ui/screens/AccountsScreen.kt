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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
    onQuickAdd: (Long) -> Unit,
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
    val total = remember(balances) { Money.format(balances.values.sum()) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)
    ) {
        item(key = "header", contentType = "header") {
            Column {
                ScreenTitle(stringResource(R.string.accounts_mis_cuentas))
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.home_saldo_total), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge)
                Text(total, Modifier.fillMaxWidth().amountChange(total), color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(10.dp))
                Button(onClick = { createDialog = true }, modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.accounts_nueva_cuenta))
                }
                Spacer(Modifier.height(16.dp))
            }
        }
        itemsIndexed(data.accounts, key = { _, account -> account.id }, contentType = { _, _ -> "account" }) { index, account ->
            val style = remember(account.name, index) { walletStyle(account.name, index) }
            Column {
                WalletAccountCard(account, balances.getValue(account.id), style,
                    canTransfer = data.accounts.size >= 2, onRegister = { onQuickAdd(account.id) },
                    onTransfer = { transferSourceId = account.id }, onDelete = { deleteAccountId = account.id })
                if (index != data.accounts.lastIndex) Spacer(Modifier.height(12.dp))
            }
        }
        item(key = "footer", contentType = "footer") {
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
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

private enum class WalletStyle(val icon: ImageVector) {
    CASH(Icons.Outlined.Payments),
    WALLET(Icons.Outlined.AccountBalanceWallet),
    BANK(Icons.Outlined.AccountBalance)
}

private fun walletStyle(name: String, index: Int): WalletStyle = when (name.trim().lowercase(Locale.ROOT)) {
    "efectivo" -> WalletStyle.CASH
    "yape" -> WalletStyle.WALLET
    "bcp" -> WalletStyle.BANK
    else -> WalletStyle.entries[index % WalletStyle.entries.size]
}

@Composable
private fun WalletAccountCard(account: AccountEntity, balance: Long, style: WalletStyle, canTransfer: Boolean,
                              onRegister: () -> Unit, onTransfer: () -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val name = remember(account.name) { account.name.uppercase(Locale.ROOT) }
    val formattedBalance = remember(balance) { Money.format(balance) }
    val openingBalance = remember(account.openingBalanceCents) { Money.format(account.openingBalanceCents) }
    val colors = MaterialTheme.colorScheme
    val background = when (style) {
        WalletStyle.CASH -> colors.surface
        WalletStyle.WALLET -> colors.secondaryContainer
        WalletStyle.BANK -> colors.primaryContainer
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 116.dp).walletDecoration(style, colors.primary)) {
            Column(Modifier.fillMaxWidth()
                .align(Alignment.CenterStart).padding(start = 16.dp, end = 58.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(style.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                    Text(name, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.7.sp, fontWeight = FontWeight.Bold),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(formattedBalance, Modifier.fillMaxWidth().amountChange(formattedBalance), color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"))
                Text("Saldo inicial · $openingBalance", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 6.dp)) {
                IconButton(onClick = { menuOpen = true }) {
                    Box(Modifier.size(36.dp).background(
                        colors.surface, MaterialTheme.shapes.small),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.MoreHoriz, contentDescription = "Opciones de ${account.name}",
                            tint = colors.onSurface, modifier = Modifier.size(20.dp))
                    }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_register_movement)) }, onClick = { menuOpen = false; onRegister() },
                        leadingIcon = { Icon(Icons.Outlined.PostAdd, null) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.accounts_transferir)) }, onClick = { menuOpen = false; onTransfer() },
                        enabled = canTransfer, leadingIcon = { Icon(Icons.Outlined.SwapHoriz, null) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.accounts_eliminar_cuenta), color = MaterialTheme.colorScheme.error) }, onClick = { menuOpen = false; onDelete() },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) })
                }
            }
        }
    }
}

private fun Modifier.walletDecoration(style: WalletStyle, accent: androidx.compose.ui.graphics.Color) = drawWithCache {
    val w = size.width
    val h = size.height
    fun polygon(points: List<Offset>) = Path().apply {
        moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    when (style) {
        WalletStyle.CASH -> {
            val stripes = polygon(listOf(Offset(w, 0f), Offset(w, h * 0.40f), Offset(w * 0.84f, h), Offset(w * 0.71f, h)))
            val edge = polygon(listOf(Offset(w, h * 0.60f), Offset(w, h), Offset(w * 0.89f, h)))
            val color = accent.copy(alpha = 0.055f)
            onDrawBehind {
                drawPath(stripes, color)
                drawPath(edge, color)
            }
        }
        WalletStyle.WALLET -> {
            val outerPosition = Offset(w * 0.61f, -h * 1.08f)
            val outerSize = Size(w * 0.73f, h * 2.08f)
            val innerPosition = Offset(w * 0.83f, -h * 0.28f)
            val innerSize = Size(w * 0.39f, h * 1.32f)
            val outerColor = accent.copy(alpha = 0.07f)
            val innerColor = accent.copy(alpha = 0.09f)
            onDrawBehind {
                drawOval(outerColor, topLeft = outerPosition, size = outerSize)
                drawOval(innerColor, topLeft = innerPosition, size = innerSize)
            }
        }
        WalletStyle.BANK -> {
            val panel = polygon(listOf(Offset(w * 0.69f, 0f), Offset(w, 0f), Offset(w, h), Offset(w * 0.57f, h)))
            val fold = polygon(listOf(Offset(w, 0f), Offset(w, h), Offset(w * 0.70f, h)))
            val panelColor = accent.copy(alpha = 0.065f)
            val foldColor = accent.copy(alpha = 0.09f)
            onDrawBehind {
                drawPath(panel, panelColor)
                drawPath(fold, foldColor)
            }
        }
    }
}
