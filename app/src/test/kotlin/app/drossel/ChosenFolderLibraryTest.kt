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
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import drossel.camera.CameraException
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection.HTTP_INTERNAL_ERROR
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** As Android names them: the storage, then the path. */
private const val PHONE_FOLDER = "primary:Pictures/Sony"
private const val CARD_FOLDER = "1A2B-3C4D:Drossel"

/** What Android calls these internally. */
private const val CREATE_DOCUMENT = "android:createDocument"
private const val DELETE_DOCUMENT = "android:deleteDocument"
private const val URI_EXTRA = "uri"

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ChosenFolderLibraryTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val storage =
        Robolectric.buildContentProvider(FakeFolders::class.java).create(LOCAL).get()
    private val folders = FolderStore(context)
    private val library = PhoneLibrary(context, folders)
    private val camera = SavedCamera(A5100_SSID, PASSWORD)
    private val photo = SAMPLE_PHOTO
    private val file = SAMPLE_FILE

    /** Like Android's own, with file IDs such as `primary:Pictures/Sony/DSC1.JPG`. */
    class FakeFolders : ContentProvider() {
        val folders = mutableSetOf(PHONE_FOLDER, CARD_FOLDER)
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
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            val uri = extras!!.getParcelable<Uri>(URI_EXTRA)!!
            val id = DocumentsContract.getDocumentId(uri)
            when (method) {
                CREATE_DOCUMENT -> {
                    require(id in folders) { "Missing folder" }
                    check(!full)
                    val name = extras.getString(Document.COLUMN_DISPLAY_NAME)!!
                    // Like Android, never overwrites a file.
                    val newId =
                        generateSequence(0) { number -> number + 1 }
                            .map { number ->
                                if (number == 0) "$id/$name" else "$id/($number) $name"
                            }
                            .first { candidate -> candidate !in files }
                    files[newId] = File.createTempFile("photo", null, context!!.cacheDir)
                    return Bundle().apply {
                        putParcelable(
                            URI_EXTRA,
                            DocumentsContract.buildDocumentUriUsingTree(uri, newId),
                        )
                    }
                }
                DELETE_DOCUMENT -> {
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
            val flags = Document.FLAG_DIR_SUPPORTS_CREATE
            val cursor = MatrixCursor(columns!!)
            cursor.addRow(
                columns.map { column -> if (column == Document.COLUMN_FLAGS) flags else id }
            )
            return cursor
        }
    }

    @Before fun chooseFolder() = assertTrue(folders.choose(tree(PHONE_FOLDER)))

    @Test
    fun `saves to the chosen folder and remembers the photo`() {
        assertTrue(isAvailable())
        assertFalse(isSaved())
        save()
        assertEquals(SAMPLE_FILE.size, storage.files.getValue("$PHONE_FOLDER/DSC1.JPG").length())
        assertTrue(isSaved())
        storage.files.clear()
        assertFalse(isSaved(), "Deleted in the gallery")
    }

    @Test
    fun `photos in an earlier folder still count as saved`() {
        save()
        folders.choose(tree(CARD_FOLDER))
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
                    throw CameraException.Refused(HTTP_INTERNAL_ERROR, "DSC1.JPG")
                }
            }
        }
        assertEquals(emptySet(), storage.files.keys)
        assertFalse(isSaved())
    }

    @Test
    fun `photo cut off when the app was killed is deleted before the next save`() {
        val id = "$PHONE_FOLDER/DSC0.JPG"
        storage.files[id] = File.createTempFile("photo", null, context.cacheDir)
        SavedPhotos(context)
            .addUnfinished(DocumentsContract.buildDocumentUriUsingTree(tree(PHONE_FOLDER), id))
        save()
        assertEquals(setOf("$PHONE_FOLDER/DSC1.JPG"), storage.files.keys)
        save()
        assertEquals(2, storage.files.size, "A finished photo must not be deleted")
    }

    @Test
    fun `photo cut off by removing the SD card is deleted once the card is back`() {
        val card = CARD_FOLDER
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
        folders.choose(tree(PHONE_FOLDER))
        save()
        storage.folders += card
        save()
        assertEquals(emptyList(), storage.files.keys.filter { id -> id.startsWith(card) })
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
        context.contentResolver.releasePersistableUriPermission(tree(PHONE_FOLDER), both)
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
        val phone = SaveFolder.Default.path.removeSuffix("/Pictures/Drossel")
        checkFolder(PHONE_FOLDER, "Pictures/Sony", "$phone/Pictures/Sony")
        checkFolder(CARD_FOLDER, "SD card/Drossel", "/storage/1A2B-3C4D/Drossel")
        checkFolder("1A2B-3C4D:", "SD card", "/storage/1A2B-3C4D")
        checkFolder("home:Sony", "Documents/Sony", "$phone/Documents/Sony")
        assertEquals(tree("home:"), "content://$LOCAL/tree/home%3A".toUri())
        assertEquals("Documents", SaveFolder.Chosen(tree("home:")).name(context.resources))
    }

    private fun checkFolder(id: String, name: String, path: String) {
        val chosen = SaveFolder.Chosen(tree(id))
        assertEquals(name, chosen.name(context.resources))
        assertEquals(path, chosen.path)
    }

    private fun tree(id: String, authority: String = LOCAL) =
        DocumentsContract.buildTreeDocumentUri(authority, id)

    private fun save() = runBlocking {
        library.save(camera, photo, file) { open ->
            open().use { output -> output.write(SAMPLE_BYTES) }
        }
    }

    private fun isSaved() = runBlocking { library.isSaved(camera, photo) }

    private fun isAvailable() = runBlocking { library.isAvailable() }

    private companion object {
        const val LOCAL = "com.android.externalstorage.documents"
    }
}
