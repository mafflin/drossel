package app.drossel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.Outcome
import app.drossel.R
import app.drossel.Remote
import drossel.camera.Focus
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull

private const val PICTURE_SHAPE = 640f / 424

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

@Composable
fun BoxScope.LiveMessage(remote: Remote, pictures: StateFlow<ByteArray?>) {
    val picture by pictures.collectAsStateWithLifecycle()
    val isLate by
        produceState(false, picture) {
            value = false
            delay(LATE)
            value = true
        }
    val focus = remote.status?.focus.takeIf { remote.isFocusHeld }
    val bad = MaterialTheme.colorScheme.error
    val [text, color] =
        when {
            remote.result == Outcome.TAKEN -> R.string.photo_taken to RemoteColors.good
            remote.result == Outcome.NO_FOCUS -> R.string.no_focus to bad
            remote.result == Outcome.DECLINED -> R.string.no_photo to bad
            remote.result == Outcome.UNSURE -> R.string.unsure_photo to bad
            remote.result == Outcome.BURST_TAKEN -> R.string.photos_taken to RemoteColors.good
            remote.result == Outcome.NOT_CHANGED -> R.string.not_changed to bad
            remote.isShooting && remote.isBurst -> R.string.taking_photos to Color.White
            isLate && !remote.isShooting -> R.string.waiting_for_picture to Color.White
            focus == Focus.FOCUSED -> R.string.focused to RemoteColors.good
            focus == Focus.FAILED -> R.string.cannot_focus to bad
            focus != null -> R.string.focusing to Color.White
            remote.showsBluetoothTip -> R.string.slow_bluetooth to Color.White
            else -> return
        }
    Row(
        Modifier.align(Alignment.TopCenter)
            .abovePicture()
            .padding(10.dp)
            .background(Color.Black.copy(alpha = MESSAGE_ALPHA), CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .announced(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Just above the picture, or on its upper edge if there's no room. */
private fun Modifier.abovePicture() = layout { content, space ->
    val message = content.measure(space.copy(minWidth = 0, minHeight = 0))
    val picture = minOf(space.maxHeight.toFloat(), space.maxWidth / PICTURE_SHAPE)
    val room = ((space.maxHeight - picture) / 2).roundToInt()
    val top = if (room >= message.height) room - message.height else room
    layout(message.width, message.height) { message.place(0, top) }
}

private val LATE = 1.seconds

private const val LOST_ALPHA = 0.35f
private const val MESSAGE_ALPHA = 0.7f
private val COUNTDOWN_SIZE = 110.sp

/** The picture turns black during an exposure. */
private const val DARKEN_MS = 70
private const val LIGHTEN_MS = 150
