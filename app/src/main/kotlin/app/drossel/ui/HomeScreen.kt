package app.drossel.ui

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.drossel.CameraModel
import app.drossel.CameraShape
import app.drossel.R
import app.drossel.SavedCamera

@Composable
fun HomeScreen(
    cameras: List<SavedCamera>,
    /** Wi-Fi name of the camera that's still connected for Browse all, if any. */
    connected: String?,
    /** Wi-Fi name of the camera that's closing Send to Smartphone, if any. No other camera can be used meanwhile. */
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
                    onMoveDown = { onMove(camera.ssid, index + 1) }.takeIf { index < shown.lastIndex },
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
                    Button(onAdd, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { AddLabel() }
                } else {
                    FilledTonalButton(onAdd, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { AddLabel() }
                }
            }
        }
    }

    if (showHelp) HelpSheet(cameras, onDismiss = { showHelp = false })

    cameras.find { it.ssid == renaming }?.let { camera ->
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
    if (isAskingToFinish) FinishDialog(saving = false, onFinish = onFinish, onDismiss = { isAskingToFinish = false })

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

@Composable
private fun RenameDialog(camera: SavedCamera, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    // Selected, so that typing replaces it.
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(camera.name, TextRange(0, camera.name.length)))
    }
    val field = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_title)) },
        text = {
            LaunchedEffect(Unit) { field.requestFocus() }
            OutlinedTextField(
                value = name,
                onValueChange = {
                    // Selecting text also ends up here, and a default name may be longer.
                    name = if (it.text == name.text) {
                        it
                    } else {
                        // Doesn't leave half an emoji at the end.
                        it.copy(it.text.take(SavedCamera.MAX_NAME_LENGTH).dropLastWhile(Char::isHighSurrogate))
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(field),
                label = { Text(stringResource(R.string.camera_name)) },
                placeholder = { Text(camera.defaultName) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onRename(name.text) }),
            )
        },
        confirmButton = { TextButton({ onRename(name.text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The font file only has the letters of the app's name. Its license is in `assets/licenses`. */
private val NameStyle = TextStyle(fontFamily = FontFamily(Font(R.font.pacifico)), fontSize = 23.sp)

/** The app's icon and name, as the heading of this screen. */
@Composable
private fun AppMark() = Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(36.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
        // Launchers show the middle two thirds of these layers, so draw them larger and clip.
        for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            Image(painterResource(layer), contentDescription = null, Modifier.requiredSize(54.dp))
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
private fun MoveTip(onDismiss: () -> Unit) = Row(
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

private val CardShape = RoundedCornerShape(20.dp)

/** [onMoveUp] and [onMoveDown] are for screen readers. They're null where the card can't go. */
@Composable
private fun CameraCard(
    camera: SavedCamera,
    modifier: Modifier,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    isConnected: Boolean,
    isFinishing: Boolean,
    canUse: Boolean,
    onGetPicked: () -> Unit,
    onBrowseAll: () -> Unit,
    onRemote: () -> Unit,
    onFinish: () -> Unit,
    onRename: () -> Unit,
    onForget: () -> Unit,
) = Card(
    modifier,
    shape = CardShape,
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
) {
    val moves = listOf(R.string.move_up to onMoveUp, R.string.move_down to onMoveDown).mapNotNull { (label, move) ->
        val text = stringResource(label)
        move?.let {
            CustomAccessibilityAction(text) {
                it()
                true
            }
        }
    }
    val name: @Composable (Modifier) -> Unit = { nameModifier ->
        Column(nameModifier.semantics(mergeDescendants = true) { customActions = moves }) {
            Text(camera.name, style = MaterialTheme.typography.titleLarge)
            Text(
                when {
                    isFinishing -> stringResource(R.string.finishing)
                    isConnected -> stringResource(R.string.connected)
                    else -> camera.lastUsed?.let {
                        val now = System.currentTimeMillis()
                        val day = DateUtils.getRelativeTimeSpanString(it, now, DateUtils.DAY_IN_MILLIS)
                        stringResource(R.string.last_used, day.toString().replaceFirstChar(Char::lowercase))
                    } ?: stringResource(R.string.never_used)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.run { if (isConnected && !isFinishing) tertiary else onSurfaceVariant },
            )
        }
    }
    val finish = @Composable {
        if (isConnected && !isFinishing) {
            IconButton(onFinish) { Icon(painterResource(R.drawable.ic_finish), stringResource(R.string.finish)) }
        }
    }
    val getPicked: @Composable (Modifier) -> Unit = { buttonModifier ->
        Button(
            onGetPicked,
            buttonModifier.heightIn(min = 56.dp),
            enabled = canUse,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(stringResource(R.string.get_picked), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
    }
    val roundButtons = @Composable {
        RoundButton(R.string.browse_all, R.drawable.ic_grid, canUse, onBrowseAll)
        RoundButton(R.string.remote_control, R.drawable.ic_remote, canUse, onRemote)
    }

    if (isSideways()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CameraIcon(camera.model)
            name(Modifier.weight(1f).padding(start = 4.dp))
            finish()
            getPicked(Modifier.widthIn(min = 176.dp))
            roundButtons()
            CardMenu(camera.name, onRename, onForget)
        }
    } else {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CameraIcon(camera.model)
                name(Modifier.weight(1f).padding(horizontal = 12.dp))
                finish()
                CardMenu(camera.name, onRename, onForget)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                getPicked(Modifier.weight(1f))
                roundButtons()
            }
        }
    }
}

@Composable
private fun CardMenu(name: String, onRename: () -> Unit, onForget: () -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    IconButton({ isOpen = true }) {
        Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_label, name))
    }
    DropdownMenu(isOpen, { isOpen = false }) {
        for ((label, action) in listOf(R.string.rename to onRename, R.string.forget to onForget)) {
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = {
                    isOpen = false
                    action()
                },
            )
        }
    }
}

@Composable
fun CameraIcon(model: CameraModel) {
    val drawing = when (model.shape) {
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
private fun RoundButton(@StringRes label: Int, @DrawableRes icon: Int, enabled: Boolean, onClick: () -> Unit) {
    val name = stringResource(label)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(name) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(onClick, Modifier.size(56.dp), enabled) {
            Icon(painterResource(icon), contentDescription = name)
        }
    }
}
