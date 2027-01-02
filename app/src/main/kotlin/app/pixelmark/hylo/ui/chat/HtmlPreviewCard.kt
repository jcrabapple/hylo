package app.pixelmark.hylo.ui.chat

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.color.HyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.ui.common.ArtifactSegmentedToggle
import app.pixelmark.hylo.ui.common.ArtifactToggleOption
import app.pixelmark.hylo.ui.common.HardenedWebViewFactory
import app.pixelmark.hylo.ui.inbox.DarkModeHtmlAdapter
import app.pixelmark.hylo.ui.inbox.InboxHtmlDocumentBuilder
import app.pixelmark.hylo.ui.inbox.SafeHtmlSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

object HtmlPreviewCardTestTags {
    const val CARD_PREFIX = "html_preview_card_"
    const val TAB_PREVIEW_PREFIX = "html_preview_tab_preview_"
    const val TAB_CODE_PREFIX = "html_preview_tab_code_"
    const val COPY_PREFIX = "html_preview_copy_"
    const val EXPAND_PREFIX = "html_preview_expand_"
    const val LIGHT_PAPER_PREFIX = "html_preview_light_paper_"
    const val WEBVIEW_PREFIX = "html_preview_webview_"
    const val LOADING_PREFIX = "html_preview_loading_"
    const val OVERFLOW_CUE_PREFIX = "html_preview_overflow_cue_"
    const val CRASH_FALLBACK_PREFIX = "html_preview_crash_fallback_"
    const val CRASH_RELOAD_PREFIX = "html_preview_crash_reload_"
    const val CODE_VIEW_PREFIX = "html_preview_code_view_"
    const val ERROR_BANNER_PREFIX = "html_preview_error_"
    const val FULLSCREEN_DIALOG = "html_preview_fullscreen_dialog"
    const val FULLSCREEN_CLOSE = "html_preview_fullscreen_close"
    const val FULLSCREEN_RELOAD = "html_preview_fullscreen_reload"
    const val FULLSCREEN_LIGHT_PAPER = "html_preview_fullscreen_light_paper"
    const val FULLSCREEN_WEBVIEW = "html_preview_fullscreen_webview"
    const val FULLSCREEN_CRASH_FALLBACK = "html_preview_fullscreen_crash_fallback"
    const val FULLSCREEN_CRASH_RELOAD = "html_preview_fullscreen_crash_reload"
}

private enum class HtmlPreviewCardMode {
    PREVIEW,
    CODE,
}

/**
 * Security hardening and document-building helpers for offline chat HTML previews.
 *
 * - Inline chat previews run strictly zero-JS (`SafeHtmlSanitizer`), zero-cookie, network-blocked.
 * - Fullscreen previews opened explicitly by the user remain strictly offline (HTTP 403 on all
 *   subresource loads, zero cookies, zero storage, zero file/content access, zero JS bridges,
 *   external `<script src>` / `<iframe>` / `<object>` / `<embed>` / `<base>` / `<meta>` / `<link>`
 *   stripped, strict CSP, and gesture-gated external `http://`/`https://` link handoff) while
 *   permitting inline `<script>` for interactive HTML mockups and artifacts.
 */
object ChatHtmlPreviewSecurity {
    const val SANDBOX_BASE_URL: String = "https://hylo-html-preview.local/"
    const val MAX_HTML_PREVIEW_CHARS: Int = 128_000
    internal const val INLINE_PREVIEW_MAX_HEIGHT_DP: Int = 360
    internal const val MAX_SANITIZE_PASSES = 10

    internal const val INLINE_CSP: String =
        "default-src 'none'; style-src 'unsafe-inline'; img-src data:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none';"

    internal const val FULLSCREEN_OFFLINE_CSP: String =
        "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none';"

    private val SCRIPT_TAG_RE = Regex("""(?i)<\s*script\b""")
    private val EXTERNAL_SCRIPT_BLOCK_RE = Regex(
        """(?is)<\s*script\b[^>]*\bsrc\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)[^>]*>.*?</\s*script\s*>""",
    )
    private val EXTERNAL_SCRIPT_TAG_RE = Regex(
        """(?is)<\s*script\b[^>]*\bsrc\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)[^>]*/?>""",
    )
    private val DANGEROUS_NON_SCRIPT_BLOCK_RE = Regex(
        """(?is)<\s*(iframe|object|embed|applet|base)\b[^>]*>.*?</\s*\1\s*>""",
    )
    private val DANGEROUS_NON_SCRIPT_TAG_RE = Regex(
        """(?is)<\s*/?\s*(iframe|object|embed|applet|base|meta|link)\b[^>]*/?>""",
    )
    private val UNSAFE_QUOTED_ATTR_URL_RE = Regex(
        """(?is)(\b(?:href|src|xlink:href|action|formaction|poster|data)\s*=\s*)(["'])\s*(?:(?:javascript|vbscript|file|content|intent|hermesinbox|hylo)\s*:|data\s*:\s*(?!image/(?:png|jpe?g|gif|webp|avif|svg\+xml)[;,])).*?\2""",
    )
    private val UNSAFE_UNQUOTED_ATTR_URL_RE = Regex(
        """(?i)(\b(?:href|src|xlink:href|action|formaction|poster|data)\s*=\s*)(?:(?:javascript|vbscript|file|content|intent|hermesinbox|hylo)\s*:|data\s*:\s*(?!image/(?:png|jpe?g|gif|webp|avif|svg\+xml)[;,]))[^\s>]*""",
    )
    private val CSS_IMPORT_RE = Regex(
        """(?is)@import\s+(?:url\([^)]*\)|"[^"]*"|'[^']*')[^;]*;?""",
    )
    private val CSS_EXTERNAL_URL_RE = Regex(
        """(?i)url\(\s*["']?\s*(?:https?:|//|file:|ftp:|javascript:|vbscript:)[^)]*\)""",
    )
    private val CSS_EXPRESSION_RE = Regex(
        """(?i)expression\s*\([^)]*\)""",
    )

    fun containsScriptTag(rawHtml: String): Boolean = SCRIPT_TAG_RE.containsMatchIn(rawHtml)

    fun sanitizeForFullscreenOffline(rawHtml: String): String {
        var out = rawHtml
        repeat(MAX_SANITIZE_PASSES) {
            val afterBlocks = stripDangerousBlocksOnce(out)
            if (afterBlocks != out) {
                out = afterBlocks
                return@repeat
            }
            val next = sanitizeTagsAttrsAndCssOnce(out)
            if (next == out) return out
            out = next
        }
        if (stripDangerousBlocksOnce(out) != out) return ""
        return if (sanitizeTagsAttrsAndCssOnce(out) == out) out else ""
    }

    private fun stripDangerousBlocksOnce(html: String): String {
        var out = DANGEROUS_NON_SCRIPT_BLOCK_RE.replace(html, "")
        out = EXTERNAL_SCRIPT_BLOCK_RE.replace(out, "")
        return out
    }

    private fun sanitizeTagsAttrsAndCssOnce(html: String): String {
        var out = EXTERNAL_SCRIPT_TAG_RE.replace(html, "")
        out = DANGEROUS_NON_SCRIPT_TAG_RE.replace(out, "")
        out = UNSAFE_QUOTED_ATTR_URL_RE.replace(out, "$1$2#$2")
        out = UNSAFE_UNQUOTED_ATTR_URL_RE.replace(out, "$1#")
        out = CSS_IMPORT_RE.replace(out, "")
        out = CSS_EXTERNAL_URL_RE.replace(out, "none")
        out = CSS_EXPRESSION_RE.replace(out, "none")
        return out
    }

    fun buildInlineDocument(
        rawHtml: String,
        useDarkPalette: Boolean,
        lightPaperOverride: Boolean,
    ): String {
        val baseDoc = InboxHtmlDocumentBuilder.build(
            rawHtml = rawHtml,
            useDarkPalette = useDarkPalette,
            lightPaperOverride = lightPaperOverride,
        )
        return injectCspMeta(baseDoc, INLINE_CSP)
    }

    fun buildFullscreenDocument(
        rawHtml: String,
        useDarkPalette: Boolean,
        lightPaperOverride: Boolean,
    ): String {
        val sanitized = sanitizeForFullscreenOffline(rawHtml)
        val renderDark = useDarkPalette && !lightPaperOverride
        val adapted = if (renderDark) DarkModeHtmlAdapter.adapt(sanitized) else sanitized
        val bg = if (renderDark) "#12151E" else "#FFFFFF"
        val fg = if (renderDark) "#EAECEF" else "#14171F"
        val border = if (renderDark) "#353C52" else "#C8CCD4"
        val link = if (renderDark) "#8FB4FF" else "#244C99"
        val scheme = if (renderDark) "dark" else "light"
        val cspTag = """<meta http-equiv="Content-Security-Policy" content="$FULLSCREEN_OFFLINE_CSP" />"""
        val baseCss = """
            <style id="hylo-chat-html-base">
              :root { color-scheme: $scheme; }
              * { box-sizing: border-box; }
              html, body {
                margin: 0;
                padding: 0;
                background: $bg;
                color: $fg;
                font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                font-size: 15px;
                line-height: 1.5;
                word-wrap: break-word;
                overflow-wrap: break-word;
              }
              body { padding: 12px; }
              a { color: $link; }
              hr { border: 0; border-top: 1px solid $border; }
              img, svg { max-width: 100%; height: auto; }
            </style>
        """.trimIndent()

        val lower = adapted.lowercase(Locale.US)
        val headClose = lower.indexOf("</head>")
        if (headClose >= 0) {
            val headOpenStart = lower.indexOf("<head")
            val headOpenEnd = if (headOpenStart >= 0) lower.indexOf('>', headOpenStart) else -1
            return if (headOpenEnd in 0 until headClose) {
                adapted.substring(0, headOpenEnd + 1) + "\n$cspTag\n$baseCss\n" + adapted.substring(headOpenEnd + 1)
            } else {
                adapted.substring(0, headClose) + "\n$cspTag\n$baseCss\n" + adapted.substring(headClose)
            }
        }
        return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
$cspTag
$baseCss
</head>
<body>
$adapted
</body>
</html>"""
    }

    private fun injectCspMeta(document: String, csp: String): String {
        val cspTag = """<meta http-equiv="Content-Security-Policy" content="$csp" />"""
        val lower = document.lowercase(Locale.US)
        val headStart = lower.indexOf("<head")
        if (headStart >= 0) {
            val headEnd = lower.indexOf('>', headStart)
            if (headEnd > headStart) {
                return document.substring(0, headEnd + 1) + "\n$cspTag" + document.substring(headEnd + 1)
            }
        }
        return "$cspTag\n$document"
    }

    fun isInlinePreviewOverflowing(
        contentHeightDp: Int,
        maxHeightDp: Int = INLINE_PREVIEW_MAX_HEIGHT_DP,
    ): Boolean = contentHeightDp > maxHeightDp

    fun createBlockedWebResourceResponse(): WebResourceResponse =
        HardenedWebViewFactory.createBlockedWebResourceResponse()

    fun createHardenedWebViewClient(
        onOpenExternalUrl: (String) -> Unit,
        requireUserGestureForLinks: Boolean = true,
        onPageFinished: ((WebView?, String?) -> Unit)? = null,
        onRenderProcessGone: (WebView?, RenderProcessGoneDetail?) -> Unit = { _, _ -> },
    ): WebViewClient = HardenedWebViewFactory.createHardenedWebViewClient(
        onOpenExternalUrl = onOpenExternalUrl,
        requireUserGestureForLinks = requireUserGestureForLinks,
        sanitizeExternalUrl = SafeHtmlSanitizer::sanitizeExternalUrl,
        onPageFinished = onPageFinished,
        onRenderProcessGone = onRenderProcessGone,
    )

    @SuppressLint("SetJavaScriptEnabled")
    fun configureSandboxedWebView(
        webView: WebView,
        allowJavaScript: Boolean,
    ) {
        runCatching { CookieManager.getInstance().setAcceptCookie(false) }
        runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false) }
        webView.settings.apply {
            javaScriptEnabled = allowJavaScript
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            @Suppress("DEPRECATION")
            databaseEnabled = false
            blockNetworkLoads = true
            blockNetworkImage = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            useWideViewPort = false
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
        }
    }
}

/**
 * Inline Material 3 Expressive HTML preview card for closed `html`/`htm` fenced blocks and raw
 * HTML blocks in chat messages.
 */
@Composable
internal fun HtmlPreviewCard(
    language: String,
    html: String,
    blockKey: String,
    metrics: ResolvedReadingMetrics,
    syntaxPalette: HyloSyntaxPalette,
    onOpenUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val isDarkTheme = colorScheme.background.luminance() < 0.5f
    val labelTag = language.ifBlank { "html" }
    val exceedsLimit = html.length > ChatHtmlPreviewSecurity.MAX_HTML_PREVIEW_CHARS
    val hasScripts = remember(html) { ChatHtmlPreviewSecurity.containsScriptTag(html) }

    var mode by rememberSaveable(blockKey) { mutableStateOf(HtmlPreviewCardMode.PREVIEW) }
    var lightPaperOverride by rememberSaveable("${blockKey}_paper") { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var showFullscreen by remember { mutableStateOf(false) }
    var isPreviewLoading by remember(html, isDarkTheme, lightPaperOverride) { mutableStateOf(true) }
    var isOverflowing by remember(html, isDarkTheme, lightPaperOverride) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val highlightedState = remember(html, syntaxPalette) {
        mutableStateOf(
            if (html.length <= 512) {
                syntaxHighlightCode(code = html, language = "html", palette = syntaxPalette)
            } else {
                AnnotatedString(html)
            },
        )
    }
    LaunchedEffect(html, syntaxPalette) {
        if (html.length > 512) {
            highlightedState.value = withContext(Dispatchers.Default) {
                syntaxHighlightCode(code = html, language = "html", palette = syntaxPalette)
            }
        }
    }
    val highlighted = highlightedState.value

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${HtmlPreviewCardTestTags.CARD_PREFIX}$blockKey"),
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header: language label, Preview | Code segmented toggle, Copy button.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorScheme.surfaceContainerLow)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = labelTag,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ArtifactSegmentedToggle(
                        options = listOf(
                            ArtifactToggleOption(
                                value = HtmlPreviewCardMode.PREVIEW,
                                label = "Preview",
                                testTag = "${HtmlPreviewCardTestTags.TAB_PREVIEW_PREFIX}$blockKey",
                            ),
                            ArtifactToggleOption(
                                value = HtmlPreviewCardMode.CODE,
                                label = "Code",
                                testTag = "${HtmlPreviewCardTestTags.TAB_CODE_PREFIX}$blockKey",
                            ),
                        ),
                        selectedValue = mode,
                        onSelect = { mode = it },
                    )
                    IconButton(
                        onClick = {
                            val clipboard =
                                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("HTML source", html))
                            copied = true
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag("${HtmlPreviewCardTestTags.COPY_PREFIX}$blockKey"),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(
                                if (copied) {
                                    R.string.chat_html_copied_source_cd
                                } else {
                                    R.string.chat_html_copy_source_cd
                                },
                            ),
                            tint = if (copied) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant)

            when (mode) {
                HtmlPreviewCardMode.CODE -> {
                    HtmlSourceCodeBody(
                        highlighted = highlighted,
                        metrics = metrics,
                        blockKey = blockKey,
                    )
                }

                HtmlPreviewCardMode.PREVIEW -> {
                    if (exceedsLimit) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colorScheme.errorContainer)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("${HtmlPreviewCardTestTags.ERROR_BANNER_PREFIX}$blockKey"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(
                                        R.string.chat_html_exceeds_limit,
                                        ChatHtmlPreviewSecurity.MAX_HTML_PREVIEW_CHARS / 1024,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HtmlSourceCodeBody(
                                highlighted = highlighted,
                                metrics = metrics,
                                blockKey = blockKey,
                            )
                        }
                    } else {
                        val canvasColor = if (isDarkTheme && !lightPaperOverride) {
                            Color(InboxHtmlDocumentBuilder.DARK_CANVAS_ARGB)
                        } else {
                            Color(InboxHtmlDocumentBuilder.LIGHT_CANVAS_ARGB)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = ChatHtmlPreviewSecurity.INLINE_PREVIEW_MAX_HEIGHT_DP.dp)
                                .background(canvasColor)
                                .testTag("${HtmlPreviewCardTestTags.WEBVIEW_PREFIX}$blockKey"),
                        ) {
                            SandboxedChatHtmlWebView(
                                html = html,
                                useDarkPalette = isDarkTheme,
                                lightPaperOverride = lightPaperOverride,
                                allowOfflineScripts = false,
                                onOpenExternalUrl = onOpenUrl,
                                onLoadStarted = {
                                    isPreviewLoading = true
                                    isOverflowing = false
                                },
                                onPageLoaded = { isPreviewLoading = false },
                                onOverflowChanged = { overflowing -> isOverflowing = overflowing },
                                onTapToExpand = { showFullscreen = true },
                                crashFallbackTag = "${HtmlPreviewCardTestTags.CRASH_FALLBACK_PREFIX}$blockKey",
                                crashReloadTag = "${HtmlPreviewCardTestTags.CRASH_RELOAD_PREFIX}$blockKey",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = ChatHtmlPreviewSecurity.INLINE_PREVIEW_MAX_HEIGHT_DP.dp),
                            )

                            if (isPreviewLoading) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp)
                                        .background(canvasColor.copy(alpha = 0.86f))
                                        .testTag("${HtmlPreviewCardTestTags.LOADING_PREFIX}$blockKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        HyloLoadingIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = colorScheme.primary,
                                            contentDescription = stringResource(R.string.chat_html_loading_cd),
                                        )
                                        Text(
                                            text = stringResource(R.string.chat_html_loading),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = HyloMonoFontFamily,
                                            ),
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            if (isOverflowing && !isPreviewLoading) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    canvasColor.copy(alpha = 0.94f),
                                                ),
                                            ),
                                        ),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    Surface(
                                        shape = HyloShapeTokens.Full,
                                        color = colorScheme.secondaryContainer,
                                        contentColor = colorScheme.onSecondaryContainer,
                                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .padding(bottom = 8.dp)
                                            .defaultMinSize(
                                                minWidth = HyloMotion.MinimumTouchTarget,
                                                minHeight = HyloMotion.MinimumTouchTarget,
                                            )
                                            .clickable(
                                                onClickLabel = stringResource(R.string.chat_html_expand_full_action),
                                                onClick = { showFullscreen = true },
                                            )
                                            .testTag("${HtmlPreviewCardTestTags.OVERFLOW_CUE_PREFIX}$blockKey"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.OpenInFull,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.chat_html_tap_to_expand),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = HyloMonoFontFamily,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant)

            // Footer: status hint + optional light paper toggle + Expand fullscreen button.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorScheme.surfaceContainerLow)
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val footerHint = when {
                    mode == HtmlPreviewCardMode.CODE -> stringResource(R.string.chat_html_footer_source)
                    exceedsLimit -> stringResource(R.string.chat_html_footer_unavailable)
                    hasScripts -> stringResource(R.string.chat_html_footer_offline_js)
                    else -> stringResource(R.string.chat_html_footer_offline)
                }
                Text(
                    text = footerHint,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (isDarkTheme && mode == HtmlPreviewCardMode.PREVIEW && !exceedsLimit) {
                        IconButton(
                            onClick = { lightPaperOverride = !lightPaperOverride },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag("${HtmlPreviewCardTestTags.LIGHT_PAPER_PREFIX}$blockKey"),
                        ) {
                            Icon(
                                imageVector = if (lightPaperOverride) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                contentDescription = stringResource(
                                    if (lightPaperOverride) {
                                        R.string.chat_html_use_dark_preview_cd
                                    } else {
                                        R.string.chat_html_use_light_paper_cd
                                    },
                                ),
                                tint = if (lightPaperOverride) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = { if (!exceedsLimit) showFullscreen = true },
                        enabled = !exceedsLimit,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag("${HtmlPreviewCardTestTags.EXPAND_PREFIX}$blockKey"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = stringResource(R.string.chat_html_expand_cd),
                            tint = if (!exceedsLimit) {
                                colorScheme.onSurfaceVariant
                            } else {
                                colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    if (showFullscreen && !exceedsLimit) {
        HtmlPreviewFullscreenDialog(
            html = html,
            useDarkPalette = isDarkTheme,
            initialLightPaper = lightPaperOverride,
            onOpenUrl = onOpenUrl,
            onDismiss = { showFullscreen = false },
        )
    }
}

@Composable
private fun HtmlSourceCodeBody(
    highlighted: AnnotatedString,
    metrics: ResolvedReadingMetrics,
    blockKey: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorScheme.surfaceContainerLowest)
            .horizontalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("${HtmlPreviewCardTestTags.CODE_VIEW_PREFIX}$blockKey"),
    ) {
        Text(
            text = highlighted,
            style = TextStyle(
                fontFamily = HyloMonoFontFamily,
                fontSize = metrics.codeBlockSizeSp.sp,
                lineHeight = metrics.codeBlockLineHeightSp.sp,
                color = colorScheme.onSurface,
            ),
            softWrap = false,
        )
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun SandboxedChatHtmlWebView(
    html: String,
    useDarkPalette: Boolean,
    lightPaperOverride: Boolean,
    allowOfflineScripts: Boolean,
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    reloadNonce: Int = 0,
    onLoadStarted: () -> Unit = {},
    onPageLoaded: () -> Unit = {},
    onOverflowChanged: (Boolean) -> Unit = {},
    onTapToExpand: (() -> Unit)? = null,
    crashFallbackTag: String = HtmlPreviewCardTestTags.FULLSCREEN_CRASH_FALLBACK,
    crashReloadTag: String = HtmlPreviewCardTestTags.FULLSCREEN_CRASH_RELOAD,
) {
    val latestOnOpenExternalUrl by rememberUpdatedState(onOpenExternalUrl)
    val latestOnLoadStarted by rememberUpdatedState(onLoadStarted)
    val latestOnPageLoaded by rememberUpdatedState(onPageLoaded)
    val latestOnOverflowChanged by rememberUpdatedState(onOverflowChanged)
    val latestOnTapToExpand by rememberUpdatedState(onTapToExpand)
    val document = remember(html, useDarkPalette, lightPaperOverride, allowOfflineScripts) {
        if (allowOfflineScripts) {
            ChatHtmlPreviewSecurity.buildFullscreenDocument(
                rawHtml = html,
                useDarkPalette = useDarkPalette,
                lightPaperOverride = lightPaperOverride,
            )
        } else {
            ChatHtmlPreviewSecurity.buildInlineDocument(
                rawHtml = html,
                useDarkPalette = useDarkPalette,
                lightPaperOverride = lightPaperOverride,
            )
        }
    }
    val backgroundArgb = if (useDarkPalette && !lightPaperOverride) {
        InboxHtmlDocumentBuilder.DARK_CANVAS_ARGB
    } else {
        InboxHtmlDocumentBuilder.LIGHT_CANVAS_ARGB
    }
    var renderProcessCrashed by remember(html, useDarkPalette, lightPaperOverride, allowOfflineScripts, reloadNonce) {
        mutableStateOf(false)
    }
    var recoveryGeneration by remember { mutableIntStateOf(0) }

    if (renderProcessCrashed) {
        val colorScheme = MaterialTheme.colorScheme
        Box(
            modifier = modifier
                .background(colorScheme.errorContainer)
                .padding(16.dp)
                .testTag(crashFallbackTag),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.chat_html_renderer_stopped),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TextButton(
                    onClick = {
                        latestOnLoadStarted()
                        recoveryGeneration++
                        renderProcessCrashed = false
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(crashReloadTag),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.chat_html_reload),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        return
    }

    key(recoveryGeneration, reloadNonce) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        if (fillHeight) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    setBackgroundColor(backgroundArgb)
                    isVerticalScrollBarEnabled = fillHeight
                    if (!fillHeight) {
                        overScrollMode = View.OVER_SCROLL_NEVER
                        val tapDetector = GestureDetector(
                            ctx,
                            object : GestureDetector.SimpleOnGestureListener() {
                                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                                    val hitType = runCatching { hitTestResult.type }.getOrDefault(
                                        WebView.HitTestResult.UNKNOWN_TYPE,
                                    )
                                    val isLink = hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                        hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                                    if (!isLink) {
                                        latestOnTapToExpand?.invoke()
                                    }
                                    return false
                                }
                            },
                        )
                        setOnTouchListener { _, event ->
                            tapDetector.onTouchEvent(event)
                            false
                        }
                        addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                            val wv = view as? WebView ?: return@addOnLayoutChangeListener
                            if (wv.contentHeight > 0) {
                                latestOnOverflowChanged(
                                    ChatHtmlPreviewSecurity.isInlinePreviewOverflowing(wv.contentHeight),
                                )
                            }
                        }
                    }
                    ChatHtmlPreviewSecurity.configureSandboxedWebView(
                        webView = this,
                        allowJavaScript = allowOfflineScripts,
                    )
                    webViewClient = ChatHtmlPreviewSecurity.createHardenedWebViewClient(
                        onOpenExternalUrl = { safeUrl -> latestOnOpenExternalUrl(safeUrl) },
                        requireUserGestureForLinks = true,
                        onPageFinished = { view, _ ->
                            latestOnPageLoaded()
                            if (!fillHeight && view != null) {
                                val overflowing = ChatHtmlPreviewSecurity.isInlinePreviewOverflowing(view.contentHeight)
                                latestOnOverflowChanged(overflowing)
                                view.post {
                                    if (view.contentHeight > 0) {
                                        latestOnOverflowChanged(
                                            ChatHtmlPreviewSecurity.isInlinePreviewOverflowing(view.contentHeight),
                                        )
                                    }
                                }
                            }
                        },
                        onRenderProcessGone = { deadView, _ ->
                            HardenedWebViewFactory.destroyWebViewSafely(deadView)
                            latestOnPageLoaded()
                            latestOnOverflowChanged(false)
                            renderProcessCrashed = true
                        },
                    )
                }
            },
            update = { webView ->
                webView.setBackgroundColor(backgroundArgb)
                val prevDoc = webView.tag as? String
                if (prevDoc != document) {
                    webView.tag = document
                    latestOnLoadStarted()
                    webView.loadDataWithBaseURL(
                        ChatHtmlPreviewSecurity.SANDBOX_BASE_URL,
                        document,
                        "text/html",
                        "utf-8",
                        null,
                    )
                }
            },
            onRelease = { webView ->
                HardenedWebViewFactory.destroyWebViewSafely(webView)
            },
        )
    }
}

@Composable
internal fun HtmlPreviewFullscreenDialog(
    html: String,
    useDarkPalette: Boolean,
    initialLightPaper: Boolean,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var lightPaper by rememberSaveable { mutableStateOf(initialLightPaper) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag(HtmlPreviewCardTestTags.FULLSCREEN_DIALOG),
            color = colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_html_fullscreen_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.chat_html_offline_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = { reloadNonce++ },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(HtmlPreviewCardTestTags.FULLSCREEN_RELOAD),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.chat_html_reload_cd),
                                tint = colorScheme.onSurfaceVariant,
                            )
                        }
                        if (useDarkPalette) {
                            IconButton(
                                onClick = { lightPaper = !lightPaper },
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(HtmlPreviewCardTestTags.FULLSCREEN_LIGHT_PAPER),
                            ) {
                                Icon(
                                    imageVector = if (lightPaper) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                    contentDescription = stringResource(
                                        if (lightPaper) {
                                            R.string.chat_html_use_dark_preview_cd
                                        } else {
                                            R.string.chat_html_use_light_paper_cd
                                        },
                                    ),
                                    tint = if (lightPaper) colorScheme.primary else colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(HtmlPreviewCardTestTags.FULLSCREEN_CLOSE),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.chat_html_close_cd),
                                tint = colorScheme.onSurface,
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag(HtmlPreviewCardTestTags.FULLSCREEN_WEBVIEW),
                ) {
                    SandboxedChatHtmlWebView(
                        html = html,
                        useDarkPalette = useDarkPalette,
                        lightPaperOverride = lightPaper,
                        allowOfflineScripts = true,
                        onOpenExternalUrl = onOpenUrl,
                        fillHeight = true,
                        reloadNonce = reloadNonce,
                        crashFallbackTag = HtmlPreviewCardTestTags.FULLSCREEN_CRASH_FALLBACK,
                        crashReloadTag = HtmlPreviewCardTestTags.FULLSCREEN_CRASH_RELOAD,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
