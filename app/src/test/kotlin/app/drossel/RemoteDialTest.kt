package app.drossel

import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import app.drossel.ui.dialValues
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import drossel.camera.StatusField
import drossel.camera.offer
import drossel.camera.show
import drossel.camera.shows
import kotlin.test.assertEquals
import org.junit.Test

/** After this time, the next tap doesn't make a double tap. */
private const val NO_DOUBLE_TAP_MS = 1_000L

/** Longer than the camera may leave out a setting. */
private const val LONGER_THAN_GAP_MS = 3_000L

class RemoteDialTest : RemoteScreenTestSetup() {
    @Test
    fun `change the self-timer and the exposure`() {
        startLive(Model.A6400)
        tapValue("Self-timer")
        turnTo(2) // Of 0, 2, 5 and 10 seconds.
        waitForSetting(SonyFunction.SET_SELF_TIMER, "5")

        tapValue("Exposure compensation")
        turnTo(11) // From −15 on.
        waitForSetting(SonyFunction.SET_EXPOSURE_COMPENSATION, "-4")
        repeat(2) { tapValue("Exposure compensation") }
        waitForSetting(SonyFunction.SET_EXPOSURE_COMPENSATION, "0")

        screen.back() // Only closes the dial.
        waitUntilClosed()
        shutter.assertIsEnabled()
    }

    @Test
    fun `change aperture, shutter speed and ISO`() {
        startLive(Model.A6400)
        tapValue("Aperture")
        turnTo(2)
        waitForSetting(SonyFunction.SET_APERTURE, "\"5.6\"")
        tapValue("Shutter")
        turnTo(35)
        waitForSetting(SonyFunction.SET_SHUTTER_SPEED, "\"1/100\"")
        tapValue("ISO")
        turnTo(3)
        waitForSetting(SonyFunction.SET_ISO, "\"160\"")
        turnTo(0)
        waitForSetting(SonyFunction.SET_ISO, "\"AUTO\"")
        SystemClock.sleep(NO_DOUBLE_TAP_MS)
        tapValue("ISO")
        waitUntilClosed()
    }

    @Test
    fun `a double tap sets a high ISO to Auto, even if a request gets lost`() {
        startLive(Model.A6400)
        tapValue("ISO")
        turnTo(31)
        waitForSetting(SonyFunction.SET_ISO, "\"102400\"")
        waitFor(isDial and hasStateDescription("102400"))
        SystemClock.sleep(NO_DOUBLE_TAP_MS)
        tapValue("ISO")
        waitUntilClosed()
        SystemClock.sleep(NO_DOUBLE_TAP_MS)

        val before = fake.calls.count { call -> call == SonyFunction.SET_ISO }
        fake.loses = { method, attempt ->
            method == SonyFunction.SET_ISO && attempt == before + 1
        }
        repeat(2) { tapValue("ISO") }
        waitForSetting(SonyFunction.SET_ISO, "\"AUTO\"")
        waitFor(isDial and hasStateDescription("Auto"))
        screen.waitFor { fake.shows(StatusField.ISO, "AUTO") }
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
            assertEquals(listOf(label), actions.map { action -> action.label })
        }
    }

    @Test
    fun `a swipe isn't lost if a busy camera sends no choices`() {
        startLive(Model.A6400)
        tapValue("ISO")
        screen.mainClock.advanceTimeBy(DIAL_MOVE_MS)
        dial.performTouchInput {
            down(center)
            repeat(FINGER_STEPS) { moveBy(FINGER_STEP) }
        }
        fake.offer(StatusEntry.ISO, choices = emptyList())
        val seen = fake.calls.count { call -> call == SonyFunction.GET_STATUS }
        screen.waitFor { fake.calls.count { call -> call == SonyFunction.GET_STATUS } > seen + 2 }
        screen.waitForIdle()
        dial.performTouchInput { up() }
        waitForCall(SonyFunction.SET_ISO)
    }

    @Test
    fun `the dial stays open while the shutter is held and after the photo`() {
        startLive(Model.A6400)
        tapValue("ISO")
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(HOLD_MS)
        waitForCall(SonyFunction.HOLD_FOCUS)
        screen.waitFor {
            fake.calls.lastIndexOf(SonyFunction.GET_STATUS) >
                fake.calls.indexOf(SonyFunction.HOLD_FOCUS) + 1
        }
        screen.waitForIdle()
        dial.assertIsNotEnabled()
        screen.onNodeWithContentDescription("Self-timer").assertIsDisplayed()
        shutter.performTouchInput { up() }
        waitForCall(SonyFunction.RELEASE_FOCUS)
        waitFor("Photo taken")
        dial.assertIsEnabled()
    }

    @Test
    fun `ISO is only text if there's nothing but Auto`() {
        startLive(Model.A6400)
        waitFor(value("ISO"))
        fake.offer(StatusEntry.ISO, choices = listOf("AUTO"))
        screen.waitFor { screen.onAllNodes(value("ISO")).fetchSemanticsNodes().isEmpty() }
        screen
            .onNode(hasContentDescription("ISO") and hasStateDescription("Auto"))
            .assertIsDisplayed()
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
        val speeds = listOf("1/60", "1/125", "1/250")
        assertEquals(
            speeds,
            labels[RemoteSetting.SHUTTER_SPEED]?.filter { label -> label in speeds },
        )
    }

    @Test
    fun `the dial closes when the camera no longer has the setting, which stays as text`() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        waitFor(isDial)
        fake.show(StatusField.EXPOSURE_COMPENSATION_STEPS, 0)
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
        fake.show(StatusField.EXPOSURE_COMPENSATION_STEPS, 0)
        screen.waitFor {
            model.remote.value?.status?.exposureCompensation?.canChange == false
        }
        dial.assertIsEnabled()
        fake.status = whole
        screen.waitFor { model.remote.value?.status?.exposureCompensation?.canChange == true }
        screen.mainClock.advanceTimeBy(LONGER_THAN_GAP_MS)
        dial.assertIsEnabled()
    }

    @Test
    fun `says if the camera doesn't accept a value, and can be turned again`() {
        startLive(Model.A6400)
        fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
        tapValue("Exposure compensation")
        turnTo(0)
        waitFor("The camera didn't accept the change")
        waitFor(isDial and hasStateDescription("0"))
        turnTo(16)
        waitForSetting(SonyFunction.SET_EXPOSURE_COMPENSATION, "1")
    }
}
