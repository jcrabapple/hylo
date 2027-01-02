package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.IncomingRpcFrame
import app.pixelmark.hylo.core.protocol.buildSubprotocolHeaderValue
import app.pixelmark.hylo.core.protocol.parseIncomingRpcFrame
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.EndpointValidationResult
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class DiagnosticStageId(
    val number: Int,
    val title: String,
    val endpointLabel: String,
) {
    REACHABILITY(
        number = 1,
        title = "Reachability & TLS",
        endpointLabel = "GET /api/status",
    ),
    SIGN_IN(
        number = 2,
        title = "Sign-in & Headers",
        endpointLabel = "GET /api/auth/me",
    ),
    LIVE_STREAM(
        number = 3,
        title = "Live WebSocket Stream",
        endpointLabel = "WS /api/ws",
    ),
}

enum class DiagnosticStageStatus(val label: String) {
    PENDING("Pending"),
    CHECKING("Checking"),
    PASSED("Passed"),
    FAILED("Failed"),
    SKIPPED("Skipped"),
}

enum class DiagnosticFailureCategory(val label: String) {
    ENDPOINT_REJECTED("Endpoint policy rejected"),
    DNS_FAILURE("DNS lookup failed"),
    TLS_FAILURE("TLS handshake failed"),
    TIMEOUT("Connection timed out"),
    UNREACHABLE("Host unreachable"),
    REDIRECT_REFUSED("Redirect refused"),
    PROXY_5XX("Proxy or gateway 5xx error"),
    HTTP_ERROR("Unexpected HTTP error"),
    MALFORMED_RESPONSE("Malformed gateway response"),
    SESSION_EXPIRED("Session expired"),
    AUTH_UNAUTHORIZED("Authentication rejected"),
    AUTH_FORBIDDEN("Access forbidden"),
    RATE_LIMITED("Rate limited"),
    LOGIN_REDIRECT("Login redirect intercepted"),
    WS_UPGRADE_REJECTED("WebSocket upgrade rejected"),
    WS_AUTH_REJECTED("WebSocket auth rejected"),
    WS_FORBIDDEN("WebSocket access forbidden"),
    WS_CLOSED_UNEXPECTEDLY("WebSocket closed early"),
}

data class DiagnosticStageResult(
    val stage: DiagnosticStageId,
    val status: DiagnosticStageStatus,
    val elapsedMs: Long? = null,
    val detail: String? = null,
    val failureCategory: DiagnosticFailureCategory? = null,
    val statusBadge: String? = null,
    val httpStatusCode: Int? = null,
    val wsCloseCode: Int? = null,
    val remediation: String? = null,
    val suggestsReauth: Boolean = false,
) {
    val endpointSummaryLine: String
        get() = if (detail.isNullOrBlank()) {
            stage.endpointLabel
        } else {
            "${stage.endpointLabel} · $detail"
        }
}

data class ConnectionDiagnosticsReport(
    val machineId: String,
    val hostDisplayName: String,
    val baseUrl: String,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long? = null,
    val stages: List<DiagnosticStageResult>,
    val isRunning: Boolean,
) {
    val hasFailure: Boolean
        get() = stages.any { it.status == DiagnosticStageStatus.FAILED }

    val allPassed: Boolean
        get() = !isRunning && stages.isNotEmpty() && stages.all { it.status == DiagnosticStageStatus.PASSED }

    /**
     * Produces a secret-redacted plain-text summary suitable for clipboard sharing or bug reports.
     * Never includes bearer tokens, refresh tokens, ws-ticket values, or custom header values.
     */
    fun toRedactedSummary(): String = buildString {
        val safeUrl = sanitizeUrlForSummary(baseUrl)
        val timestampIso = ISO_UTC_FORMATTER.format(
            Instant.ofEpochMilli(completedAtEpochMs ?: startedAtEpochMs),
        )
        appendLine("Hylo Connection Diagnostics — ${hostDisplayName.ifBlank { safeUrl }} ($safeUrl)")
        appendLine("Timestamp (UTC): $timestampIso")
        stages.forEach { result ->
            val metric = buildList {
                result.statusBadge?.takeIf { it.isNotBlank() }?.let { add(it) }
                result.elapsedMs?.let { add("${it} ms") }
            }.joinToString(", ")
            val metricSuffix = if (metric.isNotEmpty()) " ($metric)" else ""
            append("${result.stage.number}. ${result.stage.title}: ${result.status.label}$metricSuffix")
            append(" — ${result.endpointSummaryLine}")
            appendLine()
            if (result.status == DiagnosticStageStatus.FAILED) {
                result.failureCategory?.let { category ->
                    appendLine("   Category: ${category.label}")
                }
                result.remediation?.takeIf { it.isNotBlank() }?.let { hint ->
                    appendLine("   Fix: $hint")
                }
            }
        }
    }.trimEnd()

    companion object {
        private val ISO_UTC_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC)

        fun sanitizeUrlForSummary(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return "(empty)"
            // Strip any accidental query, fragment, or userinfo so secrets can never leak.
            val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
            val schemeIdx = withoutQuery.indexOf("://")
            if (schemeIdx < 0) return withoutQuery
            val scheme = withoutQuery.substring(0, schemeIdx + 3)
            val rest = withoutQuery.substring(schemeIdx + 3)
            val slashIdx = rest.indexOf('/')
            val authority = if (slashIdx >= 0) rest.substring(0, slashIdx) else rest
            val path = if (slashIdx >= 0) rest.substring(slashIdx) else ""
            val hostOnly = authority.substringAfterLast('@')
            return "$scheme$hostOnly$path"
        }

        fun initialChecking(
            machine: MachineEntity,
            startedAtEpochMs: Long,
        ): ConnectionDiagnosticsReport = ConnectionDiagnosticsReport(
            machineId = machine.machineId,
            hostDisplayName = machine.displayName.ifBlank { sanitizeUrlForSummary(machine.baseUrl) },
            baseUrl = sanitizeUrlForSummary(machine.baseUrl),
            startedAtEpochMs = startedAtEpochMs,
            completedAtEpochMs = null,
            stages = listOf(
                DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.CHECKING,
                ),
                DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.PENDING,
                ),
                DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.PENDING,
                ),
            ),
            isRunning = true,
        )
    }
}

/**
 * Isolated, client-side staged connection diagnostic runner for saved Hermes hosts.
 *
 * Runs three sequential stages without disturbing [GatewaySessionEngine]:
 * 1. Reachability & TLS (`EndpointSecurityValidator` + `GET /api/status`)
 * 2. Sign-in & Headers (`GET /api/auth/me`)
 * 3. Live WebSocket Stream (`POST /api/auth/ws-ticket` + isolated `/api/ws` handshake waiting for `gateway.ready`)
 */
class ConnectionDiagnosticsRunner(
    okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val credentialVault: CredentialVault,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val webSocketFactory: WebSocket.Factory? = null,
    private val stage3TimeoutMs: Long = DEFAULT_STAGE3_TIMEOUT_MS,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val elapsedRealtimeMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val isolatedWsClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun diagnose(machine: MachineEntity): Flow<ConnectionDiagnosticsReport> = flow {
        val startedAt = clockEpochMs()
        val displayName = machine.displayName.ifBlank {
            ConnectionDiagnosticsReport.sanitizeUrlForSummary(machine.baseUrl)
        }
        val safeBaseUrl = ConnectionDiagnosticsReport.sanitizeUrlForSummary(machine.baseUrl)

        var stage1 = DiagnosticStageResult(
            stage = DiagnosticStageId.REACHABILITY,
            status = DiagnosticStageStatus.CHECKING,
        )
        var stage2 = DiagnosticStageResult(
            stage = DiagnosticStageId.SIGN_IN,
            status = DiagnosticStageStatus.PENDING,
        )
        var stage3 = DiagnosticStageResult(
            stage = DiagnosticStageId.LIVE_STREAM,
            status = DiagnosticStageStatus.PENDING,
        )

        fun snapshot(running: Boolean): ConnectionDiagnosticsReport = ConnectionDiagnosticsReport(
            machineId = machine.machineId,
            hostDisplayName = displayName,
            baseUrl = safeBaseUrl,
            startedAtEpochMs = startedAt,
            completedAtEpochMs = if (running) null else clockEpochMs(),
            stages = listOf(stage1, stage2, stage3),
            isRunning = running,
        )

        emit(snapshot(running = true))

        val isDemo = DemoModeConstants.isDemoMachineId(machine.machineId)
        val customHeaders = if (isDemo) {
            emptyMap()
        } else {
            credentialVault.getCredentials(machine.machineId)?.customHeaders.orEmpty()
        }

        // ── Stage 1: Reachability & TLS ────────────────────────────────────────────────────────
        val stage1Start = elapsedRealtimeMs()
        val validEndpoint: EndpointValidationResult.Valid? = try {
            val validated = endpointSecurityValidator.requireValid(
                rawUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
            )
            val status = restClient.probeStatus(
                baseUrl = validated.normalizedBaseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                customHeaders = customHeaders,
            )
            val elapsed = (elapsedRealtimeMs() - stage1Start).coerceAtLeast(0L)
            val versionLabel = status.version.trim()
                .takeIf { it.isNotEmpty() }
                ?.let { v -> if (v.startsWith("v", ignoreCase = true)) "Hermes $v" else "Hermes v$v" }
                ?: "Gateway reachable"
            stage1 = DiagnosticStageResult(
                stage = DiagnosticStageId.REACHABILITY,
                status = DiagnosticStageStatus.PASSED,
                elapsedMs = elapsed,
                detail = versionLabel,
            )
            validated
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val elapsed = (elapsedRealtimeMs() - stage1Start).coerceAtLeast(0L)
            stage1 = mapStage1Failure(failure, machine.baseUrl, elapsed)
            stage2 = DiagnosticStageResult(
                stage = DiagnosticStageId.SIGN_IN,
                status = DiagnosticStageStatus.SKIPPED,
                detail = "Skipped after Stage 1 failure",
            )
            stage3 = DiagnosticStageResult(
                stage = DiagnosticStageId.LIVE_STREAM,
                status = DiagnosticStageStatus.SKIPPED,
                detail = "Skipped after Stage 1 failure",
            )
            emit(snapshot(running = false))
            return@flow
        }

        val endpoint = validEndpoint ?: return@flow

        // ── Stage 2: Sign-in & Headers ─────────────────────────────────────────────────────────
        stage2 = DiagnosticStageResult(
            stage = DiagnosticStageId.SIGN_IN,
            status = DiagnosticStageStatus.CHECKING,
        )
        emit(snapshot(running = true))

        val stage2Start = elapsedRealtimeMs()
        val stage2Passed = try {
            val authMe = restClient.fetchAuthMe(
                machineId = machine.machineId,
                baseUrl = endpoint.normalizedBaseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
            )
            val elapsed = (elapsedRealtimeMs() - stage2Start).coerceAtLeast(0L)
            val authDetail = authMe.provider.trim()
                .takeIf { it.isNotEmpty() }
                ?.let { "Authenticated ($it)" }
                ?: "Authenticated"
            stage2 = DiagnosticStageResult(
                stage = DiagnosticStageId.SIGN_IN,
                status = DiagnosticStageStatus.PASSED,
                elapsedMs = elapsed,
                detail = authDetail,
            )
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val elapsed = (elapsedRealtimeMs() - stage2Start).coerceAtLeast(0L)
            stage2 = mapStage2Failure(failure, endpoint.host, elapsed)
            stage3 = DiagnosticStageResult(
                stage = DiagnosticStageId.LIVE_STREAM,
                status = DiagnosticStageStatus.SKIPPED,
                detail = "Skipped after Stage 2 failure",
            )
            emit(snapshot(running = false))
            return@flow
        }

        if (!stage2Passed) return@flow

        // ── Stage 3: Live WebSocket Stream ─────────────────────────────────────────────────────
        stage3 = DiagnosticStageResult(
            stage = DiagnosticStageId.LIVE_STREAM,
            status = DiagnosticStageStatus.CHECKING,
        )
        emit(snapshot(running = true))

        val stage3Start = elapsedRealtimeMs()
        stage3 = runStage3WebSocketProbe(
            machine = machine,
            endpoint = endpoint,
            customHeaders = customHeaders,
            stageStartMs = stage3Start,
        )
        emit(snapshot(running = false))
    }.flowOn(ioDispatcher)

    suspend fun run(machine: MachineEntity): ConnectionDiagnosticsReport =
        diagnose(machine).last()

    private suspend fun runStage3WebSocketProbe(
        machine: MachineEntity,
        endpoint: EndpointValidationResult.Valid,
        customHeaders: Map<String, String>,
        stageStartMs: Long,
    ): DiagnosticStageResult {
        val ticketResponse = try {
            restClient.mintWsTicket(
                machineId = machine.machineId,
                baseUrl = endpoint.normalizedBaseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val elapsed = (elapsedRealtimeMs() - stageStartMs).coerceAtLeast(0L)
            return mapStage3TicketFailure(failure, endpoint.host, elapsed)
        }

        val wsUrl = endpoint.toWebSocketUrl("/api/ws")
        val upgradeRequest = Request.Builder()
            .url(wsUrl)
            .withCleartextPolicy(allowPrivateCleartext = machine.allowPrivateCleartext)
            .applyCustomHeaders(customHeaders, allowAuthorization = false)
            .header("Sec-WebSocket-Protocol", buildSubprotocolHeaderValue(ticketResponse.ticket))
            .build()

        val outcomeDeferred = CompletableDeferred<Stage3ProbeOutcome>()
        val listener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (outcomeDeferred.isCompleted) return
                val parsed = runCatching { parseIncomingRpcFrame(text, json) }.getOrNull() ?: return
                if (parsed is IncomingRpcFrame.EventNotification &&
                    parsed.event is GatewayEvent.GatewayReady
                ) {
                    outcomeDeferred.complete(Stage3ProbeOutcome.Ready)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                val echoCode = if (code in 1000..4999) code else NORMAL_CLOSE_CODE
                runCatching { webSocket.close(echoCode, "diagnostic ack") }
                outcomeDeferred.complete(Stage3ProbeOutcome.ClosedEarly(code = code))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                outcomeDeferred.complete(Stage3ProbeOutcome.ClosedEarly(code = code))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                outcomeDeferred.complete(
                    Stage3ProbeOutcome.Failed(
                        throwable = t,
                        httpCode = response?.code,
                    ),
                )
            }
        }

        val factory = webSocketFactory ?: isolatedWsClient
        val probeSocket = factory.newWebSocket(upgradeRequest, listener)

        return try {
            val outcome = withTimeout(stage3TimeoutMs) {
                outcomeDeferred.await()
            }
            val elapsed = (elapsedRealtimeMs() - stageStartMs).coerceAtLeast(0L)
            when (outcome) {
                Stage3ProbeOutcome.Ready -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.PASSED,
                    elapsedMs = elapsed,
                    detail = "gateway.ready received",
                )

                is Stage3ProbeOutcome.ClosedEarly -> mapStage3CloseCode(
                    closeCode = outcome.code,
                    elapsedMs = elapsed,
                )

                is Stage3ProbeOutcome.Failed -> mapStage3Failure(
                    httpCode = outcome.httpCode,
                    throwable = outcome.throwable,
                    host = endpoint.host,
                    elapsedMs = elapsed,
                )
            }
        } catch (_: TimeoutCancellationException) {
            val elapsed = (elapsedRealtimeMs() - stageStartMs).coerceAtLeast(0L)
            DiagnosticStageResult(
                stage = DiagnosticStageId.LIVE_STREAM,
                status = DiagnosticStageStatus.FAILED,
                elapsedMs = elapsed,
                detail = "Timed out waiting for gateway.ready",
                failureCategory = DiagnosticFailureCategory.TIMEOUT,
                statusBadge = "Timeout",
                remediation = "WebSocket connected or stalled without sending gateway.ready within ${stage3TimeoutMs / 1000}s. Check reverse proxy WebSocket buffering and read timeout settings.",
            )
        } finally {
            val closedGracefully = runCatching {
                probeSocket.close(NORMAL_CLOSE_CODE, "diagnostic complete")
            }.getOrDefault(false)
            if (!closedGracefully) {
                runCatching { probeSocket.cancel() }
            }
        }
    }

    private sealed interface Stage3ProbeOutcome {
        data object Ready : Stage3ProbeOutcome
        data class ClosedEarly(val code: Int) : Stage3ProbeOutcome
        data class Failed(val throwable: Throwable, val httpCode: Int?) : Stage3ProbeOutcome
    }

    companion object {
        const val DEFAULT_STAGE3_TIMEOUT_MS: Long = 8_000L
        private const val NORMAL_CLOSE_CODE: Int = 1000
        const val WS_CLOSE_AUTH_REJECTED: Int = 4401
        const val WS_CLOSE_FORBIDDEN: Int = 4403

        internal fun mapStage1Failure(
            throwable: Throwable,
            rawBaseUrl: String,
            elapsedMs: Long,
        ): DiagnosticStageResult {
            val host = extractHostHint(rawBaseUrl)
            val error = extractNetworkError(throwable, host)
            return when (error) {
                is GatewayNetworkError.EndpointRejected -> {
                    if (error.reason == EndpointRejectionReason.DNS_RESOLUTION_FAILED) {
                        DiagnosticStageResult(
                            stage = DiagnosticStageId.REACHABILITY,
                            status = DiagnosticStageStatus.FAILED,
                            elapsedMs = elapsedMs,
                            detail = "DNS lookup failed",
                            failureCategory = DiagnosticFailureCategory.DNS_FAILURE,
                            statusBadge = "DNS",
                            remediation = "Could not resolve '$host'. Check the hostname spelling, DNS settings, or VPN/Tailscale connection.",
                        )
                    } else {
                        val hint = when (error.reason) {
                            EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN ->
                                "Use an https:// URL, or enable 'Allow private LAN or Tailscale HTTP' for local hosts."
                            EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN ->
                                "Cleartext http:// is blocked for public hosts. Switch this host to https://."
                            else ->
                                "Check that the saved host URL is valid and does not contain embedded credentials."
                        }
                        DiagnosticStageResult(
                            stage = DiagnosticStageId.REACHABILITY,
                            status = DiagnosticStageStatus.FAILED,
                            elapsedMs = elapsedMs,
                            detail = "Endpoint blocked by security policy",
                            failureCategory = DiagnosticFailureCategory.ENDPOINT_REJECTED,
                            statusBadge = "Blocked",
                            remediation = hint,
                        )
                    }
                }

                is GatewayNetworkError.DnsFailure -> DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "DNS lookup failed",
                    failureCategory = DiagnosticFailureCategory.DNS_FAILURE,
                    statusBadge = "DNS",
                    remediation = "Could not resolve '${error.host}'. Check the hostname, DNS resolver, or Tailscale/VPN connection.",
                )

                is GatewayNetworkError.TlsFailure -> DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "TLS certificate or handshake error",
                    failureCategory = DiagnosticFailureCategory.TLS_FAILURE,
                    statusBadge = "TLS",
                    remediation = "TLS handshake failed. Verify the server certificate chain is valid, unexpired, and trusted by Android.",
                )

                is GatewayNetworkError.Timeout -> DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Connection timed out",
                    failureCategory = DiagnosticFailureCategory.TIMEOUT,
                    statusBadge = "Timeout",
                    remediation = "The host did not respond in time. Check firewall rules, port forwarding, or whether the server is online.",
                )

                is GatewayNetworkError.RedirectRefused -> DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Redirect refused",
                    failureCategory = DiagnosticFailureCategory.REDIRECT_REFUSED,
                    statusBadge = "HTTP ${error.statusCode}",
                    httpStatusCode = error.statusCode,
                    remediation = "Hylo refuses redirects to protect credentials. Update the saved host URL to the final HTTPS endpoint or exempt /api/* from proxy redirects.",
                )

                is GatewayNetworkError.HttpStatus -> {
                    val is5xx = error.statusCode in 500..599
                    DiagnosticStageResult(
                        stage = DiagnosticStageId.REACHABILITY,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = if (is5xx) "Proxy or gateway error" else "Unexpected HTTP status",
                        failureCategory = if (is5xx) {
                            DiagnosticFailureCategory.PROXY_5XX
                        } else {
                            DiagnosticFailureCategory.HTTP_ERROR
                        },
                        statusBadge = "HTTP ${error.statusCode}",
                        httpStatusCode = error.statusCode,
                        remediation = if (is5xx) {
                            "Reverse proxy or gateway returned HTTP ${error.statusCode}. Verify the Hermes Gateway process is running and your proxy upstream port is reachable."
                        } else {
                            "Expected /api/status to return HTTP 200 but received HTTP ${error.statusCode}. Confirm the saved URL points to a Hermes Gateway."
                        },
                    )
                }

                is GatewayNetworkError.MalformedResponse -> DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Unexpected response format",
                    failureCategory = DiagnosticFailureCategory.MALFORMED_RESPONSE,
                    statusBadge = "Invalid",
                    remediation = "The endpoint returned non-JSON or unexpected content instead of Hermes status JSON. Check if a captive portal or proxy landing page intercepted /api/status.",
                )

                is GatewayNetworkError.Unreachable,
                is GatewayNetworkError.SessionExpired -> DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Host unreachable",
                    failureCategory = DiagnosticFailureCategory.UNREACHABLE,
                    statusBadge = "Unreachable",
                    remediation = "Could not connect to '$host'. Verify the Hermes Gateway is running and reachable on the current network.",
                )
            }
        }

        internal fun mapStage2Failure(
            throwable: Throwable,
            host: String,
            elapsedMs: Long,
        ): DiagnosticStageResult {
            val error = extractNetworkError(throwable, host)
            return when (error) {
                is GatewayNetworkError.SessionExpired -> DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Session expired",
                    failureCategory = DiagnosticFailureCategory.SESSION_EXPIRED,
                    statusBadge = "HTTP 401",
                    httpStatusCode = 401,
                    remediation = "Your saved session expired or was revoked. Sign in again or update the deployment session token.",
                    suggestsReauth = true,
                )

                is GatewayNetworkError.HttpStatus -> when (error.statusCode) {
                    401 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.SIGN_IN,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Credentials rejected",
                        failureCategory = DiagnosticFailureCategory.AUTH_UNAUTHORIZED,
                        statusBadge = "HTTP 401",
                        httpStatusCode = 401,
                        remediation = "Gateway rejected your credentials (HTTP 401). Sign in again or update the deployment session token.",
                        suggestsReauth = true,
                    )

                    403 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.SIGN_IN,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Access forbidden",
                        failureCategory = DiagnosticFailureCategory.AUTH_FORBIDDEN,
                        statusBadge = "HTTP 403",
                        httpStatusCode = 403,
                        remediation = "Access was denied (HTTP 403). Verify your account permissions and any custom proxy auth headers saved for this host.",
                    )

                    429 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.SIGN_IN,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Too many requests",
                        failureCategory = DiagnosticFailureCategory.RATE_LIMITED,
                        statusBadge = "HTTP 429",
                        httpStatusCode = 429,
                        remediation = "Authentication endpoint rate-limited this client (HTTP 429). Wait a moment and re-run the check.",
                    )

                    in 500..599 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.SIGN_IN,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Proxy or gateway error",
                        failureCategory = DiagnosticFailureCategory.PROXY_5XX,
                        statusBadge = "HTTP ${error.statusCode}",
                        httpStatusCode = error.statusCode,
                        remediation = "Server returned HTTP ${error.statusCode} while checking /api/auth/me. Check gateway and auth provider health.",
                    )

                    else -> DiagnosticStageResult(
                        stage = DiagnosticStageId.SIGN_IN,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Unexpected HTTP status",
                        failureCategory = DiagnosticFailureCategory.HTTP_ERROR,
                        statusBadge = "HTTP ${error.statusCode}",
                        httpStatusCode = error.statusCode,
                        remediation = "Received unexpected HTTP ${error.statusCode} from /api/auth/me. Verify reverse proxy routing for /api/auth/*.",
                    )
                }

                is GatewayNetworkError.RedirectRefused -> DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Redirected to login page",
                    failureCategory = DiagnosticFailureCategory.LOGIN_REDIRECT,
                    statusBadge = "HTTP ${error.statusCode}",
                    httpStatusCode = error.statusCode,
                    remediation = "A proxy or SSO gateway redirected /api/auth/me instead of forwarding Bearer authentication. Bypass browser login redirects for /api/* or configure custom access headers.",
                )

                is GatewayNetworkError.Timeout -> DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Auth check timed out",
                    failureCategory = DiagnosticFailureCategory.TIMEOUT,
                    statusBadge = "Timeout",
                    remediation = "Timed out waiting for /api/auth/me. Check gateway responsiveness and proxy timeouts.",
                )

                is GatewayNetworkError.MalformedResponse -> DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Unexpected auth response",
                    failureCategory = DiagnosticFailureCategory.MALFORMED_RESPONSE,
                    statusBadge = "Invalid",
                    remediation = "Received non-JSON content from /api/auth/me (often an SSO HTML login page). Ensure /api/* bypasses browser login interstitials.",
                )

                else -> DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Network error during sign-in check",
                    failureCategory = DiagnosticFailureCategory.UNREACHABLE,
                    statusBadge = "Error",
                    remediation = "Network connection dropped while verifying credentials. Re-run the check to confirm.",
                )
            }
        }

        internal fun mapStage3TicketFailure(
            throwable: Throwable,
            host: String,
            elapsedMs: Long,
        ): DiagnosticStageResult {
            val error = extractNetworkError(throwable, host)
            return when (error) {
                is GatewayNetworkError.SessionExpired -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Ticket minting rejected (session expired)",
                    failureCategory = DiagnosticFailureCategory.SESSION_EXPIRED,
                    statusBadge = "HTTP 401",
                    httpStatusCode = 401,
                    remediation = "Could not mint a WebSocket ticket because the session expired. Sign in again to refresh credentials.",
                    suggestsReauth = true,
                )

                is GatewayNetworkError.HttpStatus -> when (error.statusCode) {
                    401 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Ticket minting unauthorized",
                        failureCategory = DiagnosticFailureCategory.AUTH_UNAUTHORIZED,
                        statusBadge = "HTTP 401",
                        httpStatusCode = 401,
                        remediation = "POST /api/auth/ws-ticket returned HTTP 401. Sign in again or update your session token.",
                        suggestsReauth = true,
                    )

                    403 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Ticket minting forbidden",
                        failureCategory = DiagnosticFailureCategory.AUTH_FORBIDDEN,
                        statusBadge = "HTTP 403",
                        httpStatusCode = 403,
                        remediation = "POST /api/auth/ws-ticket was forbidden (HTTP 403). Check host permissions or proxy rules for POST /api/auth/*.",
                    )

                    404 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "WebSocket ticket endpoint missing",
                        failureCategory = DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                        statusBadge = "HTTP 404",
                        httpStatusCode = 404,
                        remediation = "POST /api/auth/ws-ticket returned HTTP 404. Update the Hermes Gateway or verify proxy routing for /api/auth/ws-ticket.",
                    )

                    429 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Ticket minting rate-limited",
                        failureCategory = DiagnosticFailureCategory.RATE_LIMITED,
                        statusBadge = "HTTP 429",
                        httpStatusCode = 429,
                        remediation = "WebSocket ticket endpoint rate-limited this client (HTTP 429). Wait a moment and re-run.",
                    )

                    in 500..599 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Proxy or gateway error",
                        failureCategory = DiagnosticFailureCategory.PROXY_5XX,
                        statusBadge = "HTTP ${error.statusCode}",
                        httpStatusCode = error.statusCode,
                        remediation = "POST /api/auth/ws-ticket returned HTTP ${error.statusCode}. Check reverse proxy and gateway logs.",
                    )

                    else -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Ticket request failed",
                        failureCategory = DiagnosticFailureCategory.HTTP_ERROR,
                        statusBadge = "HTTP ${error.statusCode}",
                        httpStatusCode = error.statusCode,
                        remediation = "POST /api/auth/ws-ticket returned HTTP ${error.statusCode}. Verify reverse proxy forwarding for /api/auth/ws-ticket.",
                    )
                }

                is GatewayNetworkError.RedirectRefused -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Redirected during ticket request",
                    failureCategory = DiagnosticFailureCategory.LOGIN_REDIRECT,
                    statusBadge = "HTTP ${error.statusCode}",
                    httpStatusCode = error.statusCode,
                    remediation = "Proxy redirected POST /api/auth/ws-ticket. Exempt /api/* from browser login redirects.",
                )

                is GatewayNetworkError.Timeout -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Ticket request timed out",
                    failureCategory = DiagnosticFailureCategory.TIMEOUT,
                    statusBadge = "Timeout",
                    remediation = "Timed out minting a WebSocket ticket. Check gateway load and proxy timeouts.",
                )

                else -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "Failed to request WebSocket ticket",
                    failureCategory = DiagnosticFailureCategory.UNREACHABLE,
                    statusBadge = "Error",
                    remediation = "Could not complete POST /api/auth/ws-ticket. Check connectivity and re-run.",
                )
            }
        }

        internal fun mapStage3CloseCode(
            closeCode: Int,
            elapsedMs: Long,
        ): DiagnosticStageResult = when (closeCode) {
            WS_CLOSE_AUTH_REJECTED -> DiagnosticStageResult(
                stage = DiagnosticStageId.LIVE_STREAM,
                status = DiagnosticStageStatus.FAILED,
                elapsedMs = elapsedMs,
                detail = "WebSocket auth rejected",
                failureCategory = DiagnosticFailureCategory.WS_AUTH_REJECTED,
                statusBadge = "WS 4401",
                wsCloseCode = closeCode,
                remediation = "Gateway closed /api/ws with code 4401 (unauthorized). Sign in again and verify your reverse proxy forwards the Sec-WebSocket-Protocol header.",
                suggestsReauth = true,
            )

            WS_CLOSE_FORBIDDEN -> DiagnosticStageResult(
                stage = DiagnosticStageId.LIVE_STREAM,
                status = DiagnosticStageStatus.FAILED,
                elapsedMs = elapsedMs,
                detail = "WebSocket access forbidden",
                failureCategory = DiagnosticFailureCategory.WS_FORBIDDEN,
                statusBadge = "WS 4403",
                wsCloseCode = closeCode,
                remediation = "Gateway closed /api/ws with code 4403 (forbidden). Check Origin/proxy policies and account access for live streaming.",
            )

            else -> DiagnosticStageResult(
                stage = DiagnosticStageId.LIVE_STREAM,
                status = DiagnosticStageStatus.FAILED,
                elapsedMs = elapsedMs,
                detail = "Closed before gateway.ready",
                failureCategory = DiagnosticFailureCategory.WS_CLOSED_UNEXPECTEDLY,
                statusBadge = "WS $closeCode",
                wsCloseCode = closeCode,
                remediation = "WebSocket closed with code $closeCode before sending gateway.ready. Check reverse proxy WebSocket forwarding and gateway logs.",
            )
        }

        internal fun mapStage3Failure(
            httpCode: Int?,
            throwable: Throwable,
            host: String,
            elapsedMs: Long,
        ): DiagnosticStageResult {
            if (httpCode != null) {
                return when (httpCode) {
                    404 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Upgrade path not found",
                        failureCategory = DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                        statusBadge = "HTTP 404",
                        httpStatusCode = 404,
                        remediation = "Reverse proxy or server returned HTTP 404 for /api/ws. Add a WebSocket proxy route forwarding /api/ws to Hermes Gateway.",
                    )

                    426 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Upgrade rejected",
                        failureCategory = DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                        statusBadge = "HTTP 426",
                        httpStatusCode = 426,
                        remediation = "Reverse proxy did not forward WebSocket Upgrade headers for /api/ws. Enable Upgrade and Connection headers on your proxy.",
                    )

                    502 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Proxy bad gateway on upgrade",
                        failureCategory = DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                        statusBadge = "HTTP 502",
                        httpStatusCode = 502,
                        remediation = "Reverse proxy returned HTTP 502 on /api/ws upgrade. Verify HTTP/1.1 WebSocket proxying (Upgrade & Connection headers) to the upstream gateway.",
                    )

                    401 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Upgrade unauthorized",
                        failureCategory = DiagnosticFailureCategory.WS_AUTH_REJECTED,
                        statusBadge = "HTTP 401",
                        httpStatusCode = 401,
                        remediation = "WebSocket upgrade was rejected with HTTP 401. Sign in again and confirm your proxy preserves Sec-WebSocket-Protocol.",
                        suggestsReauth = true,
                    )

                    403 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Upgrade forbidden",
                        failureCategory = DiagnosticFailureCategory.WS_FORBIDDEN,
                        statusBadge = "HTTP 403",
                        httpStatusCode = 403,
                        remediation = "WebSocket upgrade was rejected with HTTP 403. Check proxy WAF/Origin rules and custom headers for /api/ws.",
                    )

                    in 300..399 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Upgrade redirected",
                        failureCategory = DiagnosticFailureCategory.REDIRECT_REFUSED,
                        statusBadge = "HTTP $httpCode",
                        httpStatusCode = httpCode,
                        remediation = "Proxy redirected /api/ws (HTTP $httpCode). Exempt /api/ws from redirects and enable WebSocket Upgrade forwarding.",
                    )

                    in 500..599 -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Proxy error on upgrade",
                        failureCategory = DiagnosticFailureCategory.PROXY_5XX,
                        statusBadge = "HTTP $httpCode",
                        httpStatusCode = httpCode,
                        remediation = "Server returned HTTP $httpCode during /api/ws upgrade. Check reverse proxy and Hermes Gateway logs.",
                    )

                    else -> DiagnosticStageResult(
                        stage = DiagnosticStageId.LIVE_STREAM,
                        status = DiagnosticStageStatus.FAILED,
                        elapsedMs = elapsedMs,
                        detail = "Upgrade rejected",
                        failureCategory = DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                        statusBadge = "HTTP $httpCode",
                        httpStatusCode = httpCode,
                        remediation = "WebSocket upgrade to /api/ws failed with HTTP $httpCode. Verify reverse proxy WebSocket Upgrade and Connection headers.",
                    )
                }
            }

            val mapped = extractNetworkError(throwable, host)
            return when (mapped) {
                is GatewayNetworkError.Timeout -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "WebSocket handshake timed out",
                    failureCategory = DiagnosticFailureCategory.TIMEOUT,
                    statusBadge = "Timeout",
                    remediation = "WebSocket handshake timed out. Check proxy WebSocket support and read timeouts for /api/ws.",
                )

                is GatewayNetworkError.TlsFailure -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "TLS error on WebSocket",
                    failureCategory = DiagnosticFailureCategory.TLS_FAILURE,
                    statusBadge = "TLS",
                    remediation = "TLS handshake failed on /api/ws. Verify your proxy serves a valid certificate on WebSocket upgrades.",
                )

                else -> DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = elapsedMs,
                    detail = "WebSocket connection failed",
                    failureCategory = DiagnosticFailureCategory.UNREACHABLE,
                    statusBadge = "Failed",
                    remediation = "Could not establish the /api/ws WebSocket stream. Check reverse proxy Upgrade headers and network stability.",
                )
            }
        }

        private fun extractNetworkError(throwable: Throwable, host: String): GatewayNetworkError =
            when (throwable) {
                is GatewayNetworkException -> throwable.error
                else -> mapThrowableToNetworkError(throwable, host)
            }

        private fun extractHostHint(rawUrl: String): String {
            val cleaned = rawUrl.trim()
            val afterScheme = cleaned.substringAfter("://", cleaned)
            return afterScheme.substringBefore('/').substringAfterLast('@').substringBefore(':').ifBlank { cleaned }
        }
    }
}
