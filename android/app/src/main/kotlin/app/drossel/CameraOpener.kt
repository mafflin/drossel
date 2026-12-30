package app.drossel

import drossel.camera.CameraMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Opens the screen that fits what's open on a camera. Outlives the screen, because the user may
 * close and reopen the app while it's still connecting.
 */
class CameraOpener(
    private val work: CameraWork,
    private val connector: CameraConnector,
    private val pickedPhotos: PickedPhotos,
    private val browsePhotos: BrowsePhotos,
    private val remoteControl: RemoteControl,
    private val cameras: CameraStore,
) {
    private val _screen = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    var choice = PhotoChoice()
        private set

    /**
     * For an app that was just opened. Shows what's still running from before, or otherwise
     * [lastScreen].
     */
    fun startOver(lastScreen: Screen) {
        choice = PhotoChoice()
        _screen.value =
            when {
                // A transfer may have gone on after the app was closed.
                browsePhotos.state.value?.transfer != null -> Screen.Browse
                // Android may open the app again before it closes the old screen.
                remoteControl.state.value != null -> Screen.Remote
                else -> lastScreen
            }
    }

    fun show(screen: Screen) {
        _screen.value = screen
    }

    /** Does what fits what's open on the camera, or goes back to its photos. */
    fun connect(camera: SavedCamera) {
        if (work.isBusy) return
        if (browsePhotos.isOpen(camera)) return show(Screen.Browse)
        // It may turn out to be a transfer, which Android only lets a visible app start.
        work.transfer {
            close()
            val found = connector.connect(camera) ?: return@transfer
            openFound(camera, found)
        }
    }

    fun retryPicked() {
        val stopped = pickedPhotos.state.value ?: return
        if (!stopped.canContinue) return connect(stopped.camera)
        work.transfer { fetchPicked(stopped.camera) }
    }

    /** For when nothing useful is picked on the camera. */
    fun browseAll(camera: SavedCamera) {
        work.start {
            close()
            listPhotos(camera)
        }
    }

    fun retryBrowse() {
        val stopped = browsePhotos.state.value ?: return
        when {
            stopped.transfer != null -> transferChosen()
            stopped.isConnected -> work.start { continueBrowse() }
            else -> connect(stopped.camera)
        }
    }

    /** Saves the photos that are waiting. Connects again if needed. */
    fun transferChosen() = work.transfer { continueBrowse() }

    /** Cancel the current work first. */
    fun close() {
        connector.close()
        pickedPhotos.close()
        browsePhotos.close()
        remoteControl.close()
    }

    private suspend fun openFound(camera: SavedCamera, found: FoundCamera) {
        val needsUser = found.mode != CameraMode.PICK
        if (needsUser) work.endTransfer()
        if (needsUser && !work.hasUser) return close()

        connector.handOver()
        when (found.mode) {
            CameraMode.PICK -> fetchPicked(camera, found.link)
            CameraMode.BROWSE -> listPhotos(camera, found.link)
            CameraMode.REMOTE -> openRemote(camera, found.link)
        }
    }

    private suspend fun fetchPicked(camera: SavedCamera, link: CameraLink? = null) {
        pickedPhotos.fetch(camera, link)
        if (pickedPhotos.state.value?.step == Step.DONE) cameras.markUsed(camera.ssid)
    }

    private suspend fun listPhotos(camera: SavedCamera, link: CameraLink? = null) {
        choice = PhotoChoice()
        show(Screen.Browse)
        browsePhotos.open(camera, link)
        if (browsePhotos.state.value?.step == Step.DONE) cameras.markUsed(camera.ssid)
    }

    private suspend fun openRemote(camera: SavedCamera, link: CameraLink) {
        show(Screen.Remote)
        remoteControl.open(camera, link) { cameras.markUsed(camera.ssid) }
    }

    private suspend fun continueBrowse() {
        val camera = browsePhotos.state.value?.camera ?: return
        if (browsePhotos.isOpen(camera)) {
            browsePhotos.retryFailed()
        } else {
            browsePhotos.open(camera)
        }
        if (browsePhotos.state.value?.problem == null) browsePhotos.transfer()
    }
}
