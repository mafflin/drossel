package app.drossel

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import java.net.HttpURLConnection.HTTP_INTERNAL_ERROR
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Ends the wait if a test fails. Shorter than the app waits for an answer. */
private const val HOLD_SECONDS = 4L

/** Longer than a test takes. */
private const val STUCK_MS = 8_000L

class BrowseScreenTest : BrowseScreenTestSetup() {
    /** Only for cards with one day. */
    private val dayCheck
        get() = screen.onNode(isToggleable())

    @Test
    fun `card with only RAW photos`() {
        app.fake.folder(
            FakeCamera.WHOLE_CARD,
            listOf(app.fake.photo("1", "DSC1.ARW", original = null)),
        )
        tap("Connect")
        waitFor("No JPEG photos on this card")
    }

    @Test
    fun `choose a photo, save it, and disconnect`() {
        browseAll()
        tapIcon("DSC2.JPG")
        screen.onNodeWithText("1 selected").assertIsDisplayed()
        tap("Save 1")
        waitFor("1 photo saved")
        assertEquals(listOf("DSC2.JPG"), app.library.saved.toList())
        screen.onNodeWithContentDescription("DSC2.JPG, saved").assertExists()
        tapIcon("Close")
        screen.onNodeWithText("Save remaining 2").assertIsDisplayed()
        tapIcon("Disconnect")
        confirmDisconnect()
        waitFor("Connect")
        waitUntilDisconnected()
        assertTrue(app.fake.hasEndedTransfer)
    }

    @Test
    fun `save everything that is missing`() {
        app.library.saved += "DSC1.JPG"
        tap("Connect")
        waitFor("Save remaining 2")
        tap("Not saved")
        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertDoesNotExist()
        tap("Save all 2")
        waitFor("2 photos saved")
        assertEquals(setOf("DSC1.JPG", "DSC2.JPG", "DSC3.JPG"), app.library.saved.toSet())
        screen.onNodeWithText("Everything is saved").assertExists()
    }

    @Test
    fun `nothing can be saved before a photo is selected`() {
        browseAll()

        tapIcon("Select photos")

        screen.onNodeWithText("Select photos to save").assertIsNotEnabled()
    }

    @Test
    fun `select all selects every photo`() {
        browseAll()

        selectAll()

        screen.onNodeWithText("3 selected").assertIsDisplayed()
    }

    @Test
    fun `tapping a selected photo clears it`() {
        browseAll()
        selectAll()

        tapIcon("DSC3.JPG")

        screen.onNodeWithText("Save 2").assertIsDisplayed()
    }

    @Test
    fun `back stops selecting`() {
        browseAll()
        selectAll()

        screen.back()

        screen.onNodeWithText("Save all 3").assertIsDisplayed()
    }

    @Test
    fun `a day's check selects the whole day`() {
        app.fake.fill(FakeCamera.WHOLE_CARD, isSameDay = true)
        browseAll()

        dayCheck.performClick()

        dayCheck.assertIsOn()
        screen.onNodeWithText("3 selected").assertIsDisplayed()
    }

    @Test
    fun `a day's check clears a day that is selected`() {
        app.fake.fill(FakeCamera.WHOLE_CARD, isSameDay = true)
        browseAll()
        selectAll()

        dayCheck.performClick()

        dayCheck.assertIsOff()
        screen.onNodeWithText("0 selected").assertIsDisplayed()
    }

    @Test
    fun `only chosen photos are read out as saving or waiting`() {
        startStuckSaving()

        screen.onNodeWithContentDescription("DSC3.JPG, saving").assertExists()
        screen.onNodeWithContentDescription("DSC1.JPG, waiting").assertExists()
        screen.onNodeWithContentDescription("DSC2.JPG").assertExists()
    }

    @Test
    fun `cancelled photos are no longer read out as waiting`() {
        startStuckSaving()

        tap("Cancel transfer")
        tap("Stop")

        waitFor(hasContentDescription("DSC1.JPG"))
        screen.onNodeWithContentDescription("DSC1.JPG, waiting").assertDoesNotExist()
    }

    @Test
    fun `the save button says that it waits for the other photos`() {
        val mayGoOn = holdOtherPhotos()
        tap("Connect")
        waitFor("Loading photos…")
        screen.onNodeWithText("Loading photos…").assertIsNotEnabled()
        tapIcon("Select photos")
        screen.onNodeWithText("Select photos to save").assertIsNotEnabled()
        tapIcon("DSC1.JPG")
        screen.onNodeWithText("Loading photos…").assertIsNotEnabled()

        mayGoOn.countDown()

        waitFor("Save 1")
        screen.onNodeWithText("Save 1").assertIsEnabled()
        screen.onNodeWithText("Loading photos…").assertDoesNotExist()
    }

    /** Translated texts from libraries replace the app's texts of the same name. */
    @Test
    @Config(qualifiers = "en-rGB")
    fun `the number of selected photos in British English`() {
        browseAll()
        tapIcon("DSC2.JPG")
        screen.onNodeWithText("1 selected").assertIsDisplayed()
    }

    @Test
    fun `changing the filter drops photos that can no longer be seen`() {
        app.library.saved += "DSC3.JPG"
        tap("Connect")
        waitFor("Save remaining 2")
        tapIcon("DSC3.JPG, saved")
        screen.onNodeWithText("1 selected").assertIsDisplayed()
        tap("Not saved")
        screen.onNodeWithText("0 selected").assertIsDisplayed()
    }

    @Test
    fun `closing the result keeps the photos on screen, even if the camera is gone`() {
        browseAll()
        tap("Save all 3")
        waitFor("3 photos saved")
        app.wifi.lose()
        tapIcon("Close")
        screen.waitForIdle()
        screen.onNodeWithContentDescription("DSC3.JPG, saved").assertExists()
    }

    @Test
    fun `cancel asks, then keeps the photos on screen`() {
        getStuck()
        browseAll()
        tap("Save all 3")
        waitFor("Saving 1 of 3")
        tap("Cancel transfer")
        tap("Keep going")
        screen.onNodeWithText("Saving 1 of 3").assertIsDisplayed()
        tap("Cancel transfer")
        tap("Stop")
        waitFor("Save all 3")
        assertEquals(emptyList(), app.library.saved.toList())
    }

    @Test
    fun `back asks if saving has started during the swipe`() {
        getStuck()
        browseAll()
        screen.swipeBack()
        screen.runOnUiThread { model.save(setOf("3")) }
        waitFor("Saving 1 of 1")
        screen.back()
        tap("Keep going")
        screen.onNodeWithText("Saving 1 of 1").assertIsDisplayed()
        screen.onNodeWithText("Connect").assertDoesNotExist()
        assertEquals(Screen.Browse, model.screen.value)
    }

    @Test
    fun `back asks while saving, then leaves the camera`() {
        getStuck()
        browseAll()
        tap("Save all 3")
        waitFor("Saving 1 of 3")
        screen.back()
        tap("Stop")
        waitFor("Connect")
        screen.onNodeWithText("Connected").assertDoesNotExist()
    }

    @Test
    fun `only RAW photos picked offers Browse all`() {
        app.fake.folder(FakeCamera.PICKED, listOf(app.fake.photo("4", "DSC4.ARW", original = null)))
        tap("Connect")
        waitFor("Only RAW photos picked")
        screen.onNodeWithText("Browse all").performScrollTo().performClick()
        waitFor("Save all 3")
    }

    private fun selectAll() {
        tapIcon("Select photos")
        tap("Select all")
    }

    /** Saves DSC3 and DSC1, and hangs at DSC3. */
    private fun startStuckSaving() {
        app.fake.fill(FakeCamera.WHOLE_CARD, isSameDay = true)
        getStuck()
        browseAll()
        tapIcon("DSC3.JPG")
        tapIcon("DSC1.JPG")
        tap("Save 2")
        waitFor(hasContentDescription("DSC3.JPG, saving"))
    }

    /** Makes saving DSC3, the first in line, take until the test ends. */
    private fun getStuck() {
        app.fake.photos["ORG_DSC3.JPG"] = {
            Thread.sleep(STUCK_MS)
            Reply(HTTP_INTERNAL_ERROR)
        }
    }

    /** The camera only lists DSC1 until the result is counted down. */
    private fun holdOtherPhotos(): CountDownLatch {
        val mayGoOn = CountDownLatch(1)
        val listing = app.fake.folders.getValue(FakeCamera.WHOLE_CARD)
        app.fake.folders[FakeCamera.WHOLE_CARD] = { start, count ->
            if (start > 0) mayGoOn.await(HOLD_SECONDS, TimeUnit.SECONDS)
            listing(start, minOf(count, 1))
        }
        return mayGoOn
    }
}
