package app.drossel

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Browse all, from the list of cameras to saved photos, with a fake camera and storage. */
@RunWith(RobolectricTestRunner::class)
@Config(application = BrowseScreenTest.App::class)
class BrowseScreenTest {
    class App : DrosselApp() {
        val fake = FakeCamera()
        val saved = CopyOnWriteArrayList<String>()
        var joins = 0
        val links = mutableListOf<CameraLink>()
        private val wifi = CameraWifi {
            joins++
            object : CameraLink {
                override val camera = SonyCamera(address = fake.address, timeout = 5.seconds)
                override val remote get() = error("Not used here")
                override var isUp = true
                private var lost = {}
                override fun onLost(action: () -> Unit) {
                    lost = action
                }
                override fun close() {
                    isUp = false
                    lost()
                }
            }.also { links += it }
        }
        private val library = object : PhotoLibrary {
            override suspend fun isSaved(camera: SavedCamera, photo: Photo) = photo.name in saved
            override suspend fun save(
                camera: SavedCamera,
                photo: Photo,
                file: PhotoFile,
                write: suspend (open: () -> OutputStream) -> Unit,
            ) {
                write { ByteArrayOutputStream() }
                saved += photo.name
            }
        }
        override val pickedPhotos by lazy { PickedPhotos(wifi, library) }
        override val browsePhotos by lazy { BrowsePhotos(wifi, library) }
    }

    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as App

    // Android's default factory keeps the app of the first test that used it.
    private val model by lazy {
        val factory = ViewModelProvider.AndroidViewModelFactory(screen.activity.application)
        ViewModelProvider(screen.activity, factory)["test", AppViewModel::class.java]
    }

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

    private fun back() = screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }

    /** Replies arrive on the simulated main thread, which only runs when told to. */
    private fun waitFor(what: SemanticsMatcher) = screen.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    }

    /** Until the camera has answered and the app has left its Wi-Fi. */
    private fun waitUntilFinished() = screen.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        app.browsePhotos.state.value == null
    }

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
    fun `choose a photo, save it, and finish on the camera`() {
        browseAll()
        tapIcon("DSC2.JPG")
        screen.onNodeWithText("1 selected").assertIsDisplayed()
        tap("Save 1")
        waitFor("1 photo saved")
        assertEquals(listOf("DSC2.JPG"), app.saved.toList())
        screen.onNodeWithContentDescription("DSC2.JPG, saved").assertExists()
        tap("Close")
        screen.onNodeWithText("Save remaining 2").assertIsDisplayed()
        tapIcon("Finish on camera")
        tap("Finish")
        waitFor("Get picked photos")
        waitUntilFinished()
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
        assertEquals(1, app.links.size, "Connected again")
    }

    @Test
    fun `save everything that is missing`() {
        app.saved += "DSC1.JPG"
        tapIcon("Browse all")
        waitFor("Save remaining 2")
        tap("Not saved")
        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertDoesNotExist()
        tap("Save all 2")
        waitFor("2 photos saved")
        assertEquals(setOf("DSC1.JPG", "DSC2.JPG", "DSC3.JPG"), app.saved.toSet())
        screen.onNodeWithText("Everything is saved").assertExists()
    }

    @Test
    fun `selecting`() {
        browseAll()
        tapIcon("Select photos")
        screen.onNodeWithText("Select photos to save").assertIsNotEnabled()
        tap("Select all")
        screen.onNodeWithText("3 selected").assertIsDisplayed()
        tapIcon("DSC3.JPG")
        screen.onNodeWithText("Save 2").assertIsDisplayed()
        back()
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
        back()
        waitFor("Connected")
        browseAll()
        assertEquals(1, app.joins)
        back()
        waitFor("Connected")
        app.links.last().close()
        screen.waitForIdle()
        screen.onNodeWithText("Connected").assertDoesNotExist()
    }

    @Test
    fun `finish on the camera from its card`() {
        screen.runOnUiThread { app.cameras.save(SavedCamera("DIRECT-xxE1:ILCE-6400", "12345678")) }
        screen.onNodeWithContentDescription("Finish on camera").assertDoesNotExist()
        screen.runOnUiThread { model.browseAll(app.cameras.cameras.value.first { "5100" in it.ssid }) }
        waitFor("Save all 3")
        back()
        waitFor("Connected")

        // Fails if the other camera's card has one too.
        tapIcon("Finish on camera")
        tap("Cancel")
        screen.onNodeWithText("Connected").assertIsDisplayed()
        assertTrue(app.fake.soapActions.none { "X_TransferEnd" in it })

        tapIcon("Finish on camera")
        tap("Finish")
        waitUntilFinished()
        screen.onNodeWithText("Connected").assertDoesNotExist()
        assertTrue(app.fake.soapActions.any { "X_TransferEnd" in it })
        screen.onNodeWithContentDescription("Finish on camera").assertDoesNotExist()
    }

    @Test
    fun `a camera that finishes slowly doesn't get in the way`() {
        val mayEnd = CountDownLatch(1)
        app.fake.beforeEnd = { mayEnd.await() }
        browseAll()
        back()
        waitFor("Connected")
        tapIcon("Finish on camera")
        tap("Finish")
        waitFor("Finishing…")
        screen.onNodeWithText("Connected").assertDoesNotExist()
        screen.onNodeWithContentDescription("Finish on camera").assertDoesNotExist()
        screen.onNodeWithText("Get picked photos").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Browse all").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Remote control").assertIsNotEnabled()

        tap("Add camera")
        mayEnd.countDown()
        waitUntilFinished()
        screen.waitForIdle()
        assertEquals(Screen.Details(null), model.screen.value)

        screen.runOnUiThread { model.open(Screen.Home) }
        screen.onNodeWithText("Finishing…").assertDoesNotExist()
        screen.onNodeWithText("Get picked photos").assertIsEnabled()
    }

    @Test
    fun `losing the camera closes the question about finishing`() {
        browseAll()
        back()
        waitFor("Connected")
        tapIcon("Finish on camera")
        screen.onNodeWithText("Finish on camera?").assertIsDisplayed()
        app.links.last().close()
        screen.waitForIdle()
        screen.onNodeWithText("Finish on camera?").assertDoesNotExist()
    }

    @Test
    fun `changing the filter drops photos that can no longer be seen`() {
        app.saved += "DSC3.JPG"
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
        app.links.last().close()
        tap("Close")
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
        assertEquals(emptyList(), app.saved.toList())
    }

    @Test
    fun `back asks while saving, then leaves the camera`() {
        getStuck()
        browseAll()
        tap("Save all 3")
        waitFor("Saving 1 of 3")
        back()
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
