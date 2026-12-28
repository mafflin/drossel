package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import drossel.camera.SonyCamera
import java.io.ByteArrayOutputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Whether the camera is set to send small copies, which affects all photos. */
fun List<Photo>.areSmallCopies(): Boolean =
    any(Photo::isOriginalWithheld) && none { photo -> photo.original != null }

/** Shared by [PickedPhotos] and [BrowsePhotos]. */
class CameraSession(
    private val wifi: CameraWifi,
    private val library: PhotoLibrary,
    private val patience: Duration = PATIENCE,
    private val retryDelay: Duration = RETRY_DELAY,
    /** May use any thread. */
    private val onLost: () -> Unit = {},
) {
    private var link: CameraLink? = null
    private var reported = TimeSource.Monotonic.markNow()

    val isUp: Boolean
        get() = link?.isUp == true

    private val currentLink: CameraLink
        get() = checkNotNull(link) { "Not connected" }

    val camera: SonyCamera
        get() = currentLink.camera

    /** Uses a connection that's already there. */
    fun adopt(newLink: CameraLink) {
        disconnect()
        link = newLink
        newLink.onLost(onLost)
    }

    /** Keeps the current connection if it's still up. */
    suspend fun join(camera: SavedCamera): Boolean {
        if (!isUp) {
            disconnect()
            wifi.join(camera)?.let(::adopt)
        }
        return link != null
    }

    /** Waits until the camera answers. */
    suspend fun find() = currentLink.untilItAnswers(patience, retryDelay) { camera.connect() }

    /** Returns false if only this photo failed. */
    suspend fun save(
        from: SavedCamera,
        photo: Photo,
        onProgress: (received: Long, total: Long?) -> Unit,
    ): Boolean {
        val file = photo.original ?: return false
        val camera = camera
        val reportSometimes: (Long, Long?) -> Unit = { received, total ->
            if (isTimeToReport()) onProgress(received, total)
        }
        return try {
            library.save(from, photo, file) { open ->
                camera.download(file, open, onProgress = reportSometimes)
            }
            true
        } catch (_: CameraException.Refused) {
            false
        } catch (_: CameraException.IncompleteDownload) {
            // Throws if the camera is gone.
            camera.connect()
            false
        }
    }

    /** A JPEG, or null if the camera has none. */
    suspend fun loadThumbnail(photo: Photo): ByteArray? {
        val file = photo.previews.firstOrNull() ?: return null
        val bytes = ByteArrayOutputStream()
        return try {
            // More attempts would hold up saving.
            camera.download(file, open = { bytes.apply { reset() } }, attempts = 1)
            bytes.toByteArray()
        } catch (_: CameraException.Refused) {
            null
        }
    }

    /** For exceptions that weren't just about one photo. */
    suspend fun findProblem(e: CameraException, whileConnected: Boolean): Problem =
        when (e) {
            is CameraException.Unreachable ->
                if (whileConnected) Problem.DISCONNECTED else Problem.NO_ANSWER
            is CameraException.CannotSave ->
                if (library.isAvailable()) Problem.STORAGE else Problem.FOLDER
            else -> Problem.BAD_REPLY
        }

    fun disconnect() {
        link?.close()
        link = null
    }

    /** Data arrives more often than the screen needs to change. */
    private fun isTimeToReport(): Boolean {
        if (reported.elapsedNow() < REPORT_INTERVAL) return false
        reported = TimeSource.Monotonic.markNow()
        return true
    }

    private companion object {
        val REPORT_INTERVAL = 200.milliseconds
    }
}
