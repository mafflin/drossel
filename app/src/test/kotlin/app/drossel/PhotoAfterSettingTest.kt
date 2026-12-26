package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.WhiteBalance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

class PhotoAfterSettingTest : RemoteControlTestSetup() {
    private val everySetting =
        listOf(
            SettingChange.Balance(WhiteBalance.SHADE),
            SettingChange.ShutterSpeed("1/250"),
            SettingChange.Aperture("8.0"),
            SettingChange.Exposure(6),
            SettingChange.Iso("400"),
        )
    private val everyFunction =
        listOf(
            "setWhiteBalance",
            "setShutterSpeed",
            "setFNumber",
            "setExposureCompensation",
            "setIsoSpeedRate",
        )

    @Test
    fun `a photo waits only once for settings that the camera doesn't take over`() = live {
        val before = now.status
        fake.ignored += everyFunction
        everySetting.forEach(control::set)
        control.takePhoto()
        untilCalled("actTakePicture")
        // Without the common limit, each one would be sent at least twice.
        assertTrue(everyFunction.sumOf { method -> sent(method).size } <= everyFunction.size + 2)
        until { state -> !state.isShooting }
        assertEquals(before, now.status)
        assertEquals(Outcome.NOT_CHANGED, now.result) // Rather than that the photo was taken.
    }

    @Test
    fun `a photo doesn't wait longer for a setting changed while holding the shutter`() = live {
        fake.ignored += everyFunction
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        control.set(SettingChange.Iso("400"))
        control.takePhoto()
        untilCalled("actTakePicture")
        assertEquals(listOf("400"), sentIsos)
    }

    @Test
    fun `sliding off the shutter doesn't make it wait longer for a setting`() = live {
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertTrue(sent("setExposureCompensation").size <= 2)
        delay(50.milliseconds)
        control.holdFocus()
        untilCalled("actHalfPressShutter")
    }

    @Test
    fun `a photo waits for only one status after a setting`() = live {
        fake.answers["setExposureCompensation"] = {
            Thread.sleep(200) // Long enough for the regular status to be due.
            FakeRemote.OK
        }
        control.set(SettingChange.Exposure(6))
        control.takePhoto()
        untilCalled("actTakePicture")
        val calls = fake.calls.dropWhile { call -> call != "setExposureCompensation" }
        assertEquals(
            listOf("setExposureCompensation", "getEvent", "actTakePicture"),
            calls.take(3),
        )
    }

    @Test
    fun `quick changes skip the values in between, and a photo waits for the last one`() = live {
        fake.answers["setShutterSpeed"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled("setShutterSpeed")
        for (value in listOf("1/125", "1/160", "1/200")) control.set(
            SettingChange.ShutterSpeed(value)
        )
        control.takePhoto()
        until { state -> !state.isShooting }
        assertEquals(listOf("\"1/100\"", "\"1/200\""), sent("setShutterSpeed"))
        assertTrue(fake.calls.lastIndexOf("setShutterSpeed") < fake.calls.indexOf("actTakePicture"))
    }

    @Test
    fun `holding the focus waits for the settings`() = live {
        fake.answers["setShutterSpeed"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled("setShutterSpeed")
        control.set(SettingChange.ShutterSpeed("1/200"))
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        assertEquals(listOf("\"1/100\"", "\"1/200\""), sent("setShutterSpeed"))
        assertTrue(
            fake.calls.lastIndexOf("setShutterSpeed") < fake.calls.indexOf("actHalfPressShutter")
        )
    }

    @Test
    fun `doesn't focus if it's let go before the settings are sent`() = live {
        fake.answers["setShutterSpeed"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled("setShutterSpeed")
        control.holdFocus()
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertFalse("actHalfPressShutter" in fake.calls)
    }
}
