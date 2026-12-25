package app.drossel

import drossel.camera.CameraException
import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import drossel.camera.SonyRemote
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList

/** A connection that only ends when the app closes it or a test calls [lose]. */
open class FakeLink(
    camera: () -> SonyCamera = { error("Not used here") },
    remote: () -> SonyRemote = { error("Not used here") },
) : CameraLink {
    override val camera by lazy(camera)
    override val remote by lazy(remote)

    @Volatile
    override var isUp = true
        protected set

    private var lost = {}

    override fun onLost(action: () -> Unit) {
        lost = action
    }

    override fun close() {
        isUp = false
    }

    /** Like switching the camera off. */
    fun lose() {
        isUp = false
        lost()
    }
}

/** Connects to the given fake camera right away. */
class FakeWifi(
    private val camera: () -> SonyCamera = { error("Not used here") },
    private val remote: () -> SonyRemote = { error("Not used here") },
) : CameraWifi {
    var works = true

    /** Counts the failed ones too. */
    var joins = 0
        private set

    val links = CopyOnWriteArrayList<FakeLink>()

    /** How many connections the app hasn't closed yet. */
    val open
        get() = links.count { it.isUp }

    override suspend fun join(camera: SavedCamera): CameraLink? {
        joins++
        return if (works) FakeLink(this.camera, remote).also { links += it } else null
    }

    fun lose() = links.last().lose()
}

/** Remembers the names of saved photos. */
class MemoryLibrary(private val beforeSaving: suspend () -> Unit = {}) : PhotoLibrary {
    val saved = CopyOnWriteArrayList<String>()

    /** How many photos fit. */
    var room = Int.MAX_VALUE
    var available = true

    override suspend fun isAvailable() = available

    override suspend fun isSaved(camera: SavedCamera, photo: Photo) = photo.name in saved

    override suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    ) {
        beforeSaving()
        if (saved.size >= room) throw CameraException.CannotSave(IOException("full"))
        write { ByteArrayOutputStream() }
        saved += photo.name
    }
}
