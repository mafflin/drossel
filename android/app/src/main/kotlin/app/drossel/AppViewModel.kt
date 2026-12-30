package app.drossel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface Screen {
    data object Home : Screen

    /** Null adds a camera. */
    data class Details(val camera: SavedCamera?) : Screen

    data object Settings : Screen

    data object Browse : Screen

    data object Remote : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DrosselApp
    private val work = app.work
    private val opener = app.opener
    private val preferences = application.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    val cameras: StateFlow<List<SavedCamera>> = app.cameras.cameras
    val knowsMoving: StateFlow<Boolean> = app.cameras.knowsMoving

    val folder: StateFlow<SaveFolder> = app.folders.folder

    /** Covers [screen] unless it's null. */
    val connection: StateFlow<Connection?> = app.connector.state

    /** Covers [screen] unless it's null. */
    val fetch: StateFlow<Fetch?> = app.pickedPhotos.state

    val browse: StateFlow<Browse?> = app.browsePhotos.state
    val remote: StateFlow<Remote?> = app.remoteControl.state

    val livePicture: StateFlow<ByteArray?> = app.remoteControl.picture

    val thumbnails = Thumbnails(app.browsePhotos::loadThumbnail)

    val screen: StateFlow<Screen> = opener.screen
    val choice: PhotoChoice
        get() = opener.choice

    private val _isAskedToStop = MutableStateFlow(false)

    /** The user tapped Cancel in the notification. */
    val isAskedToStop: StateFlow<Boolean> = _isAskedToStop.asStateFlow()

    init {
        opener.startOver()
        work.open()
    }

    fun open(screen: Screen) = opener.show(screen)

    fun askToStop() {
        _isAskedToStop.value = true
    }

    fun onStopQuestionShown() {
        _isAskedToStop.value = false
    }

    /** True only once. */
    fun shouldAskToNotify(): Boolean {
        if (preferences.getBoolean(ASKED_TO_NOTIFY, false)) return false
        preferences.edit { putBoolean(ASKED_TO_NOTIFY, true) }
        return true
    }

    fun connect(camera: SavedCamera) = opener.connect(camera)

    fun retryPicked() = opener.retryPicked()

    fun browseAll(camera: SavedCamera) = opener.browseAll(camera)

    fun retryBrowse() = opener.retryBrowse()

    fun save(ids: Set<String>) {
        app.browsePhotos.add(ids)
        opener.transferChosen()
    }

    fun setWatched(isWatched: Boolean) = app.remoteControl.setWatched(isWatched)

    fun takePhoto() = app.remoteControl.takePhoto()

    fun startBurst() = app.remoteControl.startBurst()

    fun stopBurst() = app.remoteControl.stopBurst()

    fun switchVideoMode() = app.remoteControl.switchVideoMode()

    fun startOrStopVideo() = app.remoteControl.startOrStopVideo()

    fun stopVideoAndLeave() = app.remoteControl.stopVideo { leaveCamera() }

    fun holdFocus() = app.remoteControl.holdFocus()

    fun releaseFocus() = app.remoteControl.releaseFocus()

    fun changeSetting(change: SettingChange) = app.remoteControl.set(change)

    fun setNextTimer() = app.remoteControl.setNextTimer()

    fun loadWhiteBalances() = app.remoteControl.loadWhiteBalances()

    /** Goes back to the photos, or home if the camera is gone. */
    fun cancelTransfer() {
        val camera = browse.value?.camera ?: return
        work.stop {
            // A finished transfer can be dismissed even if the camera is gone.
            if (browse.value?.hasFinished == true || app.browsePhotos.isOpen(camera)) {
                app.browsePhotos.cancelTransfer()
            } else {
                app.browsePhotos.close()
                opener.show(Screen.Home)
            }
        }
    }

    /** Goes home first, because the camera may take a while to answer. */
    fun finishOnCamera() {
        opener.show(Screen.Home)
        work.stop { app.browsePhotos.finish() }
    }

    /** Stops whatever is running. Saved photos stay. */
    fun leaveCamera(next: Screen = Screen.Home) = work.stop {
        opener.close()
        opener.show(next)
    }

    fun saveCamera(old: SavedCamera?, ssid: String, password: String) {
        val place = cameras.value.indexOfFirst { camera -> camera.ssid == old?.ssid }
        // [old] may have an outdated name or color.
        val stored = cameras.value.find { camera -> camera.ssid == (old?.ssid ?: ssid) }
        val color = stored?.color ?: CameraColor.next(cameras.value)
        if (old != null && old.ssid != ssid) app.cameras.forget(old.ssid)
        app.cameras.save(
            SavedCamera(
                ssid = ssid,
                password = password,
                lastUsed = stored?.lastUsed,
                customName = stored?.customName,
                color = color,
            )
        )
        if (place >= 0) app.cameras.move(ssid, place)
        opener.show(Screen.Home)
    }

    /** An empty [name] brings back the default one. */
    fun renameCamera(ssid: String, name: String) {
        app.cameras.rename(ssid, name)
        app.browsePhotos.rename(ssid, name)
    }

    fun setCameraColor(ssid: String, color: CameraColor) = app.cameras.setColor(ssid, color)

    fun moveCamera(ssid: String, index: Int) {
        app.cameras.move(ssid, index)
        app.cameras.setKnowsMoving()
    }

    fun dismissMoveTip() = app.cameras.setKnowsMoving()

    fun forget(camera: SavedCamera) {
        if (browse.value?.camera?.ssid == camera.ssid) app.browsePhotos.close()
        app.cameras.forget(camera.ssid)
    }

    /** Returns false if photos can't be saved there. */
    fun chooseFolder(uri: Uri): Boolean = app.folders.choose(uri)

    fun useDefaultFolder() = app.folders.useDefault()

    override fun onCleared() {
        work.close(
            disconnect = {
                app.pickedPhotos.disconnect()
                app.browsePhotos.disconnect()
            },
            forget = opener::close,
        )
    }

    private companion object {
        const val PREFERENCES = "notifications"
        const val ASKED_TO_NOTIFY = "asked_to_notify"
    }
}
