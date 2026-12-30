package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.Problem
import app.drossel.R
import app.drossel.Transfer
import app.drossel.describeTimeLeft
import app.drossel.ids
import drossel.camera.CameraMode

/** How much of the usual text color is left on a disabled button. */
private const val DISABLED_TEXT_STRENGTH = 0.75f

/** For what floats above the photos. */
private val SHADOW = 6.dp
private val NOTE_SHADOW = 3.dp
private val NO_SHADOW = 0.dp

@Composable
fun TransferBar(
    browse: Browse,
    folderName: String,
    actions: BrowseActions,
    onCancel: () -> Unit,
) {
    val transfer = browse.transfer
    if (transfer == null && browse.problem == null) return
    Box(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp).shadow(SHADOW, CARD_SHAPE).announced()
    ) {
        when {
            browse.problem != null ->
                TransferProblem(browse, browse.problem, folderName, actions, onCancel)
            transfer == null -> Unit
            browse.isReconnecting -> Reconnecting(browse, transfer, onCancel)
            transfer.isRunning -> Saving(browse, transfer, onCancel)
            else -> Saved(browse, folderName, onClose = actions.cancelTransfer)
        }
    }
}

@Composable
private fun TransferProblem(
    browse: Browse,
    problem: Problem,
    folderName: String,
    actions: BrowseActions,
    onCancel: () -> Unit,
) {
    val transfer = browse.transfer
    // Nothing is left to stop.
    val canClose = problem == Problem.SOME_FAILED
    ProblemCard(
        problem,
        browse.camera,
        CameraMode.BROWSE,
        actions.problem,
        folderName,
        saved = transfer?.let { interrupted -> savedSoFar(browse, interrupted) },
        onClose = actions.cancelTransfer.takeIf { canClose },
        moreButtons = { if (transfer != null && !canClose) CancelButton(onCancel) },
    )
}

@Composable
private fun Reconnecting(browse: Browse, transfer: Transfer, onCancel: () -> Unit) =
    StatusCard(
        stringResource(R.string.reconnecting),
        buttons = { CancelButton(onCancel) },
    ) {
        Text(savedSoFar(browse, transfer))
    }

@Composable
private fun savedSoFar(browse: Browse, transfer: Transfer) =
    stringResource(R.string.saved_so_far, browse.count(PhotoStatus.SAVED), transfer.ids.size)

@Composable
private fun CancelButton(onCancel: () -> Unit) =
    TextButton(onCancel) { Text(stringResource(R.string.cancel_transfer)) }

@Composable
private fun Saved(browse: Browse, folderName: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val saved = browse.count(PhotoStatus.SAVED)
    StatusCard(
        pluralStringResource(R.plurals.photos_saved, saved, saved),
        onClose = onClose,
        buttons = {
            Button({ openGallery(context) }) { Text(stringResource(R.string.open_gallery)) }
        },
    ) {
        Text(stringResource(R.string.saved_where, folderName))
    }
}

@Composable
private fun Saving(browse: Browse, transfer: Transfer, onCancel: () -> Unit) {
    val progress = browse.progress
    StatusCard(
        stringResource(R.string.saving, progress.current, progress.total),
        buttons = { CancelButton(onCancel) },
    ) {
        // Always keeps its line, so that nothing jumps.
        Text(
            transfer.timeLeft
                ?.let { left -> LocalContext.current.describeTimeLeft(left) }
                .orEmpty(),
            // Changes too often to read it out.
            Modifier.clearAndSetSemantics {},
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(progress = { progress.fraction }, Modifier.fillMaxWidth())
    }
}

/** [selected] is null while not selecting. */
@Composable
fun SaveBar(
    browse: Browse,
    shown: List<PhotoItem>,
    selected: List<PhotoItem>?,
    onSave: (Set<String>) -> Unit,
) {
    val savable = (selected ?: shown).filter { photoItem -> photoItem.canSave }
    if (!canOfferSaving(browse)) return
    if (selected == null && !canOfferSavingAll(browse, savable)) return
    val label =
        if (selected == null) {
            saveAllLabel(browse, savable = savable.size, shown = shown.size)
        } else {
            saveSelectedLabel(browse, savable = savable.size, selected = selected.size)
        }
    Column(
        Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (selected != null) AlreadySavedNote(selected.size - savable.size)
        SaveButton(
            label,
            isExtra = selected == null && browse.isSaving,
            isWaiting = isWaitingForPhotos(browse, savable, selected),
            enabled = savable.isNotEmpty() && !browse.isLoading,
            onClick = { onSave(savable.ids()) },
        )
    }
}

private fun canOfferSaving(browse: Browse) =
    browse.items.isNotEmpty() && browse.problem == null && !browse.isReconnecting

private fun canOfferSavingAll(browse: Browse, savable: List<PhotoItem>): Boolean {
    // The result of a transfer has its own buttons.
    val hasResult = browse.transfer != null && !browse.isSaving
    return !hasResult && (savable.isNotEmpty() || browse.isLoading)
}

/** Not while the user still has to select something to save. */
private fun isWaitingForPhotos(
    browse: Browse,
    savable: List<PhotoItem>,
    selected: List<PhotoItem>?,
): Boolean = browse.isLoading && (selected == null || savable.isNotEmpty())

@Composable
private fun saveAllLabel(browse: Browse, savable: Int, shown: Int) =
    when {
        browse.isLoading -> stringResource(R.string.loading_photos)
        browse.isSaving -> stringResource(R.string.add_remaining, savable)
        savable == shown -> stringResource(R.string.save_all_count, savable)
        else -> stringResource(R.string.save_remaining, savable)
    }

@Composable
private fun saveSelectedLabel(browse: Browse, savable: Int, selected: Int) =
    when {
        selected == 0 -> stringResource(R.string.select_to_save)
        savable == 0 -> stringResource(R.string.nothing_to_save)
        browse.isLoading -> stringResource(R.string.loading_photos)
        browse.isSaving -> stringResource(R.string.add_count, savable)
        else -> stringResource(R.string.save_count, savable)
    }

/** Nothing if [count] is 0. */
@Composable
private fun AlreadySavedNote(count: Int) {
    if (count == 0) return
    Text(
        stringResource(R.string.already_count, count),
        Modifier.padding(bottom = 8.dp)
            .shadow(NOTE_SHADOW, CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** [isExtra] makes it less prominent, for during a transfer. [isWaiting] adds a spinner. */
@Composable
private fun SaveButton(
    label: String,
    isExtra: Boolean,
    isWaiting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val disabledTextColor =
        lerp(scheme.secondaryContainer, scheme.onSurfaceVariant, DISABLED_TEXT_STRENGTH)
    Button(
        onClick,
        Modifier.shadow(if (enabled) SHADOW else NO_SHADOW, CircleShape).mainButtonHeight(),
        enabled = enabled,
        shape = CircleShape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (isExtra) scheme.secondaryContainer else scheme.primary,
                contentColor = if (isExtra) scheme.onSecondaryContainer else scheme.onPrimary,
                // The default colors are transparent.
                disabledContainerColor = scheme.secondaryContainer,
                disabledContentColor = disabledTextColor,
            ),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
    ) {
        if (isWaiting) ButtonSpinner()
        Text(label)
    }
}
