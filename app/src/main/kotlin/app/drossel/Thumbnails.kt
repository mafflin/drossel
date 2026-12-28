package app.drossel

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import drossel.camera.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps recent ones, because the camera is slow. */
class Thumbnails(private val load: suspend (Photo) -> ByteArray?) {
    private val cache =
        object : LruCache<String, Bitmap>(MAX_BYTES) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }

    fun findRecent(photo: Photo): Bitmap? = cache[key(photo)]

    suspend fun get(photo: Photo): Bitmap? {
        val cached = findRecent(photo)
        if (cached != null) return cached
        val jpeg = load(photo) ?: return null
        val bitmap = withContext(Dispatchers.Default) { decode(jpeg) } ?: return null
        cache.put(key(photo), bitmap)
        return bitmap
    }

    private fun decode(jpeg: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        val side = minOf(options.outWidth, options.outHeight)
        options.inSampleSize =
            generateSequence(1) { divisor -> divisor * 2 }
                .first { divisor -> side / (divisor * 2) < TILE_PIXELS }
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
    }

    /** The camera's own IDs change every session. */
    private fun key(photo: Photo) = "${photo.key}$KEY_SEPARATOR${photo.original?.size}"

    private companion object {
        const val MAX_BYTES = 48 * 1024 * 1024
        const val TILE_PIXELS = 300
    }
}
