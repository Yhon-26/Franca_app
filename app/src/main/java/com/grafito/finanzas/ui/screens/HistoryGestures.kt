package com.grafito.finanzas.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.model.Money
import kotlin.math.abs

internal class HistoryActions(
    val repeat: (TransactionEntity) -> Unit,
    val delete: (TransactionEntity) -> Unit
)

@Composable
internal fun HistoryGestureRow(
    entry: TransactionEntity,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable (Modifier) -> Unit
) {
    val transfer = entry.type == EntryType.TRANSFER
    val label = if (transfer) "Detalles" else "Editar"
    val haptics = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 76.dp.toPx() }
    var drag by remember(entry) { mutableFloatStateOf(0f) }
    var tracking by remember(entry) { mutableStateOf(false) }
    val displacement by animateFloatAsState(drag.coerceIn(-threshold * 1.45f, threshold * 1.45f), if (tracking) snap() else spring(dampingRatio = 1f, stiffness = 550f),
        label = "Deslizar movimiento")
    val currentOpen by rememberUpdatedState(onOpen)
    val currentDelete by rememberUpdatedState(onDelete)
    val accessibility = Modifier.semantics {
        customActions = listOf(
            CustomAccessibilityAction("Opciones del movimiento") { onOptions(); true },
            CustomAccessibilityAction("Eliminar movimiento") { onDelete(); true }
        )
    }
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
        .pointerInput(entry, threshold) {
            fun reset() {
                tracking = false
                drag = 0f
            }
            detectHorizontalDragGestures(
                onDragStart = { tracking = true },
                onDragCancel = { reset() },
                onDragEnd = {
                    val distance = drag
                    reset()
                    // Only the release position matters. A fast flick alone never commits.
                    if (distance >= threshold) currentOpen()
                    else if (distance <= -threshold) currentDelete()
                }
            ) { change, distance ->
                change.consume()
                val next = drag + distance
                if (abs(drag) < threshold && abs(next) >= threshold) {
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
                drag = next
            }
        }
    ) {
        if (abs(displacement) > 1f) {
            val edit = displacement > 0
            val colors = MaterialTheme.colorScheme
            val ink = if (edit) colors.onPrimary else colors.onError
            val progress = (abs(displacement) / threshold).coerceAtMost(1f)
            Box(Modifier.matchParentSize().graphicsLayer { alpha = .5f + .5f * progress }
                .background(if (edit) colors.primary else colors.error),
                contentAlignment = if (edit) Alignment.CenterStart else Alignment.CenterEnd) {
                Column(Modifier.width(76.dp).graphicsLayer { alpha = progress },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(when {
                        !edit -> Icons.Outlined.DeleteOutline
                        transfer -> Icons.Outlined.SwapHoriz
                        else -> Icons.Outlined.Edit
                    }, null, tint = ink)
                    Text(if (edit) label else "Eliminar", style = MaterialTheme.typography.labelSmall, color = ink)
                }
            }
        }
        Box(Modifier.graphicsLayer { translationX = displacement }.background(MaterialTheme.colorScheme.background)) {
            content(accessibility)
        }
    }
}

@Composable
internal fun HistoryActionDialog(
    entry: TransactionEntity, description: String, deleting: Boolean, onDismiss: () -> Unit,
    onOpen: () -> Unit, onRepeat: () -> Unit, onRequestDelete: () -> Unit, onConfirm: () -> Unit
) {
    val transfer = entry.type == EntryType.TRANSFER
    val title = when {
        !deleting -> "Opciones"
        transfer -> "¿Eliminar transferencia?"
        else -> "¿Eliminar movimiento?"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(Money.format(entry.amountCents), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Text(description, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                if (deleting) {
                    Text(if (transfer) "Se ajustarán los saldos de ambas cuentas." else "Se ajustará el saldo de la cuenta.")
                } else {
                    HistoryAction(if (transfer) "Ver transferencia" else "Editar movimiento",
                        if (transfer) Icons.Outlined.SwapHoriz else Icons.Outlined.Edit, onOpen)
                    if (!transfer) HistoryAction("Repetir movimiento", Icons.Outlined.Replay, onRepeat)
                    HistoryAction("Eliminar", Icons.Outlined.DeleteOutline, onRequestDelete, destructive = true)
                }
            }
        },
        confirmButton = {
            if (deleting) Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError
            )) { Text("Eliminar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun HistoryAction(label: String, icon: ImageVector, onClick: () -> Unit, destructive: Boolean = false) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f), color = tint)
    }
}
