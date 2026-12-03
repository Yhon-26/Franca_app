package com.grafito.finanzas

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.grafito.finanzas.ui.components.FrancaBrand
import com.grafito.finanzas.ui.components.FrancaSplash
import com.grafito.finanzas.ui.theme.FrancaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class BrandingUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun headerUsesTheRequestedColorsInBothThemes() {
        var dark by mutableStateOf(false)
        compose.setContent {
            FrancaTheme(dark) {
                Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                    FrancaBrand()
                }
            }
        }

        val brand = compose.onNodeWithContentDescription("Franca")
        brand.assertColors(ink = 0xFF0A0A0C.toInt())
        compose.runOnIdle { dark = true }
        brand.assertColors(ink = 0xFFFFFFFF.toInt())
    }

    @Test fun welcomeUsesTheSelectedThemeAndKeepsItsOriginalDuration() {
        var dark by mutableStateOf(false)
        var finished = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            FrancaTheme(dark) {
                FrancaSplash(Modifier.fillMaxSize()) { finished = true }
            }
        }

        compose.mainClock.advanceTimeBy(3_280)
        compose.runOnIdle { assertFalse(finished) }
        val welcome = compose.onNodeWithContentDescription("Franca", substring = true)
        welcome.assertColors(ink = 0xFF0A0A0C.toInt(), background = 0xFFFFFFFF.toInt())
        compose.runOnIdle { dark = true }
        compose.mainClock.advanceTimeByFrame()
        welcome.assertColors(ink = 0xFFFFFFFF.toInt(), background = 0xFF0A0A0C.toInt())
        compose.mainClock.advanceTimeBy(350)
        compose.runOnIdle { assertTrue(finished) }
    }

    private fun SemanticsNodeInteraction.assertColors(ink: Int, background: Int? = null) {
        val pixels = captureToImage().toPixelMap()
        if (background != null) assertEquals(background, pixels[2, 2].toArgb())
        var foundInk = false
        var foundBlue = false
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y].toArgb()
                if (color == ink) foundInk = true
                if (color == 0xFF234DF3.toInt()) foundBlue = true
                if (foundInk && foundBlue) return
            }
        }
        assertTrue("El símbolo debe mostrar los nudos en azul eléctrico", foundBlue)
        assertTrue("El arco y el nombre deben usar la tinta del tema elegido", foundInk)
    }
}
