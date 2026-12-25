package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ReconciliationTest {
    private val day = LocalDate.of(2026, 4, 15)
    private val zone = ZoneId.of("America/Lima")
    private val taxi = StatementRow(day, "Taxi", -1250)
    private val entry = taxi.draft(1, zone).copy(id = 1)
    private fun csv(text: String) = StatementCsv.read(text.byteInputStream(), day)
    private fun review(entries: List<TransactionEntity>, vararg rows: StatementRow) =
        reconcile(1, entries, rows.toList(), zone)

    @Test fun solesAndQuotedFields() {
        val rows = csv("\uFEFFFecha;Descripción;Monto\r\n15/04/2026;Taxi;-12,50\n2026-04-15;\"Pan; \"\"Sur\"\"\";S/ +1,200.02")
        assertEquals(listOf(taxi, StatementRow(day, "Pan; \"Sur\"", 120002)), rows)
        assertEquals(taxi, csv("Monto,Descripcion,Fecha\n-12.50,Taxi,15/4/2026").single())
    }

    @Test fun invalidRowsRejectWholeFile() {
        for (line in listOf("31/02/2026;Taxi;-2", "16/4/2026;Taxi;1", "15/4/2026;Taxi;0", "15/4/2026;Taxi;1.234",
                "15/4/2026;Taxi;USD 10", "15/4/2026;\"Taxi;2", "15/4/2026;Taxi;10;4")) {
            assertThrows(IllegalArgumentException::class.java) { csv("Fecha;Descripción;Monto\n15/04/2026;Taxi;-12\n$line") }
        }
        assertThrows(IllegalArgumentException::class.java) { csv("a".repeat(1048577)) }
        assertThrows(IllegalArgumentException::class.java) { csv("Fecha,Monto\n15/4/2026,15") }
    }

    @Test fun exactMatchesHavePriority() {
        val result = review(listOf(entry), taxi.copy(description = "Otra cosa"), taxi.copy(description = "TÁXI"))
        assertEquals(1, result.matched)
        assertEquals(Finding.MISSING, result.items.single().kind)
        assertEquals(Finding.CHECK, review(listOf(entry), taxi.copy(description = "Uber")).items.single().kind)
    }

    @Test fun bothTransferDirections() {
        val transfer = entry.copy(type = EntryType.TRANSFER, toAccountId = 2)
        assertEquals(1, review(listOf(transfer), taxi).matched)
        assertEquals(1, reconcile(2, listOf(transfer), listOf(taxi.copy(cents = 1250)), zone).matched)
        assertEquals(0, review(listOf(transfer), taxi.copy(cents = 1250)).matched)
    }

    @Test fun duplicatesAndRepeatedStatementLines() {
        val entries = listOf(entry, entry.copy(id = 2))
        assertEquals(Finding.DUPLICATE, review(entries).items.single().kind)
        assertEquals(Finding.DUPLICATE, review(entries, taxi).items.single().kind)
        assertTrue(review(entries, taxi, taxi).items.isEmpty())
        assertEquals(Finding.REPEATED_ROW, review(listOf(entry), taxi, taxi).items.single().kind)
    }

    @Test fun otherAccountsAndDateRange() {
        val other = entry.copy(accountId = 2)
        assertEquals(Finding.OTHER_ACCOUNT, review(listOf(other), taxi).items.single().kind)
        val before = entry.copy(id = 3, occurredAt = entry.occurredAt - 1)
        val findings = review(listOf(entry, before), taxi.copy(cents = 1250)).items
        assertEquals(listOf(Finding.MISSING, Finding.ONLY_LOCAL), findings.map { it.kind })
    }
}
