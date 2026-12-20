package com.grafito.finanzas.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

@Composable
internal fun VoiceMeter(volume: Float) {
    val level by animateFloatAsState(volume, tween(95), label = "Nivel de voz")
    val blue = MaterialTheme.colorScheme.primary
    val motion = android.animation.ValueAnimator.areAnimatorsEnabled()
    Canvas(Modifier.size(144.dp, 48.dp)) {
        for (index in 0..16) {
            val distance = kotlin.math.abs(index - 8) / 8f
            val strength = (1f - distance * .8f) * (if (index % 2 == 0) 1f else .62f)
            val height = size.height * (.05f + strength * if (motion) level * .39f else .25f)
            val x = (index + 1) * size.width / 18
            drawLine(blue, Offset(x, center.y - height), Offset(x, center.y + height),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
