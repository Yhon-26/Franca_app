package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import com.grafito.finanzas.ui.components.pressFeedback
import com.grafito.finanzas.ui.components.rememberPressSource
import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.model.Money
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
    var amount by rememberSaveable(originId, stateSaver = TextFieldValue.Saver) { mutableStateOf(amountAtEnd("")) }
    var padOpen by rememberSaveable { mutableStateOf(true) }
    var note by rememberSaveable(originId) { mutableStateOf("") }
    var picker by rememberSaveable { mutableStateOf<PaymentAccountField?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val from = accounts.find { it.id == fromId }
    val to = accounts.find { it.id == toId && it.id != fromId }
    val cents = Money.parse(amount.text)

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving }),
        containerColor = MaterialTheme.colorScheme.background, dragHandle = null,
        // Only the fields and keypad scroll. Passing their fling to the sheet moves the save bar.
        sheetGesturesEnabled = false
    ) {
        val sheetFocus = LocalFocusManager.current
        BackHandler(enabled = padOpen && picker == null) { sheetFocus.clearFocus(); padOpen = false }
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding().padding(top = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.transfer_transferir_dinero), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.transfer_cerrar_transferencia))
                }
            }
            RegisterBody(padOpen, amount, !saving, onKey = { amount = amount.editAmount(it); failed = false }) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState(), overscrollEffect = null).padding(horizontal = FrancaSize.gutter, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RegisterAmount(amount, { amount = it; failed = false }, enabled = !saving, padOpen = padOpen,
                        onToggle = { sheetFocus.clearFocus(); padOpen = it }, onFocus = { padOpen = true })
                    RegisterPaymentAccountField(PaymentAccountField.ORIGIN, from, !saving) {
                        sheetFocus.clearFocus()
                        picker = PaymentAccountField.ORIGIN
                    }
                    RegisterPaymentAccountField(PaymentAccountField.DESTINATION, to, from != null && !saving) {
                        sheetFocus.clearFocus()
                        picker = PaymentAccountField.DESTINATION
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it.take(160) }, modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) padOpen = false },
                        label = { Text(stringResource(R.string.field_optional_note)) }, singleLine = true, enabled = !saving)
                }
                if (failed) Text(stringResource(R.string.transfer_no_se_pudo_guardar_revisa_las_cuentas_e),
                    Modifier.padding(horizontal = FrancaSize.gutter, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error)
            }
            val savePress = rememberPressSource()
            Button(
                interactionSource = savePress,
                enabled = !saving && cents != null && from != null && to != null,
                modifier = Modifier.fillMaxWidth().padding(horizontal = FrancaSize.gutter, vertical = 10.dp).heightIn(min = FrancaSize.action).pressFeedback(savePress),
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
