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
        val isDebuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (isDebuggable) Log.i(LOG_TAG, message)
    }
    protected open val wifi: CameraWifi by lazy {
        AndroidCameraWifi(getSystemService(ConnectivityManager::class.java), log)
    }
    protected open val library: PhotoLibrary by lazy { PhoneLibrary(this, folders) }
    val connector by lazy { CameraConnector(wifi) }
    val pickedPhotos by lazy { PickedPhotos(wifi, library) }
    val browsePhotos by lazy { BrowsePhotos(wifi, library) }
    open val remoteControl by lazy {
        RemoteControl(
            speedUp = { lowLatency(getSystemService(WifiManager::class.java)) },
            isBluetoothOn = ::isBluetoothOn,
            log = log,
            clock = SleeplessClock,
        )
    }

    val work by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        CameraWork(scope, onTransfer = { TransferService.start(this) })
    }
    val opener by lazy {
        CameraOpener(work, connector, pickedPhotos, browsePhotos, remoteControl, cameras)
    }

    /** Can exceed 1, because a new screen may start before the old one stops. */
    private var visibleScreens = 0
    val isVisible
        get() = visibleScreens > 0

    fun newViewModel(savedScreen: SavedScreen): AppViewModel {
        val stores = AppStores(cameras, folders, NotificationQuestion(this))
        val tasks = CameraTasks(connector, pickedPhotos, browsePhotos, remoteControl)
        return AppViewModel(stores, tasks, work, opener, savedScreen)
    }

    /** Needs no permission, unlike asking for connected devices. */
    protected fun isBluetoothOn(): Boolean =
        Settings.Global.getInt(contentResolver, Settings.Global.BLUETOOTH_ON, 0) != 0

    fun onScreenStart() {
        visibleScreens++
    }

    fun onScreenStop() {
        visibleScreens--
    }

    private companion object {
        const val LOG_TAG = "Drossel"
    }
}
