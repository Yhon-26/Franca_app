package com.grafito.finanzas

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test

// Capability probe only. No audio, model download or network recognizer.
@SdkSuppress(minSdkVersion = 33)
class LocalSpeechSupportTest {
    @Test fun spanishModels() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        check(context.packageName == "com.grafito.finanzas.validation")
        val result = Bundle()
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            result.putString("local", "unavailable")
        } else {
            val done = CountDownLatch(1)
            lateinit var recognizer: SpeechRecognizer
            try {
                runner.runOnMainSync {
                    recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")
                    }
                    recognizer.checkRecognitionSupport(request, context.mainExecutor,
                        object : RecognitionSupportCallback {
                            override fun onSupportResult(support: RecognitionSupport) {
                                fun spanish(tags: List<String>) = tags.filter {
                                    it.substringBefore('-').equals("es", ignoreCase = true)
                                }.joinToString(",").ifEmpty { "none" }
                                result.putString("installed", spanish(support.installedOnDeviceLanguages))
                                result.putString("supported", spanish(support.supportedOnDeviceLanguages))
                                done.countDown()
                            }
                            override fun onError(error: Int) {
                                result.putInt("supportError", error)
                                done.countDown()
                            }
                        })
                }
                assertTrue("Recognition support timeout", done.await(15, TimeUnit.SECONDS))
            } finally {
                runner.runOnMainSync { recognizer.destroy() }
            }
        }
        runner.sendStatus(2, result)
    }
}
