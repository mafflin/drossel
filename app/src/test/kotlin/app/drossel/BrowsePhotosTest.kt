package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.SonyCamera
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class BrowsePhotosTest {
    private val fake = FakeCamera()
    private val library = MemoryLibrary()
    private val wifi =
        FakeWifi({
            SonyCamera(address = fake.address, timeout = 1.seconds, retryDelay = 1.milliseconds)
        })
    private val browse =
        BrowsePhotos(wifi, library, patience = 300.milliseconds, retryDelay = 10.milliseconds)
    private val camera = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")
    private val bytes = ByteArray(1000) { 7 }

    /**
     * DSC1 is the oldest. The IDs start with [session], because the camera changes them every time.
     */
    private fun card(photos: Int, session: String = "a") {
        fake.folder(
            "PhotoRoot",
            (1..photos).map {
                fake.photo("$session$it", "DSC$it.JPG", date = "2025-01-10T10:00:0$it")
            },
            cap = 2,
        )
        for (i in 1..photos) for (kind in listOf("ORG", "TN")) fake.photos["${kind}_DSC$i.JPG"] = {
            Reply(200, bytes)
        }
    }

    private val state
        get() = browse.state.value!!

    private fun statuses() =
        state.items.associate { it.photo.name.removeSuffix(".JPG") to it.status }

    private fun open() = runBlocking { browse.open(camera) }

    private fun transfer() = runBlocking { browse.transfer() }

    private fun save(vararg names: String) {
        browse.add(
            state.items
                .filter { it.photo.name.removeSuffix(".JPG") in names }
                .mapTo(HashSet()) { it.photo.id }
        )
        transfer()
    }

    @AfterTest
    fun stop() {
        browse.close()
        assertEquals(0, wifi.open, "The camera's Wi-Fi must be released")
        fake.close()
    }

    @Test
    fun `lists the newest photos first and marks saved ones`() {
        card(5)
        library.saved += "DSC3.JPG"
        open()
        assertEquals(listOf("DSC5", "DSC4", "DSC3", "DSC2", "DSC1"), statuses().keys.toList())
        assertEquals(PhotoStatus.ALREADY_SAVED, statuses()["DSC3"])
        assertEquals(PhotoStatus.NEW, statuses()["DSC5"])
        assertTrue(browse.isOpen(camera))
        assertFalse(browse.isOpen(SavedCamera("DIRECT-x:ILCE-6400", "12345678")))
    }

    @Test
    fun `a real a5100 card`() {
        fake.playA5100Card()
        open()
        assertNull(state.problem)
        assertEquals(29, state.items.size)
        assertEquals("DSC00029.JPG", state.items.first().photo.name)
        assertEquals("DSC00001.JPG", state.items.last().photo.name)
    }

    @Test
    fun `empty card is not a problem`() {
        fake.folder("PhotoRoot", emptyList())
        open()
        assertEquals(Step.DONE, state.step)
        assertFalse(state.hasHidden)
        assertNull(state.problem)
    }

    @Test
    fun `saves only what was chosen and leaves the camera connected`() {
        card(3)
        open()
        save("DSC1", "DSC3")
        assertEquals(listOf("DSC3.JPG", "DSC1.JPG"), library.saved)
        assertEquals(PhotoStatus.NEW, statuses()["DSC2"])
        assertEquals(2, state.count(PhotoStatus.SAVED))
        assertFalse(state.isSaving)
        assertTrue(browse.isOpen(camera))
        assertFalse(fake.soapActions.any { "X_Transfer" in it })
        // A second transfer counts from the start.
        save("DSC2", "DSC3")
        assertEquals(listOf("DSC3.JPG", "DSC1.JPG", "DSC2.JPG"), library.saved)
        assertEquals(1, state.transfer!!.ids.size)
    }

    @Test
    fun `photos can be added while saving`() = runBlocking {
        card(3)
        browse.open(camera)
        var added = false
        fake.photos["ORG_DSC3.JPG"] = {
            if (!added) browse.add(setOf("a1", "a3"))
            added = true
            Reply(200, bytes)
        }
        browse.add(setOf("a3"))
        browse.transfer()
        assertEquals(listOf("DSC3.JPG", "DSC1.JPG"), library.saved)
        assertEquals(2, state.count(PhotoStatus.SAVED))
    }

    @Test
    fun `one failed photo doesn't stop the others and can be retried`() {
        card(2)
        fake.photos["ORG_DSC2.JPG"] = { Reply(500) }
        open()
        save("DSC1", "DSC2")
        assertEquals(Problem.SOME_FAILED, state.problem)
        assertEquals(listOf("DSC1.JPG"), library.saved)
        fake.photos["ORG_DSC2.JPG"] = { Reply(200, bytes) }
        assertTrue(browse.isOpen(camera))
        browse.retryFailed()
        transfer()
        assertNull(state.problem)
        assertEquals(2, state.count(PhotoStatus.SAVED))
    }

    @Test
    fun `full phone can be retried without connecting again`() {
        card(3)
        open()
        library.room = 1
        save("DSC1", "DSC2", "DSC3")
        assertEquals(Problem.STORAGE, state.problem)
        assertEquals(2, state.count(PhotoStatus.WAITING))
        library.room = 9
        transfer()
        assertNull(state.problem)
        assertEquals(3, state.count(PhotoStatus.SAVED))
        assertEquals(1, wifi.joins)
    }

    @Test
    fun `lost camera - the transfer continues after connecting again, although all IDs changed`() {
        card(3)
        open()
        fake.photos["ORG_DSC2.JPG"] = {
            Reply(200, bytes, sendOnly = 10).also { fake.stopAnswering() }
        }
        save("DSC1", "DSC2", "DSC3")
        assertEquals(Problem.DISCONNECTED, state.problem)
        assertEquals(3, state.items.size)
        assertFalse(browse.isOpen(camera))
        assertEquals(0, wifi.open)

        // Still asleep: the photos and the transfer stay.
        open()
        assertEquals(Problem.DISCONNECTED, state.problem)
        assertEquals(1, state.count(PhotoStatus.SAVED))

        fake.answerAgain()
        card(3, session = "b")
        open()
        assertNull(state.problem)
        assertEquals(setOf("b1", "b2", "b3"), state.items.mapTo(HashSet()) { it.photo.id })
        transfer()
        assertEquals(3, state.count(PhotoStatus.SAVED))
        assertEquals(listOf("DSC3.JPG", "DSC2.JPG", "DSC1.JPG"), library.saved)
    }

    @Test
    fun `cancelling keeps what is saved and forgets the rest`() = runBlocking {
        card(3)
        browse.open(camera)
        fake.photos["ORG_DSC2.JPG"] = {
            Thread.sleep(300)
            Reply(200, bytes)
        }
        browse.add(setOf("a1", "a2", "a3"))
        val job = launch { browse.transfer() }
        browse.state.first { it!!.count(PhotoStatus.SAVED) == 1 }
        job.cancelAndJoin()
        browse.cancelTransfer()
        assertNull(state.transfer)
        assertEquals(
            mapOf(
                "DSC3" to PhotoStatus.SAVED,
                "DSC2" to PhotoStatus.NEW,
                "DSC1" to PhotoStatus.NEW,
            ),
            statuses(),
        )
        assertTrue(browse.isOpen(camera))
    }

    @Test
    fun `small copies are refused instead of shown`() {
        fake.folder("PhotoRoot", listOf(fake.photo("1", "DSC1.JPG", original = null)))
        open()
        assertEquals(Problem.SMALL_COPIES, state.problem)
        assertEquals(0, state.items.size)
    }

    @Test
    fun `one photo without an original doesn't hide the others`() {
        val odd = fake.photo("2", "DSC2.JPG", original = null)
        fake.folder(
            "PhotoRoot",
            listOf(fake.photo("1", "DSC1.JPG"), odd, fake.photo("3", "DSC3.JPG")),
        )
        open()
        assertNull(state.problem)
        assertEquals(setOf("DSC1", "DSC3"), statuses().keys)
    }

    @Test
    fun `RAW photos are hidden`() {
        fake.folder(
            "PhotoRoot",
            listOf(fake.photo("1", "DSC1.ARW", original = null), fake.photo("2", "DSC1.JPG")),
        )
        open()
        assertNull(state.problem)
        assertEquals(listOf("DSC1.JPG"), state.items.map { it.photo.name })
        assertTrue(state.hasHidden)
    }

    @Test
    fun `card with only RAW photos is not taken for small copies`() {
        fake.folder("PhotoRoot", (1..12).map { fake.photo("$it", "DSC$it.ARW", original = null) })
        open()
        assertEquals(Step.DONE to null, state.step to state.problem)
        assertEquals(0, state.items.size)
        assertTrue(state.hasHidden)
    }

    @Test
    fun `small copies are noticed next to RAW photos`() {
        fake.folder(
            "PhotoRoot",
            listOf("DSC1.ARW", "DSC2.JPG").map { fake.photo(it, it, original = null) },
        )
        open()
        assertEquals(Problem.SMALL_COPIES, state.problem)
    }

    @Test
    fun `photo that turns out to be saved after connecting again counts as saved`() {
        card(2)
        open()
        fake.photos["ORG_DSC2.JPG"] = {
            Reply(200, bytes, sendOnly = 10).also { fake.stopAnswering() }
        }
        save("DSC1", "DSC2")
        library.saved += "DSC2.JPG"
        fake.answerAgain()
        card(2, session = "b")
        open()
        transfer()
        assertEquals(2, state.count(PhotoStatus.SAVED))
    }

    @Test
    fun `another card after connecting again leaves no transfer behind`() {
        card(1)
        open()
        fake.photos["ORG_DSC1.JPG"] = {
            Reply(200, bytes, sendOnly = 10).also { fake.stopAnswering() }
        }
        save("DSC1")
        fake.answerAgain()
        fake.folder("PhotoRoot", listOf(fake.photo("x", "DSC9.JPG")))
        open()
        assertNull(state.transfer)
        assertEquals(PhotoStatus.NEW, state.items.single().status)
    }

    @Test
    fun `stuck thumbnail is given up after one try`() = runBlocking {
        card(1)
        fake.photos["TN_DSC1.JPG"] = { Reply(200, bytes, sendOnly = 10) }
        browse.open(camera)
        assertNull(browse.thumbnail(state.items.single().photo))
        assertEquals(1, fake.photoRequests.count { it == "TN_DSC1.JPG" })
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
    fun `finishing closes the camera's transfer mode`() {
        card(1)
        open()
        runBlocking { browse.finish() }
        assertTrue(fake.soapActions.any { "X_TransferEnd" in it })
        assertNull(browse.state.value)
        assertEquals(0, wifi.open)
    }

    @Test
    fun `thumbnails, also for photos without one`() = runBlocking {
        card(2)
        fake.photos.remove("TN_DSC1.JPG")
        browse.open(camera)
        assertContentEquals(bytes, browse.thumbnail(state.items[0].photo))
        assertNull(browse.thumbnail(state.items[1].photo))
    }
}
