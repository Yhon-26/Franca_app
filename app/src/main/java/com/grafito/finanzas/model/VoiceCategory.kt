package com.grafito.finanzas.model

import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.categoryNameKey

internal sealed interface VoiceIntent {
    data class Record(val category: CategoryEntity, val concept: String?) : VoiceIntent
    data class AskCategory(val concept: String) : VoiceIntent
    data object Transfer : VoiceIntent
    data object Cancel : VoiceIntent
    data object Ambiguous : VoiceIntent
    data object Unknown : VoiceIntent
}

internal object VoiceCategory {
    private val aliases = mapOf(
        "alimentacion" to listOf("comida", "comidas", "almuerzo", "almorce", "desayuno", "desayune",
            "cena", "cene", "restaurante", "pollo a la brasa", "menu", "cafe", "pizza", "lonche",
            "almorzar", "desayunar", "cenar", "polleria", "chifa", "ceviche", "sanguche"),
        "transporte" to listOf("taxi", "pasaje", "pasajes", "bus", "micro", "movilidad", "uber",
            "mototaxi", "combi", "corredor", "metropolitano", "colectivo", "indrive", "didi", "cabify", "yango", "tren", "peaje"),
        "combustible y estacionamiento" to listOf("gasolina", "combustible", "estacionamiento", "cochera"),
        "salud" to listOf("farmacia", "botica", "medicinas", "medicamentos", "consulta medica", "dentista",
            "medicina", "medicamento", "consulta al medico", "pastillas"),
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
        "ventas" to listOf("venta", "vendi", "vender", "vendido", "vendidos", "vendida", "vendidas"),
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
        """^(?:(?:franca|por favor|anota|apunta|registra|an[oó]talo|ap[uú]ntalo|tom[eé]|us[eé]|me fui en|fui en|era|se trat[oó] de|se me fue en|reg[ií]stralo|gu[aá]rdalo|clasifica|clasif[ií]calo|ponlo|pon|esto|como|en la categor[ií]a|categor[ií]a|es|fue|un|una|el|la|mi|por|para|de|pagu[eé]|gast[eé]|recib[ií]|me pagaron|me pag[oó]|en|gasto|ingreso|pago)\s+)+""",
        RegexOption.IGNORE_CASE
    )

    private val separator = Regex(
        """(?:\s*[,;:]\s*|\s+)(?:(?:y|con|por|como)\s+)*(?:el\s+)?(?:concepto|detalle|descripci[oó]n|nota)(?:\s+(?:de|es|pon|ponle))?[\s:,]+""",
        RegexOption.IGNORE_CASE
    )
    private val categorySuffix = Regex(
        """(?:\s*[,;]\s*|\s+)(?:(?:y|en|como|con|la)\s+)*categor[ií]a[\s:,]+""", RegexOption.IGNORE_CASE
    )
    private val detailPrefix = Regex("""^(?:concepto|detalle|nota|descripci[oó]n)[\s:,]+""", RegexOption.IGNORE_CASE)
    private val courtesy = Regex("""[,\s]+por favor$""", RegexOption.IGNORE_CASE)
    private val trailingLabel = Regex("""(?:\s+(?:en|como|de la categor[ií]a))?[\s,;:.-]+$""", RegexOption.IGNORE_CASE)
    private val word = Regex("""[\p{L}\p{N}]+""")

    private fun clean(text: String) = text.trim().trim('.', ',', '!', '¡', '?', '¿', ':')
        .replace(courtesy, "").replace(Regex("""\s+"""), " ").trim()

    private fun key(text: String) = punctuation.replace(categoryNameKey(text), " ").trim()

    fun interpret(phrase: String, outgoing: Boolean, categories: List<CategoryEntity>,
                  pendingConcept: String? = null): VoiceIntent {
        if (phrase.length > 160) return VoiceIntent.Unknown
        val original = clean(phrase)
        val words = key(original)
        if (words.isEmpty()) return VoiceIntent.Unknown
        if (words in cancel) return VoiceIntent.Cancel
        if (words in transfers) return VoiceIntent.Transfer
        if (uncertain.containsMatchIn(words)) return VoiceIntent.Ambiguous
        val type = if (outgoing) EntryType.EXPENSE else EntryType.INCOME
        val available = categories.filter { it.type == type }
        if ((if (outgoing) income else expense).containsMatchIn(words)) return VoiceIntent.Unknown
        val stripped = original.replace(filler, "").replace(detailPrefix, "").trim()
        val detailMarker = separator.find(original)
        val categoryMarker = if (detailMarker == null) categorySuffix.find(original)?.takeIf {
            // “Registra en la categoría transporte” has no concept before the category.
            original.take(it.range.first + 1).replace(filler, "").isNotBlank()
        } else null
        val explicit = when {
            detailMarker != null -> original.take(detailMarker.range.first) to original.drop(detailMarker.range.last + 1)
            categoryMarker != null -> original.drop(categoryMarker.range.last + 1) to
                original.take(categoryMarker.range.first).replace(detailPrefix, "")
            else -> null
        }
        if (explicit != null) {
            val detail = clean(explicit.second).replace(filler, "").trim()
            if (key(detail).isBlank() || separator.containsMatchIn(detail)) return VoiceIntent.Ambiguous
            val label = clean(explicit.first).replace(filler, "").trim()
            val chosen = resolve(key(label), available)
            return when (chosen) {
                is VoiceIntent.Record -> chosen.copy(concept = detail.replaceFirstChar { it.uppercase() })
                VoiceIntent.Unknown -> if (pendingConcept == null) VoiceIntent.AskCategory(detail.replaceFirstChar { it.uppercase() })
                    else VoiceIntent.Unknown
                else -> chosen
            }
        }
        val chosen = resolve(words, available)
        if (chosen == VoiceIntent.Unknown && pendingConcept == null && available.isNotEmpty() &&
            word.findAll(stripped).take(2).count() == 2 && stripped.any(Char::isLetter)) {
            return VoiceIntent.AskCategory(stripped.replaceFirstChar { it.uppercase() })
        }
        if (chosen !is VoiceIntent.Record) return chosen
        val name = key(chosen.category.name)
        val label = key(stripped)
        if (pendingConcept != null && (label == name || label in aliases[name].orEmpty())) {
            return chosen.copy(concept = pendingConcept)
        }
        val concept = when {
            label == name -> null
            label.startsWith("$name ") -> {
                val last = word.findAll(stripped).take(name.split(' ').size).last()
                val rest = stripped.drop(last.range.last + 1).trimStart(' ', ':', ',', '-')
                // Keep a meaningful noun in phrases such as “Clases de inglés de diciembre”.
                if (key(rest).substringBefore(' ') in setOf("de", "del", "en", "para", "a", "al", "con")) stripped else rest
            }
            label.endsWith(" $name") -> {
                val tokens = word.findAll(stripped).toList()
                val start = tokens[tokens.size - name.split(' ').size].range.first
                val before = stripped.take(start).replace(trailingLabel, "").trim()
                if (key(before).substringAfterLast(' ') in setOf("de", "del", "para", "al", "sin")) stripped else before
            }
            else -> stripped
        }
        return chosen.copy(concept = concept?.takeIf { key(it).isNotBlank() }?.replaceFirstChar { it.uppercase() })
    }

    fun queryTerms(category: CategoryEntity): List<String> {
        val name = key(category.name)
        return listOf(name) + aliases[name].orEmpty()
    }

    fun queryCategory(text: String, categories: List<CategoryEntity>): VoiceIntent =
        resolve(key(text), categories)

    private fun resolve(words: String, available: List<CategoryEntity>): VoiceIntent {
        val exact = available.filter { key(it.name) == words }
        if (exact.size > 1) return VoiceIntent.Ambiguous
        exact.singleOrNull()?.let { return VoiceIntent.Record(it, null) }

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
        return VoiceIntent.Record(category, null)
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
