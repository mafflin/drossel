package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import drossel.camera.FakeRemote.Model
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Shorter than the dial must stand still. */
private const val BETWEEN_SWIPES_MS = 400L
private const val MOMENT_MS = 50L

class RemoteDialSwipeTest : RemoteScreenTestSetup() {
    @Test
    fun `swiping sends only the value where the dial stops`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performTouchInput { swipeLeft() }
        waitForCall("setShutterSpeed")
        screen.waitForIdle()
        assertEquals(1, fake.calls.count { call -> call == "setShutterSpeed" })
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
        screen.waitFor { fake.calls.count { call -> call == "setShutterSpeed" } > 1 }
    }

    private val steps
        get() =
            fake.requests
                .filter { request -> "setExposureCompensation" in request }
                .map { request -> request.substringAfter("[").substringBefore("]").toInt() }

    /** Opens the dial at −5 and forgets how it got there. */
    private fun startAtMinusFive() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        turnTo(0)
        waitForSetting("setExposureCompensation", "-15")
        waitFor(isDial and hasStateDescription("−5"))
        screen.mainClock.advanceTimeBy(DIAL_MOVE_MS)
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
            screen.mainClock.advanceTimeBy(BETWEEN_SWIPES_MS)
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
        screen.mainClock.advanceTimeBy(MOMENT_MS)
        assertEquals(emptyList(), steps)
        screen.runOnUiThread { screen.activity.setContent {} }
        screen.mainClock.advanceTimeBy(MOMENT_MS)
        screen.mainClock.autoAdvance = true
        screen.waitFor { steps.isNotEmpty() }
        assertTrue(steps.single() > -15)
    }
}
