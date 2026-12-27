package app.drossel

import androidx.annotation.StringRes
import drossel.camera.RemoteStatus
import drossel.camera.SonyRemote
import drossel.camera.WhiteBalance

/** In the order they're shown. The last three are next to the shutter. */
enum class RemoteSetting(@StringRes val label: Int) {
    WHITE_BALANCE(R.string.white_balance),
    SHUTTER_SPEED(R.string.shutter_speed),
    APERTURE(R.string.aperture),
    EXPOSURE(R.string.exposure_compensation),
    ISO(R.string.iso),
    TIMER(R.string.self_timer),
    BURST(R.string.shooting),
    /** Whether the camera takes photos or videos. Changed with [VideoTrigger]. */
    VIDEO(R.string.shooting);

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
            VIDEO -> status.canSetVideo
        }
}

sealed class SettingChange(val setting: RemoteSetting) {
    /** What the camera will report after the change. */
    abstract fun applyTo(status: RemoteStatus): RemoteStatus

    open fun isIn(status: RemoteStatus): Boolean = applyTo(status) == status

    abstract suspend fun sendTo(remote: SonyRemote)

    data class Balance(val value: WhiteBalance) : SettingChange(RemoteSetting.WHITE_BALANCE) {
        override fun applyTo(status: RemoteStatus) = status.copy(whiteBalance = value.sonyName)

        override suspend fun sendTo(remote: SonyRemote) = remote.setWhiteBalance(value)
    }

    data class Aperture(val value: String) : SettingChange(RemoteSetting.APERTURE) {
        override fun applyTo(status: RemoteStatus) = status.copy(aperture = value)

        override suspend fun sendTo(remote: SonyRemote) = remote.setAperture(value)
    }

    data class ShutterSpeed(val value: String) : SettingChange(RemoteSetting.SHUTTER_SPEED) {
        override fun applyTo(status: RemoteStatus) = status.copy(shutterSpeed = value)

        override suspend fun sendTo(remote: SonyRemote) = remote.setShutterSpeed(value)
    }

    data class Iso(val value: String) : SettingChange(RemoteSetting.ISO) {
        override fun applyTo(status: RemoteStatus) = status.copy(iso = value)

        override suspend fun sendTo(remote: SonyRemote) = remote.setIso(value)
    }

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

    data class Timer(val seconds: Int) : SettingChange(RemoteSetting.TIMER) {
        override fun applyTo(status: RemoteStatus) = status.copy(selfTimer = seconds)

        override suspend fun sendTo(remote: SonyRemote) = remote.setSelfTimer(seconds)
    }
}
