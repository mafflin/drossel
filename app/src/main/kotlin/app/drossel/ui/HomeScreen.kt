package app.drossel.ui

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.CameraShape
import app.drossel.R
import app.drossel.SavedCamera

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    cameras: List<SavedCamera>,
    /** Wi-Fi name of the camera that's still connected for Browse all, if any. */
    connected: String?,
    onGetPicked: (SavedCamera) -> Unit,
    onBrowseAll: (SavedCamera) -> Unit,
    onAdd: () -> Unit,
    onForget: (SavedCamera) -> Unit,
    onSettings: () -> Unit,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<SavedCamera?>(null) }

    Scaffold(
        topBar = {
            TopBar({ AppMark() }) {
                IconButton({ showHelp = true }) {
                    Icon(painterResource(R.drawable.ic_info), stringResource(R.string.help_label))
                }
                IconButton(onSettings) {
                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                }
            }
        },
    ) { insets ->
        LazyColumn(
            Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (cameras.isEmpty()) item { FirstCamera() }
            items(cameras, key = { it.ssid }) { camera ->
                CameraCard(
                    camera,
                    isConnected = camera.ssid == connected,
                    onGetPicked = { onGetPicked(camera) },
                    onBrowseAll = { onBrowseAll(camera) },
                    onForget = { forgetting = camera },
                )
            }
            item {
                if (cameras.isEmpty()) {
                    Button(onAdd, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { AddLabel() }
                } else {
                    FilledTonalButton(onAdd, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { AddLabel() }
                }
            }
        }
    }

    if (showHelp) {
        ModalBottomSheet(onDismissRequest = { showHelp = false }) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
                Text(stringResource(R.string.help_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                CameraSteps(cameras.singleOrNull()?.model, mode = null)
            }
        }
    }

    forgetting?.let { camera ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text(stringResource(R.string.forget_title, camera.name)) },
            text = { Text(stringResource(R.string.forget_text)) },
            confirmButton = {
                TextButton({
                    onForget(camera)
                    forgetting = null
                }) { Text(stringResource(R.string.forget)) }
            },
            dismissButton = { TextButton({ forgetting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The app icon, as the heading of this screen. */
@Composable
private fun AppMark() {
    val name = stringResource(R.string.app_name)
    Box(
        Modifier.size(36.dp).clip(CircleShape).semantics {
            contentDescription = name
            heading()
        },
        contentAlignment = Alignment.Center,
    ) {
        // Launchers show the middle two thirds of these layers, so draw them larger and clip.
        for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            Image(painterResource(layer), contentDescription = null, Modifier.requiredSize(54.dp))
        }
    }
}

@Composable
private fun AddLabel() {
    Icon(painterResource(R.drawable.ic_plus), contentDescription = null)
    Spacer(Modifier.width(8.dp))
    Text(stringResource(R.string.add_camera))
}

@Composable
private fun FirstCamera() = Column(
    Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(stringResource(R.string.add_first_title), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.add_first_text),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun CameraCard(
    camera: SavedCamera,
    isConnected: Boolean,
    onGetPicked: () -> Unit,
    onBrowseAll: () -> Unit,
    onForget: () -> Unit,
) = Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
) {
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CameraIcon(camera.model)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(camera.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    if (isConnected) stringResource(R.string.connected) else camera.lastUsed?.let {
                        val now = System.currentTimeMillis()
                        val day = DateUtils.getRelativeTimeSpanString(it, now, DateUtils.DAY_IN_MILLIS)
                        stringResource(R.string.last_used, day.toString().replaceFirstChar(Char::lowercase))
                    } ?: stringResource(R.string.never_used),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onForget) {
                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.forget_label, camera.name))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onGetPicked,
                Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.get_picked), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            BrowseButton(onBrowseAll)
        }
    }
}

@Composable
fun CameraIcon(model: CameraModel) {
    val drawing = when (model.shape) {
        CameraShape.A5100 -> R.drawable.camera_a5100
        CameraShape.A6400 -> R.drawable.camera_a6400
        CameraShape.FULL_SIZE -> R.drawable.camera_full_size
        CameraShape.POCKET -> R.drawable.camera_pocket
        CameraShape.LONG_ZOOM -> R.drawable.camera_long_zoom
        null -> null
    }
    if (drawing != null) {
        Image(painterResource(drawing), contentDescription = null, Modifier.size(60.dp))
    } else {
        Box(
            Modifier.size(60.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp)),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseButton(onClick: () -> Unit) {
    val name = stringResource(R.string.browse_all)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(name) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(onClick, Modifier.size(56.dp)) {
            Icon(painterResource(R.drawable.ic_grid), contentDescription = name)
        }
    }
}

/** What to choose on the camera: picking photos there, or here. */
enum class CameraMode { PICK, BROWSE }

/**
 * How to send photos from the camera, for one [mode] or explaining both. Menu names are only
 * known for our own two cameras.
 */
@Composable
fun CameraSteps(model: CameraModel?, mode: CameraMode?) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val menu = when (model?.code) {
        "ILCE-5100" -> R.string.help_menu_a5100
        "ILCE-6400" -> R.string.help_menu_a6400
        else -> R.string.help_menu_other
    }
    Text(stringResource(menu))
    Text(stringResource(R.string.help_send))
    when (mode) {
        CameraMode.PICK -> Text(stringResource(R.string.help_pick))
        CameraMode.BROWSE -> Text(stringResource(R.string.help_browse))
        null -> {
            Text(stringResource(R.string.help_choose))
            HelpCard(R.string.help_this_device, R.string.help_this_device_text)
            HelpCard(R.string.help_smartphone, R.string.help_smartphone_text, R.drawable.ic_grid)
        }
    }
}

@Composable
private fun HelpCard(title: Int, text: Int, icon: Int? = null) = Card(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHighest),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(painterResource(icon), contentDescription = null)
            Text(stringResource(text))
        }
    }
}
