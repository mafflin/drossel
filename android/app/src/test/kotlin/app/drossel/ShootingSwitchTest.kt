package app.drossel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import drossel.camera.FakeRemote.Model
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** From the left, where the icon doesn't reach. */
private const val BESIDE_ICON = 0.15f

/** Between the switch and its light circle. */
private const val BRIGHT = 0.3f

class ShootingSwitchTest : RemoteScreenTestSetup() {
    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the light circle marks single photos at first`() {
        startLive(Model.A6400)

        waitFor(chosen("Single"))

        assertTrue(isBright("Single") && !isBright("Burst"))
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the light circle moves to the chosen half`() = checkCircleMoves()

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the light circle moves to the chosen half in landscape`() = checkCircleMoves()

    @Test
    fun `screen readers say what the switch is for`() {
        startLive(Model.A6400)

        waitFor(hasContentDescription("Shooting"))
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the picture doesn't move when a recording hides the switch`() {
        startLive(Model.A5100)
        tapValue("Video")
        waitFor(chosen("Video"))
        screen.waitFor { model.remote.value?.canShoot == true }
        val pictureBefore = place("Live view")

        screen.onNodeWithContentDescription("Record a video").performClick()

        waitFor(hasContentDescription("Stop recording"))
        assertEquals(pictureBefore, place("Live view"))
    }

    private fun checkCircleMoves() {
        startLive(Model.A6400)
        waitFor(chosen("Single"))

        tapValue("Burst")

        waitFor(chosen("Burst"))
        screen.waitForIdle()
        assertTrue(isBright("Burst") && !isBright("Single"))
    }

    private fun isBright(name: String): Boolean {
        val half = screen.onNode(value(name)).captureToImage().asAndroidBitmap()
        val besideIcon = (half.width * BESIDE_ICON).toInt()
        return Color(half.getPixel(besideIcon, half.height / 2)).luminance() > BRIGHT
    }
}
