package app.drossel.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.AppViewModel
import app.drossel.R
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

    val isAskedToStop by model.isAskedToStop.collectAsStateWithLifecycle()

    AskToNotify(isSaving = fetch?.let { it.isRunning && it.step == Step.SAVE } ?: (browse?.isSaving == true), model::shouldAskToNotify)

    val running = fetch
    val current = screen
    val card = browse
    val control = remote
    when {
        running != null -> FetchScreen(
            fetch = running,
            folderName = folder.name,
            actions = ProblemActions(
                retry = { model.getPicked(running.camera) },
                checkPassword = { model.leaveCamera(Screen.Details(running.camera)) },
                openSettings = { model.leaveCamera(Screen.Settings) },
                browseAll = { model.browseAll(running.camera) },
            ),
            onLeave = { model.leaveCamera() },
            isAskedToStop = isAskedToStop,
            onAskedToStop = model::onAskedToStop,
        )
        current is Screen.Browse && card != null -> BrowseScreen(
            browse = card,
            folderName = folder.name,
            choice = model.choice,
            thumbnails = model.thumbnails,
            actions = BrowseActions(
                problem = ProblemActions(
                    retry = model::retryBrowse,
                    checkPassword = { model.leaveCamera(Screen.Details(card.camera)) },
                    openSettings = { model.leaveCamera(Screen.Settings) },
                ),
                save = model::save,
                cancelTransfer = model::cancelTransfer,
                finish = model::finishOnCamera,
                // Stays connected, so the photos are there right away next time.
                goHome = { model.open(Screen.Home) },
                leave = { model.leaveCamera() },
            ),
            isAskedToStop = isAskedToStop,
            onAskedToStop = model::onAskedToStop,
        )
        current is Screen.Remote && control != null -> RemoteScreen(
            remote = control,
            pictures = model.livePicture,
            problemActions = ProblemActions(
                retry = { model.openRemote(control.camera) },
                checkPassword = { model.leaveCamera(Screen.Details(control.camera)) },
                openSettings = {},
            ),
            actions = RemoteActions(
                setWatched = model::setWatched,
                shoot = model::takePhoto,
                holdFocus = model::holdFocus,
                releaseFocus = model::releaseFocus,
                setSelfTimer = model::setSelfTimer,
                setExposureCompensation = model::setExposureCompensation,
                setAperture = model::setAperture,
                setShutterSpeed = model::setShutterSpeed,
                setIso = model::setIso,
                leave = { model.leaveCamera() },
            ),
        )
        current is Screen.Details -> {
            BackHandler { model.open(Screen.Home) }
            DetailsScreen(
                camera = current.camera,
                onSave = { ssid, password -> model.saveCamera(current.camera, ssid, password) },
                onBack = { model.open(Screen.Home) },
            )
        }
        current is Screen.Settings -> {
            BackHandler { model.open(Screen.Home) }
            SettingsScreen(
                folder = folder,
                onChoose = model::chooseFolder,
                onUseDefault = model::useDefaultFolder,
                onBack = { model.open(Screen.Home) },
            )
        }
        else -> HomeScreen(
            cameras = cameras,
            connected = card?.takeIf { it.isConnected }?.camera?.ssid,
            finishing = card?.takeIf { it.isFinishing }?.camera?.ssid,
            onGetPicked = model::getPicked,
            onBrowseAll = model::browseAll,
            onRemote = model::openRemote,
            onFinish = model::finishOnCamera,
            onAdd = { model.open(Screen.Details(null)) },
            onRename = model::renameCamera,
            onForget = model::forget,
            onMove = model::moveCamera,
            showMoveTip = !knowsMoving && cameras.size > 1,
            onDismissMoveTip = model::dismissMoveTip,
            onSettings = { model.open(Screen.Settings) },
        )
    }
}

/** Asks once whether the app may show how a transfer is going, when the first one starts. */
@Composable
private fun AskToNotify(isSaving: Boolean, shouldAsk: () -> Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    // Transfers work the same whatever the answer is.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(isSaving) {
        val name = Manifest.permission.POST_NOTIFICATIONS
        if (isSaving && context.checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED && shouldAsk()) permission.launch(name)
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
    TopBar({ Text(title) }, onBack, actions = actions)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
    title: @Composable () -> Unit,
    onBack: (() -> Unit)? = null,
    @DrawableRes backIcon: Int = R.drawable.ic_back,
    @StringRes backLabel: Int = R.string.back,
    tinted: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) = TopAppBar(
    title = title,
    navigationIcon = {
        if (onBack != null) {
            IconButton(onBack) { Icon(painterResource(backIcon), stringResource(backLabel)) }
        }
    },
    actions = actions,
    windowInsets = ScreenInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
    colors = if (tinted) {
        val colors = MaterialTheme.colorScheme
        TopAppBarDefaults.topAppBarColors(
            containerColor = colors.primaryContainer,
            navigationIconContentColor = colors.onPrimaryContainer,
            titleContentColor = colors.onPrimaryContainer,
            actionIconContentColor = colors.onPrimaryContainer,
        )
    } else {
        TopAppBarDefaults.topAppBarColors()
    },
)
