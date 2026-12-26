package app.drossel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import drossel.camera.FakeRemote.Model
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

private const val LONG_HOLD_MS = 1_000L

class RemoteShutterScreenTest : RemoteScreenTestSetup() {
    @Test
    fun `tap to take a photo`() {
        startLive(Model.A5100)
        shutter.assertIsEnabled()
        shutter.performClick()
        waitFor("Photo taken")
        assertEquals(1, fake.calls.count { call -> call == "actTakePicture" })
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
        screen.mainClock.advanceTimeBy(HOLD_MS)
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
        screen.mainClock.advanceTimeBy(HOLD_MS)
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
        screen.mainClock.advanceTimeBy(LONG_HOLD_MS)
        shutter.performTouchInput { up() }
        waitForCall("actTakePicture")
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `continuous shooting blocks the shutter`() {
        startLive(Model.A6400)
        fake.status = fake.status.replace("\"actTakePicture\"", "\"startContShooting\"")
        waitFor("The camera is set to continuous shooting")
        shutter.assertIsNotEnabled()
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
    fun `leaving lets go of the focus`() {
        startLive(Model.A6400)
        shutter.assertIsEnabled()
        shutter.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(HOLD_MS)
        waitForCall("actHalfPressShutter")
        screen.back()
        waitFor("Get picked photos")
        assertTrue("cancelHalfPressShutter" in fake.calls)
    }
}
