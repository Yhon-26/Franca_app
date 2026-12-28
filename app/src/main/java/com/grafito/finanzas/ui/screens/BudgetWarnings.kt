package com.grafito.finanzas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.SmartBudget
import com.grafito.finanzas.model.SpendingAlert

@Composable
internal fun BudgetWarning(budget: SmartBudget, open: () -> Unit) {
    val limit = budget.limit
    val top = budget.alerts.firstOrNull()
    val message = when {
        limit != null && budget.spent > limit -> "Sobrepasaste tu límite en ${Money.format(budget.spent - limit)}"
        budget.level == 100 -> "Alcanzaste el límite mensual"
        top != null -> "${top.name} · ${Money.format(top.excess)} más de lo habitual"
        limit != null && budget.level == 80 -> "Quedan ${Money.format(limit - budget.spent)} para el mes"
        else -> return
    }
    WarningRow("Presupuesto del mes", message, budget.level == 100, Modifier, open)
}

@Composable
internal fun CategoryWarning(alert: SpendingAlert, open: () -> Unit) {
    WarningRow("${alert.name} · ${Money.format(alert.excess)} más",
        "Llevas ${Money.format(alert.spent)}. A esta fecha, tu promedio de ${alert.months} meses era ${Money.format(alert.average)}.",
        false, Modifier.padding(top = 10.dp), open)
}

@Composable
private fun WarningRow(title: String, description: String, over: Boolean, modifier: Modifier, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = if (over) colors.errorContainer else colors.primaryContainer,
        contentColor = if (over) colors.onErrorContainer else colors.onPrimaryContainer) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.AutoMirrored.Outlined.TrendingUp, null, Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Ver detalle")
        }
    }
}
