package app.drossel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The selection in Browse all. Survives rotating the phone, but not Android closing the app. */
class PhotoChoice {
    var showsOnlyNew by mutableStateOf(false)
        private set

    var isSelecting by mutableStateOf(false)
        private set

    var ids by mutableStateOf(emptySet<String>())
        private set

    /** Clears the selection, because some of it may be hidden now. */
    fun filter(showsOnlyNew: Boolean) {
        if (showsOnlyNew != this.showsOnlyNew) ids = emptySet()
        this.showsOnlyNew = showsOnlyNew
    }

    fun start() {
        isSelecting = true
    }

    fun set(ids: Set<String>, areSelected: Boolean) {
        this.ids = if (areSelected) this.ids + ids else this.ids - ids
        isSelecting = true
    }

    fun stop() {
        isSelecting = false
        ids = emptySet()
    }
}
