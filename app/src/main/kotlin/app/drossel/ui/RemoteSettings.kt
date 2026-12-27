package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.drossel.R
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import app.drossel.showsVideo
import drossel.camera.ExposureCompensation
import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance
import kotlin.math.abs

class DialValues(
    val texts: List<String>,
    /** -1 if it's not in the list. */
    val current: Int,
    /** For many values. */
    val ruler: Ruler?,
    val choose: (Int) -> Unit,
)

/** Only the values at [labels] have a number, about every [gap]. */
data class Ruler(val labels: Set<Int>, val gap: Int)

/** Null if there are too few full values, or if they aren't evenly spread. */
private fun <T> rulerOf(options: List<T>, isFull: (T) -> Boolean): Ruler? {
    val full = options.indices.filter { index -> isFull(options[index]) }
    val gaps = full.zipWithNext { index, nextIndex -> nextIndex - index }
    val gap = gaps.minOrNull()
    if (gap == null || gap !in RULER_GAPS) return null
    return Ruler(full.toSet(), gap)
}

/** Cameras change values in half or third steps. */
private val RULER_GAPS = 2..3

@Composable
fun dialValues(
    setting: RemoteSetting,
    status: RemoteStatus,
    whiteBalances: List<WhiteBalance>,
    change: (SettingChange) -> Unit,
): DialValues =
    when (setting) {
        RemoteSetting.WHITE_BALANCE -> whiteBalanceValues(status, whiteBalances, change)
        RemoteSetting.APERTURE -> apertureValues(status, change)
        RemoteSetting.SHUTTER_SPEED -> shutterSpeedValues(status, change)
        RemoteSetting.ISO -> isoValues(status, change)
        RemoteSetting.EXPOSURE -> exposureValues(status.exposureCompensation, change)
        RemoteSetting.TIMER -> timerValues(status, change)
        // Their buttons switch between two values.
        RemoteSetting.BURST,
        RemoteSetting.VIDEO -> DialValues(texts = emptyList(), current = -1, ruler = null) {}
    }

@Composable
private fun whiteBalanceValues(
    status: RemoteStatus,
    whiteBalances: List<WhiteBalance>,
    change: (SettingChange) -> Unit,
) =
    dialValues(
        whiteBalances,
        status.whiteBalance?.let(WhiteBalance::of),
        { balance -> stringResource(shortName(balance)) },
    ) { balance ->
        change(SettingChange.Balance(balance))
    }

@Composable
private fun apertureValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    dialValues(
        status.apertureChoices,
        status.aperture,
        { aperture -> apertureText(aperture) },
    ) { aperture ->
        change(SettingChange.Aperture(aperture))
    }

@Composable
private fun shutterSpeedValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    dialValues(
        status.shutterSpeedChoices,
        status.shutterSpeed,
        { speed -> speed },
        rulerOf(status.shutterSpeedChoices) { speed -> speed in FULL_SPEEDS },
    ) { speed ->
        change(SettingChange.ShutterSpeed(speed))
    }

@Composable
private fun isoValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    dialValues(
        status.isoChoices,
        status.iso,
        { iso -> isoText(iso) },
        isoRuler(status.isoChoices),
    ) { iso ->
        change(SettingChange.Iso(iso))
    }

@Composable
private fun exposureValues(
    exposure: ExposureCompensation?,
    change: (SettingChange) -> Unit,
) =
    dialValues(
        exposure?.steps?.toList().orEmpty(),
        exposure?.step,
        { step -> exposure?.copy(step = step)?.text().orEmpty() },
        exposure?.run { rulerOf(steps.toList()) { step -> step % stepsPerStop == 0 } },
    ) { step ->
        change(SettingChange.Exposure(step))
    }

@Composable
private fun timerValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    dialValues(
        status.selfTimerChoices,
        status.selfTimer,
        { seconds -> timerText(seconds) },
    ) { seconds ->
        change(SettingChange.Timer(seconds))
    }

/** Numbers at 200, 400, 800 and so on. There's no room for 100 next to Auto. */
private fun isoRuler(choices: List<String>): Ruler? {
    val auto = choices.indexOf(RemoteStatus.AUTO_ISO)
    val ruler = rulerOf(choices) { iso -> iso.toIntOrNull() in FULL_ISOS } ?: return null
    val labels =
        ruler.labels.filterTo(mutableSetOf()) { index -> auto < 0 || index - auto >= ruler.gap }
    return ruler.copy(labels = if (auto < 0) labels else labels + auto)
}

private const val LOWEST_ISO = 100
private const val HIGHEST_ISO = 204_800

/** 100, 200, 400 and so on. */
private val FULL_ISOS =
    generateSequence(LOWEST_ISO) { iso -> iso * 2 }.takeWhile { iso -> iso <= HIGHEST_ISO }.toSet()

private val FULL_SPEEDS =
    setOf("30\"", "15\"", "8\"", "4\"", "2\"", "1\"", "0.5\"") +
        listOf(4, 8, 15, 30, 60, 125, 250, 500, 1000, 2000, 4000, 8000).map { fraction ->
            "1/$fraction"
        }

@Composable
private fun <T : Any> dialValues(
    options: List<T>,
    current: T?,
    text: @Composable (T) -> String,
    ruler: Ruler? = null,
    choose: (T) -> Unit,
) =
    DialValues(
        texts = options.map { option -> text(option) },
        current = options.indexOfFirst { option -> option == current },
        ruler = ruler,
        choose = { index -> options.getOrNull(index)?.let(choose) },
    )

/** Null if the camera doesn't say. */
@Composable
fun valueText(setting: RemoteSetting, status: RemoteStatus): String? =
    when (setting) {
        RemoteSetting.WHITE_BALANCE -> status.whiteBalance?.let { name -> whiteBalanceText(name) }
        RemoteSetting.APERTURE -> status.aperture?.let { aperture -> apertureText(aperture) }
        RemoteSetting.SHUTTER_SPEED -> status.shutterSpeed
        RemoteSetting.ISO -> status.iso?.let { iso -> isoText(iso) }
        RemoteSetting.EXPOSURE -> status.exposureCompensation?.text()
        RemoteSetting.TIMER -> status.selfTimer?.let { seconds -> timerText(seconds) }
        RemoteSetting.BURST ->
            status.isBurst?.let { isBurst ->
                stringResource(if (isBurst) R.string.burst else R.string.single)
            }
        RemoteSetting.VIDEO -> videoText(status)
    }

/** Null for a camera that can't switch, and only shows that with videos. */
@Composable
private fun videoText(status: RemoteStatus): String? =
    when {
        status.showsVideo -> stringResource(R.string.video)
        status.canSetVideo -> stringResource(R.string.photo)
        else -> null
    }

@Composable
private fun whiteBalanceText(name: String): String {
    val balance = WhiteBalance.of(name) ?: return shortCustom(name)
    return stringResource(shortName(balance))
}

/** For screen readers. Unlike [valueText], never shortened. */
@Composable
fun fullValueText(setting: RemoteSetting, status: RemoteStatus): String? {
    if (setting != RemoteSetting.WHITE_BALANCE) return valueText(setting, status)
    val name = status.whiteBalance ?: return null
    val balance = WhiteBalance.of(name) ?: return name
    return stringResource(fullName(balance))
}

/** The number of `Custom 1` wouldn't fit on narrow phones. */
@Composable
private fun shortCustom(name: String): String {
    val number = name.removePrefix(CUSTOM_PREFIX)
    return if (number == name) name else stringResource(R.string.wb_custom_short, number)
}

private const val CUSTOM_PREFIX = "Custom "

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

/** For example F4.5 or F8. The camera sends 8.0. */
@Composable
private fun apertureText(value: String) =
    stringResource(R.string.aperture_value, value.removeSuffix(NO_DECIMALS))

private const val NO_DECIMALS = ".0"

@Composable
private fun isoText(value: String) =
    if (value == RemoteStatus.AUTO_ISO) stringResource(R.string.auto) else value

@Composable
private fun timerText(seconds: Int) =
    if (seconds == RemoteStatus.TIMER_OFF) {
        stringResource(R.string.off)
    } else {
        stringResource(R.string.seconds, seconds)
    }

/** For example −1⅓, like on the camera. */
fun ExposureCompensation.text(): String {
    if (step == 0) return "0"
    val whole = abs(step) / stepsPerStop
    val rest = abs(step) % stepsPerStop
    val part =
        when {
            rest == 0 -> ""
            stepsPerStop == 2 -> "½"
            rest == 1 -> "⅓"
            else -> "⅔"
        }
    val sign = if (step > 0) "+" else "−"
    val number = if (whole > 0) "$whole" else ""
    return sign + number + part
}
