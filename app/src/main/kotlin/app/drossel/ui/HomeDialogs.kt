package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.drossel.SavedCamera

/** What each dialog is about, or null while it's closed. */
class HomeDialogState(
    isHelpOpen: MutableState<Boolean>,
    ssidToRename: MutableState<String?>,
    ssidToColor: MutableState<String?>,
    cameraToForget: MutableState<SavedCamera?>,
    isAskingToDisconnect: MutableState<Boolean>,
) {
    var isHelpOpen by isHelpOpen
    var ssidToRename by ssidToRename
    var ssidToColor by ssidToColor
    var cameraToForget by cameraToForget
    var isAskingToDisconnect by isAskingToDisconnect
}

@Composable
fun rememberHomeDialogs(connected: String?) =
    HomeDialogState(
        isHelpOpen = rememberSaveable { mutableStateOf(false) },
        ssidToRename = rememberSaveable { mutableStateOf<String?>(null) },
        ssidToColor = rememberSaveable { mutableStateOf<String?>(null) },
        cameraToForget = remember { mutableStateOf<SavedCamera?>(null) },
        // Losing the camera also closes the question.
        isAskingToDisconnect = remember(connected) { mutableStateOf(false) },
    )

@Composable
fun HomeDialogs(
    cameras: List<SavedCamera>,
    dialogs: HomeDialogState,
    actions: HomeActions,
) {
    val toRename = cameras.find { camera -> camera.ssid == dialogs.ssidToRename }
    val toColor = cameras.find { camera -> camera.ssid == dialogs.ssidToColor }
    if (dialogs.isHelpOpen) HelpSheet(cameras, onDismiss = { dialogs.isHelpOpen = false })
    if (toRename != null) {
        RenameDialog(
            toRename,
            onRename = { newName ->
                actions.list.rename(toRename.ssid, newName)
                dialogs.ssidToRename = null
            },
            onDismiss = { dialogs.ssidToRename = null },
        )
    }
    if (toColor != null) {
        ColorDialog(
            toColor.color,
            onChoose = { color ->
                actions.list.setColor(toColor.ssid, color)
                dialogs.ssidToColor = null
            },
            onDismiss = { dialogs.ssidToColor = null },
        )
    }
    LeavingDialogs(dialogs, actions)
}

@Composable
private fun LeavingDialogs(dialogs: HomeDialogState, actions: HomeActions) {
    // Nothing is being saved here, because going home stops a transfer.
    if (dialogs.isAskingToDisconnect) {
        DisconnectDialog(
            isSaving = false,
            onDisconnect = actions.camera.disconnect,
            onDismiss = { dialogs.isAskingToDisconnect = false },
        )
    }
    dialogs.cameraToForget?.let { camera ->
        ForgetDialog(
            camera,
            onForget = {
                actions.list.forget(camera)
                dialogs.cameraToForget = null
            },
            onDismiss = { dialogs.cameraToForget = null },
        )
    }
}
