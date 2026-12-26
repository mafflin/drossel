package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoChoice
import app.drossel.PhotoItem
import app.drossel.R
import app.drossel.Step
import app.drossel.ids

@Composable
fun SelectingTopBar(
    browse: Browse,
    choice: PhotoChoice,
    shown: List<PhotoItem>,
    selectedCount: Int,
) =
    TopBar(
        { Text(stringResource(R.string.selected_count, selectedCount)) },
        onBack = choice::stop,
        backIcon = R.drawable.ic_close,
        backLabel = R.string.stop_selecting,
        tinted = true,
    ) {
        if (isSideways() && browse.items.isNotEmpty()) {
            Filter(choice, Modifier.padding(horizontal = 8.dp), tinted = true)
        }
        TextButton(
            { choice.set(shown.ids(), true) },
            colors =
                ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
        ) {
            Text(stringResource(R.string.select_all))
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

/** [tinted] is for the top bar while selecting. */
@Composable
fun Filter(choice: PhotoChoice, modifier: Modifier, tinted: Boolean = false) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterOption(R.string.filter_all, isOn = !choice.onlyNew, tinted) { choice.filter(false) }
        FilterOption(R.string.filter_new, isOn = choice.onlyNew, tinted) { choice.filter(true) }
    }

@Composable
private fun FilterOption(
    @StringRes label: Int,
    isOn: Boolean,
    tinted: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val textColor = if (tinted) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    FilterChip(
        selected = isOn,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        colors =
            FilterChipDefaults.filterChipColors(
                labelColor = textColor,
                selectedContainerColor = if (tinted) scheme.primary else scheme.primaryContainer,
                selectedLabelColor = if (tinted) scheme.onPrimary else scheme.onPrimaryContainer,
            ),
        border =
            if (tinted) {
                FilterChipDefaults.filterChipBorder(true, isOn, borderColor = textColor)
            } else {
                FilterChipDefaults.filterChipBorder(true, isOn)
            },
    )
}
