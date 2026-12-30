package app.drossel

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import drossel.camera.CameraException
import drossel.camera.Photo
import drossel.camera.PhotoFile
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val RAW_TYPE = "image/x-sony-arw"
private const val HEIF_TYPE = "image/heif"
private const val JPEG_TYPE = "image/jpeg"

private val HEIF_EXTENSIONS = setOf("HIF", "HEIF")
private const val EXTENSION_SEPARATOR = '.'

/** Reports storage problems as [CameraException.CannotSave]. */
interface PhotoLibrary {
    /** False if the folder is missing or the app lost access to it. */
    suspend fun isAvailable(): Boolean = true

    /** Whether this app saved [photo] and it's still on the phone. */
    suspend fun isSaved(camera: SavedCamera, photo: Photo): Boolean

    /**
     * [write] gets a function that opens the empty destination, which it may call again to start
     * over. If [write] fails, nothing is left behind.
     */
    suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    )
}

/** Saves to the folder from the settings. */
class PhoneLibrary(private val context: Context, private val folders: FolderStore) : PhotoLibrary {
    private val saved = SavedPhotos(context)
    private val default = MediaStoreLibrary(context, saved)
    private val current: PhotoLibrary
        get() =
            when (val folder = folders.folder.value) {
                SaveFolder.Default -> default
                is SaveFolder.Chosen -> ChosenFolderLibrary(context, folder, saved)
            }

    override suspend fun isAvailable(): Boolean = current.isAvailable()

    override suspend fun isSaved(camera: SavedCamera, photo: Photo): Boolean =
        current.isSaved(camera, photo)

    override suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    ) {
        withContext(Dispatchers.IO) { saved.deleteUnfinished() }
        current.save(camera, photo, file, write)
    }
}

/** Saves to Pictures/Drossel, which needs no permission. */
class MediaStoreLibrary(context: Context, private val saved: SavedPhotos) : PhotoLibrary {
    private val resolver: ContentResolver = context.contentResolver

    override suspend fun isSaved(camera: SavedCamera, photo: Photo): Boolean =
        withContext(Dispatchers.IO) { saved.contains(camera, photo) }

    override suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            val uri = create(file)
            var isComplete = false
            try {
                write { resolver.openEmptied(uri) }
                publish(uri)
                isComplete = true
            } finally {
                if (!isComplete) delete(uri)
            }
            saved.add(camera, photo, uri)
        }
    }

    /** Makes the photo visible to other apps. */
    private fun publish(uri: Uri) {
        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, COMPLETE) }
        val updated = storage { resolver.update(uri, done, null, null) }
        if (updated != 1) throw CameraException.CannotSave(IOException("$uri is gone"))
    }

    private fun delete(uri: Uri) {
        try {
            resolver.delete(uri, null, null)
        } catch (_: RuntimeException) {
            // Android removes pending files itself.
        }
    }

    private fun create(file: PhotoFile): Uri {
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.saveName)
                put(MediaStore.MediaColumns.MIME_TYPE, file.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, SaveFolder.Default.relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, PENDING)
            }
        val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return storage { resolver.insert(images, values) }
            ?: throw CameraException.CannotSave(refusedToCreate(file))
    }

    private companion object {
        /** Values of `IS_PENDING`, which hides incomplete files from other apps. */
        const val PENDING = 1
        const val COMPLETE = 0
    }
}

internal fun refusedToCreate(file: PhotoFile) =
    IOException("Android refused to create ${file.saveName}")

internal val PhotoFile.mimeType: String
    get() {
        val extension = saveName.substringAfterLast(EXTENSION_SEPARATOR).uppercase()
        return when {
            isRaw -> RAW_TYPE
            extension in HEIF_EXTENSIONS -> HEIF_TYPE
            else -> JPEG_TYPE
        }
    }
