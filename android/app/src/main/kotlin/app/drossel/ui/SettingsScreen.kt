package app.drossel.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.SaveFolder

private const val PRIVACY_POLICY = "https://mafflin.github.io/drossel/privacy.html"

private val ROW_MIN_HEIGHT = 72.dp
private val ROW_CORNER = 4.dp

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

    val openPicker = {
        problem = null
        if (!picker.tryToOpen()) problem = FolderProblem.NO_PICKER
    }
    val useDefault = {
        problem = null
        onUseDefault()
    }

    val scroll = rememberScrollState()
    val width = if (isSideways()) Centered else Modifier
    Scaffold(
        topBar = {
            val title = stringResource(R.string.settings)
            TopBar(title, onBack, isScrolled = scroll.canScrollBackward)
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(
            Modifier.fillMaxSize()
                .padding(insets)
                .verticalScroll(scroll)
                .padding(16.dp)
                .then(width),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FolderSettings(folder, openPicker, useDefault)
            problem?.let { folderProblem -> ProblemText(stringResource(folderProblem.message)) }
            FolderNote()
            PrivacyPolicy()
        }
    }
}

@Composable
private fun FolderNote() =
    Text(
        stringResource(R.string.folder_note),
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/** Returns false if the phone has no picker. */
private fun ManagedActivityResultLauncher<Uri?, Uri?>.tryToOpen(): Boolean =
    try {
        launch(null)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

@Composable
private fun FolderSettings(
    folder: SaveFolder,
    onOpenPicker: () -> Unit,
    onUseDefault: () -> Unit,
) = Group {
    SettingRow(
        R.drawable.ic_folder,
        stringResource(R.string.save_to),
        details = listOf(folder.name(LocalResources.current), folder.path),
        onClick = onOpenPicker,
    )
    if (folder != SaveFolder.Default) {
        SettingRow(
            R.drawable.ic_undo,
            stringResource(R.string.use_default),
            details = listOf(SaveFolder.Default.relativePath),
            onClick = onUseDefault,
        )
    }
}

@Composable
private fun PrivacyPolicy() {
    val browser = LocalUriHandler.current
    var isBrowserMissing by rememberSaveable { mutableStateOf(false) }
    Group {
        SettingRow(
            R.drawable.ic_shield,
            stringResource(R.string.privacy_policy),
            opensElsewhere = true,
        ) {
            isBrowserMissing =
                try {
                    browser.openUri(PRIVACY_POLICY)
                    false
                } catch (_: IllegalArgumentException) {
                    true // How Compose reports that no app can open it.
                }
        }
    }
    if (isBrowserMissing) ProblemText(stringResource(R.string.no_browser, PRIVACY_POLICY))
}

@Composable
private fun ProblemText(text: String) =
    Text(
        text,
        Modifier.padding(horizontal = 16.dp).announced(),
        color = MaterialTheme.colorScheme.error,
    )

/** Looks like one card that's cut into slices. */
@Composable
private fun Group(rows: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().clip(CardShape),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = rows,
    )

/** [opensElsewhere] is for rows that lead out of the app. */
@Composable
private fun SettingRow(
    @DrawableRes icon: Int,
    title: String,
    details: List<String> = emptyList(),
    opensElsewhere: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(ROW_CORNER))
            .background(colors.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = ROW_MIN_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            for (detail in details) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (opensElsewhere) {
            Icon(
                painterResource(R.drawable.ic_open),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
            )
        }
    }
}
