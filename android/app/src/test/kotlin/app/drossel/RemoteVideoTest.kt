package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class RemoteVideoTest : RemoteControlTestSetup() {
    @Test
    fun `switches the a5100 between photos and videos`() {
        useA5100()
        fake.video.isSlow = true
        live {
            switchToVideo()
            assertEquals(listOf("\"movie\""), sent(SonyFunction.SET_SHOOTING_KIND))
            assertEquals(-6..6, now.status?.exposureCompensation?.steps)
            control.switchVideoMode()
            assertEquals(VideoStep.SWITCHING_TO_PHOTO, now.videoStep)
            until { state -> !state.showsVideo && state.canShoot }
            until { state -> state.status?.exposureCompensation?.steps == -9..9 }
            assertNull(now.result)
        }
    }

    @Test
    fun `says if the camera doesn't switch`() {
        useA5100()
        fake.answers[SonyFunction.SET_SHOOTING_KIND] = { FakeRemote.DECLINED }
        live {
            control.switchVideoMode()
            until { state -> state.result == Outcome.NOT_CHANGED }
            assertFalse(now.showsVideo)
            until { state -> state.canShoot }
        }
    }

    @Test
    fun `follows the dial of the a6400 instead of switching it`() = live {
        control.switchVideoMode()
        assertNull(now.videoStep)
        turnDialToVideo()
        fake.video.turnDial(toVideo = false)
        until { state -> !state.showsVideo }
        assertFalse(SonyFunction.SET_SHOOTING_KIND in fake.calls)
    }

    @Test
    fun `records until told to stop`() = live {
        fake.video.isSlow = true
        turnDialToVideo()
        startRecording()
        control.startOrStopVideo()
        assertEquals(VideoStep.SAVING, now.videoStep)
        until { state -> state.result == Outcome.VIDEO_SAVED }
        assertFalse(fake.video.isRecording)
        until { state -> state.canShoot }
        until { state -> state.recordingSince == null }
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.START_VIDEO })
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.STOP_VIDEO })
    }

    @Test
    fun `says if the camera doesn't start recording`() = live {
        turnDialToVideo()
        fake.answers[SonyFunction.START_VIDEO] = { FakeRemote.DECLINED }
        control.startOrStopVideo()
        until { state -> state.result == Outcome.NOT_RECORDED }
        assertFalse(now.isRecording)
        until { state -> state.canShoot }
    }

    @Test
    fun `believes the status if the reply to the start gets lost`() = live {
        turnDialToVideo()
        fake.loses = { method, _ -> method == SonyFunction.START_VIDEO }
        startRecording()
        assertNull(now.result)
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.START_VIDEO })
    }

    @Test
    fun `tells a camera again that goes on recording`() = live {
        turnDialToVideo()
        startRecording()
        fake.video.ignoredStops = 1
        control.startOrStopVideo()
        until { state -> state.result == Outcome.VIDEO_SAVED }
        assertEquals(2, fake.calls.count { call -> call == SonyFunction.STOP_VIDEO })
    }

    @Test
    fun `can be told again after a camera that never stopped`() = live {
        turnDialToVideo()
        startRecording()
        fake.video.ignoredStops = Int.MAX_VALUE
        control.startOrStopVideo()
        until { state -> state.result == Outcome.STILL_RECORDING }
        assertTrue(now.isRecording && !now.mustStopVideo)
        until { state -> state.canShoot }
        fake.video.ignoredStops = 0
        control.startOrStopVideo()
        until { state -> state.result == Outcome.VIDEO_SAVED }
        assertFalse(now.isStopRefused)
    }

    @Test
    fun `notices when a recording starts or stops on the camera`() = live {
        turnDialToVideo()
        fake.video.startOnCamera()
        until { state -> state.isRecording && state.recordingSince != null }
        fake.video.stopOnCamera()
        until { state -> !state.isRecording && state.recordingSince == null }
        assertNull(now.result)
    }

    @Test
    fun `changes the exposure while recording`() = live {
        turnDialToVideo()
        startRecording()
        control.set(SettingChange.Exposure(3))
        untilTakenOver(3)
        assertTrue(now.isRecording)
    }

    @Test
    fun `goes on recording while the app is hidden`() = live {
        turnDialToVideo()
        startRecording()
        val start = assertNotNull(now.recordingSince)
        control.setWatched(isWatched = false)
        delay(LONGER_THAN_HIDING)
        val statuses = fake.calls.count { call -> call == SonyFunction.GET_STATUS }
        control.setWatched(isWatched = true)
        untilCalled(SonyFunction.GET_STATUS, times = statuses + 2)
        assertTrue(fake.video.isRecording && now.isRecording)
        assertEquals(start, now.recordingSince)
        assertFalse(SonyFunction.STOP_VIDEO in fake.calls)
    }

    @Test
    fun `stops a recording before it says so`() = live {
        fake.video.isSlow = true
        turnDialToVideo()
        startRecording()
        val isRecordingAfterwards = CompletableDeferred<Boolean>()
        control.stopVideo { isRecordingAfterwards.complete(fake.video.isRecording) }
        assertFalse(withTimeout(TIMEOUT) { isRecordingAfterwards.await() })
    }

    @Test
    fun `stops a recording that's still starting`() = live {
        fake.video.isSlow = true
        turnDialToVideo()
        control.startOrStopVideo()
        assertTrue(now.mustStopVideo)
        val stopped = CompletableDeferred<Unit>()
        control.stopVideo { stopped.complete(Unit) }
        withTimeout(TIMEOUT) { stopped.await() }
        assertFalse(fake.video.isRecording)
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.START_VIDEO })
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.STOP_VIDEO })
    }

    @Test
    fun `leaving right after the stop still stops the recording`() = runBlocking {
        val job = openWithDialOnVideo()
        startRecording()
        fake.video.ignoredStops = 1 // So that only another stop helps.
        control.startOrStopVideo()
        untilCalled(SonyFunction.STOP_VIDEO)
        job.cancelAndJoin()
        assertFalse(fake.video.isRecording)
        control.close()
    }

    @Test
    fun `finds a recording again after a lost connection`() = runBlocking {
        val lostJob = openWithDialOnVideo()
        startRecording()
        wifi.lose()
        until { state -> state.problem == Problem.DISCONNECTED }
        lostJob.join()
        assertTrue(now.isRecording && !now.mustStopVideo)
        assertTrue(fake.video.isRecording)

        val job = launch { openRemote() }
        until { state -> state.problem == null && state.isLive && state.isRecording }
        assertNull(now.recordingSince)
        control.startOrStopVideo()
        until { state -> state.result == Outcome.VIDEO_SAVED }
        job.cancelAndJoin()
        control.close()
    }

    @Test
    fun `accepts a recording that someone has just started on the camera`() = live {
        turnDialToVideo()
        fake.answers[SonyFunction.START_VIDEO] = {
            fake.video.startOnCamera()
            FakeRemote.DECLINED
        }
        startRecording()
        assertNull(now.result)
    }

    @Test
    fun `remembers that a recording was starting when the connection was lost`() = runBlocking {
        val job = openWithDialOnVideo()
        fake.answers[SonyFunction.START_VIDEO] = {
            fake.video.startOnCamera()
            Thread.sleep(HANG_MS)
            FakeRemote.OK
        }
        control.startOrStopVideo()
        untilCalled(SonyFunction.START_VIDEO)
        wifi.lose()
        until { state -> state.problem == Problem.DISCONNECTED }
        job.join()
        assertTrue(now.mayHaveBeenRecording && !now.isRecording)
        control.close()
    }

    @Test
    fun `stops a recording that the camera started while set to photos`() = live {
        fake.video.startOnCamera()
        until { state -> state.isRecording }
        assertTrue(now.showsVideo && now.canShoot)
        control.startOrStopVideo()
        until { state -> state.result == Outcome.VIDEO_SAVED }
        assertFalse(now.showsVideo)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    private fun useA5100() {
        fake.close()
        fake = FakeRemote(Model.A5100)
    }

    private suspend fun switchToVideo() {
        control.switchVideoMode()
        assertEquals(VideoStep.SWITCHING_TO_VIDEO, now.videoStep)
        until { state -> state.showsVideo && state.canShoot }
    }

    private suspend fun turnDialToVideo() {
        fake.video.turnDial(toVideo = true)
        until { state -> state.showsVideo }
    }

    /** For tests that end the connection themselves. */
    private suspend fun CoroutineScope.openWithDialOnVideo(): Job {
        fake.video.turnDial(toVideo = true)
        control.setWatched(isWatched = true)
        val job = launch { openRemote() }
        until { state -> state.isLive && state.showsVideo }
        return job
    }

    private suspend fun startRecording() {
        control.startOrStopVideo()
        assertEquals(VideoStep.STARTING, now.videoStep)
        until { state -> state.recordingSince != null && state.canShoot }
    }
}
