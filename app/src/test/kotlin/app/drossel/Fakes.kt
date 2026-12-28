package app.drossel

import drossel.camera.CameraException
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.LOCALHOST
import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import drossel.camera.SonyRemote
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection.HTTP_OK
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.HttpUrl.Companion.toHttpUrl

const val A5100_SSID = "DIRECT-xxE0:ILCE-5100"
const val A6400_SSID = "DIRECT-xxE0:ILCE-6400"
const val PASSWORD = "12345678"

/** A second a5100. */
const val OTHER_A5100_SSID = "DIRECT-yyE0:ILCE-5100"
const val OTHER_PASSWORD = "87654321"

/** What a user might call a camera. */
const val CUSTOM_NAME = "Travel camera"

/** Three cameras that differ in name, shape and color. */
val CAMERA_CODES = listOf("ILCE-5100", "ILCE-6400", "DSC-RX100M7")

/** The preferences with the cameras, and the key in them. */
const val SAVED_CAMERAS = "cameras"

const val PHOTO_BYTES = 1000

/** What arrives of a photo before the connection breaks off. */
const val BYTES_BEFORE_LOSS = 10

/** Nothing listens there. */
private val NO_ADDRESS = "http://$LOCALHOST:1/".toHttpUrl()

private const val CARD_PHOTOS = 3

/** The Wi-Fi name of a camera with this model code. */
fun ssidOf(code: String) = "DIRECT-xxE0:$code"

private fun missingCamera() = SonyCamera(address = NO_ADDRESS)

private fun missingRemote() = SonyRemote(descriptions = listOf(NO_ADDRESS))

/** A connection that only ends when the app closes it or a test calls [lose]. */
open class FakeLink(
    camera: () -> SonyCamera = ::missingCamera,
    remote: () -> SonyRemote = ::missingRemote,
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
    private val camera: () -> SonyCamera = ::missingCamera,
    private val remote: () -> SonyRemote = ::missingRemote,
) : CameraWifi {
    var works = true

    /** Counts the failed ones too. */
    var joins = 0
        private set

    val links = CopyOnWriteArrayList<FakeLink>()

    /** How many connections the app hasn't closed yet. */
    val open
        get() = links.count { link -> link.isUp }

    override suspend fun join(camera: SavedCamera): CameraLink? {
        joins++
        if (!works) return null
        val link = FakeLink(this.camera, remote)
        links += link
        return link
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

/** Also keeps the content of saved photos. */
class FileLibrary : PhotoLibrary {
    val files = mutableMapOf<String, ByteArray>()
    val keys = mutableSetOf<String>()
    var full = false
    var available = true
    var goneAfterFirst = false

    override suspend fun isAvailable() = available

    override suspend fun isSaved(camera: SavedCamera, photo: Photo) = photo.key in keys

    override suspend fun save(
        camera: SavedCamera,
        photo: Photo,
        file: PhotoFile,
        write: suspend (open: () -> OutputStream) -> Unit,
    ) {
        if (full || !available) throw CameraException.CannotSave(IOException("full or gone"))
        if (goneAfterFirst) available = false
        lateinit var output: ByteArrayOutputStream
        write {
            output = ByteArrayOutputStream()
            output
        }
        files[file.saveName] = output.toByteArray()
        keys += photo.key
    }
}

/** Puts `DSC1.JPG` to `DSC3.JPG` in the folders, taken on three days or all on the same one. */
fun FakeCamera.fill(vararg folders: String, isSameDay: Boolean = false) {
    val numbers = 1..CARD_PHOTOS
    val listed = numbers.map { number ->
        val day = if (isSameDay) 1 else number
        photo("$number", "DSC$number.JPG", date = "2020-01-0${day}T12:00:00")
    }
    for (folder in folders) folder(folder, listed)
    for (number in numbers) photos["ORG_DSC$number.JPG"] = {
        Reply(HTTP_OK, ByteArray(PHOTO_BYTES))
    }
}
