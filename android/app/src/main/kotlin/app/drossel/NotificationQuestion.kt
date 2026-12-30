package app.drossel

import android.content.Context
import androidx.core.content.edit

/** Remembers whether the app has asked for the permission to show notifications. */
class NotificationQuestion(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    val wasAsked: Boolean
        get() = preferences.getBoolean(ASKED, false)

    fun setAsked() {
        preferences.edit { putBoolean(ASKED, true) }
    }

    private companion object {
        // Changing these would ask everyone again.
        const val PREFERENCES = "notifications"
        const val ASKED = "asked_to_notify"
    }
}
