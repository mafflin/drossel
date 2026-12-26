package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.Focus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** Long enough to see the self-timer count down once. */
private const val COUNTDOWN_MS = 1_300L

class RemotePhotoTest : RemoteControlTestSetup() {
    private fun focusIs(focus: String) {
        fake.status =
            fake.status.replace(
                Regex("\"focusStatus\":\\s*\"[\\w ]+\""),
                "\"focusStatus\":\"$focus\"",
            )
    }

    @Test
    fun `takes a photo while the settings load`() {
        fake.leaveOut("whiteBalance")
        live {
            control.takePhoto()
            until { state -> state.result == Outcome.TAKEN }
            assertTrue(now.isLoadingSettings)
        }
    }

    @Test
    fun `takes a photo and says so for a moment`() = live {
        control.takePhoto()
        assertTrue(now.isShooting)
        until { state -> !state.isShooting }
        assertEquals(Outcome.TAKEN, now.result)
        until { state -> state.result == null }
        assertEquals(1, fake.calls.count { call -> call == "actTakePicture" })
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `a second press doesn't take a second photo`() = live {
        fake.answers["actTakePicture"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.takePhoto()
        control.takePhoto()
        control.holdFocus()
        until { state -> !state.isShooting }
        assertEquals(1, fake.calls.count { call -> call == "actTakePicture" })
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `holds the focus, shoots and lets go`() = live {
        focusIs("Focused")
        control.holdFocus()
        until { state -> state.status?.focus == Focus.FOCUSED }
        assertTrue(now.isFocusHeld)
        control.takePhoto()
        untilCalled("cancelHalfPressShutter")
        until { state -> !state.isShooting }
        val steps =
            fake.calls.filter { call ->
                call in setOf("actHalfPressShutter", "actTakePicture", "cancelHalfPressShutter")
            }
        assertEquals(
            listOf("actHalfPressShutter", "actTakePicture", "cancelHalfPressShutter"),
            steps,
        )
        assertFalse(now.isFocusHeld)
    }

    @Test
    fun `lets go of the focus without a photo`() = live {
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertFalse(now.isFocusHeld)
        assertFalse("actTakePicture" in fake.calls)
    }

    @Test
    fun `lets go of the focus when leaving`() {
        live {
            control.holdFocus()
            untilCalled("actHalfPressShutter")
        }
        assertTrue("cancelHalfPressShutter" in fake.calls)
    }

    @Test
    fun `says for a moment that it couldn't focus`() = live {
        fake.answers["actTakePicture"] = {
            FakeRemote.error(FakeRemote.SHOOTING_FAILED, "Shooting Fail")
        }
        control.takePhoto()
        until { state -> state.result == Outcome.NO_FOCUS }
        until { state -> state.result == null }
        assertTrue(now.canShoot)
        assertNull(now.problem)
    }

    @Test
    fun `says when the camera declines`() = live {
        fake.answers["actTakePicture"] = { FakeRemote.error(1, "Any") }
        control.takePhoto()
        until { state -> state.result == Outcome.DECLINED }
    }

    @Test
    fun `stays connected if only the reply to the shutter got lost`() = live {
        fake.loses = { method, _ -> method == "actTakePicture" }
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        control.takePhoto()
        until { state -> state.result == Outcome.UNSURE }
        untilCalled("cancelHalfPressShutter")
        until { state -> state.result == null }
        assertTrue(now.canShoot)
        assertNull(now.problem)
        assertEquals(1, fake.calls.count { call -> call == "actTakePicture" })
    }

    @Test
    fun `counts down with the self-timer`() = live {
        fake.answers["actTakePicture"] = {
            Thread.sleep(COUNTDOWN_MS)
            FakeRemote.OK
        }
        fake.status =
            fake.status.replace(Regex("\"currentSelfTimer\":\\s*0"), "\"currentSelfTimer\":2")
        until { state -> state.status?.selfTimer == 2 }
        control.takePhoto()
        until { state -> state.countdown == 2 }
        until { state -> state.countdown == 1 }
        until { state -> !state.isShooting }
        assertNull(now.countdown)
    }

    @Test
    fun `still lets go of the focus if the reply to holding it got lost`() = live {
        fake.loses = { method, _ -> method == "actHalfPressShutter" }
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        delay(100.milliseconds)
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertNull(now.problem)
        until { state -> state.canShoot }
    }

    @Test
    fun `counts down with the self-timer that the camera really has`() = live {
        fake.ignored += "setSelfTimer"
        fake.answers["actTakePicture"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.Timer(10))
        control.takePhoto()
        untilCalled("actTakePicture")
        delay(50.milliseconds)
        assertNull(now.countdown)
    }

    @Test
    fun `holding the focus changes nothing else`() = live {
        val before = now.status!!
        focusIs("Focused")
        control.holdFocus()
        until { state -> state.status?.focus == Focus.FOCUSED }
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
        control.takePhoto()
        until { state -> !state.isShooting }
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
        untilCalled("cancelHalfPressShutter")
        delay(100.milliseconds)
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
    }

    @Test
    fun `counts down after holding the focus too`() = live {
        fake.answers["actTakePicture"] = {
            Thread.sleep(300)
            FakeRemote.OK
        }
        fake.status =
            fake.status.replace(Regex("\"currentSelfTimer\":\\s*0"), "\"currentSelfTimer\":2")
        until { state -> state.status?.selfTimer == 2 }
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        delay(100.milliseconds)
        control.takePhoto()
        until { state -> state.countdown == 2 }
        until { state -> !state.isShooting }
    }

    @Test
    fun `lets go of the focus if the camera can't shoot any more`() = live {
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        fake.status = fake.status.replace("\"actTakePicture\"", "\"startContShooting\"")
        until { state -> state.status?.isContinuous == true }
        control.takePhoto()
        untilCalled("cancelHalfPressShutter")
        assertFalse(now.isFocusHeld)
        assertFalse("actTakePicture" in fake.calls)
    }

    @Test
    fun `can still shoot if the camera won't focus separately`() = live {
        fake.answers["actHalfPressShutter"] = { FakeRemote.error(1, "Any") }
        control.holdFocus()
        until { state -> !state.isFocusHeld }
        control.takePhoto()
        until { state -> state.result == Outcome.TAKEN }
    }

    @Test
    fun `works with a camera that can't focus separately`() {
        fake.close()
        fake = FakeRemote(Model.A5100)
        live {
            assertEquals(false, now.status?.canFocus)
            assertNull(now.status?.focus)
            control.takePhoto()
            until { state -> !state.isShooting }
            assertEquals(Outcome.TAKEN, now.result)
        }
    }
}
