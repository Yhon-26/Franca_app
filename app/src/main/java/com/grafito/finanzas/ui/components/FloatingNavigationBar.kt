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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import com.grafito.finanzas.ui.theme.FrancaSize
import com.grafito.finanzas.ui.theme.FrancaTiming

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
    Surface(color = colors.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(color = colors.outlineVariant)
            BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                val labelsFit = maxWidth >= 320.dp && LocalDensity.current.fontScale <= 1.15f
                Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    destinations.forEachIndexed { index, destination ->
                        if (index == destinations.size / 2 && onRegister != null) {
                            val touch = remember { MutableInteractionSource() }
                            val pressed by touch.collectIsPressedAsState()
                            val scale by animateFloatAsState(if (pressed) .94f else 1f,
                                tween(FrancaTiming.feedback), label = "Registrar")
                            Box(Modifier.size(FrancaSize.action).graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(CircleShape).background(colors.primary)
                                .combinedClickable(interactionSource = touch, indication = ripple(), role = Role.Button,
                                    onLongClickLabel = "Abrir acciones rápidas", onLongClick = onExpand,
                                    onClick = onRegister), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Add, stringResource(R.string.action_register_movement),
                                    Modifier.size(30.dp), tint = colors.onPrimary)
                            }
                        }
                        // Fixed widths keep the register action centred as tabs change.
                        val weight = if (!labelsFit) 1f else when (index) {
                            0 -> .76f
                            1 -> 1.24f
                            else -> 1f
                        }
                        NavigationTab(Modifier.weight(weight), destination, index == selectedIndex, labelsFit) {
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

@Composable
private fun NavigationTab(
    modifier: Modifier,
    destination: NavigationDestination,
    selected: Boolean,
    labelsFit: Boolean,
    onSelect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val foreground by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant,
        tween(FrancaTiming.selection), label = "Destino activo")
    Column(
        modifier.heightIn(min = 56.dp).clip(MaterialTheme.shapes.small)
            .selectable(selected, role = Role.Tab, onClick = { if (!selected) onSelect() })
            .semantics { contentDescription = destination.label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(44.dp, 30.dp)
            .background(if (selected) colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
            Icon(if (selected) destination.activeIcon else destination.icon, null,
                tint = foreground, modifier = Modifier.size(FrancaSize.icon))
        }
        if (labelsFit) {
            Text(destination.label, Modifier.semantics { hideFromAccessibility() }, color = foreground,
                style = MaterialTheme.typography.labelSmall,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp, stepSize = .5.sp),
                maxLines = 1)
        }
    }
}
