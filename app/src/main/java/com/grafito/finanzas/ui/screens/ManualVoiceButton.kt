package com.grafito.finanzas.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.grafito.finanzas.notifications.dictate
import kotlinx.coroutines.CancellationException

internal val LocalManualSpeech = staticCompositionLocalOf<(suspend () -> String?)?> { null }

@Composable
internal fun ManualVoiceButton(enabled: Boolean, autoStart: Boolean, onStart: () -> Unit,
    hint: String = "Gasté 15 soles en taxi en efectivo",
    description: String = "Dictar movimiento",
    invalid: String = "No pude identificar un solo movimiento. Di el monto y la cuenta. Para transferir, indica origen y destino.",
    onPhrase: (String) -> Boolean) {
    val context = LocalContext.current
    val speech = LocalManualSpeech.current
    var volume by remember { mutableFloatStateOf(0f) }
    var listening by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var allowSystem by remember { mutableStateOf<Boolean?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed && allowSystem != null) listening = true else error = "Permite usar el micrófono para dictar."
    }
    var choosing by remember { mutableStateOf(false) }
    fun begin() {
        onStart()
        volume = 0f
        ready = false
        error = null
        if (speech != null || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED) listening = true
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun start() {
        error = null
        if (speech != null) begin() else choosing = true
    }
    if (choosing) VoiceConsent(onCancel = { choosing = false }) { external ->
        choosing = false
        allowSystem = external
        begin()
    }
    LaunchedEffect(Unit) { if (autoStart) start() }
    FilledTonalIconButton(enabled = enabled && !listening, onClick = { start() }) {
        Icon(Icons.Outlined.Mic, description, tint = MaterialTheme.colorScheme.primary)
    }
    if (listening) {
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { listening = false }
        LaunchedEffect(Unit) {
            val phrase = try {
                if (speech != null) speech() else {
                    val result = dictate(context, allowSystem == true, { volume = it }) { ready = true }
                    if (result.localUnavailable)
                        error = "El dictado local no está disponible. Puedes escribir o elegir el servicio de Android."
                    result.phrase
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) { null }
            if (listening) {
                listening = false
                error = error ?: when {
                    phrase.isNullOrBlank() -> "No te escuché. Revisa el micrófono e inténtalo de nuevo."
                    !onPhrase(phrase) -> invalid
                    else -> null
                }
            }
        }
    }
    if (listening || error != null) {
        fun close() { listening = false; error = null }
        AlertDialog(onDismissRequest = { close() },
            title = { Text("Franca Voz") },
            text = { androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                if (ready && listening) com.grafito.finanzas.ui.components.VoiceMeter(volume)
                Text(error ?: if (ready) "Te escucho…\n«$hint»" else "Preparando el micrófono…") } },
            confirmButton = { if (!listening) TextButton(onClick = { start() }) { Text("Reintentar") } },
            dismissButton = { TextButton(onClick = { close() }) { Text("Cancelar") } })
    }
}

@Composable
internal fun VoiceConsent(onCancel: () -> Unit, choose: (Boolean) -> Unit) {
    AlertDialog(onDismissRequest = onCancel,
        title = { Text("Cómo usar el micrófono") },
        text = { Text("Franca transcribe lo que dictes sin guardar el audio. El modo local requiere un idioma compatible en el teléfono. Si autorizas el servicio de Android, podría enviar tu voz y datos financieros a su proveedor cuando falle el modo local. Esta elección solo se aplica a este dictado.") },
        confirmButton = { TextButton(onClick = { choose(false) }) { Text("Solo en el teléfono") } },
        dismissButton = {
            androidx.compose.foundation.layout.Column {
                TextButton(onClick = { choose(true) }) { Text("Permitir servicio de Android") }
                TextButton(onClick = onCancel) { Text("Cancelar") }
            }
        })
}
