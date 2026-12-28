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

private const val SELECTED_SHRINK = 0.2f
private val SELECTED_CORNER = 14.dp
private const val FADED_ALPHA = 0.45f

private const val BARRED_SHAPE = 4f / 3
private const val SHAPE_TOLERANCE = 0.02f

/** The bars take 1/9 of the height. A bit more hides their blurry edges. */
private const val CROP_BARS_SCALE = 1.14f

@Composable
private fun photoLabel(item: PhotoItem): String {
    val name = item.photo.name
    return when (item.status) {
        PhotoStatus.NEW -> name
        PhotoStatus.WAITING -> stringResource(R.string.photo_waiting, name)
        PhotoStatus.SAVING -> stringResource(R.string.photo_saving, name)
        PhotoStatus.SAVED,
        PhotoStatus.ALREADY_SAVED -> stringResource(R.string.photo_saved, name)
        PhotoStatus.FAILED -> stringResource(R.string.photo_failed, name)
    }
}

@Composable
fun PhotoTile(item: PhotoItem, image: ImageBitmap?, isFaded: Boolean, isSelected: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val label = photoLabel(item)
    val shrink = animateFloatAsState(if (isSelected) 1f else 0f)
    val background by
        animateColorAsState(if (isSelected) colors.primaryContainer else colors.surfaceVariant)
    Box(
        Modifier.aspectRatio(1f).background(background).clearAndSetSemantics {
            contentDescription = label
        }
    ) {
        if (image != null) TileImage(image, isFaded, shrink)
        TileMark(item, Modifier.align(Alignment.BottomEnd).padding(6.dp))
    }
}

/** Only reads [shrink] while drawing, which is cheaper to animate. */
@Composable
private fun TileImage(image: ImageBitmap, isFaded: Boolean, shrink: State<Float>) =
    Image(
        image,
        contentDescription = null,
        Modifier.fillMaxSize().graphicsLayer {
            scaleX = 1f - SELECTED_SHRINK * shrink.value
            scaleY = scaleX
            shape = RoundedCornerShape(SELECTED_CORNER * shrink.value)
            clip = shrink.value > 0f
        },
        contentScale = if (image.hasBars()) CropBars else ContentScale.Crop,
        alpha = if (isFaded) FADED_ALPHA else 1f,
    )

@Composable
private fun TileMark(item: PhotoItem, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val size = TILE_MARK_SIZE
    when {
        item.isSaved ->
            Mark(
                R.drawable.ic_check,
                background = colors.tertiary,
                tint = colors.onTertiary,
                size,
                modifier,
            )
        item.status == PhotoStatus.FAILED ->
            Mark(
                R.drawable.ic_error,
                background = colors.error,
                tint = colors.onError,
                size,
                modifier,
            )
        item.status == PhotoStatus.SAVING ->
            CircularProgressIndicator(modifier.size(size), strokeWidth = SPINNER_STROKE)
    }
}

/** The camera's thumbnails are 4:3, with black bars around the usual 3:2 photo. */
private fun ImageBitmap.hasBars(): Boolean {
    val shape = maxOf(width, height) / minOf(width, height).toFloat()
    return abs(shape - BARRED_SHAPE) < SHAPE_TOLERANCE
}

private val CropBars =
    object : ContentScale {
        override fun computeScaleFactor(srcSize: Size, dstSize: Size) =
            ContentScale.Crop.computeScaleFactor(srcSize, dstSize) * CROP_BARS_SCALE
    }
