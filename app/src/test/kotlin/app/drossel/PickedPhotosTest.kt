package app.drossel

import drossel.camera.CameraException
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

class PickedPhotosTest {
    private val fake = FakeCamera()
    private var failFirst = 0
    private val wifi =
        FakeWifi({
            SonyCamera(client(), fake.address, timeout = 1.seconds, retryDelay = 1.milliseconds)
        })
    private val library = FakeLibrary()
    private val picked =
        PickedPhotos(wifi, library, patience = 300.milliseconds, retryDelay = 10.milliseconds)
    private val camera = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")
    private val bytes = ByteArray(1000) { 7 }

    /** Fails the first [failFirst] requests, like a camera that isn't ready yet. */
    private fun client() =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                if (failFirst-- > 0) throw IOException("not ready")
                chain.proceed(chain.request())
            }
            .build()

    private class FakeLibrary : PhotoLibrary {
        val files = mutableMapOf<String, ByteArray>()
        val keys = mutableSetOf<String>()
        var full = false
        var available = true
        var goneAfterFirst = false

        override suspend fun isAvailable() = available

        override suspend fun isSaved(camera: SavedCamera, photo: Photo) = photo.key in keys

        override suspend fun save(
            camera: SavedCamera,
            photo: Photo,
            file: PhotoFile,
            write: suspend (open: () -> OutputStream) -> Unit,
        ) {
            if (full || !available) throw CameraException.CannotSave(IOException("full or gone"))
            if (goneAfterFirst) available = false
            lateinit var output: ByteArrayOutputStream
            write { ByteArrayOutputStream().also { output = it } }
            files[file.saveName] = output.toByteArray()
            keys += photo.key
        }
    }

    /** Puts photos in the camera's picked list and makes them downloadable. */
    private fun pick(vararg names: String) {
        fake.folder(
            "PushRoot",
            names.mapIndexed { i, name ->
                if (name.endsWith(".ARW")) fake.photo("$i", name, original = null)
                else fake.photo("$i", name)
            },
        )
        for (name in names) {
            for (kind in listOf("ORG", "LRG", "SM", "TN")) fake.photos["${kind}_$name"] = {
                Reply(200, bytes)
            }
        }
    }

    private fun fetch(): Fetch = runBlocking {
        picked.fetch(camera)
        picked.state.value!!
    }

    private val closedOnCamera
        get() = fake.soapActions.any { "X_TransferEnd" in it }

    @AfterTest
    fun stop() {
        picked.close()
        assertEquals(0, wifi.open, "The camera's Wi-Fi must be released")
        fake.close()
    }

    @Test
    fun `saves everything, then closes the camera's transfer mode and leaves its Wi-Fi`() {
        pick("DSC1.JPG", "DSC2.JPG")
        val result = fetch()
        assertEquals(Step.DONE, result.step)
        assertNull(result.problem)
        assertEquals(2, result.count(PhotoStatus.SAVED))
        assertEquals(setOf("DSC1.JPG", "DSC2.JPG"), library.files.keys)
        assertContentEquals(bytes, library.files["DSC1.JPG"])
        assertTrue(result.items.all { it.thumbnail != null })
        assertTrue(closedOnCamera)
        assertEquals(0, wifi.open)
    }

    @Test
    fun `skips photos that are already on the phone`() {
        pick("DSC1.JPG")
        fetch()
        pick("DSC1.JPG", "DSC2.JPG")
        picked.close()
        val result = fetch()
        assertEquals(1, result.count(PhotoStatus.SAVED))
        assertEquals(1, result.count(PhotoStatus.ALREADY_SAVED))
        assertEquals(1, fake.photoRequests.count { it == "ORG_DSC1.JPG" })
    }

    @Test
    fun `RAW photos are skipped and counted`() {
        pick("DSC1.ARW", "DSC1.JPG", "DSC2.ARW")
        val result = fetch()
        assertEquals(Step.DONE, result.step)
        assertEquals(2, result.skippedRaw)
        assertEquals(listOf("DSC1.JPG"), result.items.map { it.photo.name })
        assertEquals(setOf("DSC1.JPG"), library.files.keys)
        assertTrue(closedOnCamera)
    }

    @Test
    fun `only RAW photos picked`() {
        pick("DSC1.ARW", "DSC2.ARW")
        val result = fetch()
        assertEquals(Step.LIST to Problem.ONLY_RAW, result.step to result.problem)
        assertTrue(library.files.isEmpty())
        assertFalse(closedOnCamera)
    }

    @Test
    fun `wrong password or missing camera`() {
        wifi.works = false
        val result = fetch()
        assertEquals(Step.JOIN to Problem.WIFI, result.step to result.problem)
    }

    @Test
    fun `camera asleep`() {
        fake.close()
        val result = fetch()
        assertEquals(Step.FIND to Problem.NO_ANSWER, result.step to result.problem)
        assertEquals(0, wifi.open)
    }

    @Test
    fun `camera that needs a moment after joining`() {
        pick("DSC1.JPG")
        failFirst = 3
        assertEquals(Step.DONE, fetch().step)
        assertEquals(1, wifi.joins)
    }

    @Test
    fun `everything saved counts as done even if the camera refuses to close`() {
        pick("DSC1.JPG")
        fake.acceptsPush = false
        val result = fetch()
        assertTrue(closedOnCamera)
        assertEquals(Step.DONE to null, result.step to result.problem)
    }

    @Test
    fun `nothing picked is not mixed up with the whole card`() {
        fake.folder("PhotoRoot", listOf(fake.photo("1", "DSC1.JPG")))
        assertEquals(Problem.NOTHING_PICKED, fetch().problem)
        assertFalse(closedOnCamera)
    }

    @Test
    fun `small copies are refused instead of saved`() {
        pick("DSC1.JPG")
        fake.folder("PushRoot", listOf(fake.photo("1", "DSC1.JPG", original = null)))
        assertEquals(Problem.SMALL_COPIES, fetch().problem)
        assertTrue(library.files.isEmpty())
        assertFalse(closedOnCamera)
    }

    @Test
    fun `small copies are noticed next to RAW photos`() {
        fake.folder(
            "PushRoot",
            listOf("DSC1.ARW", "DSC2.JPG").map { fake.photo(it, it, original = null) },
        )
        assertEquals(Problem.SMALL_COPIES, fetch().problem)
    }

    @Test
    fun `a single photo without its original doesn't stop the others`() {
        pick("DSC1.JPG")
        fake.folder(
            "PushRoot",
            listOf(
                fake.photo("1", "DSC1.JPG"),
                fake.photo("2", "DSC2.JPG", original = null),
                fake.photo("3", "DSC3.ARW", original = null),
            ),
        )
        val result = fetch()
        assertEquals(Step.DONE to null, result.step to result.problem)
        assertEquals(1 to 1, result.skippedRaw to result.skippedSmall)
        assertEquals(setOf("DSC1.JPG"), library.files.keys)
        assertTrue(closedOnCamera)
    }

    @Test
    fun `one failed photo doesn't stop the others and can be retried`() {
        pick("DSC1.JPG", "DSC2.JPG", "DSC3.JPG")
        fake.photos["ORG_DSC2.JPG"] = { Reply(500) }
        val first = fetch()
        assertEquals(Problem.SOME_FAILED, first.problem)
        assertEquals(2, first.count(PhotoStatus.SAVED))
        assertFalse(closedOnCamera, "The camera must stay ready for a retry")

        fake.photos["ORG_DSC2.JPG"] = { Reply(200, bytes) }
        val second = fetch()
        assertEquals(Step.DONE, second.step)
        // Still "3 saved", not "1 saved, 2 already on your phone".
        assertEquals(3, second.count(PhotoStatus.SAVED))
        assertEquals(1, wifi.joins, "A working connection is reused")
        assertEquals(1, fake.photoRequests.count { it == "ORG_DSC1.JPG" })
        assertTrue(closedOnCamera)
    }

    @Test
    fun `camera that disappears midway`() {
        pick("DSC1.JPG", "DSC2.JPG")
        fake.photos["ORG_DSC2.JPG"] = {
            fake.stopAnswering()
            Reply(200, bytes, sendOnly = 10)
        }
        val result = fetch()
        assertEquals(Step.SAVE to Problem.DISCONNECTED, result.step to result.problem)
        assertEquals(1, result.count(PhotoStatus.SAVED))
        assertEquals(1, result.count(PhotoStatus.WAITING))
        assertEquals(0, wifi.open)
    }

    @Test
    fun `full phone stops at once and can be retried`() {
        pick("DSC1.JPG", "DSC2.JPG")
        library.full = true
        assertEquals(Problem.STORAGE, fetch().problem)
        assertFalse(closedOnCamera)
        library.full = false
        assertEquals(2, fetch().count(PhotoStatus.SAVED))
        assertEquals(1, wifi.joins)
    }

    @Test
    fun `missing folder is noticed before joining the Wi-Fi`() {
        pick("DSC1.JPG")
        library.available = false
        assertEquals(Problem.FOLDER, fetch().problem)
        assertEquals(0, wifi.joins)
        library.available = true
        assertEquals(1, fetch().count(PhotoStatus.SAVED))
    }

    @Test
    fun `folder that disappears midway is not reported as a full phone`() {
        pick("DSC1.JPG", "DSC2.JPG")
        library.goneAfterFirst = true
        val result = fetch()
        assertEquals(Problem.FOLDER, result.problem)
        assertEquals(Step.SAVE, result.step)
        assertEquals(1, result.count(PhotoStatus.SAVED))
        assertFalse(closedOnCamera)
        library.goneAfterFirst = false
        library.available = true
        assertEquals(2, fetch().count(PhotoStatus.SAVED))
    }

    @Test
    fun `leaving midway releases the Wi-Fi and keeps the camera's mode open`() = runBlocking {
        pick("DSC1.JPG")
        fake.photos["ORG_DSC1.JPG"] = {
            Thread.sleep(500)
            Reply(200, bytes)
        }
        val job = launch(Dispatchers.Default) { picked.fetch(camera) }
        picked.state.first { it != null && it.count(PhotoStatus.SAVING) == 1 }
        job.cancelAndJoin()
        picked.close()
        assertNull(picked.state.value)
        assertTrue(library.files.isEmpty())
        assertFalse(closedOnCamera)
    }
}
