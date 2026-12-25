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
import androidx.compose.foundation.layout.heightIn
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

/** [onMoveUp] and [onMoveDown] are for screen readers. They're null where the card can't go. */
@Composable
fun CameraCard(
    camera: SavedCamera,
    modifier: Modifier,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    isConnected: Boolean,
    isDisconnecting: Boolean,
    canUse: Boolean,
    onGetPicked: () -> Unit,
    onBrowseAll: () -> Unit,
    onRemote: () -> Unit,
    onDisconnect: () -> Unit,
    onRename: () -> Unit,
    onColor: () -> Unit,
    onForget: () -> Unit,
) {
    val colors = cameraColors(camera.color)
    Card(
        modifier,
        shape = CardShape,
        colors = CardDefaults.cardColors(colors.card, MaterialTheme.colorScheme.onSurface),
    ) {
        val moves =
            listOf(R.string.move_up to onMoveUp, R.string.move_down to onMoveDown).mapNotNull {
                [label, move] ->
                val text = stringResource(label)
                move?.let {
                    CustomAccessibilityAction(text) {
                        it()
                        true
                    }
                }
            }
        val name: @Composable (Modifier) -> Unit = { nameModifier ->
            Column(nameModifier.semantics(mergeDescendants = true) { customActions = moves }) {
                Text(camera.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        isDisconnecting -> stringResource(R.string.disconnecting)
                        isConnected -> stringResource(R.string.connected)
                        else ->
                            camera.lastUsed?.let {
                                val now = System.currentTimeMillis()
                                val day =
                                    DateUtils.getRelativeTimeSpanString(
                                        it,
                                        now,
                                        DateUtils.DAY_IN_MILLIS,
                                    )
                                stringResource(
                                    R.string.last_used,
                                    day.toString().replaceFirstChar(Char::lowercase),
                                )
                            } ?: stringResource(R.string.never_used)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        MaterialTheme.colorScheme.run {
                            if (isConnected && !isDisconnecting) tertiary else onSurfaceVariant
                        },
                )
            }
        }
        val disconnectButton =
            @Composable {
                if (isConnected && !isDisconnecting) {
                    IconButton(onDisconnect) {
                        Icon(
                            painterResource(R.drawable.ic_disconnect),
                            stringResource(R.string.disconnect),
                        )
                    }
                }
            }
        val getPicked: @Composable (Modifier) -> Unit = { buttonModifier ->
            Button(
                onGetPicked,
                buttonModifier.heightIn(min = 56.dp),
                enabled = canUse,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    stringResource(R.string.get_picked),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        val roundButtons =
            @Composable {
                val color = colors.button
                RoundButton(R.string.browse_all, R.drawable.ic_grid, color, canUse, onBrowseAll)
                RoundButton(R.string.remote_control, R.drawable.ic_remote, color, canUse, onRemote)
            }

        if (isSideways()) {
            Row(
                Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraIcon(camera.model)
                name(Modifier.weight(1f).padding(start = 4.dp))
                disconnectButton()
                getPicked(Modifier.widthIn(min = 176.dp))
                roundButtons()
                CardMenu(camera.name, onRename, onColor, onForget)
            }
        } else {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CameraIcon(camera.model)
                    name(Modifier.weight(1f).padding(horizontal = 12.dp))
                    disconnectButton()
                    CardMenu(camera.name, onRename, onColor, onForget)
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    getPicked(Modifier.weight(1f))
                    roundButtons()
                }
            }
        }
    }
}

@Composable
private fun CardMenu(
    name: String,
    onRename: () -> Unit,
    onColor: () -> Unit,
    onForget: () -> Unit,
) = Box {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) {
        Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_label, name))
    }
    DropdownMenu(isOpen, { isOpen = false }) {
        val items =
            listOf(
                R.string.rename to onRename,
                R.string.color to onColor,
                R.string.forget to onForget,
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
            Modifier.size(56.dp),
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
