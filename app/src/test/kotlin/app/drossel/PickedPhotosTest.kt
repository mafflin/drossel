package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import java.net.HttpURLConnection.HTTP_INTERNAL_ERROR
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val SLOW_REPLY_MS = 500L

class PickedPhotosTest : PickedPhotosTestSetup() {
    @Test
    fun `saves everything, then closes the camera's transfer mode and leaves its Wi-Fi`() {
        pick("DSC1.JPG", "DSC2.JPG")
        val result = fetch()
        assertEquals(Step.DONE, result.step)
        assertNull(result.problem)
        assertEquals(2, result.count(PhotoStatus.SAVED))
        assertEquals(setOf("DSC1.JPG", "DSC2.JPG"), library.files.keys)
        assertContentEquals(bytes, library.files["DSC1.JPG"])
        assertTrue(result.items.all { item -> item.thumbnail != null })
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
        assertEquals(1, fake.photoRequests.count { request -> request == "ORG_DSC1.JPG" })
    }

    @Test
    fun `RAW photos are skipped and counted`() {
        pick("DSC1.ARW", "DSC1.JPG", "DSC2.ARW")
        val result = fetch()
        assertEquals(Step.DONE, result.step)
        assertEquals(2, result.skippedRaw)
        assertEquals(listOf("DSC1.JPG"), result.items.map { item -> item.photo.name })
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
        fake.folder(FakeCamera.WHOLE_CARD, listOf(fake.photo("1", "DSC1.JPG")))
        assertEquals(Problem.NOTHING_PICKED, fetch().problem)
        assertFalse(closedOnCamera)
    }

    @Test
    fun `small copies are refused instead of saved`() {
        pick("DSC1.JPG")
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG", original = null)))
        assertEquals(Problem.SMALL_COPIES, fetch().problem)
        assertTrue(library.files.isEmpty())
        assertFalse(closedOnCamera)
    }

    @Test
    fun `small copies are noticed next to RAW photos`() {
        fake.folder(
            FakeCamera.PICKED,
            listOf("DSC1.ARW", "DSC2.JPG").map { name -> fake.photo(name, name, original = null) },
        )
        assertEquals(Problem.SMALL_COPIES, fetch().problem)
    }

    @Test
    fun `a single photo without its original doesn't stop the others`() {
        pick("DSC1.JPG")
        fake.folder(
            FakeCamera.PICKED,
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
        fake.photos["ORG_DSC2.JPG"] = { Reply(HTTP_INTERNAL_ERROR) }
        val first = fetch()
        assertEquals(Problem.SOME_FAILED, first.problem)
        assertEquals(2, first.count(PhotoStatus.SAVED))
        assertFalse(closedOnCamera, "The camera must stay ready for a retry")

        fake.photos["ORG_DSC2.JPG"] = { Reply(HTTP_OK, bytes) }
        val second = fetch()
        assertEquals(Step.DONE, second.step)
        // Still "3 saved", not "1 saved, 2 already on your phone".
        assertEquals(3, second.count(PhotoStatus.SAVED))
        assertEquals(1, wifi.joins, "A working connection is reused")
        assertEquals(1, fake.photoRequests.count { request -> request == "ORG_DSC1.JPG" })
        assertTrue(closedOnCamera)
    }

    @Test
    fun `camera that disappears midway`() {
        pick("DSC1.JPG", "DSC2.JPG")
        fake.photos["ORG_DSC2.JPG"] = {
            fake.stopAnswering()
            Reply(HTTP_OK, bytes, sendOnly = BYTES_BEFORE_LOSS)
        }
        val result = fetch()
        assertEquals(Step.SAVE to Problem.DISCONNECTED, result.step to result.problem)
        assertEquals(1, result.count(PhotoStatus.SAVED))
        assertEquals(1, result.count(PhotoStatus.WAITING))
        assertEquals(0, wifi.open)
    }

    @Test
    fun `an interrupted transfer can still continue if the camera needs longer to wake up`() {
        pick("DSC1.JPG", "DSC2.JPG")
        fake.photos["ORG_DSC2.JPG"] = {
            fake.stopAnswering()
            Reply(HTTP_OK, bytes, sendOnly = BYTES_BEFORE_LOSS)
        }
        fetch()

        val stillAsleep = fetch()

        assertEquals(Problem.NO_ANSWER, stillAsleep.problem)
        assertTrue(stillAsleep.canContinue)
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
            Thread.sleep(SLOW_REPLY_MS)
            Reply(HTTP_OK, bytes)
        }
        val job = launch(Dispatchers.Default) { picked.fetch(camera) }
        picked.state.first { fetch -> fetch != null && fetch.count(PhotoStatus.SAVING) == 1 }
        job.cancelAndJoin()
        picked.close()
        assertNull(picked.state.value)
        assertTrue(library.files.isEmpty())
        assertFalse(closedOnCamera)
    }
}
