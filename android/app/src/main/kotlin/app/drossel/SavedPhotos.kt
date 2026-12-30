package app.drossel

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.core.net.toUri
import drossel.camera.CameraException
import drossel.camera.Photo
import java.io.IOException
import java.io.OutputStream

/** Between the parts of a photo's key. */
internal const val KEY_SEPARATOR = "|"

/** Android's mode for emptying a file before writing. */
private const val WRITE_EMPTIED = "wt"

/** Remembers which photos this app saved, in any folder. */
class SavedPhotos(context: Context) {
    private val resolver = context.contentResolver
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private val unfinished: Set<String>
        get() = preferences.getStringSet(UNFINISHED, null).orEmpty()

    /** Whether [photo] was saved and is still on the phone. */
    fun contains(camera: SavedCamera, photo: Photo): Boolean {
        val uri = preferences.getString(key(camera, photo), null)?.toUri() ?: return false
        return storage {
            try {
                if (uri.authority == MediaStore.AUTHORITY) isInMediaStore(uri) else isInFolder(uri)
            } catch (_: SecurityException) {
                false // The app was reinstalled or lost access.
            }
        }
    }

    fun add(camera: SavedCamera, photo: Photo, uri: Uri) {
        preferences.edit {
            putString(key(camera, photo), uri.toString())
            putStringSet(UNFINISHED, unfinished - uri.toString())
        }
    }

    /** Remembers a file in a chosen folder until it's complete. */
    fun addUnfinished(uri: Uri) {
        preferences.edit { putStringSet(UNFINISHED, unfinished + uri.toString()) }
    }

    /** Files on a missing SD card are remembered for next time. */
    fun deleteUnfinished() {
        val toDelete = unfinished
        if (toDelete.isEmpty()) return
        val notDeleted = toDelete.filterNotTo(HashSet()) { uri -> delete(uri.toUri()) }
        if (notDeleted != toDelete) preferences.edit { putStringSet(UNFINISHED, notDeleted) }
    }

    private fun isInMediaStore(uri: Uri): Boolean {
        val columns = mutableListOf(MediaStore.MediaColumns.IS_PENDING)
        // Android 11 added the trash.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            columns += MediaStore.MediaColumns.IS_TRASHED
        }
        return resolver.query(uri, columns.toTypedArray(), null, null, null)?.use { row ->
            row.moveToFirst() && columns.indices.all { column -> row.getInt(column) == 0 }
        } ?: false
    }

    private fun isInFolder(uri: Uri): Boolean {
        try {
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val rows = resolver.query(uri, columns, null, null, null) ?: return false
            return rows.use { row -> row.moveToFirst() }
        } catch (_: IllegalArgumentException) {
            return false // How Android reports a missing file.
        }
    }

    /** Returns false if the file may only be out of reach. */
    private fun delete(uri: Uri): Boolean {
        try {
            return DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: IOException) {
            return isMissing(uri)
        } catch (_: RuntimeException) {
            return isMissing(uri)
        }
    }

    private fun isMissing(uri: Uri): Boolean {
        try {
            val folder =
                DocumentsContract.buildTreeDocumentUri(
                    uri.authority,
                    DocumentsContract.getTreeDocumentId(uri),
                )
            return resolver.canSaveTo(folder) && !isInFolder(uri)
        } catch (_: RuntimeException) {
            return false
        }
    }

    /** The camera's own IDs change every session. */
    private fun key(camera: SavedCamera, photo: Photo) = "${camera.ssid}$KEY_SEPARATOR${photo.key}"

    private companion object {
        const val PREFERENCES = "saved_photos"

        /** Can't clash with a photo's key, which has a [KEY_SEPARATOR]. */
        const val UNFINISHED = "unfinished_files"
    }
}

/** Stays the same in later sessions. */
val Photo.key: String
    get() = "$name$KEY_SEPARATOR$takenAt"

/** Android reports storage problems with many, mostly undocumented runtime exceptions. */
internal inline fun <T> storage(block: () -> T): T {
    try {
        return block()
    } catch (expected: RuntimeException) {
        throw CameraException.CannotSave(IOException(expected))
    }
}

internal fun ContentResolver.openEmptied(uri: Uri): OutputStream =
    storage { openOutputStream(uri, WRITE_EMPTIED) } ?: throw IOException("Can't open $uri")
