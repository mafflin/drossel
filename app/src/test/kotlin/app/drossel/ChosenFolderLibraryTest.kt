package app.drossel

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.core.net.toUri
import drossel.camera.CameraException
import drossel.camera.Photo
import drossel.camera.PhotoFile
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ChosenFolderLibraryTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val storage =
        Robolectric.buildContentProvider(FakeFolders::class.java).create(LOCAL).get()
    private val folders = FolderStore(context)
    private val library = PhoneLibrary(context, folders)
    private val camera = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")
    private val file =
        PhotoFile("http://192.168.122.1/a".toHttpUrl(), "DSC1.JPG", PhotoFile.Kind.ORIGINAL, 3)
    private val photo =
        Photo("1", "DSC1.JPG", LocalDateTime.of(2026, 12, 24, 12, 0), true, file, emptyList())

    /**
     * Stands in for Android's own provider of folders. File IDs look like
     * `primary:Pictures/Sony/DSC1.JPG`.
     */
    class FakeFolders : ContentProvider() {
        val folders = mutableSetOf("primary:Pictures/Sony", "1A2B-3C4D:Drossel")
        val files = mutableMapOf<String, File>()
        var full = false

        override fun onCreate() = true

        override fun getType(uri: Uri) = null

        override fun insert(uri: Uri, values: ContentValues?) = null

        override fun update(
            uri: Uri,
            values: ContentValues?,
            where: String?,
            args: Array<String>?,
        ) = 0

        override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0

        @Suppress("DEPRECATION") // The replacement needs Android 13.
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            val uri = extras!!.getParcelable<Uri>("uri")!!
            val id = DocumentsContract.getDocumentId(uri)
            when (method) {
                "android:createDocument" -> {
                    require(id in folders) { "Missing folder" }
                    check(!full)
                    val name = extras.getString("_display_name")!!
                    // Like Android, never overwrites a file.
                    val newId =
                        generateSequence(0) { it + 1 }
                            .map { if (it == 0) "$id/$name" else "$id/($it) $name" }
                            .first { it !in files }
                    files[newId] = File.createTempFile("photo", null, context!!.cacheDir)
                    return Bundle().apply {
                        putParcelable(
                            "uri",
                            DocumentsContract.buildDocumentUriUsingTree(uri, newId),
                        )
                    }
                }
                "android:deleteDocument" -> {
                    require(id.substringBeforeLast('/') in folders) { "Missing folder" }
                    requireNotNull(files.remove(id)) { "Missing file" }
                }
            }
            return Bundle()
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val file = files.getValue(DocumentsContract.getDocumentId(uri))
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun query(
            uri: Uri,
            columns: Array<String>?,
            where: String?,
            args: Array<String>?,
            order: String?,
        ): Cursor {
            val id = DocumentsContract.getDocumentId(uri)
            require(id in folders || (id in files && id.substringBeforeLast('/') in folders)) {
                "Missing"
            }
            return MatrixCursor(columns!!).apply {
                addRow(
                    columns.map {
                        if (it == "flags") DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE
                        else id
                    }
                )
            }
        }
    }

    @Before fun chooseFolder() = assertTrue(folders.choose(tree("primary:Pictures/Sony")))

    private fun tree(id: String, authority: String = LOCAL) =
        DocumentsContract.buildTreeDocumentUri(authority, id)

    private fun save() = runBlocking {
        library.save(camera, photo, file) { open -> open().use { it.write(byteArrayOf(1, 2, 3)) } }
    }

    private fun isSaved() = runBlocking { library.isSaved(camera, photo) }

    private fun isAvailable() = runBlocking { library.isAvailable() }

    @Test
    fun `saves to the chosen folder and remembers the photo`() {
        assertTrue(isAvailable())
        assertFalse(isSaved())
        save()
        assertEquals(3, storage.files.getValue("primary:Pictures/Sony/DSC1.JPG").length())
        assertTrue(isSaved())
        storage.files.clear()
        assertFalse(isSaved(), "Deleted in the gallery")
    }

    @Test
    fun `photos in an earlier folder still count as saved`() {
        save()
        folders.choose(tree("1A2B-3C4D:Drossel"))
        assertTrue(isSaved())
        folders.useDefault()
        assertTrue(isSaved())
    }

    @Test
    fun `failed photo leaves nothing behind`() {
        assertFailsWith<CameraException.Refused> {
            runBlocking {
                library.save(camera, photo, file) { open ->
                    open().close()
                    throw CameraException.Refused(500, "DSC1.JPG")
                }
            }
        }
        assertEquals(emptySet(), storage.files.keys)
        assertFalse(isSaved())
    }

    @Test
    fun `photo cut off when the app was killed is deleted before the next save`() {
        val id = "primary:Pictures/Sony/DSC0.JPG"
        storage.files[id] = File.createTempFile("photo", null, context.cacheDir)
        SavedPhotos(context)
            .addUnfinished(
                DocumentsContract.buildDocumentUriUsingTree(tree("primary:Pictures/Sony"), id)
            )
        save()
        assertEquals(setOf("primary:Pictures/Sony/DSC1.JPG"), storage.files.keys)
        save()
        assertEquals(2, storage.files.size, "A finished photo must not be deleted")
    }

    @Test
    fun `photo cut off by removing the SD card is deleted once the card is back`() {
        val card = "1A2B-3C4D:Drossel"
        folders.choose(tree(card))
        assertFailsWith<CameraException.CannotSave> {
            runBlocking {
                library.save(camera, photo, file) { open ->
                    open().close()
                    storage.folders -= card
                    throw CameraException.CannotSave(IOException("card removed"))
                }
            }
        }
        assertEquals(setOf("$card/DSC1.JPG"), storage.files.keys)
        assertFalse(isAvailable())

        // Saving elsewhere in the meantime doesn't make the app forget it.
        folders.choose(tree("primary:Pictures/Sony"))
        save()
        storage.folders += card
        save()
        assertEquals(emptyList(), storage.files.keys.filter { it.startsWith(card) })
    }

    @Test
    fun `missing folder is noticed, and nothing is saved elsewhere`() {
        storage.folders.clear()
        assertFalse(isAvailable())
        assertFailsWith<CameraException.CannotSave> { save() }
        assertEquals(emptySet(), storage.files.keys)
    }

    @Test
    fun `lost access is noticed`() {
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.releasePersistableUriPermission(tree("primary:Pictures/Sony"), both)
        assertFalse(isAvailable())
    }

    @Test
    fun `full phone is reported, but its folder is still there`() {
        storage.full = true
        assertFailsWith<CameraException.CannotSave> { save() }
        assertTrue(isAvailable())
    }

    @Test
    fun `cloud folders are refused and change nothing`() {
        assertFalse(folders.choose(tree("doc=1", "com.google.android.apps.docs.storage")))
        assertEquals("Pictures/Sony", folders.folder.value.name(context.resources))
    }

    @Test
    fun `choice survives a restart`() {
        assertEquals(folders.folder.value, FolderStore(context).folder.value)
        folders.useDefault()
        assertEquals(SaveFolder.Default, FolderStore(context).folder.value)
    }

    @Test
    fun `names and paths`() {
        fun names(id: String) =
            SaveFolder.Chosen(tree(id)).let { it.name(context.resources) to it.path }
        val phone = SaveFolder.Default.path.removeSuffix("/Pictures/Drossel")
        assertEquals("Pictures/Sony" to "$phone/Pictures/Sony", names("primary:Pictures/Sony"))
        assertEquals("SD card/Drossel" to "/storage/1A2B-3C4D/Drossel", names("1A2B-3C4D:Drossel"))
        assertEquals("SD card" to "/storage/1A2B-3C4D", names("1A2B-3C4D:"))
        assertEquals("Documents/Sony" to "$phone/Documents/Sony", names("home:Sony"))
        assertEquals(tree("home:"), "content://$LOCAL/tree/home%3A".toUri())
        assertEquals("Documents", names("home:").first)
    }

    private companion object {
        const val LOCAL = "com.android.externalstorage.documents"
    }
}
