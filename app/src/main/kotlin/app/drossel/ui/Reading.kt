package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import app.drossel.R
import app.drossel.RemoteSetting
import app.drossel.showsVideo
import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance

private val BESIDE_SHUTTER = setOf(RemoteSetting.TIMER, RemoteSetting.BURST, RemoteSetting.VIDEO)

class Reading(
    val setting: RemoteSetting,
    val value: String,
    /** For screen readers, because [value] may be shortened. */
    val fullValue: String,
    /** If null, [sign] is shown instead. */
    @DrawableRes val icon: Int?,
    @StringRes val sign: Int,
) {
    /** Whether it's next to the shutter. */
    val isBeside
        get() = setting in BESIDE_SHUTTER
}

fun changeableSettings(status: RemoteStatus?): Set<RemoteSetting> =
    RemoteSetting.entries.filterTo(mutableSetOf()) { setting ->
        status != null && setting.canSet(status)
    }

/** Null if the camera doesn't say. */
@Composable
fun readingOf(setting: RemoteSetting, status: RemoteStatus?): Reading? {
    if (status == null) return null
    val value = valueText(setting, status) ?: return null
    val icon =
        when (setting) {
            RemoteSetting.WHITE_BALANCE ->
                status.whiteBalance?.let(WhiteBalance::of)?.let(::whiteBalanceIcon)
            RemoteSetting.SHUTTER_SPEED -> R.drawable.ic_shutter_speed
            RemoteSetting.APERTURE -> R.drawable.ic_aperture
            RemoteSetting.EXPOSURE -> R.drawable.ic_exposure
            // Google's icon is the same as for the exposure.
            RemoteSetting.ISO -> null
            RemoteSetting.TIMER -> R.drawable.ic_timer
            RemoteSetting.BURST ->
                if (status.isBurst == true) R.drawable.ic_burst else R.drawable.ic_single
            RemoteSetting.VIDEO ->
                if (status.showsVideo) R.drawable.ic_video else R.drawable.ic_camera
        }
    val sign = if (setting == RemoteSetting.WHITE_BALANCE) R.string.wb else setting.label
    return Reading(setting, value, fullValueText(setting, status).orEmpty(), icon, sign)
}

/** In the order they're shown. */
@Composable
fun readings(status: RemoteStatus?): List<Reading> =
    (RemoteSetting.entries - BESIDE_SHUTTER).mapNotNull { setting ->
        readingOf(setting, status)
    }

@DrawableRes
fun whiteBalanceIcon(value: WhiteBalance): Int =
    when (value) {
        WhiteBalance.AUTO -> R.drawable.ic_wb_auto
        WhiteBalance.DAYLIGHT -> R.drawable.ic_wb_daylight
        WhiteBalance.SHADE -> R.drawable.ic_wb_shade
        WhiteBalance.CLOUDY -> R.drawable.ic_wb_cloudy
        WhiteBalance.INCANDESCENT -> R.drawable.ic_wb_incandescent
        WhiteBalance.FLUORESCENT_WARM_WHITE,
        WhiteBalance.FLUORESCENT_COOL_WHITE,
        WhiteBalance.FLUORESCENT_DAY_WHITE,
        WhiteBalance.FLUORESCENT_DAYLIGHT -> R.drawable.ic_wb_fluorescent
        WhiteBalance.FLASH -> R.drawable.ic_wb_flash
    }
