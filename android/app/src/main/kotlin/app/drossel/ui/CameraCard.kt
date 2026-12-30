package app.drossel.ui

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.SavedCamera

/** Keeps a short label from making the button narrow. */
private val CONNECT_MIN_WIDTH = 176.dp

class CardActions(
    /** Also goes back to the photos of a connected camera. */
    val connect: () -> Unit,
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
    val color = cameraColors(camera.color).card
    Card(
        modifier,
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(color, MaterialTheme.colorScheme.onSurface),
    ) {
        if (isSideways()) {
            WideCard(camera, status, canUse, actions)
        } else {
            NarrowCard(camera, status, canUse, actions)
        }
    }
}

@Composable
private fun WideCard(
    camera: SavedCamera,
    status: CardStatus,
    canUse: Boolean,
    actions: CardActions,
) =
    Row(
        Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CameraIcon(camera.model)
        NameAndStatus(camera, status, actions, Modifier.weight(1f).padding(start = 4.dp))
        if (status == CardStatus.CONNECTED) DisconnectButton(actions.disconnect)
        ConnectButton(status, canUse, actions.connect, Modifier.widthIn(min = CONNECT_MIN_WIDTH))
        CardMenu(camera.name, actions.menu)
    }

@Composable
private fun NarrowCard(
    camera: SavedCamera,
    status: CardStatus,
    canUse: Boolean,
    actions: CardActions,
) =
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CameraIcon(camera.model)
            NameAndStatus(camera, status, actions, Modifier.weight(1f).padding(horizontal = 12.dp))
            if (status == CardStatus.CONNECTED) DisconnectButton(actions.disconnect)
            CardMenu(camera.name, actions.menu)
        }
        Spacer(Modifier.height(14.dp))
        ConnectButton(status, canUse, actions.connect, Modifier.fillMaxWidth())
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
private fun ConnectButton(
    status: CardStatus,
    canUse: Boolean,
    onConnect: () -> Unit,
    modifier: Modifier,
) {
    val isConnected = status == CardStatus.CONNECTED
    Button(
        onConnect,
        modifier.mainButtonHeight(),
        enabled = canUse,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            stringResource(if (isConnected) R.string.show_photos else R.string.connect),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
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
