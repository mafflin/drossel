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

/** With the usual text size, for the color's name. */
private val SWATCH_MIN_WIDTH = 64.dp
private val SWATCH_SIZE = 48.dp
private val SWATCH_CORNER = 16.dp
private val SWATCH_BORDER = 1.dp
private val CHOSEN_SWATCH_BORDER = 2.dp

@Composable
fun RenameDialog(camera: SavedCamera, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    // Selected, so that typing replaces it.
    var name by
        rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(camera.name, TextRange(0, camera.name.length)))
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_title)) },
        text = {
            NameField(
                name,
                camera.defaultName,
                onChange = { newName ->
                    // Also runs when selecting text, and a default name may be longer.
                    val isEdited = newName.text != name.text
                    name = if (isEdited) shortened(newName) else newName
                },
                onDone = { onRename(name.text) },
            )
        },
        confirmButton = {
            TextButton({ onRename(name.text) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Opens the keyboard right away. */
@Composable
private fun NameField(
    name: TextFieldValue,
    defaultName: String,
    onChange: (TextFieldValue) -> Unit,
    onDone: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = name,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        label = { Text(stringResource(R.string.camera_name)) },
        placeholder = { Text(defaultName) },
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

private fun shortened(name: TextFieldValue): TextFieldValue {
    val start = name.text.take(SavedCamera.MAX_NAME_LENGTH)
    // Never cuts an emoji in half.
    return name.copy(start.dropLastWhile(Char::isHighSurrogate))
}

@Composable
fun ColorDialog(current: CameraColor, onChoose: (CameraColor) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_title)) },
        text = { Swatches(current, onChoose) },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Swatches(current: CameraColor, onChoose: (CameraColor) -> Unit) = BoxWithConstraints {
    // One row if there's room, otherwise two.
    val count = CameraColor.entries.size
    val swatch = SWATCH_MIN_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val perRow = if (maxWidth >= swatch * count) count else count / 2
    Column(
        Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (colors in CameraColor.entries.chunked(perRow)) SwatchRow(colors, current, onChoose)
    }
}

/** No gaps, to leave room for long names. */
@Composable
private fun SwatchRow(
    colors: List<CameraColor>,
    current: CameraColor,
    onChoose: (CameraColor) -> Unit,
) = Row {
    for (color in colors) {
        Swatch(color, color == current, Modifier.weight(1f)) { onChoose(color) }
    }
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
            .clip(RoundedCornerShape(SWATCH_CORNER))
            .selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(SWATCH_SIZE)
                .background(cameraColors(color).swatch, CircleShape)
                .border(
                    if (isChosen) CHOSEN_SWATCH_BORDER else SWATCH_BORDER,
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
fun DisconnectDialog(isSaving: Boolean, onDisconnect: () -> Unit, onDismiss: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.disconnect)) },
        text = {
            Text(
                stringResource(
                    if (isSaving) R.string.disconnect_text_saving else R.string.disconnect_text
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
