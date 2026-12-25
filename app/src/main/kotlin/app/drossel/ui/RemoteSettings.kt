package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.drossel.R
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import drossel.camera.ExposureCompensation
import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance
import kotlin.math.abs

/** What the dial shows for a setting. */
class DialValues(
    val texts: List<String>,
    val current: Int,
    /** If not null, the dial is a ruler with these numbers, because there are many values. */
    val ruler: Ruler?,
    val choose: (Int) -> Unit,
)

/** Only the values at [labels] have a number, about every [gap]. */
data class Ruler(val labels: Set<Int>, val gap: Int)

/** Null if there are too few full values, or if they aren't evenly spread. */
private fun <T> rulerOf(options: List<T>, isFull: (T) -> Boolean): Ruler? {
    val full = options.indices.filter { isFull(options[it]) }
    val gaps = full.zipWithNext { one, next -> next - one }
    val gap = gaps.minOrNull()?.takeIf { it in 2..3 } ?: return null
    return Ruler(full.toSet(), gap)
}

@Composable
fun dialValues(
    setting: RemoteSetting,
    status: RemoteStatus,
    whiteBalances: List<WhiteBalance>,
    change: (SettingChange) -> Unit,
): DialValues =
    when (setting) {
        RemoteSetting.WHITE_BALANCE ->
            dialValues(
                whiteBalances,
                status.whiteBalance?.let(WhiteBalance::of),
                { stringResource(shortName(it)) },
            ) {
                change(SettingChange.Balance(it))
            }
        RemoteSetting.APERTURE ->
            dialValues(status.apertureChoices, status.aperture, { apertureText(it) }) {
                change(SettingChange.Aperture(it))
            }
        RemoteSetting.SHUTTER_SPEED ->
            dialValues(
                status.shutterSpeedChoices,
                status.shutterSpeed,
                { it },
                rulerOf(status.shutterSpeedChoices) { it in FULL_SPEEDS },
            ) {
                change(SettingChange.ShutterSpeed(it))
            }
        RemoteSetting.ISO ->
            dialValues(
                status.isoChoices,
                status.iso,
                { isoText(it) },
                isoRuler(status.isoChoices),
            ) {
                change(SettingChange.Iso(it))
            }
        RemoteSetting.EXPOSURE -> {
            val exposure = status.exposureCompensation
            dialValues(
                exposure?.steps?.toList().orEmpty(),
                exposure?.step,
                { exposure?.copy(step = it)?.text().orEmpty() },
                exposure?.run { rulerOf(steps.toList()) { it % stepsPerStop == 0 } },
            ) {
                change(SettingChange.Exposure(it))
            }
        }
        RemoteSetting.TIMER ->
            dialValues(status.selfTimerChoices, status.selfTimer, { timerText(it) }) {
                change(SettingChange.Timer(it))
            }
        // It has only two values, so its button switches between them.
        RemoteSetting.BURST -> DialValues(emptyList(), -1, null) {}
    }

/** Numbers at 200, 400, 800 and so on. There's no room for 100, right next to Auto. */
private fun isoRuler(choices: List<String>): Ruler? {
    val auto = choices.indexOf(RemoteStatus.AUTO_ISO)
    val ruler =
        rulerOf(choices) { iso -> iso.toIntOrNull()?.let { it in FULL_ISOS } == true }
            ?: return null
    val labels = ruler.labels.filterTo(mutableSetOf()) { auto < 0 || it - auto >= ruler.gap }
    return ruler.copy(labels = if (auto < 0) labels else labels + auto)
}

private val FULL_ISOS = List(12) { 100 shl it }

private val FULL_SPEEDS =
    setOf("30\"", "15\"", "8\"", "4\"", "2\"", "1\"", "0.5\"") +
        listOf(4, 8, 15, 30, 60, 125, 250, 500, 1000, 2000, 4000, 8000).map { "1/$it" }

@Composable
private fun <T : Any> dialValues(
    options: List<T>,
    current: T?,
    text: @Composable (T) -> String,
    ruler: Ruler? = null,
    choose: (T) -> Unit,
) =
    DialValues(
        texts = options.map { text(it) },
        current = options.indexOfFirst { it == current },
        ruler = ruler,
        choose = { index -> options.getOrNull(index)?.let(choose) },
    )

/** Null if the camera doesn't say. */
@Composable
fun valueText(setting: RemoteSetting, status: RemoteStatus): String? =
    when (setting) {
        RemoteSetting.WHITE_BALANCE ->
            status.whiteBalance?.let { name ->
                WhiteBalance.of(name)?.let { stringResource(shortName(it)) } ?: shortCustom(name)
            }
        RemoteSetting.APERTURE -> status.aperture?.let { apertureText(it) }
        RemoteSetting.SHUTTER_SPEED -> status.shutterSpeed
        RemoteSetting.ISO -> status.iso?.let { isoText(it) }
        RemoteSetting.EXPOSURE -> status.exposureCompensation?.text()
        RemoteSetting.TIMER -> status.selfTimer?.let { timerText(it) }
        RemoteSetting.BURST ->
            status.isBurst?.let { stringResource(if (it) R.string.burst else R.string.single) }
    }

/** Like [valueText], but never shortened. For screen readers. */
@Composable
fun fullValueText(setting: RemoteSetting, status: RemoteStatus): String? {
    if (setting != RemoteSetting.WHITE_BALANCE) return valueText(setting, status)
    val name = status.whiteBalance ?: return null
    return WhiteBalance.of(name)?.let { stringResource(fullName(it)) } ?: name
}

/** The number of `Custom 1` wouldn't fit on narrow phones. */
@Composable
private fun shortCustom(name: String): String {
    val number = name.removePrefix("Custom ")
    return if (number == name) name else stringResource(R.string.wb_custom_short, number)
}

@StringRes
private fun fullName(value: WhiteBalance): Int =
    when (value) {
        WhiteBalance.AUTO -> R.string.auto
        WhiteBalance.DAYLIGHT -> R.string.wb_daylight
        WhiteBalance.SHADE -> R.string.wb_shade
        WhiteBalance.CLOUDY -> R.string.wb_cloudy
        WhiteBalance.INCANDESCENT -> R.string.wb_incandescent
        WhiteBalance.FLUORESCENT_WARM_WHITE -> R.string.wb_warm_white
        WhiteBalance.FLUORESCENT_COOL_WHITE -> R.string.wb_cool_white
        WhiteBalance.FLUORESCENT_DAY_WHITE -> R.string.wb_day_white
        WhiteBalance.FLUORESCENT_DAYLIGHT -> R.string.wb_fluorescent_daylight
        WhiteBalance.FLASH -> R.string.wb_flash
    }

@StringRes
private fun shortName(value: WhiteBalance): Int =
    when (value) {
        WhiteBalance.INCANDESCENT -> R.string.wb_incandescent_short
        WhiteBalance.FLUORESCENT_WARM_WHITE -> R.string.wb_warm_white_short
        WhiteBalance.FLUORESCENT_COOL_WHITE -> R.string.wb_cool_white_short
        WhiteBalance.FLUORESCENT_DAY_WHITE -> R.string.wb_day_white_short
        WhiteBalance.FLUORESCENT_DAYLIGHT -> R.string.wb_fluorescent_daylight_short
        else -> fullName(value)
    }

/** For example F4.5 or F8. The camera itself sends 8.0. */
@Composable
private fun apertureText(value: String) =
    stringResource(R.string.aperture_value, value.removeSuffix(".0"))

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
