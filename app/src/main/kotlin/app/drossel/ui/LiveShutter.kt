package app.drossel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import app.drossel.RemoteSetting

@Composable
fun ShutterRow(live: LiveState, dial: OpenDial?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            BesideReading(live, dial, shootingSetting(live.remote))
        }
        LiveShutter(live)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (!live.remote.showsVideo) BesideReading(live, dial, RemoteSetting.TIMER)
        }
    }
    Hint(live.remote, live.press, Modifier.padding(top = 12.dp))
}

/** If a camera has both, videos can be chosen on the camera. */
private fun shootingSetting(remote: Remote): RemoteSetting {
    val hasBurst = remote.status?.isBurst != null
    return if (hasBurst && !remote.showsVideo) RemoteSetting.BURST else RemoteSetting.VIDEO
}

/** For the settings next to the shutter. */
@Composable
private fun BesideReading(live: LiveState, dial: OpenDial?, setting: RemoteSetting) {
    val reading = readingOf(setting, live.loadedStatus) ?: return
    val size = Modifier.widthIn(min = SIDE_BUTTON_SIZE).heightIn(min = SIDE_BUTTON_SIZE)
    LiveReading(live, dial, reading, size)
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
fun ShutterColumn(live: LiveState, dial: OpenDial?) {
    val fontScale = LocalDensity.current.fontScale
    val sideHeight = SIDE_ICON_HEIGHT + SIDE_TEXT_HEIGHT * fontScale
    val hintHeight = tallestHint(HINT_WIDTH)
    Box(
        Modifier.padding(top = hintHeight, bottom = 28.dp).height(sideHeight),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (!live.remote.showsVideo) BesideReading(live, dial, RemoteSetting.TIMER)
    }
    LiveShutter(live)
    Box(
        Modifier.padding(top = 28.dp).height(sideHeight),
        contentAlignment = Alignment.TopCenter,
    ) {
        BesideReading(live, dial, shootingSetting(live.remote))
    }
    Box(Modifier.height(hintHeight)) { Hint(live.remote, live.press) }
}

val HINT_WIDTH = 108.dp

/** The buttons next to the shutter. */
private val SIDE_BUTTON_SIZE = 54.dp
private val SIDE_ICON_HEIGHT = 38.dp
private val SIDE_TEXT_HEIGHT = 20.dp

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
