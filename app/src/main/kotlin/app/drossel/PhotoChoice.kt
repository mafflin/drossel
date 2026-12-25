package app.drossel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What the user is choosing in Browse all. Kept with the photos it's about, so it survives rotating
 * the phone, but can't turn up again after Android closed the app.
 */
class PhotoChoice {
    var onlyNew by mutableStateOf(false)
        private set

    var isSelecting by mutableStateOf(false)
        private set

    var ids by mutableStateOf(emptySet<String>())
        private set

    /** Also clears the selection, because some of it may no longer be visible. */
    fun filter(onlyNew: Boolean) {
        if (onlyNew != this.onlyNew) ids = emptySet()
        this.onlyNew = onlyNew
    }

    fun start() {
        isSelecting = true
    }

    fun set(ids: Set<String>, on: Boolean) {
        this.ids = if (on) this.ids + ids else this.ids - ids
        isSelecting = true
    }

    fun stop() {
        isSelecting = false
        ids = emptySet()
    }
}
