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
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.mutableFloatStateOf
import android.os.SystemClock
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
    // The ring follows the accessibility-adjusted deadline independently of the animation scale.
    val remaining = remember(notice, duration) { mutableFloatStateOf(1f) }
    val motion = android.animation.ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(notice, duration) {
        if (!motion || notice.undo == null || duration == Long.MAX_VALUE) {
            delay(duration)
        } else {
            val start = SystemClock.uptimeMillis()
            var elapsed = 0L
            while (elapsed < duration) {
                val tick = minOf(50L, duration - elapsed)
                delay(tick)
                // Catch up after a delayed frame without extending the time to undo.
                elapsed = maxOf(elapsed + tick, SystemClock.uptimeMillis() - start)
                remaining.floatValue = (1f - elapsed.toFloat() / duration).coerceAtLeast(0f)
            }
        }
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
            val colors = MaterialTheme.colorScheme
            val badge = if (notice.error) colors.error else colors.tertiary
            val ink = if (notice.error) colors.onError else colors.onTertiary
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (notice.undo != null && motion) {
                    Canvas(Modifier.size(30.dp)) {
                        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(colors.inverseOnSurface.copy(alpha = .22f), style = stroke)
                        drawArc(colors.inversePrimary, -90f, 360f * remaining.floatValue, false, style = stroke)
                    }
                }
                Box(Modifier.size(23.dp).graphicsLayer {
                    scaleX = .68f + .32f * reveal.value
                    scaleY = scaleX
                }.background(badge, CircleShape), contentAlignment = Alignment.Center) {
                    if (notice.error) Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = ink)
                    else Canvas(Modifier.size(16.dp)) {
                        val start = Offset(size.width * .13f, size.height * .51f)
                        val corner = Offset(size.width * .4f, size.height * .77f)
                        val end = Offset(size.width * .89f, size.height * .24f)
                        val progress = reveal.value
                        drawLine(ink, start, start + (corner - start) * (progress / .35f).coerceAtMost(1f),
                            2.dp.toPx(), StrokeCap.Round)
                        if (progress > .35f) drawLine(ink, corner, corner + (end - corner) * ((progress - .35f) / .65f),
                            2.dp.toPx(), StrokeCap.Round)
                    }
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
