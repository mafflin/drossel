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

    /** Adds a camera, or edits the one given. */
    data class Details(val camera: SavedCamera?) : Screen

    data object Settings : Screen

    /** Everything on a camera's card. */
    data object Browse : Screen

    /** The camera's live view and shutter. */
    data object Remote : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DrosselApp
    private val work = app.work
    private val preferences =
        application.getSharedPreferences("notifications", Context.MODE_PRIVATE)

    val cameras: StateFlow<List<SavedCamera>> = app.cameras.cameras
    val knowsMoving: StateFlow<Boolean> = app.cameras.knowsMoving

    val folder: StateFlow<SaveFolder> = app.folders.folder

    /** While this isn't null, it covers [screen]. */
    val fetch: StateFlow<Fetch?> = app.pickedPhotos.state

    val browse: StateFlow<Browse?> = app.browsePhotos.state
    val remote: StateFlow<Remote?> = app.remoteControl.state

    /** The newest picture of the live view, as a JPEG. */
    val livePicture: StateFlow<ByteArray?> = app.remoteControl.picture

    val thumbnails = Thumbnails(app.browsePhotos::thumbnail)

    /** What's selected in [browse]. */
    var choice = PhotoChoice()
        private set

    private val _screen =
        MutableStateFlow(
            when {
                // A transfer may have gone on after the app was closed.
                browse.value?.transfer != null -> Screen.Browse
                // Android may open the app again before it closes the old screen.
                remote.value != null -> Screen.Remote
                else -> Screen.Home
            }
        )
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    fun open(screen: Screen) {
        _screen.value = screen
    }

    private val _isAskedToStop = MutableStateFlow(false)

    /** The user tapped Cancel in the notification, so ask whether to stop. */
    val isAskedToStop: StateFlow<Boolean> = _isAskedToStop.asStateFlow()

    init {
        work.open()
    }

    fun askToStop() {
        _isAskedToStop.value = true
    }

    fun onStopQuestionShown() {
        _isAskedToStop.value = false
    }

    /** True only once, because the app works without notifications too. */
    fun shouldAskToNotify(): Boolean {
        if (preferences.getBoolean(ASKED_TO_NOTIFY, false)) return false
        preferences.edit { putBoolean(ASKED_TO_NOTIFY, true) }
        return true
    }

    fun getPicked(camera: SavedCamera) = work.transfer {
        app.browsePhotos.close()
        app.pickedPhotos.fetch(camera)
        if (fetch.value?.step == Step.DONE) app.cameras.markUsed(camera.ssid)
    }

    /** Lists everything on the camera's card, or goes back to the list if it's still open. */
    fun browseAll(camera: SavedCamera) {
        if (work.isBusy) return
        if (app.browsePhotos.isOpen(camera)) return open(Screen.Browse)
        work.start {
            app.pickedPhotos.close()
            app.browsePhotos.close()
            choice = PhotoChoice()
            _screen.value = Screen.Browse
            app.browsePhotos.open(camera)
            if (browse.value?.step == Step.DONE) app.cameras.markUsed(camera.ssid)
        }
    }

    /** Saves these photos after the ones already waiting. */
    fun save(ids: Set<String>) {
        app.browsePhotos.add(ids)
        work.transfer { continueBrowse() }
    }

    /** Tries again after a problem while browsing. */
    fun retryBrowse() {
        if (browse.value?.transfer != null) work.transfer { continueBrowse() }
        else work.start { continueBrowse() }
    }

    /** Connects again if needed: the camera may be gone, or was left when the app was closed. */
    private suspend fun continueBrowse() {
        val camera = browse.value?.camera ?: return
        if (app.browsePhotos.isOpen(camera)) app.browsePhotos.retryFailed()
        else app.browsePhotos.open(camera)
        if (browse.value?.problem == null) app.browsePhotos.transfer()
    }

    /** Opens the live view, or tries again after a problem. */
    fun openRemote(camera: SavedCamera) = work.start {
        // The camera can't be in both modes.
        app.pickedPhotos.close()
        app.browsePhotos.close()
        _screen.value = Screen.Remote
        app.remoteControl.open(camera) { app.cameras.markUsed(camera.ssid) }
    }

    fun setWatched(watched: Boolean) = app.remoteControl.setWatched(watched)

    fun takePhoto() = app.remoteControl.takePhoto()

    fun startBurst() = app.remoteControl.startBurst()

    fun stopBurst() = app.remoteControl.stopBurst()

    fun holdFocus() = app.remoteControl.holdFocus()

    fun releaseFocus() = app.remoteControl.releaseFocus()

    fun changeSetting(change: SettingChange) = app.remoteControl.set(change)

    fun loadWhiteBalances() = app.remoteControl.loadWhiteBalances()

    /** Stops saving and goes back to the photos, or to the start if the camera is gone. */
    fun cancelTransfer() {
        val camera = browse.value?.camera ?: return
        work.stop {
            // A finished transfer can be dismissed even if the camera has gone since.
            val finished =
                browse.value?.let {
                    it.step == Step.DONE && it.problem == null && it.count(PhotoStatus.WAITING) == 0
                }
            if (finished == true || app.browsePhotos.isOpen(camera)) {
                app.browsePhotos.cancelTransfer()
            } else {
                app.browsePhotos.close()
                _screen.value = Screen.Home
            }
        }
    }

    /**
     * Closes Send to Smartphone on the camera. Goes home first, because the camera may take a while
     * to answer.
     */
    fun finishOnCamera() {
        _screen.value = Screen.Home
        work.stop { app.browsePhotos.finish() }
    }

    /** Stops whatever is running and leaves the camera's Wi-Fi. Saved photos stay. */
    fun leaveCamera(next: Screen = Screen.Home) = work.stop {
        app.pickedPhotos.close()
        app.browsePhotos.close()
        app.remoteControl.close()
        _screen.value = next
    }

    fun saveCamera(old: SavedCamera?, ssid: String, password: String) {
        val place = cameras.value.indexOfFirst { it.ssid == old?.ssid }
        // Not [old], which may be from before the camera got another name or color.
        val known = cameras.value.find { it.ssid == (old?.ssid ?: ssid) }
        val color = known?.color ?: CameraColor.next(cameras.value)
        if (old != null && old.ssid != ssid) app.cameras.forget(old.ssid)
        app.cameras.save(SavedCamera(ssid, password, known?.lastUsed, known?.customName, color))
        if (place >= 0) app.cameras.move(ssid, place)
        _screen.value = Screen.Home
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

    override fun onCleared() =
        work.close(
            disconnect = {
                app.pickedPhotos.disconnect()
                app.browsePhotos.disconnect()
            },
            forget = {
                app.pickedPhotos.close()
                app.browsePhotos.close()
                app.remoteControl.close()
            },
        )

    private companion object {
        const val ASKED_TO_NOTIFY = "asked_to_notify"
    }
}
