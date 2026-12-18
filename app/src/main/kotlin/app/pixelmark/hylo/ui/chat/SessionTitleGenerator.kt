package app.pixelmark.hylo.ui.chat

/**
 * Pure helper utilities for sanitizing, detecting, and deriving concise automatic session titles
 * from the opening user prompt when a Hermes backend omits or delays auto-title generation.
 */
object SessionTitleGenerator {

    private val UNTITLED_SET = setOf("new chat", "untitled", "untitled chat")
    private val FENCED_CODE_REGEX = Regex("""```[A-Za-z0-9_+-]*\n([\s\S]*?)```|```([\s\S]*?)```""")
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)\]\((https?://[^)\s]+)\)""")
    private val BARE_URL_REGEX = Regex("""https?://[^\s)\]>]+""")
    private val LEADING_FILLER_REGEX = Regex(
        """^(?:hey|hi|hello|please|can\s+you\s+please|can\s+you|could\s+you\s+please|could\s+you|would\s+you\s+please|would\s+you)\b[\s,:\-]*""",
        RegexOption.IGNORE_CASE,
    )
    private val SENTENCE_BOUNDARY_REGEX = Regex("""[.!?]\s+""")

    fun sanitizeTitle(raw: String, maxChars: Int = 80): String {
        val collapsed = raw
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (collapsed.isEmpty()) return ""
        val unquoted = stripMatchingOuterQuotes(collapsed).trim()
        if (unquoted.isEmpty()) return ""
        return trimToCharBoundary(unquoted, maxChars = maxChars)
    }

    fun isUntitledSessionTitle(
        title: String?,
        sessionId: String? = null,
        storedSessionId: String? = null,
    ): Boolean {
        val trimmed = title?.trim().orEmpty()
        if (trimmed.isEmpty()) return true
        if (trimmed.lowercase() in UNTITLED_SET) return true
        if (!sessionId.isNullOrBlank() && trimmed == sessionId) return true
        if (!storedSessionId.isNullOrBlank() && trimmed == storedSessionId) return true
        return false
    }

    fun generateFallbackTitle(
        userPrompt: String,
        hasAttachments: Boolean = false,
        maxWords: Int = 7,
        maxChars: Int = 48,
    ): String {
        var text = userPrompt.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (text.isEmpty()) {
            return if (hasAttachments) "Image chat" else ""
        }

        // Preserve meaningful first line from a code block only when there is no prose outside it.
        val extractedCodeBodies = mutableListOf<String>()
        text = FENCED_CODE_REGEX.replace(text) { match ->
            val inner = (match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
            if (inner.isNotEmpty()) extractedCodeBodies += inner
            " "
        }.trim()

        if (text.isEmpty() && extractedCodeBodies.isNotEmpty()) {
            val firstCodeLine = extractedCodeBodies.first()
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { line ->
                    line.isNotEmpty() &&
                        !line.startsWith("//") &&
                        !line.startsWith("#!") &&
                        !line.startsWith("/*") &&
                        !line.startsWith("*")
                }
                .orEmpty()
            val cleanedCode = firstCodeLine
                .removePrefix("#")
                .trimEnd('{', ':')
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleanedCode.isNotEmpty()) {
                return formatConciseTitle(cleanedCode, maxWords = maxWords, maxChars = maxChars)
            }
            return "Code snippet"
        }

        // Strip markdown syntax & links
        text = MARKDOWN_LINK_REGEX.replace(text) { it.groupValues[1] }
        val firstUrlHost = BARE_URL_REGEX.find(text)?.value?.let { rawUrl ->
            rawUrl.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('?')
        }
        text = BARE_URL_REGEX.replace(text, " ")
        text = text.replace(Regex("""[>*_~`#]+"""), " ")

        // Skip pure slash commands; strip `/btw` prefix
        val trimmedCmd = text.trim()
        if (trimmedCmd.startsWith("/")) {
            val afterCmd = if (trimmedCmd.startsWith("/btw ", ignoreCase = true)) {
                trimmedCmd.drop(5).trim()
            } else if (' ' !in trimmedCmd) {
                ""
            } else {
                ""
            }
            if (afterCmd.isEmpty()) {
                return if (hasAttachments) "Image chat" else ""
            }
            text = afterCmd
        }

        // Collapse newlines, prefer the first line/sentence when informative
        val firstLine = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        var working = firstLine.replace(Regex("""\s+"""), " ").trim()
        while (true) {
            val next = LEADING_FILLER_REGEX.replace(working, "").trim()
            if (next == working || next.isEmpty()) break
            working = next
        }

        val sentenceSplit = SENTENCE_BOUNDARY_REGEX.split(working, limit = 2)
        if (sentenceSplit.size == 2) {
            val firstSentence = sentenceSplit[0].trim()
            if (firstSentence.split(' ').count { it.isNotBlank() } >= 3) {
                working = firstSentence
            }
        }

        val cleaned = working.trim().trimEnd('.', ',', ';', ':', '!', '?', '-', '–', '—').trim()
        if (cleaned.isNotEmpty()) {
            return formatConciseTitle(cleaned, maxWords = maxWords, maxChars = maxChars)
        }
        if (!firstUrlHost.isNullOrBlank()) {
            return formatConciseTitle(firstUrlHost, maxWords = maxWords, maxChars = maxChars)
        }
        return if (hasAttachments) "Image chat" else ""
    }

    private fun formatConciseTitle(
        raw: String,
        maxWords: Int,
        maxChars: Int,
    ): String {
        val words = raw.split(Regex("""\s+""")).filter { it.isNotBlank() }.take(maxWords)
        if (words.isEmpty()) return ""
        val joined = trimToCharBoundary(words.joinToString(" "), maxChars = maxChars)
            .trimEnd('.', ',', ';', ':', '!', '?', '-', '–', '—')
            .trim()
        if (joined.isEmpty()) return ""
        return joined.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
        }
    }

    private fun stripMatchingOuterQuotes(value: String): String {
        if (value.length < 2) return value
        val first = value.first()
        val last = value.last()
        return if ((first == '"' && last == '"') ||
            (first == '\'' && last == '\'') ||
            (first == '`' && last == '`')
        ) {
            value.substring(1, value.length - 1)
        } else {
            value
        }
    }

    private fun trimToCharBoundary(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val sliced = text.substring(0, maxChars)
        val lastSpace = sliced.lastIndexOf(' ')
        return if (lastSpace >= maxChars / 2) {
            sliced.substring(0, lastSpace).trimEnd()
        } else {
            sliced.trimEnd()
        }
    }
}
