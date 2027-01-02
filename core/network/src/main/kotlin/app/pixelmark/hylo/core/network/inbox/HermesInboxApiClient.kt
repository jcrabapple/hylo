package app.pixelmark.hylo.core.network.inbox

import app.pixelmark.hylo.core.network.withCleartextPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Connection and authentication settings for a paired Hermes Inbox server.
 */
data class InboxServerConfig(
    val baseUrl: String,
    val bearerToken: String? = null,
    val cfAccessClientId: String? = null,
    val cfAccessClientSecret: String? = null,
    val allowInsecureLanHttp: Boolean = false,
) {
    override fun toString(): String = buildString {
        append("InboxServerConfig(baseUrl=").append(baseUrl)
        append(", bearerToken=").append(if (bearerToken.isNullOrBlank()) "null" else "<redacted>")
        append(", cfAccessClientId=").append(if (cfAccessClientId.isNullOrBlank()) "null" else cfAccessClientId)
        append(", cfAccessClientSecret=").append(if (cfAccessClientSecret.isNullOrBlank()) "null" else "<redacted>")
        append(", allowInsecureLanHttp=").append(allowInsecureLanHttp)
        append(')')
    }
}

/**
 * Typed exception hierarchy for Hermes Inbox REST and SSE operations.
 */
sealed class HermesInboxApiException(
    message: String,
    cause: Throwable? = null,
) : IOException(InboxSecretRedactor.redact(message), cause) {

    class Unauthorized(
        val responseBody: String = "",
        message: String = "Unauthorized (HTTP 401)",
    ) : HermesInboxApiException(message)

    class Forbidden(
        val responseBody: String = "",
        message: String = "Forbidden (HTTP 403)",
    ) : HermesInboxApiException(message)

    class HttpError(
        val statusCode: Int,
        val responseBody: String = "",
        message: String = "HTTP $statusCode: ${responseBody.ifBlank { "Request failed" }}",
    ) : HermesInboxApiException(message)

    class SecurityBlocked(
        message: String,
        val cloudflareAccessLocation: String? = null,
        cause: Throwable? = null,
    ) : HermesInboxApiException(message, cause)

    class NetworkError(
        message: String,
        cause: Throwable? = null,
    ) : HermesInboxApiException(message, cause)
}

/**
 * OkHttp + `kotlinx.serialization` client for the `hermes-inbox` v2.7+ HTTP API (GET/POST).
 *
 * Enforces `followRedirects(false)`, pre/post-DNS RFC1918 + Tailscale CGNAT + loopback cleartext
 * guards via [InboxTailscaleSecurityPolicy], and HTTPS-only `CF-Access` headers.
 */
class HermesInboxApiClient(
    private val config: InboxServerConfig? = null,
    private val baseOkHttpClient: OkHttpClient = OkHttpClient(),
    private val dns: Dns = baseOkHttpClient.dns,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val strictHttpClient: OkHttpClient by lazy {
        buildHardenedInboxOkHttpClient(
            baseClient = baseOkHttpClient,
            allowInsecureLanHttp = false,
            dns = dns,
        )
    }

    private val lanHttpClient: OkHttpClient by lazy {
        buildHardenedInboxOkHttpClient(
            baseClient = baseOkHttpClient,
            allowInsecureLanHttp = true,
            dns = dns,
        )
    }

    /**
     * Returns a client bound to [serverConfig] sharing the same underlying OkHttp connection pool.
     */
    fun withConfig(serverConfig: InboxServerConfig): HermesInboxApiClient =
        HermesInboxApiClient(
            config = serverConfig,
            baseOkHttpClient = baseOkHttpClient,
            dns = dns,
        )

    suspend fun pair(
        baseUrl: String,
        pairCode: String,
        deviceName: String,
        allowInsecureLanHttp: Boolean = false,
        cfAccessId: String? = null,
        cfAccessSecret: String? = null,
        deviceId: String? = null,
        appVersion: String? = null,
        tz: String? = null,
    ): InboxPairResponse {
        val cleanCredential = pairCode.trim()
        val isSingleUsePairCode = cleanCredential.startsWith("hp_")

        suspend fun executePair(
            bearerToken: String?,
            bodyPairCode: String?,
        ): InboxPairResponse {
            val pairConfig = InboxServerConfig(
                baseUrl = baseUrl,
                bearerToken = bearerToken,
                cfAccessClientId = cfAccessId,
                cfAccessClientSecret = cfAccessSecret,
                allowInsecureLanHttp = allowInsecureLanHttp,
            )
            val payload = HermesInboxJson.encodeToString(
                InboxPairRequest.serializer(),
                InboxPairRequest(
                    id = deviceId,
                    name = deviceName,
                    platform = "android",
                    appVersion = appVersion,
                    tz = tz,
                    pairCode = bodyPairCode,
                ),
            )
            return postJson(
                pathSegments = listOf("api", "devices", "pair"),
                bodyJson = payload,
                serializer = InboxPairResponse.serializer(),
                serverConfig = pairConfig,
            )
        }

        if (isSingleUsePairCode) {
            return executePair(bearerToken = null, bodyPairCode = cleanCredential)
        }

        // Non-hp_ credential: treat as Hermes Inbox master / web login token first, which
        // POST /api/devices/pair exchanges once for a scoped, revocable device token (hi_...).
        // If rejected with 401 and not already a device token, fall back once to body pair_code.
        return try {
            executePair(bearerToken = cleanCredential, bodyPairCode = null)
        } catch (unauth: HermesInboxApiException.Unauthorized) {
            if (cleanCredential.startsWith("hi_")) {
                throw unauth
            }
            try {
                executePair(bearerToken = null, bodyPairCode = cleanCredential)
            } catch (_: HermesInboxApiException.Unauthorized) {
                throw unauth
            }
        }
    }

    suspend fun getSummary(
        serverConfig: InboxServerConfig? = null,
    ): InboxSummaryResponse = get(
        pathSegments = listOf("api", "summary"),
        serializer = InboxSummaryResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun getItemDetail(
        itemId: Long,
        serverConfig: InboxServerConfig? = null,
    ): InboxItemDetailDto = get(
        pathSegments = listOf("api", "items", itemId.toString()),
        serializer = InboxItemDetailDto.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun mutateItem(
        itemId: Long,
        request: InboxMutationRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "items", itemId.toString()),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun bulkMutate(
        request: InboxBulkMutationRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "bulk"),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun getAutoArchiveSettings(
        serverConfig: InboxServerConfig? = null,
    ): InboxAutoArchiveSettingsResponse = get(
        pathSegments = listOf("api", "settings", "auto-archive"),
        serializer = InboxAutoArchiveSettingsResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun sync(
        sinceRev: Long,
        limit: Int = 200,
        serverConfig: InboxServerConfig? = null,
    ): InboxSyncResponse = get(
        pathSegments = listOf("api", "sync"),
        serializer = InboxSyncResponse.serializer(),
        query = mapOf(
            "since_rev" to sinceRev.toString(),
            "limit" to limit.toString(),
        ),
        serverConfig = serverConfig,
    )

    suspend fun getJobs(
        jobClass: String? = null,
        profile: String? = null,
        mode: String? = null,
        queryText: String? = null,
        serverConfig: InboxServerConfig? = null,
    ): InboxJobsResponse = get(
        pathSegments = listOf("api", "jobs"),
        serializer = InboxJobsResponse.serializer(),
        query = mapOf(
            "class" to jobClass,
            "profile" to profile,
            "mode" to mode,
            "q" to queryText,
        ),
        serverConfig = serverConfig,
    )

    suspend fun getRules(
        serverConfig: InboxServerConfig? = null,
    ): InboxRulesResponse = get(
        pathSegments = listOf("api", "rules"),
        serializer = InboxRulesResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun updateRules(
        request: InboxRulesUpdateRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "rules", "global"),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun setJobRule(
        profile: String,
        jobId: String,
        request: InboxJobRuleUpdateRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "rules", "jobs", profile, jobId),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun muteAll(
        request: InboxMuteRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "rules", "mute-all"),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun setDnd(
        request: InboxDndRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "rules", "dnd"),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun updateSchedule(
        scheduleId: Int,
        request: InboxScheduleUpdateRequest,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "rules", "schedules", scheduleId.toString()),
        bodyJson = request.toJsonObject().toString(),
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun flushDigest(
        serverConfig: InboxServerConfig? = null,
    ): InboxDigestFlushResponse = postJson(
        pathSegments = listOf("api", "rules", "digest", "flush"),
        bodyJson = "{}",
        serializer = InboxDigestFlushResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun getNotifications(
        since: Long = 0,
        limit: Int = 100,
        decision: String? = null,
        serverConfig: InboxServerConfig? = null,
    ): InboxNotificationsResponse = get(
        pathSegments = listOf("api", "notifications"),
        serializer = InboxNotificationsResponse.serializer(),
        query = mapOf(
            "since" to since.toString(),
            "limit" to limit.toString(),
            "decision" to decision,
        ),
        serverConfig = serverConfig,
    )

    suspend fun registerPush(
        deviceId: String,
        push: InboxPushRegistrationRequest?,
        settings: Map<String, JsonElement>? = null,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse {
        val body = buildJsonObject {
            if (push == null) {
                put("push", JsonNull)
            } else {
                put(
                    "push",
                    HermesInboxJson.encodeToJsonElement(
                        InboxPushRegistrationRequest.serializer(),
                        push,
                    ),
                )
            }
            if (settings != null) {
                put("settings", JsonObject(settings))
            }
        }
        return postJson(
            pathSegments = listOf("api", "devices", deviceId),
            bodyJson = body.toString(),
            serializer = InboxOkResponse.serializer(),
            serverConfig = serverConfig,
        )
    }

    suspend fun revokeDevice(
        deviceId: String,
        serverConfig: InboxServerConfig? = null,
    ): InboxOkResponse = postJson(
        pathSegments = listOf("api", "devices", deviceId, "revoke"),
        bodyJson = "{}",
        serializer = InboxOkResponse.serializer(),
        serverConfig = serverConfig,
    )

    suspend fun triggerReindex(
        serverConfig: InboxServerConfig? = null,
    ): InboxReindexResponse = postJson(
        pathSegments = listOf("api", "reindex"),
        bodyJson = "{}",
        serializer = InboxReindexResponse.serializer(),
        serverConfig = serverConfig,
    )

    private fun resolveConfig(override: InboxServerConfig?): InboxServerConfig =
        override ?: config
            ?: throw IllegalStateException("HermesInboxApiClient requires an InboxServerConfig")

    private fun clientFor(resolvedConfig: InboxServerConfig): OkHttpClient =
        if (resolvedConfig.allowInsecureLanHttp) lanHttpClient else strictHttpClient

    private fun buildRequest(
        resolvedConfig: InboxServerConfig,
        pathSegments: List<String>,
        query: Map<String, String?> = emptyMap(),
    ): Request.Builder {
        val baseTrimmed = resolvedConfig.baseUrl.trim().trimEnd('/')
        val baseHttpUrl = baseTrimmed.toHttpUrlOrNull()
            ?: throw HermesInboxApiException.SecurityBlocked(
                message = "Malformed Hermes Inbox URL: $baseTrimmed",
            )

        val urlBuilder = baseHttpUrl.newBuilder()
        for (segment in pathSegments) {
            urlBuilder.addPathSegment(segment)
        }
        for ((key, value) in query) {
            if (value != null) {
                urlBuilder.addQueryParameter(key, value)
            }
        }
        val url = urlBuilder.build()

        try {
            InboxTailscaleSecurityPolicy.validateUrl(
                rawUrl = url.toString(),
                allowInsecureLanHttp = resolvedConfig.allowInsecureLanHttp,
            )
        } catch (securityEx: InboxSecurityPolicyException) {
            throw HermesInboxApiException.SecurityBlocked(
                message = securityEx.message ?: "Request blocked by security policy",
                cause = securityEx,
            )
        }

        val builder = Request.Builder()
            .url(url)
            .withCleartextPolicy(resolvedConfig.allowInsecureLanHttp)
        resolvedConfig.bearerToken?.takeIf { it.isNotBlank() }?.let { token ->
            builder.header("Authorization", "Bearer $token")
        }
        if (url.isHttps) {
            resolvedConfig.cfAccessClientId?.takeIf { it.isNotBlank() }?.let { id ->
                builder.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_ID_HEADER, id)
            }
            resolvedConfig.cfAccessClientSecret?.takeIf { it.isNotBlank() }?.let { secret ->
                builder.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_SECRET_HEADER, secret)
            }
        }
        return builder
    }

    private suspend fun <T> get(
        pathSegments: List<String>,
        serializer: KSerializer<T>,
        query: Map<String, String?> = emptyMap(),
        serverConfig: InboxServerConfig? = null,
    ): T {
        val resolved = resolveConfig(serverConfig)
        val request = buildRequest(resolved, pathSegments, query).get().build()
        return execute(resolved, request, serializer)
    }

    private suspend fun <T> postJson(
        pathSegments: List<String>,
        bodyJson: String,
        serializer: KSerializer<T>,
        serverConfig: InboxServerConfig? = null,
    ): T {
        val resolved = resolveConfig(serverConfig)
        val request = buildRequest(resolved, pathSegments)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .build()
        return execute(resolved, request, serializer)
    }

    private suspend fun <T> execute(
        resolvedConfig: InboxServerConfig,
        request: Request,
        serializer: KSerializer<T>,
    ): T {
        val httpClient = clientFor(resolvedConfig)
        return try {
            val (code, message, rawBody) = httpClient.newCall(request).awaitResponse()
            when {
                code == 401 -> throw HermesInboxApiException.Unauthorized(
                    responseBody = rawBody,
                    message = "Unauthorized (HTTP 401): ${rawBody.ifBlank { message }}",
                )
                code == 403 -> throw HermesInboxApiException.Forbidden(
                    responseBody = rawBody,
                    message = "Forbidden (HTTP 403): ${rawBody.ifBlank { message }}",
                )
                code !in 200..299 -> throw HermesInboxApiException.HttpError(
                    statusCode = code,
                    responseBody = rawBody,
                    message = "HTTP $code: ${rawBody.ifBlank { message }}",
                )
                else -> HermesInboxJson.decodeFromString(serializer, rawBody)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (apiEx: HermesInboxApiException) {
            throw apiEx
        } catch (serializationEx: SerializationException) {
            throw HermesInboxApiException.NetworkError(
                message = "Invalid Hermes Inbox JSON response: ${serializationEx.message}",
                cause = serializationEx,
            )
        } catch (throwable: Throwable) {
            throw mapInboxNetworkException(throwable)
        }
    }

    private suspend fun Call.awaitResponse(): Triple<Int, String, String> =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use { resp ->
                                val raw = readBoundedUtf8(resp, MAX_INBOX_JSON_BYTES)
                                if (continuation.isActive) {
                                    continuation.resume(Triple(resp.code, resp.message, raw))
                                }
                            }
                        } catch (ioEx: IOException) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(ioEx)
                            }
                        }
                    }
                },
            )
        }

    companion object {
        internal const val MAX_INBOX_JSON_BYTES: Int = 4 * 1024 * 1024
    }
}

internal fun readBoundedUtf8(response: Response, maxBytes: Int): String {
    val body = response.body ?: return ""
    val source = body.source()
    val buffer = okio.Buffer()
    var total = 0L
    val chunkSize = 8_192L
    while (true) {
        val read = source.read(buffer, chunkSize)
        if (read == -1L) break
        total += read
        if (total > maxBytes) {
            throw IOException("Hermes Inbox response exceeded ${maxBytes / (1024 * 1024)} MiB limit")
        }
    }
    return buffer.readUtf8()
}

internal fun mapInboxNetworkException(throwable: Throwable): HermesInboxApiException {
    if (throwable is HermesInboxApiException) return throwable
    findCause<InboxCloudflareAccessRequiredException>(throwable)?.let { cfEx ->
        return HermesInboxApiException.SecurityBlocked(
            message = cfEx.message ?: "Cloudflare Access authentication required",
            cloudflareAccessLocation = cfEx.location,
            cause = cfEx,
        )
    }
    findCause<InboxSecurityPolicyException>(throwable)?.let { secEx ->
        return HermesInboxApiException.SecurityBlocked(
            message = secEx.message ?: "Request blocked by security policy",
            cause = secEx,
        )
    }
    return HermesInboxApiException.NetworkError(
        message = throwable.message ?: "Network error",
        cause = throwable,
    )
}

private inline fun <reified T : Throwable> findCause(throwable: Throwable?): T? {
    var cursor = throwable
    var depth = 0
    while (cursor != null && depth < 8) {
        if (cursor is T) return cursor
        for (suppressed in cursor.suppressed) {
            if (suppressed is T) return suppressed
        }
        cursor = cursor.cause
        depth++
    }
    return null
}
