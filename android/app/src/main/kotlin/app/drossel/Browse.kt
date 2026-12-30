package app.drossel

import drossel.camera.Photo
import kotlin.time.Duration

data class Transfer(
    /** In the order they're saved. */
    val ids: List<String>,
    val isRunning: Boolean = false,
    /** Bytes of the current photo. */
    val received: Long = 0,
    /** Rough, and null at first. */
    val timeLeft: Duration? = null,
)

/** What the screen shows of [BrowsePhotos]. */
data class Browse(
    val camera: SavedCamera,
    /** [Step.DONE] once all photos are listed. */
    val step: Step = Step.JOIN,
    val problem: Problem? = null,
    /** Newest first, without photos that have no original, such as RAW. */
    val items: List<PhotoItem> = emptyList(),
    /** Whether photos without an original were left out. */
    val hasHidden: Boolean = false,
    val transfer: Transfer? = null,
    val isConnected: Boolean = false,
    /** Waiting for the camera to close Send to Smartphone. */
    val isFinishing: Boolean = false,
) {
    val isLoading: Boolean
        get() = problem == null && step != Step.DONE

    val isSaving: Boolean
        get() = transfer?.isRunning == true

    /** [items] are still from before the camera was lost. */
    val isReconnecting: Boolean
        get() = isLoading && transfer != null

    /** Whether every photo was tried, even if some failed. */
    val hasFinished: Boolean
        get() = step == Step.DONE && problem == null && count(PhotoStatus.WAITING) == 0

    private val inTransfer: List<PhotoItem> by lazy {
        val ids = transfer?.ids.orEmpty().toSet()
        if (ids.isEmpty()) emptyList() else items.filter { photoItem -> photoItem.photo.id in ids }
    }

    val progress: SavingProgress
        get() {
            val current = items.firstOrNull { photoItem -> photoItem.status == PhotoStatus.SAVING }
            return SavingProgress(
                finished = count(PhotoStatus.SAVED) + count(PhotoStatus.FAILED),
                wanted = transfer?.ids?.size ?: 0,
                received = transfer?.received ?: 0,
                size = current?.photo?.original?.size,
            )
        }

    /** Only counts the current transfer. */
    fun count(status: PhotoStatus): Int = inTransfer.count { photoItem ->
        photoItem.status == status
    }

    /** Null once there's nothing left to save. */
    fun nextWaiting(): Photo? {
        val waiting =
            items
                .filter { photoItem -> photoItem.status == PhotoStatus.WAITING }
                .associateBy { photoItem -> photoItem.photo.id }
        return transfer?.ids?.firstNotNullOfOrNull { id -> waiting[id]?.photo }
    }

    fun withStatus(ids: Set<String>, status: PhotoStatus): Browse {
        val newItems = items.map { photoItem ->
            if (photoItem.photo.id in ids) photoItem.copy(status = status) else photoItem
        }
        return copy(items = newItems)
    }

    /** Adds the photos that can be saved to the transfer, or to a new one if it has ended. */
    fun withAdded(ids: Set<String>): Browse {
        val newItems = items.filter { photoItem -> photoItem.photo.id in ids && photoItem.canSave }
        if (newItems.isEmpty()) return this
        val newIds = newItems.map { photoItem -> photoItem.photo.id }
        val unfinished = transfer?.takeIf { current -> current.isRunning || problem != null }
        val extended = unfinished ?: Transfer(emptyList())
        val allIds = (extended.ids + newIds).distinct()
        return copy(transfer = extended.copy(ids = allIds))
            .withStatus(newIds.toSet(), PhotoStatus.WAITING)
    }

    /** Continues the transfer with [listed] photos, whose IDs have changed. */
    fun resumedWith(listed: List<PhotoItem>): Browse {
        val interruptedIds = transfer?.ids.orEmpty().toSet()
        val interruptedStatuses =
            items
                .filter { photoItem -> photoItem.photo.id in interruptedIds }
                .associate { photoItem -> photoItem.photo.key to photoItem.status }
        val resumedItems = listed.map { photoItem ->
            photoItem.resumedAfter(interruptedStatuses[photoItem.photo.key])
        }
        val newIds =
            resumedItems
                .filter { photoItem -> photoItem.photo.key in interruptedStatuses }
                .map { photoItem -> photoItem.photo.id }
        // Empty with another card.
        val resumedTransfer = if (newIds.isEmpty()) null else Transfer(newIds)
        return Browse(camera, Step.DONE, items = resumedItems, transfer = resumedTransfer)
    }
}

/** [interrupted] is null if the photo wasn't in the transfer. */
private fun PhotoItem.resumedAfter(interrupted: PhotoStatus?): PhotoItem {
    if (interrupted == null) return this
    val mustSave = interrupted != PhotoStatus.SAVED && status == PhotoStatus.NEW
    return copy(status = if (mustSave) PhotoStatus.WAITING else PhotoStatus.SAVED)
}
