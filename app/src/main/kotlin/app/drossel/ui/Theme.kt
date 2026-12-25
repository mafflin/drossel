package app.drossel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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

/** Colors for the remote control, which is always dark, that the theme has no name for. */
object RemoteColors {
    val backdrop = Color(0xFF111111)
    val track = Color(0xFF444444)
    val inactive = Color(0xFF777777)
    val good = Color(0xFF7EE095)
}

@Composable
fun DrosselTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
