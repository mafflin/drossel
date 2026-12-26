package app.drossel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.drossel.CameraColor
import app.drossel.R
import app.drossel.SavedCamera

class HomeActions(
    val camera: CameraActions,
    val list: CameraListActions,
    val dismissMoveTip: () -> Unit,
    val openSettings: () -> Unit,
)

/** What a camera is used for. */
class CameraActions(
    val getPicked: (SavedCamera) -> Unit,
    val browseAll: (SavedCamera) -> Unit,
    val openRemote: (SavedCamera) -> Unit,
    val disconnect: () -> Unit,
)

/** Changes to the saved cameras. */
class CameraListActions(
    val add: () -> Unit,
    val rename: (ssid: String, name: String) -> Unit,
    val setColor: (ssid: String, color: CameraColor) -> Unit,
    val forget: (SavedCamera) -> Unit,
    val move: (ssid: String, index: Int) -> Unit,
)

@Composable
fun HomeScreen(
    cameras: List<SavedCamera>,
    /** Wi-Fi name of the camera that's still connected for Browse all. */
    connected: String?,
    /** Wi-Fi name of the camera that's disconnecting. No other can be used meanwhile. */
    disconnecting: String?,
    showMoveTip: Boolean,
    actions: HomeActions,
) {
    val dialogs = rememberHomeDialogs(connected)
    val list = rememberLazyListState()
    val direction = remember { ScrollDirection() }
    val drag = rememberCardDrag(list, cameras.map { camera -> camera.ssid }, actions.list.move)
    val draggedOrder =
        drag.order?.mapNotNull { ssid -> cameras.find { camera -> camera.ssid == ssid } }
    val shown = draggedOrder ?: cameras

    Scaffold(
        topBar = {
            HomeTopBar(
                isScrolled = list.canScrollBackward,
                onHelp = { dialogs.isHelpOpen = true },
                actions.openSettings,
            )
        },
        floatingActionButton = {
            if (cameras.isNotEmpty()) {
                val isWide = !direction.isDown || !list.canScrollBackward
                AddButton(actions.list.add, isWide)
            }
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        val modifier = Modifier.fillMaxSize().padding(insets).nestedScroll(direction)
        CameraList(shown, list, drag, showMoveTip, actions, modifier) { index, camera, cardModifier
            ->
            CameraCard(
                camera,
                cardStatus(camera, connected, disconnecting),
                canUse = disconnecting == null,
                cardActions(camera, index, shown.lastIndex, actions, dialogs),
                cardModifier,
            )
        }
    }
    HomeDialogs(cameras, dialogs, actions)
}

@Composable
private fun CameraList(
    cameras: List<SavedCamera>,
    list: LazyListState,
    drag: CardDrag,
    showMoveTip: Boolean,
    actions: HomeActions,
    modifier: Modifier,
    card: @Composable (index: Int, camera: SavedCamera, modifier: Modifier) -> Unit,
) {
    val bottomSpace = if (cameras.isEmpty()) 16.dp else ADD_SPACE
    LazyColumn(
        modifier.then(drag.gestures),
        list,
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, bottomSpace),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = drag.dragged == null,
    ) {
        if (cameras.isEmpty()) item { FirstCamera(actions.list.add) }
        itemsIndexed(cameras, key = { _, camera -> camera.ssid }) { index, camera ->
            val isDragged = camera.ssid == drag.dragged
            card(index, camera, if (isDragged) Modifier.lifted(drag) else Modifier.animateItem())
        }
        if (showMoveTip) item { MoveTip(actions.dismissMoveTip) }
    }
}

@Composable
private fun HomeTopBar(isScrolled: Boolean, onHelp: () -> Unit, onSettings: () -> Unit) =
    TopBar({ AppMark() }, isScrolled = isScrolled) {
        IconButton(onHelp) {
            Icon(painterResource(R.drawable.ic_help), stringResource(R.string.help_label))
        }
        IconButton(onSettings) {
            Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
        }
    }

private fun cardStatus(camera: SavedCamera, connected: String?, disconnecting: String?) =
    when (camera.ssid) {
        disconnecting -> CardStatus.DISCONNECTING
        connected -> CardStatus.CONNECTED
        else -> CardStatus.NOT_CONNECTED
    }

private fun cardActions(
    camera: SavedCamera,
    index: Int,
    lastIndex: Int,
    actions: HomeActions,
    dialogs: HomeDialogState,
) =
    CardActions(
        getPicked = { actions.camera.getPicked(camera) },
        browseAll = { actions.camera.browseAll(camera) },
        openRemote = { actions.camera.openRemote(camera) },
        disconnect = { dialogs.isAskingToDisconnect = true },
        menu =
            CardMenuActions(
                rename = { dialogs.ssidToRename = camera.ssid },
                chooseColor = { dialogs.ssidToColor = camera.ssid },
                forget = { dialogs.cameraToForget = camera },
            ),
        moves =
            CardMoves(
                up = { actions.list.move(camera.ssid, index - 1) }.takeIf { index > 0 },
                down = { actions.list.move(camera.ssid, index + 1) }.takeIf { index < lastIndex },
            ),
    )

private fun Modifier.lifted(drag: CardDrag) =
    zIndex(1f).graphicsLayer {
        translationY = drag.offset
        scaleX = LIFTED_SCALE
        scaleY = LIFTED_SCALE
        shadowElevation = LIFTED_SHADOW.toPx()
        shape = CardShape
    }

/** For the card that's being dragged. */
private const val LIFTED_SCALE = 1.03f
private val LIFTED_SHADOW = 8.dp

/** The list itself forgets its last direction once it stops. */
private class ScrollDirection : NestedScrollConnection {
    var isDown by mutableStateOf(false)
        private set

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (consumed.y != 0f) isDown = consumed.y < 0
        return Offset.Zero
    }
}

/** Keeps [AddButton] from covering the last card. */
private val ADD_SPACE = 88.dp
