package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import java.time.LocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Call it from one thread only. */
class BrowsePhotos(
    wifi: CameraWifi,
    private val library: PhotoLibrary,
    patience: Duration = PATIENCE,
    retryDelay: Duration = RETRY_DELAY,
) {
    private val session =
        CameraSession(wifi, library, patience, retryDelay) {
            change { browse -> browse.copy(isConnected = false) }
        }
    private val _state = MutableStateFlow<Browse?>(null)
    val state: StateFlow<Browse?> = _state.asStateFlow()

    /** So that listing and saving never wait for more than one. */
    private val oneThumbnail = Mutex()

    /** Whether its photos are listed and it's still connected. */
    fun isOpen(camera: SavedCamera): Boolean =
        session.isUp &&
            _state.value?.let { browse ->
                browse.camera.ssid == camera.ssid && browse.step == Step.DONE
            } == true

    fun rename(ssid: String, name: String) = change { browse ->
        if (browse.camera.ssid == ssid) {
            browse.copy(camera = browse.camera.renamed(name))
        } else {
            browse
        }
    }

    /**
     * Joins the camera's Wi-Fi if there's no [link] yet. Call it again to retry after a problem. It
     * keeps an interrupted transfer, which [transfer] then continues.
     */
    suspend fun open(camera: SavedCamera, link: CameraLink? = null) {
        if (link != null) session.adopt(link)
        val interrupted =
            _state.value?.takeIf { browse ->
                browse.camera.ssid == camera.ssid && browse.transfer != null
            }
        _state.value =
            interrupted?.copy(step = Step.JOIN, problem = null) ?: Browse(camera, firstStep(link))
        try {
            list(camera, interrupted)
        } catch (_: SmallCopies) {
            change { browse -> browse.copy(items = emptyList()) }
            stop(Problem.SMALL_COPIES)
        } catch (e: CameraException) {
            stop(session.problem(e, whileConnected = _state.value?.items?.isNotEmpty() == true))
        }
    }

    /** Call [transfer] afterwards, unless it's running. */
    fun add(ids: Set<String>) = change { browse ->
        val newItems = browse.items.filter { item -> item.photo.id in ids && item.canSave }
        if (newItems.isEmpty()) return@change browse
        val newIds = newItems.map { item -> item.photo.id }
        val current =
            browse.transfer?.takeIf { transfer -> transfer.isRunning || browse.problem != null }
        val transfer = current ?: Transfer(emptyList())
        val allIds = (transfer.ids + newIds).distinct()
        browse
            .copy(transfer = transfer.copy(ids = allIds))
            .withStatus(newIds.toSet(), PhotoStatus.WAITING)
    }

    /** Call [transfer] afterwards. */
    fun retryFailed() = change { browse ->
        val failedIds = browse.items.filter { item -> item.status == PhotoStatus.FAILED }.ids()
        browse.copy(problem = null).withStatus(failedIds, PhotoStatus.WAITING)
    }

    /** Includes photos that are added meanwhile. */
    suspend fun transfer() {
        val current = _state.value ?: return
        if (current.transfer == null || current.step != Step.DONE) return
        val camera = current.camera
        change { browse ->
            browse.copy(problem = null, transfer = browse.transfer?.copy(isRunning = true))
        }
        try {
            if (!library.isAvailable()) return stop(Problem.FOLDER)
            val clock = TransferClock()
            while (true) {
                val photo = _state.value?.nextWaiting() ?: break
                save(camera, photo, clock)
            }
            if (_state.value?.count(PhotoStatus.FAILED) != 0) return stop(Problem.SOME_FAILED)
            change { browse -> browse.copy(transfer = browse.transfer?.copy(isRunning = false)) }
        } catch (e: CameraException) {
            stop(session.problem(e, whileConnected = true))
        }
    }

    /** Cancel [transfer] first. */
    fun cancelTransfer() = change { browse ->
        val unsaved = listOf(PhotoStatus.WAITING, PhotoStatus.SAVING, PhotoStatus.FAILED)
        browse.copy(
            problem = null,
            transfer = null,
            items =
                browse.items.map { item ->
                    if (item.status in unsaved) item.copy(status = PhotoStatus.NEW) else item
                },
        )
    }

    /** A JPEG, or null if the camera has none. */
    suspend fun thumbnail(photo: Photo): ByteArray? {
        delay(SCROLLING_PAST)
        return oneThumbnail.withLock {
            try {
                if (session.isUp) session.thumbnail(photo) else null
            } catch (_: CameraException) {
                null // Real problems show up when saving.
            }
        }
    }

    /** Also closes Send to Smartphone on the camera. */
    suspend fun finish() {
        change { browse -> browse.copy(isFinishing = true) }
        try {
            if (session.isUp) session.camera.finishTransfer()
        } catch (_: CameraException) {
            // It may switch off its Wi-Fi before answering.
        }
        close()
    }

    /** Keeps showing the photos and the transfer's result. */
    fun disconnect() {
        session.disconnect()
        change { browse -> browse.copy(isConnected = false) }
    }

    /** Also forgets the photos. Cancel [open] and [transfer] first. */
    fun close() {
        session.disconnect()
        _state.value = null
    }

    private class SmallCopies : Exception()

    private suspend fun list(camera: SavedCamera, interrupted: Browse?) {
        if (!library.isAvailable()) return stop(Problem.FOLDER)
        if (!session.join(camera)) return stop(Problem.WIFI)
        change { browse -> browse.copy(step = Step.FIND, isConnected = true) }
        session.find()
        change { browse -> browse.copy(step = Step.LIST) }

        var listedPhotos = emptyList<Photo>()
        var items = emptyList<PhotoItem>()
        session.camera.allPhotos().collect { page ->
            listedPhotos += page
            if (listedPhotos.size >= ENOUGH_TO_JUDGE) refuseSmallCopies(listedPhotos)

            val savable = page.filter { photo -> photo.original != null }
            val newItems = savable.map { photo -> PhotoItem(photo, status(camera, photo)) }
            items = (items + newItems).sortedWith(NEWEST_FIRST)
            // When reconnecting, the old photos stay until the list is complete.
            if (interrupted == null) change { browse -> browse.copy(items = items) }
        }
        refuseSmallCopies(listedPhotos)
        change { browse ->
            val listed =
                if (interrupted == null) {
                    browse.copy(step = Step.DONE)
                } else {
                    interrupted.resumedWith(items).copy(isConnected = session.isUp)
                }
            listed.copy(hasHidden = items.size < listedPhotos.size)
        }
    }

    private fun refuseSmallCopies(photos: List<Photo>) {
        if (photos.areSmallCopies()) throw SmallCopies()
    }

    private suspend fun status(camera: SavedCamera, photo: Photo) =
        if (library.isSaved(camera, photo)) PhotoStatus.ALREADY_SAVED else PhotoStatus.NEW

    private suspend fun save(camera: SavedCamera, photo: Photo, clock: TransferClock) {
        val id = setOf(photo.id)
        change { browse ->
            browse
                .withStatus(id, PhotoStatus.SAVING)
                .copy(transfer = browse.transfer?.copy(received = 0))
        }
        val saved =
            session.save(camera, photo) { received, _ ->
                change { browse ->
                    val timeLeft = clock.timeLeft(browse, received)
                    val transfer = browse.transfer?.copy(received = received, timeLeft = timeLeft)
                    browse.copy(transfer = transfer)
                }
            }
        if (saved) clock.onFinished(photo.original?.size ?: 0)
        val status = if (saved) PhotoStatus.SAVED else PhotoStatus.FAILED
        change { browse -> browse.withStatus(id, status) }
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

    private fun change(edit: (Browse) -> Browse) = _state.update { browse -> browse?.let(edit) }

    private companion object {
        val NEWEST_FIRST =
            compareByDescending<PhotoItem> { item -> item.photo.takenAt ?: LocalDateTime.MIN }
                .thenByDescending { item -> item.photo.name }

        /** Photos needed to tell a card with only small copies from a single odd photo. */
        const val ENOUGH_TO_JUDGE = 10

        /** Avoids requests for photos that are only scrolled past. */
        val SCROLLING_PAST = 100.milliseconds
    }
}
