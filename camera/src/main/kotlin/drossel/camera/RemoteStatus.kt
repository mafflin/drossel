package drossel.camera

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What the camera is doing, and what it allows at the moment. Both change with its settings. */
public data class RemoteStatus(
    /** Sony's names of the functions that work right now. */
    val functions: Set<String>,
    /** False while the camera is taking or saving a photo, for example. */
    val isIdle: Boolean,
    /** Null if the camera doesn't say. The a5100 never does. */
    val focus: Focus?,
    /** Seconds, or 0 if it's off. Null if the camera doesn't say. */
    val selfTimer: Int?,
    val selfTimerChoices: List<Int>,
    val exposureCompensation: ExposureCompensation?,
    /** As the camera writes it, for example `Manual`. See [ExposureMode.of]. */
    val exposureMode: String?,
    /** For example `4.5`. Null if there's no lens that reports it. */
    val aperture: String?,
    /** For example `1/80` or `2"`. */
    val shutterSpeed: String?,
    /** For example `400` or `AUTO`. */
    val iso: String?,
    /**
     * What [aperture], [shutterSpeed] and [iso] can be, even if only the camera itself can change
     * them.
     */
    val apertureChoices: List<String>,
    /** Without BULB, which would expose until told to stop. */
    val shutterSpeedChoices: List<String>,
    val isoChoices: List<String>,
) {
    val canShoot: Boolean
        get() = RemoteFunction.TAKE_PHOTO in functions

    /** Whether focusing and shooting can be separate steps. */
    val canFocus: Boolean
        get() = RemoteFunction.HOLD_FOCUS in functions

    val canSetSelfTimer: Boolean
        get() = RemoteFunction.SET_SELF_TIMER in functions

    val canSetExposureCompensation: Boolean
        get() = RemoteFunction.SET_EXPOSURE_COMPENSATION in functions

    val canSetAperture: Boolean
        get() = RemoteFunction.SET_APERTURE in functions

    val canSetShutterSpeed: Boolean
        get() = RemoteFunction.SET_SHUTTER_SPEED in functions

    val canSetIso: Boolean
        get() = RemoteFunction.SET_ISO in functions

    /** With continuous shooting set on the camera, it offers that instead of single photos. */
    val isContinuous: Boolean
        get() = !canShoot && RemoteFunction.START_CONTINUOUS in functions

    public companion object {
        /** The [iso] that leaves it to the camera. */
        public const val AUTO_ISO: String = "AUTO"
    }
}

/** The exposure modes we know. Cameras may have others. */
public enum class ExposureMode(private val sonyName: String) {
    PROGRAM("Program Auto"),
    APERTURE("Aperture"),
    SHUTTER("Shutter"),
    MANUAL("Manual"),
    INTELLIGENT_AUTO("Intelligent Auto"),
    SUPERIOR_AUTO("Superior Auto");

    public companion object {
        /** The one that the camera calls [sonyName], or null if we don't know it. */
        public fun of(sonyName: String): ExposureMode? = entries.find { it.sonyName == sonyName }
    }
}

public enum class Focus {
    NONE,
    FOCUSING,
    FOCUSED,
    FAILED,
}

/** The camera counts in steps of a third or half a stop (EV). */
public data class ExposureCompensation(val step: Int, val steps: IntRange, val stepsPerStop: Int) {
    val stops: Double
        get() = step.toDouble() / stepsPerStop
}

/** What the camera says without a lens that reports its aperture. */
private const val NO_APERTURE = "--"
private const val BULB = "BULB"

/**
 * Reads the reply to getEvent: a list with an entry for each kind of status, null for those that
 * the camera doesn't report. They're recognised by type, because the list's length varies.
 */
internal fun parseStatus(result: JsonArray): RemoteStatus {
    val entries = result.filterIsInstance<JsonObject>().associateBy { it.text("type") }
    val compensation = entries["exposureCompensation"]
    val selfTimer = entries["selfTimer"]
    return RemoteStatus(
        functions = entries["availableApiList"]?.get("names").texts().toSet(),
        isIdle = entries["cameraStatus"]?.text("cameraStatus") == "IDLE",
        focus =
            when (entries["focusStatus"]?.text("focusStatus")) {
                "Not Focusing" -> Focus.NONE
                "Focusing" -> Focus.FOCUSING
                "Focused" -> Focus.FOCUSED
                "Failed" -> Focus.FAILED
                else -> null
            },
        selfTimer = selfTimer?.number("currentSelfTimer"),
        selfTimerChoices =
            (selfTimer?.get("selfTimerCandidates") as? JsonArray).orEmpty().mapNotNull {
                (it as? JsonPrimitive)?.intOrNull
            },
        exposureCompensation = compensation?.let(::parseCompensation),
        exposureMode = entries["exposureMode"]?.text("currentExposureMode"),
        aperture = entries["fNumber"]?.text("currentFNumber")?.takeIf { it != NO_APERTURE },
        shutterSpeed = entries["shutterSpeed"]?.text("currentShutterSpeed"),
        iso = entries["isoSpeedRate"]?.text("currentIsoSpeedRate"),
        apertureChoices = entries["fNumber"]?.get("fNumberCandidates").texts() - NO_APERTURE,
        shutterSpeedChoices = entries["shutterSpeed"]?.get("shutterSpeedCandidates").texts() - BULB,
        isoChoices = entries["isoSpeedRate"]?.get("isoSpeedRateCandidates").texts(),
    )
}

private fun parseCompensation(entry: JsonObject): ExposureCompensation? {
    val min = entry.number("minExposureCompensation") ?: return null
    val max = entry.number("maxExposureCompensation") ?: return null
    return ExposureCompensation(
        step = entry.number("currentExposureCompensation") ?: return null,
        steps = min..max,
        stepsPerStop =
            when (entry.number("stepIndexOfExposureCompensation")) {
                1 -> 3
                2 -> 2
                else -> return null // How the camera says that it can't be changed.
            },
    )
}

private fun JsonObject.text(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }

private fun JsonObject.number(name: String): Int? = (get(name) as? JsonPrimitive)?.intOrNull

internal fun JsonElement?.texts(): List<String> =
    (this as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
