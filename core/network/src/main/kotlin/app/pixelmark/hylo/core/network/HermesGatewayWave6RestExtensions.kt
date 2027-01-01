package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.BulkDeleteSessionsRequest
import app.pixelmark.hylo.core.protocol.BulkDeleteSessionsResponse
import app.pixelmark.hylo.core.protocol.ChatFileUploadResponse
import app.pixelmark.hylo.core.protocol.DeleteEmptySessionsResponse
import app.pixelmark.hylo.core.protocol.EmptySessionsCountResponse
import app.pixelmark.hylo.core.protocol.GatewayFsDataUrlResponse
import app.pixelmark.hylo.core.protocol.GatewayMediaDataUrlResponse
import app.pixelmark.hylo.core.protocol.SessionSearchResponse

private const val MAX_BULK_DELETE_IDS = 500

suspend fun HermesGatewayRestClient.searchSessions(
    machine: MachineEntity,
    query: String,
    limit: Int = 20,
    profile: String? = null,
): SessionSearchResponse {
    if (query.isBlank()) {
        return SessionSearchResponse()
    }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(
            pathSegments = listOf("api", "sessions", "search"),
            queryParams = listOf(
                "q" to query.trim(),
                "limit" to limit.coerceIn(1, 100).toString(),
                "profile" to profile?.takeIf { it.isNotBlank() },
            ),
            requiredQueryKeys = setOf("q"),
        ),
        method = "GET",
        bodyFactory = { null },
        serializer = SessionSearchResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.bulkDeleteSessions(
    machine: MachineEntity,
    ids: List<String>,
    profile: String? = null,
): BulkDeleteSessionsResponse {
    val cleanIds = ids.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
    if (cleanIds.isEmpty()) {
        return BulkDeleteSessionsResponse(ok = true, deleted = 0)
    }
    if (cleanIds.size > MAX_BULK_DELETE_IDS) {
        throw GatewayNetworkException(
            GatewayNetworkError.HttpStatus(
                statusCode = 400,
                detail = "ids must contain at most $MAX_BULK_DELETE_IDS entries",
            ),
        )
    }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "sessions", "bulk-delete")),
        method = "POST",
        bodyFactory = {
            encodeJsonBody(
                BulkDeleteSessionsRequest.serializer(),
                BulkDeleteSessionsRequest(
                    ids = cleanIds,
                    profile = profile?.takeIf { it.isNotBlank() },
                ),
            )
        },
        serializer = BulkDeleteSessionsResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.countEmptySessions(
    machine: MachineEntity,
    profile: String? = null,
): EmptySessionsCountResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "sessions", "empty", "count"),
        queryParams = listOf("profile" to profile?.takeIf { it.isNotBlank() }),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = EmptySessionsCountResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteEmptySessions(
    machine: MachineEntity,
    profile: String? = null,
): DeleteEmptySessionsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "sessions", "empty"),
        queryParams = listOf("profile" to profile?.takeIf { it.isNotBlank() }),
    ),
    method = "DELETE",
    bodyFactory = { null },
    serializer = DeleteEmptySessionsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.uploadChatFile(
    machine: MachineEntity,
    fileName: String,
    bytes: ByteArray,
    mimeType: String = "application/octet-stream",
    profile: String? = null,
): ChatFileUploadResponse {
    if (bytes.size.toLong() > HermesGatewayRestClient.MAX_CHAT_FILE_UPLOAD_BYTES) {
        val capMib = HermesGatewayRestClient.MAX_CHAT_FILE_UPLOAD_BYTES / (1024L * 1024L)
        throw GatewayNetworkException(
            GatewayNetworkError.HttpStatus(
                statusCode = 413,
                detail = "File is too large; cap is $capMib MiB",
            ),
        )
    }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(
            pathSegments = listOf("api", "chat", "file-upload"),
            queryParams = listOf("profile" to profile?.takeIf { it.isNotBlank() }),
        ),
        method = "POST",
        bodyFactory = {
            buildSingleFileMultipartBody(
                fileName = fileName,
                bytes = bytes,
                mimeType = mimeType,
            )
        },
        serializer = ChatFileUploadResponse.serializer(),
        writeTimeoutSeconds = 120L,
    )
}

suspend fun HermesGatewayRestClient.downloadGatewayFsFile(
    machine: MachineEntity,
    remotePath: String,
    profile: String? = null,
    sessionId: String? = null,
): GatewayBinaryResponse = executeAuthenticatedBytes(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "fs", "download"),
        queryParams = listOf(
            "path" to remotePath,
            "profile" to profile?.takeIf { it.isNotBlank() },
            "session_id" to sessionId?.takeIf { it.isNotBlank() },
        ),
    ),
    method = "GET",
    maxResponseBytes = HermesGatewayRestClient.MAX_GATEWAY_FILE_DOWNLOAD_BYTES,
)

suspend fun HermesGatewayRestClient.downloadGatewayManagedFile(
    machine: MachineEntity,
    remotePath: String,
): GatewayBinaryResponse = executeAuthenticatedBytes(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "files", "download"),
        queryParams = listOf("path" to remotePath),
    ),
    method = "GET",
    maxResponseBytes = HermesGatewayRestClient.MAX_GATEWAY_FILE_DOWNLOAD_BYTES,
)

suspend fun HermesGatewayRestClient.getGatewayFsDataUrl(
    machine: MachineEntity,
    remotePath: String,
    profile: String? = null,
    sessionId: String? = null,
): GatewayFsDataUrlResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "fs", "read-data-url"),
        queryParams = listOf(
            "path" to remotePath,
            "profile" to profile?.takeIf { it.isNotBlank() },
            "session_id" to sessionId?.takeIf { it.isNotBlank() },
        ),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = GatewayFsDataUrlResponse.serializer(),
    maxResponseBytes = HermesGatewayRestClient.MAX_MEDIA_JSON_RESPONSE_BYTES,
)

suspend fun HermesGatewayRestClient.getGatewayMediaDataUrl(
    machine: MachineEntity,
    remotePath: String,
): GatewayMediaDataUrlResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "media"),
        queryParams = listOf("path" to remotePath),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = GatewayMediaDataUrlResponse.serializer(),
    maxResponseBytes = HermesGatewayRestClient.MAX_MEDIA_JSON_RESPONSE_BYTES,
)

suspend fun HermesGatewayRestClient.getGatewayMediaProxyDataUrl(
    machine: MachineEntity,
    remoteUrl: String,
): GatewayMediaDataUrlResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "media", "proxy"),
        queryParams = listOf("url" to remoteUrl),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = GatewayMediaDataUrlResponse.serializer(),
    maxResponseBytes = HermesGatewayRestClient.MAX_MEDIA_JSON_RESPONSE_BYTES,
)
