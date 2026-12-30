package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Longer than [impatientRemote]'s quick timeout, like the start of a recording on the a6400. */
private const val SLOW_START_MS = 1_000L

/** Longer than the time limit for videos. */
private const val LOST_REPLY_MS = 7_000L
private val LONGEST_START = 6.seconds

class RemoteVideoTest : RemoteTestSetup() {
    @Test
    fun `the app can switch the a5100 to videos and back`() = run {
        val remote = connectedRemote(fake(Model.A5100))
        val photo = remote.fetchStatus()
        assertTrue(photo.canSetVideo && !photo.isVideo)
        remote.setVideoMode(isVideo = true)
        val video = remote.fetchStatus()
        assertTrue(video.canSetVideo && video.isVideo)
        remote.setVideoMode(isVideo = false)
        assertEquals(photo, remote.fetchStatus())
    }

    @Test
    fun `only the dial can switch the a6400 to videos`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        assertFalse(remote.fetchStatus().canSetVideo || remote.fetchStatus().isVideo)
        assertFailsWith<CameraException.Declined> { remote.setVideoMode(isVideo = true) }
        fake.video.turnDial(toVideo = true)
        assertTrue(remote.fetchStatus().isVideo)
        assertFalse(remote.fetchStatus().canSetVideo)
    }

    @Test
    fun `videos have other settings than photos`() = run {
        val statuses =
            Model.entries.map { model ->
                val fake = fake(model)
                val remote = connectedRemote(fake)
                fake.video.turnDial(toVideo = true)
                remote.fetchStatus()
            }
        for (status in statuses) {
            assertEquals(-6..6, status.exposureCompensation?.steps)
            assertFalse(status.canShoot)
            assertFalse(status.canSetSelfTimer || status.canSetBurst)
            assertNull(status.isBurst)
            assertEquals(emptyList(), status.missing)
        }
    }

    @Test
    fun `starts and stops a recording`() = run {
        for (model in Model.entries) checkRecording(model)
    }

    @Test
    fun `sends what the real cameras understood`() = run {
        val fake = fake(Model.A5100)
        val remote = connectedRemote(fake)
        fake.requests.clear()
        remote.setVideoMode(isVideo = true)
        remote.startVideo()
        remote.stopVideo()
        remote.setVideoMode(isVideo = false)
        assertEquals(
            listOf(
                """{"method":"setShootMode","params":["movie"],"id":1,"version":"1.0"}""",
                """{"method":"startMovieRec","params":[],"id":1,"version":"1.0"}""",
                """{"method":"stopMovieRec","params":[],"id":1,"version":"1.0"}""",
                """{"method":"setShootMode","params":["still"],"id":1,"version":"1.0"}""",
            ),
            fake.requests.toList(),
        )
    }

    @Test
    fun `waits longer for the start of a recording than for a setting`() = run {
        val fake = fake(Model.A6400)
        val remote = impatientRemote(fake.descriptions).apply { connect() }
        for (method in listOf(SonyFunction.START_VIDEO, SonyFunction.SET_ISO)) {
            fake.answers[method] = {
                Thread.sleep(SLOW_START_MS)
                FakeRemote.OK
            }
        }
        remote.startVideo()
        assertFailsWith<CameraException.Unreachable> { remote.setIso("400") }
    }

    @Test
    fun `doesn't repeat the start of a video if its reply gets lost`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake, repeatTime = 10.seconds)
        fake.video.turnDial(toVideo = true)
        fake.loses = { method, attempt -> method == SonyFunction.START_VIDEO && attempt == 1 }

        assertFailsWith<CameraException.Unreachable> { remote.startVideo() }

        assertTrue(remote.fetchStatus().isRecording)
        assertEquals(1, fake.count(SonyFunction.START_VIDEO))
    }

    @Test
    fun `repeats the end of a video if its reply gets lost`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake, repeatTime = 10.seconds)
        fake.video.turnDial(toVideo = true)
        remote.startVideo()
        fake.answers[SonyFunction.STOP_VIDEO] = { FakeRemote.OK }
        fake.loses = { method, attempt -> method == SonyFunction.STOP_VIDEO && attempt == 1 }

        remote.stopVideo()

        assertEquals(2, fake.count(SonyFunction.STOP_VIDEO))
    }

    @Test
    fun `reports the time of a recording if the camera does`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        assertNull(remote.fetchStatus().recordingTime)
        fake.video.turnDial(toVideo = true)
        fake.show(StatusField.RECORDING_TIME, 42)
        assertEquals(42, remote.fetchStatus().recordingTime)
    }

    @Test
    fun `doesn't wait too long for a lost reply to the start`() = run {
        val fake = fake(Model.A6400)
        val remote = SonyRemote(descriptions = fake.descriptions).apply { connect() }
        fake.answers[SonyFunction.START_VIDEO] = {
            Thread.sleep(LOST_REPLY_MS)
            FakeRemote.OK
        }
        val time = measureTime {
            assertFailsWith<CameraException.Unreachable> { remote.startVideo() }
        }
        assertTrue(time < LONGEST_START, "$time")
    }

    private suspend fun checkRecording(model: Model) {
        val fake = fake(model)
        val remote = connectedRemote(fake)
        fake.video.turnDial(toVideo = true)
        val before = remote.fetchStatus()
        assertFalse(before.isRecording)
        remote.startVideo()
        val status = remote.fetchStatus()
        assertTrue(status.isRecording && status.isVideo)
        assertFalse(status.isIdle)
        assertFalse(status.canSetVideo || status.canSetWhiteBalance)
        assertTrue(status.canSetExposureCompensation)
        remote.stopVideo()
        val after = remote.fetchStatus()
        assertTrue(after.isIdle && !after.isRecording)
        assertEquals(before, after)
    }
}
