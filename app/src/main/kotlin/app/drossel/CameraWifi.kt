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
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient

/** A connection to a camera. Closing it returns the phone to its usual Wi-Fi. */
interface CameraLink : AutoCloseable {
    val camera: SonyCamera

    /**
     * Only works while the camera is in its remote control mode, and [camera] only while it isn't.
     */
    val remote: SonyRemote
    val isUp: Boolean

    /** Calls [action] if the connection is lost, but not when it's closed. May use any thread. */
    fun onLost(action: () -> Unit) {}

    override fun close()
}

/**
 * How long to keep trying to reach a camera after joining its Wi-Fi, and how long to wait in
 * between.
 */
val PATIENCE = 10.seconds
val RETRY_DELAY = 1.seconds

/** Runs [connect] until the camera answers. It may need a moment after the Wi-Fi is up. */
suspend fun CameraLink.untilItAnswers(
    patience: Duration,
    retryDelay: Duration,
    connect: suspend () -> Unit,
) {
    val start = TimeSource.Monotonic.markNow()
    while (true) {
        try {
            return connect()
        } catch (e: CameraException.Unreachable) {
            if (!isUp || start.elapsedNow() + retryDelay > patience) throw e
        }
        delay(retryDelay)
    }
}

fun interface CameraWifi {
    /**
     * Joins the camera's Wi-Fi. Returns null if that didn't work. Android doesn't say why: the
     * camera may be off, the password wrong, or the user may have tapped Cancel.
     */
    suspend fun join(camera: SavedCamera): CameraLink?
}

/**
 * Asks Android to answer faster and save less power. It only does so while the app is visible.
 * Otherwise some phones lose touch with the camera for seconds, above all while Bluetooth is on. On
 * a Pixel 10, about 7 requests a minute took over 3 seconds, while a Mac got every reply within
 * 1.1.
 */
fun lowLatency(wifi: WifiManager): AutoCloseable {
    val lock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "drossel:remote")
    lock.acquire()
    return AutoCloseable { if (lock.isHeld) lock.release() }
}

class AndroidCameraWifi(
    private val connectivity: ConnectivityManager,
    private val log: (String) -> Unit = {},
) : CameraWifi {

    override suspend fun join(camera: SavedCamera): CameraLink? {
        val wifi =
            WifiNetworkSpecifier.Builder()
                .setSsid(camera.ssid)
                .setWpa2Passphrase(camera.password)
                .build()
        val request =
            NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(wifi)
                .build()

        return suspendCancellableCoroutine { waiting ->
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    private var link: Link? = null
                    private var signal: Int? = null

                    /** At first and after larger changes. */
                    private fun logSignal(capabilities: NetworkCapabilities) {
                        val wifi = capabilities.transportInfo as? WifiInfo ?: return
                        if (signal?.let { abs(it - wifi.rssi) < 10 } == true) return
                        signal = wifi.rssi
                        log(
                            "Wi-Fi: ${wifi.rssi} dBm, ${wifi.linkSpeed} Mbps, ${wifi.frequency} MHz"
                        )
                    }

                    override fun onAvailable(network: Network) {
                        if (link != null || !waiting.isActive) return
                        link = Link(network, this).also { waiting.resume(it) }
                    }

                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) = logSignal(capabilities)

                    override fun onUnavailable() {
                        if (waiting.isActive) waiting.resume(null)
                    }

                    override fun onLost(network: Network) {
                        link?.lost()
                    }
                }
            waiting.invokeOnCancellation { release(callback) }
            try {
                connectivity.requestNetwork(request, callback, TIMEOUT_MS)
            } catch (_: RuntimeException) {
                // Rare, for example when the app has too many open requests.
                if (waiting.isActive) waiting.resume(null)
            }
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
        // Without this socket factory, Android may send requests over mobile data, because the
        // camera's Wi-Fi has no internet.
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
        /** Includes the time the user needs to answer Android's prompt. */
        const val TIMEOUT_MS = 90_000
    }
}
