package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.drossel.CameraModel
import app.drossel.R
import app.drossel.SavedCamera

/** Explains sending photos and the remote control, for the [cameras] the user has. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(cameras: List<SavedCamera>, onDismiss: () -> Unit) = ModalBottomSheet(onDismiss) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
        HelpTitle(R.string.help_title)
        Spacer(Modifier.height(8.dp))
        CameraSteps(cameras.singleOrNull()?.model, mode = null)
        Spacer(Modifier.height(24.dp))
        HelpTitle(R.string.remote_control)
        Spacer(Modifier.height(8.dp))
        RemoteHelp(cameras)
    }
}

@Composable
private fun HelpTitle(@StringRes text: Int) =
    Text(stringResource(text), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)

/** What to choose on the camera: picking photos there, or here, or its remote control. */
enum class CameraMode { PICK, BROWSE, REMOTE }

/**
 * What to do on the camera for one [mode], or explaining both ways to send photos. Menu names are only
 * known for our own two cameras.
 */
@Composable
fun CameraSteps(model: CameraModel?, mode: CameraMode?) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (mode == CameraMode.REMOTE) {
        val steps = when (model?.code) {
            "ILCE-5100" -> listOf(R.string.remote_a5100_1, R.string.remote_a5100_2, R.string.remote_a5100_3)
            "ILCE-6400" -> listOf(R.string.remote_a6400_1, R.string.remote_a6400_2, R.string.remote_a6400_3)
            else -> listOf(R.string.remote_other_1, R.string.remote_other_2)
        }
        for (step in steps) Text(stringResource(step))
        return@Column
    }
    val menu = when (model?.code) {
        "ILCE-5100" -> R.string.help_menu_a5100
        "ILCE-6400" -> R.string.help_menu_a6400
        else -> R.string.help_menu_other
    }
    Text(stringResource(menu))
    Text(stringResource(R.string.help_send))
    when (mode) {
        CameraMode.PICK -> Text(stringResource(R.string.help_pick))
        CameraMode.BROWSE -> Text(stringResource(R.string.help_browse))
        else -> {
            Text(stringResource(R.string.help_choose))
            HelpCard(
                R.string.help_this_device,
                AnnotatedString(stringResource(R.string.help_this_device_text)),
            )
            HelpCard(
                R.string.help_smartphone,
                textWithIcon(R.string.help_smartphone_text, R.string.browse_all),
                inlineIcon(R.drawable.ic_grid),
            )
        }
    }
}

/** How to get each of these [cameras] into its remote control mode. */
@Composable
private fun RemoteHelp(cameras: List<SavedCamera>) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
        textWithIcon(R.string.help_remote, R.string.remote_control),
        inlineContent = inlineIcon(R.drawable.ic_remote),
    )
    for (camera in cameras.distinctBy { it.model }) {
        val path = when (camera.model.code) {
            "ILCE-5100" -> R.string.help_remote_a5100
            "ILCE-6400" -> R.string.help_remote_a6400
            else -> R.string.help_remote_other
        }
        val text = stringResource(path)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(camera.defaultName) }
                append(": $text")
            },
        )
    }
}

/** [text] with an icon in place of its `%1$s`. Screen readers say [label] instead of the icon. */
@Composable
private fun textWithIcon(@StringRes text: Int, @StringRes label: Int): AnnotatedString {
    val (before, after) = stringResource(text).split("%1\$s")
    val name = stringResource(label)
    return buildAnnotatedString {
        append(before)
        appendInlineContent(INLINE_ICON, name)
        append(after)
    }
}

private const val INLINE_ICON = "icon"

private fun inlineIcon(@DrawableRes icon: Int) = mapOf(
    INLINE_ICON to InlineTextContent(Placeholder(20.sp, 20.sp, PlaceholderVerticalAlign.TextCenter)) {
        Icon(painterResource(icon), contentDescription = null, Modifier.fillMaxSize())
    },
)

@Composable
private fun HelpCard(
    @StringRes title: Int,
    text: AnnotatedString,
    icons: Map<String, InlineTextContent> = emptyMap(),
) = Card(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHighest),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        Text(text, inlineContent = icons)
    }
}
