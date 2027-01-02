package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// ── Shared Session, Usage & Transcript Value Models ─────────────────────────────────────────────

@Serializable
data class PlanGauge(
    val id: String = "",
    val label: String = "",
    @SerialName("used_bp") val usedBp: Int = 0,
    @SerialName("resets_at_ms") val resetsAtMs: Long? = null,
)

@Serializable
data class Usage(
    val model: String = "",
    val input: Long = 0L,
    val output: Long = 0L,
    val reasoning: Long = 0L,
    val prompt: Long = 0L,
    val completion: Long = 0L,
    val total: Long = 0L,
    val calls: Int = 0,
    val compressions: Int? = null,
    @SerialName("context_used") val contextUsed: Long? = null,
    @SerialName("context_max") val contextMax: Long? = null,
    @SerialName("context_percent") val contextPercent: Int? = null,
    @SerialName("context_source") val contextSource: String? = null,
    @SerialName("context_estimated") val contextEstimated: Boolean? = null,
    @SerialName("cache_hit_pct") val cacheHitPct: Int? = null,
    @SerialName("cache_read") val cacheRead: Long? = null,
    @SerialName("cache_write") val cacheWrite: Long? = null,
    @SerialName("avg_latency_s") val avgLatencySeconds: Double? = null,
    @SerialName("avg_tps") val avgTokensPerSecond: Double? = null,
    @SerialName("active_subagents") val activeSubagents: Int? = null,
    @SerialName("dev_credits_spent_micros") val devCreditsSpentMicros: Long? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("cost_status") val costStatus: String? = null,
    @SerialName("plan_gauge") val planGauge: PlanGauge? = null,
    @SerialName("cache_warm_until") val cacheWarmUntil: Double? = null,
)

@Serializable
data class ProjectRef(
    val id: String = "",
    val slug: String = "",
    val name: String = "",
    @SerialName("primary_path") val primaryPath: String? = null,
)

@Serializable
data class McpServerStatus(
    val name: String = "",
    val status: String? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    val error: String? = null,
)

@Serializable
data class ToolLabel(
    val kind: String = "tool",
    val app: String = "",
    val action: String = "",
    val emoji: String = "",
    val text: String = "",
    val name: String = "",
    val preview: String = "",
)

@Serializable
data class TranscriptMessage(
    val role: String = "",
    val text: String? = null,
    val content: JsonElement? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val timestamp: Double? = null,
    @SerialName("row_id") val rowId: Long? = null,
    @SerialName("display_kind") val displayKind: String? = null,
    @SerialName("display_metadata") val displayMetadata: JsonElement? = null,
    val name: String? = null,
    val context: String? = null,
    val args: JsonObject? = null,
    val labels: List<ToolLabel>? = null,
    val reasoning: String? = null,
)

@Serializable
data class TodoState(
    val todos: List<JsonObject> = emptyList(),
    val revision: Long = 0L,
)

@Serializable
data class CanonicalSessionRef(
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("session_id") val sessionId: String = "",
)

@Serializable
data class CanonicalClientLabel(
    val name: String = "",
    val version: String? = null,
    val kind: String? = null,
)

@Serializable
data class AdmissionStatus(
    @SerialName("admission_id") val admissionId: String = "",
    val ref: CanonicalSessionRef = CanonicalSessionRef(),
    val sequence: Long = 0L,
    val status: String = "queued",
    val outcome: String? = null,
    @SerialName("authority_epoch") val authorityEpoch: Long = 0L,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
)

@Serializable
data class CanonicalPendingAdmission(
    @SerialName("admission_id") val admissionId: String = "",
    val ref: CanonicalSessionRef = CanonicalSessionRef(),
    val sequence: Long = 0L,
    val status: String = "queued",
    val outcome: String? = null,
    @SerialName("authority_epoch") val authorityEpoch: Long = 0L,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    @SerialName("input_id") val inputId: String = "",
    val text: String = "",
    val controls: List<String>? = null,
    val steering: Boolean? = null,
    val client: CanonicalClientLabel? = null,
    val automation: Boolean? = null,
    @SerialName("display_kind") val displayKind: String? = null,
)

@Serializable
data class CanonicalPendingPrompt(
    val kind: String = "",
    @SerialName("prompt_id") val promptId: String = "",
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    val choices: List<String> = emptyList(),
    val command: String? = null,
    val description: String? = null,
    val edit: JsonObject? = null,
    val question: String? = null,
    val questions: List<ClarifyQuestion>? = null,
    val answers: Map<String, String?>? = null,
    val owner: String? = null,
    @SerialName("multi_select") val multiSelect: Boolean? = null,
    @SerialName("timeout_s") val timeoutSeconds: Int? = null,
    @SerialName("allow_permanent") val allowPermanent: Boolean? = null,
    @SerialName("allow_session") val allowSession: Boolean? = null,
    @SerialName("smart_denied") val smartDenied: Boolean? = null,
    @SerialName("tool_name") val toolName: String? = null,
    val path: String? = null,
    val access: ApprovalAccessLevel? = null,
    val host: String? = null,
    val label: String? = null,
    val risk: String? = null,
) {
    fun resolvedPromptId(): String = promptId.ifBlank { requestId.orEmpty() }

    /**
     * Projects a canonical gateway `approval.request` / `clarify.request` event payload or
     * `session.resume.prompts` entry into the shared [ServerRequestPayload] model rendered by
     * `ServerRequestDeck`, Chats Hub attention triage, and system notifications.
     */
    fun toServerRequestPayload(
        sessionId: String,
        fallbackKind: String? = null,
    ): ServerRequestPayload? {
        val id = resolvedPromptId()
        if (id.isBlank()) return null
        val normalizedKind = kind.trim().lowercase().ifBlank {
            fallbackKind?.trim()?.lowercase().orEmpty()
        }
        return when (normalizedKind) {
            "clarify" -> {
                val resolvedQuestions = if (!questions.isNullOrEmpty()) {
                    questions
                } else {
                    listOf(
                        ClarifyQuestion(
                            qid = id,
                            question = question?.takeIf { it.isNotBlank() } ?: "Additional detail needed",
                            choices = choices.takeIf { it.isNotEmpty() },
                            multiSelect = multiSelect == true,
                        ),
                    )
                }
                ServerRequestPayload.Clarify(
                    params = ClarifyRequestParams(
                        sessionId = sessionId,
                        questions = resolvedQuestions,
                        answers = answers,
                        owner = owner,
                    ),
                )
            }

            "approval", "command", "access", "network", "schedule", "schedule_edit" -> {
                val parsedChoices = choices.mapNotNull { ApprovalChoice.fromWireOrNull(it) }.toSet()
                val orderedChoices = ApprovalChoice.DISPLAY_ORDER.filter { it in parsedChoices }
                val mappedKind = when (normalizedKind) {
                    "access" -> ApprovalKind.ACCESS
                    "network" -> ApprovalKind.NETWORK
                    "schedule" -> ApprovalKind.SCHEDULE
                    "schedule_edit" -> ApprovalKind.SCHEDULE_EDIT
                    else -> ApprovalKind.COMMAND
                }
                val resolvedCommand = command?.takeIf { it.isNotBlank() }
                    ?: summarizeEditApproval(edit)
                    ?: if (mappedKind == ApprovalKind.SCHEDULE || mappedKind == ApprovalKind.SCHEDULE_EDIT) {
                        label?.takeIf { it.isNotBlank() }
                            ?: description?.takeIf { it.isNotBlank() }
                            ?: "Schedule approval"
                    } else {
                        ""
                    }
                val resolvedToolName = toolName?.takeIf { it.isNotBlank() }
                    ?: (edit?.get("tool_name") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                ServerRequestPayload.Approval(
                    params = ApprovalRequestParams(
                        sessionId = sessionId,
                        requestId = id,
                        command = resolvedCommand,
                        description = description.orEmpty(),
                        choices = orderedChoices,
                        allowPermanent = allowPermanent ?: if (orderedChoices.isNotEmpty()) {
                            ApprovalChoice.ALWAYS in orderedChoices
                        } else {
                            null
                        },
                        allowSession = allowSession ?: if (orderedChoices.isNotEmpty()) {
                            ApprovalChoice.SESSION in orderedChoices
                        } else {
                            null
                        },
                        smartDenied = smartDenied,
                        toolName = resolvedToolName,
                        kind = mappedKind,
                        path = path,
                        access = access,
                        host = host,
                        label = label,
                        risk = risk,
                    ),
                )
            }

            else -> null
        }
    }

    private fun summarizeEditApproval(editObj: JsonObject?): String? {
        if (editObj == null || editObj.isEmpty()) return null
        val editPath = (editObj["path"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val editTool = (editObj["tool_name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        return when {
            editTool != null && editPath != null -> "$editTool: $editPath"
            editPath != null -> "Edit $editPath"
            editTool != null -> editTool
            else -> null
        }
    }
}

@Serializable
data class CanonicalSessionHandle(
    val ref: CanonicalSessionRef = CanonicalSessionRef(),
    @SerialName("instance_id") val instanceId: String = "",
    @SerialName("authority_epoch") val authorityEpoch: Long = 0L,
    val revision: Long = 0L,
    @SerialName("execution_generation") val executionGeneration: Long = 0L,
    @SerialName("execution_state") val executionState: String = "idle",
)

@Serializable
data class CanonicalSnapshotInfo(
    @SerialName("desktop_protocol") val desktopProtocol: String = "hermes-gateway-v1",
    val source: String? = null,
    val model: String? = null,
    val provider: String? = null,
    val lazy: Boolean? = null,
    @SerialName("profile_id") val profileId: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    val cwd: String? = null,
    val branch: String? = null,
    val project: ProjectRef? = null,
    @SerialName("terminal_backend") val terminalBackend: String? = null,
    @SerialName("edit_approval_policy") val editApprovalPolicy: String? = null,
    val client: CanonicalClientLabel? = null,
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    @SerialName("reasoning_effort_wire") val reasoningEffortWire: String? = null,
    @SerialName("service_tier") val serviceTier: String? = null,
    val fast: Boolean? = null,
    val title: String? = null,
    val archived: Boolean? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("last_active_at") val lastActiveAt: Double? = null,
    val yolo: Boolean? = null,
    @SerialName("approval_mode") val approvalMode: String? = null,
    @SerialName("api_mode") val apiMode: String? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    @SerialName("context_length") val contextLength: Long? = null,
    val usage: Usage? = null,
    @SerialName("mcp_servers") val mcpServers: List<McpServerStatus>? = null,
    @SerialName("credential_hint") val credentialHint: String? = null,
    @SerialName("config_warning") val configWarning: String? = null,
)

@Serializable
data class CanonicalSnapshot(
    @SerialName("session_id") val sessionId: String,
    @SerialName("stored_session_id") val storedSessionId: String = "",
    val messages: List<TranscriptMessage> = emptyList(),
    @SerialName("messages_omitted") val messagesOmitted: Boolean? = null,
    @SerialName("display_messages") val displayMessages: List<TranscriptMessage>? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    val running: Boolean = false,
    @SerialName("authority_epoch") val authorityEpoch: Long = 0L,
    @SerialName("replay_epoch") val replayEpoch: String = "",
    @SerialName("last_sequence") val lastSequence: Long = 0L,
    @SerialName("subscription_id") val subscriptionId: String = "",
    val revision: Long = 0L,
    @SerialName("execution_generation") val executionGeneration: Long = 0L,
    val pending: List<CanonicalPendingAdmission> = emptyList(),
    @SerialName("queue_held") val queueHeld: Boolean? = null,
    val prompts: List<CanonicalPendingPrompt> = emptyList(),
    val info: CanonicalSnapshotInfo = CanonicalSnapshotInfo(),
    @SerialName("todo_state") val todoState: TodoState? = null,
    @SerialName("open_requests") val openRequests: List<OpenRequestEntry>? = null,
    @SerialName("pending_connection") val pendingConnection: ConnectionRequestPayload? = null,
)

// ── Session List, Create, Resume, Transcript & Mutations (`W2-D2`, `W2-D3`) ─────────────────────

@Serializable
data class CanonicalListParams(
    val profile: String? = null,
    val scope: String? = null,
    val limit: Int? = null,
    val title: String? = null,
    @SerialName("include_hidden") val includeHidden: Boolean? = null,
    val workspace: String? = null,
    val picker: Boolean? = null,
    val query: String? = null,
    val cursor: String? = null,
)

@Serializable
data class CanonicalSessionListRow(
    @SerialName("session_id") val sessionId: String = "",
    val id: String = "",
    val title: String = "",
    val source: String? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    val running: Boolean = false,
    val model: String? = null,
    @SerialName("resolved_id") val resolvedId: String? = null,
    @SerialName("root_title") val rootTitle: String? = null,
    val preview: String? = null,
    @SerialName("last_reply") val lastReply: String? = null,
    val cwd: String? = null,
    @SerialName("git_branch") val gitBranch: String? = null,
    val workspace: String? = null,
    @SerialName("last_active_at") val lastActiveAt: Double? = null,
    val pinned: Boolean? = null,
    val archived: Boolean? = null,
) {
    val effectiveSessionId: String
        get() = sessionId.ifBlank { id }
}

@Serializable
data class CanonicalListResult(
    val sessions: List<CanonicalSessionListRow> = emptyList(),
    val scope: String = "stored",
    @SerialName("next_cursor") val nextCursor: String? = null,
)

@Serializable
data class SessionInfoParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class SessionInfoResult(
    @SerialName("session_id") val sessionId: String = "",
    val archived: Boolean? = null,
    val title: String? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("last_active_at") val lastActiveAt: Double? = null,
)

@Serializable
data class CanonicalCreateParams(
    val profile: String? = null,
    @SerialName("request_id") val requestId: String? = null,
    val source: String = DEFAULT_DRAWING_SOURCE,
    val cwd: String? = null,
    @SerialName("row_cwd") val rowCwd: String? = null,
    @SerialName("project_id") val projectId: String? = null,
    val model: String? = null,
    val provider: String? = null,
    val toolsets: List<String>? = null,
    val reasoning: String? = null,
    @SerialName("max_turns") val maxTurns: Int? = null,
    @SerialName("ignore_rules") val ignoreRules: Boolean? = null,
    val yolo: Boolean? = null,
    @SerialName("safe_mode") val safeMode: Boolean? = null,
    @SerialName("ignore_user_config") val ignoreUserConfig: Boolean? = null,
    val skills: List<String>? = null,
    val checkpoints: Boolean? = null,
    @SerialName("accept_hooks") val acceptHooks: Boolean? = null,
    val title: String? = null,
    val hidden: Boolean? = null,
    @SerialName("follow_profile_config") val followProfileConfig: Boolean? = null,
    @SerialName("service_tier") val serviceTier: String? = null,
    @SerialName("cwd_explicit") val cwdExplicit: Boolean? = null,
    @SerialName("run_budget") val runBudget: Double? = null,
    val verbose: Boolean? = null,
    val client: CanonicalClientIdentity? = null,
) {
    companion object {
        const val DEFAULT_DRAWING_SOURCE: String = "gui"
    }
}

@Serializable
data class CanonicalResumeParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    val title: String? = null,
    val latest: String? = null,
    val workspace: String? = null,
    val source: String? = null,
    @SerialName("defer_history") val deferHistory: Boolean? = null,
    @SerialName("omit_messages") val omitMessages: Boolean? = null,
    val cols: Int? = null,
    @SerialName("display_projection") val displayProjection: Boolean? = null,
)

@Serializable
data class StoredTranscriptParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    @SerialName("subagent_id") val subagentId: String? = null,
    val cursor: String? = null,
    val limit: Int? = null,
    val order: String? = null,
    @SerialName("inline_images") val inlineImages: Boolean? = null,
)

@Serializable
data class StoredTranscriptRow(
    @SerialName("row_kind") val rowKind: String = "message",
    val role: String = "",
    val text: String? = null,
    val content: JsonElement? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val timestamp: Double? = null,
    @SerialName("row_id") val rowId: Long? = null,
    @SerialName("display_kind") val displayKind: String? = null,
    @SerialName("display_metadata") val displayMetadata: JsonElement? = null,
    val name: String? = null,
    val context: String? = null,
    val args: JsonObject? = null,
    val labels: List<ToolLabel>? = null,
    val reasoning: String? = null,
    @SerialName("compacted_messages") val compactedMessages: Int? = null,
    val truncated: Boolean? = null,
)

@Serializable
data class StoredTranscriptResult(
    @SerialName("session_id") val sessionId: String = "",
    val rows: List<StoredTranscriptRow> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    val reset: Boolean = false,
    @SerialName("subagent_id") val subagentId: String? = null,
    val available: Boolean? = null,
    val running: Boolean? = null,
    @SerialName("child_session_id") val childSessionId: String? = null,
)

@Serializable
data class SessionTitleParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    val title: String? = null,
)

@Serializable
data class SessionTitleResult(
    val title: String = "",
    @SerialName("session_key") val sessionKey: String? = null,
    val pending: Boolean? = null,
)

@Serializable
data class SessionArchiveParams(
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("session_key") val sessionKey: String? = null,
    val archived: Boolean? = null,
    val profile: String? = null,
)

@Serializable
data class SessionArchiveResult(
    val archived: Boolean = true,
    @SerialName("session_key") val sessionKey: String = "",
)

@Serializable
data class SessionDeleteParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class SessionDeleteResult(
    val deleted: String = "",
)

@Serializable
data class SessionCloseParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class SessionCloseResult(
    val closed: Boolean = false,
    val messages: List<String> = emptyList(),
)

@Serializable
data class UndoRollbackHint(
    val files: List<String> = emptyList(),
    val text: String = "",
)

@Serializable
data class SessionUndoParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    val intent: String? = null,
)

@Serializable
data class SessionUndoResult(
    val removed: Int = 0,
    @SerialName("undo_hint") val undoHint: UndoRollbackHint? = null,
)

@Serializable
data class SessionDetachParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("subscription_id") val subscriptionId: String,
    @SerialName("end_reason") val endReason: String? = null,
)

@Serializable
data class SessionDetachResult(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("subscription_id") val subscriptionId: String = "",
    val detached: Boolean = false,
)

@Serializable
data class SessionMutateParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("request_id") val requestId: String,
    @SerialName("expected_revision") val expectedRevision: Long,
    val operation: String,
    val payload: JsonObject,
    @SerialName("expected_generation") val expectedGeneration: Long? = null,
    val profile: String? = null,
)

@Serializable
data class SessionMutateResult(
    @SerialName("session_id") val sessionId: String = "",
    val operation: String = "",
    val revision: Long? = null,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    val status: String? = null,
    val model: String? = null,
    val provider: String? = null,
    val effort: String? = null,
    @SerialName("confirm_required") val confirmRequired: Boolean? = null,
    val confirm: String? = null,
    @SerialName("confirm_message") val confirmMessage: String? = null,
    @SerialName("target_model") val targetModel: String? = null,
    @SerialName("target_provider") val targetProvider: String? = null,
    @SerialName("rewound_count") val rewoundCount: Int? = null,
    @SerialName("new_head_id") val newHeadId: Long? = null,
    @SerialName("replacement_message_id") val replacementMessageId: Long? = null,
    @SerialName("branched_session_id") val branchedSessionId: String? = null,
    @SerialName("copied_messages") val copiedMessages: Int? = null,
    @SerialName("target_session_id") val targetSessionId: String? = null,
    @SerialName("previous_target_session_id") val previousTargetSessionId: String? = null,
    @SerialName("message_count") val messageCount: Int? = null,
    val title: String? = null,
    val archived: Boolean? = null,
    val pinned: Boolean? = null,
    @SerialName("deleted_ids") val deletedIds: List<String> = emptyList(),
    val summary: String? = null,
    val warning: String? = null,
    val note: String? = null,
)

@Serializable
data class CanonicalEventsParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    @SerialName("last_sequence") val lastSequence: Long? = null,
    @SerialName("last_seen") val lastSeen: Long? = null,
    @SerialName("replay_epoch") val replayEpoch: String? = null,
)

@Serializable
data class CanonicalEventsResult(
    val events: List<CanonicalReplayEvent> = emptyList(),
    @SerialName("latest_seq") val latestSeq: Long = 0L,
    @SerialName("last_sequence") val lastSequence: Long = 0L,
    val epoch: String = "",
    @SerialName("replay_epoch") val replayEpoch: String = "",
    val truncated: Boolean = false,
    @SerialName("snapshot_required") val snapshotRequired: Boolean = false,
    val count: Int = 0,
    @SerialName("open_requests") val openRequests: List<OpenRequestEntry>? = null,
)

// ── Prompt Submission, Turn Control, Queue Management & Image Attachments (`W2-D6`) ─────────────

@Serializable
data class CanonicalAttachment(
    val path: String,
    val mime: String,
)

@Serializable
data class CanonicalTurnAuthor(
    val id: String? = null,
    val name: String? = null,
    @SerialName("is_bot") val isBot: Boolean? = null,
    val origin: String? = null,
)

@Serializable
data class CanonicalModelOverride(
    val model: String,
    val provider: String? = null,
    val reasoning: String? = null,
)

@Serializable
data class CanonicalSubmitParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    val text: String,
    @SerialName("submission_id") val submissionId: String? = null,
    @SerialName("input_id") val inputId: String? = null,
    val queued: Boolean? = null,
    val attachments: List<CanonicalAttachment>? = null,
    val finite: Boolean? = null,
    val unattended: Boolean? = null,
    @SerialName("hermes_launched") val hermesLaunched: Boolean? = null,
    val surface: String? = null,
    @SerialName("voice_context") val voiceContext: String? = null,
    val interrupted: Boolean? = null,
    @SerialName("voice_turn") val voiceTurn: Boolean? = null,
    @SerialName("display_kind") val displayKind: String? = null,
    @SerialName("title_preview") val titlePreview: String? = null,
    @SerialName("turn_author") val turnAuthor: CanonicalTurnAuthor? = null,
    @SerialName("api_text") val apiText: String? = null,
    @SerialName("model_override") val modelOverride: CanonicalModelOverride? = null,
    @SerialName("clarify_batch") val clarifyBatch: Boolean? = null,
)

@Serializable
data class PromptSubmitResult(
    @SerialName("admission_id") val admissionId: String? = null,
    val ref: CanonicalSessionRef? = null,
    val sequence: Long? = null,
    val status: String? = null,
    val outcome: String? = null,
    @SerialName("authority_epoch") val authorityEpoch: Long? = null,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    @SerialName("user_row_id") val userRowId: Long? = null,
    @SerialName("voice_stopped") val voiceStopped: Boolean? = null,
    val forwarded: Boolean? = null,
)

@Serializable
data class SessionSteerParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("execution_generation") val executionGeneration: Long,
    val text: String,
    val profile: String? = null,
)

@Serializable
data class SessionSteerResult(
    val status: String? = null,
    val text: String? = null,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    @SerialName("authority_epoch") val authorityEpoch: Long? = null,
    val delivered: Boolean? = null,
    @SerialName("voice_stopped") val voiceStopped: Boolean? = null,
)

@Serializable
data class SessionInterruptParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    @SerialName("hold_queue") val holdQueue: Boolean? = null,
    val profile: String? = null,
)

@Serializable
data class PromptSteerQueuedParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("admission_id") val admissionId: String,
    val profile: String? = null,
)

@Serializable
data class PromptReplaceQueuedParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("admission_id") val admissionId: String,
    @SerialName("submission_id") val submissionId: String,
    val text: String,
    val attachments: List<CanonicalAttachment>? = null,
    @SerialName("display_kind") val displayKind: String? = null,
    @SerialName("title_preview") val titlePreview: String? = null,
    val profile: String? = null,
)

@Serializable
data class PromptResumeQueueParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class PromptCancelParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("admission_id") val admissionId: String,
)

@Serializable
data class ImageAttachBytesParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    @SerialName("content_base64") val contentBase64: String? = null,
    val data: String? = null,
    val filename: String? = null,
    val ext: String? = null,
) {
    override fun toString(): String =
        "ImageAttachBytesParams(sessionId=$sessionId, profile=$profile, " +
            "contentBase64=[REDACTED], data=[REDACTED], filename=$filename, ext=$ext)"
}

@Serializable
data class ImageDetachParams(
    @SerialName("session_id") val sessionId: String,
    val path: String,
    val profile: String? = null,
)

@Serializable
data class AttachedImageResult(
    val attached: Boolean = false,
    val path: String? = null,
    val mime: String? = null,
    val name: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("token_estimate") val tokenEstimate: Int? = null,
    val count: Int? = null,
    val remainder: String? = null,
    val text: String? = null,
    val bytes: Long? = null,
    val message: String? = null,
)

@Serializable
data class ImageDetachResult(
    val detached: Boolean = false,
    val count: Int = 0,
)

@Serializable
data class ModelOptionsParams(
    val profile: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("explicit_only") val explicitOnly: Boolean? = null,
    @SerialName("include_unconfigured") val includeUnconfigured: Boolean? = null,
    val refresh: Boolean? = null,
    @SerialName("picker_usage") val pickerUsage: Boolean? = null,
)

@Serializable
data class ProviderUsageWindow(
    val label: String = "",
    @SerialName("used_percent") val usedPercent: Double = 0.0,
    @SerialName("resets_at") val resetsAt: String? = null,
    val scope: String = "account",
)

@Serializable
data class ProviderUsageAccount(
    val id: String = "",
    val label: String = "",
    val windows: List<ProviderUsageWindow> = emptyList(),
    val state: String = "unknown",
    @SerialName("resets_at") val resetsAt: String? = null,
)

@Serializable
data class ProviderUsageShare(
    @SerialName("model_id") val modelId: String = "",
    val percent: Double = 0.0,
)

@Serializable
data class ProviderUsageSummary(
    val windows: List<ProviderUsageWindow> = emptyList(),
    val accounts: List<ProviderUsageAccount>? = null,
    @SerialName("on_demand") val onDemand: Boolean? = null,
    val unavailable: Boolean? = null,
    @SerialName("model_shares") val modelShares: List<ProviderUsageShare>? = null,
    @SerialName("display_mode") val displayMode: String? = null,
    val precision: Int? = null,
    @SerialName("warn_used_percent") val warnUsedPercent: Double? = null,
    @SerialName("danger_used_percent") val dangerUsedPercent: Double? = null,
    @SerialName("show_unavailable") val showUnavailable: Boolean? = null,
    @SerialName("summary_label") val summaryLabel: String? = null,
)

@Serializable
data class ProviderPlanGauge(
    val label: String = "",
    @SerialName("left_fraction") val leftFraction: Double = 0.0,
    val style: String = "",
    @SerialName("resets_at_ms") val resetsAtMs: Long? = null,
    val scope: String = "",
    val title: String = "",
)

@Serializable
data class ProviderPlanUsage(
    val kind: String = "",
    val plan: String? = null,
    val gauges: List<ProviderPlanGauge> = emptyList(),
    @SerialName("subscription_model_ids") val subscriptionModelIds: List<String> = emptyList(),
    @SerialName("featured_model_ids") val featuredModelIds: List<String> = emptyList(),
    @SerialName("paused_reason") val pausedReason: String? = null,
    @SerialName("credits_pay") val creditsPay: Boolean? = null,
)

@Serializable
data class ProviderRateLimit(
    val scope: String = "account",
    @SerialName("resets_at") val resetsAt: String? = null,
    val models: Map<String, String>? = null,
)

@Serializable
data class ModelCapabilities(
    val reasoning: Boolean = true,
    @SerialName("can_disable_reasoning") val canDisableReasoning: Boolean? = null,
    @SerialName("reasoning_efforts") val reasoningEfforts: List<String>? = null,
    val fast: Boolean = false,
    val ultrafast: Boolean = false,
    val daybreak: Boolean = false,
    @SerialName("context_window") val contextWindow: Long? = null,
)

@Serializable
data class ModelOptionProvider(
    val slug: String = "",
    val name: String = "",
    val models: List<String> = emptyList(),
    @SerialName("total_models") val totalModels: Int? = null,
    @SerialName("is_current") val isCurrent: Boolean? = null,
    val authenticated: Boolean? = null,
    @SerialName("auth_type") val authType: String? = null,
    @SerialName("key_env") val keyEnv: String? = null,
    @SerialName("featured_models") val featuredModels: List<String>? = null,
    val capabilities: Map<String, ModelCapabilities> = emptyMap(),
    val warning: String? = null,
    val usage: ProviderUsageSummary? = null,
    @SerialName("plan_usage") val planUsage: ProviderPlanUsage? = null,
    val limit: ProviderRateLimit? = null,
)

@Serializable
data class ModelOptionsResult(
    val providers: List<ModelOptionProvider> = emptyList(),
    val model: String = "",
    val provider: String = "",
)

@Serializable
data class ConfigSetParams(
    val key: String,
    val value: String,
    @SerialName("session_id") val sessionId: String? = null,
    val profile: String? = null,
    val scope: String? = null,
    @SerialName("confirm_expensive_model") val confirmExpensiveModel: Boolean? = null,
)

@Serializable
data class ConfigSetResult(
    val key: String = "",
    val value: JsonElement? = null,
    val warning: String? = null,
    @SerialName("confirm_required") val confirmRequired: Boolean? = null,
    @SerialName("confirm_message") val confirmMessage: String? = null,
    val scope: String? = null,
    val deferred: Boolean? = null,
)
