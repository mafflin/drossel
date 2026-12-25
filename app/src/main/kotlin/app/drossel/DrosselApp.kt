package app.drossel

import android.app.Application
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class DrosselApp : Application() {
    val cameras by lazy { CameraStore(this) }
    val folders by lazy { FolderStore(this) }

    /** Only in the debug app: `adb logcat -s Drossel` shows it. */
    private val log: (String) -> Unit = { message ->
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
            Log.i("Drossel", message)
    }
    protected open val wifi: CameraWifi by lazy {
        AndroidCameraWifi(getSystemService(ConnectivityManager::class.java), log)
    }
    protected open val library: PhotoLibrary by lazy { PhoneLibrary(this, folders) }
    val pickedPhotos by lazy { PickedPhotos(wifi, library) }
    val browsePhotos by lazy { BrowsePhotos(wifi, library) }
    open val remoteControl by lazy {
        RemoteControl(
            wifi,
            speedUp = { lowLatency(getSystemService(WifiManager::class.java)) },
            isBluetoothOn = ::isBluetoothOn,
            log = log,
        )
    }

    /** Needs no permission, unlike asking for connected devices. */
    protected fun isBluetoothOn(): Boolean =
        Settings.Global.getInt(contentResolver, Settings.Global.BLUETOOTH_ON, 0) != 0

    val work by lazy {
        CameraWork(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) {
            TransferService.start(this)
        }
    }

    /** Usually 0 or 1, but a new screen may start before the old one stops. */
    var visibleScreens = 0
    val isVisible
        get() = visibleScreens > 0
}
