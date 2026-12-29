package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyCamera
import drossel.camera.SonyRemote
import java.net.HttpURLConnection.HTTP_OK
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A camera whose mode can change. At first, it shows its whole card with one photo. */
@RunWith(RobolectricTestRunner::class)
@Config(application = ConnectTestSetup.App::class)
abstract class ConnectTestSetup {
    class App : DrosselApp() {
        val photos = FakeCamera()
        val remote = FakeRemote(Model.A5100)
        public override val wifi =
            FakeWifi(
                { SonyCamera(address = photos.address, timeout = 1.seconds) },
                { SonyRemote(descriptions = remote.descriptions) },
            )
        public override val library = MemoryLibrary()
    }

    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    protected val app
        get() = screen.activity.application as App

    protected val model by lazy { screen.newViewModel() }

    @Before
    fun start() {
        app.cameras.forgetAll()
        app.photos.describeA5100()
        fillFolder(FakeCamera.WHOLE_CARD, "DSC1.JPG")
        screen.runOnUiThread {
            app.cameras.save(SavedCamera(A5100_SSID, PASSWORD))
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        app.photos.close()
        app.remote.close()
    }

    protected fun pickOnCamera(vararg names: String) = fillFolder(FakeCamera.PICKED, *names)

    protected fun openRemoteOnCamera() = app.photos.stopAnswering()

    /** Holds up the list of picked photos until the result is counted down. */
    protected fun holdPickedPhotos() = holdFolder(FakeCamera.PICKED)

    /** Holds up the list of the whole card until the result is counted down. */
    protected fun holdWholeCard() = holdFolder(FakeCamera.WHOLE_CARD)

    private fun holdFolder(folder: String): CountDownLatch {
        val mayGoOn = CountDownLatch(1)
        val answer = app.photos.folders.getValue(folder)
        app.photos.folders[folder] = { start, count ->
            mayGoOn.await(HOLD_SECONDS, TimeUnit.SECONDS)
            answer(start, count)
        }
        return mayGoOn
    }

    /** Holds up finding the remote control until the result is counted down. */
    protected fun holdRemote(): CountDownLatch {
        val mayGoOn = CountDownLatch(1)
        app.remote.beforeDescription = { mayGoOn.await(HOLD_SECONDS, TimeUnit.SECONDS) }
        return mayGoOn
    }

    protected fun waitFor(text: String) = screen.waitFor {
        screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun waitForLiveView() = screen.waitFor {
        screen.onAllNodes(hasContentDescription("Live view")).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun tap(text: String) = screen.onNodeWithText(text).performClick()

    private fun fillFolder(folder: String, vararg names: String) {
        app.photos.folder(folder, names.map { name -> app.photos.photo(name, name) })
        for (name in names) app.photos.photos["ORG_$name"] = {
            Reply(HTTP_OK, ByteArray(PHOTO_BYTES))
        }
    }

    protected companion object {
        /** So that a failed test ends. */
        private const val HOLD_SECONDS = 10L
    }
}
