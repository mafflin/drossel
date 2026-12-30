package app.drossel

import android.view.View
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import drossel.camera.FakeRemote.Model
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The start of the text below or beside the photo. */
const val PREVIEW_NOTE = "Preview. To download"

/** Half of a phone on its side. */
private val LARGE_PHOTO_HEIGHT = 180.dp

private const val SIDE_MARGIN_DP = 16

/** Of the status bar and the bar for gestures. */
private const val BAR_HEIGHT_DP = 24

class LastPhotoSheetTest : RemoteScreenTestSetup() {
    /** Not its miniature, which can be clicked. */
    private val largePhoto = hasContentDescription("Last photo") and !hasClickAction()
    private val note = hasText(PREVIEW_NOTE, substring = true)

    /** The sheet has its own window. */
    private val sheetDialog
        get() = ShadowDialog.getLatestDialog() as ComponentDialog

    @Test
    fun `a swipe down closes the last photo`() {
        openLastPhoto()

        screen.onNode(largePhoto).performTouchInput { swipeDown() }

        assertOnlyPhotoClosed()
    }

    @Test
    fun `a tap beside the sheet closes the last photo`() {
        openLastPhoto()

        screen.onNodeWithContentDescription("Close sheet").performTouchInput { click(topCenter) }

        assertOnlyPhotoClosed()
    }

    @Test
    fun `a tap on the photo keeps it open`() {
        openLastPhoto()

        screen.onNode(largePhoto).performTouchInput { click() }

        screen.waitForIdle()
        screen.onNode(largePhoto).assertIsDisplayed()
    }

    @Test
    fun `back closes the last photo, but not the remote control`() {
        openLastPhoto()

        screen.runOnUiThread { sheetDialog.onBackPressedDispatcher.onBackPressed() }

        assertOnlyPhotoClosed()
    }

    @Test
    fun `a lost connection closes the last photo`() {
        openLastPhoto()

        screen.runOnUiThread { app.wifi.lose() }

        waitUntilPhotoClosed()
        waitFor("Connect again")
    }

    @Test
    fun `a recording started on the camera closes the last photo for good`() {
        openLastPhoto()

        fake.video.turnDial(toVideo = true)
        fake.video.startOnCamera()
        waitFor(hasContentDescription("Stop recording"))
        waitUntilPhotoClosed()
        fake.video.stopOnCamera()

        waitFor(hasContentDescription("Record a video"))
        screen.waitForIdle()
        screen.onNode(largePhoto).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the last photo stays open when the phone is rotated`() {
        openLastPhoto()

        rotateTo(PHONE_SIDEWAYS)

        waitFor(note)
        assertNoteIsBesidePhoto()
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `the text is below the photo, which fills the width`() {
        openLastPhoto()

        assertNoteIsBelowPhoto()
        val margin = SIDE_MARGIN_DP * screen.density.density
        val sheetWidth = place(hasContentDescription("Close sheet")).width
        assertEquals(margin, place(largePhoto).left, absoluteTolerance = 1f)
        assertEquals(sheetWidth - margin, place(largePhoto).right, absoluteTolerance = 1f)
    }

    @Test
    @Config(qualifiers = SMALL_PHONE, fontScale = 2f)
    fun `large text fits below the photo`() {
        openLastPhoto()

        assertNoteIsBelowPhoto()
        assertEverythingFits()
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the text is beside the photo in landscape`() {
        openLastPhoto()
        addSystemBars()

        assertNoteIsBesidePhoto()
        assertEverythingFits()
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS, fontScale = 2f)
    fun `large text fits beside the photo in landscape`() {
        openLastPhoto()
        addSystemBars()

        assertNoteIsBesidePhoto()
        assertEverythingFits()
    }

    @Test
    @Config(qualifiers = TABLET_SIDEWAYS)
    fun `the text is below the photo on a tablet in landscape`() {
        openLastPhoto()

        assertNoteIsBelowPhoto()
        assertEverythingFits()
    }

    @Test
    fun `the icons in the system bars stay light`() {
        openLastPhoto()

        val window = checkNotNull(sheetDialog.window)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertFalse(bars.isAppearanceLightStatusBars)
        assertFalse(bars.isAppearanceLightNavigationBars)
    }

    private fun openLastPhoto() {
        startLive(Model.A6400)
        takePhoto()
        screen.onNode(miniature).performClick()
        waitFor(note)
        screen.waitForIdle()
    }

    /** Robolectric has none, but on a phone they take some of the height. */
    private fun addSystemBars() {
        val photoHeightBefore = place(largePhoto).height
        val height = (BAR_HEIGHT_DP * screen.density.density).toInt()
        val bars = Insets.of(0, height, 0, height)
        val insets =
            WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), bars)
                .build()
        screen.runOnUiThread {
            val content = sheetDialog.findViewById<View>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content, insets)
        }
        screen.waitForIdle()
        check(place(largePhoto).height < photoHeightBefore) { "The bars take no height" }
    }

    private fun assertNoteIsBelowPhoto() = assertTrue(place(largePhoto).bottom < place(note).top)

    private fun assertNoteIsBesidePhoto() {
        assertTrue(place(largePhoto).right < place(note).left)
        assertTrue(place(note).top < place(largePhoto).bottom)
    }

    private fun assertEverythingFits() {
        screen.onNode(note).assertIsFullyVisible()
        val scrollRange =
            screen
                .onNode(note)
                .fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f, scrollRange.maxValue(), "The text has to be scrolled")
        screen.onNode(largePhoto).assertIsFullyVisible()
        screen.onNode(largePhoto).assertHeightIsAtLeast(LARGE_PHOTO_HEIGHT)
    }

    private fun assertOnlyPhotoClosed() {
        waitUntilPhotoClosed()
        shutter.assertIsDisplayed()
    }

    private fun waitUntilPhotoClosed() = screen.waitFor {
        screen.onAllNodes(note).fetchSemanticsNodes().isEmpty()
    }
}
