package app.drossel.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn

/**
 * With the screen off, Android could put the app and the Wi-Fi to sleep. Not needed while saving,
 * because [app.drossel.TransferService] keeps them going.
 */
@Composable fun KeepScreenOn() = Spacer(Modifier.keepScreenOn())
