package com.grafito.finanzas.model

import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.categoryNameKey

internal sealed interface VoiceIntent {
    data class Record(val category: CategoryEntity, val concept: String?) : VoiceIntent
    data object Transfer : VoiceIntent
    data object Cancel : VoiceIntent
    data object Ambiguous : VoiceIntent
    data object Unknown : VoiceIntent
}

internal object VoiceCategory {
    private val aliases = mapOf(
        "alimentacion" to listOf("comida", "comidas", "almuerzo", "almorce", "desayuno", "desayune",
            "cena", "cene", "restaurante", "pollo a la brasa", "menu", "cafe", "pizza", "lonche"),
        "transporte" to listOf("taxi", "pasaje", "pasajes", "bus", "micro", "movilidad", "uber",
            "mototaxi", "combi", "corredor", "metropolitano", "colectivo"),
        "combustible y estacionamiento" to listOf("gasolina", "combustible", "estacionamiento", "cochera"),
        "salud" to listOf("farmacia", "botica", "medicinas", "medicamentos", "consulta medica", "dentista"),
        "suscripciones" to listOf("netflix", "spotify", "suscripcion"),
        "internet y celular" to listOf("internet", "celular", "recarga de saldo", "datos moviles"),
        "servicios" to listOf("luz", "agua", "electricidad"),
        "compras" to listOf("compra"),
        "educacion" to listOf("pension de la universidad", "pension universitaria", "matricula", "utiles escolares"),
        "vivienda y alquiler" to listOf("alquiler", "arriendo"),
        "supermercado" to listOf("mercado", "supermercados", "viveres"),
        "ropa y calzado" to listOf("ropa", "zapatillas", "zapatos"),
        "mascotas" to listOf("veterinaria", "veterinario"),
        "entretenimiento" to listOf("cine", "concierto"),
        "sueldo" to listOf("salario", "sueldo mensual", "quincena", "planilla"),
        "ventas" to listOf("venta", "vendi", "vender", "vendido", "vendidos"),
        "devoluciones" to listOf("devolucion", "me devolvieron", "reembolso"),
        "otros ingresos" to listOf("otros", "otro ingreso")
    )
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private val cancel = setOf("cancelar", "cancela", "no guardar", "no guardes", "salir", "cerrar")
    private val transfers = setOf("transferencia", "transferencia propia", "entre mis cuentas",
        "transferencia entre mis cuentas", "es una transferencia entre mis cuentas",
        "me transferi", "me pase dinero", "de yape a plin", "de plin a yape")
    private val uncertain = Regex("""\b(no|ni|cancelar|cancela|quizas|tal vez|o|mejor|perdon|transferencia)\b""")
    private val expense = Regex("""\b(gaste|pague|compre|gasto|gastos)\b""")
    private val income = Regex("""\b(recibi|me pagaron|me pago|cobre|ingreso|ingresos|vendi)\b""")
    private val filler = Regex(
        """^(?:(?:anota|apunta|registra|reg[ií]stralo|gu[aá]rdalo|clasifica|clasif[ií]calo|ponlo|pon|esto|como|en la categor[ií]a|categor[ií]a|es|fue|un|una|el|la|mi|por|para|de|pagu[eé]|gast[eé]|recib[ií]|me pagaron|me pag[oó]|en|gasto|ingreso|pago)\s+)+""",
        RegexOption.IGNORE_CASE
    )

    private fun key(text: String) = punctuation.replace(categoryNameKey(text), " ").trim()

    fun interpret(phrase: String, outgoing: Boolean, categories: List<CategoryEntity>): VoiceIntent {
        val words = key(phrase)
        if (words.isEmpty() || phrase.length > 160) return VoiceIntent.Unknown
        if (words in cancel) return VoiceIntent.Cancel
        if (words in transfers) return VoiceIntent.Transfer
        if (uncertain.containsMatchIn(words)) return VoiceIntent.Ambiguous
        val type = if (outgoing) EntryType.EXPENSE else EntryType.INCOME
        val available = categories.filter { it.type == type }
        val exact = available.filter { key(it.name) == words }
        if (exact.size > 1) return VoiceIntent.Ambiguous
        exact.singleOrNull()?.let { return VoiceIntent.Record(it, null) }
        if ((if (outgoing) income else expense).containsMatchIn(words)) return VoiceIntent.Unknown

        // Match whole words. A named category takes precedence over an alias for the same phrase.
        val names = available.groupBy { key(it.name) }
        val text = " $words "
        fun contains(term: String) = term.isNotEmpty() && " $term " in text
        val matches = mutableSetOf<CategoryEntity>()
        for ((name, entries) in names) {
            if (contains(name) || aliases[name].orEmpty().any { it !in names && contains(it) }) {
                matches.addAll(entries)
            }
        }
        // "Compra de medicinas" names the expense more precisely than the generic verb.
        if (matches.size > 1 && " compra " in text && " compras " !in text) {
            matches.removeAll { key(it.name) == "compras" }
        }
        if (matches.isEmpty()) return VoiceIntent.Unknown
        val category = matches.singleOrNull() ?: return VoiceIntent.Ambiguous
        val detail = phrase.trim().trim('.', ',', '!', '¡', '?', '¿').replace(filler, "").trim()
        val concept = detail.takeIf { it.isNotBlank() && key(it) != key(category.name) }
            ?.replaceFirstChar { it.uppercase() }
        return VoiceIntent.Record(category, concept)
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
