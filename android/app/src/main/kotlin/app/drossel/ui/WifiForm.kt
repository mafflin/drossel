package app.drossel.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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

private const val EXAMPLE_SSID = "DIRECT-xxE0:ILCE-5100"

private val SSID_KEYBOARD =
    KeyboardOptions(
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = KeyboardType.Ascii,
        imeAction = ImeAction.Next,
    )

/** Keeps the keyboard from remembering the password. */
private val PASSWORD_KEYBOARD =
    SSID_KEYBOARD.copy(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)

/** [onSsid] is null if the name is known. */
@Composable
fun WifiForm(
    ssid: String,
    onSsid: ((String) -> Unit)?,
    password: String,
    onPassword: (String) -> Unit,
    scroll: ScrollState,
    onSave: (ssid: String, password: String) -> Unit,
) {
    val name = ssid.trim()
    val passwordField = remember { FocusRequester() }
    val passwordFocus = Modifier.focusRequester(passwordField)
    LaunchedEffect(Unit) { if (onSsid == null) passwordField.requestFocus() }

    // Sideways, the fields are next to each other and need the whole width.
    val width = if (isSideways()) Modifier else CENTERED
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp).then(width),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            Modifier.padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WifiIntro(name, isKnown = onSsid == null)
            if (onSsid == null) {
                PasswordInput(password, onPassword, Modifier.fillMaxWidth().then(passwordFocus))
            } else {
                SideBySide(
                    alignment = Alignment.Top,
                    first = { modifier -> SsidInput(ssid, onSsid, modifier) },
                    second = { modifier ->
                        PasswordInput(password, onPassword, modifier.then(passwordFocus))
                    },
                )
            }
        }
        Button(
            onClick = { onSave(name, password.trim()) },
            modifier = Modifier.fillMaxWidth().mainButtonHeight(),
            enabled = SavedCamera.isValidSsid(name) && SavedCamera.isValidPassword(password.trim()),
        ) {
            Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** [isKnown] says whether [ssid] is the camera's, and not just what was typed so far. */
@Composable
private fun ColumnScope.WifiIntro(ssid: String, isKnown: Boolean) {
    val model = CameraModel.fromSsid(ssid)
    // While typing, null until the camera is recognized.
    val title = model.displayName ?: ssid.takeIf { isKnown }
    if (title == null) {
        WhatToEnter(isKnown, Modifier)
    } else {
        SideBySide(
            first = { modifier -> CameraTitle(model, title, modifier) },
            second = { modifier -> WhatToEnter(isKnown, modifier) },
        )
    }
}

@Composable
private fun WhatToEnter(isSsidKnown: Boolean, modifier: Modifier) =
    Text(
        stringResource(if (isSsidKnown) R.string.enter_password else R.string.enter_both),
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

@Composable
private fun CameraTitle(model: CameraModel, title: String, modifier: Modifier) =
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CameraIcon(model)
        Text(title, style = MaterialTheme.typography.titleMedium)
    }

@Composable
private fun SsidInput(ssid: String, onSsid: (String) -> Unit, modifier: Modifier) =
    OutlinedTextField(
        value = ssid,
        onValueChange = onSsid,
        modifier = modifier,
        label = { Text(stringResource(R.string.wifi_name)) },
        placeholder = { Text(EXAMPLE_SSID) },
        singleLine = true,
        keyboardOptions = SSID_KEYBOARD,
    )

/** Shows the password, because it's hard to type blindly and on the camera's screen anyway. */
@Composable
private fun PasswordInput(password: String, onPassword: (String) -> Unit, modifier: Modifier) =
    OutlinedTextField(
        value = password,
        onValueChange = onPassword,
        modifier = modifier,
        label = { Text(stringResource(R.string.wifi_password)) },
        supportingText = { Text(stringResource(R.string.wifi_password_hint)) },
        singleLine = true,
        keyboardOptions = PASSWORD_KEYBOARD,
    )

/** Next to each other if the phone is held sideways. */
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
