package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import java.time.LocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Photos the user chose to save, in one go or added along the way. */
data class Transfer(
    /** IDs of the photos, in the order they're saved. */
    val ids: List<String>,
    val isRunning: Boolean = false,
    /** Bytes of the current photo. */
    val received: Long = 0,
    /** Rough, and null until there's something to go by. */
    val timeLeft: Duration? = null,
)

/** Everything on a camera's card, and what's being saved from it. */
data class Browse(
    val camera: SavedCamera,
    /** [Step.DONE] once all photos are listed. */
    val step: Step = Step.JOIN,
    /** If set, connecting, listing or saving has stopped. */
    val problem: Problem? = null,
    /** Newest first, without photos that the camera has no original of, such as RAW. */
    val items: List<PhotoItem> = emptyList(),
    /** True if such photos were left out. */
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

    /** Connecting again after the camera was lost. The photos shown are from before. */
    val isReconnecting: Boolean
        get() = isLoading && transfer != null

    private val inTransfer: List<PhotoItem> by lazy {
        val ids = transfer?.ids.orEmpty().toSet()
        if (ids.isEmpty()) emptyList() else items.filter { it.photo.id in ids }
    }

    /** Counts photos of the current transfer only. */
    fun count(status: PhotoStatus): Int = inTransfer.count { it.status == status }

    val progress: SavingProgress
        get() =
            SavingProgress(
                finished = count(PhotoStatus.SAVED) + count(PhotoStatus.FAILED),
                wanted = transfer?.ids?.size ?: 0,
                received = transfer?.received ?: 0,
                size = items.firstOrNull { it.status == PhotoStatus.SAVING }?.photo?.original?.size,
            )
}

/** Shows the whole card, and saves what the user chooses. Call it from one thread only. */
class BrowsePhotos(
    wifi: CameraWifi,
    private val library: PhotoLibrary,
    patience: Duration = PATIENCE,
    retryDelay: Duration = RETRY_DELAY,
) {
    private val session =
        CameraSession(wifi, library, patience, retryDelay) {
            change { it.copy(isConnected = false) }
        }
    private val _state = MutableStateFlow<Browse?>(null)
    val state: StateFlow<Browse?> = _state.asStateFlow()

    /** One thumbnail at a time, so that listing and saving never wait for more than one. */
    private val oneThumbnail = Mutex()

    /** True if the photos of [camera] are listed and it's still connected. */
    fun isOpen(camera: SavedCamera): Boolean =
        session.isUp &&
            _state.value?.let { it.camera.ssid == camera.ssid && it.step == Step.DONE } == true

    /** Shows the new name if this camera's photos are listed. */
    fun rename(ssid: String, name: String) = change {
        if (it.camera.ssid == ssid) it.copy(camera = it.camera.renamed(name)) else it
    }

    /**
     * Connects to [camera] and lists its photos. To retry after a problem, call it again: a
     * transfer that was interrupted is kept. Afterwards, call [transfer] to continue it.
     */
    suspend fun open(camera: SavedCamera) {
        val before = _state.value?.takeIf { it.camera.ssid == camera.ssid && it.transfer != null }
        _state.value = before?.copy(step = Step.JOIN, problem = null) ?: Browse(camera)
        try {
            list(camera, before)
        } catch (_: SmallCopies) {
            change { it.copy(items = emptyList()) }
            stop(Problem.SMALL_COPIES)
        } catch (e: CameraException) {
            stop(session.problem(e, whileConnected = _state.value?.items?.isNotEmpty() == true))
        }
    }

    /** The camera only offers reduced copies of its photos. */
    private class SmallCopies : Exception()

    private suspend fun list(camera: SavedCamera, before: Browse?) {
        if (!library.isAvailable()) return stop(Problem.FOLDER)
        if (!session.join(camera)) return stop(Problem.WIFI)
        change { it.copy(step = Step.FIND, isConnected = true) }
        session.find()
        change { it.copy(step = Step.LIST) }

        var all = emptyList<Photo>()
        var items = emptyList<PhotoItem>()
        session.camera.allPhotos().collect { page ->
            all += page
            items =
                (items +
                        page
                            .filter { it.original != null }
                            .map { PhotoItem(it, status(camera, it)) })
                    .sortedWith(NEWEST_FIRST)
            // Soon enough to say so quickly, but not because of a single odd photo.
            if (all.size >= ENOUGH_TO_JUDGE) refuseSmallCopies(all)
            // When reconnecting, the old photos stay until all new ones are there.
            if (before == null) change { it.copy(items = items) }
        }
        refuseSmallCopies(all)
        val hasHidden = items.size < all.size
        change {
            (if (before == null) it.copy(step = Step.DONE) else resume(before, items)).copy(
                hasHidden = hasHidden
            )
        }
    }

    private fun refuseSmallCopies(photos: List<Photo>) {
        if (photos.any { it.isOriginalWithheld } && photos.none { it.original != null })
            throw SmallCopies()
    }

    private suspend fun status(camera: SavedCamera, photo: Photo) =
        if (library.isSaved(camera, photo)) PhotoStatus.ALREADY_SAVED else PhotoStatus.NEW

    /**
     * The camera gives photos new IDs every time, so finds those of the interrupted transfer again.
     */
    private fun resume(before: Browse, items: List<PhotoItem>): Browse {
        val transfer = before.transfer!!
        val oldIds = transfer.ids.toSet()
        val old =
            before.items.filter { it.photo.id in oldIds }.associate { it.photo.key to it.status }
        val now = items.map { item ->
            when (old[item.photo.key]) {
                null -> item
                PhotoStatus.SAVED -> item.copy(status = PhotoStatus.SAVED)
                else ->
                    item.copy(
                        status =
                            if (item.status == PhotoStatus.NEW) PhotoStatus.WAITING
                            else PhotoStatus.SAVED
                    )
            }
        }
        val ids = now.filter { it.photo.key in old }.map { it.photo.id }
        val transferNow = if (ids.isEmpty()) null else Transfer(ids) // Empty with another card.
        return Browse(
            before.camera,
            Step.DONE,
            items = now,
            transfer = transferNow,
            isConnected = session.isUp,
        )
    }

    /**
     * Adds photos to the transfer, or starts a new one. Then call [transfer], unless it's running.
     */
    fun add(ids: Set<String>) = change { browse ->
        val new = browse.items.filter { it.photo.id in ids && it.canSave }
        if (new.isEmpty()) return@change browse
        val newIds = new.map { it.photo.id }
        val current = browse.transfer?.takeIf { it.isRunning || browse.problem != null }
        browse
            .copy(
                transfer =
                    (current ?: Transfer(emptyList())).let {
                        it.copy(ids = (it.ids + newIds).distinct())
                    }
            )
            .withStatus(newIds.toSet(), PhotoStatus.WAITING)
    }

    /** Makes the failed photos wait for another try. */
    fun retryFailed() = change { browse ->
        browse.copy(
            problem = null,
            items =
                browse.items.map {
                    if (it.status == PhotoStatus.FAILED) it.copy(status = PhotoStatus.WAITING)
                    else it
                },
        )
    }

    /** Saves the waiting photos, including those added meanwhile. */
    suspend fun transfer() {
        val camera =
            _state.value?.takeIf { it.transfer != null && it.step == Step.DONE }?.camera ?: return
        change { it.copy(problem = null, transfer = it.transfer?.copy(isRunning = true)) }
        try {
            if (!library.isAvailable()) return stop(Problem.FOLDER)
            val clock = Clock()
            while (true) {
                val photo = next() ?: break
                save(camera, photo, clock)
            }
            if (_state.value?.count(PhotoStatus.FAILED) != 0) return stop(Problem.SOME_FAILED)
            change { it.copy(transfer = it.transfer?.copy(isRunning = false)) }
        } catch (e: CameraException) {
            stop(session.problem(e, whileConnected = true))
        }
    }

    private fun next(): Photo? =
        _state.value?.let { browse ->
            val waiting =
                browse.items.filter { it.status == PhotoStatus.WAITING }.associateBy { it.photo.id }
            browse.transfer?.ids?.firstNotNullOfOrNull { waiting[it]?.photo }
        }

    private suspend fun save(camera: SavedCamera, photo: Photo, clock: Clock) {
        val id = setOf(photo.id)
        change {
            it.withStatus(id, PhotoStatus.SAVING).copy(transfer = it.transfer?.copy(received = 0))
        }
        val saved =
            session.save(camera, photo) { received, _ ->
                change {
                    it.copy(
                        transfer =
                            it.transfer?.copy(
                                received = received,
                                timeLeft = clock.timeLeft(it, received),
                            )
                    )
                }
            }
        if (saved) clock.finished += photo.original?.size ?: 0
        change { it.withStatus(id, if (saved) PhotoStatus.SAVED else PhotoStatus.FAILED) }
    }

    /** Guesses the time left from the speed so far. */
    private class Clock {
        private val start = TimeSource.Monotonic.markNow()
        var finished = 0L

        fun timeLeft(browse: Browse, received: Long): Duration? {
            val done = finished + received
            val elapsed = start.elapsedNow()
            if (done < ENOUGH_BYTES || elapsed < ENOUGH_TIME) return null
            val open = listOf(PhotoStatus.WAITING, PhotoStatus.SAVING)
            val left =
                browse.items.sumOf { if (it.status in open) it.photo.original?.size ?: 0 else 0 } -
                    received
            return elapsed * (left.coerceAtLeast(0).toDouble() / done)
        }
    }

    /** Drops what isn't saved yet. Cancel [transfer] first. */
    fun cancelTransfer() = change { browse ->
        val open = listOf(PhotoStatus.WAITING, PhotoStatus.SAVING, PhotoStatus.FAILED)
        browse.copy(
            problem = null,
            transfer = null,
            items =
                browse.items.map {
                    if (it.status in open) it.copy(status = PhotoStatus.NEW) else it
                },
        )
    }

    /** A small JPEG, or null if the camera has none. */
    suspend fun thumbnail(photo: Photo): ByteArray? {
        delay(SCROLLING_PAST)
        return oneThumbnail.withLock {
            try {
                if (session.isUp) session.thumbnail(photo) else null
            } catch (_: CameraException) {
                null // Nice to have. A real problem shows up when saving.
            }
        }
    }

    /** Closes Send to Smartphone on the camera and leaves its Wi-Fi. */
    suspend fun finish() {
        change { it.copy(isFinishing = true) }
        try {
            if (session.isUp) session.camera.finishTransfer()
        } catch (_: CameraException) {
            // It may switch off its Wi-Fi before answering.
        }
        close()
    }

    /** Leaves the camera's Wi-Fi, but still shows its photos and how the transfer went. */
    fun disconnect() {
        session.disconnect()
        change { it.copy(isConnected = false) }
    }

    /** Leaves the camera's Wi-Fi and forgets its photos. Cancel [open] and [transfer] first. */
    fun close() {
        session.disconnect()
        _state.value = null
    }

    private fun stop(problem: Problem) {
        if (!problem.keepsConnection) session.disconnect()
        change { browse ->
            browse.copy(
                problem = problem,
                isConnected = session.isUp,
                transfer = browse.transfer?.copy(isRunning = false),
                items = browse.items.withoutSaving(),
            )
        }
    }

    private fun Browse.withStatus(ids: Set<String>, status: PhotoStatus) =
        copy(items = items.map { if (it.photo.id in ids) it.copy(status = status) else it })

    private fun change(edit: (Browse) -> Browse) = _state.update { it?.let(edit) }

    private companion object {
        val NEWEST_FIRST =
            compareByDescending<PhotoItem> { it.photo.takenAt ?: LocalDateTime.MIN }
                .thenByDescending { it.photo.name }

        /**
         * With this many photos listed, a card with only small copies can be told from a single odd
         * photo.
         */
        const val ENOUGH_TO_JUDGE = 10

        /** Before this much has arrived, the speed says little about the time left. */
        const val ENOUGH_BYTES = 1_000_000
        val ENOUGH_TIME = 500.milliseconds

        /** Photos that are only scrolled past aren't worth a request. */
        val SCROLLING_PAST = 100.milliseconds
    }
}
