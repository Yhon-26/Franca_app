package com.grafito.finanzas.ui.components

import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

data class NavigationDestination(val label: String, val icon: ImageVector)

@Composable
fun FloatingNavigationBar(
    destinations: List<NavigationDestination>,
    selectedIndex: Int,
    onRegister: (() -> Unit)? = null,
    onSelect: (Int) -> Unit
) {
    val playSound = LocalFrancaSounds.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val labelsFit = maxWidth >= 320.dp && LocalDensity.current.fontScale <= 1.1f
        Surface(
            Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp
        ) {
            Row(
                Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onRegister != null) {
                    val middle = destinations.size / 2
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        for (index in 0 until middle) NavigationTab(Modifier.weight(if (index == selectedIndex && labelsFit) 1.78f else 1f), destinations[index],
                            index == selectedIndex, labelsFit) { playSound(FrancaCue.TAP); onSelect(index) }
                    }
                    val touch = remember { MutableInteractionSource() }
                    val pressed by touch.collectIsPressedAsState()
                    val press by animateFloatAsState(if (pressed) .90f else 1f, tween(110), label = "Registrar")
                    FloatingActionButton(onClick = onRegister, interactionSource = touch,
                        modifier = Modifier.size(54.dp).graphicsLayer { scaleX = press; scaleY = press },
                        shape = CircleShape, containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Icon(Icons.Outlined.Add, stringResource(R.string.action_register_movement), Modifier.size(31.dp))
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        for (index in middle until destinations.size) NavigationTab(Modifier.weight(if (index == selectedIndex && labelsFit) 1.78f else 1f), destinations[index],
                            index == selectedIndex, labelsFit) { playSound(FrancaCue.TAP); onSelect(index) }
                    }
                } else {
                    destinations.forEachIndexed { index, destination ->
                        NavigationTab(Modifier.weight(if (index == selectedIndex && labelsFit) 1.78f else 1f), destination, index == selectedIndex, labelsFit) {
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
    val background by animateColorAsState(
        if (selected) colors.secondaryContainer else Color.Transparent, label = "Pestaña seleccionada"
    )
    val foreground by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.inverseOnSurface,
        tween(170), label = "Icono de pestaña")
    val emphasis by animateFloatAsState(if (selected) 1f else .91f, tween(200), label = "Selección")
    Box(
        modifier.heightIn(min = 52.dp).padding(horizontal = 1.dp).clip(CircleShape).background(background)
            .selectable(selected, role = Role.Tab, onClick = { if (!selected) onSelect() })
            .semantics { contentDescription = destination.label }.padding(horizontal = 4.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(destination.icon, null, tint = foreground, modifier = Modifier.size(if (selected && labelsFit) 21.dp else 26.dp)
                .graphicsLayer { scaleX = emphasis; scaleY = emphasis })
            if (selected && labelsFit) {
                Text(destination.label, Modifier.semantics { hideFromAccessibility() }, color = foreground,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.sp),
                    maxLines = 1)
            }
        }
    }
}
