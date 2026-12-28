package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoChoice
import app.drossel.PhotoItem
import app.drossel.R
import app.drossel.Step
import app.drossel.ids

/** How much of the selection's grey the count has. */
private const val COUNT_TINT = 0.5f
private val COUNT_SHADOW = 3.dp
private val COUNT_END_SPACE = 20.dp

@Composable
fun SelectingTopBar(
    browse: Browse,
    choice: PhotoChoice,
    shown: List<PhotoItem>,
    selectedCount: Int,
) =
    TopBar(title = { SelectedCount(selectedCount, onStop = choice::stop) }) {
        if (isSideways() && browse.items.isNotEmpty()) {
            Filter(choice, Modifier.padding(horizontal = 8.dp))
        }
        TextButton(
            { choice.set(shown.ids(), areSelected = true) },
            colors =
                ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            Text(stringResource(R.string.select_all))
        }
    }

/** Floats in the top bar. */
@Composable
private fun SelectedCount(count: Int, onStop: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color =
            lerp(
                start = scheme.background,
                stop = scheme.primaryContainer,
                fraction = COUNT_TINT,
            ),
        contentColor = scheme.onPrimaryContainer,
        shadowElevation = COUNT_SHADOW,
    ) {
        Row(
            Modifier.padding(end = COUNT_END_SPACE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onStop) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.stop_selecting))
            }
            Text(
                stringResource(R.string.selected_count, count),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
fun BrowseTopBar(
    browse: Browse,
    choice: PhotoChoice,
    isScrolled: Boolean,
    canSelect: Boolean,
    onBack: () -> Unit,
    onDisconnect: () -> Unit,
) =
    TopBar(browse.camera.name, onBack, isScrolled) {
        if (isSideways() && browse.items.isNotEmpty()) {
            Filter(choice, Modifier.padding(horizontal = 8.dp))
        }
        IconButton(choice::start, enabled = canSelect) {
            Icon(painterResource(R.drawable.ic_select), stringResource(R.string.select_photos))
        }
        IconButton(onDisconnect, enabled = browse.step == Step.DONE && browse.isConnected) {
            Icon(painterResource(R.drawable.ic_disconnect), stringResource(R.string.disconnect))
        }
    }

@Composable
fun Filter(choice: PhotoChoice, modifier: Modifier) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterOption(R.string.filter_all, isOn = !choice.showsOnlyNew) {
            choice.filter(showsOnlyNew = false)
        }
        FilterOption(R.string.filter_new, isOn = choice.showsOnlyNew) {
            choice.filter(showsOnlyNew = true)
        }
    }

@Composable
private fun FilterOption(@StringRes label: Int, isOn: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = isOn,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = scheme.primaryContainer,
                selectedLabelColor = scheme.onPrimaryContainer,
            ),
    )
}
