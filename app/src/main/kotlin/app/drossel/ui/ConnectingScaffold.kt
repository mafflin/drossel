package app.drossel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The whole screen around [Connecting]. */
@Composable
fun ConnectingScaffold(cameraName: String, onBack: () -> Unit, connecting: @Composable () -> Unit) =
    Scaffold(
        topBar = { TopBar(cameraName, onBack) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) { connecting() }
    }
