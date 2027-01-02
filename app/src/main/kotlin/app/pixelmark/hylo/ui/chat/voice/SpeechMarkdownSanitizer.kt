package app.pixelmark.hylo.ui.chat.voice

/**
 * Converts Markdown assistant replies into clean plain text suitable for Android `TextToSpeech`
 * playback and splits long outputs under TTS engine utterance length limits.
 */
object SpeechMarkdownSanitizer {

    const val DEFAULT_MAX_CHUNK_CHARS: Int = 3_600

    private val FENCED_CODE_REGEX = Regex("```[a-zA-Z0-9_+.-]*[\\s\\S]*?```|~~~[a-zA-Z0-9_+.-]*[\\s\\S]*?~~~")
    private val UNCLOSED_FENCE_REGEX = Regex("```[a-zA-Z0-9_+.-]*[\\s\\S]*$")
    private val BLOCK_DIRECTIVE_REGEX = Regex("(?m)^\\s*::blocks\\{[^}]*\\}\\s*$")
    private val MEDIA_LINE_REGEX = Regex("(?m)^\\s*MEDIA:.*$")
    private val TABLE_ROW_REGEX = Regex("(?m)^\\s*\\|.*\\|\\s*$")
    private val TABLE_RULE_REGEX = Regex("(?m)^\\s*\\|?[\\s:-]+\\|[\\s|:-]*$")
    private val IMAGE_REGEX = Regex("!\\[([^\\]]*)\\]\\([^)]+\\)")
    private val LINK_REGEX = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")
    private val BARE_URL_REGEX = Regex("https?://\\S+")
    private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
    private val LATEX_DISPLAY_DOLLAR_REGEX = Regex("\\$\\$([\\s\\S]*?)\\$\\$")
    private val LATEX_DISPLAY_BRACKET_REGEX = Regex("\\\\\\[([\\s\\S]*?)\\\\\\]")
    private val LATEX_INLINE_PAREN_REGEX = Regex("\\\\\\(([\\s\\S]*?)\\\\\\)")
    private val LATEX_INLINE_DOLLAR_REGEX = Regex("(?<!\\$)\\$(?!\\$)([^\\n\\$]+?)(?<!\\$)\\$(?!\\$)")
    private val HEADING_PREFIX_REGEX = Regex("(?m)^\\s{0,3}#{1,6}\\s+")
    private val BLOCKQUOTE_PREFIX_REGEX = Regex("(?m)^\\s{0,3}>\\s?")
    private val LIST_MARKER_REGEX = Regex("(?m)^\\s*(?:[-*+]|\\d+\\.)\\s+(?:\\[[ xX]\\]\\s+)?")
    private val HORIZONTAL_RULE_REGEX = Regex("(?m)^\\s*(?:[-*_]\\s*){3,}$")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")

    private val LATEX_FRAC_REGEX = Regex("""\\(?:d|t)?frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val LATEX_SQRT_REGEX = Regex("""\\sqrt\{([^{}]+)\}""")
    private val LATEX_CMD_REPLACEMENTS: List<Pair<Regex, String>> = listOf(
        Regex("""\\leq?\b""") to " less than or equal to ",
        Regex("""\\geq?\b""") to " greater than or equal to ",
        Regex("""\\neq\b""") to " not equal to ",
        Regex("""\\approx\b""") to " approximately ",
        Regex("""\\times\b""") to " times ",
        Regex("""\\cdot\b""") to " times ",
        Regex("""\\pm\b""") to " plus or minus ",
        Regex("""\\sum\b""") to " sum ",
        Regex("""\\int\b""") to " integral ",
        Regex("""\\infty\b""") to " infinity ",
        Regex("""\\alpha\b""") to " alpha ",
        Regex("""\\beta\b""") to " beta ",
        Regex("""\\gamma\b""") to " gamma ",
        Regex("""\\delta\b""") to " delta ",
        Regex("""\\Delta\b""") to " Delta ",
        Regex("""\\epsilon\b""") to " epsilon ",
        Regex("""\\theta\b""") to " theta ",
        Regex("""\\lambda\b""") to " lambda ",
        Regex("""\\mu\b""") to " mu ",
        Regex("""\\pi\b""") to " pi ",
        Regex("""\\sigma\b""") to " sigma ",
        Regex("""\\Sigma\b""") to " Sigma ",
        Regex("""\\omega\b""") to " omega ",
        Regex("""\\Omega\b""") to " Omega ",
    )

    internal fun humanizeLatex(expr: String): String {
        var result = expr.trim()
        // Expand nested simple fractions/radicals iteratively with a tight cap.
        repeat(3) {
            val next = result
                .replace(LATEX_FRAC_REGEX) { "${it.groupValues[1].trim()} over ${it.groupValues[2].trim()}" }
                .replace(LATEX_SQRT_REGEX) { "square root of ${it.groupValues[1].trim()}" }
            if (next == result) return@repeat
            result = next
        }
        for ((pattern, spoken) in LATEX_CMD_REPLACEMENTS) {
            result = pattern.replace(result, spoken)
        }
        return result.replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun replaceGfmTablesWithSummaries(markdown: String): String {
        val lines = markdown.lines()
        val out = StringBuilder(markdown.length)
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val nextLine = lines.getOrNull(i + 1)
            val isTableHeader = line.trim().startsWith("|") && line.trim().endsWith("|") &&
                nextLine != null && TABLE_RULE_REGEX.matches(nextLine)
            if (isTableHeader) {
                var j = i + 2
                var dataRowCount = 0
                while (j < lines.size && TABLE_ROW_REGEX.matches(lines[j])) {
                    dataRowCount++
                    j++
                }
                if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                out.append(
                    when (dataRowCount) {
                        0 -> "Table."
                        1 -> "Table with 1 row."
                        else -> "Table with $dataRowCount rows."
                    },
                )
                out.append('\n')
                i = j
            } else {
                out.append(line)
                if (i < lines.lastIndex) out.append('\n')
                i++
            }
        }
        return out.toString()
    }

    fun sanitizeForSpeech(rawMarkdown: String): String {
        if (rawMarkdown.isBlank()) return ""
        val hadCodeBlock = FENCED_CODE_REGEX.containsMatchIn(rawMarkdown) ||
            UNCLOSED_FENCE_REGEX.containsMatchIn(rawMarkdown)
        val withoutFences = rawMarkdown
            .replace(FENCED_CODE_REGEX, " ")
            .replace(UNCLOSED_FENCE_REGEX, " ")
            .replace(BLOCK_DIRECTIVE_REGEX, " ")
            .replace(MEDIA_LINE_REGEX, " ")
        val withTableSummaries = replaceGfmTablesWithSummaries(withoutFences)
        val cleaned = withTableSummaries
            .replace(TABLE_RULE_REGEX, " ")
            .replace(TABLE_ROW_REGEX, " ")
            .replace(HORIZONTAL_RULE_REGEX, " ")
            .replace(IMAGE_REGEX, "$1")
            .replace(LINK_REGEX, "$1")
            .replace(BARE_URL_REGEX, " ")
            .replace(INLINE_CODE_REGEX, "$1")
            .replace(LATEX_DISPLAY_DOLLAR_REGEX) { humanizeLatex(it.groupValues[1]) }
            .replace(LATEX_DISPLAY_BRACKET_REGEX) { humanizeLatex(it.groupValues[1]) }
            .replace(LATEX_INLINE_PAREN_REGEX) { humanizeLatex(it.groupValues[1]) }
            .replace(LATEX_INLINE_DOLLAR_REGEX) { humanizeLatex(it.groupValues[1]) }
            .replace(HEADING_PREFIX_REGEX, "")
            .replace(BLOCKQUOTE_PREFIX_REGEX, "")
            .replace(LIST_MARKER_REGEX, "")
            .replace("**", "")
            .replace("__", "")
            .replace("~~", "")
            .replace("*", "")
            .replace("`", "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (cleaned.isEmpty() && hadCodeBlock) {
            "Code block."
        } else {
            cleaned
        }
    }

    fun chunkForTts(
        spokenText: String,
        maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS,
    ): List<String> {
        val trimmed = spokenText.trim()
        if (trimmed.isEmpty()) return emptyList()
        val limit = maxChunkChars.coerceAtLeast(32)
        if (trimmed.length <= limit) return listOf(trimmed)

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        fun flushCurrent() {
            if (current.isNotEmpty()) {
                chunks += current.toString().trim()
                current.clear()
            }
        }

        val sentences = SENTENCE_SPLIT_REGEX.split(trimmed)
        for (sentence in sentences) {
            val cleanSentence = sentence.trim()
            if (cleanSentence.isEmpty()) continue
            if (cleanSentence.length > limit) {
                flushCurrent()
                var offset = 0
                while (offset < cleanSentence.length) {
                    var end = (offset + limit).coerceAtMost(cleanSentence.length)
                    if (end < cleanSentence.length) {
                        val spaceIdx = cleanSentence.lastIndexOf(' ', end)
                        if (spaceIdx > offset) {
                            end = spaceIdx
                        }
                    }
                    val part = cleanSentence.substring(offset, end).trim()
                    if (part.isNotEmpty()) chunks += part
                    offset = if (end < cleanSentence.length && cleanSentence[end] == ' ') end + 1 else end
                }
            } else if (current.isEmpty()) {
                current.append(cleanSentence)
            } else if (current.length + 1 + cleanSentence.length <= limit) {
                current.append(' ').append(cleanSentence)
            } else {
                flushCurrent()
                current.append(cleanSentence)
            }
        }
        flushCurrent()
        return chunks
    }
}
