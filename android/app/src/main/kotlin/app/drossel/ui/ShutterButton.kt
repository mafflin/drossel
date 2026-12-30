package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.R

private val PRESS_KEYS = setOf(Key.Enter, Key.Spacebar, Key.DirectionCenter)

val SHUTTER_SIZE = 84.dp
private val DISC_SIZE = 73.dp
private val PRESSED_DISC_SIZE = 64.dp

/** While the camera is busy, and for the square that stops a recording. */
private val SMALL_DISC_SIZE = 43.dp
private val STOP_SQUARE_CORNER = 8.dp

private const val BUSY_SCALE = 1.25f
private const val BUSY_GROW_MS = 600
private const val DISABLED_ALPHA = 0.38f

private const val HOLD_MS = 300L

/** From the button's middle, compared to its width. A bit outside still counts as on it. */
private const val AWAY_DISTANCE = 0.85f

/** After [AWAY], letting go does nothing. */
enum class Press {
    NONE,
    ON,
    AWAY,
}

enum class ShutterLook(@StringRes val label: Int) {
    PHOTO(R.string.shutter),
    RECORD(R.string.record_video),
    STOP(R.string.stop_recording),
}

class ShutterState(
    val isEnabled: Boolean,
    val isBusy: Boolean,
    val canHold: Boolean,
    /**
     * Shoots until letting go or sliding off. With a keyboard or a screen reader, one press starts
     * and the next one stops.
     */
    val isBurst: Boolean,
    val isBursting: Boolean,
    val look: ShutterLook,
)

/** Every [hold] is followed by either [shoot] or [cancelHold]. */
class ShutterActions(
    val press: (Press) -> Unit,
    val shoot: () -> Unit,
    val hold: () -> Unit,
    val cancelHold: () -> Unit,
    val startBurst: () -> Unit,
    val stopBurst: () -> Unit,
)

@Composable
fun ShutterButton(press: Press, state: ShutterState, actions: ShutterActions) {
    val finger = rememberShutterFinger(state, actions)
    val label = stringResource(state.look.label)
    val stopLabel = stringResource(R.string.stop_burst)
    val isVisible = state.isEnabled || state.isBusy || state.isBursting

    Box(
        Modifier.size(SHUTTER_SIZE)
            .alpha(if (isVisible) 1f else DISABLED_ALPHA)
            .background(RemoteColors.control, CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = label
                if (!state.isEnabled && !state.isBursting) disabled()
                onClick(if (state.isBursting) stopLabel else null) { finger.click() }
            }
            .onPressKey { finger.click() }
            .focusable()
            .pointerInput(Unit) { awaitEachGesture { with(finger) { awaitPress() } } },
        contentAlignment = Alignment.Center,
    ) {
        ShutterDisc(press, state)
    }
}

private fun Modifier.onPressKey(onPress: () -> Unit) = onKeyEvent { event ->
    val isPressKey = event.key in PRESS_KEYS
    if (isPressKey && event.type == KeyEventType.KeyUp) onPress()
    isPressKey
}

/** Shrinks while pressed, and becomes a square to stop a recording. */
@Composable
private fun ShutterDisc(press: Press, state: ShutterState) {
    val isSquare = state.look == ShutterLook.STOP && !state.isBusy
    val size by
        animateDpAsState(
            discSize(press, isSmall = isSquare || state.isBusy),
            spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
            label = "disc size",
        )
    val corner by
        animateDpAsState(
            if (isSquare) STOP_SQUARE_CORNER else DISC_SIZE / 2,
            label = "disc corner",
        )
    val color by animateColorAsState(discColor(press, state), label = "disc color")
    Box(
        Modifier.scale(discScale(state.isBusy))
            .size(size)
            .background(color, RoundedCornerShape(corner))
    )
}

private fun discSize(press: Press, isSmall: Boolean): Dp =
    when {
        isSmall -> SMALL_DISC_SIZE
        press == Press.NONE -> DISC_SIZE
        else -> PRESSED_DISC_SIZE
    }

@Composable
private fun discColor(press: Press, state: ShutterState): Color =
    when {
        press == Press.AWAY -> RemoteColors.inactive
        state.look != ShutterLook.PHOTO -> RemoteColors.recordButton
        press == Press.ON && !state.isBusy -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }

/** Grows and shrinks while the camera is busy, then eases back. */
@Composable
private fun discScale(isBusy: Boolean): Float {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(isBusy) {
        if (isBusy) {
            val growAndShrink = infiniteRepeatable<Float>(tween(BUSY_GROW_MS), RepeatMode.Reverse)
            scale.animateTo(BUSY_SCALE, growAndShrink)
        } else {
            scale.animateTo(1f)
        }
    }
    return scale.value
}

@Composable
private fun rememberShutterFinger(state: ShutterState, actions: ShutterActions): ShutterFinger {
    // Holding the focus changes these, which must not end the gesture.
    val latestState = rememberUpdatedState(state)
    val latestActions = rememberUpdatedState(actions)
    return remember { ShutterFinger(latestState, latestActions) }
}

/** Turns touches and clicks into actions. */
private class ShutterFinger(
    latestState: State<ShutterState>,
    latestActions: State<ShutterActions>,
) {
    private val state by latestState
    private val actions by latestActions

    private var isAway = false

    /** For a keyboard or a screen reader. Returns false if there was nothing to do. */
    fun click(): Boolean {
        when {
            state.isBursting -> actions.stopBurst()
            !state.isEnabled -> return false
            state.isBurst -> actions.startBurst()
            else -> actions.shoot()
        }
        return true
    }

    suspend fun AwaitPointerEventScope.awaitPress() {
        awaitFirstDown().consume()
        if (state.isBursting) actions.stopBurst() // Started without a finger.
        when {
            !state.isEnabled -> return
            state.isBurst -> awaitBurst()
            else -> awaitPhoto()
        }
    }

    private suspend fun AwaitPointerEventScope.awaitBurst() {
        actions.press(Press.ON)
        actions.startBurst()
        try {
            awaitRelease { isNowAway -> if (isNowAway) actions.stopBurst() }
        } finally {
            // Also if Android takes the touch away.
            actions.press(Press.NONE)
            actions.stopBurst()
        }
    }

    private suspend fun AwaitPointerEventScope.awaitPhoto() {
        var isHeld = false
        var shoots = false
        isAway = false
        actions.press(Press.ON)
        try {
            val shortPress = awaitShortPress()
            isHeld = shortPress == null
            val isReleased = shortPress ?: holdUntilRelease()
            shoots = isReleased && !isAway
        } finally {
            // Also if the screen closes under the finger.
            actions.press(Press.NONE)
            if (isHeld && !shoots) actions.cancelHold()
        }
        if (shoots) actions.shoot()
    }

    /** Null if the finger is still down after a moment. */
    private suspend fun AwaitPointerEventScope.awaitShortPress(): Boolean? {
        if (!state.canHold) return awaitRelease(::onMove)
        return withTimeoutOrNull(HOLD_MS) { awaitRelease(::onMove) }
    }

    private suspend fun AwaitPointerEventScope.holdUntilRelease(): Boolean {
        actions.hold()
        return awaitRelease(::onMove)
    }

    private fun onMove(isNowAway: Boolean) {
        if (isNowAway == isAway) return
        isAway = isNowAway
        actions.press(if (isNowAway) Press.AWAY else Press.ON)
    }
}

/** Returns false if Android took the touch away, for example for a system gesture. */
private suspend fun AwaitPointerEventScope.awaitRelease(
    onMove: (isAway: Boolean) -> Unit
): Boolean {
    while (true) {
        val changes = awaitPointerEvent().changes
        val finger = changes.first()
        val isReleased = changes.none { change -> change.pressed }
        if (isReleased) return changes.none { change -> change.isConsumed }
        val center = Offset(size.width / 2f, size.height / 2f)
        onMove((finger.position - center).getDistance() > size.width * AWAY_DISTANCE)
        for (change in changes) change.consume()
    }
}
