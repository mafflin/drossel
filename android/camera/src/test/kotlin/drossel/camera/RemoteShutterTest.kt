package drossel.camera

import drossel.camera.FakeRemote.Model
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
private const val LOST_STATUSES = 5

class RemoteShutterTest : RemoteTestSetup() {
    @Test
    fun `waits long for a photo, but not for the connection`() = run {
        val recorder = TimeoutRecorder()
        val client = OkHttpClient.Builder().socketFactory(recorder).build()
        val timeout = 5.seconds
        val remote = SonyRemote(client, fake(Model.A6400).descriptions, RemoteTiming(timeout))
        remote.connect()
        recorder.timeouts.clear()
        remote.takePhoto()
        assertEquals(listOf(timeout.inWholeMilliseconds.toInt()), recorder.timeouts.toList())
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
        val remote = connectedRemote(fake)
        remote.takePhoto()
        assertEquals(1, fake.count(SonyFunction.TAKE_PHOTO))
        assertEquals(3, fake.count(SonyFunction.AWAIT_PHOTO))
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
        val remote = connectedRemote(fake, repeatTime = 1.seconds)
        remote.takePhoto()
        assertEquals(1, fake.count(SonyFunction.TAKE_PHOTO))
        assertEquals(5, fake.count(SonyFunction.AWAIT_PHOTO))
    }

    @Test
    fun `doesn't wait forever for a reply during a long exposure`() = run {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing Not Finished")
        }
        fake.loses = { method, _ -> method == SonyFunction.AWAIT_PHOTO }
        val remote = connectedRemote(fake, repeatTime = 1.seconds)

        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }

        assertEquals(1, fake.count(SonyFunction.TAKE_PHOTO))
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
    fun `says if the camera couldn't focus`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            FakeRemote.error(FakeRemote.SHOOTING_FAILED, "Shooting Fail")
        }

        assertFailsWith<CameraException.NoPhotoTaken> { remote.takePhoto() }
    }

    @Test
    fun `says if the camera declines a photo`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        fake.answers[SonyFunction.TAKE_PHOTO] = { FakeRemote.DECLINED }

        val problem = assertFailsWith<CameraException.Declined> { remote.takePhoto() }

        assertEquals(1, problem.code)
    }

    @Test
    fun `says if the camera sends nonsense`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        for (nonsense in listOf("<html>", "[]")) {
            fake.answers[SonyFunction.GET_STATUS] = { nonsense }

            assertFailsWith<CameraException.BadReply>(nonsense) { remote.fetchStatus() }
        }
    }

    @Test
    fun `asks again if a reply gets lost`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake, repeatTime = 10.seconds)
        loseStatuses(fake)

        assertEquals("Manual", remote.fetchStatus().exposureMode)

        assertEquals(LOST_STATUSES + 1, fake.count(SonyFunction.GET_STATUS))
    }

    @Test
    fun `logs each lost reply`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake, repeatTime = 10.seconds)
        loseStatuses(fake)

        remote.fetchStatus()

        val failures = log.filter { line -> "getEvent failed after" in line && "Exception" in line }
        assertEquals(LOST_STATUSES, failures.size, "$log")
    }

    @Test
    fun `waits longer for a photo than for a setting`() = run {
        val fake = fake(Model.A6400)
        val remote = impatientRemote(fake.descriptions).apply { connect() }
        answerSlowly(fake)

        assertFailsWith<CameraException.Unreachable> { remote.setIso("400") }
        remote.takePhoto()
    }

    @Test
    fun `logs slow requests`() = run {
        val fake = fake(Model.A6400)
        val remote = impatientRemote(fake.descriptions).apply { connect() }
        answerSlowly(fake)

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
        val remote = connectedRemote(fake, repeatTime = 10.seconds)
        fake.loses = { _, _ -> true }
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertFailsWith<CameraException.Unreachable> { remote.startBurst() }
        assertEquals(1, fake.count(SonyFunction.TAKE_PHOTO))
        assertEquals(1, fake.count(SonyFunction.START_CONTINUOUS))
    }

    private fun loseStatuses(fake: FakeRemote) {
        fake.loses = { method, attempt ->
            method == SonyFunction.GET_STATUS && attempt <= LOST_STATUSES
        }
    }

    private fun answerSlowly(fake: FakeRemote) {
        for (method in listOf(SonyFunction.SET_ISO, SonyFunction.TAKE_PHOTO)) {
            fake.answers[method] = {
                Thread.sleep(LOGGED_AS_SLOW_MS)
                FakeRemote.OK
            }
        }
    }

    private suspend fun checkLostPhotoReply(nextCode: Int) {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing")
        }
        fake.answers[SonyFunction.AWAIT_PHOTO] = { FakeRemote.error(nextCode, "No photo") }
        fake.loses = { method, attempt -> method == SonyFunction.AWAIT_PHOTO && attempt == 1 }
        val remote = connectedRemote(fake, repeatTime = 1.seconds)
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertEquals(2, fake.count(SonyFunction.AWAIT_PHOTO))
    }
}
