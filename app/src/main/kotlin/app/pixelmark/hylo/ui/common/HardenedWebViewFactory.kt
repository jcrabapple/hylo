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
 * - Allows only the local main-frame `data:text/html` document passed via `loadDataWithBaseURL`
 *   (plus `about:blank` during teardown) and safe inline raster `data:image/...` subresources
 *   (and `data:image/svg+xml` only when explicitly enabled for the isolated diagram rasterizer).
 * - HTTP 403 empty response on every other request (`shouldInterceptRequest`) — blocking all
 *   `http://`, `https://`, `file://`, `content://`, `blob:`, subframe `data:text/html`, and
 *   script/network subresources.
 * - Optional gesture-gated `http://` / `https://` link handoff (`shouldOverrideUrlLoading`).
 * - Renderer-process termination handling (`onRenderProcessGone` returning `true`) so an OS-killed
 *   WebView renderer recovers gracefully instead of crashing the app process.
 */
object HardenedWebViewFactory {

    private val MAIN_FRAME_HTML_DATA_URI_RE = Regex(
        """^data:text/html(?:[;,]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val SAFE_INLINE_IMAGE_DATA_URI_RE = Regex(
        """^data:image/(?:png|jpe?g|gif|webp|avif)[;,]""",
        RegexOption.IGNORE_CASE,
    )
    private val INLINE_SVG_DATA_URI_RE = Regex(
        """^data:image/svg\+xml[;,]""",
        RegexOption.IGNORE_CASE,
    )

    internal fun shouldAllowOfflineRequest(
        request: WebResourceRequest?,
        allowSvgDataSubresources: Boolean = false,
    ): Boolean {
        if (request == null) return false
        val rawUrl = request.url?.toString()?.trim() ?: return false
        if (request.isForMainFrame) {
            if (rawUrl.equals("about:blank", ignoreCase = true)) return true
            if (MAIN_FRAME_HTML_DATA_URI_RE.containsMatchIn(rawUrl)) return true
        }
        if (SAFE_INLINE_IMAGE_DATA_URI_RE.containsMatchIn(rawUrl)) return true
        if (allowSvgDataSubresources && INLINE_SVG_DATA_URI_RE.containsMatchIn(rawUrl)) return true
        return false
    }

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
        allowSvgDataSubresources: Boolean = false,
        onPageFinished: ((WebView?, String?) -> Unit)? = null,
        onRenderProcessGone: (WebView?, RenderProcessGoneDetail?) -> Unit = { _, _ -> },
    ): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse? = if (
            shouldAllowOfflineRequest(
                request = request,
                allowSvgDataSubresources = allowSvgDataSubresources,
            )
        ) {
            null
        } else {
            createBlockedWebResourceResponse()
        }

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
