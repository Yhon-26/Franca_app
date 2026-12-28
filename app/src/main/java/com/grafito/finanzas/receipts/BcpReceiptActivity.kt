package com.grafito.finanzas.receipts

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import android.app.Application
import android.content.Intent
import android.os.Bundle
import com.grafito.finanzas.ui.components.PaymentResultNotice
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.BcpMailInbox
import com.grafito.finanzas.data.BcpMailSuggestion
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.FinanceRepository
import com.grafito.finanzas.data.ReceiptSaveResult
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.ui.components.francaPageEnter
import com.grafito.finanzas.ui.components.FrancaCue
import com.grafito.finanzas.ui.components.LocalFrancaSounds
import com.grafito.finanzas.ui.components.ProvideFrancaSounds
import com.grafito.finanzas.ui.components.ScreenTitle
import com.grafito.finanzas.ui.screens.PaymentAccountField
import com.grafito.finanzas.ui.screens.RegisterAccountSheet
import com.grafito.finanzas.data.recipientSuggestion
import com.grafito.finanzas.ui.screens.RegisterCategoryField
import com.grafito.finanzas.ui.screens.RegisterPaymentAccountField
import com.grafito.finanzas.ui.screens.RegisterCategoryPicker
import com.grafito.finanzas.ui.screens.RegisterCategorySheet
import com.grafito.finanzas.ui.components.FrancaProtectedContent
import com.grafito.finanzas.ui.theme.FrancaWindowTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

open class BcpReceiptActivity : ComponentActivity() {
    private val model: BcpReceiptViewModel by viewModels()
    protected open val gmailReview = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sourcePackages = buildSet {
            callingPackage?.let(::add)
            if (android.os.Build.VERSION.SDK_INT >= 34) launchedFromPackage?.let(::add)

        }
        setContent {
            ProvideFrancaSounds {
                FrancaWindowTheme(window) {
                    FrancaProtectedContent(this@BcpReceiptActivity) {
                        val state by model.state.collectAsStateWithLifecycle()
                        val accounts by model.accounts.collectAsStateWithLifecycle()
                        val categories by model.categories.collectAsStateWithLifecycle()
                        val playSound = LocalFrancaSounds.current
                        BackHandler(enabled = (state as? ReceiptReview.Ready)?.saving == true || (state as? ReceiptReview.ChooseCategory)?.saving == true) {}
                        LaunchedEffect(state) {
                            if (state == ReceiptReview.Saved) {
                                playSound(FrancaCue.SAVED)
                            }
                            if (state == ReceiptReview.Dismissed) finish()
                        }
                        LaunchedEffect(Unit) { model.receive(intent, gmailReview, sourcePackages) }
                        if (state == ReceiptReview.Saved) {
                            PaymentResultNotice(stringResource(R.string.bcp_movimiento_guardado), ::finish)
                            return@FrancaProtectedContent
                        }
                        Scaffold(containerColor = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) { padding ->
                            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
                                val title = if (gmailReview) "Pago BCP detectado" else stringResource(R.string.receipt_register_payment)
                                when (val review = state) {
                                    is ReceiptReview.Confirm -> AlertDialog(
                                        onDismissRequest = ::finish,
                                        title = { Text("Revisa el comprobante") },
                                        text = {
                                            Text("Gasto de ${Money.format(review.amount)} en ${review.account}. " +
                                                "Comprueba el importe antes de guardar. Si la cuenta no existe, se creará con saldo inicial cero.")
                                        },
                                        confirmButton = { TextButton(onClick = { model.confirmReceipt(true) }) { Text("Confirmar gasto") } },
                                        dismissButton = {
                                            Column {
                                                TextButton(onClick = { model.confirmReceipt(false) }) { Text("Revisar o editar") }
                                                TextButton(onClick = ::finish) { Text("Cancelar") }
                                            }
                                        })
                                    is ReceiptReview.ChooseCategory -> Column(Modifier.widthIn(max = 620.dp).fillMaxSize().padding(top = 12.dp)) {
                                        if (review.error) Text(stringResource(R.string.receipt_category_retry), Modifier.padding(horizontal = 20.dp),
                                            color = MaterialTheme.colorScheme.error)
                                        if (review.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                                        else RegisterCategoryPicker(
                                            categories.filter { it.type == EntryType.EXPENSE }, null,
                                            stringResource(R.string.receipt_saved_summary, review.label), model::categorize, ::finish,
                                            Modifier.fillMaxSize(), suggestion = review.suggestion, backLabel = stringResource(R.string.transfer_cerrar)
                                        )
                                    }
                                    is ReceiptReview.Ready -> ReceiptForm(
                                        title, review, accounts, categories, ::finish, model::discard, model::save
                                    )
                                    else -> Column(
                                        Modifier.widthIn(max = 620.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        ScreenTitle(title)
                                        when (review) {
                                            ReceiptReview.Reading -> {
                                                FrancaSkeleton(SkeletonLayout.FORM)
                                                Text(stringResource(R.string.bcp_leyendo_la_constancia))
                                                OutlinedButton(onClick = ::finish) { Text(stringResource(R.string.action_cancel)) }
                                            }
                                            ReceiptReview.Unreadable -> ReceiptMessage("No pudimos abrir la constancia. Vuelve a compartirla desde Yape o BCP.", ::finish)
                                            ReceiptReview.Duplicate -> ReceiptMessage("Esta constancia ya está registrada en Franca.", ::finish)
                                            ReceiptReview.Unavailable -> ReceiptMessage("Este aviso ya no está pendiente o no pudo abrirse.", ::finish)
                                            ReceiptReview.Saved -> Text(stringResource(R.string.bcp_movimiento_guardado))
                                            ReceiptReview.Dismissed -> Text(stringResource(R.string.bcp_aviso_descartado))
                                            is ReceiptReview.Ready, is ReceiptReview.Confirm, is ReceiptReview.ChooseCategory -> Unit
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class BcpMailReviewActivity : BcpReceiptActivity() {
    override val gmailReview = true
}

internal sealed interface ReceiptReview {
    data object Reading : ReceiptReview
    data object Unreadable : ReceiptReview
    data object Duplicate : ReceiptReview
    data object Unavailable : ReceiptReview
    data class Confirm(val account: String, val amount: Long) : ReceiptReview
    data class ChooseCategory(val fingerprint: String, val label: String, val saving: Boolean = false,
                              val error: Boolean = false, val suggestion: CategoryEntity? = null) : ReceiptReview
    data object Saved : ReceiptReview
    data object Dismissed : ReceiptReview
    data class Ready(val receipt: SharedReceipt, val mail: BcpMailSuggestion? = null,
                     val saving: Boolean = false, val error: String? = null,
                     val suggestion: CategoryEntity? = null) : ReceiptReview
}

internal class BcpReceiptViewModel(application: Application) : AndroidViewModel(application) {
    private val database = FinanceDatabase.get(application)
    private val repository = FinanceRepository(database)
    private val inbox = BcpMailInbox(database)
    private val reader = SharedReceiptReader(application)
    private var started = false
    private val confirmation = kotlinx.coroutines.CompletableDeferred<Boolean>()
    fun confirmReceipt(save: Boolean) {
        if (state.value is ReceiptReview.Confirm) confirmation.complete(save)
    }
    val state = MutableStateFlow<ReceiptReview>(ReceiptReview.Reading)
    val accounts = database.dao().accounts().catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val categories = database.dao().categories().catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun receive(intent: Intent, gmailReview: Boolean, sourcePackages: Set<String>) {
        if (started) return
        started = true
        viewModelScope.launch {
            try {
                database.initialize()
                if (gmailReview) {
                    val mail = intent.data?.schemeSpecificPart?.let { inbox.findPending(it) }
                    state.value = if (mail == null) ReceiptReview.Unavailable
                    else ReceiptReview.Ready(SharedReceipt(mail.id, mail.amountCents), mail = mail)
                    return@launch
                }
                val receipt = reader.read(intent)
                val learned = database.dao().recipientSuggestion(receipt.recipientKey)
                state.value = if (repository.isDuplicateSharedReceipt(receipt.fingerprint, receipt.operationFingerprint)) {
                    receipt.operationFingerprint?.let { if (inbox.findPending(it) == null) BcpMailAlerts.cancel(getApplication(), it) }
                    ReceiptReview.Duplicate
                } else {
                    val source = receipt.source
                    val cents = receipt.suggestedCents
                    val operation = receipt.operationFingerprint
                    if (source != null && reader.isFrom(source, intent, sourcePackages) && cents != null && operation != null) {
                        state.value = ReceiptReview.Confirm(source.account, cents)
                        if (!confirmation.await()) {
                            state.value = ReceiptReview.Ready(receipt, suggestion = learned)
                            return@launch
                        }
                        state.value = ReceiptReview.Ready(receipt, suggestion = learned, saving = true)
                        when (repository.saveSharedExpense(receipt.fingerprint, operation, cents, source.account,
                            receipt.occurredAt ?: System.currentTimeMillis(), receipt.recipientKey, receipt.merchantName)) {
                            ReceiptSaveResult.SAVED -> {
                                if (source == PaymentSource.BCP) BcpMailAlerts.cancel(getApplication(), operation)
                                ReceiptReview.ChooseCategory(receipt.fingerprint,
                                    "${receipt.merchantName ?: "Pago con ${source.account}"} · ${Money.format(cents)}", suggestion = learned)
                            }
                            ReceiptSaveResult.DUPLICATE -> ReceiptReview.Duplicate
                            ReceiptSaveResult.INVALID -> ReceiptReview.Ready(receipt, suggestion = learned)
                        }
                    } else ReceiptReview.Ready(receipt, suggestion = learned)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.value = if (gmailReview) ReceiptReview.Unavailable else ReceiptReview.Unreadable
            }
        }
    }

    fun save(cents: Long, from: Long, to: Long?, note: String, category: Long?) {
        val current = state.value as? ReceiptReview.Ready ?: return
        if (current.saving) return
        state.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val mail = current.mail
                val result = if (mail != null) inbox.confirm(mail.id, cents, from, to, note, category)
                else repository.saveBcpReceipt(current.receipt.fingerprint, cents, from, to, note.ifBlank {
                    if (to != null) "Transferencia" else current.receipt.merchantName ?: current.receipt.source?.let { "Pago con ${it.account}" } ?: "Pago"
                }, categoryId = category,
                    occurredAt = current.receipt.occurredAt ?: System.currentTimeMillis(), operationFingerprint = current.receipt.operationFingerprint,
                    recipientKey = current.receipt.recipientKey)
                val operation = mail?.id ?: current.receipt.operationFingerprint
                if (operation != null && result != ReceiptSaveResult.INVALID && inbox.findPending(operation) == null)
                    BcpMailAlerts.cancel(getApplication(), operation)
                state.value = when (result) {
                    ReceiptSaveResult.SAVED -> ReceiptReview.Saved
                    ReceiptSaveResult.DUPLICATE -> ReceiptReview.Duplicate
                    ReceiptSaveResult.INVALID -> current.copy(error = "Revisa el monto y las cuentas seleccionadas.")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.value = current.copy(error = "No se pudo guardar. Inténtalo de nuevo.")
            }
        }
    }

    fun categorize(category: Long?) {
        val review = state.value as? ReceiptReview.ChooseCategory ?: return
        if (review.saving) return
        if (category == null) {
            state.value = ReceiptReview.Saved
            return
        }
        state.value = review.copy(saving = true)
        viewModelScope.launch {
            try {
                state.value = if (database.dao().categorizeSharedExpense(review.fingerprint, category) == 1)
                    ReceiptReview.Saved else review.copy(error = true)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.value = review.copy(error = true)
            }
        }
    }

    fun discard() {
        val current = state.value as? ReceiptReview.Ready ?: return
        val mail = current.mail ?: return
        if (current.saving) return
        state.value = current.copy(saving = true)
        viewModelScope.launch {
            try {
                database.bcpMailSuggestions().dismiss(mail.id)
                BcpMailAlerts.cancel(getApplication(), mail.id)
                state.value = ReceiptReview.Dismissed
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state.value = current.copy(error = "No se pudo descartar el aviso. Inténtalo de nuevo.")
            }
        }
    }
}

@Composable
private fun ReceiptMessage(message: String, onClose: () -> Unit) {
    Text(message)
    OutlinedButton(onClick = onClose) { Text(stringResource(R.string.bcp_volver)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiptForm(title: String, review: ReceiptReview.Ready, accounts: List<AccountEntity>, categories: List<CategoryEntity>,
                        onClose: () -> Unit, onDiscard: () -> Unit, onSave: (Long, Long, Long?, String, Long?) -> Unit) {
    var amount by rememberSaveable(review.receipt.fingerprint) {
        mutableStateOf(review.receipt.suggestedCents?.let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}" }.orEmpty())
    }
    var note by rememberSaveable { mutableStateOf("") }
    var fromId by rememberSaveable { mutableStateOf<Long?>(null) }
    var toId by rememberSaveable { mutableStateOf<Long?>(null) }
    var transfer by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showCategories by rememberSaveable(review.receipt.fingerprint) { mutableStateOf(false) }
    var accountPicker by rememberSaveable { mutableStateOf<PaymentAccountField?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var accountPrefilled by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val expenseCategories = remember(categories) { categories.filter { it.type == EntryType.EXPENSE } }
    val selectedCategory = expenseCategories.find { it.id == categoryId }
    LaunchedEffect(accounts) {
        if (!accountPrefilled && accounts.isNotEmpty()) {
            fromId = accounts.singleOrNull { it.name.equals(review.receipt.source?.account ?: "BCP", ignoreCase = true) }?.id
            accountPrefilled = true
        }
    }
    val cents = Money.parse(amount)
    val from = accounts.find { it.id == fromId }
    val to = accounts.find { it.id == toId && it.id != fromId }
    val missing = when {
        cents == null -> "Escribe un monto válido"
        accounts.isEmpty() -> "Añade una cuenta en Ajustes"
        from == null -> "Elige la cuenta de origen"
        transfer && to == null -> "Elige la cuenta de destino"
        else -> null
    }
    fun finishEditing() {
        focus.clearFocus()
        keyboard?.hide()
    }

    Column(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenTitle(title)
            Text(stringResource(R.string.yape_comprueba_el_monto_y_elige_como_registrarlo), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (review.mail == null && review.receipt.source == PaymentSource.BCP && review.receipt.operationFingerprint == null) {
                Text(stringResource(R.string.bcp_check_history),
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!transfer) review.receipt.merchantName?.let { Text("Comercio · $it") }
                    if (review.receipt.suggestedCents == null) {
                        Text(review.receipt.issue?.message ?: stringResource(R.string.bcp_escribe_el_importe_en_soles), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(value = amount, onValueChange = { amount = it.take(12) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.bcp_importe_en_soles)) }, singleLine = true, enabled = !review.saving,
                        shape = MaterialTheme.shapes.medium,
                        textStyle = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                        prefix = { Text(stringResource(R.string.yape_s), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        isError = amount.isNotBlank() && cents == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { finishEditing() }))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !transfer, onClick = { transfer = false }, enabled = !review.saving, label = { Text(stringResource(R.string.entry_expense)) })
                        FilterChip(selected = transfer, onClick = { transfer = true }, enabled = accounts.size >= 2 && !review.saving,
                            label = { Text(stringResource(R.string.yape_entre_mis_cuentas)) })
                    }
                    RegisterPaymentAccountField(PaymentAccountField.ORIGIN, from, !review.saving && accounts.isNotEmpty()) {
                        finishEditing()
                        accountPicker = PaymentAccountField.ORIGIN
                    }
                    Column(Modifier.fillMaxWidth().francaPageEnter(transfer, forward = transfer)) {
                        if (transfer) {
                            RegisterPaymentAccountField(PaymentAccountField.DESTINATION, to,
                                !review.saving && accounts.any { it.id != fromId }) {
                                finishEditing()
                                accountPicker = PaymentAccountField.DESTINATION
                            }
                        } else {
                            RegisterCategoryField(selectedCategory, enabled = !review.saving) {
                                finishEditing()
                                showCategories = true
                            }
                            review.suggestion?.takeIf { selectedCategory == null }?.let { learned ->
                                androidx.compose.material3.SuggestionChip(
                                    onClick = { categoryId = learned.id }, enabled = !review.saving,
                                    label = { Text("Sugerida · ${learned.name}") }
                                )
                            }
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it.take(160) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.bcp_concepto_opcional)) }, singleLine = true, enabled = !review.saving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { finishEditing() }))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            (review.error ?: missing)?.let {
                Text(it, Modifier.padding(bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    if (cents != null && from != null && (!transfer || to != null)) {
                        finishEditing()
                        onSave(cents, from.id, to?.id.takeIf { transfer }, note, selectedCategory?.id.takeUnless { transfer })
                    }
                },
                enabled = !review.saving && missing == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(if (review.saving) "Guardando…" else if (transfer) "Guardar transferencia" else "Guardar gasto")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                TextButton(onClick = onClose, enabled = !review.saving) { Text(stringResource(R.string.action_cancel)) }
                if (review.mail != null) {
                    TextButton(
                        onClick = { finishEditing(); confirmDiscard = true },
                        enabled = !review.saving,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text(stringResource(R.string.yape_descartar_aviso)) }
                }
            }
        }
    }

    accountPicker?.let { field ->
        val origin = field == PaymentAccountField.ORIGIN
        val excluded = if (origin && transfer) to?.id else if (!origin) from?.id else null
        RegisterAccountSheet(accounts.filter { it.id != excluded }, if (origin) from?.id else to?.id,
            onDismiss = { accountPicker = null }, title = field.pickerTitle) { id ->
            if (origin) fromId = id else toId = id
            accountPicker = null
        }
    }
    if (confirmDiscard && review.mail != null) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.yape_descartar_aviso_2)) },
            text = { Text(stringResource(R.string.yape_se_quitara_de_los_avisos_pendientes_sin_guardar)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDiscard() }, enabled = !review.saving) {
                    Text(stringResource(R.string.yape_descartar))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
    if (showCategories && !transfer) {
        RegisterCategorySheet(
            expenseCategories, selectedCategory?.id, registrationContext = (review.receipt.source?.account ?: if (review.mail != null) "BCP" else "Pago") + " · Gasto",
            onSelect = { categoryId = it; showCategories = false },
            suggestion = review.suggestion, onDismiss = { showCategories = false }
        )
    }
}
