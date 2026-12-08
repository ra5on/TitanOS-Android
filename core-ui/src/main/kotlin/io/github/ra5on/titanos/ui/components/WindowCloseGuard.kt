package io.github.ra5on.titanos.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

enum class CloseProtection { Clean, Unsaved, Busy }

class WindowCloseGuard {
    private val checks = mutableSetOf<() -> CloseProtection>()

    fun register(check: () -> CloseProtection): () -> Unit {
        checks.add(check)
        return { checks.remove(check) }
    }

    fun status(): CloseProtection = checks.maxOfOrNull { it() } ?: CloseProtection.Clean
}

val LocalWindowCloseGuard = staticCompositionLocalOf<WindowCloseGuard?> { null }

@Composable
fun ProtectWindow(dirty: Boolean, busy: Boolean = false) {
    val guard = LocalWindowCloseGuard.current ?: return
    val current = rememberUpdatedState(when {
        busy -> CloseProtection.Busy
        dirty -> CloseProtection.Unsaved
        else -> CloseProtection.Clean
    })
    DisposableEffect(guard) {
        val unregister = guard.register { current.value }
        onDispose { unregister() }
    }
}
