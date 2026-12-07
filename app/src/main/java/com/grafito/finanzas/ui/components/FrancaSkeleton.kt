package com.grafito.finanzas.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.R

internal enum class SkeletonLayout { SUMMARY, MOVEMENTS, FORM, COMPACT }

@Composable
internal fun FrancaSkeleton(layout: SkeletonLayout, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.loading_content)
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val pulse = if (motionScale > 0f) {
        rememberInfiniteTransition(label = "Carga").animateFloat(
            initialValue = 0.56f, targetValue = 0.94f,
            animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse), label = "Pulso"
        )
    } else null
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val shape = MaterialTheme.shapes.small
    Column(modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = description
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = pulse?.value ?: 0.8f
    }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (layout == SkeletonLayout.SUMMARY) {
            Spacer(Modifier.fillMaxWidth().height(144.dp).background(ink, MaterialTheme.shapes.large))
        }
        if (layout == SkeletonLayout.FORM || layout == SkeletonLayout.COMPACT) {
            Spacer(Modifier.fillMaxWidth(0.46f).height(14.dp).background(ink, shape))
            Spacer(Modifier.fillMaxWidth(0.72f).height(10.dp).background(ink, shape))
            if (layout == SkeletonLayout.FORM) {
                Spacer(Modifier.fillMaxWidth().height(54.dp).background(ink, shape))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(2) { Spacer(Modifier.weight(1f).height(38.dp).background(ink, shape)) }
                }
            }
        } else {
            repeat(3) { index ->
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.size(38.dp).background(ink, CircleShape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Spacer(Modifier.fillMaxWidth(if (index == 1) 0.54f else 0.72f).height(12.dp).background(ink, shape))
                        Spacer(Modifier.fillMaxWidth(0.42f).height(9.dp).background(ink, shape))
                    }
                    Spacer(Modifier.width(48.dp).height(12.dp).background(ink, shape))
                }
            }
        }
    }
}
