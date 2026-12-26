package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.drossel.CameraModel
import app.drossel.R
import app.drossel.SavedCamera

/** Menus differ by model, so the user can choose one. Starts with the camera used last. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(cameras: List<SavedCamera>, onDismiss: () -> Unit) {
    val models = cameras.distinctBy { camera -> camera.model }
    val lastUsed = cameras.maxByOrNull { camera -> camera.lastUsed ?: 0L }?.model
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val model = models.find { camera -> camera.model.code == chosen }?.model ?: lastUsed
    val isSideways = isSideways()

    ModalBottomSheet(
        onDismiss,
        Modifier.windowInsetsPadding(ScreenInsets.only(WindowInsetsSides.Horizontal)),
        // Half open, it would hide the last part.
        rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetMaxWidth = if (isSideways) SIDEWAYS_MAX_WIDTH else MAX_WIDTH,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            HelpHeader(models, model, isSideways) { newModel -> chosen = newModel.code }
            Text(
                stringResource(R.string.help_intro),
                Modifier.padding(start = 24.dp, top = if (isSideways) 0.dp else 8.dp, end = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isSideways) HelpColumns(model) else HelpRows(model)
        }
    }
}

@Composable
private fun HelpHeader(
    cameras: List<SavedCamera>,
    model: CameraModel?,
    isSideways: Boolean,
    onChoose: (CameraModel) -> Unit,
) {
    if (isSideways) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HelpTitle()
            ModelChips(cameras, model, Modifier.weight(1f, fill = false), onChoose)
        }
    } else {
        HelpTitle()
        ModelChips(cameras, model, Modifier.padding(top = 4.dp), onChoose)
    }
}

@Composable
private fun HelpColumns(model: CameraModel?) =
    Row(
        Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        for (mode in CameraMode.entries) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HelpIcon(mode)
                HelpText(mode, model)
            }
        }
    }

@Composable
private fun HelpRows(model: CameraModel?) {
    for (mode in CameraMode.entries) {
        Row(
            Modifier.padding(start = 24.dp, top = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HelpIcon(mode)
            HelpText(mode, model, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HelpTitle() =
    Text(
        stringResource(R.string.help_label),
        Modifier.padding(horizontal = 24.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )

/** Only shown if there are several models. */
@Composable
private fun ModelChips(
    cameras: List<SavedCamera>,
    chosen: CameraModel?,
    modifier: Modifier = Modifier,
    onChoose: (CameraModel) -> Unit,
) {
    if (cameras.size < 2) return
    val chosenChip = remember { BringIntoViewRequester() }
    LaunchedEffect(chosen) {
        // The chips have no position before the first frame.
        withFrameNanos {}
        chosenChip.bringIntoView()
    }
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp),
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

/** The icon on a camera's card, or a check mark for picked photos, whose button has no icon. */
@Composable
private fun HelpIcon(mode: CameraMode) {
    @DrawableRes
    val icon =
        when (mode) {
            CameraMode.PICK -> R.drawable.ic_check
            CameraMode.BROWSE -> R.drawable.ic_grid
            CameraMode.REMOTE -> R.drawable.ic_remote
        }
    val scheme = MaterialTheme.colorScheme
    val isMain = mode == CameraMode.PICK
    Box(
        Modifier.size(HELP_CIRCLE_SIZE)
            .background(
                if (isMain) scheme.primary else scheme.surfaceContainerHighest,
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            Modifier.size(HELP_ICON_SIZE),
            tint = if (isMain) scheme.onPrimary else scheme.onSurface,
        )
    }
}

@Composable
private fun HelpText(mode: CameraMode, model: CameraModel?, modifier: Modifier = Modifier) =
    Column(modifier) {
        @StringRes val title: Int
        @StringRes val text: Int
        when (mode) {
            CameraMode.PICK -> {
                title = R.string.get_picked
                text = R.string.help_pick_text
            }
            CameraMode.BROWSE -> {
                title = R.string.browse_all
                text = R.string.help_browse_text
            }
            CameraMode.REMOTE -> {
                title = R.string.remote_control
                text = R.string.help_remote_text
            }
        }
        Text(
            stringResource(title),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        MenuPath(menuPath(mode, model))
    }

/** Only wraps between names. Screen readers get one text without the arrows. */
@Composable
private fun MenuPath(names: List<String>) =
    FlowRow(
        Modifier.padding(top = 6.dp).clearAndSetSemantics {
            text = AnnotatedString(names.joinToString())
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        names.forEachIndexed { index, name ->
            Text(
                if (index < names.lastIndex) "$name ›" else name,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }

private val MAX_WIDTH = 640.dp
private val SIDEWAYS_MAX_WIDTH = 760.dp
private val HELP_CIRCLE_SIZE = 36.dp
private val HELP_ICON_SIZE = 20.dp
