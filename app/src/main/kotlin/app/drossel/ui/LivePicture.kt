package app.drossel.ui

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.PhotoResult
import app.drossel.R
import app.drossel.Remote
import drossel.camera.Focus
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private suspend fun decode(jpeg: ByteArray): ImageBitmap? =
    withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() }

private const val PICTURE_SHAPE = 640f / 424

@Composable
fun LivePicture(remote: Remote, pictures: StateFlow<ByteArray?>, onTap: () -> Unit) = Box(
    Modifier.aspectRatio(PICTURE_SHAPE).background(Color(0xFF111111)).pointerInput(Unit) { detectTapGestures { onTap() } },
    contentAlignment = Alignment.Center,
) {
    val image by produceState<ImageBitmap?>(null, pictures) {
        // Skips pictures if the phone can't keep up.
        pictures.collect { picture -> if (picture != null) decode(picture)?.let { value = it } }
    }
    val label = stringResource(R.string.live_view)
    image?.let {
        Image(
            it,
            contentDescription = label,
            Modifier.fillMaxSize().alpha(if (remote.problem == null) 1f else 0.35f),
            contentScale = ContentScale.Fit,
        )
    }

    val isExposing = remote.isShooting && remote.countdown == null
    val blink = remember { Animatable(0f) }
    LaunchedEffect(isExposing) {
        if (isExposing) blink.animateTo(1f, tween(70))
        blink.animateTo(0f, tween(150))
    }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = blink.value) })

    remote.countdown?.let { Text("$it", fontSize = 110.sp, fontWeight = FontWeight.Light) }
}

/** How the focus or the photo went, or why there's no picture. */
@Composable
fun BoxScope.LiveMessage(remote: Remote, pictures: StateFlow<ByteArray?>) {
    val picture by pictures.collectAsStateWithLifecycle()
    val isLate by produceState(false, picture) {
        value = false
        delay(LATE_MS)
        value = true
    }
    val focus = remote.status?.focus.takeIf { remote.isFocusHeld }
    val (text, color) = when {
        remote.result == PhotoResult.TAKEN -> R.string.photo_taken to Good
        remote.result == PhotoResult.NO_FOCUS -> R.string.no_focus to Bad
        remote.result == PhotoResult.DECLINED -> R.string.no_photo to Bad
        isLate && !remote.isShooting -> R.string.waiting_for_picture to Color.White
        focus == Focus.FOCUSED -> R.string.focused to Good
        focus == Focus.FAILED -> R.string.cannot_focus to Bad
        focus != null -> R.string.focusing to Color.White
        else -> return
    }
    Row(
        Modifier.align(Alignment.TopCenter).abovePicture().padding(10.dp)
            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Just above the picture in the middle of this space, or on its upper edge if there's no room. */
private fun Modifier.abovePicture() = layout { content, space ->
    val message = content.measure(space.copy(minWidth = 0, minHeight = 0))
    val picture = minOf(space.maxHeight.toFloat(), space.maxWidth / PICTURE_SHAPE)
    val room = ((space.maxHeight - picture) / 2).roundToInt()
    layout(message.width, message.height) {
        message.place(0, if (room >= message.height) room - message.height else room)
    }
}

private val Good = Color(0xFF7EE095)
private val Bad = Color(0xFFFFB4AB)
private const val LATE_MS = 1_000L
