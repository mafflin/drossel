package app.drossel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.drossel.R

private val APP_ICON_SIZE = 36.dp
private val APP_ICON_LAYER_SIZE = 54.dp
private val APP_NAME_SIZE = 26.sp

private val ADD_FIRST_HEIGHT = 48.dp

/** The font only has the letters of the app's name. Its license is in `assets/licenses`. */
private val NameStyle =
    TextStyle(fontFamily = FontFamily(Font(R.font.chewy)), fontSize = APP_NAME_SIZE)

@Composable
fun AppMark() =
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(APP_ICON_SIZE).clip(CircleShape), contentAlignment = Alignment.Center) {
            // Like launchers, only show the middle two thirds of these layers.
            for (layer in
                listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
                Image(
                    painterResource(layer),
                    contentDescription = null,
                    Modifier.requiredSize(APP_ICON_LAYER_SIZE),
                )
            }
        }
        Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = NameStyle)
    }

/** Its text is only there when it [isWide], and not for screen readers. */
@Composable
fun AddButton(onAdd: () -> Unit, isWide: Boolean) =
    ExtendedFloatingActionButton(
        text = { Text(stringResource(R.string.add_camera)) },
        icon = { Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.add_camera)) },
        onClick = onAdd,
        expanded = isWide,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
    )

@Composable
fun FirstCamera(onAdd: () -> Unit) =
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.add_first_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.add_first_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onAdd, Modifier.heightIn(min = ADD_FIRST_HEIGHT)) {
            Icon(painterResource(R.drawable.ic_plus), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.add_camera))
        }
    }

@Composable
fun MoveTip(onDismiss: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.move_tip),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onDismiss) { Text(stringResource(R.string.got_it)) }
    }
