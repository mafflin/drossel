package drossel.camera

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

/** With made-up replies, until recorded ones replace them. */
class ListingTest : ListingTestSetup() {
    @Test
    fun `model is found in the a6400's own description file`() = runBlocking {
        fake.files["/$PUSH_DESCRIPTION"] =
            "<root><friendlyName>SonyDigitalMediaServer</friendlyName></root>"
        fake.files["/$DEVICE_DESCRIPTION"] = "<root><friendlyName>ILCE-6400</friendlyName></root>"
        assertEquals("ILCE-6400", camera.connect().model)
    }

    @Test
    fun `unknown camera still connects`() = runBlocking {
        assertNull(camera.connect().model)
    }

    @Test
    fun `camera that is off is unreachable`() {
        fake.close()
        assertFailsWith<CameraException.Unreachable> { runBlocking { camera.connect() } }
        assertFailsWith<CameraException.Unreachable> { runBlocking { camera.fetchPickedPhotos() } }
    }

    @Test
    fun `nothing picked never falls back to the whole card`() = runBlocking {
        fake.folder(FakeCamera.WHOLE_CARD, listOf(fake.photo("1", "DSC1.JPG")))
        assertEquals(emptyList(), camera.fetchPickedPhotos())
        assertEquals(1, fake.soapBodies.size)
        val photos = everyPhoto()
        assertEquals(listOf(false), photos.map { photo -> photo.isPicked })
    }

    @Test
    fun `whole card is an error if nothing at all is offered`() {
        assertFailsWith<CameraException.Refused> { runBlocking { everyPhoto() } }
    }

    @Test
    fun `whole card is no error if only picked photos are offered`() = runBlocking {
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG")))

        assertEquals(1, everyPhoto().size)
    }

    @Test
    fun `one lost reply doesn't lose the list`() = runBlocking {
        val quickCamera = SonyCamera(address = fake.address, retryDelay = 1.milliseconds)
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG")))
        fake.loseNextListing()

        val photos = quickCamera.fetchPickedPhotos()

        assertEquals(1, photos.size)
        assertEquals(2, fake.soapBodies.size)
    }

    @Test
    fun `long lists are read completely when the camera sends short pages`() = runBlocking {
        fake.folder(
            FakeCamera.WHOLE_CARD,
            listOf("""<container id="a&amp;b"/>""", """<container id="day2"/>"""),
            cap = 1,
        )
        fake.folder(
            "a&amp;b",
            (1..120).map { number -> fake.photo("a$number", "DSC$number.JPG") },
            cap = 7,
        )
        fake.folder("day2", (1..60).map { number -> fake.photo("b$number", "DSC9$number.JPG") })
        val photos = everyPhoto()
        assertEquals(180, photos.size)
        assertEquals(180, photos.distinctBy { photo -> photo.id }.size)
    }

    @Test
    fun `folders that contain each other don't loop forever`() = runBlocking {
        fake.folder(FakeCamera.WHOLE_CARD, listOf("""<container id="x"/>"""))
        fake.folder(
            "x",
            listOf(
                """<container id="${FakeCamera.WHOLE_CARD}"/>""",
                """<container id="x"/>""",
                fake.photo("1", "DSC1.JPG"),
            ),
        )
        assertEquals(1, everyPhoto().size)
    }

    @Test
    fun `wrong total doesn't loop forever`() = runBlocking {
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG")))
        val listing = fake.folders.getValue(FakeCamera.PICKED)
        fake.folders[FakeCamera.PICKED] = { start, count ->
            listing(start, count).replace("<TotalMatches>1<", "<TotalMatches>99<")
        }
        assertEquals(1, camera.fetchPickedPhotos().size)
    }

    @Test
    fun `RAW photo has previews but no original`() = runBlocking {
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.ARW", original = null)))
        val photo = camera.fetchPickedPhotos().single()
        assertTrue(photo.isRaw)
        assertFalse(photo.isOriginalWithheld)
        assertNull(photo.original)
        assertEquals(3, photo.previews.size)
    }

    @Test
    fun `unmarked JPEG of a RAW photo is not taken for the original`() = runBlocking {
        fake.folder(
            FakeCamera.PICKED,
            listOf(
                fake.photo(
                    "1",
                    "DSC1.ARW",
                    original = """protocolInfo="http-get:*:image/jpeg:*" size="9"""",
                )
            ),
        )
        assertNull(camera.fetchPickedPhotos().single().original)
    }

    @Test
    fun `original is recognised without a size`() = runBlocking {
        fake.folder(
            FakeCamera.PICKED,
            listOf(
                fake.photo("1", "DSC1.JPG", original = """protocolInfo="http-get:*:image/jpeg:*"""")
            ),
        )
        assertEquals("DSC1.JPG", camera.fetchPickedPhotos().single().original!!.saveName)
    }

    @Test
    fun `JPEG without an original is reported as withheld`() = runBlocking {
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG", original = null)))
        assertTrue(camera.fetchPickedPhotos().single().isOriginalWithheld)
    }

    @Test
    fun `videos and links to other hosts are ignored`() = runBlocking {
        fake.folder(
            FakeCamera.PICKED,
            listOf(
                fake.photo("1", "C0001.MP4", type = "videoItem"),
                fake.photo("2", "DSC2.JPG", host = "http://example.com"),
                fake.photo("3", "DSC3.JPG"),
            ),
        )
        assertEquals(listOf("DSC3.JPG"), camera.fetchPickedPhotos().map { photo -> photo.name })
    }

    @Test
    fun `photo name can't point to another folder`() = runBlocking {
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "../../DSC1.JPG")))
        assertEquals(".._.._DSC1.JPG", camera.fetchPickedPhotos().single().original!!.saveName)
    }

    @Test
    fun `garbage and DOCTYPE replies are reported`() {
        for (reply in listOf("not xml", "", """<!DOCTYPE a [<!ENTITY b "c">]><a>&b;</a>""")) {
            fake.folders[FakeCamera.PICKED] = { _, _ -> reply }
            assertFailsWith<CameraException.BadReply>(reply) {
                runBlocking { camera.fetchPickedPhotos() }
            }
        }
    }

    @Test
    fun `transfer start and end use Sony's exact commands`() = runBlocking {
        assertTrue(camera.startTransfer())
        assertTrue(camera.finishTransfer())
        assertEquals(
            listOf(
                "\"urn:schemas-sony-com:service:XPushList:1#X_TransferStart\"",
                "\"urn:schemas-sony-com:service:XPushList:1#X_TransferEnd\"",
            ),
            fake.soapActions.toList(),
        )
        assertTrue("<ErrCode>0</ErrCode>" in fake.soapBodies[1])
    }

    @Test
    fun `transfer doesn't start if the camera refuses it`() = runBlocking {
        fake.acceptsPush = false

        assertFalse(camera.startTransfer())
    }
}
