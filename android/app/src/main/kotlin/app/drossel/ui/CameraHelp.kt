package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.R
import app.drossel.SavedCamera
import drossel.camera.CameraMode

private val MAX_WIDTH = 640.dp
private val SIDEWAYS_MAX_WIDTH = 760.dp
private val STEP_CIRCLE_SIZE = 24.dp

/** To the left and right of everything. */
private val SIDE_SPACE = 24.dp

/** Texts below a step's heading start where the heading does, after the circle. */
private val STEP_INDENT = 36.dp

/** Menus differ by model, so the user can choose one. Starts with the camera used last. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(cameras: List<SavedCamera>, onDismiss: () -> Unit) {
    val models = cameras.distinctBy { camera -> camera.model }
    val lastUsed = cameras.maxByOrNull { camera -> camera.lastUsed ?: 0L }?.model
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val model = models.find { camera -> camera.model.code == chosen }?.model ?: lastUsed
    val isSideways = isSideways()
    val label = stringResource(R.string.help_label)

    ModalBottomSheet(
        onDismiss,
        Modifier.windowInsetsPadding(ScreenInsets.only(WindowInsetsSides.Horizontal)).semantics {
            paneTitle = label
        },
        // Half open, it would hide the last part.
        rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetMaxWidth = if (isSideways) SIDEWAYS_MAX_WIDTH else MAX_WIDTH,
    ) {
        if (isSideways) {
            SidewaysHelp(models, model) { newModel -> chosen = newModel.code }
        } else {
            UprightHelp(models, model) { newModel -> chosen = newModel.code }
        }
    }
}

/** The chips stay visible below the scrolling text. */
@Composable
private fun UprightHelp(
    cameras: List<SavedCamera>,
    model: CameraModel?,
    onChoose: (CameraModel) -> Unit,
) =
    Column(Modifier.padding(bottom = 16.dp)) {
        Column(
            Modifier.weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = SIDE_SPACE, end = SIDE_SPACE, bottom = 8.dp)
        ) {
            StepHeading(number = 1, R.string.help_camera_step)
            Column(
                Modifier.padding(start = STEP_INDENT, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                for (mode in CameraMode.entries) Goal(mode, model)
            }
            ConnectStep()
        }
        ModelChips(cameras, model, Modifier.padding(top = 8.dp), onChoose)
    }

/** There is no height to spare, so the chips are next to the first step. */
@Composable
private fun SidewaysHelp(
    cameras: List<SavedCamera>,
    model: CameraModel?,
    onChoose: (CameraModel) -> Unit,
) =
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val headingModifier = Modifier.weight(1f).padding(horizontal = SIDE_SPACE)
            StepHeading(number = 1, R.string.help_camera_step, headingModifier)
            ModelChips(cameras, model, Modifier.weight(1f, fill = false), onChoose)
        }
        Row(
            Modifier.padding(start = SIDE_SPACE + STEP_INDENT, top = 4.dp, end = SIDE_SPACE),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            for (mode in CameraMode.entries) Goal(mode, model, Modifier.weight(1f))
        }
        ConnectStep(Modifier.padding(horizontal = SIDE_SPACE))
    }

@Composable
private fun StepHeading(number: Int, @StringRes title: Int, modifier: Modifier = Modifier) =
    Row(
        modifier.semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(STEP_INDENT - STEP_CIRCLE_SIZE),
    ) {
        Box(
            Modifier.defaultMinSize(STEP_CIRCLE_SIZE, STEP_CIRCLE_SIZE)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = MaterialTheme.typography.titleSmall)
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    }

@Composable
private fun ConnectStep(modifier: Modifier = Modifier) =
    Column(modifier.padding(top = 24.dp)) {
        StepHeading(number = 2, R.string.help_connect_step)
        HelpText(R.string.help_connect_text, Modifier.padding(start = STEP_INDENT))
    }

/** Only shown if there are several models. */
@Composable
private fun ModelChips(
    cameras: List<SavedCamera>,
    chosen: CameraModel?,
    modifier: Modifier = Modifier,
    onChoose: (CameraModel) -> Unit,
) {
    if (cameras.size < 2) return
    val chosenChip = rememberVisibleChip(chosen)
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = SIDE_SPACE),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (camera in cameras) {
            val isChosen = camera.model == chosen
            val chipModifier =
                if (isChosen) Modifier.bringIntoViewRequester(chosenChip) else Modifier
            ModelChip(camera, isChosen, chipModifier) { onChoose(camera.model) }
        }
    }
}

/** For the chip of the [chosen] model. Scrolls to it. */
@Composable
private fun rememberVisibleChip(chosen: CameraModel?): BringIntoViewRequester {
    val chip = remember { BringIntoViewRequester() }
    LaunchedEffect(chosen) {
        // The chips have no position before the first frame.
        withFrameNanos {}
        chip.bringIntoView()
    }
    return chip
}

@Composable
private fun ModelChip(
    camera: SavedCamera,
    isChosen: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
) =
    FilterChip(
        selected = isChosen,
        onClick = onChoose,
        label = { Text(camera.defaultName, maxLines = 1) },
        modifier = modifier,
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
    )

/** What the user wants to do, and what to open on the camera for it. */
@Composable
private fun Goal(mode: CameraMode, model: CameraModel?, modifier: Modifier = Modifier) =
    Column(modifier) {
        @StringRes
        val goal =
            when (mode) {
                CameraMode.PICK -> R.string.help_pick_goal
                CameraMode.BROWSE -> R.string.help_browse_goal
                CameraMode.REMOTE -> R.string.help_remote_goal
            }
        HelpText(goal)
        MenuPath(menuPath(mode, model))
    }

@Composable
private fun HelpText(@StringRes text: Int, modifier: Modifier = Modifier) =
    Text(
        stringResource(text),
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )

/** Only wraps between names. Screen readers get one text without the arrows. */
@Composable
private fun MenuPath(names: List<String>) =
    FlowRow(
        Modifier.padding(top = 2.dp).clearAndSetSemantics {
            text = AnnotatedString(names.joinToString())
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        names.forEachIndexed { index, name ->
            val hasNext = index < names.lastIndex
            Text(
                if (hasNext) stringResource(R.string.menu_with_next, name) else name,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
