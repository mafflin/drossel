package app.drossel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.Remote

/** Of the shutter's column in landscape. */
private val HINT_WIDTH = 108.dp

/** Around and between the shutter and its two neighbours. */
private const val GAP_COUNT = 4

/** Between the shutter and its neighbours in landscape, if the text is too large for more. */
private val MIN_GAP = 28.dp

/** Needs the whole width, so that all gaps in the row are equal, also at the screen's edges. */
@Composable
fun ShutterRow(live: LiveState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LastPhotoTile(live) }
        LiveShutter(live)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (!live.remote.showsVideo) TimerTile(live)
        }
    }
    Hint(live.remote, live.press, Modifier.padding(top = 12.dp))
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
        ShootingSwitch(live, isVertical = false)
    }
}

@Composable
private fun LiveShutter(live: LiveState) {
    val remote = live.remote
    val actions = live.actions.shooting
    ShutterButton(
        live.press,
        ShutterState(
            isEnabled = remote.canShoot,
            isBusy = remote.isBusy && !remote.isBursting,
            canHold = live.canFocus && !remote.showsVideo,
            isBurst = remote.shootsBursts,
            isBursting = remote.isBursting,
            look = lookOf(remote),
        ),
        ShutterActions(
            press = { newPress -> live.press = newPress },
            shoot = {
                live.dial.stop()
                if (remote.showsVideo) live.actions.video.startOrStop() else actions.shoot()
            },
            hold = actions.holdFocus,
            cancelHold = actions.releaseFocus,
            startBurst = {
                live.dial.stop()
                actions.burst.start()
            },
            stopBurst = actions.burst.stop,
        ),
    )
}

private fun lookOf(remote: Remote): ShutterLook =
    when {
        remote.isRecording -> ShutterLook.STOP
        remote.showsVideo -> ShutterLook.RECORD
        else -> ShutterLook.PHOTO
    }

/** With the switch at the same edge of the phone as below [ShutterRow]. */
@Composable
fun SidewaysShutter(live: LiveState, height: Dp) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        ShutterColumn(live, height)
        ShootingSwitch(live, isVertical = true)
    }

/** With equal gaps like [ShutterRow], unless large text needs more [height]. */
@Composable
private fun ShutterColumn(live: LiveState, height: Dp) {
    val tileHeight = tileSize()
    val equalGap = (height - SHUTTER_SIZE - tileHeight * 2) / GAP_COUNT
    val gap = maxOf(equalGap, MIN_GAP)
    val edgeGap = maxOf(gap, tallestHint(HINT_WIDTH))
    Column(Modifier.width(HINT_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = edgeGap, bottom = gap).height(tileHeight)) {
            if (!live.remote.showsVideo) TimerTile(live)
        }
        LiveShutter(live)
        Box(Modifier.padding(top = gap).height(tileHeight)) { LastPhotoTile(live) }
        Box(Modifier.height(edgeGap)) { Hint(live.remote, live.press) }
    }
}

/** Always reserved, so that the shutter doesn't move under the finger. */
@Composable
private fun tallestHint(width: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val hints =
        listOf(
            R.string.hint_release,
            R.string.hint_cancel,
            R.string.hint_stop,
            R.string.taking_photo,
        )
    return with(LocalDensity.current) {
        val space = Constraints(maxWidth = width.roundToPx())
        hints
            .map { hint -> measurer.measure(stringResource(hint), style, constraints = space) }
            .map { layout -> layout.size.height }
            .max()
            .toDp()
    }
}

/** Empty most of the time. */
@Composable
private fun Hint(remote: Remote, press: Press, modifier: Modifier = Modifier) {
    // Bursts and the countdown speak for themselves.
    val needsNoHint = remote.shootsBursts || remote.countdown != null
    val text =
        when {
            remote.isBursting -> R.string.hint_stop
            remote.isShooting && needsNoHint -> null
            remote.isShooting -> R.string.taking_photo
            remote.isBlocked -> null
            press == Press.AWAY -> R.string.hint_cancel
            remote.isFocusHeld -> R.string.hint_release
            else -> null
        }
    Text(
        if (text == null) "" else stringResource(text),
        modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
