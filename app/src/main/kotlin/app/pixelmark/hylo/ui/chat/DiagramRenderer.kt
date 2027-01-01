package app.pixelmark.hylo.ui.chat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.pixelmark.hylo.ui.common.HardenedWebViewFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.EntityResolver
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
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
 * Parses `<svg>` markup with a hardened XML DOM parser (DTDs, external entities, and XInclude
 * disabled) and re-serializes only an explicit allowlist of safe SVG elements, attributes,
 * sanitized CSS rules, and internal `#fragment` references. Fails closed on malformed XML or
 * DOCTYPE/entity declarations.
 */
object DiagramSvgSanitizer {
    const val MAX_DIAGRAM_SOURCE_CHARS = 32_768
    const val MAX_SVG_OUTPUT_CHARS = 512_000
    private const val MAX_DOM_DEPTH = 128
    private const val MAX_CSS_SANITIZE_PASSES = 16
    private const val SVG_NAMESPACE = "http://www.w3.org/2000/svg"
    private const val XLINK_NAMESPACE = "http://www.w3.org/1999/xlink"

    private val DOCTYPE_OR_ENTITY_RE = Regex("""(?is)<!\s*(?:DOCTYPE|ENTITY)\b""")
    private val CSS_COMMENT_RE = Regex("""(?s)/\*.*?\*/""")
    private val CSS_HEX_ESCAPE_RE = Regex("""(?i)\\[0-9a-f]{1,6}\s?""")
    private val CSS_IMPORT_RE = Regex("""(?is)@import\b[^;{}]*(?:;|$)""")
    private val CSS_URL_RE = Regex("""(?i)url\s*\(([^);{}]*)(\)?)""")
    private val CSS_EXPRESSION_RE = Regex("""(?i)expression\s*\([^)]*\)""")
    private val CSS_LEGACY_SCRIPT_PROP_RE = Regex("""(?is)\b(?:behavior|-moz-binding)\s*:[^;{}]*;?""")
    private val DANGEROUS_URI_SCHEME_RE = Regex("""(?i)\b(?:javascript|vbscript)\s*:""")

    // Map lowercase element local name -> canonical SVG element name.
    // Explicitly excludes script, foreignObject, iframe, object, embed, applet, base, form,
    // meta, link, animate*, set, handler, listener, image, feImage, and HTML elements.
    private val ALLOWED_ELEMENTS: Map<String, String> = listOf(
        "svg",
        "g",
        "defs",
        "symbol",
        "use",
        "a",
        "switch",
        "path",
        "rect",
        "circle",
        "ellipse",
        "line",
        "polyline",
        "polygon",
        "text",
        "tspan",
        "textPath",
        "marker",
        "pattern",
        "linearGradient",
        "radialGradient",
        "stop",
        "clipPath",
        "mask",
        "title",
        "desc",
        "style",
        "filter",
        "feGaussianBlur",
        "feOffset",
        "feBlend",
        "feColorMatrix",
        "feComponentTransfer",
        "feComposite",
        "feDropShadow",
        "feFlood",
        "feFuncA",
        "feFuncB",
        "feFuncG",
        "feFuncR",
        "feMerge",
        "feMergeNode",
        "feMorphology",
    ).associateBy { it.lowercase(Locale.ROOT) }

    // Map lowercase attribute name -> canonical SVG attribute name.
    // Explicitly excludes all on* event handlers, src/action/formaction/poster/data, and
    // arbitrary namespace declarations.
    private val ALLOWED_ATTRIBUTES: Map<String, String> = listOf(
        // Identification & accessibility
        "id",
        "class",
        "role",
        "tabindex",
        "lang",
        "xml:space",
        "aria-label",
        "aria-labelledby",
        "aria-describedby",
        "aria-roledescription",
        "aria-hidden",
        // Viewport & geometry
        "viewBox",
        "preserveAspectRatio",
        "width",
        "height",
        "x",
        "y",
        "x1",
        "y1",
        "x2",
        "y2",
        "cx",
        "cy",
        "r",
        "rx",
        "ry",
        "dx",
        "dy",
        "d",
        "points",
        "pathLength",
        "transform",
        "transform-origin",
        // Painting & presentation
        "fill",
        "fill-opacity",
        "fill-rule",
        "stroke",
        "stroke-width",
        "stroke-opacity",
        "stroke-linecap",
        "stroke-linejoin",
        "stroke-miterlimit",
        "stroke-dasharray",
        "stroke-dashoffset",
        "opacity",
        "color",
        "visibility",
        "display",
        "overflow",
        "paint-order",
        "vector-effect",
        "shape-rendering",
        "image-rendering",
        "text-rendering",
        "color-interpolation",
        "color-interpolation-filters",
        "mix-blend-mode",
        "isolation",
        // Typography
        "font-family",
        "font-size",
        "font-weight",
        "font-style",
        "font-variant",
        "font-stretch",
        "text-anchor",
        "dominant-baseline",
        "alignment-baseline",
        "baseline-shift",
        "letter-spacing",
        "word-spacing",
        "text-decoration",
        "writing-mode",
        "direction",
        "unicode-bidi",
        "textLength",
        "lengthAdjust",
        "startOffset",
        "method",
        "spacing",
        "rotate",
        // Markers, gradients, patterns, clipping & masking
        "marker-start",
        "marker-mid",
        "marker-end",
        "markerWidth",
        "markerHeight",
        "markerUnits",
        "refX",
        "refY",
        "orient",
        "offset",
        "stop-color",
        "stop-opacity",
        "gradientUnits",
        "gradientTransform",
        "spreadMethod",
        "fx",
        "fy",
        "fr",
        "patternUnits",
        "patternContentUnits",
        "patternTransform",
        "clip-path",
        "clip-rule",
        "clipPathUnits",
        "mask",
        "maskUnits",
        "maskContentUnits",
        // Filters
        "filter",
        "filterUnits",
        "primitiveUnits",
        "in",
        "in2",
        "result",
        "stdDeviation",
        "mode",
        "type",
        "values",
        "operator",
        "k1",
        "k2",
        "k3",
        "k4",
        "flood-color",
        "flood-opacity",
        "radius",
        "edgeMode",
        // Fragment references & inline styles (validated separately)
        "href",
        "xlink:href",
        "style",
    ).associateBy { it.lowercase(Locale.ROOT) }

    fun sanitize(rawSvg: String): String = extractValidSvgOrNull(rawSvg).orEmpty()

    fun extractValidSvgOrNull(raw: String): String? {
        if (raw.length > MAX_SVG_OUTPUT_CHARS) return null
        val trimmed = raw.trimStart('\uFEFF').trim()
        if (trimmed.isEmpty()) return null
        if (DOCTYPE_OR_ENTITY_RE.containsMatchIn(trimmed)) return null

        val document = parseSvgDocument(trimmed) ?: return null
        if (document.doctype != null) return null

        val root = document.documentElement ?: return null
        if (!hasAllowedSvgNamespace(root)) return null
        if (localElementName(root).lowercase(Locale.ROOT) != "svg") return null

        val state = SerializerState()
        val body = StringBuilder(trimmed.length.coerceAtMost(MAX_SVG_OUTPUT_CHARS))
        val children = root.childNodes
        for (i in 0 until children.length) {
            serializeNode(children.item(i), body, depth = 1, state = state)
            if (body.length > MAX_SVG_OUTPUT_CHARS) return null
        }

        val rootAttrs = serializeAttributes(root, state)
        val out = StringBuilder(body.length + rootAttrs.length + 96)
        out.append("<svg xmlns=\"").append(SVG_NAMESPACE).append('"')
        if (state.usesXlink) {
            out.append(" xmlns:xlink=\"").append(XLINK_NAMESPACE).append('"')
        }
        out.append(rootAttrs)
        if (body.isEmpty()) {
            out.append("/>")
        } else {
            out.append('>').append(body).append("</svg>")
        }

        val result = out.toString()
        return if (result.length <= MAX_SVG_OUTPUT_CHARS) result else null
    }

    private class SerializerState(
        var usesXlink: Boolean = false,
    )

    private fun parseSvgDocument(xml: String): Document? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            isExpandEntityReferences = false
            isCoalescing = false
            runCatching { isXIncludeAware = false }
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        }
        val builder = factory.newDocumentBuilder().apply {
            setEntityResolver(
                EntityResolver { _, _ ->
                    throw SAXException("External XML entities are not allowed")
                },
            )
            setErrorHandler(
                object : ErrorHandler {
                    override fun warning(exception: SAXParseException) = Unit
                    override fun error(exception: SAXParseException) {
                        throw exception
                    }
                    override fun fatalError(exception: SAXParseException) {
                        throw exception
                    }
                },
            )
        }
        builder.parse(InputSource(StringReader(xml)))
    }.getOrNull()

    private fun serializeNode(
        node: Node,
        out: StringBuilder,
        depth: Int,
        state: SerializerState,
    ) {
        if (depth > MAX_DOM_DEPTH || out.length > MAX_SVG_OUTPUT_CHARS) return
        when (node.nodeType) {
            Node.ELEMENT_NODE -> {
                val element = node as Element
                if (!hasAllowedSvgNamespace(element)) return
                val canonicalName = ALLOWED_ELEMENTS[localElementName(element).lowercase(Locale.ROOT)] ?: return
                val attrs = serializeAttributes(element, state)

                if (canonicalName == "style") {
                    val cssText = collectTextContent(element)
                    val sanitizedCss = sanitizeCss(cssText)
                    if (sanitizedCss.isNotBlank()) {
                        out.append("<style").append(attrs).append('>')
                        appendXmlEscapedText(sanitizedCss, out)
                        out.append("</style>")
                    }
                    return
                }

                val children = element.childNodes
                if (children.length == 0) {
                    out.append('<').append(canonicalName).append(attrs).append("/>")
                } else {
                    val childBuf = StringBuilder()
                    for (i in 0 until children.length) {
                        serializeNode(children.item(i), childBuf, depth + 1, state)
                        if (out.length + childBuf.length > MAX_SVG_OUTPUT_CHARS) return
                    }
                    if (childBuf.isEmpty()) {
                        out.append('<').append(canonicalName).append(attrs).append("/>")
                    } else {
                        out.append('<').append(canonicalName).append(attrs).append('>')
                        out.append(childBuf)
                        out.append("</").append(canonicalName).append('>')
                    }
                }
            }

            Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                val text = node.nodeValue.orEmpty()
                if (text.isNotEmpty()) {
                    appendXmlEscapedText(text, out)
                }
            }

            // Strip comments, processing instructions, entity references, etc.
            else -> Unit
        }
    }

    private fun serializeAttributes(
        element: Element,
        state: SerializerState,
    ): String {
        val attrs = element.attributes ?: return ""
        val out = StringBuilder()
        val seen = HashSet<String>(attrs.length)
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i) ?: continue
            val rawName = attr.nodeName?.trim().orEmpty()
            if (rawName.isEmpty()) continue
            val lowerName = rawName.lowercase(Locale.ROOT)
            val localLower = lowerName.substringAfter(':')

            // Explicitly block all event handlers and namespace declarations.
            if (lowerName.startsWith("on") || localLower.startsWith("on")) continue
            if (lowerName == "xmlns" || lowerName.startsWith("xmlns:")) continue

            val canonicalName = ALLOWED_ATTRIBUTES[lowerName] ?: continue
            if (!seen.add(canonicalName)) continue

            val sanitizedValue = sanitizeAttributeValue(canonicalName, attr.nodeValue.orEmpty()) ?: continue
            if (canonicalName == "xlink:href") {
                state.usesXlink = true
            }
            out.append(' ').append(canonicalName).append("=\"")
            appendXmlEscapedAttr(sanitizedValue, out)
            out.append('"')
        }
        return out.toString()
    }

    private fun sanitizeAttributeValue(
        canonicalName: String,
        rawValue: String,
    ): String? {
        return when (canonicalName) {
            "href", "xlink:href" -> {
                val trimmed = rawValue.trim()
                if (trimmed.length > 1 && trimmed.startsWith("#") && trimmed.none { it.isISOControl() }) {
                    trimmed
                } else {
                    null
                }
            }

            "style" -> {
                val cleaned = sanitizeCss(rawValue).trim()
                cleaned.takeIf { it.isNotEmpty() }
            }

            else -> {
                var value = rawValue
                if (value.contains("url(", ignoreCase = true) ||
                    value.contains("expression", ignoreCase = true) ||
                    DANGEROUS_URI_SCHEME_RE.containsMatchIn(value)
                ) {
                    value = sanitizeCss(value)
                    if (DANGEROUS_URI_SCHEME_RE.containsMatchIn(value)) return null
                }
                value
            }
        }
    }

    private fun sanitizeCss(rawCss: String): String {
        var current = rawCss
        repeat(MAX_CSS_SANITIZE_PASSES) {
            var next = CSS_COMMENT_RE.replace(current, "")
            next = CSS_HEX_ESCAPE_RE.replace(next, "")
            next = CSS_IMPORT_RE.replace(next, "")
            next = CSS_URL_RE.replace(next) { match ->
                val inner = match.groupValues[1]
                    .trim()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
                    .trim()
                val isSafeFragment = match.groupValues[2] == ")" &&
                    inner.length > 1 &&
                    inner.startsWith("#") &&
                    inner.none {
                        it.isWhitespace() || it.isISOControl() ||
                            it == '"' || it == '\'' || it == '(' || it == ')'
                    }
                if (isSafeFragment) "url($inner)" else "none"
            }
            next = CSS_EXPRESSION_RE.replace(next, "none")
            next = CSS_LEGACY_SCRIPT_PROP_RE.replace(next, "")
            next = DANGEROUS_URI_SCHEME_RE.replace(next, "")
            if (next == current) return current
            current = next
        }
        // Fail closed if CSS sanitization does not converge within bounded passes.
        return ""
    }

    private fun localElementName(element: Element): String {
        val name = element.tagName.orEmpty()
        return name.substringAfter(':')
    }

    private fun hasAllowedSvgNamespace(element: Element): Boolean {
        val xmlns = element.getAttribute("xmlns").trim()
        return xmlns.isEmpty() || xmlns.equals(SVG_NAMESPACE, ignoreCase = true)
    }

    private fun collectTextContent(element: Element): String {
        val sb = StringBuilder()
        val children = element.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.TEXT_NODE || child.nodeType == Node.CDATA_SECTION_NODE) {
                sb.append(child.nodeValue.orEmpty())
            }
        }
        return sb.toString()
    }

    private fun appendXmlEscapedText(text: String, out: StringBuilder) {
        for (ch in text) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                else -> out.append(ch)
            }
        }
    }

    private fun appendXmlEscapedAttr(value: String, out: StringBuilder) {
        for (ch in value) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&#39;")
                else -> out.append(ch)
            }
        }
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

    fun createBlockedWebResourceResponse(): WebResourceResponse =
        HardenedWebViewFactory.createBlockedWebResourceResponse()

    fun createHardenedWebViewClient(
        onPageReady: () -> Unit = {},
        onRenderProcessGone: (WebView?, RenderProcessGoneDetail?) -> Unit = { _, _ -> },
    ): WebViewClient = HardenedWebViewFactory.createHardenedWebViewClient(
        onOpenExternalUrl = null,
        allowSvgDataSubresources = true,
        onPageFinished = { _, _ -> onPageReady() },
        onRenderProcessGone = onRenderProcessGone,
    )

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
class HeadlessWebViewDiagramRenderer internal constructor(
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
                    onRenderProcessGone = { deadView, _ ->
                        handleRenderProcessGone(deadView)
                    },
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
        val staleReady = pageReady
        webView = null
        pageReady = null
        staleReady?.cancel()
        pendingCallbacks.values.forEach { it.cancel() }
        pendingCallbacks.clear()
        if (stale != null) {
            withContext(Dispatchers.Main.immediate) {
                runCatching { stale.removeJavascriptInterface(JS_BRIDGE_NAME) }
                HardenedWebViewFactory.destroyWebViewSafely(stale)
            }
        }
    }

    internal fun handleRenderProcessGone(deadView: WebView?) {
        val active = webView
        if (deadView != null && active != null && active !== deadView) {
            runCatching { deadView.removeJavascriptInterface(JS_BRIDGE_NAME) }
            HardenedWebViewFactory.destroyWebViewSafely(deadView)
            return
        }
        val stale = active ?: deadView
        val staleReady = pageReady
        webView = null
        pageReady = null
        staleReady?.completeExceptionally(IllegalStateException(RENDER_PROCESS_GONE_MESSAGE))
        val pending = pendingCallbacks.entries.toList()
        pendingCallbacks.clear()
        pending.forEach { (_, deferred) ->
            deferred.complete(JsBridgePayload(ok = false, payload = RENDER_PROCESS_GONE_MESSAGE))
        }
        if (stale != null) {
            runCatching { stale.removeJavascriptInterface(JS_BRIDGE_NAME) }
            HardenedWebViewFactory.destroyWebViewSafely(stale)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal fun registerPendingCallbackForTest(
        requestId: Long,
        onCompleted: (Boolean, String) -> Unit,
    ) {
        val deferred = CompletableDeferred<JsBridgePayload>()
        pendingCallbacks[requestId] = deferred
        deferred.invokeOnCompletion {
            if (!deferred.isCancelled) {
                val value = runCatching { deferred.getCompleted() }.getOrNull()
                if (value != null) {
                    onCompleted(value.ok, value.payload)
                }
            }
        }
    }

    internal fun hasActiveWebViewForTest(): Boolean = webView != null

    internal fun pendingCallbackCountForTest(): Int = pendingCallbacks.size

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
        const val DARK_PNG_BACKDROP = "#1b1b1f"
        const val LIGHT_PNG_BACKDROP = "#ffffff"
        internal const val RENDER_PROCESS_GONE_MESSAGE = "Diagram renderer process terminated"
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
          ctx.fillStyle = isDark ? '$DARK_PNG_BACKDROP' : '$LIGHT_PNG_BACKDROP';
          ctx.fillRect(0, 0, outW, outH);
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
