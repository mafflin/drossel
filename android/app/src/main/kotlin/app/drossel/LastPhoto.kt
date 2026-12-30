package app.drossel

import drossel.camera.CameraException
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl

/** The newest photo taken with the remote control, as a small JPEG. */
sealed interface LastPhoto {
    val preview: ByteArray?

    /** Until then, the [preview] is of the photo before, or null if this is the first. */
    class Loading(override val preview: ByteArray?) : LastPhoto

    class Loaded(override val preview: ByteArray) : LastPhoto
}

/** Fills [Remote.lastPhoto]. */
class LastPhotoLoader(
    private val connection: RemoteConnection,
    private val times: ShootingTimes,
) {
    private val display = connection.display
    private var loadJob: Job? = null

    /** Replaces a photo that's still loading. Without a [url], there's nothing to show. */
    fun load(url: HttpUrl?) {
        if (url == null) return clear()
        startLoading { fetch(url) }
    }

    /**
     * Shows the last photo of a burst. Without a preview that isn't in [olderPreviews], there's
     * nothing to show.
     */
    fun loadBurst(olderPreviews: List<HttpUrl>) {
        startLoading { awaitBurstPreview(olderPreviews)?.let { url -> fetch(url) } }
    }

    fun clear() {
        loadJob?.cancel()
        display.change { remote -> remote.copy(lastPhoto = null) }
    }

    private fun startLoading(loadPhoto: suspend () -> LastPhoto?) {
        loadJob?.cancel()
        display.change { remote ->
            remote.copy(lastPhoto = LastPhoto.Loading(remote.lastPhoto?.preview))
        }
        loadJob =
            connection.scope.launch {
                val loaded = loadPhoto()
                display.change { remote -> remote.copy(lastPhoto = loaded) }
            }
    }

    /** The camera may report them a bit later, or never. */
    private suspend fun awaitBurstPreview(olderPreviews: List<HttpUrl>): HttpUrl? {
        val start = TimeSource.Monotonic.markNow()
        while (start.elapsedNow() < times.burstPreviewTime) {
            val previews = display.current?.status?.burstPreviews.orEmpty()
            val newest = previews.lastOrNull { url -> url !in olderPreviews }
            if (newest != null) return newest
            delay(times.checkDelay)
        }
        return null
    }

    private suspend fun fetch(url: HttpUrl): LastPhoto? {
        try {
            return LastPhoto.Loaded(connection.remote.fetchPreview(url))
        } catch (_: CameraException) {
            // The photo is safe on the camera's card. An older one would look like it.
            return null
        }
    }
}
