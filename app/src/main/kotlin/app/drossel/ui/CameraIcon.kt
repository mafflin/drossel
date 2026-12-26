package app.drossel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.CameraShape
import app.drossel.R

@Composable
fun CameraIcon(model: CameraModel) {
    val drawing =
        when (model.shape) {
            CameraShape.A5100 -> R.drawable.camera_a5100
            CameraShape.A6400 -> R.drawable.camera_a6400
            CameraShape.A6600 -> R.drawable.camera_a6600
            CameraShape.FULL_SIZE -> R.drawable.camera_full_size
            CameraShape.FULL_SIZE_FIRST -> R.drawable.camera_full_size_first
            CameraShape.A7C -> R.drawable.camera_a7c
            CameraShape.A_MOUNT -> R.drawable.camera_a_mount
            CameraShape.POCKET -> R.drawable.camera_pocket
            CameraShape.TRAVEL -> R.drawable.camera_travel
            CameraShape.LONG_ZOOM -> R.drawable.camera_long_zoom
            CameraShape.RX1 -> R.drawable.camera_rx1
            CameraShape.RX0 -> R.drawable.camera_rx0
            CameraShape.ZV_1 -> R.drawable.camera_zv_1
            CameraShape.ZV_E10 -> R.drawable.camera_zv_e10
            null -> null
        }
    if (drawing != null) {
        Image(painterResource(drawing), contentDescription = null, Modifier.size(CAMERA_ICON_SIZE))
    } else {
        Box(
            Modifier.size(CAMERA_ICON_SIZE)
                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_camera),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

private val CAMERA_ICON_SIZE = 60.dp
