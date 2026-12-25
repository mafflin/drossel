package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import drossel.camera.SonyCamera
import java.io.ByteArrayOutputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Whether the camera is set to send small copies. That affects all photos, so it isn't the reason
 * if only some lack their original.
 */
fun List<Photo>.areSmallCopies(): Boolean =
    any { it.isOriginalWithheld } && none { it.original != null }

/** What picked photos and Browse all share: the connection to a camera, and saving from it. */
class CameraSession(
    private val wifi: CameraWifi,
    private val library: PhotoLibrary,
    /**
     * How long to keep trying to reach the camera, which may need a moment after the Wi-Fi is up.
     */
    private val patience: Duration = PATIENCE,
    private val retryDelay: Duration = RETRY_DELAY,
    /** Called when the Wi-Fi drops, on any thread. */
    private val onLost: () -> Unit = {},
) {
    private var link: CameraLink? = null
    private var reported = TimeSource.Monotonic.markNow()

    val isUp: Boolean
        get() = link?.isUp == true

    val camera: SonyCamera
        get() = checkNotNull(link) { "Not connected" }.camera

    /** Joins the camera's Wi-Fi, or keeps the current connection if it's still up. */
    suspend fun join(camera: SavedCamera): Boolean {
        if (!isUp) {
            disconnect()
            link = wifi.join(camera)?.also { it.onLost(onLost) }
        }
        return link != null
    }

    /** Waits until the camera answers. */
    suspend fun find() =
        checkNotNull(link) { "Not connected" }
            .untilItAnswers(patience, retryDelay) { camera.connect() }

    /** Saves [photo]. Returns false if only this photo failed, so the next one is worth trying. */
    suspend fun save(
        from: SavedCamera,
        photo: Photo,
        onProgress: (received: Long, total: Long?) -> Unit,
    ): Boolean {
        val file = photo.original ?: return false
        val camera = camera
        return try {
            library.save(from, photo, file) { open ->
                camera.download(file, open) { received, total ->
                    if (isTimeToReport()) onProgress(received, total)
                }
            }
            true
        } catch (_: CameraException.Refused) {
            false
        } catch (_: CameraException.IncompleteDownload) {
            // Is it just this photo, or is the camera gone? If it's gone, this throws.
            camera.connect()
            false
        }
    }

    /** Data arrives many times a second, which is more often than the screen needs to change. */
    private fun isTimeToReport() =
        (reported.elapsedNow() >= REPORT_INTERVAL).also {
            if (it) reported = TimeSource.Monotonic.markNow()
        }

    /** A small JPEG of [photo], or null if there is none. */
    suspend fun thumbnail(photo: Photo): ByteArray? {
        val file = photo.previews.firstOrNull() ?: return null
        val bytes = ByteArrayOutputStream()
        return try {
            // Trying again would only keep the photos to save waiting.
            camera.download(file, open = { bytes.apply { reset() } }, attempts = 1)
            bytes.toByteArray()
        } catch (_: CameraException.Refused) {
            null
        }
    }

    /** What stopped the work, for a [CameraException] that wasn't just about one photo. */
    suspend fun problem(e: CameraException, whileConnected: Boolean): Problem =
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

    private companion object {
        val REPORT_INTERVAL = 200.milliseconds
    }
}
