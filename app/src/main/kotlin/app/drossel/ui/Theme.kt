package app.drossel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import app.drossel.CameraColor

private val Light =
    lightColorScheme(
        primary = Color(0xFF1F6488),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFC9E5F4),
        onPrimaryContainer = Color(0xFF001E2D),
        secondaryContainer = Color(0xFFE2E4E7),
        onSecondaryContainer = Color(0xFF1B1C1E),
        tertiary = Color(0xFF256B3A),
        onTertiary = Color.White,
        background = Color(0xFFF9F9FA),
        onBackground = Color(0xFF1B1C1E),
        surface = Color(0xFFF9F9FA),
        onSurface = Color(0xFF1B1C1E),
        onSurfaceVariant = Color(0xFF5B5F65),
        surfaceVariant = Color(0xFFE2E4E7),
        surfaceContainerLow = Color(0xFFF9F9FA),
        surfaceContainer = Color(0xFFEEEFF1),
        surfaceContainerHigh = Color(0xFFEEEFF1),
        surfaceContainerHighest = Color(0xFFE2E4E7),
        outline = Color(0xFF5B5F65),
        outlineVariant = Color(0xFFD1D4D8),
        error = Color(0xFFB3261E),
        onError = Color.White,
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF1B1C1E),
    )

private val Dark =
    darkColorScheme(
        primary = Color(0xFF93CEEC),
        onPrimary = Color(0xFF00344A),
        primaryContainer = Color(0xFF164C66),
        onPrimaryContainer = Color(0xFFCDE6F3),
        secondaryContainer = Color(0xFF2D3033),
        onSecondaryContainer = Color(0xFFE6E8EA),
        tertiary = Color(0xFF8FD8A0),
        onTertiary = Color(0xFF121315),
        background = Color(0xFF121315),
        onBackground = Color(0xFFE6E8EA),
        surface = Color(0xFF121315),
        onSurface = Color(0xFFE6E8EA),
        onSurfaceVariant = Color(0xFFA9ADB2),
        surfaceVariant = Color(0xFF2D3033),
        surfaceContainerLow = Color(0xFF121315),
        surfaceContainer = Color(0xFF1F2123),
        surfaceContainerHigh = Color(0xFF1F2123),
        surfaceContainerHighest = Color(0xFF2D3033),
        outline = Color(0xFFA9ADB2),
        outlineVariant = Color(0xFF3D4145),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF121315),
        errorContainer = Color(0xFF55201C),
        onErrorContainer = Color(0xFFE6E8EA),
    )

/** Colors that the theme has no name for. The remote control is always dark. */
object RemoteColors {
    val backdrop = Color(0xFF111111)
    val track = Color(0xFF444444)
    val inactive = Color(0xFF777777)
    val good = Color(0xFF7EE095)
    val recording = Color(0xFFF2453D)
}

/** For a camera's [card], and a stronger [swatch] for choosing its color. */
class CameraColors(val card: Color, val swatch: Color)

// From Material's tonal palettes: tones 92 and 84, or 20 and 32 in dark mode.
private val LightCameras =
    mapOf(
        CameraColor.BLUE to CameraColors(Color(0xFFD8EBFA), Color(0xFFB1D6F2)),
        CameraColor.ORANGE to CameraColors(Color(0xFFFFE3D4), Color(0xFFFFC5A4)),
        CameraColor.PURPLE to CameraColors(Color(0xFFF2E3FC), Color(0xFFE1C9F4)),
        CameraColor.TEAL to CameraColors(Color(0xFFD2EEE8), Color(0xFFA7DCD2)),
        CameraColor.YELLOW to CameraColors(Color(0xFFF6E7C1), Color(0xFFE5D192)),
    )

private val DarkCameras =
    mapOf(
        CameraColor.BLUE to CameraColors(Color(0xFF1E3340), Color(0xFF2A4F66)),
        CameraColor.ORANGE to CameraColors(Color(0xFF452A1A), Color(0xFF6B4126)),
        CameraColor.PURPLE to CameraColors(Color(0xFF372C42), Color(0xFF564468)),
        CameraColor.TEAL to CameraColors(Color(0xFF183531), Color(0xFF1F544C)),
        CameraColor.YELLOW to CameraColors(Color(0xFF383012), Color(0xFF584A19)),
    )

private val LocalIsDark = staticCompositionLocalOf { false }

/** Grey isn't listed above, because it's the theme's usual color for cards. */
@Composable
fun cameraColors(color: CameraColor): CameraColors {
    val cameras = if (LocalIsDark.current) DarkCameras else LightCameras
    val scheme = MaterialTheme.colorScheme
    return cameras[color] ?: CameraColors(scheme.surfaceContainer, scheme.secondaryContainer)
}

@Composable
fun DrosselTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalIsDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
