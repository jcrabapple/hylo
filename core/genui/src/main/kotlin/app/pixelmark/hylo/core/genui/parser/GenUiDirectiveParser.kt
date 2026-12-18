package app.pixelmark.hylo.core.genui.parser

import androidx.compose.runtime.Immutable
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.PluginCardPayload

/**
 * Interleaved segment of an assistant message after scanning for standalone `::blocks{id="<8hex>"}`
 * directives (`W2-D7`).
 */
@Immutable
sealed interface MessageSegment {
    @Immutable
    data class Markdown(
        val text: String,
    ) : MessageSegment

    @Immutable
    data class GenUiBoard(
        val blockId: String,
    ) : MessageSegment

    @Immutable
    data class GenUiStreamingPlaceholder(
        val rawFragment: String = "",
    ) : MessageSegment
}

/**
 * Splits assistant prose into interleaved [MessageSegment.Markdown] and [MessageSegment.GenUiBoard]
 * items while isolating trailing streaming incomplete `::blocks{...` lines as
 * [MessageSegment.GenUiStreamingPlaceholder] and stripping malformed/broken tags (`W2-D7`).
 *
 * Respects fenced Markdown code blocks (` ``` ` / `~~~`) so documentation examples mentioning
 * `::blocks{id="..."}` remain verbatim inside code fences.
 */
object GenUiDirectiveParser {
    private val VALID_BLOCK_ID_REGEX = Regex("^[0-9a-f]{8}$")
    private val STANDALONE_BLOCKS_LINE_REGEX =
        Regex("""^\s*::blocks\{\s*id\s*=\s*"([0-9a-fA-F]{8})"\s*\}\s*$""")
    private val EMBEDDED_BLOCKS_TAG_REGEX =
        Regex("""(?:^|\n)\s*::blocks\{\s*id\s*=\s*"([0-9a-fA-F]{8})"\s*\}\s*(?:$|\n)""")
    private val FENCE_OPEN_REGEX = Regex("""^\s*(`{3,}|~{3,})""")

    /** Opening of a board directive; prose without it cannot contain a board tag. */
    const val DIRECTIVE_PREFIX: String = "::blocks{"
    private const val CANONICAL_PREFIX = DIRECTIVE_PREFIX

    fun isValidBlockId(rawId: String?): Boolean {
        if (rawId == null) return false
        return VALID_BLOCK_ID_REGEX.matches(rawId.trim().lowercase())
    }

    fun normalizeBlockId(rawId: String?): String? {
        if (rawId == null) return null
        val cleaned = rawId.trim().removePrefix("#").lowercase()
        return cleaned.takeIf { VALID_BLOCK_ID_REGEX.matches(it) }
    }

    /**
     * Extracts a [MessageSegment.GenUiBoard] from a canonical `plugin.card` event when its
     * directive targets `blocks` (`W2-D7`).
     */
    fun parsePluginCard(event: GatewayEvent.PluginCard): MessageSegment.GenUiBoard? =
        parsePluginCard(event.payload)

    /**
     * Extracts a [MessageSegment.GenUiBoard] from a [PluginCardPayload] (`W2-D7`).
     */
    fun parsePluginCard(payload: PluginCardPayload): MessageSegment.GenUiBoard? {
        val directive = payload.directive
        if (directive != null && directive.name.equals("blocks", ignoreCase = true)) {
            val attrId = normalizeBlockId(directive.attrs["id"])
            if (attrId != null) {
                return MessageSegment.GenUiBoard(blockId = attrId)
            }
        }
        val embeddedMatch = EMBEDDED_BLOCKS_TAG_REGEX.find(payload.text)
        if (embeddedMatch != null) {
            val matchedId = normalizeBlockId(embeddedMatch.groupValues[1])
            if (matchedId != null) {
                return MessageSegment.GenUiBoard(blockId = matchedId)
            }
        }
        if (payload.pluginId.contains("genui", ignoreCase = true)) {
            val fallbackCardId = normalizeBlockId(payload.cardId)
            if (fallbackCardId != null) {
                return MessageSegment.GenUiBoard(blockId = fallbackCardId)
            }
        }
        return null
    }

    /**
     * Parses assistant [text] into clean [MessageSegment]s.
     *
     * - Standalone `^::blocks{id="([0-9a-f]{8})"}$` lines outside fenced code blocks become
     *   [MessageSegment.GenUiBoard].
     * - When [isStreaming] is `true`, an unclosed trailing `::blocks...` prefix line becomes
     *   [MessageSegment.GenUiStreamingPlaceholder] so partial directive markup never flashes.
     * - Malformed or truncated `::blocks{...` lines on a completed message are silently stripped so
     *   broken tags never leak into rendered prose.
     */
    fun parse(
        text: String,
        isStreaming: Boolean = false,
    ): List<MessageSegment> {
        if (text.isEmpty()) return emptyList()
        if (!text.contains(DIRECTIVE_PREFIX)) {
            val maybeStreamingTrailer = isStreaming &&
                text.substringAfterLast('\n').trimStart().startsWith("::")
            if (!maybeStreamingTrailer) {
                return listOf(MessageSegment.Markdown(text))
            }
        }

        val normalized = text.replace("\r\n", "\n")
        val lines = normalized.split('\n')
        val segments = mutableListOf<MessageSegment>()
        val markdownBuffer = mutableListOf<String>()

        var activeFenceMarker: String? = null

        fun flushMarkdown() {
            if (markdownBuffer.isEmpty()) return
            // Trim leading/trailing blank lines adjacent to stripped directives while keeping inner structure.
            var firstNonBlank = 0
            while (firstNonBlank < markdownBuffer.size && markdownBuffer[firstNonBlank].isBlank()) {
                firstNonBlank++
            }
            var lastNonBlank = markdownBuffer.lastIndex
            while (lastNonBlank >= firstNonBlank && markdownBuffer[lastNonBlank].isBlank()) {
                lastNonBlank--
            }
            if (firstNonBlank <= lastNonBlank) {
                val joined = markdownBuffer.subList(firstNonBlank, lastNonBlank + 1).joinToString("\n")
                if (joined.isNotBlank()) {
                    segments += MessageSegment.Markdown(joined)
                }
            }
            markdownBuffer.clear()
        }

        for ((index, line) in lines.withIndex()) {
            val isLastLine = index == lines.lastIndex
            val fenceMatch = FENCE_OPEN_REGEX.find(line)
            if (fenceMatch != null) {
                val marker = fenceMatch.groupValues[1]
                if (activeFenceMarker == null) {
                    activeFenceMarker = marker
                } else if (
                    marker.first() == activeFenceMarker.first() &&
                    marker.length >= activeFenceMarker.length &&
                    line.trim() == marker
                ) {
                    activeFenceMarker = null
                }
                markdownBuffer += line
                continue
            }

            if (activeFenceMarker != null) {
                markdownBuffer += line
                continue
            }

            val completeMatch = STANDALONE_BLOCKS_LINE_REGEX.matchEntire(line)
            if (completeMatch != null) {
                flushMarkdown()
                segments += MessageSegment.GenUiBoard(
                    blockId = completeMatch.groupValues[1].lowercase(),
                )
                continue
            }

            val trimmed = line.trim()
            if (isLastLine && isStreaming && isStreamingBlocksTrailer(trimmed)) {
                flushMarkdown()
                segments += MessageSegment.GenUiStreamingPlaceholder(rawFragment = trimmed)
                continue
            }

            if (isMalformedBlocksDirectiveLine(trimmed)) {
                // Strip broken or invalid ::blocks{...} tags so raw directive fragments never reach the user.
                continue
            }

            markdownBuffer += line
        }

        flushMarkdown()
        return segments
    }

    private fun isStreamingBlocksTrailer(trimmedLine: String): Boolean {
        if (trimmedLine.length < 3) return false
        if (CANONICAL_PREFIX.startsWith(trimmedLine)) {
            // Matches "::b", "::bl", ..., "::blocks{"
            return true
        }
        if (trimmedLine.startsWith(CANONICAL_PREFIX) && !trimmedLine.endsWith("}")) {
            return true
        }
        return false
    }

    private fun isMalformedBlocksDirectiveLine(trimmedLine: String): Boolean {
        if (!trimmedLine.startsWith("::blocks")) return false
        if (trimmedLine == "::blocks") return true
        return trimmedLine.startsWith("::blocks{")
    }
}
