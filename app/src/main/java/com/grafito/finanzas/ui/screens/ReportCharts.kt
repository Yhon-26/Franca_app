package com.grafito.finanzas.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.MonthlyReport
import com.grafito.finanzas.model.SpendingWeek
import com.grafito.finanzas.ui.components.categoryIcon
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.atan2

private val accents = listOf(0xFF254BEE, 0xFF008779, 0xFFDA6721, 0xFF824DC8, 0xFFD03874, 0xFF177DA8)
private val nightAccents = listOf(0xFF99AFFF, 0xFF48CFBC, 0xFFFFAC6B, 0xFFC699FF, 0xFFFF8AB6, 0xFF68C7ED)

@Composable
internal fun chartColor(index: Int): Color {
    val palette = if (MaterialTheme.colorScheme.surface.luminance() < .5f) nightAccents else accents
    return Color(palette[index % palette.size])
}

@Composable
internal fun CategoryRing(
    report: MonthlyReport, categories: Map<Long, CategoryEntity>, selected: Long?,
    onPick: (Long) -> Unit, onOpen: (Long?) -> Unit
) {
    val slices = report.expensesByCategory
    // Category IDs are positive. Zero selects uncategorized entries, null follows the largest slice.
    val index = slices.indexOfFirst { (it.categoryId ?: 0L) == selected }.coerceAtLeast(0)
    val current = slices[index]
    val category = categories[current.categoryId]
    val name = category?.name ?: "Sin categoría"
    val total = report.totals.expenses
    val percent = remember(current.cents, total) {
        val format = NumberFormat.getPercentInstance(Locale.forLanguageTag("es-PE")).apply { maximumFractionDigits = 1 }
        val share = current.cents.toDouble() / total
        if (share < .001) "< ${format.format(.001)}" else format.format(share)
    }
    val sweeps = remember(slices) { slices.map { it.cents * 360f / total } }
    val palette = List(minOf(slices.size, accents.size)) { chartColor(it) }
    val haptic = LocalHapticFeedback.current
    fun pick(next: Int) {
        if (next != index) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onPick(slices[next].categoryId ?: 0L)
    }
    val currentPick by rememberUpdatedState<(Int) -> Unit> { pick(it) }
    val emphasis = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(index) {
        emphasis.snapTo(0f)
        emphasis.animateTo(1f, tween(240))
    }
    val colors = MaterialTheme.colorScheme
    val expanded = LocalDensity.current.fontScale > 1.25f
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(136.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().semantics {
                contentDescription = "Distribución de gastos"
                stateDescription = "$name, $percent"
                if (slices.size > 1) customActions = listOf(
                    CustomAccessibilityAction("Categoría siguiente") { pick((index + 1) % slices.size); true },
                    CustomAccessibilityAction("Categoría anterior") { pick((index + slices.size - 1) % slices.size); true }
                )
            }.pointerInput(slices) {
                detectTapGestures { point ->
                    val delta = point - Offset(size.width / 2f, size.height / 2f)
                    val radius = size.width / 2f
                    if (delta.getDistance() !in radius * .48f..radius) return@detectTapGestures
                    val angle = (Math.toDegrees(atan2(delta.y, delta.x).toDouble()) + 450) % 360
                    var end = 0f
                    val hit = sweeps.indexOfFirst { end += it; angle < end }
                    currentPick(if (hit < 0) slices.lastIndex else hit)
                }
            }) {
                val radius = size.minDimension * .385f
                var start = -90f
                sweeps.forEachIndexed { i, sweep ->
                    val gap = if (slices.size == 1) 0f else minOf(2.8f, sweep * .1f)
                    drawArc(palette[i % palette.size], start + gap / 2, sweep - gap, false,
                        topLeft = center - Offset(radius, radius), size = Size(radius * 2, radius * 2),
                        style = Stroke(width = 17.dp.toPx() + if (i == index) 9.dp.toPx() * emphasis.value else 0f))
                    start += sweep
                }
            }
            Icon(category?.let(::categoryIcon) ?: Icons.AutoMirrored.Outlined.ReceiptLong,
                null, Modifier.size(32.dp), tint = palette[index % palette.size])
        }
    }
    val info: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (index == 0) "Mayor gasto" else "Categoría elegida", style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant)
            Text("$name · $percent", style = MaterialTheme.typography.titleSmall)
            Text(Money.format(current.cents), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { onOpen(current.categoryId) }, contentPadding = PaddingValues(0.dp)) {
                Text("Ver movimientos")
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp))
            }
        }
    }
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = MaterialTheme.shapes.large, color = colors.surface) {
        BoxWithConstraints(Modifier.padding(12.dp)) {
            if (expanded || maxWidth < 285.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { ring(); info() }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ring()
                    Box(Modifier.weight(1f)) { info() }
                }
            }
        }
    }
}

@Composable
internal fun WeeklyBars(weeks: List<SpendingWeek>, firstDay: Int, onPick: (Int) -> Unit, onOpen: () -> Unit) {
    val selected = weeks.first { it.firstDay == firstDay }
    val max = weeks.maxOf { it.cents }.coerceAtLeast(1L)
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.Top) {
        weeks.forEach { week ->
            val active = week == selected
            val ink by animateColorAsState(if (active) colors.primary else colors.primary.copy(alpha = .32f), label = "Semana")
            val share by animateFloatAsState(week.cents.toFloat() / max, tween(300), label = "Gasto semanal")
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                    .selectable(active, role = Role.RadioButton) {
                        if (!active) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onPick(week.firstDay)
                    }.semantics {
                        contentDescription = "Días ${week.firstDay} a ${week.lastDay}"
                        stateDescription = Money.format(week.cents)
                    }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.height(106.dp).width(28.dp).background(colors.surfaceVariant, RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.BottomCenter) {
                    if (share > 0f) Box(Modifier.fillMaxWidth().height((106f * share).coerceAtLeast(3f).dp)
                        .background(ink, RoundedCornerShape(9.dp)))
                }
                Text("${week.firstDay}–${week.lastDay}", style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center, color = if (active) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
    Surface(onClick = onOpen, enabled = selected.cents > 0, shape = MaterialTheme.shapes.medium,
        color = colors.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Del ${selected.firstDay} al ${selected.lastDay}", style = MaterialTheme.typography.labelLarge)
                Text(if (selected.cents > 0) Money.format(selected.cents) else "Sin gastos en estos días",
                    style = MaterialTheme.typography.titleMedium)
            }
            if (selected.cents > 0) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Ver gastos de la semana")
        }
    }
}
