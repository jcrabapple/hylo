package app.pixelmark.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class PendingSubmissionStatus {
    PENDING,
    ADMITTED,
    FAILED_NON_ADMITTED,
}

/**
 * Room v2 crash-durable prompt outbox entry (`W2-D5`).
 *
 * Idempotent Retry Invariant: [submissionId] (client-generated UUID) is minted once before
 * sending `prompt.submit` and reused verbatim across network drops / reconnect retries so the
 * Hermes session authority deduplicates rather than double-submitting.
 */
@Entity(
    tableName = "pending_submissions",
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
        Index(value = ["machineId", "profileName", "sessionId"]),
    ],
)
data class PendingSubmissionEntity(
    @PrimaryKey
    val submissionId: String,
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val text: String,
    val attachmentPathsJson: String = "[]",
    val queued: Boolean = false,
    val status: PendingSubmissionStatus = PendingSubmissionStatus.PENDING,
    val admissionId: String? = null,
    val createdAtEpochMs: Long,
)
