package app.drossel.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.drossel.Fetch
import app.drossel.PhotoStatus
import app.drossel.R
import app.drossel.Step

@Composable
fun FetchScreen(
    fetch: Fetch,
    folderName: String,
    actions: ProblemActions,
    onLeave: () -> Unit,
    isAskedToStop: Boolean = false,
    onAskedToStop: () -> Unit = {},
) {
    if (fetch.isRunning && fetch.step < Step.SAVE) KeepScreenOn()

    // Back and Cancel are easy to hit by accident, so they ask first while photos are being saved.
    val saving = fetch.isRunning && fetch.step == Step.SAVE
    var asking by rememberSaveable(saving) { mutableStateOf(false) }
    LaunchedEffect(isAskedToStop) {
        if (!isAskedToStop) return@LaunchedEffect
        if (saving) asking = true
        onAskedToStop()
    }
    val onBack = { if (saving) asking = true else onLeave() }
    BackHandler(onBack = onBack)
    // Also check `saving`: a restored `asking` may be left over from an earlier transfer.
    if (saving && asking) StopDialog(onStop = onLeave, onKeepGoing = { asking = false })

    val problemCard: @Composable () -> Unit = {
        fetch.problem?.let { problem ->
            ProblemCard(
                problem, fetch.camera, CameraMode.PICK, folderName, actions,
                saved = if (fetch.step == Step.SAVE) {
                    stringResource(R.string.saved_so_far, fetch.count(PhotoStatus.SAVED), fetch.wanted)
                } else {
                    null
                },
            )
        }
    }

    Scaffold(topBar = { TopBar(fetch.camera.name, onBack) }, contentWindowInsets = ScreenInsets) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            if (fetch.step < Step.SAVE) {
                Connecting(fetch.step, R.string.step_list, fetch.problem, problemCard = problemCard)
            } else {
                val grid = rememberLazyGridState()
                // The card scrolls with the photos, so bring it back when there's news.
                LaunchedEffect(saving) { if (!saving) grid.animateScrollToItem(0) }
                LazyVerticalGrid(
                    GridCells.Adaptive(minSize = 110.dp),
                    state = grid,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            when {
                                fetch.problem != null -> problemCard()
                                fetch.step == Step.DONE -> DoneCard(fetch, folderName, onLeave)
                                else -> SavingCard(fetch, onCancel = onBack)
                            }
                        }
                    }
                    items(fetch.items, key = { it.photo.id }) { item ->
                        val image = remember(item.thumbnail) {
                            item.thumbnail?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
                        }
                        val saved = item.status == PhotoStatus.SAVED || item.status == PhotoStatus.ALREADY_SAVED
                        PhotoTile(item, image, faded = !saved)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavingCard(fetch: Fetch, onCancel: () -> Unit) {
    val finished = fetch.count(PhotoStatus.SAVED) + fetch.count(PhotoStatus.FAILED)
    val total = fetch.total?.takeIf { it > 0 }
    val part = if (total != null && fetch.count(PhotoStatus.SAVING) > 0) (fetch.received.toFloat() / total).coerceIn(0f, 1f) else 0f
    val wanted = fetch.wanted.coerceAtLeast(1)
    StatusCard(
        stringResource(R.string.saving, (finished + 1).coerceAtMost(wanted), wanted),
        buttons = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    ) {
        if (total != null) {
            Text(
                stringResource(R.string.progress_mb, fetch.received / 1e6, total / 1e6),
                // Changes many times a second, so don't read it out.
                Modifier.clearAndSetSemantics { },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(progress = { (finished + part) / wanted }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun DoneCard(fetch: Fetch, folderName: String, onLeave: () -> Unit) {
    val context = LocalContext.current
    val saved = fetch.count(PhotoStatus.SAVED)
    val already = fetch.count(PhotoStatus.ALREADY_SAVED)
    val previews = fetch.items.count { it.status == PhotoStatus.SAVED && it.isPreviewOnly }
    StatusCard(
        if (saved > 0) pluralStringResource(R.plurals.photos_saved, saved, saved) else stringResource(R.string.already_title),
        buttons = {
            Button({ openGallery(context) }) { Text(stringResource(R.string.open_gallery)) }
            TextButton(onLeave) { Text(stringResource(R.string.done)) }
        },
    ) {
        // Photos saved before may be in another folder.
        if (saved > 0) Text(stringResource(R.string.saved_where, folderName))
        if (saved > 0 && already > 0) Text(pluralStringResource(R.plurals.already_saved, already, already))
        if (previews > 0) Text(pluralStringResource(R.plurals.previews_saved, previews, previews))
    }
}
