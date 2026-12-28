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
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import drossel.camera.StatusField
import drossel.camera.offer
import drossel.camera.show
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Shorter than the dial must stand still. */
private const val BETWEEN_SWIPES_MS = 400L
private const val MOMENT_MS = 50L

/** Where 1/80 is in the list of shutter speeds. */
private const val START_PLACE = 34

/** From −5 to 0, and what it takes to notice the swipe. */
private const val FIFTEEN_STEPS_DP = 318f
private const val FIFTEEN_STEPS_SIDEWAYS_DP = 258f

/** Moves the dial by a few steps, but not to the end. */
private const val FEW_STEPS_DP = 80f

/** An ordinary swipe moves by 1000 dp per second. */
private const val SWIPE_STEPS = 25
private const val SWIPE_STEP_DP = 8
private const val SWIPE_STEP_MS = 8L

/** In a dial that stands upright. */
private const val STEPS_DOWN = 11
private val STEP_DOWN = 8.dp

/** Before letting go, so that the dial doesn't roll on. */
private const val REST_MS = 200L
private const val WHEEL_NOTCHES = 3f

private const val DRAG_STEPS = 40
private const val REST_STEPS = 20
private const val DRAG_STEP_MS = 10L

class RemoteDialSwipeTest : RemoteScreenTestSetup() {
    @Test
    fun `swiping sends only the value where the dial stops`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performTouchInput { swipeLeft() }
        waitForCall(SonyFunction.SET_SHUTTER_SPEED)
        screen.waitForIdle()
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.SET_SHUTTER_SPEED })
        val chosen = model.remote.value?.status?.run { shutterSpeedChoices.indexOf(shutterSpeed) }
        assertTrue(chosen != null && chosen > START_PLACE, "$chosen")
    }

    @Test
    fun `the shutter button takes the value that the dial is passing`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performTouchInput {
            down(center)
            repeat(FINGER_STEPS) { moveBy(FINGER_STEP) }
        }
        screen.waitForIdle()
        assertFalse(SonyFunction.SET_SHUTTER_SPEED in fake.calls)
        shutter.performSemanticsAction(SemanticsActions.OnClick)
        waitForCall(SonyFunction.TAKE_PHOTO)
        assertTrue(
            fake.calls.indexOf(SonyFunction.SET_SHUTTER_SPEED) in
                0..<fake.calls.indexOf(SonyFunction.TAKE_PHOTO)
        )
    }

    @Test
    fun `a mouse wheel turns the dial too`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        dial.performMouseInput {
            moveTo(center)
            scroll(WHEEL_NOTCHES, ScrollWheel.Horizontal)
        }
        waitForCall(SonyFunction.SET_SHUTTER_SPEED)
    }

    @Test
    fun `other values during a drag end it`() {
        startLive(Model.A6400)
        tapValue("Aperture")
        dial.performTouchInput {
            down(center)
            repeat(FINGER_STEPS) { moveBy(FINGER_STEP) }
        }
        val choices = checkNotNull(model.remote.value?.status).apertureChoices
        val longerZoom = choices.dropWhile { aperture -> aperture != "6.3" }
        fake.offer(StatusEntry.APERTURE, longerZoom)
        fake.show(StatusField.APERTURE, longerZoom.first())
        screen.waitFor { model.remote.value?.status?.aperture == "6.3" }
        screen.waitForIdle()
        dial.performTouchInput { up() }
        screen.waitForIdle()
        assertFalse(SonyFunction.SET_APERTURE in fake.calls)
        dial.assert(hasStateDescription("F6.3"))
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the vertical dial has higher values above`() {
        startLive(Model.A6400)
        tapValue("Shutter")
        // The next value moves down to the mark.
        dial.performTouchInput {
            down(center)
            repeat(STEPS_DOWN) { moveBy(Offset(0f, STEP_DOWN.toPx())) }
            advanceEventTime(REST_MS)
            up()
        }
        waitForCall(SonyFunction.SET_SHUTTER_SPEED)
        screen.waitForIdle()
        val chosen = model.remote.value?.status?.run { shutterSpeedChoices.indexOf(shutterSpeed) }
        assertTrue(chosen != null && chosen > START_PLACE, "$chosen")
        dial.performMouseInput {
            moveTo(center)
            scroll(WHEEL_NOTCHES)
        }
        screen.waitFor { fake.calls.count { call -> call == SonyFunction.SET_SHUTTER_SPEED } > 1 }
    }

    private val steps
        get() =
            fake.requests
                .filter { request -> SonyFunction.SET_EXPOSURE_COMPENSATION in request }
                .map { request -> request.substringAfter("[").substringBefore("]").toInt() }

    /** Opens the dial at −5 and forgets how it got there. */
    private fun startAtMinusFive() {
        startLive(Model.A6400)
        tapValue("Exposure compensation")
        turnTo(0)
        waitForSetting(SonyFunction.SET_EXPOSURE_COMPENSATION, "-15")
        waitFor(isDial and hasStateDescription("−5"))
        screen.mainClock.advanceTimeBy(DIAL_MOVE_MS)
        screen.waitForIdle()
        fake.requests.clear()
    }

    /** Stops before letting go, so that the dial doesn't roll on. */
    private fun drag(x: Float, y: Float) = dial.performTouchInput {
        down(center - Offset(x, y) * (density / 2))
        repeat(DRAG_STEPS) { moveBy(Offset(x, y) * (density / DRAG_STEPS), DRAG_STEP_MS) }
        repeat(REST_STEPS) { moveBy(Offset.Zero, DRAG_STEP_MS) }
        up()
    }

    @Test
    @Config(qualifiers = SMALL_PHONE)
    fun `one swipe goes from −5 to 0 and sends only that`() {
        startAtMinusFive()
        drag(-FIFTEEN_STEPS_DP, 0f)
        screen.waitFor { steps.isNotEmpty() }
        screen.waitForIdle()
        assertEquals(1, steps.size)
        assertTrue(steps.single() in -1..1, "$steps")
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `one swipe goes from −5 to 0 sideways too`() {
        startAtMinusFive()
        drag(0f, FIFTEEN_STEPS_SIDEWAYS_DP)
        screen.waitFor { steps.isNotEmpty() }
        assertTrue(steps.single() in -1..1, "$steps")
    }

    @Test
    @Config(qualifiers = LARGE_PHONE)
    fun `an ordinary swipe rolls on, but not to the other end`() {
        startAtMinusFive()
        dial.performTouchInput {
            down(center)
            repeat(SWIPE_STEPS) { moveBy(Offset(-SWIPE_STEP_DP * density, 0f), SWIPE_STEP_MS) }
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
            drag(-FEW_STEPS_DP, 0f)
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
        drag(-FEW_STEPS_DP, 0f)
        screen.mainClock.advanceTimeBy(MOMENT_MS)
        assertEquals(emptyList(), steps)
        screen.runOnUiThread { screen.activity.setContent {} }
        screen.mainClock.advanceTimeBy(MOMENT_MS)
        screen.mainClock.autoAdvance = true
        screen.waitFor { steps.isNotEmpty() }
        assertTrue(steps.single() > -15)
    }
}
