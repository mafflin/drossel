package app.drossel

import drossel.camera.CameraException
import drossel.camera.Focus
import drossel.camera.RemoteStatus
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Takes photos for as long as the shutter is held. */
class BurstTrigger(
    private val connection: RemoteConnection,
    private val monitor: StatusMonitor,
    private val settings: SettingSender,
    private val message: OutcomeMessage,
    private val lastPhoto: LastPhotoLoader,
    private val times: ShootingTimes,
) {
    private val display = connection.display

    /** Completed when the shutter is let go. Null once the burst is saved. */
    private var shutterReleased: CompletableDeferred<Unit>? = null

    private val needsStop = MutableStateFlow(false)

    /** Until its photos are saved. */
    val isRunning: Boolean
        get() = shutterReleased != null

    /** Whether the camera would otherwise go on taking photos. */
    val mustBeStopped: Boolean
        get() = needsStop.value

    suspend fun awaitStopped() {
        needsStop.first { isNeeded -> !isNeeded }
    }

    /** Takes photos until [stop]. */
    fun start() {
        val remote = display.current ?: return
        val isPossible = remote.canShoot && remote.shootsBursts
        if (!isPossible || monitor.mayHoldFocus) return
        val released = CompletableDeferred<Unit>()
        shutterReleased = released
        display.change { shown -> shown.copy(isShooting = true, isBursting = true, result = null) }
        connection.scope.launch {
            try {
                settings.awaitSent()
                shootIfSwitched(released)
            } finally {
                shutterReleased = null
                display.change { shown -> shown.copy(isShooting = false, isBursting = false) }
            }
        }
    }

    fun stop() {
        shutterReleased?.complete(Unit)
        display.change { remote -> remote.copy(isBursting = false) }
    }

    /**
     * Tries until the camera accepts it or is idle. It's also idle right after the start, so that
     * only counts after a few tries.
     */
    suspend fun tellToStop() {
        var declined = 0
        while (!requestStop()) {
            declined++
            if (declined >= ENOUGH_DECLINED && monitor.fetchStatus()?.isIdle == true) break
            delay(times.checkDelay)
        }
        needsStop.value = false
    }

    /** Does nothing if switching to bursts has failed, which was already shown. */
    private suspend fun shootIfSwitched(released: CompletableDeferred<Unit>) {
        if (display.current?.shootsBursts == true) message.show(shoot(released))
    }

    private suspend fun shoot(released: CompletableDeferred<Unit>): Outcome {
        val olderPreviews = display.current?.status?.burstPreviews.orEmpty()
        val hasPhotos =
            try {
                takePhotosUntil(released)
            } catch (_: CameraException.Declined) {
                false
            }
        if (!hasPhotos) return Outcome.DECLINED

        lastPhoto.loadBurst(olderPreviews)
        return Outcome.BURST_TAKEN
    }

    /** Returns whether the camera has taken photos. */
    private suspend fun takePhotosUntil(released: CompletableDeferred<Unit>): Boolean {
        needsStop.value = true // Even if the reply gets lost.
        val hasShot = awaitFirstPhoto(released)
        released.await()
        tellToStop()
        val isSaving = awaitSaved()
        return hasShot || isSaving
    }

    /** Returns false if there was none, although the camera had enough time. */
    private suspend fun awaitFirstPhoto(released: CompletableDeferred<Unit>): Boolean {
        val firstPhoto = FirstPhoto()
        coroutineScope {
            // The camera focuses first. Stopping it then would give no photo.
            val shootJob = launch { shootFirst(firstPhoto) }
            // The stop must not wait for a reply that never comes.
            val limitJob = launch { limitTime(shootJob, released, firstPhoto) }
            shootJob.join()
            limitJob.cancel()
        }
        return firstPhoto.isTaken
    }

    /** How far the camera is with the first photo of a burst. */
    private class FirstPhoto {
        /** When the burst was requested, or confirmed if the reply arrived. */
        var start = TimeSource.Monotonic.markNow()
        var isTaken = false
    }

    private suspend fun shootFirst(firstPhoto: FirstPhoto) {
        val isConfirmed = requestStart()
        if (isConfirmed) firstPhoto.start = TimeSource.Monotonic.markNow()
        awaitShot()
        firstPhoto.isTaken = true
    }

    /** Ends [shootJob] after the release, but not before the shortest burst. */
    private suspend fun limitTime(
        shootJob: Job,
        released: CompletableDeferred<Unit>,
        firstPhoto: FirstPhoto,
    ) {
        released.await()
        while (firstPhoto.start.elapsedNow() < times.shortestBurst) {
            delay(times.shortestBurst - firstPhoto.start.elapsedNow())
        }
        shootJob.cancel()
    }

    /** Returns false if the reply got lost. The burst may have started anyway. */
    private suspend fun requestStart(): Boolean {
        try {
            connection.remote.startBurst()
            return true
        } catch (e: CameraException.Declined) {
            needsStop.value = false
            throw e
        } catch (_: CameraException) {
            return false
        }
    }

    private suspend fun awaitShot() {
        val start = TimeSource.Monotonic.markNow()
        var hasFocused = false
        while (true) {
            val status = monitor.fetchStatus()
            if (status?.focus == Focus.FOCUSING) hasFocused = true
            val mayStillFocus = !hasFocused && start.elapsedNow() < times.focusStartTime
            if (status != null && hasShot(status, mayStillFocus)) return
            delay(times.checkDelay)
        }
    }

    private fun hasShot(status: RemoteStatus, mayStillFocus: Boolean): Boolean =
        when {
            status.isIdle || status.focus == Focus.FOCUSING -> false
            status.focus == Focus.FOCUSED || status.focus == Focus.FAILED -> true
            else -> !mayStillFocus
        }

    /** Returns whether there was something to save. */
    private suspend fun awaitSaved(): Boolean {
        var hasPhotos = false
        withTimeoutOrNull(times.savingTime) {
            while (true) {
                val status = monitor.refresh()
                if (status?.isIdle == true) break
                if (status != null && status.focus != Focus.FOCUSING) hasPhotos = true
                delay(times.focusStatusDelay)
            }
        }
        return hasPhotos
    }

    /** Returns false if the camera declines. */
    private suspend fun requestStop(): Boolean {
        try {
            connection.remote.stopBurst()
            return true
        } catch (_: CameraException.Declined) {
            return false
        }
    }

    private companion object {
        /** Declined stops before an idle camera counts as stopped. */
        const val ENOUGH_DECLINED = 5
    }
}
