package app.drossel.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

/** Asks once, when the first transfer starts. Calls [onAsk] right before. */
@Composable
fun AskToNotify(isSaving: Boolean, wasAsked: () -> Boolean, onAsk: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    // Transfers also work without it.
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(isSaving) {
        if (!isSaving) return@LaunchedEffect
        val name = Manifest.permission.POST_NOTIFICATIONS
        val isGranted = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
        if (isGranted || wasAsked()) return@LaunchedEffect
        onAsk()
        permission.launch(name)
    }
}
