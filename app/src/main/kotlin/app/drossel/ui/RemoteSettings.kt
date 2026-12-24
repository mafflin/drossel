package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.drossel.R
import drossel.camera.ExposureCompensation
import drossel.camera.RemoteStatus
import kotlin.math.abs

/** What can be changed from the phone, if the camera allows it. In the order they're shown. */
enum class RemoteSetting(@StringRes val label: Int, @StringRes val longName: Int = label) {
    APERTURE(R.string.aperture),
    SHUTTER_SPEED(R.string.shutter_speed),
    ISO(R.string.iso),
    EXPOSURE(R.string.exposure, R.string.exposure_compensation),
    TIMER(R.string.timer, R.string.self_timer),
    ;

    fun canSet(status: RemoteStatus): Boolean = when (this) {
        APERTURE -> status.canSetAperture && status.apertureChoices.size > 1
        SHUTTER_SPEED -> status.canSetShutterSpeed && status.shutterSpeedChoices.size > 1
        ISO -> status.canSetIso && status.isoChoices.size > 1
        EXPOSURE -> status.canSetExposureCompensation && status.exposureCompensation != null
        TIMER -> status.canSetSelfTimer && status.selfTimer != null && status.selfTimerChoices.size > 1
    }

    /** While the camera is busy, it offers less. That's no reason to close the dial. */
    fun isOffered(status: RemoteStatus?): Boolean = when {
        status == null -> false
        this == EXPOSURE && status.exposureCompensation == null -> false
        else -> canSet(status) || !status.isIdle
    }
}

/** What the dial shows for a setting. */
class DialValues(val texts: List<String>, val current: Int, val choose: (Int) -> Unit)

@Composable
fun dialValues(setting: RemoteSetting, status: RemoteStatus, actions: RemoteActions): DialValues = when (setting) {
    RemoteSetting.APERTURE -> dialValues(status.apertureChoices, status.aperture, { apertureText(it) }, actions.setAperture)
    RemoteSetting.SHUTTER_SPEED -> dialValues(status.shutterSpeedChoices, status.shutterSpeed, { it }, actions.setShutterSpeed)
    RemoteSetting.ISO -> dialValues(status.isoChoices, status.iso, { isoText(it) }, actions.setIso)
    RemoteSetting.EXPOSURE -> {
        val exposure = status.exposureCompensation
        dialValues(
            exposure?.steps?.toList().orEmpty(), exposure?.step,
            { exposure?.copy(step = it)?.text().orEmpty() }, actions.setExposureCompensation,
        )
    }
    RemoteSetting.TIMER -> dialValues(status.selfTimerChoices, status.selfTimer, { timerText(it) }, actions.setSelfTimer)
}

@Composable
private fun <T : Any> dialValues(options: List<T>, current: T?, text: @Composable (T) -> String, choose: (T) -> Unit) = DialValues(
    texts = options.map { text(it) },
    current = options.indexOfFirst { it == current },
    choose = { index -> options.getOrNull(index)?.let(choose) },
)

/** Null if the camera doesn't say. */
@Composable
fun valueText(setting: RemoteSetting, status: RemoteStatus): String? = when (setting) {
    RemoteSetting.APERTURE -> status.aperture?.let { apertureText(it) }
    RemoteSetting.SHUTTER_SPEED -> status.shutterSpeed
    RemoteSetting.ISO -> status.iso?.let { isoText(it) }
    RemoteSetting.EXPOSURE -> status.exposureCompensation?.text()
    RemoteSetting.TIMER -> status.selfTimer?.let { timerText(it) }
}

@Composable
private fun apertureText(value: String) = stringResource(R.string.aperture_value, value)

@Composable
private fun isoText(value: String) = if (value == "AUTO") stringResource(R.string.auto) else value

@Composable
private fun timerText(seconds: Int) = if (seconds == 0) stringResource(R.string.off) else stringResource(R.string.seconds, seconds)

/** For example −1⅓, like on the camera. */
fun ExposureCompensation.text(): String {
    if (step == 0) return "0"
    val whole = abs(step) / stepsPerStop
    val part = when (abs(step) % stepsPerStop * 6 / stepsPerStop) {
        2 -> "⅓"
        3 -> "½"
        4 -> "⅔"
        else -> ""
    }
    return (if (step > 0) "+" else "−") + (if (whole > 0) "$whole" else "") + part
}
