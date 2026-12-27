package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.drossel.Connection
import app.drossel.R

/** Shown until it's known what's open on the camera. The next screen goes on with the steps. */
@Composable
fun ConnectScreen(connection: Connection, actions: ProblemActions, onLeave: () -> Unit) {
    if (connection.problem == null) KeepScreenOn()
    BackHandler(!LocalIsLeaving.current, onLeave)
    Scaffold(
        topBar = { TopBar(connection.camera.name, onLeave) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            Connecting(
                connection.step,
                listLabel = null,
                connection.problem,
                R.string.keep_any_open,
            ) {
                ConnectProblem(connection, actions)
            }
        }
    }
}

@Composable
private fun ConnectProblem(connection: Connection, actions: ProblemActions) {
    val problem = connection.problem ?: return
    ProblemCard(problem, connection.camera, mode = null, folderName = "", actions)
}
