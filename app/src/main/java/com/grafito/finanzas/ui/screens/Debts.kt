package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import android.app.DatePickerDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.data.Debt
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.ui.components.SectionTitle
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private fun Debt.direction() = if (receivable) "Me deben" else "Debo"
private fun Debt.status(today: Long) = when {
    remaining == 0L -> "Saldada"
    due == null -> "Sin vencimiento"
    due < today -> "Venció el " + LocalDate.ofEpochDay(due).format(dayFormat)
    due == today -> "Vence hoy"
    else -> "Vence el " + LocalDate.ofEpochDay(due).format(dayFormat)
}

private fun List<Debt>.total(incoming: Boolean) = Money.format(sumOf { if (it.receivable == incoming) it.remaining else 0L })

@Composable
internal fun DebtHighlights(debts: List<Debt>, open: () -> Unit) {
    Column(Modifier.padding(horizontal = FrancaSize.gutter), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Deudas y préstamos", if (debts.isEmpty()) "Nuevo" else "Ver detalle", open)
        if (debts.isNotEmpty()) RegisterRow("Me deben · ${debts.total(true)}", Icons.Outlined.SwapHoriz,
            true, description = "Debo · ${debts.total(false)}", onClick = open)
    }
}

private enum class DebtPage { LIST, EDIT, DETAIL, PAYMENT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DebtDialog(debts: List<Debt>, save: suspend (Debt?, Debt?) -> Boolean, close: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(DebtPage.LIST) }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = debts.find { it.id == id }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val context = LocalContext.current
    fun back() {
        if (busy) return
        error = false
        when {
            page == DebtPage.LIST -> close()
            page == DebtPage.DETAIL || selected == null -> { page = DebtPage.LIST; id = null }
            else -> page = DebtPage.DETAIL
        }
    }
    fun commit(next: Debt?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                error = !save(selected, next)
                if (!error) {
                    id = null
                    filter = if (next?.remaining == 0L) 3 else 0
                    page = DebtPage.LIST
                }
            } finally { busy = false }
        }
    }
    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(vertical = 8.dp)) {
                val title = when (page) {
                    DebtPage.LIST -> "Deudas y préstamos"
                    DebtPage.DETAIL -> "Detalle"
                    DebtPage.EDIT -> if (id == null) "Nuevo registro" else "Editar registro"
                    DebtPage.PAYMENT -> "Registrar abono"
                }
                RegisterHeader(title, "Cerrar deudas", ::back, !busy)
                if (error) Text("No se pudo guardar. Revisa el registro.", Modifier.padding(horizontal = FrancaSize.gutter), color = MaterialTheme.colorScheme.error)
                key(page, id) {
                    Column(Modifier.weight(1f).padding(horizontal = FrancaSize.gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (page == DebtPage.LIST) {
                            val rows = remember(debts, filter) {
                                debts.filter { row -> when (filter) {
                                    1 -> row.remaining > 0 && row.receivable
                                    2 -> row.remaining > 0 && !row.receivable
                                    3 -> row.remaining == 0L
                                    else -> row.remaining > 0
                                } }.sortedBy { it.due ?: Long.MAX_VALUE }
                            }
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                item { PlanSummary("Me deben · ${debts.total(true)}", "Debo · ${debts.total(false)}") }
                                item {
                                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("Pendientes", "Cobrar", "Pagar", "Saldadas").forEachIndexed { i, label ->
                                            PlanChip(filter == i, { filter = i }, { Text(label) })
                                        }
                                    }
                                }
                                if (rows.isEmpty()) item {
                                    Text(if (debts.isEmpty()) "Anota cuánto prestaste o cuánto debes y registra los abonos aquí." else "Sin registros en esta sección.",
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                items(rows, key = { it.id }) { row ->
                                    RegisterRow(row.person, if (row.receivable) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                                        !busy, value = Money.format(row.remaining),
                                        description = listOf(row.direction(), row.concept, row.status(today.toEpochDay())).filter { it.isNotBlank() }.joinToString(" · ")) {
                                        error = false
                                        id = row.id
                                        page = DebtPage.DETAIL
                                    }
                                }
                            }
                            Text("Este registro no cambia el saldo de tus cuentas.", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button({ id = null; page = DebtPage.EDIT }, Modifier.fillMaxWidth().heightIn(min = FrancaSize.action), enabled = !busy) {
                                Icon(Icons.Outlined.Add, null)
                                Text("Nueva deuda o préstamo")
                            }
                        } else if (page == DebtPage.EDIT && (id == null || selected != null)) {
                            var person by rememberSaveable { mutableStateOf(selected?.person.orEmpty()) }
                            var note by rememberSaveable { mutableStateOf(selected?.concept.orEmpty()) }
                            var incoming by rememberSaveable { mutableStateOf(selected?.receivable ?: (filter != 2)) }
                            var amount by rememberSaveable { mutableStateOf(selected?.principal?.decimalText().orEmpty()) }
                            var due by rememberSaveable { mutableStateOf(selected?.due) }
                            val principal = Money.parse(amount)
                            val paid = selected?.paid ?: 0L
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), overscrollEffect = null),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PlanChip(incoming, { incoming = true }, { Text("Me deben") }, enabled = paid == 0L)
                                    PlanChip(!incoming, { incoming = false }, { Text("Debo") }, enabled = paid == 0L)
                                }
                                PlanText("Persona", person, Icons.Outlined.Person) { person = it.take(64) }
                                PlanAmount("Importe original", amount) { amount = it }
                                if (paid > 0) Text("Ya abonado · ${Money.format(paid)}")
                                PlanText("Concepto (opcional)", note, Icons.Outlined.Description) { note = it.take(160) }
                                RegisterRow("Vencimiento", Icons.Outlined.CalendarMonth, true,
                                    value = due?.let { LocalDate.ofEpochDay(it).format(dayFormat) } ?: "Opcional") {
                                    val date = due?.let(LocalDate::ofEpochDay) ?: today
                                    DatePickerDialog(context, { _, y, m, d -> due = LocalDate.of(y, m + 1, d).toEpochDay() },
                                        date.year, date.monthValue - 1, date.dayOfMonth).apply {
                                        datePicker.minDate = 0L
                                        show()
                                    }
                                }
                                if (due != null) TextButton({ due = null }) { Text("Quitar fecha") }
                            }
                            Button({
                                if (principal != null) {
                                    val base = selected ?: Debt(person = person.trim(), receivable = incoming, principal = principal)
                                    commit(base.copy(person = person.trim(), principal = principal, concept = note.trim(), due = due, receivable = incoming))
                                }
                            }, Modifier.fillMaxWidth().heightIn(min = FrancaSize.action),
                                enabled = !busy && person.isNotBlank() && principal != null && principal >= paid) { Text("Guardar registro") }
                        } else if (selected != null) {
                            val row = selected
                            var input by rememberSaveable { mutableStateOf("") }
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), overscrollEffect = null),
                                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                PlanSummary(row.person, "${row.direction()} · ${Money.format(row.remaining)}")
                                if (row.concept.isNotBlank()) Text(row.concept)
                                Text(row.status(today.toEpochDay()))
                                Text("Importe original · ${Money.format(row.principal)}")
                                Text("Abonado · ${Money.format(row.paid)}")
                                LinearProgressIndicator(progress = { row.paid.toFloat() / row.principal }, modifier = Modifier.fillMaxWidth().height(6.dp), drawStopIndicator = {})
                                if (page == DebtPage.PAYMENT) {
                                    PlanAmount("Importe del abono", input) { input = it }
                                    FilledTonalButton({ input = row.remaining.decimalText() }) { Text("Todo lo pendiente") }
                                    Money.parse(input)?.let {
                                        if (it > row.remaining) Text("El abono supera lo pendiente.", color = MaterialTheme.colorScheme.error)
                                        else Text("Quedará pendiente · ${Money.format(row.remaining - it)}")
                                    }
                                } else {
                                    Row {
                                        TextButton({ page = DebtPage.EDIT }, enabled = !busy) { Text("Editar") }
                                        TextButton({ confirm = "Eliminar registro" }, enabled = !busy) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                                    }
                                    if (row.payments.isNotEmpty()) {
                                        SectionTitle("Abonos", "Deshacer último") { confirm = "Deshacer último abono" }
                                        row.payments.asReversed().forEach {
                                            val date = Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate()
                                            Text("${date.format(dayFormat)} · ${Money.format(it.cents)}")
                                        }
                                    }
                                }
                            }
                            if (page == DebtPage.PAYMENT) {
                                val cents = Money.parse(input)
                                Button({ if (cents != null) commit(row.pay(cents)) }, Modifier.fillMaxWidth().heightIn(min = FrancaSize.action),
                                    enabled = !busy && cents != null && cents <= row.remaining) { Text("Guardar abono") }
                            } else if (row.remaining > 0) {
                                Button({ page = DebtPage.PAYMENT }, Modifier.fillMaxWidth().heightIn(min = FrancaSize.action), enabled = !busy) { Text("Registrar abono") }
                            }
                            confirm?.let { action ->
                                AlertDialog(onDismissRequest = { confirm = null }, title = { Text(action) },
                                    text = { Text(if (action == "Eliminar registro") "Se eliminará el registro de ${row.person} y todos sus abonos."
                                        else "Se restablecerá el importe pendiente antes del último abono.") },
                                    confirmButton = { TextButton({ confirm = null; commit(if (action == "Eliminar registro") null else row.copy(payments = row.payments.dropLast(1))) }) { Text("Confirmar") } },
                                    dismissButton = { TextButton({ confirm = null }) { Text("Cancelar") } })
                            }
                        }
                    }
                }
            }
        }
    }
}
