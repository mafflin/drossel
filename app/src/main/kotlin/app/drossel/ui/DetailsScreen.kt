package app.drossel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.R
import app.drossel.SavedCamera

private enum class AddStep {
    /** Finds the camera with Android's list. */
    FIND,
    /** Only asks for the password of the chosen camera. */
    PASSWORD,
    /** Asks for the Wi-Fi name, too. */
    MANUAL,
}

/** Adds a camera, or edits [camera]. */
@Composable
fun DetailsScreen(
    camera: SavedCamera?,
    onSave: (ssid: String, password: String) -> Unit,
    onBack: () -> Unit,
) {
    var typedSsid by rememberSaveable { mutableStateOf(camera?.ssid.orEmpty()) }
    var chosenSsid by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf(camera?.password.orEmpty()) }
    var notFound by rememberSaveable { mutableStateOf(false) }
    // Null until the user has left the first step.
    var laterStep by rememberSaveable { mutableStateOf<AddStep?>(null) }
    val picker =
        rememberCameraPicker(
            onPicked = {
                chosenSsid = it
                notFound = false
                laterStep = AddStep.PASSWORD
            },
            onNotFound = { notFound = true },
        )
    val firstStep = if (camera == null && picker != null) AddStep.FIND else AddStep.MANUAL
    val step = laterStep ?: firstStep
    val isLater = step != firstStep
    val goBack = { if (isLater) laterStep = null else onBack() }
    val swipe = remember(step) { BackSwipe() }
    SwipeBackHandler(swipe, enabled = isLater) { laterStep = null }

    val findScroll = rememberScrollState()
    val formScroll = rememberScrollState()
    Scaffold(
        topBar = {
            TopBar(
                stringResource(if (camera == null) R.string.add_camera else R.string.edit_camera),
                goBack,
                isScrolled =
                    (if (step == AddStep.FIND) findScroll else formScroll).canScrollBackward,
            )
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        // The keyboard covers the navigation bar, so its height must not count twice.
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            AnimatedScreens(
                step,
                previous = firstStep,
                swipe,
                depth = { if (it == AddStep.FIND) 0 else 1 },
            ) { shown ->
                if (shown == AddStep.FIND) {
                    FindCamera(
                        isLooking = picker?.isLooking == true,
                        notFound,
                        findScroll,
                        onChoose = {
                            notFound = false
                            picker?.open()
                        },
                        onEnterManually = {
                            // Otherwise Android's list could still turn up.
                            picker?.forget()
                            notFound = false
                            laterStep = AddStep.MANUAL
                        },
                    )
                } else {
                    WifiForm(
                        ssid = if (shown == AddStep.MANUAL) typedSsid else chosenSsid,
                        onSsid =
                            { text: String -> typedSsid = text }.takeIf { shown == AddStep.MANUAL },
                        password,
                        onPassword = { password = it },
                        formScroll,
                        onSave,
                    )
                }
            }
        }
    }
}

/** The first step: what to do on the camera, and the ways to go on. */
@Composable
private fun FindCamera(
    isLooking: Boolean,
    notFound: Boolean,
    scroll: ScrollState,
    onChoose: () -> Unit,
    onEnterManually: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isSideways = isSideways()
    val intro: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(if (isSideways) 112.dp else 168.dp)
                    .background(colors.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(R.drawable.camera_a6400),
                    contentDescription = null,
                    Modifier.size(if (isSideways) 88.dp else 128.dp),
                )
            }
            Text(
                stringResource(R.string.connect_title),
                Modifier.padding(top = if (isSideways) 12.dp else 24.dp, bottom = 8.dp),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.connect_text),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (notFound) {
                Text(
                    stringResource(R.string.no_camera_found),
                    Modifier.padding(bottom = 8.dp).announced(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    textAlign = TextAlign.Center,
                )
            }
            Button(onChoose, Modifier.fillMaxWidth().mainButtonHeight(), enabled = !isLooking) {
                if (isLooking) {
                    CircularProgressIndicator(
                        Modifier.padding(end = 12.dp).size(20.dp),
                        strokeWidth = 3.dp,
                    )
                }
                Text(
                    stringResource(if (isLooking) R.string.looking else R.string.choose_camera),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            TextButton(onEnterManually, Modifier.fillMaxWidth().mainButtonHeight()) {
                Text(
                    stringResource(R.string.enter_manually),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }

    val screen = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)
    if (isSideways) {
        Row(
            screen,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            intro(Modifier.weight(1f))
            buttons(Modifier.weight(1f))
        }
    } else {
        // The empty part keeps the intro in the middle between the top and the buttons.
        Column(screen, verticalArrangement = Arrangement.SpaceBetween) {
            Spacer(Modifier)
            intro(Modifier.fillMaxWidth())
            buttons(Modifier.fillMaxWidth())
        }
    }
}

/** What the phone needs to join the camera's Wi-Fi. [onSsid] is null if the name is known. */
@Composable
private fun WifiForm(
    ssid: String,
    onSsid: ((String) -> Unit)?,
    password: String,
    onPassword: (String) -> Unit,
    scroll: ScrollState,
    onSave: (ssid: String, password: String) -> Unit,
) {
    val name = ssid.trim()
    val passwordField = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (onSsid == null) passwordField.requestFocus() }
    // Not a password field: it's shown on the camera's screen, and hard to type blindly.
    val plain =
        KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
        )

    // Save is at the bottom of the screen.
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            Modifier.padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val model = CameraModel.fromSsid(name)
            // While typing, there's nothing to show until the camera is recognized.
            val title = model.displayName ?: name.takeIf { onSsid == null }
            val intro: @Composable (Modifier) -> Unit = { modifier ->
                Text(
                    stringResource(
                        if (onSsid == null) R.string.enter_password else R.string.enter_both
                    ),
                    modifier,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (title == null) {
                intro(Modifier)
            } else {
                SideBySide(
                    first = { modifier ->
                        Row(
                            modifier,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CameraIcon(model)
                            Text(title, style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    second = intro,
                )
            }
            val passwordInput: @Composable (Modifier) -> Unit = { modifier ->
                OutlinedTextField(
                    value = password,
                    onValueChange = onPassword,
                    modifier = modifier.focusRequester(passwordField),
                    label = { Text(stringResource(R.string.wifi_password)) },
                    supportingText = { Text(stringResource(R.string.wifi_password_hint)) },
                    singleLine = true,
                    keyboardOptions = plain.copy(imeAction = ImeAction.Done),
                )
            }
            if (onSsid == null) {
                passwordInput(Modifier.fillMaxWidth())
            } else {
                SideBySide(
                    alignment = Alignment.Top,
                    first = { modifier ->
                        OutlinedTextField(
                            value = ssid,
                            onValueChange = onSsid,
                            modifier = modifier,
                            label = { Text(stringResource(R.string.wifi_name)) },
                            placeholder = { Text("DIRECT-xxE0:ILCE-5100") },
                            singleLine = true,
                            keyboardOptions = plain,
                        )
                    },
                    second = passwordInput,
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
