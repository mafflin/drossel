package app.drossel

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import drossel.camera.offerOnlyBursts
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.Test

private const val LONG_HOLD_MS = 1_000L

class RemoteShutterScreenTest : RemoteScreenTestSetup() {
    @Test
    fun `tap to take a photo`() {
        startLive(Model.A5100)
        shutter.assertIsEnabled()
        shutter.performClick()
        waitFor("Photo taken")
        assertEquals(1, fake.count(SonyFunction.TAKE_PHOTO))
        screen.waitFor { screen.onAllNodes(hasText("Photo taken")).fetchSemanticsNodes().isEmpty() }
        shutter.assertIsEnabled()

        screen.back()
        waitFor("Connect")
        assertNull(model.remote.value)
    }

    @Test
    fun `hold to focus and release to shoot`() {
        startLive(Model.A6400)
        shutter.assertIsEnabled()
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(HOLD_MS)
        waitFor("Release to shoot")
        waitForCall(SonyFunction.HOLD_FOCUS)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
        shutter.performTouchInput { up() }
        waitForCall(SonyFunction.TAKE_PHOTO)
        waitForCall(SonyFunction.RELEASE_FOCUS)
    }

    @Test
    fun `slide off the shutter to cancel`() {
        startLive(Model.A6400)
        shutter.assertIsEnabled()
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(HOLD_MS)
        waitFor("Release to shoot")
        shutter.performTouchInput { moveTo(aboveShutter) }
        waitFor("Release to cancel")
        shutter.performTouchInput { up() }
        waitForCall(SonyFunction.RELEASE_FOCUS)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `a camera that can't focus separately doesn't get asked to`() {
        startLive(Model.A5100)
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(LONG_HOLD_MS)
        shutter.performTouchInput { up() }
        waitForCall(SonyFunction.TAKE_PHOTO)
        assertFalse(SonyFunction.HOLD_FOCUS in fake.calls)
    }

    @Test
    fun `continuous shooting blocks the shutter`() {
        startLive(Model.A6400)
        fake.offerOnlyBursts()
        waitFor("The camera is set to continuous shooting")
        shutter.assertIsNotEnabled()
    }

    @Test
    fun `holding the shutter shoots a burst`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall(SonyFunction.START_CONTINUOUS)
        waitFor("Release to stop")
        waitFor("Taking photos…")
        assertFalse(SonyFunction.STOP_CONTINUOUS in fake.calls)
        shutter.performTouchInput { up() }
        waitForCall(SonyFunction.STOP_CONTINUOUS)
        waitFor("Photos taken")
        assertFalse(SonyFunction.HOLD_FOCUS in fake.calls)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `there's no self-timer in a burst`() {
        startBurstMode()
        screen.waitFor {
            screen.onAllNodes(value("Self-timer")).fetchSemanticsNodes().isEmpty()
        }
        screen.onNodeWithContentDescription("Self-timer").assertIsDisplayed()
        tapValue("Single")
        waitFor(chosen("Single"))
        waitFor(value("Self-timer"))
    }

    @Test
    fun `tapping the icon after a burst says why there's no preview`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall(SonyFunction.START_CONTINUOUS)
        shutter.performTouchInput { up() }
        val burstIcon = value("Burst taken, no preview") and isEnabled()
        waitFor(burstIcon)

        screen.onNode(burstIcon).performClick()

        waitFor("The camera doesn't provide previews of bursts")
    }

    @Test
    fun `tapping the chosen half of the switch does nothing`() {
        startLive(Model.A6400)
        waitFor(chosen("Single"))

        tapValue("Single")
        tapValue("Burst")

        waitFor(chosen("Burst"))
        waitForCall(SonyFunction.SET_CONTINUOUS)
        assertEquals(1, fake.count(SonyFunction.SET_CONTINUOUS))
    }

    @Test
    fun `sliding off the shutter stops a burst`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall(SonyFunction.START_CONTINUOUS)
        shutter.performTouchInput { moveTo(besideShutter) }
        waitForCall(SonyFunction.STOP_CONTINUOUS)
        shutter.performTouchInput { up() }
    }

    @Test
    fun `leaving while the shutter is held stops a burst`() {
        startBurstMode()
        shutter.performTouchInput { down(center) }
        waitForCall(SonyFunction.START_CONTINUOUS)
        screen.back()
        waitForCall(SonyFunction.STOP_CONTINUOUS)
    }

    @Test
    fun `a screen reader starts a burst with one press and stops it with the next`() {
        startBurstMode()
        shutter.performSemanticsAction(SemanticsActions.OnClick)
        waitForCall(SonyFunction.START_CONTINUOUS)
        waitFor("Release to stop")
        assertFalse(SonyFunction.STOP_CONTINUOUS in fake.calls)
        shutter.performSemanticsAction(SemanticsActions.OnClick)
        waitForCall(SonyFunction.STOP_CONTINUOUS)
    }

    @Test
    fun `each tap sets the next self-timer, and it's off after the last`() {
        startLive(Model.A6400)
        waitFor(value("Self-timer") and hasStateDescription("Off"))

        for (time in listOf("2 s", "5 s", "10 s", "Off")) {
            tapValue("Self-timer")
            waitFor(value("Self-timer") and hasStateDescription(time))
        }

        waitForSetting(SonyFunction.SET_SELF_TIMER, "0")
    }

    @Test
    fun `the self-timer has no dial`() {
        startLive(Model.A6400)

        tapValue("Self-timer")

        waitForCall(SonyFunction.SET_SELF_TIMER)
        dial.assertDoesNotExist()
    }

    @Test
    fun `the self-timer can't be tapped right after switching to bursts`() {
        startBurstMode()

        screen.onNode(value("Self-timer") and isEnabled()).assertDoesNotExist()
    }

    @Test
    fun `the self-timer is a button for screen readers, not a checkbox`() {
        startLive(Model.A6400)
        waitFor(value("Self-timer"))

        screen.onNode(value("Self-timer")).performSemanticsAction(SemanticsActions.OnClick)

        waitFor(value("Self-timer") and hasStateDescription("2 s"))
        screen.onNode(value("Self-timer")).assert(isToggleable().not())
    }

    private fun startBurstMode() {
        startLive(Model.A6400)
        waitFor(chosen("Single"))
        tapValue("Burst")
        waitForCall(SonyFunction.SET_CONTINUOUS)
        waitFor(chosen("Burst"))
        shutter.assertIsEnabled()
    }
}
