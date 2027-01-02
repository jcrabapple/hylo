package app.pixelmark.hylo.ui.inbox

import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.ui.common.HardenedWebViewFactory
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Sanitizes untrusted HTML/CSS for Hermes Inbox rich digests and artifacts while preserving visual
 * styling (`<style>` blocks, inline `style="..."`, tables, cards, typography, safe `https://` links)
 * and blocking script execution, external network leaks, and unsafe link schemes.
 */
object SafeHtmlSanitizer {
    internal const val MAX_SANITIZE_PASSES = 10

    private val DANGEROUS_VOID_TAG_RE = Regex(
        """(?is)<\s*/?\s*(meta|link)\b[^>]*/?>""",
    )
    private val DANGEROUS_BLOCK_RE = Regex(
        """(?is)<\s*(script|iframe|object|embed|applet|base|form)\b[^>]*>.*?</\s*\1\s*>""",
    )
    private val DANGEROUS_TAG_RE = Regex(
        """(?is)<\s*/?\s*(script|iframe|object|embed|applet|base|form|meta|link)\b[^>]*/?>""",
    )
    private val EVENT_HANDLER_RE = Regex(
        """(?i)\s+on[a-z0-9_-]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
    )
    private val UNSAFE_QUOTED_ATTR_URL_RE = Regex(
        """(?is)(\b(?:href|src|xlink:href|action|formaction|poster|data)\s*=\s*)(["'])\s*(?:(?:javascript|vbscript|file|content|intent|hermesinbox|hylo)\s*:|data\s*:\s*(?!image/(?:png|jpe?g|gif|webp|avif)[;,])).*?\2""",
    )
    private val UNSAFE_UNQUOTED_ATTR_URL_RE = Regex(
        """(?i)(\b(?:href|src|xlink:href|action|formaction|poster|data)\s*=\s*)(?:(?:javascript|vbscript|file|content|intent|hermesinbox|hylo)\s*:|data\s*:\s*(?!image/(?:png|jpe?g|gif|webp|avif)[;,]))[^\s>]*""",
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

    fun sanitize(html: String): String {
        var out = html
        repeat(MAX_SANITIZE_PASSES) {
            val afterBlocks = stripVoidTagsAndBlocksOnce(out)
            if (afterBlocks != out) {
                out = afterBlocks
                return@repeat
            }
            val next = sanitizeTagsAttrsAndCssOnce(out)
            if (next == out) return out
            out = next
        }
        if (stripVoidTagsAndBlocksOnce(out) != out) return ""
        return if (sanitizeTagsAttrsAndCssOnce(out) == out) out else ""
    }

    private fun stripVoidTagsAndBlocksOnce(html: String): String {
        var out = DANGEROUS_VOID_TAG_RE.replace(html, "")
        out = DANGEROUS_BLOCK_RE.replace(out, "")
        return out
    }

    private fun sanitizeTagsAttrsAndCssOnce(html: String): String {
        var out = DANGEROUS_TAG_RE.replace(html, "")
        out = EVENT_HANDLER_RE.replace(out, "")
        out = UNSAFE_QUOTED_ATTR_URL_RE.replace(out, "$1$2#$2")
        out = UNSAFE_UNQUOTED_ATTR_URL_RE.replace(out, "$1#")
        out = CSS_IMPORT_RE.replace(out, "")
        out = CSS_EXTERNAL_URL_RE.replace(out, "none")
        out = CSS_EXPRESSION_RE.replace(out, "none")
        return out
    }

    /**
     * Validates an external link clicked inside the sandboxed HTML reader.
     * Strictly permits only `http://` and `https://` URLs.
     */
    fun sanitizeExternalUrl(rawUrl: String?): String? =
        GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)

    fun createHardenedWebViewClient(
        onOpenExternalUrl: (String) -> Unit,
        onRenderProcessGone: (WebView?, RenderProcessGoneDetail?) -> Unit = { _, _ -> },
    ): WebViewClient = HardenedWebViewFactory.createHardenedWebViewClient(
        onOpenExternalUrl = onOpenExternalUrl,
        requireUserGestureForLinks = true,
        sanitizeExternalUrl = ::sanitizeExternalUrl,
        onRenderProcessGone = onRenderProcessGone,
    )
}

/**
 * Luminance-aware dark-mode CSS adapter for light-authored HTML emails & digests (zero JS).
 *
 * Email digests commonly declare inline dark text colors (e.g. `color:#1a1a1a`, `color:#444`)
 * and light backgrounds/dividers (`#fff`, `#f5f5f5`, `#eee`) assuming a white canvas.
 * When rendering on a dark theme, this adapter remaps low-contrast neutral text, light surfaces,
 * and light dividers onto the dark palette while preserving saturated brand accents (like `#ff6600`)
 * and leaving already-dark HTML documents untouched.
 */
object DarkModeHtmlAdapter {
    private val ALREADY_DARK_RE = Regex("""(?i)prefers-color-scheme\s*:\s*dark""")
    private val BODY_STYLE_RE = Regex("""(?is)<body\b[^>]*\bstyle\s*=\s*(["'])(.*?)\1""")
    private val STYLE_ATTR_RE = Regex("""(?is)(\bstyle\s*=\s*)(["'])(.*?)\2""")
    private val STYLE_BLOCK_RE = Regex("""(?is)(<style\b[^>]*>)(.*?)(</style>)""")
    private val CSS_DECL_RE = Regex(
        """(?i)(?<![a-z0-9-])(color|background-color|background|border-color|border-top-color|border-bottom-color|border-left-color|border-right-color|border-top|border-bottom|border-left|border-right|border)\s*:\s*([^;}{"']+)""",
    )
    private val COLOR_TOKEN_RE = Regex(
        """(?i)(#[0-9a-f]{3,8}\b|rgba?\(\s*\d+\s*,\s*\d+\s*,\s*\d+(?:\s*,\s*[\d.]+)?\s*\)|hsla?\(\s*[\d.]+\s*,\s*[\d.]+%\s*,\s*[\d.]+%(?:\s*,\s*[\d.]+)?\s*\)|\b(?:black|white|gray|grey|dimgray|dimgrey|darkgray|darkgrey|silver|lightgray|lightgrey|gainsboro|whitesmoke|ivory|snow|ghostwhite|aliceblue|navy|darkslategray|darkslategrey)\b)""",
    )
    private val RGB_RE = Regex(
        """(?i)rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([\d.]+))?\s*\)""",
    )
    private val HSL_RE = Regex(
        """(?i)hsla?\(\s*([\d.]+)\s*,\s*([\d.]+)%\s*,\s*([\d.]+)%(?:\s*,\s*([\d.]+))?\s*\)""",
    )
    private val BGCOLOR_ATTR_RE = Regex("""(?is)(\bbgcolor\s*=\s*)(["']?)([^"'\s>]+)\2""")
    private val FONT_COLOR_ATTR_RE = Regex("""(?is)(<font\b[^>]*\bcolor\s*=\s*)(["']?)([^"'\s>]+)\2""")

    private val NAMED_COLORS: Map<String, Triple<Int, Int, Int>> = mapOf(
        "black" to Triple(0, 0, 0),
        "white" to Triple(255, 255, 255),
        "gray" to Triple(128, 128, 128),
        "grey" to Triple(128, 128, 128),
        "dimgray" to Triple(105, 105, 105),
        "dimgrey" to Triple(105, 105, 105),
        "darkgray" to Triple(169, 169, 169),
        "darkgrey" to Triple(169, 169, 169),
        "silver" to Triple(192, 192, 192),
        "lightgray" to Triple(211, 211, 211),
        "lightgrey" to Triple(211, 211, 211),
        "gainsboro" to Triple(220, 220, 220),
        "whitesmoke" to Triple(245, 245, 245),
        "ivory" to Triple(255, 255, 240),
        "snow" to Triple(255, 250, 250),
        "ghostwhite" to Triple(248, 248, 255),
        "aliceblue" to Triple(240, 248, 255),
        "navy" to Triple(0, 0, 128),
        "darkslategray" to Triple(47, 79, 79),
        "darkslategrey" to Triple(47, 79, 79),
    )

    fun adapt(html: String): String {
        val alreadyDark = isAlreadyDarkAuthored(html)
        val hasInlineLegacyAttrs = BGCOLOR_ATTR_RE.containsMatchIn(html) || FONT_COLOR_ATTR_RE.containsMatchIn(html)
        if (alreadyDark && !hasInlineLegacyAttrs) return html
        var out = html
        if (!alreadyDark) {
            out = STYLE_BLOCK_RE.replace(out) { m ->
                m.groupValues[1] + adaptCssBlock(m.groupValues[2]) + m.groupValues[3]
            }
            out = STYLE_ATTR_RE.replace(out) { m ->
                m.groupValues[1] + m.groupValues[2] + adaptCssBlock(m.groupValues[3]) + m.groupValues[2]
            }
        }
        out = BGCOLOR_ATTR_RE.replace(out) { m ->
            val rawColor = m.groupValues[3]
            val parsed = parseColor(rawColor) ?: return@replace m.value
            val remapped = remapBackground(parsed.first, parsed.second, parsed.third, parseAlpha(rawColor))
                ?: return@replace m.value
            val quote = m.groupValues[2].ifEmpty { "\"" }
            m.groupValues[1] + quote + remapped + quote
        }
        out = FONT_COLOR_ATTR_RE.replace(out) { m ->
            val rawColor = m.groupValues[3]
            val parsed = parseColor(rawColor) ?: return@replace m.value
            val remapped = remapForeground(parsed.first, parsed.second, parsed.third, parseAlpha(rawColor))
                ?: return@replace m.value
            val quote = m.groupValues[2].ifEmpty { "\"" }
            m.groupValues[1] + quote + remapped + quote
        }
        return out
    }

    private fun isAlreadyDarkAuthored(html: String): Boolean {
        if (ALREADY_DARK_RE.containsMatchIn(html)) return true
        val bodyStyle = BODY_STYLE_RE.find(html)?.groupValues?.get(2) ?: return false
        val bgDecl = CSS_DECL_RE.findAll(bodyStyle)
            .firstOrNull {
                val prop = it.groupValues[1].lowercase(Locale.US)
                prop == "background" || prop == "background-color"
            } ?: return false
        val token = COLOR_TOKEN_RE.find(bgDecl.groupValues[2])?.value ?: return false
        val rgb = parseColor(token) ?: return false
        return relativeLuminance(rgb.first, rgb.second, rgb.third) < 0.20
    }

    private fun adaptCssBlock(css: String): String =
        CSS_DECL_RE.replace(css) { m ->
            val prop = m.groupValues[1]
            val propLower = prop.lowercase(Locale.US)
            val value = m.groupValues[2]
            val adapted = COLOR_TOKEN_RE.replace(value) { cm ->
                val raw = cm.value
                val parsed = parseColor(raw) ?: return@replace raw
                val (r, g, b) = parsed
                val alpha = parseAlpha(raw)
                when {
                    propLower == "color" -> remapForeground(r, g, b, alpha) ?: raw
                    propLower.startsWith("background") -> remapBackground(r, g, b, alpha) ?: raw
                    propLower.startsWith("border") -> remapBorder(r, g, b, alpha) ?: raw
                    else -> raw
                }
            }
            "$prop:$adapted"
        }

    private fun remapForeground(r: Int, g: Int, b: Int, alpha: Double?): String? {
        val lum = relativeLuminance(r, g, b)
        if (lum >= 0.40) return null
        val (h, s, _) = rgbToHsl(r, g, b)
        // Preserve already-readable saturated brand accents (e.g. #ff6600 has >6:1 contrast on dark)
        if (s >= 0.45 && lum >= 0.22) return null
        if (s < 0.25) {
            val targetHex = when {
                lum < 0.03 -> "#EAECEF"
                lum < 0.08 -> "#CED5E0"
                lum < 0.16 -> "#AAB4C4"
                else -> "#98A4B8"
            }
            return applyAlpha(targetHex, alpha)
        }
        val lifted = hslToRgb(h, min(0.85, max(s, 0.50)), 0.72)
        return formatRgb(lifted.first, lifted.second, lifted.third, alpha)
    }

    private fun remapBackground(r: Int, g: Int, b: Int, alpha: Double?): String? {
        val lum = relativeLuminance(r, g, b)
        if (lum < 0.55) return null
        val (h, s, _) = rgbToHsl(r, g, b)
        if (s < 0.25) {
            val targetHex = when {
                lum > 0.92 -> "#12151E"
                lum > 0.80 -> "#1A1E2C"
                else -> "#222738"
            }
            return applyAlpha(targetHex, alpha)
        }
        val darkTint = hslToRgb(h, min(s, 0.45), 0.18)
        return formatRgb(darkTint.first, darkTint.second, darkTint.third, alpha)
    }

    private fun remapBorder(r: Int, g: Int, b: Int, alpha: Double?): String? {
        val lum = relativeLuminance(r, g, b)
        val (_, s, _) = rgbToHsl(r, g, b)
        if (s >= 0.22) return null
        if (lum > 0.60) return applyAlpha("#2B3245", alpha)
        if (lum < 0.08) return applyAlpha("#3B4358", alpha)
        return null
    }

    internal fun parseColor(token: String): Triple<Int, Int, Int>? {
        val t = token.trim().lowercase(Locale.US)
        NAMED_COLORS[t]?.let { return it }
        if (t.startsWith("#")) {
            val hex = t.substring(1)
            return when (hex.length) {
                3, 4 -> Triple(
                    hex.substring(0, 1).repeat(2).toInt(16),
                    hex.substring(1, 2).repeat(2).toInt(16),
                    hex.substring(2, 3).repeat(2).toInt(16),
                )
                6, 8 -> Triple(
                    hex.substring(0, 2).toInt(16),
                    hex.substring(2, 4).toInt(16),
                    hex.substring(4, 6).toInt(16),
                )
                else -> null
            }
        }
        RGB_RE.matchEntire(t)?.let { m ->
            return Triple(
                m.groupValues[1].toInt().coerceIn(0, 255),
                m.groupValues[2].toInt().coerceIn(0, 255),
                m.groupValues[3].toInt().coerceIn(0, 255),
            )
        }
        val hsl = HSL_RE.matchEntire(t) ?: return null
        val h = ((hsl.groupValues[1].toDoubleOrNull() ?: return null) % 360.0 + 360.0) % 360.0 / 360.0
        val s = (hsl.groupValues[2].toDoubleOrNull() ?: return null).coerceIn(0.0, 100.0) / 100.0
        val l = (hsl.groupValues[3].toDoubleOrNull() ?: return null).coerceIn(0.0, 100.0) / 100.0
        return hslToRgb(h, s, l)
    }

    private fun parseAlpha(token: String): Double? {
        val t = token.trim().lowercase(Locale.US)
        if (t.startsWith("#")) {
            val hex = t.substring(1)
            if (hex.length == 4) {
                val a = hex.substring(3, 4).repeat(2).toIntOrNull(16) ?: return null
                return (a / 255.0).coerceIn(0.0, 1.0)
            }
            if (hex.length == 8) {
                val a = hex.substring(6, 8).toIntOrNull(16) ?: return null
                return (a / 255.0).coerceIn(0.0, 1.0)
            }
            return null
        }
        RGB_RE.matchEntire(t)?.let { m ->
            val a = m.groupValues[4]
            return if (a.isNotBlank()) a.toDoubleOrNull()?.coerceIn(0.0, 1.0) else null
        }
        HSL_RE.matchEntire(t)?.let { m ->
            val a = m.groupValues[4]
            return if (a.isNotBlank()) a.toDoubleOrNull()?.coerceIn(0.0, 1.0) else null
        }
        return null
    }

    private fun applyAlpha(hex: String, alpha: Double?): String {
        if (alpha == null || alpha >= 0.999) return hex
        val rgb = parseColor(hex) ?: return hex
        return String.format(Locale.US, "rgba(%d,%d,%d,%.2f)", rgb.first, rgb.second, rgb.third, alpha)
    }

    private fun formatRgb(r: Int, g: Int, b: Int, alpha: Double?): String =
        if (alpha != null && alpha < 0.999) {
            String.format(Locale.US, "rgba(%d,%d,%d,%.2f)", r, g, b, alpha)
        } else {
            String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        }

    internal fun relativeLuminance(r: Int, g: Int, b: Int): Double {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    private fun rgbToHsl(r: Int, g: Int, b: Int): Triple<Double, Double, Double> {
        val rf = r / 255.0
        val gf = g / 255.0
        val bf = b / 255.0
        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val l = (maxC + minC) / 2.0
        if (maxC == minC) return Triple(0.0, 0.0, l)
        val d = maxC - minC
        val s = if (l > 0.5) d / (2.0 - maxC - minC) else d / (maxC + minC)
        val h = when (maxC) {
            rf -> ((gf - bf) / d + (if (gf < bf) 6.0 else 0.0)) / 6.0
            gf -> ((bf - rf) / d + 2.0) / 6.0
            else -> ((rf - gf) / d + 4.0) / 6.0
        }
        return Triple(h, s, l)
    }

    private fun hslToRgb(h: Double, s: Double, l: Double): Triple<Int, Int, Int> {
        if (s == 0.0) {
            val v = (l * 255.0).roundToInt().coerceIn(0, 255)
            return Triple(v, v, v)
        }
        val q = if (l < 0.5) l * (1.0 + s) else l + s - l * s
        val p = 2.0 * l - q
        fun hue2rgb(tIn: Double): Double {
            var t = tIn
            if (t < 0.0) t += 1.0
            if (t > 1.0) t -= 1.0
            return when {
                t < 1.0 / 6.0 -> p + (q - p) * 6.0 * t
                t < 1.0 / 2.0 -> q
                t < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - t) * 6.0
                else -> p
            }
        }
        return Triple(
            (hue2rgb(h + 1.0 / 3.0) * 255.0).roundToInt().coerceIn(0, 255),
            (hue2rgb(h) * 255.0).roundToInt().coerceIn(0, 255),
            (hue2rgb(h - 1.0 / 3.0) * 255.0).roundToInt().coerceIn(0, 255),
        )
    }
}

/**
 * Wraps sanitized HTML in a clean, theme-aware document with low-specificity baseline typography
 * so author `<style>` blocks remain intact while unpainted text/surfaces adapt cleanly.
 */
object InboxHtmlDocumentBuilder {
    const val DARK_CANVAS_ARGB: Int = 0xFF12151E.toInt()
    const val LIGHT_CANVAS_ARGB: Int = 0xFFFFFFFF.toInt()

    fun build(
        rawHtml: String,
        useDarkPalette: Boolean,
        lightPaperOverride: Boolean,
    ): String {
        val sanitized = SafeHtmlSanitizer.sanitize(rawHtml)
        val renderDark = useDarkPalette && !lightPaperOverride
        val adapted = if (renderDark) DarkModeHtmlAdapter.adapt(sanitized) else sanitized

        val bg = if (renderDark) "#12151E" else "#FFFFFF"
        val fg = if (renderDark) "#EAECEF" else "#14171F"
        val muted = if (renderDark) "#A7B0C0" else "#474E5C"
        val surface = if (renderDark) "#1A1E2C" else "#F4F2ED"
        val surfaceHi = if (renderDark) "#222738" else "#EAE7E0"
        val border = if (renderDark) "#353C52" else "#C8CCD4"
        val link = if (renderDark) "#8FB4FF" else "#244C99"
        val scheme = if (renderDark) "dark" else "light"

        val baseCss = """
            <style id="hylo-inbox-base">
              :root { color-scheme: $scheme; }
              * { box-sizing: border-box; }
              html, body {
                margin: 0;
                padding: 0;
                background: $bg;
                color: $fg;
                font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                font-size: 15px;
                line-height: 1.55;
                word-wrap: break-word;
                overflow-wrap: break-word;
              }
              body { padding: 8px 6px 16px 6px; }
              a { color: $link; text-decoration: underline; }
              h1, h2, h3, h4 { color: $fg; line-height: 1.3; margin: 0.9em 0 0.45em 0; }
              p { margin: 0.55em 0; }
              ul, ol { padding-left: 1.35em; margin: 0.5em 0; }
              blockquote {
                margin: 0.7em 0;
                padding: 0.5em 0.85em;
                border-left: 3px solid $link;
                background: $surface;
                color: $muted;
                border-radius: 0 6px 6px 0;
              }
              pre, code {
                background: $surfaceHi;
                color: $fg;
                font-family: ui-monospace, "JetBrains Mono", monospace;
                font-variant-numeric: tabular-nums;
              }
              pre { padding: 10px 12px; border-radius: 8px; overflow-x: auto; font-size: 12.5px; }
              code { padding: 1px 5px; border-radius: 4px; font-size: 0.9em; }
              pre code { background: transparent; padding: 0; }
              table { border-collapse: collapse; max-width: 100%; }
              th, td { text-align: left; vertical-align: top; }
              hr { border: 0; border-top: 1px solid $border; margin: 1em 0; }
              img, svg { max-width: 100%; height: auto; }
            </style>
        """.trimIndent()

        val lower = adapted.lowercase(Locale.US)
        val headClose = lower.indexOf("</head>")
        if (headClose >= 0) {
            val headOpenStart = lower.indexOf("<head")
            val headOpenEnd = if (headOpenStart >= 0) lower.indexOf('>', headOpenStart) else -1
            return if (headOpenEnd in 0 until headClose) {
                adapted.substring(0, headOpenEnd + 1) + "\n" + baseCss + "\n" + adapted.substring(headOpenEnd + 1)
            } else {
                adapted.substring(0, headClose) + "\n" + baseCss + "\n" + adapted.substring(headClose)
            }
        }
        return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
$baseCss
</head>
<body>
$adapted
</body>
</html>"""
    }
}

object SandboxedHtmlWebViewTestTags {
    const val CRASH_FALLBACK = "sandboxed_html_webview_crash_fallback"
    const val CRASH_RELOAD_BUTTON = "sandboxed_html_webview_crash_reload"
}

/**
 * Hardened, zero-JS, zero-cookie, network-blocked Android [WebView] for rendering sanitized HTML
 * digests and email artifacts. Every subresource network request is intercepted and answered with
 * an empty HTTP 403 response; user link clicks are filtered to `http://` / `https://` and routed
 * out via [onOpenExternalUrl].
 */
@Composable
fun SandboxedHtmlWebView(
    html: String,
    useDarkPalette: Boolean,
    lightPaperOverride: Boolean,
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnOpenExternalUrl by rememberUpdatedState(onOpenExternalUrl)
    val document = remember(html, useDarkPalette, lightPaperOverride) {
        InboxHtmlDocumentBuilder.build(
            rawHtml = html,
            useDarkPalette = useDarkPalette,
            lightPaperOverride = lightPaperOverride,
        )
    }
    val backgroundArgb = if (useDarkPalette && !lightPaperOverride) {
        InboxHtmlDocumentBuilder.DARK_CANVAS_ARGB
    } else {
        InboxHtmlDocumentBuilder.LIGHT_CANVAS_ARGB
    }
    var renderProcessCrashed by remember(html, useDarkPalette, lightPaperOverride) {
        mutableStateOf(false)
    }
    var recoveryGeneration by remember { mutableIntStateOf(0) }

    if (renderProcessCrashed) {
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag(SandboxedHtmlWebViewTestTags.CRASH_FALLBACK),
            shape = HyloShapeTokens.Medium,
            color = colorScheme.errorContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                    text = stringResource(R.string.inbox_html_renderer_stopped),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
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
                        .testTag(SandboxedHtmlWebViewTestTags.CRASH_RELOAD_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.inbox_html_reload),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        return
    }

    key(recoveryGeneration) {
        AndroidView(
            modifier = modifier.fillMaxWidth(),
            factory = { ctx ->
                runCatching { CookieManager.getInstance().setAcceptCookie(false) }
                WebView(ctx).apply {
                    runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(this, false) }
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    setBackgroundColor(backgroundArgb)
                    isVerticalScrollBarEnabled = false
                    settings.apply {
                        javaScriptEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        domStorageEnabled = false
                        @Suppress("DEPRECATION")
                        databaseEnabled = false
                        blockNetworkLoads = true
                        blockNetworkImage = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        builtInZoomControls = true
                        displayZoomControls = false
                    }
                    webViewClient = SafeHtmlSanitizer.createHardenedWebViewClient(
                        onOpenExternalUrl = { safeUrl -> latestOnOpenExternalUrl(safeUrl) },
                        onRenderProcessGone = { deadView, _ ->
                            HardenedWebViewFactory.destroyWebViewSafely(deadView)
                            renderProcessCrashed = true
                        },
                    )
                }
            },
            update = { webView ->
                webView.setBackgroundColor(backgroundArgb)
                val prevDocument = webView.tag as? String
                if (prevDocument != document) {
                    webView.tag = document
                    webView.loadDataWithBaseURL(
                        "https://hermes-inbox.local/",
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
