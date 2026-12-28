package app.drossel

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore.MediaColumns
import drossel.camera.CameraException
import java.io.File
import java.net.HttpURLConnection.HTTP_INTERNAL_ERROR
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MediaStoreLibraryTest {
    private val storage =
        Robolectric.buildContentProvider(FakeStorage::class.java).create("media").get()
    private val app = RuntimeEnvironment.getApplication()
    private val library = MediaStoreLibrary(app, SavedPhotos(app))
    private val camera = SavedCamera(A5100_SSID, PASSWORD)
    private val photo = SAMPLE_PHOTO
    private val file = SAMPLE_FILE

    /** One photo at most. Throws what Android might throw in the step named by [failing]. */
    class FakeStorage : ContentProvider() {
        var failing: String? = null
        var pending: Int? = null
        val content: File by lazy { File.createTempFile("photo", null, context!!.cacheDir) }

        private fun step(name: String) {
            if (failing == name) throw IllegalStateException("Failed to build unique file")
        }

        override fun onCreate() = true

        override fun getType(uri: Uri) = null

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            step("insert")
            pending = values!!.getAsInteger(MediaColumns.IS_PENDING)
            return Uri.withAppendedPath(uri, "7")
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            step("open")
            return ParcelFileDescriptor.open(content, ParcelFileDescriptor.parseMode(mode))
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            where: String?,
            args: Array<String>?,
        ): Int {
            step("update")
            pending = values!!.getAsInteger(MediaColumns.IS_PENDING)
            return 1
        }

        override fun delete(uri: Uri, where: String?, args: Array<String>?): Int {
            step("delete")
            pending = null
            return 1
        }

        override fun query(
            uri: Uri,
            columns: Array<String>?,
            where: String?,
            args: Array<String>?,
            order: String?,
        ): Cursor {
            step("query")
            val cursor = MatrixCursor(columns!!)
            val isPending = pending ?: return cursor
            cursor.addRow(
                columns.map { name -> if (name == MediaColumns.IS_PENDING) isPending else 0 }
            )
            return cursor
        }
    }

    private fun save() = runBlocking {
        library.save(camera, photo, file) { open ->
            open().use { output -> output.write(SAMPLE_BYTES) }
        }
    }

    private fun isSaved() = runBlocking { library.isSaved(camera, photo) }

    @Test
    fun `saved photo is visible and remembered`() {
        assertFalse(isSaved())
        save()
        assertEquals(0, storage.pending)
        assertEquals(SAMPLE_FILE.size, storage.content.length())
        assertTrue(isSaved())
        storage.delete(Uri.EMPTY, null, null)
        assertFalse(isSaved(), "Deleted in the gallery")
    }

    @Test
    fun `storage problems are reported as such and leave nothing behind`() {
        for (step in listOf("insert", "open", "update")) {
            storage.failing = step
            assertFailsWith<CameraException.CannotSave>(step) { save() }
            assertEquals(null, storage.pending, step)
            assertFalse(isSaved(), step)
        }
    }

    @Test
    fun `checking for a saved photo can fail too`() {
        save()
        storage.failing = "query"
        assertFailsWith<CameraException.CannotSave> { isSaved() }
    }

    @Test
    fun `failed cleanup doesn't hide the first problem`() {
        storage.failing = "delete"
        assertFailsWith<CameraException.Refused> {
            runBlocking {
                library.save(camera, photo, file) {
                    throw CameraException.Refused(HTTP_INTERNAL_ERROR, "DSC1.JPG")
                }
            }
        }
    }
}
