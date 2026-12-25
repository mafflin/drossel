package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The remote control, from the list of cameras to photos, with a fake camera. */
@RunWith(RobolectricTestRunner::class)
@Config(application = RemoteScreenTest.App::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Otherwise text is much taller than on a phone.
class RemoteScreenTest {
    class App : DrosselApp() {
        lateinit var fake: FakeRemote
        public override val wifi =
            FakeWifi(
                remote = {
                    SonyRemote(
                        descriptions = fake.descriptions,
                        timeout = 5.seconds,
                        retryDelay = 10.milliseconds,
                    )
                }
            )
        override val remoteControl by lazy {
            RemoteControl(
                wifi,
                patience = 5.seconds,
                retryDelay = 10.milliseconds,
                statusDelay = 50.milliseconds,
            )
        }
    }

    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app
        get() = screen.activity.application as App

    private val fake
        get() = app.fake

    private val model by lazy { screen.newViewModel() }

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

    private fun waitFor(what: SemanticsMatcher) = screen.waitFor {
        screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitFor(text: String) = waitFor(hasText(text, substring = true))

    private fun waitForCall(method: String) = screen.waitFor { method in fake.calls }

    private val shutter
        get() = screen.onNodeWithContentDescription("Take a photo")

    @Test
    fun `tap to take a photo`() {
        startLive(Model.A5100)
        waitFor("Tap to focus and shoot")
        shutter.performClick()
        waitFor("Photo taken")
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
        screen.waitFor { screen.onAllNodes(hasText("Photo taken")).fetchSemanticsNodes().isEmpty() }
        shutter.assertIsEnabled()

        screen.back()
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
        tapValue("Self-timer")
        turnTo(2) // Of 0, 2, 5 and 10 seconds.
        waitForSetting("setSelfTimer", "5")

        tapValue("Exposure compensation")
        turnTo(11) // From −15 on.
        waitForSetting("setExposureCompensation", "-4")
        repeat(2) { tapValue("Exposure compensation") }
        waitForSetting("setExposureCompensation", "0")

        screen.back() // Only closes the dial.
        waitUntilClosed()
        shutter.assertIsEnabled()
    }

    private val dial
        get() = screen.onNode(isDial)

    private val isDial = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    /** The dial has the same name, but can't be clicked. */
    private fun value(name: String) = hasContentDescription(name) and hasClickAction()

    private fun tapValue(name: String) {
        waitFor(value(name))
        screen.onNode(value(name)).performClick()
    }

    private fun turnTo(index: Int) {
        dial.performSemanticsAction(SemanticsActions.SetProgress) { set ->
            check(set(index.toFloat()))
        }
    }

    private fun waitForSetting(method: String, value: String) = screen.waitFor {
        fake.requests.any { "\"$method\"" in it && "[$value]" in it }
    }

    private fun waitUntilClosed() = screen.waitFor {
        screen.onAllNodes(isDial).fetchSemanticsNodes().isEmpty()
    }

    @Test
    fun `change aperture, shutter speed and ISO`() {
        startLive(Model.A6400)
        tapValue("Aperture")
        turnTo(2)
        waitForSetting("setFNumber", "\"5.6\"")
        tapValue("Shutter")
        turnTo(35)
        waitForSetting("setShutterSpeed", "\"1/100\"")
        tapValue("ISO")
        turnTo(3)
        waitForSetting("setIsoSpeedRate", "\"160\"")
        turnTo(0)
        waitForSetting("setIsoSpeedRate", "\"AUTO\"")
        tapValue("ISO")
        waitUntilClosed()
    }

    @Test
    fun `swiping sends only the value where the dial stops`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performTouchInput { swipeLeft() }
        waitForCall("setShutterSpeed")
        screen.waitForIdle()
        assertEquals(1, fake.calls.count { it == "setShutterSpeed" })
        val chosen = model.remote.value?.status?.run { shutterSpeedChoices.indexOf(shutterSpeed) }
        assertTrue(chosen != null && chosen > 34, "$chosen") // It was on 1/80.
    }

    @Test
    fun `the shutter button takes the value that the dial is passing`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-20f, 0f)) }
        }
        screen.waitForIdle()
        assertFalse("setShutterSpeed" in fake.calls)
        shutter.performSemanticsAction(SemanticsActions.OnClick)
        waitForCall("actTakePicture")
        assertTrue(
            fake.calls.indexOf("setShutterSpeed") in 0..<fake.calls.indexOf("actTakePicture")
        )
    }

    @Test
    fun `the dial stays open while the shutter is held and after the photo`() {
        startLive(Model.A6400)
        tapValue("ISO")
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(500)
        waitForCall("actHalfPressShutter")
        screen.waitFor {
            fake.calls.lastIndexOf("getEvent") > fake.calls.indexOf("actHalfPressShutter") + 1
        }
        screen.waitForIdle()
        dial.assertIsNotEnabled()
        screen.onNodeWithContentDescription("Self-timer").assertIsDisplayed()
        shutter.performTouchInput { up() }
        waitForCall("cancelHalfPressShutter")
        waitFor("Photo taken")
        dial.assertIsEnabled()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `a mouse wheel turns the dial too`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performMouseInput {
            moveTo(center)
            scroll(3f, ScrollWheel.Horizontal)
        }
        waitForCall("setShutterSpeed")
    }

    @Test
    fun `ISO is only text if there's nothing but Auto`() {
        startLive(Model.A6400)
        waitFor(value("ISO"))
        fake.status =
            fake.status.replace(
                Regex("\"isoSpeedRateCandidates\":\\s*\\[[^]]*]"),
                "\"isoSpeedRateCandidates\":[\"AUTO\"]",
            )
        screen.waitFor { screen.onAllNodes(value("ISO")).fetchSemanticsNodes().isEmpty() }
        screen.onNodeWithText("Auto").assertIsDisplayed()
    }

    @Test
    fun `other values during a drag end it`() {
        startLive(Model.A6400)
        tapValue("Aperture")
        dial.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-20f, 0f)) }
        }
        fake.status =
            fake.status
                .replace("\"4.5\",\"5.0\",\"5.6\",", "")
                .replace("\"currentFNumber\":\"4.5\"", "\"currentFNumber\":\"6.3\"")
        screen.waitFor { model.remote.value?.status?.aperture == "6.3" }
        screen.waitForIdle()
        dial.performTouchInput { up() }
        screen.waitForIdle()
        assertFalse("setFNumber" in fake.calls)
        dial.assert(hasStateDescription("f/6.3"))
    }

    @Test
    fun `a declined value goes back to the camera's`() {
        startLive(Model.A6400)
        fake.answers["setExposureCompensation"] = { """{"id":1,"error":[40000,"Not available"]}""" }
        tapValue("Exposure compensation")
        turnTo(11)
        waitForSetting("setExposureCompensation", "-4")
        waitFor(isDial and hasStateDescription("0"))
        turnTo(16)
        waitForSetting("setExposureCompensation", "1")
    }

    @Test
    @Config(qualifiers = "w320dp-h891dp", fontScale = 2f)
    fun `everything fits on a narrow screen with large text`() {
        startLive(Model.A6400)
        tapValue("ISO")
        dial.assertIsFullyVisible()
        for (name in listOf("Aperture", "Shutter", "ISO", "Exposure compensation", "Self-timer")) {
            screen.onNode(value(name)).assertIsFullyVisible()
        }
        shutter.assertIsFullyVisible()
    }

    @Test
    fun `aperture, shutter speed and ISO are only text if the camera can't change them`() {
        startLive(Model.A5100)
        waitFor("f/2.0")
        for (name in listOf("Aperture", "Shutter", "ISO")) screen
            .onNodeWithContentDescription(name)
            .assertDoesNotExist()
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
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Camera disconnected")
        screen.onNodeWithText("Connect again").performClick()
        screen.waitFor { model.remote.value?.canShoot == true }
        waitFor(hasContentDescription("Take a photo"))
    }

    private fun takePhotoAndCompare(): Pair<Rect, Rect> {
        startLive(Model.A6400)
        shutter.performClick()
        waitFor("Photo taken")
        val message = screen.onNodeWithText("Photo taken").fetchSemanticsNode().boundsInRoot
        return message to
            screen.onNodeWithContentDescription("Live view").fetchSemanticsNode().boundsInRoot
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `messages don't cover the picture`() {
        val [message, picture] = takePhotoAndCompare()
        assertTrue(message.height > 0 && message.bottom <= picture.top, "$message $picture")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `messages are on the picture if there's no room above it`() {
        val [message, picture] = takePhotoAndCompare()
        assertTrue(
            message.height > 0 && message.top >= picture.top && message.bottom < picture.bottom,
            "$message $picture",
        )
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `everything fits in landscape`() {
        startLive(Model.A6400)
        for (name in
            listOf("Leave", "Self-timer", "Exposure compensation", "Take a photo", "Live view")) {
            screen.onNodeWithContentDescription(name).assertIsDisplayed()
        }
        waitFor("Tap to shoot, hold to focus")
        screen.onNodeWithText("Tap to shoot, hold to focus").assertIsDisplayed()
        tapValue("ISO")
        dial.assertIsFullyVisible()
        val picture =
            screen.onNodeWithContentDescription("Live view").fetchSemanticsNode().boundsInRoot
        assertTrue(picture.bottom <= dial.fetchSemanticsNode().boundsInRoot.top)
        screen.runOnUiThread { app.wifi.lose() }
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
        screen.runOnUiThread { app.wifi.lose() }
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
    fun `the dial closes when the camera no longer has the setting`() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        waitFor(isDial)
        fake.status =
            fake.status.replace(
                Regex("\"stepIndexOfExposureCompensation\":\\s*1"),
                "\"stepIndexOfExposureCompensation\":0",
            )
        waitUntilClosed()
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
        screen.back()
        waitFor("Get picked photos")
        assertTrue("cancelHalfPressShutter" in fake.calls)
    }

    @Test
    fun `the help says how to open the remote control on this camera`() {
        start(Model.A5100)
        screen.onNodeWithContentDescription("Help").performClick()
        waitFor("Close Send to Smartphone first.")
        waitFor("Smart Remote Embedded")
        assertTrue(
            screen
                .onAllNodes(hasText("Ctrl w/ Smartphone", substring = true))
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Test
    fun `exposure is written like on the camera`() {
        start(Model.A6400)
        val thirds = listOf(-4 to "−1⅓", -3 to "−1", -1 to "−⅓", 0 to "0", 2 to "+⅔", 15 to "+5")
        for ([step, text] in thirds) assertEquals(
            text,
            ExposureCompensation(step, -15..15, 3).text(),
        )
        assertEquals("+1½", ExposureCompensation(3, -6..6, 2).text())
    }
}
