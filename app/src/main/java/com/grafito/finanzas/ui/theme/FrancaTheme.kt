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
import androidx.core.graphics.drawable.toDrawable
import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grafito.finanzas.R
import com.grafito.finanzas.data.UserPreferences
import java.io.IOException
import kotlinx.coroutines.flow.catch

// Static instances of branding/font-source/Manrope.ttf. The variable default is ExtraLight.
private val manrope = FontFamily(
    Font(R.font.manrope_500, FontWeight.Medium),
    Font(R.font.manrope_600, FontWeight.SemiBold),
    Font(R.font.manrope_700, FontWeight.Bold),
    Font(R.font.manrope_800, FontWeight.ExtraBold)
)

private val defaults = Typography()
private val typography = Typography(
    displayLarge = defaults.displayLarge.copy(fontFamily = manrope, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
    displayMedium = defaults.displayMedium.copy(fontFamily = manrope, fontWeight = FontWeight.Bold, fontSize = 44.sp,
        lineHeight = 50.sp, letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
    displaySmall = defaults.displaySmall.copy(fontFamily = manrope, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
    headlineLarge = defaults.headlineLarge.copy(fontFamily = manrope, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
    headlineMedium = defaults.headlineMedium.copy(fontSize = 26.sp, lineHeight = 34.sp, fontFamily = manrope, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp),
    headlineSmall = defaults.headlineSmall.copy(fontFamily = manrope, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    titleLarge = defaults.titleLarge.copy(fontFamily = manrope, fontWeight = FontWeight.ExtraBold),
    titleMedium = defaults.titleMedium.copy(lineHeight = 24.sp, fontSize = 17.sp, letterSpacing = (-0.25).sp, fontFamily = manrope, fontWeight = FontWeight.ExtraBold),
    titleSmall = defaults.titleSmall.copy(fontSize = 15.sp, fontFamily = manrope, fontWeight = FontWeight.Bold),
    bodyLarge = defaults.bodyLarge.copy(fontFamily = manrope, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    bodyMedium = defaults.bodyMedium.copy(fontFeatureSettings = "tnum", fontFamily = manrope, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    bodySmall = defaults.bodySmall.copy(fontFamily = manrope, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp, letterSpacing = 0.sp),
    labelLarge = defaults.labelLarge.copy(fontFamily = manrope, fontWeight = FontWeight.Bold),
    labelMedium = defaults.labelMedium.copy(fontFamily = manrope, fontWeight = FontWeight.SemiBold),
    labelSmall = defaults.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontFamily = manrope, fontWeight = FontWeight.SemiBold)
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

internal val FrancaLightColors = lightColorScheme(
    primary = Color(0xFF234DF3), onPrimary = Color.White,
    primaryContainer = Color(0xFFEAF0FF), onPrimaryContainer = Color(0xFF101D53),
    secondary = Color(0xFF45516A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF0FF), onSecondaryContainer = Color(0xFF101D53),
    tertiary = Color(0xFF006849), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE2F4EA), onTertiaryContainer = Color(0xFF004B35),
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF101829),
    surface = Color.White, onSurface = Color(0xFF101829),
    surfaceVariant = Color(0xFFE8EDF4), onSurfaceVariant = Color(0xFF45516A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F7F9),
    surfaceContainer = Color(0xFFF6F7F9), surfaceContainerHigh = Color(0xFFEAF0FF),
    surfaceContainerHighest = Color(0xFFE8EDF4), surfaceDim = Color(0xFFE8EDF4), surfaceBright = Color.White,
    outline = Color(0xFF45516A), outlineVariant = Color(0xFFD8DEE7),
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
    val balance: Color,
    val onBalance: Color
)

private val lightBrand = FrancaBrandColors(Color(0xFF112D69), Color.White)
private val darkBrand = FrancaBrandColors(Color(0xFF1C376C), Color(0xFFF1F4FF))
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
internal fun FrancaSystemBars(window: Window, dark: Boolean) {
    val background = MaterialTheme.colorScheme.background.toArgb()
    SideEffect {
        window.setBackgroundDrawable(background.toDrawable())
        window.statusBarColor = background
        window.navigationBarColor = background
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
