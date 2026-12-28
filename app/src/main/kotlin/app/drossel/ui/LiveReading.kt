package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import drossel.camera.RemoteStatus

@Composable
fun LiveReading(
    live: LiveState,
    dial: OpenDial?,
    reading: Reading,
    modifier: Modifier,
) {
    val setting = reading.setting
    if (setting !in live.changeable) {
        FixedReading(reading, modifier)
        return
    }
    val isOpen = setting == live.open
    val usual = live.remote.status?.let { status -> usualValue(setting, status) }
    val underMark = if (isOpen) live.dial.preview else null
    ReadingButton(
        reading,
        preview = underMark?.let { index -> dial?.values?.texts?.getOrNull(index) },
        previewIcon = underMark?.let { index -> previewIcon(live, setting, index) },
        isOpen = isOpen,
        enabled = live.canChange(setting),
        onReset = usual?.let { change -> { live.reset(setting, change) } },
        modifier,
    ) {
        live.tap(setting, usual)
    }
}

/** Only the white balance has a different icon for each value. */
private fun previewIcon(live: LiveState, setting: RemoteSetting, index: Int): Int? {
    if (setting != RemoteSetting.WHITE_BALANCE) return null
    return live.remote.whiteBalances?.getOrNull(index)?.let(::whiteBalanceIcon)
}

/** Set by a double tap. */
private fun usualValue(setting: RemoteSetting, status: RemoteStatus): SettingChange? =
    when (setting) {
        RemoteSetting.EXPOSURE -> SettingChange.Exposure(step = 0)
        RemoteSetting.ISO -> autoIso(status)
        else -> null
    }

private fun autoIso(status: RemoteStatus): SettingChange? {
    val hasAuto = RemoteStatus.AUTO_ISO in status.isoChoices
    return if (hasAuto) SettingChange.Iso(RemoteStatus.AUTO_ISO) else null
}
