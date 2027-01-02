package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity

data class SessionTranscriptCacheKey(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
)

@Dao
interface SessionTranscriptCacheDao {

    @Query(
        "SELECT * FROM session_transcript_cache " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "LIMIT 1",
    )
    suspend fun get(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): SessionTranscriptCacheEntity?

    @Query(
        "UPDATE session_transcript_cache " +
            "SET lastAccessedAtEpochMs = :accessedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun touchLastAccessed(
        machineId: String,
        profileName: String,
        sessionId: String,
        accessedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Transaction
    suspend fun getAndTouch(
        machineId: String,
        profileName: String,
        sessionId: String,
        accessedAtEpochMs: Long = System.currentTimeMillis(),
    ): SessionTranscriptCacheEntity? {
        val existing = get(machineId, profileName, sessionId) ?: return null
        touchLastAccessed(machineId, profileName, sessionId, accessedAtEpochMs)
        return existing.copy(lastAccessedAtEpochMs = accessedAtEpochMs)
    }

    @Upsert
    suspend fun upsert(entry: SessionTranscriptCacheEntity)

    @Query(
        "SELECT machineId, profileName, sessionId FROM session_transcript_cache " +
            "WHERE machineId = :machineId " +
            "ORDER BY lastAccessedAtEpochMs DESC, cachedAtEpochMs DESC, sessionId ASC",
    )
    suspend fun listKeysForMachineByAccessDesc(machineId: String): List<SessionTranscriptCacheKey>

    @Query("SELECT COUNT(*) FROM session_transcript_cache WHERE machineId = :machineId")
    suspend fun countForMachine(machineId: String): Int

    @Query(
        "SELECT * FROM session_transcript_cache " +
            "WHERE machineId = :machineId " +
            "ORDER BY lastAccessedAtEpochMs DESC, cachedAtEpochMs DESC, sessionId ASC",
    )
    suspend fun listForMachine(machineId: String): List<SessionTranscriptCacheEntity>

    @Query(
        "SELECT * FROM session_transcript_cache " +
            "WHERE machineId = :machineId " +
            "AND (:profileName IS NULL OR profileName = :profileName) " +
            "AND rowsJson LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "ORDER BY lastAccessedAtEpochMs DESC, cachedAtEpochMs DESC, sessionId ASC",
    )
    suspend fun searchByEscapedQuery(
        machineId: String,
        escapedQuery: String,
        profileName: String? = null,
    ): List<SessionTranscriptCacheEntity>

    suspend fun searchForMachine(
        machineId: String,
        query: String,
        profileName: String? = null,
    ): List<SessionTranscriptCacheEntity> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return searchByEscapedQuery(
            machineId = machineId,
            escapedQuery = escapeSqlLikeQuery(trimmed),
            profileName = profileName,
        )
    }

    @Query(
        "DELETE FROM session_transcript_cache " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun deleteSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    )

    @Query("DELETE FROM session_transcript_cache WHERE machineId = :machineId")
    suspend fun deleteAllForMachine(machineId: String)

    @Transaction
    suspend fun upsertAndEvict(
        entry: SessionTranscriptCacheEntity,
        maxEntriesPerMachine: Int = SessionTranscriptCacheEntity.DEFAULT_MAX_CACHED_SESSIONS_PER_MACHINE,
    ) {
        upsert(entry)
        if (maxEntriesPerMachine <= 0) return
        val orderedKeys = listKeysForMachineByAccessDesc(entry.machineId)
        if (orderedKeys.size > maxEntriesPerMachine) {
            for (evicted in orderedKeys.drop(maxEntriesPerMachine)) {
                deleteSession(
                    machineId = evicted.machineId,
                    profileName = evicted.profileName,
                    sessionId = evicted.sessionId,
                )
            }
        }
    }
}
