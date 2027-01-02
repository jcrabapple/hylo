package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.util.Locale

enum class ChatExportFormat(
    val wireFormat: String,
    val extension: String,
    val mimeType: String,
    val displayName: String,
    val subtitle: String,
) {
    MARKDOWN(
        wireFormat = "markdown",
        extension = "md",
        mimeType = "text/markdown",
        displayName = "Markdown (.md)",
        subtitle = "Formatted headings, code blocks, and structure",
    ),
    JSON(
        wireFormat = "json",
        extension = "json",
        mimeType = "application/json",
        displayName = "JSON (.json)",
        subtitle = "Structured session metadata and turns",
    ),
    PLAIN_TEXT(
        wireFormat = "text",
        extension = "txt",
        mimeType = "text/plain",
        displayName = "Plain text (.txt)",
        subtitle = "Clean readable transcript with role prefixes",
    ),
}

enum class ChatExportDelivery {
    SHARE,
    SAVE_TO_DEVICE,
}

@Immutable
data class ExportedTranscriptEvent(
    val format: ChatExportFormat,
    val delivery: ChatExportDelivery = ChatExportDelivery.SHARE,
    val filename: String,
    val mimeType: String = format.mimeType,
    val content: String,
    val nonce: Long = System.nanoTime(),
)

@Immutable
data class ChatExportMetadata(
    val sessionId: String? = null,
    val title: String = "",
    val model: String = "",
    val profileName: String = "",
    val agentDisplayName: String = "",
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
)

@Serializable
data class ExportedTranscriptAttachment(
    val path: String,
    val mime: String,
)

@Serializable
data class ExportedTranscriptToolCall(
    val name: String,
    val args: String? = null,
    val status: String? = null,
    val output: String? = null,
)

@Serializable
data class ExportedTranscriptTurn(
    val role: String,
    val text: String,
    val reasoning: String? = null,
    val attachments: List<ExportedTranscriptAttachment> = emptyList(),
    val tools: List<ExportedTranscriptToolCall> = emptyList(),
    val error: String? = null,
    @SerialName("memory_note") val memoryNote: String? = null,
    @SerialName("compacted_messages") val compactedMessages: Int? = null,
)

@Serializable
data class ExportedTranscriptDocument(
    val format: String = "hylo-transcript-v1",
    @SerialName("session_id") val sessionId: String? = null,
    val title: String,
    val model: String? = null,
    val profile: String? = null,
    val agent: String? = null,
    @SerialName("exported_at_epoch_ms") val exportedAtEpochMs: Long,
    val turns: List<ExportedTranscriptTurn>,
)

object ChatTranscriptExporter {
    private const val FALLBACK_FILENAME_STEM: String = "conversation"
    private const val MAX_FILENAME_STEM_LENGTH: Int = 64
    private const val STALE_EXPORT_AGE_MS: Long = 24L * 60L * 60L * 1000L

    private val prettyJson: Json = Json(HyloJson) {
        prettyPrint = true
        encodeDefaults = true
    }

    fun sanitizeFilename(
        sessionTitle: String?,
        format: ChatExportFormat,
    ): String {
        val raw = sessionTitle?.trim().orEmpty()
        val withoutExt = if (raw.endsWith(".${format.extension}", ignoreCase = true)) {
            raw.dropLast(format.extension.length + 1)
        } else {
            raw
        }
        val ascii = Normalizer.normalize(withoutExt, Normalizer.Form.NFKD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        val stem = ascii
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .replace(Regex("-{2,}"), "-")
            .trim('-', '_', '.')
            .take(MAX_FILENAME_STEM_LENGTH)
            .trimEnd('-', '_', '.')
            .ifBlank { FALLBACK_FILENAME_STEM }
        return "$stem.${format.extension}"
    }

    fun exportFromTimeline(
        timeline: List<TimelineItem>,
        format: ChatExportFormat,
        metadata: ChatExportMetadata = ChatExportMetadata(),
        delivery: ChatExportDelivery = ChatExportDelivery.SHARE,
    ): ExportedTranscriptEvent? {
        val turns = buildTurnsFromTimeline(timeline)
        if (turns.isEmpty()) return null
        return buildEvent(
            turns = turns,
            format = format,
            metadata = metadata,
            delivery = delivery,
        )
    }

    fun exportFromStoredRows(
        rows: List<StoredTranscriptRow>,
        format: ChatExportFormat,
        metadata: ChatExportMetadata = ChatExportMetadata(),
        delivery: ChatExportDelivery = ChatExportDelivery.SHARE,
    ): ExportedTranscriptEvent? {
        if (rows.isEmpty()) return null
        val normalized = normalizeChronologicalOrder(rows)
        val timeline = mapStoredRowsToTimeline(normalized, keyPrefix = "export")
        return exportFromTimeline(
            timeline = timeline,
            format = format,
            metadata = metadata,
            delivery = delivery,
        )
    }

    fun pruneStaleSharedExports(
        context: Context,
        maxAgeMs: Long = STALE_EXPORT_AGE_MS,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cutoff = nowMs - maxAgeMs
        val dir = File(context.cacheDir, CameraCaptureStorage.SHARED_MEDIA_DIR)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            if (child.isFile && child.lastModified() < cutoff) {
                runCatching { child.delete() }
            }
        }
    }

    fun writeExportToShareCache(
        context: Context,
        event: ExportedTranscriptEvent,
        nowMs: Long = System.currentTimeMillis(),
    ): Uri? = runCatching {
        pruneStaleSharedExports(context = context, nowMs = nowMs)
        val dir = CameraCaptureStorage.sharedMediaDir(context)
        val safeLeaf = sanitizeFilename(
            sessionTitle = event.filename.substringAfterLast('/').substringAfterLast('\\'),
            format = event.format,
        )
        val outFile = File(dir, safeLeaf)
        val dirCanonical = dir.canonicalFile.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        val outCanonical = outFile.canonicalFile.path
        require(outCanonical.startsWith(dirCanonical)) { "Export path escaped shared_media dir" }
        outFile.writeText(event.content, Charsets.UTF_8)
        FileProvider.getUriForFile(
            context,
            CameraCaptureStorage.fileProviderAuthority(context),
            outFile,
        )
    }.getOrNull()

    private fun buildTurnsFromTimeline(timeline: List<TimelineItem>): List<ExportedTranscriptTurn> {
        val turns = ArrayList<ExportedTranscriptTurn>(timeline.size)
        for (item in timeline) {
            when (item) {
                is TimelineItem.UserMessage -> {
                    val trimmedText = item.text.trim()
                    val attachments = item.attachments.map { att ->
                        ExportedTranscriptAttachment(path = att.path, mime = att.mime)
                    }
                    if (trimmedText.isNotEmpty() || attachments.isNotEmpty()) {
                        turns += ExportedTranscriptTurn(
                            role = "user",
                            text = trimmedText,
                            attachments = attachments,
                        )
                    }
                }

                is TimelineItem.AssistantTurn -> {
                    val proseParts = mutableListOf<String>()
                    val tools = mutableListOf<ExportedTranscriptToolCall>()
                    for (part in item.parts) {
                        when (part) {
                            is AssistantTurnPart.ProseSegment -> {
                                val trimmed = part.rawText.trim()
                                if (trimmed.isNotEmpty()) proseParts += trimmed
                            }

                            is AssistantTurnPart.ToolGroup -> {
                                for (tool in part.tools) {
                                    tools += ExportedTranscriptToolCall(
                                        name = tool.name,
                                        args = tool.argSummary.trim().takeIf { it.isNotEmpty() },
                                        status = tool.status.name.lowercase(Locale.US),
                                        output = tool.effectiveOutput?.trim()?.takeIf { it.isNotEmpty() },
                                    )
                                }
                            }

                            is AssistantTurnPart.PluginBoard -> {
                                proseParts += "[Living Board: ${part.blockId}]"
                            }
                        }
                    }
                    val text = proseParts.joinToString("\n\n")
                    val reasoning = item.reasoning.trim().takeIf { it.isNotEmpty() }
                    val error = item.turnError?.trim()?.takeIf { it.isNotEmpty() }
                    val memoryNote = item.memoryUpdateNote?.trim()?.takeIf { it.isNotEmpty() }
                    if (
                        text.isNotEmpty() ||
                        reasoning != null ||
                        tools.isNotEmpty() ||
                        error != null ||
                        memoryNote != null
                    ) {
                        turns += ExportedTranscriptTurn(
                            role = "assistant",
                            text = text,
                            reasoning = reasoning,
                            tools = tools,
                            error = error,
                            memoryNote = memoryNote,
                        )
                    }
                }

                is TimelineItem.CompactionDivider -> {
                    val summary = item.compactedMessages?.let { count ->
                        "Earlier context compacted ($count messages)"
                    } ?: "Earlier context compacted"
                    turns += ExportedTranscriptTurn(
                        role = "system",
                        text = summary,
                        compactedMessages = item.compactedMessages,
                    )
                }
            }
        }
        return turns
    }

    private fun buildEvent(
        turns: List<ExportedTranscriptTurn>,
        format: ChatExportFormat,
        metadata: ChatExportMetadata,
        delivery: ChatExportDelivery,
    ): ExportedTranscriptEvent {
        val resolvedTitle = metadata.title.trim().ifBlank { "Conversation" }
        val filename = sanitizeFilename(metadata.title, format)
        val content = when (format) {
            ChatExportFormat.MARKDOWN -> renderMarkdown(resolvedTitle, metadata, turns)
            ChatExportFormat.JSON -> renderJson(resolvedTitle, metadata, turns)
            ChatExportFormat.PLAIN_TEXT -> renderPlainText(resolvedTitle, metadata, turns)
        }
        return ExportedTranscriptEvent(
            format = format,
            delivery = delivery,
            filename = filename,
            mimeType = format.mimeType,
            content = content,
        )
    }

    private fun renderMarkdown(
        title: String,
        metadata: ChatExportMetadata,
        turns: List<ExportedTranscriptTurn>,
    ): String = buildString {
        append("# ").append(title).append("\n")
        val metaParts = buildList {
            metadata.agentDisplayName.trim().takeIf { it.isNotEmpty() }?.let { add("Agent: $it") }
            metadata.model.trim().takeIf { it.isNotEmpty() }?.let { add("Model: $it") }
            metadata.profileName.trim().takeIf { it.isNotEmpty() }?.let { add("Profile: $it") }
        }
        if (metaParts.isNotEmpty()) {
            append("\n_").append(metaParts.joinToString(" · ")).append("_\n")
        }
        for (turn in turns) {
            append("\n## ").append(displayRole(turn.role)).append("\n\n")
            if (!turn.reasoning.isNullOrBlank()) {
                append("<details>\n<summary>Reasoning</summary>\n\n")
                append(turn.reasoning).append("\n\n</details>\n\n")
            }
            if (turn.text.isNotEmpty()) {
                append(turn.text).append("\n")
            }
            if (turn.attachments.isNotEmpty()) {
                if (turn.text.isNotEmpty()) append("\n")
                for (att in turn.attachments) {
                    append("- Attachment: `").append(att.path).append("` (`").append(att.mime).append("`)\n")
                }
            }
            if (turn.tools.isNotEmpty()) {
                if (turn.text.isNotEmpty() || turn.attachments.isNotEmpty()) append("\n")
                for (tool in turn.tools) {
                    append("- Tool `").append(tool.name).append("`")
                    if (!tool.args.isNullOrBlank()) {
                        append(": ").append(tool.args)
                    }
                    append("\n")
                }
            }
            if (!turn.memoryNote.isNullOrBlank()) {
                append("\n_").append(turn.memoryNote).append("_\n")
            }
            if (!turn.error.isNullOrBlank()) {
                append("\n> Error: ").append(turn.error).append("\n")
            }
        }
    }

    private fun renderJson(
        title: String,
        metadata: ChatExportMetadata,
        turns: List<ExportedTranscriptTurn>,
    ): String {
        val document = ExportedTranscriptDocument(
            sessionId = metadata.sessionId?.takeIf { it.isNotBlank() },
            title = title,
            model = metadata.model.trim().takeIf { it.isNotEmpty() },
            profile = metadata.profileName.trim().takeIf { it.isNotEmpty() },
            agent = metadata.agentDisplayName.trim().takeIf { it.isNotEmpty() },
            exportedAtEpochMs = metadata.exportedAtEpochMs,
            turns = turns,
        )
        return prettyJson.encodeToString(ExportedTranscriptDocument.serializer(), document)
    }

    private fun renderPlainText(
        title: String,
        metadata: ChatExportMetadata,
        turns: List<ExportedTranscriptTurn>,
    ): String = buildString {
        append(title).append("\n")
        val metaParts = buildList {
            metadata.agentDisplayName.trim().takeIf { it.isNotEmpty() }?.let { add("Agent: $it") }
            metadata.model.trim().takeIf { it.isNotEmpty() }?.let { add("Model: $it") }
            metadata.profileName.trim().takeIf { it.isNotEmpty() }?.let { add("Profile: $it") }
        }
        if (metaParts.isNotEmpty()) {
            append(metaParts.joinToString(" | ")).append("\n")
        }
        for (turn in turns) {
            append("\n").append(displayRole(turn.role)).append(":\n")
            if (!turn.reasoning.isNullOrBlank()) {
                append("[Reasoning] ").append(turn.reasoning).append("\n")
            }
            if (turn.text.isNotEmpty()) {
                append(turn.text).append("\n")
            }
            for (att in turn.attachments) {
                append("[Attachment] ").append(att.path).append(" (").append(att.mime).append(")\n")
            }
            for (tool in turn.tools) {
                append("[Tool: ").append(tool.name).append("]")
                if (!tool.args.isNullOrBlank()) {
                    append(" ").append(tool.args)
                }
                append("\n")
            }
            if (!turn.memoryNote.isNullOrBlank()) {
                append("[Memory] ").append(turn.memoryNote).append("\n")
            }
            if (!turn.error.isNullOrBlank()) {
                append("[Error] ").append(turn.error).append("\n")
            }
        }
    }

    private fun displayRole(role: String): String = when (role.lowercase(Locale.US)) {
        "user" -> "User"
        "assistant" -> "Assistant"
        "system" -> "System"
        else -> role.replaceFirstChar { it.titlecase(Locale.US) }
    }
}
