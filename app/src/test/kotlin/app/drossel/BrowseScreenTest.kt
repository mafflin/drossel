package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.SonyCamera
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Browse all, from the list of cameras to saved photos, with a fake camera and storage. */
@RunWith(RobolectricTestRunner::class)
@Config(application = BrowseScreenTest.App::class)
class BrowseScreenTest {
    class App : DrosselApp() {
        val fake = FakeCamera()
        public override val wifi =
            FakeWifi({ SonyCamera(address = fake.address, timeout = 5.seconds) })
        public override val library = MemoryLibrary()
    }

    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app
        get() = screen.activity.application as App

    private val model by lazy { screen.newViewModel() }

    @Before
    fun start() {
        for (camera in app.cameras.cameras.value) app.cameras.forget(camera.ssid)
        app.fake.folder(
            "PhotoRoot",
            (1..3).map { app.fake.photo("$it", "DSC$it.JPG", date = "2020-01-0${it}T12:00:00") },
        )
        for (i in 1..3) app.fake.photos["ORG_DSC$i.JPG"] = { Reply(200, ByteArray(1000)) }
        screen.runOnUiThread {
            app.cameras.save(SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678"))
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        app.fake.close()
    }

    private fun waitFor(what: SemanticsMatcher) = screen.waitFor {
        screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    }

    /** Until the camera has answered and the app has left its Wi-Fi. */
    /** The question has the same title as its button. */
    private fun confirmDisconnect() =
        screen.onNode(hasText("Disconnect") and hasClickAction()).performClick()

    private fun waitUntilDisconnected() = screen.waitFor { app.browsePhotos.state.value == null }

    private fun waitFor(text: String) = waitFor(hasText(text))

    private fun tap(text: String) = screen.onNodeWithText(text).performClick()

    private fun tapIcon(name: String) = screen.onNodeWithContentDescription(name).performClick()

    private fun browseAll() {
        tapIcon("Browse all")
        waitFor("Save all 3")
    }

    /** Makes saving DSC3, the first in line, take until the test ends. */
    private fun getStuck() {
        app.fake.photos["ORG_DSC3.JPG"] = {
            Thread.sleep(8_000)
            Reply(500)
        }
    }

    @Test
    fun `card with only RAW photos`() {
        app.fake.folder("PhotoRoot", listOf(app.fake.photo("1", "DSC1.ARW", original = null)))
        tapIcon("Browse all")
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
        waitFor("Get picked photos")
        waitUntilDisconnected()
        assertTrue(app.fake.soapActions.any { "X_TransferEnd" in it })
    }

    @Test
    fun `renaming a connected camera also renames its open photos`() {
        browseAll()
        screen.runOnUiThread { model.open(Screen.Home) }
        tapIcon("More options for Sony a5100")
        tap("Rename")
        screen.onNode(hasSetTextAction()).performTextReplacement("Holiday")
        tap("Save")
        tapIcon("Browse all")
        waitFor("Save all 3")
        screen.onNodeWithText("Holiday").assertIsDisplayed()
        assertEquals(1, app.wifi.links.size, "Connected again")
    }

    @Test
    fun `save everything that is missing`() {
        app.library.saved += "DSC1.JPG"
        tapIcon("Browse all")
        waitFor("Save remaining 2")
        tap("Not saved")
        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertDoesNotExist()
        tap("Save all 2")
        waitFor("2 photos saved")
        assertEquals(setOf("DSC1.JPG", "DSC2.JPG", "DSC3.JPG"), app.library.saved.toSet())
        screen.onNodeWithText("Everything is saved").assertExists()
    }

    @Test
    fun selecting() {
        browseAll()
        tapIcon("Select photos")
        screen.onNodeWithText("Select photos to save").assertIsNotEnabled()
        tap("Select all")
        screen.onNodeWithText("3 selected").assertIsDisplayed()
        tapIcon("DSC3.JPG")
        screen.onNodeWithText("Save 2").assertIsDisplayed()
        screen.back()
        screen.onNodeWithText("Save all 3").assertIsDisplayed()
    }

    /** Libraries bring translated texts, which replace ours if they have the same name. */
    @Test
    @Config(qualifiers = "en-rGB")
    fun `the number of selected photos in British English`() {
        browseAll()
        tapIcon("DSC2.JPG")
        screen.onNodeWithText("1 selected").assertIsDisplayed()
    }

    @Test
    fun `going home stays connected`() {
        browseAll()
        screen.back()
        waitFor("Connected")
        browseAll()
        assertEquals(1, app.wifi.joins)
        screen.back()
        waitFor("Connected")
        app.wifi.lose()
        screen.waitForIdle()
        screen.onNodeWithText("Connected").assertDoesNotExist()
    }

    @Test
    fun `disconnect from the camera on its card`() {
        screen.runOnUiThread { app.cameras.save(SavedCamera("DIRECT-xxE1:ILCE-6400", "12345678")) }
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
        screen.runOnUiThread {
            model.browseAll(app.cameras.cameras.value.first { "5100" in it.ssid })
        }
        waitFor("Save all 3")
        screen.back()
        waitFor("Connected")

        // Fails if the other camera's card has one too.
        tapIcon("Disconnect")
        tap("Cancel")
        screen.onNodeWithText("Connected").assertIsDisplayed()
        assertTrue(app.fake.soapActions.none { "X_TransferEnd" in it })

        tapIcon("Disconnect")
        confirmDisconnect()
        waitUntilDisconnected()
        screen.onNodeWithText("Connected").assertDoesNotExist()
        assertTrue(app.fake.soapActions.any { "X_TransferEnd" in it })
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
    }

    @Test
    fun `a camera that disconnects slowly doesn't get in the way`() {
        val mayEnd = CountDownLatch(1)
        app.fake.beforeEnd = { mayEnd.await() }
        browseAll()
        screen.back()
        waitFor("Connected")
        tapIcon("Disconnect")
        confirmDisconnect()
        waitFor("Disconnecting…")
        screen.onNodeWithText("Connected").assertDoesNotExist()
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
        screen.onNodeWithText("Get picked photos").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Browse all").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Remote control").assertIsNotEnabled()

        tapIcon("Add camera")
        mayEnd.countDown()
        waitUntilDisconnected()
        screen.waitForIdle()
        assertEquals(Screen.Details(null), model.screen.value)

        screen.runOnUiThread { model.open(Screen.Home) }
        screen.onNodeWithText("Disconnecting…").assertDoesNotExist()
        screen.onNodeWithText("Get picked photos").assertIsEnabled()
    }

    @Test
    fun `losing the camera closes the question about disconnecting`() {
        browseAll()
        screen.back()
        waitFor("Connected")
        tapIcon("Disconnect")
        screen
            .onNodeWithText("This closes Send to Smartphone", substring = true)
            .assertIsDisplayed()
        app.wifi.lose()
        screen.waitForIdle()
        screen
            .onNodeWithText("This closes Send to Smartphone", substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun `changing the filter drops photos that can no longer be seen`() {
        app.library.saved += "DSC3.JPG"
        tapIcon("Browse all")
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
    fun `swiping back goes home and stays connected`() {
        browseAll()
        screen.swipeBack()
        screen.onNodeWithText("Get picked photos").assertExists()
        assertEquals(Screen.Browse, model.screen.value)
        screen.back()
        waitFor("Connected")
        assertEquals(Screen.Home, model.screen.value)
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
        screen.onNodeWithText("Get picked photos").assertDoesNotExist()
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
        waitFor("Get picked photos")
        screen.onNodeWithText("Connected").assertDoesNotExist()
    }

    @Test
    fun `nothing picked offers Browse all`() {
        tap("Get picked photos")
        waitFor("No photos picked on the camera")
        screen.onNodeWithText("Browse all").performScrollTo().performClick()
        waitFor("Save all 3")
    }
}
