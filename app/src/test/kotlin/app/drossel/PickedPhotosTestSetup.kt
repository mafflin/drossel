package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.SonyCamera
import java.io.IOException
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

abstract class PickedPhotosTestSetup {
    protected val fake = FakeCamera()
    protected var failFirst = 0
    protected val wifi =
        FakeWifi({
            SonyCamera(client(), fake.address, timeout = 1.seconds, retryDelay = 1.milliseconds)
        })
    protected val library = FileLibrary()
    protected val picked =
        PickedPhotos(wifi, library, patience = 300.milliseconds, retryDelay = 10.milliseconds)
    protected val camera = SavedCamera(A5100_SSID, PASSWORD)
    protected val bytes = ByteArray(PHOTO_BYTES) { 7 }

    protected val closedOnCamera
        get() = fake.hasEndedTransfer

    /** Puts photos in the camera's picked list and makes them downloadable. */
    protected fun pick(vararg names: String) {
        fake.folder(
            FakeCamera.PICKED,
            names.mapIndexed { index, name ->
                if (name.endsWith(".ARW")) {
                    fake.photo("$index", name, original = null)
                } else {
                    fake.photo("$index", name)
                }
            },
        )
        for (name in names) {
            for (kind in listOf("ORG", "LRG", "SM", "TN")) fake.photos["${kind}_$name"] = {
                Reply(HTTP_OK, bytes)
            }
        }
    }

    protected fun fetch(): Fetch = runBlocking {
        picked.fetch(camera)
        picked.state.value!!
    }

    @AfterTest
    fun stop() {
        picked.close()
        assertEquals(0, wifi.open, "The camera's Wi-Fi must be released")
        fake.close()
    }

    /** Fails the first [failFirst] requests, like a camera that isn't ready yet. */
    private fun client() =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                if (failFirst-- > 0) throw IOException("not ready")
                chain.proceed(chain.request())
            }
            .build()
}
