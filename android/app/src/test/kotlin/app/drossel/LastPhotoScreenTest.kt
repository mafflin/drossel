package app.drossel

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** So that a failed test ends. */
private const val HOLD_SECONDS = 10L

/** One step above Android's default. */
private const val SLIGHTLY_LARGER_TEXT = 1.15f

/** Between two gaps, because each may be rounded to a pixel. */
private const val LARGEST_ROUNDING_PX = 2

/** [LastPhotoSheetTest] is about the photo after a tap on its miniature. */
class LastPhotoScreenTest : RemoteScreenTestSetup() {
    private val screenSize
        get() = screen.onRoot().fetchSemanticsNode().size

    @Test
    fun `there's no miniature before the first photo`() {
        startLive(Model.A6400)

        screen.onNodeWithContentDescription("Last photo").assertDoesNotExist()
        screen.onNodeWithContentDescription("Loading the last photo").assertDoesNotExist()
    }

    @Test
    fun `can't be opened while it loads`() {
        startLive(Model.A6400)
        val canLoad = CountDownLatch(1)
        fake.pictures.preview = {
            canLoad.await(HOLD_SECONDS, TimeUnit.SECONDS)
            FakeRemote.picture
        }

        shutter.performClick()

        waitFor(hasContentDescription("Loading the last photo"))
        screen.onNodeWithContentDescription("Loading the last photo").assertIsNotEnabled()
        canLoad.countDown()
        waitFor(miniature)
    }

    @Test
    fun `can't be opened while recording`() {
        startLive(Model.A6400)
        takePhoto()
        fake.video.turnDial(toVideo = true)
        waitFor(hasContentDescription("Record a video"))

        screen.onNodeWithContentDescription("Record a video").performClick()

        waitFor(hasContentDescription("Stop recording"))
        screen.waitFor { model.remote.value?.isBusy == false }
        screen.onNodeWithContentDescription("Last photo").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the miniature is left of the shutter`() {
        startLive(Model.A6400)

        takePhoto()

        assertTrue(place("Last photo").right <= place("Take a photo").left)
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the miniature is below the shutter in landscape`() {
        startLive(Model.A6400)

        takePhoto()

        assertTrue(place("Take a photo").bottom <= place("Last photo").top)
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the miniature doesn't move the shutter`() = checkShutterStays()

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the miniature doesn't move the shutter in landscape`() = checkShutterStays()

    @Test
    @Config(qualifiers = SMALL_PHONE, fontScale = SLIGHTLY_LARGER_TEXT)
    fun `the gaps beside the shutter are equal`() {
        startLive(Model.A6400)
        takePhoto()
        val [miniaturePlace, shutterPlace, timerPlace] = shutterAndNeighbours()

        val gaps =
            listOf(
                miniaturePlace.left,
                shutterPlace.left - miniaturePlace.right,
                timerPlace.left - shutterPlace.right,
                screenSize.width - timerPlace.right,
            )

        assertEqualGaps(gaps)
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS, fontScale = SLIGHTLY_LARGER_TEXT)
    fun `the gaps above and below the shutter are equal in landscape`() {
        startLive(Model.A6400)
        takePhoto()
        val [miniaturePlace, shutterPlace, timerPlace] = shutterAndNeighbours()

        val gaps =
            listOf(
                timerPlace.top,
                shutterPlace.top - timerPlace.bottom,
                miniaturePlace.top - shutterPlace.bottom,
                screenSize.height - miniaturePlace.bottom,
            )

        assertEqualGaps(gaps)
    }

    @Test
    fun `screen readers call the miniature a button`() {
        startLive(Model.A6400)

        takePhoto()

        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        screen.onNode(miniature).assert(isButton)
    }

    private fun checkShutterStays() {
        startLive(Model.A6400)
        val shutterBefore = place("Take a photo")

        takePhoto()

        assertEquals(shutterBefore, place("Take a photo"))
    }

    private fun shutterAndNeighbours() =
        listOf("Last photo", "Take a photo", "Self-timer").map { name -> place(name) }

    private fun assertEqualGaps(gaps: List<Float>) {
        val difference = gaps.max() - gaps.min()
        assertTrue(gaps.min() > 0 && difference <= LARGEST_ROUNDING_PX, "$gaps")
    }
}
