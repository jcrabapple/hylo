package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Canonical reasoning effort vocabulary and capability filtering for `hermes-gateway-v1`.
 *
 * `""` / `null` means profile default (omits an override pin). `"none"` disables reasoning when
 * permitted. There is NO `"auto"` level in Hermes (`parse_reasoning_effort("auto")` fails with
 * `4002 invalid_params`).
 */
object ReasoningEffortLadder {
    val FULL_LADDER: List<String> = listOf(
        "none",
        "minimal",
        "low",
        "medium",
        "high",
        "xhigh",
        "max",
        "ultra",
    )

    /**
     * Returns the ordered list of selectable reasoning effort tokens for [capabilities], or
     * `null` if the model explicitly does not support reasoning (`reasoning == false`).
     */
    fun availableLevelsFor(capabilities: ModelCapabilities?): List<String>? {
        if (capabilities?.reasoning == false) return null
        val declared = capabilities?.reasoningEfforts
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?: FULL_LADDER
        return if (capabilities?.canDisableReasoning == false) {
            declared.filterNot { it == "none" || it == "false" || it == "disabled" }
        } else {
            declared
        }
    }

    fun normalizeForDisplay(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        return when (cleaned) {
            "", "default", "reset" -> ""
            "false", "disabled" -> "none"
            else -> cleaned
        }
    }

    fun shortLabel(effort: String?): String = when (normalizeForDisplay(effort)) {
        "" -> "Default"
        "none" -> "Off"
        "minimal" -> "Minimal"
        "low" -> "Low"
        "medium" -> "Medium"
        "high" -> "High"
        "xhigh" -> "Extra high"
        "max" -> "Max"
        "ultra" -> "Ultra"
        else -> normalizeForDisplay(effort).replaceFirstChar { it.uppercase() }
    }

    fun badgeLabel(effort: String?, wireEffort: String? = null): String {
        val norm = normalizeForDisplay(effort)
        val wireNorm = normalizeForDisplay(wireEffort)
        val base = shortLabel(norm)
        return if (norm.isNotEmpty() && wireNorm.isNotEmpty() && norm != wireNorm && norm != "none") {
            "$base (${shortLabel(wireNorm)})"
        } else {
            base
        }
    }
}

@Serializable
data class CompleteSlashParams(
    val text: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    val profile: String? = null,
)

@Serializable
data class SlashCompletionItem(
    val text: String = "",
    val display: String = "",
    val meta: String = "",
    val kind: String? = null,
)

@Serializable
data class CompleteSlashResult(
    val items: List<SlashCompletionItem> = emptyList(),
    @SerialName("replace_from") val replaceFrom: Int? = null,
)

@Serializable
data class SlashExecParams(
    @SerialName("session_id") val sessionId: String,
    val command: String,
    val profile: String? = null,
)

@Serializable
data class SlashExecResult(
    val output: String? = null,
    val warning: String? = null,
    val type: String? = null,
    val target: String? = null,
    val message: String? = null,
    val notice: String? = null,
    val display: String? = null,
    val name: String? = null,
    val status: String? = null,
)

@Serializable
data class PromptSideAgentParams(
    @SerialName("session_id") val sessionId: String,
    val text: String,
    val profile: String? = null,
)

@Serializable
data class PromptSideAgentResult(
    @SerialName("task_id") val taskId: String = "",
)

@Serializable
data class SessionContextBreakdownParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class ContextBreakdownCategory(
    val id: String = "",
    val label: String = "",
    val color: String = "",
    val tokens: Long = 0L,
)

@Serializable
data class ContextFileEntry(
    val label: String = "",
    val path: String = "",
    val chars: Long = 0L,
    @SerialName("est_tokens") val estTokens: Long = 0L,
    val loaded: Boolean = false,
    val status: String = "",
)

@Serializable
data class SessionContextBreakdownResult(
    val categories: List<ContextBreakdownCategory> = emptyList(),
    @SerialName("context_max") val contextMax: Long = 0L,
    @SerialName("context_percent") val contextPercent: Int = 0,
    @SerialName("context_used") val contextUsed: Long = 0L,
    @SerialName("estimated_total") val estimatedTotal: Long = 0L,
    @SerialName("context_estimated") val contextEstimated: Boolean = false,
    @SerialName("context_source") val contextSource: String = "",
    val model: String = "",
    @SerialName("context_files") val contextFiles: List<ContextFileEntry> = emptyList(),
)

@Serializable
data class RollbackListParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    @SerialName("undo_since") val undoSince: Double? = null,
    @SerialName("undo_message_id") val undoMessageId: Long? = null,
)

@Serializable
data class RollbackCheckpoint(
    val hash: String = "",
    val timestamp: String = "",
    val message: String = "",
)

@Serializable
data class RollbackListResult(
    val enabled: Boolean = false,
    val checkpoints: List<RollbackCheckpoint> = emptyList(),
    @SerialName("undo_hint") val undoHint: UndoRollbackHint? = null,
)

@Serializable
data class RollbackDiffParams(
    @SerialName("session_id") val sessionId: String,
    val hash: String,
    val profile: String? = null,
)

@Serializable
data class RollbackDiffResult(
    val stat: String = "",
    val diff: String = "",
    val rendered: String? = null,
)

@Serializable
data class RollbackRestoreParams(
    @SerialName("session_id") val sessionId: String,
    val hash: String,
    @SerialName("file_path") val filePath: String? = null,
    val all: Boolean = false,
    val profile: String? = null,
)

@Serializable
data class RollbackRestoreResult(
    val success: Boolean = false,
    @SerialName("restored_to") val restoredTo: String? = null,
    val reason: String? = null,
    val directory: String? = null,
    val file: String? = null,
    @SerialName("restored_files") val restoredFiles: List<String> = emptyList(),
    @SerialName("skipped_user_edits") val skippedUserEdits: List<String> = emptyList(),
    @SerialName("skipped_oversize") val skippedOversize: List<String> = emptyList(),
    @SerialName("failed_deletes") val failedDeletes: List<String> = emptyList(),
    @SerialName("history_removed") val historyRemoved: Int? = null,
    val error: String? = null,
)

@Serializable
data class SessionExportParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    val format: String = "markdown",
    val redact: Boolean = false,
)

@Serializable
data class SessionExportResult(
    val format: String = "markdown",
    val filename: String = "",
    val content: String = "",
)
