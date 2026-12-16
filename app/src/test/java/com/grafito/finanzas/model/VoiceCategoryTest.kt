package com.grafito.finanzas.model

import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCategoryTest {
    private val categories = listOf(CategoryEntity(1, "Alimentación", ""), CategoryEntity(2, "Transporte", ""),
        CategoryEntity(3, "Ventas", "", EntryType.INCOME), CategoryEntity(4, "Clases de inglés", ""))

    @Test fun matchesOneSpokenCategory() {
        for (phrase in listOf("Comida.", "comidas", "ALIMENTACION", "almuerzo")) {
            assertEquals(1L, VoiceCategory.match(phrase, true, categories)?.id)
        }
        assertEquals(2L, VoiceCategory.match("transporte", true, categories)?.id)
        assertEquals(3L, VoiceCategory.match("venta", false, categories)?.id)
        assertEquals(4L, VoiceCategory.match("clases de ingles", true, categories)?.id)
    }

    @Test fun customNamesTakePriorityAndAmbiguityNeverSaves() {
        val custom = categories + CategoryEntity(5, "Comida", "")
        assertEquals(5L, VoiceCategory.match("comida", true, custom)?.id)
        assertNull(VoiceCategory.match("comida", true, custom + CategoryEntity(6, "Comida", "")))
        assertNull(VoiceCategory.match("comida", false, categories))
        assertNull(VoiceCategory.match("ventas", true, categories))
        assertNull(VoiceCategory.match("taxi o almuerzo", true, categories))
    }

    @Test fun onlyUsesIdentifiedAccounts() {
        val accounts = listOf(AccountEntity(1, "Yape"), AccountEntity(2, "Interbank"))
        assertEquals(2L, VoiceCategory.account("Plin", accounts)?.id)
        assertEquals(1L, VoiceCategory.account("Yape", accounts)?.id)
        assertNull(VoiceCategory.account("Plin", accounts.take(1)))
        assertNull(VoiceCategory.account("Yape", accounts + AccountEntity(3, "Yape")))
    }
}
