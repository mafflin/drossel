package app.drossel

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val WIDEST_CONTENT_DP = 600f

/** Of the picture's height. */
private const val SMALLEST_COUNTDOWN = 0.3f

/** So that a failed test ends. */
private const val HOLD_SECONDS = 10L

/** The smallest phones and tablets. */
class ScreenSizeTest : RemoteScreenTestSetup() {
    private val inTheRow =
        listOf("White balance", "Shutter", "Aperture", "Exposure compensation", "ISO")

    private val screenWidth
        get() = screen.onRoot().fetchSemanticsNode().size.width

    @Test
    @Config(qualifiers = SHORT_PHONE)
    fun `the live view fills the width of a short phone`() {
        startLive(Model.A6400)

        assertEquals(screenWidth.toFloat(), place("Live view").width, absoluteTolerance = 1f)
    }

    @Test
    @Config(qualifiers = TINY_PHONE)
    fun `the values fit in one row on a tiny phone`() {
        startLive(Model.A6400)

        val tops = inTheRow.map { name -> place(value(name)).top }
        assertEquals(1, tops.distinct().size, "$tops")
        for (name in inTheRow + listOf("Take a photo", "Single", "Burst")) {
            screen.onNode(value(name)).assertIsFullyVisible()
        }
    }

    @Test
    @Config(qualifiers = SHORT_PHONE)
    fun `the live view doesn't move when the connection is lost`() {
        startLive(Model.A6400)
        val before = place("Live view")

        screen.runOnUiThread { app.wifi.lose() }

        waitFor("Connect again")
        assertEquals(before, place("Live view"))
    }

    @Test
    @Config(qualifiers = TABLET_SIDEWAYS)
    fun `the countdown grows with the live view`() {
        startLive(Model.A6400)
        val canShoot = CountDownLatch(1)
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            canShoot.await(HOLD_SECONDS, TimeUnit.SECONDS)
            FakeRemote.OK
        }
        tapValue("Self-timer")
        waitFor(value("Self-timer") and hasStateDescription("2 s"))

        shutter.performClick()

        waitFor(hasText("2"))
        assertTrue(place(hasText("2")).height > place("Live view").height * SMALLEST_COUNTDOWN)
        canShoot.countDown()
    }

    @Test
    @Config(qualifiers = TABLET_SIDEWAYS)
    fun `a camera's card is centered on a tablet`() {
        start(Model.A6400)

        waitFor("Connect")

        assertIsCentered("Connect")
    }

    @Test
    @Config(qualifiers = TABLET_SIDEWAYS)
    fun `the settings are centered on a tablet`() {
        start(Model.A6400)

        screen.onNodeWithContentDescription("Settings").performClick()

        waitFor("Pictures/Drossel")
        assertIsCentered("Pictures/Drossel")
    }

    @Test
    @Config(qualifiers = TABLET_SIDEWAYS)
    fun `the search for a camera is centered on a tablet`() {
        start(Model.A6400)

        screen.onNodeWithContentDescription("Add camera").performClick()

        waitFor("Enter manually")
        assertIsCentered("Enter manually")
    }

    @Test
    @Config(qualifiers = TABLET_SIDEWAYS)
    fun `the fields for a new camera are centered on a tablet`() {
        start(Model.A6400)
        screen.onNodeWithContentDescription("Add camera").performClick()
        waitFor("Enter manually")

        screen.onNodeWithText("Enter manually").performClick()

        waitFor("Wi-Fi name")
        assertIsCentered("Wi-Fi name")
    }

    /** What the text is in: a button, row or field. */
    private fun assertIsCentered(text: String) {
        val bounds = place(hasText(text, substring = true) and hasClickAction())
        val width = bounds.width / screen.density.density
        assertTrue(width <= WIDEST_CONTENT_DP, "$width")
        assertEquals(screenWidth / 2f, bounds.center.x, absoluteTolerance = 1f)
    }
}
