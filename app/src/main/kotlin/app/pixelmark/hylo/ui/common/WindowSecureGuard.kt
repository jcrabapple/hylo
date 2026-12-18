package app.pixelmark.hylo.ui.common

import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.WeakHashMap

/**
 * Reference-counted coordinator for [WindowManager.LayoutParams.FLAG_SECURE] so overlapping secure
 * overlays (for example, opening [LiveBrowserSheet] over [SecretVaultSheet]) never clear screen
 * capture protection until the final secure surface disposes.
 */
object WindowSecureGuard {

    private data class Entry(
        var count: Int,
        val wasAlreadySecure: Boolean,
    )

    private val entries = WeakHashMap<Window, Entry>()

    @Synchronized
    fun acquire(window: Window) {
        val current = entries[window]
        if (current == null) {
            val wasAlreadySecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            entries[window] = Entry(count = 1, wasAlreadySecure = wasAlreadySecure)
            if (!wasAlreadySecure) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        } else {
            current.count += 1
        }
    }

    @Synchronized
    fun release(window: Window) {
        val current = entries[window] ?: return
        current.count -= 1
        if (current.count <= 0) {
            entries.remove(window)
            if (!current.wasAlreadySecure) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    @Synchronized
    internal fun activeCountForTest(window: Window): Int = entries[window]?.count ?: 0
}

@Composable
fun EnforceWindowFlagSecure(window: Window?) {
    DisposableEffect(window) {
        if (window != null) {
            WindowSecureGuard.acquire(window)
        }
        onDispose {
            if (window != null) {
                WindowSecureGuard.release(window)
            }
        }
    }
}
