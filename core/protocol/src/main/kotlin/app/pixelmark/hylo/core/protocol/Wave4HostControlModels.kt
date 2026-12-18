package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// ── Wave 4 Pillar 3: Host Workspace Files (`/api/fs/*`, `/api/files/*`) ──────────────────────────

@Serializable
data class FsDefaultCwdResponse(
    val cwd: String = "",
    val branch: String? = null,
)

@Serializable
data class FsGitRootResponse(
    val root: String? = null,
)

@Serializable
data class FsListEntry(
    val name: String = "",
    val path: String = "",
    val isDirectory: Boolean = false,
)

@Serializable
data class FsListResponse(
    val entries: List<FsListEntry> = emptyList(),
    val error: String? = null,
)

@Serializable
data class FsReadTextResponse(
    val binary: Boolean = false,
    val byteSize: Long = 0L,
    val language: String = "",
    val mimeType: String = "text/plain",
    val path: String = "",
    val text: String = "",
    val truncated: Boolean = false,
)

@Serializable
data class FsWriteTextRequest(
    val path: String,
    val content: String,
    @SerialName("session_id") val sessionId: String? = null,
)

@Serializable
data class FsWriteTextResponse(
    val ok: Boolean = true,
    val path: String = "",
    val byteSize: Long = 0L,
)

@Serializable
data class FsRenameRequest(
    val path: String,
    val name: String,
)

@Serializable
data class FsRenameResponse(
    val ok: Boolean = true,
    val path: String = "",
)

@Serializable
data class ManagedFileEntry(
    val name: String = "",
    val path: String = "",
    @SerialName("is_directory") val isDirectory: Boolean = false,
    val size: Long? = null,
    val mtime: Double? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("broken_link") val brokenLink: Boolean = false,
)

@Serializable
data class ManagedFilesListResponse(
    val path: String = "",
    val parent: String? = null,
    val entries: List<ManagedFileEntry> = emptyList(),
    val root: String? = null,
    @SerialName("locked_root") val lockedRoot: String? = null,
    @SerialName("can_change_path") val canChangePath: Boolean = true,
)

@Serializable
data class ManagedFileMutationResponse(
    val ok: Boolean = true,
    val entry: ManagedFileEntry? = null,
    val path: String = "",
)

@Serializable
data class ManagedMkdirRequest(
    val path: String,
)

@Serializable
data class ManagedFileDeleteRequest(
    val path: String,
    val recursive: Boolean = false,
)

// ── Wave 4 Pillar 3B: Git Review, Diff, Commit, Push, PR & Worktrees (`/api/git/*`) ──────────────

@Serializable
data class GitStatusFile(
    val path: String = "",
    val staged: Boolean = false,
    val unstaged: Boolean = false,
    val untracked: Boolean = false,
    val conflicted: Boolean = false,
)

@Serializable
data class GitStatusResponse(
    val branch: String? = null,
    val defaultBranch: String? = null,
    val detached: Boolean = false,
    val ahead: Int = 0,
    val behind: Int = 0,
    val staged: Int = 0,
    val unstaged: Int = 0,
    val untracked: Int = 0,
    val conflicted: Int = 0,
    val changed: Int = 0,
    val added: Int = 0,
    val removed: Int = 0,
    val files: List<GitStatusFile> = emptyList(),
)

@Serializable
data class GitWorktreeEntry(
    val path: String = "",
    val branch: String? = null,
    val isMain: Boolean = false,
    val detached: Boolean = false,
    val locked: Boolean = false,
)

@Serializable
data class GitWorktreesResponse(
    val worktrees: List<GitWorktreeEntry> = emptyList(),
)

@Serializable
data class GitBranchEntry(
    val name: String = "",
    val checkedOut: Boolean = false,
    val isDefault: Boolean = false,
    val isRemote: Boolean = false,
    val worktreePath: String? = null,
)

@Serializable
data class GitBranchesResponse(
    val branches: List<GitBranchEntry> = emptyList(),
)

@Serializable
data class GitReviewFileItem(
    val path: String = "",
    val added: Int = 0,
    val removed: Int = 0,
    val status: String = "",
    val staged: Boolean = false,
)

@Serializable
data class GitReviewListResponse(
    val files: List<GitReviewFileItem> = emptyList(),
    val base: String? = null,
)

@Serializable
data class GitDiffResponse(
    val diff: String = "",
)

@Serializable
data class GitShipPrSummary(
    val url: String = "",
    val state: String? = null,
    val number: Int? = null,
)

@Serializable
data class GitShipInfoResponse(
    val ghReady: Boolean = false,
    val pr: GitShipPrSummary? = null,
)

@Serializable
data class GitPrListItem(
    val branch: String = "",
    val draft: Boolean = false,
    val number: Int = 0,
    val state: String = "",
    val title: String = "",
    val url: String = "",
)

@Serializable
data class GitPrListResponse(
    val ghReady: Boolean = false,
    val prs: List<GitPrListItem> = emptyList(),
)

@Serializable
data class GitPathBody(
    val path: String,
)

@Serializable
data class GitFileBody(
    val path: String,
    val file: String? = null,
)

@Serializable
data class GitCommitBody(
    val path: String,
    val message: String,
    val push: Boolean = false,
)

@Serializable
data class GitCreatePrResponse(
    val url: String = "",
)

@Serializable
data class GitPrListBody(
    val path: String,
    val branches: List<String>? = null,
    val numbers: List<Int>? = null,
)

@Serializable
data class GitWorktreeAddBody(
    val path: String,
    val name: String? = null,
    val branch: String? = null,
    val base: String? = null,
    val existingBranch: String? = null,
)

@Serializable
data class GitWorktreeAddResponse(
    val path: String = "",
    val branch: String = "",
    val repoRoot: String = "",
)

@Serializable
data class GitWorktreeRemoveBody(
    val path: String,
    val worktreePath: String,
    val force: Boolean = false,
)

@Serializable
data class GitWorktreeRemoveResponse(
    val removed: String = "",
)

@Serializable
data class GitBranchSwitchBody(
    val path: String,
    val branch: String,
)

@Serializable
data class GitBranchSwitchResponse(
    val branch: String = "",
)

// ── Wave 4 Pillar 4A: Subagents & Background Processes (WS JSON-RPC) ─────────────────────────────

@Serializable
data class ProfileRpcParams(
    val profile: String? = null,
)

@Serializable
data class SessionScopedRpcParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
)

@Serializable
data class SubagentSnapshot(
    @SerialName("subagent_id") val subagentId: String = "",
    @SerialName("parent_id") val parentId: String? = null,
    val depth: Int? = null,
    val goal: String? = null,
    @SerialName("delegation_id") val delegationId: String? = null,
    val model: String? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    val status: String? = null,
    @SerialName("tool_count") val toolCount: Int? = null,
    @SerialName("last_tool") val lastTool: String? = null,
    @SerialName("accepting_steer") val acceptingSteer: Boolean? = null,
    @SerialName("child_session_id") val childSessionId: String? = null,
    @SerialName("owner_agent_session_id") val ownerAgentSessionId: String? = null,
)

@Serializable
data class FailedDelegationItem(
    @SerialName("delegation_id") val delegationId: String = "",
    @SerialName("task_index") val taskIndex: Int = 0,
    val status: String = "",
    val goal: String = "",
    val error: String? = null,
    @SerialName("dispatched_at") val dispatchedAt: Double? = null,
    @SerialName("completed_at") val completedAt: Double? = null,
)

@Serializable
data class SubagentListResult(
    val subagents: List<SubagentSnapshot> = emptyList(),
    val delegations: List<FailedDelegationItem> = emptyList(),
)

@Serializable
data class SubagentRosterTask(
    @SerialName("subagent_id") val subagentId: String = "",
    val goal: String = "",
    val status: String = "running",
    @SerialName("started_at") val startedAt: Double = 0.0,
)

@Serializable
data class SubagentRosterSession(
    @SerialName("session_id") val sessionId: String = "",
    val subagents: Int = 0,
    val background: Int = 0,
    val tasks: List<SubagentRosterTask> = emptyList(),
)

@Serializable
data class SubagentRosterResult(
    val sessions: List<SubagentRosterSession> = emptyList(),
)

@Serializable
data class SubagentIdParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("subagent_id") val subagentId: String,
    val profile: String? = null,
)

@Serializable
data class SubagentTailResult(
    @SerialName("subagent_id") val subagentId: String = "",
    val available: Boolean = false,
    val text: String = "",
    val truncated: Boolean = false,
)

@Serializable
data class SubagentSteerParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("subagent_id") val subagentId: String,
    val text: String,
    val profile: String? = null,
)

@Serializable
data class SubagentSteerResult(
    val status: String = "",
    @SerialName("subagent_id") val subagentId: String = "",
    val text: String = "",
)

@Serializable
data class SubagentInterruptResult(
    val found: Boolean = false,
    @SerialName("subagent_id") val subagentId: String = "",
)

@Serializable
data class DelegationStatusResult(
    val active: List<SubagentSnapshot> = emptyList(),
    val paused: Boolean = false,
    @SerialName("max_spawn_depth") val maxSpawnDepth: Int = 0,
    @SerialName("max_concurrent_children") val maxConcurrentChildren: Int = 0,
)

@Serializable
data class DelegationPauseParams(
    val paused: Boolean = true,
    val profile: String? = null,
)

@Serializable
data class DelegationPauseResult(
    val paused: Boolean = false,
)

@Serializable
data class ProcessEntry(
    @SerialName("session_id") val sessionId: String = "",
    val command: String = "",
    val cwd: String? = null,
    val pid: Int? = null,
    @SerialName("owner_task_id") val ownerTaskId: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("uptime_seconds") val uptimeSeconds: Int? = null,
    val uptime: Int? = null,
    val status: String = "",
    @SerialName("output_preview") val outputPreview: String = "",
    @SerialName("output_tail") val outputTail: String? = null,
    @SerialName("exit_code") val exitCode: Int? = null,
    @SerialName("completion_reason") val completionReason: String? = null,
) {
    val effectiveUptimeSeconds: Int?
        get() = uptimeSeconds ?: uptime
}

@Serializable
data class ProcessListResult(
    val processes: List<ProcessEntry> = emptyList(),
)

@Serializable
data class ProcessKillParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("process_id") val processId: String,
    val profile: String? = null,
)

@Serializable
data class ProcessKillResult(
    val status: String = "",
    @SerialName("session_id") val sessionId: String? = null,
    val command: String? = null,
    @SerialName("exit_code") val exitCode: Int? = null,
    val error: String? = null,
)

// ── Wave 4 Pillar 4B: Memory, Learning Graph & Curator ───────────────────────────────────────────

@Serializable
data class MemoryProviderSummary(
    val name: String = "",
    val description: String = "",
    val available: Boolean = false,
    val configured: Boolean = false,
    val status: String = "",
)

@Serializable
data class MemoryBuiltinFiles(
    val memory: Long = 0L,
    val user: Long = 0L,
)

@Serializable
data class MemoryStatusResponse(
    val active: String = "built-in",
    val providers: List<MemoryProviderSummary> = emptyList(),
    @SerialName("builtin_files") val builtinFiles: MemoryBuiltinFiles = MemoryBuiltinFiles(),
)

@Serializable
data class MemoryProviderSelectRequest(
    val provider: String,
)

@Serializable
data class MemoryProviderSelectResponse(
    val ok: Boolean = true,
    val active: String = "",
)

@Serializable
data class MemoryResetRequest(
    val target: String = "all",
)

@Serializable
data class MemoryResetResponse(
    val ok: Boolean = true,
    val deleted: List<String> = emptyList(),
)

@Serializable
data class LearningGraphNode(
    val id: String = "",
    val label: String = "",
    val kind: String = "memory",
    val memorySource: String? = null,
    val timestamp: Long? = null,
    val category: String = "",
    val useCount: Int = 0,
    val state: String = "",
    val createdBy: String? = null,
    val pinned: Boolean = false,
)

@Serializable
data class LearningGraphEdge(
    val source: String = "",
    val target: String = "",
)

@Serializable
data class LearningGraphCluster(
    val category: String = "",
    val count: Int = 0,
)

@Serializable
data class LearningMemoryEntry(
    val source: String = "memory",
    val timestamp: Long? = null,
    val title: String = "",
    val body: String = "",
    val fingerprint: String = "",
)

@Serializable
data class LearningGraphStats(
    val nodes: Int = 0,
    @SerialName("related_edges") val relatedEdges: Int = 0,
    @SerialName("linked_nodes") val linkedNodes: Int = 0,
    @SerialName("memory_nodes") val memoryNodes: Int = 0,
    @SerialName("learned_skills") val learnedSkills: Int = 0,
    val categories: Int = 0,
)

@Serializable
data class LearningGraphResponse(
    val nodes: List<LearningGraphNode> = emptyList(),
    val edges: List<LearningGraphEdge> = emptyList(),
    val clusters: List<LearningGraphCluster> = emptyList(),
    val memory: List<LearningMemoryEntry> = emptyList(),
    val stats: LearningGraphStats = LearningGraphStats(),
)

@Serializable
data class LearningNodeReadResponse(
    val ok: Boolean = true,
    val kind: String = "memory",
    val id: String = "",
    val label: String = "",
    val content: String = "",
)

@Serializable
data class LearningNodeEditRequest(
    val id: String,
    val content: String,
    val profile: String? = null,
)

@Serializable
data class LearningNodeDeleteRequest(
    val id: String,
    val profile: String? = null,
)

@Serializable
data class CuratorStatusResponse(
    val enabled: Boolean = false,
    val paused: Boolean = false,
    @SerialName("interval_hours") val intervalHours: JsonElement? = null,
    @SerialName("last_run_at") val lastRunAt: JsonElement? = null,
)

@Serializable
data class CuratorPauseRequest(
    val paused: Boolean,
)

@Serializable
data class CuratorPauseResponse(
    val ok: Boolean = true,
    val paused: Boolean = false,
)

// ── Wave 4 Pillar 4C: Schema-Driven Config, Raw YAML & `.env` Secrets ────────────────────────────

@Serializable
data class ConfigSchemaField(
    val type: String = "string",
    val description: String = "",
    val category: String = "general",
    val options: List<String> = emptyList(),
    val searchable: Boolean = false,
    val clearable: Boolean = false,
)

@Serializable
data class ConfigSchemaResponse(
    val fields: Map<String, ConfigSchemaField> = emptyMap(),
    @SerialName("category_order") val categoryOrder: List<String> = emptyList(),
)

@Serializable
data class ConfigIssueItem(
    val severity: String = "warning",
    val message: String = "",
    val hint: String? = null,
)

@Serializable
data class ConfigIssuesResponse(
    val issues: List<ConfigIssueItem> = emptyList(),
)

@Serializable
data class RawConfigResponse(
    val yaml: String = "",
    val path: String = "",
)

@Serializable
data class RawConfigUpdateRequest(
    @SerialName("yaml_text") val yamlText: String,
    val profile: String? = null,
)

@Serializable
data class EnvVarEntry(
    @SerialName("is_set") val isSet: Boolean = false,
    @SerialName("redacted_value") val redactedValue: String? = null,
    val description: String = "",
    val url: String? = null,
    val category: String = "other",
    @SerialName("is_password") val isPassword: Boolean = true,
    val tools: List<String> = emptyList(),
    val advanced: Boolean = false,
    @SerialName("channel_managed") val channelManaged: Boolean = false,
    val provider: String = "",
    @SerialName("provider_label") val providerLabel: String = "",
    val custom: Boolean = false,
)

@Serializable
data class EnvVarUpdateRequest(
    val key: String,
    val value: String,
    val profile: String? = null,
) {
    override fun toString(): String = "EnvVarUpdateRequest(key=$key, value=<redacted>, profile=$profile)"
}

@Serializable
data class EnvVarUpdateResponse(
    val ok: Boolean = true,
    val key: String = "",
    @SerialName("config_updates") val configUpdates: List<String> = emptyList(),
)

@Serializable
data class EnvVarDeleteRequest(
    val key: String,
    val profile: String? = null,
)

@Serializable
data class EnvVarDeleteResponse(
    val ok: Boolean = true,
    val key: String = "",
    val removed: Boolean = false,
)

@Serializable
data class EnvVarRevealRequest(
    val key: String,
    val profile: String? = null,
)

@Serializable
data class EnvVarRevealResponse(
    val key: String = "",
    val value: String = "",
) {
    override fun toString(): String = "EnvVarRevealResponse(key=$key, value=<redacted>)"
}

// ── Wave 4 Pillar 4D: Usage Analytics, Live Logs & Ops / Update ──────────────────────────────────

@Serializable
data class AnalyticsDailyRow(
    val day: String = "",
    @SerialName("input_tokens") val inputTokens: Long = 0L,
    @SerialName("output_tokens") val outputTokens: Long = 0L,
    @SerialName("cache_read_tokens") val cacheReadTokens: Long = 0L,
    @SerialName("reasoning_tokens") val reasoningTokens: Long = 0L,
    @SerialName("estimated_cost") val estimatedCost: Double = 0.0,
    @SerialName("actual_cost") val actualCost: Double = 0.0,
    val sessions: Int = 0,
    @SerialName("api_calls") val apiCalls: Int = 0,
)

@Serializable
data class AnalyticsModelRow(
    val model: String = "",
    val provider: String = "",
    @SerialName("input_tokens") val inputTokens: Long = 0L,
    @SerialName("output_tokens") val outputTokens: Long = 0L,
    @SerialName("estimated_cost") val estimatedCost: Double = 0.0,
    @SerialName("actual_cost") val actualCost: Double = 0.0,
    val sessions: Int = 0,
    @SerialName("api_calls") val apiCalls: Int = 0,
)

@Serializable
data class AnalyticsToolRow(
    val tool: String = "",
    val count: Int = 0,
    val percentage: Double = 0.0,
)

@Serializable
data class AnalyticsTotals(
    @SerialName("total_input") val totalInput: Long = 0L,
    @SerialName("total_output") val totalOutput: Long = 0L,
    @SerialName("total_cache_read") val totalCacheRead: Long = 0L,
    @SerialName("total_reasoning") val totalReasoning: Long = 0L,
    @SerialName("total_estimated_cost") val totalEstimatedCost: Double = 0.0,
    @SerialName("total_actual_cost") val totalActualCost: Double = 0.0,
    @SerialName("total_sessions") val totalSessions: Int = 0,
    @SerialName("total_api_calls") val totalApiCalls: Int = 0,
    @SerialName("distinct_models") val distinctModels: Int = 0,
)

@Serializable
data class AnalyticsUsageResponse(
    @SerialName("period_days") val periodDays: Int = 30,
    val daily: List<AnalyticsDailyRow> = emptyList(),
    @SerialName("by_model") val byModel: List<AnalyticsModelRow> = emptyList(),
    val totals: AnalyticsTotals = AnalyticsTotals(),
    val tools: List<AnalyticsToolRow> = emptyList(),
)

@Serializable
data class HostLogsResponse(
    val file: String = "agent",
    val lines: List<String> = emptyList(),
)

@Serializable
data class HermesUpdateCommit(
    val sha: String = "",
    val summary: String = "",
    val author: String = "",
    val at: Long = 0L,
)

@Serializable
data class HermesUpdateCheckResponse(
    @SerialName("install_method") val installMethod: String = "",
    @SerialName("current_version") val currentVersion: String = "",
    val behind: Int? = null,
    @SerialName("update_available") val updateAvailable: Boolean = false,
    @SerialName("can_apply") val canApply: Boolean = false,
    @SerialName("channel_selectable") val channelSelectable: Boolean = false,
    @SerialName("update_command") val updateCommand: String = "",
    val message: String? = null,
    val channel: String? = null,
    val branch: String? = null,
    @SerialName("source_version") val sourceVersion: String? = null,
    val commits: List<HermesUpdateCommit> = emptyList(),
)

@Serializable
data class HermesUpdateStartRequest(
    val force: Boolean = false,
    val escalate: Boolean = false,
)

@Serializable
data class HermesUpdateStartResponse(
    val ok: Boolean = false,
    val pid: Int? = null,
    val name: String = "hermes-update",
    @SerialName("action_id") val actionId: String? = null,
    val error: String? = null,
    val message: String? = null,
    @SerialName("update_command") val updateCommand: String? = null,
)

@Serializable
data class HermesUpdateChannelRequest(
    val channel: String,
)

@Serializable
data class HermesUpdateCancelResponse(
    val ok: Boolean = true,
    val cancelled: Boolean = true,
    @SerialName("pending_exit") val pendingExit: Boolean = false,
)
