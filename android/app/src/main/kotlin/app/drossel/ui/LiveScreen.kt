package app.drossel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.Remote
import kotlinx.coroutines.flow.StateFlow

private val TOP_BAR_HEIGHT = 64.dp

/** Of the shutter and what's around it. */
private val SIDEWAYS_CONTROLS_WIDTH = 160.dp

/** With the usual text size. */
private val MODE_COLUMN_WIDTH = 48.dp
private val READING_COLUMN_WIDTH = 76.dp

/** With larger text, the columns would leave too little room for the picture. */
private const val MAX_COLUMN_SCALE = 1.5f

@Composable
fun LiveScreen(
    remote: Remote,
    pictures: StateFlow<ByteArray?>,
    onRetry: () -> Unit,
    actions: RemoteActions,
) {
    LightStatusBarIcons()
    val live = rememberLiveState(remote, actions)
    KeepDialUpToDate(live)
    val dial = rememberOpenDial(live)
    LastPhotoSheet(live)
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (maxWidth > maxHeight) {
                SidewaysLive(live, dial, pictures, onRetry, maxHeight)
            } else {
                UprightLive(live, dial, pictures, onRetry)
            }
        }
    }
}

/**
 * The upright layout turned counterclockwise, so that everything keeps its place next to the
 * shutter.
 */
@Composable
private fun SidewaysLive(
    live: LiveState,
    dial: OpenDial?,
    pictures: StateFlow<ByteArray?>,
    onRetry: () -> Unit,
    height: Dp,
) = Row {
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, MAX_COLUMN_SCALE)
    Column(
        Modifier.width(MODE_COLUMN_WIDTH * fontScale)
            .fillMaxHeight()
            .padding(top = 6.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        LeaveButton(live.actions.leave)
        ModeText(live.loadedStatus, isNarrow = true)
    }
    SidewaysPicture(live, pictures, onRetry)
    ReadingColumn(
        live,
        dial,
        Modifier.width(READING_COLUMN_WIDTH * fontScale)
            .verticalScroll(rememberScrollState())
            .heightIn(min = height),
    )
    DialSpace(live, dial, isVertical = true)
    Column(
        Modifier.width(SIDEWAYS_CONTROLS_WIDTH)
            .verticalScroll(rememberScrollState())
            .heightIn(min = height),
        verticalArrangement = Arrangement.Center,
    ) {
        if (!live.isLost) SidewaysShutter(live, height)
    }
}

@Composable
private fun RowScope.SidewaysPicture(
    live: LiveState,
    pictures: StateFlow<ByteArray?>,
    onRetry: () -> Unit,
) =
    Box(Modifier.weight(1f).fillMaxHeight()) {
        PictureAndMessages(live, pictures, Modifier.fillMaxSize())
        if (live.isLost) {
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                LostCard(live.remote.mayHaveBeenRecording, onRetry)
            }
        }
    }

@Composable
private fun ReadingColumn(live: LiveState, dial: OpenDial?, modifier: Modifier) =
    Column(modifier, verticalArrangement = Arrangement.SpaceEvenly) {
        if (live.isLoading) LoadingReadings(isVertical = true)
        val rowModifier = Modifier.fillMaxWidth().heightIn(min = READING_MIN_HEIGHT)
        for (reading in readings(live.loadedStatus).asReversed()) {
            LiveReading(live, dial, reading, rowModifier)
        }
    }

@Composable
private fun UprightLive(
    live: LiveState,
    dial: OpenDial?,
    pictures: StateFlow<ByteArray?>,
    onRetry: () -> Unit,
) = Column {
    Row(
        Modifier.height(TOP_BAR_HEIGHT).fillMaxWidth().padding(start = 4.dp, end = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LeaveButton(live.actions.leave)
        ModeText(live.loadedStatus, isNarrow = false)
    }
    PictureAndMessages(live, pictures, Modifier.weight(1f).fillMaxWidth())
    if (live.isLoading) {
        LoadingReadings(isVertical = false)
    } else {
        ReadingRows(readings(live.loadedStatus)) { reading, modifier ->
            LiveReading(live, dial, reading, modifier)
        }
    }
    DialSpace(live, dial, isVertical = false)
    UprightControls(live, onRetry, Modifier.padding(top = 8.dp, bottom = 16.dp))
}

/** [LostCard] gets the height that the controls had, so the picture doesn't jump. */
@Composable
private fun UprightControls(live: LiveState, onRetry: () -> Unit, modifier: Modifier) {
    var controlsHeight by remember { mutableIntStateOf(0) }
    if (live.isLost) {
        val minHeight = with(LocalDensity.current) { controlsHeight.toDp() }
        Box(modifier.heightIn(min = minHeight).padding(horizontal = 20.dp)) {
            LostCard(live.remote.mayHaveBeenRecording, onRetry)
        }
    } else {
        Column(modifier.onSizeChanged { size -> controlsHeight = size.height }) {
            ShutterRow(live)
        }
    }
}

@Composable
private fun PictureAndMessages(
    live: LiveState,
    pictures: StateFlow<ByteArray?>,
    modifier: Modifier,
) =
    Box(modifier, contentAlignment = Alignment.Center) {
        val remote = live.remote
        LivePicture(remote, pictures, onTap = { live.show(setting = null) })
        if (!live.isLost) LiveMessage(remote, pictures)
        if (remote.isBlocked && !remote.isShooting) {
            Panel(MaterialTheme.colorScheme.errorContainer) {
                Text(
                    stringResource(R.string.continuous),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

/** Always takes the dial's space, so that nothing jumps. */
@Composable
private fun DialSpace(live: LiveState, dial: OpenDial?, isVertical: Boolean) {
    val thickness = dialThickness(isVertical)
    val size =
        if (isVertical) {
            Modifier.width(thickness).fillMaxHeight()
        } else {
            Modifier.fillMaxWidth().height(thickness)
        }
    Box(size) {
        if (dial != null && dial.values.texts.isNotEmpty()) LiveDial(live, dial, isVertical)
    }
}

/** The values can change, for example after zooming. */
@Composable
private fun LiveDial(live: LiveState, dial: OpenDial, isVertical: Boolean) =
    key(dial.setting, dial.values.texts) {
        val status = live.remote.status
        val currentText = if (status == null) null else fullValueText(dial.setting, status)
        ValueDial(
            live.dial,
            stringResource(dial.setting.label),
            dial.values,
            currentText.orEmpty(),
            enabled = live.canChange(dial.setting),
            isVertical,
            dial.isCurrent,
        )
    }
