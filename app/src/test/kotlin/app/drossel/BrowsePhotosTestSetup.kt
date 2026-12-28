package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.SonyCamera
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking

abstract class BrowsePhotosTestSetup {
    protected val fake = FakeCamera()
    protected val library = MemoryLibrary()
    protected val wifi =
        FakeWifi({
            SonyCamera(address = fake.address, timeout = 1.seconds, retryDelay = 1.milliseconds)
        })
    protected val browse =
        BrowsePhotos(wifi, library, patience = 300.milliseconds, retryDelay = 10.milliseconds)
    protected val camera = SavedCamera(A5100_SSID, PASSWORD)
    protected val bytes = ByteArray(PHOTO_BYTES) { 7 }

    protected val state
        get() = browse.state.value!!

    /**
     * DSC1 is the oldest. The IDs start with [session], because the camera changes them every time.
     */
    protected fun card(photos: Int, session: String = "a") {
        fake.folder(
            FakeCamera.WHOLE_CARD,
            (1..photos).map { number ->
                fake.photo(
                    "$session$number",
                    "DSC$number.JPG",
                    date = "2025-01-10T10:00:0$number",
                )
            },
            cap = 2,
        )
        for (number in 1..photos) {
            for (kind in listOf("ORG", "TN")) {
                fake.photos["${kind}_DSC$number.JPG"] = { Reply(HTTP_OK, bytes) }
            }
        }
    }

    protected fun statuses() =
        state.items.associate { item -> item.photo.name.removeSuffix(".JPG") to item.status }

    protected fun open() = runBlocking { browse.open(camera) }

    protected fun transfer() = runBlocking { browse.transfer() }

    protected fun save(vararg names: String) {
        browse.add(
            state.items
                .filter { item -> item.photo.name.removeSuffix(".JPG") in names }
                .mapTo(HashSet()) { item -> item.photo.id }
        )
        transfer()
    }

    @AfterTest
    fun stop() {
        browse.close()
        assertEquals(0, wifi.open, "The camera's Wi-Fi must be released")
        fake.close()
    }
}
