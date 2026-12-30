package app.drossel.ui

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoChoice
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.R
import app.drossel.Thumbnails
import app.drossel.ids
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Tells the keys of days from those of photos. */
private const val DAY_KEY_PREFIX = "day "

/** Android puts these parts in the usual order for the language. */
private const val DAY_THIS_YEAR = "EEEdMMM"
private const val DAY_WITH_YEAR = "EEEdMMMyyyy"

/** From the edges of the tile. */
private val SELECTION_MARK_DISTANCE = 5.dp

private enum class TileSelection {
    /** The user isn't selecting photos. */
    OFF,
    UNSELECTED,
    SELECTED,
}

@Composable
fun PhotosHeader(
    browse: Browse,
    choice: PhotoChoice,
    isScrolled: Boolean,
    modifier: Modifier,
) {
    // Changes together with the top bar.
    val tint by
        animateColorAsState(
            barColor(isScrolled && !choice.isSelecting),
            MaterialTheme.motionScheme.defaultEffectsSpec(),
        )
    Column(Modifier.fillMaxWidth().background(tint).then(modifier)) {
        if (!isSideways() && browse.items.isNotEmpty()) {
            Filter(choice, Modifier.padding(horizontal = 16.dp))
        }
        if (browse.isLoading && !browse.isReconnecting) {
            Text(
                stringResource(R.string.loading, browse.items.size),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Says why there are none, once that's known. */
@Composable
fun NoPhotos(browse: Browse, padding: PaddingValues) {
    when {
        browse.isLoading -> Unit
        browse.items.isNotEmpty() ->
            Message(R.string.all_saved_title, R.string.all_saved_text, padding)
        browse.hasHidden -> Message(R.string.no_jpeg_title, R.string.no_jpeg_text, padding)
        else -> Message(R.string.empty_title, R.string.empty_text, padding)
    }
}

@Composable
fun Photos(
    photos: List<PhotoItem>,
    choice: PhotoChoice,
    thumbnails: Thumbnails,
    grid: LazyGridState,
    padding: PaddingValues,
) {
    val days =
        remember(photos) { photos.groupBy { photoItem -> photoItem.photo.takenAt?.toLocalDate() } }
    PhotoGrid(Modifier.fillMaxSize(), grid, padding) {
        for ([day, dayPhotos] in days) daySection(day, dayPhotos, choice, thumbnails)
    }
}

private fun LazyGridScope.daySection(
    day: LocalDate?,
    photos: List<PhotoItem>,
    choice: PhotoChoice,
    thumbnails: Thumbnails,
) {
    stickyHeader(key = "$DAY_KEY_PREFIX$day") {
        val ids = remember(photos) { photos.ids() }
        val isDayChosen = choice.isSelecting && choice.ids.containsAll(ids)
        DayHeader(
            dayName(day),
            isDayChosen,
            onToggle = { choice.set(ids, areSelected = !isDayChosen) },
        )
    }
    items(photos, key = { photoItem -> photoItem.photo.id }) { photoItem ->
        val selection = findSelection(choice, photoItem)
        val isUnselected = selection != TileSelection.SELECTED
        val toggle = { choice.set(setOf(photoItem.photo.id), areSelected = isUnselected) }
        BrowseTile(photoItem, selection, thumbnails, toggle)
    }
}

private fun findSelection(choice: PhotoChoice, photoItem: PhotoItem) =
    when {
        !choice.isSelecting -> TileSelection.OFF
        photoItem.photo.id in choice.ids -> TileSelection.SELECTED
        else -> TileSelection.UNSELECTED
    }

@Composable
private fun DayHeader(day: String, isAllSelected: Boolean, onToggle: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(day, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        val label = stringResource(R.string.select_day, day)
        IconToggleButton(
            checked = isAllSelected,
            onCheckedChange = { onToggle() },
            Modifier.semantics { contentDescription = label },
        ) {
            DaySelectionMark(isSelected = isAllSelected)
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
        else ->
            remember(day, locale) {
                val parts = if (day.year == today.year) DAY_THIS_YEAR else DAY_WITH_YEAR
                day.format(
                    DateTimeFormatter.ofPattern(
                        DateFormat.getBestDateTimePattern(locale, parts),
                        locale,
                    )
                )
            }
    }
}

@Composable
private fun BrowseTile(
    photoItem: PhotoItem,
    selection: TileSelection,
    thumbnails: Thumbnails,
    onClick: () -> Unit,
) {
    val isSelecting = selection != TileSelection.OFF
    val isSelected = selection == TileSelection.SELECTED
    val image by
        produceState(thumbnails.findRecent(photoItem.photo), photoItem.photo.id) {
            if (value == null) value = thumbnails.get(photoItem.photo)
        }
    val bitmap = image
    Box(
        Modifier.combinedClickable(onClick = onClick, onLongClick = onClick).semantics(
            mergeDescendants = true
        ) {
            if (isSelecting) selected = isSelected
        }
    ) {
        PhotoTile(
            photoItem,
            remember(bitmap) { bitmap?.asImageBitmap() },
            isSelected = isSelected,
        )
        if (photoItem.status == PhotoStatus.WAITING) {
            WaitingMark(Modifier.align(Alignment.BottomEnd).padding(TILE_MARK_DISTANCE))
        }
        if (isSelecting) {
            TileSelectionMark(
                isSelected = isSelected,
                Modifier.align(Alignment.TopStart).padding(SELECTION_MARK_DISTANCE),
            )
        }
    }
}

/** Not on photos picked on the camera, because all of those are saved anyway. */
@Composable
private fun WaitingMark(modifier: Modifier) =
    Mark(
        R.drawable.ic_waiting,
        background = MaterialTheme.colorScheme.background,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        TILE_MARK_SIZE,
        modifier,
    )

@Composable
private fun Message(@StringRes title: Int, @StringRes text: Int, padding: PaddingValues) =
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = 32.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
