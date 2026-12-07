package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.PendingYapeState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val yapeDate = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))
private val yapeTime = DateTimeFormatter.ofPattern("HH:mm")

private enum class YapeDirectionFilter(val label: Int) {
    ALL(R.string.yape_filtro_todos),
    RECEIVED(R.string.yape_filtro_recibidos),
    SENT(R.string.yape_filtro_enviados)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun YapePendingScreen(
    pending: PendingYapeState,
    modifier: Modifier,
    onBack: () -> Unit,
    onReview: (String) -> Unit,
    onRetry: () -> Unit
) {
    val notices = (pending as? PendingYapeState.Available)?.notices.orEmpty()
    var filter by rememberSaveable { mutableStateOf(YapeDirectionFilter.ALL) }
    val visibleNotices = remember(notices, filter) {
        when (filter) {
            YapeDirectionFilter.ALL -> notices
            YapeDirectionFilter.RECEIVED -> notices.filterNot { it.outgoing }
            YapeDirectionFilter.SENT -> notices.filter { it.outgoing }
        }
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)
    ) {
        item(key = "title") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onBack, shape = MaterialTheme.shapes.small,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.yape_volver_a_inicio))
                }
                Text(stringResource(R.string.yape_yapeos_por_revisar), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        if (pending == PendingYapeState.Loading) item(key = "loading") {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (pending == PendingYapeState.Failed) item(key = "error") {
            YapePendingLoadError(onRetry)
        }
        if (pending is PendingYapeState.Available && notices.isEmpty()) {
            item(key = "empty") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.yape_estas_al_dia), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(stringResource(R.string.yape_los_proximos_avisos_de_yape_apareceran_en_inicio),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (pending is PendingYapeState.Available && (notices.isNotEmpty() || filter != YapeDirectionFilter.ALL)) {
            item(key = "filters") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YapeDirectionFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(stringResource(option.label)) }
                        )
                    }
                }
            }
        }
        if (pending is PendingYapeState.Available && notices.isNotEmpty() && visibleNotices.isEmpty()) {
            item(key = "no_matches") {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.yape_filtro_sin_resultados), color = MaterialTheme.colorScheme.onSurface)
                    TextButton(onClick = { filter = YapeDirectionFilter.ALL }) {
                        Text(stringResource(R.string.yape_filtro_ver_todos))
                    }
                }
            }
        }
        itemsIndexed(visibleNotices, key = { _, notice -> notice.id }) { index, notice ->
            val date = remember(notice.receivedAt, zone, today) {
                val time = Instant.ofEpochMilli(notice.receivedAt).atZone(zone)
                val day = if (time.toLocalDate() == today) "Hoy" else yapeDate.format(time)
                "$day · ${yapeTime.format(time)}"
            }
            PendingYapeRow(notice, date) { onReview(notice.id) }
            if (index != visibleNotices.lastIndex) Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun YapePendingLoadError(onRetry: () -> Unit) {
    SettingsCard {
        Text(stringResource(R.string.yape_no_se_pudieron_cargar_los_avisos_de_yape), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
private fun PendingYapeRow(notice: YapeSuggestion, date: String, onReview: () -> Unit) {
    val amount = remember(notice.amountCents) { Money.format(notice.amountCents) }
    Surface(
        onClick = onReview, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(if (notice.outgoing) Icons.Outlined.NorthEast else Icons.Outlined.SouthWest,
                    contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (notice.outgoing) stringResource(R.string.yape_aviso_enviado) else stringResource(R.string.yape_aviso_recibido), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(amount, Modifier.widthIn(max = 122.dp), textAlign = TextAlign.End,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = if (notice.outgoing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary)
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}
