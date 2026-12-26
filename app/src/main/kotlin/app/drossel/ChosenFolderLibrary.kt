package app.drossel

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import drossel.camera.CameraException
import drossel.camera.Photo
import drossel.camera.PhotoFile
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ChosenFolderLibrary(
    context: Context,
    private val folder: SaveFolder.Chosen,
    private val saved: SavedPhotos,
) : PhotoLibrary {
    private val resolver = context.contentResolver
    private val directory = directoryOf(folder.uri)

    override suspend fun isAvailable(): Boolean =
        withContext(Dispatchers.IO) { resolver.canSaveTo(folder.uri) }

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
            // If the app is killed now, the file is deleted later.
            saved.addUnfinished(uri)
            var isComplete = false
            try {
                write { resolver.openEmptied(uri) }
                isComplete = true
            } finally {
                if (!isComplete) saved.deleteUnfinished()
            }
            saved.add(camera, photo, uri)
        }

    private fun create(file: PhotoFile) =
        try {
            storage {
                DocumentsContract.createDocument(resolver, directory, file.mimeType, file.saveName)
            } ?: throw IOException("Android refused to create ${file.saveName}")
        } catch (e: IOException) {
            throw CameraException.CannotSave(e)
        }
}

/** [tree] is from Android's folder picker. */
private fun directoryOf(tree: Uri) =
    DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

/** False if the folder is missing or the app lost access to it. */
internal fun ContentResolver.canSaveTo(tree: Uri): Boolean =
    try {
        val allowed = persistedUriPermissions.any { permission ->
            permission.uri == tree && permission.isWritePermission
        }
        allowed &&
            query(directoryOf(tree), arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { row ->
                row.moveToFirst() && row.getInt(0) and Document.FLAG_DIR_SUPPORTS_CREATE != 0
            } ?: false
    } catch (_: RuntimeException) {
        false // Android has many ways to say that a folder is gone.
    }
