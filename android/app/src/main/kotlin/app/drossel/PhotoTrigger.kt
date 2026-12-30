package app.drossel

import drossel.camera.CameraException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl

/** Focuses and takes single photos. */
class PhotoTrigger(
    private val connection: RemoteConnection,
    private val monitor: StatusMonitor,
    private val settings: SettingSender,
    private val message: OutcomeMessage,
    private val lastPhoto: LastPhotoLoader,
    private val times: ShootingTimes,
) {
    private val display = connection.display

    /** Lasts until [takePhoto] or [releaseFocus]. The result is in [Remote.status]. */
    fun holdFocus() {
        if (display.current?.canShoot != true || monitor.mayHoldFocus) return
        display.change { remote -> remote.copy(isFocusHeld = true, result = null) }
        monitor.expectHeldFocus()
        connection.scope.launch { focusWhileHeld() }
    }

    fun releaseFocus() {
        if (display.current?.isFocusHeld != true) return
        display.change { remote -> remote.copy(isFocusHeld = false) }
        connection.scope.launch {
            settings.awaitSent() // So that holdFocus goes first.
            tellToRelease()
        }
    }

    /** Only needed while [StatusMonitor.mayHoldFocus]. */
    suspend fun tellToRelease() {
        try {
            connection.remote.releaseFocus()
        } catch (_: CameraException) {
            // Nothing to release, or the camera is gone, which the status finds out.
        }
        monitor.onLocalChange()
        monitor.onFocusReleased()
    }

    fun takePhoto() {
        // It may have changed since the focus was held.
        if (display.current?.canShoot != true) return releaseFocus()
        display.change { remote ->
            remote.copy(isShooting = true, isFocusHeld = false, result = null)
        }
        connection.scope.launch {
            try {
                settings.awaitSent()
                message.show(shoot())
            } finally {
                display.change { remote -> remote.copy(isShooting = false) }
            }
            if (monitor.mayHoldFocus) tellToRelease()
        }
    }

    private suspend fun focusWhileHeld() {
        // The camera declines settings while the focus is held.
        settings.awaitSent()
        if (display.current?.isFocusHeld != true) return
        try {
            connection.remote.holdFocus()
        } catch (_: CameraException.Declined) {
            // Not a problem: the shutter focuses too.
            monitor.onFocusReleased()
            return display.change { remote -> remote.copy(isFocusHeld = false) }
        } catch (_: CameraException) {
            // The camera may hold it anyway, so it's still released later.
        }
        while (display.current?.isFocusHeld == true) {
            monitor.refresh()
            delay(times.focusStatusDelay)
        }
    }

    private suspend fun shoot(): Outcome {
        try {
            val previewUrl = shootWithCountdown()
            lastPhoto.load(previewUrl)
            return Outcome.TAKEN
        } catch (_: CameraException.NoPhotoTaken) {
            return Outcome.NO_FOCUS
        } catch (_: CameraException.Declined) {
            return Outcome.DECLINED
        } catch (_: CameraException) {
            // Never send it again, because that could take another photo.
            // If this one was taken, the photo before would look like it.
            lastPhoto.clear()
            return Outcome.UNSURE
        }
    }

    /** Returns where the photo's preview is. */
    private suspend fun shootWithCountdown(): HttpUrl? {
        val selfTimer = display.current?.status?.selfTimer ?: 0
        val countdownJob = connection.scope.launch { countDown(selfTimer) }
        try {
            return connection.remote.takePhoto()
        } finally {
            countdownJob.cancel()
            display.change { remote -> remote.copy(countdown = null) }
        }
    }

    private suspend fun countDown(seconds: Int) {
        for (left in seconds downTo 1) {
            display.change { remote -> remote.copy(countdown = left) }
            delay(1.seconds)
        }
        display.change { remote -> remote.copy(countdown = null) }
    }
}
