package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grafito.finanzas.model.BcpPendingState
import com.grafito.finanzas.model.BcpPendingViewModel
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.receipts.*
import com.grafito.finanzas.ui.components.SectionTitle
import kotlinx.coroutines.flow.catch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun BcpPanel() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Lectura del comprobante")
        Text("En BCP, comparte tu comprobante con Franca para registrar el gasto.")
        BcpPendingPanel()
    }
}

@Composable
internal fun BcpPendingPanel(model: BcpPendingViewModel = viewModel(factory = BcpPendingViewModel.Factory)) {
    val context = LocalContext.current
    val pending by model.pending.collectAsStateWithLifecycle()
    SettingsCard(Modifier.fillMaxWidth()) {
        Text("Gastos por revisar", style = MaterialTheme.typography.titleSmall)
        when (val state = pending) {
            BcpPendingState.Loading -> FrancaSkeleton(SkeletonLayout.COMPACT, Modifier.padding(top = 10.dp))
            BcpPendingState.Failed -> {
                Text("No se pudieron cargar los avisos de BCP.", Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = model::retry) { Text("Reintentar") }
            }
            is BcpPendingState.Available -> {
                if (state.items.isEmpty()) {
                    Text("Sin gastos pendientes.", Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.items.forEach { item ->
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Money.format(item.amountCents), color = MaterialTheme.colorScheme.error)
                            Text(DateFormat.getDateTimeInstance().format(Date(item.occurredAt)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { context.startActivity(BcpMailAlerts.reviewIntent(context, item.id)) }) {
                            Text("Revisar")
                        }
                    }
                }
            }
        }
    }
}
