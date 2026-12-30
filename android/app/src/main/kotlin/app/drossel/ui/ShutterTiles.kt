package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.Remote
import app.drossel.RemoteSetting
import drossel.camera.RemoteStatus

/** With the usual text size. */
private val TILE_SIZE = 56.dp

/** Larger ones wouldn't fit next to the shutter. */
private const val MAX_TILE_SCALE = 1.5f

private val ICON_SIZE = 26.dp
private val ICON_SIZE_ABOVE_TEXT = 20.dp
private const val DISABLED_ALPHA = 0.38f

private val TILE_SHAPE = RoundedCornerShape(16.dp)
private val PRESSED_SHAPE = RoundedCornerShape(24.dp)
private val SHOOTING_SHAPES = IconButtonShapes(TILE_SHAPE, PRESSED_SHAPE)
private val TIMER_SHAPES = IconToggleButtonShapes(TILE_SHAPE, PRESSED_SHAPE, CircleShape)

private class TileColors(val tile: Color, val content: Color)

private val OFF_COLORS = TileColors(tile = RemoteColors.control, content = Color.White)

/** Grows with the text. */
@Composable
fun tileSize(): Dp = TILE_SIZE * LocalDensity.current.fontScale.coerceIn(1f, MAX_TILE_SCALE)

/** Each tap sets the next time. Round while one is set. */
@Composable
fun TimerTile(live: LiveState) {
    val reading = readingOf(RemoteSetting.TIMER, live.loadedStatus) ?: return
    val isOn = live.loadedStatus?.selfTimer != RemoteStatus.TIMER_OFF
    val time = if (isOn) reading.value else null
    val colors = timerColors(isOn)
    if (reading.setting !in live.changeable) {
        FixedTile(reading, time, colors, Modifier.alpha(DISABLED_ALPHA))
        return
    }

    val label = stringResource(reading.setting.label)
    val enabled = live.canChange(reading.setting)
    val setNextTimer = live.actions.shooting.setNextTimer
    FilledIconToggleButton(
        checked = isOn,
        onCheckedChange = { setNextTimer() },
        shapes = TIMER_SHAPES,
        modifier =
            Modifier.tile(tileSize(), enabled)
                .describeAsButton(label, value = reading.fullValue, enabled, setNextTimer),
        enabled = enabled,
        colors = toggleButtonColors(colors),
    ) {
        TileContent(reading.icon, time)
    }
}

/** Switches between single photos and bursts, or between photos and videos. */
@Composable
fun ShootingTile(live: LiveState) {
    val reading = readingOf(shootingSetting(live.remote), live.loadedStatus) ?: return
    if (reading.setting !in live.changeable) {
        val colors = TileColors(Color.Transparent, MaterialTheme.colorScheme.onSurfaceVariant)
        FixedTile(reading, text = null, colors, Modifier)
        return
    }

    val label = stringResource(reading.setting.label)
    val enabled = live.canChange(reading.setting)
    FilledIconButton(
        onClick = { live.switchShooting(reading.setting) },
        shapes = SHOOTING_SHAPES,
        modifier = Modifier.tile(tileSize(), enabled).describe(label, value = reading.fullValue),
        enabled = enabled,
        colors = shootingButtonColors(),
    ) {
        TileContent(reading.icon, text = null)
    }
}

/** If a camera has both, videos can be chosen on the camera. */
private fun shootingSetting(remote: Remote): RemoteSetting {
    val hasBurst = remote.status?.isBurst != null
    return if (hasBurst && !remote.showsVideo) RemoteSetting.BURST else RemoteSetting.VIDEO
}

/** Can only be changed on the camera. */
@Composable
private fun FixedTile(reading: Reading, text: String?, colors: TileColors, modifier: Modifier) {
    val label = stringResource(reading.setting.label)
    Surface(
        modifier.size(tileSize()).clearAndSetSemantics {
            contentDescription = label
            stateDescription = reading.fullValue
        },
        shape = if (text == null) TILE_SHAPE else CircleShape,
        color = colors.tile,
        contentColor = colors.content,
    ) {
        TileContent(reading.icon, text)
    }
}

@Composable
private fun TileContent(@DrawableRes icon: Int?, text: String?) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            val iconSize = if (text == null) ICON_SIZE else ICON_SIZE_ABOVE_TEXT
            Icon(painterResource(icon), contentDescription = null, Modifier.size(iconSize))
        }
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                softWrap = false,
                maxLines = 1,
            )
        }
    }
}

private fun Modifier.tile(side: Dp, enabled: Boolean) =
    size(side).alpha(if (enabled) 1f else DISABLED_ALPHA)

private fun Modifier.describe(label: String, value: String) = semantics {
    contentDescription = label
    stateDescription = value
}

/** For a toggle button with more than two values. Screen readers would call it a checkbox. */
private fun Modifier.describeAsButton(
    label: String,
    value: String,
    enabled: Boolean,
    onTap: () -> Unit,
) = clearAndSetSemantics {
    role = Role.Button
    contentDescription = label
    stateDescription = value
    if (!enabled) disabled()
    onClick {
        onTap()
        true
    }
}

@Composable
private fun timerColors(isOn: Boolean): TileColors {
    if (!isOn) return OFF_COLORS
    val scheme = MaterialTheme.colorScheme
    return TileColors(tile = scheme.primary, content = scheme.onPrimary)
}

/** Disabled tiles keep their colors, because they are see-through already. */
@Composable
private fun shootingButtonColors(): IconButtonColors =
    IconButtonDefaults.filledIconButtonColors(
        containerColor = OFF_COLORS.tile,
        contentColor = OFF_COLORS.content,
        disabledContainerColor = OFF_COLORS.tile,
        disabledContentColor = OFF_COLORS.content,
    )

@Composable
private fun toggleButtonColors(colors: TileColors): IconToggleButtonColors =
    IconButtonDefaults.filledIconToggleButtonColors(
        containerColor = colors.tile,
        contentColor = colors.content,
        disabledContainerColor = colors.tile,
        disabledContentColor = colors.content,
        checkedContainerColor = colors.tile,
        checkedContentColor = colors.content,
    )
