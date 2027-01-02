package app.pixelmark.hylo.core.network.demo

import app.pixelmark.hylo.core.protocol.AgentPluginHubItem
import app.pixelmark.hylo.core.protocol.AnalyticsUsageResponse
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleMutationResponse
import app.pixelmark.hylo.core.protocol.ApprovalRuleSimulateResponse
import app.pixelmark.hylo.core.protocol.ApprovalRulesListResponse
import app.pixelmark.hylo.core.protocol.ApprovalRuleCompileResponse
import app.pixelmark.hylo.core.protocol.ApprovalRuleUpsertRequest
import app.pixelmark.hylo.core.protocol.AttachedImageResult
import app.pixelmark.hylo.core.protocol.AuthMeResponse
import app.pixelmark.hylo.core.protocol.AuthProvidersResponse
import app.pixelmark.hylo.core.protocol.AuxiliaryModelsResponse
import app.pixelmark.hylo.core.protocol.BackgroundActionStartResponse
import app.pixelmark.hylo.core.protocol.BackgroundActionStatusResponse
import app.pixelmark.hylo.core.protocol.BrowserSessionsResponse
import app.pixelmark.hylo.core.protocol.BulkDeleteSessionsResponse
import app.pixelmark.hylo.core.protocol.CanonicalEventsResult
import app.pixelmark.hylo.core.protocol.CanonicalListResult
import app.pixelmark.hylo.core.protocol.CanonicalSessionHandle
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.protocol.CanonicalSessionRef
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.ChatFileUploadResponse
import app.pixelmark.hylo.core.protocol.ClientCapabilitiesResult
import app.pixelmark.hylo.core.protocol.CompleteSlashResult
import app.pixelmark.hylo.core.protocol.ConfigIssuesResponse
import app.pixelmark.hylo.core.protocol.ConfigSchemaResponse
import app.pixelmark.hylo.core.protocol.ConfigSetResult
import app.pixelmark.hylo.core.protocol.ContextBreakdownCategory
import app.pixelmark.hylo.core.protocol.ContextFileEntry
import app.pixelmark.hylo.core.protocol.CredentialPoolMutationResponse
import app.pixelmark.hylo.core.protocol.CredentialPoolResponse
import app.pixelmark.hylo.core.protocol.CronBlueprintsResponse
import app.pixelmark.hylo.core.protocol.CronCancelResponse
import app.pixelmark.hylo.core.protocol.CronDeliveryTargetsResponse
import app.pixelmark.hylo.core.protocol.CronJobCreateRequest
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CronRunsResponse
import app.pixelmark.hylo.core.protocol.CuratorPauseResponse
import app.pixelmark.hylo.core.protocol.CuratorStatusResponse
import app.pixelmark.hylo.core.protocol.DelegationPauseResult
import app.pixelmark.hylo.core.protocol.DelegationStatusResult
import app.pixelmark.hylo.core.protocol.DeleteEmptySessionsResponse
import app.pixelmark.hylo.core.protocol.EmptySessionsCountResponse
import app.pixelmark.hylo.core.protocol.EnvVarDeleteResponse
import app.pixelmark.hylo.core.protocol.EnvVarEntry
import app.pixelmark.hylo.core.protocol.EnvVarRevealResponse
import app.pixelmark.hylo.core.protocol.EnvVarUpdateResponse
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveriesResponse
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.EventTriggerRotateSecretResponse
import app.pixelmark.hylo.core.protocol.EventTriggerTestResponse
import app.pixelmark.hylo.core.protocol.EventTriggersListResponse
import app.pixelmark.hylo.core.protocol.FileAttachResult
import app.pixelmark.hylo.core.protocol.FsDefaultCwdResponse
import app.pixelmark.hylo.core.protocol.FsGitRootResponse
import app.pixelmark.hylo.core.protocol.FsListEntry
import app.pixelmark.hylo.core.protocol.FsListResponse
import app.pixelmark.hylo.core.protocol.FsReadTextResponse
import app.pixelmark.hylo.core.protocol.FsRenameResponse
import app.pixelmark.hylo.core.protocol.FsWriteTextResponse
import app.pixelmark.hylo.core.protocol.GatewayCapabilitiesResult
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayFsDataUrlResponse
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GatewayOkResponse
import app.pixelmark.hylo.core.protocol.GatewayReadyPayload
import app.pixelmark.hylo.core.protocol.GatewayStatusResponse
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.GitBranchSwitchResponse
import app.pixelmark.hylo.core.protocol.GitBranchesResponse
import app.pixelmark.hylo.core.protocol.GitCreatePrResponse
import app.pixelmark.hylo.core.protocol.GitDiffResponse
import app.pixelmark.hylo.core.protocol.GitPrListResponse
import app.pixelmark.hylo.core.protocol.GitReviewListResponse
import app.pixelmark.hylo.core.protocol.GitShipInfoResponse
import app.pixelmark.hylo.core.protocol.GitShipPrSummary
import app.pixelmark.hylo.core.protocol.GitStatusResponse
import app.pixelmark.hylo.core.protocol.GitWorktreeAddResponse
import app.pixelmark.hylo.core.protocol.GitWorktreeEntry
import app.pixelmark.hylo.core.protocol.GitWorktreeRemoveResponse
import app.pixelmark.hylo.core.protocol.GitWorktreesResponse
import app.pixelmark.hylo.core.protocol.GroupsApproveResult
import app.pixelmark.hylo.core.protocol.GroupsContextResult
import app.pixelmark.hylo.core.protocol.GroupsCreateResult
import app.pixelmark.hylo.core.protocol.GroupsListResult
import app.pixelmark.hylo.core.protocol.GroupsLogResult
import app.pixelmark.hylo.core.protocol.GroupsSendResult
import app.pixelmark.hylo.core.protocol.GroupsStateResult
import app.pixelmark.hylo.core.protocol.GroupsStopResult
import app.pixelmark.hylo.core.protocol.HermesUpdateCancelResponse
import app.pixelmark.hylo.core.protocol.HermesUpdateCheckResponse
import app.pixelmark.hylo.core.protocol.HermesUpdateStartResponse
import app.pixelmark.hylo.core.protocol.HostLogsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ImageDetachResult
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.InboxListResult
import app.pixelmark.hylo.core.protocol.InboxReadResult
import app.pixelmark.hylo.core.protocol.InstalledSkillItem
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.KanbanBoardMeta
import app.pixelmark.hylo.core.protocol.KanbanBoardSnapshotResponse
import app.pixelmark.hylo.core.protocol.KanbanBoardsResponse
import app.pixelmark.hylo.core.protocol.KanbanColumnSnapshot
import app.pixelmark.hylo.core.protocol.KanbanCommentItem
import app.pixelmark.hylo.core.protocol.KanbanCreateBoardResponse
import app.pixelmark.hylo.core.protocol.KanbanDeleteTaskResponse
import app.pixelmark.hylo.core.protocol.KanbanDispatchResponse
import app.pixelmark.hylo.core.protocol.KanbanRunItem
import app.pixelmark.hylo.core.protocol.KanbanSwitchBoardResponse
import app.pixelmark.hylo.core.protocol.KanbanTaskCard
import app.pixelmark.hylo.core.protocol.KanbanTaskDetailResponse
import app.pixelmark.hylo.core.protocol.KanbanTaskLogResponse
import app.pixelmark.hylo.core.protocol.KanbanTaskMutationResponse
import app.pixelmark.hylo.core.protocol.KanbanWorkflowResponse
import app.pixelmark.hylo.core.protocol.LearningGraphResponse
import app.pixelmark.hylo.core.protocol.LearningNodeReadResponse
import app.pixelmark.hylo.core.protocol.ManagedFileEntry
import app.pixelmark.hylo.core.protocol.ManagedFileMutationResponse
import app.pixelmark.hylo.core.protocol.ManagedFilesListResponse
import app.pixelmark.hylo.core.protocol.McpProbeTool
import app.pixelmark.hylo.core.protocol.McpServerConfigItem
import app.pixelmark.hylo.core.protocol.McpServerTestResponse
import app.pixelmark.hylo.core.protocol.McpServersListResponse
import app.pixelmark.hylo.core.protocol.McpServersStatusResult
import app.pixelmark.hylo.core.protocol.MemoryProviderSelectResponse
import app.pixelmark.hylo.core.protocol.MemoryResetResponse
import app.pixelmark.hylo.core.protocol.MemoryStatusResponse
import app.pixelmark.hylo.core.protocol.MessageCompletePayload
import app.pixelmark.hylo.core.protocol.MessageDeltaPayload
import app.pixelmark.hylo.core.protocol.MessageStartPayload
import app.pixelmark.hylo.core.protocol.ModelOptionsResult
import app.pixelmark.hylo.core.protocol.ModelSetResponse
import app.pixelmark.hylo.core.protocol.PingResult
import app.pixelmark.hylo.core.protocol.PluginsManageResult
import app.pixelmark.hylo.core.protocol.PluginsHubResponse
import app.pixelmark.hylo.core.protocol.ProcessKillResult
import app.pixelmark.hylo.core.protocol.ProcessListResult
import app.pixelmark.hylo.core.protocol.ProfileActiveResponse
import app.pixelmark.hylo.core.protocol.ProfileCreateResponse
import app.pixelmark.hylo.core.protocol.ProfileDeleteResponse
import app.pixelmark.hylo.core.protocol.ProfileDescriptionUpdateResponse
import app.pixelmark.hylo.core.protocol.ProfileDescriptor
import app.pixelmark.hylo.core.protocol.ProfileExportResponse
import app.pixelmark.hylo.core.protocol.ProfileModelUpdateResponse
import app.pixelmark.hylo.core.protocol.ProfileRenameResponse
import app.pixelmark.hylo.core.protocol.ProfileSoulResponse
import app.pixelmark.hylo.core.protocol.ProfilesListResult
import app.pixelmark.hylo.core.protocol.PromptSideAgentResult
import app.pixelmark.hylo.core.protocol.PromptSubmitResult
import app.pixelmark.hylo.core.protocol.RawConfigResponse
import app.pixelmark.hylo.core.protocol.ReloadMcpResult
import app.pixelmark.hylo.core.protocol.RollbackListResult
import app.pixelmark.hylo.core.protocol.RollbackRestoreResult
import app.pixelmark.hylo.core.protocol.RoomActor
import app.pixelmark.hylo.core.protocol.RoomContext
import app.pixelmark.hylo.core.protocol.RoomDescriptor
import app.pixelmark.hylo.core.protocol.RoomDriverStatus
import app.pixelmark.hylo.core.protocol.RoomEvent
import app.pixelmark.hylo.core.protocol.RoomMember
import app.pixelmark.hylo.core.protocol.RoomMemberTarget
import app.pixelmark.hylo.core.protocol.RuntimeDescribeResult
import app.pixelmark.hylo.core.protocol.SessionAccountUsageResult
import app.pixelmark.hylo.core.protocol.SessionArchiveResult
import app.pixelmark.hylo.core.protocol.SessionCloseResult
import app.pixelmark.hylo.core.protocol.SessionContextBreakdownResult
import app.pixelmark.hylo.core.protocol.SessionCreateDescriptor
import app.pixelmark.hylo.core.protocol.SessionDetachResult
import app.pixelmark.hylo.core.protocol.SessionExportResult
import app.pixelmark.hylo.core.protocol.SessionInfoResult
import app.pixelmark.hylo.core.protocol.SessionMutateResult
import app.pixelmark.hylo.core.protocol.SessionResumedResult
import app.pixelmark.hylo.core.protocol.SessionSearchHit
import app.pixelmark.hylo.core.protocol.SessionSearchResponse
import app.pixelmark.hylo.core.protocol.SessionSteerResult
import app.pixelmark.hylo.core.protocol.SessionTitleResult
import app.pixelmark.hylo.core.protocol.SessionUndoResult
import app.pixelmark.hylo.core.protocol.SessionUsagePayload
import app.pixelmark.hylo.core.protocol.SessionsChangedPayload
import app.pixelmark.hylo.core.protocol.SkillContentResponse
import app.pixelmark.hylo.core.protocol.SkillHubOfficialResponse
import app.pixelmark.hylo.core.protocol.SkillHubSearchResponse
import app.pixelmark.hylo.core.protocol.SkillHubUpdatesResponse
import app.pixelmark.hylo.core.protocol.SkillWriteResponse
import app.pixelmark.hylo.core.protocol.SlashCompletionItem
import app.pixelmark.hylo.core.protocol.SlashExecResult
import app.pixelmark.hylo.core.protocol.StoredTranscriptResult
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.protocol.StreamDeltaPayload
import app.pixelmark.hylo.core.protocol.SubagentInterruptResult
import app.pixelmark.hylo.core.protocol.SubagentListResult
import app.pixelmark.hylo.core.protocol.SubagentRosterResult
import app.pixelmark.hylo.core.protocol.SubagentRosterSession
import app.pixelmark.hylo.core.protocol.SubagentRosterTask
import app.pixelmark.hylo.core.protocol.SubagentSteerResult
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import app.pixelmark.hylo.core.protocol.ToolCompletePayload
import app.pixelmark.hylo.core.protocol.ToolLabel
import app.pixelmark.hylo.core.protocol.ToolStartPayload
import app.pixelmark.hylo.core.protocol.ToolsetSummaryItem
import app.pixelmark.hylo.core.protocol.ToolsetToggleResponse
import app.pixelmark.hylo.core.protocol.TranscriptMessage
import app.pixelmark.hylo.core.protocol.Usage
import app.pixelmark.hylo.core.protocol.WsTicketResponse
import app.pixelmark.hylo.core.protocol.buildJsonRpcErrorResponse
import app.pixelmark.hylo.core.protocol.buildJsonRpcSuccessResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thread-safe in-memory Hermes Gateway backend serving `https://demo.hylo.invalid` HTTP JSON
 * routes and `hermes-gateway-v1` WebSocket JSON-RPC 2.0 calls + simulated streaming replies.
 *
 * All mutations remain strictly inside process memory for the active demo session and reset on
 * exit or cold restart.
 */
@Singleton
class DemoGatewayBackend(
    @Volatile var streamChunkDelayMs: Long = DEFAULT_STREAM_CHUNK_DELAY_MS,
) {
    @Inject
    constructor() : this(streamChunkDelayMs = DEFAULT_STREAM_CHUNK_DELAY_MS)

    private data class MutableSession(
        val sessionId: String,
        var profileName: String,
        var title: String,
        var preview: String,
        var lastReply: String,
        var model: String,
        var source: String,
        var isPinned: Boolean,
        var isArchived: Boolean,
        var lastActiveAtSec: Double,
        var executionGeneration: Long = 1L,
        var revision: Long = 1L,
        val rows: MutableList<StoredTranscriptRow> = ArrayList(),
    )

    private data class MutableKanbanTask(
        var card: KanbanTaskCard,
        val comments: MutableList<KanbanCommentItem>,
        val runs: MutableList<KanbanRunItem>,
        var logText: String,
    )

    private class ActiveDemoStream(
        val session: MutableSession,
        val promptText: String,
        val toolId: String,
        val argSummary: String,
        val streamedReasoning: StringBuilder = StringBuilder(),
        val streamedText: StringBuilder = StringBuilder(),
        @Volatile var toolCompleted: Boolean = false,
        @Volatile var persisted: Boolean = false,
        @Volatile var job: Job? = null,
    )

    private val lock = Any()
    private var initialized = false
    private var seedEpochMs: Long = 0L
    private val seqCounter = AtomicLong(100L)
    private val rowIdCounter = AtomicLong(1_000L)

    private val profiles = LinkedHashMap<String, ProfileDescriptor>()
    private val souls = LinkedHashMap<String, String>()
    private val pinnedBoards = LinkedHashMap<String, String?>()
    private val approvalRulesByProfile = LinkedHashMap<String, MutableList<ApprovalRuleItem>>()
    private val sessions = LinkedHashMap<String, MutableSession>()
    private val demoInboxItems = LinkedHashMap<String, InboxItem>()
    private val genUiBoards = LinkedHashMap<String, GenUiBoardResponse>()
    private val genUiStates = LinkedHashMap<String, JsonObject>()
    private val skills = ArrayList<InstalledSkillItem>()
    private val toolsets = ArrayList<ToolsetSummaryItem>()
    private val plugins = ArrayList<AgentPluginHubItem>()
    private val mcpServers = ArrayList<McpServerConfigItem>()
    private val cronJobs = LinkedHashMap<String, CronJobItem>()
    private val eventTriggers = LinkedHashMap<String, EventTriggerItem>()
    private val kanbanTasks = LinkedHashMap<String, MutableKanbanTask>()
    private val workspaceFiles = LinkedHashMap<String, DemoWorkspaceFile>()
    private val envVars = LinkedHashMap<String, EnvVarEntry>()
    private val rooms = LinkedHashMap<String, RoomDescriptor>()
    private val roomContexts = LinkedHashMap<String, RoomContext>()
    private val roomEvents = LinkedHashMap<String, MutableList<RoomEvent>>()
    private val stagedGitFiles = LinkedHashSet<String>()
    private var configValues: JsonObject = DemoGatewaySeedData.buildConfigValues()
    private var rawConfigYaml: String = DemoGatewaySeedData.buildRawConfigYaml()
    private var activeProfileName: String = "default"
    private var gitBranch: String = "main"
    private var curatorPaused: Boolean = false
    private val activeStreams = ConcurrentHashMap<String, ActiveDemoStream>()

    private fun ensureSeededLocked(nowMs: Long = System.currentTimeMillis()) {
        if (initialized) return
        initialized = true
        seedEpochMs = nowMs
        activeProfileName = "default"
        gitBranch = "main"
        curatorPaused = false
        stagedGitFiles.clear()

        profiles.clear()
        souls.clear()
        pinnedBoards.clear()
        approvalRulesByProfile.clear()
        DemoGatewaySeedData.buildProfileDescriptors(nowMs).forEach { desc ->
            profiles[desc.name] = desc
        }
        DemoGatewaySeedData.profileSpecs.forEach { spec ->
            souls[spec.profileName] = spec.soulMarkdown
            pinnedBoards[spec.profileName] = spec.pinnedBoardId
            approvalRulesByProfile[spec.profileName] = DemoGatewaySeedData.buildApprovalRules().toMutableList()
        }

        sessions.clear()
        DemoGatewaySeedData.buildSessionSpecs(nowMs).forEach { spec ->
            val activeSec = (nowMs - spec.ageMs) / 1_000.0
            sessions[spec.sessionId] = MutableSession(
                sessionId = spec.sessionId,
                profileName = spec.profileName,
                title = spec.title,
                preview = spec.preview,
                lastReply = spec.lastReply,
                model = spec.model,
                source = spec.source,
                isPinned = spec.isPinned,
                isArchived = spec.isArchived,
                lastActiveAtSec = activeSec,
                rows = spec.rows.toMutableList(),
            )
        }

        // Seed a previous cron run session so Built-in Gateway grouping & settle-older demos work.
        val cronPrevId = "demo-sess-cron-prev"
        val cronPrevActiveSec = (nowMs - 26L * 3_600_000L) / 1_000.0
        val currentCronSec = sessions[DemoModeConstants.SESSION_CRON_ID]?.lastActiveAtSec ?: (nowMs / 1_000.0)
        sessions[cronPrevId] = MutableSession(
            sessionId = cronPrevId,
            profileName = "default",
            title = "Weekday release digest (previous run)",
            preview = "17 checks passed. Three launch gates remained open.",
            lastReply = "17 checks passed. Three launch gates remained open.",
            model = "demo-reasoner-large",
            source = "cron",
            isPinned = false,
            isArchived = false,
            lastActiveAtSec = cronPrevActiveSec,
        )
        demoInboxItems.clear()
        demoInboxItems[DemoModeConstants.SESSION_CRON_ID] = InboxItem(
            sessionId = DemoModeConstants.SESSION_CRON_ID,
            jobId = "demo-cron-release-digest",
            jobName = "Weekday release digest",
            deliveredAt = currentCronSec,
            preview = "18 checks passed. Two launch gates remain open.",
            unread = true,
        )
        demoInboxItems[cronPrevId] = InboxItem(
            sessionId = cronPrevId,
            jobId = "demo-cron-release-digest",
            jobName = "Weekday release digest",
            deliveredAt = cronPrevActiveSec,
            preview = "17 checks passed. Three launch gates remained open.",
            unread = true,
        )

        genUiBoards.clear()
        genUiStates.clear()
        genUiBoards[DemoModeConstants.DEMO_GENUI_BOARD_ID] = DemoGatewaySeedData.buildGenUiBoardResponse()
        genUiStates[DemoModeConstants.DEMO_GENUI_BOARD_ID] = buildJsonObject {
            put("checklist_0", JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(1))))
        }

        skills.clear()
        skills += DemoGatewaySeedData.buildSkills()

        toolsets.clear()
        toolsets += DemoGatewaySeedData.buildToolsets()

        plugins.clear()
        plugins += DemoGatewaySeedData.buildPluginsHub()

        mcpServers.clear()
        mcpServers += DemoGatewaySeedData.buildMcpServers()

        cronJobs.clear()
        DemoGatewaySeedData.buildCronJobs(nowMs).forEach { cronJobs[it.id] = it }

        eventTriggers.clear()
        DemoGatewaySeedData.buildEventTriggers(nowMs).forEach { eventTriggers[it.id] = it }

        kanbanTasks.clear()
        DemoGatewaySeedData.buildKanbanTasks(nowMs).forEach { seed ->
            kanbanTasks[seed.card.id] = MutableKanbanTask(
                card = seed.card,
                comments = seed.comments.toMutableList(),
                runs = seed.runs.toMutableList(),
                logText = seed.logText,
            )
        }

        workspaceFiles.clear()
        workspaceFiles.putAll(DemoGatewaySeedData.buildWorkspaceFiles())
        val memDir = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/memories"
        workspaceFiles["$memDir/MEMORY.md"] = DemoWorkspaceFile(
            path = "$memDir/MEMORY.md",
            name = "MEMORY.md",
            isDirectory = false,
            language = "markdown",
            mimeType = "text/markdown",
            content = "# Demo Memory\n\n- 25% canary gate criteria: 30-min soak <= 42 ms p99.\n- Keep KPI tiles in two columns at 320dp.\n",
        )
        workspaceFiles["$memDir/USER.md"] = DemoWorkspaceFile(
            path = "$memDir/USER.md",
            name = "USER.md",
            isDirectory = false,
            language = "markdown",
            mimeType = "text/markdown",
            content = "# User Preferences\n\n- Prefer concise summaries and clickable file links.\n",
        )

        envVars.clear()
        envVars.putAll(DemoGatewaySeedData.buildEnvVars())

        configValues = DemoGatewaySeedData.buildConfigValues()
        rawConfigYaml = DemoGatewaySeedData.buildRawConfigYaml()

        rooms.clear()
        roomContexts.clear()
        roomEvents.clear()
        val roomSeed = DemoGatewaySeedData.buildSeededRoom(nowMs / 1_000.0)
        rooms[roomSeed.descriptor.roomId] = roomSeed.descriptor
        roomContexts[roomSeed.descriptor.roomId] = roomSeed.context
        roomEvents[roomSeed.descriptor.roomId] = roomSeed.events.toMutableList()
    }

    fun reset() {
        activeStreams.values.forEach { it.job?.cancel() }
        activeStreams.clear()
        synchronized(lock) {
            initialized = false
            profiles.clear()
            souls.clear()
            pinnedBoards.clear()
            approvalRulesByProfile.clear()
            sessions.clear()
            demoInboxItems.clear()
            genUiBoards.clear()
            genUiStates.clear()
            skills.clear()
            toolsets.clear()
            plugins.clear()
            mcpServers.clear()
            cronJobs.clear()
            eventTriggers.clear()
            kanbanTasks.clear()
            workspaceFiles.clear()
            envVars.clear()
            rooms.clear()
            roomContexts.clear()
            roomEvents.clear()
            stagedGitFiles.clear()
        }
    }

    fun buildGatewayReadyJson(): String {
        val payload = GatewayReadyPayload(
            changeEvents = true,
            replayEpoch = REPLAY_EPOCH,
            heartbeat = true,
            sessionAuthority = true,
            skinEtag = "demo-skin-1",
            resumedHandshake = true,
        )
        return HyloJson.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", GatewayEvent.EVENT_GATEWAY_READY)
                put("params", HyloJson.encodeToJsonElement(GatewayReadyPayload.serializer(), payload))
            },
        )
    }

    // ── HTTP Router for https://demo.hylo.invalid ────────────────────────────────────────────────

    fun handleHttpRequest(
        method: String,
        url: HttpUrl,
        requestBodyUtf8: String?,
    ): Pair<Int, String> = synchronized(lock) {
        ensureSeededLocked()
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        val m = method.uppercase()
        val nowMs = System.currentTimeMillis()
        val reqObj = parseJsonObjectOrNull(requestBodyUtf8)

        // /api/status
        if (m == "GET" && segments == listOf("api", "status")) {
            return@synchronized 200 to HyloJson.encodeToString(
                GatewayStatusResponse.serializer(),
                GatewayStatusResponse(
                    version = "1.21.0-demo",
                    gatewayRunning = true,
                    gatewayState = "running",
                    overall = "healthy",
                    authRequired = false,
                    authProviders = listOf("offline-demo"),
                    activeSessions = sessions.size,
                    activeAgents = profiles.size,
                    installId = DemoModeConstants.DEMO_MACHINE_ID,
                ),
            )
        }

        // /api/auth/* & /auth/native/*
        if (segments == listOf("api", "auth", "providers")) {
            return@synchronized 200 to HyloJson.encodeToString(AuthProvidersResponse.serializer(), AuthProvidersResponse())
        }
        if (segments == listOf("api", "auth", "me")) {
            return@synchronized 200 to HyloJson.encodeToString(
                AuthMeResponse.serializer(),
                AuthMeResponse(
                    userId = "demo-reviewer",
                    displayName = "Offline Demo Reviewer",
                    provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                ),
            )
        }
        if (m == "POST" && segments == listOf("api", "auth", "ws-ticket")) {
            return@synchronized 200 to HyloJson.encodeToString(
                WsTicketResponse.serializer(),
                WsTicketResponse(ticket = "demo-ws-ticket-local", ttlSeconds = 300),
            )
        }

        // GenUI Living Board: /api/plugins/hermes-genui/blocks/{id}[/state|/versions|/markdown]
        if (segments.size >= 5 && segments[0] == "api" && segments[1] == "plugins" && segments[2] == "hermes-genui" && segments[3] == "blocks") {
            val blockId = segments[4].lowercase()
            val tail = segments.getOrNull(5)
            val board = genUiBoards[blockId]
            when {
                m == "GET" && tail == null -> {
                    return@synchronized if (board != null) {
                        200 to HyloJson.encodeToString(GenUiBoardResponse.serializer(), board)
                    } else {
                        404 to """{"detail":"Demo board '$blockId' not found"}"""
                    }
                }
                m == "GET" && tail == "state" -> {
                    val stateObj = genUiStates[blockId] ?: JsonObject(emptyMap())
                    return@synchronized 200 to HyloJson.encodeToString(
                        GenUiBoardStatePayload.serializer(),
                        GenUiBoardStatePayload(state = stateObj),
                    )
                }
                m == "PUT" && tail == "state" -> {
                    val stateElem = (reqObj?.get("state") as? JsonObject) ?: reqObj ?: JsonObject(emptyMap())
                    genUiStates[blockId] = stateElem
                    return@synchronized 200 to HyloJson.encodeToString(
                        GenUiAckResponse.serializer(),
                        GenUiAckResponse(ok = true),
                    )
                }
                m == "GET" && tail == "versions" -> {
                    return@synchronized 200 to HyloJson.encodeToString(
                        GenUiVersionsResponse.serializer(),
                        GenUiVersionsResponse(
                            versions = listOf(
                                GenUiVersionEntry(version = 1, current = true),
                            ),
                        ),
                    )
                }
                m == "GET" && tail == "markdown" -> {
                    return@synchronized 200 to HyloJson.encodeToString(
                        GenUiMarkdownResponse.serializer(),
                        GenUiMarkdownResponse(
                            markdown = DemoGatewaySeedData.GENUI_BOARD_MARKDOWN_FALLBACK,
                        ),
                    )
                }
            }
        }

        // Profiles: /api/profiles*
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "profiles") {
            if (m == "GET" && segments.size == 2) {
                return@synchronized 200 to HyloJson.encodeToString(
                    ProfilesListResult.serializer(),
                    ProfilesListResult(profiles = profiles.values.toList(), installId = DemoModeConstants.DEMO_MACHINE_ID),
                )
            }
            if (m == "POST" && segments.size == 2) {
                val name = reqObj?.get("name")?.primitiveContentOrNull()?.trim().orEmpty().ifBlank { "demo-agent" }
                val desc = reqObj?.get("description")?.primitiveContentOrNull().orEmpty()
                val created = ProfileDescriptor(
                    name = name,
                    displayName = name.replaceFirstChar { it.uppercase() },
                    description = desc,
                    model = reqObj?.get("model")?.primitiveContentOrNull() ?: "demo-reasoner-large",
                    provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                    skillCount = 4,
                    gatewayRunning = true,
                )
                profiles[name] = created
                souls[name] = reqObj?.get("soul")?.primitiveContentOrNull() ?: "# $name\n\nDemo agent profile.\n"
                approvalRulesByProfile.putIfAbsent(name, DemoGatewaySeedData.buildApprovalRules().toMutableList())
                return@synchronized 200 to HyloJson.encodeToString(
                    ProfileCreateResponse.serializer(),
                    ProfileCreateResponse(ok = true, name = name, soulSet = true, modelSet = true),
                )
            }
            if (m == "POST" && segments == listOf("api", "profiles", "active")) {
                val name = reqObj?.get("name")?.primitiveContentOrNull().orEmpty().ifBlank { "default" }
                activeProfileName = name
                return@synchronized 200 to HyloJson.encodeToString(
                    ProfileActiveResponse.serializer(),
                    ProfileActiveResponse(ok = true, active = name, current = name),
                )
            }
            if (segments.size == 3) {
                val profileName = segments[2]
                if (m == "PATCH") {
                    val newName = reqObj?.get("new_name")?.primitiveContentOrNull()?.trim().orEmpty()
                    val existing = profiles.remove(profileName)
                    if (existing != null && newName.isNotEmpty()) {
                        profiles[newName] = existing.copy(name = newName, displayName = newName.replaceFirstChar { it.uppercase() })
                        souls[newName] = souls.remove(profileName).orEmpty()
                    }
                    return@synchronized 200 to HyloJson.encodeToString(
                        ProfileRenameResponse.serializer(),
                        ProfileRenameResponse(ok = true, name = newName.ifBlank { profileName }),
                    )
                }
                if (m == "DELETE") {
                    if (profileName != "default") {
                        profiles.remove(profileName)
                        souls.remove(profileName)
                    }
                    return@synchronized 200 to HyloJson.encodeToString(
                        ProfileDeleteResponse.serializer(),
                        ProfileDeleteResponse(ok = true, identitySettled = true),
                    )
                }
            }
            if (segments.size >= 4) {
                val profileName = segments[2]
                val action = segments[3]
                when {
                    m == "GET" && action == "soul" -> {
                        val content = souls[profileName].orEmpty()
                        return@synchronized 200 to HyloJson.encodeToString(
                            ProfileSoulResponse.serializer(),
                            ProfileSoulResponse(content = content, exists = content.isNotBlank()),
                        )
                    }
                    m == "PUT" && action == "soul" -> {
                        val content = reqObj?.get("content")?.primitiveContentOrNull().orEmpty()
                        souls[profileName] = content
                        return@synchronized 200 to okJson(DemoActionCopy.PROFILE_UPDATED)
                    }
                    m == "PUT" && action == "description" -> {
                        val desc = reqObj?.get("description")?.primitiveContentOrNull().orEmpty()
                        profiles[profileName]?.let { profiles[profileName] = it.copy(description = desc) }
                        return@synchronized 200 to HyloJson.encodeToString(
                            ProfileDescriptionUpdateResponse.serializer(),
                            ProfileDescriptionUpdateResponse(ok = true, description = desc),
                        )
                    }
                    m == "PUT" && action == "model" -> {
                        val prov = reqObj?.get("provider")?.primitiveContentOrNull() ?: DemoModeConstants.DEMO_AUTH_PROVIDER
                        val mod = reqObj?.get("model")?.primitiveContentOrNull() ?: "demo-reasoner-large"
                        profiles[profileName]?.let { profiles[profileName] = it.copy(provider = prov, model = mod) }
                        return@synchronized 200 to HyloJson.encodeToString(
                            ProfileModelUpdateResponse.serializer(),
                            ProfileModelUpdateResponse(ok = true, provider = prov, model = mod),
                        )
                    }
                    m == "POST" && action == "export" -> {
                        return@synchronized 200 to HyloJson.encodeToString(
                            ProfileExportResponse.serializer(),
                            ProfileExportResponse(ok = true, archive = "/home/demo/$profileName-demo-export.tar.gz"),
                        )
                    }
                    m == "PUT" && action == "pinned-board" -> {
                        val boardId = reqObj?.get("pinned_board_id")?.primitiveContentOrNull()
                        pinnedBoards[profileName] = boardId
                        return@synchronized 200 to okJson(DemoActionCopy.PROFILE_UPDATED)
                    }
                    action == "approval-rules" -> {
                        val list = approvalRulesByProfile.getOrPut(profileName) {
                            DemoGatewaySeedData.buildApprovalRules().toMutableList()
                        }
                        val sub = segments.getOrNull(4)
                        return@synchronized when {
                            m == "GET" && sub == null -> 200 to HyloJson.encodeToString(
                                ApprovalRulesListResponse.serializer(),
                                ApprovalRulesListResponse(rules = list.toList(), profile = profileName),
                            )
                            m == "POST" && sub == null -> {
                                val req = requestBodyUtf8?.let {
                                    runCatching { HyloJson.decodeFromString(ApprovalRuleUpsertRequest.serializer(), it) }.getOrNull()
                                }
                                val created = ApprovalRuleItem(
                                    id = "demo-rule-${seqCounter.incrementAndGet()}",
                                    effect = req?.effect ?: ApprovalRuleItem.EFFECT_ALWAYS_ALLOW,
                                    kind = req?.kind ?: ApprovalRuleItem.KIND_COMMAND,
                                    access = req?.access,
                                    pathGlob = req?.pathGlob,
                                    host = req?.host,
                                    commandPattern = req?.commandPattern,
                                    toolName = req?.toolName,
                                    context = req?.context ?: ApprovalRuleItem.CONTEXT_ANY,
                                    label = req?.label.orEmpty().ifBlank { "Demo guardrail rule" },
                                    enabled = req?.enabled ?: true,
                                )
                                list.add(0, created)
                                200 to HyloJson.encodeToString(
                                    ApprovalRuleMutationResponse.serializer(),
                                    ApprovalRuleMutationResponse(ok = true, rule = created, rules = list.toList()),
                                )
                            }
                            m == "POST" && sub == "compile" -> {
                                val plain = reqObj?.get("plain_english")?.primitiveContentOrNull().orEmpty()
                                val proposed = ApprovalRuleItem(
                                    id = "demo-compiled-${seqCounter.incrementAndGet()}",
                                    effect = ApprovalRuleItem.EFFECT_ASK_FIRST,
                                    kind = ApprovalRuleItem.KIND_COMMAND,
                                    commandPattern = plain.take(40).ifBlank { "*" },
                                    label = plain.ifBlank { "Compiled demo rule" },
                                    enabled = true,
                                )
                                200 to HyloJson.encodeToString(
                                    ApprovalRuleCompileResponse.serializer(),
                                    ApprovalRuleCompileResponse(proposedRules = listOf(proposed)),
                                )
                            }
                            m == "POST" && sub == "simulate" -> {
                                200 to HyloJson.encodeToString(
                                    ApprovalRuleSimulateResponse.serializer(),
                                    ApprovalRuleSimulateResponse(
                                        tier = "1",
                                        effect = ApprovalRuleItem.EFFECT_ASK_FIRST,
                                        reason = "Simulated in offline demo mode.",
                                    ),
                                )
                            }
                            m == "PUT" && sub != null -> {
                                val req = requestBodyUtf8?.let {
                                    runCatching { HyloJson.decodeFromString(ApprovalRuleUpsertRequest.serializer(), it) }.getOrNull()
                                }
                                val idx = list.indexOfFirst { it.id == sub }
                                val updated = if (idx >= 0) {
                                    list[idx].copy(
                                        effect = req?.effect ?: list[idx].effect,
                                        enabled = req?.enabled ?: list[idx].enabled,
                                        label = req?.label?.takeIf { it.isNotBlank() } ?: list[idx].label,
                                    ).also { list[idx] = it }
                                } else null
                                200 to HyloJson.encodeToString(
                                    ApprovalRuleMutationResponse.serializer(),
                                    ApprovalRuleMutationResponse(ok = true, rule = updated, rules = list.toList()),
                                )
                            }
                            m == "DELETE" && sub != null -> {
                                list.removeAll { it.id == sub }
                                200 to HyloJson.encodeToString(
                                    ApprovalRuleMutationResponse.serializer(),
                                    ApprovalRuleMutationResponse(ok = true, deleted = true, id = sub, rules = list.toList()),
                                )
                            }
                            else -> 200 to okJson(DemoActionCopy.APPROVAL_RULE_SAVED)
                        }
                    }
                }
            }
        }

        // Models & Credentials Pool
        if (m == "GET" && segments == listOf("api", "model", "options")) {
            return@synchronized 200 to HyloJson.encodeToString(ModelOptionsResult.serializer(), DemoGatewaySeedData.buildModelOptions())
        }
        if (m == "GET" && segments == listOf("api", "model", "info")) {
            val profile = url.queryParameter("profile")
            return@synchronized 200 to HyloJson.encodeToString(
                app.pixelmark.hylo.core.protocol.ModelInfoResponse.serializer(),
                DemoGatewaySeedData.buildModelInfo(profile),
            )
        }
        if (m == "GET" && segments == listOf("api", "model", "auxiliary")) {
            return@synchronized 200 to HyloJson.encodeToString(AuxiliaryModelsResponse.serializer(), DemoGatewaySeedData.buildAuxiliaryModels())
        }
        if (m == "POST" && segments == listOf("api", "model", "set")) {
            return@synchronized 200 to HyloJson.encodeToString(
                ModelSetResponse.serializer(),
                ModelSetResponse(
                    ok = true,
                    scope = reqObj?.get("scope")?.primitiveContentOrNull() ?: "main",
                    provider = reqObj?.get("provider")?.primitiveContentOrNull() ?: DemoModeConstants.DEMO_AUTH_PROVIDER,
                    model = reqObj?.get("model")?.primitiveContentOrNull() ?: "demo-reasoner-large",
                ),
            )
        }
        if (segments == listOf("api", "model", "moa")) {
            return@synchronized 200 to HyloJson.encodeToString(
                app.pixelmark.hylo.core.protocol.MoaConfigResponse.serializer(),
                DemoGatewaySeedData.buildMoaConfig(),
            )
        }
        if (segments.size >= 3 && segments[0] == "api" && segments[1] == "credentials" && segments[2] == "pool") {
            return@synchronized if (m == "GET") {
                200 to HyloJson.encodeToString(CredentialPoolResponse.serializer(), DemoGatewaySeedData.buildCredentialPool())
            } else {
                200 to HyloJson.encodeToString(
                    CredentialPoolMutationResponse.serializer(),
                    CredentialPoolMutationResponse(ok = true, provider = DemoModeConstants.DEMO_AUTH_PROVIDER, count = 1),
                )
            }
        }

        // Skills, Toolsets, Plugins, MCP
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "skills") {
            return@synchronized when {
                m == "GET" && segments.size == 2 -> 200 to HyloJson.encodeToString(ListSerializer(InstalledSkillItem.serializer()), skills)
                m == "PUT" && segments == listOf("api", "skills", "toggle") -> {
                    val name = reqObj?.get("name")?.primitiveContentOrNull()
                    val enabled = reqObj?.get("enabled")?.let { (it as? JsonPrimitive)?.booleanOrNull }
                    if (name != null && enabled != null) {
                        val idx = skills.indexOfFirst { it.name == name }
                        if (idx >= 0) skills[idx] = skills[idx].copy(enabled = enabled)
                    }
                    200 to okJson(DemoActionCopy.GENERIC_FALLBACK)
                }
                m == "PUT" && segments == listOf("api", "skills", "lock") -> 200 to okJson(DemoActionCopy.GENERIC_FALLBACK)
                m == "GET" && segments == listOf("api", "skills", "content") -> {
                    val name = url.queryParameter("name").orEmpty()
                    val item = skills.firstOrNull { it.name == name }
                    200 to HyloJson.encodeToString(
                        SkillContentResponse.serializer(),
                        SkillContentResponse(
                            name = name,
                            content = "# $name\n\n${item?.description ?: "Offline demo skill."}\n",
                            path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/skills/$name/SKILL.md",
                        ),
                    )
                }
                m == "POST" && segments.size == 2 -> {
                    val name = reqObj?.get("name")?.primitiveContentOrNull().orEmpty().ifBlank { "demo-skill" }
                    skills += InstalledSkillItem(name = name, description = "Created in offline demo memory.", provenance = "demo")
                    200 to HyloJson.encodeToString(SkillWriteResponse.serializer(), SkillWriteResponse(success = true, message = DemoActionCopy.GENERIC_FALLBACK))
                }
                m == "PUT" && segments == listOf("api", "skills", "content") ->
                    200 to HyloJson.encodeToString(SkillWriteResponse.serializer(), SkillWriteResponse(success = true, message = DemoActionCopy.GENERIC_FALLBACK))
                m == "GET" && segments == listOf("api", "skills", "hub", "official") ->
                    200 to HyloJson.encodeToString(SkillHubOfficialResponse.serializer(), SkillHubOfficialResponse())
                m == "GET" && segments == listOf("api", "skills", "hub", "search") ->
                    200 to HyloJson.encodeToString(SkillHubSearchResponse.serializer(), SkillHubSearchResponse())
                m == "GET" && segments == listOf("api", "skills", "hub", "updates") ->
                    200 to HyloJson.encodeToString(SkillHubUpdatesResponse.serializer(), SkillHubUpdatesResponse())
                else -> 200 to HyloJson.encodeToString(BackgroundActionStartResponse.serializer(), BackgroundActionStartResponse(ok = true, name = "skills-demo"))
            }
        }
        if (segments.size >= 3 && segments[0] == "api" && segments[1] == "tools" && segments[2] == "toolsets") {
            return@synchronized when {
                m == "GET" && segments.size == 3 -> 200 to HyloJson.encodeToString(ListSerializer(ToolsetSummaryItem.serializer()), toolsets)
                m == "PUT" && segments.size == 4 -> {
                    val target = segments[3]
                    val enabled = (reqObj?.get("enabled") as? JsonPrimitive)?.booleanOrNull ?: true
                    val idx = toolsets.indexOfFirst { it.name == target }
                    if (idx >= 0) toolsets[idx] = toolsets[idx].copy(enabled = enabled)
                    200 to HyloJson.encodeToString(ToolsetToggleResponse.serializer(), ToolsetToggleResponse(ok = true, name = target, enabled = enabled))
                }
                else -> 200 to okJson()
            }
        }
        if (m == "GET" && segments == listOf("api", "dashboard", "plugins", "hub")) {
            return@synchronized 200 to HyloJson.encodeToString(PluginsHubResponse.serializer(), PluginsHubResponse(plugins = plugins))
        }
        if (m == "POST" && segments.size == 5 && segments[0] == "api" && segments[1] == "dashboard" && segments[2] == "agent-plugins") {
            val name = segments[3]
            val enable = segments[4] == "enable"
            val idx = plugins.indexOfFirst { it.name == name }
            if (idx >= 0) plugins[idx] = plugins[idx].copy(enabled = enable, runtimeStatus = if (enable) "enabled" else "disabled")
            return@synchronized 200 to okJson(DemoActionCopy.GENERIC_FALLBACK)
        }
        if (segments.size >= 3 && segments[0] == "api" && segments[1] == "mcp" && segments[2] == "servers") {
            return@synchronized when {
                m == "GET" && segments.size == 3 -> 200 to HyloJson.encodeToString(McpServersListResponse.serializer(), McpServersListResponse(servers = mcpServers))
                m == "POST" && segments.size == 3 -> {
                    val name = reqObj?.get("name")?.primitiveContentOrNull().orEmpty().ifBlank { "demo-mcp" }
                    val item = McpServerConfigItem(name = name, url = reqObj?.get("url")?.primitiveContentOrNull(), enabled = true, source = "demo")
                    mcpServers += item
                    200 to HyloJson.encodeToString(McpServerConfigItem.serializer(), item)
                }
                m == "DELETE" && segments.size == 4 -> {
                    mcpServers.removeAll { it.name == segments[3] }
                    200 to okJson()
                }
                m == "PUT" && segments.size == 5 && segments[4] == "enabled" -> {
                    val name = segments[3]
                    val enabled = (reqObj?.get("enabled") as? JsonPrimitive)?.booleanOrNull ?: true
                    val idx = mcpServers.indexOfFirst { it.name == name }
                    if (idx >= 0) mcpServers[idx] = mcpServers[idx].copy(enabled = enabled)
                    200 to okJson()
                }
                m == "POST" && segments.size == 5 && segments[4] == "test" -> {
                    val tools: List<McpProbeTool> = DemoGatewaySeedData.buildMcpProbeTools(segments[3])
                    200 to HyloJson.encodeToString(McpServerTestResponse.serializer(), McpServerTestResponse(ok = true, tools = tools))
                }
                else -> 200 to okJson()
            }
        }

        // Cron Jobs, Blueprints & Runs (/api/cron/*)
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "cron") {
            when {
                m == "GET" && segments == listOf("api", "cron", "jobs") ->
                    return@synchronized 200 to HyloJson.encodeToString(ListSerializer(CronJobItem.serializer()), cronJobs.values.toList())
                m == "POST" && segments == listOf("api", "cron", "jobs") -> {
                    val req = requestBodyUtf8?.let { runCatching { HyloJson.decodeFromString(CronJobCreateRequest.serializer(), it) }.getOrNull() }
                    val id = "demo-cron-${seqCounter.incrementAndGet()}"
                    val job = CronJobItem(
                        id = id,
                        name = req?.name?.ifBlank { "Custom demo routine" } ?: "Custom demo routine",
                        prompt = req?.prompt.orEmpty(),
                        scheduleDisplay = req?.schedule.orEmpty().ifBlank { "Daily" },
                        enabled = !(req?.paused ?: false),
                        state = if (req?.paused == true) "paused" else "scheduled",
                        deliver = JsonPrimitive("Unified Inbox"),
                        timezone = "America/New_York",
                        profile = url.queryParameter("profile") ?: "default",
                        profileName = url.queryParameter("profile") ?: "default",
                    )
                    cronJobs[id] = job
                    return@synchronized 200 to HyloJson.encodeToString(CronJobItem.serializer(), job)
                }
                segments.size == 4 && segments[2] == "jobs" && m == "PUT" -> {
                    val jobId = segments[3]
                    val existing = cronJobs[jobId] ?: return@synchronized 404 to """{"detail":"Job not found"}"""
                    val updates = reqObj?.get("updates") as? JsonObject
                    val next = existing.copy(
                        name = updates?.get("name")?.primitiveContentOrNull() ?: existing.name,
                        prompt = updates?.get("prompt")?.primitiveContentOrNull() ?: existing.prompt,
                    )
                    cronJobs[jobId] = next
                    return@synchronized 200 to HyloJson.encodeToString(CronJobItem.serializer(), next)
                }
                segments.size == 4 && segments[2] == "jobs" && m == "DELETE" -> {
                    cronJobs.remove(segments[3])
                    return@synchronized 200 to okJson(DemoActionCopy.ROUTINE_SCHEDULE_UPDATED)
                }
                segments.size == 5 && segments[2] == "jobs" -> {
                    val jobId = segments[3]
                    val action = segments[4]
                    val existing = cronJobs[jobId] ?: DemoGatewaySeedData.buildCronJobs(nowMs).first()
                    return@synchronized when {
                        m == "POST" && action == "pause" -> {
                            val updated = existing.copy(enabled = false, state = "paused")
                            cronJobs[jobId] = updated
                            200 to HyloJson.encodeToString(CronJobItem.serializer(), updated)
                        }
                        m == "POST" && action == "resume" -> {
                            val updated = existing.copy(enabled = true, state = "scheduled")
                            cronJobs[jobId] = updated
                            200 to HyloJson.encodeToString(CronJobItem.serializer(), updated)
                        }
                        m == "POST" && action == "trigger" -> {
                            val updated = existing.copy(lastStatus = "ok")
                            cronJobs[jobId] = updated
                            200 to HyloJson.encodeToString(
                                CronJobItem.serializer(),
                                updated.copy(message = DemoActionCopy.ROUTINE_COMPLETED),
                            )
                        }
                        m == "POST" && action == "cancel" ->
                            200 to HyloJson.encodeToString(CronCancelResponse.serializer(), CronCancelResponse(success = true, cancelled = true, jobId = jobId))
                        m == "GET" && action == "runs" ->
                            200 to HyloJson.encodeToString(CronRunsResponse.serializer(), CronRunsResponse(runs = DemoGatewaySeedData.buildCronRuns(jobId, nowMs)))
                        else -> 200 to okJson()
                    }
                }
                m == "GET" && segments == listOf("api", "cron", "delivery-targets") ->
                    return@synchronized 200 to HyloJson.encodeToString(CronDeliveryTargetsResponse.serializer(), CronDeliveryTargetsResponse(targets = DemoGatewaySeedData.buildDeliveryTargets()))
                m == "GET" && segments == listOf("api", "cron", "blueprints") ->
                    return@synchronized 200 to HyloJson.encodeToString(CronBlueprintsResponse.serializer(), CronBlueprintsResponse(blueprints = DemoGatewaySeedData.buildBlueprints()))
                m == "POST" && segments == listOf("api", "cron", "blueprints", "instantiate") -> {
                    val key = reqObj?.get("blueprint")?.primitiveContentOrNull().orEmpty()
                    val bp = DemoGatewaySeedData.buildBlueprints().firstOrNull { it.key == key } ?: DemoGatewaySeedData.buildBlueprints().first()
                    val id = "demo-cron-${seqCounter.incrementAndGet()}"
                    val job = CronJobItem(
                        id = id,
                        name = bp.title,
                        prompt = bp.prefill?.prompt ?: bp.description,
                        scheduleDisplay = bp.scheduleHuman.ifBlank { bp.schedule },
                        enabled = true,
                        state = "scheduled",
                        deliver = JsonPrimitive("Unified Inbox"),
                        timezone = "America/New_York",
                        profile = url.queryParameter("profile") ?: "default",
                        profileName = url.queryParameter("profile") ?: "default",
                    )
                    cronJobs[id] = job
                    return@synchronized 200 to HyloJson.encodeToString(CronJobItem.serializer(), job)
                }
            }
        }

        // Event Triggers (/api/triggers/*)
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "triggers") {
            return@synchronized when {
                m == "GET" && segments.size == 2 ->
                    200 to HyloJson.encodeToString(EventTriggersListResponse.serializer(), EventTriggersListResponse(triggers = eventTriggers.values.toList()))
                m == "POST" && segments.size == 2 -> {
                    val id = "demo-trigger-${seqCounter.incrementAndGet()}"
                    val item = EventTriggerItem(
                        id = id,
                        name = reqObj?.get("name")?.primitiveContentOrNull().orEmpty().ifBlank { "Demo trigger" },
                        source = reqObj?.get("source")?.primitiveContentOrNull() ?: EventTriggerItem.SOURCE_WEBHOOK,
                        profile = reqObj?.get("profile")?.primitiveContentOrNull() ?: "default",
                        prompt = reqObj?.get("prompt")?.primitiveContentOrNull().orEmpty(),
                    )
                    eventTriggers[id] = item
                    200 to HyloJson.encodeToString(EventTriggerItem.serializer(), item)
                }
                segments.size == 3 && m == "PUT" -> {
                    val id = segments[2]
                    val existing = eventTriggers[id] ?: return@synchronized 404 to """{"detail":"Trigger not found"}"""
                    val next = existing.copy(name = reqObj?.get("name")?.primitiveContentOrNull() ?: existing.name)
                    eventTriggers[id] = next
                    200 to HyloJson.encodeToString(EventTriggerItem.serializer(), next)
                }
                segments.size == 3 && m == "DELETE" -> {
                    eventTriggers.remove(segments[2])
                    200 to okJson()
                }
                segments.size == 4 -> {
                    val id = segments[2]
                    val action = segments[3]
                    val existing = eventTriggers[id] ?: DemoGatewaySeedData.buildEventTriggers(nowMs).first()
                    when {
                        m == "POST" && action == "pause" -> {
                            val next = existing.copy(enabled = false)
                            eventTriggers[id] = next
                            200 to HyloJson.encodeToString(EventTriggerItem.serializer(), next)
                        }
                        m == "POST" && action == "resume" -> {
                            val next = existing.copy(enabled = true)
                            eventTriggers[id] = next
                            200 to HyloJson.encodeToString(EventTriggerItem.serializer(), next)
                        }
                        m == "POST" && action == "test" -> 200 to HyloJson.encodeToString(
                            EventTriggerTestResponse.serializer(),
                            EventTriggerTestResponse(
                                matched = true,
                                renderedPrompt = existing.prompt,
                                reason = DemoActionCopy.ROUTINE_COMPLETED,
                            ),
                        )
                        m == "GET" && action == "deliveries" -> 200 to HyloJson.encodeToString(
                            EventTriggerDeliveriesResponse.serializer(),
                            EventTriggerDeliveriesResponse(deliveries = DemoGatewaySeedData.buildTriggerDeliveries(id, nowMs)),
                        )
                        m == "POST" && action == "rotate-secret" -> 200 to HyloJson.encodeToString(
                            EventTriggerRotateSecretResponse.serializer(),
                            EventTriggerRotateSecretResponse(signingSecret = DemoActionCopy.ENV_PLACEHOLDER_SECRET),
                        )
                        else -> 200 to okJson()
                    }
                }
                else -> 200 to okJson()
            }
        }

        // Kanban (/api/plugins/kanban/*)
        if (segments.size >= 3 && segments[0] == "api" && segments[1] == "plugins" && segments[2] == "kanban") {
            val tail = segments.drop(3)
            when {
                m == "GET" && tail == listOf("boards") -> {
                    val counts = kanbanTasks.values.groupingBy { it.card.status }.eachCount()
                    val meta = DemoGatewaySeedData.buildKanbanBoardMeta().copy(counts = counts, total = kanbanTasks.size)
                    return@synchronized 200 to HyloJson.encodeToString(
                        KanbanBoardsResponse.serializer(),
                        KanbanBoardsResponse(boards = listOf(meta), current = meta.slug),
                    )
                }
                m == "POST" && tail == listOf("boards") -> {
                    val meta = DemoGatewaySeedData.buildKanbanBoardMeta()
                    return@synchronized 200 to HyloJson.encodeToString(
                        KanbanCreateBoardResponse.serializer(),
                        KanbanCreateBoardResponse(board = meta, current = meta.slug),
                    )
                }
                m == "POST" && tail.size == 3 && tail[0] == "boards" && tail[2] == "switch" ->
                    return@synchronized 200 to HyloJson.encodeToString(
                        KanbanSwitchBoardResponse.serializer(),
                        KanbanSwitchBoardResponse(current = tail[1]),
                    )
                m == "GET" && tail == listOf("workflow") ->
                    return@synchronized 200 to HyloJson.encodeToString(
                        KanbanWorkflowResponse.serializer(),
                        DemoGatewaySeedData.buildKanbanWorkflow(),
                    )
                m == "GET" && tail == listOf("board") -> {
                    val order = listOf("todo", "ready", "running", "review", "done")
                    val columns = order.map { status ->
                        KanbanColumnSnapshot(
                            name = status,
                            tasks = kanbanTasks.values.map { it.card }.filter { it.status == status },
                        )
                    }
                    return@synchronized 200 to HyloJson.encodeToString(
                        KanbanBoardSnapshotResponse.serializer(),
                        KanbanBoardSnapshotResponse(
                            columns = columns,
                            assignees = listOf("default", "research", "ops", "design"),
                            latestEventId = seqCounter.get(),
                            now = nowMs / 1_000L,
                        ),
                    )
                }
                m == "POST" && tail == listOf("tasks") -> {
                    val id = "demo-task-${seqCounter.incrementAndGet()}"
                    val card = KanbanTaskCard(
                        id = id,
                        title = reqObj?.get("title")?.primitiveContentOrNull().orEmpty().ifBlank { "New demo task" },
                        body = reqObj?.get("body")?.primitiveContentOrNull(),
                        assignee = reqObj?.get("assignee")?.primitiveContentOrNull() ?: "default",
                        status = "todo",
                        priority = reqObj?.get("priority")?.let { (it as? JsonPrimitive)?.intOrNull } ?: 1,
                        createdAt = JsonPrimitive(nowMs / 1_000.0),
                    )
                    kanbanTasks[id] = MutableKanbanTask(card, mutableListOf(), mutableListOf(), "Created in offline demo memory.")
                    return@synchronized 200 to HyloJson.encodeToString(
                        KanbanTaskMutationResponse.serializer(),
                        KanbanTaskMutationResponse(task = card),
                    )
                }
                tail.size == 2 && tail[0] == "tasks" -> {
                    val taskId = tail[1]
                    val task = kanbanTasks[taskId] ?: return@synchronized 404 to """{"detail":"Task not found"}"""
                    return@synchronized when (m) {
                        "GET" -> 200 to HyloJson.encodeToString(
                            KanbanTaskDetailResponse.serializer(),
                            KanbanTaskDetailResponse(
                                task = task.card,
                                comments = task.comments.toList(),
                                runs = task.runs.toList(),
                            ),
                        )
                        "PATCH" -> {
                            val nextStatus = reqObj?.get("status")?.primitiveContentOrNull() ?: task.card.status
                            val nextTitle = reqObj?.get("title")?.primitiveContentOrNull() ?: task.card.title
                            val nextBody = reqObj?.get("body")?.primitiveContentOrNull() ?: task.card.body
                            val nextAssignee = reqObj?.get("assignee")?.primitiveContentOrNull() ?: task.card.assignee
                            val nextPriority = reqObj?.get("priority")?.let { (it as? JsonPrimitive)?.intOrNull } ?: task.card.priority
                            task.card = task.card.copy(
                                status = nextStatus,
                                title = nextTitle,
                                body = nextBody,
                                assignee = nextAssignee,
                                priority = nextPriority,
                            )
                            200 to HyloJson.encodeToString(KanbanTaskMutationResponse.serializer(), KanbanTaskMutationResponse(task = task.card))
                        }
                        "DELETE" -> {
                            kanbanTasks.remove(taskId)
                            200 to HyloJson.encodeToString(KanbanDeleteTaskResponse.serializer(), KanbanDeleteTaskResponse(deleted = true, taskId = taskId))
                        }
                        else -> 200 to okJson()
                    }
                }
                tail.size == 3 && tail[0] == "tasks" -> {
                    val taskId = tail[1]
                    val task = kanbanTasks[taskId] ?: return@synchronized 404 to """{"detail":"Task not found"}"""
                    return@synchronized when {
                        m == "POST" && tail[2] == "comments" -> {
                            val comment = KanbanCommentItem(
                                id = seqCounter.incrementAndGet(),
                                taskId = taskId,
                                author = reqObj?.get("author")?.primitiveContentOrNull() ?: "Reviewer",
                                body = reqObj?.get("body")?.primitiveContentOrNull().orEmpty(),
                                createdAt = JsonPrimitive(nowMs / 1_000.0),
                            )
                            task.comments += comment
                            task.card = task.card.copy(commentCount = task.comments.size)
                            200 to HyloJson.encodeToString(KanbanCommentItem.serializer(), comment)
                        }
                        m == "GET" && tail[2] == "log" -> 200 to HyloJson.encodeToString(
                            KanbanTaskLogResponse.serializer(),
                            KanbanTaskLogResponse(
                                taskId = taskId,
                                exists = true,
                                sizeBytes = task.logText.toByteArray().size.toLong(),
                                content = task.logText,
                            ),
                        )
                        else -> 200 to okJson()
                    }
                }
                m == "POST" && tail == listOf("dispatch") ->
                    return@synchronized 200 to HyloJson.encodeToString(KanbanDispatchResponse.serializer(), KanbanDispatchResponse())
            }
        }

        // Host Workspace Files (/api/fs/*, /api/files/*)
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "fs") {
            return@synchronized when (segments.getOrNull(2)) {
                "default-cwd" -> 200 to HyloJson.encodeToString(
                    FsDefaultCwdResponse.serializer(),
                    FsDefaultCwdResponse(cwd = DemoModeConstants.DEMO_WORKSPACE_ROOT, branch = gitBranch),
                )
                "git-root" -> 200 to HyloJson.encodeToString(
                    FsGitRootResponse.serializer(),
                    FsGitRootResponse(root = DemoModeConstants.DEMO_WORKSPACE_ROOT),
                )
                "list" -> {
                    val dirPath = (url.queryParameter("path") ?: DemoModeConstants.DEMO_WORKSPACE_ROOT).trimEnd('/')
                    val entries = listWorkspaceChildren(dirPath).map {
                        FsListEntry(name = it.name, path = it.path, isDirectory = it.isDirectory)
                    }
                    200 to HyloJson.encodeToString(FsListResponse.serializer(), FsListResponse(entries = entries))
                }
                "read-data-url" -> {
                    val filePath = url.queryParameter("path").orEmpty()
                    val file = workspaceFiles[filePath]
                    if (file == null || file.isDirectory) {
                        404 to """{"detail":"Demo file not found: $filePath"}"""
                    } else {
                        val b64 = java.util.Base64.getEncoder().encodeToString(file.content.toByteArray(Charsets.UTF_8))
                        val mime = file.mimeType.ifBlank { "text/plain" }
                        200 to HyloJson.encodeToString(
                            GatewayFsDataUrlResponse.serializer(),
                            GatewayFsDataUrlResponse(dataUrl = "data:$mime;base64,$b64"),
                        )
                    }
                }
                "download" -> {
                    val filePath = url.queryParameter("path").orEmpty()
                    val file = workspaceFiles[filePath]
                    if (file == null || file.isDirectory) {
                        404 to """{"detail":"Demo file not found: $filePath"}"""
                    } else {
                        200 to file.content
                    }
                }
                "read-text" -> {
                    val filePath = url.queryParameter("path").orEmpty()
                    val file = workspaceFiles[filePath]
                    if (file == null || file.isDirectory) {
                        404 to """{"detail":"Demo file not found: $filePath"}"""
                    } else {
                        200 to HyloJson.encodeToString(
                            FsReadTextResponse.serializer(),
                            FsReadTextResponse(
                                binary = false,
                                byteSize = file.content.toByteArray().size.toLong(),
                                language = file.language,
                                mimeType = file.mimeType,
                                path = file.path,
                                text = file.content,
                            ),
                        )
                    }
                }
                "write-text" -> {
                    val path = reqObj?.get("path")?.primitiveContentOrNull().orEmpty()
                    val content = reqObj?.get("content")?.primitiveContentOrNull().orEmpty()
                    val existing = workspaceFiles[path]
                    val name = path.substringAfterLast('/')
                    workspaceFiles[path] = (existing ?: DemoWorkspaceFile(path = path, name = name, isDirectory = false)).apply {
                        this.content = content
                    }
                    200 to HyloJson.encodeToString(
                        FsWriteTextResponse.serializer(),
                        FsWriteTextResponse(ok = true, path = path, byteSize = content.toByteArray().size.toLong()),
                    )
                }
                "rename" -> {
                    val oldPath = reqObj?.get("path")?.primitiveContentOrNull().orEmpty()
                    val newName = reqObj?.get("name")?.primitiveContentOrNull().orEmpty()
                    val parent = oldPath.substringBeforeLast('/', DemoModeConstants.DEMO_WORKSPACE_ROOT)
                    val newPath = "$parent/$newName"
                    val old = workspaceFiles.remove(oldPath)
                    if (old != null) {
                        workspaceFiles[newPath] = old.copy(path = newPath, name = newName)
                    }
                    200 to HyloJson.encodeToString(FsRenameResponse.serializer(), FsRenameResponse(ok = true, path = newPath))
                }
                else -> 200 to okJson()
            }
        }
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "files") {
            return@synchronized when {
                m == "GET" && segments.size == 2 -> {
                    val dirPath = (url.queryParameter("path") ?: DemoModeConstants.DEMO_WORKSPACE_ROOT).trimEnd('/')
                    val entries = listWorkspaceChildren(dirPath).map {
                        ManagedFileEntry(
                            name = it.name,
                            path = it.path,
                            isDirectory = it.isDirectory,
                            size = if (it.isDirectory) null else it.content.toByteArray().size.toLong(),
                            mimeType = if (it.isDirectory) null else it.mimeType,
                        )
                    }
                    val parent = if (dirPath == DemoModeConstants.DEMO_WORKSPACE_ROOT) null else dirPath.substringBeforeLast('/')
                    200 to HyloJson.encodeToString(
                        ManagedFilesListResponse.serializer(),
                        ManagedFilesListResponse(
                            path = dirPath,
                            parent = parent,
                            entries = entries,
                            root = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                            lockedRoot = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                        ),
                    )
                }
                m == "POST" && segments == listOf("api", "files", "mkdir") -> {
                    val path = reqObj?.get("path")?.primitiveContentOrNull().orEmpty().trimEnd('/')
                    val entry = DemoWorkspaceFile(path = path, name = path.substringAfterLast('/'), isDirectory = true)
                    workspaceFiles[path] = entry
                    200 to HyloJson.encodeToString(
                        ManagedFileMutationResponse.serializer(),
                        ManagedFileMutationResponse(ok = true, path = path),
                    )
                }
                m == "DELETE" && segments.size == 2 -> {
                    val path = reqObj?.get("path")?.primitiveContentOrNull() ?: url.queryParameter("path").orEmpty()
                    workspaceFiles.remove(path)
                    200 to HyloJson.encodeToString(
                        ManagedFileMutationResponse.serializer(),
                        ManagedFileMutationResponse(ok = true, path = path),
                    )
                }
                else -> 200 to HyloJson.encodeToString(
                    ManagedFileMutationResponse.serializer(),
                    ManagedFileMutationResponse(ok = true, path = DemoModeConstants.DEMO_WORKSPACE_ROOT),
                )
            }
        }

        // Git (/api/git/*)
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "git") {
            val tail = segments.drop(2)
            return@synchronized when {
                tail == listOf("status") -> {
                    val base = DemoGatewaySeedData.buildGitStatus()
                    val files = base.files.map { f -> f.copy(staged = f.path in stagedGitFiles, unstaged = f.path !in stagedGitFiles) }
                    200 to HyloJson.encodeToString(
                        GitStatusResponse.serializer(),
                        base.copy(
                            branch = gitBranch,
                            staged = files.count { it.staged },
                            unstaged = files.count { it.unstaged },
                            files = files,
                        ),
                    )
                }
                tail == listOf("branches") -> 200 to HyloJson.encodeToString(
                    GitBranchesResponse.serializer(),
                    GitBranchesResponse(branches = DemoGatewaySeedData.buildGitBranches().map { it.copy(checkedOut = it.name == gitBranch) }),
                )
                tail == listOf("worktrees") -> 200 to HyloJson.encodeToString(
                    GitWorktreesResponse.serializer(),
                    GitWorktreesResponse(worktrees = DemoGatewaySeedData.buildGitWorktrees()),
                )
                tail == listOf("review", "files") -> 200 to HyloJson.encodeToString(
                    GitReviewListResponse.serializer(),
                    GitReviewListResponse(files = DemoGatewaySeedData.buildGitReviewFiles(), base = "main"),
                )
                tail == listOf("review", "diff") -> 200 to HyloJson.encodeToString(
                    GitDiffResponse.serializer(),
                    GitDiffResponse(diff = DemoGatewaySeedData.DEMO_GIT_DIFF),
                )
                tail == listOf("review", "stage") -> {
                    stagedGitFiles += reqObj?.get("file")?.primitiveContentOrNull() ?: "docs/architecture.md"
                    200 to okJson()
                }
                tail == listOf("review", "unstage") -> {
                    val f = reqObj?.get("file")?.primitiveContentOrNull()
                    if (f == null) stagedGitFiles.clear() else stagedGitFiles.remove(f)
                    200 to okJson()
                }
                tail == listOf("review", "revert") -> 200 to okJson()
                tail == listOf("review", "commit") -> {
                    stagedGitFiles.clear()
                    200 to okJson(DemoActionCopy.GIT_COMMIT_CREATED)
                }
                tail == listOf("review", "push") -> 200 to okJson(DemoActionCopy.GIT_PUSH_SIMULATED)
                tail == listOf("review", "ship-info") -> 200 to HyloJson.encodeToString(
                    GitShipInfoResponse.serializer(),
                    GitShipInfoResponse(
                        ghReady = false,
                        pr = GitShipPrSummary(url = "${DemoModeConstants.DEMO_BASE_URL}/pulls/42", state = "OPEN", number = 42),
                    ),
                )
                tail == listOf("review", "pr-list") -> 200 to HyloJson.encodeToString(
                    GitPrListResponse.serializer(),
                    GitPrListResponse(ghReady = false, prs = DemoGatewaySeedData.buildGitPrs()),
                )
                tail == listOf("review", "create-pr") -> 200 to HyloJson.encodeToString(
                    GitCreatePrResponse.serializer(),
                    GitCreatePrResponse(url = "${DemoModeConstants.DEMO_BASE_URL}/pulls/42"),
                )
                tail == listOf("branch", "switch") -> {
                    val target = reqObj?.get("branch")?.primitiveContentOrNull().orEmpty().ifBlank { "main" }
                    gitBranch = target
                    200 to HyloJson.encodeToString(GitBranchSwitchResponse.serializer(), GitBranchSwitchResponse(branch = target))
                }
                tail == listOf("worktree", "add") -> {
                    val branch = reqObj?.get("branch")?.primitiveContentOrNull() ?: "demo-worktree"
                    200 to HyloJson.encodeToString(
                        GitWorktreeAddResponse.serializer(),
                        GitWorktreeAddResponse(path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/.worktrees/$branch", branch = branch, repoRoot = DemoModeConstants.DEMO_WORKSPACE_ROOT),
                    )
                }
                tail == listOf("worktree", "remove") -> 200 to HyloJson.encodeToString(
                    GitWorktreeRemoveResponse.serializer(),
                    GitWorktreeRemoveResponse(removed = reqObj?.get("worktreePath")?.primitiveContentOrNull().orEmpty()),
                )
                else -> 200 to okJson()
            }
        }

        // Memory, Learning Graph & Curator
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "memory") {
            return@synchronized when {
                m == "GET" && segments.size == 2 -> 200 to HyloJson.encodeToString(MemoryStatusResponse.serializer(), DemoGatewaySeedData.buildMemoryStatus())
                m == "PUT" && segments.getOrNull(2) == "provider" -> 200 to HyloJson.encodeToString(MemoryProviderSelectResponse.serializer(), MemoryProviderSelectResponse(ok = true, active = "built-in"))
                m == "POST" && segments.getOrNull(2) == "reset" -> 200 to HyloJson.encodeToString(MemoryResetResponse.serializer(), MemoryResetResponse(ok = true, deleted = listOf("demo-memory")))
                else -> 200 to okJson()
            }
        }
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "learning") {
            return@synchronized when (segments.getOrNull(2)) {
                "graph" -> 200 to HyloJson.encodeToString(LearningGraphResponse.serializer(), DemoGatewaySeedData.buildLearningGraph(nowMs))
                "node" -> if (m == "GET") {
                    val id = url.queryParameter("id").orEmpty()
                    val entry = DemoGatewaySeedData.buildLearningGraph(nowMs).nodes.firstOrNull { it.id == id }
                    200 to HyloJson.encodeToString(
                        LearningNodeReadResponse.serializer(),
                        LearningNodeReadResponse(
                            ok = true,
                            id = id,
                            label = entry?.label ?: id,
                            content = "Offline demo learning fixture for ${entry?.label ?: id}.",
                        ),
                    )
                } else {
                    200 to okJson()
                }
                else -> 200 to okJson()
            }
        }
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "curator") {
            return@synchronized when {
                m == "GET" && segments.size == 2 -> 200 to HyloJson.encodeToString(CuratorStatusResponse.serializer(), DemoGatewaySeedData.buildCuratorStatus(nowMs).copy(paused = curatorPaused))
                m == "PUT" && segments.getOrNull(2) == "paused" -> {
                    curatorPaused = (reqObj?.get("paused") as? JsonPrimitive)?.booleanOrNull ?: !curatorPaused
                    200 to HyloJson.encodeToString(CuratorPauseResponse.serializer(), CuratorPauseResponse(ok = true, paused = curatorPaused))
                }
                else -> 200 to HyloJson.encodeToString(BackgroundActionStartResponse.serializer(), BackgroundActionStartResponse(ok = true, name = "curator-demo"))
            }
        }

        // Config & Env
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "config") {
            return@synchronized when {
                segments == listOf("api", "config", "schema") -> 200 to HyloJson.encodeToString(ConfigSchemaResponse.serializer(), DemoGatewaySeedData.buildConfigSchema())
                segments == listOf("api", "config", "issues") -> 200 to HyloJson.encodeToString(ConfigIssuesResponse.serializer(), ConfigIssuesResponse())
                segments == listOf("api", "config", "raw") && m == "GET" -> 200 to HyloJson.encodeToString(
                    RawConfigResponse.serializer(),
                    RawConfigResponse(yaml = rawConfigYaml, path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/config.yaml"),
                )
                segments == listOf("api", "config", "raw") && m == "PUT" -> {
                    reqObj?.get("yaml_text")?.primitiveContentOrNull()?.let { rawConfigYaml = it }
                    200 to okJson(DemoActionCopy.RAW_YAML_SAVED)
                }
                m == "GET" && segments.size == 2 -> 200 to HyloJson.encodeToString(JsonObject.serializer(), configValues)
                m == "PUT" && segments.size == 2 -> {
                    val patch = reqObj?.get("config") as? JsonObject
                    if (patch != null) {
                        configValues = mergeJsonObjects(configValues, patch)
                    }
                    200 to okJson(DemoActionCopy.CONFIG_SCHEMA_SAVED)
                }
                else -> 200 to okJson()
            }
        }
        if (segments.size >= 2 && segments[0] == "api" && segments[1] == "env") {
            return@synchronized when {
                m == "GET" && segments.size == 2 -> 200 to HyloJson.encodeToString(MapSerializer(String.serializer(), EnvVarEntry.serializer()), envVars)
                m == "PUT" && segments.size == 2 -> {
                    val key = reqObj?.get("key")?.primitiveContentOrNull().orEmpty().trim()
                    if (key.isNotEmpty()) {
                        envVars[key] = EnvVarEntry(
                            isSet = true,
                            redactedValue = "demo-placeholder",
                            description = DemoActionCopy.ENV_REVEAL_NOTE,
                            category = "demo",
                            isPassword = true,
                            provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                            providerLabel = "Offline Demo",
                            custom = true,
                        )
                    }
                    200 to HyloJson.encodeToString(EnvVarUpdateResponse.serializer(), EnvVarUpdateResponse(ok = true, key = key))
                }
                m == "DELETE" && segments.size == 2 -> {
                    val key = reqObj?.get("key")?.primitiveContentOrNull().orEmpty()
                    val removed = envVars.remove(key) != null
                    200 to HyloJson.encodeToString(EnvVarDeleteResponse.serializer(), EnvVarDeleteResponse(ok = true, key = key, removed = removed))
                }
                m == "POST" && segments == listOf("api", "env", "reveal") -> {
                    val key = reqObj?.get("key")?.primitiveContentOrNull().orEmpty()
                    200 to HyloJson.encodeToString(
                        EnvVarRevealResponse.serializer(),
                        EnvVarRevealResponse(key = key, value = DemoActionCopy.ENV_PLACEHOLDER_SECRET),
                    )
                }
                else -> 200 to okJson()
            }
        }

        // Analytics, Logs, Ops & Update
        if (m == "GET" && segments == listOf("api", "analytics", "usage")) {
            val days = url.queryParameter("days")?.toIntOrNull() ?: 30
            return@synchronized 200 to HyloJson.encodeToString(
                AnalyticsUsageResponse.serializer(),
                DemoGatewaySeedData.buildUsageAnalytics(days, nowMs),
            )
        }
        if (m == "GET" && segments == listOf("api", "logs")) {
            val level = url.queryParameter("level")
            val search = url.queryParameter("search")
            val filtered = DemoGatewaySeedData.buildHostLogs(nowMs).filter { line ->
                val levelOk = level.isNullOrBlank() || level.equals("ALL", ignoreCase = true) || line.contains(level, ignoreCase = true)
                val searchOk = search.isNullOrBlank() || line.contains(search, ignoreCase = true)
                levelOk && searchOk
            }
            return@synchronized 200 to HyloJson.encodeToString(
                HostLogsResponse.serializer(),
                HostLogsResponse(file = url.queryParameter("file") ?: "agent", lines = filtered),
            )
        }
        if (m == "POST" && segments == listOf("api", "ops", "doctor")) {
            return@synchronized 200 to HyloJson.encodeToString(
                BackgroundActionStartResponse.serializer(),
                BackgroundActionStartResponse(ok = true, name = "ops-doctor"),
            )
        }
        if (m == "POST" && segments == listOf("api", "ops", "security-audit")) {
            return@synchronized 200 to HyloJson.encodeToString(
                BackgroundActionStartResponse.serializer(),
                BackgroundActionStartResponse(ok = true, name = "ops-security-audit"),
            )
        }
        if (m == "GET" && segments.size == 4 && segments[0] == "api" && segments[1] == "actions" && segments[3] == "status") {
            val actionName = segments[2]
            val lines = when (actionName) {
                "ops-doctor" -> listOf(
                    "Doctor check (offline demo simulation)",
                    "  [OK] Local demo sandbox active (0 network sockets)",
                    "  [OK] 4 profiles, 5 sessions, GenUI board d0000001 verified",
                    "  [OK] 0 host services modified",
                )
                "ops-security-audit" -> listOf(
                    "Security audit (offline demo simulation)",
                    "  [OK] DNS kill-switch active",
                    "  [OK] 0 Keystore secrets written for __hylo_demo__",
                    "  [OK] Cleartext traffic blocked",
                )
                else -> listOf(DemoActionCopy.GENERIC_FALLBACK)
            }
            return@synchronized 200 to HyloJson.encodeToString(
                BackgroundActionStatusResponse.serializer(),
                BackgroundActionStatusResponse(name = actionName, running = false, exitCode = 0, lines = lines),
            )
        }
        if (segments.size >= 3 && segments[0] == "api" && segments[1] == "hermes" && segments[2] == "update") {
            return@synchronized when {
                m == "GET" && segments.getOrNull(3) == "check" ->
                    200 to HyloJson.encodeToString(HermesUpdateCheckResponse.serializer(), DemoGatewaySeedData.buildUpdateCheck())
                m == "POST" && segments.size == 3 ->
                    200 to HyloJson.encodeToString(
                        HermesUpdateStartResponse.serializer(),
                        HermesUpdateStartResponse(ok = false, message = DemoActionCopy.HERMES_UPDATE_SIMULATED),
                    )
                m == "POST" && segments.getOrNull(3) == "cancel" ->
                    200 to HyloJson.encodeToString(HermesUpdateCancelResponse.serializer(), HermesUpdateCancelResponse())
                m == "POST" && segments.getOrNull(3) == "channel" ->
                    200 to HyloJson.encodeToString(HermesUpdateCheckResponse.serializer(), DemoGatewaySeedData.buildUpdateCheck())
                else -> 200 to okJson()
            }
        }

        // Browser sessions
        if ((segments.size >= 3 && segments[0] == "api" && segments[1] == "browser") ||
            (segments.size >= 4 && segments[0] == "api" && segments[1] == "plugins" && segments[2] == "hylo-browser")
        ) {
            return@synchronized if (m == "GET") {
                200 to HyloJson.encodeToString(BrowserSessionsResponse.serializer(), BrowserSessionsResponse())
            } else {
                200 to okJson(DemoActionCopy.BROWSER_UNAVAILABLE)
            }
        }

        if (m == "POST" && segments == listOf("api", "chat", "file-upload")) {
            val fileName = requestBodyUtf8
                ?.let { Regex("""filename="([^"]+)"""").find(it)?.groupValues?.getOrNull(1) }
                ?.takeIf { it.isNotBlank() }
                ?: "demo-attachment"
            return@synchronized 200 to HyloJson.encodeToString(
                ChatFileUploadResponse.serializer(),
                ChatFileUploadResponse(
                    ok = true,
                    path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/uploads/$fileName",
                    size = 0L,
                ),
            )
        }

        // Sessions REST utilities (Wave 6)
        if (m == "GET" && segments == listOf("api", "sessions", "search")) {
            val q = url.queryParameter("q").orEmpty().trim()
            val matches = sessions.values.filter { s ->
                q.isEmpty() || s.title.contains(q, ignoreCase = true) || s.preview.contains(q, ignoreCase = true)
            }.map { s ->
                SessionSearchHit(
                    id = s.sessionId,
                    sessionId = s.sessionId,
                    title = s.title,
                    preview = s.preview,
                    model = s.model,
                    source = s.source,
                    profile = s.profileName,
                    lastActive = s.lastActiveAtSec,
                    messageCount = s.rows.size,
                )
            }
            return@synchronized 200 to HyloJson.encodeToString(
                SessionSearchResponse.serializer(),
                SessionSearchResponse(results = matches),
            )
        }
        if (m == "POST" && segments == listOf("api", "sessions", "bulk-delete")) {
            return@synchronized 200 to HyloJson.encodeToString(BulkDeleteSessionsResponse.serializer(), BulkDeleteSessionsResponse(ok = true, deleted = 0))
        }
        if (m == "GET" && segments == listOf("api", "sessions", "empty", "count")) {
            return@synchronized 200 to HyloJson.encodeToString(EmptySessionsCountResponse.serializer(), EmptySessionsCountResponse(count = 0))
        }
        if (m == "DELETE" && segments == listOf("api", "sessions", "empty")) {
            return@synchronized 200 to HyloJson.encodeToString(DeleteEmptySessionsResponse.serializer(), DeleteEmptySessionsResponse(ok = true, deleted = 0))
        }

        200 to okJson()
    }

    // ── JSON-RPC 2.0 Handler for wss://demo.hylo.invalid/api/ws ──────────────────────────────────

    fun handleRpcFrame(
        rawJson: String,
        emitEvent: (String) -> Unit,
        streamScope: CoroutineScope,
    ): String? {
        val root = runCatching { HyloJson.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val idElem = root["id"] as? JsonPrimitive ?: return null
        val method = (root["method"] as? JsonPrimitive)?.contentOrNull ?: return null
        val params = (root["params"] as? JsonObject) ?: JsonObject(emptyMap())

        synchronized(lock) {
            ensureSeededLocked()
            return when (method) {
                GatewayMethods.PING, GatewayMethods.GATEWAY_PING -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(PingResult.serializer(), PingResult(pong = true, ok = true)),
                )

                GatewayMethods.CLIENT_CAPABILITIES -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        ClientCapabilitiesResult.serializer(),
                        ClientCapabilitiesResult(
                            serverRequests = listOf("approval", "clarify"),
                            canonicalClarifyBatch = true,
                        ),
                    ),
                )

                GatewayMethods.CLIENT_HELLO -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        SessionResumedResult.serializer(),
                        SessionResumedResult(
                            capabilitiesResult = ClientCapabilitiesResult(serverRequests = listOf("approval", "clarify")),
                            skinEtag = "demo-skin-1",
                        ),
                    ),
                )

                GatewayMethods.GATEWAY_CAPABILITIES -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        GatewayCapabilitiesResult.serializer(),
                        GatewayCapabilitiesResult(perSessionExclusiveSubmit = true, resumedHandshake = true),
                    ),
                )

                GatewayMethods.RUNTIME_DESCRIBE -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        RuntimeDescribeResult.serializer(),
                        RuntimeDescribeResult(
                            instanceId = DemoModeConstants.DEMO_MACHINE_ID,
                            profileId = activeProfileName,
                            authorityEpoch = 1L,
                            capabilities = listOf(
                                "session.list",
                                "session.create",
                                "session.resume",
                                "session.transcript",
                                "prompt.submit",
                                "session.interrupt",
                                "model.options",
                                "profiles.list",
                                "groups.list",
                                "inbox.list",
                                "subagent.roster",
                                "process.list",
                                "commands.catalog",
                                "complete.slash",
                                "session.context_breakdown",
                                "session.export",
                            ),
                            sessionCreate = SessionCreateDescriptor(sources = listOf("gui", "cron")),
                        ),
                    ),
                )

                GatewayMethods.PROFILES_LIST -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        ProfilesListResult.serializer(),
                        ProfilesListResult(
                            profiles = profiles.values.toList(),
                            botModeProtocol = true,
                            installId = DemoModeConstants.DEMO_MACHINE_ID,
                        ),
                    ),
                )

                GatewayMethods.SESSION_LIST -> {
                    val scopeFilter = params["scope"]?.primitiveContentOrNull()?.lowercase() ?: "stored"
                    val profileFilter = params["profile"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() && it != "all" }
                    val rows = sessions.values.filter { s ->
                        val profileMatch = profileFilter == null || s.profileName == profileFilter
                        val archiveMatch = when (scopeFilter) {
                            "live" -> false
                            else -> !s.isArchived
                        }
                        profileMatch && archiveMatch
                    }.map { s ->
                        CanonicalSessionListRow(
                            sessionId = s.sessionId,
                            id = s.sessionId,
                            title = s.title,
                            startedAt = s.lastActiveAtSec - 60.0,
                            messageCount = s.rows.size,
                            running = false,
                            model = s.model,
                            source = s.source,
                            preview = s.preview,
                            lastReply = s.lastReply,
                            cwd = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                            gitBranch = gitBranch,
                            workspace = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                            lastActiveAt = s.lastActiveAtSec,
                            pinned = s.isPinned,
                        )
                    }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            CanonicalListResult.serializer(),
                            CanonicalListResult(sessions = rows, scope = scopeFilter),
                        ),
                    )
                }

                GatewayMethods.SESSION_INFO -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val s = sessions[sid]
                    if (s == null) {
                        buildJsonRpcErrorResponse(
                            id = idElem,
                            code = 4007,
                            message = "not_found",
                        )
                    } else {
                        buildJsonRpcSuccessResponse(
                            id = idElem,
                            result = HyloJson.encodeToJsonElement(
                                SessionInfoResult.serializer(),
                                SessionInfoResult(
                                    sessionId = s.sessionId,
                                    archived = s.isArchived,
                                    title = s.title,
                                    startedAt = s.lastActiveAtSec - 60.0,
                                    lastActiveAt = s.lastActiveAtSec,
                                ),
                            ),
                        )
                    }
                }

                GatewayMethods.SESSION_CREATE -> {
                    val profile = params["profile"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() } ?: activeProfileName
                    val title = params["title"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() } ?: "New demo chat"
                    val newId = "demo-sess-${seqCounter.incrementAndGet()}"
                    val nowSec = System.currentTimeMillis() / 1_000.0
                    val model = params["model"]?.primitiveContentOrNull()
                        ?: profiles[profile]?.model
                        ?: "demo-reasoner-large"
                    sessions[newId] = MutableSession(
                        sessionId = newId,
                        profileName = profile,
                        title = title,
                        preview = "",
                        lastReply = "",
                        model = model,
                        source = params["source"]?.primitiveContentOrNull() ?: "gui",
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtSec = nowSec,
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            CanonicalSessionHandle.serializer(),
                            CanonicalSessionHandle(
                                ref = CanonicalSessionRef(profileId = profile, sessionId = newId),
                                instanceId = DemoModeConstants.DEMO_MACHINE_ID,
                                authorityEpoch = 1L,
                                revision = 1L,
                                executionGeneration = 1L,
                            ),
                        ),
                    )
                }

                GatewayMethods.SESSION_RESUME -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val profile = params["profile"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() } ?: "default"
                    val s = sessions.getOrPut(sid) {
                        val nowSec = System.currentTimeMillis() / 1_000.0
                        MutableSession(
                            sessionId = sid.ifBlank { "demo-sess-${seqCounter.incrementAndGet()}" },
                            profileName = profile,
                            title = profiles[profile]?.botTitle ?: "Demo chat",
                            preview = "",
                            lastReply = "",
                            model = profiles[profile]?.model ?: "demo-reasoner-large",
                            source = "gui",
                            isPinned = false,
                            isArchived = false,
                            lastActiveAtSec = nowSec,
                        )
                    }
                    val messages = s.rows.map { row ->
                        TranscriptMessage(
                            role = row.role,
                            text = row.text,
                            content = row.content,
                            toolCallId = row.toolCallId,
                            timestamp = row.timestamp,
                            rowId = row.rowId,
                            displayKind = row.displayKind,
                            displayMetadata = row.displayMetadata,
                            name = row.name,
                            context = row.context,
                            args = row.args,
                            labels = row.labels,
                            reasoning = row.reasoning,
                        )
                    }
                    val snapshot = CanonicalSnapshot(
                        sessionId = s.sessionId,
                        storedSessionId = s.sessionId,
                        messages = messages,
                        messageCount = messages.size,
                        running = false,
                        authorityEpoch = 1L,
                        replayEpoch = REPLAY_EPOCH,
                        lastSequence = seqCounter.get(),
                        subscriptionId = "sub-${s.sessionId}",
                        revision = s.revision,
                        executionGeneration = s.executionGeneration,
                        info = CanonicalSnapshotInfo(
                            source = s.source,
                            model = s.model,
                            provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                            profileId = s.profileName,
                            profileName = s.profileName,
                            cwd = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                            branch = gitBranch,
                            title = s.title,
                            archived = s.isArchived,
                            lastActiveAt = s.lastActiveAtSec,
                            contextLength = 128_000L,
                        ),
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(CanonicalSnapshot.serializer(), snapshot),
                    )
                }

                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val rows = sessions[sid]?.rows?.toList().orEmpty()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            StoredTranscriptResult.serializer(),
                            StoredTranscriptResult(sessionId = sid, rows = rows),
                        ),
                    )
                }

                GatewayMethods.SESSION_TITLE -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val nextTitle = params["title"]?.primitiveContentOrNull().orEmpty().ifBlank { "Demo chat" }
                    sessions[sid]?.let {
                        it.title = nextTitle
                        it.revision++
                    }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SessionTitleResult.serializer(),
                            SessionTitleResult(title = nextTitle, sessionKey = sid),
                        ),
                    )
                }

                GatewayMethods.SESSION_ARCHIVE -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val archived = (params["archived"] as? JsonPrimitive)?.booleanOrNull ?: true
                    sessions[sid]?.let { it.isArchived = archived }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SessionArchiveResult.serializer(),
                            SessionArchiveResult(archived = archived, sessionKey = sid),
                        ),
                    )
                }

                GatewayMethods.SESSION_DELETE -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    sessions.remove(sid)
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(JsonObject.serializer(), buildJsonObject { put("deleted", true) }),
                    )
                }

                GatewayMethods.SESSION_CLOSE -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    activeStreams.remove(sid)?.job?.cancel()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(SessionCloseResult.serializer(), SessionCloseResult(closed = true)),
                    )
                }

                GatewayMethods.SESSION_DETACH -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val subId = params["subscription_id"]?.primitiveContentOrNull().orEmpty()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SessionDetachResult.serializer(),
                            SessionDetachResult(sessionId = sid, subscriptionId = subId, detached = true),
                        ),
                    )
                }

                GatewayMethods.SESSION_UNDO -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val s = sessions[sid]
                    var removed = 0
                    if (s != null && s.rows.size >= 2) {
                        s.rows.removeAt(s.rows.lastIndex)
                        s.rows.removeAt(s.rows.lastIndex)
                        removed = 2
                    }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(SessionUndoResult.serializer(), SessionUndoResult(removed = removed)),
                    )
                }

                GatewayMethods.SESSION_MUTATE -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val op = params["operation"]?.primitiveContentOrNull().orEmpty()
                    val opPayload = params["payload"] as? JsonObject ?: JsonObject(emptyMap())
                    val s = sessions[sid]
                    if (s != null) {
                        when (op) {
                            "title", "rename" -> opPayload["title"]?.primitiveContentOrNull()?.let { s.title = it }
                            "archive" -> opPayload["archived"]?.let { (it as? JsonPrimitive)?.booleanOrNull }?.let { s.isArchived = it }
                            "pin" -> opPayload["pinned"]?.let { (it as? JsonPrimitive)?.booleanOrNull }?.let { s.isPinned = it }
                            "model", "set_model" -> opPayload["model"]?.primitiveContentOrNull()?.let { s.model = it }
                        }
                        s.revision++
                    }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SessionMutateResult.serializer(),
                            SessionMutateResult(
                                sessionId = sid,
                                operation = op,
                                revision = s?.revision ?: 1L,
                                executionGeneration = s?.executionGeneration ?: 1L,
                                status = "ok",
                                model = s?.model,
                                title = s?.title,
                            ),
                        ),
                    )
                }

                GatewayMethods.PROMPT_SUBMIT -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val text = params["text"]?.primitiveContentOrNull().orEmpty().trim()
                    val submissionId = params["submission_id"]?.primitiveContentOrNull().orEmpty().ifBlank {
                        "demo-sub-${seqCounter.incrementAndGet()}"
                    }
                    val profile = params["profile"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() } ?: "default"
                    val s = sessions.getOrPut(sid) {
                        MutableSession(
                            sessionId = sid,
                            profileName = profile,
                            title = text.take(40).ifBlank { "New demo chat" },
                            preview = text,
                            lastReply = "",
                            model = profiles[profile]?.model ?: "demo-reasoner-large",
                            source = "gui",
                            isPinned = false,
                            isArchived = false,
                            lastActiveAtSec = System.currentTimeMillis() / 1_000.0,
                        )
                    }
                    val gen = ++s.executionGeneration
                    val userRowId = rowIdCounter.incrementAndGet()
                    val nowSec = System.currentTimeMillis() / 1_000.0
                    s.rows += StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = text,
                        timestamp = nowSec,
                        rowId = userRowId,
                    )
                    s.lastActiveAtSec = nowSec

                    val result = PromptSubmitResult(
                        admissionId = submissionId,
                        ref = CanonicalSessionRef(profileId = s.profileName, sessionId = sid),
                        sequence = seqCounter.incrementAndGet(),
                        status = "admitted",
                        outcome = "admitted",
                        authorityEpoch = 1L,
                        executionGeneration = gen,
                        userRowId = userRowId,
                    )

                    launchSimulatedReplyStream(
                        session = s,
                        promptText = text,
                        submissionId = submissionId,
                        executionGeneration = gen,
                        emitEvent = emitEvent,
                        streamScope = streamScope,
                    )

                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(PromptSubmitResult.serializer(), result),
                    )
                }

                GatewayMethods.SESSION_INTERRUPT -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val active = activeStreams.remove(sid)
                    active?.job?.cancel()
                    val partialText = if (active != null) {
                        persistPartialStreamLocked(active)
                        synchronized(active) { active.streamedText.toString() }
                    } else {
                        ""
                    }
                    emitEvent(
                        buildEventFrame(
                            type = GatewayEvent.EVENT_MESSAGE_COMPLETE,
                            sessionId = sid,
                            payload = HyloJson.encodeToJsonElement(
                                MessageCompletePayload.serializer(),
                                MessageCompletePayload(
                                    rawText = JsonPrimitive(partialText),
                                    status = "interrupted",
                                    partial = partialText.isNotEmpty(),
                                    paused = true,
                                ),
                            ),
                            seq = seqCounter.incrementAndGet(),
                        ),
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            JsonObject.serializer(),
                            buildJsonObject {
                                put("interrupted", true)
                                put("message", DemoActionCopy.REPLY_STOPPED)
                            },
                        ),
                    )
                }

                GatewayMethods.SESSION_STEER -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        SessionSteerResult.serializer(),
                        SessionSteerResult(status = "steered", delivered = true),
                    ),
                )

                GatewayMethods.MODEL_OPTIONS -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(ModelOptionsResult.serializer(), DemoGatewaySeedData.buildModelOptions()),
                )

                GatewayMethods.CONFIG_GET -> buildJsonRpcSuccessResponse(id = idElem, result = configValues)

                GatewayMethods.CONFIG_SET -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        ConfigSetResult.serializer(),
                        ConfigSetResult(
                            key = params["key"]?.primitiveContentOrNull().orEmpty(),
                            value = params["value"],
                        ),
                    ),
                )

                GatewayMethods.USAGE_BARS -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        app.pixelmark.hylo.core.protocol.UsageBarsResult.serializer(),
                        DemoGatewaySeedData.buildUsageBars(),
                    ),
                )

                GatewayMethods.SESSION_ACCOUNT_USAGE -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        SessionAccountUsageResult.serializer(),
                        SessionAccountUsageResult(lines = listOf("Offline demo mode · 0 API credits spent")),
                    ),
                )

                GatewayMethods.GROUPS_LIST -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        GroupsListResult.serializer(),
                        GroupsListResult(rooms = rooms.values.toList()),
                    ),
                )

                GatewayMethods.GROUPS_CREATE -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty().ifBlank {
                        "demo-room-${seqCounter.incrementAndGet()}"
                    }
                    val name = params["name"]?.primitiveContentOrNull().orEmpty().ifBlank { "Demo room" }
                    val nowSec = System.currentTimeMillis() / 1_000.0
                    val desc = RoomDescriptor(roomId = roomId, name = name, createdAt = nowSec, updatedAt = nowSec)
                    rooms[roomId] = desc
                    roomContexts[roomId] = RoomContext(purpose = "Offline demo collaboration room")
                    roomEvents[roomId] = mutableListOf()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(GroupsCreateResult.serializer(), GroupsCreateResult(room = desc)),
                    )
                }

                GatewayMethods.GROUPS_STATE -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty()
                    val desc = rooms[roomId] ?: rooms.values.first()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            GroupsStateResult.serializer(),
                            GroupsStateResult(
                                room = desc,
                                driverStatus = RoomDriverStatus(running = false, working = false),
                                context = roomContexts[desc.roomId],
                            ),
                        ),
                    )
                }

                GatewayMethods.GROUPS_LOG -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty()
                    val sinceSeq = params["since_seq"]?.let { (it as? JsonPrimitive)?.longOrNull } ?: 0L
                    val list = roomEvents[roomId].orEmpty().filter { it.seq > sinceSeq }
                    val latest = roomEvents[roomId].orEmpty().maxOfOrNull { it.seq } ?: 0L
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            GroupsLogResult.serializer(),
                            GroupsLogResult(events = list, cursor = latest, latestSeq = latest),
                        ),
                    )
                }

                GatewayMethods.GROUPS_SEND -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty()
                    val text = (params["payload"] as? JsonObject)?.get("text")?.primitiveContentOrNull().orEmpty()
                    val list = roomEvents.getOrPut(roomId) { mutableListOf() }
                    val nowSec = System.currentTimeMillis() / 1_000.0
                    val userSeq = seqCounter.incrementAndGet()
                    val userEvt = RoomEvent(
                        roomId = roomId,
                        seq = userSeq,
                        eventId = "demo-revt-$userSeq",
                        kind = "message",
                        actor = RoomActor(kind = "user", id = "reviewer", displayName = "Reviewer"),
                        payload = buildJsonObject { put("text", text) },
                        createdAt = nowSec,
                    )
                    list += userEvt
                    val replySeq = seqCounter.incrementAndGet()
                    list += RoomEvent(
                        roomId = roomId,
                        seq = replySeq,
                        eventId = "demo-revt-$replySeq",
                        kind = "message",
                        actor = RoomActor(kind = "agent", id = "m-default", profile = "default", displayName = "Mara"),
                        payload = buildJsonObject { put("text", DemoActionCopy.ROOM_USER_REPLY) },
                        createdAt = nowSec + 0.5,
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            GroupsSendResult.serializer(),
                            GroupsSendResult(event = userEvt, accepted = true),
                        ),
                    )
                }

                GatewayMethods.GROUPS_CONTEXT -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty()
                    val ctx = RoomContext(
                        purpose = params["purpose"]?.primitiveContentOrNull().orEmpty(),
                        notes = params["notes"]?.primitiveContentOrNull().orEmpty(),
                        routing = params["routing"]?.primitiveContentOrNull() ?: "everyone",
                    )
                    roomContexts[roomId] = ctx
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(GroupsContextResult.serializer(), GroupsContextResult(context = ctx)),
                    )
                }

                GatewayMethods.GROUPS_STOP -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(GroupsStopResult.serializer(), GroupsStopResult(cancelled = 0)),
                )

                GatewayMethods.PLUGINS_LIST, GatewayMethods.PLUGINS_MANAGE -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        PluginsManageResult.serializer(),
                        PluginsManageResult(ok = true, plugins = plugins),
                    ),
                )

                GatewayMethods.MCP_SERVERS_STATUS -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        McpServersStatusResult.serializer(),
                        McpServersStatusResult(
                            servers = DemoGatewaySeedData.buildMcpStatus(),
                            checkedAt = System.currentTimeMillis() / 1_000L,
                        ),
                    ),
                )

                GatewayMethods.INBOX_LIST -> {
                    val list = demoInboxItems.values.sortedByDescending { it.deliveredAt }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            InboxListResult.serializer(),
                            InboxListResult(items = list, unreadCount = list.count { it.unread }),
                        ),
                    )
                }

                GatewayMethods.INBOX_READ -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val markRead = (params["read"] as? JsonPrimitive)?.booleanOrNull ?: true
                    val nextUnread = !markRead
                    demoInboxItems[sid]?.let { existing ->
                        demoInboxItems[sid] = existing.copy(unread = nextUnread)
                    }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            InboxReadResult.serializer(),
                            InboxReadResult(sessionId = sid, unread = nextUnread),
                        ),
                    )
                }

                GatewayMethods.SUBAGENT_ROSTER -> {
                    val nowSec = System.currentTimeMillis() / 1_000.0
                    val roster = SubagentRosterResult(
                        sessions = listOf(
                            SubagentRosterSession(
                                sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                                subagents = 2,
                                tasks = listOf(
                                    SubagentRosterTask(
                                        subagentId = "demo-sub-1",
                                        goal = "Verify regional p99 latency across four regions",
                                        status = "completed",
                                        startedAt = nowSec - 1_800.0,
                                    ),
                                    SubagentRosterTask(
                                        subagentId = "demo-sub-2",
                                        goal = "Audit architecture.md against config.yaml",
                                        status = "idle",
                                        startedAt = nowSec - 600.0,
                                    ),
                                ),
                            ),
                        ),
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(SubagentRosterResult.serializer(), roster),
                    )
                }

                GatewayMethods.SUBAGENT_LIST -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        SubagentListResult.serializer(),
                        SubagentListResult(subagents = DemoGatewaySeedData.buildSubagents()),
                    ),
                )

                GatewayMethods.SUBAGENT_TAIL -> {
                    val subId = params["subagent_id"]?.primitiveContentOrNull().orEmpty()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SubagentTailResult.serializer(),
                            SubagentTailResult(
                                subagentId = subId,
                                available = true,
                                text = "Simulated tail log for $subId: regional p99 = 38ms, error rate = 0.02%.",
                            ),
                        ),
                    )
                }

                GatewayMethods.SUBAGENT_STEER -> {
                    val subId = params["subagent_id"]?.primitiveContentOrNull().orEmpty()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SubagentSteerResult.serializer(),
                            SubagentSteerResult(status = "simulated", subagentId = subId, text = DemoActionCopy.GENERIC_FALLBACK),
                        ),
                    )
                }

                GatewayMethods.SUBAGENT_INTERRUPT -> {
                    val subId = params["subagent_id"]?.primitiveContentOrNull().orEmpty()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SubagentInterruptResult.serializer(),
                            SubagentInterruptResult(found = true, subagentId = subId),
                        ),
                    )
                }

                GatewayMethods.DELEGATION_STATUS -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        DelegationStatusResult.serializer(),
                        DelegationStatusResult(active = DemoGatewaySeedData.buildSubagents(), paused = false, maxSpawnDepth = 2, maxConcurrentChildren = 3),
                    ),
                )

                GatewayMethods.DELEGATION_PAUSE -> {
                    val paused = (params["paused"] as? JsonPrimitive)?.booleanOrNull ?: true
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(DelegationPauseResult.serializer(), DelegationPauseResult(paused = paused)),
                    )
                }

                GatewayMethods.PROCESS_LIST, GatewayMethods.AGENTS_LIST -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        ProcessListResult.serializer(),
                        ProcessListResult(processes = DemoGatewaySeedData.buildProcesses()),
                    ),
                )

                GatewayMethods.PROCESS_KILL, GatewayMethods.PROCESS_STOP -> {
                    val procId = params["process_id"]?.primitiveContentOrNull().orEmpty()
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            ProcessKillResult.serializer(),
                            ProcessKillResult(status = "stopped (demo)", sessionId = procId),
                        ),
                    )
                }

                GatewayMethods.COMPLETE_SLASH, GatewayMethods.COMMANDS_CATALOG -> {
                    val cmds = listOf(
                        SlashCompletionItem(text = "/board", display = "/board", meta = "Inspect launch readiness board", kind = "demo"),
                        SlashCompletionItem(text = "/status", display = "/status", meta = "Show offline demo status", kind = "demo"),
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(CompleteSlashResult.serializer(), CompleteSlashResult(items = cmds)),
                    )
                }

                GatewayMethods.SLASH_EXEC -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        SlashExecResult.serializer(),
                        SlashExecResult(output = DemoActionCopy.GENERIC_FALLBACK, status = "ok"),
                    ),
                )

                GatewayMethods.SESSION_CONTEXT_BREAKDOWN -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val breakdown = SessionContextBreakdownResult(
                        categories = listOf(
                            ContextBreakdownCategory(id = "system", label = "SOUL & prompt", color = "#6246EA", tokens = 640L),
                            ContextBreakdownCategory(id = "history", label = "Demo transcript", color = "#007A87", tokens = 1_120L),
                        ),
                        contextMax = 128_000L,
                        contextPercent = 2,
                        contextUsed = 1_760L,
                        estimatedTotal = 1_760L,
                        contextSource = "offline-demo",
                        model = sessions[sid]?.model ?: "demo-reasoner-large",
                        contextFiles = listOf(
                            ContextFileEntry(label = "SOUL.md", path = "SOUL.md", chars = 420L, estTokens = 110L, loaded = true, status = "loaded"),
                        ),
                    )
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(SessionContextBreakdownResult.serializer(), breakdown),
                    )
                }

                GatewayMethods.SESSION_EXPORT -> {
                    val sid = params["session_id"]?.primitiveContentOrNull().orEmpty()
                    val s = sessions[sid]
                    val md = buildString {
                        append("# ${s?.title ?: "Demo session"}\n\n")
                        s?.rows?.forEach { row ->
                            if (!row.text.isNullOrBlank()) {
                                append("## ${row.role}\n\n${row.text}\n\n")
                            }
                        }
                    }
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            SessionExportResult.serializer(),
                            SessionExportResult(format = "markdown", filename = "${sid.ifBlank { "demo" }}.md", content = md),
                        ),
                    )
                }

                GatewayMethods.ROLLBACK_LIST -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(RollbackListResult.serializer(), RollbackListResult(enabled = false)),
                )

                GatewayMethods.ROLLBACK_DIFF -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        app.pixelmark.hylo.core.protocol.RollbackDiffResult.serializer(),
                        app.pixelmark.hylo.core.protocol.RollbackDiffResult(
                            stat = "1 file changed, 3 insertions(+), 1 deletion(-)",
                            diff = "--- a/src/Main.kt\n+++ b/src/Main.kt\n@@ -1,3 +1,5 @@\n-val mode = \"old\"\n+val mode = \"demo\"\n+val verified = true",
                        ),
                    ),
                )

                GatewayMethods.APPROVAL_RESPOND,
                GatewayMethods.CLARIFY_RESPOND,
                GatewayMethods.CONNECTION_RESPOND,
                -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        JsonObject.serializer(),
                        buildJsonObject {
                            put("ok", true)
                            put("message", DemoActionCopy.APPROVAL_RECORDED)
                        },
                    ),
                )

                GatewayMethods.RELOAD_MCP -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        ReloadMcpResult.serializer(),
                        ReloadMcpResult(status = "reloaded", message = DemoActionCopy.GENERIC_FALLBACK),
                    ),
                )

                GatewayMethods.FILE_ATTACH -> {
                    val fileName = params["name"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() } ?: "demo-file"
                    val path = params["path"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() }
                        ?: "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/uploads/$fileName"
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            FileAttachResult.serializer(),
                            FileAttachResult(
                                attached = true,
                                name = fileName,
                                path = path,
                                refPath = path,
                                refText = "@file:$path",
                                uploaded = true,
                                message = DemoActionCopy.GENERIC_FALLBACK,
                            ),
                        ),
                    )
                }

                GatewayMethods.IMAGE_ATTACH_BYTES -> {
                    val fileName = params["filename"]?.primitiveContentOrNull()?.takeIf { it.isNotBlank() } ?: "demo-image.png"
                    val ext = params["ext"]?.primitiveContentOrNull()?.trim('.')?.lowercase().orEmpty()
                    val mime = when (ext) {
                        "jpg", "jpeg" -> "image/jpeg"
                        "webp" -> "image/webp"
                        "gif" -> "image/gif"
                        else -> "image/png"
                    }
                    val path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/uploads/$fileName"
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            AttachedImageResult.serializer(),
                            AttachedImageResult(
                                attached = true,
                                path = path,
                                mime = mime,
                                name = fileName,
                                count = 1,
                                message = DemoActionCopy.GENERIC_FALLBACK,
                            ),
                        ),
                    )
                }

                GatewayMethods.IMAGE_DETACH -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        ImageDetachResult.serializer(),
                        ImageDetachResult(detached = true, count = 0),
                    ),
                )

                GatewayMethods.GROUPS_MEMBERS_UPDATE -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty()
                    val existing = rooms[roomId] ?: rooms.values.first()
                    val nextMembers = (params["members"] as? JsonArray)?.mapNotNull { elem ->
                        val obj = elem as? JsonObject ?: return@mapNotNull null
                        val memberId = obj["member_id"]?.primitiveContentOrNull().orEmpty()
                        val profile = obj["profile"]?.primitiveContentOrNull().orEmpty()
                        val handle = obj["handle"]?.primitiveContentOrNull().orEmpty()
                        val displayName = obj["display_name"]?.primitiveContentOrNull()
                        val targetObj = obj["target"] as? JsonObject
                        val target = targetObj?.let {
                            RoomMemberTarget(
                                profile = it["profile"]?.primitiveContentOrNull().orEmpty(),
                            )
                        }
                        RoomMember(
                            memberId = memberId,
                            profile = profile,
                            handle = handle,
                            displayName = displayName,
                            target = target,
                        )
                    } ?: existing.members
                    val updated = existing.copy(
                        members = nextMembers,
                        revision = existing.revision + 1L,
                        updatedAt = System.currentTimeMillis() / 1_000.0,
                    )
                    rooms[updated.roomId] = updated
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(GroupsCreateResult.serializer(), GroupsCreateResult(room = updated)),
                    )
                }

                GatewayMethods.GROUPS_DISBAND -> {
                    val roomId = params["room_id"]?.primitiveContentOrNull().orEmpty()
                    rooms.remove(roomId)
                    roomContexts.remove(roomId)
                    roomEvents.remove(roomId)
                    buildJsonRpcSuccessResponse(
                        id = idElem,
                        result = HyloJson.encodeToJsonElement(
                            GatewayOkResponse.serializer(),
                            GatewayOkResponse(ok = true, message = DemoActionCopy.GENERIC_FALLBACK),
                        ),
                    )
                }

                GatewayMethods.GROUPS_APPROVE -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        GroupsApproveResult.serializer(),
                        GroupsApproveResult(approved = params["choice"]?.primitiveContentOrNull() != "deny"),
                    ),
                )

                GatewayMethods.GROUPS_DISCARD,
                GatewayMethods.GROUPS_RETRY,
                GatewayMethods.GROUPS_CONTINUE,
                -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        GatewayOkResponse.serializer(),
                        GatewayOkResponse(ok = true, message = DemoActionCopy.GENERIC_FALLBACK),
                    ),
                )

                GatewayMethods.PROMPT_BTW,
                GatewayMethods.PROMPT_BACKGROUND,
                -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        PromptSideAgentResult.serializer(),
                        PromptSideAgentResult(taskId = "demo-side-${seqCounter.incrementAndGet()}"),
                    ),
                )

                GatewayMethods.SESSION_EVENTS_SINCE -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        CanonicalEventsResult.serializer(),
                        CanonicalEventsResult(
                            events = emptyList(),
                            latestSeq = seqCounter.get(),
                            lastSequence = seqCounter.get(),
                            epoch = REPLAY_EPOCH,
                            replayEpoch = REPLAY_EPOCH,
                        ),
                    ),
                )

                GatewayMethods.ROLLBACK_RESTORE -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        RollbackRestoreResult.serializer(),
                        RollbackRestoreResult(
                            success = false,
                            reason = DemoActionCopy.GENERIC_FALLBACK,
                            error = DemoActionCopy.GENERIC_FALLBACK,
                        ),
                    ),
                )

                in FALLBACK_GATEWAY_METHODS -> buildJsonRpcSuccessResponse(
                    id = idElem,
                    result = HyloJson.encodeToJsonElement(
                        GatewayOkResponse.serializer(),
                        GatewayOkResponse(ok = true, message = DemoActionCopy.GENERIC_FALLBACK),
                    ),
                )

                else -> buildJsonRpcErrorResponse(
                    id = idElem,
                    code = JsonRpcErrorCodes.METHOD_NOT_FOUND,
                    message = "Method '$method' is not supported in offline demo mode.",
                )
            }
        }
    }

    private fun persistPartialStreamLocked(active: ActiveDemoStream) {
        if (active.persisted) return
        active.persisted = true
        val (partialReasoning, partialText) = synchronized(active) {
            active.streamedReasoning.toString() to active.streamedText.toString()
        }
        val toolDone = active.toolCompleted
        if (!toolDone && partialText.isEmpty() && partialReasoning.isEmpty()) return
        val nowSec = System.currentTimeMillis() / 1_000.0
        val streamLabels = listOf(
            ToolLabel(
                kind = "search",
                name = DemoGatewaySeedData.STREAM_TOOL_LABEL,
                text = DemoGatewaySeedData.STREAM_TOOL_LABEL,
            ),
        )
        if (toolDone) {
            active.session.rows += StoredTranscriptRow(
                rowKind = "tool",
                role = "tool",
                toolCallId = active.toolId,
                name = DemoGatewaySeedData.STREAM_TOOL_NAME,
                context = active.argSummary,
                labels = streamLabels,
                text = DemoGatewaySeedData.STREAM_TOOL_RESULT,
                timestamp = nowSec,
                rowId = rowIdCounter.incrementAndGet(),
            )
        }
        if (partialText.isNotEmpty() || partialReasoning.isNotEmpty()) {
            active.session.rows += StoredTranscriptRow(
                rowKind = "message",
                role = "assistant",
                text = partialText,
                reasoning = partialReasoning.ifBlank { null },
                timestamp = nowSec,
                rowId = rowIdCounter.incrementAndGet(),
            )
            if (partialText.isNotEmpty()) {
                active.session.lastReply = partialText.lineSequence().firstOrNull().orEmpty()
            }
        }
        active.session.preview = active.promptText.take(120)
        active.session.lastActiveAtSec = nowSec
    }

    private fun launchSimulatedReplyStream(
        session: MutableSession,
        promptText: String,
        submissionId: String,
        executionGeneration: Long,
        emitEvent: (String) -> Unit,
        streamScope: CoroutineScope,
    ) {
        val sid = session.sessionId
        activeStreams.remove(sid)?.let { prev ->
            prev.job?.cancel()
            persistPartialStreamLocked(prev)
        }
        val toolId = "demo-lookup-${seqCounter.incrementAndGet()}"
        val argSummary = promptText.trim().take(48)
        val streamLabels = listOf(
            ToolLabel(
                kind = "search",
                name = DemoGatewaySeedData.STREAM_TOOL_LABEL,
                text = DemoGatewaySeedData.STREAM_TOOL_LABEL,
            ),
        )
        val active = ActiveDemoStream(
            session = session,
            promptText = promptText,
            toolId = toolId,
            argSummary = argSummary,
        )
        activeStreams[sid] = active
        val job = streamScope.launch {
            try {
                val turnId = "demo-turn-${seqCounter.incrementAndGet()}"
                val chunkDelay = streamChunkDelayMs

                // 1. message.start
                emitEvent(
                    buildEventFrame(
                        type = GatewayEvent.EVENT_MESSAGE_START,
                        sessionId = sid,
                        payload = HyloJson.encodeToJsonElement(
                            MessageStartPayload.serializer(),
                            MessageStartPayload(displayText = promptText, turnId = turnId),
                        ),
                        seq = seqCounter.incrementAndGet(),
                        executionGeneration = executionGeneration,
                        admissionId = submissionId,
                    ),
                )

                // 2. thinking.delta (2 chunks)
                for (chunk in listOf(DemoGatewaySeedData.STREAM_REASONING_CHUNK_1, DemoGatewaySeedData.STREAM_REASONING_CHUNK_2)) {
                    if (!isActive) return@launch
                    synchronized(active) {
                        active.streamedReasoning.append(chunk)
                    }
                    emitEvent(
                        buildEventFrame(
                            type = GatewayEvent.EVENT_THINKING_DELTA,
                            sessionId = sid,
                            payload = HyloJson.encodeToJsonElement(
                                StreamDeltaPayload.serializer(),
                                StreamDeltaPayload(text = chunk),
                            ),
                            seq = seqCounter.incrementAndGet(),
                            executionGeneration = executionGeneration,
                        ),
                    )
                    if (chunkDelay > 0L) delay(chunkDelay)
                }

                // 3. tool.start -> tool.complete
                emitEvent(
                    buildEventFrame(
                        type = GatewayEvent.EVENT_TOOL_START,
                        sessionId = sid,
                        payload = HyloJson.encodeToJsonElement(
                            ToolStartPayload.serializer(),
                            ToolStartPayload(
                                toolId = toolId,
                                name = DemoGatewaySeedData.STREAM_TOOL_NAME,
                                preview = argSummary,
                                argsText = argSummary,
                                labels = streamLabels,
                            ),
                        ),
                        seq = seqCounter.incrementAndGet(),
                        executionGeneration = executionGeneration,
                    ),
                )
                if (chunkDelay > 0L) delay(minOf(chunkDelay * 4L, 120L))
                active.toolCompleted = true
                emitEvent(
                    buildEventFrame(
                        type = GatewayEvent.EVENT_TOOL_COMPLETE,
                        sessionId = sid,
                        payload = HyloJson.encodeToJsonElement(
                            ToolCompletePayload.serializer(),
                            ToolCompletePayload(
                                toolId = toolId,
                                name = DemoGatewaySeedData.STREAM_TOOL_NAME,
                                durationSeconds = 0.1,
                                summary = DemoGatewaySeedData.STREAM_TOOL_RESULT,
                                resultText = DemoGatewaySeedData.STREAM_TOOL_RESULT,
                                labels = streamLabels,
                            ),
                        ),
                        seq = seqCounter.incrementAndGet(),
                        executionGeneration = executionGeneration,
                    ),
                )

                // 4. message.delta word-safe chunks with monotonic UTF-16 segment offset
                val replyText = DemoGatewaySeedData.selectCannedReply(promptText)
                val chunks = splitWordSafeChunks(replyText)
                var runningOffset = 0
                for (chunk in chunks) {
                    if (!isActive) return@launch
                    synchronized(active) {
                        active.streamedText.append(chunk)
                    }
                    emitEvent(
                        buildEventFrame(
                            type = GatewayEvent.EVENT_MESSAGE_DELTA,
                            sessionId = sid,
                            payload = HyloJson.encodeToJsonElement(
                                MessageDeltaPayload.serializer(),
                                MessageDeltaPayload(
                                    text = chunk,
                                    turnId = turnId,
                                    segment = 0,
                                    offset = runningOffset,
                                ),
                            ),
                            seq = seqCounter.incrementAndGet(),
                            executionGeneration = executionGeneration,
                        ),
                    )
                    runningOffset += chunk.length
                    if (chunkDelay > 0L) delay(chunkDelay)
                }

                // 5. Persist turn into in-memory DemoGatewayBackend session rows
                val assistantRowId = rowIdCounter.incrementAndGet()
                val reasoningFull = DemoGatewaySeedData.STREAM_REASONING_CHUNK_1 + DemoGatewaySeedData.STREAM_REASONING_CHUNK_2
                val nowSec = System.currentTimeMillis() / 1_000.0
                synchronized(lock) {
                    if (!active.persisted) {
                        active.persisted = true
                        session.rows += StoredTranscriptRow(
                            rowKind = "tool",
                            role = "tool",
                            toolCallId = toolId,
                            name = DemoGatewaySeedData.STREAM_TOOL_NAME,
                            context = argSummary,
                            labels = streamLabels,
                            text = DemoGatewaySeedData.STREAM_TOOL_RESULT,
                            timestamp = nowSec,
                            rowId = rowIdCounter.incrementAndGet(),
                        )
                        session.rows += StoredTranscriptRow(
                            rowKind = "message",
                            role = "assistant",
                            text = replyText,
                            reasoning = reasoningFull,
                            timestamp = nowSec,
                            rowId = assistantRowId,
                        )
                        session.lastReply = replyText.lineSequence().firstOrNull().orEmpty()
                        session.preview = promptText.take(120)
                        session.lastActiveAtSec = nowSec
                    }
                }

                // 6. message.complete + session.usage + sessions.changed
                emitEvent(
                    buildEventFrame(
                        type = GatewayEvent.EVENT_MESSAGE_COMPLETE,
                        sessionId = sid,
                        payload = HyloJson.encodeToJsonElement(
                            MessageCompletePayload.serializer(),
                            MessageCompletePayload(
                                text = replyText,
                                status = "completed",
                                reasoning = reasoningFull,
                            ),
                        ),
                        seq = seqCounter.incrementAndGet(),
                        executionGeneration = executionGeneration,
                    ),
                )
                emitEvent(
                    buildEventFrame(
                        type = GatewayEvent.EVENT_SESSION_USAGE,
                        sessionId = sid,
                        payload = HyloJson.encodeToJsonElement(
                            SessionUsagePayload.serializer(),
                            SessionUsagePayload(
                                model = session.model,
                                contextTokens = 1_840L,
                                contextLength = 128_000L,
                                usage = Usage(prompt = 420L, completion = 180L, total = 600L, contextUsed = 1_840L, contextMax = 128_000L, contextPercent = 1),
                            ),
                        ),
                        seq = seqCounter.incrementAndGet(),
                    ),
                )
                emitEvent(
                    buildEventFrame(
                        type = GatewayEvent.EVENT_SESSIONS_CHANGED,
                        sessionId = sid,
                        payload = HyloJson.encodeToJsonElement(
                            SessionsChangedPayload.serializer(),
                            SessionsChangedPayload(profiles = listOf(session.profileName)),
                        ),
                        seq = seqCounter.incrementAndGet(),
                    ),
                )
            } catch (cancelled: CancellationException) {
                synchronized(lock) {
                    persistPartialStreamLocked(active)
                }
                throw cancelled
            }
        }
        active.job = job
        job.invokeOnCompletion { activeStreams.remove(sid, active) }
    }

    private fun listWorkspaceChildren(dirPath: String): List<DemoWorkspaceFile> {
        val cleanDir = dirPath.trimEnd('/')
        return workspaceFiles.values.filter { file ->
            val p = file.path.trimEnd('/')
            p != cleanDir && p.substringBeforeLast('/') == cleanDir
        }
    }

    private fun buildEventFrame(
        type: String,
        sessionId: String,
        payload: JsonElement,
        seq: Long,
        executionGeneration: Long? = null,
        admissionId: String? = null,
    ): String = HyloJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "event")
            put(
                "params",
                buildJsonObject {
                    put("type", type)
                    put("session_id", sessionId)
                    put("seq", seq)
                    put("replay_epoch", REPLAY_EPOCH)
                    put("authority_epoch", 1L)
                    executionGeneration?.let { put("execution_generation", it) }
                    admissionId?.let { put("admission_id", it) }
                    put("payload", payload)
                },
            )
        },
    )

    private fun splitWordSafeChunks(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val tokens = Regex("""\S+\s*|\s+""").findAll(text).map { it.value }.toList()
        if (tokens.size <= 1) return listOf(text)
        val chunks = ArrayList<String>()
        val buf = StringBuilder()
        var wordCount = 0
        for (tok in tokens) {
            buf.append(tok)
            wordCount++
            if (wordCount >= 3 || buf.length >= 24) {
                chunks += buf.toString()
                buf.setLength(0)
                wordCount = 0
            }
        }
        if (buf.isNotEmpty()) {
            chunks += buf.toString()
        }
        return chunks
    }

    private fun mergeJsonObjects(base: JsonObject, patch: JsonObject): JsonObject {
        val merged = LinkedHashMap<String, JsonElement>(base)
        for ((k, v) in patch) {
            val prev = merged[k]
            merged[k] = if (prev is JsonObject && v is JsonObject) mergeJsonObjects(prev, v) else v
        }
        return JsonObject(merged)
    }

    private fun okJson(message: String = DemoActionCopy.GENERIC_FALLBACK): String =
        HyloJson.encodeToString(GatewayOkResponse.serializer(), GatewayOkResponse(ok = true, message = message))

    private fun parseJsonObjectOrNull(raw: String?): JsonObject? {
        if (raw.isNullOrBlank()) return null
        return runCatching { HyloJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    }

    private fun JsonElement.primitiveContentOrNull(): String? =
        (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

    companion object {
        const val DEFAULT_STREAM_CHUNK_DELAY_MS: Long = 30L
        private const val REPLAY_EPOCH: String = "demo-replay-1"

        private val FALLBACK_GATEWAY_METHODS: Set<String> = setOf(
            GatewayMethods.PROMPT_STEER_QUEUED,
            GatewayMethods.PROMPT_REPLACE_QUEUED,
            GatewayMethods.PROMPT_RESUME_QUEUE,
            GatewayMethods.PROMPT_CANCEL,
            GatewayMethods.CLARIFY_LOCK,
            GatewayMethods.REQUEST_ANSWER,
            GatewayMethods.CONNECTORS_OPERATION_STATUS,
            GatewayMethods.CONNECTORS_OPERATION_WAKE,
            GatewayMethods.PROFILES_CREATE,
            GatewayMethods.PROFILES_DESCRIBE,
            GatewayMethods.PROFILES_CONFIGURE,
            GatewayMethods.GROUPS_CAPABILITIES,
            GatewayMethods.GROUPS_RENAME,
            GatewayMethods.GROUPS_ATTACHMENT_UPLOAD,
            GatewayMethods.GROUPS_ATTACHMENT_DOWNLOAD,
            GatewayMethods.TOOLS_LIST,
            GatewayMethods.TOOLSETS_LIST,
            GatewayMethods.TOOLS_CONFIGURE,
            GatewayMethods.SKILLS_MANAGE,
            GatewayMethods.SKILLS_RELOAD,
            GatewayMethods.MCP_SERVERS_LIST,
            GatewayMethods.MCP_SERVERS_ADD,
            GatewayMethods.MCP_SERVERS_TEST,
            GatewayMethods.MCP_SERVERS_REMOVE,
            GatewayMethods.MCP_SERVERS_OAUTH_START,
            GatewayMethods.MCP_SERVERS_OAUTH_POLL,
            GatewayMethods.MCP_SERVERS_OAUTH_CANCEL,
            GatewayMethods.CRON_MANAGE,
        )
    }
}
