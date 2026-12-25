package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.drossel.CameraColor
import app.drossel.R
import app.drossel.SavedCamera

@Composable
fun RenameDialog(camera: SavedCamera, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    // Selected, so that typing replaces it.
    var name by
        rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(camera.name, TextRange(0, camera.name.length)))
        }
    val field = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_title)) },
        text = {
            LaunchedEffect(Unit) { field.requestFocus() }
            OutlinedTextField(
                value = name,
                onValueChange = {
                    // Selecting text also ends up here, and a default name may be longer.
                    name =
                        if (it.text == name.text) {
                            it
                        } else {
                            // Doesn't leave half an emoji at the end.
                            it.copy(
                                it.text
                                    .take(SavedCamera.MAX_NAME_LENGTH)
                                    .dropLastWhile(Char::isHighSurrogate)
                            )
                        }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(field),
                label = { Text(stringResource(R.string.camera_name)) },
                placeholder = { Text(camera.defaultName) },
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onRename(name.text) }),
            )
        },
        confirmButton = {
            TextButton({ onRename(name.text) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Tapping a color chooses it right away, so there's nothing to confirm. */
@Composable
fun ColorDialog(current: CameraColor, onChoose: (CameraColor) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_title)) },
        text = {
            BoxWithConstraints {
                // One row if there's room, usually when the phone is sideways. Otherwise two.
                val count = CameraColor.entries.size
                val swatch = 64.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val perRow = if (maxWidth >= swatch * count) count else count / 2
                Column(
                    Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (row in CameraColor.entries.chunked(perRow)) {
                        // No gaps, so that large names have as much room as possible.
                        Row {
                            for (color in row) {
                                Swatch(color, color == current, Modifier.weight(1f)) {
                                    onChoose(color)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Swatch(
    color: CameraColor,
    isChosen: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp)
                .background(cameraColors(color).button, CircleShape)
                .border(
                    if (isChosen) 2.dp else 1.dp,
                    if (isChosen) scheme.onSurface else scheme.outlineVariant,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isChosen) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = scheme.onSurface,
                )
            }
        }
        Text(stringResource(color.label), color = scheme.onSurface, maxLines = 1)
    }
}

@Composable
fun ForgetDialog(camera: SavedCamera, onForget: () -> Unit, onDismiss: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.forget_title, camera.name)) },
        text = { Text(stringResource(R.string.forget_text)) },
        confirmButton = { TextButton(onForget) { Text(stringResource(R.string.forget)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

@Composable
fun DisconnectDialog(saving: Boolean, onDisconnect: () -> Unit, onDismiss: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.disconnect)) },
        text = {
            Text(
                stringResource(
                    if (saving) R.string.disconnect_text_saving else R.string.disconnect_text
                )
            )
        },
        confirmButton = {
            TextButton({
                onDismiss()
                onDisconnect()
            }) {
                Text(stringResource(R.string.disconnect))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
