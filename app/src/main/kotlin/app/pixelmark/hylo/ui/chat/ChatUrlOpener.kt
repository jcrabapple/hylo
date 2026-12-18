package app.pixelmark.hylo.ui.chat

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.net.toUri
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter

/**
 * Provides an explicit external URL launcher installed at the Studio Deck root so Markdown links
 * and chat link preview cards respect the user's "Open links in Hylo" preference everywhere.
 */
val LocalHyloUrlOpener: ProvidableCompositionLocal<((String) -> Unit)?> =
    staticCompositionLocalOf { null }

/**
 * Opens an `http://` or `https://` URL using Chrome Custom Tabs when [openInApp] is enabled,
 * falling back cleanly to the default external browser or when [openInApp] is disabled.
 */
fun openSafeHyloUrl(
    context: Context,
    rawUrl: String,
    openInApp: Boolean = true,
) {
    val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(rawUrl) ?: return
    val uri = safeUrl.toUri()
    if (openInApp) {
        val launchedCustomTab = runCatching {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            if (context !is Activity) {
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            customTabsIntent.launchUrl(context, uri)
        }.isSuccess
        if (launchedCustomTab) return
    }
    runCatching {
        val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(viewIntent)
    }
}
