package app.drossel

import android.app.Activity
import android.companion.CompanionDeviceManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.drawToBitmap
import app.drossel.ui.CAMERA_WIFI_NAME
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TYPED_SSID = "DIRECT-x:ILCE-6400"
private val LONGER_THAN_LOOKING = 31.seconds

/** Left of a button's text, and still inside after the button has shrunk during a swipe. */
private val FROM_BUTTON_CORNER = Offset(x = 60f, y = 8f)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ChooseCameraTest : ChooseCameraTestSetup() {
    @Test
    fun `chosen camera only needs its password`() {
        show(Activity.RESULT_OK, choose(A5100_SSID))
        button.performClick()
        screen.onNodeWithText("Looking for cameras…").assertIsNotEnabled()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertIsDisplayed()
        name.assertDoesNotExist()
        screen.onNodeWithText("Password").assertIsFocused().performTextInput(PASSWORD)
        screen.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(listOf(A5100_SSID to PASSWORD), saved)
    }

    @Test
    fun `nothing found leaves typing the name`() {
        show()
        button.performClick()
        screen.runOnUiThread { manager.lastAssociationCallback.onFailure("timeout") }
        notFound.assertIsDisplayed()
        button.assertIsEnabled()
        enterManually()
        name.performScrollTo().performTextInput(TYPED_SSID)
        screen.onNodeWithText("Password").performScrollTo().performTextInput(PASSWORD)
        screen.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(TYPED_SSID, saved.single().first)
    }

    @Test
    fun `a typed camera is only shown once it's recognized`() {
        show()
        enterManually()
        name.performTextInput("DIRECT-x:ILCE-")
        screen.onNodeWithText("Sony", substring = true).assertDoesNotExist()
        screen.onNodeWithText("DIRECT-x:ILCE-").performTextInput("6400")
        screen.onNodeWithText("Sony a6400").assertIsDisplayed()
    }

    @Test
    fun `going back from typing leads to the first step and keeps the text`() {
        show()
        enterManually()
        name.performTextInput(TYPED_SSID)
        tapArrow()
        button.assertIsDisplayed()
        name.assertDoesNotExist()
        assertEquals(0, timesLeft)
        enterManually()
        screen.onNodeWithText(TYPED_SSID).assertIsDisplayed()
        screen.back()
        button.assertIsDisplayed()
        tapArrow()
        screen.waitForIdle()
        assertEquals(1, timesLeft)
    }

    @Test
    fun `swiping back from typing leads to the first step`() {
        show()
        enterManually()
        name.performTextInput(TYPED_SSID)
        screen.swipeBack()
        button.assertExists()
        name.assertExists()
        screen.back()
        button.assertIsDisplayed()
        name.assertDoesNotExist()
        assertEquals(0, timesLeft)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `swiping back never shows both steps at once`() {
        show()
        val firstStepSpot = insideTopOf(button)
        enterManually()
        val formSpot = insideTopOf(screen.onNodeWithText("Save"))
        val formOnly = Visible(form = true, firstStep = false)
        val firstStepOnly = Visible(form = false, firstStep = true)
        assertEquals(formOnly, visibleAt(formSpot, firstStepSpot))

        screen.swipeBack(progress = 0.05f)
        assertEquals(formOnly, visibleAt(formSpot, firstStepSpot))
        for (progress in listOf(0.2f, 0.4f, 0.55f, 0.65f, 0.7f, 0.75f, 0.8f, 0.9f)) {
            screen.swipeFurther(progress)
            val visible = visibleAt(formSpot, firstStepSpot)
            assertFalse(visible.form && visible.firstStep, "both at $progress")
        }
        assertEquals(firstStepOnly, visibleAt(formSpot, firstStepSpot))
    }

    private data class Visible(val form: Boolean, val firstStep: Boolean)

    private fun insideTopOf(button: SemanticsNodeInteraction): Offset =
        button.fetchSemanticsNode().boundsInRoot.topLeft + FROM_BUTTON_CORNER

    /** Each spot has the color of the background unless its step is visible. */
    private fun visibleAt(formSpot: Offset, firstStepSpot: Offset): Visible = screen.runOnIdle {
        val picture = screen.activity.window.decorView.drawToBitmap()
        val background = picture.getPixel(0, picture.height - 1)
        fun isDrawn(spot: Offset) = picture.getPixel(spot.x.toInt(), spot.y.toInt()) != background
        Visible(form = isDrawn(formSpot), firstStep = isDrawn(firstStepSpot))
    }

    @Test
    fun `leaving stops the search, even while the screen fades out`() {
        show(Activity.RESULT_OK, choose(A5100_SSID))
        button.performClick()
        isLeaving = true
        screen.waitForIdle()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertDoesNotExist()
        button.assertIsDisplayed()
    }

    @Test
    fun `going back from a chosen camera forgets it`() {
        show(Activity.RESULT_OK, choose(A5100_SSID))
        button.performClick()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertIsDisplayed()
        tapArrow()
        enterManually()
        name.assertIsDisplayed()
        screen.onNodeWithText("Sony a5100").assertDoesNotExist()
    }

    @Test
    fun `entering it manually stops the search`() {
        show(Activity.RESULT_OK, choose(A5100_SSID))
        button.performClick()
        enterManually()
        androidOpensList()
        name.assertIsDisplayed()
        screen.onNodeWithText("Sony a5100").assertDoesNotExist()
    }

    @Test
    fun `Android's list finds nothing`() {
        show(CompanionDeviceManager.RESULT_DISCOVERY_TIMEOUT)
        button.performClick()
        androidOpensList()
        notFound.assertIsDisplayed()
    }

    @Test
    fun `closing the list isn't an error`() {
        show()
        button.performClick()
        androidOpensList()
        screen.runOnUiThread { manager.lastAssociationCallback.onFailure("canceled") }
        notFound.assertDoesNotExist()
        button.assertIsEnabled()
    }

    @Test
    fun `Android never answers`() {
        show()
        button.performClick()
        screen.mainClock.advanceTimeBy(LONGER_THAN_LOOKING.inWholeMilliseconds)
        notFound.assertIsDisplayed()
    }

    @Test
    fun `phone without such a list`() {
        show(hasList = false)
        button.assertDoesNotExist()
        name.assertIsDisplayed()
        tapArrow()
        screen.waitForIdle()
        assertEquals(1, timesLeft)
    }

    @Test
    fun `lists only names that cameras use`() {
        assertTrue(CAMERA_WIFI_NAME.matcher(A5100_SSID).matches())
        assertFalse(CAMERA_WIFI_NAME.matcher("Home Wi-Fi").matches())
    }
}
