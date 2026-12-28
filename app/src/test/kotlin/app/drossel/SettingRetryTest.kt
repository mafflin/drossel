package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import drossel.camera.StatusField
import drossel.camera.show
import drossel.camera.shows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

private const val NEVER_ANSWERED_MS = 8_000L
private val LONGEST_HOLDUP = 4.seconds

/** Less than the app waits before it shows the camera's value again. */
private val LATE_REPORT = 150.milliseconds

/** Longer than the app keeps trying to change a setting. */
private val LONGER_THAN_CONFIRMING = 400.milliseconds

class SettingRetryTest : RemoteControlTestSetup() {
    @Test
    fun `sends a setting again if the camera declines it at first`() = live {
        fake.answers[SonyFunction.SET_EXPOSURE_COMPENSATION] = { attempt ->
            if (attempt < 3) FakeRemote.DECLINED else FakeRemote.OK
        }
        val shown = exposuresDuring {
            control.set(SettingChange.Exposure(-15))
            untilTakenOver(-15)
        }
        assertEquals(listOf<Int?>(0, -15), shown)
        assertEquals(3, sent(SonyFunction.SET_EXPOSURE_COMPENSATION).size)
    }

    @Test
    fun `sends a setting again if the camera accepts it without taking it over`() = live {
        control.set(SettingChange.Exposure(-15))
        untilTakenOver(-15)
        fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
        control.set(SettingChange.Exposure(0))
        untilCalled(SonyFunction.SET_EXPOSURE_COMPENSATION, times = 2)
        fake.ignored.clear()
        untilTakenOver(0)
        assertEquals(listOf("-15", "0", "0"), sent(SonyFunction.SET_EXPOSURE_COMPENSATION))
    }

    @Test
    fun `going from ISO 102400 to Auto survives a lost request`() {
        fake.show(StatusField.ISO, "102400")
        live {
            // Neither the request for 640 nor some of the replies arrive.
            fake.ignored += SonyFunction.SET_ISO
            fake.loses = { method, attempt ->
                method == SonyFunction.SET_ISO && attempt == 1 ||
                    method == SonyFunction.GET_STATUS && attempt % 2 == 0
            }
            control.set(SettingChange.Iso("640"))
            untilCalled(SonyFunction.SET_ISO)
            fake.ignored.clear()
            control.set(SettingChange.Iso("AUTO"))
            untilCalled(SonyFunction.SET_ISO, times = 2)
            until { fake.shows(StatusField.ISO, "AUTO") }
            delay(SEVERAL_STATUSES * 2)
            assertEquals("AUTO", now.status?.iso)
            assertNull(now.problem)
            assertNull(now.result)
            assertEquals(listOf("640", "AUTO"), sentIsos)
        }
    }

    @Test
    fun `a change isn't sent again if only its reply got lost`() = live {
        fake.loses = { method, _ -> method == SonyFunction.SET_ISO }
        control.set(SettingChange.Iso("400"))
        untilCalled(SonyFunction.SET_ISO)
        delay(LONGER_THAN_RESENDING)
        assertEquals("400", now.status?.iso)
        assertNull(now.problem)
        assertEquals(listOf("400"), sentIsos)
    }

    @Test
    fun `sends a change again if the request got lost`() = live {
        fake.ignored += SonyFunction.SET_ISO
        fake.loses = { method, attempt ->
            if (method == SonyFunction.SET_ISO && attempt == 2) fake.ignored.clear()
            method == SonyFunction.SET_ISO && attempt == 1
        }
        control.set(SettingChange.Iso("400"))
        untilCalled(SonyFunction.SET_ISO, times = 2)
        delay(LONGER_THAN_RESENDING)
        assertEquals("400", now.status?.iso)
        assertNull(now.problem)
    }

    @Test
    fun `a change that's never answered doesn't hold up the next one and the shutter for long`() =
        live {
            fake.answers[SonyFunction.SET_APERTURE] = {
                Thread.sleep(NEVER_ANSWERED_MS)
                "too late"
            }
            val start = TimeSource.Monotonic.markNow()
            control.set(SettingChange.Aperture("8.0"))
            untilCalled(SonyFunction.SET_APERTURE)
            control.set(SettingChange.Iso("400"))
            control.takePhoto()
            untilCalled(SonyFunction.TAKE_PHOTO)
            assertTrue(start.elapsedNow() < LONGEST_HOLDUP, "${start.elapsedNow()}")
            assertTrue(
                fake.calls.indexOf(SonyFunction.SET_ISO) <
                    fake.calls.indexOf(SonyFunction.TAKE_PHOTO)
            )
            assertNull(now.problem)
        }

    @Test
    fun `an unanswered change is sent again, and logged`() = live {
        fake.answers[SonyFunction.SET_APERTURE] = { attempt ->
            if (attempt == 1) Thread.sleep(HANG_MS)
            if (attempt == 1) "too late" else FakeRemote.OK
        }
        control.set(SettingChange.Aperture("8.0"))
        untilCalled(SonyFunction.SET_APERTURE, times = 2)
        until { fake.shows(StatusField.APERTURE, "8.0") }
        assertEquals("8.0", now.status?.aperture)
        assertNull(now.problem)
        assertEquals(listOf("Sending again: Aperture(value=8.0)"), log.toList())
    }

    @Test
    fun `shows the camera's value again while the focus is still held`() = live {
        fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        assertEquals(0, step)
        assertTrue(now.isFocusHeld)
    }

    @Test
    fun `goes back to the camera's value even if the camera leaves it out by then`() = live {
        fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
        control.set(SettingChange.Exposure(-15))
        fake.state.leaveOut(StatusEntry.EXPOSURE_COMPENSATION)
        until { state -> state.result == Outcome.NOT_CHANGED }
        assertEquals(0, step)
        delay(SEVERAL_STATUSES)
        assertEquals(0, step)
    }

    @Test
    fun `changing a setting back is sent too, even if the camera hasn't taken over the change`() =
        live {
            answerSlowly(SonyFunction.SET_EXPOSURE_COMPENSATION)
            control.set(SettingChange.Exposure(3))
            untilCalled(SonyFunction.SET_EXPOSURE_COMPENSATION)
            control.set(SettingChange.Exposure(0))
            untilCalled(SonyFunction.SET_EXPOSURE_COMPENSATION, times = 2)
            assertEquals(listOf("3", "0"), sent(SonyFunction.SET_EXPOSURE_COMPENSATION))
        }

    @Test
    fun `goes back to the camera's value if it declines a setting`() = live {
        val before = now.status!!.selfTimer
        fake.answers[SonyFunction.SET_SELF_TIMER] = { FakeRemote.DECLINED }
        control.set(SettingChange.Timer(10))
        assertEquals(10, now.status?.selfTimer)
        until { state -> state.status?.selfTimer == before }
        assertNull(now.problem)
    }

    @Test
    fun `a setting doesn't jump back if the camera reports it late`() = live {
        val shown = exposuresDuring {
            fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
            control.set(SettingChange.Exposure(6))
            untilCalled(SonyFunction.SET_EXPOSURE_COMPENSATION)
            delay(LATE_REPORT)
            fake.show(StatusField.EXPOSURE_COMPENSATION, 6)
            delay(LONGER_THAN_CONFIRMING)
        }
        assertEquals(listOf<Int?>(0, 6), shown)
    }

    @Test
    fun `shows the camera's value if it never takes over a setting`() = live {
        val shown = exposuresDuring {
            fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
            control.set(SettingChange.Exposure(6))
            until { state -> state.result == Outcome.NOT_CHANGED }
            delay(SEVERAL_STATUSES * 2)
        }
        assertEquals(listOf<Int?>(0, 6, 0), shown)
    }

    /** The values of the exposure compensation that were shown while running [block]. */
    private suspend fun exposuresDuring(block: suspend () -> Unit): List<Int?> = coroutineScope {
        val shown = mutableListOf<Int?>()
        val watching = launch {
            control.state.collect { remote ->
                val step = remote?.status?.exposureCompensation?.step
                if (shown.isEmpty() || shown.last() != step) shown += step
            }
        }
        withTimeout(TIMEOUT) { while (shown.isEmpty()) yield() }
        block()
        watching.cancel()
        shown
    }
}
