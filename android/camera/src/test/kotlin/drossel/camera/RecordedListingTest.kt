package drossel.camera

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

private const val ORIGINAL_SIZE = 4_456_448L

/** With replies recorded from real cameras. */
class RecordedListingTest : ListingTestSetup() {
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
        assertEquals(ORIGINAL_SIZE, original.size)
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
        assertTrue(everyPhoto().single().isPicked)
    }

    @Test
    fun `a5100 card is listed from the newest day, without its videos`() = runBlocking {
        fake.playA5100Card()
        assertEquals("ILCE-5100", camera.connect().model)
        assertEquals(emptyList(), camera.fetchPickedPhotos())
        val photos = everyPhoto()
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
        val days = pages.map { page -> page.map { photo -> photo.takenAt!!.dayOfMonth }.distinct() }
        assertEquals(listOf(listOf(21), listOf(20), listOf(19)), days)
        assertEquals(listOf(5, 6, 4), pages.map { page -> page.size })
        assertTrue(pages.flatten().all { photo -> photo.original?.size != null })
    }

    @Test
    fun `day that can't be read is an error, not a shorter card`() {
        fake.playA6400Card()

        assertFailsWith<CameraException.Refused> { runBlocking { everyPhoto() } }
    }

    @Test
    fun `day that can't be read is an error even if there are picked photos`() {
        fake.playA6400Card()
        fake.folder(FakeCamera.PICKED, listOf(fake.photo("1", "DSC1.JPG")))

        assertFailsWith<CameraException.Refused> { runBlocking { everyPhoto() } }
    }
}
