package app.drossel

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import drossel.camera.CameraException
import drossel.camera.SonyCamera
import drossel.camera.SonyRemote
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient

/** Closing it returns the phone to its usual Wi-Fi. */
interface CameraLink : AutoCloseable {
    /** Its photos only work in Send to Smartphone mode. */
    val camera: SonyCamera

    /** Only connects in remote control mode. */
    val remote: SonyRemote
    val isUp: Boolean

    /** Not called on [close]. May use any thread. */
    fun onLost(action: () -> Unit) {}

    override fun close()
}

val PATIENCE = 10.seconds
val RETRY_DELAY = 1.seconds

/** Worth logging, in dBm. */
private const val SIGNAL_CHANGE = 10

/** Shown in Android's battery reports. */
private const val LOCK_NAME = "drossel:remote"

/** The camera may need a moment after the Wi-Fi is up. */
suspend fun <T> CameraLink.untilItAnswers(
    patience: Duration,
    retryDelay: Duration,
    ask: suspend () -> T,
): T {
    val start = TimeSource.Monotonic.markNow()
    while (true) {
        val problem =
            try {
                return ask()
            } catch (e: CameraException.Unreachable) {
                e
            }
        if (!isUp || start.elapsedNow() + retryDelay > patience) throw problem
        delay(retryDelay)
    }
}

fun interface CameraWifi {
    /**
     * Returns null if it didn't work. Android doesn't say whether the camera is off, the password
     * is wrong or the user cancelled.
     */
    suspend fun join(camera: SavedCamera): CameraLink?
}

/** Keeps Wi-Fi responsive while the app is visible. Without it, some phones stall for seconds. */
fun lowLatency(wifi: WifiManager): AutoCloseable {
    val lock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, LOCK_NAME)
    lock.acquire()
    return AutoCloseable { if (lock.isHeld) lock.release() }
}

class AndroidCameraWifi(
    private val connectivity: ConnectivityManager,
    private val log: (String) -> Unit = {},
) : CameraWifi {

    override suspend fun join(camera: SavedCamera): CameraLink? =
        suspendCancellableCoroutine { continuation ->
            val callback = JoinCallback(continuation)
            continuation.invokeOnCancellation { release(callback) }
            try {
                connectivity.requestNetwork(requestFor(camera), callback, TIMEOUT_MS)
            } catch (_: RuntimeException) {
                // For example with too many open requests.
                if (continuation.isActive) continuation.resume(null)
            }
        }

    private fun requestFor(camera: SavedCamera): NetworkRequest {
        val wifi =
            WifiNetworkSpecifier.Builder()
                .setSsid(camera.ssid)
                .setWpa2Passphrase(camera.password)
                .build()
        return NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(wifi)
            .build()
    }

    private inner class JoinCallback(
        private val continuation: CancellableContinuation<CameraLink?>
    ) : ConnectivityManager.NetworkCallback() {
        private var link: Link? = null
        private var loggedSignal: Int? = null

        override fun onAvailable(network: Network) {
            if (link != null || !continuation.isActive) return
            val newLink = Link(network, this)
            link = newLink
            continuation.resume(newLink)
        }

        override fun onUnavailable() {
            if (continuation.isActive) continuation.resume(null)
        }

        override fun onLost(network: Network) {
            link?.lost()
        }

        /** Logs the signal, but skips small changes. */
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val wifi = capabilities.transportInfo as? WifiInfo ?: return
            val lastSignal = loggedSignal
            if (lastSignal != null && abs(lastSignal - wifi.rssi) < SIGNAL_CHANGE) return
            loggedSignal = wifi.rssi
            log("Wi-Fi: ${wifi.rssi} dBm, ${wifi.linkSpeed} Mbps, ${wifi.frequency} MHz")
        }
    }

    private fun release(callback: ConnectivityManager.NetworkCallback) {
        try {
            connectivity.unregisterNetworkCallback(callback)
        } catch (_: IllegalArgumentException) {
            // Already released.
        }
    }

    private inner class Link(
        network: Network,
        private val callback: ConnectivityManager.NetworkCallback,
    ) : CameraLink {
        // Without this, requests may go over mobile data, because the camera has no internet.
        private val client = OkHttpClient.Builder().socketFactory(network.socketFactory).build()
        override val camera = SonyCamera(client)
        override val remote = SonyRemote(client, log = log)

        @Volatile
        override var isUp = true
            private set

        @Volatile private var onLost: () -> Unit = {}

        override fun onLost(action: () -> Unit) {
            onLost = action
        }

        fun lost() {
            isUp = false
            onLost()
        }

        override fun close() {
            isUp = false
            release(callback)
        }
    }

    private companion object {
        /** Includes answering Android's prompt. */
        const val TIMEOUT_MS = 90_000
    }
}
