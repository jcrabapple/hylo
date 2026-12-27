package app.pixelmark.hylo.ui.common

import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import java.io.ByteArrayInputStream

/**
 * Shared hardened [WebViewClient] and cleanup helpers for all offline/sandboxed WebViews across
 * Hylo (diagram renderer, chat HTML previews, and Hermes Inbox HTML reader).
 *
 * Enforces:
 * - HTTP 403 empty response on every subresource request (`shouldInterceptRequest`).
 * - Optional gesture-gated `http://` / `https://` link handoff (`shouldOverrideUrlLoading`).
 * - Renderer-process termination handling (`onRenderProcessGone` returning `true`) so an OS-killed
 *   WebView renderer recovers gracefully instead of crashing the app process.
 */
object HardenedWebViewFactory {

    fun createBlockedWebResourceResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Blocked",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

    fun createHardenedWebViewClient(
        onOpenExternalUrl: ((String) -> Unit)? = null,
        requireUserGestureForLinks: Boolean = true,
        sanitizeExternalUrl: (String?) -> String? = GenUiSafetyFilter::sanitizeHttpUrl,
        onPageFinished: ((WebView?, String?) -> Unit)? = null,
        onRenderProcessGone: (WebView?, RenderProcessGoneDetail?) -> Unit = { _, _ -> },
    ): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse = createBlockedWebResourceResponse()

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            if (onOpenExternalUrl != null) {
                val gestureAllowed = !requireUserGestureForLinks || (request?.hasGesture() == true)
                if (gestureAllowed) {
                    val safe = sanitizeExternalUrl(request?.url?.toString())
                    if (safe != null) {
                        onOpenExternalUrl(safe)
                    }
                }
            }
            return true
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            onPageFinished?.invoke(view, url)
        }

        override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?,
        ): Boolean {
            onRenderProcessGone(view, detail)
            return true
        }
    }

    /**
     * Detaches, stops, clears, and destroys a [WebView] safely, swallowing lifecycle exceptions
     * when the renderer process has already been terminated by Android.
     */
    fun destroyWebViewSafely(webView: WebView?) {
        if (webView == null) return
        runCatching {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }
}
