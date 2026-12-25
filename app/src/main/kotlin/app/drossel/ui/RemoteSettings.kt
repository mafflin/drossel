package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.drossel.R
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import drossel.camera.ExposureCompensation
import drossel.camera.RemoteStatus
import kotlin.math.abs

/** What the dial shows for a setting. */
class DialValues(val texts: List<String>, val current: Int, val choose: (Int) -> Unit)

@Composable
fun dialValues(
    setting: RemoteSetting,
    status: RemoteStatus,
    change: (SettingChange) -> Unit,
): DialValues =
    when (setting) {
        RemoteSetting.APERTURE ->
            dialValues(status.apertureChoices, status.aperture, { apertureText(it) }) {
                change(SettingChange.Aperture(it))
            }
        RemoteSetting.SHUTTER_SPEED ->
            dialValues(status.shutterSpeedChoices, status.shutterSpeed, { it }) {
                change(SettingChange.ShutterSpeed(it))
            }
        RemoteSetting.ISO ->
            dialValues(status.isoChoices, status.iso, { isoText(it) }) {
                change(SettingChange.Iso(it))
            }
        RemoteSetting.EXPOSURE -> {
            val exposure = status.exposureCompensation
            dialValues(
                exposure?.steps?.toList().orEmpty(),
                exposure?.step,
                { exposure?.copy(step = it)?.text().orEmpty() },
            ) {
                change(SettingChange.Exposure(it))
            }
        }
        RemoteSetting.TIMER ->
            dialValues(status.selfTimerChoices, status.selfTimer, { timerText(it) }) {
                change(SettingChange.Timer(it))
            }
    }

@Composable
private fun <T : Any> dialValues(
    options: List<T>,
    current: T?,
    text: @Composable (T) -> String,
    choose: (T) -> Unit,
) =
    DialValues(
        texts = options.map { text(it) },
        current = options.indexOfFirst { it == current },
        choose = { index -> options.getOrNull(index)?.let(choose) },
    )

/** Null if the camera doesn't say. */
@Composable
fun valueText(setting: RemoteSetting, status: RemoteStatus): String? =
    when (setting) {
        RemoteSetting.APERTURE -> status.aperture?.let { apertureText(it) }
        RemoteSetting.SHUTTER_SPEED -> status.shutterSpeed
        RemoteSetting.ISO -> status.iso?.let { isoText(it) }
        RemoteSetting.EXPOSURE -> status.exposureCompensation?.text()
        RemoteSetting.TIMER -> status.selfTimer?.let { timerText(it) }
    }

@Composable private fun apertureText(value: String) = stringResource(R.string.aperture_value, value)

@Composable
private fun isoText(value: String) =
    if (value == RemoteStatus.AUTO_ISO) stringResource(R.string.auto) else value

@Composable
private fun timerText(seconds: Int) =
    if (seconds == 0) stringResource(R.string.off) else stringResource(R.string.seconds, seconds)

/** For example −1⅓, like on the camera. */
fun ExposureCompensation.text(): String {
    if (step == 0) return "0"
    val whole = abs(step) / stepsPerStop
    val part =
        when (abs(step) % stepsPerStop * 6 / stepsPerStop) {
            2 -> "⅓"
            3 -> "½"
            4 -> "⅔"
            else -> ""
        }
    return (if (step > 0) "+" else "−") + (if (whole > 0) "$whole" else "") + part
}
