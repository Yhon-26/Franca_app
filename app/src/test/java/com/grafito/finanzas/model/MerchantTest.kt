package com.grafito.finanzas.model

import com.grafito.finanzas.data.Merchant
import com.grafito.finanzas.data.RecipientHistory
import org.junit.Assert.*
import org.junit.Test

class MerchantTest {
    private fun plin(name: String) = RecipientHistory.plinRecipient(listOf("Plineaste S/ 7.00 a $name"))
    private fun yape(name: String) = RecipientHistory.yapeRecipient(
        listOf("¡Yapeaste!", "S/ 15.00", name, "Número de operación", "12345678"))

    @Test fun chainsUnifyOnlySupportedVariations() {
        val tambo = requireNotNull(plin("Tambo+ - Tienda 34"))
        assertEquals("Tambo", tambo.merchantName)
        assertEquals(tambo, yape("Comercio: TAMBO MIRAFLORES"))
        assertEquals(tambo, plin("Tiendas Tambo S.A.C."))
        assertEquals(tambo, plin("Tambo San Isidro"))
        assertEquals(plin("OXXO #134"), yape("Oxxo Perú S.A.C."))
        assertEquals("OXXO", plin("OXXO #134")?.merchantName)
        assertEquals(plin("PlazaVea"), yape("Plaza Vea - Surco"))
        assertNotEquals(tambo.key, plin("Tambo del Inka")?.key)
        assertNotEquals(tambo.key, plin("OXXO")?.key)
        assertNull(plin("Wong Pérez")?.merchantName)
        assertNull(plin("Ana Tambo")?.merchantName)
        assertNotEquals(plin("Ana Tambo")?.key, yape("Ana Tambo")?.key)
    }

    @Test fun independentBusinessesKeepTheirDistinctiveNames() {
        val shop = requireNotNull(plin("Pollería El Sol - Sede Norte"))
        assertEquals("Pollería El Sol - Sede Norte", shop.merchantName)
        assertEquals(shop.key, yape("Polleria El Sol Sucursal Sur")?.key)
        assertNotEquals(shop.key, yape("Pollería El Sol de Lima")?.key)
        assertNotEquals(shop.key, plin("Pollería El Sur")?.key)
        assertNotEquals(shop.key, plin("Restaurante El Sol")?.key)
        assertEquals("Café & Pan S.A.C", plin("Café & Pan S.A.C.")?.merchantName)
        assertEquals("Inkafarma", RecipientHistory.yapeRecipient(listOf("Comercio", "Inkafarma"))?.merchantName)
    }

    @Test fun rejectsTruncatedAndContradictoryMerchants() {
        listOf("Restaurante", "Farmacia", "Tambo...", "OXXO…", "Tambo 999999999", "OXXO ***").forEach {
            assertNull(Merchant.identify(it))
        }
        assertNull(RecipientHistory.plinRecipient(listOf("Plineaste S/ 5 a Tambo", "Plineaste S/ 5 a OXXO")))
        assertNull(RecipientHistory.yapeRecipient(listOf("Comercio: Tambo", "Comercio: OXXO")))
        assertNull(PlinReceiptParser.read(listOf("Plineaste S/ 7.00 a Tambo+ pendiente")))
        assertEquals(PlinReceiptParser.Payment(700, true),
            PlinReceiptParser.read(listOf("Plineaste S/ 7.00 a Tambo+ - Tienda #10")))
    }
}
