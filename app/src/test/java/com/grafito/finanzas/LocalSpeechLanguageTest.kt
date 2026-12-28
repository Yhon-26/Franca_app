package com.grafito.finanzas

import com.grafito.finanzas.notifications.localSpanishLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSpeechLanguageTest {
    @Test fun prefersPeruvianSpanish() {
        assertEquals("es-PE", localSpanishLanguage(listOf("es-US", "es-PE")))
    }

    @Test fun usesInstalledSpanishWhenPeruvianModelIsMissing() {
        assertEquals("es-US", localSpanishLanguage(listOf("en-US", "es-US")))
    }

    @Test fun neverSwitchesToAnotherLanguage() {
        assertEquals("es-PE", localSpanishLanguage(listOf("en-US", "et-EE", "esp")))
        assertEquals("es-PE", localSpanishLanguage(emptyList()))
    }
}
