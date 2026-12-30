package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus

@Dao
interface PendingSubmissionDao {

    @Query(
        "SELECT * FROM pending_submissions " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "ORDER BY createdAtEpochMs ASC",
    )
    fun observeForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): Flow<List<PendingSubmissionEntity>>

    @Query(
        "SELECT * FROM pending_submissions " +
            "WHERE machineId = :machineId AND profileName = :profileName " +
            "AND (sessionId = :primarySessionId OR sessionId = :secondarySessionId) " +
            "ORDER BY createdAtEpochMs ASC",
    )
    fun observeForSessionIds(
        machineId: String,
        profileName: String,
        primarySessionId: String,
        secondarySessionId: String,
    ): Flow<List<PendingSubmissionEntity>>

    @Query(
        "SELECT * FROM pending_submissions " +
            "WHERE machineId = :machineId AND status = :status " +
            "ORDER BY createdAtEpochMs ASC",
    )
    suspend fun listPendingForMachine(
        machineId: String,
        status: PendingSubmissionStatus = PendingSubmissionStatus.PENDING,
    ): List<PendingSubmissionEntity>

    @Query(
        "SELECT * FROM pending_submissions " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "ORDER BY createdAtEpochMs ASC",
    )
    suspend fun listForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): List<PendingSubmissionEntity>

    @Query("SELECT * FROM pending_submissions WHERE submissionId = :submissionId LIMIT 1")
    suspend fun getById(submissionId: String): PendingSubmissionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: PendingSubmissionEntity): Long

    @Upsert
    suspend fun upsert(entity: PendingSubmissionEntity)

    /**
     * Enqueues an outbox submission idempotently (`W2-D5`).
     *
     * If [entity]'s `submissionId` is already persisted (e.g. a retry flight or an already-admitted
     * submission), returns the authoritative stored row without resetting `status` or `createdAtEpochMs`.
     */
    @Transaction
    suspend fun enqueueIdempotent(entity: PendingSubmissionEntity): PendingSubmissionEntity {
        val insertedRowId = insertIgnore(entity)
        if (insertedRowId != -1L) {
            return entity
        }
        return getById(entity.submissionId) ?: entity
    }

    @Query(
        "UPDATE pending_submissions " +
            "SET status = :status, admissionId = :admissionId " +
            "WHERE submissionId = :submissionId",
    )
    suspend fun markAdmitted(
        submissionId: String,
        admissionId: String?,
        status: PendingSubmissionStatus = PendingSubmissionStatus.ADMITTED,
    )

    @Query(
        "UPDATE pending_submissions " +
            "SET status = :status " +
            "WHERE submissionId = :submissionId",
    )
    suspend fun markFailedNonAdmitted(
        submissionId: String,
        status: PendingSubmissionStatus = PendingSubmissionStatus.FAILED_NON_ADMITTED,
    )

    @Query("DELETE FROM pending_submissions WHERE submissionId = :submissionId")
    suspend fun deleteById(submissionId: String)

    @Query(
        "DELETE FROM pending_submissions " +
            "WHERE machineId = :machineId AND sessionId = :sessionId AND admissionId = :admissionId",
    )
    suspend fun deleteByAdmissionId(
        machineId: String,
        sessionId: String,
        admissionId: String,
    )

    @Query(
        "SELECT * FROM pending_submissions " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "AND status = :status " +
            "ORDER BY createdAtEpochMs ASC",
    )
    suspend fun listByStatusForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
        status: PendingSubmissionStatus,
    ): List<PendingSubmissionEntity>

    @Query(
        "DELETE FROM pending_submissions " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "AND status = :status",
    )
    suspend fun deleteByStatusForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
        status: PendingSubmissionStatus,
    )

    @Query(
        "DELETE FROM pending_submissions " +
            "WHERE machineId = :machineId AND profileName = :profileName AND sessionId = :sessionId " +
            "AND status IN ('ADMITTED', 'FAILED_NON_ADMITTED')",
    )
    suspend fun clearSettledForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    )

    @Query("DELETE FROM pending_submissions WHERE machineId = :machineId")
    suspend fun deleteAllForMachine(machineId: String)
}
