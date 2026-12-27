package app.pixelmark.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Local Room v8 custom chat folder scoped to a machine, supporting optional one-level parent nesting.
 * Deleting a machine cascades to its folders; deleting a parent folder un-nests its children via
 * [ForeignKey.SET_NULL] and clears session assignments without deleting any sessions.
 */
@Entity(
    tableName = "chat_folders",
    primaryKeys = ["folderId"],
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
            childColumns = ["parentFolderId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
        Index(value = ["parentFolderId"]),
        Index(value = ["machineId", "sortOrder"]),
    ],
)
data class ChatFolderEntity(
    val folderId: String,
    val machineId: String,
    val name: String,
    val parentFolderId: String? = null,
    val sortOrder: Int = 0,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/**
 * Local Room v8 reusable tag scoped to a machine for cross-cutting session organization.
 */
@Entity(
    tableName = "chat_tags",
    primaryKeys = ["tagId"],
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
        Index(value = ["machineId", "name"]),
    ],
)
data class ChatTagEntity(
    val tagId: String,
    val machineId: String,
    val name: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/**
 * Many-to-many join table linking local [ChatTagEntity] rows to cached [SessionSummaryEntity] rows.
 */
@Entity(
    tableName = "session_tag_cross_ref",
    primaryKeys = ["machineId", "profileName", "sessionId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = SessionSummaryEntity::class,
            parentColumns = ["machineId", "profileName", "sessionId"],
            childColumns = ["machineId", "profileName", "sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChatTagEntity::class,
            parentColumns = ["tagId"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId", "profileName", "sessionId"]),
        Index(value = ["tagId"]),
        Index(value = ["machineId"]),
    ],
)
data class SessionTagCrossRefEntity(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val tagId: String,
)
