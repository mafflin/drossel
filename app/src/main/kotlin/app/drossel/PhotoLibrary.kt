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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The photos on the phone. Problems with its storage are reported as [CameraException.CannotSave].
 */
interface PhotoLibrary {
    /** False if the folder to save to is missing or the app lost access to it. */
    suspend fun isAvailable(): Boolean = true

    /** True if this app saved [photo] before and it's still on the phone. */
    suspend fun isSaved(camera: SavedCamera, photo: Photo): Boolean

    /**
     * Saves [file]. [write] gets a function that opens the empty destination, which it may call
     * again to start over. If [write] fails, nothing is left behind.
     */
    suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    )
}

/** Saves to the folder that's set at the moment. */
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

/** Saves to Pictures/Drossel, where every gallery app finds the photos. Needs no permission. */
class MediaStoreLibrary(context: Context, private val saved: SavedPhotos) : PhotoLibrary {
    private val resolver: ContentResolver = context.contentResolver

    override suspend fun isSaved(camera: SavedCamera, photo: Photo): Boolean =
        withContext(Dispatchers.IO) { saved.contains(camera, photo) }

    override suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    ) =
        withContext(Dispatchers.IO) {
            val uri = create(file)
            try {
                write { resolver.openEmptied(uri) }
                // Until now, other apps couldn't see the photo.
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                val updated = storage { resolver.update(uri, done, null, null) }
                if (updated != 1) throw CameraException.CannotSave(IOException("$uri is gone"))
            } catch (e: Throwable) {
                try {
                    withContext(NonCancellable) { resolver.delete(uri, null, null) }
                } catch (_: RuntimeException) {
                    // The first problem is the one worth reporting. Android removes pending files
                    // itself.
                }
                throw e
            }
            saved.add(camera, photo, uri)
        }

    private fun create(file: PhotoFile): Uri {
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.saveName)
                put(MediaStore.MediaColumns.MIME_TYPE, file.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, SaveFolder.Default.relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return storage { resolver.insert(images, values) }
            ?: throw CameraException.CannotSave(
                IOException("Android refused to create ${file.saveName}")
            )
    }
}

internal val PhotoFile.mimeType: String
    get() =
        when {
            isRaw -> "image/x-sony-arw"
            saveName.substringAfterLast('.').uppercase() in HEIF_EXTENSIONS -> "image/heif"
            else -> "image/jpeg"
        }

private val HEIF_EXTENSIONS = setOf("HIF", "HEIF")
