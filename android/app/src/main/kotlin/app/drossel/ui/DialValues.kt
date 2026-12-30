package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import drossel.camera.ExposureCompensation
import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance

/** The same as from Kotlin's `indexOf`. */
private const val NOT_IN_LIST = -1

private val RULER_GAPS = ExposureCompensation.HALVES_PER_STOP..ExposureCompensation.THIRDS_PER_STOP

private const val LOWEST_ISO = 100
private const val HIGHEST_ISO = 204_800

/** 100, 200, 400 and so on. */
private val FULL_ISOS =
    generateSequence(LOWEST_ISO) { iso -> iso * 2 }.takeWhile { iso -> iso <= HIGHEST_ISO }.toSet()

/** Each lets in half as much light as the one before, written like on the camera. */
private val FULL_SPEEDS_IN_SECONDS = setOf("30\"", "15\"", "8\"", "4\"", "2\"", "1\"", "0.5\"")

/** The faster ones: 4 is 1/4 of a second. */
private val FULL_SPEED_FRACTIONS = listOf(4, 8, 15, 30, 60, 125, 250, 500, 1000, 2000, 4000, 8000)

private val FULL_SPEEDS =
    FULL_SPEEDS_IN_SECONDS + FULL_SPEED_FRACTIONS.map { fraction -> "1/$fraction" }

class DialValues(
    val texts: List<String>,
    /** [NOT_IN_LIST] if the camera has another value. */
    val current: Int,
    /** For many values. */
    val ruler: Ruler?,
    val choose: (Int) -> Unit,
)

/** Only the values at [labels] have a number, about every [gap]. */
data class Ruler(val labels: Set<Int>, val gap: Int)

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
        // Each tap on their buttons sets the next value.
        RemoteSetting.TIMER,
        RemoteSetting.BURST,
        RemoteSetting.VIDEO ->
            DialValues(texts = emptyList(), current = NOT_IN_LIST, ruler = null) {}
    }

@Composable
private fun whiteBalanceValues(
    status: RemoteStatus,
    whiteBalances: List<WhiteBalance>,
    change: (SettingChange) -> Unit,
) =
    valuesOf(
        whiteBalances,
        status.whiteBalance?.let(WhiteBalance::of),
        { balance -> stringResource(shortName(balance)) },
    ) { balance ->
        change(SettingChange.Balance(balance))
    }

@Composable
private fun apertureValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    valuesOf(
        status.apertureChoices,
        status.aperture,
        { aperture -> apertureText(aperture) },
    ) { aperture ->
        change(SettingChange.Aperture(aperture))
    }

@Composable
private fun shutterSpeedValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    valuesOf(
        status.shutterSpeedChoices,
        status.shutterSpeed,
        { speed -> speed },
        rulerOf(status.shutterSpeedChoices) { speed -> speed in FULL_SPEEDS },
    ) { speed ->
        change(SettingChange.ShutterSpeed(speed))
    }

@Composable
private fun isoValues(status: RemoteStatus, change: (SettingChange) -> Unit) =
    valuesOf(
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
    valuesOf(
        exposure?.steps?.toList().orEmpty(),
        exposure?.step,
        { step -> exposure?.copy(step = step)?.text().orEmpty() },
        exposure?.run { rulerOf(steps.toList()) { step -> step % stepsPerStop == 0 } },
    ) { step ->
        change(SettingChange.Exposure(step))
    }

@Composable
private fun <T : Any> valuesOf(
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

/** Numbers at 200, 400, 800 and so on. There's no room for 100 next to Auto. */
private fun isoRuler(choices: List<String>): Ruler? {
    val auto = choices.indexOf(RemoteStatus.AUTO_ISO)
    val ruler = rulerOf(choices) { iso -> iso.toIntOrNull() in FULL_ISOS } ?: return null
    val labels =
        ruler.labels.filterTo(mutableSetOf()) { index ->
            auto == NOT_IN_LIST || index - auto >= ruler.gap
        }
    return ruler.copy(labels = if (auto == NOT_IN_LIST) labels else labels + auto)
}

/** Null if there are too few full values, or if they aren't evenly spread. */
private fun <T> rulerOf(options: List<T>, isFull: (T) -> Boolean): Ruler? {
    val full = options.indices.filter { index -> isFull(options[index]) }
    val gaps = full.zipWithNext { index, nextIndex -> nextIndex - index }
    val gap = gaps.minOrNull()
    if (gap == null || gap !in RULER_GAPS) return null
    return Ruler(full.toSet(), gap)
}
