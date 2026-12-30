package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.AppViewModel
import app.drossel.Browse
import app.drossel.Connection
import app.drossel.Fetch
import app.drossel.Remote
import app.drossel.SaveFolder
import app.drossel.Screen
import app.drossel.Step

/** Unlike [Screen], it stays the same while a camera sends news. */
enum class Place(val depth: Int) {
    HOME(0),
    SETTINGS(1),
    DETAILS(1),
    CONNECT(1),
    FETCH(1),
    BROWSE(1),
    REMOTE(1),
}

class RootState(
    val place: Place,
    val content: RootContent,
    /** Like [content], but also with what a screen that fades out still shows. */
    val shown: RootContent,
    val folder: SaveFolder,
    val isAskedToStop: Boolean,
)

/** What the screens are about. Null for those with nothing to show. */
class RootContent(
    val connection: Connection?,
    val fetch: Fetch?,
    val browse: Browse?,
    val remote: Remote?,
    val details: Screen.Details?,
) {
    val isSaving: Boolean
        get() {
            if (fetch != null) return fetch.isRunning && fetch.step == Step.SAVE
            return browse?.isSaving == true
        }

    fun filledFrom(last: RootContent): RootContent {
        return RootContent(
            connection = connection ?: last.connection,
            fetch = fetch ?: last.fetch,
            browse = browse ?: last.browse,
            remote = remote ?: last.remote,
            details = details ?: last.details,
        )
    }
}

@Composable
fun rememberRootState(model: AppViewModel): RootState {
    val screen by model.screen.collectAsStateWithLifecycle()
    val connection by model.connection.collectAsStateWithLifecycle()
    val fetch by model.fetch.collectAsStateWithLifecycle()
    val browse by model.browse.collectAsStateWithLifecycle()
    val remote by model.remote.collectAsStateWithLifecycle()
    val folder by model.folder.collectAsStateWithLifecycle()
    val isAskedToStop by model.isAskedToStop.collectAsStateWithLifecycle()

    val content = RootContent(connection, fetch, browse, remote, screen as? Screen.Details)
    return RootState(
        place = placeOf(screen, content),
        content = content,
        shown = keepLast(content),
        folder = folder,
        isAskedToStop = isAskedToStop,
    )
}

private fun placeOf(screen: Screen, content: RootContent) =
    when {
        content.connection != null -> Place.CONNECT
        content.fetch != null -> Place.FETCH
        screen is Screen.Browse && content.browse != null -> Place.BROWSE
        screen is Screen.Remote && content.remote != null -> Place.REMOTE
        screen is Screen.Details -> Place.DETAILS
        screen is Screen.Settings -> Place.SETTINGS
        else -> Place.HOME
    }

private class LastContent(var content: RootContent)

@Composable
private fun keepLast(content: RootContent): RootContent {
    val last = remember { LastContent(content) }
    last.content = content.filledFrom(last.content)
    return last.content
}
