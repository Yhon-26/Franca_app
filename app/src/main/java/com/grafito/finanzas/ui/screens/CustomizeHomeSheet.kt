package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.grafito.finanzas.model.HomeLayout
import com.grafito.finanzas.model.HomeSection
import kotlinx.coroutines.launch

private val HomeSection.title get() = when (this) {
    HomeSection.BUDGET -> "Presupuesto diario"
    HomeSection.SHORTCUTS -> "Atajos"
    HomeSection.RECENT -> "Últimos movimientos"
    HomeSection.DEBTS -> "Deudas y préstamos"
    HomeSection.GOALS -> "Metas de ahorro"
    HomeSection.CALENDAR -> "Próximos pagos"
    HomeSection.SETUP -> "Configurar avisos"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomizeHomeSheet(initial: HomeLayout, onDismiss: () -> Unit, onSave: suspend (HomeLayout) -> Boolean) {
    var encoded by rememberSaveable { mutableStateOf(initial.encode()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val layout = remember(encoded) { HomeLayout.decode(encoded) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    fun update(value: HomeLayout) {
        if (!saving && value.encode() != encoded) {
            encoded = value.encode()
            failed = false
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { !saving || it != SheetValue.Hidden }),
        containerColor = colors.background,
        dragHandle = { RegisterSheetHandle() }
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 840.dp).fillMaxHeight(.93f)) {
            Row(Modifier.padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Personalizar Inicio", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                IconButton(enabled = !saving, onClick = onDismiss) { Icon(Icons.Outlined.Close, "Cancelar cambios") }
            }
            LazyColumn(Modifier.weight(1f).testTag("home-sections"), contentPadding = PaddingValues(horizontal = FrancaSize.gutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item("balance") {
                    Text("Tarjeta de saldo", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (compact in listOf(false, true)) {
                            val active = layout.compact == compact
                            val fill by animateColorAsState(if (active) colors.primary else colors.surface, label = "Estilo de saldo")
                            val ink = if (active) colors.onPrimary else colors.onSurface
                            Column(Modifier.weight(1f).clip(shape).background(fill)
                                .selectable(active, enabled = !saving, role = Role.RadioButton) { update(layout.copy(compact = compact)) }
                                .padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.height(36.dp), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                                    Box(Modifier.fillMaxWidth(.35f).height(4.dp).background(ink.copy(.55f), shape))
                                    Box(Modifier.fillMaxWidth(.72f).height(9.dp).background(ink, shape))
                                    if (!compact) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        repeat(2) { Box(Modifier.weight(1f).height(5.dp).background(ink.copy(.55f), shape)) }
                                    }
                                }
                                Text(if (compact) "Compacta" else "Completa", color = ink, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    Text("Secciones", style = MaterialTheme.typography.titleMedium)
                    Text("Arrastra o toca el control de la izquierda para cambiar el orden.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                itemsIndexed(layout.order, key = { _, section -> section.name }) { index, section ->
                    var menu by remember { mutableStateOf(false) }
                    var dragging by remember { mutableStateOf(false) }
                    var offset by remember { mutableFloatStateOf(0f) }
                    var rowHeight by remember { mutableIntStateOf(0) }
                    val move by rememberUpdatedState<(Int) -> Boolean> { delta ->
                        // Several pointer events can arrive before the next composition.
                        val current = HomeLayout.decode(encoded)
                        val next = current.moved(section, delta)
                        update(next)
                        next != current
                    }
                    val visible = section !in layout.hidden
                    Surface(Modifier.fillMaxWidth().zIndex(if (dragging) 1f else 0f)
                        .then(if (dragging) Modifier else Modifier.animateItem())
                        .onSizeChanged { rowHeight = it.height }
                        .graphicsLayer { translationY = offset },
                        color = if (dragging) colors.secondaryContainer else colors.surface,
                        shadowElevation = if (dragging) 5.dp else 0.dp, shape = shape) {
                        Row(Modifier.padding(end = 10.dp).heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                IconButton(onClick = { menu = true }, enabled = !saving,
                                    modifier = Modifier.semantics {
                                        stateDescription = "Posición ${index + 1} de ${layout.order.size}"
                                        if (!saving) customActions = buildList {
                                            if (index > 0) add(CustomAccessibilityAction("Subir") { move(-1) })
                                            if (index < layout.order.lastIndex) add(CustomAccessibilityAction("Bajar") { move(1) })
                                        }
                                    }.pointerInput(section, saving) {
                                        if (saving) return@pointerInput
                                        val step = rowHeight + 8.dp.toPx()
                                        fun stop() { dragging = false; offset = 0f }
                                        detectVerticalDragGestures(
                                            onDragStart = { dragging = true },
                                            onDragEnd = ::stop, onDragCancel = ::stop
                                        ) { change, distance ->
                                            change.consume()
                                            offset += distance
                                            val direction = if (offset > 0f) 1 else -1
                                            while (kotlin.math.abs(offset) >= step * .58f) {
                                                if (move(direction)) offset -= direction * step
                                                else offset = 0f
                                            }
                                        }
                                    }) {
                                    Icon(Icons.Outlined.DragIndicator, "Mover ${section.title}", tint = colors.primary)
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Subir") }, enabled = index > 0,
                                        onClick = { menu = false; move(-1) })
                                    DropdownMenuItem(text = { Text("Bajar") }, enabled = index < layout.order.lastIndex,
                                        onClick = { menu = false; move(1) })
                                }
                            }
                            Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                                color = if (visible) colors.onSurface else colors.onSurfaceVariant)
                            Switch(checked = visible, onCheckedChange = { update(layout.toggle(section)) },
                                enabled = !saving, modifier = Modifier.semantics { contentDescription = "Mostrar ${section.title}" })
                        }
                    }
                }
                item("count") {
                    if (HomeSection.RECENT !in layout.hidden) {
                        Text("Movimientos visibles", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HomeLayout.counts.forEach { count ->
                                FilterChip(selected = layout.recentCount == count, enabled = !saving,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.primary,
                                        selectedLabelColor = colors.onPrimary
                                    ),
                                    onClick = { update(layout.copy(recentCount = count)) },
                                    label = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(count.toString()) } },
                                    modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    TextButton(onClick = { update(HomeLayout()) }, enabled = !saving && layout != HomeLayout()) {
                        Icon(Icons.Outlined.RestartAlt, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Restablecer diseño")
                    }
                }
            }
            if (failed) Text("No se pudo guardar el diseño. Inténtalo de nuevo.", Modifier.padding(horizontal = FrancaSize.gutter), color = colors.error)
            Button(onClick = {
                if (!saving) {
                    saving = true
                    scope.launch {
                        try { failed = !onSave(layout) } finally { saving = false }
                    }
                }
            }, enabled = !saving, modifier = Modifier.fillMaxWidth().padding(horizontal = FrancaSize.gutter, vertical = 10.dp).heightIn(min = FrancaSize.action)) {
                Text(if (saving) "Guardando…" else "Guardar diseño")
            }
        }
    }
}
