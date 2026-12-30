package app.drossel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drossel.R

private val CIRCLE_SIZE = 168.dp
private val CAMERA_SIZE = 128.dp
private val TITLE_SPACE = 24.dp

private val SIDEWAYS_CIRCLE_SIZE = 112.dp
private val SIDEWAYS_CAMERA_SIZE = 88.dp
private val SIDEWAYS_TITLE_SPACE = 12.dp

@Composable
fun FindCamera(
    isLooking: Boolean,
    hasFoundNothing: Boolean,
    scroll: ScrollState,
    onChoose: () -> Unit,
    onEnterManually: () -> Unit,
) {
    val isSideways = isSideways()
    val screen = Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)
    if (isSideways) {
        Row(
            screen,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FindIntro(isSideways, Modifier.weight(1f))
            FindButtons(isLooking, hasFoundNothing, onChoose, onEnterManually, Modifier.weight(1f))
        }
    } else {
        // The empty part centers the intro above the buttons.
        Column(screen.then(CENTERED), verticalArrangement = Arrangement.SpaceBetween) {
            Spacer(Modifier)
            FindIntro(isSideways, Modifier.fillMaxWidth())
            FindButtons(
                isLooking,
                hasFoundNothing,
                onChoose,
                onEnterManually,
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FindIntro(isSideways: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val circleSize = if (isSideways) SIDEWAYS_CIRCLE_SIZE else CIRCLE_SIZE
    val cameraSize = if (isSideways) SIDEWAYS_CAMERA_SIZE else CAMERA_SIZE
    val titleSpace = if (isSideways) SIDEWAYS_TITLE_SPACE else TITLE_SPACE
    Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(circleSize).background(colors.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.camera_a6400),
                contentDescription = null,
                Modifier.size(cameraSize),
            )
        }
        Text(
            stringResource(R.string.connect_title),
            Modifier.padding(top = titleSpace, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.connect_text),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FindButtons(
    isLooking: Boolean,
    hasFoundNothing: Boolean,
    onChoose: () -> Unit,
    onEnterManually: () -> Unit,
    modifier: Modifier,
) =
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasFoundNothing) {
            Text(
                stringResource(R.string.no_camera_found),
                Modifier.padding(bottom = 8.dp).announced(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        ChooseButton(isLooking, onChoose)
        TextButton(onEnterManually, Modifier.fillMaxWidth().mainButtonHeight()) {
            Text(
                stringResource(R.string.enter_manually),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }

@Composable
private fun ChooseButton(isLooking: Boolean, onChoose: () -> Unit) =
    Button(onChoose, Modifier.fillMaxWidth().mainButtonHeight(), enabled = !isLooking) {
        if (isLooking) ButtonSpinner()
        Text(
            stringResource(if (isLooking) R.string.looking else R.string.choose_camera),
            style = MaterialTheme.typography.titleMedium,
        )
    }
