package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.AppViewModel
import app.drossel.Browse
import app.drossel.Connection
import app.drossel.Fetch
import app.drossel.Remote
import app.drossel.SaveFolder
import app.drossel.SavedCamera
import app.drossel.Screen

@Composable
fun DrosselRoot(model: AppViewModel) = DrosselTheme {
    val state = rememberRootState(model)
    AskToNotify(
        state.content.isSaving,
        wasAsked = { model.wasAskedToNotify },
        onAsk = model::onAskedToNotify,
    )
    RootScreens(model, state)
}

@Composable
private fun RootScreens(model: AppViewModel, state: RootState) {
    // Gives each new camera an empty form, even while the last one fades out.
    var timesAdding by rememberSaveable { mutableIntStateOf(0) }
    val swipe = remember(state.place) { BackSwipe() }
    val folderName = state.folder.findName(LocalResources.current)
    val shown = state.shown
    AnimatedScreens(state.place, previous = Place.HOME, swipe, Place::depth) { place ->
        val mustAsk = state.isAskedToStop && !LocalIsLeaving.current
        when (place) {
            Place.CONNECT -> shown.connection?.let { running -> ConnectPlace(model, running) }
            Place.FETCH ->
                shown.fetch?.let { running -> FetchPlace(model, running, folderName, mustAsk) }
            Place.BROWSE ->
                shown.browse?.let { open -> BrowsePlace(model, open, folderName, swipe, mustAsk) }
            Place.REMOTE -> shown.remote?.let { control -> RemotePlace(model, control) }
            Place.DETAILS ->
                shown.details?.let { details ->
                    key(timesAdding) { DetailsPlace(model, details.camera, swipe) }
                }
            Place.SETTINGS -> SettingsPlace(model, state.folder, swipe)
            Place.HOME ->
                HomePlace(model, state.content.browse) {
                    timesAdding++
                    model.open(Screen.Details(camera = null))
                }
        }
    }
}

@Composable
private fun ConnectPlace(model: AppViewModel, connection: Connection) =
    ConnectScreen(
        connection = connection,
        actions =
            ProblemActions(
                retry = { model.connect(connection.camera) },
                checkPassword = { model.leaveCamera(Screen.Details(connection.camera)) },
                openSettings = {},
            ),
        onLeave = { model.leaveCamera() },
    )

@Composable
private fun FetchPlace(
    model: AppViewModel,
    fetch: Fetch,
    folderName: String,
    isAskedToStop: Boolean,
) =
    FetchScreen(
        fetch = fetch,
        folderName = folderName,
        actions =
            ProblemActions(
                retry = model::retryPicked,
                checkPassword = { model.leaveCamera(Screen.Details(fetch.camera)) },
                openSettings = { model.leaveCamera(Screen.Settings) },
                browseAll = { model.browseAll(fetch.camera) },
            ),
        onLeave = { model.leaveCamera() },
        isAskedToStop = isAskedToStop,
        onStopQuestionShown = model::onStopQuestionShown,
    )

@Composable
private fun BrowsePlace(
    model: AppViewModel,
    browse: Browse,
    folderName: String,
    swipe: BackSwipe,
    isAskedToStop: Boolean,
) {
    val problemActions =
        ProblemActions(
            retry = model::retryBrowse,
            checkPassword = { model.leaveCamera(Screen.Details(browse.camera)) },
            openSettings = { model.leaveCamera(Screen.Settings) },
        )
    BrowseScreen(
        browse = browse,
        folderName = folderName,
        choice = model.choice,
        thumbnails = model.thumbnails,
        actions =
            BrowseActions(
                problem = problemActions,
                save = model::save,
                cancelTransfer = model::cancelTransfer,
                disconnect = model::finishOnCamera,
                goHome = { model.open(Screen.Home) },
                leave = { model.leaveCamera() },
            ),
        swipe = swipe,
        isAskedToStop = isAskedToStop,
        onStopQuestionShown = model::onStopQuestionShown,
    )
}

@Composable
private fun RemotePlace(model: AppViewModel, remote: Remote) =
    RemoteScreen(
        remote = remote,
        pictures = model.livePicture,
        problemActions =
            ProblemActions(
                retry = { model.connect(remote.camera) },
                checkPassword = {},
                openSettings = {},
            ),
        actions =
            RemoteActions(
                setWatched = model::setWatched,
                shooting =
                    ShootingActions(
                        shoot = model::takePhoto,
                        burst =
                            BurstActions(
                                start = model::startBurst,
                                stop = model::stopBurst,
                                explainMissingPreview = model::explainMissingPreview,
                            ),
                        holdFocus = model::holdFocus,
                        releaseFocus = model::releaseFocus,
                        setNextTimer = model::setNextTimer,
                    ),
                video =
                    VideoActions(
                        switchVideoMode = model::switchVideoMode,
                        startOrStop = model::startOrStopVideo,
                        stopAndLeave = model::stopVideoAndLeave,
                    ),
                change = model::changeSetting,
                loadWhiteBalances = model::loadWhiteBalances,
                leave = { model.leaveCamera() },
            ),
    )

@Composable
private fun DetailsPlace(model: AppViewModel, camera: SavedCamera?, swipe: BackSwipe) {
    SwipeBackHandler(swipe) { model.open(Screen.Home) }
    DetailsScreen(
        camera = camera,
        onSave = { ssid, password -> model.saveCamera(camera, ssid, password) },
        onBack = { model.open(Screen.Home) },
    )
}

@Composable
private fun SettingsPlace(model: AppViewModel, folder: SaveFolder, swipe: BackSwipe) {
    SwipeBackHandler(swipe) { model.open(Screen.Home) }
    SettingsScreen(
        folder = folder,
        onChoose = model::chooseFolder,
        onUseDefault = model::useDefaultFolder,
        onBack = { model.open(Screen.Home) },
    )
}

@Composable
private fun HomePlace(model: AppViewModel, browse: Browse?, onAdd: () -> Unit) {
    val cameras by model.cameras.collectAsStateWithLifecycle()
    val knowsMoving by model.knowsMoving.collectAsStateWithLifecycle()
    HomeScreen(
        cameras = cameras,
        connected = if (browse?.isConnected == true) browse.camera.ssid else null,
        disconnecting = if (browse?.isFinishing == true) browse.camera.ssid else null,
        showMoveTip = !knowsMoving && cameras.size > 1,
        actions =
            HomeActions(
                camera =
                    CameraActions(connect = model::connect, disconnect = model::finishOnCamera),
                list =
                    CameraListActions(
                        add = onAdd,
                        rename = model::renameCamera,
                        setColor = model::setCameraColor,
                        forget = model::forget,
                        move = model::moveCamera,
                    ),
                dismissMoveTip = model::dismissMoveTip,
                openSettings = { model.open(Screen.Settings) },
            ),
    )
}
