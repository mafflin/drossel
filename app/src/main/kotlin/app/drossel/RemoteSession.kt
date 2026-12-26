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

    val settings = SettingSender(connection, monitor, message, times.settings)
    val photo = PhotoTrigger(connection, monitor, settings, message, times.shooting)
    val burst = BurstTrigger(connection, monitor, settings, message, times.shooting)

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

    private suspend fun keepRefreshing() {
        val connectionTimes = times.connection
        while (true) {
            val isLoading = monitor.isLoading
            delay(if (isLoading) connectionTimes.loadingDelay else connectionTimes.statusDelay)
            watchers.first { count -> count > 0 }
            // Bursts and settings ask for the status themselves, so don't hold them up.
            if (!burst.isRunning && !settings.isSending) monitor.refresh()
        }
    }

    private suspend fun showWhileWatched(): Unit = coroutineScope {
        var viewJob: Job? = null
        watchers
            .map { count -> count > 0 }
            .distinctUntilChanged()
            .collectLatest { isWatched ->
                if (isWatched) {
                    viewJob = showPictures(viewJob)
                } else {
                    delay(times.connection.hiddenDelay)
                    photo.releaseFocus()
                    burst.stop()
                    viewJob?.cancelAndJoin()
                }
            }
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

    /** Ends what the camera would otherwise go on doing. */
    suspend fun letGo(link: CameraLink) {
        if (burst.mustBeStopped && link.isUp) {
            withTimeoutOrNull(STOP_TIMEOUT) { stopBurstIfPossible() }
        }
        if (monitor.mayHoldFocus && link.isUp) {
            withTimeoutOrNull(RELEASE_TIMEOUT) { photo.tellToRelease() }
        }
    }

    private suspend fun stopBurstIfPossible() {
        try {
            burst.tellToStop()
        } catch (_: CameraException) {
            // The camera is gone.
        }
    }

    private companion object {
        val RELEASE_TIMEOUT = 500.milliseconds

        /** Longer, because otherwise the camera goes on taking photos. */
        val STOP_TIMEOUT = 3.seconds
    }
}
