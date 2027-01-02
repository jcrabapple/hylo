package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.protocol.CanonicalListParams
import app.pixelmark.hylo.core.protocol.CanonicalListResult
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.SessionArchiveParams
import app.pixelmark.hylo.core.protocol.SessionArchiveResult
import app.pixelmark.hylo.core.protocol.SessionInfoParams
import app.pixelmark.hylo.core.protocol.SessionInfoResult
import app.pixelmark.hylo.core.protocol.SessionMutateParams
import app.pixelmark.hylo.core.protocol.SessionMutateResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.util.UUID

sealed interface SessionInfoProbeOutcome {
    data class Found(
        val result: SessionInfoResult,
        val profileRejected: Boolean = false,
    ) : SessionInfoProbeOutcome

    data object MethodNotFound : SessionInfoProbeOutcome

    data class Failed(val error: Throwable) : SessionInfoProbeOutcome
}

/**
 * Shared optimistic-concurrency `session.mutate` helper retrying up to [maxRetries] times
 * on `revision_conflict` / `stale_generation` using fresh server-supplied revision metadata.
 */
suspend fun GatewaySessionEngine.mutateSessionWithConflictRetry(
    machineId: String,
    profileName: String,
    sessionId: String,
    operation: String,
    payload: JsonObject,
    includeGeneration: Boolean = false,
    maxRetries: Int = 3,
    initialRevision: Long? = null,
    initialGeneration: Long? = null,
): SessionMutateResult {
    val boundedRetries = maxRetries.coerceAtLeast(0)
    suspend fun sendOnce(expectedRevision: Long, expectedGeneration: Long?): SessionMutateResult =
        sendRpc(
            machineId = machineId,
            method = GatewayMethods.SESSION_MUTATE,
            params = SessionMutateParams(
                sessionId = sessionId,
                requestId = UUID.randomUUID().toString(),
                expectedRevision = expectedRevision,
                operation = operation,
                payload = payload,
                expectedGeneration = expectedGeneration,
                profile = profileName,
            ),
        )

    val cachedRevision = getCachedSessionRevision(
        machineId = machineId,
        profileName = profileName,
        sessionId = sessionId,
    )
    var expectedRevision = initialRevision ?: cachedRevision?.revision ?: 0L
    var expectedGeneration: Long? = if (includeGeneration) {
        initialGeneration ?: cachedRevision?.executionGeneration ?: 0L
    } else {
        null
    }
    var attempt = 0
    while (true) {
        try {
            return sendOnce(
                expectedRevision = expectedRevision,
                expectedGeneration = expectedGeneration,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            val reason = rpcEx.canonicalErrorReason()
            if (attempt >= boundedRetries || (reason != "revision_conflict" && reason != "stale_generation")) {
                throw rpcEx
            }
            val errorData = rpcEx.rpcError.data as? JsonObject
            val freshRevision = (errorData?.get("revision") as? JsonPrimitive)?.longOrNull
            val freshGeneration = (errorData?.get("execution_generation") as? JsonPrimitive)?.longOrNull
            if (freshRevision != null && (!includeGeneration || freshGeneration != null)) {
                expectedRevision = freshRevision
                expectedGeneration = if (includeGeneration) freshGeneration else null
                attempt++
            } else {
                throw rpcEx
            }
        }
    }
}

/**
 * Archives or unarchives a session via canonical `session.mutate(operation = "archive")` with
 * conflict retries, falling back to legacy `session.archive` only when the server returns `-32601`.
 */
suspend fun GatewaySessionEngine.mutateSessionArchiveWithRetry(
    machineId: String,
    profileName: String,
    sessionId: String,
    archived: Boolean,
    maxRetries: Int = 3,
    initialRevision: Long? = null,
    initialGeneration: Long? = null,
): Boolean = try {
    mutateSessionWithConflictRetry(
        machineId = machineId,
        profileName = profileName,
        sessionId = sessionId,
        operation = "archive",
        payload = JsonObject(mapOf("archived" to JsonPrimitive(archived))),
        includeGeneration = false,
        maxRetries = maxRetries,
        initialRevision = initialRevision,
        initialGeneration = initialGeneration,
    )
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
    if (rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
        try {
            sendRpc<SessionArchiveParams, SessionArchiveResult>(
                machineId = machineId,
                method = GatewayMethods.SESSION_ARCHIVE,
                params = SessionArchiveParams(
                    sessionId = sessionId,
                    archived = archived,
                    profile = profileName,
                ),
            )
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    } else {
        false
    }
} catch (_: Throwable) {
    false
}

/**
 * Lists sessions using canonical `session.list` parameters, transparently falling back to
 * legacy stock Hermes `session.list` arguments if the server rejects newer fields with `extra_forbid`.
 */
suspend fun GatewaySessionEngine.listSessionsWithLegacyFallback(
    machineId: String,
    params: CanonicalListParams,
): CanonicalListResult = try {
    sendRpc<CanonicalListParams, CanonicalListResult>(
        machineId = machineId,
        method = GatewayMethods.SESSION_LIST,
        params = params,
    )
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (err: GatewaySessionEngine.GatewayRpcException) {
    val hasModernParams = params.scope != null ||
        params.picker != null ||
        params.query != null ||
        params.cursor != null
    val isExtraInput = hasModernParams && err.isExtraInputError()
    if (!isExtraInput) throw err

    if (params.scope.equals("live", ignoreCase = true) || !params.cursor.isNullOrBlank()) {
        return CanonicalListResult(
            sessions = emptyList(),
            scope = params.scope ?: "stored",
        )
    }

    val fallback = sendRpc<CanonicalListParams, CanonicalListResult>(
        machineId = machineId,
        method = GatewayMethods.SESSION_LIST,
        params = CanonicalListParams(
            profile = params.profile,
            limit = params.limit,
            title = params.title,
            includeHidden = params.includeHidden,
        ),
    )
    val rawQuery = params.query?.trim().orEmpty()
    val filteredSessions = if (rawQuery.isNotEmpty()) {
        fallback.sessions.filter { row ->
            row.title.contains(rawQuery, ignoreCase = true) ||
                row.effectiveSessionId.contains(rawQuery, ignoreCase = true) ||
                row.preview.orEmpty().contains(rawQuery, ignoreCase = true)
        }
    } else {
        fallback.sessions
    }
    fallback.copy(sessions = filteredSessions, nextCursor = null)
}

/**
 * Probes canonical `session.info`, handling `-32601` (unsupported) and `4000`/`-32602` `extra="forbid"`
 * rejection of `profile` by immediately retrying without `profile`.
 */
suspend fun GatewaySessionEngine.getSessionInfoWithFallback(
    machineId: String,
    sessionId: String,
    profile: String?,
    omitProfile: Boolean = false,
): SessionInfoProbeOutcome {
    val effectiveProfile = if (omitProfile) null else profile?.takeIf { it.isNotBlank() }
    return try {
        val result = sendRpc<SessionInfoParams, SessionInfoResult>(
            machineId = machineId,
            method = GatewayMethods.SESSION_INFO,
            params = SessionInfoParams(
                sessionId = sessionId,
                profile = effectiveProfile,
            ),
        )
        SessionInfoProbeOutcome.Found(result = result, profileRejected = false)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
        when {
            rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND ->
                SessionInfoProbeOutcome.MethodNotFound

            effectiveProfile != null && rpcEx.isExtraInputError() -> {
                try {
                    val retried = sendRpc<SessionInfoParams, SessionInfoResult>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_INFO,
                        params = SessionInfoParams(
                            sessionId = sessionId,
                            profile = null,
                        ),
                    )
                    SessionInfoProbeOutcome.Found(result = retried, profileRejected = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (retryErr: Throwable) {
                    if (retryErr is GatewaySessionEngine.GatewayRpcException &&
                        retryErr.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND
                    ) {
                        SessionInfoProbeOutcome.MethodNotFound
                    } else {
                        SessionInfoProbeOutcome.Failed(retryErr)
                    }
                }
            }

            else -> SessionInfoProbeOutcome.Failed(rpcEx)
        }
    } catch (err: Throwable) {
        SessionInfoProbeOutcome.Failed(err)
    }
}

private fun GatewaySessionEngine.GatewayRpcException.canonicalErrorReason(): String {
    val errorData = rpcError.data as? JsonObject
    return (errorData?.get("reason") as? JsonPrimitive)?.contentOrNull ?: rpcError.message
}

private fun GatewaySessionEngine.GatewayRpcException.isExtraInputError(): Boolean =
    (rpcError.code == 4000 || rpcError.code == JsonRpcErrorCodes.INVALID_PARAMS) &&
        (rpcError.message.contains("Extra inputs are not permitted", ignoreCase = true) ||
            rpcError.message.contains("unexpected keyword argument", ignoreCase = true))
