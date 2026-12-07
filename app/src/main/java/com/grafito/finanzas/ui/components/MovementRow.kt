package com.grafito.finanzas.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.model.Money

private val receiptLabels = setOf("Pago", "Comprobante compartido", "Pago con Yape", "Pago con BCP", "Pago BCP")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovementRow(
    entry: TransactionEntity,
    category: CategoryEntity?,
    accounts: Map<Long, AccountEntity>,
    dateLabel: String,
    highlighted: Boolean = false,
    showCategory: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val account = accounts[entry.accountId]?.name.orEmpty()
    val isTransfer = entry.type == EntryType.TRANSFER
    val destination = entry.toAccountId?.let { accounts[it]?.name }.orEmpty()
    val amountColor = when (entry.type) {
        EntryType.INCOME -> colors.tertiary
        EntryType.TRANSFER -> colors.onSurface
        else -> colors.error
    }
    val icon = remember(entry.type, category?.name) {
        when (entry.type) {
            EntryType.TRANSFER -> Icons.Outlined.SwapHoriz
            EntryType.INCOME -> category?.let(::categoryIcon) ?: Icons.Outlined.Payments
            else -> category?.let(::categoryIcon) ?: Icons.AutoMirrored.Outlined.ReceiptLong
        }
    }
    val title = when (entry.type) {
        EntryType.TRANSFER -> "Transferencia"
        EntryType.INCOME -> entry.note.ifBlank { category?.name ?: "Ingreso" }
        else -> when {
            entry.receiptFingerprint != null && entry.note in receiptLabels ->
                category?.name ?: entry.note.takeUnless { it == "Comprobante compartido" } ?: "Pago"
            else -> entry.note.ifBlank { category?.name ?: "Gasto sin categoría" }
        }
    }
    val detail = remember(account, destination, isTransfer, category?.name, showCategory, title, dateLabel) {
        val accountLabel = if (isTransfer) listOf(account, destination).filter(String::isNotBlank).joinToString(" → ") else account
        val categoryLabel = category?.name?.takeIf { showCategory && !isTransfer && it != title }
        listOfNotNull(accountLabel.takeIf(String::isNotBlank), categoryLabel, dateLabel).joinToString(" · ")
    }
    val amount = remember(entry.type, entry.amountCents) {
        val sign = when (entry.type) {
            EntryType.INCOME -> "+"
            EntryType.TRANSFER -> ""
            else -> "−"
        }
        sign + Money.format(entry.amountCents)
    }
    val highlight by animateColorAsState(
        if (highlighted) colors.surfaceVariant else Color.Transparent,
        animationSpec = tween(220), label = "Movimiento destacado"
    )

    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(MaterialTheme.shapes.small)
            .drawBehind {
                val color = highlight
                if (color.alpha > 0f) drawRect(color)
            }
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        val largeText = LocalDensity.current.fontScale >= 1.3f
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            maxItemsInEachRow = if (largeText) 1 else 2
        ) {
            Column(Modifier.widthIn(min = 96.dp).weight(1f).align(Alignment.CenterVertically),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text(amount, Modifier.align(Alignment.CenterVertically), color = amountColor,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
        }
    }
}
