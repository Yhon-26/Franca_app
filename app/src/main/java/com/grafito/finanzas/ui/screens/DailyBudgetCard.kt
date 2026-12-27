package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaTiming

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.grafito.finanzas.ui.components.pressFeedback
import com.grafito.finanzas.ui.components.rememberPressSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import com.grafito.finanzas.ui.components.amountChange
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.SmartBudget
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private fun change(current: Long, previous: Long): String? {
    if (previous <= 0) return null
    if (current == previous) return "Sin cambios"
    val percent = (100.0 * abs(current - previous) / previous).roundToLong()
    val delta = if (percent == 0L) "<1 %" else "$percent %"
    return "$delta ${if (current > previous) "más" else "menos"}"
}

@Composable
internal fun DailyBudgetCard(budget: SmartBudget, balance: Long, onBudget: () -> Unit) {
    val home = budget.home
    val available = budget.availableToday(balance)
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var details by rememberSaveable(budget.today) { mutableStateOf(false) }
    val comparison = change(home.weekSpent, home.previousWeek)

    val press = rememberPressSource()
    Surface(onClick = { details = true }, interactionSource = press, modifier = Modifier.fillMaxWidth().pressFeedback(press),
        color = colors.surface, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (available != null) {
                        Text("Disponible para hoy", style = type.labelLarge)
                        Text(Money.format(available), Modifier.amountChange(available.toString()), style = type.headlineSmall, fontWeight = FontWeight.ExtraBold,
                            color = colors.primary)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Gastos de hoy", style = type.titleSmall)
                            Text(Money.format(home.todaySpent), style = type.titleSmall)
                        }
                        Text("Configurar presupuesto diario", style = type.bodyMedium, color = colors.primary)
                    }
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Ver detalle del día", tint = colors.primary)
            }
            val target = budget.todayLimit
            if (target != null) {
                val fill by animateFloatAsState(
                    if (target > 0) (home.todaySpent.toDouble() / target).coerceIn(0.0, 1.0).toFloat() else 1f,
                    animationSpec = tween(FrancaTiming.detail), label = "Consumo diario")
                LinearProgressIndicator(
                    progress = { fill },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = if (home.todaySpent > target) colors.error else colors.primary)
                Text("Gastaste ${Money.format(home.todaySpent)} de ${Money.format(target)}",
                    style = type.bodySmall, color = colors.onSurfaceVariant)
            }
            HorizontalDivider(color = colors.outlineVariant)
            val summary = "Esta semana · ${Money.format(home.weekSpent)}" + (comparison?.let { " · $it" } ?: "")
            Text(summary, style = type.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
    if (details) AlertDialog(
        onDismissRequest = { details = false },
        title = { Text("Tu gasto al día") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val target = budget.todayLimit
                if (available != null && target != null) {
                    AmountLine("Disponible para hoy", available, true)
                    AmountLine("Presupuesto de hoy", target)
                    AmountLine("Gastado hoy", home.todaySpent)
                    if (home.todaySpent > target) {
                        Text("Hoy superaste el presupuesto diario en ${Money.format(home.todaySpent - target)}.",
                            color = colors.error, style = type.bodyMedium)
                    } else if (balance < target - home.todaySpent) {
                        Text("El saldo de tus cuentas limita lo disponible.", style = type.bodyMedium)
                    }
                    AmountLine("Queda para el mes", requireNotNull(budget.remaining))
                    val explanation = if (budget.daysLeft == 1) "Hoy es el último día del mes." else
                        "Al empezar el día, Franca repartió el presupuesto restante entre ${budget.daysLeft} días, incluido hoy."
                    Text(explanation,
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    AmountLine("Gastado hoy", home.todaySpent)
                    Text("Define un límite mensual para calcular cuánto puedes gastar cada día.")
                }
                HorizontalDivider()
                AmountLine("Esta semana", home.weekSpent, true)
                if (comparison != null) {
                    AmountLine("Semana anterior", home.previousWeek)
                    Text("$comparison al comparar los mismos días de la semana.", style = type.bodySmall)
                }
                AmountLine("Este mes", budget.spent, true)
                change(home.comparableMonth, home.previousMonth)?.let { delta ->
                    AmountLine("Mes anterior hasta el día ${home.comparableDays}", home.previousMonth)
                    if (budget.today.dayOfMonth > home.comparableDays) {
                        AmountLine("Este mes hasta el día ${home.comparableDays}", home.comparableMonth)
                    }
                    Text("$delta al comparar hasta el día ${home.comparableDays} de ambos meses.", style = type.bodySmall)
                }
                if (home.upcoming.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Posibles pagos del mes", style = type.titleSmall)
                    val format = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))
                    home.upcoming.forEach {
                        AmountLine("${it.date.format(format)} · ${it.concept}", it.amount)
                    }
                    AmountLine("Saldo si se repiten", balance - home.pending, true)
                    Text("Estimación basada en los dos meses anteriores. No modifica tu presupuesto diario.",
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { details = false; onBudget() }) {
                Text(if (budget.limit == null) "Definir límite mensual" else "Ver presupuesto")
            }
        },
        dismissButton = { TextButton(onClick = { details = false }) { Text("Cerrar") } })
}

@Composable
private fun AmountLine(label: String, amount: Long, strong: Boolean = false) {
    val style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = style)
        Text(Money.format(amount), style = style)
    }
}
