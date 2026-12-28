package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.SonyFunction
import drossel.camera.WhiteBalance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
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
            SonyFunction.SET_WHITE_BALANCE,
            SonyFunction.SET_SHUTTER_SPEED,
            SonyFunction.SET_APERTURE,
            SonyFunction.SET_EXPOSURE_COMPENSATION,
            SonyFunction.SET_ISO,
        )

    @Test
    fun `a photo waits only once for settings that the camera doesn't take over`() = live {
        val before = now.status
        fake.ignored += everyFunction
        everySetting.forEach(control::set)
        control.takePhoto()
        untilCalled(SonyFunction.TAKE_PHOTO)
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
        untilCalled(SonyFunction.TAKE_PHOTO)
        assertEquals(listOf("400"), sentIsos)
    }

    @Test
    fun `sliding off the shutter doesn't make it wait longer for a setting`() = live {
        fake.ignored += SonyFunction.SET_EXPOSURE_COMPENSATION
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        control.releaseFocus()
        untilCalled(SonyFunction.RELEASE_FOCUS)
        assertTrue(sent(SonyFunction.SET_EXPOSURE_COMPENSATION).size <= 2)
        delay(SHORTLY)
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
    }

    @Test
    fun `a photo waits for only one status after a setting`() = live {
        fake.answers[SonyFunction.SET_EXPOSURE_COMPENSATION] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
        control.set(SettingChange.Exposure(6))
        control.takePhoto()
        untilCalled(SonyFunction.TAKE_PHOTO)
        val calls = fake.calls.dropWhile { call -> call != SonyFunction.SET_EXPOSURE_COMPENSATION }
        assertEquals(
            listOf(
                SonyFunction.SET_EXPOSURE_COMPENSATION,
                SonyFunction.GET_STATUS,
                SonyFunction.TAKE_PHOTO,
            ),
            calls.take(3),
        )
    }

    @Test
    fun `quick changes skip the values in between, and a photo waits for the last one`() = live {
        fake.answers[SonyFunction.SET_SHUTTER_SPEED] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled(SonyFunction.SET_SHUTTER_SPEED)
        for (value in listOf("1/125", "1/160", "1/200")) control.set(
            SettingChange.ShutterSpeed(value)
        )
        control.takePhoto()
        until { state -> !state.isShooting }
        assertEquals(listOf("\"1/100\"", "\"1/200\""), sent(SonyFunction.SET_SHUTTER_SPEED))
        assertTrue(
            fake.calls.lastIndexOf(SonyFunction.SET_SHUTTER_SPEED) <
                fake.calls.indexOf(SonyFunction.TAKE_PHOTO)
        )
    }

    @Test
    fun `holding the focus waits for the settings`() = live {
        fake.answers[SonyFunction.SET_SHUTTER_SPEED] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled(SonyFunction.SET_SHUTTER_SPEED)
        control.set(SettingChange.ShutterSpeed("1/200"))
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        assertEquals(listOf("\"1/100\"", "\"1/200\""), sent(SonyFunction.SET_SHUTTER_SPEED))
        assertTrue(
            fake.calls.lastIndexOf(SonyFunction.SET_SHUTTER_SPEED) <
                fake.calls.indexOf(SonyFunction.HOLD_FOCUS)
        )
    }

    @Test
    fun `doesn't focus if it's let go before the settings are sent`() = live {
        fake.answers[SonyFunction.SET_SHUTTER_SPEED] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled(SonyFunction.SET_SHUTTER_SPEED)
        control.holdFocus()
        control.releaseFocus()
        untilCalled(SonyFunction.RELEASE_FOCUS)
        assertFalse(SonyFunction.HOLD_FOCUS in fake.calls)
    }
}
