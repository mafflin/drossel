package app.drossel

import androidx.annotation.StringRes
import drossel.camera.RemoteStatus
import drossel.camera.SonyRemote

/** What can be changed from the phone, if the camera allows it. In the order they're shown. */
enum class RemoteSetting(@StringRes val label: Int, @StringRes val longName: Int = label) {
    APERTURE(R.string.aperture),
    SHUTTER_SPEED(R.string.shutter_speed),
    ISO(R.string.iso),
    EXPOSURE(R.string.exposure, R.string.exposure_compensation),
    TIMER(R.string.timer, R.string.self_timer);

    fun canSet(status: RemoteStatus): Boolean =
        when (this) {
            APERTURE -> status.canSetAperture && status.apertureChoices.size > 1
            SHUTTER_SPEED -> status.canSetShutterSpeed && status.shutterSpeedChoices.size > 1
            ISO -> status.canSetIso && status.isoChoices.size > 1
            EXPOSURE -> status.canSetExposureCompensation && status.exposureCompensation != null
            TIMER ->
                status.canSetSelfTimer &&
                    status.selfTimer != null &&
                    status.selfTimerChoices.size > 1
        }

    /** While the camera is busy, it offers less. That's no reason to close the dial. */
    fun isOffered(status: RemoteStatus?): Boolean =
        when {
            status == null -> false
            this == EXPOSURE && status.exposureCompensation == null -> false
            else -> canSet(status) || !status.isIdle
        }
}

/** A new value for one [setting]. */
sealed class SettingChange(val setting: RemoteSetting) {
    /** What the camera will report once it has taken over the change. */
    abstract fun applyTo(status: RemoteStatus): RemoteStatus

    abstract suspend fun sendTo(remote: SonyRemote)

    /** One of [RemoteStatus.apertureChoices]. */
    data class Aperture(val value: String) : SettingChange(RemoteSetting.APERTURE) {
        override fun applyTo(status: RemoteStatus) = status.copy(aperture = value)

        override suspend fun sendTo(remote: SonyRemote) = remote.setAperture(value)
    }

    /** One of [RemoteStatus.shutterSpeedChoices]. */
    data class ShutterSpeed(val value: String) : SettingChange(RemoteSetting.SHUTTER_SPEED) {
        override fun applyTo(status: RemoteStatus) = status.copy(shutterSpeed = value)

        override suspend fun sendTo(remote: SonyRemote) = remote.setShutterSpeed(value)
    }

    /** One of [RemoteStatus.isoChoices]. */
    data class Iso(val value: String) : SettingChange(RemoteSetting.ISO) {
        override fun applyTo(status: RemoteStatus) = status.copy(iso = value)

        override suspend fun sendTo(remote: SonyRemote) = remote.setIso(value)
    }

    /** One of [drossel.camera.ExposureCompensation.steps]. */
    data class Exposure(val step: Int) : SettingChange(RemoteSetting.EXPOSURE) {
        override fun applyTo(status: RemoteStatus) =
            status.copy(exposureCompensation = status.exposureCompensation?.copy(step = step))

        override suspend fun sendTo(remote: SonyRemote) = remote.setExposureCompensation(step)
    }

    /** One of [RemoteStatus.selfTimerChoices]. */
    data class Timer(val seconds: Int) : SettingChange(RemoteSetting.TIMER) {
        override fun applyTo(status: RemoteStatus) = status.copy(selfTimer = seconds)

        override suspend fun sendTo(remote: SonyRemote) = remote.setSelfTimer(seconds)
    }
}
