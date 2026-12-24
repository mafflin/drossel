package app.drossel.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoChoice
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.Problem
import app.drossel.R
import app.drossel.Step
import app.drossel.Thumbnails
import app.drossel.Transfer
import app.drossel.timeLeft
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class BrowseActions(
    val problem: ProblemActions,
    val save: (ids: Set<String>) -> Unit,
    val cancelTransfer: () -> Unit,
    val finish: () -> Unit,
    /** Leaves the screen, but not the camera. */
    val goHome: () -> Unit,
    /** Stops everything and leaves the camera. */
    val leave: () -> Unit,
)

private enum class Question { LEAVE, CANCEL }

private val PhotoItem.isOpen get() = status == PhotoStatus.NEW || status == PhotoStatus.FAILED

/** Everything on the camera's card, to choose what to save. */
@Composable
fun BrowseScreen(
    browse: Browse,
    folderName: String,
    choice: PhotoChoice,
    thumbnails: Thumbnails,
    actions: BrowseActions,
    isAskedToStop: Boolean,
    onAskedToStop: () -> Unit,
) {
    // Also while a lost camera is being connected again.
    val saving = browse.isSaving || browse.isReconnecting
    if (browse.isLoading) KeepScreenOn()

    // After connecting again, the camera has new IDs and the old choice means nothing.
    val selected = remember(choice.ids, browse.items) { browse.items.filter { it.photo.id in choice.ids } }

    // Not saved for later: a question must not turn up again out of nowhere.
    var question by remember(saving) { mutableStateOf<Question?>(null) }
    var finishing by remember { mutableStateOf(false) }
    LaunchedEffect(isAskedToStop) {
        if (!isAskedToStop) return@LaunchedEffect
        if (saving) question = Question.CANCEL
        onAskedToStop()
    }
    val onBack = {
        when {
            choice.isSelecting -> choice.stop()
            saving -> question = Question.LEAVE
            browse.step == Step.DONE && browse.problem == null -> actions.goHome()
            else -> actions.leave()
        }
    }
    BackHandler(onBack = onBack)
    if (saving && question != null) {
        StopDialog(
            onStop = {
                val leave = question == Question.LEAVE
                question = null
                if (leave) actions.leave() else actions.cancelTransfer()
            },
            onKeepGoing = { question = null },
        )
    }
    if (finishing) FinishDialog(saving, onFinish = actions.finish, onDismiss = { finishing = false })

    if (browse.items.isEmpty() && browse.step != Step.DONE) {
        Scaffold(topBar = { TopBar(browse.camera.name, onBack) }, contentWindowInsets = ScreenInsets) { insets ->
            Box(Modifier.fillMaxSize().padding(insets)) {
                Connecting(browse.step, R.string.step_browse, browse.problem) {
                    browse.problem?.let { ProblemCard(it, browse.camera, CameraMode.BROWSE, folderName, actions.problem) }
                }
            }
        }
        return
    }

    val shown = remember(browse.items, choice.onlyNew) { if (choice.onlyNew) browse.items.filterNot { it.isSaved } else browse.items }

    val isSideways = isSideways()
    val hasFilter = browse.items.isNotEmpty()
    Scaffold(
        topBar = {
            if (choice.isSelecting) {
                TopBar(
                    { Text(stringResource(R.string.selected_count, selected.size)) },
                    onBack = choice::stop,
                    backIcon = R.drawable.ic_close,
                    backLabel = R.string.stop_selecting,
                    tinted = true,
                ) {
                    if (isSideways && hasFilter) Filter(choice, Modifier.padding(horizontal = 8.dp), tinted = true)
                    TextButton(
                        { choice.set(shown.ids(), true) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                    ) { Text(stringResource(R.string.select_all)) }
                }
            } else {
                TopBar(browse.camera.name, onBack) {
                    if (isSideways && hasFilter) Filter(choice, Modifier.padding(horizontal = 8.dp))
                    IconButton(choice::start, enabled = shown.isNotEmpty()) {
                        Icon(painterResource(R.drawable.ic_select), stringResource(R.string.select_photos))
                    }
                    IconButton({ finishing = true }, enabled = browse.step == Step.DONE && browse.isConnected) {
                        Icon(painterResource(R.drawable.ic_finish), stringResource(R.string.finish))
                    }
                }
            }
        },
        bottomBar = {
            val newestBar = @Composable {
                TransferBar(
                    browse,
                    folderName,
                    actions,
                    onCancel = { if (saving) question = Question.CANCEL else actions.cancelTransfer() },
                    onFinish = { finishing = true },
                )
            }
            val currentBar by rememberUpdatedState(newestBar)
            // Moves between the layouts below. A new one wouldn't be read out when saving ends.
            val transferBar = remember { movableContentOf { currentBar() } }
            val saveBar = @Composable {
                SaveBar(browse, shown, selected.takeIf { choice.isSelecting }) { ids ->
                    choice.stop()
                    actions.save(ids)
                }
            }
            val bottom = Modifier.fillMaxWidth()
                .windowInsetsPadding(ScreenInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            // The result of a transfer has too many buttons to share the width.
            if (isSideways && browse.isSaving) {
                Row(bottom, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { transferBar() }
                    saveBar()
                }
            } else {
                Column(bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    transferBar()
                    saveBar()
                }
            }
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            if (!isSideways && hasFilter) Filter(choice, Modifier.padding(horizontal = 16.dp))
            if (browse.isLoading && !browse.isReconnecting) {
                Text(
                    stringResource(R.string.loading, browse.items.size),
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                shown.isNotEmpty() -> Photos(shown, choice.ids.takeIf { choice.isSelecting }, thumbnails, choice::set)
                browse.isLoading -> Unit
                browse.items.isEmpty() -> Message(R.string.empty_title, R.string.empty_text)
                else -> Message(R.string.all_saved_title, R.string.all_saved_text)
            }
        }
    }
}

/** Shows all photos, or only those that aren't saved yet. [tinted] is for the top bar while selecting. */
@Composable
private fun Filter(choice: PhotoChoice, modifier: Modifier, tinted: Boolean = false) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val scheme = MaterialTheme.colorScheme
        val textColor = if (tinted) scheme.onPrimaryContainer else scheme.onSurfaceVariant
        val colors = FilterChipDefaults.filterChipColors(
            labelColor = textColor,
            selectedContainerColor = if (tinted) scheme.primary else scheme.primaryContainer,
            selectedLabelColor = if (tinted) scheme.onPrimary else scheme.onPrimaryContainer,
        )
        for ((label, onlyNew) in listOf(R.string.filter_all to false, R.string.filter_new to true)) {
            val isOn = choice.onlyNew == onlyNew
            FilterChip(
                selected = isOn,
                onClick = { choice.filter(onlyNew) },
                label = { Text(stringResource(label)) },
                colors = colors,
                border = if (tinted) {
                    FilterChipDefaults.filterChipBorder(enabled = true, selected = isOn, borderColor = textColor)
                } else {
                    FilterChipDefaults.filterChipBorder(enabled = true, selected = isOn)
                },
            )
        }
    }

private val PhotoItem.isSaved get() = status == PhotoStatus.SAVED || status == PhotoStatus.ALREADY_SAVED

private fun List<PhotoItem>.ids() = mapTo(HashSet()) { it.photo.id }

/** The photos by day. [chosen] is null while not selecting. */
@Composable
private fun Photos(
    photos: List<PhotoItem>,
    chosen: Set<String>?,
    thumbnails: Thumbnails,
    onToggle: (ids: Set<String>, on: Boolean) -> Unit,
) {
    val days = remember(photos) { photos.groupBy { it.photo.takenAt?.toLocalDate() } }
    LazyVerticalGrid(
        GridCells.Adaptive(minSize = 110.dp),
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for ((day, items) in days) {
            stickyHeader(key = "day $day") {
                val ids = remember(items) { items.ids() }
                val all = chosen != null && chosen.containsAll(ids)
                DayHeader(dayName(day), all, onToggle = { onToggle(ids, !all) })
            }
            items(items, key = { it.photo.id }) { item ->
                val id = item.photo.id
                val on = chosen?.contains(id)
                BrowseTile(item, on, thumbnails, onClick = { onToggle(setOf(id), on != true) })
            }
        }
    }
}

@Composable
private fun DayHeader(day: String, allSelected: Boolean, onToggle: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 16.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(day, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    val label = stringResource(if (allSelected) R.string.clear_day else R.string.select_day, day)
    TextButton(onToggle, Modifier.semantics { contentDescription = label }) {
        Text(stringResource(if (allSelected) R.string.clear else R.string.select))
    }
}

@Composable
private fun dayName(day: LocalDate?): String {
    val today = LocalDate.now()
    val locale = LocalLocale.current.platformLocale
    return when (day) {
        null -> stringResource(R.string.no_date)
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> remember(day, locale) {
            val parts = if (day.year == today.year) "EEEdMMM" else "EEEdMMMyyyy"
            day.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, parts), locale))
        }
    }
}

/** [selected] is null while not selecting. A tap selects, just like a long press. */
@Composable
private fun BrowseTile(item: PhotoItem, selected: Boolean?, thumbnails: Thumbnails, onClick: () -> Unit) {
    val image by produceState(thumbnails.recent(item.photo), item.photo.id) {
        if (value == null) value = thumbnails.get(item.photo)
    }
    val bitmap = image
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.combinedClickable(onClick = onClick, onLongClick = onClick)
            .semantics(mergeDescendants = true) { if (selected != null) this.selected = selected },
    ) {
        PhotoTile(
            item,
            remember(bitmap) { bitmap?.asImageBitmap() },
            faded = item.isSaved,
            selected = selected == true,
        )
        val corner = Modifier.align(Alignment.TopStart).padding(6.dp)
        when (selected) {
            true -> Mark(R.drawable.ic_check, colors.primary, colors.onPrimary, 24, corner)
            false -> Box(corner.size(24.dp).background(Color.Black.copy(alpha = 0.3f), CircleShape).border(2.dp, Color.White, CircleShape))
            null -> Unit
        }
    }
}

@Composable
private fun Message(@StringRes title: Int, @StringRes text: Int) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

/** How the transfer is going, or what stopped it. */
@Composable
private fun TransferBar(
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
    val cancelButton = @Composable { TextButton(onCancel) { Text(stringResource(R.string.cancel_transfer)) } }
    val closeButton = @Composable { TextButton(actions.cancelTransfer) { Text(stringResource(R.string.close)) } }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        when {
            browse.problem != null -> ProblemCard(
                browse.problem, browse.camera, CameraMode.BROWSE, folderName, actions.problem, soFar,
                moreButtons = {
                    if (browse.problem == Problem.SOME_FAILED) closeButton() else if (transfer != null) cancelButton()
                },
            )
            transfer == null -> Unit
            browse.isReconnecting -> StatusCard(stringResource(R.string.reconnecting), buttons = cancelButton) {
                if (soFar != null) Text(soFar)
            }
            transfer.isRunning -> Saving(browse, transfer, cancelButton)
            else -> StatusCard(
                pluralStringResource(R.plurals.photos_saved, saved, saved),
                buttons = {
                    Button({ openGallery(context) }) { Text(stringResource(R.string.open_gallery)) }
                    // Closing the app during a transfer leaves the camera afterwards.
                    if (browse.isConnected) FilledTonalButton(onFinish) { Text(stringResource(R.string.finish)) }
                    closeButton()
                },
            ) { Text(stringResource(R.string.saved_where, folderName)) }
        }
    }
}

@Composable
private fun Saving(browse: Browse, transfer: Transfer, cancelButton: @Composable () -> Unit) {
    val total = transfer.ids.size.coerceAtLeast(1)
    val finished = browse.count(PhotoStatus.SAVED) + browse.count(PhotoStatus.FAILED)
    val size = browse.items.firstOrNull { it.status == PhotoStatus.SAVING }?.photo?.best?.size
    val part = if (size != null && size > 0) (transfer.received.toFloat() / size).coerceIn(0f, 1f) else 0f
    StatusCard(
        stringResource(R.string.saving, (finished + 1).coerceAtMost(total), total),
        buttons = cancelButton,
    ) {
        // Keeps its line while there's no guess yet, so that nothing jumps.
        Text(
            transfer.timeLeft?.let { LocalContext.current.timeLeft(it) }.orEmpty(),
            // Changes all the time, so don't read it out.
            Modifier.clearAndSetSemantics { },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(progress = { (finished + part) / total }, Modifier.fillMaxWidth())
    }
}

/** The button that saves. [selected] is null while not selecting. */
@Composable
private fun SaveBar(browse: Browse, shown: List<PhotoItem>, selected: List<PhotoItem>?, onSave: (Set<String>) -> Unit) {
    if (browse.items.isEmpty() || browse.problem != null || browse.isReconnecting) return
    // The result of a finished transfer has buttons of its own.
    if (selected == null && browse.transfer != null && !browse.isSaving) return
    val open = (selected ?: shown).filter { it.isOpen && (selected != null || !it.isPreviewOnly) }
    if (selected == null && open.isEmpty() && !browse.isLoading) return
    val label = when {
        selected == null && browse.isLoading -> stringResource(R.string.save_all)
        selected == null && browse.isSaving -> stringResource(R.string.add_remaining, open.size)
        selected == null && open.size == shown.size -> stringResource(R.string.save_all_count, open.size)
        selected == null -> stringResource(R.string.save_remaining, open.size)
        selected.isEmpty() -> stringResource(R.string.select_to_save)
        open.isEmpty() -> stringResource(R.string.nothing_to_save)
        browse.isSaving -> stringResource(R.string.add_count, open.size)
        else -> stringResource(R.string.save_count, open.size)
    }
    val onClick = { onSave(open.ids()) }
    val enabled = open.isNotEmpty() && !browse.isLoading
    val width = when {
        !isSideways() -> Modifier.fillMaxWidth()
        browse.isSaving -> Modifier
        else -> Modifier.widthIn(min = 300.dp)
    }
    val modifier = width.heightIn(min = 48.dp)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val notes = if (selected == null) emptyList() else listOf(
            R.string.preview_count to open.count { it.isPreviewOnly },
            R.string.already_count to selected.size - open.size,
        )
        for ((text, count) in notes) {
            if (count > 0) Text(
                stringResource(text, count),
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

@Composable
fun FinishDialog(saving: Boolean, onFinish: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.finish_title)) },
    text = { Text(stringResource(if (saving) R.string.finish_text_saving else R.string.finish_text)) },
    confirmButton = {
        TextButton({
            onDismiss()
            onFinish()
        }) { Text(stringResource(R.string.finish_yes)) }
    },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)
