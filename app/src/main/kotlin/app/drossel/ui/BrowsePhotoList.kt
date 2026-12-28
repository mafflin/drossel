package app.drossel.ui

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

private const val UNSELECTED_ALPHA = 0.3f
private val UNSELECTED_BORDER = 2.dp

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
    val chosen = choice.ids.takeIf { choice.isSelecting }
    val days = remember(photos) { photos.groupBy { item -> item.photo.takenAt?.toLocalDate() } }
    PhotoGrid(Modifier.fillMaxSize(), grid, padding) {
        for ([day, items] in days) {
            stickyHeader(key = "$DAY_KEY_PREFIX$day") {
                val ids = remember(items) { items.ids() }
                val isDayChosen = chosen != null && chosen.containsAll(ids)
                DayHeader(
                    dayName(day),
                    isDayChosen,
                    onToggle = { choice.set(ids, areSelected = !isDayChosen) },
                )
            }
            items(items, key = { item -> item.photo.id }) { item ->
                val isChosen = chosen?.contains(item.photo.id)
                val toggle = { choice.set(setOf(item.photo.id), areSelected = isChosen != true) }
                BrowseTile(item, isChosen, thumbnails, toggle)
            }
        }
    }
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
        val label =
            stringResource(if (isAllSelected) R.string.clear_day else R.string.select_day, day)
        TextButton(onToggle, Modifier.semantics { contentDescription = label }) {
            Text(stringResource(if (isAllSelected) R.string.clear else R.string.select))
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

/** [selected] is null while not selecting. */
@Composable
private fun BrowseTile(
    item: PhotoItem,
    selected: Boolean?,
    thumbnails: Thumbnails,
    onClick: () -> Unit,
) {
    val image by
        produceState(thumbnails.findRecent(item.photo), item.photo.id) {
            if (value == null) value = thumbnails.get(item.photo)
        }
    val bitmap = image
    Box(
        Modifier.combinedClickable(onClick = onClick, onLongClick = onClick).semantics(
            mergeDescendants = true
        ) {
            if (selected != null) this.selected = selected
        }
    ) {
        PhotoTile(
            item,
            remember(bitmap) { bitmap?.asImageBitmap() },
            isFaded = item.isSaved,
            isSelected = selected == true,
        )
        if (selected != null) {
            SelectionMark(selected, Modifier.align(Alignment.TopStart).padding(6.dp))
        }
    }
}

@Composable
private fun SelectionMark(isSelected: Boolean, modifier: Modifier) =
    if (isSelected) {
        Mark(
            R.drawable.ic_check,
            background = MaterialTheme.colorScheme.primary,
            tint = MaterialTheme.colorScheme.onPrimary,
            TILE_MARK_SIZE,
            modifier,
        )
    } else {
        Box(
            modifier
                .size(TILE_MARK_SIZE)
                .background(Color.Black.copy(alpha = UNSELECTED_ALPHA), CircleShape)
                .border(UNSELECTED_BORDER, Color.White, CircleShape)
        )
    }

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
