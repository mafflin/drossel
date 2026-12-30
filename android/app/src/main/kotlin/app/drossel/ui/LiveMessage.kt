package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.Outcome
import app.drossel.R
import app.drossel.Remote
import app.drossel.VideoStep
import drossel.camera.Focus
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private const val MINUTES_END = ':'
private const val SECONDS_LENGTH = 2

private val LATE = 1.seconds

/** Short enough that no second is skipped. */
private val TICK = 200.milliseconds

private val DOT_SIZE = 10.dp
private const val MESSAGE_ALPHA = 0.7f
private const val DIMMED_ALPHA = 0.2f
private const val BLINK_MS = 700

/** Says what's going on, just above the picture. Empty most of the time. */
@Composable
fun BoxScope.LiveMessage(remote: Remote, pictures: StateFlow<ByteArray?>) {
    val isLate = rememberIsLate(pictures)
    val place = Modifier.align(Alignment.TopCenter).abovePicture()
    val message = resultMessage(remote) ?: progressMessage(remote, isLate)
    when {
        message != null -> {
            val color = message.mood.color()
            MessagePill(place.announced(), dot = { Dot(color) }, stringResource(message.text))
        }
        remote.isRecording -> RecordingPill(remote, place)
        remote.showsBluetoothTip ->
            MessagePill(
                place.announced(),
                dot = { Dot(Color.White) },
                stringResource(R.string.slow_bluetooth),
            )
    }
}

/** Whether no picture has come for a moment. */
@Composable
private fun rememberIsLate(pictures: StateFlow<ByteArray?>): Boolean {
    val picture by pictures.collectAsStateWithLifecycle()
    val isLate by
        produceState(initialValue = false, picture) {
            value = false
            delay(LATE)
            value = true
        }
    return isLate
}

private enum class Mood {
    GOOD,
    NEUTRAL,
    BAD,
}

@Composable
private fun Mood.color(): Color =
    when (this) {
        Mood.GOOD -> RemoteColors.good
        Mood.NEUTRAL -> Color.White
        Mood.BAD -> MaterialTheme.colorScheme.error
    }

private class Message(@StringRes val text: Int, val mood: Mood)

private fun resultMessage(remote: Remote): Message? =
    when (remote.result) {
        Outcome.TAKEN -> Message(R.string.photo_taken, Mood.GOOD)
        Outcome.NO_FOCUS -> Message(R.string.no_focus, Mood.BAD)
        Outcome.DECLINED -> Message(R.string.no_photo, Mood.BAD)
        Outcome.UNSURE -> Message(R.string.unsure_photo, Mood.BAD)
        Outcome.BURST_TAKEN -> Message(R.string.photos_taken, Mood.GOOD)
        Outcome.NO_BURST_PREVIEW -> Message(R.string.no_burst_preview, Mood.NEUTRAL)
        Outcome.NOT_CHANGED -> Message(R.string.not_changed, Mood.BAD)
        Outcome.VIDEO_SAVED -> Message(R.string.video_saved, Mood.GOOD)
        Outcome.NOT_RECORDED -> Message(R.string.not_recorded, Mood.BAD)
        Outcome.STILL_RECORDING -> Message(R.string.still_recording, Mood.BAD)
        null -> null
    }

private fun progressMessage(remote: Remote, isLate: Boolean): Message? {
    remote.videoStep?.let { step ->
        return Message(textOf(step), Mood.NEUTRAL)
    }
    val isIdle = !remote.isShooting && !remote.isRecording
    return when {
        remote.isShooting && remote.shootsBursts -> Message(R.string.taking_photos, Mood.NEUTRAL)
        isLate && isIdle -> Message(R.string.waiting_for_picture, Mood.NEUTRAL)
        remote.isFocusHeld -> focusMessage(remote.status?.focus)
        else -> null
    }
}

@StringRes
private fun textOf(step: VideoStep): Int =
    when (step) {
        VideoStep.SWITCHING_TO_VIDEO -> R.string.switching_to_video
        VideoStep.SWITCHING_TO_PHOTO -> R.string.switching_to_photo
        VideoStep.STARTING -> R.string.starting_video
        VideoStep.SAVING -> R.string.saving_video
    }

private fun focusMessage(focus: Focus?): Message? =
    when (focus) {
        Focus.FOCUSED -> Message(R.string.focused, Mood.GOOD)
        Focus.FAILED -> Message(R.string.cannot_focus, Mood.BAD)
        Focus.NONE,
        Focus.FOCUSING -> Message(R.string.focusing, Mood.NEUTRAL)
        null -> null
    }

/** Not announced, because the time changes every second. */
@Composable
private fun RecordingPill(remote: Remote, modifier: Modifier) {
    val label = stringResource(R.string.recording)
    val time = recordingTime(remote)?.let(::clockText)
    val description = Modifier.clearAndSetSemantics {
        contentDescription = label
        if (time != null) stateDescription = time
    }
    MessagePill(modifier.then(description), dot = { BlinkingDot() }, time ?: label)
}

/** Null if neither the phone nor the camera knows. */
@Composable
private fun recordingTime(remote: Remote): Duration? {
    val start = remote.recordingSince
    if (start != null) return runningTime(start)
    // The a6400 sends 0 if it doesn't know.
    return remote.status?.recordingTime?.takeIf { seconds -> seconds > 0 }?.seconds
}

@Composable
private fun runningTime(start: TimeMark): Duration {
    val time by
        produceState(start.elapsedNow(), start) {
            while (true) {
                value = start.elapsedNow()
                delay(TICK)
            }
        }
    return time
}

/** For example 1:05. */
private fun clockText(time: Duration): String = time.toComponents { minutes, seconds, _ ->
    val paddedSeconds = "$seconds".padStart(SECONDS_LENGTH, padChar = '0')
    "$minutes$MINUTES_END$paddedSeconds"
}

@Composable
private fun MessagePill(modifier: Modifier, dot: @Composable () -> Unit, text: String) =
    Row(
        modifier
            .padding(10.dp)
            .background(Color.Black.copy(alpha = MESSAGE_ALPHA), CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dot()
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }

@Composable
private fun BlinkingDot() {
    val transition = rememberInfiniteTransition()
    val alpha by
        transition.animateFloat(
            initialValue = 1f,
            targetValue = DIMMED_ALPHA,
            infiniteRepeatable(tween(BLINK_MS), RepeatMode.Reverse),
        )
    Dot(RemoteColors.recording, Modifier.alpha(alpha))
}

@Composable
private fun Dot(color: Color, modifier: Modifier = Modifier) =
    Box(modifier.size(DOT_SIZE).background(color, CircleShape))

/** Just above the picture, or on its upper edge if there's no room. */
private fun Modifier.abovePicture() = layout { content, space ->
    val message = content.measure(space.copy(minWidth = 0, minHeight = 0))
    val picture = minOf(space.maxHeight.toFloat(), space.maxWidth / PICTURE_SHAPE)
    val room = ((space.maxHeight - picture) / 2).roundToInt()
    val top = if (room >= message.height) room - message.height else room
    layout(message.width, message.height) { message.place(0, top) }
}
