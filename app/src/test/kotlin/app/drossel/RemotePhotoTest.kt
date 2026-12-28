package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.Focus
import drossel.camera.SonyFunction
import drossel.camera.StatusEntry
import drossel.camera.StatusField
import drossel.camera.StatusValue
import drossel.camera.offerOnlyBursts
import drossel.camera.show
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay

/** Long enough to see the self-timer count down once. */
private const val COUNTDOWN_MS = 1_300L

/** Long enough to see the self-timer start. */
private const val COUNTDOWN_START_MS = 300L

class RemotePhotoTest : RemoteControlTestSetup() {
    @Test
    fun `takes a photo while the settings load`() {
        fake.leaveOut(StatusEntry.WHITE_BALANCE)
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
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
        assertFalse(SonyFunction.HOLD_FOCUS in fake.calls)
    }

    @Test
    fun `a second press doesn't take a second photo`() = live {
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
        control.takePhoto()
        control.takePhoto()
        control.holdFocus()
        until { state -> !state.isShooting }
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
        assertFalse(SonyFunction.HOLD_FOCUS in fake.calls)
    }

    @Test
    fun `holds the focus, shoots and lets go`() = live {
        fake.show(StatusField.FOCUS, StatusValue.FOCUSED)
        control.holdFocus()
        until { state -> state.status?.focus == Focus.FOCUSED }
        assertTrue(now.isFocusHeld)
        control.takePhoto()
        untilCalled(SonyFunction.RELEASE_FOCUS)
        until { state -> !state.isShooting }
        val steps =
            fake.calls.filter { call ->
                call in
                    setOf(
                        SonyFunction.HOLD_FOCUS,
                        SonyFunction.TAKE_PHOTO,
                        SonyFunction.RELEASE_FOCUS,
                    )
            }
        assertEquals(
            listOf(SonyFunction.HOLD_FOCUS, SonyFunction.TAKE_PHOTO, SonyFunction.RELEASE_FOCUS),
            steps,
        )
        assertFalse(now.isFocusHeld)
    }

    @Test
    fun `lets go of the focus without a photo`() = live {
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        control.releaseFocus()
        untilCalled(SonyFunction.RELEASE_FOCUS)
        assertFalse(now.isFocusHeld)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `lets go of the focus when leaving`() {
        live {
            control.holdFocus()
            untilCalled(SonyFunction.HOLD_FOCUS)
        }
        assertTrue(SonyFunction.RELEASE_FOCUS in fake.calls)
    }

    @Test
    fun `says for a moment that it couldn't focus`() = live {
        fake.answers[SonyFunction.TAKE_PHOTO] = {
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
        fake.answers[SonyFunction.TAKE_PHOTO] = { FakeRemote.DECLINED }
        control.takePhoto()
        until { state -> state.result == Outcome.DECLINED }
    }

    @Test
    fun `stays connected if only the reply to the shutter got lost`() = live {
        fake.loses = { method, _ -> method == SonyFunction.TAKE_PHOTO }
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        control.takePhoto()
        until { state -> state.result == Outcome.UNSURE }
        untilCalled(SonyFunction.RELEASE_FOCUS)
        until { state -> state.result == null }
        assertTrue(now.canShoot)
        assertNull(now.problem)
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
    }

    @Test
    fun `counts down with the self-timer`() = live {
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            Thread.sleep(COUNTDOWN_MS)
            FakeRemote.OK
        }
        fake.show(StatusField.SELF_TIMER, 2)
        until { state -> state.status?.selfTimer == 2 }
        control.takePhoto()
        until { state -> state.countdown == 2 }
        until { state -> state.countdown == 1 }
        until { state -> !state.isShooting }
        assertNull(now.countdown)
    }

    @Test
    fun `still lets go of the focus if the reply to holding it got lost`() = live {
        fake.loses = { method, _ -> method == SonyFunction.HOLD_FOCUS }
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        delay(SEVERAL_STATUSES)
        control.releaseFocus()
        untilCalled(SonyFunction.RELEASE_FOCUS)
        assertNull(now.problem)
        until { state -> state.canShoot }
    }

    @Test
    fun `counts down with the self-timer that the camera really has`() = live {
        fake.ignored += SonyFunction.SET_SELF_TIMER
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            Thread.sleep(SLOW_ANSWER_MS)
            FakeRemote.OK
        }
        control.set(SettingChange.Timer(10))
        control.takePhoto()
        untilCalled(SonyFunction.TAKE_PHOTO)
        delay(SHORTLY)
        assertNull(now.countdown)
    }

    @Test
    fun `holding the focus changes nothing else`() = live {
        val before = now.status!!
        fake.show(StatusField.FOCUS, StatusValue.FOCUSED)
        control.holdFocus()
        until { state -> state.status?.focus == Focus.FOCUSED }
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
        control.takePhoto()
        until { state -> !state.isShooting }
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
        untilCalled(SonyFunction.RELEASE_FOCUS)
        delay(SEVERAL_STATUSES)
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
    }

    @Test
    fun `counts down after holding the focus too`() = live {
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            Thread.sleep(COUNTDOWN_START_MS)
            FakeRemote.OK
        }
        fake.show(StatusField.SELF_TIMER, 2)
        until { state -> state.status?.selfTimer == 2 }
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        delay(SEVERAL_STATUSES)
        control.takePhoto()
        until { state -> state.countdown == 2 }
        until { state -> !state.isShooting }
    }

    @Test
    fun `lets go of the focus if the camera can't shoot any more`() = live {
        control.holdFocus()
        untilCalled(SonyFunction.HOLD_FOCUS)
        fake.offerOnlyBursts()
        until { state -> state.status?.isContinuous == true }
        control.takePhoto()
        untilCalled(SonyFunction.RELEASE_FOCUS)
        assertFalse(now.isFocusHeld)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `can still shoot if the camera won't focus separately`() = live {
        fake.answers[SonyFunction.HOLD_FOCUS] = { FakeRemote.DECLINED }
        control.holdFocus()
        until { state -> !state.isFocusHeld }
        control.takePhoto()
        until { state -> state.result == Outcome.TAKEN }
    }
}
