package com.grafito.finanzas.ui.components

import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal class MovementNotice(val message: String, val error: Boolean = false, val undo: (() -> Unit)? = null)

@Composable
internal fun MovementFeedbackHost(
    notice: MovementNotice, modifier: Modifier = Modifier, onDismiss: () -> Unit
) {
    val reveal = remember(notice) { Animatable(if (android.animation.ValueAnimator.areAnimatorsEnabled()) 0f else 1f) }
    LaunchedEffect(reveal) { reveal.animateTo(1f, tween(210)) }
    val timeout = if (notice.undo == null) 2_500L else 4_000L
    val duration = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        timeout, containsIcons = true, containsText = true, containsControls = true
    ) ?: timeout
    val dismiss = rememberUpdatedState(onDismiss)
    LaunchedEffect(notice, duration) {
        delay(duration)
        dismiss.value()
    }
    Surface(
        modifier = modifier.graphicsLayer {
            translationY = (-10).dp.toPx() * (1f - reveal.value)
            alpha = .5f + .5f * reveal.value
        }.semantics { liveRegion = LiveRegionMode.Polite }.widthIn(max = 344.dp).fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 3.dp
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(26.dp),
                shape = CircleShape,
                color = if (notice.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                contentColor = if (notice.error) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onTertiary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (notice.error) Icons.Outlined.Info else Icons.Outlined.Check, contentDescription = null, Modifier.size(16.dp))
                }
            }
            Text(notice.message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            notice.undo?.let { undo ->
                TextButton(
                    onClick = undo,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inverseOnSurface)
                ) { Text(stringResource(R.string.feedback_undo)) }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, stringResource(R.string.feedback_cerrar_aviso), Modifier.size(18.dp))
            }
        }
    }
}


@Composable
internal fun PaymentResultNotice(message: String, onFinish: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.TopCenter) {
        MovementFeedbackHost(remember(message) { MovementNotice(message) }, onDismiss = onFinish)
    }
}
