package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemListRow
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.protocol.HyloJson
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

private val FTS_TOKEN_DELIMITER_REGEX: Regex = Regex("[^\\p{L}\\p{N}]+")
private const val FTS_MAX_QUERY_TOKENS: Int = 16
private const val IN_CLAUSE_CHUNK_SIZE: Int = 500
const val INBOX_DEFAULT_LIST_LIMIT: Int = 200

internal const val INBOX_LIST_ROW_SELECT: String =
    "SELECT " +
        "inbox_items.localId, " +
        "inbox_items.machineId, " +
        "inbox_items.remoteId, " +
        "inbox_items.source, " +
        "inbox_items.lane, " +
        "inbox_items.category, " +
        "inbox_items.title, " +
        "inbox_items.summary, " +
        "inbox_items.status, " +
        "inbox_items.attention, " +
        "inbox_items.groupKey, " +
        "inbox_items.groupLabel, " +
        "inbox_items.profileName, " +
        "inbox_items.tsEpochSec, " +
        "inbox_items.read, " +
        "inbox_items.starred, " +
        "inbox_items.archived, " +
        "inbox_items.snoozedUntilEpochSec, " +
        "inbox_items.costUsd, " +
        "inbox_items.tokensIn, " +
        "inbox_items.tokensOut, " +
        "inbox_items.hasFullBody, " +
        "inbox_items.wokeAtEpochSec, " +
        "inbox_items.effectiveSortSec, " +
        "inbox_items.diffAddedN, " +
        "inbox_items.diffRemovedN " +
        "FROM inbox_items "

internal fun escapeSqlLike(raw: String): String = buildString(raw.length) {
    for (ch in raw) {
        when (ch) {
            '\\', '%', '_' -> {
                append('\\')
                append(ch)
            }
            else -> append(ch)
        }
    }
}

private fun contentTypeSqlClause(type: String): String? = when (type.trim().lowercase(Locale.ROOT)) {
    "digest", "digests" ->
        "(LOWER(TRIM(inbox_items.category)) IN ('digest', 'digests') OR " +
            "(LOWER(TRIM(inbox_items.source)) = 'delivery' AND LOWER(TRIM(inbox_items.category)) IN ('', 'delivery')))"
    "report", "reports" ->
        "LOWER(TRIM(inbox_items.category)) IN ('report', 'reports')"
    "briefing", "briefings" ->
        "LOWER(TRIM(inbox_items.category)) IN ('briefing', 'briefings')"
    "kanban" ->
        "(LOWER(TRIM(inbox_items.source)) = 'kanban' OR LOWER(TRIM(inbox_items.category)) = 'kanban')"
    "files", "file", "artifact", "artifacts" ->
        "(LOWER(TRIM(inbox_items.source)) IN ('artifact', 'artifacts', 'file', 'files') OR " +
            "LOWER(TRIM(inbox_items.category)) IN ('artifact', 'file', 'files'))"
    "routine", "cron", "scheduler" ->
        "(LOWER(TRIM(inbox_items.source)) IN ('cron', 'scheduler') OR " +
            "LOWER(TRIM(inbox_items.category)) IN ('cron', 'routine', 'scheduler'))"
    else -> null
}

/**
 * Builds a parameterized [RoomRawQuery] for Hermes Inbox list observation that projects only
 * [InboxItemListRow] columns (never `body`, `diffJson`, or `extraJson`), pushes all lane, filter,
 * content-type, profile, and FTS4 + lightweight metadata `LIKE` search predicates into SQLite,
 * and enforces a bounded `LIMIT`.
 */
internal fun buildInboxListRawQuery(
    machineId: String,
    lane: String,
    filter: String,
    profile: String?,
    typeFilter: String?,
    searchQuery: String,
    nowSec: Double,
    limit: Int,
): RoomRawQuery {
    val normalizedLane = lane.trim().lowercase(Locale.ROOT)
    val normalizedFilter = filter.trim().lowercase(Locale.ROOT)
    val normalizedType = typeFilter?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "all" }
    val normalizedProfile = profile?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }
    val trimmedQuery = searchQuery.trim()
    val safeLimit = limit.coerceAtLeast(1)

    val where = ArrayList<String>(10)
    val args = ArrayList<Any>(16)

    where += "inbox_items.machineId = ?"
    args += machineId

    val orderBy: String
    when (normalizedLane) {
        InboxItemEntity.LANE_DELIVERY -> {
            where += "inbox_items.lane = 'delivery'"
            when (normalizedFilter) {
                "starred" -> {
                    where += "inbox_items.starred = 1"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC"
                }
                "archive" -> {
                    where += "inbox_items.archived = 1"
                    orderBy = "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC"
                }
                "digests" -> {
                    where += "inbox_items.archived = 0"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    where += "LOWER(TRIM(inbox_items.category)) IN ('digest', 'digests')"
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                "reports" -> {
                    where += "inbox_items.archived = 0"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    where += "LOWER(inbox_items.category) IN ('report', 'reports')"
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                "briefings" -> {
                    where += "inbox_items.archived = 0"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    where += "LOWER(inbox_items.category) IN ('briefing', 'briefings')"
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                else -> {
                    where += "inbox_items.archived = 0"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
            }
        }

        InboxItemEntity.LANE_ACTIVITY -> {
            where += "inbox_items.lane = 'activity'"
            when (normalizedFilter) {
                "attention" -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.attention = 1"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                "starred" -> {
                    where += "inbox_items.starred = 1"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC"
                }
                "archive" -> {
                    where += "inbox_items.archived = 1"
                    orderBy = "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC"
                }
                "snoozed" -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.snoozedUntilEpochSec IS NOT NULL AND inbox_items.snoozedUntilEpochSec > ?"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.snoozedUntilEpochSec ASC, inbox_items.remoteId DESC"
                }
                else -> {
                    where += "inbox_items.archived = 0"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
            }
        }

        else -> {
            when (normalizedFilter) {
                "unread" -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.lane IN ('results', 'delivery')"
                    where += "inbox_items.read = 0"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                "attention" -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.lane IN ('results', 'delivery')"
                    where += "inbox_items.attention = 1"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                "kanban", "files", "digests", "reports", "briefings" -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.lane IN ('results', 'delivery')"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    contentTypeSqlClause(normalizedFilter)?.let { where += it }
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
                "starred" -> {
                    where += "inbox_items.lane IN ('results', 'delivery')"
                    where += "inbox_items.starred = 1"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC"
                }
                "snoozed" -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.snoozedUntilEpochSec IS NOT NULL AND inbox_items.snoozedUntilEpochSec > ?"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.snoozedUntilEpochSec ASC, inbox_items.remoteId DESC"
                }
                "archive" -> {
                    where += "inbox_items.archived = 1"
                    where += "inbox_items.lane IN ('results', 'delivery')"
                    orderBy = "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC"
                }
                else -> {
                    where += "inbox_items.archived = 0"
                    where += "inbox_items.lane IN ('results', 'delivery')"
                    where += "(inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= ?)"
                    args += nowSec
                    orderBy = "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC"
                }
            }
        }
    }

    if (normalizedType != null && normalizedLane != InboxItemEntity.LANE_ACTIVITY) {
        contentTypeSqlClause(normalizedType)?.let { where += it }
    }

    if (normalizedProfile != null) {
        where += "LOWER(TRIM(inbox_items.profileName)) = ?"
        args += normalizedProfile.lowercase(Locale.ROOT)
    }

    if (trimmedQuery.isNotEmpty()) {
        val ftsQuery = buildSafeFtsQuery(trimmedQuery)
        val likePattern = "%${escapeSqlLike(trimmedQuery.lowercase(Locale.ROOT))}%"
        if (ftsQuery.isNotEmpty()) {
            where += "(" +
                "inbox_items.localId IN (SELECT rowid FROM inbox_items_fts WHERE inbox_items_fts MATCH ?) " +
                "OR LOWER(inbox_items.title) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.summary) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.groupLabel) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.profileName) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.source) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.category) LIKE ? ESCAPE '\\'" +
                ")"
            args += ftsQuery
        } else {
            where += "(" +
                "LOWER(inbox_items.title) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.summary) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.groupLabel) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.profileName) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.source) LIKE ? ESCAPE '\\' " +
                "OR LOWER(inbox_items.category) LIKE ? ESCAPE '\\'" +
                ")"
        }
        repeat(6) { args += likePattern }
    }

    val sql = buildString {
        append(INBOX_LIST_ROW_SELECT)
        append("WHERE ")
        append(where.joinToString(separator = " AND "))
        append(' ')
        append(orderBy)
        append(" LIMIT ?")
    }
    args += safeLimit.toLong()

    return RoomRawQuery(sql) { statement ->
        args.forEachIndexed { idx, value ->
            val bindIndex = idx + 1
            when (value) {
                is String -> statement.bindText(bindIndex, value)
                is Double -> statement.bindDouble(bindIndex, value)
                is Long -> statement.bindLong(bindIndex, value)
                is Int -> statement.bindLong(bindIndex, value.toLong())
                else -> statement.bindText(bindIndex, value.toString())
            }
        }
    }
}

data class InboxItemLocalIdMapping(
    val remoteId: Long,
    val localId: Long,
)

/**
 * Sanitizes free-form user search text into a safe SQLite FTS4 `MATCH` expression.
 *
 * Splits on non-alphanumeric delimiters (matching FTS4's `simple` tokenizer), strips operator
 * characters (`"`, `*`, `:`, `^`, `-`, `(`, `)`, etc.), and wraps each token as `"<token>*"` so
 * FTS4 keywords (`AND`, `OR`, `NOT`, `NEAR`) and punctuation never cause SQLite syntax errors.
 * Returns an empty string when [raw] contains no searchable tokens.
 */
fun buildSafeFtsQuery(raw: String): String {
    val tokens = FTS_TOKEN_DELIMITER_REGEX
        .split(raw.trim())
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .take(FTS_MAX_QUERY_TOKENS)
        .toList()
    if (tokens.isEmpty()) return ""
    return tokens.joinToString(separator = " ") { token -> "\"$token*\"" }
}

data class InboxUnreadCounts(
    val inboxUnread: Int = 0,
    val attentionUnread: Int = 0,
)

data class InboxProfileUnreadCount(
    val profileName: String,
    val unreadCount: Int,
)

@Dao
interface HermesInboxDao {

    // ---- Server Config ----

    @Query("SELECT * FROM inbox_servers WHERE machineId = :machineId LIMIT 1")
    fun observeServer(machineId: String): Flow<InboxServerEntity?>

    @Query("SELECT * FROM inbox_servers WHERE machineId = :machineId LIMIT 1")
    suspend fun getServer(machineId: String): InboxServerEntity?

    @Query("SELECT * FROM inbox_servers ORDER BY machineId ASC")
    suspend fun listServers(): List<InboxServerEntity>

    @Upsert
    suspend fun upsertServer(server: InboxServerEntity)

    @Query("DELETE FROM inbox_servers WHERE machineId = :machineId")
    suspend fun deleteServer(machineId: String)

    @Query(
        "UPDATE inbox_servers " +
            "SET lastSyncRev = :lastSyncRev, " +
            "rulesVersion = :rulesVersion, " +
            "lastSyncedAtEpochMs = :lastSyncedAtEpochMs, " +
            "lastSyncError = :lastSyncError " +
            "WHERE machineId = :machineId",
    )
    suspend fun updateSyncCursor(
        machineId: String,
        lastSyncRev: Long,
        rulesVersion: Int,
        lastSyncedAtEpochMs: Long,
        lastSyncError: String? = null,
    )

    @Query(
        "UPDATE inbox_servers " +
            "SET muteAllUntilEpochSec = :muteAllUntilEpochSec, " +
            "dndHard = :dndHard, " +
            "quietBreakthrough = :quietBreakthrough, " +
            "heldQuietCount = :heldQuietCount, " +
            "heldDigestCount = :heldDigestCount, " +
            "nextDigestAtEpochSec = :nextDigestAtEpochSec " +
            "WHERE machineId = :machineId",
    )
    suspend fun updateNotifySummary(
        machineId: String,
        muteAllUntilEpochSec: Double?,
        dndHard: Boolean,
        quietBreakthrough: String,
        heldQuietCount: Int,
        heldDigestCount: Int,
        nextDigestAtEpochSec: Double?,
    )

    @Query(
        "UPDATE inbox_servers " +
            "SET autoArchiveDays = :autoArchiveDays " +
            "WHERE machineId = :machineId",
    )
    suspend fun updateAutoArchiveDays(
        machineId: String,
        autoArchiveDays: Int?,
    )

    @Query(
        "UPDATE inbox_servers " +
            "SET supportsBulkSnooze = :supportsBulkSnooze " +
            "WHERE machineId = :machineId",
    )
    suspend fun updateSupportsBulkSnooze(
        machineId: String,
        supportsBulkSnooze: Boolean?,
    )

    // ---- Items ----

    @RawQuery(observedEntities = [InboxItemEntity::class])
    fun observeFilteredListRows(query: RoomRawQuery): Flow<List<InboxItemListRow>>

    fun observeFilteredItems(
        machineId: String,
        lane: String,
        filter: String,
        profile: String? = null,
        typeFilter: String? = null,
        searchQuery: String = "",
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>> {
        val query = buildInboxListRawQuery(
            machineId = machineId,
            lane = lane,
            filter = filter,
            profile = profile,
            typeFilter = typeFilter,
            searchQuery = searchQuery,
            nowSec = nowSec,
            limit = limit,
        )
        return observeFilteredListRows(query)
    }

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.lane IN ('results', 'delivery') " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeUnifiedInboxItems(
        machineId: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.lane = :lane " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeItemsByLane(
        machineId: String,
        lane: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.lane = 'delivery' " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeDigests(
        machineId: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.lane IN ('results', 'delivery') AND inbox_items.attention = 1 " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeAttentionItems(
        machineId: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.lane = :lane AND inbox_items.attention = 1 " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeAttentionItemsByLane(
        machineId: String,
        lane: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.starred = 1 " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeStarredItems(
        machineId: String,
        nowSec: Double = Double.MAX_VALUE,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.lane IN ('results', 'delivery') " +
            "AND inbox_items.starred = 1 " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeStarredExplicitItems(
        machineId: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.lane = :lane " +
            "AND inbox_items.starred = 1 " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeStarredItemsByLane(
        machineId: String,
        lane: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.snoozedUntilEpochSec IS NOT NULL AND inbox_items.snoozedUntilEpochSec > :nowSec " +
            "ORDER BY inbox_items.snoozedUntilEpochSec ASC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeSnoozedItems(
        machineId: String,
        nowSec: Double,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        "SELECT MIN(snoozedUntilEpochSec) FROM inbox_items " +
            "WHERE machineId = :machineId AND archived = 0 " +
            "AND snoozedUntilEpochSec IS NOT NULL AND snoozedUntilEpochSec > :nowSec",
    )
    fun observeNextSnoozeExpiry(
        machineId: String,
        nowSec: Double,
    ): Flow<Double?>

    @Query(
        "SELECT DISTINCT TRIM(profileName) FROM inbox_items " +
            "WHERE machineId = :machineId AND TRIM(profileName) != '' " +
            "ORDER BY TRIM(profileName) COLLATE NOCASE ASC",
    )
    fun observeDistinctProfiles(machineId: String): Flow<List<String>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 1 " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeArchivedItems(
        machineId: String,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 1 " +
            "AND inbox_items.lane IN ('results', 'delivery') " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeArchivedExplicitItems(
        machineId: String,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 1 " +
            "AND inbox_items.lane = :lane " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeArchivedItemsByLane(
        machineId: String,
        lane: String,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>>

    @Query(
        "SELECT TRIM(profileName) AS profileName, COUNT(*) AS unreadCount " +
            "FROM inbox_items " +
            "WHERE machineId = :machineId AND lane IN ('results', 'delivery') " +
            "AND archived = 0 AND read = 0 AND TRIM(profileName) != '' " +
            "AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= :nowSec) " +
            "GROUP BY TRIM(profileName) COLLATE NOCASE " +
            "ORDER BY TRIM(profileName) COLLATE NOCASE ASC",
    )
    fun observeUnreadCountsByProfile(
        machineId: String,
        nowSec: Double,
    ): Flow<List<InboxProfileUnreadCount>>

    @Query(
        INBOX_LIST_ROW_SELECT +
            "WHERE inbox_items.machineId = :machineId AND inbox_items.archived = 0 " +
            "AND inbox_items.lane IN ('results', 'delivery') AND inbox_items.read = 0 " +
            "AND (inbox_items.snoozedUntilEpochSec IS NULL OR inbox_items.snoozedUntilEpochSec <= :nowSec) " +
            "ORDER BY inbox_items.attention DESC, inbox_items.effectiveSortSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    fun observeUnreadExplicitItems(
        machineId: String,
        nowSec: Double,
        limit: Int = 20,
    ): Flow<List<InboxItemListRow>>

    @Query(
        "SELECT " +
            "COALESCE(COUNT(*), 0) AS inboxUnread, " +
            "COALESCE(SUM(CASE WHEN attention = 1 THEN 1 ELSE 0 END), 0) AS attentionUnread " +
            "FROM inbox_items " +
            "WHERE machineId = :machineId AND lane IN ('results', 'delivery') " +
            "AND archived = 0 AND read = 0 " +
            "AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= :nowSec)",
    )
    fun observeUnreadCounts(
        machineId: String,
        nowSec: Double,
    ): Flow<InboxUnreadCounts>

    @Query(
        "SELECT COUNT(*) FROM inbox_items " +
            "WHERE machineId = :machineId AND lane IN ('results', 'delivery') " +
            "AND archived = 0 AND read = 0 " +
            "AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= :nowSec)",
    )
    fun observeUnreadInboxCount(
        machineId: String,
        nowSec: Double,
    ): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM inbox_items " +
            "WHERE machineId = :machineId AND lane = 'delivery' " +
            "AND archived = 0 AND read = 0 " +
            "AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= :nowSec)",
    )
    fun observeUnreadDigestsCount(
        machineId: String,
        nowSec: Double,
    ): Flow<Int>

    @Query(
        "SELECT inbox_items.* FROM inbox_items " +
            "JOIN inbox_items_fts ON inbox_items.localId = inbox_items_fts.rowid " +
            "WHERE inbox_items.machineId = :machineId AND inbox_items_fts MATCH :ftsQuery " +
            "ORDER BY inbox_items.tsEpochSec DESC, inbox_items.remoteId DESC " +
            "LIMIT :limit",
    )
    suspend fun searchItemsFtsRaw(
        machineId: String,
        ftsQuery: String,
        limit: Int = 100,
    ): List<InboxItemEntity>

    /**
     * Executes an FTS4 search using a pre-formatted [ftsQuery] (for example from [buildSafeFtsQuery]),
     * safely short-circuiting to an empty list when [ftsQuery] is blank.
     */
    suspend fun searchItemsFts(
        machineId: String,
        ftsQuery: String,
        limit: Int = 100,
    ): List<InboxItemEntity> {
        val trimmed = ftsQuery.trim()
        if (trimmed.isEmpty()) return emptyList()
        return searchItemsFtsRaw(machineId, trimmed, limit)
    }

    /**
     * Convenience wrapper that sanitizes free-form [rawQuery] via [buildSafeFtsQuery] before searching.
     */
    suspend fun searchItems(
        machineId: String,
        rawQuery: String,
        limit: Int = 100,
    ): List<InboxItemEntity> {
        val safeQuery = buildSafeFtsQuery(rawQuery)
        if (safeQuery.isEmpty()) return emptyList()
        return searchItemsFtsRaw(machineId, safeQuery, limit)
    }

    @Query(
        "SELECT * FROM inbox_items " +
            "WHERE machineId = :machineId AND remoteId = :remoteId " +
            "LIMIT 1",
    )
    suspend fun getItemByRemoteId(
        machineId: String,
        remoteId: Long,
    ): InboxItemEntity?

    @Query(
        "SELECT * FROM inbox_items " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun getItemsByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    ): List<InboxItemEntity>

    suspend fun getItemsByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ): List<InboxItemEntity> {
        if (remoteIds.isEmpty()) return emptyList()
        val distinctIds = remoteIds.distinct()
        if (distinctIds.size <= IN_CLAUSE_CHUNK_SIZE) {
            return getItemsByRemoteIdsChunk(machineId, distinctIds)
        }
        val results = ArrayList<InboxItemEntity>(distinctIds.size)
        for (chunk in distinctIds.chunked(IN_CLAUSE_CHUNK_SIZE)) {
            results.addAll(getItemsByRemoteIdsChunk(machineId, chunk))
        }
        return results
    }

    @Query(
        "SELECT * FROM inbox_items " +
            "WHERE machineId = :machineId AND remoteId = :remoteId " +
            "LIMIT 1",
    )
    fun observeItemByRemoteId(
        machineId: String,
        remoteId: Long,
    ): Flow<InboxItemEntity?>

    @Query(
        "SELECT remoteId, localId FROM inbox_items " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun findLocalIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    ): List<InboxItemLocalIdMapping>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItemsInternal(items: List<InboxItemEntity>): List<Long>

    @Update
    suspend fun updateItemsInternal(items: List<InboxItemEntity>)

    /**
     * Upserts items keyed by `(machineId, remoteId)` while preserving each existing row's `localId`
     * so Room's FTS4 `BEFORE/AFTER UPDATE` triggers keep `inbox_items_fts` synchronized cleanly
     * without leaving orphaned FTS docids.
     */
    @Transaction
    suspend fun upsertItems(items: List<InboxItemEntity>) {
        if (items.isEmpty()) return

        // Group by machineId and deduplicate by remoteId (last-write-wins) so batch INSERT
        // with OnConflictStrategy.ABORT matches sequential upsert semantics.
        val itemsByMachine = LinkedHashMap<String, LinkedHashMap<Long, InboxItemEntity>>()
        for (item in items) {
            val machineItems = itemsByMachine.getOrPut(item.machineId) { LinkedHashMap() }
            machineItems[item.remoteId] = item
        }

        val toUpdate = ArrayList<InboxItemEntity>()
        val toInsert = ArrayList<InboxItemEntity>()

        for ((machineId, byRemoteId) in itemsByMachine) {
            val remoteIds = byRemoteId.keys.toList()
            val existingLocalIds = HashMap<Long, Long>(remoteIds.size)
            for (chunk in remoteIds.chunked(IN_CLAUSE_CHUNK_SIZE)) {
                for (mapping in findLocalIdsChunk(machineId, chunk)) {
                    existingLocalIds[mapping.remoteId] = mapping.localId
                }
            }

            for (item in byRemoteId.values) {
                val normalized = item.withNormalizedEffectiveSortSec()
                val existingLocalId = existingLocalIds[normalized.remoteId]
                if (existingLocalId != null) {
                    toUpdate.add(normalized.copy(localId = existingLocalId))
                } else {
                    toInsert.add(normalized.copy(localId = 0L))
                }
            }
        }

        if (toUpdate.isNotEmpty()) {
            updateItemsInternal(toUpdate)
        }
        if (toInsert.isNotEmpty()) {
            insertItemsInternal(toInsert)
        }
    }

    suspend fun upsertItem(item: InboxItemEntity) {
        upsertItems(listOf(item))
    }

    @Query("DELETE FROM inbox_items WHERE machineId = :machineId AND remoteId IN (:remoteIds)")
    suspend fun deleteItemsByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    )

    @Transaction
    suspend fun deleteItemsByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            deleteItemsByRemoteIdsChunk(machineId, chunk)
        }
    }

    @Query(
        "UPDATE inbox_items " +
            "SET read = :read, starred = :starred, archived = :archived, " +
            "snoozedUntilEpochSec = :snoozedUntilEpochSec " +
            "WHERE machineId = :machineId AND remoteId = :remoteId",
    )
    suspend fun updateItemLocalState(
        machineId: String,
        remoteId: Long,
        read: Boolean,
        starred: Boolean,
        archived: Boolean,
        snoozedUntilEpochSec: Double?,
    )

    @Query(
        "UPDATE inbox_items " +
            "SET read = :read, starred = :starred, archived = :archived, " +
            "snoozedUntilEpochSec = :snoozedUntilEpochSec, " +
            "wokeAtEpochSec = :wokeAtEpochSec, " +
            "effectiveSortSec = MAX(tsEpochSec, COALESCE(:wokeAtEpochSec, 0.0)), " +
            "autoArchiveExempt = :autoArchiveExempt " +
            "WHERE machineId = :machineId AND remoteId = :remoteId",
    )
    suspend fun updateItemLocalStateFull(
        machineId: String,
        remoteId: Long,
        read: Boolean,
        starred: Boolean,
        archived: Boolean,
        snoozedUntilEpochSec: Double?,
        wokeAtEpochSec: Double?,
        autoArchiveExempt: Boolean,
    )

    @Query(
        "UPDATE inbox_items " +
            "SET read = 1, wokeAtEpochSec = NULL, effectiveSortSec = MAX(tsEpochSec, 0.0) " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun markItemsReadByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    )

    suspend fun markItemsReadByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            markItemsReadByRemoteIdsChunk(machineId, chunk)
        }
    }

    @Query(
        "UPDATE inbox_items " +
            "SET read = 0 " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun markItemsUnreadByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    )

    suspend fun markItemsUnreadByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            markItemsUnreadByRemoteIdsChunk(machineId, chunk)
        }
    }

    @Query(
        "UPDATE inbox_items " +
            "SET archived = 1, snoozedUntilEpochSec = NULL, wokeAtEpochSec = NULL, " +
            "effectiveSortSec = MAX(tsEpochSec, 0.0) " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun markItemsArchivedByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    )

    suspend fun markItemsArchivedByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            markItemsArchivedByRemoteIdsChunk(machineId, chunk)
        }
    }

    @Query(
        "UPDATE inbox_items " +
            "SET archived = 0, autoArchiveExempt = 1 " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun markItemsUnarchivedByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    )

    suspend fun markItemsUnarchivedByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            markItemsUnarchivedByRemoteIdsChunk(machineId, chunk)
        }
    }

    @Query(
        "UPDATE inbox_items " +
            "SET snoozedUntilEpochSec = :snoozedUntilEpochSec, wokeAtEpochSec = NULL, " +
            "effectiveSortSec = MAX(tsEpochSec, 0.0) " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun markItemsSnoozedByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
        snoozedUntilEpochSec: Double,
    )

    suspend fun markItemsSnoozedByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
        snoozedUntilEpochSec: Double,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            markItemsSnoozedByRemoteIdsChunk(machineId, chunk, snoozedUntilEpochSec)
        }
    }

    @Query(
        "UPDATE inbox_items " +
            "SET snoozedUntilEpochSec = NULL, autoArchiveExempt = 1 " +
            "WHERE machineId = :machineId AND remoteId IN (:remoteIds)",
    )
    suspend fun markItemsUnsnoozedByRemoteIdsChunk(
        machineId: String,
        remoteIds: List<Long>,
    )

    suspend fun markItemsUnsnoozedByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ) {
        if (remoteIds.isEmpty()) return
        remoteIds.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            markItemsUnsnoozedByRemoteIdsChunk(machineId, chunk)
        }
    }

    @Query(
        "SELECT * FROM inbox_pending_mutations " +
            "WHERE machineId = :machineId " +
            "ORDER BY createdAtEpochMs ASC, mutationId ASC",
    )
    suspend fun getAllPendingMutationsForMachine(
        machineId: String,
    ): List<InboxPendingMutationEntity>

    /**
     * Collects every remote item ID referenced by pending mutations for [machineId], including
     * explicit `ids` arrays embedded inside `KIND_BULK_READ` and `KIND_BULK_ACTION` payloads.
     */
    suspend fun collectAllPendingItemIds(machineId: String): Set<Long> {
        val pending = getAllPendingMutationsForMachine(machineId)
        if (pending.isEmpty()) return emptySet()
        val ids = HashSet<Long>(pending.size)
        for (mutation in pending) {
            mutation.remoteItemId?.let(ids::add)
            if (mutation.kind == InboxPendingMutationEntity.KIND_BULK_READ ||
                mutation.kind == InboxPendingMutationEntity.KIND_BULK_ACTION
            ) {
                runCatching {
                    val obj = HyloJson.parseToJsonElement(mutation.payloadJson) as? JsonObject
                    val arr = obj?.get("ids") as? JsonArray
                    arr?.forEach { elem ->
                        (elem as? JsonPrimitive)?.longOrNull?.let(ids::add)
                    }
                }
            }
        }
        return ids
    }

    @Transaction
    suspend fun applyItemStateAndEnqueueMutation(
        machineId: String,
        remoteId: Long,
        mutation: InboxPendingMutationEntity,
        transformLocal: (InboxItemEntity) -> InboxItemEntity,
    ): Long {
        val existing = getItemByRemoteId(machineId, remoteId)
        if (existing != null) {
            val updated = transformLocal(existing)
            updateItemLocalStateFull(
                machineId = machineId,
                remoteId = remoteId,
                read = updated.read,
                starred = updated.starred,
                archived = updated.archived,
                snoozedUntilEpochSec = updated.snoozedUntilEpochSec,
                wokeAtEpochSec = updated.wokeAtEpochSec,
                autoArchiveExempt = updated.autoArchiveExempt,
            )
        }
        return enqueueMutation(mutation)
    }

    @Transaction
    suspend fun applyBulkActionAndEnqueueMutation(
        machineId: String,
        action: String,
        remoteIds: List<Long>,
        snoozedUntilEpochSec: Double?,
        mutation: InboxPendingMutationEntity,
    ): Long {
        when (action) {
            "read", "mark_read" -> markItemsReadByRemoteIds(machineId, remoteIds)
            "unread", "mark_unread" -> markItemsUnreadByRemoteIds(machineId, remoteIds)
            "archive" -> markItemsArchivedByRemoteIds(machineId, remoteIds)
            "unarchive" -> markItemsUnarchivedByRemoteIds(machineId, remoteIds)
            "snooze" -> if (snoozedUntilEpochSec != null && snoozedUntilEpochSec.isFinite() && snoozedUntilEpochSec > 0.0) {
                markItemsSnoozedByRemoteIds(machineId, remoteIds, snoozedUntilEpochSec)
            }
            "unsnooze" -> markItemsUnsnoozedByRemoteIds(machineId, remoteIds)
        }
        return enqueueMutation(mutation)
    }

    @Transaction
    suspend fun mergeSyncedItemsPage(
        machineId: String,
        remoteIds: List<Long>,
        protectedIds: Set<Long> = emptySet(),
        transform: (pendingIds: Set<Long>, existingByRemoteId: Map<Long, InboxItemEntity>) -> List<InboxItemEntity>,
    ) {
        if (remoteIds.isEmpty()) return
        val dbPendingIds = collectAllPendingItemIds(machineId)
        val pendingIds = if (protectedIds.isEmpty()) {
            dbPendingIds
        } else {
            HashSet<Long>(dbPendingIds.size + protectedIds.size).apply {
                addAll(dbPendingIds)
                addAll(protectedIds)
            }
        }
        val existingByRemoteId = getItemsByRemoteIds(machineId, remoteIds).associateBy { it.remoteId }
        val mapped = transform(pendingIds, existingByRemoteId)
        if (mapped.isNotEmpty()) {
            upsertItems(mapped)
        }
    }

    @Transaction
    suspend fun mergeFetchedItemDetail(
        machineId: String,
        remoteId: Long,
        transform: (hasPendingMutation: Boolean, existing: InboxItemEntity?) -> InboxItemEntity,
    ): InboxItemEntity {
        val pendingIds = collectAllPendingItemIds(machineId)
        val existing = getItemByRemoteId(machineId, remoteId)
        val entity = transform(remoteId in pendingIds, existing)
        upsertItem(entity)
        return getItemByRemoteId(machineId, remoteId) ?: entity
    }

    @Query(
        "SELECT remoteId FROM inbox_items " +
            "WHERE machineId = :machineId AND lane = :lane AND archived = 0 AND read = 0 " +
            "AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= :nowSec)",
    )
    suspend fun getUnreadRemoteIdsInLane(
        machineId: String,
        lane: String,
        nowSec: Double,
    ): List<Long>

    @Query("DELETE FROM inbox_items WHERE machineId = :machineId")
    suspend fun deleteAllItemsForMachine(machineId: String)

    @Query("DELETE FROM inbox_seen_deliveries WHERE machineId = :machineId")
    suspend fun deleteSeenDeliveriesForMachine(machineId: String)

    @Query(
        "SELECT remoteItemId FROM inbox_pending_mutations " +
            "WHERE machineId = :machineId AND remoteItemId IS NOT NULL",
    )
    suspend fun getPendingItemMutationRemoteIds(machineId: String): List<Long>

    @Query(
        "UPDATE inbox_items " +
            "SET read = 1 " +
            "WHERE machineId = :machineId AND lane = :lane AND archived = 0 AND read = 0 " +
            "AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= :nowSec)",
    )
    suspend fun markAllReadInLane(
        machineId: String,
        lane: String,
        nowSec: Double = Double.MAX_VALUE,
    )

    // ---- Job Rules ----

    @Query(
        "SELECT * FROM inbox_job_rules " +
            "WHERE machineId = :machineId " +
            "ORDER BY jobName COLLATE NOCASE ASC, profileName ASC, jobId ASC",
    )
    fun observeJobRules(machineId: String): Flow<List<InboxJobRuleEntity>>

    @Query(
        "SELECT * FROM inbox_job_rules " +
            "WHERE machineId = :machineId AND profileName = :profileName AND jobId = :jobId " +
            "LIMIT 1",
    )
    fun observeJobRule(
        machineId: String,
        profileName: String,
        jobId: String,
    ): Flow<InboxJobRuleEntity?>

    @Query(
        "SELECT * FROM inbox_job_rules " +
            "WHERE machineId = :machineId AND profileName = :profileName AND jobId = :jobId " +
            "LIMIT 1",
    )
    suspend fun getJobRule(
        machineId: String,
        profileName: String,
        jobId: String,
    ): InboxJobRuleEntity?

    @Upsert
    suspend fun upsertJobRule(rule: InboxJobRuleEntity)

    @Upsert
    suspend fun upsertJobRules(rules: List<InboxJobRuleEntity>)

    @Query("DELETE FROM inbox_job_rules WHERE machineId = :machineId")
    suspend fun deleteJobRulesForMachine(machineId: String)

    @Transaction
    suspend fun replaceJobRules(
        machineId: String,
        rules: List<InboxJobRuleEntity>,
    ) {
        deleteJobRulesForMachine(machineId)
        if (rules.isNotEmpty()) {
            upsertJobRules(rules)
        }
    }

    // ---- Schedules ----

    @Query(
        "SELECT * FROM inbox_schedules " +
            "WHERE machineId = :machineId " +
            "ORDER BY kind ASC, startMinute ASC, scheduleId ASC",
    )
    fun observeSchedules(machineId: String): Flow<List<InboxScheduleEntity>>

    @Upsert
    suspend fun upsertSchedules(schedules: List<InboxScheduleEntity>)

    @Query("DELETE FROM inbox_schedules WHERE machineId = :machineId")
    suspend fun deleteSchedulesForMachine(machineId: String)

    @Transaction
    suspend fun replaceSchedules(
        machineId: String,
        schedules: List<InboxScheduleEntity>,
    ) {
        deleteSchedulesForMachine(machineId)
        if (schedules.isNotEmpty()) {
            upsertSchedules(schedules)
        }
    }

    // ---- Notification Events ----

    @Query(
        "SELECT * FROM inbox_notification_events " +
            "WHERE machineId = :machineId " +
            "ORDER BY createdAtEpochSec DESC, eventId DESC " +
            "LIMIT :limit",
    )
    fun observeNotificationEvents(
        machineId: String,
        limit: Int = 100,
    ): Flow<List<InboxNotificationEventEntity>>

    @Upsert
    suspend fun upsertNotificationEvents(events: List<InboxNotificationEventEntity>)

    @Query("DELETE FROM inbox_notification_events WHERE machineId = :machineId")
    suspend fun deleteNotificationEventsForMachine(machineId: String)

    @Transaction
    suspend fun replaceNotificationEvents(
        machineId: String,
        events: List<InboxNotificationEventEntity>,
    ) {
        deleteNotificationEventsForMachine(machineId)
        if (events.isNotEmpty()) {
            upsertNotificationEvents(events)
        }
    }

    // ---- Offline Mutation Outbox ----

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun enqueueMutation(mutation: InboxPendingMutationEntity): Long

    @Query(
        "SELECT * FROM inbox_pending_mutations " +
            "WHERE machineId = :machineId " +
            "ORDER BY createdAtEpochMs ASC, mutationId ASC " +
            "LIMIT :limit",
    )
    suspend fun getPendingMutations(
        machineId: String,
        limit: Int = 100,
    ): List<InboxPendingMutationEntity>

    @Query("SELECT COUNT(*) FROM inbox_pending_mutations WHERE machineId = :machineId")
    fun observePendingMutationCount(machineId: String): Flow<Int>

    @Query(
        "SELECT EXISTS(" +
            "SELECT 1 FROM inbox_pending_mutations " +
            "WHERE machineId = :machineId AND kind = :kind" +
            ")",
    )
    suspend fun hasPendingMutationOfKind(
        machineId: String,
        kind: String,
    ): Boolean

    @Query("DELETE FROM inbox_pending_mutations WHERE mutationId = :mutationId")
    suspend fun deleteMutation(mutationId: Long)

    @Query("DELETE FROM inbox_pending_mutations WHERE machineId = :machineId")
    suspend fun deletePendingMutationsForMachine(machineId: String)

    @Query(
        "UPDATE inbox_pending_mutations " +
            "SET attemptCount = attemptCount + 1, lastError = :lastError " +
            "WHERE mutationId = :mutationId",
    )
    suspend fun markMutationAttempt(
        mutationId: Long,
        lastError: String?,
    )

    // ---- Cross-Transport Delivery Deduplication ----

    /**
     * Inserts [entity] if `(machineId, dedupKey)` has not been recorded yet.
     * Returns the inserted SQLite rowId (> 0) when new, or `-1L` when already seen.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markDeliverySeenIfNew(entity: InboxSeenDeliveryEntity): Long

    @Query("DELETE FROM inbox_seen_deliveries WHERE seenAtEpochMs < :olderThanMs")
    suspend fun pruneOldSeenDeliveries(olderThanMs: Long)

    companion object {
        fun buildSafeFtsQuery(raw: String): String =
            app.pixelmark.hylo.core.database.dao.buildSafeFtsQuery(raw)
    }
}
