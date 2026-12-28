package app.drossel

import android.content.pm.PackageManager
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import app.drossel.ui.DrosselRoot
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** While the old screen is still visible. */
private const val DURING_SWIPE_END_MS = 50L
private const val DURING_TRANSITION_MS = 100L

private const val TYPED_SSID = "DIRECT-x:ILCE-7"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = LOW_SCREEN)
class NavigationTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val store
        get() = (screen.activity.application as DrosselApp).cameras

    private val model by lazy { screen.newViewModel() }

    private val addButton
        get() = screen.onNodeWithContentDescription("Add camera")

    /** Only the home screen has this icon. */
    private val settingsIcon
        get() = screen.onNodeWithContentDescription("Settings")

    private val settings
        get() = screen.onNodeWithText("Save photos to")

    @Before
    fun start() = screen.runOnUiThread {
        store.forgetAll()
        screen.activity.setContent { DrosselRoot(model) }
    }

    @Test
    fun `the first camera has a button of its own`() {
        addButton.assertDoesNotExist()
        screen.onNodeWithText("Add camera").performClick()
        screen.waitForIdle()
        assertEquals(Screen.Details(null), model.screen.value)
    }

    @Test
    fun `the floating button shrinks while scrolling down`() {
        addCameras()
        fun width() = addButton.fetchSemanticsNode().size.width
        val wide = width()
        screen.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
        assertTrue(width() < wide, "Didn't shrink")
        screen.onRoot().performTouchInput {
            swipeDown(startY = height * 0.4f, endY = height * 0.6f)
        }
        assertEquals(wide, width())
        addButton.performClick()
        screen.waitForIdle()
        assertEquals(Screen.Details(null), model.screen.value)
    }

    @Test
    fun `swiping back shows the home screen before letting go`() {
        settingsIcon.performClick()
        settings.assertIsDisplayed()
        settingsIcon.assertDoesNotExist()

        screen.swipeBack()
        settingsIcon.assertExists()
        settings.assertExists()
        assertEquals(Screen.Settings, model.screen.value)

        screen.runOnUiThread { screen.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        settings.assertIsDisplayed()
        settingsIcon.assertDoesNotExist()

        screen.swipeBack()
        screen.waitForIdle()
        screen.back()
        settings.assertDoesNotExist()
        settingsIcon.assertIsDisplayed()
        assertEquals(Screen.Home, model.screen.value)
    }

    @Test
    fun `a screen that was swiped away takes no more taps`() {
        val camera = SavedCamera(A5100_SSID, PASSWORD)
        screen.runOnUiThread { model.open(Screen.Details(camera)) }
        val save = screen.onNodeWithText("Save").performScrollTo().fetchSemanticsNode()
        val place = save.boundsInRoot.center

        screen.swipeBack()
        screen.waitForIdle()
        screen.mainClock.autoAdvance = false
        screen.back()
        screen.mainClock.advanceTimeBy(DURING_SWIPE_END_MS)
        screen.onNodeWithText("Save").assertExists()
        screen.onRoot().performTouchInput { click(place) }
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        assertEquals(Screen.Home, model.screen.value)
        assertEquals(emptyList(), store.cameras.value)
    }

    @Test
    fun `adding a camera starts empty, even right after leaving the last one`() {
        // Without Android's list, the form comes first.
        shadowOf(screen.activity.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, false)
        addCameras()
        addButton.performClick()
        val name = screen.onNodeWithText("Wi-Fi name (SSID)")
        name.performScrollTo().performTextInput(TYPED_SSID)
        screen.mainClock.autoAdvance = false
        screen.onNodeWithContentDescription("Back").performClick()
        screen.mainClock.advanceTimeBy(DURING_TRANSITION_MS)
        screen.onNodeWithText(TYPED_SSID).assertExists()
        addButton.performClick()
        screen.mainClock.autoAdvance = true
        name.assertExists()
        screen.onNodeWithText(TYPED_SSID).assertDoesNotExist()
    }

    private fun addCameras() = screen.runOnUiThread {
        for (code in CAMERA_CODES) store.save(SavedCamera(ssidOf(code), PASSWORD))
    }
}
