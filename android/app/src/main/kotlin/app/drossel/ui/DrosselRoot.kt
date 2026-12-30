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
import app.drossel.Browse
import app.drossel.Connection
import app.drossel.Fetch
import app.drossel.Remote
import app.drossel.SaveFolder
import app.drossel.SavedCamera
import app.drossel.Screen
import app.drossel.Step

@Composable
fun DrosselRoot(model: AppViewModel) = DrosselTheme {
    val screen by model.screen.collectAsStateWithLifecycle()
    val connection by model.connection.collectAsStateWithLifecycle()
    val fetch by model.fetch.collectAsStateWithLifecycle()
    val browse by model.browse.collectAsStateWithLifecycle()
    val remote by model.remote.collectAsStateWithLifecycle()
    val folder by model.folder.collectAsStateWithLifecycle()
    val folderName = folder.findName(LocalResources.current)

    val isAskedToStop by model.isAskedToStop.collectAsStateWithLifecycle()

    AskToNotify(isSaving(fetch, browse), model::shouldAskToNotify)

    val place = placeOf(screen, connection, fetch, browse, remote)
    val shownConnection = keepLast(connection)
    val shownFetch = keepLast(fetch)
    val shownBrowse = keepLast(browse)
    val shownRemote = keepLast(remote)
    val shownDetails = keepLast(screen as? Screen.Details)
    // Gives each new camera an empty form, even while the last one fades out.
    var timesAdding by rememberSaveable { mutableIntStateOf(0) }

    val swipe = remember(place) { BackSwipe() }
    AnimatedScreens(place, previous = Place.HOME, swipe, Place::depth) { shown ->
        val mustAsk = isAskedToStop && !LocalIsLeaving.current
        when (shown) {
            Place.CONNECT -> shownConnection?.let { running -> ConnectPlace(model, running) }
            Place.FETCH ->
                shownFetch?.let { running -> FetchPlace(model, running, folderName, mustAsk) }
            Place.BROWSE ->
                shownBrowse?.let { open -> BrowsePlace(model, open, folderName, swipe, mustAsk) }
            Place.REMOTE -> shownRemote?.let { control -> RemotePlace(model, control) }
            Place.DETAILS ->
                shownDetails?.let { details ->
                    key(timesAdding) { DetailsPlace(model, details.camera, swipe) }
                }
            Place.SETTINGS -> SettingsPlace(model, folder, swipe)
            Place.HOME ->
                HomePlace(model, browse) {
                    timesAdding++
                    model.open(Screen.Details(camera = null))
                }
        }
    }
}

private fun isSaving(fetch: Fetch?, browse: Browse?): Boolean {
    if (fetch != null) return fetch.isRunning && fetch.step == Step.SAVE
    return browse?.isSaving == true
}

private fun placeOf(
    screen: Screen,
    connection: Connection?,
    fetch: Fetch?,
    browse: Browse?,
    remote: Remote?,
) =
    when {
        connection != null -> Place.CONNECT
        fetch != null -> Place.FETCH
        screen is Screen.Browse && browse != null -> Place.BROWSE
        screen is Screen.Remote && remote != null -> Place.REMOTE
        screen is Screen.Details -> Place.DETAILS
        screen is Screen.Settings -> Place.SETTINGS
        else -> Place.HOME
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
                        startBurst = model::startBurst,
                        stopBurst = model::stopBurst,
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

/** Unlike [Screen], it stays the same while a camera sends news. */
private enum class Place(val depth: Int) {
    HOME(0),
    SETTINGS(1),
    DETAILS(1),
    CONNECT(1),
    FETCH(1),
    BROWSE(1),
    REMOTE(1),
}

private class Last<T>(var value: T)

/** Keeps the last [value] for a screen that fades out. */
@Composable
private fun <T : Any> keepLast(value: T?): T? {
    val last = remember { Last(value) }
    if (value != null) last.value = value
    return last.value
}

/** Asks once, when the first transfer starts. */
@Composable
private fun AskToNotify(isSaving: Boolean, shouldAsk: () -> Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    // Transfers also work without it.
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(isSaving) {
        if (!isSaving) return@LaunchedEffect
        val name = Manifest.permission.POST_NOTIFICATIONS
        val isGranted = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
        if (!isGranted && shouldAsk()) permission.launch(name)
    }
}
