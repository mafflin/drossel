package app.drossel

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera
import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Leaving the app's fetch screen while a photo is being saved. */
@RunWith(RobolectricTestRunner::class)
@Config(application = LeavingTest.App::class)
class LeavingTest {
    /** The real app, except for the transfer. */
    class App : DrosselApp() {
        val transfer = Transfer()
        override val pickedPhotos get() = transfer.pickedPhotos
    }

    /** Fetches from a fake camera, with a photo that never finishes saving. */
    class Transfer {
        val fake = FakeCamera().apply { folder("PushRoot", listOf(photo("1", "DSC1.JPG"))) }
        val started = CompletableDeferred<Unit>()
        val cleanup = CompletableDeferred<Unit>()
        val closedTooEarly = AtomicInteger()
        val closed = AtomicInteger()

        val pickedPhotos = PickedPhotos(
            wifi = {
                object : CameraLink {
                    override val camera = SonyCamera(address = fake.address, timeout = 1.seconds)
                    override val remote get() = error("Not used here")
                    override val isUp = true
                    override fun close() {
                        closed.incrementAndGet()
                        if (!cleanup.isCompleted) closedTooEarly.incrementAndGet()
                    }
                }
            },
            library = object : PhotoLibrary {
                override suspend fun isSaved(camera: SavedCamera, photo: Photo) = false
                override suspend fun save(
                    camera: SavedCamera,
                    photo: Photo,
                    file: PhotoFile,
                    write: suspend (open: () -> OutputStream) -> Unit,
                ): Nothing = try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { cleanup.await() }
                }
            },
        )
    }

    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val camera = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")
    private val transfer get() = (screen.activity.application as App).transfer

    // Android's default factory keeps the app of the first test that used it.
    private val model by lazy {
        val factory = ViewModelProvider.AndroidViewModelFactory(screen.activity.application)
        ViewModelProvider(screen.activity, factory)["test", AppViewModel::class.java]
    }

    @Before
    fun startSaving() {
        screen.runOnUiThread {
            screen.activity.setContent { DrosselRoot(model) }
            model.getPicked(camera)
        }
        // The screen says "Saving" slightly earlier, when there's nothing to clean up yet.
        waitFor { transfer.started.isCompleted }
        screen.onNodeWithText("Saving 1 of 1").assertIsDisplayed()
    }

    @After
    fun close() {
        transfer.cleanup.complete(Unit)
        transfer.fake.close()
    }

    private fun back() = screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }

    private fun waitUntilHome() = waitFor { model.fetch.value == null }

    /** Replies arrive on the simulated main thread, which only runs when told to. */
    private fun waitFor(condition: () -> Boolean) = screen.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    @Test
    fun `back asks first, and keeps going if it was an accident`() {
        back()
        screen.onNodeWithText("Stop the transfer?").assertIsDisplayed()
        screen.onNodeWithText("Keep going").performClick()
        screen.onNodeWithText("Stop the transfer?").assertDoesNotExist()
        assertEquals(true, assertNotNull(model.fetch.value).isRunning)
        assertEquals(0, transfer.closed.get())
    }

    @Test
    fun `the arrow asks too, and Stop leaves`() {
        transfer.cleanup.complete(Unit)
        screen.onNodeWithContentDescription("Back").performClick()
        screen.onNodeWithText("Stop").performClick()
        waitUntilHome()
        assertEquals(1, transfer.closed.get())
    }

    @Test
    fun `Cancel asks too, and Stop leaves`() {
        transfer.cleanup.complete(Unit)
        screen.onNodeWithText("Cancel").performClick()
        screen.onNodeWithText("Stop the transfer?").assertIsDisplayed()
        assertEquals(true, assertNotNull(model.fetch.value).isRunning)
        assertEquals(0, transfer.closed.get())
        screen.onNodeWithText("Stop").performClick()
        waitUntilHome()
        assertEquals(1, transfer.closed.get())
    }

    @Test
    fun `leaving twice still waits for the transfer to stop`() {
        screen.runOnUiThread {
            model.leaveCamera()
            model.leaveCamera()
        }
        screen.waitForIdle()
        assertEquals(0, transfer.closed.get(), "Must not disconnect while a photo is being cleaned up")
        transfer.cleanup.complete(Unit)
        waitUntilHome()
        assertEquals(0, transfer.closedTooEarly.get())
        assertNull(model.fetch.value)
    }
}
