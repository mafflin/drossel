package drossel.camera

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The field with an entry's type. */
private const val TYPE = "type"

/** Entry types that are also the name of the field with their value. */
private const val CAMERA_STATUS = "cameraStatus"
private const val FOCUS_STATUS = "focusStatus"
private const val RECORDING_TIME = "recordingTime"
internal const val CONTINUOUS_MODE = "contShootingMode"

private const val IDLE = "IDLE"
private const val RECORDING = "MovieRecording"

internal const val SINGLE = "Single"
internal const val BURST = "Continuous"
private const val CONTINUOUS_MODE_CHOICES = "candidate"

/** The photos of a burst. */
private const val BURST_PHOTOS = "contShooting"
private const val BURST_PHOTO_LIST = "contShootingUrl"
private const val BURST_PREVIEW = "postviewUrl"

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

private const val F_NUMBER_CHOICES = "fNumberCandidates"
private const val SHUTTER_SPEED_CHOICES = "shutterSpeedCandidates"
private const val ISO_CHOICES = "isoSpeedRateCandidates"

/** Sent if the lens doesn't report its aperture. */
private const val NO_APERTURE = "--"
private const val BULB = "BULB"

private const val FUNCTIONS = "availableApiList"
private const val FUNCTION_NAMES = "names"

private const val SELF_TIMER = "selfTimer"
private const val CURRENT_SELF_TIMER = "currentSelfTimer"
private const val SELF_TIMER_CHOICES = "selfTimerCandidates"

private const val SHOOTING_KIND = "shootMode"
private const val CURRENT_SHOOTING_KIND = "currentShootMode"
internal const val PHOTO = "still"
internal const val VIDEO = "movie"

private const val COMPENSATION = "exposureCompensation"
private const val CURRENT_COMPENSATION = "currentExposureCompensation"
private const val LOWEST_COMPENSATION = "minExposureCompensation"
private const val HIGHEST_COMPENSATION = "maxExposureCompensation"
private const val COMPENSATION_STEPS = "stepIndexOfExposureCompensation"

/** Values of [COMPENSATION_STEPS]. It's 0 if the exposure can't be changed. */
private const val THIRD_STEPS = 1
private const val HALF_STEPS = 2

/** Where a reply about the white balance has the list of all. The current one comes first. */
private const val WHITE_BALANCE_CHOICES_PLACE = 1
private const val WHITE_BALANCE_NAME = "whiteBalanceMode"

/** Finds the entries of a getEvent reply by type, because their number varies. */
internal fun parseStatus(result: JsonArray): RemoteStatus {
    val entries = result.filterIsInstance<JsonObject>().associateBy { entry -> entry.text(TYPE) }
    val selfTimer = entries[SELF_TIMER]
    val continuousMode = entries[CONTINUOUS_MODE]
    val activity = entries[CAMERA_STATUS]?.text(CAMERA_STATUS)
    val current = { type: String -> entries[type]?.text(USUAL_VALUES.getValue(type)) }
    return RemoteStatus(
        functions = entries[FUNCTIONS]?.get(FUNCTION_NAMES).texts().toSet(),
        isIdle = activity == IDLE,
        focus = entries[FOCUS_STATUS]?.text(FOCUS_STATUS)?.let(Focus::of),
        selfTimer = selfTimer?.number(CURRENT_SELF_TIMER),
        selfTimerChoices =
            (selfTimer?.get(SELF_TIMER_CHOICES) as? JsonArray).orEmpty().mapNotNull { seconds ->
                (seconds as? JsonPrimitive)?.intOrNull
            },
        exposureCompensation = entries[COMPENSATION]?.let(::parseCompensation),
        exposureMode = current(EXPOSURE_MODE),
        aperture = current(F_NUMBER)?.takeIf { aperture -> aperture != NO_APERTURE },
        shutterSpeed = current(SHUTTER_SPEED),
        iso = current(ISO),
        whiteBalance = current(WHITE_BALANCE),
        isBurst = continuousMode?.text(CONTINUOUS_MODE)?.let { mode -> mode != SINGLE },
        hasBurst =
            continuousMode?.get(CONTINUOUS_MODE_CHOICES).texts().containsAll(listOf(SINGLE, BURST)),
        burstPreviews = parseBurstPreviews(entries[BURST_PHOTOS]),
        isVideo = entries[SHOOTING_KIND]?.text(CURRENT_SHOOTING_KIND) == VIDEO,
        isRecording = activity == RECORDING,
        recordingTime = entries[RECORDING_TIME]?.number(RECORDING_TIME),
        apertureChoices = entries[F_NUMBER]?.get(F_NUMBER_CHOICES).texts() - NO_APERTURE,
        shutterSpeedChoices = entries[SHUTTER_SPEED]?.get(SHUTTER_SPEED_CHOICES).texts() - BULB,
        isoChoices = entries[ISO]?.get(ISO_CHOICES).texts(),
        missing = USUAL_VALUES.keys.filter { type -> current(type) == null },
    )
}

internal fun parseWhiteBalances(result: JsonArray): List<WhiteBalance> {
    val choices = result.getOrNull(WHITE_BALANCE_CHOICES_PLACE) as? JsonArray
    return choices.orEmpty().mapNotNull { entry ->
        (entry as? JsonObject)?.text(WHITE_BALANCE_NAME)?.let(WhiteBalance::of)
    }
}

private fun parseBurstPreviews(entry: JsonObject?): List<HttpUrl> {
    val photos = entry?.get(BURST_PHOTO_LIST) as? JsonArray
    return photos.orEmpty().mapNotNull { photo ->
        (photo as? JsonObject)?.text(BURST_PREVIEW)?.toHttpUrlOrNull()
    }
}

private fun parseCompensation(entry: JsonObject): ExposureCompensation? {
    val lowest = entry.number(LOWEST_COMPENSATION) ?: return null
    val highest = entry.number(HIGHEST_COMPENSATION) ?: return null
    val stepIndex = entry.number(COMPENSATION_STEPS)
    return ExposureCompensation(
        step = entry.number(CURRENT_COMPENSATION) ?: return null,
        steps = lowest..highest,
        stepsPerStop =
            if (stepIndex == HALF_STEPS) {
                ExposureCompensation.HALVES_PER_STOP
            } else {
                ExposureCompensation.THIRDS_PER_STOP
            },
        canChange = stepIndex == THIRD_STEPS || stepIndex == HALF_STEPS,
    )
}

private fun JsonObject.text(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }

private fun JsonObject.number(name: String): Int? = (get(name) as? JsonPrimitive)?.intOrNull

internal fun JsonElement?.texts(): List<String> =
    (this as? JsonArray).orEmpty().mapNotNull { text -> (text as? JsonPrimitive)?.contentOrNull }
