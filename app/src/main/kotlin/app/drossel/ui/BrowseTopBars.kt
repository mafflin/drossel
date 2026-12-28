package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
        isTinted = true,
    ) {
        if (isSideways() && browse.items.isNotEmpty()) {
            Filter(choice, Modifier.padding(horizontal = 8.dp), isTinted = true)
        }
        TextButton(
            { choice.set(shown.ids(), areSelected = true) },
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

/** [isTinted] is for the top bar while selecting. */
@Composable
fun Filter(choice: PhotoChoice, modifier: Modifier, isTinted: Boolean = false) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterOption(R.string.filter_all, isOn = !choice.showsOnlyNew, isTinted) {
            choice.filter(showsOnlyNew = false)
        }
        FilterOption(R.string.filter_new, isOn = choice.showsOnlyNew, isTinted) {
            choice.filter(showsOnlyNew = true)
        }
    }

@Composable
private fun FilterOption(
    @StringRes label: Int,
    isOn: Boolean,
    isTinted: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val textColor = if (isTinted) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    FilterChip(
        selected = isOn,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        colors =
            FilterChipDefaults.filterChipColors(
                labelColor = textColor,
                selectedContainerColor = if (isTinted) scheme.primary else scheme.primaryContainer,
                selectedLabelColor = if (isTinted) scheme.onPrimary else scheme.onPrimaryContainer,
            ),
        border =
            if (isTinted) {
                FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isOn,
                    borderColor = textColor,
                )
            } else {
                FilterChipDefaults.filterChipBorder(enabled = true, selected = isOn)
            },
    )
}
