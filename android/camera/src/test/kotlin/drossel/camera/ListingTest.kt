package drossel.camera

import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

class ListingTest {
    private val fake = FakeCamera()
    private val camera = SonyCamera(address = fake.address, timeout = 2.seconds)

    @AfterTest fun stop() = fake.close()

    // Recorded from a real a5100

    @Test
    fun `a5100 picked photo offers the original`() = runBlocking {
        fake.playA5100()
        val photo = camera.fetchPickedPhotos().single()
        assertEquals("DSC00029.JPG", photo.name)
        assertEquals(LocalDateTime.of(2025, 1, 10, 10, 2), photo.takenAt)
        assertTrue(photo.isPicked)
        assertFalse(photo.isOriginalWithheld)
        assertEquals(
            listOf(PhotoFile.Kind.THUMBNAIL, PhotoFile.Kind.SMALL, PhotoFile.Kind.LARGE),
            photo.previews.map { preview -> preview.kind },
        )
        val original = photo.original!!
        assertEquals(PhotoFile.Kind.ORIGINAL, original.kind)
        assertEquals(4_456_448, original.size)
        assertEquals("DSC00029.JPG", original.saveName)
        // The camera needs this odd query back exactly as it sent it.
        assertTrue(
            original.url.toString().endsWith("%3aimage%2fjpeg%3a%2a%214456448%21%21%21%21"),
            original.url.toString(),
        )
    }

    @Test
    fun `a5100 photo in both lists appears once and counts as picked`() = runBlocking {
        fake.playA5100()
        assertTrue(camera.allPhotos().toList().flatten().single().isPicked)
    }

    @Test
    fun `a5100 card is listed from the newest day, without its videos`() = runBlocking {
        fake.playA5100Card()
        assertEquals("ILCE-5100", camera.connect().model)
        assertEquals(emptyList(), camera.fetchPickedPhotos())
        val photos = camera.allPhotos().toList().flatten()
        assertEquals(29, photos.size)
        assertTrue(photos.none { photo -> photo.isPicked || photo.isOriginalWithheld })
        val days = photos.map { photo -> photo.takenAt!!.dayOfMonth }.distinct()
        assertEquals(listOf(10, 9, 8, 7, 6, 5), days)
    }

    @Test
    fun `a6400 card is listed from the newest day, with originals`() = runBlocking {
        fake.playA6400Card()
        assertEquals("ILCE-6400", camera.connect().model)
        assertEquals(emptyList(), camera.fetchPickedPhotos())
        val pages = camera.allPhotos().take(3).toList()
        assertEquals(
            listOf(21, 20, 19),
            pages.map { page ->
                page.map { photo -> photo.takenAt!!.dayOfMonth }.distinct().single()
            },
        )
        assertEquals(listOf(5, 6, 4), pages.map { page -> page.size })
        assertTrue(pages.flatten().all { photo -> photo.original?.size != null })
    }

    @Test
    fun `day that can't be read is an error, not a shorter card`() {
        fake.playA6400Card()
        assertFailsWith<CameraException.Refused> { runBlocking { camera.allPhotos().toList() } }
        // Also if there are picked photos.
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG")))
        assertFailsWith<CameraException.Refused> { runBlocking { camera.allPhotos().toList() } }
    }

    // Made up, until real recordings replace them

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
        val photos = camera.allPhotos().toList().flatten()
        assertEquals(listOf(false), photos.map { photo -> photo.isPicked })
    }

    @Test
    fun `whole card is an error only if nothing at all is offered`() {
        assertFailsWith<CameraException.Refused> { runBlocking { camera.allPhotos().toList() } }
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG")))
        assertEquals(1, runBlocking { camera.allPhotos().toList() }.flatten().size)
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
        val photos = camera.allPhotos().toList().flatten()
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
        assertEquals(1, camera.allPhotos().toList().flatten().size)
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
    fun `real RAW file is used if a camera offers one`() = runBlocking {
        fake.folder(
            FakeCamera.PICKED,
            listOf(
                fake.photo(
                    "1",
                    "DSC1.ARW",
                    original = """protocolInfo="http-get:*:image/x-sony-arw:*"""",
                )
            ),
        )
        assertEquals("DSC1.ARW", camera.fetchPickedPhotos().single().original!!.saveName)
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
        fake.acceptsPush = false
        assertFalse(camera.startTransfer())
    }
}
