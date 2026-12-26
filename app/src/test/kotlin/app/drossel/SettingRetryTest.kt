package app.drossel

import drossel.camera.FakeRemote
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

private const val NEVER_ANSWERED_MS = 8_000L

class SettingRetryTest : RemoteControlTestSetup() {
    @Test
    fun `sends a setting again if the camera declines it at first`() = live {
        fake.answers["setExposureCompensation"] = { attempt ->
            if (attempt < 3) declined else FakeRemote.OK
        }
        val shown = exposuresDuring {
            control.set(SettingChange.Exposure(-15))
            untilTakenOver(-15)
        }
        assertEquals(listOf<Int?>(0, -15), shown)
        assertEquals(3, sent("setExposureCompensation").size)
    }

    @Test
    fun `sends a setting again if the camera accepts it without taking it over`() = live {
        control.set(SettingChange.Exposure(-15))
        untilTakenOver(-15)
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(0))
        untilCalled("setExposureCompensation", times = 2)
        fake.ignored.clear()
        untilTakenOver(0)
        assertEquals(listOf("-15", "0", "0"), sent("setExposureCompensation"))
    }

    @Test
    fun `going from ISO 102400 to Auto survives a lost request`() {
        isoIs("102400")
        live {
            // Neither the request for 640 nor some of the replies arrive.
            fake.ignored += "setIsoSpeedRate"
            fake.loses = { method, attempt ->
                method == "setIsoSpeedRate" && attempt == 1 ||
                    method == "getEvent" && attempt % 2 == 0
            }
            control.set(SettingChange.Iso("640"))
            untilCalled("setIsoSpeedRate")
            fake.ignored.clear()
            control.set(SettingChange.Iso("AUTO"))
            untilCalled("setIsoSpeedRate", times = 2)
            until { "\"currentIsoSpeedRate\":\"AUTO\"" in fake.status }
            delay(200.milliseconds)
            assertEquals("AUTO", now.status?.iso)
            assertNull(now.problem)
            assertNull(now.result)
            assertEquals(listOf("640", "AUTO"), sentIsos)
        }
    }

    @Test
    fun `a change isn't sent again if only its reply got lost`() = live {
        fake.loses = { method, _ -> method == "setIsoSpeedRate" }
        control.set(SettingChange.Iso("400"))
        untilCalled("setIsoSpeedRate")
        delay(300.milliseconds)
        assertEquals("400", now.status?.iso)
        assertNull(now.problem)
        assertEquals(listOf("400"), sentIsos)
    }

    @Test
    fun `sends a change again if the request got lost`() = live {
        fake.ignored += "setIsoSpeedRate"
        fake.loses = { method, attempt ->
            if (method == "setIsoSpeedRate" && attempt == 2) fake.ignored.clear()
            method == "setIsoSpeedRate" && attempt == 1
        }
        control.set(SettingChange.Iso("400"))
        untilCalled("setIsoSpeedRate", times = 2)
        delay(300.milliseconds)
        assertEquals("400", now.status?.iso)
        assertNull(now.problem)
    }

    @Test
    fun `a change that's never answered doesn't hold up the next one and the shutter for long`() =
        live {
            fake.answers["setFNumber"] = {
                Thread.sleep(NEVER_ANSWERED_MS)
                "too late"
            }
            val start = TimeSource.Monotonic.markNow()
            control.set(SettingChange.Aperture("8.0"))
            untilCalled("setFNumber")
            control.set(SettingChange.Iso("400"))
            control.takePhoto()
            untilCalled("actTakePicture")
            assertTrue(start.elapsedNow() < 4.seconds, "${start.elapsedNow()}")
            assertTrue(fake.calls.indexOf("setIsoSpeedRate") < fake.calls.indexOf("actTakePicture"))
            assertNull(now.problem)
        }

    @Test
    fun `an unanswered change is sent again, and logged`() = live {
        fake.answers["setFNumber"] = { attempt ->
            if (attempt == 1) Thread.sleep(HANG_MS)
            if (attempt == 1) "too late" else FakeRemote.OK
        }
        control.set(SettingChange.Aperture("8.0"))
        untilCalled("setFNumber", times = 2)
        until { "\"currentFNumber\":\"8.0\"" in fake.status }
        assertEquals("8.0", now.status?.aperture)
        assertNull(now.problem)
        assertEquals(listOf("Sending again: Aperture(value=8.0)"), log.toList())
    }

    @Test
    fun `shows the camera's value again while the focus is still held`() = live {
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        assertEquals(0, step)
        assertTrue(now.isFocusHeld)
    }

    private val exposureEntry = Regex("""\{[^{}]*"type":\s*"exposureCompensation"[^{}]*}""")

    @Test
    fun `goes back to the camera's value even if the camera leaves it out by then`() = live {
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(-15))
        fake.status = fake.status.replace(exposureEntry, "null")
        until { state -> state.result == Outcome.NOT_CHANGED }
        assertEquals(0, step)
        delay(100.milliseconds)
        assertEquals(0, step)
    }

    @Test
    fun `changing a setting back is sent too, even if the camera hasn't taken over the change`() =
        live {
            fake.answers["setExposureCompensation"] = {
                Thread.sleep(200)
                FakeRemote.OK
            }
            control.set(SettingChange.Exposure(3))
            untilCalled("setExposureCompensation")
            control.set(SettingChange.Exposure(0))
            untilCalled("setExposureCompensation", times = 2)
            assertEquals(listOf("3", "0"), sent("setExposureCompensation"))
        }

    @Test
    fun `goes back to the camera's value if it declines a setting`() = live {
        val before = now.status!!.selfTimer
        fake.answers["setSelfTimer"] = { FakeRemote.error(40000, "Not available") }
        control.set(SettingChange.Timer(10))
        assertEquals(10, now.status?.selfTimer)
        until { state -> state.status?.selfTimer == before }
        assertNull(now.problem)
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
        delay(50.milliseconds)
        block()
        watching.cancel()
        shown
    }

    @Test
    fun `a setting doesn't jump back if the camera reports it late`() = live {
        val shown = exposuresDuring {
            fake.ignored += "setExposureCompensation"
            control.set(SettingChange.Exposure(6))
            untilCalled("setExposureCompensation")
            delay(150.milliseconds)
            fake.status =
                fake.status.replace(
                    Regex("\"currentExposureCompensation\":\\s*0"),
                    "\"currentExposureCompensation\":6",
                )
            delay(400.milliseconds)
        }
        assertEquals(listOf<Int?>(0, 6), shown)
    }

    @Test
    fun `shows the camera's value if it never takes over a setting`() = live {
        val shown = exposuresDuring {
            fake.ignored += "setExposureCompensation"
            control.set(SettingChange.Exposure(6))
            until { state -> state.result == Outcome.NOT_CHANGED }
            delay(200.milliseconds)
        }
        assertEquals(listOf<Int?>(0, 6, 0), shown)
    }
}
