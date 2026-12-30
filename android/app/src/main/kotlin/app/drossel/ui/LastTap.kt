package app.drossel.ui

import android.os.SystemClock
import app.drossel.RemoteSetting

private const val DOUBLE_TAP_MS = 350L

/** Recognises double taps. */
class LastTap {
    private var setting: RemoteSetting? = null
    private var time = 0L

    /** Returns true for the second tap of a double tap. */
    fun recordTap(tapped: RemoteSetting): Boolean {
        val now = SystemClock.uptimeMillis()
        val isSecond = tapped == setting && now - time < DOUBLE_TAP_MS
        setting = tapped
        time = now
        return isSecond
    }
}
