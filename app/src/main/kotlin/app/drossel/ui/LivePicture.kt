package app.drossel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.drossel.R
import app.drossel.Remote
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull

const val PICTURE_SHAPE = 640f / 424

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
        remote.countdown?.let { seconds ->
            Text("$seconds", fontSize = COUNTDOWN_SIZE, fontWeight = FontWeight.Light)
        }
    }

/** Skips pictures if the phone can't keep up. Null until the first one. */
@Composable
private fun latestImage(pictures: StateFlow<ByteArray?>): ImageBitmap? {
    val image by
        produceState<ImageBitmap?>(null, pictures) {
            pictures.filterNotNull().collect { picture ->
                decodePicture(picture)?.let { decoded -> value = decoded }
            }
        }
    return image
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

private const val LOST_ALPHA = 0.35f
private val COUNTDOWN_SIZE = 110.sp

/** The picture turns black during an exposure. */
private const val DARKEN_MS = 70
private const val LIGHTEN_MS = 150
