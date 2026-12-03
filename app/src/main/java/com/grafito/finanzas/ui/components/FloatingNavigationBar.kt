package com.grafito.finanzas.ui.components

import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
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
        val labelsFit = maxWidth >= 370.dp && LocalDensity.current.fontScale < 1.3f
        Surface(
            Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface
        ) {
            Row(
                Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onRegister != null) {
                    val middle = destinations.size / 2
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        for (index in 0 until middle) NavigationTab(Modifier.weight(1f), destinations[index],
                            index == selectedIndex, labelsFit) { playSound(FrancaCue.TAP); onSelect(index) }
                    }
                    FloatingActionButton(onClick = onRegister, modifier = Modifier.size(52.dp),
                        shape = CircleShape, containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Icon(Icons.Outlined.Add, stringResource(R.string.action_register_movement), Modifier.size(26.dp))
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        for (index in middle until destinations.size) NavigationTab(Modifier.weight(1f), destinations[index],
                            index == selectedIndex, labelsFit) { playSound(FrancaCue.TAP); onSelect(index) }
                    }
                } else {
                    destinations.forEachIndexed { index, destination ->
                        NavigationTab(Modifier.weight(1f), destination, index == selectedIndex, labelsFit) {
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
    val foreground = if (selected) colors.onSecondaryContainer else colors.inverseOnSurface
    Box(
        modifier.heightIn(min = 52.dp).padding(horizontal = 1.dp).clip(CircleShape).background(background)
            .selectable(selected, role = Role.Tab, onClick = { if (!selected) onSelect() })
            .semantics { contentDescription = destination.label }.padding(horizontal = 4.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (selected && labelsFit) {
            Text(destination.label, Modifier.semantics { hideFromAccessibility() }, color = foreground,
                style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else {
            Icon(destination.icon, null, tint = foreground, modifier = Modifier.size(22.dp))
        }
    }
}
