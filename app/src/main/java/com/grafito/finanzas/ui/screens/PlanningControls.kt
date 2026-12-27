package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Color
import com.grafito.finanzas.ui.theme.francaBrand
import com.grafito.finanzas.ui.theme.francaDarkAppearance
import com.grafito.finanzas.ui.theme.FrancaSystemBars
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.model.Money

@Composable
internal fun PlanIcon(icon: ImageVector) {
    Icon(icon, null, Modifier.size(36.dp).background(MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.shapes.small).padding(8.dp), tint = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun PlanChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    FilterChip(selected, onClick, label, enabled = enabled, leadingIcon = leadingIcon,
        shape = MaterialTheme.shapes.small, colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface, selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary, selectedLeadingIconColor = colors.onPrimary))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanAmount(label: String, value: String, optional: Boolean = false, allowZero: Boolean = false, update: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    RegisterRow(label, Icons.Outlined.Payments, true, value = if (allowZero && value.isBlank()) "Ingresar" else Money.parse(value)?.let(Money::format) ?: "S/ 0.00") {
        focus.clearFocus()
        keyboard?.hide()
        editing = true
    }
    if (editing) {
        var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(amountAtEnd(value)) }
        var pad by rememberSaveable { mutableStateOf(true) }
        ModalBottomSheet(onDismissRequest = { editing = false }, dragHandle = null, sheetGesturesEnabled = false,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.background) {
            RegisterHeader(label, "Cancelar importe", { editing = false })
            Column(Modifier.verticalScroll(rememberScrollState(), overscrollEffect = null),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.padding(horizontal = FrancaSize.gutter)) {
                    RegisterAmount(draft, { draft = it }, true, padOpen = pad, onToggle = { pad = it }, onFocus = { pad = true })
                }
                AmountPad(pad, draft, true) { draft = draft.editAmount(it) }
                Button({ update(draft.text); editing = false },
                    Modifier.fillMaxWidth().padding(horizontal = FrancaSize.gutter, vertical = 10.dp).heightIn(min = FrancaSize.action),
                    enabled = Money.parse(draft.text) != null || optional && draft.text.isBlank() ||
                        allowZero && draft.text.matches(Regex("0([.,]0{1,2})?"))) { Text("Aplicar importe") }
            }
        }
    }
}

@Composable
internal fun PlanBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    FrancaSystemBars(window, MaterialTheme.francaDarkAppearance)
}

@Composable
internal fun PlanSummary(first: String, second: String, compact: Boolean = false) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).balanceBackground()
        .padding(horizontal = FrancaSize.inset, vertical = if (compact) FrancaSize.gap else FrancaSize.inset),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(first, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.francaBrand.onBalance)
        Text(second, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.francaBrand.onBalance)
    }
}

@Composable
internal fun PlanText(label: String, text: String, icon: ImageVector, change: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(text, change, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        leadingIcon = { Icon(icon, null, tint = colors.primary) }, shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.surface,
            focusedContainerColor = colors.surface, unfocusedBorderColor = colors.outlineVariant))
}
