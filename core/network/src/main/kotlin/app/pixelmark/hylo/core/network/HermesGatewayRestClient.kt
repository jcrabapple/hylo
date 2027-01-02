package app.pixelmark.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okio.BufferedSink
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.protocol.AuthMeResponse
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.protocol.AuthProvidersResponse
import app.pixelmark.hylo.core.protocol.GatewayStatusResponse
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.NativeTokenRequest
import app.pixelmark.hylo.core.protocol.NativeTokenResponse
import app.pixelmark.hylo.core.protocol.ProfilesListResult
import app.pixelmark.hylo.core.protocol.WsTicketResponse
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.EndpointValidationResult
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Authenticated raw binary response from gateway file-download endpoints (`/api/fs/download`,
 * `/api/files/download`).
 */
data class GatewayBinaryResponse(
    val bytes: ByteArray,
    val contentType: String?,
    val contentDisposition: String?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GatewayBinaryResponse) return false
        return contentType == other.contentType &&
            contentDisposition == other.contentDisposition &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + (contentType?.hashCode() ?: 0)
        result = 31 * result + (contentDisposition?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String =
        "GatewayBinaryResponse(byteSize=${bytes.size}, contentType=$contentType)"
}

enum class TlsFailureReason {
    CLIENT_CERT_MISSING_OR_REVOKED,
    CLIENT_CERT_REQUIRED_OR_REJECTED,
    UNTRUSTED_SERVER_CA,
    HOSTNAME_MISMATCH,
    GENERIC,
}

sealed interface GatewayNetworkError {
    val message: String

    data class EndpointRejected(
        val reason: EndpointRejectionReason,
        override val message: String,
    ) : GatewayNetworkError

    data class RedirectRefused(
        val statusCode: Int,
        val locationHeader: String?,
        override val message: String =
            "Gateway returned HTTP $statusCode redirect; refused to prevent credential leakage.",
    ) : GatewayNetworkError

    data class DnsFailure(
        val host: String,
        override val message: String,
    ) : GatewayNetworkError

    data class TlsFailure(
        override val message: String,
        val reason: TlsFailureReason = TlsFailureReason.GENERIC,
    ) : GatewayNetworkError

    data class Timeout(
        override val message: String,
    ) : GatewayNetworkError

    data class Unreachable(
        override val message: String,
    ) : GatewayNetworkError

    data class HttpStatus(
        val statusCode: Int,
        val detail: String,
        override val message: String = "Gateway returned HTTP $statusCode: $detail",
    ) : GatewayNetworkError

    data class SessionExpired(
        val detail: String,
        override val message: String = detail.ifBlank { "Session expired. Sign in again." },
    ) : GatewayNetworkError

    data class MalformedResponse(
        override val message: String,
    ) : GatewayNetworkError
}

class GatewayNetworkException(
    val error: GatewayNetworkError,
    cause: Throwable? = null,
) : IOException(error.message, cause)

data class GatewayHostProbe(
    val normalizedBaseUrl: String,
    val status: GatewayStatusResponse,
    val providers: List<AuthProviderDescriptor>,
)

/**
 * Canonical Hermes Gateway Webapp REST client (`D1`, `D7`, `D8`, `D9`, `D10`, `D11`, `W2-D7`).
 *
 * - Enforces [EndpointSecurityValidator] pre-flight before opening any HTTP connection.
 * - Disables HTTP and SSL redirects (`followRedirects(false)`, `followSslRedirects(false)`) so
 *   `Authorization: Bearer` headers never leak across redirects.
 * - Transparently coordinates singleflight `POST /auth/native/refresh` via [TokenRefreshCoordinator]
 *   on `401` responses and replays the authenticated request once on rotation.
 */
class HermesGatewayRestClient(
    okHttpClient: OkHttpClient,
    private val credentialVault: CredentialVault,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val tokenRefreshCoordinator: TokenRefreshCoordinator,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val httpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun probeStatus(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        customHeaders: Map<String, String> = emptyMap(),
    ): GatewayStatusResponse = executePublicJson(
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = "/api/status",
        method = "GET",
        body = null,
        customHeaders = customHeaders,
        serializer = GatewayStatusResponse.serializer(),
    )

    suspend fun listAuthProviders(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        customHeaders: Map<String, String> = emptyMap(),
    ): AuthProvidersResponse = executePublicJson(
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = "/api/auth/providers",
        method = "GET",
        body = null,
        customHeaders = customHeaders,
        serializer = AuthProvidersResponse.serializer(),
    )

    suspend fun probeHost(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        customHeaders: Map<String, String> = emptyMap(),
    ): GatewayHostProbe = withContext(ioDispatcher) {
        val valid = validatePreFlight(baseUrl, allowPrivateCleartext)
        val status = probeStatus(
            baseUrl = valid.normalizedBaseUrl,
            allowPrivateCleartext = allowPrivateCleartext,
            customHeaders = customHeaders,
        )
        val providersResponse = listAuthProviders(
            baseUrl = valid.normalizedBaseUrl,
            allowPrivateCleartext = allowPrivateCleartext,
            customHeaders = customHeaders,
        )
        GatewayHostProbe(
            normalizedBaseUrl = valid.normalizedBaseUrl,
            status = status,
            providers = providersResponse.providers,
        )
    }

    suspend fun buildNativeAuthorizeUrl(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        provider: String,
        codeChallenge: String,
        redirectUri: String,
        state: String,
    ): String {
        val valid = validatePreFlight(baseUrl, allowPrivateCleartext)
        return "${valid.normalizedBaseUrl}/auth/native/authorize"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("provider", provider)
            .addQueryParameter("code_challenge", codeChallenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("state", state)
            .build()
            .toString()
    }

    suspend fun redeemNativeCode(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        code: String,
        codeVerifier: String,
        customHeaders: Map<String, String> = emptyMap(),
    ): NativeTokenResponse {
        val payload = json.encodeToString(
            NativeTokenRequest.serializer(),
            NativeTokenRequest(code = code, codeVerifier = codeVerifier),
        )
        return executePublicJson(
            baseUrl = baseUrl,
            allowPrivateCleartext = allowPrivateCleartext,
            path = "/auth/native/token",
            method = "POST",
            body = payload.toRequestBody(JSON_MEDIA_TYPE),
            customHeaders = customHeaders,
            serializer = NativeTokenResponse.serializer(),
        )
    }

    suspend fun fetchAuthMe(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
    ): AuthMeResponse = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = "/api/auth/me",
        method = "GET",
        bodyFactory = { null },
        serializer = AuthMeResponse.serializer(),
    )

    /**
     * Validates a candidate Deployment Session Token against `GET /api/auth/me` (`D9`) and stores
     * it in [CredentialVault] only after verification succeeds, preserving existing credentials on
     * cancellation or failure.
     */
    suspend fun verifySessionToken(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        sessionToken: String,
    ): AuthMeResponse = withContext(ioDispatcher) {
        val trimmed = sessionToken.trim()
        if (trimmed.isEmpty()) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 401,
                    detail = "Session token must not be blank.",
                ),
            )
        }
        val valid = validatePreFlight(baseUrl, allowPrivateCleartext)
        val customHeaders = credentialVault.getCredentials(machineId)?.customHeaders.orEmpty()
        try {
            val authMe = executeRawJsonCall(
                endpoint = valid,
                allowPrivateCleartext = allowPrivateCleartext,
                path = "/api/auth/me",
                method = "GET",
                body = null,
                bearerToken = trimmed,
                customHeaders = customHeaders,
                serializer = AuthMeResponse.serializer(),
            )
            withContext(NonCancellable) {
                credentialVault.saveSessionToken(machineId = machineId, sessionToken = trimmed)
            }
            authMe
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (failure is GatewayNetworkException) throw failure
            throw GatewayNetworkException(mapThrowableToNetworkError(failure, valid.host), failure)
        }
    }

    suspend fun mintWsTicket(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
    ): WsTicketResponse = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = "/api/auth/ws-ticket",
        method = "POST",
        bodyFactory = { EMPTY_REQUEST_BODY },
        serializer = WsTicketResponse.serializer(),
    )

    suspend fun listProfiles(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
    ): ProfilesListResult = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = "/api/profiles",
        method = "GET",
        bodyFactory = { null },
        serializer = ProfilesListResult.serializer(),
    )

    // ── Authenticated Hermes GenUI Board, State, Version & Markdown Endpoints (`W2-D7`) ─────────

    suspend fun getGenUiBoard(
        machine: MachineEntity,
        blockId: String,
        version: Int? = null,
        profile: String? = machine.activeProfileName.takeIf { it.isNotBlank() },
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiBoardResponse = getGenUiBoard(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        blockId = blockId,
        version = version,
        profile = profile,
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun getGenUiBoard(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        blockId: String,
        version: Int? = null,
        profile: String? = null,
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiBoardResponse = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = buildGenUiBlockPath(
            blockId = blockId,
            version = version,
            profile = profile,
        ),
        method = "GET",
        bodyFactory = { null },
        serializer = GenUiBoardResponse.serializer(),
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun getGenUiBoardState(
        machine: MachineEntity,
        blockId: String,
        profile: String? = machine.activeProfileName.takeIf { it.isNotBlank() },
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiBoardStatePayload = getGenUiBoardState(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        blockId = blockId,
        profile = profile,
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun getGenUiBoardState(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        blockId: String,
        profile: String? = null,
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiBoardStatePayload = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = buildGenUiBlockPath(
            blockId = blockId,
            suffix = "/state",
            profile = profile,
        ),
        method = "GET",
        bodyFactory = { null },
        serializer = GenUiBoardStatePayload.serializer(),
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun putGenUiBoardState(
        machine: MachineEntity,
        blockId: String,
        state: JsonObject,
        profile: String? = machine.activeProfileName.takeIf { it.isNotBlank() },
    ): GenUiAckResponse = putGenUiBoardState(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        blockId = blockId,
        payload = GenUiBoardStatePayload(state = state),
        profile = profile,
    )

    suspend fun putGenUiBoardState(
        machine: MachineEntity,
        blockId: String,
        payload: GenUiBoardStatePayload,
        profile: String? = machine.activeProfileName.takeIf { it.isNotBlank() },
    ): GenUiAckResponse = putGenUiBoardState(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        blockId = blockId,
        payload = payload,
        profile = profile,
    )

    suspend fun putGenUiBoardState(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        blockId: String,
        payload: GenUiBoardStatePayload,
        profile: String? = null,
    ): GenUiAckResponse {
        val path = buildGenUiBlockPath(
            blockId = blockId,
            suffix = "/state",
            profile = profile,
        )
        val encodedStateBytes = json.encodeToString(JsonObject.serializer(), payload.state)
            .toByteArray(Charsets.UTF_8)
            .size
        if (encodedStateBytes > MAX_GENUI_STATE_BYTES) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 413,
                    detail = "GenUI board state exceeds 20 KB limit ($encodedStateBytes bytes).",
                ),
            )
        }
        val encodedBody = json.encodeToString(GenUiBoardStatePayload.serializer(), payload)
        return executeAuthenticatedJson(
            machineId = machineId,
            baseUrl = baseUrl,
            allowPrivateCleartext = allowPrivateCleartext,
            path = path,
            method = "PUT",
            bodyFactory = { encodedBody.toRequestBody(JSON_MEDIA_TYPE) },
            serializer = GenUiAckResponse.serializer(),
        )
    }

    suspend fun getGenUiBoardVersions(
        machine: MachineEntity,
        blockId: String,
        profile: String? = machine.activeProfileName.takeIf { it.isNotBlank() },
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiVersionsResponse = getGenUiBoardVersions(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        blockId = blockId,
        profile = profile,
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun getGenUiBoardVersions(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        blockId: String,
        profile: String? = null,
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiVersionsResponse = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = buildGenUiBlockPath(
            blockId = blockId,
            suffix = "/versions",
            profile = profile,
        ),
        method = "GET",
        bodyFactory = { null },
        serializer = GenUiVersionsResponse.serializer(),
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun getGenUiBoardMarkdown(
        machine: MachineEntity,
        blockId: String,
        version: Int? = null,
        profile: String? = machine.activeProfileName.takeIf { it.isNotBlank() },
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiMarkdownResponse = getGenUiBoardMarkdown(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        blockId = blockId,
        version = version,
        profile = profile,
        maxResponseBytes = maxResponseBytes,
    )

    suspend fun getGenUiBoardMarkdown(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        blockId: String,
        version: Int? = null,
        profile: String? = null,
        maxResponseBytes: Long = MAX_GENUI_JSON_RESPONSE_BYTES,
    ): GenUiMarkdownResponse = executeAuthenticatedJson(
        machineId = machineId,
        baseUrl = baseUrl,
        allowPrivateCleartext = allowPrivateCleartext,
        path = buildGenUiBlockPath(
            blockId = blockId,
            suffix = "/markdown",
            version = version,
            profile = profile,
        ),
        method = "GET",
        bodyFactory = { null },
        serializer = GenUiMarkdownResponse.serializer(),
        maxResponseBytes = maxResponseBytes,
    )

    private fun buildGenUiBlockPath(
        blockId: String,
        suffix: String = "",
        version: Int? = null,
        profile: String? = null,
    ): String {
        val normalizedId = blockId.trim().lowercase()
        if (!GENUI_BLOCK_ID_REGEX.matches(normalizedId)) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 400,
                    detail = "Invalid GenUI block id.",
                ),
            )
        }
        if (version != null && version < 1) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 400,
                    detail = "GenUI version must be >= 1.",
                ),
            )
        }
        val builtUrl = "https://genui.invalid/api/plugins/hermes-genui/blocks/$normalizedId$suffix"
            .toHttpUrl()
            .newBuilder()
            .apply {
                if (version != null) {
                    addQueryParameter("version", version.toString())
                }
                if (!profile.isNullOrBlank()) {
                    addQueryParameter("profile", profile)
                }
            }
            .build()
        val encodedQuery = builtUrl.encodedQuery
        return if (encodedQuery.isNullOrEmpty()) {
            builtUrl.encodedPath
        } else {
            "${builtUrl.encodedPath}?$encodedQuery"
        }
    }

    private suspend fun validatePreFlight(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
    ): EndpointValidationResult.Valid = withContext(ioDispatcher) {
        try {
            endpointSecurityValidator.requireValid(baseUrl, allowPrivateCleartext)
        } catch (securityEx: EndpointSecurityException) {
            throw GatewayNetworkException(
                GatewayNetworkError.EndpointRejected(
                    reason = securityEx.reason,
                    message = securityEx.message,
                ),
                securityEx,
            )
        }
    }

    private suspend fun <T> executePublicJson(
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        path: String,
        method: String,
        body: RequestBody?,
        customHeaders: Map<String, String>,
        serializer: KSerializer<T>,
        maxResponseBytes: Long = DEFAULT_JSON_RESPONSE_BYTES,
    ): T = withContext(ioDispatcher) {
        val valid = validatePreFlight(baseUrl, allowPrivateCleartext)
        executeRawJsonCall(
            endpoint = valid,
            allowPrivateCleartext = allowPrivateCleartext,
            path = path,
            method = method,
            body = body,
            bearerToken = null,
            customHeaders = customHeaders,
            serializer = serializer,
            maxResponseBytes = maxResponseBytes,
        )
    }

    internal fun <T> encodeJsonBody(
        serializer: KSerializer<T>,
        value: T,
    ): RequestBody = json.encodeToString(serializer, value).toRequestBody(JSON_MEDIA_TYPE)

    internal fun emptyRequestBody(): RequestBody = EMPTY_REQUEST_BODY

    internal fun buildStreamingRequestBody(
        contentType: MediaType?,
        contentLengthBytes: Long = -1L,
        maxBytes: Long = MAX_MANAGED_FILE_UPLOAD_BYTES,
        streamProvider: () -> InputStream,
    ): RequestBody {
        if (contentLengthBytes > maxBytes) {
            val capMib = maxBytes / (1024L * 1024L)
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 413,
                    detail = "File is too large; cap is $capMib MiB",
                ),
            )
        }
        return object : RequestBody() {
            override fun contentType(): MediaType? = contentType

            override fun contentLength(): Long =
                if (contentLengthBytes >= 0L) contentLengthBytes else -1L

            override fun writeTo(sink: BufferedSink) {
                val buffer = ByteArray(STREAM_UPLOAD_CHUNK_BYTES)
                var totalWritten = 0L
                streamProvider().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        totalWritten += read
                        if (totalWritten > maxBytes) {
                            val capMib = maxBytes / (1024L * 1024L)
                            throw GatewayNetworkException(
                                GatewayNetworkError.HttpStatus(
                                    statusCode = 413,
                                    detail = "File is too large; cap is $capMib MiB",
                                ),
                            )
                        }
                        sink.write(buffer, 0, read)
                    }
                }
            }
        }
    }

    internal fun buildStreamingMultipartFileUploadBody(
        remotePath: String,
        fileName: String,
        mimeType: String = "application/octet-stream",
        overwrite: Boolean = true,
        contentLengthBytes: Long = -1L,
        maxBytes: Long = MAX_MANAGED_FILE_UPLOAD_BYTES,
        streamProvider: () -> InputStream,
    ): RequestBody = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("path", remotePath)
        .addFormDataPart("overwrite", if (overwrite) "true" else "false")
        .addFormDataPart(
            name = "file",
            filename = fileName.ifBlank { "upload.bin" },
            body = buildStreamingRequestBody(
                contentType = mimeType.toMediaTypeOrNull(),
                contentLengthBytes = contentLengthBytes,
                maxBytes = maxBytes,
                streamProvider = streamProvider,
            ),
        )
        .build()

    internal fun buildMultipartFileUploadBody(
        remotePath: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String = "application/octet-stream",
        overwrite: Boolean = true,
    ): RequestBody = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("path", remotePath)
        .addFormDataPart("overwrite", if (overwrite) "true" else "false")
        .addFormDataPart(
            name = "file",
            filename = fileName.ifBlank { "upload.bin" },
            body = bytes.toRequestBody(mimeType.toMediaTypeOrNull()),
        )
        .build()

    internal fun buildSingleFileMultipartBody(
        fileName: String,
        bytes: ByteArray,
        mimeType: String = "application/octet-stream",
    ): RequestBody = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart(
            name = "file",
            filename = fileName.ifBlank { "attachment" },
            body = bytes.toRequestBody(mimeType.toMediaTypeOrNull()),
        )
        .build()

    internal fun buildApiPath(
        pathSegments: List<String>,
        queryParams: List<Pair<String, String?>> = emptyList(),
        requiredQueryKeys: Set<String> = emptySet(),
    ): String {
        val builder = "https://placeholder.invalid".toHttpUrl().newBuilder()
        for (segment in pathSegments) {
            if (!isValidPathSegment(segment)) {
                throw GatewayNetworkException(
                    GatewayNetworkError.HttpStatus(
                        statusCode = 400,
                        detail = "Invalid API path segment: '$segment'",
                    ),
                )
            }
            builder.addPathSegment(segment)
        }
        for ((key, value) in queryParams) {
            if (key in requiredQueryKeys && value.isNullOrBlank()) {
                throw GatewayNetworkException(
                    GatewayNetworkError.HttpStatus(
                        statusCode = 400,
                        detail = "Required query parameter '$key' must not be blank.",
                    ),
                )
            }
            if (!value.isNullOrBlank()) {
                builder.addQueryParameter(key, value)
            }
        }
        val built = builder.build()
        val encodedQuery = built.encodedQuery
        return if (encodedQuery.isNullOrEmpty()) {
            built.encodedPath
        } else {
            "${built.encodedPath}?$encodedQuery"
        }
    }

    internal suspend fun <T> executeAuthenticatedJson(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        path: String,
        method: String,
        bodyFactory: () -> RequestBody?,
        serializer: KSerializer<T>,
        writeTimeoutSeconds: Long? = null,
        maxResponseBytes: Long = DEFAULT_JSON_RESPONSE_BYTES,
    ): T = withContext(ioDispatcher) {
        val valid = validatePreFlight(baseUrl, allowPrivateCleartext)
        val isDemo = DemoModeConstants.isDemoMachineId(machineId)
        val initialCredentials = if (isDemo) null else credentialVault.getCredentials(machineId)
        val initialBearer = if (isDemo) DemoModeConstants.DEMO_SENTINEL_TOKEN else initialCredentials?.bearerToken
        val initialAccessToken = if (isDemo) null else initialCredentials?.accessToken
        val initialHeaders = initialCredentials?.customHeaders.orEmpty()

        try {
            executeRawJsonCall(
                endpoint = valid,
                allowPrivateCleartext = allowPrivateCleartext,
                path = path,
                method = method,
                body = bodyFactory(),
                bearerToken = initialBearer,
                customHeaders = initialHeaders,
                serializer = serializer,
                writeTimeoutSeconds = writeTimeoutSeconds,
                maxResponseBytes = maxResponseBytes,
            )
        } catch (firstError: GatewayNetworkException) {
            val httpErr = firstError.error as? GatewayNetworkError.HttpStatus
            if (httpErr == null || httpErr.statusCode != 401) {
                throw firstError
            }

            val refreshOutcome = tokenRefreshCoordinator.refresh(
                machineId = machineId,
                baseUrl = valid.normalizedBaseUrl,
                allowPrivateCleartext = allowPrivateCleartext,
                failedAccessToken = initialAccessToken,
            )

            when (refreshOutcome) {
                is AuthRefreshOutcome.Refreshed -> {
                    val refreshedHeaders = credentialVault.getCredentials(machineId)?.customHeaders ?: initialHeaders
                    try {
                        executeRawJsonCall(
                            endpoint = valid,
                            allowPrivateCleartext = allowPrivateCleartext,
                            path = path,
                            method = method,
                            body = bodyFactory(),
                            bearerToken = refreshOutcome.accessToken,
                            customHeaders = refreshedHeaders,
                            serializer = serializer,
                            writeTimeoutSeconds = writeTimeoutSeconds,
                            maxResponseBytes = maxResponseBytes,
                        )
                    } catch (replayError: GatewayNetworkException) {
                        val replayHttp = replayError.error as? GatewayNetworkError.HttpStatus
                        if (replayHttp != null && replayHttp.statusCode == 401) {
                            val expired = tokenRefreshCoordinator.markSessionExpired(
                                machineId = machineId,
                                detail = "Gateway rejected credentials after refresh. Sign in again.",
                            )
                            throw GatewayNetworkException(
                                GatewayNetworkError.SessionExpired(detail = expired.detail),
                                replayError,
                            )
                        }
                        throw replayError
                    }
                }

                is AuthRefreshOutcome.SessionExpired -> {
                    throw GatewayNetworkException(
                        GatewayNetworkError.SessionExpired(detail = refreshOutcome.detail),
                        firstError,
                    )
                }

                is AuthRefreshOutcome.TransientFailure -> {
                    throw GatewayNetworkException(refreshOutcome.error, firstError)
                }
            }
        }
    }

    internal suspend fun executeAuthenticatedBytes(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        path: String,
        method: String = "GET",
        bodyFactory: () -> RequestBody? = { null },
        readTimeoutSeconds: Long? = 60L,
        maxResponseBytes: Long = MAX_GATEWAY_FILE_DOWNLOAD_BYTES,
    ): GatewayBinaryResponse = withContext(ioDispatcher) {
        val valid = validatePreFlight(baseUrl, allowPrivateCleartext)
        val isDemo = DemoModeConstants.isDemoMachineId(machineId)
        val initialCredentials = if (isDemo) null else credentialVault.getCredentials(machineId)
        val initialBearer = if (isDemo) DemoModeConstants.DEMO_SENTINEL_TOKEN else initialCredentials?.bearerToken
        val initialAccessToken = if (isDemo) null else initialCredentials?.accessToken
        val initialHeaders = initialCredentials?.customHeaders.orEmpty()

        try {
            executeRawBytesCall(
                endpoint = valid,
                allowPrivateCleartext = allowPrivateCleartext,
                path = path,
                method = method,
                body = bodyFactory(),
                bearerToken = initialBearer,
                customHeaders = initialHeaders,
                readTimeoutSeconds = readTimeoutSeconds,
                maxResponseBytes = maxResponseBytes,
            )
        } catch (firstError: GatewayNetworkException) {
            val httpErr = firstError.error as? GatewayNetworkError.HttpStatus
            if (httpErr == null || httpErr.statusCode != 401) {
                throw firstError
            }

            val refreshOutcome = tokenRefreshCoordinator.refresh(
                machineId = machineId,
                baseUrl = valid.normalizedBaseUrl,
                allowPrivateCleartext = allowPrivateCleartext,
                failedAccessToken = initialAccessToken,
            )

            when (refreshOutcome) {
                is AuthRefreshOutcome.Refreshed -> {
                    val refreshedHeaders = credentialVault.getCredentials(machineId)?.customHeaders ?: initialHeaders
                    try {
                        executeRawBytesCall(
                            endpoint = valid,
                            allowPrivateCleartext = allowPrivateCleartext,
                            path = path,
                            method = method,
                            body = bodyFactory(),
                            bearerToken = refreshOutcome.accessToken,
                            customHeaders = refreshedHeaders,
                            readTimeoutSeconds = readTimeoutSeconds,
                            maxResponseBytes = maxResponseBytes,
                        )
                    } catch (replayError: GatewayNetworkException) {
                        val replayHttp = replayError.error as? GatewayNetworkError.HttpStatus
                        if (replayHttp != null && replayHttp.statusCode == 401) {
                            val expired = tokenRefreshCoordinator.markSessionExpired(
                                machineId = machineId,
                                detail = "Gateway rejected credentials after refresh. Sign in again.",
                            )
                            throw GatewayNetworkException(
                                GatewayNetworkError.SessionExpired(detail = expired.detail),
                                replayError,
                            )
                        }
                        throw replayError
                    }
                }

                is AuthRefreshOutcome.SessionExpired -> {
                    throw GatewayNetworkException(
                        GatewayNetworkError.SessionExpired(detail = refreshOutcome.detail),
                        firstError,
                    )
                }

                is AuthRefreshOutcome.TransientFailure -> {
                    throw GatewayNetworkException(refreshOutcome.error, firstError)
                }
            }
        }
    }

    private suspend fun executeRawBytesCall(
        endpoint: EndpointValidationResult.Valid,
        allowPrivateCleartext: Boolean,
        path: String,
        method: String,
        body: RequestBody?,
        bearerToken: String?,
        customHeaders: Map<String, String>,
        readTimeoutSeconds: Long? = null,
        maxResponseBytes: Long = MAX_GATEWAY_FILE_DOWNLOAD_BYTES,
    ): GatewayBinaryResponse {
        val requestBuilder = Request.Builder()
            .url("${endpoint.normalizedBaseUrl}$path")
            .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartext)
            .header("Accept", "*/*")
            .applyCustomHeaders(customHeaders, allowAuthorization = false)

        if (!bearerToken.isNullOrEmpty()) {
            requestBuilder.header("Authorization", "Bearer $bearerToken")
        }
        requestBuilder.method(method, body)

        val effectiveClient = if (readTimeoutSeconds != null) {
            httpClient.newBuilder()
                .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
                .build()
        } else {
            httpClient
        }
        val response = try {
            effectiveClient.newCall(requestBuilder.build()).awaitResponse()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (netEx: GatewayNetworkException) {
            throw netEx
        } catch (throwable: Throwable) {
            throw GatewayNetworkException(mapThrowableToNetworkError(throwable, endpoint.host), throwable)
        }

        response.use { resp ->
            if (resp.code in 300..399) {
                throw GatewayNetworkException(
                    GatewayNetworkError.RedirectRefused(
                        statusCode = resp.code,
                        locationHeader = resp.header("Location"),
                    ),
                )
            }

            if (resp.code !in 200..299) {
                val rawBody = runCatching {
                    readBoundedBodyString(
                        body = resp.body,
                        host = endpoint.host,
                        path = path,
                        maxBytes = DEFAULT_JSON_RESPONSE_BYTES,
                    )
                }.getOrDefault("")
                val detail = extractErrorDetail(rawBody, resp.code, json)
                throw GatewayNetworkException(
                    GatewayNetworkError.HttpStatus(
                        statusCode = resp.code,
                        detail = detail,
                    ),
                )
            }

            val rawBytes = try {
                readBoundedBodyBytes(
                    body = resp.body,
                    host = endpoint.host,
                    path = path,
                    maxBytes = maxResponseBytes,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                throw netEx
            } catch (readEx: Throwable) {
                throw GatewayNetworkException(mapThrowableToNetworkError(readEx, endpoint.host), readEx)
            }

            return GatewayBinaryResponse(
                bytes = rawBytes,
                contentType = resp.header("Content-Type")?.trim()?.takeIf { it.isNotEmpty() },
                contentDisposition = resp.header("Content-Disposition")?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }

    private suspend fun <T> executeRawJsonCall(
        endpoint: EndpointValidationResult.Valid,
        allowPrivateCleartext: Boolean,
        path: String,
        method: String,
        body: RequestBody?,
        bearerToken: String?,
        customHeaders: Map<String, String>,
        serializer: KSerializer<T>,
        writeTimeoutSeconds: Long? = null,
        maxResponseBytes: Long = DEFAULT_JSON_RESPONSE_BYTES,
    ): T {
        val requestBuilder = Request.Builder()
            .url("${endpoint.normalizedBaseUrl}$path")
            .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartext)
            .header("Accept", "application/json")
            .applyCustomHeaders(customHeaders, allowAuthorization = false)

        if (!bearerToken.isNullOrEmpty()) {
            requestBuilder.header("Authorization", "Bearer $bearerToken")
        }
        requestBuilder.method(method, body)

        val effectiveClient = if (writeTimeoutSeconds != null) {
            httpClient.newBuilder()
                .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
                .build()
        } else {
            httpClient
        }
        val response = try {
            effectiveClient.newCall(requestBuilder.build()).awaitResponse()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (netEx: GatewayNetworkException) {
            throw netEx
        } catch (throwable: Throwable) {
            throw GatewayNetworkException(mapThrowableToNetworkError(throwable, endpoint.host), throwable)
        }

        response.use { resp ->
            val rawBody = try {
                readBoundedBodyString(
                    body = resp.body,
                    host = endpoint.host,
                    path = path,
                    maxBytes = maxResponseBytes,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                throw netEx
            } catch (readEx: Throwable) {
                throw GatewayNetworkException(mapThrowableToNetworkError(readEx, endpoint.host), readEx)
            }

            if (resp.code in 300..399) {
                throw GatewayNetworkException(
                    GatewayNetworkError.RedirectRefused(
                        statusCode = resp.code,
                        locationHeader = resp.header("Location"),
                    ),
                )
            }

            if (resp.code !in 200..299) {
                val detail = extractErrorDetail(rawBody, resp.code, json)
                throw GatewayNetworkException(
                    GatewayNetworkError.HttpStatus(
                        statusCode = resp.code,
                        detail = detail,
                    ),
                )
            }

            try {
                return json.decodeFromString(serializer, rawBody)
            } catch (serializationEx: SerializationException) {
                val diagnostic = extractSafeSerializationDiagnostic(serializationEx)
                val suffix = if (diagnostic != null) " ($diagnostic)" else ""
                throw GatewayNetworkException(
                    GatewayNetworkError.MalformedResponse(
                        message = "Malformed JSON response from '${endpoint.host}$path'$suffix.",
                    ),
                    serializationEx,
                )
            }
        }
    }

    companion object {
        const val MAX_GENUI_STATE_BYTES: Int = 20 * 1024
        const val MAX_CHAT_FILE_UPLOAD_BYTES: Long = 16L * 1024L * 1024L
        const val MAX_MANAGED_FILE_UPLOAD_BYTES: Long = 50L * 1024L * 1024L
        const val DEFAULT_JSON_RESPONSE_BYTES: Long = 4L * 1024L * 1024L
        const val MAX_GENUI_JSON_RESPONSE_BYTES: Long = 1L * 1024L * 1024L
        const val MAX_MEDIA_JSON_RESPONSE_BYTES: Long = 40L * 1024L * 1024L
        const val MAX_GATEWAY_FILE_DOWNLOAD_BYTES: Long = 50L * 1024L * 1024L
        const val MAX_JSON_RESPONSE_BYTES: Long = MAX_MEDIA_JSON_RESPONSE_BYTES
        internal const val STREAM_UPLOAD_CHUNK_BYTES: Int = 64 * 1024

        internal fun isValidPathSegment(segment: String): Boolean {
            if (segment.isBlank() || segment == "." || segment == "..") return false
            return segment.none { ch ->
                ch == '/' || ch == '\\' || ch == '\r' || ch == '\n' || ch == '\u0000'
            }
        }

        internal fun readBoundedBodyBytes(
            body: ResponseBody?,
            host: String,
            path: String,
            maxBytes: Long = MAX_GATEWAY_FILE_DOWNLOAD_BYTES,
        ): ByteArray {
            if (body == null) return ByteArray(0)
            val capLabel = if (maxBytes >= 1024L * 1024L) "${maxBytes / (1024L * 1024L)} MiB" else "$maxBytes bytes"
            val declaredLength = body.contentLength()
            if (declaredLength > maxBytes) {
                throw GatewayNetworkException(
                    GatewayNetworkError.MalformedResponse(
                        message = "Binary response from '$host$path' exceeded $capLabel cap.",
                    ),
                )
            }
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw GatewayNetworkException(
                            GatewayNetworkError.MalformedResponse(
                                message = "Binary response from '$host$path' exceeded $capLabel cap.",
                            ),
                        )
                    }
                    buffer.write(chunk, 0, read)
                }
            }
            return buffer.toByteArray()
        }

        internal fun readBoundedBodyString(
            body: ResponseBody?,
            host: String,
            path: String,
            maxBytes: Long = DEFAULT_JSON_RESPONSE_BYTES,
        ): String {
            if (body == null) return ""
            val capLabel = if (maxBytes >= 1024L * 1024L) "${maxBytes / (1024L * 1024L)} MiB" else "$maxBytes bytes"
            val declaredLength = body.contentLength()
            if (declaredLength > maxBytes) {
                throw GatewayNetworkException(
                    GatewayNetworkError.MalformedResponse(
                        message = "JSON response from '$host$path' exceeded $capLabel cap.",
                    ),
                )
            }
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw GatewayNetworkException(
                            GatewayNetworkError.MalformedResponse(
                                message = "JSON response from '$host$path' exceeded $capLabel cap.",
                            ),
                        )
                    }
                    buffer.write(chunk, 0, read)
                }
            }
            return buffer.toString(charset.name())
        }
        private val GENUI_BLOCK_ID_REGEX = Regex("^[0-9a-f]{8}$")
        private val SERIALIZATION_PATH_REGEX = Regex("""at path:\s*(\$[^\s,;]+)""")
        private val SERIALIZATION_MISSING_FIELDS_REGEX = Regex("""Fields \[([A-Za-z0-9_,\s-]+)] are required""")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val EMPTY_REQUEST_BODY: RequestBody = ByteArray(0).toRequestBody(null)

        private fun extractSafeSerializationDiagnostic(ex: SerializationException): String? {
            val rawMessage = ex.message ?: return null
            val beforeNewline = rawMessage.lineSequence().firstOrNull().orEmpty()
            val jsonInputIdx = beforeNewline.indexOf("JSON input:", ignoreCase = true)
            val header = if (jsonInputIdx >= 0) beforeNewline.substring(0, jsonInputIdx) else beforeNewline
            val parts = buildList {
                SERIALIZATION_PATH_REGEX.find(header)?.groupValues?.getOrNull(1)?.let { path ->
                    add("at $path")
                }
                SERIALIZATION_MISSING_FIELDS_REGEX.find(header)?.groupValues?.getOrNull(1)?.let { fields ->
                    add("missing [$fields]")
                }
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }
    }
}
