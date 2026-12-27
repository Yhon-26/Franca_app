package com.grafito.finanzas.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.Animatable
import com.grafito.finanzas.ui.theme.FrancaTiming
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

internal val LocalPageActive = compositionLocalOf { true }

/** Keep the outgoing screen visible briefly, but route input and Back to the new screen. */
@Composable
internal fun <T> FrancaPages(
    destination: T,
    modifier: Modifier = Modifier,
    forward: (T, T) -> Boolean,
    detail: Boolean = false,
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = destination,
        modifier = modifier.fillMaxSize().clipToBounds(),
        contentAlignment = Alignment.TopCenter,
        transitionSpec = {
            val direction = if (forward(initialState, targetState)) 1 else -1
            val duration = if (detail) FrancaTiming.detail else FrancaTiming.page
            if (!ValueAnimator.areAnimatorsEnabled()) {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            } else {
                val enter = slideInHorizontally(tween(duration, easing = FrancaTiming.curve)) {
                    direction * it / (if (detail) 6 else 10)
                } + fadeIn(tween(FrancaTiming.selection, delayMillis = 30))
                val exit = slideOutHorizontally(tween(FrancaTiming.selection, easing = FrancaTiming.curve)) {
                    -direction * it / 14
                } + fadeOut(tween(FrancaTiming.feedback))
                (enter togetherWith exit).using(null)
            }
        },
        label = "FrancaPages"
    ) { screen ->
        val active = screen == destination && LocalPageActive.current
        CompositionLocalProvider(LocalPageActive provides active) {
            Box(
                Modifier.fillMaxSize().then(
                    if (active) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                ),
                contentAlignment = Alignment.TopCenter
            ) { content(screen) }
        }
    }
}

/** Animate the incoming content while keeping only one destination active. */
@Composable
internal fun Modifier.francaPageEnter(destination: Any?, forward: Boolean = true, horizontal: Boolean = false): Modifier {
    val previous = remember { mutableStateOf(destination) }
    val progress = remember(destination) {
        Animatable(if (previous.value == destination || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f)
    }
    LaunchedEffect(progress) {
        previous.value = destination
        if (progress.value < 1f) {
            progress.animateTo(1f, tween(durationMillis = FrancaTiming.page, easing = FrancaTiming.curve))
        }
    }
    return graphicsLayer {
        val remaining = 1f - progress.value
        alpha = 1f - 0.36f * remaining
        if (horizontal) {
            translationX = (if (forward) 12.dp else (-12).dp).toPx() * remaining
        } else {
            translationY = (if (forward) 8.dp else (-8).dp).toPx() * remaining
        }
    }
}

/** Settle the final number in place. Never interpolate financial amounts. */
@Composable
internal fun Modifier.amountChange(value: String): Modifier {
    val previous = remember { mutableStateOf(value) }
    val reveal = remember(value) {
        Animatable(if (value == previous.value || !ValueAnimator.areAnimatorsEnabled()) 1f else 0f)
    }
    LaunchedEffect(value) {
        previous.value = value
        if (reveal.value < 1f) reveal.animateTo(1f, tween(FrancaTiming.selection, easing = FrancaTiming.curve))
    }
    return graphicsLayer {
        val delta = 1f - reveal.value
        translationY = 3.dp.toPx() * delta
        alpha = 1f - .22f * delta
    }
}

@Composable
internal fun rememberPressSource() = remember { MutableInteractionSource() }

/** Follow the control's real press and cancellation events without intercepting gestures. */
@Composable
internal fun Modifier.pressFeedback(source: MutableInteractionSource, depth: Float = .025f): Modifier {
    val pressed = source.collectIsPressedAsState().value
    val scale = animateFloatAsState(
        if (pressed) 1f - depth else 1f,
        if (pressed) tween(75) else spring(dampingRatio = .72f, stiffness = 650f),
        label = "Pulsación"
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
internal fun Modifier.expandArrow(expanded: Boolean): Modifier {
    val angle = animateFloatAsState(if (expanded) 180f else 0f, tween(FrancaTiming.page), label = "Desplegar")
    return graphicsLayer { rotationZ = angle.value }
}
