package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val statementDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val entryTime = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun ReconcileDialog(account: AccountEntity, data: FinanceState, onEdit: (TransactionEntity) -> Unit,
    onDraft: (TransactionEntity) -> Unit, close: () -> Unit) {
    var real by rememberSaveable(account.id) { mutableStateOf("") }
    var negative by rememberSaveable(account.id) { mutableStateOf(false) }
    val balance = data.balances[account.id] ?: 0L
    val difference = real.takeIf { it.isNotBlank() }?.let {
        (Money.parse(it) ?: 0L) * (if (negative) -1 else 1) - balance
    }
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    var rows by remember(account.id) { mutableStateOf(emptyList<StatementRow>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            error = null
            rows = emptyList()
            try {
                rows = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content") { "Elige un documento local." }
                    requireNotNull(resolver.openInputStream(uri)) { "No se pudo abrir el CSV." }.use { StatementCsv.read(it) }
                }
                help = false
            } catch (cancel: CancellationException) { throw cancel }
            catch (invalid: IllegalArgumentException) { error = invalid.message ?: "CSV no válido." }
            catch (_: Exception) { error = "No se pudo leer el archivo. Vuelve a elegirlo." }
            finally { reading = false }
        }
    }
    val result by key(data.revision, account.id, data.transactions, rows) {
        produceState<Review?>(null) {
            value = withContext(Dispatchers.Default) { reconcile(account.id, data.archive?.accountEntries(account.id) ?: data.transactions, rows) }
        }
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(vertical = 8.dp)) {
                RegisterHeader("Conciliar cuenta", "Cerrar conciliación", close)
                LazyColumn(contentPadding = PaddingValues(horizontal = FrancaSize.gutter, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        PlanSummary(account.name + " · " + Money.format(balance), when {
                            difference == null -> "Saldo en Franca"
                            difference == 0L -> "Los saldos coinciden"
                            difference > 0 -> "En Franca faltan " + Money.format(difference)
                            else -> "En Franca sobran " + Money.format(-difference)
                        })
                    }
                    item {
                        PlanAmount("Saldo real", real, allowZero = true) { real = it }
                        if (real.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlanChip(negative, { negative = !negative }, { Text("Saldo negativo") })
                                Spacer(Modifier.weight(1f))
                                TextButton({ real = ""; negative = false }) { Text("Limpiar") }
                            }
                        }
                    }
                    item {
                        RegisterRow("Importar estado de cuenta", Icons.Outlined.Description, !reading, value = "CSV") {
                            picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton({ help = !help }) { Text(if (help) "Ocultar formato" else "Formato del CSV") }
                            if (rows.isNotEmpty()) TextButton({ rows = emptyList() }) { Text("Quitar CSV") }
                        }
                        if (help) Text("CSV en soles · UTF-8 · hasta 1 MB y 3000 filas\nFecha;Descripción;Monto\n15/04/2026;Taxi;-12.50\n15/04/2026;Venta;35.00\n\nUsa negativos para gastos y positivos para ingresos. Se compara por día, importe y concepto. El archivo solo se usa en esta revisión.",
                            style = MaterialTheme.typography.bodyMedium)
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                    val review = result
                    if (reading || review == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    else {
                        item {
                            val count = review.items.size
                            Text(when {
                                count > 0 -> "Por revisar · " + count
                                rows.isEmpty() -> "Sin duplicados aparentes"
                                else -> "Estado de cuenta revisado"
                            },
                                style = MaterialTheme.typography.titleMedium)
                            Text(if (rows.isEmpty()) "Importa un CSV para buscar movimientos faltantes o registrados en otra cuenta."
                                else "${review.matched} de ${rows.size} filas coinciden. Revisa las fechas y los conceptos antes de guardar.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(review.items) { item -> ReviewCard(item, account, data, onEdit, onDraft) }
                        if (difference != null && abs(difference) in 1..Money.MAX_CENTS && error == null) item {
                            Text("Si falta un solo movimiento, revisa la diferencia antes de registrarla. Afectará tus reportes.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton({
                                onDraft(StatementRow(LocalDate.now(), "Conciliación", difference).draft(account.id))
                            }, Modifier.fillMaxWidth()) {
                                Text(if (difference > 0) "Revisar ingreso por diferencia" else "Revisar gasto por diferencia")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(item: ReviewItem, account: AccountEntity, data: FinanceState,
    edit: (TransactionEntity) -> Unit, draft: (TransactionEntity) -> Unit) {
    val row = item.row
    val title = when (item.kind) {
        Finding.MISSING -> "Posible movimiento faltante"
        Finding.OTHER_ACCOUNT -> "Coincide en otra cuenta"
        Finding.DUPLICATE -> "Posible duplicado"
        Finding.CHECK -> "Mismo importe, otro concepto"
        Finding.ONLY_LOCAL -> "Solo en Franca"
        Finding.REPEATED_ROW -> "Fila repetida en el CSV"
    }
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surface) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlanIcon(if (item.kind == Finding.OTHER_ACCOUNT) Icons.Outlined.AccountBalanceWallet else Icons.Outlined.Info)
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(row.day.format(statementDate) + " · " + (if (row.cents > 0) "+" else "−") + Money.format(abs(row.cents)),
                        style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
            }
            if (row.description.isNotBlank()) Text(row.description)
            for (entry in listOfNotNull(item.original, item.entry)) {
                val name = data.accounts.find { it.id == entry.accountId }?.name.orEmpty()
                val time = Instant.ofEpochMilli(entry.occurredAt).atZone(ZoneId.systemDefault()).format(entryTime)
                val detail = when {
                    entry.type == EntryType.TRANSFER -> "Transferencia"
                    entry.note != row.description -> entry.note.ifBlank { "Sin concepto" }
                    else -> "Ver registro"
                }
                RegisterRow("$name · $time", Icons.Outlined.AccountBalanceWallet, true, value = detail) { edit(entry) }
            }
            if (item.kind !in listOf(Finding.DUPLICATE, Finding.ONLY_LOCAL)) {
                TextButton({ draft(row.draft(account.id)) }) { Text("Revisar como nuevo") }
            }
        }
    }
}
