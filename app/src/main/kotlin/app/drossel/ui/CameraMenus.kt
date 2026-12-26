package app.drossel.ui

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.R

@Composable
fun menuPath(mode: CameraMode, model: CameraModel?): List<String> {
    val menus = CameraMenus.of(model)
    if (mode == CameraMode.REMOTE) return stringArrayResource(menus.remotePath).toList()
    val choice =
        if (mode == CameraMode.PICK) R.string.menu_this_device else R.string.menu_smartphone
    return listOf(
        stringResource(menus.sendMenu),
        stringResource(R.string.menu_send),
        stringResource(choice),
    )
}

enum class CameraMode {
    PICK,
    BROWSE,
    REMOTE,
}

/** Only known for the a5100 and a6400. */
private enum class CameraMenus(
    /** Where Send to Smartphone is. */
    @StringRes val sendMenu: Int,
    @StringRes val sendStep: Int,
    @ArrayRes val remotePath: Int,
    val remoteSteps: List<Int>,
) {
    A5100(
        R.string.menu_a5100,
        R.string.help_menu_a5100,
        R.array.menu_remote_a5100,
        listOf(R.string.remote_a5100_1, R.string.remote_a5100_2, R.string.remote_a5100_3),
    ),
    A6400(
        R.string.menu_a6400,
        R.string.help_menu_a6400,
        R.array.menu_remote_a6400,
        listOf(R.string.remote_a6400_1, R.string.remote_a6400_2, R.string.remote_a6400_3),
    ),
    OTHER(
        R.string.menu_other,
        R.string.help_menu_other,
        R.array.menu_remote_other,
        listOf(R.string.remote_other_1, R.string.remote_other_2),
    );

    companion object {
        fun of(model: CameraModel?) =
            when (model?.code) {
                CameraModel.A5100 -> A5100
                CameraModel.A6400 -> A6400
                else -> OTHER
            }
    }
}

@Composable
fun CameraSteps(model: CameraModel, mode: CameraMode) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val menus = CameraMenus.of(model)
        val steps =
            when (mode) {
                CameraMode.PICK -> listOf(menus.sendStep, R.string.help_send, R.string.help_pick)
                CameraMode.BROWSE ->
                    listOf(menus.sendStep, R.string.help_send, R.string.help_browse)
                CameraMode.REMOTE -> menus.remoteSteps
            }
        for (step in steps) Text(stringResource(step))
    }
