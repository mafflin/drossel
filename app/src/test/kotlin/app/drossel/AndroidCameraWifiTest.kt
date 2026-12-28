package app.drossel

import android.net.ConnectivityManager
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowConnectivityManager
import org.robolectric.shadows.ShadowNetwork

private const val NETWORK_ID = 5

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AndroidCameraWifiTest {
    private val connectivity =
        RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
    private val callbacks
        get() = shadowOf(connectivity).networkCallbacks

    private val camera = SavedCamera(A5100_SSID, PASSWORD)

    /** Joins, with [answer] standing in for Android's reply. */
    private fun join(answer: (ConnectivityManager.NetworkCallback) -> Unit): CameraLink? =
        runBlocking {
            val link =
                async(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) {
                    AndroidCameraWifi(connectivity).join(camera)
                }
            answer(callbacks.single())
            link.await()
        }

    @Test
    fun `connects, notices a lost connection and releases it`() {
        val network = ShadowNetwork.newInstance(NETWORK_ID)
        val link = assertNotNull(join { callback -> callback.onAvailable(network) })
        assertTrue(link.isUp)
        var lost = 0
        link.onLost { lost++ }
        callbacks.single().onLost(network)
        assertEquals(1, lost)
        assertEquals(false, link.isUp)
        link.close()
        assertTrue(callbacks.isEmpty())
        link.close()
    }

    @Test
    fun `leaving at the moment it connects releases the Wi-Fi`() = runBlocking {
        val link =
            async(start = CoroutineStart.UNDISPATCHED) {
                AndroidCameraWifi(connectivity).join(camera)
            }
        callbacks.single().onAvailable(ShadowNetwork.newInstance(NETWORK_ID))
        // The link is on its way, but hasn't arrived yet.
        link.cancelAndJoin()
        assertTrue(callbacks.isEmpty())
    }

    @Test
    fun `low latency ends when it's closed`() {
        val wifi = RuntimeEnvironment.getApplication().getSystemService(WifiManager::class.java)
        val lock = lowLatency(wifi)
        assertEquals(1, shadowOf(wifi).activeLockCount)
        repeat(2) { lock.close() }
        assertEquals(0, shadowOf(wifi).activeLockCount)
    }

    @Test fun `camera not found`() = assertNull(join { callback -> callback.onUnavailable() })

    @Test
    @Config(shadows = [Refusing::class])
    fun `Android refuses the request`() = runBlocking {
        assertNull(AndroidCameraWifi(connectivity).join(camera))
    }

    @Implements(ConnectivityManager::class)
    class Refusing : ShadowConnectivityManager() {
        @Implementation
        override fun requestNetwork(
            request: NetworkRequest,
            callback: ConnectivityManager.NetworkCallback,
            timeoutMs: Int,
        ) = throw IllegalStateException("Too many requests")
    }
}
