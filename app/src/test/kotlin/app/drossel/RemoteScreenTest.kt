package app.drossel

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import app.drossel.ui.DrosselRoot
import app.drossel.ui.text
import drossel.camera.ExposureCompensation
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyRemote
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The remote control, from the list of cameras to photos, with a fake camera. */
@RunWith(RobolectricTestRunner::class)
@Config(application = RemoteScreenTest.App::class)
class RemoteScreenTest {
    class App : DrosselApp() {
        lateinit var fake: FakeRemote
        var lose = {}
        private val wifi = CameraWifi {
            object : CameraLink {
                override val camera get() = error("Not used here")
                override val remote = SonyRemote(
                    descriptions = fake.descriptions,
                    timeout = 5.seconds,
                    retryDelay = 10.milliseconds,
                )
                override var isUp = true
                override fun onLost(action: () -> Unit) {
                    lose = {
                        isUp = false
                        action()
                    }
                }
                override fun close() {
                    isUp = false
                }
            }
        }
        override val remoteControl by lazy {
            RemoteControl(wifi, patience = 5.seconds, retryDelay = 10.milliseconds, statusDelay = 50.milliseconds)
        }
    }

    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as App
    private val fake get() = app.fake

    // Android's default factory keeps the app of the first test that used it.
    private val model by lazy {
        val factory = ViewModelProvider.AndroidViewModelFactory(screen.activity.application)
        ViewModelProvider(screen.activity, factory)["test", AppViewModel::class.java]
    }

    private fun start(kind: Model) {
        for (camera in app.cameras.cameras.value) app.cameras.forget(camera.ssid)
        app.fake = FakeRemote(kind)
        screen.runOnUiThread {
            val code = if (kind == Model.A5100) "ILCE-5100" else "ILCE-6400"
            app.cameras.save(SavedCamera("DIRECT-xxE0:$code", "12345678"))
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    private fun startLive(kind: Model) {
        start(kind)
        screen.onNodeWithContentDescription("Remote control").performClick()
        waitFor(hasContentDescription("Live view"))
    }

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        fake.close()
    }

    private fun back() = screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }

    /** Replies arrive on the simulated main thread, which only runs when told to. */
    private fun waitUntil(condition: () -> Boolean) = screen.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun waitFor(what: SemanticsMatcher) = waitUntil { screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }
    private fun waitFor(text: String) = waitFor(hasText(text, substring = true))
    private fun waitForCall(method: String) = waitUntil { method in fake.calls }

    private val shutter get() = screen.onNodeWithContentDescription("Take a photo")

    @Test
    fun `tap to take a photo`() {
        startLive(Model.A5100)
        waitFor("Tap to focus and shoot")
        shutter.performClick()
        waitFor("Photo taken")
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
        waitUntil { screen.onAllNodes(hasText("Photo taken")).fetchSemanticsNodes().isEmpty() }
        shutter.assertIsEnabled()

        back()
        waitFor("Get picked photos")
        assertNull(model.remote.value)
    }

    @Test
    fun `hold to focus and release to shoot`() {
        startLive(Model.A6400)
        waitFor("Tap to shoot, hold to focus")
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(500)
        waitFor("Release to shoot")
        waitForCall("actHalfPressShutter")
        assertFalse("actTakePicture" in fake.calls)
        shutter.performTouchInput { up() }
        waitForCall("actTakePicture")
        waitForCall("cancelHalfPressShutter")
    }

    @Test
    fun `slide off the shutter to cancel`() {
        startLive(Model.A6400)
        waitFor("Tap to shoot, hold to focus")
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(500)
        waitFor("Release to shoot")
        shutter.performTouchInput { moveBy(Offset(0f, -300f)) }
        waitFor("Release to cancel")
        shutter.performTouchInput { up() }
        waitForCall("cancelHalfPressShutter")
        assertFalse("actTakePicture" in fake.calls)
    }

    @Test
    fun `a camera that can't focus separately doesn't get asked to`() {
        startLive(Model.A5100)
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(1_000)
        shutter.performTouchInput { up() }
        waitForCall("actTakePicture")
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `change the self-timer and the exposure`() {
        startLive(Model.A6400)
        waitFor(hasContentDescription("Self-timer"))
        screen.onNodeWithContentDescription("Self-timer").performClick()
        screen.onNodeWithText("5 s").performClick()
        waitUntil { fake.requests.any { "setSelfTimer" in it && "[5]" in it } }

        screen.onAllNodes(hasContentDescription("Exposure compensation"))[0].performClick()
        screen.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { set -> check(set(-4f)) }
        waitUntil { fake.requests.any { "setExposureCompensation" in it && "[-4]" in it } }
        screen.onNodeWithText("Reset").performClick()
        waitUntil { fake.requests.any { "setExposureCompensation" in it && "[0]" in it } }

        back() // Only closes the slider.
        waitUntil { screen.onAllNodes(hasText("Reset")).fetchSemanticsNodes().isEmpty() }
        shutter.assertIsEnabled()
    }

    @Test
    fun `continuous shooting blocks the shutter`() {
        startLive(Model.A6400)
        fake.status = fake.status.replace("\"actTakePicture\"", "\"startContShooting\"")
        waitFor("The camera is set to continuous shooting")
        shutter.assertIsNotEnabled()
    }

    @Test
    fun `connect again after losing the camera`() {
        startLive(Model.A6400)
        screen.runOnUiThread { app.lose() }
        waitFor("Camera disconnected")
        screen.onNodeWithText("Connect again").performClick()
        waitUntil { model.remote.value?.canShoot == true }
        waitFor(hasContentDescription("Take a photo"))
    }

    private fun takePhotoAndCompare(): Pair<Rect, Rect> {
        startLive(Model.A6400)
        shutter.performClick()
        waitFor("Photo taken")
        val message = screen.onNodeWithText("Photo taken").fetchSemanticsNode().boundsInRoot
        return message to screen.onNodeWithContentDescription("Live view").fetchSemanticsNode().boundsInRoot
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `messages don't cover the picture`() {
        val (message, picture) = takePhotoAndCompare()
        assertTrue(message.height > 0 && message.bottom <= picture.top, "$message $picture")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `messages are on the picture if there's no room above it`() {
        val (message, picture) = takePhotoAndCompare()
        assertTrue(message.height > 0 && message.top >= picture.top && message.bottom < picture.bottom, "$message $picture")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `everything fits in landscape`() {
        startLive(Model.A6400)
        for (name in listOf("Leave", "Self-timer", "Exposure compensation", "Take a photo", "Live view")) {
            screen.onNodeWithContentDescription(name).assertIsDisplayed()
        }
        waitFor("Tap to shoot, hold to focus")
        screen.onNodeWithText("Tap to shoot, hold to focus").assertIsDisplayed()
        screen.runOnUiThread { app.lose() }
        waitFor("Connect again")
        screen.onNodeWithText("Connect again").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land", fontScale = 2f)
    fun `large text in landscape can be scrolled to`() {
        startLive(Model.A6400)
        for (name in listOf("Self-timer", "Exposure compensation", "Take a photo")) {
            screen.onNodeWithContentDescription(name).performScrollTo().assertIsFullyVisible()
        }
        screen.runOnUiThread { app.lose() }
        waitFor("Connect again")
        screen.onNodeWithText("Connect again").performScrollTo().assertIsFullyVisible()
    }

    /** Unlike assertIsDisplayed, which is happy with a part. */
    private fun SemanticsNodeInteraction.assertIsFullyVisible() {
        val node = fetchSemanticsNode()
        assertEquals(node.size.height.toFloat(), node.boundsInRoot.height, 1f)
        assertEquals(node.size.width.toFloat(), node.boundsInRoot.width, 1f)
        assertTrue(node.size.height > 0)
    }

    @Test
    fun `the slider closes when the camera no longer has the setting`() {
        startLive(Model.A6400)
        waitFor(hasContentDescription("Exposure compensation"))
        screen.onNodeWithContentDescription("Exposure compensation").performClick()
        waitFor("Reset")
        fake.status = fake.status.replace(Regex("\"stepIndexOfExposureCompensation\":\\s*1"), "\"stepIndexOfExposureCompensation\":0")
        waitUntil { screen.onAllNodes(hasText("Reset")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `reopening the app before the old screen has closed shows the live view`() {
        startLive(Model.A6400)
        screen.runOnUiThread { assertEquals(Screen.Remote, AppViewModel(app).screen.value) }
    }

    @Test
    fun `names the menu to open if the camera is in another mode`() {
        start(Model.A5100)
        fake.description = null
        screen.onNodeWithContentDescription("Remote control").performClick()
        waitFor("The camera is in another mode")
        waitFor("Smart Remote Embedded")
    }

    @Test
    fun `leaving lets go of the focus`() {
        startLive(Model.A6400)
        waitFor("Tap to shoot, hold to focus")
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(500)
        waitForCall("actHalfPressShutter")
        back()
        waitFor("Get picked photos")
        assertTrue("cancelHalfPressShutter" in fake.calls)
    }

    @Test
    fun `the help says how to open the remote control on this camera`() {
        start(Model.A5100)
        screen.onNodeWithContentDescription("Help").performClick()
        waitFor("then tap Remote control.")
        waitFor("Smart Remote Embedded")
        assertTrue(screen.onAllNodes(hasText("Ctrl w/ Smartphone", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `exposure is written like on the camera`() {
        start(Model.A6400)
        val thirds = listOf(-4 to "−1⅓", -3 to "−1", -1 to "−⅓", 0 to "0", 2 to "+⅔", 15 to "+5")
        for ((step, text) in thirds) assertEquals(text, ExposureCompensation(step, -15..15, 3).text())
        assertEquals("+1½", ExposureCompensation(3, -6..6, 2).text())
    }
}
