package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Response from `GET /api/sessions/search`.
 */
@Serializable
data class SessionSearchResponse(
    val results: List<SessionSearchHit> = emptyList(),
)

/**
 * Single hit returned by `GET /api/sessions/search` (ID match, FTS5 content snippet, or title match).
 */
@Serializable
data class SessionSearchHit(
    val id: String = "",
    @SerialName("session_id") val sessionId: String = "",
    val profile: String = "default",
    @SerialName("is_default_profile") val isDefaultProfile: Boolean = true,
    val title: String? = null,
    val snippet: String? = null,
    val preview: String? = null,
    val role: String? = null,
    val source: String? = null,
    val model: String? = null,
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("ended_at") val endedAt: Double? = null,
    @SerialName("last_active") val lastActive: Double? = null,
    @SerialName("session_started") val sessionStarted: Double? = null,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("message_count") val messageCount: Int = 0,
    @SerialName("tool_call_count") val toolCallCount: Int = 0,
    @SerialName("input_tokens") val inputTokens: Long = 0L,
    @SerialName("output_tokens") val outputTokens: Long = 0L,
    @SerialName("parent_session_id") val parentSessionId: String? = null,
    val archived: Boolean = false,
) {
    fun effectiveSessionId(): String = sessionId.ifBlank { id }
}

/**
 * Request body for `POST /api/sessions/bulk-delete` (max 500 IDs enforced server-side).
 */
@Serializable
data class BulkDeleteSessionsRequest(
    val ids: List<String>,
    val profile: String? = null,
)

/**
 * Response from `POST /api/sessions/bulk-delete`.
 */
@Serializable
data class BulkDeleteSessionsResponse(
    val ok: Boolean = false,
    val deleted: Int = 0,
    @SerialName("skipped_active") val skippedActive: List<String> = emptyList(),
)

/**
 * Response from `GET /api/sessions/empty/count`.
 */
@Serializable
data class EmptySessionsCountResponse(
    val count: Int = 0,
)

/**
 * Response from `DELETE /api/sessions/empty`.
 */
@Serializable
data class DeleteEmptySessionsResponse(
    val ok: Boolean = false,
    val deleted: Int = 0,
)

/**
 * Response from `POST /api/chat/file-upload`.
 */
@Serializable
data class ChatFileUploadResponse(
    val ok: Boolean = false,
    val path: String = "",
    val size: Long = 0L,
    @SerialName("staged_upload") val stagedUpload: JsonObject? = null,
)

/**
 * Parameters for JSON-RPC `file.attach`.
 */
@Serializable
data class FileAttachParams(
    @SerialName("session_id") val sessionId: String,
    val profile: String? = null,
    val path: String? = null,
    @SerialName("data_url") val dataUrl: String? = null,
    val name: String? = null,
    @SerialName("staged_upload") val stagedUpload: JsonObject? = null,
)

/**
 * Result of JSON-RPC `file.attach`.
 */
@Serializable
data class FileAttachResult(
    val attached: Boolean = false,
    val name: String = "",
    val path: String = "",
    @SerialName("ref_path") val refPath: String = "",
    @SerialName("ref_text") val refText: String = "",
    val uploaded: Boolean = false,
    val message: String? = null,
)

/**
 * Response from `GET /api/media` and `GET /api/media/proxy`.
 */
@Serializable
data class GatewayMediaDataUrlResponse(
    @SerialName("data_url") val dataUrl: String = "",
)

/**
 * Response from `GET /api/fs/read-data-url` (camelCase `dataUrl`, with snake_case fallback).
 */
@Serializable
data class GatewayFsDataUrlResponse(
    val dataUrl: String = "",
    @SerialName("data_url") val snakeDataUrl: String = "",
) {
    fun resolvedDataUrl(): String = dataUrl.ifBlank { snakeDataUrl }
}
