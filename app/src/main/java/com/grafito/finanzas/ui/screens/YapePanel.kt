package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.data.YapeCaptureStatus
import com.grafito.finanzas.data.YapeConfirmation
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.VoiceCategory
import com.grafito.finanzas.model.ActiveYapeReview
import com.grafito.finanzas.model.PendingYapeState
import com.grafito.finanzas.model.YapePaymentsViewModel
import com.grafito.finanzas.model.YapeReviewState
import com.grafito.finanzas.model.suggestCategory
import com.grafito.finanzas.notifications.FrancaNotices
import com.grafito.finanzas.notifications.YapeNotificationListener
import com.grafito.finanzas.ui.components.francaPageEnter
import com.grafito.finanzas.ui.components.FrancaCue
import com.grafito.finanzas.ui.components.LocalFrancaSounds
import com.grafito.finanzas.ui.components.movementSavedMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun YapePanel(accounts: List<AccountEntity>, categories: List<CategoryEntity>,
                       defaultAccountId: Long?, transactions: List<TransactionEntity>,
                       payments: YapePaymentsViewModel, onSaved: (YapeConfirmation) -> Unit) {
    val context = LocalContext.current
    val application = context.applicationContext
    val preferences = remember(application) { UserPreferences(application) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reviewId by rememberSaveable { mutableStateOf<String?>(null) }
    val capture by remember(preferences) { preferences.yapeCapture.catch {
        failed = true
        message = "No se pudo leer la configuración de Yape y Plin."
        emit(YapeCaptureStatus())
    } }.collectAsStateWithLifecycle(YapeCaptureStatus())
    val pendingState by payments.pending.collectAsStateWithLifecycle()
    val pending = (pendingState as? PendingYapeState.Available)?.notices.orEmpty()
    val connected by YapeNotificationListener.connected.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(false) }
    val notifications = remember(application) { NotificationManagerCompat.from(application) }
    var canPost by remember { mutableStateOf(notifications.areNotificationsEnabled()) }
    var incomeChannelEnabled by remember { mutableStateOf(FrancaNotices.yapeIncome.enabled(application)) }
    var permissionDeclined by rememberSaveable { mutableStateOf(false) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionDeclined = !allowed
        canPost = notifications.areNotificationsEnabled()
    }
    val enabled = capture.enabledSince > 0
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = application.packageName in NotificationManagerCompat.getEnabledListenerPackages(application)
        canPost = notifications.areNotificationsEnabled()
        incomeChannelEnabled = FrancaNotices.yapeIncome.enabled(application)
    }

    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        message = null
        scope.launch {
            try { action() }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                failed = true
                message = "No se pudo completar la operación. Vuelve a intentarlo."
            } finally { busy = false }
        }
    }

    fun openSettings(intent: Intent, fallback: String) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            failed = true
            message = fallback
        } catch (_: SecurityException) {
            failed = true
            message = fallback
        }
    }

    var consent by remember { mutableStateOf(false) }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Detectar pagos de Yape y Plin") },
        text = {
            Text("Android permite acceder a todas tus notificaciones. Franca solo procesa avisos de Yape e Interbank, incluso en segundo plano, para sugerirte movimientos.\n\n" +
                "Lee importes, fechas y datos del comercio o contraparte. Las sugerencias se cifran en este teléfono y se depuran al volver a usar Franca después de siete días. Los movimientos guardados se conservan.\n\n" +
                "Puedes desactivar el lector aquí y revocar el acceso en Android. Publicar avisos requiere otro permiso.",
                Modifier.verticalScroll(rememberScrollState()))
        },
        confirmButton = { TextButton(onClick = {
            consent = false
            perform { preferences.setYapeCapture(true) }
        }) { Text("Aceptar y activar") } },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("Seguir a mano") } }
    )

    fun openNotificationAccess() = openSettings(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        "Busca «Acceso a notificaciones» en Ajustes de Android."
    )

    SettingsRows {
        SettingsRow(
            icon = Icons.Outlined.SouthWest,
            title = "Leer notificaciones",
            summary = when {
                !enabled -> "Desactivado"
                !granted -> "Permiso pendiente"
                !connected -> "Lector desconectado"
                else -> "Activo"
            },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            Switch(checked = enabled, enabled = !busy,
                modifier = Modifier.semantics { contentDescription = "Leer notificaciones de Yape y Plin" },
                onCheckedChange = { next -> if (next) consent = true else perform { preferences.setYapeCapture(false) } })
        }
        if (enabled) capture.lastIncomeReadAt?.let { time ->
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))
            Text(stringResource(R.string.yape_last_income, date),
                Modifier.padding(start = 46.dp, end = 14.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (enabled) capture.lastSentReadAt?.let { time ->
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))
            Text("Último envío de Plin detectado · $date",
                Modifier.padding(start = 46.dp, end = 14.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (enabled && (!granted || !connected)) {
            Column(Modifier.padding(start = 46.dp, end = 14.dp, bottom = 6.dp)) {
                if (granted) {
                    TextButton(onClick = { YapeNotificationListener.requestConnection(application) }) {
                        Text(stringResource(R.string.yape_reconectar_lector))
                    }
                } else {
                    Text(stringResource(R.string.yape_android_da_acceso_a_tus_avisos_franca_solo),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = ::openNotificationAccess) { Text(stringResource(R.string.yape_conceder_acceso)) }
                }
            }
        }
        SettingsDivider()
        if (granted) TextButton(onClick = ::openNotificationAccess) { Text("Gestionar acceso en Android") }
        Text("Franca detecta ingresos de Yape y pagos enviados o recibidos por Plin en Interbank.",
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.yape_share_sent), Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
    }

    if (enabled && (!canPost || !incomeChannelEnabled)) {
        SettingsCard {
            Text(stringResource(R.string.yape_revisa_los_avisos_de_franca), style = MaterialTheme.typography.titleSmall)
            val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needsPermission && !permissionDeclined) {
                TextButton(onClick = { requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text(stringResource(R.string.yape_permitir_avisos))
                }
            } else {
                TextButton(onClick = {
                    val intent = if (canPost && !incomeChannelEnabled) {
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID,
                            FrancaNotices.yapeIncome.ensure(application))
                    } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    openSettings(intent.putExtra(Settings.EXTRA_APP_PACKAGE, application.packageName),
                        "Busca Franca en los ajustes de notificaciones.")
                }) { Text(stringResource(R.string.yape_ajustes_de_avisos)) }
            }
        }
    }
    message?.let {
        Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (pendingState == PendingYapeState.Failed) {
        YapePendingLoadError(payments::refreshPending)
    }
    if (pending.isNotEmpty()) {
        SettingsCard {
            Text(stringResource(R.string.yape_yapeos_por_revisar), style = MaterialTheme.typography.titleSmall)
            pending.forEach { candidate ->
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.displayLabel, style = MaterialTheme.typography.labelMedium)
                        Text(Money.format(candidate.amountCents), color = if (candidate.outgoing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary)
                        Text(DateFormat.getDateTimeInstance().format(Date(candidate.receivedAt)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(enabled = !busy, onClick = { reviewId = candidate.id; message = null }) { Text(stringResource(R.string.yape_revisar)) }
                }
            }
        }
    }

    reviewId?.let { id ->
        ReviewYape(id, payments, accounts, categories, defaultAccountId, transactions, onSaved = { confirmation ->
            reviewId = null
            onSaved(confirmation)
        }) { result ->
            reviewId = null
            failed = false
            message = result
        }
    }
}

@Composable
internal fun ReviewYape(
    id: String, payments: YapePaymentsViewModel, accounts: List<AccountEntity>, categories: List<CategoryEntity>,
    defaultAccountId: Long?, transactions: List<TransactionEntity>, loadError: Boolean = false,
    onSaved: ((YapeConfirmation) -> Unit)? = null, fromYape: Boolean = false, voiceTransfer: Boolean = false, onFinish: (String?) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val playSound = LocalFrancaSounds.current
    val review by payments.review.collectAsStateWithLifecycle()
    val current = review?.takeIf { it.id == id } ?: ActiveYapeReview(id, YapeReviewState.Loading)
    LaunchedEffect(id, loadError) {
        if (!loadError) payments.open(id)
    }

    fun close() {
        if (payments.close(id)) onFinish(null)
    }

    when (val state = current.state) {
        is YapeReviewState.Saved -> LaunchedEffect(current) {
            if (payments.consumeResult(current)) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                playSound(FrancaCue.SAVED)
                if (onSaved != null) onSaved(state.confirmation)
                else onFinish(movementSavedMessage(state.confirmation.transaction.type))
            }
        }
        YapeReviewState.Discarded -> LaunchedEffect(current) {
            if (payments.consumeResult(current)) onFinish("Aviso descartado.")
        }
        else -> if (!loadError && state is YapeReviewState.Ready) {
            val suggestion = if (fromYape && !state.notice.outgoing && state.notice.provider == "Plin")
                state.notice.copy(fromYape = true) else state.notice
            val entryType = if (suggestion.outgoing) EntryType.EXPENSE else EntryType.INCOME
            YapeForm(suggestion, accounts, categories.filter { it.type == entryType }, defaultAccountId, transactions,
                state.busy, state.error, voiceTransfer = voiceTransfer, onClose = ::close, onDiscard = { payments.discard(id) },
                onConfirm = { account, amount, category, other -> payments.confirm(id, account, amount, category, other) })
        } else {
            AlertDialog(
                onDismissRequest = ::close,
                title = { Text(stringResource(R.string.yape_aviso_de_yape)) },
                text = {
                    when {
                        loadError -> Text(stringResource(R.string.main_no_se_pudieron_cargar_tus_datos))
                        state == YapeReviewState.Loading -> FrancaSkeleton(SkeletonLayout.COMPACT)
                        state == YapeReviewState.LoadFailed -> Text(stringResource(R.string.yape_no_se_pudo_abrir_el_aviso_vuelve_a))
                        else -> Text(stringResource(R.string.yape_este_aviso_ya_no_esta_pendiente))
                    }
                },
                confirmButton = {
                    if (!loadError && state == YapeReviewState.LoadFailed) {
                        TextButton(onClick = { payments.retry(id) }) { Text(stringResource(R.string.action_retry)) }
                    } else {
                        TextButton(onClick = ::close) { Text(stringResource(R.string.transfer_cerrar)) }
                    }
                },
                dismissButton = if (!loadError && state == YapeReviewState.LoadFailed) {
                    { TextButton(onClick = ::close) { Text(stringResource(R.string.transfer_cerrar)) } }
                } else null
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun YapeForm(candidate: YapeSuggestion, accounts: List<AccountEntity>, categories: List<CategoryEntity>,
                           defaultAccountId: Long?, transactions: List<TransactionEntity>,
                           busy: Boolean, error: String?, onClose: () -> Unit, onDiscard: () -> Unit,
                           voiceTransfer: Boolean = false, onConfirm: (Long, Long, Long?, Long?) -> Unit) {
    var amount by rememberSaveable(candidate.id) {
        mutableStateOf("${candidate.amountCents / 100}.${(candidate.amountCents % 100).toString().padStart(2, '0')}")
    }
    var accountId by rememberSaveable(candidate.id) {
        val destination = if (candidate.provider == "Plin") {
            accounts.singleOrNull { it.name.trim().equals("Plin", ignoreCase = true) }?.id
                ?: accounts.singleOrNull { it.name.trim().equals("Interbank", ignoreCase = true) }?.id
        } else {
            accounts.firstOrNull { it.name.trim().equals("Yape", ignoreCase = true) }?.id
                ?: accounts.find { it.id == defaultAccountId }?.id
                ?: accounts.singleOrNull()?.id
        }
        mutableStateOf(destination)
    }
    var categoryId by rememberSaveable(candidate.id) { mutableStateOf<Long?>(null) }
    var transfer by rememberSaveable(candidate.id) { mutableStateOf(candidate.suggestedTransfer || voiceTransfer) }
    var otherAccountId by rememberSaveable(candidate.id) {
        mutableStateOf(when {
            candidate.provider == "Plin" -> VoiceCategory.account("Yape", accounts)?.id
            voiceTransfer -> VoiceCategory.account("Plin", accounts)?.id
            else -> null
        })
    }
    var accountPicker by rememberSaveable(candidate.id) { mutableStateOf<PaymentAccountField?>(null) }
    var showCategories by rememberSaveable(candidate.id) { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable(candidate.id) { mutableStateOf(false) }
    val cents = Money.parse(amount)
    val account = accounts.find { it.id == accountId }
    val otherAccount = accounts.find { it.id == otherAccountId && it.id != accountId }
    val mainField = if (candidate.outgoing) PaymentAccountField.ORIGIN else PaymentAccountField.DESTINATION
    val otherField = if (candidate.outgoing) PaymentAccountField.DESTINATION else PaymentAccountField.ORIGIN
    val amountColor = if (candidate.outgoing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary
    val entryLabel = if (candidate.outgoing) "Gasto" else "Ingreso"
    val entryType = if (candidate.outgoing) EntryType.EXPENSE else EntryType.INCOME
    val suggestion = remember(candidate.recipientKey, transactions, cents, entryType, categoryId, categories) {
        val key = candidate.recipientKey
        when {
            categoryId != null -> null
            key == null -> suggestCategory(transactions, categories, entryType, cents)
            else -> {
                val recent = transactions.asSequence()
                    .filter { it.type == EntryType.EXPENSE && it.recipientKey == key }
                    .mapNotNull { it.categoryId }.take(5).toList()
                val id = com.grafito.finanzas.data.RecipientHistory.predict(recent)
                categories.firstOrNull { it.id == id }
            }
        }
    }
    val selectedCategory = categories.find { it.id == categoryId }
    val missing = when {
        cents == null -> "Escribe un monto válido"
        account == null -> if (accounts.isEmpty()) "Añade una cuenta en Ajustes" else "Elige una cuenta"
        transfer && otherAccount == null -> "Elige la otra cuenta"
        else -> null
    }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onClose() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !busy }),
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.28f),
        dragHandle = null
    ) {
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.95f).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (transfer && candidate.suggestedTransfer) candidate.route else if (candidate.outgoing) "Revisar ${candidate.label}" else "Revisar ingreso de ${candidate.provider}",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onClose, enabled = !busy) { Icon(Icons.Outlined.Close, stringResource(R.string.yape_cerrar_revision)) }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = FrancaSize.gutter, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when {
                    candidate.counterpart != null && transfer -> "Envío e ingreso por el mismo monto. Confirma para registrar una sola transferencia."
                    candidate.counterpart != null -> "El ingreso de Yape quedará pendiente para revisarlo por separado."
                    !transfer && candidate.merchantName != null -> "Comercio · ${candidate.merchantName}"
                    candidate.fromYape && transfer -> "Confirma si el dinero salió de tu Yape."
                    else -> stringResource(R.string.yape_comprueba_el_monto_y_elige_como_registrarlo)
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = amount, onValueChange = { amount = it.take(12) },
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    textStyle = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = amountColor,
                        unfocusedTextColor = amountColor,
                        errorTextColor = amountColor),
                    prefix = { Text(stringResource(R.string.yape_s), color = amountColor) },
                    label = { Text(stringResource(R.string.yape_monto_en_soles)) }, singleLine = true, enabled = !busy, readOnly = transfer && candidate.counterpart != null,
                    isError = cents == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done))
                if (accounts.size > 1 || transfer) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !transfer, onClick = { transfer = false }, enabled = !busy,
                            label = { Text(entryLabel) })
                        FilterChip(selected = transfer, onClick = {
                            if (candidate.counterpart != null) {
                                amount = "${candidate.amountCents / 100}.${(candidate.amountCents % 100).toString().padStart(2, '0')}"
                            }
                            transfer = true
                        }, enabled = !busy && accounts.size > 1,
                            label = { Text(stringResource(R.string.yape_entre_mis_cuentas)) })
                    }
                }
                fun openAccountPicker(field: PaymentAccountField) {
                    focus.clearFocus()
                    keyboard?.hide()
                    accountPicker = field
                }
                RegisterPaymentAccountField(mainField, account, !busy && accounts.isNotEmpty()) {
                    openAccountPicker(mainField)
                }
                Column(Modifier.fillMaxWidth().francaPageEnter(transfer, forward = transfer)) {
                    if (transfer) {
                        RegisterPaymentAccountField(otherField, otherAccount, !busy && accounts.any { it.id != accountId }) {
                            openAccountPicker(otherField)
                        }
                    } else {
                        RegisterCategoryField(selectedCategory, enabled = !busy) {
                            focus.clearFocus()
                            keyboard?.hide()
                            showCategories = true
                        }
                        suggestion?.takeIf { candidate.recipientKey != null }?.let { learned ->
                            androidx.compose.material3.SuggestionChip(
                                onClick = { categoryId = learned.id }, enabled = !busy,
                                label = { Text("Sugerida · ${learned.name}") }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(horizontal = FrancaSize.gutter, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Button(enabled = !busy && missing == null, modifier = Modifier.fillMaxWidth().heightIn(min = FrancaSize.action),
                    shape = MaterialTheme.shapes.medium,
                    onClick = {
                        if (account != null && cents != null && (!transfer || otherAccount != null)) {
                            focus.clearFocus()
                            keyboard?.hide()
                            onConfirm(account.id, cents, selectedCategory?.id.takeUnless { transfer }, otherAccount?.id.takeIf { transfer })
                        }
                    }) {
                    Text(if (busy) "Guardando…" else if (transfer && candidate.suggestedTransfer) "Confirmar transferencia" else if (transfer) "Guardar transferencia"
                        else if (candidate.outgoing) "Guardar gasto" else "Guardar ingreso")
                }
                (missing ?: error)?.let {
                    Text(it, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = { focus.clearFocus(); keyboard?.hide(); confirmDiscard = true }, enabled = !busy) {
                    Text(stringResource(R.string.yape_descartar_aviso))
                }
            }
        }
    }
    accountPicker?.let { field ->
        val choosingMain = field == mainField
        val excluded = if (choosingMain && transfer) otherAccount?.id else if (!choosingMain) account?.id else null
        RegisterAccountSheet(
            accounts.filter { it.id != excluded },
            if (choosingMain) account?.id else otherAccount?.id,
            onDismiss = { accountPicker = null },
            title = field.pickerTitle
        ) { id ->
            if (choosingMain) accountId = id else otherAccountId = id
            accountPicker = null
        }
    }
    if (showCategories && !transfer) {
        RegisterCategorySheet(
            categories, selectedCategory?.id, registrationContext = "${candidate.provider} · $entryLabel",
            onSelect = { categoryId = it; showCategories = false },
            onDismiss = { showCategories = false },
            suggestion = suggestion
        )
    }
    if (confirmDiscard) {
        AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text(stringResource(R.string.yape_descartar_aviso_2)) },
            text = { Text(stringResource(R.string.yape_se_quitara_de_los_avisos_pendientes_sin_guardar)) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDiscard() }, enabled = !busy) { Text(stringResource(R.string.yape_descartar)) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.action_cancel)) } })
    }
}
