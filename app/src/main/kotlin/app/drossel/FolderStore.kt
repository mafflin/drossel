package app.drossel

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where new photos are saved. */
sealed interface SaveFolder {
    /** Short name, for example `Pictures/Drossel`. */
    fun name(resources: Resources): String

    /** Full path, only for showing it. */
    val path: String

    data object Default : SaveFolder {
        /** Within the phone's storage. */
        val relativePath = "${Environment.DIRECTORY_PICTURES}/Drossel"

        override fun name(resources: Resources) = relativePath

        override val path
            get() = "$phoneStorage/$relativePath"
    }

    /**
     * Chosen with Android's folder picker. Its ID looks like `primary:Pictures/Sony` or
     * `1A2B-3C4D:Sony`.
     */
    data class Chosen(val uri: Uri) : SaveFolder {
        private val id
            get() = DocumentsContract.getTreeDocumentId(uri)

        private val volume
            get() = id.substringBefore(':')

        private val folder
            get() =
                id.substringAfter(':', "").let {
                    // Some Android versions have a separate ID for the Documents folder.
                    if (volume == DOCUMENTS) "${Environment.DIRECTORY_DOCUMENTS}/$it".trimEnd('/')
                    else it
                }

        private val isOnPhone
            get() = volume == PHONE || volume == DOCUMENTS

        override fun name(resources: Resources) =
            if (isOnPhone) folder
            else "${resources.getString(R.string.sd_card)}/$folder".trimEnd('/')

        override val path
            get() = "${if (isOnPhone) phoneStorage else "/storage/$volume"}/$folder".trimEnd('/')
    }

    private companion object {
        /**
         * Android's names for the phone's own storage and its Documents folder. Others are SD
         * cards.
         */
        const val PHONE = "primary"
        const val DOCUMENTS = "home"

        @Suppress("DEPRECATION") // Apps shouldn't open files there, but showing the path is fine.
        val phoneStorage: String
            get() = Environment.getExternalStorageDirectory().path
    }
}

/** Remembers where the user wants new photos. */
class FolderStore(context: Context) {
    private val resolver = context.contentResolver
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _folder = MutableStateFlow(load())
    val folder: StateFlow<SaveFolder> = _folder.asStateFlow()

    /**
     * Uses the folder that Android's picker returned. Returns false if it isn't on the phone or its
     * SD card: cloud folders need internet, which the camera's Wi-Fi doesn't have.
     */
    fun choose(uri: Uri): Boolean {
        if (uri.authority != LOCAL_FILES) return false
        try {
            // Access to earlier folders is kept, to recognise the photos saved there.
            resolver.takePersistableUriPermission(uri, READ_AND_WRITE)
        } catch (_: SecurityException) {
            return false
        }
        preferences.edit { putString(KEY, uri.toString()) }
        _folder.value = SaveFolder.Chosen(uri)
        return true
    }

    fun useDefault() {
        preferences.edit { remove(KEY) }
        _folder.value = SaveFolder.Default
    }

    private fun load(): SaveFolder =
        preferences.getString(KEY, null)?.let { SaveFolder.Chosen(it.toUri()) }
            ?: SaveFolder.Default

    private companion object {
        const val KEY = "folder"
        const val LOCAL_FILES = "com.android.externalstorage.documents"
        const val READ_AND_WRITE =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
