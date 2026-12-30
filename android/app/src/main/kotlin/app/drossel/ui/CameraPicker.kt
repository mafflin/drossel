package app.drossel.ui

import android.app.Activity
import android.companion.AssociationRequest
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceManager.RESULT_DISCOVERY_TIMEOUT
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

/** Printers and TVs may match too. */
val CAMERA_WIFI_NAME: Pattern = Pattern.compile("DIRECT-.+")

private val TIMEOUT = 30.seconds

/** Android's list of nearby devices. Needs no location permission, but location must be on. */
class CameraPicker(
    private val manager: CompanionDeviceManager,
    private val launcher: ManagedActivityResultLauncher<IntentSenderRequest, ActivityResult>,
    private val onNotFound: () -> Unit,
) {
    /** True until Android shows its list. */
    var isLooking by mutableStateOf(false)
        private set

    // Newer Android versions still call onDeviceFound.
    @Suppress("OVERRIDE_DEPRECATION")
    private val callback =
        object : CompanionDeviceManager.Callback() {
            override fun onDeviceFound(list: IntentSender) {
                if (!isLooking) return
                isLooking = false
                launcher.launch(IntentSenderRequest.Builder(list).build())
            }

            /** Also called when the user closes the list, which [giveUp] ignores. */
            override fun onFailure(error: CharSequence?) = giveUp()
        }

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

    fun giveUp() {
        if (!isLooking) return
        isLooking = false
        onNotFound()
    }

    fun forget() {
        isLooking = false
    }
}

/** Null if the phone doesn't support it. */
@Composable
fun rememberCameraPicker(onPicked: (ssid: String) -> Unit, onNotFound: () -> Unit): CameraPicker? {
    val context = LocalContext.current
    val picked by rememberUpdatedState(onPicked)
    val notFound by rememberUpdatedState(onNotFound)
    val manager = remember(context) { context.companionDeviceManager() }
    val launcher =
        rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
            val isPicked = result.resultCode == Activity.RESULT_OK
            val ssid = if (isPicked) pickedSsid(result.data) else null
            if (isPicked) manager?.dropAssociations()
            when {
                ssid != null -> picked(ssid)
                // Otherwise the user closed the list.
                isPicked || result.resultCode == RESULT_DISCOVERY_TIMEOUT -> notFound()
            }
        }
    if (manager == null) return null
    val picker = remember(manager, launcher) { CameraPicker(manager, launcher) { notFound() } }
    GiveUpAfterTimeout(picker)
    ForgetWhenLeaving(picker)
    return picker
}

@Composable
private fun GiveUpAfterTimeout(picker: CameraPicker) =
    LaunchedEffect(picker, picker.isLooking) {
        if (!picker.isLooking) return@LaunchedEffect
        delay(TIMEOUT)
        picker.giveUp()
    }

/** The list must not open while the screen fades out. */
@Composable
private fun ForgetWhenLeaving(picker: CameraPicker) {
    val isLeaving = LocalIsLeaving.current
    LaunchedEffect(picker, isLeaving) { if (isLeaving) picker.forget() }
    DisposableEffect(picker) { onDispose { picker.forget() } }
}

private fun Context.companionDeviceManager(): CompanionDeviceManager? =
    if (packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
        getSystemService(CompanionDeviceManager::class.java)
    } else {
        null
    }

@Suppress("DEPRECATION") // The replacements need Android 13 and 14.
private fun pickedSsid(result: Intent?): String? =
    result
        ?.let { intent ->
            IntentCompat.getParcelableExtra(
                intent,
                CompanionDeviceManager.EXTRA_DEVICE,
                ScanResult::class.java,
            )
        }
        ?.SSID
        ?.takeIf(String::isNotBlank)

/** Removes the permanent link that Android creates to a picked device. */
private fun CompanionDeviceManager.dropAssociations() {
    try {
        disassociateAll()
    } catch (_: RuntimeException) {
        // Harmless if it stays.
    }
}

@Suppress("DEPRECATION") // The replacements need Android 13.
private fun CompanionDeviceManager.disassociateAll() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        for (association in myAssociations) disassociate(association.id)
    } else {
        for (address in associations) disassociate(address)
    }
}
