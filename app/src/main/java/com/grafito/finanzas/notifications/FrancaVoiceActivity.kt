package com.grafito.finanzas.notifications

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grafito.finanzas.model.FinanceState
import com.grafito.finanzas.model.FinanceViewModel
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.VoiceCategory
import com.grafito.finanzas.model.VoiceIntent
import com.grafito.finanzas.model.YapePaymentsViewModel
import com.grafito.finanzas.model.YapeReviewState
import com.grafito.finanzas.ui.components.FrancaProtectedContent
import com.grafito.finanzas.ui.components.MovementFeedbackHost
import com.grafito.finanzas.ui.components.MovementNotice
import com.grafito.finanzas.ui.theme.FrancaWindowTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class FrancaVoiceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.data?.schemeSpecificPart ?: run { finish(); return }
        setContent {
            FrancaWindowTheme(window, transparent = true) {
                FrancaProtectedContent(this@FrancaVoiceActivity) {
                    val vm: FinanceViewModel = viewModel()
                    val payments: YapePaymentsViewModel = viewModel(factory = YapePaymentsViewModel.Factory)
                    val data by vm.state.collectAsStateWithLifecycle()
                    val loadError by vm.loadError.collectAsStateWithLifecycle()
                    val review by payments.review.collectAsStateWithLifecycle()
                    val state = review?.state
                    LaunchedEffect(id) { payments.open(id) }
                    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp), contentAlignment = Alignment.Center) {
                        when {
                            state is YapeReviewState.Saved -> {
                                val confirmation = state.confirmation
                                val scope = rememberCoroutineScope()
                                var undoing by remember { mutableStateOf(false) }
                                var undoFailed by remember { mutableStateOf(false) }
                                val name = data.categories.find { it.id == confirmation.transaction.categoryId }?.name
                                val feedback = remember(confirmation, undoFailed) {
                                    if (undoFailed) MovementNotice("No se pudo deshacer", error = true)
                                    else MovementNotice(listOfNotNull("Guardado", name,
                                        confirmation.transaction.note.takeIf { it != confirmation.suggestion.label })
                                        .joinToString(" · ")) {
                                        if (!undoing) {
                                            undoing = true
                                            scope.launch {
                                                if (payments.undo(confirmation)) {
                                                    YapeAlerts.show(applicationContext, confirmation.suggestion)
                                                    finish()
                                                } else undoFailed = true
                                            }
                                        }
                                    }
                                }
                                MovementFeedbackHost(feedback, Modifier.align(Alignment.TopCenter), ::finish)
                            }
                            loadError || state == YapeReviewState.LoadFailed ->
                                MovementFeedbackHost(remember { MovementNotice("No se pudo abrir el pago", true) }, onDismiss = ::finish)
                            state == YapeReviewState.Unavailable ->
                                MovementFeedbackHost(remember { MovementNotice("Este pago ya se revisó") }, onDismiss = ::finish)
                            state is YapeReviewState.Ready && data.isLoaded -> {
                                BackHandler(enabled = state.busy) { }
                                if (state.notice.suggestedTransfer) {
                                    LaunchedEffect(id) {
                                        startActivity(Intent(this@FrancaVoiceActivity, YapeReviewActivity::class.java)
                                            .setData(intent.data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        finish()
                                    }
                                } else VoicePrompt(state, data, payments)
                            }
                            else -> CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun VoicePrompt(state: YapeReviewState.Ready, data: FinanceState, payments: YapePaymentsViewModel) {
        val notice = state.notice
        val account = VoiceCategory.account(notice.provider, data.accounts)
        val permission = Manifest.permission.RECORD_AUDIO
        var allowed by remember { mutableStateOf(checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
        var asked by remember { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var volume by remember { mutableFloatStateOf(0f) }
        var listening by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        var pendingConcept by rememberSaveable(notice.id) { mutableStateOf<String?>(null) }
        var transcript by remember { mutableStateOf<String?>(null) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            allowed = granted
            if (!granted) failure = "Permite el uso del micrófono para dictar."
        }
        var allowSystem by remember(notice.id) { mutableStateOf<Boolean?>(null) }
        if (allowSystem == null) {
            com.grafito.finanzas.ui.screens.VoiceConsent(onCancel = {
                startActivity(Intent(this@FrancaVoiceActivity, YapeReviewActivity::class.java).setData(intent.data))
                finish()
            }) { allowSystem = it }
            return
        }
        val lifecycleState by lifecycle.currentStateAsState()
        val resumed = lifecycleState == Lifecycle.State.RESUMED
        val error = when {
            account == null -> "Elige la cuenta de ${notice.provider} en el formulario."
            state.error != null -> state.error
            else -> failure
        }
        LaunchedEffect(resumed, allowed, account, attempt, pendingConcept, state.busy, error, data.categories) {
            if (!resumed || account == null || state.busy || error != null) return@LaunchedEffect
            if (!allowed) {
                if (!asked) {
                    asked = true
                    request.launch(permission)
                }
                return@LaunchedEffect
            }
            listening = false
            val result = try {
                dictate(this@FrancaVoiceActivity, allowSystem == true, { volume = it }) { listening = true }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Dictation(error = SpeechRecognizer.ERROR_CLIENT)
            }
            listening = false
            transcript = result.phrase
            when (val heard = VoiceCategory.interpret(result.phrase.orEmpty(), notice.outgoing, data.categories, pendingConcept)) {
                is VoiceIntent.Record -> payments.confirm(notice.id, account.id, notice.amountCents,
                    heard.category.id, null, heard.concept)
                is VoiceIntent.AskCategory -> pendingConcept = heard.concept
                VoiceIntent.Cancel -> finish()
                VoiceIntent.Transfer -> {
                    startActivity(Intent(this@FrancaVoiceActivity, YapeReviewActivity::class.java)
                        .setData(intent.data).putExtra("voiceTransfer", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    finish()
                }
                VoiceIntent.Ambiguous -> failure = "Dime solo una categoría para este movimiento."
                VoiceIntent.Unknown -> {
                    val type = if (notice.outgoing) "gasto" else "ingreso"
                    failure = if (result.localUnavailable) "Dictado local no disponible. Registra a mano o vuelve a elegir."
                    else when (result.error) {
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Revisa tu conexión e inténtalo otra vez."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permite el uso del micrófono para dictar."
                        SpeechRecognizer.ERROR_CLIENT -> "El dictado no está disponible."
                        else -> "No reconocí la categoría de $type."
                    }
                }
            }
        }
        Surface(Modifier.widthIn(max = 360.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Franca Voz", style = MaterialTheme.typography.titleMedium)
                Text("${notice.displayLabel} · ${Money.format(notice.amountCents)}", style = MaterialTheme.typography.titleLarge)
                if (listening) com.grafito.finanzas.ui.components.VoiceMeter(volume)
                else Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Icon(Icons.Outlined.Mic, null, Modifier.padding(16.dp).size(34.dp))
                }
                val prompt = when {
                    state.busy -> "Guardando…"
                    error != null -> error
                    pendingConcept != null -> if (listening) "¿Qué categoría le ponemos?" else "Preparando el micrófono…"
                    listening -> if (notice.outgoing) "¿En qué gastaste?" else "¿Por qué recibiste este pago?"
                    else -> "Preparando el micrófono…"
                }
                pendingConcept?.let {
                    Text("«$it»", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
                Text(prompt, textAlign = TextAlign.Center)
                if (error == null && listening && pendingConcept == null) {
                    Text(if (notice.outgoing) "Por ejemplo, «Fue un taxi al trabajo»"
                        else "Por ejemplo, «Me pagaron por la venta de libros»",
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
                if (error != null && account != null && state.error == null) {
                    transcript?.takeIf { it.isNotBlank() }?.let {
                        Text("«$it»", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    Button(onClick = {
                        transcript = null
                        failure = null
                        allowSystem = null
                        asked = false
                        attempt++
                    }) { Text("Volver a dictar") }
                }
                Row {
                    if (pendingConcept != null) {
                        TextButton(enabled = !state.busy, onClick = {
                            pendingConcept = null
                            failure = null
                            transcript = null
                            attempt++
                        }) { Text("Reiniciar") }
                    }
                    TextButton(enabled = !state.busy, onClick = { finish() }) { Text("Cerrar") }
                    TextButton(enabled = !state.busy, onClick = {
                        startActivity(Intent(this@FrancaVoiceActivity, YapeReviewActivity::class.java)
                            .setData(intent.data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }) { Text("Registrar a mano") }
                }
            }
        }
    }
}
