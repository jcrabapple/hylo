package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class SkinPayload(
    val name: String = "",
    val description: String = "",
    val colors: Map<String, String> = emptyMap(),
    @SerialName("light_colors") val lightColors: Map<String, String> = emptyMap(),
    @SerialName("dark_colors") val darkColors: Map<String, String> = emptyMap(),
    val branding: Map<String, String> = emptyMap(),
    @SerialName("banner_logo") val bannerLogo: String = "",
    @SerialName("banner_hero") val bannerHero: String = "",
    @SerialName("tool_prefix") val toolPrefix: String = "",
    @SerialName("help_header") val helpHeader: String = "",
    val profile: String? = null,
)

@Serializable
data class GatewayReadyPayload(
    val skin: SkinPayload = SkinPayload(),
    @SerialName("change_events") val changeEvents: Boolean = false,
    @SerialName("replay_epoch") val replayEpoch: String = "",
    val heartbeat: Boolean? = null,
    @SerialName("session_authority") val sessionAuthority: Boolean? = null,
    @SerialName("skin_etag") val skinEtag: String = "",
    @SerialName("skin_profile") val skinProfile: String? = null,
    @SerialName("profile_skins") val profileSkins: Map<String, SkinPayload>? = null,
    @SerialName("resumed_handshake") val resumedHandshake: Boolean? = null,
)

@Serializable
data class MessageStartPayload(
    @SerialName("display_kind") val displayKind: String? = null,
    @SerialName("display_text") val displayText: String? = null,
    @SerialName("notification_category") val notificationCategory: String? = null,
    val text: String? = null,
    @SerialName("turn_id") val turnId: String? = null,
)

@Serializable
data class StreamDeltaPayload(
    val text: String = "",
    val rendered: String? = null,
    val verbose: Boolean? = null,
)

@Serializable
data class MessageDeltaPayload(
    val text: String? = null,
    val rendered: String? = null,
    val verbose: Boolean? = null,
    @SerialName("turn_id") val turnId: String? = null,
    val segment: Int? = null,
    val offset: Int? = null,
)

@Serializable
data class MessageInterimPayload(
    val text: String = "",
    @SerialName("already_streamed") val alreadyStreamed: Boolean = false,
    @SerialName("turn_id") val turnId: String? = null,
    val segment: Int? = null,
)

@Serializable
data class ToolGeneratingPayload(
    val name: String = "",
)

@Serializable
data class ToolStartPayload(
    @SerialName("tool_id") val toolId: String = "",
    val name: String = "",
    val context: String? = null,
    val args: JsonObject? = null,
    @SerialName("args_text") val argsText: String? = null,
    val preview: String? = null,
    val labels: List<ToolLabel>? = null,
)

@Serializable
data class ToolProgressPayload(
    @SerialName("tool_id") val toolId: String = "",
    val name: String = "",
    val progress: Double = 0.0,
    val total: Double? = null,
    val percent: Int? = null,
    val message: String? = null,
)

@Serializable
data class ToolCompletePayload(
    @SerialName("tool_id") val toolId: String = "",
    val name: String = "",
    val args: JsonObject? = null,
    @SerialName("duration_s") val durationSeconds: Double? = null,
    val result: JsonElement? = null,
    val summary: String? = null,
    @SerialName("result_text") val resultText: String? = null,
    @SerialName("inline_diff") val inlineDiff: String? = null,
    val todos: List<JsonElement>? = null,
    val revision: Long? = null,
    val labels: List<ToolLabel>? = null,
    @SerialName("image_path") val imagePath: String? = null,
)

@Serializable
data class UsageLimitSuggestion(
    val model: String = "",
    val label: String = "",
    val note: String = "",
    val provider: String = "nous",
)

@Serializable
data class UsageLimitCredits(
    val action: String = "",
)

@Serializable
data class UsageLimit(
    @SerialName("gauge_id") val gaugeId: String = "",
    val scope: String = "",
    @SerialName("limit_name") val limitName: String = "",
    @SerialName("resets_at_ms") val resetsAtMs: Long? = null,
    val message: String = "",
    val suggestions: List<UsageLimitSuggestion> = emptyList(),
    val credits: UsageLimitCredits? = null,
    @SerialName("current_model") val currentModel: String = "",
)

@Serializable
data class ErrorSurface(
    val layer: String = "",
    val code: String = "",
    val retryable: Boolean = false,
    val provider: String? = null,
    val model: String? = null,
    @SerialName("resets_at") val resetsAt: Double? = null,
    @SerialName("billing_url") val billingUrl: String? = null,
    @SerialName("org_id") val orgId: String? = null,
    @SerialName("usage_limit") val usageLimit: UsageLimit? = null,
)

@Serializable
data class BillingBlock(
    val provider: String = "",
    @SerialName("provider_label") val providerLabel: String = "",
    val model: String = "",
    @SerialName("billing_url") val billingUrl: String? = null,
    @SerialName("is_nous") val isNous: Boolean = false,
    val message: String = "",
    val unverified: Boolean? = null,
)

@Serializable
data class PersistedTurn(
    @SerialName("row_ids") val rowIds: List<Long> = emptyList(),
    val complete: Boolean = false,
    @SerialName("user_row_id") val userRowId: Long? = null,
    @SerialName("final_assistant_row_id") val finalAssistantRowId: Long? = null,
    @SerialName("user_row_ids") val userRowIds: List<Long>? = null,
    @SerialName("submission_id") val submissionId: String? = null,
)

@Serializable
data class MessageCompletePayload(
    @SerialName("text") val rawText: JsonElement? = null,
    val usage: Usage? = null,
    val status: String? = null,
    val reasoning: String? = null,
    val warning: String? = null,
    @SerialName("response_previewed") val responsePreviewed: Boolean? = null,
    @SerialName("response_reused") val responseReused: Boolean? = null,
    @SerialName("response_transformed") val responseTransformed: Boolean? = null,
    val billing: BillingBlock? = null,
    @SerialName("failure_reason") val failureReason: String? = null,
    val rendered: String? = null,
    val error: String? = null,
    val recoverable: Boolean? = null,
    @SerialName("error_surface") val errorSurface: ErrorSurface? = null,
    val partial: Boolean? = null,
    @SerialName("persisted_turn") val persistedTurn: PersistedTurn? = null,
    val paused: Boolean? = null,
) {
    val text: String
        get() = when (val element = rawText) {
            null, is JsonNull -> ""
            is JsonPrimitive -> element.content
            else -> element.toString()
        }

    constructor(
        text: String,
        usage: Usage? = null,
        status: String? = null,
        reasoning: String? = null,
        responseReused: Boolean? = null,
        error: String? = null,
        persistedTurn: PersistedTurn? = null,
    ) : this(
        rawText = JsonPrimitive(text),
        usage = usage,
        status = status,
        reasoning = reasoning,
        responseReused = responseReused,
        error = error,
        persistedTurn = persistedTurn,
    )
}

@Serializable
data class SessionTitlePayload(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("stored_session_id") val storedSessionId: String = "",
    @SerialName("session_key") val sessionKey: String = "",
    val profile: String? = null,
    val title: String = "",
) {
    fun candidateSessionIds(): Set<String> = buildSet {
        if (sessionId.isNotBlank()) add(sessionId)
        if (storedSessionId.isNotBlank()) add(storedSessionId)
        if (sessionKey.isNotBlank()) {
            add(sessionKey)
            val tail = sessionKey.substringAfterLast(':', "")
            if (tail.isNotBlank()) add(tail)
        }
    }
}

@Serializable
data class SessionUsagePayload(
    val usage: Usage? = null,
    @SerialName("input_tokens") val inputTokens: Long? = null,
    @SerialName("output_tokens") val outputTokens: Long? = null,
    @SerialName("cache_read_tokens") val cacheReadTokens: Long? = null,
    @SerialName("cache_write_tokens") val cacheWriteTokens: Long? = null,
    @SerialName("prompt_tokens") val promptTokens: Long? = null,
    @SerialName("completion_tokens") val completionTokens: Long? = null,
    @SerialName("total_tokens") val totalTokens: Long? = null,
    @SerialName("reasoning_tokens") val reasoningTokens: Long? = null,
    @SerialName("api_calls") val apiCalls: Int? = null,
    @SerialName("last_prompt_tokens") val lastPromptTokens: Long? = null,
    @SerialName("context_tokens") val contextTokens: Long? = null,
    @SerialName("context_length") val contextLength: Long? = null,
    @SerialName("config_context_length") val configContextLength: Long? = null,
    @SerialName("context_source") val contextSource: String? = null,
    @SerialName("compression_count") val compressionCount: Int? = null,
    @SerialName("avg_latency_s") val avgLatencySeconds: Double? = null,
    @SerialName("tokens_per_s") val tokensPerSecond: Double? = null,
    @SerialName("last_turn_tokens") val lastTurnTokens: Long? = null,
    @SerialName("active_subagents") val activeSubagents: Int? = null,
    val model: String? = null,
    val provider: String? = null,
    @SerialName("fallback_model") val fallbackModel: String? = null,
    @SerialName("plan_gauge") val planGauge: PlanGauge? = null,
    @SerialName("prompt_cache_warm_until") val promptCacheWarmUntil: Double? = null,
)

@Serializable
data class StatusUpdatePayload(
    val kind: String = "",
    val text: String = "",
)

@Serializable
data class PluginCardDirectivePayload(
    val name: String = "",
    val attrs: Map<String, String> = emptyMap(),
)

@Serializable
data class PluginCardPayload(
    @SerialName("plugin_id") val pluginId: String = "",
    @SerialName("card_id") val cardId: String = "",
    val text: String = "",
    val directive: PluginCardDirectivePayload? = null,
)

@Serializable
data class RequestCancelPayload(
    val id: String = "",
    val method: String = "",
    val reason: String = "",
)

@Serializable
data class CanonicalPromptSettledPayload(
    @SerialName("prompt_id") val promptId: String = "",
    @SerialName("execution_generation") val executionGeneration: Long? = null,
)

@Serializable
data class ProfileSessionsChangePayload(
    val profile: String = "",
    val seq: Long = 0L,
    @SerialName("session_ids") val sessionIds: List<String>? = null,
    @SerialName("deleted_ids") val deletedIds: List<String>? = null,
    @SerialName("full_refresh") val fullRefresh: Boolean = false,
    @SerialName("tree_changed") val treeChanged: Boolean = false,
)

@Serializable
data class SessionsChangedPayload(
    val profiles: List<String>? = null,
    val changes: List<ProfileSessionsChangePayload>? = null,
    @SerialName("full_refresh") val fullRefresh: Boolean? = null,
    @SerialName("broadcast_id") val broadcastId: String? = null,
)

@Serializable
data class GroupsChangedPayload(
    @SerialName("room_ids") val roomIds: List<String>? = null,
    @SerialName("broadcast_id") val broadcastId: String? = null,
)

@Serializable
data class CronChangedPayload(
    val profiles: List<String>? = null,
    @SerialName("broadcast_id") val broadcastId: String? = null,
    val profile: String? = null,
    @SerialName("job_id") val jobId: String? = null,
    @SerialName("job_name") val jobName: String? = null,
    @SerialName("run_session_id") val runSessionId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("execution_id") val executionId: String? = null,
    val status: String? = null,
    val action: String? = null,
    val preview: String? = null,
    val error: String? = null,
    val deliver: String? = null,
)

@Serializable
data class TriggersChangedPayload(
    val profiles: List<String>? = null,
    @SerialName("broadcast_id") val broadcastId: String? = null,
    val profile: String? = null,
    @SerialName("trigger_id") val triggerId: String? = null,
    @SerialName("trigger_name") val triggerName: String? = null,
    @SerialName("run_session_id") val runSessionId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("delivery_id") val deliveryId: String? = null,
    val status: String? = null,
    val action: String? = null,
    val preview: String? = null,
    val error: String? = null,
    val deliver: String? = null,
)

@Serializable
data class SubagentEventPayload(
    val goal: String = "",
    @SerialName("task_count") val taskCount: Int = 0,
    @SerialName("task_index") val taskIndex: Int = 0,
    @SerialName("subagent_id") val subagentId: String? = null,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("child_session_id") val childSessionId: String? = null,
    @SerialName("delegation_id") val delegationId: String? = null,
    val depth: Int? = null,
    val model: String? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    @SerialName("tool_name") val toolName: String? = null,
    val text: String? = null,
    val status: String? = null,
    val summary: String? = null,
)

@Serializable
data class AgentTerminalOutputPayload(
    @SerialName("process_id") val processId: String = "",
    val chunk: String = "",
)

@Serializable
data class TerminalClosePayload(
    @SerialName("process_id") val processId: String = "",
)

@Serializable
data class SideAgentCompletePayload(
    @SerialName("task_id") val taskId: String = "",
    val question: String? = null,
    val text: String = "",
)

@Serializable
data class ErrorPayload(
    val message: String = "",
    val code: String? = null,
    @SerialName("error_surface") val errorSurface: ErrorSurface? = null,
)

@Serializable
data class NoticePayload(
    val message: String = "",
)

/**
 * Typed envelope carrying canonical sequence and turn-authority metadata alongside a decoded [GatewayEvent] (`W2-D4`).
 */
data class GatewayEventEnvelope(
    val event: GatewayEvent,
    val sessionId: String? = null,
    val seq: Long? = null,
    val replayEpoch: String? = null,
    val authorityEpoch: Long? = null,
    val executionGeneration: Long? = null,
    val admissionId: String? = null,
    val isReplay: Boolean = false,
)

sealed interface GatewayEvent {
    val eventName: String

    data class GatewayReady(
        val payload: GatewayReadyPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_GATEWAY_READY
    }

    data class SkinChanged(
        val payload: SkinPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_SKIN_CHANGED
    }

    data class MessageStart(
        val payload: MessageStartPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_MESSAGE_START
    }

    data class MessageDelta(
        val payload: MessageDeltaPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_MESSAGE_DELTA
    }

    data class MessageInterim(
        val payload: MessageInterimPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_MESSAGE_INTERIM
    }

    data class ReasoningDelta(
        val payload: StreamDeltaPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_REASONING_DELTA
    }

    data class ReasoningAvailable(
        val payload: StreamDeltaPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_REASONING_AVAILABLE
    }

    data class ThinkingDelta(
        val payload: StreamDeltaPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_THINKING_DELTA
    }

    data class ToolGenerating(
        val payload: ToolGeneratingPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_TOOL_GENERATING
    }

    data class ToolStart(
        val payload: ToolStartPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_TOOL_START
    }

    data class ToolProgress(
        val payload: ToolProgressPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_TOOL_PROGRESS
    }

    data class ToolComplete(
        val payload: ToolCompletePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_TOOL_COMPLETE
    }

    data class MessageComplete(
        val payload: MessageCompletePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_MESSAGE_COMPLETE
    }

    data class SessionTitle(
        val payload: SessionTitlePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_SESSION_TITLE
    }

    data class SessionUsage(
        val payload: SessionUsagePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_SESSION_USAGE
    }

    data class StatusUpdate(
        val payload: StatusUpdatePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_STATUS_UPDATE
    }

    data class PluginCard(
        val payload: PluginCardPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_PLUGIN_CARD
    }

    data class RequestCancel(
        val payload: RequestCancelPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_REQUEST_CANCEL
    }

    data class ApprovalRequest(
        val payload: CanonicalPendingPrompt,
    ) : GatewayEvent {
        override val eventName: String = EVENT_APPROVAL_REQUEST
    }

    data class ApprovalSettled(
        val payload: CanonicalPromptSettledPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_APPROVAL_SETTLED
    }

    data class ClarifyRequest(
        val payload: CanonicalPendingPrompt,
    ) : GatewayEvent {
        override val eventName: String = EVENT_CLARIFY_REQUEST
    }

    data class ClarifySettled(
        val payload: CanonicalPromptSettledPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_CLARIFY_SETTLED
    }

    data class ConnectionRequest(
        val payload: ConnectionRequestPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_CONNECTION_REQUEST
    }

    data class ConnectionUpdate(
        val payload: ConnectionUpdatePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_CONNECTION_UPDATE
    }

    data class SessionsChanged(
        val payload: SessionsChangedPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_SESSIONS_CHANGED
    }

    data class GroupsChanged(
        val payload: GroupsChangedPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_GROUPS_CHANGED
    }

    data class CronChanged(
        val payload: CronChangedPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_CRON_CHANGED
    }

    data class TriggersChanged(
        val payload: TriggersChangedPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_TRIGGERS_CHANGED
    }

    data class SubagentActivity(
        val kind: String,
        val payload: SubagentEventPayload,
    ) : GatewayEvent {
        override val eventName: String
            get() = kind
    }

    data class AgentTerminalOutput(
        val payload: AgentTerminalOutputPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_AGENT_TERMINAL_OUTPUT
    }

    data class TerminalClose(
        val payload: TerminalClosePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_TERMINAL_CLOSE
    }

    data class BtwComplete(
        val payload: SideAgentCompletePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_BTW_COMPLETE
    }

    data class BackgroundComplete(
        val payload: SideAgentCompletePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_BACKGROUND_COMPLETE
    }

    data class Error(
        val payload: ErrorPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_ERROR
    }

    data class Notice(
        val payload: NoticePayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_NOTICE
    }

    data class Unknown(
        val name: String,
        val rawPayload: JsonElement,
        val decodeError: String? = null,
    ) : GatewayEvent {
        override val eventName: String
            get() = name
    }

    companion object {
        const val EVENT_GATEWAY_READY: String = "gateway.ready"
        const val EVENT_SKIN_CHANGED: String = "skin.changed"
        const val EVENT_MESSAGE_START: String = "message.start"
        const val EVENT_MESSAGE_DELTA: String = "message.delta"
        const val EVENT_MESSAGE_INTERIM: String = "message.interim"
        const val EVENT_REASONING_DELTA: String = "reasoning.delta"
        const val EVENT_REASONING_AVAILABLE: String = "reasoning.available"
        const val EVENT_THINKING_DELTA: String = "thinking.delta"
        const val EVENT_TOOL_GENERATING: String = "tool.generating"
        const val EVENT_TOOL_START: String = "tool.start"
        const val EVENT_TOOL_PROGRESS: String = "tool.progress"
        const val EVENT_TOOL_COMPLETE: String = "tool.complete"
        const val EVENT_MESSAGE_COMPLETE: String = "message.complete"
        const val EVENT_SESSION_TITLE: String = "session.title"
        const val EVENT_SESSION_USAGE: String = "session.usage"
        const val EVENT_STATUS_UPDATE: String = "status.update"
        const val EVENT_PLUGIN_CARD: String = "plugin.card"
        const val EVENT_REQUEST_CANCEL: String = "request.cancel"
        const val EVENT_APPROVAL_REQUEST: String = "approval.request"
        const val EVENT_APPROVAL_SETTLED: String = "approval.settled"
        const val EVENT_CLARIFY_REQUEST: String = "clarify.request"
        const val EVENT_CLARIFY_SETTLED: String = "clarify.settled"
        const val EVENT_CONNECTION_REQUEST: String = "connection.request"
        const val EVENT_CONNECTION_UPDATE: String = "connection.update"
        const val EVENT_SESSIONS_CHANGED: String = "sessions.changed"
        const val EVENT_GROUPS_CHANGED: String = "groups.changed"
        const val EVENT_CRON_CHANGED: String = "cron.changed"
        const val EVENT_TRIGGERS_CHANGED: String = "triggers.changed"
        const val EVENT_SUBAGENT_SPAWN_REQUESTED: String = "subagent.spawn_requested"
        const val EVENT_SUBAGENT_START: String = "subagent.start"
        const val EVENT_SUBAGENT_PROGRESS: String = "subagent.progress"
        const val EVENT_SUBAGENT_THINKING: String = "subagent.thinking"
        const val EVENT_SUBAGENT_TOOL: String = "subagent.tool"
        const val EVENT_SUBAGENT_COMPLETE: String = "subagent.complete"
        const val EVENT_AGENT_TERMINAL_OUTPUT: String = "agent.terminal.output"
        const val EVENT_TERMINAL_CLOSE: String = "terminal.close"
        const val EVENT_BTW_COMPLETE: String = "btw.complete"
        const val EVENT_BACKGROUND_COMPLETE: String = "background.complete"
        const val EVENT_ERROR: String = "error"
        const val EVENT_NOTICE: String = "notice"
    }
}

fun decodeGatewayEvent(
    eventName: String,
    payloadElement: JsonElement,
    json: Json = HyloJson,
): GatewayEvent {
    val effectivePayload = if (payloadElement is JsonNull) JsonObject(emptyMap()) else payloadElement
    return runCatching {
        when (eventName) {
            GatewayEvent.EVENT_GATEWAY_READY -> GatewayEvent.GatewayReady(
                payload = json.decodeFromJsonElement(GatewayReadyPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_SKIN_CHANGED -> GatewayEvent.SkinChanged(
                payload = json.decodeFromJsonElement(SkinPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_MESSAGE_START -> GatewayEvent.MessageStart(
                payload = json.decodeFromJsonElement(MessageStartPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_MESSAGE_DELTA -> GatewayEvent.MessageDelta(
                payload = json.decodeFromJsonElement(MessageDeltaPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_MESSAGE_INTERIM -> GatewayEvent.MessageInterim(
                payload = json.decodeFromJsonElement(MessageInterimPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_REASONING_DELTA -> GatewayEvent.ReasoningDelta(
                payload = json.decodeFromJsonElement(StreamDeltaPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_REASONING_AVAILABLE -> GatewayEvent.ReasoningAvailable(
                payload = json.decodeFromJsonElement(StreamDeltaPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_THINKING_DELTA -> GatewayEvent.ThinkingDelta(
                payload = json.decodeFromJsonElement(StreamDeltaPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_TOOL_GENERATING -> GatewayEvent.ToolGenerating(
                payload = json.decodeFromJsonElement(ToolGeneratingPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_TOOL_START -> GatewayEvent.ToolStart(
                payload = json.decodeFromJsonElement(ToolStartPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_TOOL_PROGRESS -> GatewayEvent.ToolProgress(
                payload = json.decodeFromJsonElement(ToolProgressPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_TOOL_COMPLETE -> GatewayEvent.ToolComplete(
                payload = json.decodeFromJsonElement(ToolCompletePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_MESSAGE_COMPLETE -> GatewayEvent.MessageComplete(
                payload = json.decodeFromJsonElement(MessageCompletePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_SESSION_TITLE -> GatewayEvent.SessionTitle(
                payload = json.decodeFromJsonElement(SessionTitlePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_SESSION_USAGE -> GatewayEvent.SessionUsage(
                payload = json.decodeFromJsonElement(SessionUsagePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_STATUS_UPDATE -> GatewayEvent.StatusUpdate(
                payload = json.decodeFromJsonElement(StatusUpdatePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_PLUGIN_CARD -> GatewayEvent.PluginCard(
                payload = json.decodeFromJsonElement(PluginCardPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_REQUEST_CANCEL -> GatewayEvent.RequestCancel(
                payload = json.decodeFromJsonElement(RequestCancelPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_APPROVAL_REQUEST -> GatewayEvent.ApprovalRequest(
                payload = json.decodeFromJsonElement(CanonicalPendingPrompt.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_APPROVAL_SETTLED -> GatewayEvent.ApprovalSettled(
                payload = json.decodeFromJsonElement(CanonicalPromptSettledPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_CLARIFY_REQUEST -> GatewayEvent.ClarifyRequest(
                payload = json.decodeFromJsonElement(CanonicalPendingPrompt.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_CLARIFY_SETTLED -> GatewayEvent.ClarifySettled(
                payload = json.decodeFromJsonElement(CanonicalPromptSettledPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_CONNECTION_REQUEST -> GatewayEvent.ConnectionRequest(
                payload = json.decodeFromJsonElement(ConnectionRequestPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_CONNECTION_UPDATE -> GatewayEvent.ConnectionUpdate(
                payload = json.decodeFromJsonElement(ConnectionUpdatePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_SESSIONS_CHANGED -> GatewayEvent.SessionsChanged(
                payload = json.decodeFromJsonElement(SessionsChangedPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_GROUPS_CHANGED -> GatewayEvent.GroupsChanged(
                payload = json.decodeFromJsonElement(GroupsChangedPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_CRON_CHANGED -> GatewayEvent.CronChanged(
                payload = json.decodeFromJsonElement(CronChangedPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_TRIGGERS_CHANGED -> GatewayEvent.TriggersChanged(
                payload = json.decodeFromJsonElement(TriggersChangedPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_SUBAGENT_SPAWN_REQUESTED,
            GatewayEvent.EVENT_SUBAGENT_START,
            GatewayEvent.EVENT_SUBAGENT_PROGRESS,
            GatewayEvent.EVENT_SUBAGENT_THINKING,
            GatewayEvent.EVENT_SUBAGENT_TOOL,
            GatewayEvent.EVENT_SUBAGENT_COMPLETE -> GatewayEvent.SubagentActivity(
                kind = eventName,
                payload = json.decodeFromJsonElement(SubagentEventPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_AGENT_TERMINAL_OUTPUT -> GatewayEvent.AgentTerminalOutput(
                payload = json.decodeFromJsonElement(AgentTerminalOutputPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_TERMINAL_CLOSE -> GatewayEvent.TerminalClose(
                payload = json.decodeFromJsonElement(TerminalClosePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_BTW_COMPLETE -> GatewayEvent.BtwComplete(
                payload = json.decodeFromJsonElement(SideAgentCompletePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_BACKGROUND_COMPLETE -> GatewayEvent.BackgroundComplete(
                payload = json.decodeFromJsonElement(SideAgentCompletePayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_ERROR -> GatewayEvent.Error(
                payload = json.decodeFromJsonElement(ErrorPayload.serializer(), effectivePayload),
            )
            GatewayEvent.EVENT_NOTICE -> GatewayEvent.Notice(
                payload = json.decodeFromJsonElement(NoticePayload.serializer(), effectivePayload),
            )
            else -> GatewayEvent.Unknown(
                name = eventName,
                rawPayload = effectivePayload,
            )
        }
    }.getOrElse { err ->
        GatewayEvent.Unknown(
            name = eventName,
            rawPayload = effectivePayload,
            decodeError = err::class.simpleName ?: "DecodeError",
        )
    }
}
