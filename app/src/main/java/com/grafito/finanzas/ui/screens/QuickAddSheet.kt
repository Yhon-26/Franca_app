package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaTiming

import com.grafito.finanzas.ui.theme.FrancaSize

import com.grafito.finanzas.ui.components.pressFeedback
import com.grafito.finanzas.ui.components.rememberPressSource
import com.grafito.finanzas.ui.components.expandArrow
import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.FavoriteEntity
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.model.FinanceState
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.ManualVoice
import com.grafito.finanzas.model.VoiceCommand
import com.grafito.finanzas.model.VoiceCommands
import java.time.LocalDate
import java.time.ZonedDateTime
import com.grafito.finanzas.model.suggestCategory
import com.grafito.finanzas.ui.components.categoryIcon
import com.grafito.finanzas.ui.components.FrancaCue
import com.grafito.finanzas.ui.components.LocalFrancaSounds
import kotlinx.coroutines.awaitCancellation

private enum class RegisterPicker { ACCOUNT, CATEGORY, DESTINATION }

private val amountCharacters = Regex("[0-9.,]*")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickAddSheet(
    data: FinanceState,
    editing: TransactionEntity?,
    initialDay: Long? = null,
    sourceShortcut: FavoriteEntity? = null,
    repeated: TransactionEntity? = null,
    proposal: TransactionEntity? = null,
    initialAccountId: Long? = null,
    initialIncome: Boolean = false,
    startVoice: Boolean = false,
    confirmVoice: (suspend (VoiceCommand) -> String?)? = null,
    voiceSaved: (String) -> Unit = {},
    saving: Boolean = false,
    favoriteOnly: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity?, String, Long, Long, Long?, String, Boolean, Long?, Long?) -> Unit,
    onDelete: (TransactionEntity) -> Unit
) {
    // Repeating starts a new manual entry. Never copy receipt, recipient, date or operation IDs.
    val initialEntry = editing ?: proposal ?: repeated
    var type by rememberSaveable(initialEntry?.id, favoriteOnly) {
        mutableStateOf(if (initialIncome || initialEntry?.type == EntryType.INCOME) EntryType.INCOME else EntryType.EXPENSE)
    }
    var amount by rememberSaveable(initialEntry?.id, sourceShortcut?.id, stateSaver = TextFieldValue.Saver) {
        val initial = initialEntry?.amountCents ?: sourceShortcut?.amountCents
        mutableStateOf(amountAtEnd(initial?.let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}" }.orEmpty()))
    }
    var accountId by rememberSaveable(initialEntry?.id, sourceShortcut?.id, initialAccountId) {
        mutableStateOf(initialEntry?.accountId ?: sourceShortcut?.accountId ?: initialAccountId ?: data.defaultAccountId)
    }
    var categoryId by rememberSaveable(initialEntry?.id, sourceShortcut?.id) { mutableStateOf(initialEntry?.categoryId ?: sourceShortcut?.categoryId) }
    var note by rememberSaveable(initialEntry?.id, sourceShortcut?.id) { mutableStateOf((initialEntry?.note ?: sourceShortcut?.title).orEmpty()) }
    var voiceDay by rememberSaveable { mutableStateOf(initialDay) }
    var destination by rememberSaveable { mutableStateOf<Long?>(null) }
    var transcript by rememberSaveable { mutableStateOf<String?>(null) }
    val transfer = type == EntryType.TRANSFER
    val target = data.accounts.find { it.id == destination }
    val canDictate = editing == null && sourceShortcut == null && !favoriteOnly
    var addFavorite by rememberSaveable { mutableStateOf(false) }
    var detailsOpen by rememberSaveable(initialEntry?.id, sourceShortcut?.id) { mutableStateOf(initialEntry != null || sourceShortcut != null) }
    var amountEditable by rememberSaveable(sourceShortcut?.id) { mutableStateOf(sourceShortcut == null) }
    var picker by rememberSaveable { mutableStateOf<RegisterPicker?>(null) }
    var confirmDeletion by rememberSaveable { mutableStateOf(false) }
    var command by remember { mutableStateOf<VoiceCommand?>(null) }
    var launchVoice by rememberSaveable { mutableStateOf(startVoice) }
    var padOpen by rememberSaveable { mutableStateOf(amountEditable && !startVoice) }
    val hasDraft = amount.text.isNotBlank() || note.isNotBlank() || categoryId != null
    fun finishCommand(message: String?) {
        command = null
        if (!hasDraft) onDismiss()
        if (message != null) voiceSaved(message)
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving || it != SheetValue.Hidden })
    val cents = Money.parse(amount.text)
    val account = data.accounts.find { it.id == accountId }
        ?: data.accounts.find { it.id == data.defaultAccountId } ?: data.accounts.firstOrNull()
    val categories = remember(data.categories, type) { data.categories.filter { it.type == type } }
    val category = categories.find { it.id == categoryId }
    val suggestion = if (data.archive != null && categoryId == null && editing == null && cents != null) {
        key(data.revision, type, cents, categories) {
            produceState<CategoryEntity?>(null) {
                val id = data.archive.suggestion(type, cents)
                value = categories.find { it.id == id }
            }.value
        }
    } else remember(data.transactions, categories, cents, type, categoryId, editing) {
        if (editing != null || categoryId != null) null
        else suggestCategory(data.transactions, categories, type, cents)
    }
    val frequent = if (data.archive != null) {
        key(data.revision, type, categories) {
            produceState<List<CategoryEntity>>(emptyList()) {
                val counts = data.archive.frequencies(type).associate { it.categoryId to it.count }
                value = categories.filter { it.id in counts }.sortedByDescending { counts.getValue(it.id) }.take(4)
            }.value
        }
    } else remember(data.transactions, categories, type) {
        val counts = data.transactions.asSequence().filter { it.type == type }
            .mapNotNull { it.categoryId }.groupingBy { it }.eachCount()
        categories.filter { it.id in counts }.sortedByDescending { counts.getValue(it.id) }.take(4)
    }
    val canAddFavorite = !favoriteOnly && editing == null && sourceShortcut == null && type == EntryType.EXPENSE
    val title = when {
        editing != null -> "Editar movimiento"
        proposal != null -> "Revisar movimiento"
        repeated != null -> "Repetir movimiento"
        favoriteOnly -> "Nuevo atajo"
        sourceShortcut != null -> sourceShortcut.title
        else -> "Registrar"
    }
    val saveLabel = when {
        saving -> "Guardando…"
        favoriteOnly -> "Guardar atajo"
        editing != null -> "Guardar cambios"
        transfer -> "Guardar transferencia"
        type == EntryType.INCOME -> "Guardar ingreso"
        else -> "Guardar gasto"
    }
    val playSound = LocalFrancaSounds.current

    ModalBottomSheet(
        onDismissRequest = { if (picker == null) onDismiss() else picker = null },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
        dragHandle = null,
        // Only the fields and keypad scroll. Passing their fling to the sheet moves the save bar.
        sheetGesturesEnabled = false
    ) {
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        fun togglePad(open: Boolean) {
            focus.clearFocus()
            keyboard?.hide()
            padOpen = open
        }
        BackHandler(enabled = padOpen && picker == null) { togglePad(false) }

        fun openPicker(next: RegisterPicker) {
            playSound(FrancaCue.TAP)
            focus.clearFocus()
            keyboard?.hide()
            picker = next
        }

        BackHandler(enabled = picker != null) {
            focus.clearFocus()
            keyboard?.hide()
            picker = null
        }
        val panel = Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding().padding(top = 8.dp)
        when (picker) {
            RegisterPicker.ACCOUNT -> {
                RegisterAccountPicker(data.accounts, account?.id, onDismiss = { picker = null },
                    modifier = panel, onSelect = { id -> accountId = id; picker = null })
                return@ModalBottomSheet
            }
            RegisterPicker.DESTINATION -> {
                RegisterAccountPicker(data.accounts.filter { it.id != account?.id }, destination,
                    onDismiss = { picker = null }, modifier = panel, title = "Cuenta de destino",
                    onSelect = { destination = it; picker = null })
                return@ModalBottomSheet
            }
            RegisterPicker.CATEGORY -> {
                RegisterCategoryPicker(categories, categoryId,
                    registrationContext = "Registrar · ${if (type == EntryType.INCOME) "Ingreso" else "Gasto"}",
                    onSelect = { categoryId = it; picker = null }, onDismiss = { picker = null },
                    suggestion = suggestion, modifier = panel)
                return@ModalBottomSheet
            }
            null -> Unit
        }
        Column(panel) {
            RegisterHeader(title, stringResource(R.string.register_cerrar_registro), onDismiss, enabled = !saving) {
                if (canDictate) ManualVoiceButton(!saving, autoStart = launchVoice,
                    hint = "Gasté 15 en almuerzo y 3 en pasaje", onStart = {
                    launchVoice = false
                    padOpen = false
                    focus.clearFocus()
                    keyboard?.hide()
                }) { phrase ->
                    if (confirmVoice != null) {
                        val next = VoiceCommands.parse(phrase, data, accountId)
                        if (next != null) {
                            command = next
                            return@ManualVoiceButton true
                        }
                    }
                    val draft = ManualVoice.parse(phrase, data) ?: return@ManualVoiceButton false
                    type = draft.type
                    amount = amountAtEnd("${draft.cents / 100}.${(draft.cents % 100).toString().padStart(2, '0')}")
                    accountId = draft.account ?: initialAccountId ?: data.defaultAccountId ?: data.accounts.firstOrNull()?.id
                    destination = draft.destination
                    categoryId = draft.category
                    note = draft.concept.take(160)
                    detailsOpen = note.isNotEmpty()
                    addFavorite = false
                    voiceDay = draft.day.toEpochDay()
                    transcript = phrase
                    true
                }
            }
            if (!favoriteOnly && !transfer) {
                Box(Modifier.fillMaxWidth().padding(horizontal = FrancaSize.gutter, vertical = 4.dp)) {
                    MovementTypes(type, enabled = !saving) { next ->
                        if (type != next) {
                            playSound(FrancaCue.TAP)
                            type = next
                            categoryId = null
                        }
                    }
                }
            }
            RegisterBody(padOpen, amount, !saving, onKey = { amount = amount.editAmount(it) }) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState(), overscrollEffect = null)
                        .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    transcript?.let { phrase ->
                        Text("«$phrase»", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (voiceDay != null) {
                        val date = LocalDate.ofEpochDay(requireNotNull(voiceDay))
                        val today = LocalDate.now()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (transfer) "Transferencia" else "Revisa el movimiento", Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall)
                            val context = androidx.compose.ui.platform.LocalContext.current
                            TextButton(enabled = !saving, onClick = {
                                android.app.DatePickerDialog(context, { _, y, m, d ->
                                    voiceDay = LocalDate.of(y, m + 1, d).toEpochDay()
                                }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                                    datePicker.maxDate = System.currentTimeMillis()
                                    show()
                                }
                            }) {
                                Text(when (date) {
                                    today -> "Hoy"
                                    today.minusDays(1) -> "Ayer"
                                    else -> date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                                })
                            }
                        }
                    }
                    RegisterAmount(amount, { amount = it }, enabled = !saving, editable = amountEditable,
                        padOpen = padOpen, onToggle = { amountEditable = true; togglePad(it) },
                        onFocus = { padOpen = true })
                    RegisterRow(
                        title = when {
                            account == null -> "Elegir cuenta"
                            type == EntryType.INCOME -> "A ${account.name}"
                            else -> "Desde ${account.name}"
                        },
                        icon = Icons.Outlined.AccountBalanceWallet,
                        actionLabel = "Elegir cuenta",
                        enabled = !saving && data.accounts.isNotEmpty(),
                        onClick = { openPicker(RegisterPicker.ACCOUNT) }
                    )
                    if (!transfer && !favoriteOnly && initialEntry == null && sourceShortcut == null &&
                        data.transactions.isEmpty() && amount.text.isBlank()) {
                        Text("Usa soles (S/). La cuenta solo identifica dónde registras tu dinero.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (transfer) RegisterRow(
                        title = target?.let { "A ${it.name}" } ?: "Elegir destino",
                        icon = Icons.Outlined.AccountBalanceWallet,
                        enabled = !saving, onClick = { openPicker(RegisterPicker.DESTINATION) }
                    ) else RegisterCategoryField(
                        category = category,
                        enabled = !saving,
                        onClick = { openPicker(RegisterPicker.CATEGORY) }
                    )
                    if (!transfer && sourceShortcut == null && (suggestion != null || frequent.isNotEmpty())) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (suggestion != null) {
                                key("suggested") {
                                    SuggestionChip(
                                        onClick = { categoryId = suggestion.id }, enabled = !saving,
                                        modifier = Modifier.heightIn(min = FrancaSize.touch),
                                        label = { Text("Sugerida · ${suggestion.name}") },
                                        icon = { Icon(Icons.Outlined.Lightbulb, null, Modifier.size(16.dp)) }
                                    )
                                }
                            }
                            frequent.filter { it.id != suggestion?.id }.forEach { item ->
                                FilterChip(selected = categoryId == item.id, onClick = { categoryId = item.id },
                                    enabled = !saving, modifier = Modifier.heightIn(min = FrancaSize.touch),
                                    label = { Text(item.name) },
                                    leadingIcon = { Icon(categoryIcon(item), null, Modifier.size(16.dp)) })
                            }
                        }
                    }
                    if (sourceShortcut != null) {
                        ShortcutDetails(note, { note = it.take(160) }, detailsOpen, enabled = !saving, onNoteFocus = { padOpen = false }) {
                            detailsOpen = !detailsOpen
                        }
                    } else if (!favoriteOnly) {
                        RegisterRow(
                            title = stringResource(if (detailsOpen) R.string.register_hide_note else R.string.register_add_note),
                            icon = Icons.AutoMirrored.Outlined.Notes,
                            description = null,
                            expanded = detailsOpen,
                            enabled = !saving,
                            onClick = { detailsOpen = !detailsOpen; togglePad(false) }
                        )
                    }
                    if (sourceShortcut == null && (favoriteOnly || detailsOpen)) {
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it.take(if (favoriteOnly) 35 else 160) },
                            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) padOpen = false },
                            label = { Text(if (favoriteOnly) "Nombre del atajo (opcional)" else "Nota (opcional)") },
                            placeholder = { Text(stringResource(R.string.register_ej_pasaje_desayuno_mercado)) },
                            singleLine = true,
                            enabled = !saving,
                            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface)
                        )
                    }
                    if (canAddFavorite) {
                        Row(Modifier.fillMaxWidth().heightIn(min = FrancaSize.touch)
                            .toggleable(value = addFavorite, enabled = !saving, role = Role.Switch) { addFavorite = it },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.register_guardar_como_atajo), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Switch(checked = addFavorite, onCheckedChange = null, enabled = !saving)
                        }
                    }
                    if (editing != null) {
                        TextButton(onClick = { focus.clearFocus(); keyboard?.hide(); confirmDeletion = true },
                            enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.register_eliminar_movimiento), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            val savePress = rememberPressSource()
            Button(
                interactionSource = savePress,
                onClick = {
                    if (cents != null && account != null) {
                        val occurredAt = voiceDay?.let { day ->
                            val now = ZonedDateTime.now()
                            LocalDate.ofEpochDay(day).atTime(now.toLocalTime()).atZone(now.zone).toInstant().toEpochMilli()
                        }
                        onSave(editing, type, cents, account.id, category?.id, note, addFavorite && canAddFavorite,
                            target?.id, occurredAt)
                    }
                },
                enabled = cents != null && account != null && !saving && (!transfer || (target != null && target != account)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = FrancaSize.gutter, vertical = 10.dp).heightIn(min = FrancaSize.action).pressFeedback(savePress),
                shape = MaterialTheme.shapes.medium
            ) { Text(saveLabel) }
        }
    }

    command?.let { pending ->
        if (confirmVoice != null) VoiceReview(pending, data, confirmVoice, ::finishCommand)
    }

    if (confirmDeletion && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDeletion = false },
            title = { Text(stringResource(R.string.register_eliminar_movimiento)) },
            text = { Text(stringResource(R.string.register_puedes_deshacer_esta_accion_durante_unos_segundos)) },
            confirmButton = {
                TextButton(onClick = { confirmDeletion = false; onDelete(editing) }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeletion = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

@Composable
internal fun RegisterSheetHandle() {
    Box(Modifier.padding(top = 9.dp, bottom = 8.dp).size(width = 34.dp, height = 4.dp)
        .background(MaterialTheme.colorScheme.inverseOnSurface, CircleShape))
}

@Composable
internal fun RegisterHeader(title: String, closeLabel: String, onClose: () -> Unit, enabled: Boolean = true, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        action()
        IconButton(onClick = onClose, enabled = enabled) {
            Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Close, closeLabel, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun MovementTypes(type: String, enabled: Boolean, onSelect: (String) -> Unit) {
    val offset by androidx.compose.animation.core.animateFloatAsState(
        if (type == EntryType.INCOME) 1f else 0f, androidx.compose.animation.core.tween(FrancaTiming.selection), label = "Selector")
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium).padding(3.dp)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(.5f)
                .graphicsLayer { translationX = size.width * offset }
                .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small))
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            listOf(EntryType.EXPENSE to "Gasto", EntryType.INCOME to "Ingreso").forEach { (value, label) ->
                val selected = type == value
                val color by androidx.compose.animation.animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                    label = "Tipo de movimiento")
                Row(
                    Modifier.weight(1f).heightIn(min = FrancaSize.touch).clip(MaterialTheme.shapes.small)
                        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(value) })
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (value == EntryType.INCOME) Icons.Outlined.SouthWest else Icons.Outlined.NorthEast,
                        contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Text(label, color = color, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun RegisterAmount(
    value: TextFieldValue, onChange: (TextFieldValue) -> Unit, enabled: Boolean,
    editable: Boolean = true, padOpen: Boolean, onToggle: (Boolean) -> Unit, onFocus: () -> Unit
) {
    val amount = value.text
    // Editing with the fixed pad should never leave the changing number off screen.
    val amountView = remember { BringIntoViewRequester() }
    var lastAmount by remember { mutableStateOf(amount) }
    LaunchedEffect(amount) {
        val changed = lastAmount != amount
        lastAmount = amount
        if (changed && padOpen) amountView.bringIntoView()
    }
    val invalid = amount.isNotEmpty() && Money.parse(amount) == null &&
        !(padOpen && (amount.endsWith('.') || amount.endsWith(',') || amount in listOf("0", "0.0", "0,0")))
    val colors = MaterialTheme.colorScheme
    val amountStyle = MaterialTheme.typography.displayMedium.copy(color = colors.onSurface,
        fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)
    val currencyStyle = MaterialTheme.typography.titleLarge
    val fill by androidx.compose.animation.animateColorAsState(
        if (padOpen) colors.primary.copy(alpha = .08f) else colors.surface, label = "Fondo del monto")
    Column(Modifier.fillMaxWidth().background(fill, MaterialTheme.shapes.large)
        .padding(horizontal = 14.dp).padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.register_monto), Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge, color = colors.primary)
            if (!editable) {
                TextButton(onClick = { onToggle(true) }, enabled = enabled) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.register_editar))
                }
            } else {
                if (amount.isNotEmpty()) IconButton(onClick = { onChange(amountAtEnd("")) }, enabled = enabled) {
                    Icon(Icons.Outlined.Cancel, "Borrar monto", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { onToggle(!padOpen) }, enabled = enabled) {
                    Icon(if (padOpen) Icons.Outlined.KeyboardHide else Icons.Outlined.Keyboard,
                        if (padOpen) "Ocultar teclado" else "Mostrar teclado", tint = colors.primary)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().bringIntoViewRequester(amountView)) {
            val measurer = rememberTextMeasurer()
            val displayAmount = GroupedRegisterAmount.filter(AnnotatedString(amount.ifEmpty { "0.00" })).text.text
            val prefixWidth = with(LocalDensity.current) { 8.dp.roundToPx() } +
                measurer.measure("S/", currencyStyle, softWrap = false).size.width
            val availableWidth = constraints.maxWidth - prefixWidth
            val textStyle = remember(measurer, displayAmount, amountStyle, availableWidth) {
                sequenceOf(amountStyle, amountStyle.copy(fontSize = 32.sp, lineHeight = TextUnit.Unspecified),
                    amountStyle.copy(fontSize = 24.sp, lineHeight = TextUnit.Unspecified))
                    .firstOrNull { measurer.measure(displayAmount, it, softWrap = false).size.width <= availableWidth }
                    ?: amountStyle.copy(fontSize = 20.sp, lineHeight = TextUnit.Unspecified)
            }
            // Keep native selection, paste and accessibility, with no second keyboard over the pad.
            InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                BasicTextField(
                    value = value, onValueChange = {
                        if (it.text.length <= 12 && amountCharacters.matches(it.text)) onChange(it)
                    },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused && editable) onFocus() }
                        .semantics { contentDescription = "Monto" },
                    enabled = enabled, readOnly = !editable, singleLine = true, textStyle = textStyle,
                    visualTransformation = GroupedRegisterAmount,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { field ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 53.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.register_s), color = colors.primary, style = currencyStyle)
                            Box(Modifier.weight(1f)) {
                                if (amount.isEmpty()) Text(displayAmount, style = textStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                field()
                            }
                        }
                    }
                )
            }
        }
        if (invalid) {
            Text(stringResource(R.string.register_escribe_un_monto_mayor_que_cero_con_hasta), Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ShortcutDetails(note: String, onNoteChange: (String) -> Unit, expanded: Boolean, enabled: Boolean, onNoteFocus: () -> Unit, onToggle: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(FrancaSize.divider, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            RegisterRow(title = stringResource(if (expanded) R.string.register_hide_note else R.string.register_add_note), icon = Icons.AutoMirrored.Outlined.Notes, enabled = enabled,
                description = "Nota y Guardar como atajo", expanded = expanded, framed = false, onClick = onToggle)
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().heightIn(min = FrancaSize.touch).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.register_nota), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
                    BasicTextField(note, onNoteChange, Modifier.weight(1f).onFocusChanged { if (it.isFocused) onNoteFocus() }.semantics { contentDescription = "Nota" },
                        enabled = enabled, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().heightIn(min = FrancaSize.touch).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.register_guardar_como_atajo), Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.register_ya_es_un_atajo), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

internal enum class PaymentAccountField(val label: String, val pickerTitle: String) {
    ORIGIN("Cuenta de origen", "Elegir cuenta de origen"),
    DESTINATION("Cuenta de destino", "Elegir cuenta de destino")
}

@Composable
internal fun RegisterPaymentAccountField(
    field: PaymentAccountField, account: AccountEntity?, enabled: Boolean, onClick: () -> Unit
) {
    RegisterRow(
        title = field.label,
        icon = Icons.Outlined.AccountBalanceWallet,
        description = account?.name ?: "Elegir cuenta",
        enabled = enabled,
        onClick = onClick
    )
}

@Composable
internal fun RegisterCategoryField(category: CategoryEntity?, enabled: Boolean, onClick: () -> Unit) {
    RegisterRow(
        title = "Categoría",
        icon = category?.let(::categoryIcon) ?: Icons.Outlined.Category,
        value = category?.name ?: "Opcional",
        enabled = enabled,
        onClick = onClick
    )
}

@Composable
internal fun RegisterRow(
    title: String, icon: ImageVector, enabled: Boolean,
    value: String? = null, description: String? = null, expanded: Boolean? = null, actionLabel: String? = null, framed: Boolean = true,
    onClick: () -> Unit
) {
    val press = rememberPressSource()
    Surface(
        onClick = onClick, enabled = enabled, interactionSource = press,
        modifier = Modifier.fillMaxWidth().pressFeedback(press).semantics {
            if (expanded != null) stateDescription = if (expanded) "Expandido" else "Contraído"
            role = Role.Button
            if (actionLabel != null) onClick(label = actionLabel, action = null)
        },
        shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface,
        border = if (framed) BorderStroke(FrancaSize.divider, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Row(Modifier.heightIn(min = 49.dp).padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall),
                contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
                if (description != null) Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (value != null) {
                Text(value, Modifier.widthIn(max = 124.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (expanded == null) Icons.AutoMirrored.Outlined.KeyboardArrowRight else Icons.Outlined.ExpandMore,
                contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp).expandArrow(expanded == true))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RegisterAccountSheet(
    accounts: List<AccountEntity>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    title: String = "Elegir cuenta",
    onSelect: (Long) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background) {
        RegisterAccountPicker(accounts, selectedId, onDismiss, title = title, onSelect = onSelect)
    }
}

@Composable
private fun RegisterAccountPicker(
    accounts: List<AccountEntity>, selectedId: Long?, onDismiss: () -> Unit,
    modifier: Modifier = Modifier, title: String = "Elegir cuenta", onSelect: (Long) -> Unit
) {
    Column(modifier.fillMaxWidth()) {
        RegisterHeader(title, stringResource(R.string.register_cerrar_cuentas), onDismiss)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).selectableGroup(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(accounts, key = { it.id }) { account ->
                val selected = account.id == selectedId
                Row(Modifier.fillMaxWidth().heightIn(min = FrancaSize.action).clip(MaterialTheme.shapes.small)
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                    .selectable(selected, role = Role.RadioButton, onClick = { onSelect(account.id) })
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.AccountBalanceWallet, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(account.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (selected) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

internal object GroupedRegisterAmount : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val original = text.text
        val integerEnd = original.indexOfFirst { it == '.' || it == ',' }.let { if (it < 0) original.length else it }
        val forward = IntArray(original.length + 1)
        val display = buildString {
            original.forEachIndexed { index, char ->
                if (index in 1 until integerEnd && (integerEnd - index) % 3 == 0) append(' ')
                forward[index] = length
                append(char)
            }
            forward[original.length] = length
        }
        return TransformedText(AnnotatedString(display),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = forward[offset]
                override fun transformedToOriginal(offset: Int): Int {
                    val index = forward.binarySearch(offset)
                    return if (index >= 0) index else -index - 1
                }
            }
        )
    }
}
