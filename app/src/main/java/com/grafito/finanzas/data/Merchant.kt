package com.grafito.finanzas.data

/** A merchant is shared across payment providers only when the text identifies a business. */
internal data class Merchant(val identity: String, val displayName: String) {
    companion object {
        private val chains = mapOf(
            "tambo" to "Tambo", "tambo+" to "Tambo", "tiendas tambo" to "Tambo",
            "oxxo" to "OXXO", "oxxo peru" to "OXXO",
            "plaza vea" to "Plaza Vea", "plazavea" to "Plaza Vea",
            "tottus" to "Tottus", "wong" to "Wong", "metro" to "Metro", "tiendas mass" to "Mass",
            "inkafarma" to "Inkafarma", "mifarma" to "Mifarma",
            "bembos" to "Bembos", "kfc" to "KFC", "starbucks" to "Starbucks",
            "papa john's" to "Papa John's", "mcdonald's" to "McDonald's"
        )
        private val legal = Regex("""\s+(?:s\.?\s*a\.?(?:\s*c\.?|\s*a\.?)?|e\.?i\.?r\.?l\.?|s\.?r\.?l\.?)$""")
        private val branch = Regex("""\s+(?:sucursal|sede|tienda|local|agencia)\s+(?:n[°º.]?\s*)?#?[\p{L}\d][\p{L}\d .'-]{0,38}$""")
        private val location = Regex("""(?:#?\d{1,5}|miraflores|san isidro|surco|santiago de surco|san miguel|lince|barranco|san borja|los olivos|lima|surquillo|la molina|san juan de lurigancho|chorrillos|jesus maria|pueblo libre|callao|arequipa|trujillo|cusco)""")
        private val shop = Regex("""^(?:restaurant(?:e)?|restobar|polleria|pizzeria|chifa|cafeteria|cevicheria|panaderia|pasteleria|bodega|minimarket|supermercado|botica|farmacia|ferreteria|libreria|grifo|lavanderia|peluqueria)\s+(.+)$""")
        private val dash = Regex("""\s*[-–—]\s*""")
        private val valid = Regex("""[\p{L}\d][\p{L}\d .&'’+#°º-]{1,89}""")

        fun identify(raw: String): Merchant? {
            if ("..." in raw || '…' in raw || raw.length > 90) return null
            val display = raw.trim().trimEnd('.', '!').replace(Regex("""[\s\p{Z}]+"""), " ")
            val normalized = categoryNameKey(display).replace('’', '\'')
            if (normalized.count(Char::isDigit) >= 6) return null
            val name = dash.replace(normalized, " ").trim()
            if (!valid.matches(name)) return null
            val base = name.replace(legal, "").replace(branch, "").replace(legal, "")
            val chain = chains.entries.firstOrNull { (alias, _) ->
                base == alias || (base.startsWith("$alias ") && location.matches(base.drop(alias.length + 1)))
            }?.value
            if (chain != null) return Merchant(categoryNameKey(chain), chain)

            // Keep the entire distinctive name. Never infer a chain from a shared first word.
            val business = shop.matchEntire(base)?.groupValues?.get(1)
            val registered = legal.containsMatchIn(name)
            if (business == null && !registered) return null
            val specific = business ?: base
            if (specific.count(Char::isLetter) < 3 || specific in setOf("del", "las", "los", "local", "sede")) return null
            return Merchant(base, display)
        }
    }
}
