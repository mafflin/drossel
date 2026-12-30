package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.Remote
import app.drossel.RemoteSetting

/** One half of the switch. */
private val HALF_SIZE = 48.dp
private val CIRCLE_MARGIN = 2.dp
private val ICON_SIZE = 24.dp
private const val DISABLED_ALPHA = 0.38f

private enum class ShootingChoice(
    val setting: RemoteSetting,
    @DrawableRes val icon: Int,
    @StringRes val label: Int,
) {
    SINGLE(RemoteSetting.BURST, R.drawable.ic_single, R.string.single),
    BURST(RemoteSetting.BURST, R.drawable.ic_burst, R.string.burst),
    PHOTO(RemoteSetting.VIDEO, R.drawable.ic_camera, R.string.photo),
    VIDEO(RemoteSetting.VIDEO, R.drawable.ic_video, R.string.video),
}

/**
 * Switches between single photos and bursts, or between photos and videos. Always takes its space,
 * so that nothing jumps.
 */
@Composable
fun ShootingSwitch(live: LiveState, isVertical: Boolean) {
    val length = HALF_SIZE * 2
    val width = if (isVertical) HALF_SIZE else length
    val height = if (isVertical) length else HALF_SIZE
    val size = DpSize(width = width, height = height)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (!live.remote.isRecording) SwitchOrIcon(live, isVertical)
    }
}

@Composable
private fun SwitchOrIcon(live: LiveState, isVertical: Boolean) {
    val setting = shootingSetting(live.remote)
    val reading = readingOf(setting, live.loadedStatus) ?: return
    if (setting in live.changeable) {
        TwoPartSwitch(live, setting, isVertical)
    } else {
        FixedIcon(reading)
    }
}

/** If a camera has both, videos can be chosen on the camera. */
private fun shootingSetting(remote: Remote): RemoteSetting {
    val hasBurst = remote.status?.isBurst != null
    return if (hasBurst && !remote.showsVideo) RemoteSetting.BURST else RemoteSetting.VIDEO
}

/** Can only be changed on the camera. */
@Composable
private fun FixedIcon(reading: Reading) {
    val icon = reading.icon ?: return
    val label = stringResource(reading.setting.label)
    Icon(
        painterResource(icon),
        contentDescription = null,
        Modifier.size(ICON_SIZE).clearAndSetSemantics {
            contentDescription = label
            stateDescription = reading.fullValue
        },
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TwoPartSwitch(live: LiveState, setting: RemoteSetting, isVertical: Boolean) {
    val choices = ShootingChoice.entries.filter { choice -> choice.setting == setting }
    // Turned counterclockwise, the first one is at the bottom.
    val shown = if (isVertical) choices.asReversed() else choices
    val chosen = chosenFor(setting, live.remote)
    val alpha = if (live.canChange(setting)) 1f else DISABLED_ALPHA
    val label = stringResource(setting.label)
    Box(
        Modifier.alpha(alpha)
            .background(RemoteColors.control, CircleShape)
            .selectableGroup()
            .semantics { contentDescription = label }
    ) {
        ChosenCircle(position = shown.indexOf(chosen), isVertical)
        if (isVertical) {
            Column { ChoiceButtons(live, shown, chosen) }
        } else {
            Row { ChoiceButtons(live, shown, chosen) }
        }
    }
}

private fun chosenFor(setting: RemoteSetting, remote: Remote): ShootingChoice {
    val isBurstSetting = setting == RemoteSetting.BURST
    return when {
        isBurstSetting && remote.shootsBursts -> ShootingChoice.BURST
        isBurstSetting -> ShootingChoice.SINGLE
        remote.showsVideo -> ShootingChoice.VIDEO
        else -> ShootingChoice.PHOTO
    }
}

@Composable
private fun ChoiceButtons(live: LiveState, shown: List<ShootingChoice>, chosen: ShootingChoice) {
    for (choice in shown) {
        val isEnabled = live.canChange(choice.setting)
        ChoiceButton(choice, isChosen = choice == chosen, isEnabled = isEnabled) {
            live.switchShooting(choice.setting)
        }
    }
}

/** Slides to the chosen half. */
@Composable
private fun ChosenCircle(position: Int, isVertical: Boolean) {
    val distance by animateDpAsState(HALF_SIZE * position)
    val place = Modifier.offset {
        val pixels = distance.roundToPx()
        if (isVertical) IntOffset(x = 0, y = pixels) else IntOffset(x = pixels, y = 0)
    }
    Box(place.size(HALF_SIZE).padding(CIRCLE_MARGIN).background(RemoteColors.chosen, CircleShape))
}

/** A tap on the chosen one does nothing. */
@Composable
private fun ChoiceButton(
    choice: ShootingChoice,
    isChosen: Boolean,
    isEnabled: Boolean,
    onChoose: () -> Unit,
) {
    Box(
        Modifier.size(HALF_SIZE).clip(CircleShape).selectable(
            selected = isChosen,
            enabled = isEnabled,
            role = Role.RadioButton,
        ) {
            if (!isChosen) onChoose()
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(choice.icon),
            stringResource(choice.label),
            Modifier.size(ICON_SIZE),
            tint = if (isChosen) RemoteColors.onChosen else Color.White,
        )
    }
}
