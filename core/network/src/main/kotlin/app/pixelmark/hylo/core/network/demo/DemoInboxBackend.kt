package app.pixelmark.hylo.core.network.demo

import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.InboxAutoArchiveSettingsResponse
import app.pixelmark.hylo.core.network.inbox.InboxAutoArchiveSummary
import app.pixelmark.hylo.core.network.inbox.InboxBulkMutationRequest
import app.pixelmark.hylo.core.network.inbox.InboxDigestFlushResponse
import app.pixelmark.hylo.core.network.inbox.InboxDndStateDto
import app.pixelmark.hylo.core.network.inbox.InboxGlobalRulesDto
import app.pixelmark.hylo.core.network.inbox.InboxGroupSummary
import app.pixelmark.hylo.core.network.inbox.InboxItemDetailDto
import app.pixelmark.hylo.core.network.inbox.InboxItemListDto
import app.pixelmark.hylo.core.network.inbox.InboxJobDto
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleDto
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.network.inbox.InboxJobStats24hDto
import app.pixelmark.hylo.core.network.inbox.InboxJobStatsDto
import app.pixelmark.hylo.core.network.inbox.InboxJobsResponse
import app.pixelmark.hylo.core.network.inbox.InboxNotificationEventDto
import app.pixelmark.hylo.core.network.inbox.InboxNotificationsResponse
import app.pixelmark.hylo.core.network.inbox.InboxNotifySummary
import app.pixelmark.hylo.core.network.inbox.InboxOkResponse
import app.pixelmark.hylo.core.network.inbox.InboxPairResponse
import app.pixelmark.hylo.core.network.inbox.InboxRulesResponse
import app.pixelmark.hylo.core.network.inbox.InboxScheduleDto
import app.pixelmark.hylo.core.network.inbox.InboxSourceCount
import app.pixelmark.hylo.core.network.inbox.InboxSummaryResponse
import app.pixelmark.hylo.core.network.inbox.InboxSummaryViews
import app.pixelmark.hylo.core.network.inbox.InboxSyncResponse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton

data class DemoInboxRoomSeed(
    val server: InboxServerEntity,
    val items: List<InboxItemEntity>,
    val jobRules: List<InboxJobRuleEntity>,
    val schedules: List<InboxScheduleEntity>,
    val notificationEvents: List<InboxNotificationEventEntity>,
)

/**
 * Thread-safe in-memory backend for `https://inbox.demo.hylo.invalid` and Room inbox seed builder.
 * Implements `DM-D9` fixtures cleanly with zero network traffic or Keystore writes.
 */
@Singleton
class DemoInboxBackend @Inject constructor() {

    private data class DemoInboxRecord(
        val id: Long,
        val source: String,
        val sourceRef: String,
        val lane: String,
        val category: String,
        val profile: String,
        val status: String,
        val attention: Boolean,
        val noise: Boolean,
        val groupKey: String,
        val groupLabel: String,
        val title: String,
        val summary: String,
        val body: String,
        val ageSeconds: Long,
        val extra: JsonObject,
        var read: Boolean,
        var starred: Boolean = false,
        var archived: Boolean = false,
        var snoozedUntil: Double? = null,
        var wokeAt: Double? = null,
        var readAt: Double? = null,
        var autoArchiveExempt: Boolean = false,
        var rev: Long,
    )

    private val lock = Any()
    private var initialized = false
    private var seedEpochMs: Long = 0L
    private var currentRev: Long = 10L
    private var rulesVersion: Int = 1
    private var muteAllUntil: Double? = null
    private var dndHard: Boolean = false
    private val items = LinkedHashMap<Long, DemoInboxRecord>()
    private val jobRules = LinkedHashMap<Pair<String, String>, InboxJobRuleDto>()
    private val jobs = LinkedHashMap<Pair<String, String>, InboxJobDto>()
    private val schedules = ArrayList<InboxScheduleDto>()
    private val notifications = ArrayList<InboxNotificationEventDto>()

    private fun ensureSeededLocked(nowMs: Long = System.currentTimeMillis()) {
        if (initialized) return
        initialized = true
        seedEpochMs = nowMs
        currentRev = 10L
        rulesVersion = 1
        muteAllUntil = null
        items.clear()
        jobRules.clear()
        jobs.clear()
        schedules.clear()
        notifications.clear()

        val nowSec = nowMs / 1_000.0
        val seededItems = listOf(
            DemoInboxRecord(
                id = 1001L,
                source = "cron",
                sourceRef = "demo-cron-release-digest",
                lane = InboxItemEntity.LANE_DELIVERY,
                category = "digest",
                profile = "ops",
                status = "info",
                attention = false,
                noise = false,
                groupKey = "demo-cron-release-digest",
                groupLabel = "Weekday release digest",
                title = "Weekday launch digest: 2 gates remain",
                summary = "18 checks passed. The canary is stable. Finish the soak and release notes.",
                body = """
                    |## Launch digest
                    |
                    |- **18 checks passed.** Unit and Compose suites are green.
                    |- **Canary is stable.** Current p99 first-token latency is 38 ms with a 0.02% error rate.
                    |- **2 gates remain.** Finish the 30-minute soak and publish release notes.
                    |
                    |Source: Launch Review Sprint / Measure canary soak results.
                """.trimMargin(),
                ageSeconds = 2L * 3_600L,
                extra = buildJsonObject {
                    put("category", "digest")
                },
                read = false,
                rev = 5L,
            ),
            DemoInboxRecord(
                id = 1002L,
                source = "routine",
                sourceRef = "demo-sess-brief",
                lane = InboxItemEntity.LANE_DELIVERY,
                category = "briefing",
                profile = "default",
                status = "info",
                attention = false,
                noise = false,
                groupKey = "demo-sess-brief",
                groupLabel = "Morning briefing",
                title = "Morning briefing: release review",
                summary = "Review the narrow-screen board, hold promotion, and use the checkpoint artifact.",
                body = """
                    |## Today
                    |
                    |1. Review **Verify narrow-screen board layout** in the Launch Review Sprint.
                    |2. Keep the 25% canary closed until the 30-minute soak completes.
                    |3. Use `canary-checkpoint.md` for the release-note draft.
                    |
                    |No external work is required for this demo workspace.
                """.trimMargin(),
                ageSeconds = 50L * 60L,
                extra = buildJsonObject {
                    put("category", "briefing")
                    put("session_id", DemoModeConstants.SESSION_BRIEF_ID)
                },
                read = false,
                rev = 6L,
            ),
            DemoInboxRecord(
                id = 1003L,
                source = "cron",
                sourceRef = "demo-cron-docs-drift",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "report",
                profile = "research",
                status = "warning",
                attention = true,
                noise = false,
                groupKey = "demo-cron-docs-drift",
                groupLabel = "Documentation drift check",
                title = "Documentation drift found in release gate",
                summary = "Architecture notes say 12 ms. The current config uses 16 ms.",
                body = """
                    |## Drift detected
                    |
                    |`docs/architecture.md` names a **12 ms** flush interval. `config.yaml` sets `stream.flush_interval_ms` to **16 ms**.
                    |
                    |### Required correction
                    |
                    |Update the architecture note to 16 ms, or document a supported exception before full rollout.
                    |
                    |Evidence: `src/pipeline.py` uses the shared `FrameBatcher` interval from config.
                """.trimMargin(),
                ageSeconds = 3L * 3_600L,
                extra = buildJsonObject {
                    put("category", "report")
                },
                read = false,
                rev = 7L,
            ),
            DemoInboxRecord(
                id = 1004L,
                source = "artifact",
                sourceRef = "demo-cron-weekly-metrics",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "report",
                profile = "ops",
                status = "info",
                attention = false,
                noise = false,
                groupKey = "demo-cron-weekly-metrics",
                groupLabel = "Monday launch metrics",
                title = "Canary checkpoint report is ready",
                summary = "The 24-minute checkpoint includes a Markdown report and regional CSV data.",
                body = """
                    |## Canary checkpoint
                    |
                    |The 25% canary has completed 24 of 30 soak minutes. Current p99 first-token latency is 38 ms and the error rate is 0.02%.
                    |
                    |### Files
                    |
                    |- `canary-checkpoint.md`: decision summary and gate state
                    |- `regional-latency.csv`: four regional p50 and p99 samples
                    |
                    |These files open from local demo storage. No download is requested.
                """.trimMargin(),
                ageSeconds = 20L * 60L,
                extra = buildJsonObject {
                    put("category", "report")
                    put(
                        "artifacts",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("name", "canary-checkpoint.md")
                                    put("mimeType", "text/markdown")
                                    put("path", "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/artifacts/canary-checkpoint.md")
                                },
                            )
                            add(
                                buildJsonObject {
                                    put("name", "regional-latency.csv")
                                    put("mimeType", "text/csv")
                                    put("path", "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/artifacts/regional-latency.csv")
                                },
                            )
                        },
                    )
                },
                read = true,
                rev = 8L,
            ),
            DemoInboxRecord(
                id = 1005L,
                source = "kanban",
                sourceRef = "${DemoModeConstants.DEMO_KANBAN_BOARD_SLUG}/demo-task-4",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "kanban",
                profile = "design",
                status = "info",
                attention = false,
                noise = false,
                groupKey = DemoModeConstants.DEMO_KANBAN_BOARD_SLUG,
                groupLabel = "Launch Review Sprint",
                title = "Review requested: Narrow-screen board layout",
                summary = "June moved the board-layout task to Review with 320dp and 390dp evidence.",
                body = """
                    |## Review requested
                    |
                    |**Verify narrow-screen board layout** is ready for review in **Launch Review Sprint**.
                    |
                    |Evidence:
                    |
                    |- 320dp and 390dp layouts keep all four KPIs visible in two columns.
                    |- Checklist rows retain 48dp touch targets.
                    |- Toggling a checklist item preserves state after board expand and collapse.
                    |
                    |Open the Kanban card to inspect comments and run history.
                """.trimMargin(),
                ageSeconds = 12L * 60L,
                extra = buildJsonObject {
                    put("category", "kanban")
                    put("board", DemoModeConstants.DEMO_KANBAN_BOARD_SLUG)
                    put("task_id", "demo-task-4")
                },
                read = true,
                rev = 9L,
            ),
            DemoInboxRecord(
                id = 1006L,
                source = "cron",
                sourceRef = "demo-cron-docs-drift",
                lane = InboxItemEntity.LANE_ACTIVITY,
                category = "routine",
                profile = "research",
                status = "warning",
                attention = false,
                noise = false,
                groupKey = "demo-cron-docs-drift",
                groupLabel = "Documentation drift check",
                title = "Documentation drift check completed with 1 warning",
                summary = "The local scan finished and created one attention result.",
                body = """
                    |## Run activity
                    |
                    |- Job: Documentation drift check
                    |- Result: warning
                    |- Files scanned: 3
                    |- Findings: 1
                    |- Output: Inbox item 1003
                    |
                    |This is a read-neutral activity record.
                """.trimMargin(),
                ageSeconds = 3L * 3_600L,
                extra = buildJsonObject {
                    put("category", "routine")
                },
                read = true,
                rev = 10L,
            ),
            DemoInboxRecord(
                id = 1007L,
                source = "cron",
                sourceRef = "demo-cron-docs-drift",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "report",
                profile = "research",
                status = "info",
                attention = false,
                noise = false,
                groupKey = "demo-cron-docs-drift",
                groupLabel = "Documentation drift check",
                title = "Documentation drift check: previous run clean",
                summary = "All 3 docs matched config.yaml on yesterday's scan.",
                body = "No drift detected in yesterday's scheduled run.",
                ageSeconds = 27L * 3_600L,
                extra = buildJsonObject { put("category", "report") },
                read = false,
                rev = 11L,
            ),
            DemoInboxRecord(
                id = 1008L,
                source = "cron",
                sourceRef = "demo-cron-cert-check",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "routine",
                profile = "ops",
                status = "info",
                attention = false,
                noise = false,
                groupKey = "demo-cron-cert-check",
                groupLabel = "TLS certificate check",
                title = "TLS certificate renewal reminder",
                summary = "Staging certificate expires in 14 days.",
                body = "Renew staging.demo.hylo.invalid before the next launch window.",
                ageSeconds = 6L * 3_600L,
                extra = buildJsonObject { put("category", "routine") },
                read = false,
                wokeAt = nowSec - 600.0,
                autoArchiveExempt = true,
                rev = 12L,
            ),
            DemoInboxRecord(
                id = 1009L,
                source = "cron",
                sourceRef = "demo-cron-dep-audit",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "routine",
                profile = "default",
                status = "info",
                attention = false,
                noise = false,
                groupKey = "demo-cron-dep-audit",
                groupLabel = "Dependency audit",
                title = "Weekly dependency audit ready",
                summary = "Two minor updates are queued for next sprint.",
                body = "No critical vulnerabilities found in the offline demo snapshot.",
                ageSeconds = 4L * 3_600L,
                extra = buildJsonObject { put("category", "routine") },
                read = false,
                snoozedUntil = nowSec + 7_200.0,
                rev = 13L,
            ),
            DemoInboxRecord(
                id = 1010L,
                source = "cron",
                sourceRef = "demo-cron-release-digest",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "digest",
                profile = "ops",
                status = "ok",
                attention = false,
                noise = false,
                groupKey = "demo-cron-release-digest",
                groupLabel = "Weekday release digest",
                title = "Previous launch digest (archived)",
                summary = "All checks passed during last week's rehearsal.",
                body = "Archived rehearsal digest.",
                ageSeconds = 2L * 86_400L,
                extra = buildJsonObject { put("category", "digest") },
                read = true,
                readAt = nowSec - 86_400.0,
                archived = true,
                rev = 14L,
            ),
        )
        seededItems.forEach { items[it.id] = it }
        currentRev = 14L

        val seededRules = listOf(
            InboxJobRuleDto(
                profile = "ops",
                jobId = "demo-cron-release-digest",
                mode = InboxJobRuleEntity.MODE_DIGEST,
                alwaysPushFailures = true,
                collapseRepeatAlerts = true,
                excludeNoise = true,
                updatedAt = nowSec - 1_200.0,
            ),
            InboxJobRuleDto(
                profile = "research",
                jobId = "demo-cron-docs-drift",
                mode = InboxJobRuleEntity.MODE_FAILURES,
                alwaysPushFailures = true,
                collapseRepeatAlerts = true,
                excludeNoise = true,
                updatedAt = nowSec - 3_600.0,
            ),
            InboxJobRuleDto(
                profile = "default",
                jobId = "demo-cron-weekly-metrics",
                mode = InboxJobRuleEntity.MODE_INBOX_ONLY,
                alwaysPushFailures = true,
                collapseRepeatAlerts = true,
                excludeNoise = false,
                updatedAt = nowSec - 7_200.0,
            ),
        )
        seededRules.forEach { jobRules[it.profile to it.jobId] = it }

        jobs["ops" to "demo-cron-release-digest"] = InboxJobDto(
            id = "demo-cron-release-digest",
            profile = "ops",
            name = "Weekday release digest",
            schedule = "Weekdays at 9:00 AM",
            tz = "America/New_York",
            lastStatus = "ok",
            deliver = "Weekday digest in Unified Inbox",
            jobClass = "digest",
            inferredClass = "digest",
            classReason = "weekday_digest",
            mode = InboxJobRuleEntity.MODE_DIGEST,
            alwaysPushFailures = true,
            collapseRepeatAlerts = true,
            excludeNoise = true,
            deliversToInbox = true,
            runs = 12,
            unread = 1,
            stats24h = InboxJobStats24hDto(runs = 1, failed = 0, pushed = 0, held = 1),
            stats = InboxJobStatsDto(runs = 12, unread = 1, failed7d = 0, cost30dUsd = 0.0, lastItemId = 1001L),
        )
        jobs["research" to "demo-cron-docs-drift"] = InboxJobDto(
            id = "demo-cron-docs-drift",
            profile = "research",
            name = "Documentation drift check",
            schedule = "Daily at 7:00 AM",
            tz = "America/New_York",
            lastStatus = "warning",
            deliver = "Inbox on warning",
            jobClass = "attention",
            inferredClass = "attention",
            classReason = "warning_creates_attention",
            mode = InboxJobRuleEntity.MODE_FAILURES,
            alwaysPushFailures = true,
            collapseRepeatAlerts = true,
            excludeNoise = true,
            deliversToInbox = true,
            runs = 18,
            unread = 1,
            stats24h = InboxJobStats24hDto(runs = 1, failed = 0, pushed = 1, held = 0),
            stats = InboxJobStatsDto(runs = 18, unread = 1, failed7d = 0, cost30dUsd = 0.0, lastItemId = 1003L),
        )
        jobs["default" to "demo-cron-weekly-metrics"] = InboxJobDto(
            id = "demo-cron-weekly-metrics",
            profile = "default",
            name = "Monday launch metrics",
            schedule = "Mondays at 8:30 AM",
            tz = "America/New_York",
            lastStatus = "ok",
            deliver = "Unified Inbox with artifact",
            jobClass = "artifact",
            inferredClass = "artifact",
            classReason = "artifact_report",
            mode = InboxJobRuleEntity.MODE_INBOX_ONLY,
            alwaysPushFailures = true,
            collapseRepeatAlerts = true,
            excludeNoise = false,
            deliversToInbox = true,
            runs = 6,
            unread = 0,
            stats24h = InboxJobStats24hDto(runs = 0, failed = 0, pushed = 0, held = 0),
            stats = InboxJobStatsDto(runs = 6, unread = 0, failed7d = 0, cost30dUsd = 0.0, lastItemId = 1004L),
        )

        schedules += listOf(
            InboxScheduleDto(
                id = 1,
                type = InboxScheduleEntity.KIND_QUIET_HOURS,
                name = "Quiet hours",
                enabled = true,
                tz = "America/New_York",
                days = 127,
                startMin = 22 * 60,
                endMin = 7 * 60,
                updatedAt = nowSec - 86_400.0,
            ),
            InboxScheduleDto(
                id = 2,
                type = InboxScheduleEntity.KIND_DIGEST,
                name = "Weekday digest",
                enabled = true,
                tz = "America/New_York",
                days = 62,
                startMin = 9 * 60,
                endMin = null,
                updatedAt = nowSec - 86_400.0,
            ),
        )

        notifications += listOf(
            InboxNotificationEventDto(
                id = 5001L,
                itemId = 1004L,
                profile = "default",
                jobId = "demo-cron-weekly-metrics",
                source = "cron",
                kind = "artifact",
                severity = "info",
                channel = "artifacts_files",
                title = "Monday launch metrics",
                text = "Monday launch metrics held for quiet hours.",
                decision = InboxNotificationEventEntity.DECISION_HELD_QUIET,
                reason = "Monday launch metrics held for quiet hours.",
                createdAt = nowSec - 7_200.0,
            ),
            InboxNotificationEventDto(
                id = 5002L,
                itemId = 1001L,
                profile = "ops",
                jobId = "demo-cron-release-digest",
                source = "cron",
                kind = "digest",
                severity = "info",
                channel = "digests",
                title = "Weekday release digest",
                text = "Weekday release digest held until the 9:00 AM slot.",
                decision = InboxNotificationEventEntity.DECISION_HELD_DIGEST,
                reason = "Weekday release digest held until the 9:00 AM slot.",
                createdAt = nowSec - 5_400.0,
            ),
            InboxNotificationEventDto(
                id = 5003L,
                itemId = 1003L,
                profile = "research",
                jobId = "demo-cron-docs-drift",
                source = "cron",
                kind = "warning",
                severity = "warning",
                channel = "alerts_failures",
                title = "Documentation drift check",
                text = "Documentation drift warning delivered outside quiet hours.",
                decision = InboxNotificationEventEntity.DECISION_PUSHED,
                reason = "Documentation drift warning delivered outside quiet hours.",
                createdAt = nowSec - 3_600.0,
            ),
        )
    }

    fun reset() {
        synchronized(lock) {
            initialized = false
            items.clear()
            jobRules.clear()
            jobs.clear()
            schedules.clear()
            notifications.clear()
            currentRev = 10L
            rulesVersion = 1
            muteAllUntil = null
            dndHard = false
        }
    }

    fun currentSyncRev(): Long = synchronized(lock) {
        ensureSeededLocked()
        currentRev
    }

    fun buildRoomSeedData(nowMs: Long = System.currentTimeMillis()): DemoInboxRoomSeed = synchronized(lock) {
        initialized = false
        ensureSeededLocked(nowMs)
        val nowSec = nowMs / 1_000.0
        val machineId = DemoModeConstants.DEMO_MACHINE_ID
        val server = InboxServerEntity(
            machineId = machineId,
            serverUrl = DemoModeConstants.DEMO_INBOX_BASE_URL,
            deviceId = DemoModeConstants.DEMO_DEVICE_ID,
            deviceName = DemoModeConstants.DEMO_DEVICE_NAME,
            allowInsecureLanHttp = false,
            hasCfAccess = false,
            lastSyncRev = currentRev,
            rulesVersion = rulesVersion,
            lastSyncedAtEpochMs = nowMs,
            lastSyncError = null,
            pushEnabled = false,
            pushCryptoMode = "aes128gcm",
            muteAllUntilEpochSec = muteAllUntil,
            heldQuietCount = 1,
            heldDigestCount = 1,
            autoArchiveDays = 14,
            supportsBulkSnooze = true,
        )
        val itemEntities = items.values.map { record ->
            InboxItemEntity(
                localId = 0L,
                machineId = machineId,
                remoteId = record.id,
                source = record.source,
                sourceRef = record.sourceRef,
                lane = record.lane,
                category = record.category,
                title = record.title,
                summary = record.summary,
                body = record.body,
                bodyContentType = InboxItemEntity.BODY_TYPE_MARKDOWN,
                status = record.status,
                attention = record.attention,
                noise = record.noise,
                groupKey = record.groupKey,
                groupLabel = record.groupLabel,
                profileName = record.profile,
                tsEpochSec = nowSec - record.ageSeconds.toDouble(),
                read = record.read,
                starred = record.starred,
                archived = record.archived,
                snoozedUntilEpochSec = record.snoozedUntil,
                extraJson = record.extra.toString(),
                rev = record.rev,
                touchAtEpochSec = nowSec - record.ageSeconds.toDouble(),
                hasFullBody = true,
                wokeAtEpochSec = record.wokeAt,
                readAtEpochSec = record.readAt,
                autoArchiveExempt = record.autoArchiveExempt,
            )
        }
        val ruleEntities = jobs.values.map { job ->
            val rule = jobRules[job.profile to job.id]
            InboxJobRuleEntity(
                machineId = machineId,
                profileName = job.profile,
                jobId = job.id,
                jobName = job.name,
                scheduleDisplay = job.schedule.orEmpty(),
                deliverDisplay = job.deliver.orEmpty(),
                inferredClass = job.inferredClass,
                classOverride = rule?.classOverride,
                classReason = job.classReason,
                classConfidence = job.classConfidence,
                mode = rule?.mode ?: job.mode,
                mutedUntilEpochSec = rule?.muteUntil,
                alwaysPushFailures = rule?.alwaysPushFailures ?: true,
                collapseRepeatAlerts = rule?.collapseRepeatAlerts ?: true,
                excludeNoise = rule?.excludeNoise ?: true,
                runs24h = job.stats24h.runs,
                failed24h = job.stats24h.failed,
                cost30dUsd = null,
                lastStatus = job.lastStatus,
                failureStreak = job.failureStreak,
                updatedAtEpochMs = nowMs,
            )
        }
        val scheduleEntities = schedules.map { dto ->
            InboxScheduleEntity(
                machineId = machineId,
                scheduleId = dto.id,
                kind = dto.type,
                label = dto.name,
                enabled = dto.enabled,
                startMinute = dto.startMin,
                endMinute = dto.endMin,
                weekdayMask = dto.days,
                timezone = dto.tz,
                slotMinute = if (dto.type == InboxScheduleEntity.KIND_DIGEST) dto.startMin else null,
            )
        }
        val eventEntities = notifications.map { dto ->
            val jobLabel = jobs[dto.profile.orEmpty() to dto.jobId.orEmpty()]?.name ?: dto.title
            InboxNotificationEventEntity(
                machineId = machineId,
                eventId = dto.id,
                itemId = dto.itemId,
                profileName = dto.profile,
                jobId = dto.jobId,
                jobLabel = jobLabel,
                title = dto.title,
                channel = dto.channel,
                decision = dto.decision,
                reason = dto.reason,
                createdAtEpochSec = dto.createdAt,
            )
        }
        DemoInboxRoomSeed(
            server = server,
            items = itemEntities,
            jobRules = ruleEntities,
            schedules = scheduleEntities,
            notificationEvents = eventEntities,
        )
    }

    fun handleHttpRequest(
        method: String,
        url: HttpUrl,
        requestBodyUtf8: String?,
    ): Pair<Int, String> = synchronized(lock) {
        ensureSeededLocked()
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        val upperMethod = method.uppercase()
        val nowSec = seedEpochMs / 1_000.0

        // /api/devices/pair
        if (upperMethod == "POST" && segments == listOf("api", "devices", "pair")) {
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxPairResponse.serializer(),
                InboxPairResponse(
                    id = DemoModeConstants.DEMO_DEVICE_ID,
                    deviceToken = DemoModeConstants.DEMO_SENTINEL_TOKEN,
                    serverId = DemoModeConstants.DEMO_MACHINE_ID,
                    baselineItemId = 1001L,
                    pushCrypto = "aes128gcm",
                    latestRev = currentRev,
                ),
            )
        }

        // /api/summary
        if (upperMethod == "GET" && segments == listOf("api", "summary")) {
            val active = items.values.filter { !it.archived }
            val inboxCount = active.count { it.lane == InboxItemEntity.LANE_RESULTS || it.lane == InboxItemEntity.LANE_DELIVERY }
            val resultsCount = active.count { it.lane == InboxItemEntity.LANE_RESULTS }
            val activityCount = active.count { it.lane == InboxItemEntity.LANE_ACTIVITY }
            val attentionCount = active.count { it.attention && !it.read }
            val attentionTotal = active.count { it.attention }
            val starredCount = active.count { it.starred }
            val snoozedCount = active.count { it.snoozedUntil != null }
            val archiveCount = items.values.count { it.archived }
            val response = InboxSummaryResponse(
                views = InboxSummaryViews(
                    inbox = inboxCount,
                    results = resultsCount,
                    activity = activityCount,
                    attention = attentionCount,
                    attentionTotal = attentionTotal,
                    starred = starredCount,
                    snoozed = snoozedCount,
                    archive = archiveCount,
                ),
                sources = items.values.groupBy { it.source }.mapValues { (_, list) ->
                    InboxSourceCount(total = list.size, unread = list.count { !it.read })
                },
                groups = emptyList<InboxGroupSummary>(),
                notify = InboxNotifySummary(
                    enabled = true,
                    mutedAll = muteAllUntil != null,
                    muteAllUntil = muteAllUntil,
                    held = 2,
                    heldQuiet = 1,
                    heldDigest = 1,
                ),
                autoArchive = InboxAutoArchiveSummary(days = 14, locked = false),
                now = nowSec,
            )
            return@synchronized 200 to HermesInboxJson.encodeToString(InboxSummaryResponse.serializer(), response)
        }

        // /api/sync
        if (upperMethod == "GET" && segments == listOf("api", "sync")) {
            val sinceRev = url.queryParameter("since_rev")?.toLongOrNull() ?: 0L
            val delta = items.values.filter { it.rev > sinceRev }.map { record ->
                InboxItemListDto(
                    id = record.id,
                    source = record.source,
                    title = record.title,
                    summary = record.summary,
                    status = record.status,
                    attention = if (record.attention) 1 else 0,
                    noise = if (record.noise) 1 else 0,
                    groupKey = record.groupKey,
                    groupLabel = record.groupLabel,
                    profile = record.profile,
                    ts = nowSec - record.ageSeconds.toDouble(),
                    read = if (record.read) 1 else 0,
                    starred = if (record.starred) 1 else 0,
                    archived = if (record.archived) 1 else 0,
                    snoozedUntil = record.snoozedUntil,
                    wokeAt = record.wokeAt,
                    readAt = record.readAt,
                    autoArchiveExempt = if (record.autoArchiveExempt) 1 else 0,
                    rev = record.rev,
                    lane = record.lane,
                    touchAt = nowSec - record.ageSeconds.toDouble(),
                    extra = record.extra,
                )
            }
            val resp = InboxSyncResponse(
                items = delta,
                gone = emptyList(),
                nextRev = currentRev,
                more = false,
                rulesVersion = rulesVersion,
                now = nowSec,
            )
            return@synchronized 200 to HermesInboxJson.encodeToString(InboxSyncResponse.serializer(), resp)
        }

        // /api/items/{id}
        if (segments.size == 3 && segments[0] == "api" && segments[1] == "items") {
            val id = segments[2].toLongOrNull()
            val record = id?.let { items[it] }
            if (record == null) {
                return@synchronized 404 to """{"error":"Item not found"}"""
            }
            if (upperMethod == "GET") {
                val detail = InboxItemDetailDto(
                    id = record.id,
                    source = record.source,
                    sourceRef = record.sourceRef,
                    title = record.title,
                    summary = record.summary,
                    body = record.body,
                    status = record.status,
                    attention = if (record.attention) 1 else 0,
                    noise = if (record.noise) 1 else 0,
                    groupKey = record.groupKey,
                    groupLabel = record.groupLabel,
                    profile = record.profile,
                    ts = nowSec - record.ageSeconds.toDouble(),
                    read = if (record.read) 1 else 0,
                    starred = if (record.starred) 1 else 0,
                    archived = if (record.archived) 1 else 0,
                    snoozedUntil = record.snoozedUntil,
                    wokeAt = record.wokeAt,
                    readAt = record.readAt,
                    autoArchiveExempt = if (record.autoArchiveExempt) 1 else 0,
                    extra = record.extra,
                )
                return@synchronized 200 to HermesInboxJson.encodeToString(InboxItemDetailDto.serializer(), detail)
            }
            if (upperMethod == "POST") {
                val bodyObj = parseJsonObjectOrNull(requestBodyUtf8)
                bodyObj?.let { obj ->
                    (obj["read"] as? JsonPrimitive)?.booleanOrNull?.let { record.read = it }
                    (obj["starred"] as? JsonPrimitive)?.booleanOrNull?.let { record.starred = it }
                    (obj["archived"] as? JsonPrimitive)?.booleanOrNull?.let { record.archived = it }
                    val snoozeElem = obj["snoozed_until"]
                    if (snoozeElem is JsonNull) {
                        record.snoozedUntil = null
                    } else if (snoozeElem is JsonPrimitive) {
                        val v = snoozeElem.doubleOrNull
                        record.snoozedUntil = if (v != null && v > 0.0) v else null
                    }
                    record.rev = ++currentRev
                }
                return@synchronized 200 to HermesInboxJson.encodeToString(
                    InboxOkResponse.serializer(),
                    InboxOkResponse(ok = true, id = record.id, changed = 1),
                )
            }
        }

        // /api/settings/auto-archive
        if (segments == listOf("api", "settings", "auto-archive")) {
            if (upperMethod == "GET") {
                return@synchronized 200 to HermesInboxJson.encodeToString(
                    InboxAutoArchiveSettingsResponse.serializer(),
                    InboxAutoArchiveSettingsResponse(days = 14, locked = false, source = "db"),
                )
            }
            if (upperMethod == "POST") {
                return@synchronized 403 to """{"error":"Paired device tokens cannot modify auto-archive settings"}"""
            }
        }

        // /api/bulk
        if (upperMethod == "POST" && segments == listOf("api", "bulk")) {
            val req = requestBodyUtf8?.let {
                runCatching { HermesInboxJson.decodeFromString(InboxBulkMutationRequest.serializer(), it) }.getOrNull()
            }
            val action = req?.action?.lowercase().orEmpty()
            val runtimeNowSec = System.currentTimeMillis() / 1_000.0
            if (action == "snooze") {
                val targetSec = req?.snoozedUntil
                if (targetSec == null || !targetSec.isFinite() || targetSec <= runtimeNowSec) {
                    return@synchronized 400 to """{"error":"snoozed_until must be a finite future epoch timestamp"}"""
                }
            }
            var changed = 0
            if (req != null) {
                val targets = if (!req.ids.isNullOrEmpty()) {
                    req.ids.mapNotNull { items[it] }
                } else {
                    items.values.toList()
                }
                for (rec in targets) {
                    when (action) {
                        "read", "mark_read" -> {
                            rec.read = true
                            rec.wokeAt = null
                            rec.readAt = runtimeNowSec
                        }
                        "unread", "mark_unread" -> {
                            rec.read = false
                            rec.readAt = null
                        }
                        "archive" -> {
                            rec.archived = true
                            rec.snoozedUntil = null
                            rec.wokeAt = null
                        }
                        "unarchive" -> {
                            rec.archived = false
                            rec.autoArchiveExempt = true
                        }
                        "star" -> rec.starred = true
                        "unstar" -> rec.starred = false
                        "snooze" -> {
                            rec.snoozedUntil = req.snoozedUntil
                            rec.wokeAt = null
                        }
                        "unsnooze" -> {
                            rec.snoozedUntil = null
                            rec.autoArchiveExempt = true
                        }
                    }
                    rec.rev = ++currentRev
                    changed++
                }
            }
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true, changed = changed),
            )
        }

        // /api/jobs
        if (upperMethod == "GET" && segments == listOf("api", "jobs")) {
            val resp = InboxJobsResponse(jobs = jobs.values.toList())
            return@synchronized 200 to HermesInboxJson.encodeToString(InboxJobsResponse.serializer(), resp)
        }

        // /api/rules
        if (upperMethod == "GET" && segments == listOf("api", "rules")) {
            val resp = InboxRulesResponse(
                version = rulesVersion,
                global = InboxGlobalRulesDto(),
                schedules = schedules.toList(),
                jobs = jobRules.values.toList(),
                muteAllUntil = muteAllUntil,
                dnd = InboxDndStateDto(until = muteAllUntil, hard = dndHard),
            )
            return@synchronized 200 to HermesInboxJson.encodeToString(InboxRulesResponse.serializer(), resp)
        }

        // /api/rules/dnd
        if (upperMethod == "POST" && segments == listOf("api", "rules", "dnd")) {
            val bodyObj = parseJsonObjectOrNull(requestBodyUtf8)
            val hardElem = bodyObj?.get("hard")
            if (hardElem is JsonPrimitive && hardElem.booleanOrNull != null) {
                dndHard = hardElem.booleanOrNull == true
            }
            if (bodyObj != null && bodyObj.containsKey("until")) {
                val untilElem = bodyObj["until"]
                muteAllUntil = when {
                    untilElem is JsonNull -> null
                    untilElem is JsonPrimitive -> untilElem.doubleOrNull
                    else -> muteAllUntil
                }
            }
            rulesVersion++
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true, version = rulesVersion, muteAllUntil = muteAllUntil),
            )
        }

        // /api/rules/schedules/{id}
        if (upperMethod == "POST" && segments.size == 4 && segments[0] == "api" && segments[1] == "rules" && segments[2] == "schedules") {
            val targetId = segments[3].toIntOrNull()
            val bodyObj = parseJsonObjectOrNull(requestBodyUtf8)
            if (targetId != null && bodyObj != null) {
                val idx = schedules.indexOfFirst { it.id == targetId }
                if (idx >= 0) {
                    val cur = schedules[idx]
                    schedules[idx] = cur.copy(
                        enabled = (bodyObj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: cur.enabled,
                        startMin = (bodyObj["start_min"] as? JsonPrimitive)?.intOrNull ?: cur.startMin,
                        endMin = (bodyObj["end_min"] as? JsonPrimitive)?.intOrNull ?: cur.endMin,
                        days = (bodyObj["days"] as? JsonPrimitive)?.intOrNull ?: cur.days,
                        tz = (bodyObj["tz"] as? JsonPrimitive)?.content ?: cur.tz,
                        name = (bodyObj["name"] as? JsonPrimitive)?.content ?: cur.name,
                    )
                }
                rulesVersion++
            }
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true, version = rulesVersion),
            )
        }

        // /api/rules/global
        if (upperMethod == "POST" && segments == listOf("api", "rules", "global")) {
            rulesVersion++
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true, version = rulesVersion),
            )
        }

        // /api/rules/jobs/{profile}/{jobId}
        if (upperMethod == "POST" && segments.size == 5 && segments[0] == "api" && segments[1] == "rules" && segments[2] == "jobs") {
            val profile = segments[3]
            val jobId = segments[4]
            val bodyObj = parseJsonObjectOrNull(requestBodyUtf8)
            val existing = jobRules[profile to jobId] ?: InboxJobRuleDto(profile = profile, jobId = jobId)
            val updated = if (bodyObj != null) {
                val isReset = (bodyObj["reset"] as? JsonPrimitive)?.booleanOrNull == true
                if (isReset) {
                    InboxJobRuleDto(profile = profile, jobId = jobId, mode = InboxJobRuleEntity.MODE_FAILURES, updatedAt = nowSec)
                } else {
                    val modeElem = bodyObj["mode"]
                    val nextMode = when (modeElem) {
                        is JsonNull -> InboxJobRuleEntity.MODE_FAILURES
                        is JsonPrimitive -> modeElem.content
                        else -> existing.mode
                    }
                    val muteElem = bodyObj["mute_until"]
                    val muteFor = (bodyObj["mute_for"] as? JsonPrimitive)?.doubleOrNull
                    val nextMute = when {
                        muteElem is JsonNull -> null
                        muteFor != null -> nowSec + muteFor
                        muteElem is JsonPrimitive -> muteElem.doubleOrNull
                        else -> existing.muteUntil
                    }
                    existing.copy(mode = nextMode, muteUntil = nextMute, updatedAt = nowSec)
                }
            } else {
                existing
            }
            jobRules[profile to jobId] = updated
            rulesVersion++
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true, version = rulesVersion),
            )
        }

        // /api/rules/mute-all
        if (upperMethod == "POST" && segments == listOf("api", "rules", "mute-all")) {
            val bodyObj = parseJsonObjectOrNull(requestBodyUtf8)
            val untilElem = bodyObj?.get("until")
            val forSec = (bodyObj?.get("for") as? JsonPrimitive)?.doubleOrNull
            muteAllUntil = when {
                untilElem is JsonNull -> null
                forSec != null -> nowSec + forSec
                untilElem is JsonPrimitive -> untilElem.doubleOrNull
                else -> null
            }
            rulesVersion++
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true, version = rulesVersion, muteAllUntil = muteAllUntil),
            )
        }

        // /api/rules/digest/flush
        if (upperMethod == "POST" && segments == listOf("api", "rules", "digest", "flush")) {
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxDigestFlushResponse.serializer(),
                InboxDigestFlushResponse(ok = true, flushed = 0),
            )
        }

        // /api/notifications
        if (upperMethod == "GET" && segments == listOf("api", "notifications")) {
            val resp = InboxNotificationsResponse(
                events = notifications.toList(),
                nextCursor = notifications.maxOfOrNull { it.id } ?: 0L,
                now = nowSec,
            )
            return@synchronized 200 to HermesInboxJson.encodeToString(InboxNotificationsResponse.serializer(), resp)
        }

        // /api/devices/{id} or /api/devices/{id}/revoke
        if (segments.size >= 3 && segments[0] == "api" && segments[1] == "devices") {
            return@synchronized 200 to HermesInboxJson.encodeToString(
                InboxOkResponse.serializer(),
                InboxOkResponse(ok = true),
            )
        }

        200 to HermesInboxJson.encodeToString(InboxOkResponse.serializer(), InboxOkResponse(ok = true))
    }

    private fun parseJsonObjectOrNull(raw: String?): JsonObject? {
        if (raw.isNullOrBlank()) return null
        return runCatching { HermesInboxJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    }
}
