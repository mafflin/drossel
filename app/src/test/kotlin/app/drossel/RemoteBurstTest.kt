package app.drossel

import drossel.camera.FakeRemote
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

private fun nowMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

class RemoteBurstTest : RemoteControlTestSetup() {
    private suspend fun switchToBurst() {
        control.set(SettingChange.Burst(true))
        assertTrue(now.isBurst)
        untilCalled("setContShootingMode")
        delay(100.milliseconds)
        assertTrue(now.isBurst && now.canShoot)
        assertNull(now.result)
    }

    @Test
    fun `shoots a burst until the shutter is let go`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        delay(200.milliseconds)
        assertTrue(now.isShooting && now.isBursting)
        assertFalse("stopContShooting" in fake.calls)
        control.stopBurst()
        assertFalse(now.isBursting)
        until { state -> state.result == Outcome.BURST_TAKEN }
        assertTrue(fake.hasShot)
        assertEquals(1, fake.calls.count { call -> call == "stopContShooting" })
        assertFalse("actTakePicture" in fake.calls)
        until { state -> state.canShoot }
        control.set(SettingChange.Burst(false))
        untilCalled("setContShootingMode", times = 2)
        until { state -> state.result == null }
        control.takePhoto()
        untilCalled("actTakePicture")
    }

    @Test
    fun `asks for the status one at a time while a burst is saved, and shows it`() = live {
        switchToBurst()
        val idle = fake.status
        control.startBurst()
        delay(100.milliseconds)
        control.stopBurst()
        val pauses = CopyOnWriteArrayList<Long>()
        var end: Long? = null
        fake.answers["stopContShooting"] = {
            fake.answers["getEvent"] = {
                end?.let { lastEnd -> pauses += nowMs() - lastEnd }
                Thread.sleep(50)
                end = nowMs()
                idle.replace("\"IDLE\"", "\"StillCapturing\"")
            }
            FakeRemote.OK
        }
        until { state -> state.status?.isIdle == false }
        delay(400.milliseconds)
        assertTrue(pauses.size > 2 && pauses.all { pause -> pause >= 15 }, "$pauses")
        fake.answers["getEvent"] = { idle }
        until { state -> state.result == Outcome.BURST_TAKEN }
        assertEquals(true, now.status?.isIdle)
    }

    @Test
    fun `a short tap still takes a photo in a burst`() = live {
        fake.focusTime = 200
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        until { state -> state.result != null }
        assertEquals(Outcome.BURST_TAKEN, now.result)
        assertTrue(fake.hasShot)
    }

    @Test
    fun `a short tap waits for a camera that's slow to start focusing`() = live {
        fake.idleTime = 100
        fake.focusTime = 300
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        until { state -> state.result != null }
        assertEquals(Outcome.BURST_TAKEN, now.result)
        assertTrue(fake.hasShot)
    }

    @Test
    fun `says if a burst took no photo`() = live {
        switchToBurst()
        // It focuses all the time, and also winds down for a while after the stop.
        val idle = fake.status
        val focusing =
            idle
                .replace("\"IDLE\"", "\"StillCapturing\"")
                .replace(Regex("\"focusStatus\":\\s*\"[\\w ]+\""), "\"focusStatus\":\"Focusing\"")
        fake.answers["getEvent"] = { focusing }
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting")
        delay(100.milliseconds)
        assertTrue(now.isShooting)
        fake.answers["getEvent"] = { idle }
        until { state -> state.result != null }
        assertEquals(Outcome.DECLINED, now.result)
    }

    @Test
    fun `a camera that's still idle after the start is told to stop more than once`() = live {
        // It says that there's nothing to stop, because the start is still to come.
        fake.answers["stopContShooting"] = { attempt ->
            if (attempt < 4) declined else FakeRemote.OK
        }
        fake.answers["getEvent"] = { fake.status }
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting", times = 4)
    }

    @Test
    fun `an old self-timer doesn't show in a burst`() = live {
        control.set(SettingChange.Timer(10))
        untilCalled("setSelfTimer")
        delay(100.milliseconds)
        assertEquals(10, now.status?.selfTimer)
        control.set(SettingChange.Burst(true))
        assertEquals(0, now.status?.selfTimer)
        delay(200.milliseconds)
        assertTrue(now.isBurst)
        assertEquals(0, now.status?.selfTimer)
    }

    /** Starts a burst, lets go at once, and checks that the stop doesn't wait for a lost reply. */
    private suspend fun checkStopsSoon() {
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        control.stopBurst()
        val time = measureTime { untilCalled("stopContShooting") }
        assertTrue(time < 800.milliseconds, "$time") // Requests time out after 1 or 2 seconds.
        assertNull(now.problem)
    }

    @Test
    fun `a burst stops soon even if the reply to its start never comes`() = live {
        fake.loses = { method, _ ->
            if (method == "startContShooting") Thread.sleep(HANG_MS)
            false
        }
        checkStopsSoon()
        until { state -> state.canShoot }
        assertEquals(1, fake.calls.count { call -> call == "startContShooting" })
    }

    @Test
    fun `a burst stops soon even if the status never comes`() = live {
        fake.loses = { method, _ ->
            val lastAction = fake.calls.lastOrNull { call -> call != "getEvent" }
            if (method == "getEvent" && lastAction == "startContShooting") Thread.sleep(HANG_MS)
            false
        }
        checkStopsSoon()
    }

    @Test
    fun `a live view that breaks off starts again only after the burst`() = live {
        val calls = fake.calls
        fake.loses = { method, attempt ->
            val isDuringBurst = attempt > 2 && "stopContShooting" !in calls
            if (method == "startLiveview" && isDuringBurst) Thread.sleep(HANG_MS)
            false
        }
        fake.liveView = {
            while ("startContShooting" !in calls || "stopContShooting" in calls) {
                picture(FakeRemote.picture)
                Thread.sleep(10)
            }
        }
        control.setWatched(false) // So that it uses this live view.
        untilCalled("stopLiveview")
        control.setWatched(true)
        untilCalled("startLiveview", times = 2)
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        delay(200.milliseconds) // It breaks off here.
        control.stopBurst()
        val time = measureTime { untilCalled("stopContShooting") }
        assertTrue(time < 800.milliseconds, "$time")
        untilCalled("startLiveview", times = 3)
        assertTrue(calls.lastIndexOf("startLiveview") > calls.indexOf("stopContShooting"))
    }

    @Test
    fun `a burst goes on if only the reply to its start got lost`() = live {
        fake.loses = { method, _ -> method == "startContShooting" }
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        delay(300.milliseconds)
        assertTrue(now.isBursting)
        assertNull(now.problem)
        control.stopBurst()
        until { state -> state.result == Outcome.BURST_TAKEN }
        assertEquals(1, fake.calls.count { call -> call == "startContShooting" })
    }

    @Test
    fun `a burst ends even if the camera never gets to shoot`() = live {
        fake.focusTime = NEVER_FOCUSED_MS
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting")
    }

    @Test
    fun `asks the camera to stop a burst until it accepts that`() = live {
        fake.answers["stopContShooting"] = { attempt ->
            if (attempt < 4) declined else FakeRemote.OK
        }
        fake.focusTime = NEVER_FOCUSED_MS // Only so that it isn't idle.
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting", times = 4)
    }

    @Test
    fun `leaving stops a burst`() {
        live {
            switchToBurst()
            control.startBurst()
            untilCalled("startContShooting")
        }
        assertTrue("stopContShooting" in fake.calls)
    }

    @Test
    fun `hiding the app stops a burst`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        control.setWatched(false)
        untilCalled("stopContShooting")
        control.setWatched(true)
    }
}
