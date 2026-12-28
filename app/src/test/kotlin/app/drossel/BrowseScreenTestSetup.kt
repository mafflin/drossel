package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.SonyCamera
import java.net.HttpURLConnection.HTTP_OK
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = BrowseScreenTestSetup.App::class)
abstract class BrowseScreenTestSetup {
    class App : DrosselApp() {
        val fake = FakeCamera()
        public override val wifi =
            FakeWifi({ SonyCamera(address = fake.address, timeout = 5.seconds) })
        public override val library = MemoryLibrary()
    }

    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    protected val app
        get() = screen.activity.application as App

    protected val model by lazy { screen.newViewModel() }

    @Before
    fun start() {
        app.cameras.forgetAll()
        app.fake.describeA5100()
        app.fake.folder(
            FakeCamera.WHOLE_CARD,
            (1..3).map { number ->
                app.fake.photo("$number", "DSC$number.JPG", date = "2020-01-0${number}T12:00:00")
            },
        )
        for (number in 1..3) app.fake.photos["ORG_DSC$number.JPG"] = {
            Reply(HTTP_OK, ByteArray(PHOTO_BYTES))
        }
        screen.runOnUiThread {
            app.cameras.save(SavedCamera(A5100_SSID, PASSWORD))
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        app.fake.close()
    }

    protected fun waitFor(what: SemanticsMatcher) = screen.waitFor {
        screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    }

    /** The question has the same title as its button. */
    protected fun confirmDisconnect() =
        screen.onNode(hasText("Disconnect") and hasClickAction()).performClick()

    /** Until the camera has answered and the app has left its Wi-Fi. */
    protected fun waitUntilDisconnected() = screen.waitFor { app.browsePhotos.state.value == null }

    protected fun waitFor(text: String) = waitFor(hasText(text))

    protected fun tap(text: String) = screen.onNodeWithText(text).performClick()

    protected fun tapIcon(name: String) = screen.onNodeWithContentDescription(name).performClick()

    protected fun browseAll() {
        tap("Connect")
        waitFor("Save all 3")
    }
}
