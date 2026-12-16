package com.grafito.finanzas.ui.theme

import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import android.graphics.drawable.ColorDrawable
import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grafito.finanzas.R
import com.grafito.finanzas.data.UserPreferences
import java.io.IOException
import kotlinx.coroutines.flow.catch

@OptIn(ExperimentalTextApi::class)
private val manrope = FontFamily(
    Font(R.font.manrope, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.manrope, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.manrope, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.manrope, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private val defaults = Typography()
private val typography = Typography(
    displayLarge = defaults.displayLarge.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    displayMedium = defaults.displayMedium.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, fontSize = 44.sp,
        lineHeight = 50.sp, letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
    displaySmall = defaults.displaySmall.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    headlineLarge = defaults.headlineLarge.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    headlineMedium = defaults.headlineMedium.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineSmall = defaults.headlineSmall.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = defaults.titleLarge.copy(fontFamily = manrope, fontWeight = FontWeight.Bold),
    titleMedium = defaults.titleMedium.copy(fontFamily = manrope, fontWeight = FontWeight.Bold),
    titleSmall = defaults.titleSmall.copy(fontFamily = manrope, fontWeight = FontWeight.SemiBold),
    bodyLarge = defaults.bodyLarge.copy(fontFamily = manrope, letterSpacing = 0.sp),
    bodyMedium = defaults.bodyMedium.copy(fontFamily = manrope, letterSpacing = 0.sp),
    bodySmall = defaults.bodySmall.copy(fontFamily = manrope, fontSize = 13.sp, lineHeight = 19.sp, letterSpacing = 0.sp),
    labelLarge = defaults.labelLarge.copy(fontFamily = manrope, fontWeight = FontWeight.Bold),
    labelMedium = defaults.labelMedium.copy(fontFamily = manrope, fontWeight = FontWeight.SemiBold),
    labelSmall = defaults.labelSmall.copy(fontFamily = manrope, fontWeight = FontWeight.SemiBold)
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

internal val FrancaLightColors = lightColorScheme(
    primary = Color(0xFF234DF3), onPrimary = Color.White,
    primaryContainer = Color(0xFFEAF0FF), onPrimaryContainer = Color(0xFF101D53),
    secondary = Color(0xFF45516A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF0FF), onSecondaryContainer = Color(0xFF101D53),
    tertiary = Color(0xFF006849), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE2F4EA), onTertiaryContainer = Color(0xFF004B35),
    background = Color(0xFFF3F6FC), onBackground = Color(0xFF101829),
    surface = Color.White, onSurface = Color(0xFF101829),
    surfaceVariant = Color(0xFFE5EFFC), onSurfaceVariant = Color(0xFF45516A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F6FC),
    surfaceContainer = Color(0xFFF3F6FC), surfaceContainerHigh = Color(0xFFEAF0FF),
    surfaceContainerHighest = Color(0xFFE5EFFC), surfaceDim = Color(0xFFE5EFFC), surfaceBright = Color.White,
    outline = Color(0xFF45516A), outlineVariant = Color(0xFFCEDFFD),
    inverseSurface = Color(0xFF101D53), inverseOnSurface = Color(0xFFD1E3FF), inversePrimary = Color(0xFFABC2FF),
    error = Color(0xFFBA1537), onError = Color.White, errorContainer = Color(0xFFFFE7EC),
    onErrorContainer = Color(0xFF850C2B), surfaceTint = Color(0xFF234DF3)
)

internal val FrancaDarkColors = darkColorScheme(
    primary = Color(0xFFABC2FF), onPrimary = Color(0xFF091D55),
    primaryContainer = Color(0xFF233869), onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFFBBC8DF), onSecondary = Color(0xFF111C33),
    secondaryContainer = Color(0xFF233869), onSecondaryContainer = Color(0xFFDCE6FF),
    tertiary = Color(0xFF76DCAD), onTertiary = Color(0xFF002D20),
    tertiaryContainer = Color(0xFF103D32), onTertiaryContainer = Color(0xFF9CECC6),
    background = Color(0xFF101724), onBackground = Color(0xFFE8EEFF),
    surface = Color(0xFF182235), onSurface = Color(0xFFE8EEFF),
    surfaceVariant = Color(0xFF202F48), onSurfaceVariant = Color(0xFFBBC8DF),
    surfaceContainerLowest = Color(0xFF101724), surfaceContainerLow = Color(0xFF152035),
    surfaceContainer = Color(0xFF182235), surfaceContainerHigh = Color(0xFF202F48),
    surfaceContainerHighest = Color(0xFF263750), surfaceDim = Color(0xFF101724), surfaceBright = Color(0xFF263750),
    outline = Color(0xFF9AAAC9), outlineVariant = Color(0xFF364868),
    inverseSurface = Color(0xFF192950), inverseOnSurface = Color(0xFFD6E3FF), inversePrimary = Color(0xFFABC2FF),
    error = Color(0xFFFFB1BE), onError = Color(0xFF5E0924), errorContainer = Color(0xFF5E2537),
    onErrorContainer = Color(0xFFFFDCE4), surfaceTint = Color(0xFFABC2FF)
)

internal data class FrancaBrandColors(
    val balanceStart: Color,
    val balanceEnd: Color,
    val onBalance: Color
)

private val lightBrand = FrancaBrandColors(Color(0xFF101D53), Color(0xFF173FCF), Color.White)
private val darkBrand = FrancaBrandColors(Color(0xFF182959), Color(0xFF284596), Color(0xFFF1F4FF))
private val LocalFrancaBrand = staticCompositionLocalOf { lightBrand }
private val LocalFrancaDarkAppearance = compositionLocalOf { false }

internal val MaterialTheme.francaBrand: FrancaBrandColors
    @Composable get() = LocalFrancaBrand.current

internal val MaterialTheme.francaDarkAppearance: Boolean
    @Composable get() = LocalFrancaDarkAppearance.current

@Composable
fun FrancaTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalFrancaBrand provides if (darkTheme) darkBrand else lightBrand,
        LocalFrancaDarkAppearance provides darkTheme
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) FrancaDarkColors else FrancaLightColors,
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}

@Composable
internal fun FrancaWindowTheme(window: Window, transparent: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val appearance = remember(context) {
        UserPreferences(context).darkAppearance.catch { cause ->
            if (cause is IOException) emit(false) else throw cause
        }
    }
    val darkAppearance by appearance.collectAsStateWithLifecycle(initialValue = false)
    FrancaTheme(darkAppearance) {
        if (!transparent) FrancaSystemBars(window, darkAppearance)
        content()
    }
}

@Composable
@Suppress("DEPRECATION")
private fun FrancaSystemBars(window: Window, dark: Boolean) {
    val background = MaterialTheme.colorScheme.background.toArgb()
    SideEffect {
        window.setBackgroundDrawable(ColorDrawable(background))
        window.statusBarColor = background
        window.navigationBarColor = background
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
