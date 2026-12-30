package com.grafito.finanzas.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class PublicationLinksTest {
    private val fields = "Contacto: help@example.org\nWeb: https://example.org/privacy"

    @Test fun draftNeverOpensExternalApps() {
        assertEquals(PublicationLinks(null, null), PublicationLinks.fromHeader("Borrador\n$fields"))
    }

    @Test fun validLinksAreExplicit() {
        assertEquals(PublicationLinks("https://example.org/privacy", "help@example.org"), PublicationLinks.fromHeader(fields))
    }

    @Test fun unsafeOrDuplicateEntriesAreIgnored() {
        for (url in listOf("file:///tmp", "http://example.org", "https://user@example.org", "javascript:alert(1)")) {
            assertEquals(PublicationLinks(null, null), PublicationLinks.fromHeader("Web: $url\nContacto: a@b.es?cc=c@d.es"))
        }
        assertEquals(PublicationLinks(null, null), PublicationLinks.fromHeader("$fields\n$fields"))
    }
}
