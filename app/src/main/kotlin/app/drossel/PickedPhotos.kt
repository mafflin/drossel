package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One round of fetching picked photos, from joining the Wi-Fi to the last saved photo. */
data class Fetch(
    val camera: SavedCamera,
    val step: Step = Step.JOIN,
    /** If set, the fetch has stopped at [step]. */
    val problem: Problem? = null,
    val items: List<PhotoItem> = emptyList(),
    /** Picked RAW photos, which the camera can't send. */
    val skippedRaw: Int = 0,
    /** Other picked photos that the camera only offers as small copies. */
    val skippedSmall: Int = 0,
    val received: Long = 0,
    val total: Long? = null,
) {
    fun count(status: PhotoStatus): Int = items.count { it.status == status }

    /** Photos to save in this round, leaving out those that were on the phone before. */
    val wanted: Int
        get() = items.size - count(PhotoStatus.ALREADY_SAVED)

    val isRunning: Boolean
        get() = problem == null && step != Step.DONE

    val progress: SavingProgress
        get() =
            SavingProgress(
                finished = count(PhotoStatus.SAVED) + count(PhotoStatus.FAILED),
                wanted = wanted,
                received = received,
                size = total.takeIf { count(PhotoStatus.SAVING) > 0 },
            )
}

/** Fetches the photos picked on the camera and saves them, without asking anything. */
class PickedPhotos(
    wifi: CameraWifi,
    private val library: PhotoLibrary,
    patience: Duration = PATIENCE,
    retryDelay: Duration = RETRY_DELAY,
) {
    private val _state = MutableStateFlow<Fetch?>(null)
    val state: StateFlow<Fetch?> = _state.asStateFlow()

    private val session = CameraSession(wifi, library, patience, retryDelay)

    /**
     * Fetches the picked photos from [camera]. To retry after a problem, call it again: photos that
     * were saved are skipped, but still count as saved.
     */
    suspend fun fetch(camera: SavedCamera) {
        val savedEarlier =
            _state.value
                ?.takeIf { it.camera.ssid == camera.ssid }
                ?.items
                .orEmpty()
                .filter { it.status == PhotoStatus.SAVED }
                .mapTo(HashSet()) { it.photo.key }
        // Keep the old items until there's a new list, so a second retry still knows them.
        _state.update { old ->
            Fetch(camera, items = old?.items?.takeIf { savedEarlier.isNotEmpty() }.orEmpty())
        }
        try {
            run(camera, savedEarlier)
        } catch (e: CameraException) {
            stop(session.problem(e, whileConnected = _state.value?.step == Step.SAVE))
        }
    }

    /** Leaves the camera's Wi-Fi, but still shows how the current round went. */
    fun disconnect() = session.disconnect()

    /** Leaves the camera's Wi-Fi and forgets the current round. Cancel [fetch] first. */
    fun close() {
        session.disconnect()
        _state.value = null
    }

    private suspend fun run(camera: SavedCamera, savedEarlier: Set<String>) {
        if (!library.isAvailable()) return stop(Problem.FOLDER)
        if (!session.join(camera)) return stop(Problem.WIFI)

        change { it.copy(step = Step.FIND) }
        session.find()

        change { it.copy(step = Step.LIST) }
        val picked = session.camera.pickedPhotos().sortedByDescending { it.takenAt }
        if (picked.isEmpty()) return stop(Problem.NOTHING_PICKED)
        if (picked.areSmallCopies()) return stop(Problem.SMALL_COPIES)
        val [photos, skipped] = picked.partition { it.original != null }
        if (photos.isEmpty()) return stop(Problem.ONLY_RAW)

        val items = photos.map { photo ->
            val status =
                when {
                    photo.key in savedEarlier -> PhotoStatus.SAVED
                    library.isSaved(camera, photo) -> PhotoStatus.ALREADY_SAVED
                    else -> PhotoStatus.WAITING
                }
            PhotoItem(photo, status)
        }
        val [raw, small] = skipped.partition { it.isRaw }
        change {
            it.copy(
                step = Step.SAVE,
                items = items,
                skippedRaw = raw.size,
                skippedSmall = small.size,
            )
        }
        if (items.any { it.status == PhotoStatus.WAITING }) session.camera.startTransfer()

        coroutineScope {
            loadThumbnails(photos)
            for (item in items) {
                if (item.status == PhotoStatus.WAITING) save(camera, item.photo)
            }
        }

        if (_state.value?.count(PhotoStatus.FAILED) != 0) return stop(Problem.SOME_FAILED)
        try {
            session.camera.finishTransfer()
        } catch (_: CameraException.Unreachable) {
            // It may switch off its Wi-Fi before answering. Everything is saved, so that's fine.
        }
        session.disconnect()
        change { it.copy(step = Step.DONE) }
    }

    private suspend fun save(camera: SavedCamera, photo: Photo) {
        change { it.copy(received = 0, total = photo.original?.size) }
        setStatus(photo, PhotoStatus.SAVING)
        val saved =
            session.save(camera, photo) { received, total ->
                change { it.copy(received = received, total = total) }
            }
        setStatus(photo, if (saved) PhotoStatus.SAVED else PhotoStatus.FAILED)
    }

    /** Runs next to the downloads. The camera handles one request at a time, so they take turns. */
    private fun CoroutineScope.loadThumbnails(photos: List<Photo>) = launch {
        for (photo in photos) {
            try {
                val thumbnail = Thumbnail(session.thumbnail(photo) ?: continue)
                changeItem(photo) { it.copy(thumbnail = thumbnail) }
            } catch (_: CameraException) {
                return@launch // Nice to have. A real problem shows up in the downloads.
            }
        }
    }

    private fun stop(problem: Problem) {
        if (!problem.keepsConnection) session.disconnect()
        change { it.copy(problem = problem, items = it.items.withoutSaving()) }
    }

    private fun setStatus(photo: Photo, status: PhotoStatus) =
        changeItem(photo) { it.copy(status = status) }

    private fun changeItem(photo: Photo, edit: (PhotoItem) -> PhotoItem) = change { fetch ->
        fetch.copy(items = fetch.items.map { if (it.photo.id == photo.id) edit(it) else it })
    }

    private fun change(edit: (Fetch) -> Fetch) = _state.update { it?.let(edit) }
}
