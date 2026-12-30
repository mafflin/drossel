package app.drossel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue

/** Can close its content and restore what the content remembered, as Android does. */
class RestorableScreen {
    private var registry by mutableStateOf(registryWith(values = null))
    private var isShown by mutableStateOf(true)
    private var savedValues: Map<String, List<Any?>>? = null

    @Composable
    fun Restorable(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
            if (isShown) content()
        }
    }

    fun close() {
        savedValues = registry.performSave()
        isShown = false
    }

    fun reopen() {
        registry = registryWith(savedValues)
        isShown = true
    }

    private fun registryWith(values: Map<String, List<Any?>>?) =
        SaveableStateRegistry(values) { true }
}
