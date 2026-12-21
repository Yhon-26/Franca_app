package com.grafito.finanzas.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal enum class QuickAction(val title: String, val icon: ImageVector) {
    VOICE("Franca Voz", Icons.Outlined.Mic),
    EXPENSE("Registrar gasto", Icons.Outlined.NorthEast),
    INCOME("Registrar ingreso", Icons.Outlined.SouthWest),
    TRANSFER("Transferencia", Icons.Outlined.SwapHoriz),
    RECEIPT("Importar comprobante", Icons.Outlined.FileOpen)
}

@Composable
internal fun QuickActions(visible: Boolean, onClose: () -> Unit, onAction: (QuickAction) -> Unit) {
    var mounted by remember { mutableStateOf(false) }
    if (!visible && !mounted) return
    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        LaunchedEffect(visible) { if (visible) mounted = true }
        val progress by animateFloatAsState(if (visible && mounted) 1f else 0f,
            tween(if (visible) 235 else 145), label = "Acciones rápidas",
            finishedListener = { if (it == 0f) mounted = false })
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null,
                onClick = onClose).clearAndSetSemantics {})
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp)
                .padding(bottom = 10.dp).widthIn(max = 360.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(Modifier.weight(1f, fill = false).fillMaxWidth().graphicsLayer {
                    transformOrigin = TransformOrigin(.5f, 1f)
                    scaleX = .82f + progress * .18f
                    scaleY = .82f + progress * .18f
                    translationY = (1f - progress) * 22.dp.toPx()
                    alpha = progress
                }.semantics { paneTitle = "Acciones rápidas" },
                    shape = MaterialTheme.shapes.extraLarge, color = colors.surface, shadowElevation = 12.dp) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                        QuickAction.entries.forEach { action ->
                            val voice = action == QuickAction.VOICE
                            val tint = when (action) {
                                QuickAction.INCOME -> colors.tertiary
                                QuickAction.EXPENSE -> colors.error
                                QuickAction.VOICE -> colors.onPrimary
                                else -> colors.primary
                            }
                            val back = when (action) {
                                QuickAction.INCOME -> colors.tertiaryContainer
                                QuickAction.EXPENSE -> colors.errorContainer
                                QuickAction.VOICE -> colors.onPrimary.copy(alpha = .16f)
                                else -> colors.primaryContainer
                            }
                            if (action == QuickAction.RECEIPT) HorizontalDivider(Modifier.padding(horizontal = 10.dp))
                            val press = rememberPressSource()
                            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).pressFeedback(press).clip(MaterialTheme.shapes.medium)
                                .background(if (voice) colors.primary else colors.surface)
                                .clickable(interactionSource = press, indication = androidx.compose.material3.ripple(), enabled = visible, role = Role.Button) { onAction(action) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(38.dp).background(back, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(action.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(action.title, style = if (voice) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                                        color = if (voice) colors.onPrimary else colors.onSurface)
                                    if (voice) Text("Dictar movimiento", color = colors.onPrimary, style = MaterialTheme.typography.bodySmall)
                                    if (action == QuickAction.RECEIPT) Text("Imagen o PDF", color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                FilledIconButton(onClick = onClose, modifier = Modifier.size(54.dp)) {
                    Icon(Icons.Outlined.Add, "Cerrar acciones rápidas", Modifier.size(32.dp).graphicsLayer {
                        rotationZ = 45f * progress
                    })
                }
            }
        }
    }
}
