package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.unit.dp
import app.drossel.R

/** A finger on the shutter. [AWAY] has slid off it, so letting go doesn't take a photo. */
enum class Press {
    NONE,
    ON,
    AWAY,
}

/**
 * Tap to shoot. If [canHold], holding it focuses and letting go shoots. Every [onHold] is followed
 * by either [onShoot] or [onCancelHold].
 *
 * If [isBurst], it shoots from touching it until letting go or sliding off. With a keyboard or a
 * screen reader, one press starts and the next one stops.
 */
@Composable
fun ShutterButton(
    press: Press,
    onPress: (Press) -> Unit,
    enabled: Boolean,
    isBusy: Boolean,
    canHold: Boolean,
    isBurst: Boolean,
    isBursting: Boolean,
    onShoot: () -> Unit,
    onHold: () -> Unit,
    onCancelHold: () -> Unit,
    onStartBurst: () -> Unit,
    onStopBurst: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The gesture must go on when these change, because holding the focus changes what the camera
    // offers.
    val isEnabled by rememberUpdatedState(enabled)
    val holds by rememberUpdatedState(canHold)
    val tell by rememberUpdatedState(onPress)
    val shoot by rememberUpdatedState(onShoot)
    val hold by rememberUpdatedState(onHold)
    val cancelHold by rememberUpdatedState(onCancelHold)
    val shootsBurst by rememberUpdatedState(isBurst)
    val startBurst by rememberUpdatedState(onStartBurst)
    val stopBurst by rememberUpdatedState(onStopBurst)
    val isRunning by rememberUpdatedState(isBursting)
    val label = stringResource(R.string.shutter)
    val stopLabel = stringResource(R.string.stop_burst)
    val click = {
        when {
            isRunning -> stopBurst()
            isEnabled && shootsBurst -> startBurst()
            isEnabled -> shoot()
        }
    }

    Box(
        modifier
            .size(84.dp)
            .alpha(if (enabled || isBusy || isBursting) 1f else 0.38f)
            .semantics {
                role = Role.Button
                contentDescription = label
                if (!enabled && !isBursting) disabled()
                onClick(if (isBursting) stopLabel else null) {
                    val canClick = isRunning || isEnabled
                    click()
                    canClick
                }
            }
            .onKeyEvent {
                val isPress =
                    it.key == Key.Enter || it.key == Key.Spacebar || it.key == Key.DirectionCenter
                if (isPress && it.type == KeyEventType.KeyUp) click()
                isPress
            }
            .focusable()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    if (isRunning) stopBurst() // Started without a finger.
                    if (!isEnabled) return@awaitEachGesture
                    if (shootsBurst) {
                        tell(Press.ON)
                        startBurst()
                        try {
                            awaitRelease { isAway -> if (isAway) stopBurst() }
                        } finally {
                            // Also gets here when Android takes the touch away.
                            tell(Press.NONE)
                            stopBurst()
                        }
                        return@awaitEachGesture
                    }
                    var away = false
                    var held = false
                    var shoots = false
                    val onMove = { isAway: Boolean ->
                        if (isAway != away) {
                            away = isAway
                            tell(if (isAway) Press.AWAY else Press.ON)
                        }
                    }
                    tell(Press.ON)
                    try {
                        // Null if the finger is still down after that time.
                        var released =
                            if (holds) withTimeoutOrNull(HOLD_MS) { awaitRelease(onMove) }
                            else awaitRelease(onMove)
                        if (released == null) {
                            held = true
                            hold()
                            released = awaitRelease(onMove)
                        }
                        shoots = released && !away
                    } finally {
                        // Also gets here when the screen closes under the finger.
                        tell(Press.NONE)
                        if (held && !shoots) cancelHold()
                    }
                    if (shoots) shoot()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                Modifier.fillMaxSize(),
                color = Color.White,
                strokeWidth = 5.dp,
                trackColor = RemoteColors.track,
            )
        } else {
            Box(Modifier.fillMaxSize().border(5.dp, Color.White, CircleShape))
        }
        val color =
            when {
                isBusy || press == Press.AWAY -> RemoteColors.inactive
                press == Press.ON -> MaterialTheme.colorScheme.primary
                else -> Color.White
            }
        Box(Modifier.size(if (press == Press.NONE) 64.dp else 54.dp).background(color, CircleShape))
    }
}

/** Returns false if Android took the touch away, for example for a system gesture. */
private suspend fun AwaitPointerEventScope.awaitRelease(
    onMove: (isAway: Boolean) -> Unit
): Boolean {
    while (true) {
        val changes = awaitPointerEvent().changes
        val finger = changes.first()
        if (changes.none { it.pressed }) return changes.none { it.isConsumed }
        val center = Offset(size.width / 2f, size.height / 2f)
        onMove((finger.position - center).getDistance() > size.width * AWAY_DISTANCE)
        changes.forEach { it.consume() }
    }
}

private const val HOLD_MS = 300L

/**
 * From the middle of the button, compared to its width. A bit outside the button still counts as on
 * it.
 */
private const val AWAY_DISTANCE = 0.85f
