package app.drossel

import androidx.annotation.StringRes
import drossel.camera.RemoteStatus
import drossel.camera.SonyRemote
import drossel.camera.WhiteBalance

/**
 * What can be changed from the phone, if the camera allows it. In the order they're shown, except
 * for [TIMER] and [BURST], which are next to the shutter.
 */
enum class RemoteSetting(@StringRes val label: Int) {
    WHITE_BALANCE(R.string.white_balance),
    SHUTTER_SPEED(R.string.shutter_speed),
    APERTURE(R.string.aperture),
    EXPOSURE(R.string.exposure_compensation),
    ISO(R.string.iso),
    TIMER(R.string.self_timer),
    BURST(R.string.shooting);

    fun canSet(status: RemoteStatus): Boolean =
        when (this) {
            WHITE_BALANCE -> status.canSetWhiteBalance
            APERTURE -> status.canSetAperture && status.apertureChoices.size > 1
            SHUTTER_SPEED -> status.canSetShutterSpeed && status.shutterSpeedChoices.size > 1
            ISO -> status.canSetIso && status.isoChoices.size > 1
            EXPOSURE ->
                status.canSetExposureCompensation && status.exposureCompensation?.canChange == true
            TIMER ->
                status.canSetSelfTimer &&
                    status.selfTimer != null &&
                    status.selfTimerChoices.size > 1
            BURST -> status.canSetBurst
        }
}

/** A new value for one [setting]. */
sealed class SettingChange(val setting: RemoteSetting) {
    /** What the camera will report once it has taken over the change. */
    abstract fun applyTo(status: RemoteStatus): RemoteStatus

    /** Whether the camera reports it. */
    open fun isIn(status: RemoteStatus): Boolean = applyTo(status) == status

    abstract suspend fun sendTo(remote: SonyRemote)

    /** One of [Remote.whiteBalances]. */
    data class Balance(val value: WhiteBalance) : SettingChange(RemoteSetting.WHITE_BALANCE) {
        override fun applyTo(status: RemoteStatus) = status.copy(whiteBalance = value.sonyName)

        override suspend fun sendTo(remote: SonyRemote) = remote.setWhiteBalance(value)
    }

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

        override fun isIn(status: RemoteStatus) = status.exposureCompensation?.step == step

        override suspend fun sendTo(remote: SonyRemote) = remote.setExposureCompensation(step)
    }

    data class Burst(val isBurst: Boolean) : SettingChange(RemoteSetting.BURST) {
        override fun applyTo(status: RemoteStatus) = status.withBurst(isBurst)

        override fun isIn(status: RemoteStatus) =
            status.isBurst == isBurst && status.isContinuous == isBurst

        override suspend fun sendTo(remote: SonyRemote) = remote.setBurst(isBurst)
    }

    /** One of [RemoteStatus.selfTimerChoices]. */
    data class Timer(val seconds: Int) : SettingChange(RemoteSetting.TIMER) {
        override fun applyTo(status: RemoteStatus) = status.copy(selfTimer = seconds)

        override suspend fun sendTo(remote: SonyRemote) = remote.setSelfTimer(seconds)
    }
}
