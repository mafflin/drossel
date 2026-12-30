package app.drossel.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.drossel.CameraColor

/**
 * The greys of our own themes, for phones without theme colors. Grey cameras use them on all
 * phones. The backgrounds are also in `colors.xml`, for the window.
 */
private val LIGHT_BACKGROUND = Color(0xFFF9F9FA)
private val LIGHT_RAISED = Color(0xFFEEEFF1)
private val LIGHT_HIGHEST = Color(0xFFE2E4E7)
private val LIGHT_TEXT = Color(0xFF1B1C1E)
private val LIGHT_FAINT_TEXT = Color(0xFF5B5F65)
private val LIGHT_SELECTION = Color(0xFFE2E2E0)
private val LIGHT_SELECTION_TEXT = Color(0xFF1B1C1B)
private val LIGHT_CHECK = Color(0xFF565E5C)

private val DARK_BACKGROUND = Color(0xFF121315)
private val DARK_RAISED = Color(0xFF1F2123)
private val DARK_HIGHEST = Color(0xFF2D3033)
private val DARK_TEXT = Color(0xFFE6E8EA)
private val DARK_FAINT_TEXT = Color(0xFFA9ADB2)
private val DARK_SELECTION = Color(0xFF3A3A39)
private val DARK_SELECTION_TEXT = Color(0xFFE6E6E4)
private val DARK_CHECK = Color(0xFFC8CAC8)
private val DARK_ON_CHECK = Color(0xFF1F2020)

private val LIGHT =
    lightColorScheme(
        primary = Color(0xFF1F6488),
        onPrimary = Color.White,
        primaryContainer = LIGHT_SELECTION,
        onPrimaryContainer = LIGHT_SELECTION_TEXT,
        secondary = LIGHT_CHECK,
        onSecondary = Color.White,
        secondaryContainer = LIGHT_HIGHEST,
        onSecondaryContainer = LIGHT_TEXT,
        tertiary = Color(0xFF256B3A),
        onTertiary = Color.White,
        background = LIGHT_BACKGROUND,
        onBackground = LIGHT_TEXT,
        surface = LIGHT_BACKGROUND,
        onSurface = LIGHT_TEXT,
        onSurfaceVariant = LIGHT_FAINT_TEXT,
        surfaceVariant = LIGHT_HIGHEST,
        surfaceContainerLow = LIGHT_BACKGROUND,
        surfaceContainer = LIGHT_RAISED,
        surfaceContainerHigh = LIGHT_RAISED,
        surfaceContainerHighest = LIGHT_HIGHEST,
        outline = LIGHT_FAINT_TEXT,
        outlineVariant = Color(0xFFD1D4D8),
        error = Color(0xFFB3261E),
        onError = Color.White,
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = LIGHT_TEXT,
    )

private val DARK =
    darkColorScheme(
        primary = Color(0xFF93CEEC),
        onPrimary = Color(0xFF00344A),
        primaryContainer = DARK_SELECTION,
        onPrimaryContainer = DARK_SELECTION_TEXT,
        secondary = DARK_CHECK,
        onSecondary = DARK_ON_CHECK,
        secondaryContainer = DARK_HIGHEST,
        onSecondaryContainer = DARK_TEXT,
        tertiary = Color(0xFF8FD8A0),
        onTertiary = DARK_BACKGROUND,
        background = DARK_BACKGROUND,
        onBackground = DARK_TEXT,
        surface = DARK_BACKGROUND,
        onSurface = DARK_TEXT,
        onSurfaceVariant = DARK_FAINT_TEXT,
        surfaceVariant = DARK_HIGHEST,
        surfaceContainerLow = DARK_BACKGROUND,
        surfaceContainer = DARK_RAISED,
        surfaceContainerHigh = DARK_RAISED,
        surfaceContainerHighest = DARK_HIGHEST,
        outline = DARK_FAINT_TEXT,
        outlineVariant = Color(0xFF3D4145),
        error = Color(0xFFFFB4AB),
        onError = DARK_BACKGROUND,
        errorContainer = Color(0xFF55201C),
        onErrorContainer = DARK_TEXT,
    )

/** Colors that the theme has no name for. The remote control is always dark. */
object RemoteColors {
    val backdrop = Color(0xFF111111)
    val track = Color(0xFF444444)
    val inactive = Color(0xFF777777)
    val good = Color(0xFF7EE095)
    val recording = Color(0xFFF2453D)

    /** Behind the shutter and the buttons next to it. */
    val control = Color(0xFF333333)

    /** For the last photo's sheet, and the text on it. */
    val sheet = Color(0xFF1D2022)
    val onSheet = Color(0xFFC4C7CA)

    /** For the chosen half of a switch, and the icon on it. */
    val chosen = Color(0xFFC2CBD0)
    val onChosen = Color(0xFF263238)
    val recordButton = Color(0xFFD93025)
}

/** For a camera's [card], and a stronger [swatch] for choosing its color. */
class CameraColors(val card: Color, val swatch: Color)

// Except for grey, from Material's tonal palettes: tones 92 and 84, or 20 and 32 in dark mode.
private val LIGHT_CAMERAS =
    mapOf(
        CameraColor.GREY to CameraColors(LIGHT_RAISED, LIGHT_HIGHEST),
        CameraColor.BLUE to CameraColors(Color(0xFFD8EBFA), Color(0xFFB1D6F2)),
        CameraColor.ORANGE to CameraColors(Color(0xFFFFE3D4), Color(0xFFFFC5A4)),
        CameraColor.PURPLE to CameraColors(Color(0xFFF2E3FC), Color(0xFFE1C9F4)),
        CameraColor.TEAL to CameraColors(Color(0xFFD2EEE8), Color(0xFFA7DCD2)),
        CameraColor.YELLOW to CameraColors(Color(0xFFF6E7C1), Color(0xFFE5D192)),
    )

private val DARK_CAMERAS =
    mapOf(
        CameraColor.GREY to CameraColors(DARK_RAISED, DARK_HIGHEST),
        CameraColor.BLUE to CameraColors(Color(0xFF1E3340), Color(0xFF2A4F66)),
        CameraColor.ORANGE to CameraColors(Color(0xFF452A1A), Color(0xFF6B4126)),
        CameraColor.PURPLE to CameraColors(Color(0xFF372C42), Color(0xFF564468)),
        CameraColor.TEAL to CameraColors(Color(0xFF183531), Color(0xFF1F544C)),
        CameraColor.YELLOW to CameraColors(Color(0xFF383012), Color(0xFF584A19)),
    )

private val LocalIsDark = staticCompositionLocalOf { false }

@Composable
fun cameraColors(color: CameraColor): CameraColors {
    val cameras = if (LocalIsDark.current) DARK_CAMERAS else LIGHT_CAMERAS
    return cameras.getValue(color)
}

@Composable
fun DrosselTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalIsDark provides isDark) {
        MaterialTheme(colorScheme = findColorScheme(isDark), content = content)
    }
}

/** Follows the phone's theme from Android 12 on. */
@Composable
private fun findColorScheme(isDark: Boolean): ColorScheme {
    val ownColors = if (isDark) DARK else LIGHT
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return ownColors

    val context = LocalContext.current
    val phoneColors =
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return phoneColors.keepFixedMeanings(ownColors)
}

/** Saved stays green and problems stay red. The selection is less colorful than usual. */
private fun ColorScheme.keepFixedMeanings(ownColors: ColorScheme) =
    copy(
        primaryContainer = surfaceContainerHighest,
        onPrimaryContainer = onSurface,
        tertiary = ownColors.tertiary,
        onTertiary = ownColors.onTertiary,
        error = ownColors.error,
        onError = ownColors.onError,
        errorContainer = ownColors.errorContainer,
        onErrorContainer = ownColors.onErrorContainer,
    )
