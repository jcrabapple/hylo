package app.pixelmark.hylo.core.network.inbox

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream

/**
 * Shared `kotlinx.serialization` JSON instance for the `hermes-inbox` v2.7+ wire protocol.
 */
val HermesInboxJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    isLenient = true
}

@Serializable
data class InboxAutoArchiveSummary(
    val days: Int = 0,
    val locked: Boolean = false,
)

@Serializable
data class InboxAutoArchiveSettingsResponse(
    val days: Int = 0,
    val locked: Boolean = false,
    val source: String = "default",
)

@Serializable
data class InboxSummaryResponse(
    val views: InboxSummaryViews,
    val sources: Map<String, InboxSourceCount> = emptyMap(),
    val groups: List<InboxGroupSummary> = emptyList(),
    val notify: InboxNotifySummary? = null,
    @SerialName("auto_archive") val autoArchive: InboxAutoArchiveSummary? = null,
    @SerialName("last_index") val lastIndex: InboxLastIndexInfo? = null,
    val now: Double = 0.0,
    @SerialName("next_snooze") val nextSnooze: Double? = null,
)

@Serializable
data class InboxSummaryViews(
    val inbox: Int = 0,
    val results: Int = 0,
    val activity: Int = 0,
    val attention: Int = 0,
    @SerialName("attention_total") val attentionTotal: Int = 0,
    val starred: Int = 0,
    val snoozed: Int = 0,
    val archive: Int = 0,
    @SerialName("inbox_groups") val inboxGroups: Int? = null,
    @SerialName("unread_cron_jobs") val unreadCronJobs: Int? = null,
)

@Serializable
data class InboxSourceCount(
    val total: Int = 0,
    val unread: Int = 0,
)

@Serializable
data class InboxGroupSummary(
    val source: String,
    @SerialName("group_key") val groupKey: String,
    @SerialName("group_label") val groupLabel: String,
    val profile: String = "default",
    val total: Int = 0,
    val unread: Int = 0,
    val attention: Int = 0,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("last_ts") val lastTs: Double = 0.0,
)

@Serializable
data class InboxLastIndexInfo(
    val at: Double = 0.0,
    val took: Double = 0.0,
    val priced: Int = 0,
    val sources: Map<String, Map<String, String>> = emptyMap(),
)

@Serializable
data class InboxNotifySummary(
    val enabled: Boolean = true,
    @SerialName("dnd_active") val dndActive: Boolean = false,
    @SerialName("dnd_hard") val dndHard: Boolean = false,
    @SerialName("muted_all") val mutedAll: Boolean = false,
    @SerialName("mute_all_until") val muteAllUntil: Double? = null,
    @SerialName("quiet_active") val quietActive: Boolean = false,
    @SerialName("quiet_release_at") val quietReleaseAt: Double? = null,
    val held: Int = 0,
    @SerialName("held_quiet") val heldQuiet: Int = 0,
    @SerialName("held_digest") val heldDigest: Int = 0,
    @SerialName("digest_next_at") val digestNextAt: Double? = null,
    @SerialName("push_crypto") val pushCrypto: String = "aes128gcm",
)

@Serializable
data class InboxItemListDto(
    val id: Long,
    val source: String,
    val title: String,
    val summary: String = "",
    val status: String = "info",
    val attention: Int = 0,
    val noise: Int = 0,
    @SerialName("group_key") val groupKey: String = "",
    @SerialName("group_label") val groupLabel: String = "",
    val profile: String = "default",
    val ts: Double = 0.0,
    val read: Int = 0,
    val starred: Int = 0,
    val archived: Int = 0,
    val model: String? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("snoozed_until") val snoozedUntil: Double? = null,
    @SerialName("woke_at") val wokeAt: Double? = null,
    @SerialName("read_at") val readAt: Double? = null,
    @SerialName("auto_archive_exempt") val autoArchiveExempt: Int? = null,
    val rev: Long? = null,
    val lane: String? = null,
    @SerialName("touch_at") val touchAt: Double? = null,
    val extra: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class InboxItemDetailDto(
    val id: Long,
    val source: String,
    @SerialName("source_ref") val sourceRef: String = "",
    val title: String,
    val summary: String = "",
    val body: String = "",
    val status: String = "info",
    val attention: Int = 0,
    val noise: Int = 0,
    @SerialName("group_key") val groupKey: String = "",
    @SerialName("group_label") val groupLabel: String = "",
    val profile: String = "default",
    val ts: Double = 0.0,
    val read: Int = 0,
    val starred: Int = 0,
    val archived: Int = 0,
    val model: String? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("tokens_in") val tokensIn: Long? = null,
    @SerialName("tokens_out") val tokensOut: Long? = null,
    @SerialName("snoozed_until") val snoozedUntil: Double? = null,
    @SerialName("woke_at") val wokeAt: Double? = null,
    @SerialName("read_at") val readAt: Double? = null,
    @SerialName("auto_archive_exempt") val autoArchiveExempt: Int? = null,
    val extra: JsonObject = JsonObject(emptyMap()),
    val diff: InboxDiffDto? = null,
    @SerialName("chat_count") val chatCount: Int = 0,
)

@Serializable
data class InboxDiffDto(
    @SerialName("added_n") val addedN: Int = 0,
    @SerialName("removed_n") val removedN: Int = 0,
    val hunks: List<InboxDiffHunkDto> = emptyList(),
    @SerialName("more_hunks") val moreHunks: Int = 0,
)

@Serializable
data class InboxDiffHunkDto(
    val before: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    val added: List<String> = emptyList(),
    val after: List<String> = emptyList(),
)

@Serializable
data class InboxSyncResponse(
    val items: List<InboxItemListDto> = emptyList(),
    val gone: List<Long> = emptyList(),
    @SerialName("next_rev") val nextRev: Long = 0,
    val more: Boolean = false,
    @SerialName("rules_version") val rulesVersion: Int = 1,
    val now: Double = 0.0,
)

@Serializable
data class InboxJobsResponse(
    val jobs: List<InboxJobDto> = emptyList(),
)

@Serializable
data class InboxJobStats24hDto(
    val runs: Int = 0,
    val failed: Int = 0,
    val pushed: Int = 0,
    val held: Int = 0,
)

@Serializable
data class InboxJobStatsDto(
    val runs: Int = 0,
    val unread: Int = 0,
    @SerialName("failed_7d") val failed7d: Int = 0,
    @SerialName("cost_30d_usd") val cost30dUsd: Double = 0.0,
    @SerialName("last_item_id") val lastItemId: Long? = null,
)

@Serializable
data class InboxJobDto(
    val id: String,
    val profile: String = "default",
    val name: String,
    @SerialName("in_jobs_json") val inJobsJson: Boolean = true,
    val enabled: Boolean = true,
    val state: String? = null,
    @SerialName("paused_at") val pausedAt: String? = null,
    @SerialName("paused_reason") val pausedReason: String? = null,
    val schedule: String? = null,
    @SerialName("schedule_kind") val scheduleKind: String? = null,
    @SerialName("interval_minutes") val intervalMinutes: Int? = null,
    val tz: String? = null,
    @SerialName("next_run_at") val nextRunAt: String? = null,
    @SerialName("last_run_at") val lastRunAt: String? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("last_delivery_error") val lastDeliveryError: String? = null,
    val deliver: String? = null,
    @SerialName("failure_deliver") val failureDeliver: String? = null,
    @SerialName("failure_lane") val failureLane: String = "none",
    @SerialName("failure_streak") val failureStreak: Int = 0,
    val model: String? = null,
    val provider: String? = null,
    @SerialName("no_agent") val noAgent: Boolean = false,
    @SerialName("has_script") val hasScript: Boolean = false,
    @SerialName("script_name") val scriptName: String? = null,
    val runs: Int = 0,
    val unread: Int = 0,
    @SerialName("class") val jobClass: String = "silent",
    @SerialName("inferred_class") val inferredClass: String = "silent",
    @SerialName("class_source") val classSource: String = "auto",
    @SerialName("class_reason") val classReason: String = "deliver_local",
    @SerialName("class_confidence") val classConfidence: String = "high",
    val mode: String = "failures",
    @SerialName("mode_source") val modeSource: String = "default",
    @SerialName("suggested_mode") val suggestedMode: String? = null,
    val priority: String = "normal",
    @SerialName("mute_until") val muteUntil: Double? = null,
    @SerialName("push_content") val pushContent: String? = null,
    @SerialName("digest_slot_id") val digestSlotId: Int? = null,
    @SerialName("always_push_failures") val alwaysPushFailures: Boolean? = null,
    @SerialName("collapse_repeat_alerts") val collapseRepeatAlerts: Boolean = true,
    @SerialName("exclude_noise") val excludeNoise: Boolean = true,
    @SerialName("also_delivers_to") val alsoDeliversTo: List<String> = emptyList(),
    @SerialName("delivers_to_inbox") val deliversToInbox: Boolean = false,
    @SerialName("also_pushed_by_herald") val alsoPushedByHerald: Boolean = false,
    @SerialName("coverage_gap") val coverageGap: Boolean = false,
    @SerialName("stats_24h") val stats24h: InboxJobStats24hDto = InboxJobStats24hDto(),
    val stats: InboxJobStatsDto = InboxJobStatsDto(),
    @SerialName("recent_events") val recentEvents: List<InboxNotificationEventDto> = emptyList(),
)

@Serializable
data class InboxRulesResponse(
    val version: Int = 1,
    val global: InboxGlobalRulesDto = InboxGlobalRulesDto(),
    val schedules: List<InboxScheduleDto> = emptyList(),
    val sources: List<InboxSourceRuleDto> = emptyList(),
    val jobs: List<InboxJobRuleDto> = emptyList(),
    @SerialName("mute_all_until") val muteAllUntil: Double? = null,
    val dnd: InboxDndStateDto = InboxDndStateDto(),
    @SerialName("tz_degraded") val tzDegraded: Boolean = false,
    @SerialName("digest_preview") val digestPreview: InboxDigestPreviewDto? = null,
)

@Serializable
data class InboxGlobalRulesDto(
    val enabled: Boolean = true,
    @SerialName("quiet_breakthrough") val quietBreakthrough: String = "critical",
    @SerialName("digest_failures_immediate") val digestFailuresImmediate: Boolean = true,
    @SerialName("rate_limit_per_hour") val rateLimitPerHour: Int = 12,
    @SerialName("streak_steps") val streakSteps: List<Int> = listOf(1, 2, 5, 10, 25),
    @SerialName("streak_repeat_every") val streakRepeatEvery: Int = 50,
    @SerialName("renotify_after_hours") val renotifyAfterHours: Int = 24,
    @SerialName("catchup_coalesce_over") val catchupCoalesceOver: Int = 5,
    @SerialName("notify_recovery") val notifyRecovery: Boolean = true,
    @SerialName("snooze_return_push") val snoozeReturnPush: Boolean = true,
    @SerialName("push_content") val pushContent: String = "full",
    @SerialName("default_mode") val defaultMode: Map<String, String> = emptyMap(),
)

@Serializable
data class InboxScheduleDto(
    val id: Int,
    val type: String,
    val name: String,
    val enabled: Boolean = true,
    val tz: String,
    val days: Int = 127,
    @SerialName("start_min") val startMin: Int,
    @SerialName("end_min") val endMin: Int? = null,
    val options: JsonObject = JsonObject(emptyMap()),
    @SerialName("last_fired_slot") val lastFiredSlot: String? = null,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
)

@Serializable
data class InboxSourceRuleDto(
    val source: String,
    val kind: String,
    val mode: String,
    @SerialName("is_default") val isDefault: Boolean = true,
)

@Serializable
data class InboxJobRuleDto(
    val profile: String,
    @SerialName("job_id") val jobId: String,
    @SerialName("class_override") val classOverride: String? = null,
    val mode: String? = null,
    val priority: String = "normal",
    @SerialName("mute_until") val muteUntil: Double? = null,
    @SerialName("push_content") val pushContent: String? = null,
    @SerialName("digest_slot_id") val digestSlotId: Int? = null,
    @SerialName("always_push_failures") val alwaysPushFailures: Boolean? = null,
    @SerialName("collapse_repeat_alerts") val collapseRepeatAlerts: Boolean = true,
    @SerialName("exclude_noise") val excludeNoise: Boolean = true,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
)

@Serializable
data class InboxDndStateDto(
    val until: Double? = null,
    val hard: Boolean = false,
)

@Serializable
data class InboxDigestPreviewGroupDto(
    val key: String,
    val count: Int,
    val sample: String = "",
)

@Serializable
data class InboxDigestPreviewDto(
    @SerialName("next_at") val nextAt: Double? = null,
    @SerialName("schedule_name") val scheduleName: String? = null,
    val count: Int = 0,
    val groups: List<InboxDigestPreviewGroupDto> = emptyList(),
)

@Serializable
data class InboxTraceStepDto(
    val gate: String,
    val result: String,
)

@Serializable
data class InboxDeliveryStatusDto(
    val state: String,
    val transport: String,
    val attempts: Int = 0,
    @SerialName("sent_at") val sentAt: Double? = null,
    @SerialName("acked_at") val ackedAt: Double? = null,
)

@Serializable
data class InboxNotificationEventDto(
    val id: Long,
    @SerialName("item_id") val itemId: Long? = null,
    val profile: String? = null,
    @SerialName("job_id") val jobId: String? = null,
    val source: String,
    val kind: String,
    val severity: String,
    @SerialName("class") val klass: String? = null,
    val mode: String? = null,
    val channel: String,
    val title: String,
    val text: String = "",
    val decision: String,
    val reason: String,
    val trace: List<InboxTraceStepDto> = emptyList(),
    @SerialName("release_at") val releaseAt: Double? = null,
    @SerialName("batch_id") val batchId: Long? = null,
    @SerialName("created_at") val createdAt: Double = 0.0,
    val delivery: InboxDeliveryStatusDto? = null,
    val members: List<Long> = emptyList(),
)

@Serializable
data class InboxNotificationsResponse(
    val events: List<InboxNotificationEventDto> = emptyList(),
    @SerialName("next_cursor") val nextCursor: Long = 0,
    val now: Double = 0.0,
)

@Serializable
data class InboxPairRequest(
    val id: String? = null,
    val name: String,
    val platform: String = "android",
    @SerialName("app_version") val appVersion: String? = null,
    val tz: String? = null,
    @SerialName("pair_code") val pairCode: String? = null,
)

@Serializable
data class InboxPairResponse(
    val id: String,
    @SerialName("device_token") val deviceToken: String,
    @SerialName("server_id") val serverId: String,
    @SerialName("baseline_item_id") val baselineItemId: Long = 0,
    @SerialName("push_crypto") val pushCrypto: String = "aes128gcm",
    @SerialName("latest_rev") val latestRev: Long = 0,
)

@Serializable
data class InboxPushRegistrationRequest(
    val transport: String = "unifiedpush",
    val endpoint: String,
    val p256dh: String,
    val auth: String,
)

@Serializable
data class InboxPushPayloadJobDto(
    val p: String = "default",
    val id: String,
    val n: String = "",
)

@Serializable
data class InboxPushPayloadDto(
    val v: Int = 1,
    val id: Long,
    val ts: Long = 0,
    val kind: String,
    val sev: String = "info",
    val ch: String = "cron_results",
    val title: String,
    val text: String = "",
    val job: InboxPushPayloadJobDto? = null,
    val item: Long? = null,
    val grp: String = "",
    val batch: Long? = null,
    @SerialName("member_item_ids") val memberItemIds: List<Long> = emptyList(),
    val actions: List<String> = emptyList(),
)

@Serializable
data class InboxMutationRequest(
    val read: Boolean? = null,
    val starred: Boolean? = null,
    val archived: Boolean? = null,
    @SerialName("snoozed_until") val snoozedUntil: Double? = null,
    val clearSnooze: Boolean = false,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        read?.let { put("read", JsonPrimitive(it)) }
        starred?.let { put("starred", JsonPrimitive(it)) }
        archived?.let { put("archived", JsonPrimitive(it)) }
        if (clearSnooze) {
            put("snoozed_until", JsonPrimitive(0))
        } else {
            snoozedUntil?.let { put("snoozed_until", JsonPrimitive(it)) }
        }
    }
}

@Serializable
data class InboxBulkMutationRequest(
    val action: String,
    val ids: List<Long>? = null,
    val filter: Map<String, String>? = null,
    @SerialName("snoozed_until") val snoozedUntil: Double? = null,
    @SerialName("return_undo") val returnUndo: Boolean? = null,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        put("action", JsonPrimitive(action))
        ids?.let { idList ->
            put(
                "ids",
                buildJsonArray {
                    idList.forEach { add(JsonPrimitive(it)) }
                },
            )
        }
        filter?.let { filterMap ->
            put(
                "filter",
                buildJsonObject {
                    filterMap.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
                },
            )
        }
        snoozedUntil?.let { put("snoozed_until", JsonPrimitive(it)) }
        returnUndo?.let { put("return_undo", JsonPrimitive(it)) }
    }
}

@Serializable
data class InboxJobRuleUpdateRequest(
    @SerialName("class_override") val classOverride: String? = null,
    val clearClassOverride: Boolean = false,
    val mode: String? = null,
    val clearMode: Boolean = false,
    val priority: String? = null,
    @SerialName("mute_for") val muteForSeconds: Double? = null,
    @SerialName("mute_until") val muteUntil: Double? = null,
    val clearMute: Boolean = false,
    @SerialName("push_content") val pushContent: String? = null,
    val clearPushContent: Boolean = false,
    @SerialName("digest_slot_id") val digestSlotId: Int? = null,
    val clearDigestSlotId: Boolean = false,
    @SerialName("always_push_failures") val alwaysPushFailures: Boolean? = null,
    val clearAlwaysPushFailures: Boolean = false,
    @SerialName("collapse_repeat_alerts") val collapseRepeatAlerts: Boolean? = null,
    @SerialName("exclude_noise") val excludeNoise: Boolean? = null,
    val reset: Boolean = false,
) {
    fun toJsonObject(): JsonObject {
        if (reset) {
            return buildJsonObject { put("reset", JsonPrimitive(true)) }
        }
        return buildJsonObject {
            when {
                clearClassOverride -> put("class_override", JsonNull)
                classOverride != null -> put("class_override", JsonPrimitive(classOverride))
            }
            when {
                clearMode -> put("mode", JsonNull)
                mode != null -> put("mode", JsonPrimitive(mode))
            }
            priority?.let { put("priority", JsonPrimitive(it)) }
            when {
                clearMute -> put("mute_until", JsonNull)
                muteForSeconds != null -> put("mute_for", JsonPrimitive(muteForSeconds))
                muteUntil != null -> put("mute_until", JsonPrimitive(muteUntil))
            }
            when {
                clearPushContent -> put("push_content", JsonNull)
                pushContent != null -> put("push_content", JsonPrimitive(pushContent))
            }
            when {
                clearDigestSlotId -> put("digest_slot_id", JsonNull)
                digestSlotId != null -> put("digest_slot_id", JsonPrimitive(digestSlotId))
            }
            when {
                clearAlwaysPushFailures -> put("always_push_failures", JsonNull)
                alwaysPushFailures != null -> put("always_push_failures", JsonPrimitive(alwaysPushFailures))
            }
            collapseRepeatAlerts?.let { put("collapse_repeat_alerts", JsonPrimitive(it)) }
            excludeNoise?.let { put("exclude_noise", JsonPrimitive(it)) }
        }
    }
}

@Serializable
data class InboxMuteRequest(
    @SerialName("for") val forSeconds: Double? = null,
    val until: Double? = null,
    val clear: Boolean = false,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        when {
            clear -> put("until", JsonNull)
            forSeconds != null -> put("for", JsonPrimitive(forSeconds))
            until != null -> put("until", JsonPrimitive(until))
            else -> put("until", JsonNull)
        }
    }
}

@Serializable
data class InboxDndRequest(
    val until: Double? = null,
    val hard: Boolean? = null,
    val clear: Boolean = false,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        if (clear) {
            put("until", JsonNull)
        } else {
            until?.let { put("until", JsonPrimitive(it)) }
        }
        hard?.let { put("hard", JsonPrimitive(it)) }
    }
}

@Serializable
data class InboxScheduleUpdateRequest(
    val enabled: Boolean? = null,
    @SerialName("start_min") val startMin: Int? = null,
    @SerialName("end_min") val endMin: Int? = null,
    val days: Int? = null,
    val tz: String? = null,
    val name: String? = null,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        enabled?.let { put("enabled", JsonPrimitive(it)) }
        startMin?.let { put("start_min", JsonPrimitive(it)) }
        endMin?.let { put("end_min", JsonPrimitive(it)) }
        days?.let { put("days", JsonPrimitive(it)) }
        tz?.let { put("tz", JsonPrimitive(it)) }
        name?.let { put("name", JsonPrimitive(it)) }
    }
}

@Serializable
data class InboxRulesUpdateRequest(
    val enabled: Boolean? = null,
    @SerialName("quiet_breakthrough") val quietBreakthrough: String? = null,
    @SerialName("digest_failures_immediate") val digestFailuresImmediate: Boolean? = null,
    @SerialName("rate_limit_per_hour") val rateLimitPerHour: Int? = null,
    @SerialName("notify_recovery") val notifyRecovery: Boolean? = null,
    @SerialName("snooze_return_push") val snoozeReturnPush: Boolean? = null,
    @SerialName("push_content") val pushContent: String? = null,
    @SerialName("default_mode") val defaultMode: Map<String, String>? = null,
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        enabled?.let { put("enabled", JsonPrimitive(it)) }
        quietBreakthrough?.let { put("quiet_breakthrough", JsonPrimitive(it)) }
        digestFailuresImmediate?.let { put("digest_failures_immediate", JsonPrimitive(it)) }
        rateLimitPerHour?.let { put("rate_limit_per_hour", JsonPrimitive(it)) }
        notifyRecovery?.let { put("notify_recovery", JsonPrimitive(it)) }
        snoozeReturnPush?.let { put("snooze_return_push", JsonPrimitive(it)) }
        pushContent?.let { put("push_content", JsonPrimitive(it)) }
        defaultMode?.let { modes ->
            put(
                "default_mode",
                buildJsonObject {
                    modes.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
                },
            )
        }
    }
}

@Serializable
data class InboxDigestFlushResponse(
    val ok: Boolean = true,
    val flushed: Int = 0,
)

@Serializable
data class InboxOkResponse(
    val ok: Boolean = true,
    val version: Int? = null,
    val id: Long? = null,
    val flushed: Int? = null,
    val acked: Int? = null,
    val changed: Int? = null,
    val cancelled: Boolean? = null,
    @SerialName("mute_all_until") val muteAllUntil: Double? = null,
    @SerialName("revoked_at") val revokedAt: Double? = null,
    val extra: JsonElement? = null,
)

@Serializable
data class InboxReindexResponse(
    @SerialName("new") val indexedCount: Int = 0,
)

/**
 * Parsed representation of a `hermesinbox://pair?url=...&code=...` pairing deep link / QR URI.
 */
data class InboxPairUri(
    val baseUrl: String,
    val pairCode: String,
)

private const val PAIR_URI_PREFIX = "hermesinbox://"

/**
 * Parses and validates a `hermesinbox://pair?url=<http(s)://...>&code=<pair_code>` URI.
 *
 * Returns `null` for malformed URIs, missing `url` or `code` parameters, unsupported schemes
 * (anything other than `http://` or `https://` for `url`), embedded URL credentials, or blank/
 * control-character pairing codes.
 */
fun parseHermesInboxPairUri(raw: String): InboxPairUri? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith(PAIR_URI_PREFIX, ignoreCase = true)) return null

    val afterScheme = trimmed.substring(PAIR_URI_PREFIX.length)
    val queryIndex = afterScheme.indexOf('?')
    if (queryIndex < 0) return null

    val authorityAndPath = afterScheme.substring(0, queryIndex).trimEnd('/')
    if (!authorityAndPath.equals("pair", ignoreCase = true)) return null

    val rawQuery = afterScheme.substring(queryIndex + 1).substringBefore('#')
    if (rawQuery.isBlank()) return null

    val params = LinkedHashMap<String, String>()
    for (segment in rawQuery.split('&')) {
        if (segment.isEmpty()) continue
        val eqIdx = segment.indexOf('=')
        val rawKey = if (eqIdx >= 0) segment.substring(0, eqIdx) else segment
        val rawVal = if (eqIdx >= 0) segment.substring(eqIdx + 1) else ""
        val key = decodePercentUtf8(rawKey) ?: return null
        val value = decodePercentUtf8(rawVal) ?: return null
        if (key.isNotEmpty() && key !in params) {
            params[key] = value
        }
    }

    val rawUrl = params["url"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val pairCode = params["code"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null

    if (pairCode.any { it.isWhitespace() || it.isISOControl() }) return null

    val parsedHttpUrl = rawUrl.toHttpUrlOrNull() ?: return null
    if (parsedHttpUrl.scheme != "https" && parsedHttpUrl.scheme != "http") return null
    if (parsedHttpUrl.username.isNotEmpty() || parsedHttpUrl.password.isNotEmpty()) return null
    if (parsedHttpUrl.host.isBlank()) return null

    val normalizedUrl = rawUrl.trimEnd('/')
    return InboxPairUri(
        baseUrl = normalizedUrl,
        pairCode = pairCode,
    )
}

private fun decodePercentUtf8(input: String): String? {
    if ('%' !in input) return input
    val out = ByteArrayOutputStream(input.length)
    var i = 0
    while (i < input.length) {
        val ch = input[i]
        if (ch == '%') {
            if (i + 2 >= input.length) return null
            val hi = Character.digit(input[i + 1], 16)
            val lo = Character.digit(input[i + 2], 16)
            if (hi < 0 || lo < 0) return null
            out.write((hi shl 4) or lo)
            i += 3
        } else {
            val bytes = ch.toString().toByteArray(Charsets.UTF_8)
            out.write(bytes)
            i++
        }
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}
