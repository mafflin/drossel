package drossel.camera

import drossel.camera.FakeRemote.Model
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.SocketFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.flow.toList
import okhttp3.OkHttpClient

private const val LOGGED_AS_SLOW_MS = 1_700L

private const val NOT_USED = "Not used"

class RemoteShutterTest : RemoteTestSetup() {
    @Test
    fun `waits long for a photo, but not for the connection`() = run {
        val timeouts = CopyOnWriteArrayList<Int>()
        val sockets =
            object : SocketFactory() {
                override fun createSocket() =
                    object : Socket() {
                        override fun connect(endpoint: SocketAddress, timeout: Int) {
                            timeouts += timeout
                            super.connect(endpoint, timeout)
                        }
                    }

                override fun createSocket(host: String, port: Int) = error(NOT_USED)

                override fun createSocket(host: InetAddress, port: Int) = error(NOT_USED)

                override fun createSocket(
                    host: String,
                    port: Int,
                    localHost: InetAddress,
                    localPort: Int,
                ) = error(NOT_USED)

                override fun createSocket(
                    host: InetAddress,
                    port: Int,
                    localHost: InetAddress,
                    localPort: Int,
                ) = error(NOT_USED)
            }
        val client = OkHttpClient.Builder().socketFactory(sockets).build()
        val timeout = 5.seconds
        val remote = SonyRemote(client, fake(Model.A6400).descriptions, RemoteTiming(timeout))
        remote.connect()
        timeouts.clear()
        remote.takePhoto()
        assertEquals(listOf(timeout.inWholeMilliseconds.toInt()), timeouts.toList())
    }

    @Test
    fun `waits for a long exposure, without taking another photo`() = run {
        val fake = fake(Model.A6400)
        val still = FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing Not Finished")
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            Thread.sleep(LONGER_THAN_TIMEOUT_MS)
            still
        }
        fake.answers[SonyFunction.AWAIT_PHOTO] = { attempt ->
            if (attempt < 3) still else FakeRemote.NO_PHOTO
        }
        val remote = remote(fake).apply { connect() }
        remote.takePhoto()
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
        assertEquals(3, fake.calls.count { call -> call == SonyFunction.AWAIT_PHOTO })
    }

    @Test
    fun `a lost reply during a long exposure doesn't end the wait`() = run {
        val fake = fake(Model.A6400)
        val still = FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing Not Finished")
        fake.answers[SonyFunction.TAKE_PHOTO] = { still }
        fake.answers[SonyFunction.AWAIT_PHOTO] = { attempt ->
            if (attempt < 5) still else FakeRemote.OK
        }
        fake.loses = { method, attempt -> method == SonyFunction.AWAIT_PHOTO && attempt in 2..3 }
        val remote = remote(fake, repeatTime = 1.seconds).apply { connect() }
        remote.takePhoto()
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
        assertEquals(5, fake.calls.count { call -> call == SonyFunction.AWAIT_PHOTO })
        // But not forever.
        fake.loses = { method, _ -> method == SonyFunction.AWAIT_PHOTO }
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertEquals(2, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
    }

    @Test
    fun `doesn't wait twice as long if the camera hangs during a long exposure`() = run {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing")
        }
        fake.answers[SonyFunction.AWAIT_PHOTO] = {
            Thread.sleep(HANG_MS)
            FakeRemote.OK
        }
        val remote =
            SonyRemote(
                descriptions = fake.descriptions,
                timing =
                    RemoteTiming(
                        shootingTimeout = 1.seconds,
                        retryDelay = 10.milliseconds,
                        repeatTime = 1.seconds,
                    ),
            )
        remote.connect()
        val time = measureTime {
            assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        }
        val almostTwice = 1_800.milliseconds
        assertTrue(time < almostTwice, "$time")
    }

    @Test
    fun `doesn't say that a long exposure failed if only its reply got lost`() = run {
        for (code in listOf(1, FakeRemote.SHOOTING_FAILED)) checkLostPhotoReply(code)
    }

    @Test
    fun `says if the camera couldn't focus, declines or sends nonsense`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake).apply { connect() }
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            FakeRemote.error(FakeRemote.SHOOTING_FAILED, "Shooting Fail")
        }
        assertFailsWith<CameraException.NoPhotoTaken> { remote.takePhoto() }
        fake.answers[SonyFunction.TAKE_PHOTO] = { FakeRemote.DECLINED }
        assertEquals(1, assertFailsWith<CameraException.Declined> { remote.takePhoto() }.code)
        fake.answers[SonyFunction.GET_STATUS] = { "<html>" }
        assertFailsWith<CameraException.BadReply> { remote.fetchStatus() }
        fake.answers[SonyFunction.GET_STATUS] = { "[]" }
        assertFailsWith<CameraException.BadReply> { remote.fetchStatus() }
    }

    @Test
    fun `asks again if a reply gets lost, and logs it`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake, repeatTime = 10.seconds).apply { connect() }
        fake.loses = { method, attempt -> method == SonyFunction.GET_STATUS && attempt <= 5 }
        assertEquals("Manual", remote.fetchStatus().exposureMode)
        assertEquals(6, fake.calls.count { call -> call == SonyFunction.GET_STATUS })
        assertEquals(
            5,
            log.count { line -> "getEvent failed after" in line && "Exception" in line },
            "$log",
        )
    }

    @Test
    fun `waits longer for a photo than for a setting, and logs slow requests`() = run {
        val fake = fake(Model.A6400)
        val remote = impatientRemote(fake.descriptions).apply { connect() }
        for (method in listOf(SonyFunction.SET_ISO, SonyFunction.TAKE_PHOTO)) {
            fake.answers[method] = {
                Thread.sleep(LOGGED_AS_SLOW_MS)
                FakeRemote.OK
            }
        }
        assertFailsWith<CameraException.Unreachable> { remote.setIso("400") }
        remote.takePhoto()
        assertEquals(2, log.size, "$log")
        assertTrue("setIsoSpeedRate failed after" in log[0])
        assertTrue("actTakePicture took" in log[1])
        assertTrue(log.all { line -> "0 pictures meanwhile" in line }, "$log")
    }

    @Test
    fun `never repeats what could take another photo`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake, repeatTime = 10.seconds).apply { connect() }
        fake.loses = { _, _ -> true }
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertFailsWith<CameraException.Unreachable> { remote.startBurst() }
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.TAKE_PHOTO })
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.START_CONTINUOUS })
    }

    private suspend fun checkLostPhotoReply(nextCode: Int) {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing")
        }
        fake.answers[SonyFunction.AWAIT_PHOTO] = { FakeRemote.error(nextCode, "No photo") }
        fake.loses = { method, attempt -> method == SonyFunction.AWAIT_PHOTO && attempt == 1 }
        val remote = remote(fake, repeatTime = 1.seconds).apply { connect() }
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertEquals(2, fake.calls.count { call -> call == SonyFunction.AWAIT_PHOTO })
    }
}
