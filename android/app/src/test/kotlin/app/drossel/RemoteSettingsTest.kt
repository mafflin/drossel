package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.RemoteStatus
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import drossel.camera.StatusField
import drossel.camera.WhiteBalance
import drossel.camera.offer
import drossel.camera.show
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** Longer than the app keeps asking for the white balances. */
private val LONGER_THAN_ASKING = 500.milliseconds

class RemoteSettingsTest : RemoteControlTestSetup() {
    @Test
    fun `shows changed settings at once and sends them to the camera`() = live {
        control.set(SettingChange.Exposure(-4))
        control.set(SettingChange.Timer(5))
        control.set(SettingChange.Aperture("8.0"))
        control.set(SettingChange.ShutterSpeed("1/250"))
        control.set(SettingChange.Iso("400"))
        assertEquals(-4 to 5, now.status?.exposureCompensation?.step to now.status?.selfTimer)
        assertEquals(
            listOf("8.0", "1/250", "400"),
            now.status?.run { listOf(aperture, shutterSpeed, iso) },
        )

        untilCalled(SonyFunction.SET_ISO)

        assertEquals(listOf("-4"), sent(SonyFunction.SET_EXPOSURE_COMPENSATION))
        assertEquals(listOf("5"), sent(SonyFunction.SET_SELF_TIMER))
        assertEquals(listOf("\"8.0\""), sent(SonyFunction.SET_APERTURE))
        assertEquals(listOf("\"1/250\""), sent(SonyFunction.SET_SHUTTER_SPEED))
        assertEquals(listOf("\"400\""), sent(SonyFunction.SET_ISO))
    }

    @Test
    fun `quick timer changes add up`() = live {
        repeat(2) { control.setNextTimer() }

        assertEquals(5, now.status?.selfTimer) // Of 0, 2, 5 and 10 seconds.
    }

    @Test
    fun `the timer stays off right after switching to bursts`() = live {
        control.set(SettingChange.Burst(isBurst = true))

        control.setNextTimer()

        assertEquals(RemoteStatus.TIMER_OFF, now.status?.selfTimer)
    }

    @Test
    fun `loads the white balances and sends the chosen one`() = live {
        assertNull(now.whiteBalances)
        control.loadWhiteBalances()
        until { state -> state.whiteBalances == WhiteBalance.entries }
        control.set(SettingChange.Balance(WhiteBalance.CLOUDY))
        assertEquals("Cloudy", now.status?.whiteBalance)
        untilCalled(SonyFunction.SET_WHITE_BALANCE)
        assertEquals(listOf("\"Cloudy\",false,-1"), sent(SonyFunction.SET_WHITE_BALANCE))
    }

    @Test
    fun `has no white balances if the camera declines`() = live {
        fake.answers[SonyFunction.GET_WHITE_BALANCES] = {
            FakeRemote.DECLINED
        }
        control.loadWhiteBalances()
        until { state -> state.whiteBalances?.isEmpty() == true }
        assertNull(now.problem)
        fake.answers -= SonyFunction.GET_WHITE_BALANCES
        control.loadWhiteBalances()
        assertNull(now.whiteBalances)
        until { state -> state.whiteBalances?.isNotEmpty() == true }
    }

    @Test
    fun `keeps the white balance while the camera leaves it blank`() = live {
        fake.show(StatusField.WHITE_BALANCE, "")
        fake.show(StatusField.SHUTTER_SPEED, "1/60")
        until { state -> state.status?.shutterSpeed == "1/60" }
        assertEquals("Auto WB", now.status?.whiteBalance)
    }

    @Test
    fun `keeps the choices while a busy camera sends none`() = live {
        val before = now.status!!
        val full = fake.state.status
        for (entry in listOf(StatusEntry.ISO, StatusEntry.SHUTTER_SPEED, StatusEntry.APERTURE)) {
            fake.offer(entry, choices = emptyList())
        }
        assertNotEquals(full, fake.state.status)
        fake.show(StatusField.ISO, "400") // To see when it has arrived.
        until { state -> state.status?.iso == "400" }
        assertEquals(before.isoChoices, now.status?.isoChoices)
        assertEquals(before.shutterSpeedChoices, now.status?.shutterSpeedChoices)
        assertEquals(before.apertureChoices, now.status?.apertureChoices)

        // In another mode, the old ones may be wrong.
        fake.show(StatusField.EXPOSURE_MODE, "Intelligent Auto")
        until { state -> state.status?.isoChoices?.isEmpty() == true }
    }

    @Test
    fun `sends a setting only once if all goes well`() = live {
        control.set(SettingChange.Exposure(-15))
        untilTakenOver(-15)
        control.set(SettingChange.Exposure(0))
        untilTakenOver(0)
        delay(LONGER_THAN_RESENDING)
        assertEquals(listOf("-15", "0"), sent(SonyFunction.SET_EXPOSURE_COMPENSATION))
    }

    @Test
    fun `sends the newest value as soon as the camera has answered`() = live {
        // It would never report this one, so waiting for that would take long.
        fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
        control.set(SettingChange.Exposure(-15))
        untilCalled(SonyFunction.SET_EXPOSURE_COMPENSATION)
        for (step in listOf(-9, -3, 0, 3)) control.set(SettingChange.Exposure(step))
        fake.ignored.clear()
        untilTakenOver(3)
        assertEquals(listOf("-15", "3"), sent(SonyFunction.SET_EXPOSURE_COMPENSATION))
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
        fake.answers[SonyFunction.GET_WHITE_BALANCES] = { attempt ->
            if (attempt == 1) FakeRemote.DECLINED else """{"id":1,"result":[{},[]]}"""
        }
        control.loadWhiteBalances()
        untilCalled(SonyFunction.GET_WHITE_BALANCES, times = 3)
        fake.answers -= SonyFunction.GET_WHITE_BALANCES
        until { state -> state.whiteBalances == WhiteBalance.entries }
        // And keeps the known ones if that doesn't help.
        fake.answers[SonyFunction.GET_WHITE_BALANCES] = { FakeRemote.DECLINED }
        control.loadWhiteBalances()
        delay(LONGER_THAN_ASKING)
        assertEquals(WhiteBalance.entries, now.whiteBalances)
    }

    @Test
    fun `stays connected if the camera can't list its white balances`() = live {
        fake.answers[SonyFunction.GET_WHITE_BALANCES] = { "broken" }
        control.loadWhiteBalances()
        until { state -> state.whiteBalances?.isEmpty() == true }
        assertNull(now.problem)
        assertTrue(now.canShoot)
    }

    @Test
    fun `keeps the exposure compensation while the camera leaves it out`() = live {
        control.set(SettingChange.Exposure(6))
        untilTakenOver(6)
        val whole = fake.state.status
        fake.state.leaveOut(StatusEntry.EXPOSURE_COMPENSATION)
        until { state -> state.status?.exposureCompensation?.canChange == false }
        assertEquals(6, step)
        fake.state.status = whole
        until { state -> state.status?.exposureCompensation?.canChange == true }
    }
}
