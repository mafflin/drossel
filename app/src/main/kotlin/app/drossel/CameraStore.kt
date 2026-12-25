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
    /** What the user calls it, or null to go by its model. */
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
    fun renamed(name: String): SavedCamera =
        copy(customName = name.trim().takeIf { it.isNotEmpty() && it != defaultName })

    companion object {
        const val MAX_NAME_LENGTH = 30

        /** The limits of WPA2 passwords. Android rejects anything else with an exception. */
        fun isValidPassword(password: String) =
            password.length in PASSWORD_LENGTHS && password.all { it in PRINTABLE_ASCII }

        fun isValidSsid(ssid: String) = ssid.toByteArray().size in SSID_BYTES

        private val PASSWORD_LENGTHS = 8..63
        private val PRINTABLE_ASCII = ' '..'~'
        private val SSID_BYTES = 1..32
    }
}

/** The cameras the user added, in the order they chose. New ones go last. */
class CameraStore(context: Context) {
    private val preferences = context.getSharedPreferences("cameras", Context.MODE_PRIVATE)
    private val _cameras = MutableStateFlow(load())
    val cameras: StateFlow<List<SavedCamera>> = _cameras.asStateFlow()

    private val _knowsMoving = MutableStateFlow(preferences.getBoolean(KNOWS_MOVING, false))

    /** Whether the user has moved a camera or dismissed the tip about it. */
    val knowsMoving: StateFlow<Boolean> = _knowsMoving.asStateFlow()

    /** Adds [camera], or updates the one with the same Wi-Fi name. */
    fun save(camera: SavedCamera) = change { cameras ->
        if (cameras.any { it.ssid == camera.ssid }) {
            cameras.map { if (it.ssid == camera.ssid) camera else it }
        } else {
            cameras + camera
        }
    }

    /** Moves a camera to another place in the list. */
    fun move(ssid: String, index: Int) = change { cameras ->
        val [moved, others] = cameras.partition { it.ssid == ssid }
        others.toMutableList().apply { addAll(index.coerceIn(0, size), moved) }
    }

    fun rename(ssid: String, name: String) = change { cameras ->
        cameras.map { if (it.ssid == ssid) it.renamed(name) else it }
    }

    fun setColor(ssid: String, color: CameraColor) = change { cameras ->
        cameras.map { if (it.ssid == ssid) it.copy(color = color) else it }
    }

    fun setKnowsMoving() {
        preferences.edit { putBoolean(KNOWS_MOVING, true) }
        _knowsMoving.value = true
    }

    fun forget(ssid: String) = change { cameras -> cameras.filterNot { it.ssid == ssid } }

    fun markUsed(ssid: String) = change { cameras ->
        cameras.map { if (it.ssid == ssid) it.copy(lastUsed = System.currentTimeMillis()) else it }
    }

    private fun change(edit: (List<SavedCamera>) -> List<SavedCamera>) {
        val cameras = edit(_cameras.value)
        write(cameras)
        _cameras.value = cameras
    }

    private fun write(cameras: List<SavedCamera>) {
        val json =
            JSONArray(
                cameras.map {
                    JSONObject()
                        .put(SSID, it.ssid)
                        .put(PASSWORD, it.password)
                        .putOpt(LAST_USED, it.lastUsed)
                        .putOpt(NAME, it.customName)
                        .put(COLOR, it.color.name)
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
            val color = CameraColor.entries.find { it.name == camera.optString(COLOR) }
            if (color == null) isColorMissing = true
            cameras +=
                SavedCamera(
                    ssid = camera.getString(SSID),
                    password = camera.getString(PASSWORD),
                    lastUsed = if (camera.has(LAST_USED)) camera.getLong(LAST_USED) else null,
                    customName = if (camera.has(NAME)) camera.getString(NAME) else null,
                    color = color ?: CameraColor.next(cameras),
                )
        }
        // Cameras from before version 5 keep the color they get here, even if they're moved.
        if (isColorMissing) write(cameras)
        return cameras
    }

    private companion object {
        const val KEY = "cameras"
        const val KNOWS_MOVING = "knows_moving"

        // What's stored for each camera. Changing these would lose the user's cameras.
        const val SSID = "ssid"
        const val PASSWORD = "password"
        const val LAST_USED = "lastUsed"
        const val NAME = "name"
        const val COLOR = "color"
    }
}
