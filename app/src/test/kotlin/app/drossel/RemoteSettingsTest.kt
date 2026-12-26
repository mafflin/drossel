package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.WhiteBalance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

class RemoteSettingsTest : RemoteControlTestSetup() {
    @Test
    fun `sends settings to the camera`() = live {
        control.set(SettingChange.Exposure(-4))
        control.set(SettingChange.Timer(5))
        assertEquals(-4 to 5, now.status?.exposureCompensation?.step to now.status?.selfTimer)
        untilCalled("setSelfTimer")
        assertTrue(
            fake.requests.any { request ->
                "setExposureCompensation" in request && "[-4]" in request
            }
        )
        assertTrue(fake.requests.any { request -> "setSelfTimer" in request && "[5]" in request })
    }

    @Test
    fun `sends aperture, shutter speed and ISO to the camera`() = live {
        control.set(SettingChange.Aperture("8.0"))
        control.set(SettingChange.ShutterSpeed("1/250"))
        control.set(SettingChange.Iso("400"))
        assertEquals(
            listOf("8.0", "1/250", "400"),
            now.status?.run { listOf(aperture, shutterSpeed, iso) },
        )
        untilCalled("setIsoSpeedRate")
        assertTrue(
            fake.requests.any { request -> "setFNumber" in request && "[\"8.0\"]" in request }
        )
        assertTrue(
            fake.requests.any { request ->
                "setShutterSpeed" in request && "[\"1/250\"]" in request
            }
        )
        assertTrue(
            fake.requests.any { request -> "setIsoSpeedRate" in request && "[\"400\"]" in request }
        )
    }

    @Test
    fun `loads the white balances and sends the chosen one`() = live {
        assertNull(now.whiteBalances)
        control.loadWhiteBalances()
        until { state -> state.whiteBalances == WhiteBalance.entries }
        control.set(SettingChange.Balance(WhiteBalance.CLOUDY))
        assertEquals("Cloudy", now.status?.whiteBalance)
        untilCalled("setWhiteBalance")
        assertEquals(listOf("\"Cloudy\",false,-1"), sent("setWhiteBalance"))
    }

    @Test
    fun `has no white balances if the camera declines`() = live {
        fake.answers["getAvailableWhiteBalance"] = {
            FakeRemote.error(1, "Not Available Now")
        }
        control.loadWhiteBalances()
        until { state -> state.whiteBalances?.isEmpty() == true }
        assertNull(now.problem)
        fake.answers -= "getAvailableWhiteBalance"
        control.loadWhiteBalances()
        assertNull(now.whiteBalances)
        until { state -> state.whiteBalances?.isNotEmpty() == true }
    }

    @Test
    fun `keeps the white balance while the camera leaves it blank`() = live {
        fake.status =
            fake.status.replace("\"Auto WB\"", "\"\"").replace("\"1/80\",\"sh", "\"1/60\",\"sh")
        until { state -> state.status?.shutterSpeed == "1/60" }
        assertEquals("Auto WB", now.status?.whiteBalance)
    }

    @Test
    fun `keeps the choices while a busy camera sends none`() = live {
        val before = now.status!!
        val full = fake.status
        fake.status =
            full.replace(Regex("(\"(iso|shutter|fNumber)\\w*Candidates\":)\\[[^]]*]")) { match ->
                match.groupValues[1] + "[]"
            }
        assertNotEquals(full, fake.status)
        isoIs("400") // To see when it has arrived.
        until { state -> state.status?.iso == "400" }
        assertEquals(before.isoChoices, now.status?.isoChoices)
        assertEquals(before.shutterSpeedChoices, now.status?.shutterSpeedChoices)
        assertEquals(before.apertureChoices, now.status?.apertureChoices)

        // In another mode, the old ones may be wrong.
        fake.status = fake.status.replace("\"Manual\"", "\"Intelligent Auto\"")
        until { state -> state.status?.isoChoices?.isEmpty() == true }
    }

    @Test
    fun `sends a setting only once if all goes well`() = live {
        control.set(SettingChange.Exposure(-15))
        untilTakenOver(-15)
        control.set(SettingChange.Exposure(0))
        untilTakenOver(0)
        delay(300.milliseconds)
        assertEquals(listOf("-15", "0"), sent("setExposureCompensation"))
    }

    @Test
    fun `sends the newest value as soon as the camera has answered`() = live {
        // It would never report this one, so waiting for that would take long.
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(-15))
        untilCalled("setExposureCompensation")
        for (step in listOf(-9, -3, 0, 3)) control.set(SettingChange.Exposure(step))
        fake.ignored.clear()
        untilTakenOver(3)
        assertEquals(listOf("-15", "3"), sent("setExposureCompensation"))
    }

    @Test
    fun `changes the exposure compensation of a camera without the newer status`() {
        fake.close()
        fake = FakeRemote(Model.A5100)
        live {
            control.set(SettingChange.Exposure(-9))
            untilTakenOver(-9)
            control.set(SettingChange.Exposure(0))
            untilTakenOver(0)
        }
    }

    @Test
    fun `asks a busy camera for the white balances again`() = live {
        fake.answers["getAvailableWhiteBalance"] = { attempt ->
            if (attempt == 1) declined else """{"id":1,"result":[{},[]]}"""
        }
        control.loadWhiteBalances()
        untilCalled("getAvailableWhiteBalance", times = 3)
        fake.answers -= "getAvailableWhiteBalance"
        until { state -> state.whiteBalances == WhiteBalance.entries }
        // And keeps the known ones if that doesn't help.
        fake.answers["getAvailableWhiteBalance"] = { declined }
        control.loadWhiteBalances()
        delay(500.milliseconds)
        assertEquals(WhiteBalance.entries, now.whiteBalances)
    }

    @Test
    fun `keeps the exposure compensation while the camera leaves it out`() = live {
        control.set(SettingChange.Exposure(6))
        untilTakenOver(6)
        val whole = fake.status
        fake.status =
            whole.replace(
                Regex("""\{[^{}]*"type":\s*"exposureCompensation"[^{}]*}"""),
                "null",
            )
        until { state -> state.status?.exposureCompensation?.canChange == false }
        assertEquals(6, step)
        fake.status = whole
        until { state -> state.status?.exposureCompensation?.canChange == true }
    }
}
