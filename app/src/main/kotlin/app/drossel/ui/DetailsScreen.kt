package app.drossel.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.drossel.R
import app.drossel.SavedCamera

private enum class AddStep(val depth: Int) {
    /** With Android's list. */
    FIND(0),
    PASSWORD(1),
    /** Asks for the Wi-Fi name and password. */
    MANUAL(1),
}

/** Adds a camera if [camera] is null. */
@Composable
fun DetailsScreen(
    camera: SavedCamera?,
    onSave: (ssid: String, password: String) -> Unit,
    onBack: () -> Unit,
) {
    val details = rememberDetailsState(camera)
    val picker = rememberCameraPicker(details::onPicked, onNotFound = { details.isNotFound = true })
    val firstStep = if (camera == null && picker != null) AddStep.FIND else AddStep.MANUAL
    val step = details.laterStep ?: firstStep
    val isLater = step != firstStep
    val goBack = { if (isLater) details.laterStep = null else onBack() }
    val swipe = remember(step) { BackSwipe() }
    SwipeBackHandler(swipe, enabled = isLater) { details.laterStep = null }

    val findScroll = rememberScrollState()
    val formScroll = rememberScrollState()
    val scroll = if (step == AddStep.FIND) findScroll else formScroll
    val title = if (camera == null) R.string.add_camera else R.string.edit_camera
    Scaffold(
        topBar = {
            TopBar(stringResource(title), goBack, isScrolled = scroll.canScrollBackward)
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        // The keyboard covers the navigation bar, so don't count its height twice.
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            AnimatedScreens(step, previous = firstStep, swipe, AddStep::depth) { shown ->
                DetailsStep(shown, details, picker, findScroll, formScroll, onSave)
            }
        }
    }
}

@Composable
private fun DetailsStep(
    step: AddStep,
    details: DetailsState,
    picker: CameraPicker?,
    findScroll: ScrollState,
    formScroll: ScrollState,
    onSave: (ssid: String, password: String) -> Unit,
) {
    when (step) {
        AddStep.FIND -> FindStep(details, picker, findScroll)
        AddStep.PASSWORD -> PasswordStep(details, formScroll, onSave)
        AddStep.MANUAL -> ManualStep(details, formScroll, onSave)
    }
}

/** What the user has entered so far. */
private class DetailsState(
    typedSsid: MutableState<String>,
    chosenSsid: MutableState<String>,
    password: MutableState<String>,
    isNotFound: MutableState<Boolean>,
    laterStep: MutableState<AddStep?>,
) {
    var typedSsid by typedSsid
    var chosenSsid by chosenSsid
    var password by password
    var isNotFound by isNotFound

    /** Null during the first step. */
    var laterStep by laterStep

    fun onPicked(ssid: String) {
        chosenSsid = ssid
        isNotFound = false
        laterStep = AddStep.PASSWORD
    }
}

@Composable
private fun rememberDetailsState(camera: SavedCamera?) =
    DetailsState(
        typedSsid = rememberSaveable { mutableStateOf(camera?.ssid.orEmpty()) },
        chosenSsid = rememberSaveable { mutableStateOf("") },
        password = rememberSaveable { mutableStateOf(camera?.password.orEmpty()) },
        isNotFound = rememberSaveable { mutableStateOf(false) },
        laterStep = rememberSaveable { mutableStateOf<AddStep?>(null) },
    )

@Composable
private fun FindStep(details: DetailsState, picker: CameraPicker?, scroll: ScrollState) =
    FindCamera(
        isLooking = picker?.isLooking == true,
        details.isNotFound,
        scroll,
        onChoose = {
            details.isNotFound = false
            picker?.open()
        },
        onEnterManually = {
            // Otherwise Android's list could still turn up.
            picker?.forget()
            details.isNotFound = false
            details.laterStep = AddStep.MANUAL
        },
    )

@Composable
private fun PasswordStep(
    details: DetailsState,
    scroll: ScrollState,
    onSave: (ssid: String, password: String) -> Unit,
) =
    WifiForm(
        ssid = details.chosenSsid,
        onSsid = null,
        details.password,
        onPassword = { text -> details.password = text },
        scroll,
        onSave,
    )

@Composable
private fun ManualStep(
    details: DetailsState,
    scroll: ScrollState,
    onSave: (ssid: String, password: String) -> Unit,
) =
    WifiForm(
        ssid = details.typedSsid,
        onSsid = { text -> details.typedSsid = text },
        details.password,
        onPassword = { text -> details.password = text },
        scroll,
        onSave,
    )
