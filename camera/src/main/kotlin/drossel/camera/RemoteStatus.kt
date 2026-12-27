package drossel.camera

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Values are null if the camera doesn't report them. */
public data class RemoteStatus(
    /** Sony's names of the functions that work right now. */
    val functions: Set<String>,
    /** False while taking or saving a photo, or recording a video, for example. */
    val isIdle: Boolean,
    /** The a5100 never reports it. */
    val focus: Focus?,
    /** Seconds, or 0 if it's off. */
    val selfTimer: Int?,
    val selfTimerChoices: List<Int>,
    val exposureCompensation: ExposureCompensation?,
    /** For example `Manual`. See [ExposureMode.of]. */
    val exposureMode: String?,
    /** For example `4.5`. Depends on the lens. */
    val aperture: String?,
    /** For example `1/80` or `2"`. */
    val shutterSpeed: String?,
    /** For example `400` or `AUTO`. */
    val iso: String?,
    /** For example `Daylight`. See [WhiteBalance.of]. */
    val whiteBalance: String?,
    val isBurst: Boolean?,
    /** Whether the camera supports both single photos and bursts. */
    val hasBurst: Boolean,
    /** Whether the camera is set to videos instead of photos. */
    val isVideo: Boolean,
    val isRecording: Boolean,
    /** Seconds since the start of the recording. Not every camera reports it. */
    val recordingTime: Int?,
    /** Like the other choices, also filled if only the camera itself can change it. */
    val apertureChoices: List<String>,
    /** Without BULB, which would expose until told to stop. */
    val shutterSpeedChoices: List<String>,
    val isoChoices: List<String>,
    /**
     * Sony's names of usual values that weren't sent, as on the a6400 in the first seconds. Without
     * the exposure compensation, which is also left out with a fixed ISO.
     */
    val missing: List<String>,
) {
    val canShoot: Boolean
        get() = RemoteFunction.TAKE_PHOTO in functions

    /** Whether focusing can be separate from shooting. */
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

    val canSetWhiteBalance: Boolean
        get() = RemoteFunction.SET_WHITE_BALANCE in functions

    val canSetBurst: Boolean
        get() = hasBurst && RemoteFunction.SET_CONTINUOUS in functions

    /** Whether [SonyRemote.setVideoMode] works. Otherwise only the camera itself can change it. */
    val canSetVideo: Boolean
        get() = RemoteFunction.SET_SHOOTING_KIND in functions

    /** In continuous shooting, the camera doesn't offer single photos. */
    val isContinuous: Boolean
        get() = !canShoot && RemoteFunction.START_CONTINUOUS in functions

    /** What the camera will report after this change. */
    public fun withBurst(isBurst: Boolean): RemoteStatus {
        val single = RemoteFunction.TAKE_PHOTO
        val continuous = RemoteFunction.START_CONTINUOUS
        val newFunctions =
            if (isBurst) {
                functions - single + continuous
            } else {
                functions - continuous + single
            }
        // Bursts have no timer.
        val timer = if (isBurst && selfTimer != null) TIMER_OFF else selfTimer
        return copy(isBurst = isBurst, selfTimer = timer, functions = newFunctions)
    }

    public companion object {
        public const val AUTO_ISO: String = "AUTO"
        public const val TIMER_OFF: Int = 0
    }
}

/** Cameras may have others. */
public enum class ExposureMode(private val sonyName: String) {
    PROGRAM("Program Auto"),
    APERTURE("Aperture"),
    SHUTTER("Shutter"),
    MANUAL("Manual"),
    INTELLIGENT_AUTO("Intelligent Auto"),
    SUPERIOR_AUTO("Superior Auto");

    public companion object {
        public fun of(sonyName: String): ExposureMode? = entries.find { mode ->
            mode.sonyName == sonyName
        }
    }
}

/** Without those that need more input, such as a color temperature. */
public enum class WhiteBalance(public val sonyName: String) {
    AUTO("Auto WB"),
    DAYLIGHT("Daylight"),
    SHADE("Shade"),
    CLOUDY("Cloudy"),
    INCANDESCENT("Incandescent"),
    FLUORESCENT_WARM_WHITE("Fluorescent: Warm White (-1)"),
    FLUORESCENT_COOL_WHITE("Fluorescent: Cool White (0)"),
    FLUORESCENT_DAY_WHITE("Fluorescent: Day White (+1)"),
    FLUORESCENT_DAYLIGHT("Fluorescent: Daylight (+2)"),
    FLASH("Flash");

    public companion object {
        public fun of(sonyName: String): WhiteBalance? = entries.find { balance ->
            balance.sonyName == sonyName
        }
    }
}

public enum class Focus {
    NONE,
    FOCUSING,
    FOCUSED,
    FAILED,
}

/** A step is a third or half a stop (EV). */
public data class ExposureCompensation(
    val step: Int,
    val steps: IntRange,
    val stepsPerStop: Int,
    val canChange: Boolean = true,
)

/** Sent if the lens doesn't report its aperture. */
private const val NO_APERTURE = "--"
private const val BULB = "BULB"

/** Entry types that are also the name of the field with their value. */
private const val CAMERA_STATUS = "cameraStatus"
private const val FOCUS_STATUS = "focusStatus"
private const val RECORDING_TIME = "recordingTime"

private const val IDLE = "IDLE"
private const val RECORDING = "MovieRecording"

private const val EXPOSURE_MODE = "exposureMode"
private const val F_NUMBER = "fNumber"
private const val SHUTTER_SPEED = "shutterSpeed"
private const val ISO = "isoSpeedRate"
private const val WHITE_BALANCE = "whiteBalance"

/** Entry types that every camera has, and the field with their value. */
private val USUAL_VALUES =
    mapOf(
        EXPOSURE_MODE to "currentExposureMode",
        F_NUMBER to "currentFNumber",
        SHUTTER_SPEED to "currentShutterSpeed",
        ISO to "currentIsoSpeedRate",
        WHITE_BALANCE to "currentWhiteBalanceMode",
    )

/** Values of `stepIndexOfExposureCompensation`. It's 0 if the exposure can't be changed. */
private const val THIRD_STEPS = 1
private const val HALF_STEPS = 2

private const val SHOOTING_KIND = "shootMode"
internal const val PHOTO = "still"
internal const val VIDEO = "movie"

internal const val CONTINUOUS_MODE = "contShootingMode"

internal const val SINGLE = "Single"
internal const val BURST = "Continuous"

/** Finds the entries of a getEvent reply by type, because their number varies. */
internal fun parseStatus(result: JsonArray): RemoteStatus {
    val entries = result.filterIsInstance<JsonObject>().associateBy { entry -> entry.text("type") }
    val compensation = entries["exposureCompensation"]
    val selfTimer = entries["selfTimer"]
    val continuousMode = entries[CONTINUOUS_MODE]
    val activity = entries[CAMERA_STATUS]?.text(CAMERA_STATUS)
    val current = { type: String -> entries[type]?.text(USUAL_VALUES.getValue(type)) }
    return RemoteStatus(
        functions = entries["availableApiList"]?.get("names").texts().toSet(),
        isIdle = activity == IDLE,
        focus = parseFocus(entries[FOCUS_STATUS]?.text(FOCUS_STATUS)),
        selfTimer = selfTimer?.number("currentSelfTimer"),
        selfTimerChoices =
            (selfTimer?.get("selfTimerCandidates") as? JsonArray).orEmpty().mapNotNull { seconds ->
                (seconds as? JsonPrimitive)?.intOrNull
            },
        exposureCompensation = compensation?.let(::parseCompensation),
        exposureMode = current(EXPOSURE_MODE),
        aperture = current(F_NUMBER)?.takeIf { aperture -> aperture != NO_APERTURE },
        shutterSpeed = current(SHUTTER_SPEED),
        iso = current(ISO),
        whiteBalance = current(WHITE_BALANCE),
        isBurst = continuousMode?.text(CONTINUOUS_MODE)?.let { mode -> mode != SINGLE },
        hasBurst = continuousMode?.get("candidate").texts().containsAll(listOf(SINGLE, BURST)),
        isVideo = entries[SHOOTING_KIND]?.text("currentShootMode") == VIDEO,
        isRecording = activity == RECORDING,
        recordingTime = entries[RECORDING_TIME]?.number(RECORDING_TIME),
        apertureChoices = entries[F_NUMBER]?.get("fNumberCandidates").texts() - NO_APERTURE,
        shutterSpeedChoices = entries[SHUTTER_SPEED]?.get("shutterSpeedCandidates").texts() - BULB,
        isoChoices = entries[ISO]?.get("isoSpeedRateCandidates").texts(),
        missing = USUAL_VALUES.keys.filter { type -> current(type) == null },
    )
}

/** [result] has the current one, then a list of all. */
internal fun parseWhiteBalances(result: JsonArray): List<WhiteBalance> =
    (result.getOrNull(1) as? JsonArray).orEmpty().mapNotNull { entry ->
        (entry as? JsonObject)?.text("whiteBalanceMode")?.let(WhiteBalance::of)
    }

private fun parseFocus(name: String?): Focus? =
    when (name) {
        "Not Focusing" -> Focus.NONE
        "Focusing" -> Focus.FOCUSING
        "Focused" -> Focus.FOCUSED
        "Failed" -> Focus.FAILED
        else -> null
    }

private fun parseCompensation(entry: JsonObject): ExposureCompensation? {
    val min = entry.number("minExposureCompensation") ?: return null
    val max = entry.number("maxExposureCompensation") ?: return null
    val stepIndex = entry.number("stepIndexOfExposureCompensation")
    return ExposureCompensation(
        step = entry.number("currentExposureCompensation") ?: return null,
        steps = min..max,
        stepsPerStop = if (stepIndex == HALF_STEPS) 2 else 3,
        canChange = stepIndex == THIRD_STEPS || stepIndex == HALF_STEPS,
    )
}

private fun JsonObject.text(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }

private fun JsonObject.number(name: String): Int? = (get(name) as? JsonPrimitive)?.intOrNull

internal fun JsonElement?.texts(): List<String> =
    (this as? JsonArray).orEmpty().mapNotNull { text -> (text as? JsonPrimitive)?.contentOrNull }
