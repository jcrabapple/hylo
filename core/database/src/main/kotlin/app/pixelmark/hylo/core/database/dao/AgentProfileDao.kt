package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.protocol.ProfileDescriptor

@Dao
interface AgentProfileDao {

    @Query(
        "SELECT * FROM agent_profiles WHERE machineId = :machineId " +
            "ORDER BY CASE WHEN profileName = 'default' THEN 0 ELSE 1 END, profileName ASC",
    )
    fun observeProfilesForMachine(machineId: String): Flow<List<AgentProfileEntity>>

    @Query("SELECT * FROM agent_profiles WHERE machineId = :machineId AND profileName = :profileName LIMIT 1")
    fun observeProfile(machineId: String, profileName: String): Flow<AgentProfileEntity?>

    @Query(
        "SELECT * FROM agent_profiles WHERE machineId = :machineId " +
            "ORDER BY CASE WHEN profileName = 'default' THEN 0 ELSE 1 END, profileName ASC",
    )
    suspend fun getProfilesForMachine(machineId: String): List<AgentProfileEntity>

    @Query("SELECT * FROM agent_profiles WHERE machineId = :machineId AND profileName = :profileName LIMIT 1")
    suspend fun getProfile(machineId: String, profileName: String): AgentProfileEntity?

    @Upsert
    suspend fun upsert(profile: AgentProfileEntity)

    @Upsert
    suspend fun upsertAll(profiles: List<AgentProfileEntity>)

    @Query(
        "UPDATE agent_profiles " +
            "SET seedColorArgb = :seedColorArgb, shapeId = :shapeId, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName",
    )
    suspend fun updateAppearance(
        machineId: String,
        profileName: String,
        seedColorArgb: Int,
        shapeId: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE agent_profiles " +
            "SET canonicalSessionId = :sessionId, canonicalSessionTitle = :title, " +
            "canonicalSessionLastActiveMs = :lastActiveMs, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName",
    )
    suspend fun updateCanonicalSession(
        machineId: String,
        profileName: String,
        sessionId: String?,
        title: String?,
        lastActiveMs: Long? = null,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE agent_profiles " +
            "SET pinnedBoardId = :pinnedBoardId, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName",
    )
    suspend fun updatePinnedBoard(
        machineId: String,
        profileName: String,
        pinnedBoardId: String?,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE agent_profiles " +
            "SET isPinned = :isPinned, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName",
    )
    suspend fun setPinned(
        machineId: String,
        profileName: String,
        isPinned: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE agent_profiles " +
            "SET isHidden = :isHidden, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE machineId = :machineId AND profileName = :profileName",
    )
    suspend fun setHidden(
        machineId: String,
        profileName: String,
        isHidden: Boolean,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM agent_profiles WHERE machineId = :machineId")
    suspend fun deleteAllForMachine(machineId: String)

    @Query("DELETE FROM agent_profiles WHERE machineId = :machineId AND profileName NOT IN (:keepProfileNames)")
    suspend fun deleteProfilesNotIn(machineId: String, keepProfileNames: List<String>)

    /**
     * Atomically replaces cached profiles for [machineId] from a host roster refresh while preserving
     * any existing per-profile `seedColorArgb`, `shapeId`, and `pinnedBoardId` customizations (`Task 8`,
     * Teammate Mode Phase 1). Also preserves cached canonical session pointers if a partial refresh
     * omitted `include_sessions = true`.
     *
     * Guards against an empty remote list so transient host startup or misconfiguration never wipes
     * cached user-customized agent identities.
     */
    @Transaction
    suspend fun replaceForMachine(
        machineId: String,
        incoming: List<AgentProfileEntity>,
    ) {
        if (incoming.isEmpty()) {
            return
        }
        val existingByName = getProfilesForMachine(machineId).associateBy { it.profileName }
        val merged = incoming.map { fresh ->
            val previous = existingByName[fresh.profileName]
            if (previous != null) {
                fresh.copy(
                    machineId = machineId,
                    seedColorArgb = previous.seedColorArgb,
                    shapeId = previous.shapeId,
                    pinnedBoardId = fresh.pinnedBoardId ?: previous.pinnedBoardId,
                    canonicalSessionId = fresh.canonicalSessionId ?: previous.canonicalSessionId,
                    canonicalSessionTitle = fresh.canonicalSessionTitle ?: previous.canonicalSessionTitle,
                    canonicalSessionLastActiveMs = fresh.canonicalSessionLastActiveMs
                        ?: previous.canonicalSessionLastActiveMs,
                    botTitle = fresh.botTitle ?: previous.botTitle,
                    isPinned = previous.isPinned,
                    isHidden = previous.isHidden,
                )
            } else {
                fresh.copy(machineId = machineId)
            }
        }
        deleteProfilesNotIn(machineId, merged.map { it.profileName })
        upsertAll(merged)
    }

    @Transaction
    suspend fun syncDescriptorsForMachine(
        machineId: String,
        descriptors: List<ProfileDescriptor>,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    ) {
        val entities = descriptors.map { descriptor ->
            AgentProfileEntity.fromProtocolDescriptor(
                machineId = machineId,
                descriptor = descriptor,
                updatedAtEpochMs = updatedAtEpochMs,
            )
        }
        replaceForMachine(machineId = machineId, incoming = entities)
    }
}
