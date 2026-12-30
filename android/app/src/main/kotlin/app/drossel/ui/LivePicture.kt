package app.drossel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProduceStateScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.drossel.R
import app.drossel.Remote
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull

const val PICTURE_SHAPE = 640f / 424

private const val LOST_ALPHA = 0.35f

/** Of the picture's height, to be read from afar. */
private const val COUNTDOWN_SHARE = 0.4f

/** The picture turns black during an exposure. */
private const val DARKEN_MS = 70
private const val LIGHTEN_MS = 150

@Composable
fun LivePicture(remote: Remote, pictures: StateFlow<ByteArray?>, onTap: () -> Unit) =
    Box(
        Modifier.aspectRatio(PICTURE_SHAPE).background(RemoteColors.backdrop).pointerInput(Unit) {
            detectTapGestures { onTap() }
        },
        contentAlignment = Alignment.Center,
    ) {
        val label = stringResource(R.string.live_view)
        latestImage(pictures)?.let { bitmap ->
            Image(
                bitmap,
                contentDescription = label,
                Modifier.fillMaxSize()
                    .alpha(if (remote.problem == null) 1f else LOST_ALPHA)
                    // The camera's name isn't on the screen.
                    .semantics { stateDescription = remote.camera.name },
                contentScale = ContentScale.Fit,
            )
        }

        Blink(isExposing = remote.isShooting && remote.countdown == null)
        remote.countdown?.let { seconds -> Countdown(seconds) }
    }

@Composable
private fun Countdown(seconds: Int) =
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = with(LocalDensity.current) { (maxHeight * COUNTDOWN_SHARE).toSp() }
        Text("$seconds", fontSize = size, fontWeight = FontWeight.Light)
    }

/** Null until the first picture. Rests while the app isn't visible. */
@Composable
private fun latestImage(pictures: StateFlow<ByteArray?>): ImageBitmap? {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val image by
        produceState<ImageBitmap?>(initialValue = null, pictures, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { showLatest(pictures) }
        }
    return image
}

/** Skips pictures if the phone can't keep up. */
private suspend fun ProduceStateScope<ImageBitmap?>.showLatest(pictures: StateFlow<ByteArray?>) {
    pictures.filterNotNull().collect { picture -> value = decodePicture(picture) ?: value }
}

/** Black while [isExposing]. */
@Composable
private fun Blink(isExposing: Boolean) {
    val blink = remember { Animatable(0f) }
    LaunchedEffect(isExposing) {
        if (isExposing) blink.animateTo(1f, tween(DARKEN_MS))
        blink.animateTo(0f, tween(LIGHTEN_MS))
    }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = blink.value) })
}
