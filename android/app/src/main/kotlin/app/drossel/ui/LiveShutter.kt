package app.drossel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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

val HINT_WIDTH = 108.dp

@Composable
fun ShutterRow(live: LiveState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ShootingTile(live) }
        LiveShutter(live)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (!live.remote.showsVideo) TimerTile(live)
        }
    }
    Hint(live.remote, live.press, Modifier.padding(top = 12.dp))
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
                actions.startBurst()
            },
            stopBurst = actions.stopBurst,
        ),
    )
}

private fun lookOf(remote: Remote): ShutterLook =
    when {
        remote.isRecording -> ShutterLook.STOP
        remote.showsVideo -> ShutterLook.RECORD
        else -> ShutterLook.PHOTO
    }

@Composable
fun ShutterColumn(live: LiveState) {
    val tileHeight = tileSize()
    val hintHeight = tallestHint(HINT_WIDTH)
    Box(Modifier.padding(top = hintHeight, bottom = 28.dp).height(tileHeight)) {
        if (!live.remote.showsVideo) TimerTile(live)
    }
    LiveShutter(live)
    Box(Modifier.padding(top = 28.dp).height(tileHeight)) { ShootingTile(live) }
    Box(Modifier.height(hintHeight)) { Hint(live.remote, live.press) }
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
    val text =
        when {
            remote.isBursting -> R.string.hint_stop
            remote.isShooting && (remote.shootsBursts || remote.countdown != null) -> null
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
