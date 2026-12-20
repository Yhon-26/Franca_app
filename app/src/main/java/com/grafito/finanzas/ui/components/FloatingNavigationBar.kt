package com.grafito.finanzas.ui.components

import com.grafito.finanzas.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class NavigationDestination(val label: String, val icon: ImageVector, val activeIcon: ImageVector = icon)

@Composable
fun FloatingNavigationBar(
    destinations: List<NavigationDestination>,
    selectedIndex: Int,
    onRegister: (() -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    onSelect: (Int) -> Unit
) {
    val playSound = LocalFrancaSounds.current
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val width = minOf(maxWidth, 440.dp)
        val labelsFit = width >= 320.dp && LocalDensity.current.fontScale <= 1.1f
        val hasSelection = selectedIndex in destinations.indices
        val middle = destinations.size / 2
        val gap = if (onRegister != null) 66.dp else 0.dp
        val half = (width - 12.dp - gap) / 2
        // Keep both neighbouring tabs at least 48 dp wide when the active label expands.
        val weight = if (labelsFit) (half / 48.dp - 1f).coerceIn(1f, 1.78f) else 1f
        val right = selectedIndex >= middle
        val slots = if (right) destinations.size - middle else middle
        val slot = half / (slots - 1 + weight)
        val left = 6.dp + (if (right) half + gap else 0.dp) + slot * (if (right) selectedIndex - middle else selectedIndex)
        val position by animateDpAsState(if (hasSelection) left else 6.dp, tween(245), label = "Destino")
        val opacity by animateFloatAsState(if (hasSelection) 1f else 0f, tween(115), label = "Indicador")
        Surface(Modifier.width(width), shape = CircleShape, color = colors.inverseSurface, shadowElevation = 7.dp) {
            Row(
                Modifier.fillMaxWidth().drawBehind {
                    val inset = 5.dp.toPx()
                    val pillWidth = (slot * weight - 2.dp).toPx()
                    val x = position.toPx() + 1.dp.toPx()
                    drawRoundRect(colors.secondaryContainer, Offset(
                        if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) x else size.width - x - pillWidth,
                        inset), Size(pillWidth, size.height - inset * 2), CornerRadius(size.height / 2), alpha = opacity)
                }.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (side in 0..1) {
                    if (side == 1 && onRegister != null) {
                        Box(Modifier.width(gap), contentAlignment = Alignment.Center) {
                            val touch = remember { MutableInteractionSource() }
                            val pressed by touch.collectIsPressedAsState()
                            val scale by animateFloatAsState(if (pressed) .90f else 1f, spring(stiffness = 580f), label = "Registrar")
                            Box(Modifier.size(54.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(CircleShape).background(colors.primary)
                                .combinedClickable(interactionSource = touch, indication = ripple(), role = Role.Button,
                                    onLongClickLabel = "Abrir acciones rápidas", onLongClick = onExpand,
                                    onClick = onRegister), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Add, stringResource(R.string.action_register_movement),
                                    Modifier.size(32.dp), tint = colors.onPrimary)
                            }
                        }
                    }
                    Row(Modifier.weight(1f).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                        for (index in (if (side == 0) 0 until middle else middle until destinations.size)) {
                            val selected = index == selectedIndex
                            NavigationTab(Modifier.weight(if (selected) weight else 1f), destinations[index],
                                selected, labelsFit) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                playSound(FrancaCue.TAP)
                                onSelect(index)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationTab(
    modifier: Modifier,
    destination: NavigationDestination,
    selected: Boolean,
    labelsFit: Boolean,
    onSelect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val foreground by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.inverseOnSurface,
        tween(170), label = "Icono de pestaña")
    val emphasis by animateFloatAsState(if (selected) 1f else .91f, tween(200), label = "Selección")
    Box(
        modifier.heightIn(min = 54.dp).clip(CircleShape)
            .selectable(selected, role = Role.Tab, onClick = { if (!selected) onSelect() })
            .semantics { contentDescription = destination.label }.padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (selected) destination.activeIcon else destination.icon, null, tint = foreground, modifier = Modifier.size(if (selected && labelsFit) 21.dp else 26.dp)
                .graphicsLayer { scaleX = emphasis; scaleY = emphasis })
            if (selected && labelsFit) {
                Text(destination.label, Modifier.semantics { hideFromAccessibility() }, color = foreground,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.sp),
                    maxLines = 1)
            }
        }
    }
}
