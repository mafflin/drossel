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

sealed interface SaveFolder {
    /** For example `Pictures/Drossel`. */
    fun findName(resources: Resources): String

    data object Default : SaveFolder {
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$APP_FOLDER"

        override fun findName(resources: Resources) = relativePath
    }

    /** From Android's folder picker. IDs look like `primary:Pictures/Sony` or `1A2B-3C4D:Sony`. */
    data class Chosen(val uri: Uri) : SaveFolder {
        private val id
            get() = DocumentsContract.getTreeDocumentId(uri)

        private val volume
            get() = id.substringBefore(VOLUME_SEPARATOR)

        private val folder: String
            get() {
                val name = id.substringAfter(VOLUME_SEPARATOR, missingDelimiterValue = "")
                if (volume != DOCUMENTS) return name
                // Some Android versions have a separate ID for it.
                return joinPath(Environment.DIRECTORY_DOCUMENTS, name)
            }

        private val isOnPhone
            get() = volume == PHONE || volume == DOCUMENTS

        override fun findName(resources: Resources) =
            if (isOnPhone) {
                folder
            } else {
                joinPath(resources.getString(R.string.sd_card), folder)
            }
    }

    private companion object {
        const val APP_FOLDER = "Drossel"

        /** Android's volume names. Any others are SD cards. */
        const val PHONE = "primary"
        const val DOCUMENTS = "home"
        const val VOLUME_SEPARATOR = ':'
        const val PATH_SEPARATOR = '/'

        /** [folder] is empty for the root itself. */
        fun joinPath(root: String, folder: String) =
            "$root$PATH_SEPARATOR$folder".trimEnd(PATH_SEPARATOR)
    }
}

class FolderStore(context: Context) {
    private val resolver = context.contentResolver
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val _folder = MutableStateFlow(load())
    val folder: StateFlow<SaveFolder> = _folder.asStateFlow()

    /** Returns false for cloud folders, because the camera's Wi-Fi has no internet. */
    fun choose(uri: Uri): Boolean {
        if (uri.authority != LOCAL_FILES) return false
        try {
            // Earlier folders stay accessible, to recognise photos saved there.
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
        preferences.getString(KEY, null)?.let { uri -> SaveFolder.Chosen(uri.toUri()) }
            ?: SaveFolder.Default

    private companion object {
        const val PREFERENCES = "settings"
        const val KEY = "folder"
        const val LOCAL_FILES = "com.android.externalstorage.documents"
        const val READ_AND_WRITE =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
