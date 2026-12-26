package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import app.drossel.R
import app.drossel.Remote
import app.drossel.SettingChange
import kotlinx.coroutines.flow.StateFlow

class RemoteActions(
    /** The live view only runs while the screen is visible. */
    val setWatched: (Boolean) -> Unit,
    val shooting: ShootingActions,
    val change: (SettingChange) -> Unit,
    val loadWhiteBalances: () -> Unit,
    val leave: () -> Unit,
)

class ShootingActions(
    val shoot: () -> Unit,
    val startBurst: () -> Unit,
    val stopBurst: () -> Unit,
    val holdFocus: () -> Unit,
    val releaseFocus: () -> Unit,
)

@Composable
fun RemoteScreen(
    remote: Remote,
    pictures: StateFlow<ByteArray?>,
    problemActions: ProblemActions,
    actions: RemoteActions,
) {
    LifecycleStartEffect(Unit) {
        actions.setWatched(true)
        onStopOrDispose { actions.setWatched(false) }
    }
    BackHandler(!LocalIsLeaving.current, actions.leave)
    if (remote.problem == null) KeepScreenOn()

    if (remote.isLive) {
        // Always dark, to judge the picture and not glare at night.
        DrosselTheme(dark = true) { LiveScreen(remote, pictures, problemActions.retry, actions) }
        return
    }
    Scaffold(
        topBar = { TopBar(remote.camera.name, actions.leave) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            Connecting(remote.step, R.string.step_live, remote.problem, R.string.keep_remote_open) {
                remote.problem?.let { problem ->
                    ProblemCard(
                        problem,
                        remote.camera,
                        CameraMode.REMOTE,
                        folderName = "",
                        problemActions,
                    )
                }
            }
        }
    }
}
