package app.pixelmark.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import kotlin.math.roundToLong

/**
 * Room v2 cached session summary row for the Chats hub live + stored roster (`W2-D3`, `W2-D5`).
 * Contains zero tokens, secrets, or credentials.
 */
@Entity(
    tableName = "session_summaries",
    primaryKeys = ["machineId", "profileName", "sessionId"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChatFolderEntity::class,
            parentColumns = ["folderId"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
        Index(value = ["machineId", "profileName", "isArchived"]),
        Index(value = ["folderId"]),
    ],
)
data class SessionSummaryEntity(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val title: String,
    val preview: String,
    val lastReply: String,
    val model: String,
    val source: String? = null,
    val gitBranch: String? = null,
    val cwd: String? = null,
    val messageCount: Int = 0,
    val isRunning: Boolean = false,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val lastActiveAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long,
    val workspace: String? = null,
    val lastReadAtEpochMs: Long = 0L,
    val folderId: String? = null,
    val projectId: String? = null,
    val projectName: String? = null,
) {
    companion object {
        fun fromCanonicalListRow(
            machineId: String,
            profileName: String,
            row: CanonicalSessionListRow,
            isArchived: Boolean = false,
            updatedAtEpochMs: Long = System.currentTimeMillis(),
        ): SessionSummaryEntity {
            val resolvedSessionId = row.effectiveSessionId
            val activeSeconds = row.lastActiveAt ?: row.startedAt
            val lastActiveMs = activeSeconds?.let { (it * 1_000.0).roundToLong() } ?: updatedAtEpochMs
            return SessionSummaryEntity(
                machineId = machineId,
                profileName = profileName,
                sessionId = resolvedSessionId,
                title = row.title,
                preview = row.preview.orEmpty(),
                lastReply = row.lastReply.orEmpty(),
                model = row.model.orEmpty(),
                source = row.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() },
                gitBranch = row.gitBranch?.takeIf { it.isNotBlank() },
                cwd = row.cwd?.takeIf { it.isNotBlank() },
                messageCount = row.messageCount,
                isRunning = row.running,
                isPinned = row.pinned == true,
                isArchived = isArchived,
                lastActiveAtEpochMs = lastActiveMs,
                updatedAtEpochMs = updatedAtEpochMs,
                workspace = row.workspace?.takeIf { it.isNotBlank() },
                lastReadAtEpochMs = lastActiveMs,
            )
        }
    }
}
