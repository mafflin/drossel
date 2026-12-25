package app.drossel.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.SaveFolder

private const val PRIVACY_POLICY = "https://mafflin.github.io/drossel/privacy.html"

private enum class FolderProblem(@StringRes val message: Int) {
    REFUSED(R.string.folder_refused),
    NO_PICKER(R.string.folder_no_picker),
}

/** [onChoose] returns false if photos can't be saved in that folder. */
@Composable
fun SettingsScreen(
    folder: SaveFolder,
    onChoose: (Uri) -> Boolean,
    onUseDefault: () -> Unit,
    onBack: () -> Unit,
) {
    var problem by rememberSaveable { mutableStateOf<FolderProblem?>(null) }
    val picker =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            // Null if the user closed the picker.
            if (uri != null) problem = if (onChoose(uri)) null else FolderProblem.REFUSED
        }

    Scaffold(
        topBar = { TopBar(stringResource(R.string.settings), onBack) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(
            Modifier.fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .then(if (isSideways()) Centered else Modifier),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FolderCard(
                folder,
                onChange = {
                    problem = null
                    try {
                        picker.launch(null)
                    } catch (_: ActivityNotFoundException) {
                        problem = FolderProblem.NO_PICKER
                    }
                },
                onUseDefault = {
                    problem = null
                    onUseDefault()
                },
            )
            problem?.let {
                Text(
                    stringResource(it.message),
                    Modifier.announced(),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                stringResource(R.string.folder_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrivacyPolicy()
        }
    }
}

@Composable
private fun PrivacyPolicy() {
    val browser = LocalUriHandler.current
    var noBrowser by rememberSaveable { mutableStateOf(false) }
    TextButton({
        noBrowser =
            try {
                browser.openUri(PRIVACY_POLICY)
                false
            } catch (_: IllegalArgumentException) {
                true // How Compose reports that no app can open it.
            }
    }) {
        Text(stringResource(R.string.privacy_policy))
    }
    if (noBrowser) {
        Text(
            stringResource(R.string.no_browser, PRIVACY_POLICY),
            Modifier.announced(),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun FolderCard(folder: SaveFolder, onChange: () -> Unit, onUseDefault: () -> Unit) =
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(48.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            RoundedCornerShape(14.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.save_to),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        folder.name(LocalResources.current),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
            Text(
                folder.path,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onChange) { Text(stringResource(R.string.change_folder)) }
                if (folder != SaveFolder.Default) {
                    TextButton(onUseDefault) { Text(stringResource(R.string.use_default)) }
                }
            }
        }
    }
