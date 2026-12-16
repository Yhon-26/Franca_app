package com.grafito.finanzas.model

import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.categoryNameKey

internal object VoiceCategory {
    private val aliases = mapOf(
        "alimentacion" to listOf("comida", "comidas", "almuerzo", "desayuno", "cena", "restaurante", "pollo a la brasa"),
        "transporte" to listOf("taxi", "pasaje", "pasajes", "bus", "micro", "movilidad", "uber"),
        "combustible y estacionamiento" to listOf("gasolina", "combustible", "estacionamiento"),
        "salud" to listOf("farmacia", "medicinas", "medicamentos"),
        "suscripciones" to listOf("netflix", "spotify", "suscripcion"),
        "internet y celular" to listOf("internet", "celular"),
        "servicios" to listOf("luz", "agua"),
        "compras" to listOf("compra"),
        "sueldo" to listOf("salario", "sueldo mensual"),
        "ventas" to listOf("venta"),
        "otros ingresos" to listOf("otros", "otro ingreso")
    )

    fun match(phrase: String, outgoing: Boolean, categories: List<CategoryEntity>): CategoryEntity? {
        val key = categoryNameKey(phrase.trim().trim('.', ',', '!', '¡', '?', '¿'))
        if (key.isEmpty()) return null
        val type = if (outgoing) EntryType.EXPENSE else EntryType.INCOME
        val available = categories.filter { it.type == type }
        val exact = available.filter { categoryNameKey(it.name) == key }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        return available.singleOrNull { aliases[categoryNameKey(it.name)]?.contains(key) == true }
    }

    fun account(provider: String, accounts: List<AccountEntity>): AccountEntity? {
        val names = if (provider == "Plin") listOf("plin", "interbank") else listOf("yape")
        for (name in names) {
            val matches = accounts.filter { categoryNameKey(it.name) == name }
            if (matches.isNotEmpty()) return matches.singleOrNull()
        }
        return null
    }
}
