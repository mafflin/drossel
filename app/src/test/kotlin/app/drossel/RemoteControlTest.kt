package app.drossel

import drossel.camera.FakeRemote
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private val GIVING_UP_TIMEOUT = 10.seconds

private const val LONGER_THAN_LEAVING_MS = 4_000L

class RemoteControlTest : RemoteControlTestSetup() {
    private fun failToOpen(): Remote = runBlocking {
        control.setWatched(true)
        withTimeout(TIMEOUT) { control.open(camera) }
        assertEquals(0, wifi.open)
        now
    }

    @Test
    fun `connects and shows what the camera sees`() {
        var used = 0
        runBlocking {
            control.setWatched(true)
            val job = launch { control.open(camera) { used++ } }
            until { state -> state.isLive }
            assertNotNull(now.status)
            assertContentEquals(FakeRemote.picture, control.picture.value)
            job.cancelAndJoin()
        }
        assertEquals(1, used)
        assertTrue("stopLiveview" in fake.calls)
    }

    @Test
    fun `says when the Wi-Fi can't be joined`() {
        wifi.works = false
        val remote = failToOpen()
        assertEquals(Problem.WIFI to Step.JOIN, remote.problem to remote.step)
    }

    @Test
    fun `says when the camera is in another mode`() {
        fake.description = null
        val remote = failToOpen()
        assertEquals(Problem.WRONG_MODE to Step.FIND, remote.problem to remote.step)
    }

    @Test
    fun `gives up on a camera that doesn't answer`() {
        fake.stopAnswering()
        assertEquals(Problem.NO_ANSWER, failToOpen().problem)
    }

    @Test
    fun `can try again after a problem`() {
        val description = fake.description
        fake.description = null
        failToOpen()
        fake.description = description
        live { assertNull(now.problem) }
    }

    @Test
    fun `waits until the camera has sent all settings`() {
        val whole = fake.status
        fake.leaveOut("whiteBalance", "fNumber", "isoSpeedRate")
        val partial = fake.status
        fake.answers["getEvent"] = { attempt -> if (attempt < 3) partial else whole }
        live {
            assertTrue(now.isLoadingSettings)
            assertTrue(now.canShoot)
            until { state -> !state.isLoadingSettings }
            assertEquals("AUTO", now.status?.iso)
            assertEquals(3, fake.calls.count { call -> call == "getEvent" })
            val line = log.single()
            assertTrue("3 replies. Late: [fNumber, isoSpeedRate, whiteBalance]" in line, line)
        }
    }

    @Test
    fun `doesn't wait for settings that never come`() {
        fake.leaveOut("whiteBalance")
        live {
            assertTrue(now.isLoadingSettings)
            until { state -> !state.isLoadingSettings }
            assertEquals(10, fake.calls.count { call -> call == "getEvent" })
            assertTrue("missing: [whiteBalance]" in log.single(), "$log")
        }
    }

    @Test
    fun `settings that are there at once don't need loading`() = live {
        assertFalse(now.isLoadingSettings)
        assertEquals(emptyList(), log.toList())
    }

    /** Loses the next replies to status requests, and waits until the camera answers again. */
    private suspend fun loseReplies(count: Int) {
        val lost = AtomicInteger()
        val before = fake.calls.count { call -> call == "getEvent" }
        fake.loses = { method, _ -> method == "getEvent" && lost.getAndIncrement() < count }
        untilCalled("getEvent", times = before + count + 3)
    }

    @Test
    fun `suggests turning off Bluetooth once if the connection is slow`() = live {
        val tips = CopyOnWriteArrayList<Boolean>()
        coroutineScope {
            val watching = launch {
                control.state
                    .map { state -> state?.showsBluetoothTip == true }
                    .distinctUntilChanged()
                    .collect { isShown -> tips += isShown }
            }
            loseReplies(2)
            until { state -> state.showsBluetoothTip }
            assertTrue(now.canShoot)
            until { state -> !state.showsBluetoothTip }
            loseReplies(2)
            delay(100.milliseconds)
            watching.cancelAndJoin()
        }
        assertEquals(listOf(false, true, false), tips.toList())
    }

    @Test
    fun `one lost reply doesn't mean that the connection is slow`() = live {
        loseReplies(1)
        delay(700.milliseconds) // Longer than the time in which two count.
        loseReplies(1)
        delay(100.milliseconds)
        assertFalse(now.showsBluetoothTip)
        assertEquals(emptyList(), log.toList())
    }

    @Test
    fun `doesn't suggest turning off Bluetooth if it's off`() = live {
        hasBluetooth = false
        loseReplies(2)
        delay(100.milliseconds)
        assertFalse(now.showsBluetoothTip)
        assertEquals("The connection is slow, Bluetooth is off", log.first())
    }

    @Test
    fun `doesn't blame Bluetooth if the camera is gone`() = live {
        fake.stopAnswering()
        until { state -> state.problem != null }
        assertTrue("The connection is slow, Bluetooth is on" in log)
        assertFalse(now.showsBluetoothTip)
    }

    @Test
    fun `gives up on a camera that stays away, and logs why`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { state -> state.isLive }
        fake.stopAnswering()
        withTimeout(GIVING_UP_TIMEOUT) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertTrue(log.last().startsWith("Disconnected: The camera isn't answering"), "$log")
    }

    @Test
    fun `leaving doesn't wait long for a camera that hangs`() {
        val hang: (Int) -> String = {
            Thread.sleep(LONGER_THAN_LEAVING_MS)
            FakeRemote.OK
        }
        fake.answers["stopLiveview"] = hang
        fake.answers["cancelHalfPressShutter"] = hang
        runBlocking {
            control.setWatched(true)
            val job = launch { control.open(camera) }
            until { state -> state.isLive }
            control.holdFocus()
            untilCalled("actHalfPressShutter")
            val time = measureTime { job.cancelAndJoin() }
            assertTrue(time < 2.seconds, "took $time")
        }
    }

    @Test
    fun `an old screen that closes late doesn't stop the live view`() = live {
        control.setWatched(true) // The new one,
        control.setWatched(false) // and then the old one.
        delay(200.milliseconds)
        assertFalse("stopLiveview" in fake.calls)
    }

    @Test
    fun `speeds up the Wi-Fi only while connected`() {
        live { assertEquals(1, fast) }
        assertEquals(0, fast)
        fake.stopAnswering()
        failToOpen()
        assertEquals(0, fast)
        wifi.works = false
        failToOpen()
        assertEquals(0, fast)
    }

    @Test
    fun `says when the Wi-Fi is lost`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { state -> state.isLive }
        assertEquals(1, fast)
        wifi.lose()
        withTimeout(TIMEOUT) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertEquals(0, fast)
        assertNotNull(control.picture.value)
        control.takePhoto() // Does nothing.
        assertFalse(now.isShooting)
    }

    @Test
    fun `says when the camera stops answering while taking a photo`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { state -> state.isLive }
        fake.stopAnswering()
        control.takePhoto()
        withTimeout(GIVING_UP_TIMEOUT) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertFalse(now.isShooting)
        assertEquals(0, wifi.open)
    }

    @Test
    fun `stops the live view while nobody is watching`() = live {
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        control.setWatched(false)
        untilCalled("stopLiveview")
        assertTrue("cancelHalfPressShutter" in fake.calls)
        control.setWatched(true)
        untilCalled("startLiveview", times = 2)
        assertNull(now.problem)
    }

    @Test
    fun `rotating the phone doesn't interrupt the live view`() = live {
        control.setWatched(false)
        delay(10.milliseconds)
        control.setWatched(true)
        delay(150.milliseconds)
        assertEquals(1, fake.calls.count { call -> call == "startLiveview" })
        assertFalse("stopLiveview" in fake.calls)
    }
}
