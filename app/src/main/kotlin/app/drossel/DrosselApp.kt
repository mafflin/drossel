package app.drossel

import android.app.Application
import android.net.ConnectivityManager

open class DrosselApp : Application() {
    val cameras by lazy { CameraStore(this) }
    val folders by lazy { FolderStore(this) }
    private val wifi by lazy { AndroidCameraWifi(getSystemService(ConnectivityManager::class.java)) }
    private val library by lazy { PhoneLibrary(this, folders) }
    open val pickedPhotos by lazy { PickedPhotos(wifi, library) }
    open val browsePhotos by lazy { BrowsePhotos(wifi, library) }
}
