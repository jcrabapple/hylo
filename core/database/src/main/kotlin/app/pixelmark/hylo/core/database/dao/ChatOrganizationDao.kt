package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.SessionTagCrossRefEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatOrganizationDao {

    // ── Folders ──────────────────────────────────────────────────────────────────────────────

    @Query(
        "SELECT * FROM chat_folders " +
            "WHERE machineId = :machineId " +
            "ORDER BY sortOrder ASC, name COLLATE NOCASE ASC",
    )
    fun observeFoldersForMachine(machineId: String): Flow<List<ChatFolderEntity>>

    @Query(
        "SELECT * FROM chat_folders " +
            "WHERE machineId = :machineId " +
            "ORDER BY sortOrder ASC, name COLLATE NOCASE ASC",
    )
    suspend fun listFoldersForMachine(machineId: String): List<ChatFolderEntity>

    @Query("SELECT * FROM chat_folders WHERE folderId = :folderId LIMIT 1")
    suspend fun getFolder(folderId: String): ChatFolderEntity?

    @Upsert
    suspend fun upsertFolder(folder: ChatFolderEntity)

    @Upsert
    suspend fun upsertFolders(folders: List<ChatFolderEntity>)

    @Query(
        "UPDATE chat_folders " +
            "SET name = :name, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE folderId = :folderId",
    )
    suspend fun renameFolder(
        folderId: String,
        name: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE chat_folders " +
            "SET parentFolderId = :parentFolderId, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE folderId = :folderId",
    )
    suspend fun updateFolderParent(
        folderId: String,
        parentFolderId: String?,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE chat_folders " +
            "SET sortOrder = :sortOrder, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE folderId = :folderId",
    )
    suspend fun updateFolderSortOrder(
        folderId: String,
        sortOrder: Int,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE session_summaries SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderFromSessions(folderId: String)

    @Query("UPDATE chat_folders SET parentFolderId = NULL WHERE parentFolderId = :folderId")
    suspend fun clearParentFromChildFolders(folderId: String)

    @Query("DELETE FROM chat_folders WHERE folderId = :folderId")
    suspend fun deleteFolderRow(folderId: String)

    @Transaction
    suspend fun deleteFolder(folderId: String) {
        clearFolderFromSessions(folderId)
        clearParentFromChildFolders(folderId)
        deleteFolderRow(folderId)
    }

    @Transaction
    suspend fun reorderFolders(
        orderedFolderIds: List<String>,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    ) {
        orderedFolderIds.forEachIndexed { index, folderId ->
            updateFolderSortOrder(
                folderId = folderId,
                sortOrder = index,
                updatedAtEpochMs = updatedAtEpochMs,
            )
        }
    }

    // ── Tags ─────────────────────────────────────────────────────────────────────────────────

    @Query(
        "SELECT * FROM chat_tags " +
            "WHERE machineId = :machineId " +
            "ORDER BY name COLLATE NOCASE ASC",
    )
    fun observeTagsForMachine(machineId: String): Flow<List<ChatTagEntity>>

    @Query(
        "SELECT * FROM chat_tags " +
            "WHERE machineId = :machineId " +
            "ORDER BY name COLLATE NOCASE ASC",
    )
    suspend fun listTagsForMachine(machineId: String): List<ChatTagEntity>

    @Query("SELECT * FROM chat_tags WHERE tagId = :tagId LIMIT 1")
    suspend fun getTag(tagId: String): ChatTagEntity?

    @Upsert
    suspend fun upsertTag(tag: ChatTagEntity)

    @Query(
        "UPDATE chat_tags " +
            "SET name = :name, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE tagId = :tagId",
    )
    suspend fun renameTag(
        tagId: String,
        name: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM chat_tags WHERE tagId = :tagId")
    suspend fun deleteTag(tagId: String)

    // ── Session-Tag Links ────────────────────────────────────────────────────────────────────

    @Query("SELECT * FROM session_tag_cross_ref WHERE machineId = :machineId")
    fun observeTagLinksForMachine(machineId: String): Flow<List<SessionTagCrossRefEntity>>

    @Query(
        "SELECT tagId FROM session_tag_cross_ref " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId",
    )
    suspend fun listTagIdsForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attachTag(ref: SessionTagCrossRefEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attachTags(refs: List<SessionTagCrossRefEntity>)

    @Query(
        "DELETE FROM session_tag_cross_ref " +
            "WHERE machineId = :machineId AND profileName = :profileName " +
            "AND sessionId = :sessionId AND tagId = :tagId",
    )
    suspend fun detachTag(
        machineId: String,
        profileName: String,
        sessionId: String,
        tagId: String,
    )

    @Query(
        "DELETE FROM session_tag_cross_ref " +
            "WHERE machineId = :machineId AND profileName = :profileName " +
            "AND sessionId IN (:sessionIds) AND tagId = :tagId",
    )
    suspend fun detachTagFromSessions(
        machineId: String,
        profileName: String,
        sessionIds: List<String>,
        tagId: String,
    )

    @Query("DELETE FROM session_tag_cross_ref WHERE machineId = :machineId")
    suspend fun deleteAllTagLinksForMachine(machineId: String)

    @Query("DELETE FROM chat_tags WHERE machineId = :machineId")
    suspend fun deleteAllTagsForMachine(machineId: String)

    @Query("DELETE FROM chat_folders WHERE machineId = :machineId")
    suspend fun deleteAllFoldersForMachine(machineId: String)

    @Transaction
    suspend fun deleteAllForMachine(machineId: String) {
        deleteAllTagLinksForMachine(machineId)
        deleteAllTagsForMachine(machineId)
        deleteAllFoldersForMachine(machineId)
    }
}
