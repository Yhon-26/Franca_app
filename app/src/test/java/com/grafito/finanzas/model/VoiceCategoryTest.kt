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

    @Test fun separatesCategoryAndConceptInBothOrders() {
        assertEquals(VoiceIntent.Record(categories[1], null),
            VoiceCategory.interpret("Registra en la categoría transporte", true, categories))
        for (phrase in listOf("Fue un taxi al trabajo", "Transporte, taxi al trabajo",
                "Franca registra en la categoría transporte con el concepto taxi al trabajo",
                "Concepto taxi al trabajo en la categoría transporte", "Transporte y como detalle taxi al trabajo")) {
            assertEquals(phrase, VoiceIntent.Record(categories[1], "Taxi al trabajo"),
                VoiceCategory.interpret(phrase, true, categories))
        }
        assertEquals(VoiceIntent.Record(categories[2], "Pedido de José"),
            VoiceCategory.interpret("Ventas, concepto pedido de José", false, categories))
        assertEquals(VoiceIntent.Record(categories[0], "Almuerzo con mamá"),
            VoiceCategory.interpret("Anótalo como alimentación, almuerzo con mamá, por favor.", true, categories))
    }

    @Test fun asksOnceAndRetainsTheOriginalConcept() {
        val prompt = VoiceCategory.interpret("Fue una carrera al aeropuerto", true, categories)
        assertEquals(VoiceIntent.AskCategory("Carrera al aeropuerto"), prompt)
        val pending = (prompt as VoiceIntent.AskCategory).concept
        assertEquals(VoiceIntent.Record(categories[1], pending),
            VoiceCategory.interpret("Transporte", true, categories, pending))
        assertEquals(VoiceIntent.Cancel, VoiceCategory.interpret("No guardes", true, categories, pending))
        assertEquals(VoiceIntent.Ambiguous, VoiceCategory.interpret("Taxi o comida", true, categories, pending))
        assertEquals(VoiceIntent.Unknown, VoiceCategory.interpret("Ventas", true, categories, pending))
        assertEquals(VoiceIntent.Unknown, VoiceCategory.interpret("Algo muy raro", true, categories, pending))
    }

    @Test fun recognizerCanJoinTheDetailAndCategoryInOneResult() {
        for (phrase in listOf("Fue una carrera al aeropuerto transporte", "Carrera al aeropuerto, Transporte.",
                "Carrera al aeropuerto como transporte")) {
            assertEquals(phrase, VoiceIntent.Record(categories[1], "Carrera al aeropuerto"),
                VoiceCategory.interpret(phrase, true, categories))
        }
        assertEquals(VoiceIntent.Record(categories[1], "Tarjeta de transporte"),
            VoiceCategory.interpret("Tarjeta de transporte", true, categories))
        assertEquals(VoiceIntent.Record(categories[3], "Mensualidad"),
            VoiceCategory.interpret("Mensualidad, clases de inglés", true, categories))
    }

    @Test fun conversationalPhrasesRespectPaymentDirection() {
        assertEquals(VoiceIntent.Record(categories[2], "Venta de libros"),
            VoiceCategory.interpret("Me pagaron por la venta de libros", false, categories))
        assertEquals(VoiceIntent.Record(categories[1], "Combi a San Isidro"),
            VoiceCategory.interpret("Tomé una combi a San Isidro", true, categories))
        assertNull(match("Me pagaron por el taxi al trabajo", true, categories))
        assertNull(match("Pagué transporte concepto taxi", false, categories))
        assertNull(match("No guardes transporte concepto taxi", true, categories))
        assertNull(match("Almuerzo y taxi al trabajo", true, categories))
        assertNull(match("Transporte concepto taxi concepto almuerzo", true, categories))
    }

    @Test fun onlyUsesIdentifiedAccounts() {
        val accounts = listOf(AccountEntity(1, "Yape"), AccountEntity(2, "Interbank"))
        assertEquals(2L, VoiceCategory.account("Plin", accounts)?.id)
        assertEquals(1L, VoiceCategory.account("Yape", accounts)?.id)
        assertNull(VoiceCategory.account("Plin", accounts.take(1)))
        assertNull(VoiceCategory.account("Yape", accounts + AccountEntity(3, "Yape")))
    }
}
