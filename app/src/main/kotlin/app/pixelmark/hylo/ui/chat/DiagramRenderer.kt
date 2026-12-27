package app.pixelmark.hylo.ui.chat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Diagram fence languages supported by Hylo's inline headless diagram renderer.
 */
enum class DiagramLanguage(val fenceTag: String) {
    MERMAID("mermaid"),
    SVG("svg"),
    ;

    companion object {
        fun fromFenceLanguage(raw: String?): DiagramLanguage? =
            when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "mermaid" -> MERMAID
                "svg" -> SVG
                else -> null
            }
    }
}

/**
 * Sanitizes both raw user/AI `svg` blocks and Mermaid-generated SVG output before caching,
 * rasterization, or export.
 *
 * Strips `<script>`, `<foreignObject>`, embedded active elements, `on*` event attributes,
 * external/unsafe `href`/`xlink:href`/`src` references, and external CSS `@import`/`url(...)`
 * while preserving pure SVG geometry, `<text>`, and internal `#fragment` references.
 */
object DiagramSvgSanitizer {
    const val MAX_DIAGRAM_SOURCE_CHARS = 32_768
    const val MAX_SVG_OUTPUT_CHARS = 512_000
    internal const val MAX_SANITIZE_PASSES = 10

    private val DANGEROUS_VOID_TAG_RE = Regex(
        """(?is)<\s*/?\s*(meta|link)\b[^>]*/?>""",
    )
    private val DANGEROUS_BLOCK_RE = Regex(
        """(?is)<\s*(script|foreignObject|iframe|object|embed|applet|base|form)\b[^>]*>.*?</\s*\1\s*>""",
    )
    private val DANGEROUS_TAG_RE = Regex(
        """(?is)<\s*/?\s*(script|foreignObject|iframe|object|embed|applet|base|form|meta|link)\b[^>]*/?>""",
    )
    private val EVENT_HANDLER_RE = Regex(
        """(?i)\s+on[a-z0-9_-]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
    )
    // Remove any href / xlink:href whose value is NOT an internal #fragment reference.
    private val EXTERNAL_QUOTED_HREF_RE = Regex(
        """(?is)\s+(?:xlink:)?href\s*=\s*(["'])\s*(?!#).*?\1""",
    )
    private val EXTERNAL_UNQUOTED_HREF_RE = Regex(
        """(?i)\s+(?:xlink:)?href\s*=\s*(?!#|"|')[^\s>]+""",
    )
    // Remove src / action / formaction / poster / data attributes on SVG elements.
    private val UNSAFE_RESOURCE_ATTR_RE = Regex(
        """(?is)\s+(?:src|action|formaction|poster|data)\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
    )
    private val CSS_IMPORT_RE = Regex(
        """(?is)@import\s+(?:url\([^)]*\)|"[^"]*"|'[^']*')[^;]*;?""",
    )
    // Allow internal url(#markerId), block external/scheme url(...) references.
    private val CSS_EXTERNAL_URL_RE = Regex(
        """(?i)url\(\s*["']?\s*(?!#)[^)]*\)""",
    )
    private val CSS_EXPRESSION_RE = Regex(
        """(?i)expression\s*\([^)]*\)""",
    )
    private val SVG_OPEN_TAG_RE = Regex("""(?is)<svg\b([^>]*)>""")
    private val XMLNS_ATTR_RE = Regex("""(?i)\bxmlns\s*=""")

    fun sanitize(rawSvg: String): String {
        var out = rawSvg.trim()
        if (out.isEmpty()) return ""
        repeat(MAX_SANITIZE_PASSES) {
            val afterBlocks = stripVoidTagsAndBlocksOnce(out)
            if (afterBlocks != out) {
                out = afterBlocks
                return@repeat
            }
            val next = sanitizeTagsAttrsAndCssOnce(out)
            if (next == out) return ensureSvgXmlns(out)
            out = next
        }
        if (stripVoidTagsAndBlocksOnce(out) != out) return ""
        return if (sanitizeTagsAttrsAndCssOnce(out) == out) ensureSvgXmlns(out) else ""
    }

    private fun stripVoidTagsAndBlocksOnce(svg: String): String {
        var out = DANGEROUS_VOID_TAG_RE.replace(svg, "")
        out = DANGEROUS_BLOCK_RE.replace(out, "")
        return out
    }

    private fun sanitizeTagsAttrsAndCssOnce(svg: String): String {
        var out = DANGEROUS_TAG_RE.replace(svg, "")
        out = EVENT_HANDLER_RE.replace(out, "")
        out = EXTERNAL_QUOTED_HREF_RE.replace(out, "")
        out = EXTERNAL_UNQUOTED_HREF_RE.replace(out, "")
        out = UNSAFE_RESOURCE_ATTR_RE.replace(out, "")
        out = CSS_IMPORT_RE.replace(out, "")
        out = CSS_EXTERNAL_URL_RE.replace(out, "none")
        out = CSS_EXPRESSION_RE.replace(out, "none")
        return out
    }

    fun extractValidSvgOrNull(raw: String): String? {
        if (raw.length > MAX_SVG_OUTPUT_CHARS) return null
        val sanitized = sanitize(raw)
        val startIdx = sanitized.indexOf("<svg", ignoreCase = true)
        val endIdx = sanitized.lastIndexOf("</svg>", ignoreCase = true)
        if (startIdx < 0 || endIdx <= startIdx) return null
        return sanitized.substring(startIdx, endIdx + "</svg>".length).trim()
    }

    private fun ensureSvgXmlns(svg: String): String {
        val match = SVG_OPEN_TAG_RE.find(svg) ?: return svg
        val attrs = match.groupValues[1]
        if (XMLNS_ATTR_RE.containsMatchIn(attrs)) return svg
        return svg.replaceRange(
            match.range,
            """<svg xmlns="http://www.w3.org/2000/svg"$attrs>""",
        )
    }
}

@Immutable
data class DiagramCacheKey(
    val sourceHash: String,
    val language: DiagramLanguage,
    val widthBucketPx: Int,
    val isDarkTheme: Boolean,
) {
    companion object {
        fun normalizeSource(source: String): String =
            source.trim().replace("\r\n", "\n").replace('\r', '\n')

        fun quantizeWidthPx(viewportWidthPx: Int): Int {
            val clamped = viewportWidthPx.coerceIn(240, 2048)
            return ((clamped + 31) / 64) * 64
        }

        fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(text.toByteArray(StandardCharsets.UTF_8))
            val chars = CharArray(digest.size * 2)
            val hex = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(chars)
        }

        fun create(
            language: DiagramLanguage,
            source: String,
            viewportWidthPx: Int,
            isDarkTheme: Boolean,
        ): DiagramCacheKey = DiagramCacheKey(
            sourceHash = sha256Hex(normalizeSource(source)),
            language = language,
            widthBucketPx = quantizeWidthPx(viewportWidthPx),
            isDarkTheme = isDarkTheme,
        )
    }
}

@Immutable
data class RenderedDiagram(
    val sanitizedSvg: String,
    val pngBytes: ByteArray,
    val bitmap: ImageBitmap,
    val widthPx: Int,
    val heightPx: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedDiagram) return false
        return widthPx == other.widthPx &&
            heightPx == other.heightPx &&
            sanitizedSvg == other.sanitizedSvg &&
            pngBytes.contentEquals(other.pngBytes)
    }

    override fun hashCode(): Int {
        var result = sanitizedSvg.hashCode()
        result = 31 * result + pngBytes.contentHashCode()
        result = 31 * result + widthPx
        result = 31 * result + heightPx
        return result
    }
}

sealed interface DiagramRenderResult {
    data class Success(val diagram: RenderedDiagram) : DiagramRenderResult
    data class Error(val message: String) : DiagramRenderResult
}

/**
 * Thread-safe memory-bounded LRU cache for rendered diagram bitmaps and sanitized SVGs.
 */
class DiagramRenderCache(
    maxMemoryBytes: Int = DEFAULT_MAX_MEMORY_BYTES,
) {
    private val cache = object : LruCache<DiagramCacheKey, RenderedDiagram>(max(maxMemoryBytes, 64 * 1024)) {
        override fun sizeOf(key: DiagramCacheKey, value: RenderedDiagram): Int {
            val bitmapBytes = value.widthPx.coerceAtLeast(1) * value.heightPx.coerceAtLeast(1) * 4
            val total = bitmapBytes + value.pngBytes.size + value.sanitizedSvg.length * 2
            return total.coerceAtLeast(1024)
        }
    }

    fun get(key: DiagramCacheKey): RenderedDiagram? = cache.get(key)

    fun put(key: DiagramCacheKey, diagram: RenderedDiagram) {
        cache.put(key, diagram)
    }

    fun evictAll() {
        cache.evictAll()
    }

    fun sizeBytes(): Int = cache.size()

    companion object {
        const val DEFAULT_MAX_MEMORY_BYTES = 16 * 1024 * 1024
    }
}

/**
 * Abstraction for rendering and caching inline diagrams offscreen.
 */
interface DiagramRenderer {
    fun getCached(key: DiagramCacheKey): RenderedDiagram?

    suspend fun render(
        language: DiagramLanguage,
        source: String,
        viewportWidthPx: Int,
        isDarkTheme: Boolean,
        forceRefresh: Boolean = false,
    ): DiagramRenderResult
}

val LocalDiagramRenderer: ProvidableCompositionLocal<DiagramRenderer?> =
    staticCompositionLocalOf { null }

/**
 * WebView hardening helpers modeled directly on `SandboxedHtmlWebView`
 * (`app/src/main/kotlin/app/pixelmark/hylo/ui/inbox/SafeHtmlAndDarkModeAdapter.kt`).
 */
object DiagramWebViewHardening {
    const val SANDBOX_BASE_URL = "https://hylo-diagram.local/"

    fun createBlockedWebResourceResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        403,
        "Blocked",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

    fun createHardenedWebViewClient(
        onPageReady: () -> Unit = {},
    ): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse = createBlockedWebResourceResponse()

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean = true

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            onPageReady()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureSandboxedDiagramWebView(webView: WebView) {
        runCatching { CookieManager.getInstance().setAcceptCookie(false) }
        runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false) }
        webView.settings.apply {
            // JS is enabled solely inside this isolated offscreen renderer to execute the
            // bundled offline mermaid.min.js asset with securityLevel: 'strict'.
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            @Suppress("DEPRECATION")
            databaseEnabled = false
            blockNetworkLoads = true
            blockNetworkImage = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = false
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
        }
    }
}

/**
 * Single shared offscreen hardened [WebView] render queue that renders `mermaid` and `svg` blocks
 * into sanitized SVG + theme-matched PNG/ImageBitmap previews without mounting any [WebView] in
 * the chat `LazyColumn`.
 */
class HeadlessWebViewDiagramRenderer private constructor(
    private val appContext: Context,
    private val cache: DiagramRenderCache = DiagramRenderCache(),
) : DiagramRenderer {

    private val renderMutex = Mutex()
    private val requestIdCounter = AtomicLong(1L)
    private val pendingCallbacks = ConcurrentHashMap<Long, CompletableDeferred<JsBridgePayload>>()

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pageReady: CompletableDeferred<Unit>? = null

    @Volatile
    private var cachedHtmlShell: String? = null

    private data class JsBridgePayload(
        val ok: Boolean,
        val payload: String,
        val widthPx: Int = 0,
        val heightPx: Int = 0,
    )

    private inner class DiagramJsBridge {
        @JavascriptInterface
        fun onMermaidResult(requestId: Long, ok: Boolean, payload: String) {
            pendingCallbacks.remove(requestId)?.complete(
                JsBridgePayload(ok = ok, payload = payload),
            )
        }

        @JavascriptInterface
        fun onRasterResult(requestId: Long, ok: Boolean, payload: String, widthPx: Int, heightPx: Int) {
            pendingCallbacks.remove(requestId)?.complete(
                JsBridgePayload(ok = ok, payload = payload, widthPx = widthPx, heightPx = heightPx),
            )
        }
    }

    override fun getCached(key: DiagramCacheKey): RenderedDiagram? = cache.get(key)

    override suspend fun render(
        language: DiagramLanguage,
        source: String,
        viewportWidthPx: Int,
        isDarkTheme: Boolean,
        forceRefresh: Boolean,
    ): DiagramRenderResult {
        val normalized = DiagramCacheKey.normalizeSource(source)
        if (normalized.isEmpty()) {
            return DiagramRenderResult.Error("Diagram source is empty")
        }
        if (normalized.length > DiagramSvgSanitizer.MAX_DIAGRAM_SOURCE_CHARS) {
            return DiagramRenderResult.Error(
                "Diagram exceeds ${DiagramSvgSanitizer.MAX_DIAGRAM_SOURCE_CHARS / 1024} KB limit",
            )
        }

        val cacheKey = DiagramCacheKey.create(
            language = language,
            source = normalized,
            viewportWidthPx = viewportWidthPx,
            isDarkTheme = isDarkTheme,
        )
        if (!forceRefresh) {
            cache.get(cacheKey)?.let { return DiagramRenderResult.Success(it) }
        }

        return renderMutex.withLock {
            if (!forceRefresh) {
                cache.get(cacheKey)?.let { return@withLock DiagramRenderResult.Success(it) }
            }
            try {
                withTimeout(RENDER_TIMEOUT_MS) {
                    renderLocked(
                        language = language,
                        normalizedSource = normalized,
                        cacheKey = cacheKey,
                        isDarkTheme = isDarkTheme,
                    )
                }
            } catch (_: TimeoutCancellationException) {
                resetWebViewOnMain()
                DiagramRenderResult.Error("Diagram render timed out")
            } catch (t: Throwable) {
                val msg = t.message?.take(120)?.ifBlank { null } ?: "Unable to render diagram"
                DiagramRenderResult.Error(msg)
            }
        }
    }

    private suspend fun renderLocked(
        language: DiagramLanguage,
        normalizedSource: String,
        cacheKey: DiagramCacheKey,
        isDarkTheme: Boolean,
    ): DiagramRenderResult {
        val activeWebView = ensureWebViewReady()

        val sanitizedSvg = when (language) {
            DiagramLanguage.SVG -> {
                DiagramSvgSanitizer.extractValidSvgOrNull(normalizedSource)
                    ?: return DiagramRenderResult.Error("Invalid SVG markup")
            }

            DiagramLanguage.MERMAID -> {
                val mermaidResp = callMermaidRender(
                    webView = activeWebView,
                    source = normalizedSource,
                    isDarkTheme = isDarkTheme,
                )
                if (!mermaidResp.ok) {
                    val cleanErr = mermaidResp.payload
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?.trim()
                        ?.take(120)
                        ?: "Mermaid syntax error"
                    return DiagramRenderResult.Error(cleanErr)
                }
                DiagramSvgSanitizer.extractValidSvgOrNull(mermaidResp.payload)
                    ?: return DiagramRenderResult.Error("Mermaid produced invalid SVG")
            }
        }

        val targetWidthPx = (cacheKey.widthBucketPx * 2).coerceIn(480, MAX_RASTER_DIMENSION_PX)
        val rasterResp = callSvgRasterize(
            webView = activeWebView,
            sanitizedSvg = sanitizedSvg,
            targetWidthPx = targetWidthPx,
            isDarkTheme = isDarkTheme,
        )
        if (!rasterResp.ok || rasterResp.payload.isBlank()) {
            val err = rasterResp.payload.take(120).ifBlank { "Unable to rasterize diagram" }
            return DiagramRenderResult.Error(err)
        }

        val pngBytes = withContext(Dispatchers.Default) {
            val base64Part = rasterResp.payload.substringAfter("base64,", rasterResp.payload)
            Base64.decode(base64Part, Base64.DEFAULT)
        }
        val bitmap = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
        } ?: return DiagramRenderResult.Error("Failed to decode rendered diagram")

        val rendered = RenderedDiagram(
            sanitizedSvg = sanitizedSvg,
            pngBytes = pngBytes,
            bitmap = bitmap.asImageBitmap(),
            widthPx = bitmap.width,
            heightPx = bitmap.height,
        )
        cache.put(cacheKey, rendered)
        return DiagramRenderResult.Success(rendered)
    }

    private suspend fun ensureWebViewReady(): WebView {
        val existing = webView
        val existingReady = pageReady
        if (existing != null && existingReady != null) {
            existingReady.await()
            return existing
        }

        val htmlShell = loadHtmlShell()
        val readyDeferred = CompletableDeferred<Unit>()
        val created = withContext(Dispatchers.Main.immediate) {
            WebView(appContext).apply {
                DiagramWebViewHardening.configureSandboxedDiagramWebView(this)
                addJavascriptInterface(DiagramJsBridge(), JS_BRIDGE_NAME)
                webViewClient = DiagramWebViewHardening.createHardenedWebViewClient(
                    onPageReady = { readyDeferred.complete(Unit) },
                )
                loadDataWithBaseURL(
                    DiagramWebViewHardening.SANDBOX_BASE_URL,
                    htmlShell,
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        }
        webView = created
        pageReady = readyDeferred
        readyDeferred.await()
        return created
    }

    private suspend fun resetWebViewOnMain() {
        val stale = webView
        webView = null
        pageReady = null
        pendingCallbacks.values.forEach { it.cancel() }
        pendingCallbacks.clear()
        if (stale != null) {
            withContext(Dispatchers.Main.immediate) {
                runCatching {
                    stale.stopLoading()
                    stale.removeJavascriptInterface(JS_BRIDGE_NAME)
                    stale.destroy()
                }
            }
        }
    }

    private suspend fun callMermaidRender(
        webView: WebView,
        source: String,
        isDarkTheme: Boolean,
    ): JsBridgePayload {
        val requestId = requestIdCounter.getAndIncrement()
        val deferred = CompletableDeferred<JsBridgePayload>()
        pendingCallbacks[requestId] = deferred
        val quotedSource = JSONObject.quote(source)
        val js = "window.__hyloRenderMermaid($requestId, $quotedSource, $isDarkTheme);"
        withContext(Dispatchers.Main.immediate) {
            webView.evaluateJavascript(js, null)
        }
        return try {
            deferred.await()
        } finally {
            pendingCallbacks.remove(requestId)
        }
    }

    private suspend fun callSvgRasterize(
        webView: WebView,
        sanitizedSvg: String,
        targetWidthPx: Int,
        isDarkTheme: Boolean,
    ): JsBridgePayload {
        val requestId = requestIdCounter.getAndIncrement()
        val deferred = CompletableDeferred<JsBridgePayload>()
        pendingCallbacks[requestId] = deferred
        val quotedSvg = JSONObject.quote(sanitizedSvg)
        val js = "window.__hyloRasterizeSvg($requestId, $quotedSvg, $targetWidthPx, $isDarkTheme);"
        withContext(Dispatchers.Main.immediate) {
            webView.evaluateJavascript(js, null)
        }
        return try {
            deferred.await()
        } finally {
            pendingCallbacks.remove(requestId)
        }
    }

    private suspend fun loadHtmlShell(): String {
        cachedHtmlShell?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedHtmlShell?.let { return@withContext it }
            val mermaidJs = appContext.assets
                .open(MERMAID_ASSET_PATH)
                .bufferedReader(StandardCharsets.UTF_8)
                .use { it.readText() }
                // Prevent any literal "</script" string inside the bundle from breaking the tag.
                .replace("</script", "<\\/script", ignoreCase = true)
            buildRendererHtmlShell(mermaidJs).also { cachedHtmlShell = it }
        }
    }

    companion object {
        const val RENDER_TIMEOUT_MS = 5_000L
        const val MAX_RASTER_DIMENSION_PX = 2048
        const val MERMAID_ASSET_PATH = "diagrams/mermaid.min.js"
        private const val JS_BRIDGE_NAME = "HyloDiagramBridge"

        @Volatile
        private var instance: HeadlessWebViewDiagramRenderer? = null

        fun getInstance(context: Context): HeadlessWebViewDiagramRenderer {
            return instance ?: synchronized(this) {
                instance ?: HeadlessWebViewDiagramRenderer(context.applicationContext).also {
                    instance = it
                }
            }
        }

        internal fun buildRendererHtmlShell(mermaidBundleJs: String): String = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; connect-src 'none'; font-src 'none'; frame-src 'none'; object-src 'none';" />
<style>
html, body { margin: 0; padding: 0; background: transparent; overflow: hidden; }
#stage { position: absolute; left: -9999px; top: -9999px; width: 1024px; }
</style>
</head>
<body>
<div id="stage"></div>
<script>
$mermaidBundleJs
</script>
<script>
(function() {
  var MAX_DIM = $MAX_RASTER_DIMENSION_PX;

  function toBase64Utf8(str) {
    var bytes = new TextEncoder().encode(str);
    var binary = '';
    var chunk = 0x8000;
    for (var i = 0; i < bytes.length; i += chunk) {
      binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(binary);
  }

  window.__hyloRenderMermaid = async function(requestId, source, isDark) {
    try {
      if (!window.mermaid) {
        window.$JS_BRIDGE_NAME.onMermaidResult(requestId, false, 'Mermaid runtime unavailable');
        return;
      }
      var themeVars = isDark ? {
        background: 'transparent',
        primaryColor: '#1f1f23',
        primaryTextColor: '#e3e2e6',
        primaryBorderColor: '#8083ff',
        lineColor: '#908fa0',
        secondaryColor: '#292a2d',
        tertiaryColor: '#1b1b1f',
        fontFamily: 'sans-serif'
      } : {
        background: 'transparent',
        primaryColor: '#f3f3f7',
        primaryTextColor: '#1b1b1f',
        primaryBorderColor: '#494bd6',
        lineColor: '#5f5e71',
        secondaryColor: '#e9e8f0',
        tertiaryColor: '#ffffff',
        fontFamily: 'sans-serif'
      };
      window.mermaid.initialize({
        startOnLoad: false,
        securityLevel: 'strict',
        htmlLabels: false,
        theme: isDark ? 'dark' : 'default',
        themeVariables: themeVars,
        flowchart: { htmlLabels: false, useMaxWidth: false },
        class: { htmlLabels: false },
        state: { htmlLabels: false }
      });
      var renderId = 'hylo_m_' + requestId;
      var result = await window.mermaid.render(renderId, source);
      var svg = (result && result.svg) ? result.svg : '';
      window.$JS_BRIDGE_NAME.onMermaidResult(requestId, !!svg, svg || 'Empty SVG output');
    } catch (err) {
      var msg = (err && err.message) ? String(err.message) : String(err || 'Mermaid error');
      window.$JS_BRIDGE_NAME.onMermaidResult(requestId, false, msg);
    }
  };

  window.__hyloRasterizeSvg = function(requestId, sanitizedSvg, targetWidthPx, isDark) {
    try {
      var parser = new DOMParser();
      var doc = parser.parseFromString(sanitizedSvg, 'image/svg+xml');
      var svgEl = doc.documentElement;
      if (!svgEl || svgEl.nodeName.toLowerCase() !== 'svg') {
        window.$JS_BRIDGE_NAME.onRasterResult(requestId, false, 'Invalid SVG root', 0, 0);
        return;
      }
      var vb = svgEl.getAttribute('viewBox');
      var naturalW = 0;
      var naturalH = 0;
      if (vb) {
        var parts = vb.trim().split(/[\s,]+/).map(Number);
        if (parts.length === 4 && parts[2] > 0 && parts[3] > 0) {
          naturalW = parts[2];
          naturalH = parts[3];
        }
      }
      if (naturalW <= 0 || naturalH <= 0) {
        var wAttr = parseFloat(svgEl.getAttribute('width') || '');
        var hAttr = parseFloat(svgEl.getAttribute('height') || '');
        naturalW = (wAttr > 0 && isFinite(wAttr)) ? wAttr : 640;
        naturalH = (hAttr > 0 && isFinite(hAttr)) ? hAttr : 420;
        if (!vb) {
          svgEl.setAttribute('viewBox', '0 0 ' + naturalW + ' ' + naturalH);
        }
      }
      var scale = Math.max(1, targetWidthPx / Math.max(naturalW, 1));
      var outW = Math.round(naturalW * scale);
      var outH = Math.round(naturalH * scale);
      if (outW > MAX_DIM || outH > MAX_DIM) {
        var clamp = MAX_DIM / Math.max(outW, outH);
        outW = Math.max(1, Math.round(outW * clamp));
        outH = Math.max(1, Math.round(outH * clamp));
      }
      svgEl.setAttribute('xmlns', 'http://www.w3.org/2000/svg');
      svgEl.setAttribute('width', String(outW));
      svgEl.setAttribute('height', String(outH));
      var serialized = new XMLSerializer().serializeToString(svgEl);
      var dataUrl = 'data:image/svg+xml;base64,' + toBase64Utf8(serialized);

      var img = new Image();
      img.onload = function() {
        try {
          var canvas = document.createElement('canvas');
          canvas.width = outW;
          canvas.height = outH;
          var ctx = canvas.getContext('2d');
          ctx.clearRect(0, 0, outW, outH);
          ctx.drawImage(img, 0, 0, outW, outH);
          var pngDataUrl = canvas.toDataURL('image/png');
          window.$JS_BRIDGE_NAME.onRasterResult(requestId, true, pngDataUrl, outW, outH);
        } catch (drawErr) {
          window.$JS_BRIDGE_NAME.onRasterResult(requestId, false, String(drawErr || 'Canvas export error'), 0, 0);
        }
      };
      img.onerror = function() {
        window.$JS_BRIDGE_NAME.onRasterResult(requestId, false, 'Failed to decode SVG image', 0, 0);
      };
      img.src = dataUrl;
    } catch (err) {
      window.$JS_BRIDGE_NAME.onRasterResult(requestId, false, String(err || 'SVG rasterize error'), 0, 0);
    }
  };
})();
</script>
</body>
</html>"""
    }
}
