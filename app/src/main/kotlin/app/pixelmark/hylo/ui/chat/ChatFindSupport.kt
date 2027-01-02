package app.pixelmark.hylo.ui.chat

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Represents a single case-insensitive occurrence of the active in-chat find query inside a
 * loaded timeline item.
 */
@Immutable
data class ChatFindMatch(
    val itemKey: String,
    val messageId: String?,
    val rowId: Long?,
    val occurrenceIndexInItem: Int = 0,
)

/**
 * Active inline find highlight context provided to user capsules and markdown prose/code blocks.
 */
@Immutable
data class ChatFindHighlightSpec(
    val query: String = "",
    val isActiveMatchItem: Boolean = false,
) {
    val isActive: Boolean
        get() = query.isNotBlank()
}

val LocalChatFindHighlight: ProvidableCompositionLocal<ChatFindHighlightSpec> =
    compositionLocalOf { ChatFindHighlightSpec() }

/**
 * Computes all case-insensitive non-overlapping occurrences of [query] across loaded user messages,
 * assistant reasoning, assistant prose segments, and tool call fields/outputs in chronological
 * order (oldest to newest).
 */
internal fun computeTimelineFindMatches(
    timeline: List<TimelineItem>,
    query: String,
    messageIdsByItemKey: Map<String, String>,
): List<ChatFindMatch> {
    val needle = query.trim()
    if (needle.isEmpty() || timeline.isEmpty()) return emptyList()

    val matches = mutableListOf<ChatFindMatch>()
    for (item in timeline) {
        when (item) {
            is TimelineItem.CompactionDivider -> Unit
            is TimelineItem.UserMessage -> {
                val count = countCaseInsensitiveOccurrences(item.text, needle)
                if (count > 0) {
                    val messageId = messageIdsByItemKey[item.itemKey]
                    for (occ in 0 until count) {
                        matches += ChatFindMatch(
                            itemKey = item.itemKey,
                            messageId = messageId,
                            rowId = item.rowId,
                            occurrenceIndexInItem = occ,
                        )
                    }
                }
            }

            is TimelineItem.AssistantTurn -> {
                var occ = 0
                val messageId = messageIdsByItemKey[item.itemKey]
                fun appendMatches(text: String?, rowId: Long? = null) {
                    if (text.isNullOrBlank()) return
                    val count = countCaseInsensitiveOccurrences(text, needle)
                    for (i in 0 until count) {
                        matches += ChatFindMatch(
                            itemKey = item.itemKey,
                            messageId = messageId,
                            rowId = rowId,
                            occurrenceIndexInItem = occ++,
                        )
                    }
                }

                appendMatches(item.reasoning)
                for (part in item.parts) {
                    when (part) {
                        is AssistantTurnPart.ProseSegment -> appendMatches(part.rawText)
                        is AssistantTurnPart.ToolGroup -> {
                            for (tool in part.tools) {
                                appendMatches(tool.name, rowId = tool.rowId)
                                appendMatches(tool.argSummary, rowId = tool.rowId)
                                appendMatches(tool.inputText, rowId = tool.rowId)
                                appendMatches(tool.effectiveOutput, rowId = tool.rowId)
                                appendMatches(tool.inlineDiff, rowId = tool.rowId)
                            }
                        }
                        is AssistantTurnPart.PluginBoard -> Unit
                    }
                }
            }
        }
    }
    return matches
}

/**
 * Counts non-overlapping case-insensitive occurrences of [needle] in [haystack].
 */
internal fun countCaseInsensitiveOccurrences(haystack: String, needle: String): Int {
    if (needle.isEmpty() || haystack.length < needle.length) return 0
    var count = 0
    var start = 0
    while (start <= haystack.length - needle.length) {
        val found = haystack.indexOf(needle, startIndex = start, ignoreCase = true)
        if (found < 0) break
        count += 1
        start = found + needle.length
    }
    return count
}

/**
 * Keeps the previously focused [ChatFindMatch] anchored when prepending older transcript pages or
 * refreshing the timeline. If there was no previous focus (or the anchored item disappeared),
 * selects either the newest match (when [selectNewestWhenUnanchored] is true) or clamps safely.
 */
internal fun resolveAnchoredFindMatchIndex(
    previousMatches: List<ChatFindMatch>,
    previousActiveIndex: Int,
    newMatches: List<ChatFindMatch>,
    selectNewestWhenUnanchored: Boolean = true,
): Int {
    if (newMatches.isEmpty()) return -1
    val anchored = previousMatches.getOrNull(previousActiveIndex)
    if (anchored != null) {
        val exactKeyIdx = newMatches.indexOfFirst {
            it.itemKey == anchored.itemKey && it.occurrenceIndexInItem == anchored.occurrenceIndexInItem
        }
        if (exactKeyIdx >= 0) return exactKeyIdx

        if (anchored.messageId != null) {
            val messageIdIdx = newMatches.indexOfFirst {
                it.messageId == anchored.messageId && it.occurrenceIndexInItem == anchored.occurrenceIndexInItem
            }
            if (messageIdIdx >= 0) return messageIdIdx
        }

        val sameItemIdx = newMatches.indexOfFirst {
            it.itemKey == anchored.itemKey || (anchored.messageId != null && it.messageId == anchored.messageId)
        }
        if (sameItemIdx >= 0) return sameItemIdx
    }
    return if (selectNewestWhenUnanchored) newMatches.lastIndex else 0
}

/**
 * Overlays [highlightStyle] onto every non-overlapping case-insensitive occurrence of [query] in
 * [annotated], preserving all existing span styles, paragraph styles, and link annotations.
 */
internal fun applyFindHighlights(
    annotated: AnnotatedString,
    query: String,
    highlightStyle: SpanStyle,
): AnnotatedString {
    val needle = query.trim().replace("\u200B", "")
    if (needle.isEmpty() || annotated.text.isEmpty()) return annotated
    val raw = annotated.text
    val hasSoftBreak = '\u200B' in raw
    val searchText: String
    val indexMap: IntArray?
    if (!hasSoftBreak) {
        if (raw.length < needle.length) return annotated
        searchText = raw
        indexMap = null
    } else {
        val normalized = StringBuilder(raw.length)
        val map = IntArray(raw.length)
        var outLen = 0
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch != '\u200B') {
                normalized.append(ch)
                map[outLen++] = i
            }
        }
        if (outLen < needle.length) return annotated
        searchText = normalized.toString()
        indexMap = map
    }

    val firstMatch = searchText.indexOf(needle, startIndex = 0, ignoreCase = true)
    if (firstMatch < 0) return annotated

    return buildAnnotatedString {
        append(annotated)
        var start = firstMatch
        while (start >= 0 && start <= searchText.length - needle.length) {
            val matchEnd = start + needle.length
            val rawStart = indexMap?.get(start) ?: start
            val rawEnd = if (indexMap != null) indexMap[matchEnd - 1] + 1 else matchEnd
            addStyle(highlightStyle, rawStart, rawEnd)
            val nextStart = matchEnd
            start = if (nextStart <= searchText.length - needle.length) {
                searchText.indexOf(needle, startIndex = nextStart, ignoreCase = true)
            } else {
                -1
            }
        }
    }
}

/**
 * Plain-string overload of [applyFindHighlights].
 */
internal fun applyFindHighlights(
    text: String,
    query: String,
    highlightStyle: SpanStyle,
): AnnotatedString {
    val needle = query.trim()
    if (needle.isEmpty() || text.length < needle.length) return AnnotatedString(text)
    return applyFindHighlights(AnnotatedString(text), needle, highlightStyle)
}
