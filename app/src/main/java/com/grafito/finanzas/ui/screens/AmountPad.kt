package com.grafito.finanzas.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import com.grafito.finanzas.ui.theme.FrancaSize
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun amountAtEnd(text: String) = TextFieldValue(text, TextRange(text.length))

// Accept incomplete amounts during editing. Money.parse remains the authority for saving.
private val draftPattern = Regex("[0-9]{0,9}([.,][0-9]{0,2})?")

internal fun TextFieldValue.editAmount(key: String): TextFieldValue {
    if (key == "clear") return amountAtEnd("")
    val end = selection.max
    val start = if (key.isEmpty() && selection.collapsed) (end - 1).coerceAtLeast(0) else selection.min
    val insert = if (key == "." && start == 0 && end == text.length) "0." else key
    val next = text.replaceRange(start, end, insert)
    if (!draftPattern.matches(next)) return this
    if (next.length == 2 && next[0] == '0' && next[1].isDigit() && start == 1 && key.isNotEmpty()) {
        return amountAtEnd(key)
    }
    return TextFieldValue(next, TextRange(start + insert.length))
}

/** In short windows the form and pad scroll independently, leaving Save outside both. */
@Composable
internal fun ColumnScope.RegisterBody(
    padOpen: Boolean, amount: TextFieldValue, enabled: Boolean, onKey: (String) -> Unit,
    form: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        // Give the last row room whenever the amount can still fit above the pad.
        val padHeight = maxOf(maxHeight * .52f, maxHeight - 104.dp)
        if (maxWidth >= 530.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f), content = form)
                if (padOpen) {
                    Column(Modifier.weight(.85f).verticalScroll(rememberScrollState(), overscrollEffect = null)) {
                        AmountPad(true, amount, enabled, onKey)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                form()
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.heightIn(max = padHeight).verticalScroll(rememberScrollState(), overscrollEffect = null)) {
                    AmountPad(padOpen, amount, enabled, onKey)
                }
            }
        }
    }
}

@Composable
internal fun AmountPad(visible: Boolean, value: TextFieldValue, enabled: Boolean, onKey: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val height = if (windowHeight >= with(LocalDensity.current) { 820.dp.roundToPx() }) 54.dp else FrancaSize.touch
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(180), expandFrom = Alignment.Bottom),
        exit = shrinkVertically(tween(140), shrinkTowards = Alignment.Bottom)
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // All digits 1–9 have identical insertion rules. Zero can replace a leading zero.
            val digitsEnabled = remember(value) { value.editAmount("1") != value }
            val zeroEnabled = remember(value) { value.editAmount("0") != value }
            val separatorEnabled = remember(value) { value.editAmount(".") != value }
            for (row in listOf("123", "456", "789", ".0<")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (key in row) {
                        val erase = key == '<'
                        val input = if (erase) "" else key.toString()
                        val canInsert = when (key) {
                            '<' -> value.text.isNotEmpty()
                            '.' -> separatorEnabled
                            '0' -> zeroEnabled
                            else -> digitsEnabled
                        }
                        val source = remember { MutableInteractionSource() }
                        val pressed by source.collectIsPressedAsState()
                        val scale by animateFloatAsState(if (pressed) .93f else 1f, tween(if (pressed) 55 else 125))
                        val colors = MaterialTheme.colorScheme
                        val label = when (key) {
                            '<' -> "Borrar dígito"
                            '.' -> "Separador decimal"
                            else -> key.toString()
                        }
                        Box(
                            Modifier.weight(1f).heightIn(min = height).graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(MaterialTheme.shapes.small)
                                .background(if (erase) colors.secondaryContainer else colors.surface)
                                .semantics { contentDescription = label }
                                .combinedClickable(
                                    interactionSource = source, indication = ripple(),
                                    enabled = enabled && canInsert,
                                    role = Role.Button,
                                    onLongClickLabel = if (erase) "Borrar todo" else null,
                                    onLongClick = if (erase) ({ onKey("clear") }) else null,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        onKey(input)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (erase) Icon(Icons.AutoMirrored.Outlined.Backspace, null, tint = colors.primary)
                            else Text(key.toString(), fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                                color = if (key == '.') colors.primary else colors.onSurface)
                        }
                    }
                }
            }
        }
    }
}
