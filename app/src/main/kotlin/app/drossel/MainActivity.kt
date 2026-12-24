package app.drossel

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.drossel.ui.DrosselRoot

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not after rotating the phone, because then it's still the old intent.
        if (savedInstanceState == null) handle(intent)
        setContent { DrosselRoot(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        // Opening the app from the recent apps repeats the last intent.
        val isRepeated = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (TransferService.asksToStop(intent) && !isRepeated) model.askToStop()
    }

    override fun onStart() {
        super.onStart()
        (application as DrosselApp).visibleScreens++
        // The screen shows the result now.
        getSystemService(NotificationManager::class.java).cancel(TransferService.RESULT)
    }

    override fun onStop() {
        (application as DrosselApp).visibleScreens--
        super.onStop()
    }
}
