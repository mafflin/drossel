package app.drossel

import drossel.camera.CameraException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One connection to a camera, from finding it until leaving. */
class RemoteSession(
    private val connection: RemoteConnection,
    /** How many screens show the live view. */
    private val watchers: StateFlow<Int>,
    private val times: RemoteTimes,
    isBluetoothOn: () -> Boolean,
) {
    private val display = connection.display
    private val message = OutcomeMessage(connection, times.messages)
    private val tip = BluetoothTip(connection, times.messages, isBluetoothOn)
    private val monitor = StatusMonitor(connection, tip)
    private val lastPhoto = LastPhotoLoader(connection)

    val settings = SettingSender(connection, monitor, message, times.settings)
    val photo = PhotoTrigger(connection, monitor, settings, message, lastPhoto, times.shooting)
    val burst = BurstTrigger(connection, monitor, settings, message, lastPhoto, times.shooting)
    val video = VideoTrigger(connection, monitor, settings, message, times.video)

    fun explainMissingPreview() = message.show(Outcome.NO_BURST_PREVIEW)

    /** Never returns. Fails when the camera is gone. */
    suspend fun run(onLive: () -> Unit) {
        connection.scope.launch { tip.watchForSlowness() }
        monitor.refresh()
        connection.scope.launch { showWhileWatched() }
        // Not a problem without a picture: pauses are normal.
        withTimeoutOrNull(times.connection.patience) {
            display.picture.first { picture -> picture != null }
        }
        display.change { remote -> remote.copy(step = Step.DONE) }
        onLive()
        keepRefreshing()
    }

    /**
     * Ends what the camera would otherwise go on doing. A video goes on, unless it was told to
     * stop.
     */
    suspend fun letGo(link: CameraLink) {
        if (burst.mustBeStopped && link.isUp) {
            withTimeoutOrNull(STOP_TIMEOUT) { stopIfPossible(burst::tellToStop) }
        }
        if (video.mustBeStopped && link.isUp) {
            withTimeoutOrNull(STOP_TIMEOUT) { stopIfPossible(video::tellToStop) }
        }
        if (monitor.mayHoldFocus && link.isUp) {
            withTimeoutOrNull(RELEASE_TIMEOUT) { photo.tellToRelease() }
        }
    }

    private suspend fun keepRefreshing() {
        val connectionTimes = times.connection
        while (true) {
            val isLoading = monitor.isLoading
            delay(if (isLoading) connectionTimes.loadingDelay else connectionTimes.statusDelay)
            watchers.first { count -> count > 0 }
            // The others ask for the status themselves, so don't hold them up.
            val isAsked = burst.isRunning || video.isRunning || settings.isSending
            if (!isAsked) monitor.refresh()
        }
    }

    private suspend fun showWhileWatched(): Unit = coroutineScope {
        val hasWatchers = watchers.map { count -> count > 0 }.distinctUntilChanged()
        var viewJob: Job? = null
        hasWatchers.collectLatest { isWatched -> viewJob = switchPictures(isWatched, viewJob) }
    }

    /** Returns the job that shows the pictures, or null after a pause. */
    private suspend fun CoroutineScope.switchPictures(isWatched: Boolean, lastView: Job?): Job? {
        if (isWatched) return showPictures(lastView)
        delay(times.connection.hiddenDelay)
        photo.releaseFocus()
        burst.stop() // A video goes on.
        lastView?.cancelAndJoin()
        return null
    }

    /** Keeps [lastView] if it's still running. */
    private fun CoroutineScope.showPictures(lastView: Job?): Job {
        if (lastView?.isActive == true) return lastView
        return launch {
            lastView?.join() // It may still be telling the camera to stop.
            // Starting it again during a burst could hold up the stop.
            connection.remote.liveView(burst::awaitStopped).collect(display::showPicture)
        }
    }

    private suspend fun stopIfPossible(tellToStop: suspend () -> Unit) {
        try {
            tellToStop()
        } catch (_: CameraException) {
            // The camera is gone.
        }
    }

    private companion object {
        val RELEASE_TIMEOUT = 500.milliseconds

        /**
         * Enough for a second try after a lost reply, because otherwise the camera goes on
         * shooting.
         */
        val STOP_TIMEOUT = 8.seconds
    }
}
