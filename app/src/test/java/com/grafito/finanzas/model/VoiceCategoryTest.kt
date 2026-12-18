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

    private fun match(text: String, outgoing: Boolean, catalog: List<CategoryEntity>) =
        (VoiceCategory.interpret(text, outgoing, catalog) as? VoiceIntent.Record)?.category

    @Test fun naturalPhrasesKeepTheConcept() {
        assertEquals(VoiceIntent.Record(categories[0], "Almuerzo en la universidad"),
            VoiceCategory.interpret("Pagué el almuerzo en la universidad.", true, categories))
        assertEquals(VoiceIntent.Record(categories[1], "Taxi a casa"),
            VoiceCategory.interpret("Fue un taxi a casa", true, categories))
        assertEquals(VoiceIntent.Record(categories[2], "Venta de libros"),
            VoiceCategory.interpret("Me pagaron por una venta de libros", false, categories))
        assertEquals(4L, match("Pagué mis clases de inglés de diciembre", true, categories)?.id)
        assertEquals(1L, match("Almorcé en la universidad", true, categories)?.id)
        assertEquals(2L, match("Tomé una combi para ir a clases", true, categories)?.id)
        assertEquals(VoiceIntent.Record(categories[1], null),
            VoiceCategory.interpret("Regístralo como transporte", true, categories))
    }

    @Test fun avoidsPartialWordsNegationsAndConflictingDirections() {
        for (phrase in listOf("no era taxi", "taxista", "el almuerzo y el pasaje",
                "me pagaron el almuerzo", "no guardes mi comida", "almuerzo o taxi", "buscando libros")) {
            assertNull(match(phrase, true, categories))
        }
        assertNull(match("pagué una venta", false, categories))
        assertEquals(VoiceIntent.Cancel, VoiceCategory.interpret("Cancela", true, categories))
        assertEquals(VoiceIntent.Transfer, VoiceCategory.interpret("Es una transferencia entre mis cuentas", false, categories))
    }

    @Test fun handlesNamedCategoriesAndCommonPeruvianPhrases() {
        val catalog = categories + listOf(CategoryEntity(5, "Educación", ""), CategoryEntity(6, "Salud", ""),
            CategoryEntity(7, "Devoluciones", "", EntryType.INCOME), CategoryEntity(8, "Compras", ""))
        assertEquals(5L, match("Pagué la pensión de la universidad", true, catalog)?.id)
        assertEquals(6L, match("Compra de medicinas en la botica", true, catalog)?.id)
        assertEquals(7L, match("Me devolvieron un préstamo", false, catalog)?.id)
        assertEquals(2L, match("Pasaje en mototaxi", true, catalog)?.id)
    }

    @Test fun matchesOneSpokenCategory() {
        for (phrase in listOf("Comida.", "comidas", "ALIMENTACION", "almuerzo")) {
            assertEquals(1L, match(phrase, true, categories)?.id)
        }
        assertEquals(2L, match("transporte", true, categories)?.id)
        assertEquals(3L, match("venta", false, categories)?.id)
        assertEquals(4L, match("clases de ingles", true, categories)?.id)
    }

    @Test fun customNamesTakePriorityAndAmbiguityNeverSaves() {
        val custom = categories + CategoryEntity(5, "Comida", "")
        assertEquals(5L, match("comida", true, custom)?.id)
        assertNull(match("comida", true, custom + CategoryEntity(6, "Comida", "")))
        assertNull(match("comida", false, categories))
        assertNull(match("ventas", true, categories))
        assertNull(match("taxi o almuerzo", true, categories))
    }

    @Test fun onlyUsesIdentifiedAccounts() {
        val accounts = listOf(AccountEntity(1, "Yape"), AccountEntity(2, "Interbank"))
        assertEquals(2L, VoiceCategory.account("Plin", accounts)?.id)
        assertEquals(1L, VoiceCategory.account("Yape", accounts)?.id)
        assertNull(VoiceCategory.account("Plin", accounts.take(1)))
        assertNull(VoiceCategory.account("Yape", accounts + AccountEntity(3, "Yape")))
    }
}
