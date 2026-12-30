package app.pixelmark.hylo.core.network.demo

import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.entity.SessionTagCrossRefEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.protocol.AgentPluginHubItem
import app.pixelmark.hylo.core.protocol.AnalyticsDailyRow
import app.pixelmark.hylo.core.protocol.AnalyticsModelRow
import app.pixelmark.hylo.core.protocol.AnalyticsToolRow
import app.pixelmark.hylo.core.protocol.AnalyticsTotals
import app.pixelmark.hylo.core.protocol.AnalyticsUsageResponse
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.AuxiliaryMainModel
import app.pixelmark.hylo.core.protocol.AuxiliaryModelsResponse
import app.pixelmark.hylo.core.protocol.AuxiliaryTaskSlot
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.protocol.ConfigSchemaField
import app.pixelmark.hylo.core.protocol.ConfigSchemaResponse
import app.pixelmark.hylo.core.protocol.CredentialPoolEntry
import app.pixelmark.hylo.core.protocol.CredentialPoolProvider
import app.pixelmark.hylo.core.protocol.CredentialPoolResponse
import app.pixelmark.hylo.core.protocol.CronBlueprintEntry
import app.pixelmark.hylo.core.protocol.CronBlueprintPrefill
import app.pixelmark.hylo.core.protocol.CronDeliveryTarget
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CronRunRow
import app.pixelmark.hylo.core.protocol.CuratorStatusResponse
import app.pixelmark.hylo.core.protocol.EnvVarEntry
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveryItem
import app.pixelmark.hylo.core.protocol.EventTriggerFilter
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiFollowUp
import app.pixelmark.hylo.core.protocol.GitBranchEntry
import app.pixelmark.hylo.core.protocol.GitPrListItem
import app.pixelmark.hylo.core.protocol.GitReviewFileItem
import app.pixelmark.hylo.core.protocol.GitStatusFile
import app.pixelmark.hylo.core.protocol.GitStatusResponse
import app.pixelmark.hylo.core.protocol.GitWorktreeEntry
import app.pixelmark.hylo.core.protocol.HermesUpdateCheckResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.InstalledSkillItem
import app.pixelmark.hylo.core.protocol.KanbanBoardMeta
import app.pixelmark.hylo.core.protocol.KanbanCommentItem
import app.pixelmark.hylo.core.protocol.KanbanRunItem
import app.pixelmark.hylo.core.protocol.KanbanTaskCard
import app.pixelmark.hylo.core.protocol.KanbanWorkflowColumn
import app.pixelmark.hylo.core.protocol.KanbanWorkflowResponse
import app.pixelmark.hylo.core.protocol.LearningGraphCluster
import app.pixelmark.hylo.core.protocol.LearningGraphEdge
import app.pixelmark.hylo.core.protocol.LearningGraphNode
import app.pixelmark.hylo.core.protocol.LearningGraphResponse
import app.pixelmark.hylo.core.protocol.LearningGraphStats
import app.pixelmark.hylo.core.protocol.LearningMemoryEntry
import app.pixelmark.hylo.core.protocol.McpProbeTool
import app.pixelmark.hylo.core.protocol.McpServerConfigItem
import app.pixelmark.hylo.core.protocol.McpServerLiveStatusItem
import app.pixelmark.hylo.core.protocol.MemoryBuiltinFiles
import app.pixelmark.hylo.core.protocol.MemoryProviderSummary
import app.pixelmark.hylo.core.protocol.MemoryStatusResponse
import app.pixelmark.hylo.core.protocol.MoaConfigResponse
import app.pixelmark.hylo.core.protocol.MoaModelSlot
import app.pixelmark.hylo.core.protocol.ModelCapabilities
import app.pixelmark.hylo.core.protocol.ModelCapabilitiesInfo
import app.pixelmark.hylo.core.protocol.ModelInfoResponse
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ModelOptionsResult
import app.pixelmark.hylo.core.protocol.ProcessEntry
import app.pixelmark.hylo.core.protocol.ProfileCanonicalSession
import app.pixelmark.hylo.core.protocol.ProfileDescriptor
import app.pixelmark.hylo.core.protocol.RoomActor
import app.pixelmark.hylo.core.protocol.RoomContext
import app.pixelmark.hylo.core.protocol.RoomDescriptor
import app.pixelmark.hylo.core.protocol.RoomEvent
import app.pixelmark.hylo.core.protocol.RoomMember
import app.pixelmark.hylo.core.protocol.RoomMemberTarget
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.core.protocol.ToolLabel
import app.pixelmark.hylo.core.protocol.ToolsetSummaryItem
import app.pixelmark.hylo.core.protocol.UsageBarDescriptor
import app.pixelmark.hylo.core.protocol.UsageBarsResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Exact `DM-D4` simulated-action copy and deterministic fixture data (`DM-D5`..`DM-D9`).
 */
object DemoActionCopy {
    const val GENERIC_FALLBACK: String = "Action simulated in offline demo mode. No host was changed."
    const val CONFIG_SCHEMA_SAVED: String = "Config saved in demo memory. No host was changed."
    const val RAW_YAML_SAVED: String = "YAML saved in demo memory. No host was changed."
    const val WORKSPACE_FILE_SAVED: String = "File updated in demo memory. No host file was changed."
    const val WORKSPACE_FILE_DELETED: String = "File removed from the demo workspace. No host file was changed."
    const val PROFILE_UPDATED: String = "Profile updated in demo memory. No host profile was changed."
    const val PROFILE_DELETED: String = "Profile removed from the demo workspace. No host profile was changed."
    const val GIT_COMMIT_CREATED: String = "Commit created in the demo repository. No host repository was changed."
    const val GIT_PUSH_SIMULATED: String = "Push simulated. No remote repository was contacted."
    const val GIT_PR_SIMULATED: String = "Pull request simulated. No remote repository was contacted."
    const val ROUTINE_COMPLETED: String = "Routine completed in demo memory. No host job ran."
    const val ROUTINE_SCHEDULE_UPDATED: String = "Routine schedule updated in demo memory. No host schedule was changed."
    const val KANBAN_UPDATED: String = "Kanban updated in demo memory. No host board was changed."
    const val APPROVAL_RECORDED: String = "Approval recorded for this demo turn. No command ran."
    const val APPROVAL_RULE_SAVED: String = "Approval rule saved in demo memory. No command ran."
    const val HERMES_UPDATE_SIMULATED: String = "Update simulated. No host packages were changed."
    const val MEMORY_RESET: String = "Demo memory reset. No host memory was changed."
    const val PROCESS_STOPPED: String = "Process stopped in the demo runtime. No host process was signaled."
    const val ENV_SAVED: String = "Placeholder updated in demo memory. No secret was stored."
    const val ENV_REVEAL_NOTE: String = "Demo placeholder only. No secret was stored."
    const val ENV_PLACEHOLDER_SECRET: String = "demo-placeholder-not-a-secret"
    const val BROWSER_UNAVAILABLE: String =
        "Live browser streaming is unavailable in the offline demo. The browser session is simulated."
    const val KEEP_ALIVE_DISABLED: String = "Background connection is disabled in the offline demo."
    const val REPLY_STOPPED: String = "Demo reply stopped. The partial response is saved in this session."
    const val ENTRY_FAILED: String = "Demo setup did not finish. No gateway was contacted. Try again."
    const val EXIT_FAILED: String = "Demo data was not fully cleared. Hylo is still offline. Try exiting again."
    const val ROOM_USER_REPLY: String =
        "Offline demo reply. The launch gate stays unchanged. Open Routines to inspect the remaining checks."
}

internal data class DemoProfileSpec(
    val profileName: String,
    val displayName: String,
    val botTitle: String,
    val description: String,
    val modelName: String,
    val providerName: String,
    val seedColorArgb: Int,
    val shapeId: String,
    val isDefault: Boolean,
    val isActiveOnHost: Boolean,
    val isPinned: Boolean,
    val canonicalSessionId: String,
    val pinnedBoardId: String?,
    val soulMarkdown: String,
)

internal data class DemoSessionSpec(
    val sessionId: String,
    val profileName: String,
    val title: String,
    val preview: String,
    val lastReply: String,
    val model: String,
    val source: String,
    val isPinned: Boolean,
    val isArchived: Boolean,
    val ageMs: Long,
    val folderId: String?,
    val rows: List<StoredTranscriptRow>,
)

internal data class DemoWorkspaceFile(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val language: String = "",
    val mimeType: String = "text/plain",
    var content: String = "",
)

object DemoGatewaySeedData {
    private val nyZone: ZoneId = ZoneId.of("America/New_York")
    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun buildDemoMachine(nowMs: Long = System.currentTimeMillis()): MachineEntity = MachineEntity(
        machineId = DemoModeConstants.DEMO_MACHINE_ID,
        displayName = DemoModeConstants.DEMO_MACHINE_DISPLAY_NAME,
        baseUrl = DemoModeConstants.DEMO_BASE_URL,
        authKind = AuthKind.SESSION_TOKEN,
        authProviderName = DemoModeConstants.DEMO_AUTH_PROVIDER,
        allowPrivateCleartext = false,
        activeProfileName = MachineEntity.DEFAULT_PROFILE_NAME,
        isPrimary = true,
        lastConnectedAtEpochMs = nowMs,
        createdAtEpochMs = nowMs,
    )

    internal val profileSpecs: List<DemoProfileSpec> = listOf(
        DemoProfileSpec(
            profileName = "default",
            displayName = "Mara",
            botTitle = "Release desk",
            description = "Release coordinator who turns research, checks, and review notes into a clear launch decision.",
            modelName = "demo-reasoner-large",
            providerName = DemoModeConstants.DEMO_AUTH_PROVIDER,
            seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
            shapeId = "COOKIE_9",
            isDefault = true,
            isActiveOnHost = true,
            isPinned = true,
            canonicalSessionId = DemoModeConstants.SESSION_BRIEF_ID,
            pinnedBoardId = DemoModeConstants.DEMO_GENUI_BOARD_ID,
            soulMarkdown = """
                |# Mara
                |
                |## Role
                |Release coordinator for the demo workspace.
                |
                |## Working style
                |Lead with the decision. Cite local evidence. Separate verified checks from open work. Keep summaries short enough to act on.
                |
                |## Boundaries
                |Never claim a host mutation or network request occurred. Keep edits inside demo memory and name unfinished checks explicitly.
            """.trimMargin(),
        ),
        DemoProfileSpec(
            profileName = "research",
            displayName = "Theo",
            botTitle = "Evidence review",
            description = "Evidence analyst who compares implementation options and cites local workspace sources.",
            modelName = "demo-researcher-large",
            providerName = DemoModeConstants.DEMO_AUTH_PROVIDER,
            seedColorArgb = AgentIdentityDefaults.PETROL_TEAL_ARGB,
            shapeId = "CLOVER_4",
            isDefault = false,
            isActiveOnHost = true,
            isPinned = false,
            canonicalSessionId = DemoModeConstants.SESSION_ARCH_ID,
            pinnedBoardId = null,
            soulMarkdown = """
                |# Theo
                |
                |## Role
                |Evidence analyst for architecture and implementation reviews.
                |
                |## Working style
                |Compare options on the same criteria. Cite workspace files by path. Prefer a small verified claim over a broad guess.
                |
                |## Boundaries
                |Do not invent external sources, benchmark results, or citations. Mark missing evidence and propose the cheapest local check.
            """.trimMargin(),
        ),
        DemoProfileSpec(
            profileName = "ops",
            displayName = "Priya",
            botTitle = "Launch operations",
            description = "Operations engineer who watches canaries, routines, rollout gates, and release artifacts.",
            modelName = "demo-operator-small",
            providerName = DemoModeConstants.DEMO_AUTH_PROVIDER,
            seedColorArgb = AgentIdentityDefaults.COPPER_SPARK_ARGB,
            shapeId = "PENTAGON",
            isDefault = false,
            isActiveOnHost = true,
            isPinned = false,
            canonicalSessionId = DemoModeConstants.SESSION_OPS_ID,
            pinnedBoardId = null,
            soulMarkdown = """
                |# Priya
                |
                |## Role
                |Operations engineer for canaries, routines, and release gates.
                |
                |## Working style
                |Report the current state first. Include the metric, window, and remaining gate. Keep rollback and promotion conditions separate.
                |
                |## Boundaries
                |Never report a real deploy, process signal, schedule change, or notification. All operational effects stay simulated and local.
            """.trimMargin(),
        ),
        DemoProfileSpec(
            profileName = "design",
            displayName = "June",
            botTitle = "Design review",
            description = "Product design reviewer who checks narrow-screen hierarchy, interaction states, and release copy.",
            modelName = "demo-editor-medium",
            providerName = DemoModeConstants.DEMO_AUTH_PROVIDER,
            seedColorArgb = AgentIdentityDefaults.PLUM_EDITORIAL_ARGB,
            shapeId = "SUNNY",
            isDefault = false,
            isActiveOnHost = false,
            isPinned = false,
            canonicalSessionId = DemoModeConstants.SESSION_DESIGN_ID,
            pinnedBoardId = null,
            soulMarkdown = """
                |# June
                |
                |## Role
                |Product design reviewer for compact Android surfaces and release copy.
                |
                |## Working style
                |Check hierarchy before decoration. Test 320dp and 390dp widths, large text, keyboard focus, and recovery states. Name the smallest useful fix.
                |
                |## Boundaries
                |Do not hide demo status, truncate exit actions, or use alarm color for routine simulation. Preserve Material 3 Expressive restraint.
            """.trimMargin(),
        ),
    )

    fun buildAgentProfileEntities(nowMs: Long = System.currentTimeMillis()): List<AgentProfileEntity> {
        val sessionsById = buildSessionSpecs(nowMs).associateBy { it.sessionId }
        return profileSpecs.map { spec ->
            val canon = sessionsById[spec.canonicalSessionId]
            AgentProfileEntity(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                profileName = spec.profileName,
                displayName = spec.displayName,
                description = spec.description,
                modelName = spec.modelName,
                providerName = spec.providerName,
                isActiveOnHost = spec.isActiveOnHost,
                seedColorArgb = spec.seedColorArgb,
                shapeId = spec.shapeId,
                pinnedBoardId = spec.pinnedBoardId,
                canonicalSessionId = spec.canonicalSessionId,
                canonicalSessionTitle = canon?.title ?: "${spec.displayName} workspace",
                canonicalSessionLastActiveMs = canon?.let { nowMs - it.ageMs } ?: (nowMs - 4 * 3_600_000L),
                botTitle = spec.botTitle,
                isPinned = spec.isPinned,
                isHidden = false,
                updatedAtEpochMs = nowMs,
            )
        }
    }

    internal fun buildProfileDescriptors(nowMs: Long = System.currentTimeMillis()): List<ProfileDescriptor> {
        val sessionsById = buildSessionSpecs(nowMs).associateBy { it.sessionId }
        return profileSpecs.map { spec ->
            val canon = sessionsById[spec.canonicalSessionId]
            val canonSummary = canon?.let {
                val activeSec = (nowMs - it.ageMs) / 1_000.0
                ProfileCanonicalSession(
                    id = it.sessionId,
                    resolvedId = it.sessionId,
                    title = it.title,
                    preview = it.preview,
                    startedAt = activeSec - 120.0,
                    lastActive = activeSec,
                    messageCount = it.rows.size,
                )
            }
            ProfileDescriptor(
                name = spec.profileName,
                path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/.profiles/${spec.profileName}",
                model = spec.modelName,
                provider = spec.providerName,
                description = spec.description,
                displayName = spec.displayName,
                botTitle = spec.botTitle,
                hasEnv = true,
                hasAvatar = false,
                gatewayRunning = spec.isActiveOnHost,
                canonicalSession = canonSummary,
                lastSession = canonSummary,
            )
        }
    }

    internal fun buildSessionSpecs(nowMs: Long = System.currentTimeMillis()): List<DemoSessionSpec> {
        val nowSec = nowMs / 1_000.0
        val briefMarkdown = """
            |# Release readiness
            |
            |## Recommendation
            |
            |Ship the **25% canary**, but hold automatic promotion until the 30-minute soak finishes. It keeps the rollback boundary small and stays inside the latency budget.
            |
            |### Evidence
            |
            || Check | 25% canary | Full rollout |
            || :--- | ---: | ---: |
            || Sessions exposed | 250 | 1,000 |
            || p99 first token | 38 ms | 41 ms |
            || Error rate | 0.02% | 0.03% |
            || Rollback time | 45 s | 90 s |
            |
            |The full rollout also meets the latency budget, but it exposes four times as many sessions before the soak completes.
            |
            |## Pacing config
            |
            |```kotlin
            |data class ReleaseGate(
            |    val canaryPercent: Int = 25,
            |    val soakMinutes: Int = 30,
            |    val maxP99Ms: Int = 42,
            |    val maxErrorRate: Double = 0.0005,
            |)
            |```
            |
            |## Review cost
            |
            |Sorting changed files by risk costs ${'$'}\mathcal{O}(n \log n)${'$'} before review assignment.
            |
            |${'$'}${'$'}
            |\text{Review budget} = \frac{\text{changed files} \times \text{risk weight}}{\text{reviewers}}
            |${'$'}${'$'}
            |
            |The board below mirrors this recommendation. Checklist changes are stored locally in this demo session.
            |
            |::blocks{id="${DemoModeConstants.DEMO_GENUI_BOARD_ID}"}
        """.trimMargin()

        val archMarkdown = """
            |## Decision
            |
            |Use the **16 ms batching window**. It preserves responsive streaming while avoiding a flush for every rendered frame.
            |
            || Criterion | 16 ms batch | Every frame |
            || :--- | :--- | :--- |
            || Flush calls in a 96-frame burst | 6 | 96 |
            || Visible update cadence | About 60 Hz | Up to display rate |
            || State handling | One bounded queue | Repeated queue drains |
            || Backpressure behavior | Coalesce pending frames | Render every pending frame |
            |
            |The local pipeline already owns a `FrameBatcher`, so the smaller change is to keep batching there rather than add a second flush policy in the UI.
            |
            |### Sources
            |
            |1. `docs/architecture.md`, section **Streaming pipeline**.
            |2. `src/pipeline.py`, class `FrameBatcher`.
            |3. `config.yaml`, key `stream.flush_interval_ms`.
            |
            |No external sources were used for this comparison.
        """.trimMargin()

        val cronMarkdown = """
            |## Weekday release digest
            |
            |- **18 checks passed.** Unit and Compose suites are green.
            |- **Canary is stable.** Current p99 first-token latency is 38 ms with a 0.02% error rate.
            |- **2 gates remain.** Finish the 30-minute soak and publish the release notes.
            |- **1 document needs attention.** The architecture note still names a 12 ms flush interval; config uses 16 ms.
            |
            |### Next action
            |
            |Keep automatic promotion disabled. Use the checkpoint report in Inbox for the release-note draft.
        """.trimMargin()

        val briefTime = nowSec - 8 * 60.0
        val archTime = nowSec - 26 * 60.0
        val cronTime = nowSec - 2 * 3600.0
        val opsTime = nowSec - 3 * 3600.0
        val archiveTime = nowSec - 3 * 86400.0

        return listOf(
            DemoSessionSpec(
                sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                profileName = "default",
                title = "Release readiness & launch board",
                preview = "Ship the 25% canary and hold promotion until the soak finishes.",
                lastReply = "Ship the 25% canary and hold promotion until the soak finishes.",
                model = "demo-reasoner-large",
                source = "gui",
                isPinned = true,
                isArchived = false,
                ageMs = 8L * 60_000L,
                folderId = "demo-folder-1",
                rows = listOf(
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = "Compare the two rollout options, show the pacing config, and give me a board I can check off.",
                        timestamp = briefTime - 40.0,
                        rowId = 101L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "tool",
                        role = "tool",
                        toolCallId = "demo-tool-1",
                        name = "workspace.read",
                        context = "path=\"docs/release-gate.md\"",
                        args = buildJsonObject { put("path", "docs/release-gate.md") },
                        labels = listOf(ToolLabel(kind = "read", name = "Read release gate")),
                        text = "Loaded 24 changed files and 4 gate checks from the local demo workspace.",
                        timestamp = briefTime - 30.0,
                        rowId = 102L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "tool",
                        role = "tool",
                        toolCallId = "demo-tool-2",
                        name = "release.metrics",
                        context = "window=\"30m\", deployment=\"canary-25\"",
                        args = buildJsonObject {
                            put("window", "30m")
                            put("deployment", "canary-25")
                        },
                        labels = listOf(ToolLabel(kind = "metrics", name = "Query canary metrics")),
                        text = "Simulated fixture: 250 sessions, p99 38 ms, error rate 0.02%.",
                        timestamp = briefTime - 20.0,
                        rowId = 103L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "assistant",
                        reasoning = "I compared exposure, tail latency, and rollback cost. The 25% canary meets the 42 ms budget in all four regions. I will keep the recommendation conditional on the unfinished soak check.",
                        text = briefMarkdown,
                        timestamp = briefTime,
                        rowId = 104L,
                    ),
                ),
            ),
            DemoSessionSpec(
                sessionId = DemoModeConstants.SESSION_ARCH_ID,
                profileName = "research",
                title = "Batching vs immediate flush",
                preview = "Use the 16 ms batching window and keep the flush logic in one place.",
                lastReply = "Use the 16 ms batching window and keep the flush logic in one place.",
                model = "demo-researcher-large",
                source = "gui",
                isPinned = false,
                isArchived = false,
                ageMs = 26L * 60_000L,
                folderId = "demo-folder-1",
                rows = listOf(
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = "Compare batching every 16 ms with flushing every frame. Keep the recommendation tied to our workspace.",
                        timestamp = archTime - 30.0,
                        rowId = 201L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "assistant",
                        text = archMarkdown,
                        timestamp = archTime,
                        rowId = 202L,
                    ),
                ),
            ),
            DemoSessionSpec(
                sessionId = DemoModeConstants.SESSION_CRON_ID,
                profileName = "ops",
                title = "Weekday release digest",
                preview = "18 checks passed. Two launch gates remain open.",
                lastReply = "18 checks passed. Two launch gates remain open.",
                model = "demo-operator-small",
                source = "cron",
                isPinned = false,
                isArchived = false,
                ageMs = 2L * 3_600_000L,
                folderId = null,
                rows = listOf(
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = "Run the weekday release digest and deliver only changes since yesterday.",
                        timestamp = cronTime - 25.0,
                        rowId = 301L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "assistant",
                        text = cronMarkdown,
                        timestamp = cronTime,
                        rowId = 302L,
                    ),
                ),
            ),
            DemoSessionSpec(
                sessionId = DemoModeConstants.SESSION_OPS_ID,
                profileName = "ops",
                title = "Canary soak check",
                preview = "The gate stays closed until the 30-minute window completes.",
                lastReply = "The gate stays closed until the 30-minute window completes.",
                model = "demo-operator-small",
                source = "gui",
                isPinned = false,
                isArchived = false,
                ageMs = 3L * 3_600_000L,
                folderId = null,
                rows = listOf(
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = "Priya, what is left before promotion?",
                        timestamp = opsTime - 90.0,
                        rowId = 401L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "assistant",
                        text = "The soak is at 24 of 30 minutes. No checks are blocked, and p99 remains 38 ms. Hold promotion until the timer finishes and the release notes are published.",
                        timestamp = opsTime - 60.0,
                        rowId = 402L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = "Keep the gate closed. I will review the board now.",
                        timestamp = opsTime - 30.0,
                        rowId = 403L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "assistant",
                        text = "The gate stays closed. I will record the final soak result on the launch board when the window completes.",
                        timestamp = opsTime,
                        rowId = 404L,
                    ),
                ),
            ),
            DemoSessionSpec(
                sessionId = DemoModeConstants.SESSION_ARCHIVE_ID,
                profileName = "default",
                title = "Store listing copy pass",
                preview = "Explore every hub in a local demo workspace with no account or network connection.",
                lastReply = "Explore every hub in a local demo workspace with no account or network connection.",
                model = "demo-reasoner-large",
                source = "gui",
                isPinned = false,
                isArchived = true,
                ageMs = 3L * 86_400_000L,
                folderId = null,
                rows = listOf(
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "user",
                        text = "Reduce the store note to one paragraph and keep the offline claims precise.",
                        timestamp = archiveTime - 20.0,
                        rowId = 501L,
                    ),
                    StoredTranscriptRow(
                        rowKind = "message",
                        role = "assistant",
                        text = "Explore Chats, Agents, Routines, Unified Inbox, and Host controls in a local demo workspace. Demo mode uses seeded content and simulated replies, requires no account or network connection, and clears its data on exit.",
                        timestamp = archiveTime,
                        rowId = 502L,
                    ),
                ),
            ),
        )
    }

    fun buildSessionSummaryEntities(nowMs: Long = System.currentTimeMillis()): List<SessionSummaryEntity> =
        buildSessionSpecs(nowMs).map { spec ->
            val activeMs = nowMs - spec.ageMs
            SessionSummaryEntity(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                profileName = spec.profileName,
                sessionId = spec.sessionId,
                title = spec.title,
                preview = spec.preview,
                lastReply = spec.lastReply,
                model = spec.model,
                source = spec.source,
                gitBranch = "main",
                cwd = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                messageCount = spec.rows.size,
                isRunning = false,
                isPinned = spec.isPinned,
                isArchived = spec.isArchived,
                lastActiveAtEpochMs = activeMs,
                updatedAtEpochMs = activeMs,
                workspace = DemoModeConstants.DEMO_WORKSPACE_ROOT,
                lastReadAtEpochMs = activeMs,
                folderId = spec.folderId,
            )
        }

    fun buildTranscriptCacheEntities(nowMs: Long = System.currentTimeMillis()): List<SessionTranscriptCacheEntity> =
        buildSessionSpecs(nowMs).map { spec ->
            SessionTranscriptCacheEntity.fromRows(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                profileName = spec.profileName,
                sessionId = spec.sessionId,
                rows = spec.rows,
                sessionTitle = spec.title,
                modelLabel = spec.model,
                cachedAtEpochMs = nowMs,
                lastAccessedAtEpochMs = nowMs - spec.ageMs,
            )
        }

    fun buildChatFolderEntity(nowMs: Long = System.currentTimeMillis()): ChatFolderEntity =
        ChatFolderEntity(
            folderId = "demo-folder-1",
            machineId = DemoModeConstants.DEMO_MACHINE_ID,
            name = "Release review",
            parentFolderId = null,
            sortOrder = 0,
            createdAtEpochMs = nowMs,
            updatedAtEpochMs = nowMs,
        )

    fun buildChatTagEntity(nowMs: Long = System.currentTimeMillis()): ChatTagEntity =
        ChatTagEntity(
            tagId = "demo-tag-1",
            machineId = DemoModeConstants.DEMO_MACHINE_ID,
            name = "launch",
            createdAtEpochMs = nowMs,
            updatedAtEpochMs = nowMs,
        )

    fun buildSessionTagCrossRef(): SessionTagCrossRefEntity =
        SessionTagCrossRefEntity(
            machineId = DemoModeConstants.DEMO_MACHINE_ID,
            profileName = "default",
            sessionId = DemoModeConstants.SESSION_BRIEF_ID,
            tagId = "demo-tag-1",
        )

    fun buildGenUiBoardResponse(): GenUiBoardResponse {
        val blocks: List<JsonElement> = listOf(
            buildJsonObject {
                put("type", "heading")
                put("text", "Release readiness")
            },
            buildJsonObject {
                put("type", "kpis")
                put(
                    "items",
                    buildJsonArray {
                        add(buildJsonObject { put("label", "Checks passed"); put("value", 18) })
                        add(buildJsonObject { put("label", "p99 first token"); put("value", 38); put("unit", "ms") })
                        add(buildJsonObject { put("label", "Error rate"); put("value", 0.02); put("unit", "%") })
                        add(buildJsonObject { put("label", "Open blockers"); put("value", 0) })
                    },
                )
            },
            buildJsonObject {
                put("type", "chart")
                put("kind", "combo")
                put("title", "Checks passed this week")
                put(
                    "x",
                    buildJsonArray {
                        add(JsonPrimitive("Mon"))
                        add(JsonPrimitive("Tue"))
                        add(JsonPrimitive("Wed"))
                        add(JsonPrimitive("Thu"))
                        add(JsonPrimitive("Fri"))
                    },
                )
                put(
                    "series",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("name", "Target")
                                put(
                                    "data",
                                    buildJsonArray {
                                        add(JsonPrimitive(10))
                                        add(JsonPrimitive(12))
                                        add(JsonPrimitive(14))
                                        add(JsonPrimitive(16))
                                        add(JsonPrimitive(18))
                                    },
                                )
                            },
                        )
                        add(
                            buildJsonObject {
                                put("name", "Actual")
                                put(
                                    "data",
                                    buildJsonArray {
                                        add(JsonPrimitive(11))
                                        add(JsonPrimitive(13))
                                        add(JsonPrimitive(13))
                                        add(JsonPrimitive(17))
                                        add(JsonPrimitive(18))
                                    },
                                )
                            },
                        )
                    },
                )
            },
            buildJsonObject {
                put("type", "checklist")
                put("title", "Launch gate")
                put(
                    "items",
                    buildJsonArray {
                        add(buildJsonObject { put("text", "Verify regional p99 under 42 ms"); put("done", true) })
                        add(buildJsonObject { put("text", "Run unit and Compose checks"); put("done", true) })
                        add(buildJsonObject { put("text", "Finish 30-minute canary soak"); put("done", false) })
                        add(buildJsonObject { put("text", "Publish release notes"); put("done", false) })
                    },
                )
            },
        )
        return GenUiBoardResponse(
            version = 1,
            followUps = listOf(
                GenUiFollowUp(label = "Explain the canary choice", run = "Explain the canary choice"),
                GenUiFollowUp(label = "Draft the release announcement", run = "Draft the release announcement"),
            ),
            blocks = blocks,
        )
    }

    const val GENUI_BOARD_MARKDOWN_FALLBACK: String = """# Release readiness

- Checks passed: 18
- p99 first token: 38 ms
- Error rate: 0.02%
- Open blockers: 0

## Launch gate

- [x] Verify regional p99 under 42 ms
- [x] Run unit and Compose checks
- [ ] Finish 30-minute canary soak
- [ ] Publish release notes"""

    // ── DM-D7 Canned Interactive Streaming Replies ───────────────────────────────────────────────

    private val REPLY_A_TRIGGERS = listOf("release", "board", "kpi", "chart", "checklist", "canary")
    private val REPLY_B_TRIGGERS = listOf("markdown", "code", "math", "latex", "table", "format")
    private val REPLY_C_TRIGGERS = listOf("inbox", "routine", "kanban", "cron", "artifact")

    private fun containsAnyWordBoundary(prompt: String, keywords: List<String>): Boolean {
        val lower = prompt.lowercase(Locale.ROOT)
        return keywords.any { kw ->
            val regex = Regex("""\b${Regex.escape(kw)}\b""")
            regex.containsMatchIn(lower)
        }
    }

    fun selectCannedReply(prompt: String): String = when {
        containsAnyWordBoundary(prompt, REPLY_A_TRIGGERS) -> """
            |**Offline demo reply.** This response is generated locally. No prompt or request left the device.
            |
            |The seeded launch gate has **2 completed checks and 2 open checks**. The 25% canary reports `38 ms` p99 first-token latency and `0.02%` errors.
            |
            |Next, finish the soak and publish the release notes. Open **Release readiness & launch board** to inspect the chart and toggle checklist items.
        """.trimMargin()

        containsAnyWordBoundary(prompt, REPLY_B_TRIGGERS) -> """
            |**Offline demo reply.** This local response demonstrates Hylo's renderer without a gateway.
            |
            |## Formatting sample
            |
            || Block | Rendered example |
            || :--- | :--- |
            || Inline code | `local = true` |
            || Math | ${'$'}p_{99} = 38\,\mathrm{ms}${'$'} |
            || Code block | Kotlin below |
            |
            |```kotlin
            |val reply = DemoReply(
            |    source = "local",
            |    networkRequests = 0,
            |)
            |```
            |
            |Use **Release readiness & launch board** for the full editorial example with headings, a GFM table, display math, tools, and GenUI.
        """.trimMargin()

        containsAnyWordBoundary(prompt, REPLY_C_TRIGGERS) -> """
            |**Offline demo reply.** This operations summary comes from local demo state. No host was contacted.
            |
            |- **Routines:** 3 cron jobs and 2 event triggers are seeded.
            |- **Kanban:** 1 task is running, 1 is ready, 1 is in review, and 2 are done. One reviewer-tour task remains in Todo.
            |- **Inbox:** 3 unread items need review. The artifact result includes a Markdown report and a CSV file.
            |
            |Open **Routines** or **Unified Inbox** to change local state. Exiting demo clears those changes.
        """.trimMargin()

        else -> """
            |**Offline demo reply.** Your message stayed on this device and no external request was made.
            |
            |Choose a seeded path:
            |
            |- `Show the launch board`
            |- `Demonstrate Markdown`
            |- `Summarize my routines`
            |
            |This is a canned response, not a live model answer.
        """.trimMargin()
    }

    const val STREAM_REASONING_CHUNK_1: String =
        "Checking the local demo workspace for a matching seeded response.\n"
    const val STREAM_REASONING_CHUNK_2: String =
        "Preparing a simulated answer. Network access stays blocked."
    const val STREAM_TOOL_NAME: String = "demo_workspace_lookup"
    const val STREAM_TOOL_LABEL: String = "Local demo lookup"
    const val STREAM_TOOL_RESULT: String = "Matched local demo fixtures. 0 network requests."

    // ── DM-D5 Seeded Room ────────────────────────────────────────────────────────────────────────

    internal fun buildSeededRoom(nowSec: Double): TupleRoomSeed {
        val members = listOf(
            RoomMember(memberId = "m-default", profile = "default", handle = "mara", displayName = "Mara", target = RoomMemberTarget(profile = "default")),
            RoomMember(memberId = "m-research", profile = "research", handle = "theo", displayName = "Theo", target = RoomMemberTarget(profile = "research")),
            RoomMember(memberId = "m-ops", profile = "ops", handle = "priya", displayName = "Priya", target = RoomMemberTarget(profile = "ops")),
        )
        val descriptor = RoomDescriptor(
            roomId = DemoModeConstants.DEMO_ROOM_ID,
            name = "Launch room",
            members = members,
            authorityGatewayId = DemoModeConstants.DEMO_MACHINE_ID,
            authorityEpoch = 1L,
            revision = 4L,
            createdAt = nowSec - 3600.0,
            updatedAt = nowSec - 600.0,
            latestSeq = 4L,
        )
        val context = RoomContext(
            purpose = "Coordinate the 25% canary release and launch gates.",
            notes = "Hold promotion until the 30-minute soak finishes and release notes are complete.",
            routing = "everyone",
            leadMemberId = "m-default",
        )
        val events = listOf(
            RoomEvent(
                roomId = DemoModeConstants.DEMO_ROOM_ID,
                seq = 1L,
                eventId = "demo-evt-1",
                kind = "message",
                actor = RoomActor(kind = "agent", id = "m-default", profile = "default", displayName = "Mara"),
                payload = buildJsonObject { put("text", "The 25% canary is the candidate. What still blocks promotion?") },
                createdAt = nowSec - 1800.0,
            ),
            RoomEvent(
                roomId = DemoModeConstants.DEMO_ROOM_ID,
                seq = 2L,
                eventId = "demo-evt-2",
                kind = "message",
                actor = RoomActor(kind = "agent", id = "m-research", profile = "research", displayName = "Theo"),
                payload = buildJsonObject { put("text", "The transport comparison is ready for review. Local evidence favors the 16 ms batching window.") },
                createdAt = nowSec - 1500.0,
            ),
            RoomEvent(
                roomId = DemoModeConstants.DEMO_ROOM_ID,
                seq = 3L,
                eventId = "demo-evt-3",
                kind = "message",
                actor = RoomActor(kind = "agent", id = "m-ops", profile = "ops", displayName = "Priya"),
                payload = buildJsonObject { put("text", "The soak is healthy at 38 ms p99. I am waiting for the 30-minute window to close.") },
                createdAt = nowSec - 1200.0,
            ),
            RoomEvent(
                roomId = DemoModeConstants.DEMO_ROOM_ID,
                seq = 4L,
                eventId = "demo-evt-4",
                kind = "message",
                actor = RoomActor(kind = "agent", id = "m-default", profile = "default", displayName = "Mara"),
                payload = buildJsonObject { put("text", "Hold promotion until the soak and release notes are complete.") },
                createdAt = nowSec - 900.0,
            ),
        )
        return TupleRoomSeed(descriptor, context, events)
    }

    internal data class TupleRoomSeed(
        val descriptor: RoomDescriptor,
        val context: RoomContext,
        val events: List<RoomEvent>,
    )

    // ── Models, Skills, Toolsets, Plugins, MCP, Guardrails ───────────────────────────────────────

    fun buildModelOptions(): ModelOptionsResult = ModelOptionsResult(
        provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
        model = "demo-reasoner-large",
        providers = listOf(
            ModelOptionProvider(
                slug = DemoModeConstants.DEMO_AUTH_PROVIDER,
                name = "Offline Demo",
                isCurrent = true,
                authenticated = true,
                authType = "local-sandbox",
                models = listOf(
                    "demo-reasoner-large",
                    "demo-researcher-large",
                    "demo-operator-small",
                    "demo-editor-medium",
                ),
                featuredModels = listOf("demo-reasoner-large", "demo-researcher-large"),
                capabilities = mapOf(
                    "demo-reasoner-large" to ModelCapabilities(
                        reasoning = true,
                        canDisableReasoning = true,
                        contextWindow = 128_000L,
                        reasoningEfforts = listOf("low", "medium", "high"),
                    ),
                    "demo-researcher-large" to ModelCapabilities(
                        reasoning = true,
                        canDisableReasoning = true,
                        contextWindow = 128_000L,
                        reasoningEfforts = listOf("low", "medium", "high"),
                    ),
                    "demo-operator-small" to ModelCapabilities(
                        reasoning = true,
                        canDisableReasoning = true,
                        contextWindow = 64_000L,
                        reasoningEfforts = listOf("none", "low", "medium"),
                    ),
                    "demo-editor-medium" to ModelCapabilities(
                        reasoning = false,
                        canDisableReasoning = false,
                        contextWindow = 64_000L,
                    ),
                ),
            ),
        ),
    )

    fun buildModelInfo(profile: String?): ModelInfoResponse {
        val spec = profileSpecs.firstOrNull { it.profileName == profile } ?: profileSpecs.first()
        return ModelInfoResponse(
            model = spec.modelName,
            provider = spec.providerName,
            autoContextLength = 128_000L,
            configContextLength = 128_000L,
            effectiveContextLength = 128_000L,
            capabilities = ModelCapabilitiesInfo(
                supportsTools = true,
                supportsVision = false,
                supportsReasoning = spec.profileName != "design",
                contextWindow = 128_000L,
                maxOutputTokens = 8_192L,
                modelFamily = "offline-demo",
            ),
        )
    }

    fun buildAuxiliaryModels(): AuxiliaryModelsResponse = AuxiliaryModelsResponse(
        main = AuxiliaryMainModel(provider = DemoModeConstants.DEMO_AUTH_PROVIDER, model = "demo-reasoner-large"),
        tasks = listOf(
            AuxiliaryTaskSlot(
                task = "title",
                label = "Session titles",
                provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                model = "demo-operator-small",
                localEndpoint = true,
            ),
            AuxiliaryTaskSlot(
                task = "compression",
                label = "Context compression",
                provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                model = "demo-editor-medium",
                localEndpoint = true,
            ),
        ),
    )

    fun buildMoaConfig(): MoaConfigResponse = MoaConfigResponse(
        defaultPreset = "release-review",
        activePreset = "release-review",
        referenceModels = listOf(
            MoaModelSlot(provider = DemoModeConstants.DEMO_AUTH_PROVIDER, model = "demo-reasoner-large", enabled = true),
            MoaModelSlot(provider = DemoModeConstants.DEMO_AUTH_PROVIDER, model = "demo-researcher-large", enabled = true),
        ),
        aggregator = MoaModelSlot(provider = DemoModeConstants.DEMO_AUTH_PROVIDER, model = "demo-reasoner-large", enabled = true),
        fanout = "2 -> 1",
        enabled = false,
    )

    fun buildCredentialPool(): CredentialPoolResponse = CredentialPoolResponse(
        providers = listOf(
            CredentialPoolProvider(
                provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                entries = listOf(
                    CredentialPoolEntry(
                        index = 1,
                        id = "demo-pool-1",
                        label = "Offline Demo Fixture",
                        authType = "local-sandbox",
                        source = "demo",
                        priority = 1,
                        lastStatus = "ready",
                        requestCount = 0L,
                        tokenPreview = "demo-placeholder-not-a-secret",
                        hasRefresh = false,
                    ),
                ),
            ),
        ),
    )

    fun buildUsageBars(): UsageBarsResult = UsageBarsResult(
        ok = true,
        available = true,
        status = "offline-demo",
        planName = "Offline Demo Sandbox",
        renewsDisplay = "Local fixture · 0 network calls",
        subscriptionRemainingDisplay = "100% local",
        totalSpendableDisplay = "$0.00 (offline)",
        hasTopup = false,
        planBar = UsageBarDescriptor(
            kind = "plan",
            remainingDisplay = "100% remaining",
            totalDisplay = "Offline sandbox",
            spentDisplay = "0 requests",
            pctUsed = 0,
            fillFraction = 0.0,
        ),
    )

    fun buildSkills(): List<InstalledSkillItem> = listOf(
        InstalledSkillItem(
            name = "release-gate",
            description = "Verify canary latency, error budget, and rollback readiness before promotion.",
            category = "devops",
            locked = false,
            enabled = true,
            usage = 4,
            provenance = "demo",
        ),
        InstalledSkillItem(
            name = "architecture-review",
            description = "Compare streaming and batching proposals against workspace sources.",
            category = "engineering",
            locked = false,
            enabled = true,
            usage = 2,
            provenance = "demo",
        ),
        InstalledSkillItem(
            name = "narrow-screen-audit",
            description = "Check Compose hierarchy, 48dp touch targets, and large-text layout at 320dp and 390dp.",
            category = "design",
            locked = false,
            enabled = true,
            usage = 3,
            provenance = "demo",
        ),
        InstalledSkillItem(
            name = "canary-digest",
            description = "Summarize daily check counts and open launch gates into Unified Inbox.",
            category = "routines",
            locked = false,
            enabled = true,
            usage = 12,
            provenance = "demo",
        ),
    )

    fun buildToolsets(): List<ToolsetSummaryItem> = listOf(
        ToolsetSummaryItem(
            name = "workspace",
            label = "Workspace files",
            description = "Read and edit local release workspace files and diffs.",
            platform = "local",
            platformLabel = "Demo sandbox",
            enabled = true,
            available = true,
            configured = true,
            tools = listOf("workspace.read", "workspace.search", "git.status"),
        ),
        ToolsetSummaryItem(
            name = "telemetry",
            label = "Release metrics",
            description = "Inspect canary p99 latency, error rate, and check totals from local fixtures.",
            platform = "local",
            platformLabel = "Demo sandbox",
            enabled = true,
            available = true,
            configured = true,
            tools = listOf("release.metrics"),
        ),
        ToolsetSummaryItem(
            name = "kanban",
            label = "Kanban sprint board",
            description = "Create, update, and move Launch Review Sprint tasks in demo memory.",
            platform = "local",
            platformLabel = "Demo sandbox",
            enabled = true,
            available = true,
            configured = true,
            tools = listOf("kanban.list", "kanban.update"),
        ),
    )

    fun buildPluginsHub(): List<AgentPluginHubItem> = listOf(
        AgentPluginHubItem(
            name = "hermes-genui",
            key = "hermes-genui",
            version = "1.4.0",
            description = "Renders inline interactive Living Boards (KPIs, charts, checklists) inside chat turns.",
            source = "bundled",
            runtimeStatus = "enabled",
            enabled = true,
            hasDashboardManifest = true,
        ),
        AgentPluginHubItem(
            name = "kanban",
            key = "kanban",
            version = "1.2.0",
            description = "Native Kanban sprint board and task tracking synced into Routines.",
            source = "bundled",
            runtimeStatus = "enabled",
            enabled = true,
            hasDashboardManifest = true,
        ),
    )

    fun buildMcpServers(): List<McpServerConfigItem> = listOf(
        McpServerConfigItem(
            name = "demo-workspace-fs",
            transport = "stdio",
            command = "demo-fs-server",
            enabled = true,
            source = "demo",
            description = "Local demo workspace file inspector (simulated).",
            tools = buildJsonArray {
                add(JsonPrimitive("read_file"))
                add(JsonPrimitive("list_dir"))
            },
        ),
        McpServerConfigItem(
            name = "demo-metrics-fixture",
            transport = "http",
            url = DemoModeConstants.DEMO_BASE_URL,
            enabled = true,
            source = "demo",
            description = "Simulated canary telemetry fixture server.",
            tools = buildJsonArray {
                add(JsonPrimitive("query_canary_metrics"))
            },
        ),
    )

    fun buildMcpStatus(nowMs: Long = System.currentTimeMillis()): List<McpServerLiveStatusItem> = listOf(
        McpServerLiveStatusItem(
            name = "demo-workspace-fs",
            transport = "stdio",
            tools = 2,
            connected = true,
            status = "connected (demo)",
            source = "demo",
        ),
        McpServerLiveStatusItem(
            name = "demo-metrics-fixture",
            transport = "http",
            tools = 1,
            connected = true,
            status = "connected (demo)",
            source = "demo",
        ),
    )

    fun buildMcpProbeTools(name: String): List<McpProbeTool> = when (name) {
        "demo-workspace-fs" -> listOf(
            McpProbeTool("read_file", "Read a file inside the demo workspace"),
            McpProbeTool("list_dir", "List files inside the demo workspace"),
        )
        else -> listOf(
            McpProbeTool("query_canary_metrics", "Read simulated canary p99 and error-rate fixtures"),
        )
    }

    fun buildApprovalRules(): List<ApprovalRuleItem> = listOf(
        ApprovalRuleItem(
            id = "demo-rule-1",
            effect = ApprovalRuleItem.EFFECT_ALWAYS_ALLOW,
            kind = ApprovalRuleItem.KIND_TOOL,
            toolName = "workspace.read",
            context = ApprovalRuleItem.CONTEXT_ANY,
            label = "Allow read-only workspace inspection",
            enabled = true,
        ),
        ApprovalRuleItem(
            id = "demo-rule-2",
            effect = ApprovalRuleItem.EFFECT_ASK_FIRST,
            kind = ApprovalRuleItem.KIND_COMMAND,
            commandPattern = "deploy *",
            context = ApprovalRuleItem.CONTEXT_INTERACTIVE,
            label = "Require confirmation before simulated deploy commands",
            enabled = true,
        ),
    )

    // ── DM-D8 Routines, Triggers, Blueprints & Kanban ────────────────────────────────────────────

    private fun formatOffsetIso(epochMs: Long): String =
        isoFormatter.format(Instant.ofEpochMilli(epochMs).atZone(nyZone))

    fun buildCronJobs(nowMs: Long = System.currentTimeMillis()): List<CronJobItem> = listOf(
        CronJobItem(
            id = "demo-cron-release-digest",
            name = "Weekday release digest",
            prompt = "Summarize launch checks, open gates, and new release artifacts since the previous weekday.",
            scheduleDisplay = "Weekdays at 9:00 AM",
            enabled = true,
            state = "scheduled",
            createdAt = formatOffsetIso(nowMs - 7L * 86_400_000L),
            lastRunAt = formatOffsetIso(nowMs - 2L * 3_600_000L),
            nextRunAt = formatOffsetIso(nowMs + 22L * 3_600_000L),
            lastStatus = "ok",
            deliver = JsonPrimitive("Weekday digest in Unified Inbox"),
            timezone = "America/New_York",
            profile = "ops",
            profileName = "ops",
        ),
        CronJobItem(
            id = "demo-cron-docs-drift",
            name = "Documentation drift check",
            prompt = "Compare documented streaming values with config.yaml and report only actionable drift.",
            scheduleDisplay = "Daily at 7:00 AM",
            enabled = true,
            state = "scheduled",
            createdAt = formatOffsetIso(nowMs - 10L * 86_400_000L),
            lastRunAt = formatOffsetIso(nowMs - 3L * 3_600_000L),
            nextRunAt = formatOffsetIso(nowMs + 21L * 3_600_000L),
            lastStatus = "warning",
            deliver = JsonPrimitive("Inbox on warning; failures always visible"),
            timezone = "America/New_York",
            profile = "research",
            profileName = "research",
        ),
        CronJobItem(
            id = "demo-cron-weekly-metrics",
            name = "Monday launch metrics",
            prompt = "Compile weekly check totals, chart the target and actual series, and save a Markdown report.",
            scheduleDisplay = "Mondays at 8:30 AM",
            enabled = true,
            state = "scheduled",
            createdAt = formatOffsetIso(nowMs - 14L * 86_400_000L),
            lastRunAt = formatOffsetIso(nowMs - 2L * 86_400_000L),
            nextRunAt = formatOffsetIso(nowMs + 5L * 86_400_000L),
            lastStatus = "ok",
            deliver = JsonPrimitive("Unified Inbox with artifact"),
            timezone = "America/New_York",
            profile = "default",
            profileName = "default",
            isDefaultProfile = true,
        ),
    )

    fun buildCronRuns(jobId: String, nowMs: Long = System.currentTimeMillis()): List<CronRunRow> = when (jobId) {
        "demo-cron-release-digest" -> listOf(
            CronRunRow(
                id = DemoModeConstants.SESSION_CRON_ID,
                source = "cron",
                cronJobId = jobId,
                title = "Weekday release digest",
                preview = "Today: completed, created inbox 1001.",
                startedAt = JsonPrimitive(formatOffsetIso(nowMs - 2L * 3_600_000L)),
                endedAt = JsonPrimitive(formatOffsetIso(nowMs - 2L * 3_600_000L + 18_000L)),
                endReason = "completed",
                messageCount = 2,
                model = "demo-operator-small",
                profile = "ops",
                profileName = "ops",
            ),
            CronRunRow(
                id = "demo-run-digest-prev",
                source = "cron_output",
                cronJobId = jobId,
                title = "Weekday release digest",
                preview = "Yesterday: completed.",
                startedAt = JsonPrimitive(formatOffsetIso(nowMs - 26L * 3_600_000L)),
                endedAt = JsonPrimitive(formatOffsetIso(nowMs - 26L * 3_600_000L + 15_000L)),
                endReason = "completed",
                messageCount = 2,
                model = "demo-operator-small",
                profile = "ops",
                profileName = "ops",
            ),
        )
        "demo-cron-docs-drift" -> listOf(
            CronRunRow(
                id = "demo-run-drift-today",
                source = "cron_output",
                cronJobId = jobId,
                title = "Documentation drift check",
                preview = "Today: warning, created inbox 1003.",
                startedAt = JsonPrimitive(formatOffsetIso(nowMs - 3L * 3_600_000L)),
                endedAt = JsonPrimitive(formatOffsetIso(nowMs - 3L * 3_600_000L + 12_000L)),
                endReason = "warning",
                messageCount = 2,
                model = "demo-researcher-large",
                profile = "research",
                profileName = "research",
            ),
            CronRunRow(
                id = "demo-run-drift-prev",
                source = "cron_output",
                cronJobId = jobId,
                title = "Documentation drift check",
                preview = "Yesterday: completed with no drift.",
                startedAt = JsonPrimitive(formatOffsetIso(nowMs - 27L * 3_600_000L)),
                endedAt = JsonPrimitive(formatOffsetIso(nowMs - 27L * 3_600_000L + 11_000L)),
                endReason = "completed",
                messageCount = 2,
                model = "demo-researcher-large",
                profile = "research",
                profileName = "research",
            ),
        )
        else -> listOf(
            CronRunRow(
                id = "demo-run-metrics-last",
                source = "cron_output",
                cronJobId = jobId,
                title = "Monday launch metrics",
                preview = "Last Monday: completed, 18 checks passed.",
                startedAt = JsonPrimitive(formatOffsetIso(nowMs - 2L * 86_400_000L)),
                endedAt = JsonPrimitive(formatOffsetIso(nowMs - 2L * 86_400_000L + 22_000L)),
                endReason = "completed",
                messageCount = 2,
                model = "demo-reasoner-large",
                profile = "default",
                profileName = "default",
            ),
            CronRunRow(
                id = "demo-run-metrics-prior",
                source = "cron_output",
                cronJobId = jobId,
                title = "Monday launch metrics",
                preview = "Prior Monday: completed, 16 checks passed.",
                startedAt = JsonPrimitive(formatOffsetIso(nowMs - 9L * 86_400_000L)),
                endedAt = JsonPrimitive(formatOffsetIso(nowMs - 9L * 86_400_000L + 20_000L)),
                endReason = "completed",
                messageCount = 2,
                model = "demo-reasoner-large",
                profile = "default",
                profileName = "default",
            ),
        )
    }

    fun buildDeliveryTargets(): List<CronDeliveryTarget> = listOf(
        CronDeliveryTarget(id = "local", name = "Unified Inbox (local)", homeTargetSet = true),
    )

    fun buildEventTriggers(nowMs: Long = System.currentTimeMillis()): List<EventTriggerItem> = listOf(
        EventTriggerItem(
            id = "demo-trigger-review-handoff",
            name = "Kanban review handoff",
            source = EventTriggerItem.SOURCE_INBOX,
            profile = "design",
            enabled = true,
            filterExpr = EventTriggerFilter(eventType = "kanban.review", branch = "demo-sprint"),
            prompt = "Create a Kanban result in Unified Inbox with board and task metadata.",
            deliver = "Unified Inbox",
            runsToday = 1,
            maxRunsPerDay = 25,
            lastTriggeredAt = formatOffsetIso(nowMs - 12L * 60_000L),
            lastStatus = "ok",
            hasSigningSecret = false,
        ),
        EventTriggerItem(
            id = "demo-trigger-routine-warning",
            name = "Routine warning alert",
            source = EventTriggerItem.SOURCE_WEBHOOK,
            profile = "research",
            enabled = true,
            filterExpr = EventTriggerFilter(eventType = "cron.warning"),
            prompt = "Create an attention result and retain it until read.",
            deliver = "Unified Inbox (attention)",
            runsToday = 1,
            maxRunsPerDay = 25,
            lastTriggeredAt = formatOffsetIso(nowMs - 3L * 3_600_000L),
            lastStatus = "ok",
            hasSigningSecret = false,
        ),
    )

    fun buildTriggerDeliveries(triggerId: String, nowMs: Long = System.currentTimeMillis()): List<EventTriggerDeliveryItem> =
        when (triggerId) {
            "demo-trigger-review-handoff" -> listOf(
                EventTriggerDeliveryItem(
                    id = "deliv-1",
                    status = "delivered",
                    receivedAt = formatOffsetIso(nowMs - 12L * 60_000L),
                    summary = "Inbox 1005 created for narrow-screen board review",
                    reason = "Task demo-task-4 entered review on demo-sprint",
                ),
            )
            else -> listOf(
                EventTriggerDeliveryItem(
                    id = "deliv-2",
                    status = "delivered",
                    receivedAt = formatOffsetIso(nowMs - 3L * 3_600_000L),
                    summary = "Inbox 1003 created for documentation drift",
                    reason = "Cron run demo-cron-docs-drift finished with warning",
                ),
            )
        }

    fun buildBlueprints(): List<CronBlueprintEntry> = listOf(
        CronBlueprintEntry(
            key = "daily-project-brief",
            title = "Daily project brief",
            description = "Summarize changed files, open checks, and the next useful action in one short briefing.",
            category = "Briefing",
            tags = listOf("daily", "brief"),
            schedule = "0 9 * * 1-5",
            scheduleHuman = "Weekdays at 9:00 AM",
            prefill = CronBlueprintPrefill(
                name = "Daily project brief",
                prompt = "Summarize changed files, open checks, and the next useful action in one short briefing.",
                schedule = "0 9 * * 1-5",
                deliver = "local",
            ),
        ),
        CronBlueprintEntry(
            key = "watch-routine-warnings",
            title = "Watch routine warnings",
            description = "Create an attention item when a selected routine ends with warning or failure.",
            category = "Monitoring",
            tags = listOf("warnings", "alerts"),
            schedule = "event-driven",
            scheduleHuman = "Event-driven",
            prefill = CronBlueprintPrefill(
                name = "Watch routine warnings",
                prompt = "Create an attention item when a selected routine ends with warning or failure.",
                schedule = "0 * * * *",
                deliver = "local",
            ),
        ),
        CronBlueprintEntry(
            key = "weekly-doc-review",
            title = "Weekly documentation review",
            description = "Compare current config values with local documentation and list only supported corrections.",
            category = "Docs",
            tags = listOf("weekly", "docs"),
            schedule = "0 15 * * 5",
            scheduleHuman = "Fridays at 3:00 PM",
            prefill = CronBlueprintPrefill(
                name = "Weekly documentation review",
                prompt = "Compare current config values with local documentation and list only supported corrections.",
                schedule = "0 15 * * 5",
                deliver = "local",
            ),
        ),
    )

    fun buildKanbanBoardMeta(): KanbanBoardMeta = KanbanBoardMeta(
        slug = DemoModeConstants.DEMO_KANBAN_BOARD_SLUG,
        name = "Launch Review Sprint",
        description = "Offline demo sprint board tracking release readiness and review gates.",
        defaultWorkdir = DemoModeConstants.DEMO_WORKSPACE_ROOT,
        isCurrent = true,
        counts = mapOf(
            "todo" to 1,
            "ready" to 1,
            "running" to 1,
            "review" to 1,
            "done" to 2,
        ),
        total = 6,
    )

    fun buildKanbanWorkflow(): KanbanWorkflowResponse = KanbanWorkflowResponse(
        columns = listOf(
            KanbanWorkflowColumn(key = "todo", label = "Todo", dragTarget = true),
            KanbanWorkflowColumn(key = "ready", label = "Ready", dragTarget = true),
            KanbanWorkflowColumn(key = "running", label = "Running", dragTarget = true),
            KanbanWorkflowColumn(key = "review", label = "Review", dragTarget = true),
            KanbanWorkflowColumn(key = "done", label = "Done", dragTarget = true),
        ),
    )

    internal data class DemoKanbanTaskSeed(
        val card: KanbanTaskCard,
        val comments: List<KanbanCommentItem>,
        val runs: List<KanbanRunItem>,
        val logText: String,
    )

    internal fun buildKanbanTasks(nowMs: Long = System.currentTimeMillis()): List<DemoKanbanTaskSeed> {
        val nowSec = nowMs / 1_000.0
        return listOf(
            DemoKanbanTaskSeed(
                card = KanbanTaskCard(
                    id = "demo-task-1",
                    title = "Seed the release workspace",
                    body = "Create local docs, config, pipeline, and artifact fixtures for the review.",
                    assignee = "default",
                    status = "done",
                    priority = 1,
                    createdAt = JsonPrimitive(nowSec - 7200.0),
                    completedAt = JsonPrimitive(nowSec - 5400.0),
                    commentCount = 1,
                    latestSummary = "Workspace and fixtures are ready.",
                ),
                comments = listOf(
                    KanbanCommentItem(
                        id = 1L,
                        taskId = "demo-task-1",
                        author = "Mara",
                        body = "Workspace and fixtures are ready.",
                        createdAt = JsonPrimitive(nowSec - 5400.0),
                    ),
                ),
                runs = listOf(
                    KanbanRunItem(
                        id = 11L,
                        taskId = "demo-task-1",
                        profile = "default",
                        status = "completed",
                        outcome = "success",
                        summary = "Completed locally. 12 demo fixtures written.",
                    ),
                ),
                logText = "Completed locally. 12 demo fixtures written.",
            ),
            DemoKanbanTaskSeed(
                card = KanbanTaskCard(
                    id = "demo-task-2",
                    title = "Review transport comparison",
                    body = "Check the 16 ms recommendation against the pipeline notes and current config.",
                    assignee = "research",
                    status = "ready",
                    priority = 1,
                    createdAt = JsonPrimitive(nowSec - 5400.0),
                    commentCount = 1,
                ),
                comments = listOf(
                    KanbanCommentItem(
                        id = 2L,
                        taskId = "demo-task-2",
                        author = "Theo",
                        body = "Sources are attached in docs/architecture.md and src/pipeline.py.",
                        createdAt = JsonPrimitive(nowSec - 3600.0),
                    ),
                ),
                runs = emptyList(),
                logText = "Awaiting review.",
            ),
            DemoKanbanTaskSeed(
                card = KanbanTaskCard(
                    id = "demo-task-3",
                    title = "Measure canary soak results",
                    body = "Record p99, error rate, and remaining time for the 25% canary.",
                    assignee = "ops",
                    status = "running",
                    priority = 1,
                    createdAt = JsonPrimitive(nowSec - 3600.0),
                    startedAt = JsonPrimitive(nowSec - 1440.0),
                    commentCount = 1,
                    latestSummary = "Checkpoint written at minute 24.",
                ),
                comments = listOf(
                    KanbanCommentItem(
                        id = 3L,
                        taskId = "demo-task-3",
                        author = "Priya",
                        body = "24 of 30 minutes complete. No errors above the gate.",
                        createdAt = JsonPrimitive(nowSec - 600.0),
                    ),
                ),
                runs = listOf(
                    KanbanRunItem(
                        id = 12L,
                        taskId = "demo-task-3",
                        profile = "ops",
                        status = "running",
                        summary = "Checkpoint written at minute 24.",
                    ),
                ),
                logText = "Checkpoint written at minute 24.",
            ),
            DemoKanbanTaskSeed(
                card = KanbanTaskCard(
                    id = "demo-task-4",
                    title = "Verify narrow-screen board layout",
                    body = "Check the launch board at 320dp and 390dp, including checklist state and large text.",
                    assignee = "design",
                    status = "review",
                    priority = 1,
                    createdAt = JsonPrimitive(nowSec - 4800.0),
                    startedAt = JsonPrimitive(nowSec - 2400.0),
                    commentCount = 2,
                    latestSummary = "Review requested. Keep the two open gates visible.",
                ),
                comments = listOf(
                    KanbanCommentItem(
                        id = 4L,
                        taskId = "demo-task-4",
                        author = "June",
                        body = "Both widths pass. Checklist rows keep their 48dp targets.",
                        createdAt = JsonPrimitive(nowSec - 900.0),
                    ),
                    KanbanCommentItem(
                        id = 5L,
                        taskId = "demo-task-4",
                        author = "Mara",
                        body = "Review requested. Keep the two open gates visible.",
                        createdAt = JsonPrimitive(nowSec - 720.0),
                    ),
                ),
                runs = emptyList(),
                logText = "320dp and 390dp checks verified locally.",
            ),
            DemoKanbanTaskSeed(
                card = KanbanTaskCard(
                    id = "demo-task-5",
                    title = "Publish pacing configuration",
                    body = "Set the shared stream flush interval to 16 ms and record the change.",
                    assignee = "ops",
                    status = "done",
                    priority = 2,
                    createdAt = JsonPrimitive(nowSec - 9000.0),
                    completedAt = JsonPrimitive(nowSec - 6000.0),
                    latestSummary = "Config fixture updated. stream.flush_interval_ms=16.",
                ),
                comments = emptyList(),
                runs = listOf(
                    KanbanRunItem(
                        id = 13L,
                        taskId = "demo-task-5",
                        profile = "ops",
                        status = "completed",
                        outcome = "success",
                        summary = "Config fixture updated. stream.flush_interval_ms=16.",
                    ),
                ),
                logText = "Config fixture updated. stream.flush_interval_ms=16.",
            ),
            DemoKanbanTaskSeed(
                card = KanbanTaskCard(
                    id = "demo-task-6",
                    title = "Draft the reviewer tour",
                    body = "List the shortest path through chat, board, agents, routines, inbox, and host without adding tour chrome.",
                    assignee = "design",
                    status = "todo",
                    priority = 2,
                    createdAt = JsonPrimitive(nowSec - 3000.0),
                    commentCount = 1,
                ),
                comments = listOf(
                    KanbanCommentItem(
                        id = 6L,
                        taskId = "demo-task-6",
                        author = "June",
                        body = "Start with the pinned launch-board session, then let reviewers choose the order.",
                        createdAt = JsonPrimitive(nowSec - 1800.0),
                    ),
                ),
                runs = emptyList(),
                logText = "Pending in Todo.",
            ),
        )
    }

    // ── Host Workspace, Git, Runtime, Config, Ops ────────────────────────────────────────────────

    internal fun buildWorkspaceFiles(): LinkedHashMap<String, DemoWorkspaceFile> {
        val root = DemoModeConstants.DEMO_WORKSPACE_ROOT
        val files = listOf(
            DemoWorkspaceFile(
                path = "$root/README.md",
                name = "README.md",
                isDirectory = false,
                language = "markdown",
                mimeType = "text/markdown",
                content = "# Release Desk Demo Workspace\n\nOffline local workspace containing release gate evidence, pacing configuration, and canary checkpoints.\n",
            ),
            DemoWorkspaceFile(
                path = "$root/config.yaml",
                name = "config.yaml",
                isDirectory = false,
                language = "yaml",
                mimeType = "application/yaml",
                content = buildRawConfigYaml(),
            ),
            DemoWorkspaceFile(
                path = "$root/docs",
                name = "docs",
                isDirectory = true,
            ),
            DemoWorkspaceFile(
                path = "$root/docs/architecture.md",
                name = "architecture.md",
                isDirectory = false,
                language = "markdown",
                mimeType = "text/markdown",
                content = "# Architecture Notes\n\n## Streaming pipeline\n\n`FrameBatcher` previously targeted 12 ms batching; current `config.yaml` uses `stream.flush_interval_ms: 16`.\n",
            ),
            DemoWorkspaceFile(
                path = "$root/docs/release-gate.md",
                name = "release-gate.md",
                isDirectory = false,
                language = "markdown",
                mimeType = "text/markdown",
                content = "# Release Gate\n\n- Canary exposure: 25% (250 sessions)\n- p99 first token: 38 ms (budget <= 42 ms)\n- Error rate: 0.02% (budget <= 0.05%)\n- Remaining: 30-minute soak + release notes\n",
            ),
            DemoWorkspaceFile(
                path = "$root/src",
                name = "src",
                isDirectory = true,
            ),
            DemoWorkspaceFile(
                path = "$root/src/pipeline.py",
                name = "pipeline.py",
                isDirectory = false,
                language = "python",
                mimeType = "text/x-python",
                content = "class FrameBatcher:\n    def __init__(self, flush_interval_ms: int = 16) -> None:\n        self.flush_interval_ms = flush_interval_ms\n",
            ),
            DemoWorkspaceFile(
                path = "$root/artifacts",
                name = "artifacts",
                isDirectory = true,
            ),
            DemoWorkspaceFile(
                path = "$root/artifacts/canary-checkpoint.md",
                name = "canary-checkpoint.md",
                isDirectory = false,
                language = "markdown",
                mimeType = "text/markdown",
                content = """
                    |# Canary checkpoint
                    |
                    |- Window: 24 of 30 minutes
                    |- Deployment: 25% canary
                    |- Sessions: 250
                    |- p99 first token: 38 ms
                    |- Error rate: 0.02%
                    |- Decision: hold automatic promotion
                """.trimMargin(),
            ),
            DemoWorkspaceFile(
                path = "$root/artifacts/regional-latency.csv",
                name = "regional-latency.csv",
                isDirectory = false,
                language = "csv",
                mimeType = "text/csv",
                content = """
                    |region,p50_ms,p99_ms
                    |us-east,14,34
                    |eu-central,19,36
                    |ap-northeast,22,38
                    |us-west,17,35
                """.trimMargin(),
            ),
        )
        return LinkedHashMap<String, DemoWorkspaceFile>().apply {
            files.forEach { put(it.path, it) }
        }
    }

    fun buildGitStatus(): GitStatusResponse = GitStatusResponse(
        branch = "main",
        defaultBranch = "main",
        ahead = 1,
        behind = 0,
        staged = 0,
        unstaged = 1,
        changed = 1,
        added = 2,
        removed = 1,
        files = listOf(
            GitStatusFile(path = "docs/architecture.md", staged = false, unstaged = true),
        ),
    )

    fun buildGitBranches(): List<GitBranchEntry> = listOf(
        GitBranchEntry(name = "main", checkedOut = true, isDefault = true, worktreePath = DemoModeConstants.DEMO_WORKSPACE_ROOT),
        GitBranchEntry(name = "chore/release-notes", checkedOut = false, isDefault = false),
    )

    fun buildGitWorktrees(): List<GitWorktreeEntry> = listOf(
        GitWorktreeEntry(path = DemoModeConstants.DEMO_WORKSPACE_ROOT, branch = "main", isMain = true),
    )

    fun buildGitReviewFiles(): List<GitReviewFileItem> = listOf(
        GitReviewFileItem(path = "docs/architecture.md", added = 2, removed = 1, status = "modified", staged = false),
    )

    const val DEMO_GIT_DIFF: String = """--- a/docs/architecture.md
+++ b/docs/architecture.md
@@ -1,4 +1,5 @@
 # Architecture Notes
 
 ## Streaming pipeline
-`FrameBatcher` uses 12 ms batching.
+`FrameBatcher` uses the shared `stream.flush_interval_ms: 16` config.
+Verified against `src/pipeline.py`."""

    fun buildGitPrs(): List<GitPrListItem> = listOf(
        GitPrListItem(
            branch = "chore/release-notes",
            draft = true,
            number = 42,
            state = "OPEN",
            title = "Update release notes for 25% canary gate",
            url = "${DemoModeConstants.DEMO_BASE_URL}/pulls/42",
        ),
    )

    fun buildSubagents(nowMs: Long = System.currentTimeMillis()): List<SubagentSnapshot> = listOf(
        SubagentSnapshot(
            subagentId = "demo-sub-1",
            depth = 1,
            goal = "Verify regional p99 latency across four regions",
            model = "demo-researcher-large",
            startedAt = (nowMs - 1_800_000L) / 1_000.0,
            status = "completed",
            toolCount = 2,
            lastTool = "release.metrics",
            acceptingSteer = false,
        ),
        SubagentSnapshot(
            subagentId = "demo-sub-2",
            depth = 1,
            goal = "Audit architecture.md against config.yaml",
            model = "demo-operator-small",
            startedAt = (nowMs - 600_000L) / 1_000.0,
            status = "idle",
            toolCount = 1,
            lastTool = "workspace.read",
            acceptingSteer = false,
        ),
    )

    fun buildProcesses(nowMs: Long = System.currentTimeMillis()): List<ProcessEntry> = listOf(
        ProcessEntry(
            sessionId = "demo-proc-1",
            command = "canary-soak-monitor --window 30m (simulated)",
            cwd = DemoModeConstants.DEMO_WORKSPACE_ROOT,
            pid = 4201,
            startedAt = formatOffsetIso(nowMs - 1_440_000L),
            uptimeSeconds = 1_440,
            status = "running",
            outputPreview = "24/30m elapsed · p99=38ms · err=0.02%",
        ),
        ProcessEntry(
            sessionId = "demo-proc-2",
            command = "release-check-suite --offline",
            cwd = DemoModeConstants.DEMO_WORKSPACE_ROOT,
            pid = 4202,
            startedAt = formatOffsetIso(nowMs - 3_600_000L),
            uptimeSeconds = 12,
            status = "exited",
            exitCode = 0,
            outputPreview = "18 checks passed",
        ),
    )

    fun buildMemoryStatus(): MemoryStatusResponse = MemoryStatusResponse(
        active = "built-in",
        providers = listOf(
            MemoryProviderSummary(
                name = "built-in",
                description = "Local demo memory fixtures (no host storage mutated)",
                available = true,
                configured = true,
                status = "active",
            ),
        ),
        builtinFiles = MemoryBuiltinFiles(memory = 3L, user = 1L),
    )

    fun buildLearningGraph(nowMs: Long = System.currentTimeMillis()): LearningGraphResponse {
        val nodes = listOf(
            LearningGraphNode(
                id = "mem-canary-gate",
                label = "25% canary gate criteria",
                kind = "memory",
                memorySource = "memory",
                timestamp = nowMs - 3_600_000L,
                category = "release",
                useCount = 4,
                state = "active",
                createdBy = "default",
                pinned = true,
            ),
            LearningGraphNode(
                id = "mem-batching-16ms",
                label = "16 ms FrameBatcher window",
                kind = "memory",
                memorySource = "memory",
                timestamp = nowMs - 1_800_000L,
                category = "architecture",
                useCount = 2,
                state = "active",
                createdBy = "research",
            ),
            LearningGraphNode(
                id = "mem-narrow-320dp",
                label = "320dp and 390dp board layout",
                kind = "memory",
                memorySource = "memory",
                timestamp = nowMs - 900_000L,
                category = "design",
                useCount = 3,
                state = "active",
                createdBy = "design",
            ),
        )
        val entries = listOf(
            LearningMemoryEntry(
                source = "memory",
                timestamp = nowMs - 3_600_000L,
                title = "25% canary gate criteria",
                body = "Hold automatic promotion until the 30-minute soak passes <= 42 ms p99 and <= 0.05% errors.",
                fingerprint = "demo-mem-1",
            ),
            LearningMemoryEntry(
                source = "memory",
                timestamp = nowMs - 1_800_000L,
                title = "16 ms FrameBatcher window",
                body = "Config uses stream.flush_interval_ms: 16; docs/architecture.md needs alignment.",
                fingerprint = "demo-mem-2",
            ),
            LearningMemoryEntry(
                source = "memory",
                timestamp = nowMs - 900_000L,
                title = "320dp and 390dp board layout",
                body = "Keep four KPI tiles in two columns and 48dp touch targets on checklist rows.",
                fingerprint = "demo-mem-3",
            ),
        )
        return LearningGraphResponse(
            nodes = nodes,
            edges = listOf(
                LearningGraphEdge(source = "mem-canary-gate", target = "mem-batching-16ms"),
                LearningGraphEdge(source = "mem-canary-gate", target = "mem-narrow-320dp"),
            ),
            clusters = listOf(
                LearningGraphCluster(category = "release", count = 1),
                LearningGraphCluster(category = "architecture", count = 1),
                LearningGraphCluster(category = "design", count = 1),
            ),
            memory = entries,
            stats = LearningGraphStats(
                nodes = 3,
                relatedEdges = 2,
                linkedNodes = 3,
                memoryNodes = 3,
                learnedSkills = 4,
                categories = 3,
            ),
        )
    }

    fun buildCuratorStatus(nowMs: Long = System.currentTimeMillis()): CuratorStatusResponse =
        CuratorStatusResponse(
            enabled = true,
            paused = false,
            intervalHours = JsonPrimitive(6),
            lastRunAt = JsonPrimitive(formatOffsetIso(nowMs - 3_600_000L)),
        )

    fun buildConfigSchema(): ConfigSchemaResponse = ConfigSchemaResponse(
        categoryOrder = listOf("streaming", "release", "sandbox"),
        fields = mapOf(
            "stream.flush_interval_ms" to ConfigSchemaField(
                type = "integer",
                description = "Batching interval for streamed token chunks in milliseconds.",
                category = "streaming",
                options = listOf("12", "16", "24", "32"),
            ),
            "release.canary_percent" to ConfigSchemaField(
                type = "integer",
                description = "Percentage of sessions exposed during canary soak.",
                category = "release",
                options = listOf("10", "25", "50", "100"),
            ),
            "release.auto_promote" to ConfigSchemaField(
                type = "boolean",
                description = "Automatically promote canary after soak completes.",
                category = "release",
            ),
            "sandbox.mode" to ConfigSchemaField(
                type = "string",
                description = "Offline demo execution boundary.",
                category = "sandbox",
                options = listOf("offline-demo"),
            ),
        ),
    )

    fun buildConfigValues(): JsonObject = buildJsonObject {
        put(
            "stream",
            buildJsonObject {
                put("flush_interval_ms", 16)
            },
        )
        put(
            "release",
            buildJsonObject {
                put("canary_percent", 25)
                put("auto_promote", false)
            },
        )
        put(
            "sandbox",
            buildJsonObject {
                put("mode", "offline-demo")
            },
        )
    }

    fun buildRawConfigYaml(): String = """
        |stream:
        |  flush_interval_ms: 16
        |release:
        |  canary_percent: 25
        |  soak_minutes: 30
        |  max_p99_ms: 42
        |  auto_promote: false
        |sandbox:
        |  mode: offline-demo
        |  network_egress: blocked
    """.trimMargin() + "\n"

    fun buildEnvVars(): LinkedHashMap<String, EnvVarEntry> = linkedMapOf(
        "DEMO_GATEWAY_MODE" to EnvVarEntry(
            isSet = true,
            redactedValue = "offline-demo",
            description = "Synthetic demo runtime marker (not a real secret).",
            category = "demo",
            isPassword = false,
            provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
            providerLabel = "Offline Demo",
            custom = true,
        ),
        "DEMO_MODEL_PROVIDER" to EnvVarEntry(
            isSet = true,
            redactedValue = "offline-demo",
            description = "Synthetic demo model provider placeholder (no external key stored).",
            category = "demo",
            isPassword = true,
            provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
            providerLabel = "Offline Demo",
            custom = true,
        ),
    )

    fun buildUsageAnalytics(days: Int = 30, nowMs: Long = System.currentTimeMillis()): AnalyticsUsageResponse {
        val count = days.coerceIn(1, 7)
        val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE
        val daily = (count - 1 downTo 0).map { offset ->
            val dayStr = dateFmt.format(Instant.ofEpochMilli(nowMs - offset * 86_400_000L).atZone(nyZone))
            AnalyticsDailyRow(
                day = dayStr,
                inputTokens = 1_200L + (offset * 150L),
                outputTokens = 480L + (offset * 60L),
                cacheReadTokens = 320L,
                reasoningTokens = 140L,
                estimatedCost = 0.0,
                actualCost = 0.0,
                sessions = 2 + (offset % 3),
                apiCalls = 5 + offset,
            )
        }
        return AnalyticsUsageResponse(
            periodDays = days,
            daily = daily,
            byModel = listOf(
                AnalyticsModelRow(
                    model = "demo-reasoner-large",
                    provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                    inputTokens = 5_400L,
                    outputTokens = 2_100L,
                    sessions = 3,
                    apiCalls = 14,
                ),
                AnalyticsModelRow(
                    model = "demo-researcher-large",
                    provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                    inputTokens = 2_800L,
                    outputTokens = 1_050L,
                    sessions = 1,
                    apiCalls = 6,
                ),
                AnalyticsModelRow(
                    model = "demo-operator-small",
                    provider = DemoModeConstants.DEMO_AUTH_PROVIDER,
                    inputTokens = 1_900L,
                    outputTokens = 740L,
                    sessions = 2,
                    apiCalls = 8,
                ),
            ),
            totals = AnalyticsTotals(
                totalInput = 10_100L,
                totalOutput = 3_890L,
                totalCacheRead = 1_600L,
                totalReasoning = 700L,
                totalEstimatedCost = 0.0,
                totalActualCost = 0.0,
                totalSessions = 6,
                totalApiCalls = 28,
                distinctModels = 3,
            ),
            tools = listOf(
                AnalyticsToolRow(tool = "workspace.read", count = 8, percentage = 44.4),
                AnalyticsToolRow(tool = "release.metrics", count = 6, percentage = 33.3),
                AnalyticsToolRow(tool = "demo_workspace_lookup", count = 4, percentage = 22.3),
            ),
        )
    }

    fun buildHostLogs(nowMs: Long = System.currentTimeMillis()): List<String> {
        val ts = { minusSec: Long -> formatOffsetIso(nowMs - minusSec * 1_000L) }
        return listOf(
            "${ts(900)} INFO  [demo-gateway] Offline demo sandbox initialized (network egress blocked)",
            "${ts(840)} INFO  [demo-auth] Sentinel machine __hylo_demo__ active with 0 Keystore writes",
            "${ts(780)} INFO  [profiles] Loaded 4 profiles: default, research, ops, design",
            "${ts(720)} INFO  [genui] Registered Living Board d0000001 (version=1, blocks=4)",
            "${ts(660)} INFO  [canary] 25% canary active (250 sessions, p99=38ms, err=0.02%)",
            "${ts(600)} INFO  [soak] Minute 24 of 30 completed within 42ms latency gate",
            "${ts(540)} WARN  [docs-drift] docs/architecture.md mentions 12ms; config.yaml uses 16ms",
            "${ts(480)} INFO  [cron] demo-cron-release-digest completed (inbox item 1001)",
            "${ts(420)} INFO  [cron] demo-cron-docs-drift finished with warning (inbox item 1003)",
            "${ts(360)} INFO  [kanban] demo-sprint loaded 6 tasks across 5 workflow columns",
            "${ts(300)} INFO  [kanban] demo-task-4 moved to review by design",
            "${ts(240)} INFO  [inbox] Seeded 6 inbox items (3 unread, 2 deliveries, 1 attention)",
            "${ts(180)} INFO  [artifacts] Local artifact canary-checkpoint.md ready",
            "${ts(120)} INFO  [artifacts] Local artifact regional-latency.csv ready",
            "${ts(60)} INFO  [security] DNS kill-switch active; 0 outbound sockets opened",
        )
    }

    fun buildUpdateCheck(): HermesUpdateCheckResponse = HermesUpdateCheckResponse(
        installMethod = "offline-demo",
        currentVersion = "v1.21.0-demo",
        behind = 0,
        updateAvailable = false,
        canApply = false,
        channelSelectable = false,
        updateCommand = "",
        message = "Offline demo sandbox is up to date. No host packages are managed.",
        channel = "demo",
        branch = "main",
    )
}
