package app.drossel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.R
import app.drossel.SavedCamera

/** Adds a camera, or edits [camera]. */
@Composable
fun DetailsScreen(
    camera: SavedCamera?,
    onSave: (ssid: String, password: String) -> Unit,
    onBack: () -> Unit,
) {
    var ssid by rememberSaveable { mutableStateOf(camera?.ssid.orEmpty()) }
    var password by rememberSaveable { mutableStateOf(camera?.password.orEmpty()) }
    val name = ssid.trim()
    val valid = SavedCamera.isValidSsid(name) && SavedCamera.isValidPassword(password.trim())
    var notFound by rememberSaveable { mutableStateOf(false) }
    val passwordField = remember { FocusRequester() }
    val picker =
        rememberCameraPicker(
            onPicked = {
                ssid = it
                notFound = false
                passwordField.requestFocus()
            },
            onNotFound = { notFound = true },
        )
    // Not a password field: it's shown on the camera's screen, and hard to type blindly.
    val plain =
        KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
        )

    Scaffold(
        topBar = {
            TopBar(
                stringResource(if (camera == null) R.string.add_camera else R.string.edit_camera),
                onBack,
            )
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(
            Modifier.fillMaxSize()
                .padding(insets)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.add_intro),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val foundCamera: @Composable (Modifier) -> Unit = { modifier ->
                Row(
                    modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val model = CameraModel.fromSsid(name)
                    CameraIcon(model)
                    Text(
                        model.displayName ?: stringResource(R.string.unknown_camera),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            if (camera == null && picker != null) {
                SideBySide(
                    first = { modifier ->
                        Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    notFound = false
                                    picker.open()
                                },
                                modifier = Modifier.fillMaxWidth().mainButtonHeight(),
                                enabled = !picker.isLooking,
                            ) {
                                Text(
                                    stringResource(
                                        if (picker.isLooking) R.string.looking
                                        else R.string.choose_camera
                                    )
                                )
                            }
                            if (notFound) {
                                Text(
                                    stringResource(R.string.no_camera_found),
                                    Modifier.announced(),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    },
                    second = foundCamera,
                )
            } else {
                foundCamera(Modifier)
            }
            SideBySide(
                alignment = Alignment.Top,
                first = { modifier ->
                    OutlinedTextField(
                        value = ssid,
                        onValueChange = { ssid = it },
                        modifier = modifier,
                        label = { Text(stringResource(R.string.wifi_name)) },
                        placeholder = { Text("DIRECT-xxE0:ILCE-5100") },
                        singleLine = true,
                        keyboardOptions = plain,
                    )
                },
                second = { modifier ->
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = modifier.focusRequester(passwordField),
                        label = { Text(stringResource(R.string.wifi_password)) },
                        supportingText = { Text(stringResource(R.string.wifi_password_length)) },
                        singleLine = true,
                        keyboardOptions = plain.copy(imeAction = ImeAction.Done),
                    )
                },
            )
            SideBySide(
                first = { modifier ->
                    Text(
                        stringResource(R.string.add_once),
                        modifier,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                second = { modifier ->
                    Button(
                        onClick = { onSave(name, password.trim()) },
                        modifier = modifier.mainButtonHeight(),
                        enabled = valid,
                    ) {
                        Text(stringResource(R.string.save))
                    }
                },
            )
        }
    }
}

/** Two parts of a column, next to each other if the phone is held sideways. */
@Composable
private fun ColumnScope.SideBySide(
    alignment: Alignment.Vertical = Alignment.CenterVertically,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (isSideways()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = alignment) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    } else {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    }
}
