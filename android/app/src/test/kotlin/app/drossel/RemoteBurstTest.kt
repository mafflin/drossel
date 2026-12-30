package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.SonyFunction
import drossel.camera.StatusField
import drossel.camera.StatusValue
import drossel.camera.with
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime
import kotlinx.coroutines.delay

/** Longer than any test takes. */
private const val NEVER_FOCUSED_MS = 60_000L

private val BURST_TIME = 200.milliseconds

/** Requests only time out after 1 or 2 seconds. */
private val LONGEST_STOP = 800.milliseconds

private const val SLOW_STATUS_MS = 50L

/** A bit less than the app waits between two statuses. */
private const val SHORTEST_PAUSE_MS = 15L
private const val PICTURE_INTERVAL_MS = 10L

/** More than the app tries with a camera that's idle. */
private const val MANY_STOPS = 8

private fun nowMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

class RemoteBurstTest : RemoteControlTestSetup() {
    @Test
    fun `a burst goes on while the shutter is held`() = live {
        switchToBurst()

        control.startBurst()

        untilCalled(SonyFunction.START_CONTINUOUS)
        delay(BURST_TIME)
        assertTrue(now.isShooting && now.isBursting)
        assertFalse(SonyFunction.STOP_CONTINUOUS in fake.calls)
        control.stopBurst()
    }

    @Test
    fun `a burst ends when the shutter is let go`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)

        control.stopBurst()

        assertFalse(now.isBursting)
        until { state -> state.result == Outcome.BURST_TAKEN }
        assertTrue(fake.state.burst.hasShot)
        assertEquals(1, fake.count(SonyFunction.STOP_CONTINUOUS))
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `takes single photos again after a burst`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        control.stopBurst()
        until { state -> state.result == Outcome.BURST_TAKEN }
        until { state -> state.canShoot }

        control.set(SettingChange.Burst(isBurst = false))
        untilCalled(SonyFunction.SET_CONTINUOUS, times = 2)
        until { state -> state.result == null }
        control.takePhoto()

        untilCalled(SonyFunction.TAKE_PHOTO)
    }

    @Test
    fun `asks for the status one at a time while a burst is saved, and shows it`() = live {
        switchToBurst()
        val idle = fake.state.status
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        control.stopBurst()
        val pauses = CopyOnWriteArrayList<Long>()
        var end: Long? = null
        fake.answers[SonyFunction.STOP_CONTINUOUS] = {
            fake.answers[SonyFunction.GET_STATUS] = {
                end?.let { lastEnd -> pauses += nowMs() - lastEnd }
                Thread.sleep(SLOW_STATUS_MS)
                end = nowMs()
                idle.with(StatusField.CAMERA, StatusValue.SAVING)
            }
            FakeRemote.OK
        }
        until { state -> state.status?.isIdle == false }
        untilMoreStatuses(MANY_STATUSES)
        val isOneAtATime = pauses.all { pause -> pause >= SHORTEST_PAUSE_MS }
        assertTrue(pauses.size > 2 && isOneAtATime, "$pauses")
        fake.answers[SonyFunction.GET_STATUS] = { idle }
        until { state -> state.result == Outcome.BURST_TAKEN }
        assertEquals(true, now.status?.isIdle)
    }

    @Test
    fun `a short tap waits for a camera that's slow to start focusing`() = live {
        fake.state.burst.idleTime = 100
        fake.state.burst.focusTime = 300
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        until { state -> state.result != null }
        assertEquals(Outcome.BURST_TAKEN, now.result)
        assertTrue(fake.state.burst.hasShot)
    }

    @Test
    fun `says if a burst took no photo`() = live {
        switchToBurst()
        // It focuses all the time, and also winds down for a while after the stop.
        val idle = fake.state.status
        val focusing =
            idle
                .with(StatusField.CAMERA, StatusValue.SAVING)
                .with(StatusField.FOCUS, StatusValue.FOCUSING)
        fake.answers[SonyFunction.GET_STATUS] = { focusing }
        control.startBurst()
        control.stopBurst()
        untilCalled(SonyFunction.STOP_CONTINUOUS)
        untilMoreStatuses()
        assertTrue(now.isShooting)
        fake.answers[SonyFunction.GET_STATUS] = { idle }
        until { state -> state.result != null }
        assertEquals(Outcome.DECLINED, now.result)
    }

    @Test
    fun `a camera that's still idle after the start is told to stop more than once`() = live {
        // It says that there's nothing to stop, because the start is still to come.
        fake.answers[SonyFunction.STOP_CONTINUOUS] = { attempt ->
            if (attempt < 4) FakeRemote.DECLINED else FakeRemote.OK
        }
        fake.answers[SonyFunction.GET_STATUS] = { fake.state.status }
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled(SonyFunction.STOP_CONTINUOUS, times = 4)
    }

    @Test
    fun `an old self-timer doesn't show in a burst`() = live {
        control.set(SettingChange.Timer(10))
        untilCalled(SonyFunction.SET_SELF_TIMER)
        untilMoreStatuses()
        assertEquals(10, now.status?.selfTimer)
        control.set(SettingChange.Burst(isBurst = true))
        assertEquals(0, now.status?.selfTimer)
        untilMoreStatuses(MANY_STATUSES)
        assertTrue(now.shootsBursts)
        assertEquals(0, now.status?.selfTimer)
    }

    @Test
    fun `a burst stops soon even if the reply to its start never comes`() = live {
        fake.loses = { method, _ ->
            if (method == SonyFunction.START_CONTINUOUS) Thread.sleep(HANG_MS)
            false
        }
        checkStopsSoon()
        until { state -> state.canShoot }
        assertEquals(1, fake.count(SonyFunction.START_CONTINUOUS))
    }

    @Test
    fun `a burst stops soon even if the status never comes`() = live {
        fake.loses = { method, _ ->
            val lastAction = fake.calls.lastOrNull { call -> call != SonyFunction.GET_STATUS }
            val isBurst = lastAction == SonyFunction.START_CONTINUOUS
            if (method == SonyFunction.GET_STATUS && isBurst) Thread.sleep(HANG_MS)
            false
        }
        checkStopsSoon()
    }

    @Test
    fun `a live view that breaks off starts again only after the burst`() = live {
        val calls = fake.calls
        fake.loses = { method, attempt ->
            val isDuringBurst = attempt > 2 && SonyFunction.STOP_CONTINUOUS !in calls
            if (method == SonyFunction.START_LIVE_VIEW && isDuringBurst) Thread.sleep(HANG_MS)
            false
        }
        fake.pictures.liveView = {
            while (
                SonyFunction.START_CONTINUOUS !in calls || SonyFunction.STOP_CONTINUOUS in calls
            ) {
                picture(FakeRemote.picture)
                Thread.sleep(PICTURE_INTERVAL_MS)
            }
        }
        control.setWatched(isWatched = false) // So that it uses this live view.
        untilCalled(SonyFunction.STOP_LIVE_VIEW)
        control.setWatched(isWatched = true)
        untilCalled(SonyFunction.START_LIVE_VIEW, times = 2)
        switchToBurst()
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        delay(BURST_TIME) // It breaks off here.
        control.stopBurst()
        val time = measureTime { untilCalled(SonyFunction.STOP_CONTINUOUS) }
        assertTrue(time < LONGEST_STOP, "$time")
        untilCalled(SonyFunction.START_LIVE_VIEW, times = 3)
        assertTrue(
            calls.lastIndexOf(SonyFunction.START_LIVE_VIEW) >
                calls.indexOf(SonyFunction.STOP_CONTINUOUS)
        )
    }

    @Test
    fun `a burst goes on if only the reply to its start got lost`() = live {
        fake.loses = { method, _ -> method == SonyFunction.START_CONTINUOUS }
        switchToBurst()
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        delay(LONGER_THAN_RESENDING)
        assertTrue(now.isBursting)
        assertNull(now.problem)
        control.stopBurst()
        until { state -> state.result == Outcome.BURST_TAKEN }
        assertEquals(1, fake.count(SonyFunction.START_CONTINUOUS))
    }

    @Test
    fun `asks the camera to stop a burst until it accepts that`() = live {
        fake.answers[SonyFunction.STOP_CONTINUOUS] = { attempt ->
            if (attempt < MANY_STOPS) FakeRemote.DECLINED else FakeRemote.OK
        }
        fake.state.burst.focusTime = NEVER_FOCUSED_MS // Only so that it isn't idle.
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled(SonyFunction.STOP_CONTINUOUS, times = MANY_STOPS)
    }

    @Test
    fun `leaving stops a burst`() {
        live {
            switchToBurst()
            control.startBurst()
            untilCalled(SonyFunction.START_CONTINUOUS)
        }
        assertTrue(SonyFunction.STOP_CONTINUOUS in fake.calls)
    }

    @Test
    fun `hiding the app stops a burst`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        control.setWatched(isWatched = false)
        untilCalled(SonyFunction.STOP_CONTINUOUS)
        control.setWatched(isWatched = true)
    }

    private suspend fun switchToBurst() {
        control.set(SettingChange.Burst(isBurst = true))
        assertTrue(now.shootsBursts)
        untilCalled(SonyFunction.SET_CONTINUOUS)
        untilMoreStatuses()
        assertTrue(now.shootsBursts && now.canShoot)
        assertNull(now.result)
    }

    /** Starts a burst, lets go at once, and checks that the stop doesn't wait for a lost reply. */
    private suspend fun checkStopsSoon() {
        switchToBurst()
        control.startBurst()
        untilCalled(SonyFunction.START_CONTINUOUS)
        control.stopBurst()
        val time = measureTime { untilCalled(SonyFunction.STOP_CONTINUOUS) }
        assertTrue(time < LONGEST_STOP, "$time")
        assertNull(now.problem)
    }
}
