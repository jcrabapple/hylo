package app.pixelmark.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.protocol.AuthErrorResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.NativeRefreshRequest
import app.pixelmark.hylo.core.protocol.NativeTokenResponse
import app.pixelmark.hylo.core.protocol.NousPortalDefaults
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SessionExpiredEvent(
    val machineId: String,
    val error: String,
    val detail: String,
)

sealed interface AuthRefreshOutcome {
    data class Refreshed(
        val accessToken: String,
        val refreshToken: String,
        val expiresAtEpochSeconds: Long?,
        val provider: String,
        val userId: String,
    ) : AuthRefreshOutcome {
        override fun toString(): String =
            "AuthRefreshOutcome.Refreshed(accessToken=[REDACTED], refreshToken=[REDACTED], " +
                "expiresAtEpochSeconds=$expiresAtEpochSeconds, provider=$provider, userId=$userId)"
    }

    data class SessionExpired(
        val error: String = "session_expired",
        val detail: String = "Session expired. Sign in again.",
    ) : AuthRefreshOutcome

    data class TransientFailure(
        val error: GatewayNetworkError,
    ) : AuthRefreshOutcome
}

/**
 * Mutex-coalesced singleflight token refresh coordinator for `POST /auth/native/refresh` (`D10`, `D11`).
 *
 * - Coalesces concurrent `401` / `4401` refresh triggers per `machineId` so only one rotation
 *   flight hits `/auth/native/refresh`.
 * - Atomically rotates `access_token` + `refresh_token` in [CredentialVault] on `200 OK`.
 * - Clears stored auth tokens (preserving custom proxy headers) and emits [SessionExpiredEvent]
 *   on terminal `401` (`session_expired`).
 * - Preserves stored tokens untouched on `503` or transient network failures.
 */
class TokenRefreshCoordinator(
    okHttpClient: OkHttpClient,
    private val credentialVault: CredentialVault,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val cloudPassMinter: (suspend (cloudAgentId: String) -> AuthRefreshOutcome)? = null,
) {
    private val httpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val perMachineLocks = ConcurrentHashMap<String, Mutex>()

    private val _sessionExpiredEvents = MutableSharedFlow<SessionExpiredEvent>(
        extraBufferCapacity = 16,
    )
    val sessionExpiredEvents: SharedFlow<SessionExpiredEvent> = _sessionExpiredEvents.asSharedFlow()

    private fun mutexFor(machineId: String): Mutex =
        perMachineLocks.computeIfAbsent(machineId) { Mutex() }

    suspend fun refresh(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean,
        failedAccessToken: String? = null,
    ): AuthRefreshOutcome = withContext(ioDispatcher) {
        if (DemoModeConstants.isDemoMachineId(machineId)) {
            return@withContext AuthRefreshOutcome.TransientFailure(
                GatewayNetworkError.EndpointRejected(
                    reason = app.pixelmark.hylo.core.security.EndpointRejectionReason.UNSUPPORTED_SCHEME,
                    message = "Token refresh is disabled in offline demo mode.",
                ),
            )
        }
        val validEndpoint = try {
            endpointSecurityValidator.requireValid(baseUrl, allowPrivateCleartext)
        } catch (securityEx: EndpointSecurityException) {
            return@withContext AuthRefreshOutcome.TransientFailure(
                GatewayNetworkError.EndpointRejected(
                    reason = securityEx.reason,
                    message = securityEx.message,
                ),
            )
        }

        val preLockSnapshot = credentialVault.getCredentials(machineId)
        val expectedStaleAccess = failedAccessToken ?: preLockSnapshot?.accessToken
        val expectedStaleRefresh = preLockSnapshot?.refreshToken

        mutexFor(machineId).withLock {
            val current = credentialVault.getCredentials(machineId)
            if (current == null) {
                return@withLock emitSessionExpired(
                    machineId = machineId,
                    error = "session_expired",
                    detail = "Session expired. Sign in again.",
                )
            }

            val currentAccess = current.accessToken
            val currentRefresh = current.refreshToken

            val accessAlreadyRotated = expectedStaleAccess != null &&
                !currentAccess.isNullOrEmpty() &&
                currentAccess != expectedStaleAccess
            val refreshAlreadyRotated = expectedStaleRefresh != null &&
                !currentRefresh.isNullOrEmpty() &&
                currentRefresh != expectedStaleRefresh &&
                !currentAccess.isNullOrEmpty()

            if (accessAlreadyRotated || refreshAlreadyRotated) {
                return@withLock AuthRefreshOutcome.Refreshed(
                    accessToken = currentAccess,
                    refreshToken = currentRefresh.orEmpty(),
                    expiresAtEpochSeconds = current.expiresAtEpochSeconds,
                    provider = current.provider.orEmpty(),
                    userId = current.userId.orEmpty(),
                )
            }

            if (current.provider == CredentialVault.NOUS_CLOUD_PASS_PROVIDER &&
                !current.cloudAgentId.isNullOrBlank()
            ) {
                val minter = cloudPassMinter
                if (minter == null) {
                    credentialVault.clearAuthTokens(machineId)
                    return@withLock emitSessionExpired(
                        machineId = machineId,
                        error = "session_expired",
                        detail = "Nous Portal sign-in required to renew Cloud machine access.",
                    )
                }
                return@withLock when (val outcome = minter(current.cloudAgentId!!)) {
                    is AuthRefreshOutcome.Refreshed -> {
                        credentialVault.saveCloudAgentPass(
                            machineId = machineId,
                            accessToken = outcome.accessToken,
                            expiresAtEpochSeconds = outcome.expiresAtEpochSeconds,
                            cloudAgentId = current.cloudAgentId!!,
                            portalBaseUrl = current.portalBaseUrl ?: NousPortalDefaults.DEFAULT_PORTAL_URL,
                            userId = outcome.userId.ifBlank { current.userId },
                        )
                        outcome
                    }
                    is AuthRefreshOutcome.SessionExpired -> {
                        credentialVault.clearAuthTokens(machineId)
                        emitSessionExpired(
                            machineId = machineId,
                            error = outcome.error,
                            detail = outcome.detail,
                        )
                    }
                    is AuthRefreshOutcome.TransientFailure -> outcome
                }
            }

            if (currentRefresh.isNullOrEmpty()) {
                credentialVault.clearAuthTokens(machineId)
                return@withLock emitSessionExpired(
                    machineId = machineId,
                    error = "session_expired",
                    detail = "Credentials rejected and no refresh token is available. Sign in again.",
                )
            }

            val requestPayload = json.encodeToString(
                NativeRefreshRequest.serializer(),
                NativeRefreshRequest(
                    refreshToken = currentRefresh,
                    provider = current.provider.orEmpty(),
                ),
            )

            val requestBuilder = Request.Builder()
                .url("${validEndpoint.normalizedBaseUrl}/auth/native/refresh")
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartext)
                .header("Accept", "application/json")
                .applyCustomHeaders(current.customHeaders, allowAuthorization = false)
                .post(requestPayload.toRequestBody(JSON_MEDIA_TYPE))

            val response = try {
                httpClient.newCall(requestBuilder.build()).awaitResponse()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ioError: Throwable) {
                return@withLock AuthRefreshOutcome.TransientFailure(
                    mapThrowableToNetworkError(ioError, validEndpoint.host),
                )
            }

            response.use { resp ->
                val rawBody = resp.body?.let { body ->
                    readBoundedUtf8(body.byteStream(), MAX_REFRESH_RESPONSE_BYTES)
                }.orEmpty()
                when {
                    resp.code in 200..299 -> {
                        val parsed = try {
                            json.decodeFromString(NativeTokenResponse.serializer(), rawBody)
                        } catch (_: SerializationException) {
                            return@use AuthRefreshOutcome.TransientFailure(
                                GatewayNetworkError.MalformedResponse(
                                    "Malformed token refresh payload from '${validEndpoint.host}'.",
                                ),
                            )
                        }
                        if (parsed.accessToken.isBlank()) {
                            return@use AuthRefreshOutcome.TransientFailure(
                                GatewayNetworkError.MalformedResponse(
                                    "Token refresh response omitted access_token.",
                                ),
                            )
                        }
                        val nextRefresh = parsed.refreshToken.ifBlank { currentRefresh }
                        val nextExpires = parsed.expiresAtEpochSeconds.takeIf { it > 0L }
                        val nextProvider = parsed.provider.ifBlank { current.provider.orEmpty() }
                        val nextUserId = parsed.userId.ifBlank { current.userId.orEmpty() }

                        credentialVault.saveNativeTokens(
                            machineId = machineId,
                            accessToken = parsed.accessToken,
                            refreshToken = nextRefresh,
                            expiresAtEpochSeconds = nextExpires,
                            provider = nextProvider.ifBlank { null },
                            userId = nextUserId.ifBlank { null },
                        )

                        AuthRefreshOutcome.Refreshed(
                            accessToken = parsed.accessToken,
                            refreshToken = nextRefresh,
                            expiresAtEpochSeconds = nextExpires,
                            provider = nextProvider,
                            userId = nextUserId,
                        )
                    }

                    resp.code == 401 -> {
                        val parsedErr = parseAuthError(rawBody, json)
                        val errCode = parsedErr?.error?.ifBlank { "session_expired" } ?: "session_expired"
                        val errDetail = parsedErr?.detail?.ifBlank {
                            "Refresh token expired or invalid; start a new sign-in."
                        } ?: "Refresh token expired or invalid; start a new sign-in."
                        credentialVault.clearAuthTokens(machineId)
                        emitSessionExpired(
                            machineId = machineId,
                            error = errCode,
                            detail = errDetail,
                        )
                    }

                    resp.code == 400 -> {
                        val parsedErr = parseAuthError(rawBody, json)
                        val normalizedErrCode = parsedErr?.error?.trim()?.lowercase()
                        if (normalizedErrCode != null && normalizedErrCode in TERMINAL_REFRESH_400_ERRORS) {
                            val errDetail = parsedErr.detail.ifBlank {
                                "Refresh token expired or invalid; start a new sign-in."
                            }
                            credentialVault.clearAuthTokens(machineId)
                            emitSessionExpired(
                                machineId = machineId,
                                error = normalizedErrCode,
                                detail = errDetail,
                            )
                        } else {
                            val detail = extractErrorDetail(rawBody, resp.code, json)
                            AuthRefreshOutcome.TransientFailure(
                                GatewayNetworkError.HttpStatus(
                                    statusCode = resp.code,
                                    detail = detail,
                                ),
                            )
                        }
                    }

                    resp.code in 300..399 -> {
                        AuthRefreshOutcome.TransientFailure(
                            GatewayNetworkError.RedirectRefused(
                                statusCode = resp.code,
                                locationHeader = resp.header("Location"),
                            ),
                        )
                    }

                    else -> {
                        val detail = extractErrorDetail(rawBody, resp.code, json)
                        AuthRefreshOutcome.TransientFailure(
                            GatewayNetworkError.HttpStatus(
                                statusCode = resp.code,
                                detail = detail,
                            ),
                        )
                    }
                }
            }
        }
    }

    suspend fun markSessionExpired(
        machineId: String,
        detail: String = "Session expired. Sign in again.",
    ): AuthRefreshOutcome.SessionExpired {
        return mutexFor(machineId).withLock {
            credentialVault.clearAuthTokens(machineId)
            emitSessionExpired(
                machineId = machineId,
                error = "session_expired",
                detail = detail,
            )
        }
    }

    private fun emitSessionExpired(
        machineId: String,
        error: String,
        detail: String,
    ): AuthRefreshOutcome.SessionExpired {
        _sessionExpiredEvents.tryEmit(
            SessionExpiredEvent(
                machineId = machineId,
                error = error,
                detail = detail,
            ),
        )
        return AuthRefreshOutcome.SessionExpired(
            error = error,
            detail = detail,
        )
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val TERMINAL_REFRESH_400_ERRORS = setOf("invalid_grant", "session_expired")
        private const val MAX_REFRESH_RESPONSE_BYTES = 65_536

        private fun readBoundedUtf8(input: InputStream, maxBytes: Int): String {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (total < maxBytes) {
                val toRead = minOf(buf.size, maxBytes - total)
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
            return out.toByteArray().toString(Charsets.UTF_8)
        }
    }
}

internal fun Request.Builder.applyCustomHeaders(
    customHeaders: Map<String, String>,
    allowAuthorization: Boolean = false,
): Request.Builder {
    for ((rawName, rawValue) in customHeaders) {
        val name = rawName.trim()
        if (name.isEmpty()) continue
        if (!allowAuthorization && name.equals("Authorization", ignoreCase = true)) continue
        if (name.equals("Sec-WebSocket-Protocol", ignoreCase = true)) continue
        if (name.any { it == '\r' || it == '\n' } || rawValue.any { it == '\r' || it == '\n' }) continue
        header(name, rawValue)
    }
    return this
}

internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation {
        runCatching { cancel() }
    }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    runCatching { response.close() }
                    return
                }
                cont.resume(response) { _, res, _ ->
                    runCatching { res.close() }
                }
            }
        },
    )
}

internal fun parseAuthError(rawBody: String, json: Json): AuthErrorResponse? {
    if (rawBody.isBlank()) return null
    return runCatching {
        json.decodeFromString(AuthErrorResponse.serializer(), rawBody)
    }.getOrNull()
}

internal fun extractErrorDetail(rawBody: String, statusCode: Int, json: Json): String {
    val parsed = parseAuthError(rawBody, json)
    val candidate = when {
        parsed != null && parsed.detail.isNotBlank() -> parsed.detail
        parsed != null && parsed.error.isNotBlank() -> parsed.error
        else -> rawBody.trim()
    }
    val sanitized = candidate
        .replace(Regex("\\s+"), " ")
        .take(240)
        .trim()
    return sanitized.ifBlank { "HTTP $statusCode" }
}

internal fun mapThrowableToNetworkError(
    throwable: Throwable,
    host: String,
): GatewayNetworkError {
    val securityCause = findEndpointSecurityCause(throwable)
    if (securityCause != null) {
        return GatewayNetworkError.EndpointRejected(
            reason = securityCause.reason,
            message = securityCause.message,
        )
    }
    return when (throwable) {
        is GatewayNetworkException -> throwable.error
        is EndpointSecurityException -> GatewayNetworkError.EndpointRejected(
            reason = throwable.reason,
            message = throwable.message,
        )
        is UnknownHostException -> GatewayNetworkError.DnsFailure(
            host = host,
            message = "Unable to resolve '$host'. Check the hostname or network connection.",
        )
        is SSLException -> GatewayNetworkError.TlsFailure(
            message = "TLS connection to '$host' failed. Verify the server certificate and HTTPS port.",
        )
        is SocketTimeoutException -> GatewayNetworkError.Timeout(
            message = "Timed out waiting for '$host'.",
        )
        is ConnectException -> GatewayNetworkError.Unreachable(
            message = "Could not connect to '$host'. Verify the Hermes Gateway Webapp is running.",
        )
        is SerializationException -> GatewayNetworkError.MalformedResponse(
            message = "Gateway at '$host' returned an unexpected JSON payload.",
        )
        else -> GatewayNetworkError.Unreachable(
            message = "Unable to reach '$host' (${throwable::class.java.simpleName}).",
        )
    }
}
