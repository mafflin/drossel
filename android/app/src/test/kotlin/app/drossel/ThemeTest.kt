package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.drossel.ui.DrosselTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val SAVED_GREEN = Color(0xFF256B3A)
private val PROBLEM_RED = Color(0xFFB3261E)

@RunWith(RobolectricTestRunner::class)
class ThemeTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    @Test
    fun `buttons and backgrounds follow the phone's light theme`() {
        val colors = readScheme(isDark = false)

        val phoneColors = dynamicLightColorScheme(screen.activity)
        assertEquals(phoneColors.primary, colors.primary)
        assertEquals(phoneColors.background, colors.background)
    }

    @Test
    fun `buttons and backgrounds follow the phone's dark theme`() {
        val colors = readScheme(isDark = true)

        val phoneColors = dynamicDarkColorScheme(screen.activity)
        assertEquals(phoneColors.primary, colors.primary)
        assertEquals(phoneColors.background, colors.background)
    }

    @Test
    fun `saved stays green and problems stay red`() {
        val colors = readScheme(isDark = false)

        assertEquals(SAVED_GREEN, colors.tertiary)
        assertEquals(PROBLEM_RED, colors.error)
    }

    private fun readScheme(isDark: Boolean): ColorScheme {
        lateinit var colors: ColorScheme
        screen.runOnUiThread {
            screen.activity.setContent {
                DrosselTheme(isDark) { colors = MaterialTheme.colorScheme }
            }
        }
        screen.waitForIdle()
        return colors
    }
}
