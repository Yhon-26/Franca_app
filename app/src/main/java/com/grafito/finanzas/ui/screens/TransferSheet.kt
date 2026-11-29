package com.grafito.finanzas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.ui.theme.HomePalette
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferSheet(
    accounts: List<AccountEntity>,
    originId: Long,
    onSave: suspend (Long, Long, Long, String) -> Boolean,
    onDismiss: () -> Unit
) {
    var fromId by rememberSaveable(originId) { mutableLongStateOf(originId) }
    var toId by rememberSaveable(originId) { mutableStateOf(accounts.firstOrNull { it.id != originId }?.id) }
    var amount by rememberSaveable(originId) { mutableStateOf("") }
    var note by rememberSaveable(originId) { mutableStateOf("") }
    var picker by rememberSaveable { mutableStateOf<PaymentAccountField?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val from = accounts.find { it.id == fromId }
    val to = accounts.find { it.id == toId && it.id != fromId }
    val cents = Money.parse(amount)

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving }),
        containerColor = HomePalette.Background, dragHandle = { RegisterSheetHandle() }
    ) {
        val sheetFocus = LocalFocusManager.current
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Transferir dinero", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, color = HomePalette.Navy)
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(Icons.Outlined.Close, "Cerrar transferencia")
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RegisterPaymentAccountField(PaymentAccountField.ORIGIN, from, !saving) {
                    sheetFocus.clearFocus()
                    picker = PaymentAccountField.ORIGIN
                }
                RegisterPaymentAccountField(PaymentAccountField.DESTINATION, to, from != null && !saving) {
                    sheetFocus.clearFocus()
                    picker = PaymentAccountField.DESTINATION
                }
                OutlinedTextField(value = amount, onValueChange = { amount = it.take(12); failed = false },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Monto S/") }, singleLine = true,
                    isError = amount.isNotBlank() && cents == null, enabled = !saving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = note, onValueChange = { note = it.take(160) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nota (opcional)") }, singleLine = true, enabled = !saving)
            }
            if (failed) Text("No se pudo guardar. Revisa las cuentas e inténtalo de nuevo.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error)
            HorizontalDivider(color = HomePalette.Line)
            Button(
                enabled = !saving && cents != null && from != null && to != null,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 52.dp),
                onClick = {
                    if (!saving && cents != null && from != null && to != null) {
                        saving = true
                        failed = false
                        sheetFocus.clearFocus()
                        scope.launch {
                            try {
                                if (onSave(cents, from.id, to.id, note)) onDismiss() else failed = true
                            } finally {
                                saving = false
                            }
                        }
                    }
                }
            ) { Text(if (saving) "Guardando…" else "Guardar transferencia") }
        }
    }
    picker?.let { field ->
        val choices = if (field == PaymentAccountField.ORIGIN) accounts else accounts.filter { it.id != fromId }
        RegisterAccountSheet(choices, if (field == PaymentAccountField.ORIGIN) fromId else toId,
            onDismiss = { picker = null }, title = field.pickerTitle) { chosenId ->
            failed = false
            if (field == PaymentAccountField.ORIGIN) {
                fromId = chosenId
                if (toId == chosenId) toId = null
            } else {
                toId = chosenId
            }
            picker = null
        }
    }
}
