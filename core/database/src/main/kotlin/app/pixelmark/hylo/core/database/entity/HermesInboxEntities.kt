package app.pixelmark.hylo.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Ignore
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
 * Shared read-only view of lightweight Hermes Inbox list-row fields implemented by both
 * [InboxItemListRow] (the Room list projection) and [InboxItemEntity] (full item detail row).
 */
sealed interface InboxListItem {
    val localId: Long
    val machineId: String
    val remoteId: Long
    val source: String
    val lane: String
    val category: String
    val title: String
    val summary: String
    val status: String
    val attention: Boolean
    val groupKey: String
    val groupLabel: String
    val profileName: String
    val tsEpochSec: Double
    val read: Boolean
    val starred: Boolean
    val archived: Boolean
    val snoozedUntilEpochSec: Double?
    val costUsd: Double?
    val tokensIn: Long?
    val tokensOut: Long?
    val hasFullBody: Boolean
    val wokeAtEpochSec: Double?
    val effectiveSortSec: Double
    val diffAddedN: Int?
    val diffRemovedN: Int?
}

/**
 * Lightweight Room projection for Hermes Inbox list rows.
 *
 * Intentionally omits `body`, `diffJson`, and `extraJson` so list observation queries avoid
 * transferring large Markdown/HTML bodies and JSON blobs into list memory, while still projecting
 * `diffAddedN` and `diffRemovedN` for the compact card diff pill.
 */
data class InboxItemListRow(
    override val localId: Long = 0L,
    override val machineId: String,
    override val remoteId: Long,
    override val source: String,
    override val lane: String = InboxItemEntity.LANE_RESULTS,
    override val category: String = "",
    override val title: String,
    override val summary: String = "",
    override val status: String = "info",
    override val attention: Boolean = false,
    override val groupKey: String = "",
    override val groupLabel: String = "",
    override val profileName: String = MachineEntity.DEFAULT_PROFILE_NAME,
    override val tsEpochSec: Double = 0.0,
    override val read: Boolean = false,
    override val starred: Boolean = false,
    override val archived: Boolean = false,
    override val snoozedUntilEpochSec: Double? = null,
    override val costUsd: Double? = null,
    override val tokensIn: Long? = null,
    override val tokensOut: Long? = null,
    override val hasFullBody: Boolean = false,
    override val wokeAtEpochSec: Double? = null,
    override val effectiveSortSec: Double = InboxItemEntity.computeEffectiveSortSec(tsEpochSec, wokeAtEpochSec),
    override val diffAddedN: Int? = null,
    override val diffRemovedN: Int? = null,
) : InboxListItem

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
        Index(
            value = ["machineId", "archived", "lane", "effectiveSortSec", "remoteId"],
            orders = [
                Index.Order.ASC,
                Index.Order.ASC,
                Index.Order.ASC,
                Index.Order.DESC,
                Index.Order.DESC,
            ],
        ),
        Index(
            value = ["machineId", "archived", "effectiveSortSec", "remoteId"],
            orders = [
                Index.Order.ASC,
                Index.Order.ASC,
                Index.Order.DESC,
                Index.Order.DESC,
            ],
        ),
        Index(
            value = ["machineId", "archived", "snoozedUntilEpochSec", "remoteId"],
            orders = [
                Index.Order.ASC,
                Index.Order.ASC,
                Index.Order.ASC,
                Index.Order.DESC,
            ],
        ),
    ],
)
data class InboxItemEntity(
    @PrimaryKey(autoGenerate = true)
    override val localId: Long = 0L,
    override val machineId: String,
    override val remoteId: Long,
    override val source: String,
    val sourceRef: String = "",
    override val lane: String = LANE_RESULTS,
    override val category: String = "",
    override val title: String,
    override val summary: String = "",
    val body: String? = null,
    val bodyContentType: String = BODY_TYPE_MARKDOWN,
    override val status: String = "info",
    override val attention: Boolean = false,
    val noise: Boolean = false,
    override val groupKey: String = "",
    override val groupLabel: String = "",
    override val profileName: String = MachineEntity.DEFAULT_PROFILE_NAME,
    override val tsEpochSec: Double = 0.0,
    override val read: Boolean = false,
    override val starred: Boolean = false,
    override val archived: Boolean = false,
    override val snoozedUntilEpochSec: Double? = null,
    val model: String? = null,
    override val costUsd: Double? = null,
    override val tokensIn: Long? = null,
    override val tokensOut: Long? = null,
    val diffJson: String? = null,
    val extraJson: String = "{}",
    val rev: Long = 0L,
    val touchAtEpochSec: Double = 0.0,
    override val hasFullBody: Boolean = false,
    override val wokeAtEpochSec: Double? = null,
    val readAtEpochSec: Double? = null,
    val autoArchiveExempt: Boolean = false,
    override val effectiveSortSec: Double = computeEffectiveSortSec(tsEpochSec, wokeAtEpochSec),
    override val diffAddedN: Int? = extractDiffCountFromJson(diffJson, DIFF_FIELD_ADDED_N),
    override val diffRemovedN: Int? = extractDiffCountFromJson(diffJson, DIFF_FIELD_REMOVED_N),
) : InboxListItem {
    fun withNormalizedEffectiveSortSec(): InboxItemEntity {
        val computedSort = computeEffectiveSortSec(tsEpochSec, wokeAtEpochSec)
        val computedAdded = diffAddedN ?: extractDiffCountFromJson(diffJson, DIFF_FIELD_ADDED_N)
        val computedRemoved = diffRemovedN ?: extractDiffCountFromJson(diffJson, DIFF_FIELD_REMOVED_N)
        return if (effectiveSortSec == computedSort && diffAddedN == computedAdded && diffRemovedN == computedRemoved) {
            this
        } else {
            copy(
                effectiveSortSec = computedSort,
                diffAddedN = computedAdded,
                diffRemovedN = computedRemoved,
            )
        }
    }

    companion object {
        const val LANE_RESULTS: String = "results"
        const val LANE_ACTIVITY: String = "activity"
        const val LANE_DELIVERY: String = "delivery"

        const val BODY_TYPE_MARKDOWN: String = "markdown"
        const val BODY_TYPE_HTML: String = "html"
        const val BODY_TYPE_PLAIN: String = "plain"

        const val DIFF_FIELD_ADDED_N: String = "added_n"
        const val DIFF_FIELD_REMOVED_N: String = "removed_n"

        private val DIFF_ADDED_REGEX = Regex(""""added_n"\s*:\s*(-?\d+)""")
        private val DIFF_REMOVED_REGEX = Regex(""""removed_n"\s*:\s*(-?\d+)""")

        fun computeEffectiveSortSec(
            tsEpochSec: Double,
            wokeAtEpochSec: Double?,
        ): Double = maxOf(tsEpochSec, wokeAtEpochSec ?: 0.0)

        fun extractDiffCountFromJson(diffJson: String?, fieldName: String): Int? {
            if (diffJson.isNullOrBlank()) return null
            val regex = when (fieldName) {
                DIFF_FIELD_ADDED_N -> DIFF_ADDED_REGEX
                DIFF_FIELD_REMOVED_N -> DIFF_REMOVED_REGEX
                else -> return null
            }
            return regex.find(diffJson)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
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
