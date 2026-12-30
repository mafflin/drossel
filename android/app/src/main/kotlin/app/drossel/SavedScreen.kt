package app.drossel

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle

/**
 * Remembers the open screen while Android ends the app in the background. Only for screens that
 * don't need a camera's connection, which is gone then.
 */
class SavedScreen(private val savedState: SavedStateHandle) {
    /** [findScreen] is called each time Android saves the app's state. */
    fun keep(findScreen: () -> Screen) {
        savedState.setSavedStateProvider(SCREEN) { describe(findScreen()) }
    }

    /** Home if there's nothing to go back to. */
    fun find(cameras: List<SavedCamera>): Screen {
        val description = savedState.get<Bundle>(SCREEN) ?: return Screen.Home
        val ssid = description.getString(SSID)
        return when (description.getString(NAME)) {
            SETTINGS -> Screen.Settings
            NEW_CAMERA -> Screen.Details(camera = null)
            else -> cameras.find { camera -> camera.ssid == ssid }?.let(Screen::Details)
        } ?: Screen.Home
    }

    /** Leaves out the password. */
    private fun describe(screen: Screen): Bundle {
        val description = Bundle()
        when (screen) {
            Screen.Settings -> description.putString(NAME, SETTINGS)
            is Screen.Details -> {
                description.putString(NAME, if (screen.camera == null) NEW_CAMERA else CAMERA)
                description.putString(SSID, screen.camera?.ssid)
            }
            Screen.Home,
            Screen.Browse,
            Screen.Remote -> Unit
        }
        return description
    }

    private companion object {
        const val SCREEN = "screen"

        const val NAME = "name"
        const val SETTINGS = "settings"
        const val NEW_CAMERA = "new_camera"
        const val CAMERA = "camera"

        const val SSID = "ssid"
    }
}
