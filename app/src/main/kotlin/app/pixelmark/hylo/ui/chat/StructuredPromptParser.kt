package app.pixelmark.hylo.ui.chat

import androidx.compose.runtime.Immutable

@Immutable
internal sealed interface StructuredPromptEntry {
    @Immutable
    data class Section(val title: String) : StructuredPromptEntry

    @Immutable
    data class KeyValue(
        val key: String,
        val value: String,
        val isMonospace: Boolean = false,
    ) : StructuredPromptEntry

    @Immutable
    data class RouteLine(val text: String) : StructuredPromptEntry

    @Immutable
    data class PlainLine(val text: String) : StructuredPromptEntry
}

@Immutable
internal data class StructuredPromptDocument(
    val entries: List<StructuredPromptEntry>,
)

/**
 * Detects multi-line structured intake prompts (section dividers like `— Interests —`,
 * `Key: Value` pairs, and route/schedule lines like `IAD -> IAH  06:30-08:36`) while leaving
 * ordinary prose messages untouched (`null`).
 */
internal object StructuredPromptParser {
    private val SECTION_REGEX = Regex(
        """^(?:—{1,3}|-{2,4}|={2,4})\s*([^—\-=].*?[^—\-=\s]|[^—\-=\s])\s*(?:—{1,3}|-{2,4}|={2,4})$""",
    )
    private val KEY_VALUE_REGEX = Regex("""^([A-Za-z][A-Za-z0-9 /&_\-]{1,28}):\s+(.+)$""")
    private val URL_PREFIX_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*://""")
    private val ROUTE_REGEX = Regex("""\b[A-Z]{2,4}\s*(?:->|→)\s*[A-Z]{2,4}\b|\b\d{1,2}:\d{2}\s*[-–]\s*\d{1,2}:\d{2}\b""")

    fun parse(rawText: String): StructuredPromptDocument? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 3) return null

        var sectionCount = 0
        var kvCount = 0
        var routeCount = 0
        val entries = ArrayList<StructuredPromptEntry>(lines.size)

        for (line in lines) {
            val sectionMatch = SECTION_REGEX.matchEntire(line)
            if (sectionMatch != null) {
                sectionCount++
                entries += StructuredPromptEntry.Section(title = sectionMatch.groupValues[1].trim())
                continue
            }

            val kvMatch = if (!URL_PREFIX_REGEX.containsMatchIn(line)) {
                KEY_VALUE_REGEX.matchEntire(line)
            } else {
                null
            }
            if (kvMatch != null) {
                val key = kvMatch.groupValues[1].trim()
                val value = kvMatch.groupValues[2].trim()
                if (!key.equals("http", ignoreCase = true) && !key.equals("https", ignoreCase = true)) {
                    kvCount++
                    entries += StructuredPromptEntry.KeyValue(
                        key = key,
                        value = value,
                        isMonospace = ROUTE_REGEX.containsMatchIn(value),
                    )
                    continue
                }
            }

            if (ROUTE_REGEX.containsMatchIn(line)) {
                routeCount++
                entries += StructuredPromptEntry.RouteLine(text = line)
                continue
            }

            entries += StructuredPromptEntry.PlainLine(text = line)
        }

        val isStructured = (sectionCount >= 1 && (kvCount + routeCount) >= 1) ||
            (kvCount >= 2 && (kvCount + routeCount).toFloat() / lines.size >= 0.6f)
        return if (isStructured) StructuredPromptDocument(entries = entries) else null
    }
}
