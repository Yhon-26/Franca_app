package com.grafito.finanzas.ui.screens

import java.net.URI

internal data class PublicationLinks(val policy: String?, val support: String?) {
    companion object {
        fun fromHeader(header: String): PublicationLinks {
            val none = PublicationLinks(null, null)
            if (header.contains("borrador", ignoreCase = true)) return none
            fun field(name: String) = header.lineSequence().singleOrNull { it.startsWith("$name: ") }
                ?.substringAfter(": ")?.trim()
            val url = field("Web")?.takeIf { value ->
                runCatching {
                    val uri = URI(value)
                    uri.scheme == "https" && uri.host?.contains('.') == true &&
                        uri.userInfo == null && uri.fragment == null
                }.getOrDefault(false)
            }
            val email = field("Contacto")?.takeIf { it.matches(Regex("[a-zA-Z0-9._+-]+@[a-zA-Z0-9.-]+[.][a-zA-Z]{2,}")) }
            return PublicationLinks(url, email)
        }
    }
}
