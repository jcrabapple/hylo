package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// ── Shared Ack ───────────────────────────────────────────────────────────────────────────────────

@Serializable
data class GatewayOkResponse(
    val ok: Boolean = true,
    val message: String? = null,
    val detail: String? = null,
)

// ── Pillar 1: Profiles CRUD, SOUL.md, Export/Import & Describe/Configure ─────────────────────────

@Serializable
data class ProfileCreateRequest(
    val name: String,
    val soul: String? = null,
    @SerialName("clone_from") val cloneFrom: String? = null,
    @SerialName("clone_from_default") val cloneFromDefault: Boolean = false,
    @SerialName("clone_all") val cloneAll: Boolean = false,
    @SerialName("no_skills") val noSkills: Boolean = false,
    val description: String? = null,
    val provider: String? = null,
    val model: String? = null,
    @SerialName("mirror_credentials") val mirrorCredentials: Boolean = true,
    @SerialName("share_auth") val shareAuth: Boolean = true,
)

@Serializable
data class ProfileCreateResponse(
    val ok: Boolean = true,
    val name: String = "",
    val path: String = "",
    @SerialName("model_set") val modelSet: Boolean = false,
    @SerialName("model_error") val modelError: String? = null,
    @SerialName("soul_set") val soulSet: Boolean = false,
    val warnings: List<String> = emptyList(),
)

@Serializable
data class ProfileRenameRequest(
    @SerialName("new_name") val newName: String,
)

@Serializable
data class ProfileRenameResponse(
    val ok: Boolean = true,
    val name: String = "",
    @SerialName("display_name") val displayName: String? = null,
    val path: String = "",
)

@Serializable
data class ProfileDeleteResponse(
    val ok: Boolean = true,
    val path: String = "",
    @SerialName("identity_settled") val identitySettled: Boolean? = null,
    @SerialName("settlement_pending") val settlementPending: Boolean? = null,
    @SerialName("retry_command") val retryCommand: String? = null,
)

@Serializable
data class ProfileActiveRequest(
    val name: String,
)

@Serializable
data class ProfileActiveResponse(
    val ok: Boolean = true,
    val active: String = "",
    val current: String = "",
)

@Serializable
data class ProfileSoulResponse(
    val content: String = "",
    val exists: Boolean = false,
)

@Serializable
data class ProfileSoulUpdateRequest(
    val content: String,
)

@Serializable
data class ProfileDescriptionUpdateRequest(
    val description: String = "",
)

@Serializable
data class ProfileDescriptionUpdateResponse(
    val ok: Boolean = true,
    val description: String = "",
    @SerialName("description_auto") val descriptionAuto: Boolean = false,
)

@Serializable
data class ProfileModelUpdateRequest(
    val provider: String,
    val model: String,
)

@Serializable
data class ProfileModelUpdateResponse(
    val ok: Boolean = true,
    val provider: String = "",
    val model: String = "",
)

@Serializable
data class ProfileExportRequest(
    val output: String = "",
    @SerialName("extra_files") val extraFiles: Map<String, String> = emptyMap(),
)

@Serializable
data class ProfileExportResponse(
    val ok: Boolean = true,
    val archive: String = "",
)

@Serializable
data class ProfileImportRequest(
    val archive: String,
    val name: String? = null,
)

@Serializable
data class ProfileImportResponse(
    val ok: Boolean = true,
    val name: String = "",
    val path: String = "",
)

// ── Pillar 2: Multi-Bot Group Rooms (`groups.*` JSON-RPC) ────────────────────────────────────────

@Serializable
data class RoomMemberTarget(
    val kind: String = "local",
    val profile: String = "",
    @SerialName("peer_id") val peerId: String? = null,
    @SerialName("installation_id") val installationId: String? = null,
    @SerialName("capability_digest") val capabilityDigest: String? = null,
)

@Serializable
data class RoomMemberInput(
    @SerialName("member_id") val memberId: String,
    val profile: String,
    val handle: String,
    @SerialName("display_name") val displayName: String? = null,
    val target: RoomMemberTarget? = null,
)

@Serializable
data class RoomMember(
    @SerialName("member_id") val memberId: String = "",
    val profile: String = "",
    val handle: String = "",
    @SerialName("display_name") val displayName: String? = null,
    val target: RoomMemberTarget? = null,
)

@Serializable
data class RoomActor(
    val kind: String = "system",
    val id: String = "",
    val profile: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("connection_id") val connectionId: String? = null,
)

@Serializable
data class RoomEvent(
    @SerialName("room_id") val roomId: String = "",
    val seq: Long = 0L,
    @SerialName("event_id") val eventId: String = "",
    val kind: String = "",
    val actor: RoomActor = RoomActor(),
    @SerialName("authority_epoch") val authorityEpoch: Long? = null,
    val payload: JsonObject = JsonObject(emptyMap()),
    @SerialName("created_at") val createdAt: Double = 0.0,
    val idempotent: Boolean = false,
)

@Serializable
data class RoomDescriptor(
    @SerialName("room_id") val roomId: String = "",
    val name: String = "",
    val members: List<RoomMember> = emptyList(),
    @SerialName("authority_gateway_id") val authorityGatewayId: String = "",
    @SerialName("authority_epoch") val authorityEpoch: Long = 0L,
    val revision: Long = 0L,
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
    val idempotent: Boolean = false,
    @SerialName("disbanded_at") val disbandedAt: Double? = null,
    @SerialName("latest_seq") val latestSeq: Long? = null,
)

@Serializable
data class RoomContext(
    val purpose: String = "",
    val notes: String = "",
    val routing: String = "everyone",
    @SerialName("lead_member_id") val leadMemberId: String = "",
)

@Serializable
data class RoomMemberActivity(
    @SerialName("member_id") val memberId: String = "",
    val status: String = "",
    @SerialName("thread_id") val threadId: String? = null,
    @SerialName("round_index") val roundIndex: Int? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    val tool: String? = null,
    @SerialName("progress_at") val progressAt: Double? = null,
)

@Serializable
data class RoomPendingAction(
    val kind: String = "",
    @SerialName("member_id") val memberId: String = "",
    @SerialName("task_id") val taskId: String = "",
    @SerialName("execution_generation") val executionGeneration: Long = 1L,
    @SerialName("request_id") val requestId: String? = null,
    val command: String? = null,
    val description: String? = null,
    val error: String? = null,
    val reason: String? = null,
)

@Serializable
data class RoomDriverStatus(
    val running: Boolean = false,
    val working: Boolean = false,
    val blocked: Boolean = false,
    val counts: Map<String, Int> = emptyMap(),
    @SerialName("pending_actions") val pendingActions: List<RoomPendingAction> = emptyList(),
    @SerialName("member_activity") val memberActivity: List<RoomMemberActivity> = emptyList(),
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("max_rounds") val maxRounds: Int? = null,
    @SerialName("max_continues") val maxContinues: Int? = null,
    @SerialName("routing_modes") val routingModes: List<String>? = null,
)

@Serializable
data class GroupsListParams(
    val profile: String? = null,
    @SerialName("include_disbanded") val includeDisbanded: Boolean? = null,
    val limit: Int? = null,
    val offset: Int? = null,
)

@Serializable
data class GroupsListResult(
    val rooms: List<RoomDescriptor> = emptyList(),
    @SerialName("next_offset") val nextOffset: Int? = null,
)

@Serializable
data class GroupsCreateParams(
    @SerialName("room_id") val roomId: String,
    val name: String,
    val members: List<RoomMemberInput>,
    val profile: String? = null,
)

@Serializable
data class GroupsCreateResult(
    val room: RoomDescriptor = RoomDescriptor(),
)

@Serializable
data class GroupsStateParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("include_disbanded") val includeDisbanded: Boolean? = null,
    val profile: String? = null,
)

@Serializable
data class GroupsStateResult(
    val room: RoomDescriptor = RoomDescriptor(),
    @SerialName("driver_status") val driverStatus: RoomDriverStatus? = null,
    val context: RoomContext? = null,
    @SerialName("change_events") val changeEvents: Boolean? = null,
)

@Serializable
data class GroupsSendPayload(
    val text: String,
    @SerialName("thread_id") val threadId: String,
)

@Serializable
data class GroupsSendParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("event_id") val eventId: String,
    val payload: GroupsSendPayload,
    val profile: String? = null,
)

@Serializable
data class GroupsSendResult(
    val event: RoomEvent = RoomEvent(),
    @SerialName("client_event_id") val clientEventId: String? = null,
    val accepted: Boolean = true,
    @SerialName("driver_started") val driverStarted: Boolean = false,
)

@Serializable
data class GroupsLogParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("since_seq") val sinceSeq: Long? = null,
    val limit: Int? = null,
    @SerialName("include_disbanded") val includeDisbanded: Boolean? = null,
    val profile: String? = null,
)

@Serializable
data class GroupsLogResult(
    val events: List<RoomEvent> = emptyList(),
    val cursor: Long = 0L,
    @SerialName("latest_seq") val latestSeq: Long = 0L,
    @SerialName("has_more") val hasMore: Boolean = false,
)

@Serializable
data class GroupsMembersUpdateParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("event_id") val eventId: String,
    @SerialName("expected_revision") val expectedRevision: Long,
    val members: List<RoomMemberInput>,
    val profile: String? = null,
)

@Serializable
data class GroupsContextParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("event_id") val eventId: String,
    val purpose: String,
    val notes: String,
    val routing: String? = null,
    @SerialName("lead_member_id") val leadMemberId: String? = null,
    val profile: String? = null,
)

@Serializable
data class GroupsContextResult(
    val context: RoomContext = RoomContext(),
    val event: RoomEvent = RoomEvent(),
)

@Serializable
data class GroupsStopParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("cancel_id") val cancelId: String? = null,
    val profile: String? = null,
)

@Serializable
data class GroupsStopResult(
    val cancelled: Int = 0,
)

@Serializable
data class GroupsContinueParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("discussion_event_id") val discussionEventId: String,
    val profile: String? = null,
)

@Serializable
data class GroupsApproveParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("execution_generation") val executionGeneration: Long,
    val choice: String,
    @SerialName("request_id") val requestId: String,
    val profile: String? = null,
)

@Serializable
data class GroupsApproveResult(
    val approved: Boolean = true,
)

@Serializable
data class GroupsRetryParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("execution_generation") val executionGeneration: Long,
    val profile: String? = null,
)

@Serializable
data class GroupsDiscardParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("execution_generation") val executionGeneration: Long,
    val profile: String? = null,
)

@Serializable
data class GroupsDisbandParams(
    @SerialName("room_id") val roomId: String,
    @SerialName("cancel_id") val cancelId: String? = null,
    val profile: String? = null,
)

// ── Pillar 3: Model & Routing Studio, MoA, Credential Pool & Live Quota Rings ────────────────────

@Serializable
data class ModelCapabilitiesInfo(
    @SerialName("supports_tools") val supportsTools: Boolean? = null,
    @SerialName("supports_vision") val supportsVision: Boolean? = null,
    @SerialName("supports_reasoning") val supportsReasoning: Boolean? = null,
    @SerialName("context_window") val contextWindow: Long? = null,
    @SerialName("max_output_tokens") val maxOutputTokens: Long? = null,
    @SerialName("model_family") val modelFamily: String? = null,
)

@Serializable
data class ModelInfoResponse(
    val model: String = "",
    val provider: String = "",
    @SerialName("auto_context_length") val autoContextLength: Long = 0L,
    @SerialName("config_context_length") val configContextLength: Long = 0L,
    @SerialName("effective_context_length") val effectiveContextLength: Long = 0L,
    val capabilities: ModelCapabilitiesInfo = ModelCapabilitiesInfo(),
)

@Serializable
data class AuxiliaryEffectiveModel(
    val provider: String = "",
    val model: String = "",
    @SerialName("base_url") val baseUrl: String = "",
)

@Serializable
data class AuxiliaryTaskSlot(
    val task: String = "",
    val provider: String = "",
    val model: String = "",
    @SerialName("base_url") val baseUrl: String = "",
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    @SerialName("local_endpoint") val localEndpoint: Boolean = false,
    val label: String? = null,
    val hint: String? = null,
    val plugin: String? = null,
    @SerialName("inherit_from") val inheritFrom: String? = null,
    val effective: AuxiliaryEffectiveModel? = null,
)

@Serializable
data class AuxiliaryMainModel(
    val provider: String = "",
    val model: String = "",
)

@Serializable
data class AuxiliaryModelsResponse(
    val tasks: List<AuxiliaryTaskSlot> = emptyList(),
    val main: AuxiliaryMainModel = AuxiliaryMainModel(),
)

@Serializable
data class ModelSetRequest(
    val scope: String,
    val provider: String,
    val model: String,
    val task: String = "",
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    @SerialName("base_url") val baseUrl: String = "",
    @SerialName("confirm_expensive_model") val confirmExpensiveModel: Boolean = false,
    val profile: String? = null,
)

@Serializable
data class ModelSetResponse(
    val ok: Boolean = true,
    val scope: String = "",
    val provider: String = "",
    val model: String = "",
    val tasks: List<String> = emptyList(),
    val reset: Boolean? = null,
    @SerialName("confirm_required") val confirmRequired: Boolean? = null,
    @SerialName("confirm_message") val confirmMessage: String? = null,
)

@Serializable
data class MoaModelSlot(
    val provider: String = "",
    val model: String = "",
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    val enabled: Boolean = true,
)

@Serializable
data class MoaPreset(
    @SerialName("reference_models") val referenceModels: List<MoaModelSlot> = emptyList(),
    val aggregator: MoaModelSlot = MoaModelSlot(),
    @SerialName("reference_temperature") val referenceTemperature: Double? = null,
    @SerialName("aggregator_temperature") val aggregatorTemperature: Double? = null,
    @SerialName("reference_timeout") val referenceTimeout: Double? = null,
    @SerialName("degraded_reference_policy") val degradedReferencePolicy: String = "loud",
    val fanout: String = "",
    val enabled: Boolean = true,
)

@Serializable
data class MoaConfigResponse(
    val ok: Boolean? = null,
    @SerialName("default_preset") val defaultPreset: String = "default",
    @SerialName("active_preset") val activePreset: String = "",
    val presets: Map<String, MoaPreset> = emptyMap(),
    @SerialName("reference_models") val referenceModels: List<MoaModelSlot> = emptyList(),
    val aggregator: MoaModelSlot = MoaModelSlot(),
    @SerialName("reference_temperature") val referenceTemperature: Double? = null,
    @SerialName("aggregator_temperature") val aggregatorTemperature: Double? = null,
    @SerialName("reference_timeout") val referenceTimeout: Double? = null,
    @SerialName("degraded_reference_policy") val degradedReferencePolicy: String = "loud",
    val fanout: String = "",
    val enabled: Boolean = false,
)

@Serializable
data class MoaConfigUpdateRequest(
    @SerialName("default_preset") val defaultPreset: String = "default",
    @SerialName("active_preset") val activePreset: String = "",
    @SerialName("reference_models") val referenceModels: List<MoaModelSlot> = emptyList(),
    val aggregator: MoaModelSlot = MoaModelSlot(),
    @SerialName("degraded_reference_policy") val degradedReferencePolicy: String = "loud",
    val enabled: Boolean = true,
    val profile: String? = null,
)

@Serializable
data class CredentialPoolEntry(
    val index: Int = 1,
    val id: String = "",
    val label: String = "",
    @SerialName("auth_type") val authType: String = "",
    val source: String = "",
    val priority: Int = 0,
    @SerialName("last_status") val lastStatus: String = "",
    @SerialName("request_count") val requestCount: Long = 0L,
    @SerialName("token_preview") val tokenPreview: String = "",
    @SerialName("has_refresh") val hasRefresh: Boolean = false,
)

@Serializable
data class CredentialPoolProvider(
    val provider: String = "",
    val entries: List<CredentialPoolEntry> = emptyList(),
)

@Serializable
data class CredentialPoolResponse(
    val providers: List<CredentialPoolProvider> = emptyList(),
)

@Serializable
data class CredentialPoolAddRequest(
    val provider: String,
    @SerialName("api_key") val apiKey: String,
    val label: String? = null,
) {
    override fun toString(): String =
        "CredentialPoolAddRequest(provider=$provider, apiKey=[REDACTED], label=$label)"
}

@Serializable
data class CredentialPoolMutationResponse(
    val ok: Boolean = true,
    val provider: String = "",
    val count: Int = 0,
)

@Serializable
data class GatewayConfigUpdateRequest(
    val config: JsonObject,
    val profile: String? = null,
)

@Serializable
data class UsageBarDescriptor(
    val kind: String = "plan",
    @SerialName("remaining_display") val remainingDisplay: String = "",
    @SerialName("total_display") val totalDisplay: String = "",
    @SerialName("spent_display") val spentDisplay: String = "",
    @SerialName("pct_used") val pctUsed: Int? = null,
    @SerialName("fill_fraction") val fillFraction: Double = 0.0,
)

@Serializable
data class UsageBarsParams(
    val profile: String? = null,
)

@Serializable
data class UsageBarsResult(
    val ok: Boolean? = null,
    val available: Boolean = false,
    val status: String? = null,
    @SerialName("plan_name") val planName: String? = null,
    @SerialName("renews_at") val renewsAt: String? = null,
    @SerialName("renews_display") val renewsDisplay: String? = null,
    @SerialName("subscription_remaining_display") val subscriptionRemainingDisplay: String? = null,
    @SerialName("topup_remaining_display") val topupRemainingDisplay: String? = null,
    @SerialName("total_spendable_display") val totalSpendableDisplay: String? = null,
    @SerialName("has_topup") val hasTopup: Boolean? = null,
    @SerialName("plan_bar") val planBar: UsageBarDescriptor? = null,
    @SerialName("topup_bar") val topupBar: UsageBarDescriptor? = null,
)

@Serializable
data class SessionAccountUsageParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class NousUsageBar(
    val kind: String = "plan",
    @SerialName("remaining_usd") val remainingUsd: Double = 0.0,
    @SerialName("total_usd") val totalUsd: Double = 0.0,
    @SerialName("spent_usd") val spentUsd: Double = 0.0,
)

@Serializable
data class NousUsageDetail(
    val available: Boolean = false,
    val status: String = "",
    @SerialName("plan_name") val planName: String? = null,
    @SerialName("renews_at") val renewsAt: String? = null,
    @SerialName("renews_display") val renewsDisplay: String? = null,
    @SerialName("subscription_remaining_usd") val subscriptionRemainingUsd: Double? = null,
    @SerialName("topup_remaining_usd") val topupRemainingUsd: Double? = null,
    @SerialName("total_spendable_usd") val totalSpendableUsd: Double? = null,
    @SerialName("plan_bar") val planBar: NousUsageBar? = null,
    @SerialName("topup_bar") val topupBar: NousUsageBar? = null,
)

@Serializable
data class SessionAccountUsageResult(
    val lines: List<String> = emptyList(),
    @SerialName("nous_lines") val nousLines: List<String> = emptyList(),
    @SerialName("nous_route") val nousRoute: Boolean = false,
    @SerialName("nous_usage") val nousUsage: NousUsageDetail? = null,
)

// ── Pillar 4: Skills Hub, Toolsets, Plugins, and MCP Server + OAuth Manager ──────────────────────

@Serializable
data class InstalledSkillItem(
    val name: String = "",
    val description: String = "",
    val category: String? = null,
    val locked: Boolean = false,
    val enabled: Boolean = true,
    val usage: Int = 0,
    val provenance: String = "bundled",
)

@Serializable
data class SkillToggleRequest(
    val name: String,
    val enabled: Boolean,
    val profile: String? = null,
)

@Serializable
data class SkillLockRequest(
    val name: String,
    val locked: Boolean,
    val profile: String? = null,
)

@Serializable
data class SkillContentResponse(
    val name: String = "",
    val content: String = "",
    val path: String = "",
)

@Serializable
data class SkillCreateRequest(
    val name: String,
    val content: String,
    val category: String? = null,
    val profile: String? = null,
)

@Serializable
data class SkillContentUpdateRequest(
    val name: String,
    val content: String,
    val profile: String? = null,
)

@Serializable
data class SkillWriteResponse(
    val success: Boolean = true,
    val message: String = "",
    val path: String = "",
)

@Serializable
data class SkillHubMeta(
    val name: String = "",
    val description: String = "",
    val source: String = "",
    val identifier: String = "",
    @SerialName("trust_level") val trustLevel: String = "",
    val repo: String = "",
    val tags: List<String> = emptyList(),
    val category: String = "",
    val installed: Boolean = false,
)

@Serializable
data class SkillHubOfficialResponse(
    val skills: List<SkillHubMeta> = emptyList(),
)

@Serializable
data class SkillHubSearchResponse(
    val results: List<SkillHubMeta> = emptyList(),
    @SerialName("source_counts") val sourceCounts: Map<String, Int> = emptyMap(),
    @SerialName("timed_out") val timedOut: List<String> = emptyList(),
)

@Serializable
data class SkillHubUpdateEntry(
    val name: String = "",
    val identifier: String = "",
    val source: String = "",
)

@Serializable
data class SkillHubUpdatesResponse(
    val updates: List<SkillHubUpdateEntry> = emptyList(),
)

@Serializable
data class SkillInstallRequest(
    val identifier: String,
    val profile: String? = null,
)

@Serializable
data class SkillUninstallRequest(
    val name: String,
    val profile: String? = null,
)

@Serializable
data class SkillsUpdateRequest(
    val profile: String? = null,
)

@Serializable
data class BackgroundActionStartResponse(
    val ok: Boolean = true,
    val pid: Int? = null,
    val name: String = "",
)

@Serializable
data class BackgroundActionStatusResponse(
    val name: String = "",
    val running: Boolean = false,
    @SerialName("exit_code") val exitCode: Int? = null,
    val pid: Int? = null,
    val lines: List<String> = emptyList(),
)

@Serializable
data class ToolsetSummaryItem(
    val name: String = "",
    val label: String = "",
    val description: String = "",
    val platform: String = "",
    @SerialName("platform_label") val platformLabel: String = "",
    val enabled: Boolean = true,
    val available: Boolean = true,
    val configured: Boolean = true,
    val tools: List<String> = emptyList(),
)

@Serializable
data class ToolsetToggleRequest(
    val enabled: Boolean,
    val profile: String? = null,
)

@Serializable
data class ToolsetToggleResponse(
    val ok: Boolean = true,
    val name: String = "",
    val platform: String = "",
    val enabled: Boolean = true,
    @SerialName("post_setup_started") val postSetupStarted: String? = null,
)

@Serializable
data class AgentPluginHubItem(
    val name: String = "",
    val key: String = "",
    val version: String = "",
    val description: String = "",
    val source: String = "",
    @SerialName("runtime_status") val runtimeStatus: String = "",
    val enabled: Boolean? = null,
    @SerialName("has_dashboard_manifest") val hasDashboardManifest: Boolean = false,
    @SerialName("can_remove") val canRemove: Boolean = false,
    @SerialName("can_update_git") val canUpdateGit: Boolean = false,
    @SerialName("auth_required") val authRequired: Boolean = false,
    @SerialName("user_hidden") val userHidden: Boolean = false,
) {
    val effectiveEnabled: Boolean
        get() = enabled ?: (
            runtimeStatus.equals("enabled", ignoreCase = true) ||
                runtimeStatus.equals("active", ignoreCase = true) ||
                runtimeStatus.equals("loaded", ignoreCase = true)
            )
}

@Serializable
data class PluginsHubResponse(
    val plugins: List<AgentPluginHubItem> = emptyList(),
)

@Serializable
data class PluginsManageParams(
    val profile: String? = null,
    val action: String,
    val name: String? = null,
    val key: String? = null,
    val enable: Boolean? = null,
)

@Serializable
data class PluginsManageResult(
    val ok: Boolean = true,
    val plugins: List<AgentPluginHubItem> = emptyList(),
    val unchanged: Boolean? = null,
    @SerialName("restart_required") val restartRequired: Boolean? = null,
    @SerialName("gateway_reloaded") val gatewayReloaded: Boolean? = null,
    val name: String? = null,
)

@Serializable
data class McpServerConfigItem(
    val name: String = "",
    val transport: String = "http",
    val url: String? = null,
    val command: String? = null,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val auth: String? = null,
    val enabled: Boolean = true,
    val tools: JsonElement? = null,
    val source: String = "config",
    val plugin: String? = null,
    val description: String? = null,
) {
    override fun toString(): String {
        val redactedEnv = env.keys.associateWith { "<redacted>" }
        return "McpServerConfigItem(name=$name, transport=$transport, url=$url, command=$command, " +
            "args=$args, env=$redactedEnv, auth=$auth, enabled=$enabled, source=$source, " +
            "plugin=$plugin, description=$description)"
    }
}

@Serializable
data class McpServersListResponse(
    val servers: List<McpServerConfigItem> = emptyList(),
)

@Serializable
data class McpServerCreateRequest(
    val name: String,
    val url: String? = null,
    val command: String? = null,
    val args: List<String>? = null,
    val env: Map<String, String>? = null,
    val auth: String? = null,
    @SerialName("bearer_token") val bearerToken: String? = null,
    val profile: String? = null,
) {
    override fun toString(): String =
        "McpServerCreateRequest(name=$name, url=$url, command=$command, auth=$auth, bearerToken=[REDACTED])"
}

@Serializable
data class McpEnabledToggleRequest(
    val enabled: Boolean,
    val profile: String? = null,
)

@Serializable
data class McpProbeTool(
    val name: String = "",
    val description: String = "",
)

@Serializable
data class McpServerTestResponse(
    val ok: Boolean = false,
    val tools: List<McpProbeTool> = emptyList(),
    val prompts: Int? = null,
    val resources: Int? = null,
    val error: String? = null,
)

@Serializable
data class McpServersStatusParams(
    val profile: String? = null,
)

@Serializable
data class McpServerLiveStatusItem(
    val name: String = "",
    val transport: String = "",
    val tools: Int = 0,
    val connected: Boolean = false,
    val disabled: Boolean = false,
    val status: String = "configured",
    val source: String = "config",
    val plugin: String? = null,
    @SerialName("needs_auth") val needsAuth: Boolean = false,
)

@Serializable
data class McpServersStatusResult(
    val servers: List<McpServerLiveStatusItem> = emptyList(),
    @SerialName("checked_at") val checkedAt: Long = 0L,
)

@Serializable
data class McpOAuthFlowSnapshot(
    @SerialName("flow_id") val flowId: String = "",
    @SerialName("server_name") val serverName: String = "",
    val status: String = "",
    @SerialName("authorization_url") val authorizationUrl: String? = null,
    val error: String? = null,
    @SerialName("discovery_error") val discoveryError: String? = null,
    val tools: List<McpProbeTool> = emptyList(),
)

@Serializable
data class ReloadMcpParams(
    @SerialName("session_id") val sessionId: String? = null,
    val confirm: Boolean? = null,
)

@Serializable
data class ReloadMcpResult(
    val status: String = "reloaded",
    val message: String? = null,
)
