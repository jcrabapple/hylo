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

    fun sanitizeForSpeech(rawMarkdown: String): String {
        if (rawMarkdown.isBlank()) return ""
        val hadCodeBlock = FENCED_CODE_REGEX.containsMatchIn(rawMarkdown) ||
            UNCLOSED_FENCE_REGEX.containsMatchIn(rawMarkdown)
        val cleaned = rawMarkdown
            .replace(FENCED_CODE_REGEX, " ")
            .replace(UNCLOSED_FENCE_REGEX, " ")
            .replace(BLOCK_DIRECTIVE_REGEX, " ")
            .replace(MEDIA_LINE_REGEX, " ")
            .replace(TABLE_RULE_REGEX, " ")
            .replace(TABLE_ROW_REGEX, " ")
            .replace(HORIZONTAL_RULE_REGEX, " ")
            .replace(IMAGE_REGEX, "$1")
            .replace(LINK_REGEX, "$1")
            .replace(BARE_URL_REGEX, " ")
            .replace(INLINE_CODE_REGEX, "$1")
            .replace(LATEX_DISPLAY_DOLLAR_REGEX, "$1")
            .replace(LATEX_DISPLAY_BRACKET_REGEX, "$1")
            .replace(LATEX_INLINE_PAREN_REGEX, "$1")
            .replace(LATEX_INLINE_DOLLAR_REGEX, "$1")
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
