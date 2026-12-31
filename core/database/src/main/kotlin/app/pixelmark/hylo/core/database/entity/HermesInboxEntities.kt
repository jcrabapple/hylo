package app.pixelmark.hylo.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room per-machine Hermes Inbox server configuration, sync cursor, and notification summary.
 * Contains zero device tokens or Cloudflare Access credentials (those live in Android Keystore).
 */
@Entity(
    tableName = "inbox_servers",
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class InboxServerEntity(
    @PrimaryKey
    val machineId: String,
    val serverUrl: String,
    val deviceId: String = "",
    val deviceName: String = "",
    val allowInsecureLanHttp: Boolean = false,
    val hasCfAccess: Boolean = false,
    val lastSyncRev: Long = 0L,
    val rulesVersion: Int = 1,
    val lastSyncedAtEpochMs: Long = 0L,
    val lastSyncError: String? = null,
    val pushEnabled: Boolean = false,
    val pushCryptoMode: String = "aes128gcm",
    val pushDistributor: String? = null,
    val muteAllUntilEpochSec: Double? = null,
    val dndHard: Boolean = false,
    val quietBreakthrough: String = "critical",
    val heldQuietCount: Int = 0,
    val heldDigestCount: Int = 0,
    val nextDigestAtEpochSec: Double? = null,
    val autoArchiveDays: Int? = null,
    val supportsBulkSnooze: Boolean? = null,
)

/**
 * Room per-machine cached Hermes Inbox item.
 *
 * Uses an auto-generated [localId] primary key so [InboxItemFtsEntity] (`@Fts4(contentEntity = ...)`)
 * maps 1:1 to SQLite `rowid`, while `(machineId, remoteId)` is enforced unique across hosts.
 */
@Entity(
    tableName = "inbox_items",
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId", "remoteId"], unique = true),
        Index(value = ["machineId", "lane", "archived", "tsEpochSec"]),
        Index(value = ["machineId", "category", "archived", "tsEpochSec"]),
        Index(value = ["machineId", "rev"]),
    ],
)
data class InboxItemEntity(
    @PrimaryKey(autoGenerate = true)
    val localId: Long = 0L,
    val machineId: String,
    val remoteId: Long,
    val source: String,
    val sourceRef: String = "",
    val lane: String = LANE_RESULTS,
    val category: String = "",
    val title: String,
    val summary: String = "",
    val body: String? = null,
    val bodyContentType: String = BODY_TYPE_MARKDOWN,
    val status: String = "info",
    val attention: Boolean = false,
    val noise: Boolean = false,
    val groupKey: String = "",
    val groupLabel: String = "",
    val profileName: String = MachineEntity.DEFAULT_PROFILE_NAME,
    val tsEpochSec: Double = 0.0,
    val read: Boolean = false,
    val starred: Boolean = false,
    val archived: Boolean = false,
    val snoozedUntilEpochSec: Double? = null,
    val model: String? = null,
    val costUsd: Double? = null,
    val tokensIn: Long? = null,
    val tokensOut: Long? = null,
    val diffJson: String? = null,
    val extraJson: String = "{}",
    val rev: Long = 0L,
    val touchAtEpochSec: Double = 0.0,
    val hasFullBody: Boolean = false,
    val wokeAtEpochSec: Double? = null,
    val readAtEpochSec: Double? = null,
    val autoArchiveExempt: Boolean = false,
) {
    companion object {
        const val LANE_RESULTS: String = "results"
        const val LANE_ACTIVITY: String = "activity"
        const val LANE_DELIVERY: String = "delivery"

        const val BODY_TYPE_MARKDOWN: String = "markdown"
        const val BODY_TYPE_HTML: String = "html"
        const val BODY_TYPE_PLAIN: String = "plain"
    }
}

/**
 * Room external-content FTS4 virtual table backed by [InboxItemEntity].
 */
@Fts4(contentEntity = InboxItemEntity::class)
@Entity(tableName = "inbox_items_fts")
data class InboxItemFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Long,
    val title: String,
    val summary: String,
    val body: String?,
    val groupLabel: String,
    val profileName: String,
    val source: String,
)

/**
 * Room per-machine, per-profile Hermes Inbox cron job notification rule and 24h/30d stats.
 */
@Entity(
    tableName = "inbox_job_rules",
    primaryKeys = ["machineId", "profileName", "jobId"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
    ],
)
data class InboxJobRuleEntity(
    val machineId: String,
    val profileName: String,
    val jobId: String,
    val jobName: String,
    val scheduleDisplay: String = "",
    val deliverDisplay: String = "",
    val inferredClass: String = "silent",
    val classOverride: String? = null,
    val classReason: String = "",
    val classConfidence: String = "high",
    val mode: String = MODE_FAILURES,
    val mutedUntilEpochSec: Double? = null,
    val alwaysPushFailures: Boolean = true,
    val collapseRepeatAlerts: Boolean = true,
    val excludeNoise: Boolean = true,
    val runs24h: Int = 0,
    val failed24h: Int = 0,
    val cost30dUsd: Double? = null,
    val lastStatus: String? = null,
    val failureStreak: Int = 0,
    val updatedAtEpochMs: Long = 0L,
) {
    companion object {
        const val MODE_IMMEDIATE: String = "immediate"
        const val MODE_DIGEST: String = "digest"
        const val MODE_FAILURES: String = "failures"
        const val MODE_INBOX_ONLY: String = "inbox_only"
        const val MODE_QUIET: String = "quiet"
    }
}

/**
 * Room per-machine quiet hours or digest schedule definition.
 */
@Entity(
    tableName = "inbox_schedules",
    primaryKeys = ["machineId", "scheduleId"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
    ],
)
data class InboxScheduleEntity(
    val machineId: String,
    val scheduleId: Int,
    val kind: String,
    val label: String = "",
    val enabled: Boolean = true,
    val startMinute: Int = 0,
    val endMinute: Int? = null,
    val weekdayMask: Int = 127,
    val timezone: String = "UTC",
    val slotMinute: Int? = null,
) {
    companion object {
        const val KIND_QUIET_HOURS: String = "quiet_hours"
        const val KIND_DIGEST: String = "digest"
    }
}

/**
 * Room per-machine notification gate decision log entry.
 */
@Entity(
    tableName = "inbox_notification_events",
    primaryKeys = ["machineId", "eventId"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId", "createdAtEpochSec"]),
        Index(value = ["machineId", "itemId"]),
    ],
)
data class InboxNotificationEventEntity(
    val machineId: String,
    val eventId: Long,
    val itemId: Long? = null,
    val profileName: String? = null,
    val jobId: String? = null,
    val jobLabel: String = "",
    val title: String = "",
    val channel: String = "",
    val decision: String,
    val reason: String = "",
    val createdAtEpochSec: Double = 0.0,
) {
    companion object {
        const val DECISION_PUSHED: String = "pushed"
        const val DECISION_HELD_DIGEST: String = "held_digest"
        const val DECISION_HELD_QUIET: String = "held_quiet"
        const val DECISION_MUTED_JOB: String = "muted_job"
        const val DECISION_MUTED_GLOBAL: String = "muted_global"
        const val DECISION_SUPPRESSED_NOISE: String = "suppressed_noise"
        const val DECISION_DEDUP_STREAK: String = "dedup_streak"
        const val DECISION_RATE_LIMITED: String = "rate_limited"
    }
}

/**
 * Room per-machine crash-durable offline mutation outbox entry.
 */
@Entity(
    tableName = "inbox_pending_mutations",
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId", "createdAtEpochMs"]),
    ],
)
data class InboxPendingMutationEntity(
    @PrimaryKey(autoGenerate = true)
    val mutationId: Long = 0L,
    val machineId: String,
    val remoteItemId: Long? = null,
    val kind: String,
    val payloadJson: String,
    val createdAtEpochMs: Long,
    val attemptCount: Int = 0,
    val lastError: String? = null,
) {
    companion object {
        const val KIND_ITEM_STATE: String = "item_state"
        const val KIND_BULK_READ: String = "bulk_read"
        const val KIND_BULK_ACTION: String = "bulk_action"
        const val KIND_JOB_RULE: String = "job_rule"
        const val KIND_MUTE_ALL: String = "mute_all"
    }
}

/**
 * Room per-machine cross-transport notification delivery deduplication record.
 */
@Entity(
    tableName = "inbox_seen_deliveries",
    primaryKeys = ["machineId", "dedupKey"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
        Index(value = ["seenAtEpochMs"]),
    ],
)
data class InboxSeenDeliveryEntity(
    val machineId: String,
    val dedupKey: String,
    val seenAtEpochMs: Long,
)
