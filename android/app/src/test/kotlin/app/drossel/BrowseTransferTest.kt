package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import java.net.HttpURLConnection.HTTP_INTERNAL_ERROR
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Long enough to act during a download. */
private const val SLOW_DOWNLOAD_MS = 300L

class BrowseTransferTest : BrowsePhotosTestSetup() {
    @Test
    fun `saves only what was chosen`() {
        card(3)
        open()

        save("DSC1", "DSC3")

        assertEquals(listOf("DSC3.JPG", "DSC1.JPG"), library.saved)
        assertEquals(PhotoStatus.NEW, statuses()["DSC2"])
        assertEquals(2, state.count(PhotoStatus.SAVED))
        assertFalse(state.isSaving)
    }

    @Test
    fun `the camera stays connected after saving`() {
        card(3)
        open()

        save("DSC1", "DSC3")

        assertTrue(browse.isOpen(camera))
        assertFalse(fake.soapActions.any { action -> "X_Transfer" in action })
    }

    @Test
    fun `a second transfer counts from the start, without what's already saved`() {
        card(3)
        open()
        save("DSC1", "DSC3")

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
            Reply(HTTP_OK, bytes)
        }
        browse.add(setOf("a3"))
        browse.transfer()
        assertEquals(listOf("DSC3.JPG", "DSC1.JPG"), library.saved)
        assertEquals(2, state.count(PhotoStatus.SAVED))
    }

    @Test
    fun `one failed photo doesn't stop the others and can be retried`() {
        card(2)
        fake.photos["ORG_DSC2.JPG"] = { Reply(HTTP_INTERNAL_ERROR) }
        open()
        save("DSC1", "DSC2")
        assertEquals(Problem.SOME_FAILED, state.problem)
        assertEquals(listOf("DSC1.JPG"), library.saved)
        fake.photos["ORG_DSC2.JPG"] = { Reply(HTTP_OK, bytes) }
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
        loseCameraDuring("DSC2")
        save("DSC1", "DSC2", "DSC3")
        assertEquals(2, state.count(PhotoStatus.WAITING))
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
        assertEquals(
            setOf("b1", "b2", "b3"),
            state.items.mapTo(HashSet()) { item -> item.photo.id },
        )
        transfer()
        assertEquals(3, state.count(PhotoStatus.SAVED))
        assertEquals(listOf("DSC3.JPG", "DSC2.JPG", "DSC1.JPG"), library.saved)
    }

    @Test
    fun `cancelling keeps what is saved and forgets the rest`() = runBlocking {
        card(3)
        browse.open(camera)
        fake.photos["ORG_DSC2.JPG"] = {
            Thread.sleep(SLOW_DOWNLOAD_MS)
            Reply(HTTP_OK, bytes)
        }
        browse.add(setOf("a1", "a2", "a3"))
        val job = launch { browse.transfer() }
        browse.state.first { current -> current!!.count(PhotoStatus.SAVED) == 1 }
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
    fun `photo that turns out to be saved after connecting again counts as saved`() {
        card(2)
        open()
        loseCameraDuring("DSC2")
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
        loseCameraDuring("DSC1")
        save("DSC1")
        fake.answerAgain()
        fake.folder(FakeCamera.WHOLE_CARD, listOf(fake.photo("x", "DSC9.JPG")))
        open()
        assertNull(state.transfer)
        assertEquals(PhotoStatus.NEW, state.items.single().status)
    }

    @Test
    fun `finishing closes the camera's transfer mode`() {
        card(1)
        open()
        runBlocking { browse.finish() }
        assertTrue(fake.hasEndedTransfer)
        assertNull(browse.state.value)
        assertEquals(0, wifi.open)
    }

    /** The camera stops answering in the middle of this photo. */
    private fun loseCameraDuring(name: String) {
        fake.photos["ORG_$name.JPG"] = {
            Reply(HTTP_OK, bytes, sendOnly = BYTES_BEFORE_LOSS).also { fake.stopAnswering() }
        }
    }
}
