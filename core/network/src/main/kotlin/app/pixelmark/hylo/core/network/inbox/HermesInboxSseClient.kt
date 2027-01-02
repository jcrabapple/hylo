package app.pixelmark.hylo.core.network.inbox

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.demo.DemoOfflineBlockedException
import app.pixelmark.hylo.core.network.withCleartextPolicy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Classifies server-pushed sync hints received on `GET /api/events`.
 */
enum class InboxSyncHintKind {
    SYNC,
    RULES,
    NOTIFICATION,
    OTHER,
}

/**
 * Typed Server-Sent Events emitted by [HermesInboxSseClient].
 */
sealed interface HermesInboxSseEvent {
    data class Connected(
        val rulesVersion: Int? = null,
        val cursor: Long? = null,
        val rev: Long? = null,
        val now: Double? = null,
    ) : HermesInboxSseEvent

    data class SyncHint(
        val kind: InboxSyncHintKind,
        val rev: Long? = null,
        val rulesVersion: Int? = null,
        val eventId: Long? = null,
        val notification: InboxNotificationEventDto? = null,
        val eventType: String = "",
        val rawData: String = "",
    ) : HermesInboxSseEvent

    data class Ping(
        val comment: String = "ping",
    ) : HermesInboxSseEvent

    data class Error(
        val cause: HermesInboxApiException,
        val message: String = cause.message.orEmpty(),
    ) : HermesInboxSseEvent

    data class Disconnected(
        val reason: String? = null,
    ) : HermesInboxSseEvent
}

/**
 * Lightweight OkHttp SSE client for `GET /api/events`.
 *
 * Tolerates `hermes-inbox`'s 25-second `: ping` keepalive cadence (default read timeout 45s) while
 * bounding half-open socket hangs and cancelling the in-flight HTTP call cleanly when the
 * collecting coroutine is cancelled.
 */
class HermesInboxSseClient(
    private val config: InboxServerConfig? = null,
    private val baseOkHttpClient: OkHttpClient = OkHttpClient(),
    private val dns: Dns = baseOkHttpClient.dns,
    private val readTimeoutMs: Long = DEFAULT_SSE_READ_TIMEOUT_MS,
) {
    fun withConfig(serverConfig: InboxServerConfig): HermesInboxSseClient =
        HermesInboxSseClient(
            config = serverConfig,
            baseOkHttpClient = baseOkHttpClient,
            dns = dns,
            readTimeoutMs = readTimeoutMs,
        )

    fun observeEvents(
        lastEventId: Long? = null,
        serverConfig: InboxServerConfig? = null,
    ): Flow<HermesInboxSseEvent> = flow {
        val resolved = serverConfig ?: config
            ?: throw IllegalStateException("HermesInboxSseClient requires an InboxServerConfig")

        val baseTrimmed = resolved.baseUrl.trim().trimEnd('/')
        val baseHttpUrl = baseTrimmed.toHttpUrlOrNull()
        if (baseHttpUrl == null) {
            val err = HermesInboxApiException.SecurityBlocked("Malformed Hermes Inbox URL: $baseTrimmed")
            emit(HermesInboxSseEvent.Error(err))
            emit(HermesInboxSseEvent.Disconnected(reason = err.message))
            return@flow
        }

        val url = baseHttpUrl.newBuilder()
            .addPathSegment("api")
            .addPathSegment("events")
            .build()

        if (DemoModeConstants.isDemoHost(url.host)) {
            emit(
                HermesInboxSseEvent.Connected(
                    rulesVersion = 1,
                    cursor = 5003L,
                    rev = 10L,
                    now = System.currentTimeMillis() / 1_000.0,
                ),
            )
            awaitCancellation()
        }

        try {
            InboxTailscaleSecurityPolicy.validateUrl(
                rawUrl = url.toString(),
                allowInsecureLanHttp = resolved.allowInsecureLanHttp,
            )
        } catch (secEx: InboxSecurityPolicyException) {
            val err = HermesInboxApiException.SecurityBlocked(
                message = secEx.message ?: "SSE request blocked by security policy",
                cause = secEx,
            )
            emit(HermesInboxSseEvent.Error(err))
            emit(HermesInboxSseEvent.Disconnected(reason = err.message))
            return@flow
        }

        val requestBuilder = Request.Builder()
            .url(url)
            .withCleartextPolicy(resolved.allowInsecureLanHttp)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-store")
        resolved.bearerToken?.takeIf { it.isNotBlank() }?.let { token ->
            requestBuilder.header("Authorization", "Bearer $token")
        }
        if (url.isHttps) {
            resolved.cfAccessClientId?.takeIf { it.isNotBlank() }?.let { id ->
                requestBuilder.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_ID_HEADER, id)
            }
            resolved.cfAccessClientSecret?.takeIf { it.isNotBlank() }?.let { secret ->
                requestBuilder.header(InboxTailscaleSecurityPolicy.CF_ACCESS_CLIENT_SECRET_HEADER, secret)
            }
        }
        if (lastEventId != null && lastEventId > 0) {
            requestBuilder.header("Last-Event-ID", lastEventId.toString())
        }

        val streamClient = buildHardenedInboxOkHttpClient(
            baseClient = baseOkHttpClient,
            allowInsecureLanHttp = resolved.allowInsecureLanHttp,
            dns = dns,
        ).newBuilder()
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .build()

        val call = streamClient.newCall(requestBuilder.build())
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            call.cancel()
        }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val body = runCatching {
                        val src = response.body?.source() ?: return@runCatching ""
                        src.request(MAX_SSE_ERROR_BYTES.toLong() + 1L)
                        val take = minOf(src.buffer.size, MAX_SSE_ERROR_BYTES.toLong())
                        src.buffer.readUtf8(take)
                    }.getOrDefault("")
                    val apiException = when (response.code) {
                        401 -> HermesInboxApiException.Unauthorized(
                            responseBody = body,
                            message = "Unauthorized (HTTP 401): ${body.ifBlank { response.message }}",
                        )
                        403 -> HermesInboxApiException.Forbidden(
                            responseBody = body,
                            message = "Forbidden (HTTP 403): ${body.ifBlank { response.message }}",
                        )
                        else -> HermesInboxApiException.HttpError(
                            statusCode = response.code,
                            responseBody = body,
                            message = "HTTP ${response.code}: ${body.ifBlank { response.message }}",
                        )
                    }
                    emit(HermesInboxSseEvent.Error(apiException))
                    emit(HermesInboxSseEvent.Disconnected(reason = apiException.message))
                    return@use
                }

                val source = response.body?.source()
                if (source == null) {
                    emit(HermesInboxSseEvent.Disconnected(reason = "Empty SSE response body"))
                    return@use
                }

                var eventType = "message"
                var eventId: String? = null
                val dataBuffer = StringBuilder()
                var skipOversizedFrame = false

                while (currentCoroutineContext().isActive) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.isEmpty() -> {
                            if (!skipOversizedFrame && dataBuffer.isNotEmpty()) {
                                val parsed = parseFrame(
                                    eventType = eventType,
                                    eventId = eventId,
                                    rawData = dataBuffer.toString(),
                                )
                                emit(parsed)
                            }
                            dataBuffer.setLength(0)
                            skipOversizedFrame = false
                            eventType = "message"
                            eventId = null
                        }
                        line.startsWith(":") -> {
                            val comment = line.removePrefix(":").trim()
                            emit(HermesInboxSseEvent.Ping(comment = comment.ifEmpty { "ping" }))
                        }
                        line.startsWith("event:") -> {
                            eventType = line.removePrefix("event:").trim()
                        }
                        line.startsWith("id:") -> {
                            eventId = line.removePrefix("id:").trim()
                        }
                        line.startsWith("data:") -> {
                            if (!skipOversizedFrame) {
                                val chunk = line.removePrefix("data:").trimStart()
                                val extra = if (dataBuffer.isNotEmpty()) 1 else 0
                                if (dataBuffer.length + extra + chunk.length > MAX_SSE_EVENT_BYTES) {
                                    dataBuffer.setLength(0)
                                    skipOversizedFrame = true
                                } else {
                                    if (extra > 0) dataBuffer.append('\n')
                                    dataBuffer.append(chunk)
                                }
                            }
                        }
                    }
                }

                if (currentCoroutineContext().isActive) {
                    emit(HermesInboxSseEvent.Disconnected(reason = "Stream closed by server"))
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            if (!currentCoroutineContext().isActive) {
                throw CancellationException("SSE stream cancelled").apply { initCause(throwable) }
            }
            val mapped = mapInboxNetworkException(throwable)
            emit(HermesInboxSseEvent.Error(mapped))
            emit(HermesInboxSseEvent.Disconnected(reason = mapped.message))
        } finally {
            cancelHandle?.dispose()
            call.cancel()
        }
    }.flowOn(Dispatchers.IO)

    private fun parseFrame(
        eventType: String,
        eventId: String?,
        rawData: String,
    ): HermesInboxSseEvent {
        val parsedJson = runCatching {
            HermesInboxJson.decodeFromString(JsonObject.serializer(), rawData)
        }.getOrNull()

        return when (eventType) {
            "hello" -> HermesInboxSseEvent.Connected(
                rulesVersion = (parsedJson?.get("rules_version") as? JsonPrimitive)?.intOrNull,
                cursor = (parsedJson?.get("cursor") as? JsonPrimitive)?.longOrNull,
                rev = (parsedJson?.get("rev") as? JsonPrimitive)?.longOrNull,
                now = (parsedJson?.get("now") as? JsonPrimitive)?.doubleOrNull,
            )
            "sync" -> HermesInboxSseEvent.SyncHint(
                kind = InboxSyncHintKind.SYNC,
                rev = (parsedJson?.get("rev") as? JsonPrimitive)?.longOrNull,
                eventId = eventId?.toLongOrNull(),
                eventType = eventType,
                rawData = rawData,
            )
            "rules" -> HermesInboxSseEvent.SyncHint(
                kind = InboxSyncHintKind.RULES,
                rulesVersion = (parsedJson?.get("version") as? JsonPrimitive)?.intOrNull,
                eventId = eventId?.toLongOrNull(),
                eventType = eventType,
                rawData = rawData,
            )
            "notification" -> {
                val notification = runCatching {
                    HermesInboxJson.decodeFromString(InboxNotificationEventDto.serializer(), rawData)
                }.getOrNull()
                HermesInboxSseEvent.SyncHint(
                    kind = InboxSyncHintKind.NOTIFICATION,
                    eventId = eventId?.toLongOrNull() ?: notification?.id,
                    notification = notification,
                    eventType = eventType,
                    rawData = rawData,
                )
            }
            else -> HermesInboxSseEvent.SyncHint(
                kind = InboxSyncHintKind.OTHER,
                eventId = eventId?.toLongOrNull(),
                eventType = eventType,
                rawData = rawData,
            )
        }
    }

    companion object {
        /**
         * Server emits `: ping` every 25s; 45s tolerates keepalive jitter while still detecting
         * dead half-open TCP connections cleanly.
         */
        const val DEFAULT_SSE_READ_TIMEOUT_MS: Long = 45_000L
        internal const val MAX_SSE_ERROR_BYTES: Int = 64 * 1024
        internal const val MAX_SSE_EVENT_BYTES: Int = 256 * 1024
    }
}
