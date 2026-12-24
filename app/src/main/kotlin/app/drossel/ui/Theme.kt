package app.drossel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFFA8430F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCCB),
    onPrimaryContainer = Color(0xFF3A1400),
    secondaryContainer = Color(0xFFE7DFD7),
    onSecondaryContainer = Color(0xFF1F1A17),
    tertiary = Color(0xFF256B3A),
    onTertiary = Color.White,
    background = Color(0xFFFBF8F5),
    onBackground = Color(0xFF1F1A17),
    surface = Color(0xFFFBF8F5),
    onSurface = Color(0xFF1F1A17),
    onSurfaceVariant = Color(0xFF655B54),
    surfaceVariant = Color(0xFFE7DFD7),
    surfaceContainerLow = Color(0xFFFBF8F5),
    surfaceContainer = Color(0xFFF1EBE5),
    surfaceContainerHigh = Color(0xFFF1EBE5),
    outline = Color(0xFF655B54),
    outlineVariant = Color(0xFFD8CEC5),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF1F1A17),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB590),
    onPrimary = Color(0xFF4F1C00),
    primaryContainer = Color(0xFF5D2A10),
    onPrimaryContainer = Color(0xFFFFDCCB),
    secondaryContainer = Color(0xFF352D29),
    onSecondaryContainer = Color(0xFFF0E6E0),
    tertiary = Color(0xFF8FD8A0),
    onTertiary = Color(0xFF161210),
    background = Color(0xFF161210),
    onBackground = Color(0xFFF0E6E0),
    surface = Color(0xFF161210),
    onSurface = Color(0xFFF0E6E0),
    onSurfaceVariant = Color(0xFFB9ACA3),
    surfaceVariant = Color(0xFF352D29),
    surfaceContainerLow = Color(0xFF161210),
    surfaceContainer = Color(0xFF251F1C),
    surfaceContainerHigh = Color(0xFF251F1C),
    outline = Color(0xFFB9ACA3),
    outlineVariant = Color(0xFF463C36),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF161210),
    errorContainer = Color(0xFF55201C),
    onErrorContainer = Color(0xFFF0E6E0),
)

@Composable
fun DrosselTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
