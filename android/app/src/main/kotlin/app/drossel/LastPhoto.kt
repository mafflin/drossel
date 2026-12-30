package app.drossel

import drossel.camera.CameraException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.HttpUrl

/** The newest photo taken with the remote control, as a small JPEG. */
sealed interface LastPhoto {
    val preview: ByteArray?

    /** Until then, the [preview] is of the photo before, or null if there was none. */
    class Loading(override val preview: ByteArray?) : LastPhoto

    class Loaded(override val preview: ByteArray) : LastPhoto

    /** Cameras don't tell where the previews of a burst are. */
    data object Burst : LastPhoto {
        override val preview = null
    }
}

/** Fills [Remote.lastPhoto]. */
class LastPhotoLoader(private val connection: RemoteConnection) {
    private val display = connection.display
    private var loadJob: Job? = null

    /** Replaces a photo that's still loading. Without a [url], there's nothing to show. */
    fun load(url: HttpUrl?) {
        if (url == null) return clear()
        loadJob?.cancel()
        display.change { remote ->
            remote.copy(lastPhoto = LastPhoto.Loading(remote.lastPhoto?.preview))
        }
        loadJob =
            connection.scope.launch {
                val loaded = fetch(url)
                display.change { remote -> remote.copy(lastPhoto = loaded) }
            }
    }

    fun showBurst() = replaceWith(LastPhoto.Burst)

    fun clear() = replaceWith(lastPhoto = null)

    private fun replaceWith(lastPhoto: LastPhoto?) {
        loadJob?.cancel()
        display.change { remote -> remote.copy(lastPhoto = lastPhoto) }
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
