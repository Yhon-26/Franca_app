package com.grafito.finanzas.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.R

private const val SplashDurationMillis = 3_550f
private const val SymbolViewport = 120f
private val CopyEasing = CubicBezierEasing(.22f, 1f, .36f, 1f)
private val KnotEasing = CubicBezierEasing(.22f, 1.52f, .45f, 1f)

private data class StrokeReveal(
    val name: String,
    val startsAt: Int,
    val horizontal: Boolean,
    val fromEdge: Float,
    val toEdge: Float
)

private val strokeReveals = listOf(
    StrokeReveal("arch", 260, false, 8f, 116f),
    StrokeReveal("firstCord", 820, true, 34f, 92f),
    StrokeReveal("stem", 860, false, 34f, 101f),
    StrokeReveal("secondCord", 1020, true, 34f, 80f)
)

private data class KnotPop(val name: String, val x: Float, val y: Float, val startsAt: Int)

private val knotPops = listOf(
    KnotPop("topKnot", 60f, 17f, 120),
    KnotPop("knot1", 54f, 41f, 1020),
    KnotPop("knot2", 66f, 41f, 1110),
    KnotPop("knot3", 78f, 41f, 1200),
    KnotPop("knot4", 54f, 65f, 1220),
    KnotPop("knot5", 66f, 65f, 1310),
    KnotPop("knot6", 40f, 83f, 1260)
)

@Composable
internal fun FrancaSplash(modifier: Modifier, onFinished: () -> Unit) {
    val elapsed = remember { mutableFloatStateOf(0f) }
    val finish by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        val scale = (coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f).coerceIn(0f, 1f)
        if (scale > 0f) {
            val start = withFrameNanos { it }
            while (elapsed.floatValue < SplashDurationMillis) {
                elapsed.floatValue = withFrameNanos { frame ->
                    ((frame - start) / 1_000_000f / scale).coerceAtMost(SplashDurationMillis)
                }
            }
        }
        finish()
    }

    val identity = MaterialTheme.francaIdentity
    val tint = remember(identity.ink) { ColorFilter.tint(identity.ink) }
    val appName = stringResource(R.string.app_name)
    val tagline = stringResource(R.string.brand_tagline)
    BoxWithConstraints(
        modifier
            .drawBehind { drawRect(identity.background, alpha = splashOpacity(elapsed.floatValue)) }
            .semantics { contentDescription = "$appName. $tagline" }
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(R.string.splash_skip),
                onClick = { finish() }
            ),
        contentAlignment = Alignment.Center
    ) {
        val width = minOf(maxWidth * .46f, maxHeight * .52f, 340.dp)
        Box(
            Modifier.width(width).aspectRatio(600f / 660f)
                .graphicsLayer { alpha = splashOpacity(elapsed.floatValue) }
                .clearAndSetSemantics { }
        ) {
            SplashSymbol(
                Modifier.offset(x = width * .25f).size(width * .50f),
                elapsed,
                tint
            )
            SplashWordmark(
                Modifier.offset(x = width * .10f, y = width * (380f / 600f))
                    .width(width * .80f)
                    .aspectRatio(3.398f),
                elapsed,
                tint
            )
            Image(
                painter = painterResource(R.drawable.franca_tagline),
                contentDescription = null,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    val fade = phase(elapsed.floatValue, 2300, 900, CopyEasing)
                    alpha = fade
                    translationY = 6.dp.toPx() * (1f - fade)
                },
                colorFilter = ColorFilter.tint(identity.tagline)
            )
        }
    }
}

@Composable
private fun SplashSymbol(modifier: Modifier, elapsed: FloatState, tint: ColorFilter) {
    val strokeVector = ImageVector.vectorResource(R.drawable.franca_symbol_strokes)
    val knotVector = ImageVector.vectorResource(R.drawable.franca_symbol_knots)
    val strokes = remember(strokeVector) { strokeVector.splitLayers().associateBy { it.name } }
    val knots = remember(knotVector) { knotVector.splitLayers().associateBy { it.name } }

    Box(modifier) {
        for (motion in strokeReveals) {
            Image(
                painter = rememberVectorPainter(strokes.getValue(motion.name)),
                contentDescription = null,
                colorFilter = tint,
                modifier = Modifier.matchParentSize().drawWithContent {
                    val reveal = phase(elapsed.floatValue, motion.startsAt, 590, FastOutSlowInEasing)
                    if (reveal > 0f) {
                        val edge = (motion.fromEdge + (motion.toEdge - motion.fromEdge) * reveal) / SymbolViewport
                        if (motion.horizontal) {
                            clipRect(right = size.width * edge) { this@drawWithContent.drawContent() }
                        } else {
                            clipRect(bottom = size.height * edge) { this@drawWithContent.drawContent() }
                        }
                    }
                }
            )
        }
        for (motion in knotPops) {
            Image(
                painter = rememberVectorPainter(knots.getValue(motion.name)),
                contentDescription = null,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    val pop = phase(elapsed.floatValue, motion.startsAt, 420, KnotEasing)
                    alpha = if (pop > 0f) 1f else 0f
                    scaleX = pop
                    scaleY = pop
                    transformOrigin = TransformOrigin(motion.x / SymbolViewport, motion.y / SymbolViewport)
                }
            )
        }
    }
}

@Composable
private fun SplashWordmark(modifier: Modifier, elapsed: FloatState, tint: ColorFilter) {
    val vector = ImageVector.vectorResource(R.drawable.franca_wordmark)
    val letters = remember(vector) { vector.splitLayers() }
    Box(modifier) {
        letters.forEachIndexed { index, letter ->
            Image(
                painter = rememberVectorPainter(letter),
                contentDescription = null,
                colorFilter = tint,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    val rise = phase(elapsed.floatValue, 1500 + index * 75, 520, CopyEasing)
                    alpha = rise
                    rotationX = -78f * (1f - rise)
                    translationY = size.height * .42f * (1f - rise)
                    transformOrigin = TransformOrigin(.5f, 1f)
                    cameraDistance = 900f * density
                }
            )
        }
    }
}

private fun splashOpacity(elapsed: Float): Float =
    1f - ((elapsed - 3350f) / 200f).coerceIn(0f, 1f)

private fun phase(elapsed: Float, start: Int, duration: Int, easing: Easing): Float =
    easing.transform(((elapsed - start) / duration).coerceIn(0f, 1f))

// Keep the exported viewport, transforms, clipping paths and fill rule for each animated layer.
private fun ImageVector.splitLayers(): List<ImageVector> {
    val container = root.singleOrNull() as? VectorGroup
    return (container ?: root).map { node ->
        val name = when (node) {
            is VectorGroup -> node.name
            is VectorPath -> node.name
        }
        ImageVector.Builder(name, defaultWidth, defaultHeight, viewportWidth, viewportHeight).apply {
            if (container != null) addGroupFrom(container)
            addNodeFrom(node)
            if (container != null) clearGroup()
        }.build()
    }
}

private fun ImageVector.Builder.addNodeFrom(node: VectorNode) {
    when (node) {
        is VectorGroup -> {
            addGroupFrom(node)
            node.forEach { addNodeFrom(it) }
            clearGroup()
        }
        is VectorPath -> addPath(
            pathData = node.pathData,
            pathFillType = node.pathFillType,
            name = node.name,
            fill = node.fill,
            fillAlpha = node.fillAlpha,
            stroke = node.stroke,
            strokeAlpha = node.strokeAlpha,
            strokeLineWidth = node.strokeLineWidth,
            strokeLineCap = node.strokeLineCap,
            strokeLineJoin = node.strokeLineJoin,
            strokeLineMiter = node.strokeLineMiter,
            trimPathStart = node.trimPathStart,
            trimPathEnd = node.trimPathEnd,
            trimPathOffset = node.trimPathOffset
        )
    }
}

private fun ImageVector.Builder.addGroupFrom(group: VectorGroup) {
    addGroup(
        name = group.name,
        rotate = group.rotation,
        pivotX = group.pivotX,
        pivotY = group.pivotY,
        scaleX = group.scaleX,
        scaleY = group.scaleY,
        translationX = group.translationX,
        translationY = group.translationY,
        clipPathData = group.clipPathData
    )
}
