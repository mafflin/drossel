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

/** Remembers which photos this app saved, and where. Shared by all folders. */
class SavedPhotos(context: Context) {
    private val resolver = context.contentResolver
    private val preferences = context.getSharedPreferences("saved_photos", Context.MODE_PRIVATE)

    /** True if [photo] was saved before and is still on the phone. */
    fun contains(camera: SavedCamera, photo: Photo): Boolean {
        val uri = preferences.getString(key(camera, photo), null)?.toUri() ?: return false
        return storage {
            try {
                if (uri.authority == MediaStore.AUTHORITY) isInMediaStore(uri) else isInFolder(uri)
            } catch (_: SecurityException) {
                false // The app was reinstalled or lost access, so the photo no longer counts as
                // ours.
            }
        }
    }

    private fun isInMediaStore(uri: Uri): Boolean {
        val columns =
            listOfNotNull(
                MediaStore.MediaColumns.IS_PENDING,
                // The trash arrived in Android 11.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    MediaStore.MediaColumns.IS_TRASHED
                else null,
            )
        return resolver.query(uri, columns.toTypedArray(), null, null, null)?.use { row ->
            row.moveToFirst() && columns.indices.all { row.getInt(it) == 0 }
        } ?: false
    }

    private fun isInFolder(uri: Uri): Boolean =
        try {
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            resolver.query(uri, columns, null, null, null)?.use { it.moveToFirst() } ?: false
        } catch (_: IllegalArgumentException) {
            false // How Android reports a missing file.
        }

    /** Remembers [photo], which is now complete. */
    fun add(camera: SavedCamera, photo: Photo, uri: Uri) = preferences.edit {
        putString(key(camera, photo), uri.toString())
        putStringSet(UNFINISHED, unfinished - uri.toString())
    }

    private val unfinished: Set<String>
        get() = preferences.getStringSet(UNFINISHED, null).orEmpty()

    /** Remembers a file in a chosen folder until it's complete. */
    fun addUnfinished(uri: Uri) = preferences.edit {
        putStringSet(UNFINISHED, unfinished + uri.toString())
    }

    /**
     * Deletes files that were cut off because saving failed or the app was killed. Those on an SD
     * card that isn't there are kept in mind for next time.
     */
    fun deleteUnfinished() {
        val before = unfinished
        if (before.isEmpty()) return
        val left = before.filterNotTo(HashSet()) { delete(it.toUri()) }
        if (left != before) preferences.edit { putStringSet(UNFINISHED, left) }
    }

    /** Returns true if the file is gone for sure, not just out of reach. */
    private fun delete(uri: Uri): Boolean =
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: IOException) {
            isMissing(uri)
        } catch (_: RuntimeException) {
            isMissing(uri)
        }

    private fun isMissing(uri: Uri): Boolean =
        try {
            val folder =
                DocumentsContract.buildTreeDocumentUri(
                    uri.authority,
                    DocumentsContract.getTreeDocumentId(uri),
                )
            resolver.canSaveTo(folder) && !isInFolder(uri)
        } catch (_: RuntimeException) {
            false
        }

    /** The camera's own IDs change every session, so they can't be used here. */
    private fun key(camera: SavedCamera, photo: Photo) = "${camera.ssid}|${photo.key}"

    private companion object {
        /** Can't be mistaken for a photo, because those have a `|`. */
        const val UNFINISHED = "unfinished_files"
    }
}

/** Recognises the same photo in a later session. */
val Photo.key: String
    get() = "$name|$takenAt"

/**
 * Android reports storage problems with all kinds of runtime exceptions, few of them documented.
 */
internal inline fun <T> storage(block: () -> T): T =
    try {
        block()
    } catch (e: RuntimeException) {
        throw CameraException.CannotSave(IOException(e))
    }

/** Opens [uri] for writing, without what an earlier try may have left in it. */
internal fun ContentResolver.openEmptied(uri: Uri): OutputStream =
    storage { openOutputStream(uri, WRITE_EMPTIED) } ?: throw IOException("Can't open $uri")

/** Android's code for writing to a file after emptying it. */
private const val WRITE_EMPTIED = "wt"
