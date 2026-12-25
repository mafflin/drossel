package app.drossel.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.AppViewModel
import app.drossel.Screen
import app.drossel.Step

@Composable
fun DrosselRoot(model: AppViewModel) = DrosselTheme {
    val cameras by model.cameras.collectAsStateWithLifecycle()
    val knowsMoving by model.knowsMoving.collectAsStateWithLifecycle()
    val screen by model.screen.collectAsStateWithLifecycle()
    val fetch by model.fetch.collectAsStateWithLifecycle()

    val browse by model.browse.collectAsStateWithLifecycle()
    val remote by model.remote.collectAsStateWithLifecycle()
    val folder by model.folder.collectAsStateWithLifecycle()
    val folderName = folder.name(LocalResources.current)

    val isAskedToStop by model.isAskedToStop.collectAsStateWithLifecycle()

    AskToNotify(
        isSaving =
            fetch?.let { it.isRunning && it.step == Step.SAVE } ?: (browse?.isSaving == true),
        model::shouldAskToNotify,
    )

    val current = screen
    val place =
        when {
            fetch != null -> Place.FETCH
            current is Screen.Browse && browse != null -> Place.BROWSE
            current is Screen.Remote && remote != null -> Place.REMOTE
            current is Screen.Details -> Place.DETAILS
            current is Screen.Settings -> Place.SETTINGS
            else -> Place.HOME
        }
    val shownFetch = keepLast(fetch)
    val shownBrowse = keepLast(browse)
    val shownRemote = keepLast(remote)
    val shownDetails = keepLast(current as? Screen.Details)
    // Gives each new camera an empty form, even while the last one still fades out.
    var timesAdding by rememberSaveable { mutableIntStateOf(0) }

    val swipe = remember(place) { BackSwipe() }
    AnimatedScreens(place, previous = Place.HOME, swipe, Place::depth) { shown ->
        val isLeaving = LocalIsLeaving.current
        when (shown) {
            Place.FETCH ->
                shownFetch?.let { running ->
                    FetchScreen(
                        fetch = running,
                        folderName = folderName,
                        actions =
                            ProblemActions(
                                retry = { model.getPicked(running.camera) },
                                checkPassword = {
                                    model.leaveCamera(Screen.Details(running.camera))
                                },
                                openSettings = { model.leaveCamera(Screen.Settings) },
                                browseAll = { model.browseAll(running.camera) },
                            ),
                        onLeave = { model.leaveCamera() },
                        isAskedToStop = isAskedToStop && !isLeaving,
                        onStopQuestionShown = model::onStopQuestionShown,
                    )
                }
            Place.BROWSE ->
                shownBrowse?.let { card ->
                    BrowseScreen(
                        browse = card,
                        folderName = folderName,
                        choice = model.choice,
                        thumbnails = model.thumbnails,
                        actions =
                            BrowseActions(
                                problem =
                                    ProblemActions(
                                        retry = model::retryBrowse,
                                        checkPassword = {
                                            model.leaveCamera(Screen.Details(card.camera))
                                        },
                                        openSettings = { model.leaveCamera(Screen.Settings) },
                                    ),
                                save = model::save,
                                cancelTransfer = model::cancelTransfer,
                                disconnect = model::finishOnCamera,
                                // Stays connected, so the photos are there right away next time.
                                goHome = { model.open(Screen.Home) },
                                leave = { model.leaveCamera() },
                            ),
                        swipe = swipe,
                        isAskedToStop = isAskedToStop && !isLeaving,
                        onStopQuestionShown = model::onStopQuestionShown,
                    )
                }
            Place.REMOTE ->
                shownRemote?.let { control ->
                    RemoteScreen(
                        remote = control,
                        pictures = model.livePicture,
                        problemActions =
                            ProblemActions(
                                retry = { model.openRemote(control.camera) },
                                checkPassword = {
                                    model.leaveCamera(Screen.Details(control.camera))
                                },
                                openSettings = {},
                            ),
                        actions =
                            RemoteActions(
                                setWatched = model::setWatched,
                                shoot = model::takePhoto,
                                startBurst = model::startBurst,
                                stopBurst = model::stopBurst,
                                holdFocus = model::holdFocus,
                                releaseFocus = model::releaseFocus,
                                change = model::changeSetting,
                                loadWhiteBalances = model::loadWhiteBalances,
                                leave = { model.leaveCamera() },
                            ),
                    )
                }
            Place.DETAILS ->
                shownDetails?.let { details ->
                    SwipeBackHandler(swipe) { model.open(Screen.Home) }
                    key(timesAdding) {
                        DetailsScreen(
                            camera = details.camera,
                            onSave = { ssid, password ->
                                model.saveCamera(details.camera, ssid, password)
                            },
                            onBack = { model.open(Screen.Home) },
                        )
                    }
                }
            Place.SETTINGS -> {
                SwipeBackHandler(swipe) { model.open(Screen.Home) }
                SettingsScreen(
                    folder = folder,
                    onChoose = model::chooseFolder,
                    onUseDefault = model::useDefaultFolder,
                    onBack = { model.open(Screen.Home) },
                )
            }
            Place.HOME ->
                HomeScreen(
                    cameras = cameras,
                    connected = browse?.takeIf { it.isConnected }?.camera?.ssid,
                    disconnecting = browse?.takeIf { it.isFinishing }?.camera?.ssid,
                    onGetPicked = model::getPicked,
                    onBrowseAll = model::browseAll,
                    onRemote = model::openRemote,
                    onDisconnect = model::finishOnCamera,
                    onAdd = {
                        timesAdding++
                        model.open(Screen.Details(null))
                    },
                    onRename = model::renameCamera,
                    onColor = model::setCameraColor,
                    onForget = model::forget,
                    onMove = model::moveCamera,
                    showMoveTip = !knowsMoving && cameras.size > 1,
                    onDismissMoveTip = model::dismissMoveTip,
                    onSettings = { model.open(Screen.Settings) },
                )
        }
    }
}

/** What's on screen. Unlike [Screen], it stays the same while a camera sends news. */
private enum class Place(val depth: Int) {
    HOME(0),
    SETTINGS(1),
    DETAILS(1),
    FETCH(1),
    BROWSE(1),
    REMOTE(1),
}

private class Last<T>(var value: T)

/** [value], or the last one if there's none any more: a screen that fades out still shows it. */
@Composable
private fun <T : Any> keepLast(value: T?): T? {
    val last = remember { Last(value) }
    if (value != null) last.value = value
    return last.value
}

/** Asks once whether the app may show how a transfer is going, when the first one starts. */
@Composable
private fun AskToNotify(isSaving: Boolean, shouldAsk: () -> Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    // Transfers work the same whatever the answer is.
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(isSaving) {
        val name = Manifest.permission.POST_NOTIFICATIONS
        if (
            isSaving &&
                context.checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED &&
                shouldAsk()
        )
            permission.launch(name)
    }
}
