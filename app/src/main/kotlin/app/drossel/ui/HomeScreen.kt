package app.drossel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.drossel.R
import app.drossel.SavedCamera

@Composable
fun HomeScreen(
    cameras: List<SavedCamera>,
    /** Wi-Fi name of the camera that's still connected for Browse all, if any. */
    connected: String?,
    /**
     * Wi-Fi name of the camera that's closing Send to Smartphone, if any. No other camera can be
     * used meanwhile.
     */
    finishing: String?,
    onGetPicked: (SavedCamera) -> Unit,
    onBrowseAll: (SavedCamera) -> Unit,
    onRemote: (SavedCamera) -> Unit,
    onFinish: () -> Unit,
    onAdd: () -> Unit,
    onRename: (ssid: String, name: String) -> Unit,
    onForget: (SavedCamera) -> Unit,
    onMove: (ssid: String, index: Int) -> Unit,
    showMoveTip: Boolean,
    onDismissMoveTip: () -> Unit,
    onSettings: () -> Unit,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var forgetting by remember { mutableStateOf<SavedCamera?>(null) }
    // Losing the camera also closes the question.
    var isAskingToFinish by remember(connected) { mutableStateOf(false) }
    val list = rememberLazyListState()
    val drag = rememberCardDrag(list, cameras.map { it.ssid }, onMove)
    val shown = drag.order?.mapNotNull { ssid -> cameras.find { it.ssid == ssid } } ?: cameras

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
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        LazyColumn(
            Modifier.fillMaxSize().padding(insets).then(drag.gestures),
            list,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = drag.dragged == null,
        ) {
            if (cameras.isEmpty()) item { FirstCamera() }
            itemsIndexed(shown, key = { _, camera -> camera.ssid }) { index, camera ->
                CameraCard(
                    camera,
                    if (camera.ssid == drag.dragged) {
                        Modifier.zIndex(1f).graphicsLayer {
                            translationY = drag.offset
                            scaleX = 1.03f
                            scaleY = 1.03f
                            shadowElevation = 8.dp.toPx()
                            shape = CardShape
                        }
                    } else {
                        Modifier.animateItem()
                    },
                    onMoveUp = { onMove(camera.ssid, index - 1) }.takeIf { index > 0 },
                    onMoveDown =
                        { onMove(camera.ssid, index + 1) }.takeIf { index < shown.lastIndex },
                    isConnected = camera.ssid == connected,
                    isFinishing = camera.ssid == finishing,
                    canUse = finishing == null,
                    onGetPicked = { onGetPicked(camera) },
                    onBrowseAll = { onBrowseAll(camera) },
                    onRemote = { onRemote(camera) },
                    onFinish = { isAskingToFinish = true },
                    onRename = { renaming = camera.ssid },
                    onForget = { forgetting = camera },
                )
            }
            if (showMoveTip) item { MoveTip(onDismissMoveTip) }
            item {
                if (cameras.isEmpty()) {
                    Button(onAdd, Modifier.fillMaxWidth().mainButtonHeight()) { AddLabel() }
                } else {
                    FilledTonalButton(onAdd, Modifier.fillMaxWidth().mainButtonHeight()) {
                        AddLabel()
                    }
                }
            }
        }
    }

    if (showHelp) HelpSheet(cameras, onDismiss = { showHelp = false })

    cameras
        .find { it.ssid == renaming }
        ?.let { camera ->
            RenameDialog(
                camera,
                onRename = {
                    onRename(camera.ssid, it)
                    renaming = null
                },
                onDismiss = { renaming = null },
            )
        }

    // Going home while photos are being saved stops the transfer, so nothing is being saved here.
    if (isAskingToFinish)
        FinishDialog(saving = false, onFinish = onFinish, onDismiss = { isAskingToFinish = false })

    forgetting?.let { camera ->
        ForgetDialog(
            camera,
            onForget = {
                onForget(camera)
                forgetting = null
            },
            onDismiss = { forgetting = null },
        )
    }
}

/** The font file only has the letters of the app's name. Its license is in `assets/licenses`. */
private val NameStyle = TextStyle(fontFamily = FontFamily(Font(R.font.pacifico)), fontSize = 23.sp)

/** The app's icon and name, as the heading of this screen. */
@Composable
private fun AppMark() =
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            // Launchers show the middle two thirds of these layers, so draw them larger and clip.
            for (layer in
                listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
                Image(
                    painterResource(layer),
                    contentDescription = null,
                    Modifier.requiredSize(54.dp),
                )
            }
        }
        Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = NameStyle)
    }

@Composable
private fun AddLabel() {
    Icon(painterResource(R.drawable.ic_plus), contentDescription = null)
    Spacer(Modifier.width(8.dp))
    Text(stringResource(R.string.add_camera))
}

@Composable
private fun FirstCamera() =
    Column(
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
private fun MoveTip(onDismiss: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.move_tip),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onDismiss) { Text(stringResource(R.string.got_it)) }
    }
