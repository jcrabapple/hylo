package app.pixelmark.hylo.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewParent
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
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

@Composable
fun EnforceCurrentWindowsFlagSecure() {
    val view = LocalView.current
    val context = LocalContext.current
    val activityWindow = remember(view, context) {
        view.context.findActivityWindow() ?: context.findActivityWindow()
    }
    val dialogWindow = remember(view) { view.findDialogWindow() }
    EnforceWindowFlagSecure(activityWindow)
    if (dialogWindow != null && dialogWindow !== activityWindow) {
        EnforceWindowFlagSecure(dialogWindow)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.findActivityWindow(): Window? = findActivity()?.window

private fun View.findDialogWindow(): Window? {
    if (this is DialogWindowProvider) return window
    var cursor: ViewParent? = parent
    while (cursor != null) {
        if (cursor is DialogWindowProvider) {
            return cursor.window
        }
        cursor = cursor.parent
    }
    return null
}
