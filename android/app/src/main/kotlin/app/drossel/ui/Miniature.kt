package app.drossel.ui

import android.graphics.ImageDecoder
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.drossel.LastPhoto
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** In pixels. Usual previews are smaller, but a camera can be set to send the original. */
const val MAX_PREVIEW_SIDE = 2048

/** The last photo, ready to draw. While [isLoading], the [image] is of the photo before. */
data class Miniature(val image: ImageBitmap?, val isLoading: Boolean) {
    val loadedImage: ImageBitmap?
        get() = image.takeIf { !isLoading }
}

private class DecodedPreview(val preview: ByteArray, val image: ImageBitmap?)

/** Null without a photo, after a burst, or if the photo is unreadable. */
@Composable
fun rememberMiniature(lastPhoto: LastPhoto?): Miniature? {
    val preview = lastPhoto?.preview
    val decoded by
        produceState<DecodedPreview?>(initialValue = null, preview) {
            value = if (preview == null) null else DecodedPreview(preview, decodePreview(preview))
        }
    return miniatureOf(lastPhoto, decoded)
}

private fun miniatureOf(lastPhoto: LastPhoto?, decoded: DecodedPreview?): Miniature? {
    if (lastPhoto == null || lastPhoto is LastPhoto.Burst) return null
    val isDecoded = decoded?.preview === lastPhoto.preview
    val isLoading = lastPhoto is LastPhoto.Loading || !isDecoded
    val isUnreadable = !isLoading && decoded?.image == null
    return if (isUnreadable) null else Miniature(decoded?.image, isLoading)
}

/** The right way up, and small enough to draw, whatever the camera has sent. */
suspend fun decodePreview(jpeg: ByteArray): ImageBitmap? =
    withContext(Dispatchers.Default) { decode(jpeg) }

private fun decode(jpeg: ByteArray): ImageBitmap? {
    // Unlike BitmapFactory, it turns photos that were taken upright.
    val source = ImageDecoder.createSource(ByteBuffer.wrap(jpeg))
    try {
        val bitmap =
            ImageDecoder.decodeBitmap(source) { decoder, header, _ ->
                decoder.setTargetSampleSize(sampleSizeFor(header.size))
            }
        return bitmap.asImageBitmap()
    } catch (_: IOException) {
        return null // Not a picture.
    }
}

/** How many times smaller the photo gets. */
private fun sampleSizeFor(photoSize: Size): Int {
    val longSide = maxOf(photoSize.width, photoSize.height)
    var sampleSize = 1
    while (longSide / sampleSize > MAX_PREVIEW_SIDE) sampleSize *= 2
    return sampleSize
}
