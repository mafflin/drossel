package app.drossel.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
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
