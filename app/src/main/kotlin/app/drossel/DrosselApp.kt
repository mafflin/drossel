package app.drossel

import android.app.Application
import android.net.ConnectivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class DrosselApp : Application() {
    val cameras by lazy { CameraStore(this) }
    val folders by lazy { FolderStore(this) }
    private val wifi by lazy { AndroidCameraWifi(getSystemService(ConnectivityManager::class.java)) }
    private val library by lazy { PhoneLibrary(this, folders) }
    open val pickedPhotos by lazy { PickedPhotos(wifi, library) }
    open val browsePhotos by lazy { BrowsePhotos(wifi, library) }
    open val remoteControl by lazy { RemoteControl(wifi) }
    val work by lazy {
        CameraWork(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { TransferService.start(this) }
    }

    /** Usually 0 or 1, but a new screen may start before the old one stops. */
    var visibleScreens = 0
    val isVisible get() = visibleScreens > 0
}
