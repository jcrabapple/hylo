package app.pixelmark.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.NousCloudAgent
import app.pixelmark.hylo.core.protocol.NousDeviceCodeResponse
import app.pixelmark.hylo.core.protocol.NousOAuthErrorResponse
import app.pixelmark.hylo.core.protocol.NousOAuthTokenResponse
import app.pixelmark.hylo.core.protocol.NousPortalAgentsResponse
import app.pixelmark.hylo.core.protocol.NousPortalDefaults
import app.pixelmark.hylo.core.protocol.NousPortalOrg
import app.pixelmark.hylo.core.protocol.NousPortalSingleAgentResponse
import app.pixelmark.hylo.core.protocol.decodeNousJwtClaims
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.EndpointValidationResult
import app.pixelmark.hylo.core.security.MachineCredentials
import java.io.ByteArrayOutputStream
import java.io.InputStream

data class NousPortalAccountSession(
    val portalBaseUrl: String,
    val userId: String,
    val accountLabel: String,
    val orgId: String?,
    val orgName: String?,
    val scope: String,
    val expiresAtEpochSeconds: Long?,
)

sealed interface NousCloudDiscoveryResult {
    data class Ready(
        val agents: List<NousCloudAgent>,
        val org: NousPortalOrg?,
        val account: NousPortalAccountSession,
    ) : NousCloudDiscoveryResult

    data class NeedsOrgSelection(
        val orgs: List<NousPortalOrg>,
        val account: NousPortalAccountSession,
    ) : NousCloudDiscoveryResult
}

sealed interface NousCloudPassResult {
    data class Minted(
        val accessToken: String,
        val expiresAtEpochSeconds: Long?,
        val scope: String,
    ) : NousCloudPassResult {
        override fun toString(): String =
            "NousCloudPassResult.Minted(accessToken=[REDACTED], expiresAtEpochSeconds=$expiresAtEpochSeconds, scope=$scope)"
    }

    data class ExchangeUnsupported(
        val message: String,
    ) : NousCloudPassResult
}

/**
 * Direct client for `https://portal.nousresearch.com` (RFC 8628 Device Code OAuth, singleflight
 * rotating refresh tokens, Hermes Cloud agent discovery/wake, and RFC 8693 machine pass minting).
 */
class NousPortalClient(
    okHttpClient: OkHttpClient,
    private val credentialVault: CredentialVault,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val defaultPortalBaseUrl: String = NousPortalDefaults.DEFAULT_PORTAL_URL,
    private val allowPrivateCleartextPortal: Boolean = false,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockEpochSeconds: () -> Long = { System.currentTimeMillis() / 1_000L },
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    private val httpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val portalRefreshMutex = Mutex()

    suspend fun getSignedInAccount(): NousPortalAccountSession? {
        val creds = credentialVault.getNousPortalCredentials() ?: return null
        if (!creds.hasAuthCredentials) return null
        return creds.toAccountSession()
    }

    suspend fun signOut() {
        credentialVault.clearNousPortalCredentials()
    }

    suspend fun requestDeviceCode(
        portalBaseUrl: String = defaultPortalBaseUrl,
        scope: String = NousPortalDefaults.DEFAULT_LOGIN_SCOPE,
    ): NousDeviceCodeResponse = withContext(ioDispatcher) {
        val valid = requireValidPortalEndpoint(portalBaseUrl)
        val formBody = FormBody.Builder()
            .add("client_id", NousPortalDefaults.DEFAULT_CLIENT_ID)
            .add("scope", scope)
            .build()
        val request = Request.Builder()
            .url("${valid.normalizedBaseUrl}/api/oauth/device/code")
            .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
            .header("Accept", "application/json")
            .post(formBody)
            .build()

        val rawBody = executePortalRequestExpectSuccess(request, valid.host)
        val decoded = decodeOrThrow(NousDeviceCodeResponse.serializer(), rawBody, valid.host)
        if (decoded.deviceCode.isBlank() || decoded.userCode.isBlank()) {
            throw GatewayNetworkException(
                GatewayNetworkError.MalformedResponse(
                    "Nous Portal device code response omitted required fields.",
                ),
            )
        }
        decoded
    }

    suspend fun pollDeviceToken(
        deviceCode: NousDeviceCodeResponse,
        portalBaseUrl: String = defaultPortalBaseUrl,
    ): NousPortalAccountSession = withContext(ioDispatcher) {
        val valid = requireValidPortalEndpoint(portalBaseUrl)
        val deadlineEpoch = clockEpochSeconds() + maxOf(30L, deviceCode.expiresIn.toLong())
        var currentIntervalS = deviceCode.interval.coerceIn(1, 5).toLong()
        var edgeBackoffS = 0L

        while (clockEpochSeconds() < deadlineEpoch) {
            currentCoroutineContext().ensureActive()
            val formBody = FormBody.Builder()
                .add("grant_type", NousPortalDefaults.GRANT_TYPE_DEVICE_CODE)
                .add("client_id", NousPortalDefaults.DEFAULT_CLIENT_ID)
                .add("device_code", deviceCode.deviceCode)
                .build()
            val request = Request.Builder()
                .url("${valid.normalizedBaseUrl}/api/oauth/token")
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
                .header("Accept", "application/json")
                .post(formBody)
                .build()

            val response = try {
                httpClient.newCall(request).awaitResponse()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                throw GatewayNetworkException(mapThrowableToNetworkError(throwable, valid.host), throwable)
            }

            var retryWaitMs: Long? = null
            var completedSession: NousPortalAccountSession? = null

            response.use { resp ->
                val rawBody = readBoundedUtf8(resp.body?.byteStream())
                if (resp.code == 200) {
                    val tokenResp = decodeOrThrow(NousOAuthTokenResponse.serializer(), rawBody, valid.host)
                    if (tokenResp.accessToken.isBlank()) {
                        throw GatewayNetworkException(
                            GatewayNetworkError.MalformedResponse("Nous Portal response omitted access_token."),
                        )
                    }
                    completedSession = persistTokenResponse(
                        portalBaseUrl = valid.normalizedBaseUrl,
                        tokenResp = tokenResp,
                    )
                } else {
                    val errPayload = decodeErrorOrNull(rawBody)
                    val errCode = errPayload?.error?.trim()?.lowercase().orEmpty()
                    val isEdgeMitigated = resp.code == 403 && !resp.header("x-vercel-mitigated").isNullOrBlank()
                    val isTransient = resp.code == 408 || resp.code == 429 || resp.code >= 500 || isEdgeMitigated

                    when {
                        errCode == "authorization_pending" -> {
                            edgeBackoffS = 0L
                            retryWaitMs = currentIntervalS * 1_000L
                        }
                        errCode == "slow_down" -> {
                            edgeBackoffS = 0L
                            currentIntervalS = minOf(currentIntervalS + 1L, 30L)
                            retryWaitMs = currentIntervalS * 1_000L
                        }
                        isTransient && errCode !in TERMINAL_DEVICE_POLL_CODES -> {
                            val retryAfterS = resp.header("Retry-After")?.trim()?.toLongOrNull()
                            edgeBackoffS = if (retryAfterS != null) {
                                retryAfterS.coerceIn(currentIntervalS, 60L)
                            } else {
                                maxOf(edgeBackoffS * 2L, currentIntervalS * 2L, 5L).coerceAtMost(60L)
                            }
                            retryWaitMs = edgeBackoffS * 1_000L
                        }
                        else -> {
                            val detail = formatOAuthError(errPayload, resp.code)
                            throw GatewayNetworkException(
                                GatewayNetworkError.HttpStatus(
                                    statusCode = resp.code,
                                    detail = detail,
                                ),
                            )
                        }
                    }
                }
            }

            completedSession?.let { return@withContext it }
            val waitMs = retryWaitMs
            if (waitMs != null) {
                val remainingMs = maxOf(0L, (deadlineEpoch - clockEpochSeconds()) * 1_000L)
                if (remainingMs <= 0L) break
                delayFn(minOf(waitMs, remainingMs))
            }
        }

        throw GatewayNetworkException(
            GatewayNetworkError.Timeout("Timed out waiting for Nous Portal sign-in approval."),
        )
    }

    suspend fun refreshPortalToken(
        failedAccessToken: String? = null,
    ): AuthRefreshOutcome = withContext(ioDispatcher) {
        portalRefreshMutex.withLock {
            val current = credentialVault.getNousPortalCredentials()
            if (current == null) {
                return@withLock AuthRefreshOutcome.SessionExpired(
                    detail = "Nous Portal sign-in required.",
                )
            }

            val currentAccess = current.accessToken
            if (!failedAccessToken.isNullOrEmpty() &&
                !currentAccess.isNullOrEmpty() &&
                currentAccess != failedAccessToken
            ) {
                return@withLock AuthRefreshOutcome.Refreshed(
                    accessToken = currentAccess,
                    refreshToken = current.refreshToken.orEmpty(),
                    expiresAtEpochSeconds = current.expiresAtEpochSeconds,
                    provider = CredentialVault.NOUS_PORTAL_PROVIDER,
                    userId = current.userId.orEmpty(),
                )
            }

            val currentRefresh = current.refreshToken?.takeIf { it.isNotBlank() }
            if (currentRefresh == null) {
                credentialVault.clearNousPortalCredentials()
                return@withLock AuthRefreshOutcome.SessionExpired(
                    detail = "Nous Portal session expired; sign in again.",
                )
            }

            val portalUrl = current.portalBaseUrl?.takeIf { it.isNotBlank() } ?: defaultPortalBaseUrl
            val valid = try {
                requireValidPortalEndpoint(portalUrl)
            } catch (secEx: EndpointSecurityException) {
                return@withLock AuthRefreshOutcome.TransientFailure(
                    GatewayNetworkError.EndpointRejected(secEx.reason, secEx.message),
                )
            }

            val formBody = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", NousPortalDefaults.DEFAULT_CLIENT_ID)
                .add("refresh_token", currentRefresh)
                .build()
            val request = Request.Builder()
                .url("${valid.normalizedBaseUrl}/api/oauth/token")
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
                .header("Accept", "application/json")
                .header("x-nous-refresh-token", currentRefresh)
                .post(formBody)
                .build()

            val response = try {
                httpClient.newCall(request).awaitResponse()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                return@withLock AuthRefreshOutcome.TransientFailure(
                    mapThrowableToNetworkError(throwable, valid.host),
                )
            }

            response.use { resp ->
                val rawBody = readBoundedUtf8(resp.body?.byteStream())
                when {
                    resp.code in 200..299 -> {
                        val parsed = try {
                            json.decodeFromString(NousOAuthTokenResponse.serializer(), rawBody)
                        } catch (_: SerializationException) {
                            return@use AuthRefreshOutcome.TransientFailure(
                                GatewayNetworkError.MalformedResponse(
                                    "Malformed Nous Portal token refresh payload.",
                                ),
                            )
                        }
                        if (parsed.accessToken.isBlank()) {
                            return@use AuthRefreshOutcome.TransientFailure(
                                GatewayNetworkError.MalformedResponse(
                                    "Nous Portal refresh response omitted access_token.",
                                ),
                            )
                        }
                        val saved = persistTokenResponse(
                            portalBaseUrl = valid.normalizedBaseUrl,
                            tokenResp = parsed,
                            fallbackRefreshToken = currentRefresh,
                        )
                        AuthRefreshOutcome.Refreshed(
                            accessToken = parsed.accessToken,
                            refreshToken = parsed.refreshToken.ifBlank { currentRefresh },
                            expiresAtEpochSeconds = saved.expiresAtEpochSeconds,
                            provider = CredentialVault.NOUS_PORTAL_PROVIDER,
                            userId = saved.userId,
                        )
                    }

                    resp.code in 300..399 -> AuthRefreshOutcome.TransientFailure(
                        GatewayNetworkError.RedirectRefused(resp.code, resp.header("Location")),
                    )

                    resp.code >= 500 || resp.code == 429 ||
                        (resp.code == 403 && !resp.header("x-vercel-mitigated").isNullOrBlank()) -> {
                        val errPayload = decodeErrorOrNull(rawBody)
                        AuthRefreshOutcome.TransientFailure(
                            GatewayNetworkError.HttpStatus(
                                statusCode = resp.code,
                                detail = formatOAuthError(errPayload, resp.code),
                            ),
                        )
                    }

                    else -> {
                        val errPayload = decodeErrorOrNull(rawBody)
                        val rawCode = errPayload?.error?.trim()?.lowercase().orEmpty()
                        val effectiveCode = rawCode.ifBlank {
                            if (resp.code == 401 || resp.code == 403) "invalid_grant" else ""
                        }
                        if (effectiveCode in TERMINAL_PORTAL_REFRESH_CODES) {
                            credentialVault.clearNousPortalCredentials()
                            val detail = if (effectiveCode == "refresh_token_reused") {
                                "Nous Portal session was invalidated due to refresh token reuse. Sign in again."
                            } else {
                                formatOAuthError(errPayload, resp.code)
                            }
                            AuthRefreshOutcome.SessionExpired(
                                error = effectiveCode,
                                detail = detail,
                            )
                        } else {
                            AuthRefreshOutcome.TransientFailure(
                                GatewayNetworkError.HttpStatus(
                                    statusCode = resp.code,
                                    detail = formatOAuthError(errPayload, resp.code),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    suspend fun discoverCloudAgents(
        orgIdOrSlug: String? = null,
    ): NousCloudDiscoveryResult = withContext(ioDispatcher) {
        val result = executePortalCall { portalBase, accessToken ->
            val baseHttp = "$portalBase/api/agents".toHttpUrl().newBuilder().apply {
                val cleanOrg = orgIdOrSlug?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanOrg != null) {
                    addQueryParameter("org", cleanOrg)
                }
            }.build()
            val request = Request.Builder()
                .url(baseHttp)
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            executeRawPortalStatusAndBody(request, baseHttp.host)
        }

        val (statusCode, rawBody, host) = result
        if (statusCode == 409) {
            val parsed409 = decodeOrThrow(NousPortalAgentsResponse.serializer(), rawBody, host)
            if (parsed409.error == "org_selection_required") {
                val session = getSignedInAccount() ?: throw GatewayNetworkException(
                    GatewayNetworkError.SessionExpired("Nous Portal sign-in required."),
                )
                return@withContext NousCloudDiscoveryResult.NeedsOrgSelection(
                    orgs = parsed409.orgs,
                    account = session,
                )
            }
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 409,
                    detail = parsed409.message ?: parsed409.error ?: "Conflict loading Cloud agents",
                ),
            )
        }

        if (statusCode !in 200..299) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = statusCode,
                    detail = formatOAuthError(decodeErrorOrNull(rawBody), statusCode),
                ),
            )
        }

        val parsed = decodeOrThrow(NousPortalAgentsResponse.serializer(), rawBody, host)
        parsed.org?.let { discoveredOrg ->
            credentialVault.updateNousPortalOrg(
                orgId = discoveredOrg.id,
                orgName = discoveredOrg.displayTitle,
            )
        }
        val session = getSignedInAccount() ?: throw GatewayNetworkException(
            GatewayNetworkError.SessionExpired("Nous Portal sign-in required."),
        )
        NousCloudDiscoveryResult.Ready(
            agents = parsed.agents,
            org = parsed.org,
            account = session,
        )
    }

    suspend fun startCloudAgent(agentId: String): NousCloudAgent = withContext(ioDispatcher) {
        val cleanId = requireValidAgentId(agentId)
        val (statusCode, rawBody, host) = executePortalCall { portalBase, accessToken ->
            val url = "$portalBase/api/agents/$cleanId/start".toHttpUrl()
            val request = Request.Builder()
                .url(url)
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $accessToken")
                .post(EMPTY_BODY)
                .build()
            executeRawPortalStatusAndBody(request, url.host)
        }
        if (statusCode !in 200..299) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = statusCode,
                    detail = formatOAuthError(decodeErrorOrNull(rawBody), statusCode),
                ),
            )
        }
        decodeOrThrow(NousPortalSingleAgentResponse.serializer(), rawBody, host).agent
            ?: throw GatewayNetworkException(
                GatewayNetworkError.MalformedResponse("Nous Portal answered without agent details."),
            )
    }

    suspend fun getCloudAgent(agentId: String): NousCloudAgent = withContext(ioDispatcher) {
        val cleanId = requireValidAgentId(agentId)
        val (statusCode, rawBody, host) = executePortalCall { portalBase, accessToken ->
            val url = "$portalBase/api/agents/$cleanId".toHttpUrl()
            val request = Request.Builder()
                .url(url)
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            executeRawPortalStatusAndBody(request, url.host)
        }
        if (statusCode !in 200..299) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = statusCode,
                    detail = formatOAuthError(decodeErrorOrNull(rawBody), statusCode),
                ),
            )
        }
        decodeOrThrow(NousPortalSingleAgentResponse.serializer(), rawBody, host).agent
            ?: throw GatewayNetworkException(
                GatewayNetworkError.MalformedResponse("Nous Portal answered without agent details."),
            )
    }

    suspend fun mintCloudAgentPass(agentId: String): NousCloudPassResult = withContext(ioDispatcher) {
        val cleanId = requireValidAgentId(agentId)
        val (statusCode, rawBody, host) = executePortalCall { portalBase, accessToken ->
            val url = "$portalBase/api/oauth/token".toHttpUrl()
            val formBody = FormBody.Builder()
                .add("grant_type", NousPortalDefaults.GRANT_TYPE_TOKEN_EXCHANGE)
                .add("client_id", NousPortalDefaults.DEFAULT_CLIENT_ID)
                .add("subject_token", accessToken)
                .add("subject_token_type", NousPortalDefaults.TOKEN_TYPE_ACCESS_TOKEN)
                .add("audience", "agent:$cleanId")
                .build()
            val request = Request.Builder()
                .url(url)
                .withCleartextPolicy(allowPrivateCleartext = allowPrivateCleartextPortal)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $accessToken")
                .post(formBody)
                .build()
            executeRawPortalStatusAndBody(request, url.host)
        }

        if (statusCode == 400 || statusCode == 403 || statusCode == 409) {
            val errPayload = decodeErrorOrNull(rawBody)
            if (errPayload?.error == "unauthorized_client") {
                return@withContext NousCloudPassResult.ExchangeUnsupported(
                    errPayload.errorDescription.ifBlank {
                        errPayload.message.ifBlank { "This Nous Portal host requires gateway sign-in." }
                    },
                )
            }
        }

        if (statusCode !in 200..299) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = statusCode,
                    detail = formatOAuthError(decodeErrorOrNull(rawBody), statusCode),
                ),
            )
        }

        val tokenResp = decodeOrThrow(NousOAuthTokenResponse.serializer(), rawBody, host)
        if (tokenResp.accessToken.isBlank()) {
            throw GatewayNetworkException(
                GatewayNetworkError.MalformedResponse("Machine pass exchange omitted access_token."),
            )
        }
        val claims = decodeNousJwtClaims(tokenResp.accessToken)
        val now = clockEpochSeconds()
        val expiresAt = tokenResp.expiresIn?.let { now + it } ?: claims.expEpochSeconds
        NousCloudPassResult.Minted(
            accessToken = tokenResp.accessToken,
            expiresAtEpochSeconds = expiresAt,
            scope = tokenResp.scope,
        )
    }

    suspend fun mintCloudAgentPassForRefresh(cloudAgentId: String): AuthRefreshOutcome {
        return try {
            when (val result = mintCloudAgentPass(cloudAgentId)) {
                is NousCloudPassResult.Minted -> {
                    val account = getSignedInAccount()
                    AuthRefreshOutcome.Refreshed(
                        accessToken = result.accessToken,
                        refreshToken = "",
                        expiresAtEpochSeconds = result.expiresAtEpochSeconds,
                        provider = CredentialVault.NOUS_CLOUD_PASS_PROVIDER,
                        userId = account?.userId.orEmpty(),
                    )
                }
                is NousCloudPassResult.ExchangeUnsupported -> {
                    AuthRefreshOutcome.SessionExpired(
                        error = "exchange_unsupported",
                        detail = result.message,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (netEx: GatewayNetworkException) {
            when (val err = netEx.error) {
                is GatewayNetworkError.SessionExpired -> AuthRefreshOutcome.SessionExpired(detail = err.detail)
                is GatewayNetworkError.HttpStatus -> if (err.statusCode in setOf(401, 403, 404)) {
                    AuthRefreshOutcome.SessionExpired(detail = err.detail)
                } else {
                    AuthRefreshOutcome.TransientFailure(err)
                }
                else -> AuthRefreshOutcome.TransientFailure(err)
            }
        }
    }

    private suspend fun executePortalCall(
        callFactory: suspend (portalBase: String, accessToken: String) -> Triple<Int, String, String>,
    ): Triple<Int, String, String> {
        var creds = credentialVault.getNousPortalCredentials()
        if (creds == null || !creds.hasAuthCredentials) {
            throw GatewayNetworkException(
                GatewayNetworkError.SessionExpired("Sign in with Nous Portal first."),
            )
        }

        val now = clockEpochSeconds()
        val expiresAtCurrent = creds.expiresAtEpochSeconds
        val nearExpiry = expiresAtCurrent != null && (expiresAtCurrent - now) <= 120L
        var activeToken = creds.accessToken
        if (activeToken.isNullOrBlank() || nearExpiry) {
            when (val refreshed = refreshPortalToken(activeToken)) {
                is AuthRefreshOutcome.Refreshed -> {
                    activeToken = refreshed.accessToken
                    creds = credentialVault.getNousPortalCredentials()
                }
                is AuthRefreshOutcome.SessionExpired -> throw GatewayNetworkException(
                    GatewayNetworkError.SessionExpired(refreshed.detail),
                )
                is AuthRefreshOutcome.TransientFailure -> {
                    if (activeToken.isNullOrBlank()) {
                        throw GatewayNetworkException(refreshed.error)
                    }
                }
            }
        }

        val portalBase = requireValidPortalEndpoint(
            creds?.portalBaseUrl?.takeIf { it.isNotBlank() } ?: defaultPortalBaseUrl,
        ).normalizedBaseUrl
        val resolvedAccessToken: String = activeToken

        val first = callFactory(portalBase, resolvedAccessToken)
        if (first.first != 401) {
            return first
        }

        return when (val refreshed = refreshPortalToken(resolvedAccessToken)) {
            is AuthRefreshOutcome.Refreshed -> callFactory(portalBase, refreshed.accessToken)
            is AuthRefreshOutcome.SessionExpired -> throw GatewayNetworkException(
                GatewayNetworkError.SessionExpired(refreshed.detail),
            )
            is AuthRefreshOutcome.TransientFailure -> throw GatewayNetworkException(refreshed.error)
        }
    }

    private suspend fun persistTokenResponse(
        portalBaseUrl: String,
        tokenResp: NousOAuthTokenResponse,
        fallbackRefreshToken: String? = null,
    ): NousPortalAccountSession {
        val claims = decodeNousJwtClaims(tokenResp.accessToken)
        val now = clockEpochSeconds()
        val expiresAt = tokenResp.expiresIn?.let { now + it } ?: claims.expEpochSeconds
        val resolvedRefresh = tokenResp.refreshToken.takeIf { it.isNotBlank() } ?: fallbackRefreshToken
        val resolvedScope = tokenResp.scope.takeIf { it.isNotBlank() } ?: claims.scope
        credentialVault.saveNousPortalCredentials(
            accessToken = tokenResp.accessToken,
            refreshToken = resolvedRefresh,
            expiresAtEpochSeconds = expiresAt,
            portalBaseUrl = portalBaseUrl,
            userId = claims.sub.ifBlank { null },
            accountLabel = claims.displayLabel.ifBlank { null },
            orgId = claims.orgId.ifBlank { null },
            orgName = null,
            scope = resolvedScope.ifBlank { null },
        )
        return credentialVault.getNousPortalCredentials()?.toAccountSession()
            ?: NousPortalAccountSession(
                portalBaseUrl = portalBaseUrl,
                userId = claims.sub,
                accountLabel = claims.displayLabel.ifBlank { "Nous Portal account" },
                orgId = claims.orgId.ifBlank { null },
                orgName = null,
                scope = resolvedScope,
                expiresAtEpochSeconds = expiresAt,
            )
    }

    private fun MachineCredentials.toAccountSession(): NousPortalAccountSession {
        val claims = accessToken?.let(::decodeNousJwtClaims)
        val resolvedUserId = userId?.takeIf { it.isNotBlank() } ?: claims?.sub.orEmpty()
        val resolvedLabel = accountLabel?.takeIf { it.isNotBlank() }
            ?: claims?.displayLabel?.takeIf { it.isNotBlank() }
            ?: resolvedUserId.ifBlank { "Nous Portal account" }
        return NousPortalAccountSession(
            portalBaseUrl = portalBaseUrl?.takeIf { it.isNotBlank() } ?: defaultPortalBaseUrl,
            userId = resolvedUserId,
            accountLabel = resolvedLabel,
            orgId = orgId?.takeIf { it.isNotBlank() } ?: claims?.orgId?.takeIf { it.isNotBlank() },
            orgName = orgName?.takeIf { it.isNotBlank() },
            scope = scope?.takeIf { it.isNotBlank() } ?: claims?.scope.orEmpty(),
            expiresAtEpochSeconds = expiresAtEpochSeconds ?: claims?.expEpochSeconds,
        )
    }

    private fun requireValidPortalEndpoint(rawUrl: String): EndpointValidationResult.Valid {
        val result = endpointSecurityValidator.validate(rawUrl, allowPrivateCleartextPortal)
        return when (result) {
            is EndpointValidationResult.Valid -> result
            is EndpointValidationResult.Invalid -> throw GatewayNetworkException(
                GatewayNetworkError.EndpointRejected(result.reason, result.message),
            )
        }
    }

    private fun requireValidAgentId(agentId: String): String {
        val trimmed = agentId.trim()
        if (!AGENT_ID_REGEX.matches(trimmed)) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(400, "Invalid Hermes Cloud agent id."),
            )
        }
        return trimmed
    }

    private suspend fun executePortalRequestExpectSuccess(
        request: Request,
        host: String,
    ): String {
        val (code, rawBody, _) = executeRawPortalStatusAndBody(request, host)
        if (code !in 200..299) {
            throw GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = code,
                    detail = formatOAuthError(decodeErrorOrNull(rawBody), code),
                ),
            )
        }
        return rawBody
    }

    private suspend fun executeRawPortalStatusAndBody(
        request: Request,
        host: String,
    ): Triple<Int, String, String> {
        val response = try {
            httpClient.newCall(request).awaitResponse()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (throwable: Throwable) {
            throw GatewayNetworkException(mapThrowableToNetworkError(throwable, host), throwable)
        }

        return response.use { resp ->
            val rawBody = readBoundedUtf8(resp.body?.byteStream())
            if (resp.code in 300..399) {
                throw GatewayNetworkException(
                    GatewayNetworkError.RedirectRefused(resp.code, resp.header("Location")),
                )
            }
            Triple(resp.code, rawBody, host)
        }
    }

    private fun <T> decodeOrThrow(
        serializer: kotlinx.serialization.KSerializer<T>,
        rawBody: String,
        host: String,
    ): T = try {
        json.decodeFromString(serializer, rawBody)
    } catch (serEx: SerializationException) {
        throw GatewayNetworkException(
            GatewayNetworkError.MalformedResponse("Unexpected response from '$host'."),
            serEx,
        )
    }

    private fun decodeErrorOrNull(rawBody: String): NousOAuthErrorResponse? {
        if (rawBody.isBlank()) return null
        return runCatching {
            json.decodeFromString(NousOAuthErrorResponse.serializer(), rawBody)
        }.getOrNull()
    }

    private fun formatOAuthError(err: NousOAuthErrorResponse?, statusCode: Int): String {
        val desc = err?.errorDescription?.trim()?.takeIf { it.isNotEmpty() }
            ?: err?.message?.trim()?.takeIf { it.isNotEmpty() }
            ?: err?.error?.trim()?.takeIf { it.isNotEmpty() }
        return desc ?: "Nous Portal returned HTTP $statusCode."
    }

    private fun readBoundedUtf8(input: InputStream?): String {
        if (input == null) return ""
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (total < MAX_RESPONSE_BYTES) {
            val n = input.read(buf, 0, minOf(buf.size, MAX_RESPONSE_BYTES - total))
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    companion object {
        private val AGENT_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")
        private val EMPTY_BODY: RequestBody = ByteArray(0).toRequestBody(null)
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private val TERMINAL_DEVICE_POLL_CODES = setOf(
            "access_denied",
            "expired_token",
            "invalid_grant",
            "unauthorized_client",
            "invalid_client",
        )
        private val TERMINAL_PORTAL_REFRESH_CODES = setOf(
            "invalid_grant",
            "refresh_token_reused",
            "invalid_token",
            "unauthorized_client",
            "session_expired",
        )
    }
}
