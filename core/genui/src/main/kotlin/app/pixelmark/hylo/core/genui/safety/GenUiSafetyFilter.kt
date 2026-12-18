package app.pixelmark.hylo.core.genui.safety

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * URL and interactive prompt safety filters enforcing `hermes-genui` invariants (`W2-D7`, `W2-D10`).
 *
 * - URLs: ONLY `http://` and `https://` are allowed (rejects `javascript:`, `file:`, `data:`,
 *   `content:`, `intent:`, `about:`, `blob:`, protocol-relative URLs, and control characters).
 * - Run/Ask prompts: strips Unicode format/control marks (`Cf`/`Cc`) before inspection and refuses
 *   any string starting with `/`, `@`, or `!` or carrying `@`-references (`@word:...`, `@diff`,
 *   `@staged`) matching `hermes-genui`'s `acts_before_the_model` guard.
 */
object GenUiSafetyFilter {
    private const val MAX_SAFE_URL_LENGTH = 2048

    private val CONTROL_AND_BIDI_REGEX = Regex(
        "[\\x00-\\x08\\x0B-\\x1F\\x7F-\\x9F\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF]",
    )

    /**
     * Matches `@file:notes.txt`, `@url:https://...`, `@diff`, `@staged` while permitting harmless
     * natural prose such as `"Email name@example.com"` or `"Meet @ 5pm"`.
     */
    private val AT_REFERENCE_REGEX = Regex("""@[A-Za-z0-9_][\w-]*:|@(?:diff|staged)\b""")

    /**
     * Validates and normalizes an untrusted URL from a GenUI block (`images`, `image`, `link`,
     * `button`, `source`, `tiles`, `list`, `table`, `steps`).
     *
     * Returns `null` when [rawUrl] is blank, malformed, exceeds length bounds, or uses any scheme
     * other than `http`/`https` (or `https` when [httpsOnly] is `true`).
     */
    fun sanitizeHttpUrl(
        rawUrl: String?,
        httpsOnly: Boolean = false,
    ): String? {
        if (rawUrl.isNullOrBlank()) return null
        val stripped = stripControlAndFormatChars(rawUrl, preserveNewlineAndTab = false).trim()
        if (stripped.isEmpty() || stripped.length > MAX_SAFE_URL_LENGTH) return null

        val lower = stripped.lowercase()
        val hasAllowedPrefix = if (httpsOnly) {
            lower.startsWith("https://")
        } else {
            lower.startsWith("https://") || lower.startsWith("http://")
        }
        if (!hasAllowedPrefix) return null

        val preEncoded = stripped
            .replace(" ", "%20")
            .replace("<", "%3C")
            .replace(">", "%3E")

        val parsed = preEncoded.toHttpUrlOrNull() ?: return null
        val scheme = parsed.scheme.lowercase()
        if (httpsOnly && scheme != "https") return null
        if (scheme != "http" && scheme != "https") return null
        if (parsed.host.isBlank()) return null

        return parsed.toString()
    }

    /**
     * Returns `true` when Hermes would intercept [message] as a slash command, shell escape, or
     * `@`-reference before reaching the model (`blocks/common.py` `acts_before_the_model`).
     */
    fun actsBeforeTheModel(message: String?): Boolean {
        if (message == null) return false
        val cleaned = stripControlAndFormatChars(message, preserveNewlineAndTab = true).trim()
        if (cleaned.isEmpty()) return false
        val first = cleaned[0]
        if (first == '/' || first == '@' || first == '!') return true
        return AT_REFERENCE_REGEX.containsMatchIn(cleaned)
    }

    /**
     * Returns `true` if [rawPrompt] is non-blank and safe for a GenUI button/chip/form/table to
     * dispatch into the active conversation.
     */
    fun isSafePromptToRun(rawPrompt: String?): Boolean =
        sanitizePromptToRun(rawPrompt) != null

    /**
     * Strips hidden format/control characters and returns the trimmed prompt if safe to submit,
     * or `null` if blank or rejected by [actsBeforeTheModel].
     */
    fun sanitizePromptToRun(rawPrompt: String?): String? {
        if (rawPrompt == null) return null
        val cleaned = stripControlAndFormatChars(rawPrompt, preserveNewlineAndTab = true).trim()
        if (cleaned.isEmpty()) return null
        if (actsBeforeTheModel(cleaned)) return null
        return cleaned
    }

    /**
     * Cleans plain display text from untrusted GenUI JSON fields by stripping control/bidi marks.
     */
    fun cleanDisplayText(
        raw: String?,
        maxLength: Int = 600,
        singleLine: Boolean = true,
    ): String {
        if (raw.isNullOrEmpty()) return ""
        var cleaned = CONTROL_AND_BIDI_REGEX.replace(raw, "").replace('\t', ' ')
        if (singleLine) {
            cleaned = cleaned.replace('\n', ' ')
        }
        cleaned = cleaned.trim()
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length <= maxLength) {
            cleaned
        } else {
            cleaned.take((maxLength - 1).coerceAtLeast(1)).trimEnd() + "…"
        }
    }

    private fun stripControlAndFormatChars(
        input: String,
        preserveNewlineAndTab: Boolean,
    ): String {
        val sb = StringBuilder(input.length)
        var index = 0
        while (index < input.length) {
            val cp = input.codePointAt(index)
            val charCount = Character.charCount(cp)
            val keepNewlineOrTab = preserveNewlineAndTab && (cp == '\n'.code || cp == '\t'.code)
            if (keepNewlineOrTab) {
                sb.appendCodePoint(cp)
            } else {
                val category = Character.getType(cp)
                if (category != Character.FORMAT.toInt() && category != Character.CONTROL.toInt()) {
                    sb.appendCodePoint(cp)
                }
            }
            index += charCount
        }
        return sb.toString()
    }
}
