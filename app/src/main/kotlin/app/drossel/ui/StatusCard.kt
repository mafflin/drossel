package app.drossel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.title

/** Whether a [StatusCard] has most of the screen's width. */
val LocalHasWideCards = staticCompositionLocalOf { true }

/** Sideways, the buttons are next to the text. [onClose] adds a button that closes the card. */
@Composable
fun StatusCard(
    title: String,
    isProblem: Boolean = false,
    onClose: (() -> Unit)? = null,
    buttons: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val background = if (isProblem) scheme.errorContainer else scheme.surfaceContainer
    val foreground = if (isProblem) scheme.onErrorContainer else scheme.onSurface
    Card(
        Modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(background, foreground),
    ) {
        if (isSideways() && LocalHasWideCards.current) {
            WideStatus(title, onClose, buttons, content)
        } else {
            NarrowStatus(title, onClose, buttons, content)
        }
    }
}

@Composable
private fun WideStatus(
    title: String,
    onClose: (() -> Unit)?,
    buttons: @Composable () -> Unit,
    content: @Composable () -> Unit,
) =
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        if (onClose != null) CloseButton(onClose)
    }

/** Keeps the title from running under the button. */
private val CLOSE_BUTTON_SPACE = 36.dp

@Composable
private fun NarrowStatus(
    title: String,
    onClose: (() -> Unit)?,
    buttons: @Composable () -> Unit,
    content: @Composable () -> Unit,
) =
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                if (onClose != null) Modifier.padding(end = CLOSE_BUTTON_SPACE) else Modifier,
                style = MaterialTheme.typography.titleLarge,
            )
            content()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        }
        if (onClose != null) CloseButton(onClose, Modifier.align(Alignment.TopEnd).padding(4.dp))
    }

@Composable
private fun CloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) =
    IconButton(onClose, modifier) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
    }
