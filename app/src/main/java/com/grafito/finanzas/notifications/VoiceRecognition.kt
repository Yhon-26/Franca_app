package com.grafito.finanzas.notifications

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import androidx.annotation.RequiresApi
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal data class Dictation(val phrase: String? = null, val error: Int? = null, val localUnavailable: Boolean = false)

internal suspend fun dictate(context: Context, allowSystem: Boolean, onVolume: (Float) -> Unit, onReady: () -> Unit): Dictation {
    if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
        val local = recognize(context, true, onVolume, onReady)
        if (local.error !in listOf(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) return local
    }
    if (!allowSystem) return Dictation(localUnavailable = true)
    if (!SpeechRecognizer.isRecognitionAvailable(context)) return Dictation(error = SpeechRecognizer.ERROR_CLIENT)
    return recognize(context, false, onVolume, onReady)
}

internal fun localSpanishLanguage(installed: List<String>): String {
    val spanish = installed.filter { it.substringBefore('-').equals("es", ignoreCase = true) }
    return spanish.firstOrNull { it.equals("es-PE", ignoreCase = true) }
        ?: spanish.firstOrNull() ?: "es-PE"
}

@RequiresApi(33)
private suspend fun installedSpanish(context: Context, recognizer: SpeechRecognizer, request: Intent): String? =
    withTimeoutOrNull(1500L) {
        suspendCancellableCoroutine { result ->
            recognizer.checkRecognitionSupport(Intent(request), context.mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        if (result.isActive) result.resume(localSpanishLanguage(support.installedOnDeviceLanguages))
                    }
                    override fun onError(error: Int) {
                        if (result.isActive) result.resume("es-PE")
                    }
                })
        }
    }

private suspend fun recognize(context: Context, local: Boolean, onVolume: (Float) -> Unit, onReady: () -> Unit): Dictation {
    val recognizer = if (local && Build.VERSION.SDK_INT >= 31) {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    } else SpeechRecognizer.createSpeechRecognizer(context)
    val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    }
    try {
        if (local && Build.VERSION.SDK_INT >= 33) {
            val language = installedSpanish(context, recognizer, request)
            if (language != null) request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        }
        return withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine { result ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (result.isActive) onReady()
                    }
                    override fun onResults(results: Bundle?) {
                        val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (result.isActive) result.resume(Dictation(phrase))
                    }
                    override fun onError(error: Int) {
                        if (result.isActive) result.resume(Dictation(error = error))
                    }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) {
                        if (result.isActive && rmsdB.isFinite()) onVolume(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                    }
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                recognizer.startListening(request)
            }
        } ?: Dictation(error = SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
    } finally {
        recognizer.destroy()
    }
}
