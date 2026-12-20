package com.grafito.finanzas

import androidx.compose.ui.text.TextRange
import com.grafito.finanzas.ui.screens.amountAtEnd
import com.grafito.finanzas.ui.screens.editAmount
import org.junit.Assert.assertEquals
import org.junit.Test

class AmountPadTest {
    @Test fun amountLimitsAndDecimalSeparator() {
        assertEquals("0.", amountAtEnd("").editAmount(".").text)
        assertEquals("7", amountAtEnd("0").editAmount("7").text)
        for ((value, key) in listOf("12,3" to ".", "12.34" to "5", "999999999" to "1", "" to "")) {
            assertEquals(value, amountAtEnd(value).editAmount(key).text)
        }
    }

    @Test fun selectionDeletionAndCursor() {
        val value = amountAtEnd("120.34")
        assertEquals("10.34", value.copy(selection = TextRange(2)).editAmount("").text)
        assertEquals("19.34", value.copy(selection = TextRange(3, 1)).editAmount("9").text)
        assertEquals("", value.editAmount("clear").text)
    }
}
