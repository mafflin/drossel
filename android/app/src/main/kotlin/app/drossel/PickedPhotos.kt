package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import kotlin.time.Duration
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Problems that go away once the camera is back. */
private val LOST_CAMERA = setOf(Problem.DISCONNECTED, Problem.WIFI, Problem.NO_ANSWER)

data class Fetch(
    val camera: SavedCamera,
    val step: Step = Step.JOIN,
    val problem: Problem? = null,
    val items: List<PhotoItem> = emptyList(),
    /** The camera can't send RAW photos. */
    val skippedRaw: Int = 0,
    /** Other photos that are only offered as small copies. */
    val skippedSmall: Int = 0,
    val received: Long = 0,
    val total: Long? = null,
) {
    /** Without photos that were already on the phone. */
    val wanted: Int
        get() = items.size - count(PhotoStatus.ALREADY_SAVED)

    /** Whether trying again goes on here, instead of checking what's open on the camera. */
    val canContinue: Boolean
        get() {
            val hasLostCamera = problem in LOST_CAMERA
            return problem?.keepsConnection == true || (hasLostCamera && items.isNotEmpty())
        }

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

    fun count(status: PhotoStatus): Int = items.count { photoItem -> photoItem.status == status }
}

/** Saves the photos picked on the camera. */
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
     * Joins the camera's Wi-Fi if there's no [link] yet. Call it again to retry. Photos saved
     * before are skipped, but still count as saved.
     */
    suspend fun fetch(camera: SavedCamera, link: CameraLink? = null) {
        if (link != null) session.adopt(link)
        val savedEarlier =
            _state.value
                ?.takeIf { fetch -> fetch.camera.ssid == camera.ssid }
                ?.items
                .orEmpty()
                .filter { photoItem -> photoItem.status == PhotoStatus.SAVED }
                .mapTo(HashSet()) { photoItem -> photoItem.photo.key }
        // Keep the old items until there's a new list, for a second retry.
        _state.update { oldFetch ->
            val oldItems = oldFetch?.items?.takeIf { savedEarlier.isNotEmpty() }
            Fetch(camera, firstStep(link), items = oldItems.orEmpty())
        }
        try {
            run(camera, savedEarlier)
        } catch (e: CameraException) {
            stop(session.findProblem(e, whileConnected = _state.value?.step == Step.SAVE))
        }
    }

    /** Keeps showing the result. */
    fun disconnect() = session.disconnect()

    /** Also forgets the result. Cancel [fetch] first. */
    fun close() {
        session.disconnect()
        _state.value = null
    }

    private suspend fun run(camera: SavedCamera, savedEarlier: Set<String>) {
        if (!library.isAvailable()) return stop(Problem.FOLDER)
        if (!session.join(camera)) return stop(Problem.WIFI)

        change { fetch -> fetch.copy(step = Step.FIND) }
        session.find()

        change { fetch -> fetch.copy(step = Step.LIST) }
        val picked = session.camera.fetchPickedPhotos().sortedByDescending(Photo::takenAt)
        val problem = problemWith(picked)
        if (problem != null) return stop(problem)

        val [photos, skipped] = picked.partition { photo -> photo.original != null }
        val items = photos.map { photo ->
            PhotoItem(photo, findStatus(camera, photo, savedEarlier))
        }
        show(items, skipped)
        saveWaiting(camera, items)
        if (_state.value?.count(PhotoStatus.FAILED) != 0) return stop(Problem.SOME_FAILED)
        finish()
    }

    private fun problemWith(picked: List<Photo>): Problem? =
        when {
            picked.isEmpty() -> Problem.NOTHING_PICKED
            picked.areSmallCopies() -> Problem.SMALL_COPIES
            picked.all { photo -> photo.original == null } -> Problem.ONLY_RAW
            else -> null
        }

    private suspend fun findStatus(camera: SavedCamera, photo: Photo, savedEarlier: Set<String>) =
        when {
            photo.key in savedEarlier -> PhotoStatus.SAVED
            library.isSaved(camera, photo) -> PhotoStatus.ALREADY_SAVED
            else -> PhotoStatus.WAITING
        }

    private fun show(items: List<PhotoItem>, skipped: List<Photo>) {
        val [raw, small] = skipped.partition(Photo::isRaw)
        change { fetch ->
            fetch.copy(
                step = Step.SAVE,
                items = items,
                skippedRaw = raw.size,
                skippedSmall = small.size,
            )
        }
    }

    private suspend fun saveWaiting(camera: SavedCamera, items: List<PhotoItem>) {
        val waiting = items.filter { photoItem -> photoItem.status == PhotoStatus.WAITING }
        if (waiting.isNotEmpty()) session.camera.startTransfer()
        coroutineScope {
            launch { loadThumbnails(items.map(PhotoItem::photo)) }
            for (photoItem in waiting) save(camera, photoItem.photo)
        }
    }

    private suspend fun finish() {
        try {
            session.camera.finishTransfer()
        } catch (_: CameraException.Unreachable) {
            // It may switch off its Wi-Fi before answering.
        }
        session.disconnect()
        change { fetch -> fetch.copy(step = Step.DONE) }
    }

    private suspend fun save(camera: SavedCamera, photo: Photo) {
        change { fetch -> fetch.copy(received = 0, total = photo.original?.size) }
        setStatus(photo, PhotoStatus.SAVING)
        val isSaved =
            session.save(camera, photo) { received, total ->
                change { fetch -> fetch.copy(received = received, total = total) }
            }
        setStatus(photo, if (isSaved) PhotoStatus.SAVED else PhotoStatus.FAILED)
    }

    /** Takes turns with the downloads. */
    private suspend fun loadThumbnails(photos: List<Photo>) {
        for (photo in photos) {
            try {
                val thumbnail = Thumbnail(session.loadThumbnail(photo) ?: continue)
                changeItem(photo) { photoItem -> photoItem.copy(thumbnail = thumbnail) }
            } catch (_: CameraException) {
                return // Real problems show up in the downloads.
            }
        }
    }

    private fun stop(problem: Problem) {
        if (!problem.keepsConnection) session.disconnect()
        change { fetch -> fetch.copy(problem = problem, items = fetch.items.withoutSaving()) }
    }

    private fun setStatus(photo: Photo, status: PhotoStatus) =
        changeItem(photo) { photoItem -> photoItem.copy(status = status) }

    private fun changeItem(photo: Photo, edit: (PhotoItem) -> PhotoItem) {
        change { fetch ->
            val newItems =
                fetch.items.map { photoItem ->
                    if (photoItem.photo.id == photo.id) edit(photoItem) else photoItem
                }
            fetch.copy(items = newItems)
        }
    }

    private fun change(edit: (Fetch) -> Fetch) = _state.update { fetch -> fetch?.let(edit) }
}
