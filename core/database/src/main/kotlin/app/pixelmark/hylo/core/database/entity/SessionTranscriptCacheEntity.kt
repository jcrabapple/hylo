package app.pixelmark.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import kotlinx.serialization.builtins.ListSerializer

/**
 * Room v6 cached latest transcript page for offline reading and stale-while-revalidate hydration.
 * Stores only wire [StoredTranscriptRow] metadata/text records; contains zero secrets or raw binary attachments.
 */
@Entity(
    tableName = "session_transcript_cache",
    primaryKeys = ["machineId", "profileName", "sessionId"],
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
        Index(value = ["machineId", "lastAccessedAtEpochMs"]),
    ],
)
data class SessionTranscriptCacheEntity(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val rowsJson: String,
    val nextCursor: String? = null,
    val sessionTitle: String? = null,
    val modelLabel: String? = null,
    val cachedAtEpochMs: Long,
    val lastAccessedAtEpochMs: Long,
) {
    fun decodeRows(): List<StoredTranscriptRow> {
        if (rowsJson.isBlank()) return emptyList()
        return runCatching {
            HyloJson.decodeFromString(ROWS_SERIALIZER, rowsJson)
        }.getOrDefault(emptyList())
    }

    companion object {
        const val DEFAULT_MAX_CACHED_SESSIONS_PER_MACHINE: Int = 30

        private val ROWS_SERIALIZER = ListSerializer(StoredTranscriptRow.serializer())

        fun encodeRows(rows: List<StoredTranscriptRow>): String =
            HyloJson.encodeToString(ROWS_SERIALIZER, rows)

        fun fromRows(
            machineId: String,
            profileName: String,
            sessionId: String,
            rows: List<StoredTranscriptRow>,
            nextCursor: String? = null,
            sessionTitle: String? = null,
            modelLabel: String? = null,
            cachedAtEpochMs: Long = System.currentTimeMillis(),
            lastAccessedAtEpochMs: Long = cachedAtEpochMs,
        ): SessionTranscriptCacheEntity = SessionTranscriptCacheEntity(
            machineId = machineId,
            profileName = profileName,
            sessionId = sessionId,
            rowsJson = encodeRows(rows),
            nextCursor = nextCursor?.takeIf { it.isNotBlank() },
            sessionTitle = sessionTitle?.takeIf { it.isNotBlank() },
            modelLabel = modelLabel?.takeIf { it.isNotBlank() },
            cachedAtEpochMs = cachedAtEpochMs,
            lastAccessedAtEpochMs = lastAccessedAtEpochMs,
        )
    }
}
