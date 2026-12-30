package app.drossel

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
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
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Half of 360 dp, which both the small phone and the phone on its side have. */
private const val SCREEN_MIDDLE_DP = 180f

class RemoteLayoutTest : RemoteScreenTestSetup() {
    private val shutterPlace
        get() = place("Take a photo")

    @Test
    @Config(qualifiers = NARROW_PHONE, fontScale = 2f)
    fun `everything fits on a narrow screen with large text`() {
        startLive(Model.A6400)
        tapValue("ISO")
        dial.assertIsFullyVisible()
        for (name in inTheRow + listOf("Self-timer", "Single", "Burst")) {
            screen.onNode(value(name)).assertIsFullyVisible()
        }
        shutter.assertIsFullyVisible()
    }

    private data class MessagePlaces(val message: Rect, val picture: Rect)

    @Test
    @Config(qualifiers = LARGE_PHONE)
    fun `messages don't cover the picture`() {
        val [message, picture] = takePhotoAndCompare()
        assertTrue(message.height > 0 && message.bottom <= picture.top, "$message $picture")
    }

    @Test
    @Config(qualifiers = LONG_PHONE_SIDEWAYS)
    fun `messages are on the picture if there's no room above it`() {
        val [message, picture] = takePhotoAndCompare()
        assertTrue(message.height > 0, "$message")
        assertTrue(
            message.top >= picture.top && message.bottom < picture.bottom,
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
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the parts are next to each other in landscape, in the same order as upright`() {
        startLive(Model.A6400)
        tapValue("ISO")

        val columns = listOf(place("Live view"), place(value("ISO")), place(isDial), shutterPlace)
        for ([left, right] in columns.zipWithNext()) {
            assertTrue(left.right <= right.left, "$columns")
        }
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the values are above each other in landscape`() {
        startLive(Model.A6400)

        val values = inTheRow.map { name -> place(value(name)) }
        for ([lower, upper] in values.zipWithNext()) {
            assertTrue(upper.bottom <= lower.top, "$values")
        }
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the shutter is in the middle in landscape, with its switches around it`() {
        startLive(Model.A6400)

        assertTrue(place("Self-timer").bottom <= shutterPlace.top)
        assertTrue(shutterPlace.right <= place("Single").left)
        assertTrue(place("Burst").bottom <= place("Single").top)
        val middle = shutterPlace.center.y / screen.density.density
        assertEquals(SCREEN_MIDDLE_DP, middle, absoluteTolerance = 4f)
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `offers to connect again in landscape`() {
        startLive(Model.A6400)

        screen.runOnUiThread { app.wifi.lose() }

        waitFor("Connect again")
        screen.onNodeWithText("Connect again").assertIsDisplayed()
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
        assertTrue(shutterPlace.bottom <= place("Single").top)
        assertTrue(place("Single").right <= place("Burst").left)
        assertEquals(SCREEN_MIDDLE_DP, shutterPlace.center.x / screen.density.density, 1f)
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
        for (name in inTheRow + listOf("Self-timer", "Take a photo", "Single", "Burst")) {
            screen.onNodeWithContentDescription(name).performScrollTo().assertIsFullyVisible()
        }
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Connect again")
        screen.onNodeWithText("Connect again").performScrollTo().assertIsFullyVisible()
    }

    private fun takePhotoAndCompare(): MessagePlaces {
        startLive(Model.A6400)
        shutter.performClick()
        waitFor("Photo taken")
        return MessagePlaces(place(hasText("Photo taken")), place("Live view"))
    }

    /** Checks what shows while the camera has only sent some settings, and then all. */
    private fun checkLoading() {
        start(Model.A6400)
        val whole = fake.state.status
        fake.state.leaveOut(StatusEntry.WHITE_BALANCE, StatusEntry.ISO)
        val partial = fake.state.status
        val isReady = CountDownLatch(1)
        fake.answers[SonyFunction.GET_STATUS] = { attempt ->
            if (attempt > 1) isReady.awaitShortly()
            if (attempt > 1) whole else partial
        }
        screen.onNodeWithText("Connect").performClick()
        waitFor(hasContentDescription("Live view"))
        screen.onNodeWithText("Loading settings…").assertIsFullyVisible()
        val others = listOf("Mode", "Self-timer", "Single", "Burst")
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
}
