package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceReview(command: VoiceCommand, data: FinanceState,
    save: suspend (VoiceCommand) -> String?, close: (String?) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    if (command is VoiceCommand.Reminder) {
        var saved by remember { mutableStateOf(false) }
        EventEditor(data, null, command.event, submit = { change ->
            saved = save(VoiceCommand.Reminder(requireNotNull(change.after))) == null
            saved
        }) { close(if (saved) "Evento guardado" else null) }
        return
    }
    val confirm = when (command) {
        is VoiceCommand.PairOfExpenses -> "Guardar dos gastos" to "Dos gastos guardados"
        is VoiceCommand.Correction -> "Confirmar corrección" to "Gasto corregido"
        is VoiceCommand.Saving -> "Confirmar aporte" to "Aporte guardado"
        else -> null
    }
    fun dismiss() { if (!busy) close(null) }
    val date = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    fun account(id: Long?) = data.accounts.find { it.id == id }?.name ?: "Cuenta no disponible"
    ModalBottomSheet(onDismissRequest = ::dismiss, dragHandle = null, sheetGesturesEnabled = false,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background) {
        RegisterHeader("Franca Voz", "Cerrar revisión", ::dismiss, !busy)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = FrancaSize.gutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (command) {
                is VoiceCommand.PairOfExpenses -> {
                    PlanSummary("Dos gastos", "Total · " + Money.format(command.rows.sumOf { it.cents }))
                    for (row in command.rows) {
                        val category = data.categories.find { it.id == row.category }?.name ?: "Sin categoría"
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PlanIcon(Icons.Outlined.Payments)
                                Column(Modifier.weight(1f)) {
                                    Text(row.concept, style = MaterialTheme.typography.titleSmall)
                                    Text(category + " · " + account(row.account), style = MaterialTheme.typography.bodyMedium)
                                    Text(row.day.format(date), style = MaterialTheme.typography.bodySmall)
                                }
                                Text(Money.format(row.cents), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
                is VoiceCommand.Correction -> {
                    val e = command.original
                    val whenPaid = Instant.ofEpochMilli(e.occurredAt).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                    PlanSummary("Último gasto · " + account(e.accountId),
                        Money.format(e.amountCents) + " → " + Money.format(command.cents))
                    Text(e.note.ifBlank { data.categories.find { it.id == e.categoryId }?.name ?: "Gasto" } + " · " + whenPaid)
                }
                is VoiceCommand.Saving -> {
                    val goal = command.goal
                    PlanSummary(goal.name, "Aporte · " + Money.format(command.cents))
                    Text("Vas a reservar dinero de " + account(goal.accountId) + ".")
                    Text("Ahorrado tras el aporte · " + Money.format(goal.saved + command.cents) + " de " + Money.format(goal.target))
                }
                is VoiceCommand.Balance -> PlanSummary("Saldo · " + command.name, Money.format(command.cents))
                is VoiceCommand.Guidance -> Text(command.message)
                else -> Unit
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({
                if (confirm == null) dismiss()
                else if (!busy) {
                    busy = true
                    scope.launch {
                        try {
                            error = save(command)
                            if (error == null) close(confirm.second)
                        } finally { busy = false }
                    }
                }
            }, Modifier.fillMaxWidth().heightIn(min = FrancaSize.action), enabled = !busy) {
                Text(confirm?.first ?: "Entendido")
            }
            if (confirm != null) TextButton(::dismiss, Modifier.fillMaxWidth(), enabled = !busy) { Text("Cancelar") }
        }
    }
}
