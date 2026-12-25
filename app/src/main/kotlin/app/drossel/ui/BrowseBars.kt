package app.drossel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.Problem
import app.drossel.R
import app.drossel.Transfer
import app.drossel.timeLeft

/** How the transfer is going, or what stopped it. */
@Composable
fun TransferBar(
    browse: Browse,
    folderName: String,
    actions: BrowseActions,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
) {
    val transfer = browse.transfer
    if (transfer == null && browse.problem == null) return
    val context = LocalContext.current
    val saved = browse.count(PhotoStatus.SAVED)
    val soFar = transfer?.let { stringResource(R.string.saved_so_far, saved, it.ids.size) }
    val cancelButton =
        @Composable { TextButton(onCancel) { Text(stringResource(R.string.cancel_transfer)) } }
    val closeButton =
        @Composable { TextButton(actions.cancelTransfer) { Text(stringResource(R.string.close)) } }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).announced()) {
        when {
            browse.problem != null ->
                ProblemCard(
                    browse.problem,
                    browse.camera,
                    CameraMode.BROWSE,
                    folderName,
                    actions.problem,
                    soFar,
                    moreButtons = {
                        if (browse.problem == Problem.SOME_FAILED) closeButton()
                        else if (transfer != null) cancelButton()
                    },
                )
            transfer == null -> Unit
            browse.isReconnecting ->
                StatusCard(stringResource(R.string.reconnecting), buttons = cancelButton) {
                    if (soFar != null) Text(soFar)
                }
            transfer.isRunning -> Saving(browse, transfer, cancelButton)
            else ->
                StatusCard(
                    pluralStringResource(R.plurals.photos_saved, saved, saved),
                    buttons = {
                        Button({ openGallery(context) }) {
                            Text(stringResource(R.string.open_gallery))
                        }
                        // Closing the app during a transfer leaves the camera afterwards.
                        if (browse.isConnected)
                            FilledTonalButton(onFinish) { Text(stringResource(R.string.finish)) }
                        closeButton()
                    },
                ) {
                    Text(stringResource(R.string.saved_where, folderName))
                }
        }
    }
}

@Composable
private fun Saving(browse: Browse, transfer: Transfer, cancelButton: @Composable () -> Unit) {
    val progress = browse.progress
    StatusCard(
        stringResource(R.string.saving, progress.current, progress.total),
        buttons = cancelButton,
    ) {
        // Keeps its line while there's no guess yet, so that nothing jumps.
        Text(
            transfer.timeLeft?.let { LocalContext.current.timeLeft(it) }.orEmpty(),
            // Changes all the time, so don't read it out.
            Modifier.clearAndSetSemantics {},
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(progress = { progress.fraction }, Modifier.fillMaxWidth())
    }
}

/** The button that saves. [selected] is null while not selecting. */
@Composable
fun SaveBar(
    browse: Browse,
    shown: List<PhotoItem>,
    selected: List<PhotoItem>?,
    onSave: (Set<String>) -> Unit,
) {
    if (browse.items.isEmpty() || browse.problem != null || browse.isReconnecting) return
    // The result of a finished transfer has buttons of its own.
    if (selected == null && browse.transfer != null && !browse.isSaving) return
    val open = (selected ?: shown).filter { it.canSave }
    if (selected == null && open.isEmpty() && !browse.isLoading) return
    val label =
        when {
            selected == null && browse.isLoading -> stringResource(R.string.save_all)
            selected == null && browse.isSaving -> stringResource(R.string.add_remaining, open.size)
            selected == null && open.size == shown.size ->
                stringResource(R.string.save_all_count, open.size)
            selected == null -> stringResource(R.string.save_remaining, open.size)
            selected.isEmpty() -> stringResource(R.string.select_to_save)
            open.isEmpty() -> stringResource(R.string.nothing_to_save)
            browse.isSaving -> stringResource(R.string.add_count, open.size)
            else -> stringResource(R.string.save_count, open.size)
        }
    val onClick = { onSave(open.ids()) }
    val enabled = open.isNotEmpty() && !browse.isLoading
    val width =
        when {
            !isSideways() -> Modifier.fillMaxWidth()
            browse.isSaving -> Modifier
            else -> Modifier.widthIn(min = 300.dp)
        }
    val modifier = width.mainButtonHeight()
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val already = if (selected == null) 0 else selected.size - open.size
        if (already > 0) {
            Text(
                stringResource(R.string.already_count, already),
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected == null && browse.isSaving) {
            FilledTonalButton(onClick, modifier, enabled) { Text(label) }
        } else {
            Button(onClick, modifier, enabled) { Text(label) }
        }
    }
}
