package app.drossel

import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.drossel.ui.DrosselRoot
import app.drossel.ui.ProblemActions
import app.drossel.ui.RemoteActions
import app.drossel.ui.RemoteScreen
import app.drossel.ui.dialValues
import app.drossel.ui.text
import drossel.camera.ExposureCompensation
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyRemote
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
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
                        repeatTime = 1.seconds,
                    )
                }
            )
        override val remoteControl by lazy {
            RemoteControl(
                wifi,
                patience = 5.seconds,
                retryDelay = 10.milliseconds,
                statusDelay = 50.milliseconds,
                isBluetoothOn = ::isBluetoothOn,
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
        shutter.assertIsEnabled()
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
        shutter.assertIsEnabled()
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
        shutter.assertIsEnabled()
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
        SystemClock.sleep(1_000) // Otherwise it's a double tap.
        tapValue("ISO")
        waitUntilClosed()
    }

    @Test
    fun `a double tap sets a high ISO to Auto, even if a request gets lost`() {
        startLive(Model.A6400)
        tapValue("ISO")
        turnTo(31)
        waitForSetting("setIsoSpeedRate", "\"102400\"")
        waitFor(isDial and hasStateDescription("102400"))
        SystemClock.sleep(1_000) // Otherwise the next tap would be the second one.
        tapValue("ISO")
        waitUntilClosed()
        SystemClock.sleep(1_000)

        val before = fake.calls.count { it == "setIsoSpeedRate" }
        fake.loses = { method, time -> method == "setIsoSpeedRate" && time == before + 1 }
        repeat(2) { tapValue("ISO") }
        waitForSetting("setIsoSpeedRate", "\"AUTO\"")
        waitFor(isDial and hasStateDescription("Auto"))
        screen.waitFor { "\"currentIsoSpeedRate\":\"AUTO\"" in fake.status }
        assertEquals(null, model.remote.value?.problem)
    }

    @Test
    fun `screen readers have an action for the usual value`() {
        startLive(Model.A6400)
        for ([name, label] in listOf("ISO" to "Auto", "Exposure compensation" to "Reset")) {
            waitFor(value(name))
            val actions =
                screen
                    .onNode(value(name))
                    .fetchSemanticsNode()
                    .config[SemanticsActions.CustomActions]
            assertEquals(listOf(label), actions.map { it.label })
        }
    }

    @Test
    fun `a swipe isn't lost if a busy camera sends no choices`() {
        startLive(Model.A6400)
        tapValue("ISO")
        screen.mainClock.advanceTimeBy(1_000)
        dial.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-20f, 0f)) }
        }
        fake.status =
            fake.status.replace(Regex("(\"isoSpeedRateCandidates\":)\\[[^]]*]")) {
                it.groupValues[1] + "[]"
            }
        val seen = fake.calls.count { it == "getEvent" }
        screen.waitFor { fake.calls.count { it == "getEvent" } > seen + 2 }
        screen.waitForIdle()
        dial.performTouchInput { up() }
        waitForCall("setIsoSpeedRate")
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
        screen
            .onNode(hasContentDescription("ISO") and hasStateDescription("Auto"))
            .assertIsDisplayed()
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
        dial.assert(hasStateDescription("F6.3"))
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
        for (name in inTheRow + "Self-timer" + "Shooting") {
            screen.onNode(value(name)).assertIsFullyVisible()
        }
        shutter.assertIsFullyVisible()
    }

    @Test
    fun `white balance, aperture, shutter speed and ISO are only text if the camera can't change them`() {
        startLive(Model.A5100)
        val shown =
            listOf(
                "White balance" to "Auto",
                "Shutter" to "1/30",
                "Aperture" to "F2",
                "ISO" to "Auto",
            )
        for ([name, reading] in shown) {
            waitFor(hasContentDescription(name) and hasStateDescription(reading))
            screen.onNode(value(name)).assertDoesNotExist()
        }
    }

    @Test
    fun `change the white balance`() {
        startLive(Model.A6400)
        tapValue("White balance")
        waitFor(isDial)
        turnTo(5)
        waitForSetting("setWhiteBalance", "\"Fluorescent: Warm White (-1)\",false,-1")
        waitFor(isDial and hasStateDescription("Fluorescent: Warm White"))
        waitFor("Fluor −1")
        tapValue("White balance")
        waitUntilClosed()
    }

    @Test
    fun `the white balances load each time the dial opens`() {
        startLive(Model.A6400)
        for (times in 1..2) {
            tapValue("White balance")
            waitFor(isDial)
            screen.waitFor { fake.calls.count { it == "getAvailableWhiteBalance" } == times }
            tapValue("White balance")
            waitUntilClosed()
        }
    }

    @Test
    fun `the white balance closes when the camera no longer offers it`() {
        startLive(Model.A6400)
        tapValue("White balance")
        waitFor(isDial)
        fake.status = fake.status.replace("\"setWhiteBalance\",", "")
        waitUntilClosed()
        waitFor(hasContentDescription("White balance") and hasStateDescription("Auto"))
        screen.onNode(value("White balance")).assertDoesNotExist()
    }

    @Test
    fun `the white balance closes when the camera is gone`() {
        startLive(Model.A6400)
        tapValue("White balance")
        waitFor(isDial)
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Camera disconnected")
        waitUntilClosed()
        screen.onNodeWithText("Connect again").performClick()
        screen.waitFor { model.remote.value?.canShoot == true }
        tapValue("White balance")
        waitFor(isDial)
    }

    @Test
    fun `an open white balance loads again when Android restores the screen`() {
        startLive(Model.A6400)
        // Like after Android has closed the app: the dial is remembered, its values aren't.
        val remote = checkNotNull(model.remote.value).copy(whiteBalances = null)
        var loads = 0
        val actions = RemoteActions({}, {}, {}, {}, {}, {}, {}, { loads++ }, {})
        val problems = ProblemActions({}, {}, {}, {})
        var saved by mutableStateOf(SaveableStateRegistry(null) { true })
        var isShown by mutableStateOf(true)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(LocalSaveableStateRegistry provides saved) {
                    if (isShown) RemoteScreen(remote, MutableStateFlow(null), problems, actions)
                }
            }
        }
        tapValue("White balance")
        screen.waitForIdle()
        assertEquals(1, loads)
        val values = saved.performSave()
        isShown = false
        screen.waitForIdle()
        saved = SaveableStateRegistry(values) { true }
        isShown = true
        screen.waitForIdle()
        assertEquals(2, loads)
    }

    @Test
    fun `shows a white balance that can only be chosen on the camera`() {
        startLive(Model.A6400)
        fake.status = fake.status.replace("\"Auto WB\"", "\"Custom 1\"")
        waitFor(value("White balance") and hasStateDescription("Custom 1"))
        waitFor("Cust. 1")
        tapValue("White balance")
        waitFor(isDial and hasStateDescription("Custom 1"))
        turnTo(1)
        waitForSetting("setWhiteBalance", "\"Daylight\",false,-1")
    }

    @Test
    fun `the white balance closes if the camera won't say what there is, and can be tried again`() {
        startLive(Model.A6400)
        fake.answers["getAvailableWhiteBalance"] = {
            """{"id":1,"error":[1,"Not Available Now"]}"""
        }
        tapValue("White balance")
        screen.waitFor { model.remote.value?.whiteBalances?.isEmpty() == true }
        screen.waitForIdle()
        fake.answers -= "getAvailableWhiteBalance"
        tapValue("White balance") // It would only close, if it was still open.
        waitFor(isDial)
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
            listOf("Leave", "Mode", "Self-timer", "Take a photo", "Live view") + inTheRow) {
            screen.onNodeWithContentDescription(name).assertIsFullyVisible()
        }
        tapValue("ISO")
        dial.assertIsFullyVisible()
        // Like upright, but from left to right: the picture, the values, the dial, the shutter.
        val columns = listOf(place("Live view"), place(value("ISO")), place(isDial), shutterPlace)
        for ([left, right] in columns.zipWithNext()) assertTrue(
            left.right <= right.left,
            "$columns",
        )
        val values = inTheRow.map { place(value(it)) }
        for ([lower, upper] in values.zipWithNext()) assertTrue(
            upper.bottom <= lower.top,
            "$values",
        )
        assertTrue(place("Self-timer").bottom <= shutterPlace.top)
        assertTrue(shutterPlace.bottom <= place("Shooting").top)
        assertEquals(180f, shutterPlace.center.y / screen.density.density, 4f)
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Connect again")
        screen.onNodeWithText("Connect again").assertIsDisplayed()
    }

    /** From the left, or sideways from the bottom. */
    private val inTheRow =
        listOf("White balance", "Shutter", "Aperture", "Exposure compensation", "ISO")

    private fun place(what: SemanticsMatcher) =
        screen.onNode(what).fetchSemanticsNode().boundsInRoot

    private fun place(name: String) = place(hasContentDescription(name))

    private val shutterPlace
        get() = place("Take a photo")

    /** Checks what shows while the camera has only sent some settings, and then all. */
    private fun checkLoading() {
        start(Model.A6400)
        val whole = fake.status
        fake.leaveOut("whiteBalance", "isoSpeedRate")
        val partial = fake.status
        val isReady = CountDownLatch(1)
        fake.answers["getEvent"] = {
            if (it > 1) isReady.await(10, TimeUnit.SECONDS)
            if (it > 1) whole else partial
        }
        screen.onNodeWithContentDescription("Remote control").performClick()
        waitFor(hasContentDescription("Live view"))
        screen.onNodeWithText("Loading settings…").assertIsFullyVisible()
        val others = listOf("Mode", "Self-timer", "Shooting")
        for (name in inTheRow + others) {
            screen.onNodeWithContentDescription(name).assertDoesNotExist()
        }
        shutter.assertIsEnabled()
        val places = listOf("Live view", "Take a photo").map(::place)
        isReady.countDown()
        waitFor(hasContentDescription("ISO"))
        screen.onNodeWithText("Loading settings…").assertDoesNotExist()
        for (name in inTheRow + others) {
            screen.onNodeWithContentDescription(name).assertIsFullyVisible()
        }
        assertEquals(places, listOf("Live view", "Take a photo").map(::place))
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `all settings appear together, and nothing moves`() = checkLoading()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `all settings appear together in landscape too`() = checkLoading()

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `everything fits in one row on a narrow phone`() {
        startLive(Model.A6400)
        for (name in listOf("Leave", "Mode")) {
            screen.onNodeWithContentDescription(name).assertIsFullyVisible()
        }
        val values = inTheRow.map { place(value(it)) }
        for ([left, right] in values.zipWithNext()) assertTrue(left.right <= right.left, "$values")
        assertEquals(1, values.map { it.top }.distinct().size)
        assertTrue(shutterPlace.right <= place("Self-timer").left)
        assertTrue(place("Shooting").right <= shutterPlace.left)
        assertEquals(180f, shutterPlace.center.x / screen.density.density, 1f)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `the vertical dial has higher values above`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        // The next value moves down to the mark.
        dial.performTouchInput {
            down(center)
            repeat(11) { moveBy(Offset(0f, 8.dp.toPx())) }
            advanceEventTime(200)
            up()
        }
        waitForCall("setShutterSpeed")
        screen.waitForIdle()
        val chosen = model.remote.value?.status?.run { shutterSpeedChoices.indexOf(shutterSpeed) }
        assertTrue(chosen != null && chosen > 34, "$chosen") // It was on 1/80.
        dial.performMouseInput {
            moveTo(center)
            scroll(3f)
        }
        screen.waitFor { fake.calls.count { it == "setShutterSpeed" } > 1 }
    }

    /** Holds the shutter, then slides off it, and checks that nothing of the hints is cut off. */
    private fun checkHints() {
        startLive(Model.A6400)
        val before = shutterPlace
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(500)
        assertIsComplete("Release to shoot")
        assertEquals(before, shutterPlace)
        shutter.performTouchInput { moveTo(Offset(-width * 2f, centerY)) }
        assertIsComplete("Release to cancel")
        shutter.performTouchInput { up() }
        waitForCall("cancelHalfPressShutter")
    }

    private fun assertIsComplete(text: String) {
        waitFor(text)
        val layouts = mutableListOf<TextLayoutResult>()
        screen.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            check(it(layouts))
        }
        assertFalse(layouts.single().hasVisualOverflow, text)
    }

    private val steps
        get() =
            fake.requests
                .filter { "setExposureCompensation" in it }
                .map { it.substringAfter("[").substringBefore("]").toInt() }

    /** Opens the dial at −5 and forgets how it got there. */
    private fun startAtMinusFive() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        turnTo(0)
        waitForSetting("setExposureCompensation", "-15")
        waitFor(isDial and hasStateDescription("−5"))
        screen.mainClock.advanceTimeBy(1_000) // Until the dial has moved there.
        screen.waitForIdle()
        fake.requests.clear()
    }

    /** Stops before letting go, so that the dial doesn't roll on. */
    private fun drag(x: Float, y: Float) = dial.performTouchInput {
        down(center - Offset(x, y) * (density / 2))
        repeat(40) { moveBy(Offset(x, y) * (density / 40), 10) }
        repeat(20) { moveBy(Offset.Zero, 10) }
        up()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `one swipe goes from −5 to 0 and sends only that`() {
        startAtMinusFive()
        drag(-318f, 0f) // Fifteen steps, and what it takes to notice the swipe.
        screen.waitFor { steps.isNotEmpty() }
        screen.waitForIdle()
        assertEquals(1, steps.size)
        assertTrue(steps.single() in -1..1, "$steps")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `one swipe goes from −5 to 0 sideways too`() {
        startAtMinusFive()
        drag(0f, 258f)
        screen.waitFor { steps.isNotEmpty() }
        assertTrue(steps.single() in -1..1, "$steps")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `an ordinary swipe rolls on, but not to the other end`() {
        startAtMinusFive()
        dial.performTouchInput {
            down(center)
            repeat(25) { moveBy(Offset(-8 * density, 0f), 8) } // 1000 dp per second
            up()
        }
        screen.waitFor { steps.isNotEmpty() }
        assertTrue(steps.single() in -4..3, "$steps") // Ten steps with the finger.
    }

    @Test
    fun `swipes soon after each other send only the last value`() {
        startAtMinusFive()
        screen.mainClock.autoAdvance = false
        repeat(3) {
            drag(-80f, 0f)
            screen.mainClock.advanceTimeBy(400)
        }
        assertEquals(emptyList(), steps)
        screen.mainClock.autoAdvance = true
        screen.waitFor { steps.isNotEmpty() }
        screen.waitForIdle()
        assertEquals(1, steps.size)
    }

    @Test
    fun `a value isn't lost if the screen closes right after turning the dial`() {
        startAtMinusFive()
        screen.mainClock.autoAdvance = false
        drag(-100f, 0f)
        screen.mainClock.advanceTimeBy(50)
        assertEquals(emptyList(), steps)
        screen.runOnUiThread { screen.activity.setContent {} }
        screen.mainClock.advanceTimeBy(50)
        screen.mainClock.autoAdvance = true
        screen.waitFor { steps.isNotEmpty() }
        assertTrue(steps.single() > -15)
    }

    @Test
    fun `long dials have numbers only at whole stops`() {
        startLive(Model.A6400)
        val status = checkNotNull(model.remote.value?.status)
        val labels = mutableMapOf<RemoteSetting, List<String>>()
        screen.runOnUiThread {
            screen.activity.setContent {
                for (setting in RemoteSetting.entries) {
                    val values = dialValues(setting, status, emptyList()) {}
                    values.ruler?.let { ruler ->
                        labels[setting] = ruler.labels.sorted().map(values.texts::get)
                    }
                }
            }
        }
        screen.waitForIdle()
        assertEquals(
            setOf(RemoteSetting.EXPOSURE, RemoteSetting.SHUTTER_SPEED, RemoteSetting.ISO),
            labels.keys,
        )
        assertEquals(
            listOf("−5", "−4", "−3", "−2", "−1", "0", "+1", "+2", "+3", "+4", "+5"),
            labels[RemoteSetting.EXPOSURE],
        )
        assertEquals(listOf("Auto", "200", "400"), labels[RemoteSetting.ISO]?.take(3))
        assertEquals(
            listOf("1/60", "1/125", "1/250"),
            labels[RemoteSetting.SHUTTER_SPEED]?.filter { it in setOf("1/60", "1/125", "1/250") },
        )
    }

    private fun startBurstMode() {
        startLive(Model.A6400)
        waitFor(value("Shooting") and hasStateDescription("Single"))
        tapValue("Shooting")
        waitForCall("setContShootingMode")
        waitFor(value("Shooting") and hasStateDescription("Burst"))
        shutter.assertIsEnabled()
    }

    @Test
    fun `holding the shutter shoots a burst`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall("startContShooting")
        waitFor("Release to stop")
        waitFor("Taking photos…")
        assertFalse("stopContShooting" in fake.calls)
        shutter.performTouchInput { up() }
        waitForCall("stopContShooting")
        waitFor("Photos taken")
        assertFalse("actHalfPressShutter" in fake.calls)
        assertFalse("actTakePicture" in fake.calls)
    }

    @Test
    fun `there's no self-timer in a burst`() {
        startBurstMode()
        screen.waitFor {
            screen.onAllNodes(value("Self-timer")).fetchSemanticsNodes().isEmpty()
        }
        screen.onNodeWithContentDescription("Self-timer").assertIsDisplayed()
        tapValue("Shooting")
        waitFor(value("Shooting") and hasStateDescription("Single"))
        waitFor(value("Self-timer"))
    }

    @Test
    fun `sliding off the shutter stops a burst`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall("startContShooting")
        shutter.performTouchInput { moveTo(Offset(-width * 2f, centerY)) }
        waitForCall("stopContShooting")
        shutter.performTouchInput { up() }
    }

    @Test
    fun `leaving while the shutter is held stops a burst`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall("startContShooting")
        screen.back()
        waitForCall("stopContShooting")
    }

    @Test
    fun `a screen reader starts a burst with one press and stops it with the next`() {
        startBurstMode()
        shutter.performSemanticsAction(SemanticsActions.OnClick)
        waitForCall("startContShooting")
        waitFor("Release to stop")
        assertFalse("stopContShooting" in fake.calls)
        shutter.performSemanticsAction(SemanticsActions.OnClick)
        waitForCall("stopContShooting")
    }

    @Test
    fun `a camera that can't shoot bursts from here has no button for them`() {
        startLive(Model.A5100)
        waitFor(value("Self-timer"))
        screen.onNodeWithContentDescription("Shooting").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xxhdpi")
    fun `hints are complete in landscape`() = checkHints()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-420dpi", fontScale = 1.1f)
    fun `slightly larger hints are complete in landscape`() = checkHints()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-420dpi", fontScale = 2f)
    fun `large hints are complete in landscape`() = checkHints()

    @Test
    @Config(qualifiers = "w740dp-h360dp-land", fontScale = 2f)
    fun `large text in landscape can be scrolled to`() {
        startLive(Model.A6400)
        for (name in inTheRow + listOf("Self-timer", "Take a photo", "Shooting")) {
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

    private val fixedExposure = Regex("\"stepIndexOfExposureCompensation\":\\s*1")

    @Test
    fun `the dial closes when the camera no longer has the setting, which stays as text`() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        waitFor(isDial)
        fake.status = fake.status.replace(fixedExposure, "\"stepIndexOfExposureCompensation\":0")
        waitUntilClosed()
        waitFor(hasContentDescription("Exposure compensation") and hasStateDescription("0"))
        screen.onNode(value("Exposure compensation")).assertDoesNotExist()
    }

    @Test
    fun `the dial stays open if the camera leaves out the setting for a moment`() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        waitFor(isDial)
        val whole = fake.status
        fake.status = whole.replace(fixedExposure, "\"stepIndexOfExposureCompensation\":0")
        screen.waitFor {
            model.remote.value?.status?.exposureCompensation?.canChange == false
        }
        dial.assertIsEnabled()
        fake.status = whole
        screen.waitFor { model.remote.value?.status?.exposureCompensation?.canChange == true }
        screen.mainClock.advanceTimeBy(3_000)
        dial.assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `suggests turning off Bluetooth if the connection is slow`() {
        startLive(Model.A6400)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BLUETOOTH_ON, 1)
        val lost = AtomicInteger()
        fake.loses = { method, _ -> method == "getEvent" && lost.getAndIncrement() < 2 }
        waitFor("Slow? Try turning Bluetooth off")
        val tip = place(hasText("Slow? Try turning Bluetooth off"))
        shutter.assertIsEnabled().performClick()
        waitFor("Photo taken")
        assertEquals(place(hasText("Photo taken")).height, tip.height, "It should fit on one line")
    }

    @Test
    fun `says if the camera doesn't accept a value`() {
        startLive(Model.A6400)
        fake.ignored += "setExposureCompensation"
        tapValue("Exposure compensation")
        turnTo(0)
        waitFor("The camera didn't accept the change")
        waitFor(isDial and hasStateDescription("0"))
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
        shutter.assertIsEnabled()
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
