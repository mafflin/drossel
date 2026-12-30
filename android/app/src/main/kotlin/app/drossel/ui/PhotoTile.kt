package app.drossel.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.R
import kotlin.math.abs

val TILE_MARK_SIZE = 24.dp

/** From the edges of the tile. */
val TILE_MARK_DISTANCE = 6.dp

private const val SELECTED_SHRINK = 0.18f
private val SELECTED_CORNER = 20.dp

private const val BARRED_SHAPE = 4f / 3
private const val SHAPE_TOLERANCE = 0.02f

/** The bars take 1/9 of the height. A bit more hides their blurry edges. */
private const val CROP_BARS_SCALE = 1.14f

private val CROP_BARS =
    object : ContentScale {
        override fun computeScaleFactor(srcSize: Size, dstSize: Size) =
            ContentScale.Crop.computeScaleFactor(srcSize, dstSize) * CROP_BARS_SCALE
    }

@Composable
fun PhotoTile(photoItem: PhotoItem, image: ImageBitmap?, isSelected: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val label = describePhoto(photoItem)
    val shrink = animateFloatAsState(if (isSelected) 1f else 0f)
    val background by
        animateColorAsState(if (isSelected) colors.primaryContainer else colors.surfaceVariant)
    Box(
        Modifier.aspectRatio(1f).background(background).clearAndSetSemantics {
            contentDescription = label
        }
    ) {
        if (image != null) TileImage(image, shrink)
        TileMark(photoItem, Modifier.align(Alignment.BottomEnd).padding(TILE_MARK_DISTANCE))
    }
}

@Composable
private fun describePhoto(photoItem: PhotoItem): String {
    val name = photoItem.photo.name
    return when (photoItem.status) {
        PhotoStatus.NEW -> name
        PhotoStatus.WAITING -> stringResource(R.string.photo_waiting, name)
        PhotoStatus.SAVING -> stringResource(R.string.photo_saving, name)
        PhotoStatus.SAVED,
        PhotoStatus.ALREADY_SAVED -> stringResource(R.string.photo_saved, name)
        PhotoStatus.FAILED -> stringResource(R.string.photo_failed, name)
    }
}

/** Only reads [shrink] while drawing, which is cheaper to animate. */
@Composable
private fun TileImage(image: ImageBitmap, shrink: State<Float>) =
    Image(
        image,
        contentDescription = null,
        Modifier.fillMaxSize().graphicsLayer {
            scaleX = 1f - SELECTED_SHRINK * shrink.value
            scaleY = scaleX
            shape = RoundedCornerShape(SELECTED_CORNER * shrink.value)
            clip = shrink.value > 0f
        },
        contentScale = if (image.hasBars()) CROP_BARS else ContentScale.Crop,
    )

@Composable
private fun TileMark(photoItem: PhotoItem, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val size = TILE_MARK_SIZE
    when {
        photoItem.isSaved ->
            Mark(
                R.drawable.ic_check,
                background = colors.tertiary,
                tint = colors.onTertiary,
                size,
                modifier,
            )
        photoItem.status == PhotoStatus.FAILED ->
            Mark(
                R.drawable.ic_error,
                background = colors.error,
                tint = colors.onError,
                size,
                modifier,
            )
        photoItem.status == PhotoStatus.SAVING ->
            CircularProgressIndicator(modifier.size(size), strokeWidth = SPINNER_STROKE)
    }
}

/** The camera's thumbnails are 4:3, with black bars around the usual 3:2 photo. */
private fun ImageBitmap.hasBars(): Boolean {
    val shape = maxOf(width, height) / minOf(width, height).toFloat()
    return abs(shape - BARRED_SHAPE) < SHAPE_TOLERANCE
}
