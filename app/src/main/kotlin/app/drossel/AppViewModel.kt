package app.drossel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen

    /** Adds a camera, or edits the one given. */
    data class Details(val camera: SavedCamera?) : Screen

    data object Settings : Screen

    /** Everything on a camera's card. */
    data object Browse : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DrosselApp
    private var job: Job? = null
    private var leaving: Job? = null

    val cameras: StateFlow<List<SavedCamera>> = app.cameras.cameras
    val knowsMoving: StateFlow<Boolean> = app.cameras.knowsMoving

    val folder: StateFlow<SaveFolder> = app.folders.folder

    /** While this isn't null, it covers [screen]. */
    val fetch: StateFlow<Fetch?> = app.pickedPhotos.state

    val browse: StateFlow<Browse?> = app.browsePhotos.state
    val thumbnails = Thumbnails(app.browsePhotos::thumbnail)

    /** What's selected in [browse]. */
    var choice = PhotoChoice()
        private set

    private val _screen = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    fun open(screen: Screen) {
        _screen.value = screen
    }

    private val isBusy get() = job?.isActive == true || leaving?.isActive == true

    fun getPicked(camera: SavedCamera) {
        if (isBusy) return
        job = viewModelScope.launch {
            app.browsePhotos.close()
            app.pickedPhotos.fetch(camera)
            if (fetch.value?.step == Step.DONE) app.cameras.markUsed(camera.ssid)
        }
    }

    /** Lists everything on the camera's card, or goes back to the list if it's still open. */
    fun browseAll(camera: SavedCamera) {
        if (isBusy) return
        if (app.browsePhotos.isOpen(camera)) return open(Screen.Browse)
        job = viewModelScope.launch {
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
        if (!isBusy) job = viewModelScope.launch { app.browsePhotos.transfer() }
    }

    /** Tries again after a problem while browsing, and connects again if needed. */
    fun retryBrowse() {
        val camera = browse.value?.camera ?: return
        if (isBusy) return
        job = viewModelScope.launch {
            if (app.browsePhotos.isOpen(camera)) app.browsePhotos.retryFailed() else app.browsePhotos.open(camera)
            if (browse.value?.problem == null) app.browsePhotos.transfer()
        }
    }

    /** Stops saving and goes back to the photos, or to the start if the camera is gone. */
    fun cancelTransfer() {
        val camera = browse.value?.camera ?: return
        if (leaving?.isActive == true) return
        leaving = viewModelScope.launch {
            job?.cancelAndJoin()
            // A finished transfer can be dismissed even if the camera has gone since.
            val finished = browse.value?.let { it.step == Step.DONE && it.problem == null && it.count(PhotoStatus.WAITING) == 0 }
            if (finished == true || app.browsePhotos.isOpen(camera)) {
                app.browsePhotos.cancelTransfer()
            } else {
                app.browsePhotos.close()
                _screen.value = Screen.Home
            }
        }
    }

    /** Closes Send to Smartphone on the camera. */
    fun finishOnCamera() {
        if (leaving?.isActive == true) return
        leaving = viewModelScope.launch {
            job?.cancelAndJoin()
            app.browsePhotos.finish()
            _screen.value = Screen.Home
        }
    }

    /** Stops whatever is running and leaves the camera's Wi-Fi. Saved photos stay. */
    fun leaveCamera(next: Screen = Screen.Home) {
        if (leaving?.isActive == true) return
        leaving = viewModelScope.launch {
            job?.cancelAndJoin()
            app.pickedPhotos.close()
            app.browsePhotos.close()
            _screen.value = next
        }
    }

    fun saveCamera(old: SavedCamera?, ssid: String, password: String) {
        val place = cameras.value.indexOfFirst { it.ssid == old?.ssid }
        if (old != null && old.ssid != ssid) app.cameras.forget(old.ssid)
        app.cameras.save(SavedCamera(ssid, password, old?.lastUsed))
        if (place >= 0) app.cameras.move(ssid, place)
        _screen.value = Screen.Home
    }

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
        app.pickedPhotos.close()
        app.browsePhotos.close()
    }
}
