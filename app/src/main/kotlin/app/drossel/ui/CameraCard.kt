package app.drossel.ui

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.SavedCamera

class CardActions(
    val getPicked: () -> Unit,
    val browseAll: () -> Unit,
    val openRemote: () -> Unit,
    val disconnect: () -> Unit,
    val menu: CardMenuActions,
    val moves: CardMoves,
)

class CardMenuActions(
    val rename: () -> Unit,
    val chooseColor: () -> Unit,
    val forget: () -> Unit,
)

/** For screen readers. Null where the card can't go. */
class CardMoves(val up: (() -> Unit)?, val down: (() -> Unit)?)

enum class CardStatus {
    NOT_CONNECTED,
    CONNECTED,
    DISCONNECTING,
}

@Composable
fun CameraCard(
    camera: SavedCamera,
    status: CardStatus,
    canUse: Boolean,
    actions: CardActions,
    modifier: Modifier,
) {
    val colors = cameraColors(camera.color)
    Card(
        modifier,
        shape = CardShape,
        colors = CardDefaults.cardColors(colors.card, MaterialTheme.colorScheme.onSurface),
    ) {
        if (isSideways()) {
            WideCard(camera, status, canUse, actions, colors.button)
        } else {
            NarrowCard(camera, status, canUse, actions, colors.button)
        }
    }
}

@Composable
private fun WideCard(
    camera: SavedCamera,
    status: CardStatus,
    canUse: Boolean,
    actions: CardActions,
    buttonColor: Color,
) =
    Row(
        Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CameraIcon(camera.model)
        NameAndStatus(camera, status, actions, Modifier.weight(1f).padding(start = 4.dp))
        if (status == CardStatus.CONNECTED) DisconnectButton(actions.disconnect)
        GetPickedButton(canUse, actions.getPicked, Modifier.widthIn(min = 176.dp))
        RoundButtons(buttonColor, canUse, actions)
        CardMenu(camera.name, actions.menu)
    }

@Composable
private fun NarrowCard(
    camera: SavedCamera,
    status: CardStatus,
    canUse: Boolean,
    actions: CardActions,
    buttonColor: Color,
) =
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CameraIcon(camera.model)
            NameAndStatus(camera, status, actions, Modifier.weight(1f).padding(horizontal = 12.dp))
            if (status == CardStatus.CONNECTED) DisconnectButton(actions.disconnect)
            CardMenu(camera.name, actions.menu)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GetPickedButton(canUse, actions.getPicked, Modifier.weight(1f))
            RoundButtons(buttonColor, canUse, actions)
        }
    }

@Composable
private fun NameAndStatus(
    camera: SavedCamera,
    status: CardStatus,
    actions: CardActions,
    modifier: Modifier,
) {
    val moves =
        listOfNotNull(
            actions.moves.up?.let { move -> moveAction(R.string.move_up, move) },
            actions.moves.down?.let { move -> moveAction(R.string.move_down, move) },
        )
    val scheme = MaterialTheme.colorScheme
    Column(modifier.semantics(mergeDescendants = true) { customActions = moves }) {
        Text(camera.name, style = MaterialTheme.typography.titleLarge)
        Text(
            when (status) {
                CardStatus.DISCONNECTING -> stringResource(R.string.disconnecting)
                CardStatus.CONNECTED -> stringResource(R.string.connected)
                CardStatus.NOT_CONNECTED -> lastUsedText(camera.lastUsed)
            },
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (status == CardStatus.CONNECTED) scheme.tertiary else scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun moveAction(@StringRes label: Int, move: () -> Unit) =
    CustomAccessibilityAction(stringResource(label)) {
        move()
        true
    }

@Composable
private fun lastUsedText(lastUsed: Long?): String {
    if (lastUsed == null) return stringResource(R.string.never_used)
    val now = System.currentTimeMillis()
    val day = DateUtils.getRelativeTimeSpanString(lastUsed, now, DateUtils.DAY_IN_MILLIS)
    return stringResource(R.string.last_used, day.toString().replaceFirstChar(Char::lowercase))
}

@Composable
private fun DisconnectButton(onDisconnect: () -> Unit) =
    IconButton(onDisconnect) {
        Icon(painterResource(R.drawable.ic_disconnect), stringResource(R.string.disconnect))
    }

@Composable
private fun GetPickedButton(canUse: Boolean, onGetPicked: () -> Unit, modifier: Modifier) =
    Button(
        onGetPicked,
        modifier.mainButtonHeight(),
        enabled = canUse,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            stringResource(R.string.get_picked),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }

@Composable
private fun RoundButtons(color: Color, canUse: Boolean, actions: CardActions) {
    RoundButton(R.string.browse_all, R.drawable.ic_grid, color, canUse, actions.browseAll)
    RoundButton(R.string.remote_control, R.drawable.ic_remote, color, canUse, actions.openRemote)
}

@Composable
private fun CardMenu(name: String, actions: CardMenuActions) = Box {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) {
        Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_label, name))
    }
    DropdownMenu(isOpen, { isOpen = false }) {
        val items =
            listOf(
                R.string.rename to actions.rename,
                R.string.color to actions.chooseColor,
                R.string.forget to actions.forget,
            )
        for ([label, action] in items) {
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = {
                    isOpen = false
                    action()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoundButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val name = stringResource(label)
    TooltipBox(
        positionProvider =
            TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(name) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(
            onClick,
            Modifier.size(MAIN_BUTTON_HEIGHT),
            enabled,
            colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = color,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
        ) {
            Icon(painterResource(icon), contentDescription = name)
        }
    }
}
