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
    private val model: AppViewModel by viewModels { AppViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // After rotating the phone, it's still the old intent.
        if (savedInstanceState == null) stopIfAsked(intent)
        setContent { DrosselRoot(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        stopIfAsked(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as DrosselApp).onScreenStart()
        // The screen shows the result now.
        getSystemService(NotificationManager::class.java).cancel(TransferService.RESULT)
    }

    override fun onStop() {
        (application as DrosselApp).onScreenStop()
        super.onStop()
    }

    private fun stopIfAsked(intent: Intent) {
        // Opening the app from the recent apps repeats the last intent.
        val isRepeated = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (TransferService.asksToStop(intent) && !isRepeated) model.askToStop()
    }
}
