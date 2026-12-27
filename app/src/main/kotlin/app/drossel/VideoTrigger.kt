package app.drossel

import drossel.camera.CameraException
import drossel.camera.RemoteStatus
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Switches between photos and videos, and records videos. */
class VideoTrigger(
    private val connection: RemoteConnection,
    private val monitor: StatusMonitor,
    private val settings: SettingSender,
    private val message: OutcomeMessage,
    private val times: VideoTimes,
) {
    private val display = connection.display

    private var lastJob: Job? = null

    private var isStopping = false

    /** Whether it's asking for the status itself. */
    val isRunning: Boolean
        get() = display.current?.videoStep != null

    /** Whether the user wants to stop, but the camera hasn't confirmed it. */
    val mustBeStopped: Boolean
        get() {
            val remote = display.current ?: return false
            return remote.isRecording && (isStopping || remote.isStopRefused)
        }

    /** Does nothing if only the camera itself can change it. */
    fun switchVideoMode() {
        val remote = display.current ?: return
        val canSwitch = remote.status?.canSetVideo == true && !remote.isRecording
        if (!canSwitch || !remote.canShoot) return
        val wantsVideo = !remote.showsVideo
        val step = if (wantsVideo) VideoStep.SWITCHING_TO_VIDEO else VideoStep.SWITCHING_TO_PHOTO
        launchStep(step) { switchTo(wantsVideo) }
    }

    fun startOrStop() {
        val remote = display.current ?: return
        if (!remote.canShoot || !remote.showsVideo) return
        if (remote.isRecording) launchStop() else launchStep(VideoStep.STARTING, ::record)
    }

    /** Calls [onStopped] once the video is saved, but not if that fails. */
    fun stop(onStopped: () -> Unit) {
        val runningJob = lastJob
        connection.scope.launch {
            runningJob?.join() // The recording may still be starting.
            if (display.current?.isRecording == true) launchStop().join()
            if (display.current?.isRecording != true) onStopped()
        }
    }

    /** Repeats it until the camera has saved the video. */
    suspend fun tellToStop() {
        do {
            // A camera that has stopped by itself declines it.
            request { connection.remote.stopVideo() }
        } while (!awaitStatus(times.resendTime, RemoteStatus::isIdle))
    }

    private fun launchStop(): Job {
        isStopping = true // Stays true if leaving interrupts it.
        return launchStep(VideoStep.SAVING, ::stopAndAwaitSaved)
    }

    /** Starts [work], and shows [step] until it's done, and then its result. */
    private fun launchStep(step: VideoStep, work: suspend () -> Outcome?): Job {
        display.change { remote -> remote.copy(videoStep = step, result = null) }
        val job =
            connection.scope.launch {
                settings.awaitSent()
                work()?.let(message::show)
                // Not if the connection ends, because then it matters what was going on.
                display.change { remote -> remote.copy(videoStep = null) }
            }
        lastJob = job
        return job
    }

    private suspend fun switchTo(wantsVideo: Boolean): Outcome? {
        val isAccepted = request { connection.remote.setVideoMode(wantsVideo) }
        val hasSwitched =
            isAccepted && awaitStatus(times.switchTime) { status -> status.isVideo == wantsVideo }
        return if (hasSwitched) null else Outcome.NOT_CHANGED
    }

    private suspend fun record(): Outcome? {
        val isAccepted = request { connection.remote.startVideo() }
        // The camera also declines it if someone has just started a recording there.
        val time = if (isAccepted) times.startTime else Duration.ZERO
        val isRecording = awaitStatus(time, RemoteStatus::isRecording)
        return if (isRecording) null else Outcome.NOT_RECORDED
    }

    private suspend fun stopAndAwaitSaved(): Outcome {
        val isSaved = withTimeoutOrNull(times.savingTime) { tellToStop() } != null
        isStopping = false
        if (isSaved) return Outcome.VIDEO_SAVED
        display.change { remote -> remote.copy(isStopRefused = remote.isRecording) }
        return Outcome.STILL_RECORDING
    }

    /** Returns false if the camera declines. A lost reply is no answer, but the status is. */
    private suspend fun request(send: suspend () -> Unit): Boolean {
        try {
            send()
            return true
        } catch (_: CameraException.Declined) {
            return false
        } catch (_: CameraException) {
            return true
        }
    }

    /** Asks at least once. Returns whether the camera has reported it in time. */
    private suspend fun awaitStatus(time: Duration, isReached: (RemoteStatus) -> Boolean): Boolean {
        val start = TimeSource.Monotonic.markNow()
        do {
            val status = monitor.refresh()
            if (status != null && isReached(status)) return true
            delay(times.checkDelay)
        } while (start.elapsedNow() < time)
        return false
    }
}
