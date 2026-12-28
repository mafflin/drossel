package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class BrowsePhotosTest : BrowsePhotosTestSetup() {
    @Test
    fun `lists the newest photos first and marks saved ones`() {
        card(5)
        library.saved += "DSC3.JPG"
        open()
        assertEquals(listOf("DSC5", "DSC4", "DSC3", "DSC2", "DSC1"), statuses().keys.toList())
        assertEquals(PhotoStatus.ALREADY_SAVED, statuses()["DSC3"])
        assertEquals(PhotoStatus.NEW, statuses()["DSC5"])
        assertTrue(browse.isOpen(camera))
        assertFalse(browse.isOpen(SavedCamera(A6400_SSID, PASSWORD)))
    }

    @Test
    fun `empty card is not a problem`() {
        fake.folder(FakeCamera.WHOLE_CARD, emptyList())
        open()
        assertEquals(Step.DONE, state.step)
        assertFalse(state.hasHidden)
        assertNull(state.problem)
    }

    @Test
    fun `small copies are refused instead of shown`() {
        fake.folder(FakeCamera.WHOLE_CARD, listOf(fake.photo("1", "DSC1.JPG", original = null)))
        open()
        assertEquals(Problem.SMALL_COPIES, state.problem)
        assertEquals(0, state.items.size)
    }

    @Test
    fun `one photo without an original doesn't hide the others`() {
        val odd = fake.photo("2", "DSC2.JPG", original = null)
        fake.folder(
            FakeCamera.WHOLE_CARD,
            listOf(fake.photo("1", "DSC1.JPG"), odd, fake.photo("3", "DSC3.JPG")),
        )
        open()
        assertNull(state.problem)
        assertEquals(setOf("DSC1", "DSC3"), statuses().keys)
    }

    @Test
    fun `RAW photos are hidden`() {
        fake.folder(
            FakeCamera.WHOLE_CARD,
            listOf(fake.photo("1", "DSC1.ARW", original = null), fake.photo("2", "DSC1.JPG")),
        )
        open()
        assertNull(state.problem)
        assertEquals(listOf("DSC1.JPG"), state.items.map { item -> item.photo.name })
        assertTrue(state.hasHidden)
    }

    @Test
    fun `card with only RAW photos is not taken for small copies`() {
        fake.folder(
            FakeCamera.WHOLE_CARD,
            (1..12).map { number -> fake.photo("$number", "DSC$number.ARW", original = null) },
        )
        open()
        assertEquals(Step.DONE to null, state.step to state.problem)
        assertEquals(0, state.items.size)
        assertTrue(state.hasHidden)
    }

    @Test
    fun `stuck thumbnail is given up after one try`() = runBlocking {
        card(1)
        fake.photos["TN_DSC1.JPG"] = { Reply(HTTP_OK, bytes, sendOnly = BYTES_BEFORE_LOSS) }
        browse.open(camera)
        assertNull(browse.loadThumbnail(state.items.single().photo))
        assertEquals(1, fake.photoRequests.count { request -> request == "TN_DSC1.JPG" })
    }

    @Test
    fun `missing folder is noticed before joining the Wi-Fi`() {
        library.available = false
        open()
        assertEquals(Problem.FOLDER, state.problem)
        assertEquals(0, wifi.joins)
    }

    @Test
    fun `camera asleep`() {
        fake.stopAnswering()
        open()
        assertEquals(Problem.NO_ANSWER, state.problem)
    }

    @Test
    fun `thumbnails, also for photos without one`() = runBlocking {
        card(2)
        fake.photos.remove("TN_DSC1.JPG")
        browse.open(camera)
        assertContentEquals(bytes, browse.loadThumbnail(state.items[0].photo))
        assertNull(browse.loadThumbnail(state.items[1].photo))
    }
}
