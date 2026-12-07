package com.grafito.finanzas

import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.PendingYapeState
import com.grafito.finanzas.ui.screens.YapePendingScreen
import com.grafito.finanzas.ui.theme.FrancaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class YapePendingFilterUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun filtersBothDirectionsAndOpensTheSelectedNotice() {
        val now = System.currentTimeMillis()
        val notices = listOf(
            YapeSuggestion("out", 1500, now, outgoing = true),
            YapeSuggestion("in", 2100, now - 1000)
        )
        var opened: String? = null
        show(notices) { opened = it }

        compose.onNodeWithText("Yape enviado").assertIsDisplayed()
        compose.onNodeWithText("Yape recibido").assertIsDisplayed()
        compose.onNodeWithText("Recibidos").performClick()
        compose.onNodeWithText("Yape enviado").assertDoesNotExist()
        compose.onNodeWithText("Yape recibido").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("in", opened) }

        compose.onNodeWithText("Enviados").performClick()
        compose.onNodeWithText("Yape recibido").assertDoesNotExist()
        compose.onNodeWithText("Yape enviado").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("out", opened) }

        compose.onNodeWithText("Todos").performClick()
        compose.onNodeWithText("Yape recibido").assertIsDisplayed()
        compose.onNodeWithText("Yape enviado").assertIsDisplayed()
    }

    @Test fun anEmptyFilterCanBeClearedWithoutLeavingTheInbox() {
        show(listOf(YapeSuggestion("in", 2100, System.currentTimeMillis()))) {}
        compose.onNodeWithText("Enviados").performClick()
        compose.onNodeWithText("No hay yapeos de este tipo por revisar.").assertIsDisplayed()
        compose.onNodeWithText("Ver todos").performClick()
        compose.onNodeWithText("Yape recibido").assertIsDisplayed()
    }

    private fun show(notices: List<YapeSuggestion>, onReview: (String) -> Unit) {
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                YapePendingScreen(PendingYapeState.Available(notices), Modifier, {}, onReview, {})
            }
        }
    }
}
