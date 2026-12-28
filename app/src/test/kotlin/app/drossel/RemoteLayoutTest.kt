package app.drossel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import app.drossel.ui.text
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Half of 360 dp, which both the small phone and the phone on its side have. */
private const val SCREEN_MIDDLE_DP = 180f

/** So that a failed test ends. */
private const val HOLD_SECONDS = 10L

class RemoteLayoutTest : RemoteScreenTestSetup() {
    /** From the left, or sideways from the bottom. */
    private val inTheRow =
        listOf("White balance", "Shutter", "Aperture", "Exposure compensation", "ISO")

    private val shutterPlace
        get() = place("Take a photo")

    @Test
    @Config(qualifiers = NARROW_PHONE, fontScale = 2f)
    fun `everything fits on a narrow screen with large text`() {
        startLive(Model.A6400)
        tapValue("ISO")
        dial.assertIsFullyVisible()
        for (name in inTheRow + "Self-timer" + "Shooting") {
            screen.onNode(value(name)).assertIsFullyVisible()
        }
        shutter.assertIsFullyVisible()
    }

    private data class MessagePlaces(val message: Rect, val picture: Rect)

    private fun takePhotoAndCompare(): MessagePlaces {
        startLive(Model.A6400)
        shutter.performClick()
        waitFor("Photo taken")
        return MessagePlaces(place(hasText("Photo taken")), place("Live view"))
    }

    @Test
    @Config(qualifiers = LARGE_PHONE)
    fun `messages don't cover the picture`() {
        val [message, picture] = takePhotoAndCompare()
        assertTrue(message.height > 0 && message.bottom <= picture.top, "$message $picture")
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `messages are on the picture if there's no room above it`() {
        val [message, picture] = takePhotoAndCompare()
        assertTrue(
            message.height > 0 && message.top >= picture.top && message.bottom < picture.bottom,
            "$message $picture",
        )
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `everything fits in landscape`() {
        startLive(Model.A6400)
        for (name in
            listOf("Leave", "Mode", "Self-timer", "Take a photo", "Live view") + inTheRow) {
            screen.onNodeWithContentDescription(name).assertIsFullyVisible()
        }
        tapValue("ISO")
        dial.assertIsFullyVisible()
        // Like upright, but from left to right: the picture, the values, the dial, the shutter.
        val columns = listOf(place("Live view"), place(value("ISO")), place(isDial), shutterPlace)
        for ([left, right] in columns.zipWithNext()) assertTrue(
            left.right <= right.left,
            "$columns",
        )
        val values = inTheRow.map { name -> place(value(name)) }
        for ([lower, upper] in values.zipWithNext()) assertTrue(
            upper.bottom <= lower.top,
            "$values",
        )
        assertTrue(place("Self-timer").bottom <= shutterPlace.top)
        assertTrue(shutterPlace.bottom <= place("Shooting").top)
        assertEquals(SCREEN_MIDDLE_DP, shutterPlace.center.y / screen.density.density, 4f)
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Connect again")
        screen.onNodeWithText("Connect again").assertIsDisplayed()
    }

    /** Checks what shows while the camera has only sent some settings, and then all. */
    private fun checkLoading() {
        start(Model.A6400)
        val whole = fake.status
        fake.leaveOut(StatusEntry.WHITE_BALANCE, StatusEntry.ISO)
        val partial = fake.status
        val isReady = CountDownLatch(1)
        fake.answers[SonyFunction.GET_STATUS] = { attempt ->
            if (attempt > 1) isReady.await(HOLD_SECONDS, TimeUnit.SECONDS)
            if (attempt > 1) whole else partial
        }
        screen.onNodeWithText("Connect").performClick()
        waitFor(hasContentDescription("Live view"))
        screen.onNodeWithText("Loading settings…").assertIsFullyVisible()
        val others = listOf("Mode", "Self-timer", "Shooting")
        for (name in inTheRow + others) {
            screen.onNodeWithContentDescription(name).assertDoesNotExist()
        }
        shutter.assertIsEnabled()
        val places = listOf("Live view", "Take a photo").map(::place)
        isReady.countDown()
        waitFor(hasContentDescription("ISO"))
        screen.onNodeWithText("Loading settings…").assertDoesNotExist()
        for (name in inTheRow + others) {
            screen.onNodeWithContentDescription(name).assertIsFullyVisible()
        }
        assertEquals(places, listOf("Live view", "Take a photo").map(::place))
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `all settings appear together, and nothing moves`() = checkLoading()

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `all settings appear together in landscape too`() = checkLoading()

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `everything fits in one row on a narrow phone`() {
        startLive(Model.A6400)
        for (name in listOf("Leave", "Mode")) {
            screen.onNodeWithContentDescription(name).assertIsFullyVisible()
        }
        val values = inTheRow.map { name -> place(value(name)) }
        for ([left, right] in values.zipWithNext()) assertTrue(left.right <= right.left, "$values")
        assertEquals(1, values.map { bounds -> bounds.top }.distinct().size)
        assertTrue(shutterPlace.right <= place("Self-timer").left)
        assertTrue(place("Shooting").right <= shutterPlace.left)
        assertEquals(SCREEN_MIDDLE_DP, shutterPlace.center.x / screen.density.density, 1f)
    }

    /** Holds the shutter, then slides off it, and checks that nothing of the hints is cut off. */
    private fun checkHints() {
        startLive(Model.A6400)
        val before = shutterPlace
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(HOLD_MS)
        assertIsComplete("Release to shoot")
        assertEquals(before, shutterPlace)
        shutter.performTouchInput { moveTo(besideShutter) }
        assertIsComplete("Release to cancel")
        shutter.performTouchInput { up() }
        waitForCall(SonyFunction.RELEASE_FOCUS)
    }

    private fun assertIsComplete(text: String) {
        waitFor(text)
        val layouts = mutableListOf<TextLayoutResult>()
        screen.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            getLayouts ->
            check(getLayouts(layouts))
        }
        assertFalse(layouts.single().hasVisualOverflow, text)
    }

    @Test
    @Config(qualifiers = "$PHONE_SIDEWAYS-xxhdpi")
    fun `hints are complete in landscape`() = checkHints()

    @Test
    @Config(qualifiers = "$PHONE_SIDEWAYS-420dpi", fontScale = 1.1f)
    fun `slightly larger hints are complete in landscape`() = checkHints()

    @Test
    @Config(qualifiers = "$PHONE_SIDEWAYS-420dpi", fontScale = 2f)
    fun `large hints are complete in landscape`() = checkHints()

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS, fontScale = 2f)
    fun `large text in landscape can be scrolled to`() {
        startLive(Model.A6400)
        for (name in inTheRow + listOf("Self-timer", "Take a photo", "Shooting")) {
            screen.onNodeWithContentDescription(name).performScrollTo().assertIsFullyVisible()
        }
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Connect again")
        screen.onNodeWithText("Connect again").performScrollTo().assertIsFullyVisible()
    }

    /** Unlike assertIsDisplayed, which is happy with a part. */
    private fun SemanticsNodeInteraction.assertIsFullyVisible() {
        val node = fetchSemanticsNode()
        assertEquals(node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        assertEquals(node.size.width.toFloat(), node.boundsInRoot.width, 1f)
        assertTrue(node.size.height > 0)
    }
}
