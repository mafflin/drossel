package app.drossel.ui

import android.app.Activity
import android.companion.AssociationRequest
import android.companion.CompanionDeviceManager
import android.companion.WifiDeviceFilter
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.os.Build
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import java.util.regex.Pattern
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** What Sony cameras' Wi-Fi names look like. Printers and TVs may use the same start. */
val CAMERA_WIFI_NAME: Pattern = Pattern.compile("DIRECT-.+")

/**
 * Android's own list of nearby devices. Unlike scanning for Wi-Fi networks ourselves, it needs no
 * location permission. Location must still be switched on.
 */
class CameraPicker(
    private val manager: CompanionDeviceManager,
    private val launcher: ManagedActivityResultLauncher<IntentSenderRequest, ActivityResult>,
    private val onNotFound: () -> Unit,
) {
    /** True until Android shows its list. */
    var isLooking by mutableStateOf(false)
        private set

    fun open() {
        val filter = WifiDeviceFilter.Builder().setNamePattern(CAMERA_WIFI_NAME).build()
        isLooking = true
        try {
            manager.associate(
                AssociationRequest.Builder().addDeviceFilter(filter).build(),
                callback,
                null,
            )
        } catch (_: RuntimeException) {
            giveUp()
        }
    }

    // Newer Android versions pass their equivalent of onDeviceFound on to it.
    @Suppress("OVERRIDE_DEPRECATION")
    private val callback =
        object : CompanionDeviceManager.Callback() {
            override fun onDeviceFound(list: IntentSender) {
                if (!isLooking) return
                isLooking = false
                launcher.launch(IntentSenderRequest.Builder(list).build())
            }

            /** Also called when the user closes the list. The list's own result covers that. */
            override fun onFailure(error: CharSequence?) = giveUp()
        }

    fun giveUp() {
        if (!isLooking) return
        isLooking = false
        onNotFound()
    }

    fun forget() {
        isLooking = false
    }
}

/** Null if this phone doesn't have such a list. */
@Composable
fun rememberCameraPicker(onPicked: (ssid: String) -> Unit, onNotFound: () -> Unit): CameraPicker? {
    val context = LocalContext.current
    val picked by rememberUpdatedState(onPicked)
    val notFound by rememberUpdatedState(onNotFound)
    val manager = remember(context) { context.companionDeviceManager() }
    val launcher =
        rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
            when (result.resultCode) {
                Activity.RESULT_OK -> {
                    val ssid = pickedSsid(result.data)
                    manager?.dropAssociations()
                    if (ssid != null) picked(ssid) else notFound()
                }
                CompanionDeviceManager.RESULT_DISCOVERY_TIMEOUT -> notFound()
            // Otherwise the user closed the list.
            }
        }
    val picker =
        remember(manager, launcher) { manager?.let { CameraPicker(it, launcher) { notFound() } } }
            ?: return null

    LaunchedEffect(picker, picker.isLooking) {
        if (picker.isLooking) {
            delay(TIMEOUT)
            picker.giveUp()
        }
    }
    // Not only once it's gone: the list must not open while the screen fades out either.
    val isLeaving = LocalIsLeaving.current
    LaunchedEffect(picker, isLeaving) { if (isLeaving) picker.forget() }
    DisposableEffect(picker) { onDispose { picker.forget() } }
    return picker
}

private fun Context.companionDeviceManager(): CompanionDeviceManager? =
    if (packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
        getSystemService(CompanionDeviceManager::class.java)
    } else {
        null
    }

@Suppress("DEPRECATION") // The replacements need Android 13 and 14.
private fun pickedSsid(data: Intent?): String? =
    data
        ?.let {
            IntentCompat.getParcelableExtra(
                it,
                CompanionDeviceManager.EXTRA_DEVICE,
                ScanResult::class.java,
            )
        }
        ?.SSID
        ?.takeIf { it.isNotBlank() }

/** Android links the picked device to the app for good. We only wanted its name. */
@Suppress("DEPRECATION")
private fun CompanionDeviceManager.dropAssociations() =
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            myAssociations.forEach { disassociate(it.id) }
        } else {
            associations.forEach { disassociate(it) }
        }
    } catch (_: RuntimeException) {
        // Harmless if it stays.
    }

private val TIMEOUT = 30.seconds
