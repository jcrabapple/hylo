package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity

@Dao
interface SessionSummaryDao {

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND isArchived = 0 " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun observeActiveRoster(
        machineId: String,
        profileName: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND isArchived = 0 " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun observeActiveRosterAllProfiles(
        machineId: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND isArchived = 1 " +
            "ORDER BY lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun observeArchivedRoster(
        machineId: String,
        profileName: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND isArchived = 1 " +
            "ORDER BY lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun observeArchivedRosterAllProfiles(
        machineId: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun observeRosterIncludingArchived(
        machineId: String,
        profileName: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun observeRosterIncludingArchivedAllProfiles(
        machineId: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND isArchived = 0 " +
            "AND (title LIKE '%' || :query || '%' OR preview LIKE '%' || :query || '%' " +
            "OR lastReply LIKE '%' || :query || '%' OR sessionId LIKE '%' || :query || '%') " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun searchActiveRoster(
        machineId: String,
        profileName: String,
        query: String,
    ): Flow<List<SessionSummaryEntity>>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId " +
            "AND (:profileName IS NULL OR profileName = :profileName) " +
            "AND (" +
            "title LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR preview LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR lastReply LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR COALESCE(gitBranch, '') LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR COALESCE(cwd, '') LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR COALESCE(projectName, '') LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR profileName LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "OR sessionId LIKE '%' || :escapedQuery || '%' ESCAPE '\\'" +
            ") " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    fun searchRosterIncludingArchivedRaw(
        machineId: String,
        profileName: String?,
        escapedQuery: String,
    ): Flow<List<SessionSummaryEntity>>

    fun searchRosterIncludingArchived(
        machineId: String,
        profileName: String?,
        query: String,
    ): Flow<List<SessionSummaryEntity>> = searchRosterIncludingArchivedRaw(
        machineId = machineId,
        profileName = profileName,
        escapedQuery = escapeSqlLikeQuery(query.trim()),
    )

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName " +
            "AND (:includeArchived = 1 OR isArchived = 0) " +
            "ORDER BY isPinned DESC, isRunning DESC, lastActiveAtEpochMs DESC, sessionId ASC",
    )
    suspend fun listForProfile(
        machineId: String,
        profileName: String,
        includeArchived: Boolean = false,
    ): List<SessionSummaryEntity>

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "LIMIT 1",
    )
    suspend fun getSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): SessionSummaryEntity?

    @Query(
        "SELECT * FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "LIMIT 1",
    )
    fun observeSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): Flow<SessionSummaryEntity?>

    @Query(
        "UPDATE session_summaries " +
            "SET title = :title, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND sessionId = :sessionId",
    )
    suspend fun updateTitleAcrossProfiles(
        machineId: String,
        sessionId: String,
        title: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Upsert
    suspend fun upsertRaw(summary: SessionSummaryEntity)

    @Upsert
    suspend fun upsertAllRaw(summaries: List<SessionSummaryEntity>)

    /**
     * Upserts a single session while preserving any existing local folder assignment and cached
     * Gateway project metadata when the incoming row omits them.
     */
    @Transaction
    suspend fun upsert(summary: SessionSummaryEntity) {
        val existing = getSession(summary.machineId, summary.profileName, summary.sessionId)
        val merged = if (existing != null) {
            summary.copy(
                folderId = summary.folderId ?: existing.folderId,
                projectId = summary.projectId ?: existing.projectId,
                projectName = summary.projectName ?: existing.projectName,
            )
        } else {
            summary
        }
        upsertRaw(merged)
    }

    /**
     * Upserts a batch of sessions while preserving existing local folder assignments and cached
     * Gateway project metadata whenever incoming rows leave those columns null.
     */
    @Transaction
    suspend fun upsertAll(summaries: List<SessionSummaryEntity>) {
        if (summaries.isEmpty()) return
        val existingByKey = HashMap<Triple<String, String, String>, SessionSummaryEntity>()
        summaries
            .groupBy { it.machineId to it.profileName }
            .forEach { (key, _) ->
                listForProfile(key.first, key.second, includeArchived = true).forEach { row ->
                    existingByKey[Triple(row.machineId, row.profileName, row.sessionId)] = row
                }
            }
        val merged = summaries.map { incoming ->
            val existing = existingByKey[Triple(incoming.machineId, incoming.profileName, incoming.sessionId)]
            if (existing != null) {
                incoming.copy(
                    folderId = incoming.folderId ?: existing.folderId,
                    projectId = incoming.projectId ?: existing.projectId,
                    projectName = incoming.projectName ?: existing.projectName,
                )
            } else {
                incoming
            }
        }
        upsertAllRaw(merged)
    }

    @Query(
        "UPDATE session_summaries " +
            "SET folderId = :folderId, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun setFolder(
        machineId: String,
        profileName: String,
        sessionId: String,
        folderId: String?,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET folderId = :folderId, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId IN (:sessionIds)",
    )
    suspend fun setFolderForSessions(
        machineId: String,
        profileName: String,
        sessionIds: List<String>,
        folderId: String?,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET projectId = :projectId, projectName = :projectName, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun updateProject(
        machineId: String,
        profileName: String,
        sessionId: String,
        projectId: String?,
        projectName: String?,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET projectId = :projectId, projectName = :projectName, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND sessionId = :sessionId",
    )
    suspend fun updateProjectAcrossProfiles(
        machineId: String,
        sessionId: String,
        projectId: String?,
        projectName: String?,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET isPinned = :isPinned, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun setPinned(
        machineId: String,
        profileName: String,
        sessionId: String,
        isPinned: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET lastReadAtEpochMs = CASE WHEN lastReadAtEpochMs < :readAtEpochMs THEN :readAtEpochMs ELSE lastReadAtEpochMs END " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun markRead(
        machineId: String,
        profileName: String,
        sessionId: String,
        readAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET isArchived = :isArchived, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun setArchived(
        machineId: String,
        profileName: String,
        sessionId: String,
        isArchived: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET isArchived = :isArchived, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId IN (:sessionIds)",
    )
    suspend fun setArchivedForSessionsChunk(
        machineId: String,
        profileName: String,
        sessionIds: List<String>,
        isArchived: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Transaction
    suspend fun setArchivedForSessions(
        machineId: String,
        profileName: String,
        sessionIds: List<String>,
        isArchived: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    ) {
        if (sessionIds.isEmpty()) return
        sessionIds.distinct().chunked(500).forEach { batch ->
            setArchivedForSessionsChunk(
                machineId = machineId,
                profileName = profileName,
                sessionIds = batch,
                isArchived = isArchived,
                updatedAtEpochMs = updatedAtEpochMs,
            )
        }
    }

    @Query(
        "UPDATE session_summaries " +
            "SET title = :title, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun updateTitle(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET model = :model, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun updateModel(
        machineId: String,
        profileName: String,
        sessionId: String,
        model: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET isRunning = :isRunning, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun setRunning(
        machineId: String,
        profileName: String,
        sessionId: String,
        isRunning: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE session_summaries " +
            "SET isRunning = :isRunning, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND sessionId = :sessionId",
    )
    suspend fun setRunningAcrossProfiles(
        machineId: String,
        sessionId: String,
        isRunning: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "DELETE FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun deleteSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    )

    @Query("DELETE FROM session_summaries WHERE machineId = :machineId AND profileName = :profileName")
    suspend fun deleteAllForProfile(
        machineId: String,
        profileName: String,
    )

    @Query("DELETE FROM session_summaries WHERE machineId = :machineId")
    suspend fun deleteAllForMachine(machineId: String)

    @Query(
        "DELETE FROM session_summaries " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId IN (:sessionIds)",
    )
    suspend fun deleteSessionsByIds(
        machineId: String,
        profileName: String,
        sessionIds: List<String>,
    )

    @Transaction
    suspend fun mergeProfileSync(
        machineId: String,
        profileName: String,
        pruneMissing: Boolean,
        maxRetainedUnpinned: Int = 500,
        protectedSessionIds: Set<String> = emptySet(),
        transform: (Map<String, SessionSummaryEntity>) -> List<SessionSummaryEntity>,
    ) {
        val existingList = listForProfile(machineId, profileName, includeArchived = true)
        val existingById = existingList.associateBy { it.sessionId }
        val mapped = transform(existingById).map { incoming ->
            val existing = existingById[incoming.sessionId]
            if (existing != null && incoming.machineId == machineId && incoming.profileName == profileName) {
                incoming.copy(
                    folderId = incoming.folderId ?: existing.folderId,
                    projectId = incoming.projectId ?: existing.projectId,
                    projectName = incoming.projectName ?: existing.projectName,
                )
            } else {
                incoming
            }
        }
        if (mapped.isNotEmpty()) {
            upsertAllRaw(mapped)
        }
        val mappedById = mapped.associateBy { it.sessionId }
        val toDelete = HashSet<String>()
        if (pruneMissing && mapped.isNotEmpty()) {
            for (row in existingList) {
                if (row.sessionId !in mappedById && !row.isPinned && !row.isRunning && row.sessionId !in protectedSessionIds) {
                    toDelete.add(row.sessionId)
                }
            }
        }
        if (maxRetainedUnpinned > 0) {
            val retainedUnpinned = ArrayList<SessionSummaryEntity>()
            for (row in existingList) {
                if (row.sessionId in toDelete) continue
                val effective = mappedById[row.sessionId] ?: row
                if (!effective.isPinned && !effective.isRunning && effective.sessionId !in protectedSessionIds) {
                    retainedUnpinned.add(effective)
                }
            }
            for (row in mapped) {
                if (row.sessionId !in existingById && !row.isPinned && !row.isRunning && row.sessionId !in protectedSessionIds) {
                    retainedUnpinned.add(row)
                }
            }
            if (retainedUnpinned.size > maxRetainedUnpinned) {
                retainedUnpinned.sortByDescending { maxOf(it.lastActiveAtEpochMs, it.updatedAtEpochMs) }
                retainedUnpinned.drop(maxRetainedUnpinned).forEach { toDelete.add(it.sessionId) }
            }
        }
        if (toDelete.isNotEmpty()) {
            toDelete.chunked(500).forEach { batch ->
                deleteSessionsByIds(machineId, profileName, batch)
            }
        }
    }
}
