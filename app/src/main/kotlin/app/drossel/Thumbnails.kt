package app.drossel

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import drossel.camera.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small pictures for the grid. Keeps the recent ones, because the camera is slow. */
class Thumbnails(private val load: suspend (Photo) -> ByteArray?) {
    private val recent =
        object : LruCache<String, Bitmap>(MAX_BYTES) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }

    fun recent(photo: Photo): Bitmap? = recent[key(photo)]

    suspend fun get(photo: Photo): Bitmap? =
        recent(photo)
            ?: load(photo)?.let { jpeg ->
                withContext(Dispatchers.Default) { decode(jpeg) }
                    ?.also { recent.put(key(photo), it) }
            }

    private fun decode(jpeg: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        val side = minOf(options.outWidth, options.outHeight)
        options.inSampleSize =
            generateSequence(1) { it * 2 }.first { side / (it * 2) < TILE_PIXELS }
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
    }

    /** The camera's IDs change when it's connected again, so they would lose all pictures. */
    private fun key(photo: Photo) = "${photo.key}|${photo.original?.size}"

    private companion object {
        const val MAX_BYTES = 48 * 1024 * 1024
        const val TILE_PIXELS = 300
    }
}
