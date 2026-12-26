package app.drossel.ui

import androidx.annotation.ArrayRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.R

enum class CameraMode {
    PICK,
    BROWSE,
    REMOTE,
}

/**
 * Groups of cameras with the same menus, named after where the remote control is. The menus are
 * from Sony's help guides and only partly checked on an a5100 and a6400.
 */
private enum class CameraMenus(
    @ArrayRes val sendPath: Int,
    @ArrayRes val sendSteps: Int,
    @ArrayRes val remotePath: Int,
    @ArrayRes val remoteSteps: Int,
    /** Matches the codes of the models. Null for the general menus, used for all other models. */
    val models: Regex?,
) {
    APPLICATION(
        R.array.path_send_wireless,
        R.array.steps_send_wireless,
        R.array.path_remote_application,
        R.array.steps_remote_application,
        Regex(
            "ILCE-(5[01]00|6[035]00|7M2|7RM2|7S|7SM2)|" +
                "DSC-(RX100M[345]|RX10M[23]|RX1RM2|HX[69]0V?|HX80|HX400V?|WX500)"
        ),
    ),
    WIRELESS(
        R.array.path_send_wireless,
        R.array.steps_send_wireless,
        R.array.path_remote_wireless,
        R.array.steps_remote_wireless,
        Regex("ILCA-77M2|DSC-(RX10|WX220|WX350)"),
    ),
    WIRELESS_INFO(
        R.array.path_send_wireless,
        R.array.steps_send_wireless,
        R.array.path_remote_wireless_info,
        R.array.steps_remote_wireless_info,
        Regex("ILCA-99M2"),
    ),
    NETWORK(
        R.array.path_send_network_func,
        R.array.steps_send_network_func,
        R.array.path_remote_network,
        R.array.steps_remote_network,
        Regex(
            "ILCE-(6[14]00A?|6600|7M3|7RM[34]A?|7C|9M2)|" +
                "DSC-(RX100M5A|RX100M6|RX100M7A?|RX10M4|HX9[59]|WX[78]00)|ZV-1A?"
        ),
    ),
    NETWORK_INFO(
        R.array.path_send_network,
        R.array.steps_send_network,
        R.array.path_remote_network_info,
        R.array.steps_remote_network_info,
        Regex("ILCE-9"),
    ),
    NETWORK_SINGLE(
        R.array.path_send_network,
        R.array.steps_send_network,
        R.array.path_remote_network_single,
        R.array.steps_remote_network_single,
        Regex("DSC-RX0"),
    ),
    OTHER(
        R.array.path_send_other,
        R.array.steps_send_other,
        R.array.path_remote_other,
        R.array.steps_remote_other,
        models = null,
    );

    companion object {
        fun of(model: CameraModel?): CameraMenus {
            val code = model?.code ?: return OTHER
            return entries.firstOrNull { menus -> menus.models?.matches(code) == true } ?: OTHER
        }
    }
}

@Composable
fun menuPath(mode: CameraMode, model: CameraModel?): List<String> {
    val menus = CameraMenus.of(model)
    val sendPath = stringArrayResource(menus.sendPath).toList()
    return when (mode) {
        CameraMode.PICK -> sendPath + stringResource(R.string.path_this_device)
        CameraMode.BROWSE -> sendPath + stringResource(R.string.path_smartphone)
        CameraMode.REMOTE -> stringArrayResource(menus.remotePath).toList()
    }
}

@Composable
fun CameraSteps(model: CameraModel, mode: CameraMode) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        menuSteps(mode, model).forEachIndexed { index, step ->
            Text(stringResource(R.string.numbered_step, index + 1, step))
        }
    }

@Composable
private fun menuSteps(mode: CameraMode, model: CameraModel): List<String> {
    val menus = CameraMenus.of(model)
    val sendSteps = stringArrayResource(menus.sendSteps).toList()
    return when (mode) {
        CameraMode.PICK -> sendSteps + stringResource(R.string.steps_this_device)
        CameraMode.BROWSE -> sendSteps + stringResource(R.string.steps_smartphone)
        CameraMode.REMOTE -> stringArrayResource(menus.remoteSteps).toList()
    }
}
