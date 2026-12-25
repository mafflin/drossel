package app.drossel.ui

import androidx.annotation.ArrayRes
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
import androidx.compose.ui.res.stringArrayResource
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

/**
 * Explains the buttons on a camera's card and what to open on the camera for each. Menus differ by
 * model, so with several models the user can choose one. Starts with the camera used last.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(cameras: List<SavedCamera>, onDismiss: () -> Unit) {
    val models = cameras.distinctBy { it.model }
    val lastUsed = cameras.maxByOrNull { it.lastUsed ?: 0L }?.model
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val model = models.find { it.model.code == chosen }?.model ?: lastUsed
    val isSideways = isSideways()

    ModalBottomSheet(
        onDismiss,
        Modifier.windowInsetsPadding(ScreenInsets.only(WindowInsetsSides.Horizontal)),
        // Opens fully, because half of it would hide the last button's part.
        rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetMaxWidth = if (isSideways) 760.dp else 640.dp,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (isSideways) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HelpTitle()
                    ModelChips(models, model, Modifier.weight(1f, fill = false)) {
                        chosen = it.code
                    }
                }
            } else {
                HelpTitle()
                ModelChips(models, model, Modifier.padding(top = 4.dp)) { chosen = it.code }
            }
            Text(
                stringResource(R.string.help_intro),
                Modifier.padding(start = 24.dp, top = if (isSideways) 0.dp else 8.dp, end = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isSideways) {
                Row(
                    Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    for (mode in CameraMode.entries) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HelpIcon(mode)
                            HelpText(mode, model)
                        }
                    }
                }
            } else {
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

/**
 * A chip for each model, if there are several. Named by model, because that's what the menus depend
 * on.
 */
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
            FilterChip(
                selected = isChosen,
                onClick = { onChoose(camera.model) },
                label = { Text(camera.defaultName, maxLines = 1) },
                modifier = if (isChosen) Modifier.bringIntoViewRequester(chosenChip) else Modifier,
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
            )
        }
    }
}

/**
 * The icon of this [mode]'s button on a camera's card, or a check mark for picked photos, whose
 * button has only text.
 */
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
        Modifier.size(36.dp)
            .background(
                if (isMain) scheme.primary else scheme.surfaceContainerHighest,
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            Modifier.size(20.dp),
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

/** What to open on the camera, one after another. */
@Composable
private fun menuPath(mode: CameraMode, model: CameraModel?): List<String> {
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

/** Wraps between the names, not inside them. Screen readers get one text without the arrows. */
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

/** What to choose on the camera: picking photos there, or here, or its remote control. */
enum class CameraMode {
    PICK,
    BROWSE,
    REMOTE,
}

/** What a camera calls the menus to open. Only known for our own two cameras. */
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

/** What to do on the camera for one [mode], step by step. */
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
