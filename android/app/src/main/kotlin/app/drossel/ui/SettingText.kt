package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.drossel.R
import app.drossel.RemoteSetting
import app.drossel.showsVideo
import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance

private const val CUSTOM_PREFIX = "Custom "

private const val NO_DECIMALS = ".0"

/** For screen readers. Unlike [valueText], never shortened. */
@Composable
fun fullValueText(setting: RemoteSetting, status: RemoteStatus): String? {
    if (setting != RemoteSetting.WHITE_BALANCE) return valueText(setting, status)
    val name = status.whiteBalance ?: return null
    val balance = WhiteBalance.of(name) ?: return name
    return stringResource(fullName(balance))
}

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
        RemoteSetting.BURST -> status.isBurst?.let { isBurst -> burstText(isBurst) }
        RemoteSetting.VIDEO -> videoText(status)
    }

/** For example F4.5 or F8. The camera sends 8.0. */
@Composable
fun apertureText(value: String): String =
    stringResource(R.string.aperture_value, value.removeSuffix(NO_DECIMALS))

@Composable
fun isoText(value: String): String =
    if (value == RemoteStatus.AUTO_ISO) stringResource(R.string.auto) else value

@StringRes
fun shortName(value: WhiteBalance): Int =
    when (value) {
        WhiteBalance.INCANDESCENT -> R.string.wb_incandescent_short
        WhiteBalance.FLUORESCENT_WARM_WHITE -> R.string.wb_warm_white_short
        WhiteBalance.FLUORESCENT_COOL_WHITE -> R.string.wb_cool_white_short
        WhiteBalance.FLUORESCENT_DAY_WHITE -> R.string.wb_day_white_short
        WhiteBalance.FLUORESCENT_DAYLIGHT -> R.string.wb_fluorescent_daylight_short
        else -> fullName(value)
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

@Composable
private fun whiteBalanceText(name: String): String {
    val balance = WhiteBalance.of(name) ?: return shortCustom(name)
    return stringResource(shortName(balance))
}

/** The number of `Custom 1` wouldn't fit on narrow phones. */
@Composable
private fun shortCustom(name: String): String {
    val number = name.removePrefix(CUSTOM_PREFIX)
    return if (number == name) name else stringResource(R.string.wb_custom_short, number)
}

@Composable
private fun timerText(seconds: Int): String {
    if (seconds == RemoteStatus.TIMER_OFF) return stringResource(R.string.off)
    return stringResource(R.string.seconds, seconds)
}

@Composable
private fun burstText(isBurst: Boolean) =
    stringResource(if (isBurst) R.string.burst else R.string.single)

/** Null for a camera that can't switch, and only shows that with videos. */
@Composable
private fun videoText(status: RemoteStatus): String? =
    when {
        status.showsVideo -> stringResource(R.string.video)
        status.canSetVideo -> stringResource(R.string.photo)
        else -> null
    }
