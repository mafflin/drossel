package app.drossel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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

class AppViewModel(
    private val stores: AppStores,
    private val tasks: CameraTasks,
    private val work: CameraWork,
    private val opener: CameraOpener,
    savedScreen: SavedScreen,
) : ViewModel() {
    val cameras: StateFlow<List<SavedCamera>> = stores.cameras.cameras
    val knowsMoving: StateFlow<Boolean> = stores.cameras.knowsMoving

    val folder: StateFlow<SaveFolder> = stores.folders.folder

    /** Covers [screen] unless it's null. */
    val connection: StateFlow<Connection?> = tasks.connector.state

    /** Covers [screen] unless it's null. */
    val fetch: StateFlow<Fetch?> = tasks.pickedPhotos.state

    val browse: StateFlow<Browse?> = tasks.browsePhotos.state
    val remote: StateFlow<Remote?> = tasks.remoteControl.state

    val livePicture: StateFlow<ByteArray?> = tasks.remoteControl.picture

    val thumbnails = Thumbnails(tasks.browsePhotos::loadThumbnail)

    val screen: StateFlow<Screen> = opener.screen
    val choice: PhotoChoice
        get() = opener.choice

    private val _isAskedToStop = MutableStateFlow(false)

    /** The user tapped Cancel in the notification. */
    val isAskedToStop: StateFlow<Boolean> = _isAskedToStop.asStateFlow()

    /** The question about notifications comes only once. */
    val wasAskedToNotify: Boolean
        get() = stores.notificationQuestion.wasAsked

    init {
        opener.startOver(savedScreen.find(cameras.value))
        savedScreen.keep { screen.value }
        work.open()
    }

    fun open(screen: Screen) = opener.show(screen)

    fun askToStop() {
        _isAskedToStop.value = true
    }

    fun onStopQuestionShown() {
        _isAskedToStop.value = false
    }

    fun onAskedToNotify() = stores.notificationQuestion.setAsked()

    fun connect(camera: SavedCamera) = opener.connect(camera)

    fun retryPicked() = opener.retryPicked()

    fun browseAll(camera: SavedCamera) = opener.browseAll(camera)

    fun retryBrowse() = opener.retryBrowse()

    fun save(ids: Set<String>) {
        tasks.browsePhotos.add(ids)
        opener.transferChosen()
    }

    fun setWatched(isWatched: Boolean) = tasks.remoteControl.setWatched(isWatched)

    fun takePhoto() = tasks.remoteControl.takePhoto()

    fun startBurst() = tasks.remoteControl.startBurst()

    fun stopBurst() = tasks.remoteControl.stopBurst()

    fun explainMissingPreview() = tasks.remoteControl.explainMissingPreview()

    fun switchVideoMode() = tasks.remoteControl.switchVideoMode()

    fun startOrStopVideo() = tasks.remoteControl.startOrStopVideo()

    fun stopVideoAndLeave() = tasks.remoteControl.stopVideo { leaveCamera() }

    fun holdFocus() = tasks.remoteControl.holdFocus()

    fun releaseFocus() = tasks.remoteControl.releaseFocus()

    fun changeSetting(change: SettingChange) = tasks.remoteControl.set(change)

    fun setNextTimer() = tasks.remoteControl.setNextTimer()

    fun loadWhiteBalances() = tasks.remoteControl.loadWhiteBalances()

    /** Goes back to the photos, or home if the camera is gone. */
    fun cancelTransfer() {
        val camera = browse.value?.camera ?: return
        work.stop {
            // A finished transfer can be dismissed even if the camera is gone.
            if (browse.value?.hasFinished == true || tasks.browsePhotos.isOpen(camera)) {
                tasks.browsePhotos.cancelTransfer()
            } else {
                tasks.browsePhotos.close()
                opener.show(Screen.Home)
            }
        }
    }

    /** Goes home first, because the camera may take a while to answer. */
    fun finishOnCamera() {
        opener.show(Screen.Home)
        work.stop { tasks.browsePhotos.finish() }
    }

    /** Stops whatever is running. Saved photos stay. */
    fun leaveCamera(next: Screen = Screen.Home) {
        work.stop {
            opener.close()
            opener.show(next)
        }
    }

    /** [replaced] is null for a new camera. */
    fun saveCamera(replaced: SavedCamera?, ssid: String, password: String) {
        val place = cameras.value.indexOfFirst { camera -> camera.ssid == replaced?.ssid }
        // [replaced] may have an outdated name or color.
        val stored = cameras.value.find { camera -> camera.ssid == (replaced?.ssid ?: ssid) }
        val color = stored?.color ?: CameraColor.next(cameras.value)
        if (replaced != null && replaced.ssid != ssid) stores.cameras.forget(replaced.ssid)
        stores.cameras.save(
            SavedCamera(
                ssid = ssid,
                password = password,
                lastUsed = stored?.lastUsed,
                customName = stored?.customName,
                color = color,
            )
        )
        if (place >= 0) stores.cameras.move(ssid, place)
        opener.show(Screen.Home)
    }

    /** An empty [name] brings back the default one. */
    fun renameCamera(ssid: String, name: String) {
        stores.cameras.rename(ssid, name)
        tasks.browsePhotos.rename(ssid, name)
    }

    fun setCameraColor(ssid: String, color: CameraColor) = stores.cameras.setColor(ssid, color)

    fun moveCamera(ssid: String, index: Int) {
        stores.cameras.move(ssid, index)
        stores.cameras.setKnowsMoving()
    }

    fun dismissMoveTip() = stores.cameras.setKnowsMoving()

    fun forget(camera: SavedCamera) {
        if (browse.value?.camera?.ssid == camera.ssid) tasks.browsePhotos.close()
        stores.cameras.forget(camera.ssid)
    }

    /** Returns false if photos can't be saved there. */
    fun chooseFolder(uri: Uri): Boolean = stores.folders.choose(uri)

    fun useDefaultFolder() = stores.folders.useDefault()

    override fun onCleared() {
        work.close(
            disconnect = {
                tasks.pickedPhotos.disconnect()
                tasks.browsePhotos.disconnect()
            },
            forget = opener::close,
        )
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "Needs the app" } as DrosselApp
                app.newViewModel(SavedScreen(createSavedStateHandle()))
            }
        }
    }
}
