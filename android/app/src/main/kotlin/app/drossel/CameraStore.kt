package app.drossel

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class SavedCamera(
    val ssid: String,
    val password: String,
    /** Milliseconds since 1970, or null if it never connected. */
    val lastUsed: Long? = null,
    /** Null to use [defaultName]. */
    val customName: String? = null,
    val color: CameraColor = CameraColor.GREY,
) {
    val model: CameraModel
        get() = CameraModel.fromSsid(ssid)

    val defaultName: String
        get() = model.displayName ?: ssid

    val name: String
        get() = customName ?: defaultName

    /** An empty [name] brings back the default one. */
    fun renamed(name: String): SavedCamera {
        val trimmed = name.trim()
        val isDefault = trimmed.isEmpty() || trimmed == defaultName
        return copy(customName = if (isDefault) null else trimmed)
    }

    companion object {
        const val MAX_NAME_LENGTH = 30

        /** The limits of WPA2. Android throws for anything else. */
        fun isValidPassword(password: String) =
            password.length in PASSWORD_LENGTHS && password.all { char -> char in PRINTABLE_ASCII }

        fun isValidSsid(ssid: String) = ssid.toByteArray().size in SSID_BYTES

        private val PASSWORD_LENGTHS = 8..63
        private val PRINTABLE_ASCII = ' '..'~'
        private val SSID_BYTES = 1..32
    }
}

/** In the order the user chose. New cameras go last. */
class CameraStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val _cameras = MutableStateFlow(load())
    val cameras: StateFlow<List<SavedCamera>> = _cameras.asStateFlow()

    private val _knowsMoving = MutableStateFlow(preferences.getBoolean(KNOWS_MOVING, false))

    /** Whether the user has moved a camera or dismissed the tip about it. */
    val knowsMoving: StateFlow<Boolean> = _knowsMoving.asStateFlow()

    /** Updates a camera with the same Wi-Fi name. */
    fun save(camera: SavedCamera) = change { cameras ->
        if (cameras.any { stored -> stored.ssid == camera.ssid }) {
            cameras.map { stored -> if (stored.ssid == camera.ssid) camera else stored }
        } else {
            cameras + camera
        }
    }

    fun move(ssid: String, index: Int) = change { cameras ->
        val [moved, others] = cameras.partition { camera -> camera.ssid == ssid }
        others.toMutableList().apply { addAll(index.coerceIn(0, size), moved) }
    }

    fun rename(ssid: String, name: String) = changeOne(ssid) { camera -> camera.renamed(name) }

    fun setColor(ssid: String, color: CameraColor) =
        changeOne(ssid) { camera -> camera.copy(color = color) }

    fun setKnowsMoving() {
        preferences.edit { putBoolean(KNOWS_MOVING, true) }
        _knowsMoving.value = true
    }

    fun forget(ssid: String) = change { cameras ->
        cameras.filterNot { camera -> camera.ssid == ssid }
    }

    fun markUsed(ssid: String) =
        changeOne(ssid) { camera -> camera.copy(lastUsed = System.currentTimeMillis()) }

    private fun changeOne(ssid: String, edit: (SavedCamera) -> SavedCamera) = change { cameras ->
        cameras.map { camera -> if (camera.ssid == ssid) edit(camera) else camera }
    }

    private fun change(edit: (List<SavedCamera>) -> List<SavedCamera>) {
        val cameras = edit(_cameras.value)
        write(cameras)
        _cameras.value = cameras
    }

    private fun write(cameras: List<SavedCamera>) {
        val json =
            JSONArray(
                cameras.map { camera ->
                    JSONObject()
                        .put(SSID, camera.ssid)
                        .put(PASSWORD, camera.password)
                        .putOpt(LAST_USED, camera.lastUsed)
                        .putOpt(NAME, camera.customName)
                        .put(COLOR, camera.color.name)
                }
            )
        preferences.edit { putString(KEY, json.toString()) }
    }

    private fun load(): List<SavedCamera> {
        val json = JSONArray(preferences.getString(KEY, null) ?: return emptyList())
        val cameras = mutableListOf<SavedCamera>()
        var isColorMissing = false
        for (index in 0 until json.length()) {
            val camera = json.getJSONObject(index)
            val color = colorOf(camera)
            if (color == null) isColorMissing = true
            cameras += parse(camera, color ?: CameraColor.next(cameras))
        }
        // Cameras from before version 5 keep the color they get here.
        if (isColorMissing) write(cameras)
        return cameras
    }

    private fun colorOf(camera: JSONObject): CameraColor? {
        val name = camera.optString(COLOR)
        return CameraColor.entries.find { color -> color.name == name }
    }

    private fun parse(camera: JSONObject, color: CameraColor) =
        SavedCamera(
            ssid = camera.getString(SSID),
            password = camera.getString(PASSWORD),
            lastUsed = if (camera.has(LAST_USED)) camera.getLong(LAST_USED) else null,
            customName = if (camera.has(NAME)) camera.getString(NAME) else null,
            color = color,
        )

    private companion object {
        const val PREFERENCES = "cameras"
        const val KEY = "cameras"
        const val KNOWS_MOVING = "knows_moving"

        // Changing these would lose the user's cameras.
        const val SSID = "ssid"
        const val PASSWORD = "password"
        const val LAST_USED = "lastUsed"
        const val NAME = "name"
        const val COLOR = "color"
    }
}
