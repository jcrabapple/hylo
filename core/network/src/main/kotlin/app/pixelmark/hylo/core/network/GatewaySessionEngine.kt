package app.pixelmark.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.serializer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.ApprovalChoice
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.CanonicalApprovalRespondParams
import app.pixelmark.hylo.core.protocol.CanonicalClarifyRespondParams
import app.pixelmark.hylo.core.protocol.CanonicalClientIdentity
import app.pixelmark.hylo.core.protocol.CanonicalEventsParams
import app.pixelmark.hylo.core.protocol.CanonicalEventsResult
import app.pixelmark.hylo.core.protocol.CanonicalPendingPrompt
import app.pixelmark.hylo.core.protocol.ClarifyQuestion
import app.pixelmark.hylo.core.protocol.ClarifyResult
import app.pixelmark.hylo.core.protocol.ClientCapabilitiesParams
import app.pixelmark.hylo.core.protocol.ClientCapabilitiesResult
import app.pixelmark.hylo.core.protocol.ClientHelloParams
import app.pixelmark.hylo.core.protocol.ConnectionAnswer
import app.pixelmark.hylo.core.protocol.ConnectionDisplay
import app.pixelmark.hylo.core.protocol.ConnectionOperationParams
import app.pixelmark.hylo.core.protocol.ConnectionOperationStatus
import app.pixelmark.hylo.core.protocol.ConnectionOperationTarget
import app.pixelmark.hylo.core.protocol.ConnectionOwner
import app.pixelmark.hylo.core.protocol.ConnectionRequestPayload
import app.pixelmark.hylo.core.protocol.ConnectionRespondParams
import app.pixelmark.hylo.core.protocol.ConnectionRespondResult
import app.pixelmark.hylo.core.protocol.ConnectionUpdatePayload
import app.pixelmark.hylo.core.protocol.ConnectionWakeResult
import app.pixelmark.hylo.core.protocol.EmptyRpcParams
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayEventEnvelope
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GatewayReadyPayload
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.IncomingRpcFrame
import app.pixelmark.hylo.core.protocol.SessionMutateParams
import app.pixelmark.hylo.core.protocol.JsonRpcError
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.JsonRpcRequest
import app.pixelmark.hylo.core.protocol.OpenRequestEntry
import app.pixelmark.hylo.core.protocol.ProfilesListParams
import app.pixelmark.hylo.core.protocol.ProfilesListResult
import app.pixelmark.hylo.core.protocol.RuntimeDescribeResult
import app.pixelmark.hylo.core.protocol.ServerRequestFrame
import app.pixelmark.hylo.core.protocol.ServerRequestMethods
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.SessionResumedResult
import app.pixelmark.hylo.core.protocol.buildJsonRpcErrorResponse
import app.pixelmark.hylo.core.protocol.buildJsonRpcSuccessResponse
import app.pixelmark.hylo.core.protocol.buildSubprotocolHeaderValue
import app.pixelmark.hylo.core.protocol.decodeGatewayEvent
import app.pixelmark.hylo.core.protocol.decodeServerRequestPayload
import app.pixelmark.hylo.core.protocol.parseIncomingRpcFrame
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min
import kotlin.random.Random

data class ReplayWatermark(
    val replayEpoch: String = "",
    val lastSequence: Long = 0L,
    val authorityEpoch: Long? = null,
    val profileName: String? = null,
    val updatedAtEpochMs: Long = 0L,
)

data class SessionReloadSignal(
    val machineId: String,
    val sessionId: String,
    val reason: String,
)

data class SessionCatchUpOutcome(
    val sessionId: String,
    val eventsResult: CanonicalEventsResult?,
    val replayEpochChanged: Boolean,
    val transcriptReloadRequired: Boolean,
)

sealed interface ServerRequestTransport {
    /** Server-to-client JSON-RPC request frame (`id: "srq-..."`) answered with a JSON-RPC response frame. */
    data object JsonRpcResponse : ServerRequestTransport

    /**
     * Canonical shared prompt (`approval.request` / `clarify.request` event or `session.resume.prompts`)
     * answered via `approval.respond` / `clarify.respond` JSON-RPC request.
     */
    data class CanonicalControl(
        val executionGeneration: Long,
        val profileName: String? = null,
    ) : ServerRequestTransport
}

data class PendingServerRequest(
    val id: String,
    val rawId: JsonPrimitive,
    val machineId: String,
    val sessionId: String,
    val method: String,
    val payload: ServerRequestPayload,
    val isReplayed: Boolean = false,
    val receivedAtEpochMs: Long,
    val transport: ServerRequestTransport = ServerRequestTransport.JsonRpcResponse,
)

/**
 * Open `manage_connections` approval card tracked by [GatewaySessionEngine], keyed by `(machineId, opId)`
 * and projected monotonically by server `seq` (`tui_gateway/contracts/connectors_operation.py`).
 */
data class PendingConnectionOperation(
    val opId: String,
    val machineId: String,
    val sessionId: String,
    val storedSessionId: String = "",
    val profileName: String? = null,
    val seq: Long,
    val deadlineAtEpochSeconds: Double,
    val timeoutSeconds: Double = 0.0,
    val targets: List<ConnectionOperationTarget> = emptyList(),
    val toolCallId: String? = null,
    val display: ConnectionDisplay? = null,
    val lastDetail: String? = null,
    val receivedAtEpochMs: Long = 0L,
) {
    val hasSecretFields: Boolean
        get() = targets.any { it.hasSecretEnvField }

    val primaryTargetSummary: String
        get() {
            if (targets.isEmpty()) {
                val suggested = display?.suggested.orEmpty()
                return if (suggested.isNotEmpty()) {
                    "Suggested: ${suggested.joinToString(", ")}"
                } else {
                    "Connection approval needed"
                }
            }
            val first = targets.first()
            val actionVerb = first.action.replaceFirstChar { it.uppercase() }
            val prefix = "$actionVerb ${first.displayName}"
            return if (targets.size > 1) {
                "$prefix (+${targets.size - 1} more)"
            } else {
                prefix
            }
        }
}

/**
 * Canonical Hermes Gateway Webapp `/api/ws` (`hermes-gateway-v1`) multiplexed RPC, event catch-up,
 * and selective `server_requests` routing engine (`D1`, `D10`, `D11`, `D13`, `D14`, `W2-D2`, `W2-D4`, `W2-D8`).
 */
class GatewaySessionEngine(
    okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val tokenRefreshCoordinator: TokenRefreshCoordinator,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val credentialVault: CredentialVault,
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val scope: CoroutineScope,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pingIntervalMs: Long = DEFAULT_PING_INTERVAL_MS,
    private val rpcTimeoutMs: Long = DEFAULT_RPC_TIMEOUT_MS,
    private val initialBackoffMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
    private val maxBackoffMs: Long = DEFAULT_MAX_BACKOFF_MS,
    private val jitterFactorProvider: () -> Double = {
        Random.Default.nextDouble(-DEFAULT_JITTER_RATIO, DEFAULT_JITTER_RATIO)
    },
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val clientIdentity: CanonicalClientIdentity = CanonicalClientIdentity.hylo(),
    private val deltaDeduplicator: StreamDeltaDeduplicator = StreamDeltaDeduplicator(),
    private val eventBufferCapacity: Int = DEFAULT_EVENT_BUFFER_CAPACITY,
    private val webSocketFactory: WebSocket.Factory? = null,
) {
    private val wsHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _connectionState = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val connectionState: StateFlow<ConnectionStatus> = _connectionState.asStateFlow()

    private val _activeMachineId = MutableStateFlow<String?>(null)
    val activeMachineId: StateFlow<String?> = _activeMachineId.asStateFlow()

    private val _controlEvents = MutableSharedFlow<GatewayEventEnvelope>(
        extraBufferCapacity = maxOf(eventBufferCapacity, DEFAULT_CONTROL_EVENT_BUFFER_CAPACITY),
    )
    val controlEvents: SharedFlow<GatewayEventEnvelope> = _controlEvents.asSharedFlow()

    private val _deltaEvents = MutableSharedFlow<GatewayEventEnvelope>(extraBufferCapacity = eventBufferCapacity)
    val deltaEvents: SharedFlow<GatewayEventEnvelope> = _deltaEvents.asSharedFlow()

    val controlEventSubscriberCount: Int
        get() = _controlEvents.subscriptionCount.value

    val deltaEventSubscriberCount: Int
        get() = _deltaEvents.subscriptionCount.value

    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    val events: SharedFlow<GatewayEventEnvelope> = object : SharedFlow<GatewayEventEnvelope> {
        override val replayCache: List<GatewayEventEnvelope>
            get() = emptyList()

        override suspend fun collect(collector: FlowCollector<GatewayEventEnvelope>): Nothing {
            coroutineScope {
                val channel = Channel<GatewayEventEnvelope>(Channel.RENDEZVOUS)
                val controlJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    _controlEvents.collect { channel.send(it) }
                }
                val deltaJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    _deltaEvents.collect { channel.send(it) }
                }
                try {
                    while (true) {
                        collector.emit(channel.receive())
                    }
                } finally {
                    controlJob.cancel()
                    deltaJob.cancel()
                    channel.close()
                }
            }
            awaitCancellation()
        }
    }

    private data class ReloadKey(
        val machineId: String,
        val sessionId: String,
    )

    private val inFlightReloadKeys = ConcurrentHashMap<ReloadKey, Long>()
    private val _snapshotReloadRequired = MutableSharedFlow<SessionReloadSignal>(extraBufferCapacity = 32)
    val snapshotReloadRequired: SharedFlow<SessionReloadSignal> = _snapshotReloadRequired.asSharedFlow()

    private val controlOverflowChannel = Channel<GatewayEventEnvelope>(capacity = DEFAULT_CONTROL_EVENT_BUFFER_CAPACITY)
    private val controlOverflowDrainStarted = AtomicBoolean(false)

    private val _pendingServerRequests = MutableStateFlow<List<PendingServerRequest>>(emptyList())
    val pendingServerRequests: StateFlow<List<PendingServerRequest>> = _pendingServerRequests.asStateFlow()

    private val _pendingConnectionOperations = MutableStateFlow<List<PendingConnectionOperation>>(emptyList())
    val pendingConnectionOperations: StateFlow<List<PendingConnectionOperation>> =
        _pendingConnectionOperations.asStateFlow()

    private val connectionOpsLock = Any()
    private val settledConnectionOpSeq = LinkedHashMap<String, Long>()

    private val _serverCapabilities = MutableStateFlow<Set<String>>(emptySet())
    val serverCapabilities: StateFlow<Set<String>> = _serverCapabilities.asStateFlow()

    fun hasServerCapability(capability: String): Boolean =
        capability.trim() in _serverCapabilities.value

    private val requestIdCounter = AtomicLong(0L)
    private val connectionEpoch = AtomicLong(0L)
    private var activeEpoch: Long = 0L
    private val activeSocketHandleRef = AtomicReference<ActiveSocketHandle?>(null)
    private val connectedSessionRef = AtomicReference<ConnectedSocketSession?>(null)
    private val stateLock = Any()
    private var connectionJob: Job? = null
    private var recoveryJob: Job? = null

    private val perMachineWatermarks = ConcurrentHashMap<String, ConcurrentHashMap<String, ReplayWatermark>>()
    private val perMachineRevisions = ConcurrentHashMap<String, ConcurrentHashMap<SessionRevisionKey, CachedSessionRevision>>()

    data class CachedSessionRevision(
        val revision: Long,
        val executionGeneration: Long? = null,
        val updatedAtEpochMs: Long = 0L,
    )

    private data class SessionRevisionKey(
        val normalizedProfile: String,
        val sessionId: String,
    )

    private inline fun updateStateIfEpochCurrent(
        epoch: Long,
        block: () -> Unit,
    ): Boolean = synchronized(stateLock) {
        if (activeEpoch != epoch) return false
        block()
        true
    }

    private fun createEpochExceptionHandler(
        epoch: Long,
        machineId: String,
    ): CoroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        synchronized(stateLock) {
            if (activeEpoch != epoch) return@CoroutineExceptionHandler
            connectedSessionRef.set(null)
            closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "engine error")
            if (_connectionState.value is ConnectionStatus.ReauthRequired) {
                return@CoroutineExceptionHandler
            }
            if (machineId.isNotEmpty()) {
                _connectionState.value = ConnectionStatus.Reconnecting(
                    machineId = machineId,
                    attempt = 1,
                    nextDelayMs = initialBackoffMs,
                    lastError = throwable.message ?: throwable::class.java.simpleName,
                )
                recoveryJob?.cancel()
                recoveryJob = scope.launch {
                    delay(initialBackoffMs)
                    val shouldReconnect = synchronized(stateLock) {
                        activeEpoch == epoch &&
                            _activeMachineId.value == machineId &&
                            _connectionState.value !is ConnectionStatus.ReauthRequired &&
                            _connectionState.value !is ConnectionStatus.Disconnected
                    }
                    if (shouldReconnect) {
                        connect(machineId = machineId, force = true)
                    }
                }
            } else {
                _connectionState.value = ConnectionStatus.Disconnected
            }
        }
    }

    fun getSessionWatermark(
        machineId: String,
        sessionId: String,
    ): ReplayWatermark? = perMachineWatermarks[machineId]?.get(sessionId)

    fun updateSessionCursor(
        machineId: String,
        sessionId: String,
        seq: Long,
        epoch: String? = null,
        authorityEpoch: Long? = null,
        profileName: String? = null,
    ) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        val sessionMap = perMachineWatermarks.computeIfAbsent(machineId) { ConcurrentHashMap() }
        sessionMap.compute(sessionId) { _, existing ->
            val incomingEpoch = epoch?.takeIf { it.isNotBlank() }
            val epochChanged = incomingEpoch != null &&
                existing != null &&
                existing.replayEpoch.isNotBlank() &&
                existing.replayEpoch != incomingEpoch
            val nextSeq = when {
                existing == null || epochChanged -> seq
                else -> maxOf(existing.lastSequence, seq)
            }
            ReplayWatermark(
                replayEpoch = incomingEpoch ?: existing?.replayEpoch.orEmpty(),
                lastSequence = nextSeq,
                authorityEpoch = authorityEpoch ?: existing?.authorityEpoch,
                profileName = profileName?.takeIf { it.isNotBlank() } ?: existing?.profileName,
                updatedAtEpochMs = clockEpochMs(),
            )
        }
        while (sessionMap.size > MAX_WATERMARKS_PER_MACHINE) {
            val oldestKey = sessionMap.entries.asSequence()
                .filter { it.key != sessionId }
                .minByOrNull { it.value.updatedAtEpochMs }
                ?.key
                ?: break
            sessionMap.remove(oldestKey)
        }
    }

    fun removeSessionCursor(
        machineId: String,
        sessionId: String,
    ) {
        perMachineWatermarks[machineId]?.remove(sessionId)
        deltaDeduplicator.resetSession(machineId, sessionId)
    }

    fun clearMachineWatermarks(machineId: String) {
        if (machineId.isBlank()) return
        perMachineWatermarks.remove(machineId)
        perMachineRevisions.remove(machineId)
        deltaDeduplicator.clearMachine(machineId)
    }

    fun getCachedSessionRevision(
        machineId: String,
        profileName: String?,
        sessionId: String,
    ): CachedSessionRevision? {
        if (machineId.isBlank() || sessionId.isBlank()) return null
        val key = SessionRevisionKey(
            normalizedProfile = normalizeRevisionProfileName(profileName),
            sessionId = sessionId,
        )
        return perMachineRevisions[machineId]?.get(key)
    }

    fun updateCachedSessionRevision(
        machineId: String,
        profileName: String?,
        sessionId: String,
        revision: Long,
        executionGeneration: Long? = null,
    ) {
        if (machineId.isBlank() || sessionId.isBlank() || revision < 0L) return
        val key = SessionRevisionKey(
            normalizedProfile = normalizeRevisionProfileName(profileName),
            sessionId = sessionId,
        )
        val machineMap = perMachineRevisions.computeIfAbsent(machineId) { ConcurrentHashMap() }
        machineMap.compute(key) { _, existing ->
            CachedSessionRevision(
                revision = revision,
                executionGeneration = executionGeneration ?: existing?.executionGeneration,
                updatedAtEpochMs = clockEpochMs(),
            )
        }
        while (machineMap.size > MAX_REVISIONS_PER_MACHINE) {
            val oldestKey = machineMap.entries.asSequence()
                .filter { it.key != key }
                .minByOrNull { it.value.updatedAtEpochMs }
                ?.key
                ?: break
            machineMap.remove(oldestKey)
        }
    }

    fun clearMachineRevisions(machineId: String) {
        if (machineId.isBlank()) return
        perMachineRevisions.remove(machineId)
    }

    private fun normalizeRevisionProfileName(profileName: String?): String =
        profileName?.trim()?.lowercase()?.ifBlank { "default" } ?: "default"

    /**
     * Sends a typed JSON-RPC 2.0 request over the active multiplexed WebSocket for [machineId] (`W2-D4`).
     * Automatically hydrates `open_requests` and session watermarks before returning the decoded result.
     */
    suspend fun <Req, Res> sendRpc(
        machineId: String,
        method: String,
        params: Req,
        paramsSerializer: KSerializer<Req>,
        resultSerializer: KSerializer<Res>,
        timeoutMs: Long = rpcTimeoutMs,
    ): Res = withContext(ioDispatcher) {
        val activeSession = connectedSessionRef.get()
        if (activeSession == null || activeSession.machineId != machineId) {
            throw IOException("Gateway WebSocket is not connected for machine '$machineId'.")
        }
        sendTypedRpc(
            machineId = machineId,
            webSocket = activeSession.webSocket,
            socketContext = activeSession.socketContext,
            method = method,
            params = params,
            paramsSerializer = paramsSerializer,
            resultSerializer = resultSerializer,
            timeoutMs = timeoutMs,
        )
    }

    /**
     * Replays events missed after the tracked watermark for [sessionId] via `session.events.since` (`W2-D4`),
     * flagging `transcriptReloadRequired` whenever `snapshot_required`, `truncated`, or a `replay_epoch`
     * rotation occurs.
     */
    suspend fun catchUpSessionEvents(
        machineId: String,
        sessionId: String,
        profile: String? = null,
    ): SessionCatchUpOutcome = withContext(ioDispatcher) {
        val activeSession = connectedSessionRef.get()
        if (activeSession == null || activeSession.machineId != machineId) {
            throw IOException("Gateway WebSocket is not connected for machine '$machineId'.")
        }
        val previousWatermark = getSessionWatermark(machineId, sessionId)
        val params = CanonicalEventsParams(
            sessionId = sessionId,
            profile = profile?.takeIf { it.isNotBlank() } ?: previousWatermark?.profileName,
            lastSequence = previousWatermark?.lastSequence ?: 0L,
            lastSeen = previousWatermark?.lastSequence ?: 0L,
            replayEpoch = previousWatermark?.replayEpoch?.takeIf { it.isNotBlank() },
        )
        try {
            sendRawRpcWithPostHold(
                machineId = machineId,
                webSocket = activeSession.webSocket,
                socketContext = activeSession.socketContext,
                method = GatewayMethods.SESSION_EVENTS_SINCE,
                params = params,
                paramsSerializer = CanonicalEventsParams.serializer(),
            ) { response ->
                val err = response.error
                if (err != null) {
                    throw GatewayRpcException(GatewayMethods.SESSION_EVENTS_SINCE, err)
                }
                val resultElement = response.result
                    ?: throw IOException("JSON-RPC response for '${GatewayMethods.SESSION_EVENTS_SINCE}' omitted result.")
                hydrateSnapshotWatermarkIfPresent(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_EVENTS_SINCE,
                    resultElement = resultElement,
                    fallbackProfileName = params.profile,
                )
                hydrateOpenRequestsFromJson(
                    machineId = machineId,
                    webSocket = activeSession.webSocket,
                    socketContext = activeSession.socketContext,
                    resultElement = resultElement,
                )
                hydrateCanonicalPromptsFromJson(
                    machineId = machineId,
                    socketContext = activeSession.socketContext,
                    resultElement = resultElement,
                    fallbackProfileName = params.profile,
                )
                hydratePendingConnectionFromJson(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_EVENTS_SINCE,
                    resultElement = resultElement,
                    fallbackProfileName = params.profile,
                )
                val result = json.decodeFromJsonElement(CanonicalEventsResult.serializer(), resultElement)
                applyEventsSinceOutcome(
                    machineId = machineId,
                    sessionId = sessionId,
                    previousWatermark = previousWatermark,
                    profileName = params.profile,
                    result = result,
                    socketContext = activeSession.socketContext,
                )
            }
        } catch (rpcEx: GatewayRpcException) {
            if (rpcEx.rpcError.message.contains("not_found", ignoreCase = true)) {
                removeSessionCursor(machineId, sessionId)
                pruneCanonicalControlRequestsForSession(machineId, sessionId)
                pruneConnectionOperationsForSession(machineId, sessionId)
            }
            throw rpcEx
        }
    }

    /**
     * Answers an open `server_request` (`approval`, `clarify`, `sudo`, `secret`, `vault.*`) or
     * canonical shared prompt (`approval.request` / `clarify.request`) over the active WebSocket
     * (`W2-D8`) and removes it from [pendingServerRequests]. Returns `false` without dropping the
     * card if no live socket is currently bound.
     */
    fun respondServerRequest(
        id: String,
        resultJson: JsonElement,
    ): Boolean {
        val activeSession = connectedSessionRef.get() ?: return false
        val currentRequests = _pendingServerRequests.value
        val existingEntry = currentRequests.firstOrNull {
            it.machineId == activeSession.machineId && it.id == id
        }
        if (existingEntry == null && currentRequests.any { it.id == id }) {
            return false
        }
        val rawId = existingEntry?.rawId ?: JsonPrimitive(id)

        if (!activeSession.socketContext.markServerRequestSettled(id)) {
            _pendingServerRequests.update { list ->
                list.filterNot { it.machineId == activeSession.machineId && it.id == id }
            }
            return true
        }

        val canonicalTransport = existingEntry?.transport as? ServerRequestTransport.CanonicalControl
        if (canonicalTransport != null) {
            val dispatched = respondCanonicalControlPrompt(
                activeSession = activeSession,
                entry = existingEntry,
                transport = canonicalTransport,
                resultJson = resultJson,
            )
            if (!dispatched) {
                activeSession.socketContext.unmarkServerRequestSettled(id)
            }
            return dispatched
        }

        val encoded = buildJsonRpcSuccessResponse(
            id = rawId,
            result = resultJson,
            json = json,
        )
        if (!activeSession.webSocket.send(encoded)) {
            activeSession.socketContext.unmarkServerRequestSettled(id)
            return false
        }
        _pendingServerRequests.update { list ->
            list.filterNot { it.machineId == activeSession.machineId && it.id == id }
        }
        return true
    }

    private fun respondCanonicalControlPrompt(
        activeSession: ConnectedSocketSession,
        entry: PendingServerRequest,
        transport: ServerRequestTransport.CanonicalControl,
        resultJson: JsonElement,
    ): Boolean {
        val resolvedProfile = transport.profileName?.takeIf { it.isNotBlank() }
            ?: entry.sessionId.takeIf { it.isNotBlank() }
                ?.let { getSessionWatermark(activeSession.machineId, it)?.profileName }
                ?.takeIf { it.isNotBlank() }
        val rpcId = "hylo-${requestIdCounter.incrementAndGet()}"
        val encodedFrame = when (val payload = entry.payload) {
            is ServerRequestPayload.Approval -> {
                val approvalResult = runCatching {
                    json.decodeFromJsonElement(ApprovalResult.serializer(), resultJson)
                }.getOrNull() ?: return false
                json.encodeToString(
                    JsonRpcRequest.serializer(CanonicalApprovalRespondParams.serializer()),
                    JsonRpcRequest(
                        id = rpcId,
                        method = GatewayMethods.APPROVAL_RESPOND,
                        params = CanonicalApprovalRespondParams(
                            sessionId = entry.sessionId,
                            executionGeneration = transport.executionGeneration,
                            promptId = entry.id,
                            choice = approvalResult.choice.wireValue,
                            profile = resolvedProfile,
                        ),
                    ),
                )
            }

            is ServerRequestPayload.Clarify -> {
                val clarifyResult = runCatching {
                    json.decodeFromJsonElement(ClarifyResult.serializer(), resultJson)
                }.getOrNull() ?: return false
                val answer = formatCanonicalClarifyAnswer(
                    questions = payload.params.questions,
                    clarifyResult = clarifyResult,
                )
                json.encodeToString(
                    JsonRpcRequest.serializer(CanonicalClarifyRespondParams.serializer()),
                    JsonRpcRequest(
                        id = rpcId,
                        method = GatewayMethods.CLARIFY_RESPOND,
                        params = CanonicalClarifyRespondParams(
                            sessionId = entry.sessionId,
                            executionGeneration = transport.executionGeneration,
                            promptId = entry.id,
                            answer = answer,
                            profile = resolvedProfile,
                        ),
                    ),
                )
            }

            else -> return false
        }

        val responseDeferred = CompletableDeferred<IncomingRpcFrame.Response>()
        activeSession.socketContext.registerPendingRpc(rpcId, responseDeferred)
        if (!activeSession.webSocket.send(encodedFrame)) {
            activeSession.socketContext.removePendingRpc(rpcId)
            return false
        }

        _pendingServerRequests.update { list ->
            list.filterNot { it.machineId == activeSession.machineId && it.id == entry.id }
        }

        scope.launch {
            val response = try {
                awaitOnIo(rpcTimeoutMs) { responseDeferred.await() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            } finally {
                activeSession.socketContext.removePendingRpc(rpcId)
            }
            val failedWhileOpen = activeSession.socketContext.currentDisconnectOrNull() == null &&
                (response == null || response.error != null)
            if (failedWhileOpen) {
                activeSession.socketContext.unmarkServerRequestSettled(entry.id)
                if (entry.sessionId.isNotBlank()) {
                    requestSnapshotReload(
                        machineId = activeSession.machineId,
                        sessionId = entry.sessionId,
                        reason = RELOAD_REASON_CANONICAL_PROMPT_RESPOND_FAILED,
                    )
                }
            }
        }
        return true
    }

    fun <T> respondServerRequest(
        id: String,
        result: T,
        serializer: KSerializer<T>,
    ): Boolean = respondServerRequest(
        id = id,
        resultJson = json.encodeToJsonElement(serializer, result),
    )

    /**
     * Submits a per-target approval/skip or `settled_by = "continue"` answer to an open
     * `manage_connections` operation via `connection.respond` (`tui_gateway/methods_connectors.py`).
     * Routes sibling profiles via optional `profile` matching `approval.respond` / `clarify.respond`.
     */
    suspend fun respondConnectionOperation(
        machineId: String,
        sessionId: String,
        opId: String,
        answer: ConnectionAnswer,
        profile: String? = null,
    ): ConnectionRespondResult {
        val existing = _pendingConnectionOperations.value.firstOrNull {
            it.machineId == machineId && it.opId == opId
        }
        val ownerSessionId = existing?.sessionId?.takeIf { it.isNotBlank() } ?: sessionId
        val resolvedProfile = profile?.takeIf { it.isNotBlank() }
            ?: existing?.profileName?.takeIf { it.isNotBlank() }
            ?: ownerSessionId.takeIf { it.isNotBlank() }
                ?.let { getSessionWatermark(machineId, it)?.profileName }
                ?.takeIf { it.isNotBlank() }

        val response = sendRpc(
            machineId = machineId,
            method = GatewayMethods.CONNECTION_RESPOND,
            params = ConnectionRespondParams(
                owner = ConnectionOwner.session(ownerSessionId),
                opId = opId,
                result = answer,
                profile = resolvedProfile,
            ),
            paramsSerializer = ConnectionRespondParams.serializer(),
            resultSerializer = ConnectionRespondResult.serializer(),
        )
        if (response.settled) {
            markConnectionOperationSettled(
                machineId = machineId,
                opId = opId,
                settledSeq = existing?.seq ?: 0L,
            )
        }
        return response
    }

    /**
     * Polls the authoritative snapshot for one open `manage_connections` operation via
     * `connectors.operation.status` and merges it into [pendingConnectionOperations] using
     * monotonic `seq` gating.
     */
    suspend fun getConnectionOperationStatus(
        machineId: String,
        sessionId: String,
        opId: String,
        profile: String? = null,
    ): ConnectionOperationStatus {
        val existing = _pendingConnectionOperations.value.firstOrNull {
            it.machineId == machineId && it.opId == opId
        }
        val ownerSessionId = existing?.sessionId?.takeIf { it.isNotBlank() } ?: sessionId
        val resolvedProfile = profile?.takeIf { it.isNotBlank() }
            ?: existing?.profileName?.takeIf { it.isNotBlank() }
            ?: ownerSessionId.takeIf { it.isNotBlank() }
                ?.let { getSessionWatermark(machineId, it)?.profileName }
                ?.takeIf { it.isNotBlank() }

        val status = sendRpc(
            machineId = machineId,
            method = GatewayMethods.CONNECTORS_OPERATION_STATUS,
            params = ConnectionOperationParams(
                owner = ConnectionOwner.session(ownerSessionId),
                opId = opId,
                profile = resolvedProfile,
            ),
            paramsSerializer = ConnectionOperationParams.serializer(),
            resultSerializer = ConnectionOperationStatus.serializer(),
        )
        applyConnectionStatusSnapshot(
            machineId = machineId,
            sessionId = ownerSessionId,
            profileName = resolvedProfile,
            status = status,
        )
        return status
    }

    /**
     * Nudges the backend to re-read hosted connector accounts immediately after returning from an
     * external OAuth/browser authorization flow (`connectors.operation.wake`).
     */
    suspend fun wakeConnectionOperation(
        machineId: String,
        sessionId: String,
        opId: String,
        profile: String? = null,
    ): ConnectionWakeResult {
        val existing = _pendingConnectionOperations.value.firstOrNull {
            it.machineId == machineId && it.opId == opId
        }
        val ownerSessionId = existing?.sessionId?.takeIf { it.isNotBlank() } ?: sessionId
        val resolvedProfile = profile?.takeIf { it.isNotBlank() }
            ?: existing?.profileName?.takeIf { it.isNotBlank() }
            ?: ownerSessionId.takeIf { it.isNotBlank() }
                ?.let { getSessionWatermark(machineId, it)?.profileName }
                ?.takeIf { it.isNotBlank() }

        return sendRpc(
            machineId = machineId,
            method = GatewayMethods.CONNECTORS_OPERATION_WAKE,
            params = ConnectionOperationParams(
                owner = ConnectionOwner.session(ownerSessionId),
                opId = opId,
                profile = resolvedProfile,
            ),
            paramsSerializer = ConnectionOperationParams.serializer(),
            resultSerializer = ConnectionWakeResult.serializer(),
        )
    }

    /**
     * Sends a JSON-RPC error response for an open `server_request` (`W2-D8`) and removes it from [pendingServerRequests].
     */
    fun rejectServerRequest(
        id: String,
        code: Int = JsonRpcErrorCodes.METHOD_NOT_FOUND,
        message: String = "Request declined",
    ): Boolean {
        val activeSession = connectedSessionRef.get() ?: return false
        val currentRequests = _pendingServerRequests.value
        val existingEntry = currentRequests.firstOrNull {
            it.machineId == activeSession.machineId && it.id == id
        }
        if (existingEntry == null && currentRequests.any { it.id == id }) {
            return false
        }
        val rawId = existingEntry?.rawId ?: JsonPrimitive(id)

        if (existingEntry?.transport is ServerRequestTransport.CanonicalControl) {
            return when (existingEntry.payload) {
                is ServerRequestPayload.Approval -> respondServerRequest(
                    id = id,
                    result = ApprovalResult(choice = ApprovalChoice.DENY),
                    serializer = ApprovalResult.serializer(),
                )
                is ServerRequestPayload.Clarify -> respondServerRequest(
                    id = id,
                    result = ClarifyResult(answers = emptyMap(), outcome = "cancelled"),
                    serializer = ClarifyResult.serializer(),
                )
                else -> false
            }
        }

        if (!activeSession.socketContext.markServerRequestSettled(id)) {
            _pendingServerRequests.update { list ->
                list.filterNot { it.machineId == activeSession.machineId && it.id == id }
            }
            return true
        }

        val encoded = buildJsonRpcErrorResponse(
            id = rawId,
            code = code,
            message = message,
            json = json,
        )
        if (!activeSession.webSocket.send(encoded)) {
            activeSession.socketContext.unmarkServerRequestSettled(id)
            return false
        }
        _pendingServerRequests.update { list ->
            list.filterNot { it.machineId == activeSession.machineId && it.id == id }
        }
        return true
    }

    fun connect(machineId: String, force: Boolean = false) {
        if (machineId.isBlank()) return
        synchronized(stateLock) {
            val currentState = _connectionState.value
            val alreadyManagingSameMachine = !force &&
                _activeMachineId.value == machineId &&
                connectionJob?.isActive == true &&
                currentState !is ConnectionStatus.Disconnected &&
                currentState !is ConnectionStatus.ReauthRequired
            if (alreadyManagingSameMachine) {
                return
            }

            val previousMachine = _activeMachineId.value
            if (previousMachine != null && previousMachine != machineId) {
                _pendingServerRequests.update { list -> list.filterNot { it.machineId == previousMachine } }
                _pendingConnectionOperations.update { list -> list.filterNot { it.machineId == previousMachine } }
                _serverCapabilities.value = emptySet()
            }

            val epoch = connectionEpoch.incrementAndGet()
            activeEpoch = epoch
            connectionJob?.cancel()
            recoveryJob?.cancel()
            recoveryJob = null
            connectedSessionRef.set(null)
            closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "switching session")
            _activeMachineId.value = machineId
            _connectionState.value = ConnectionStatus.Connecting(machineId = machineId)

            connectionJob = scope.launch(createEpochExceptionHandler(epoch, machineId)) {
                runManagedSession(machineId, epoch)
            }
        }
    }

    fun reconnect() {
        synchronized(stateLock) {
            val targetMachineId = _activeMachineId.value
            if (!targetMachineId.isNullOrBlank()) {
                connect(machineId = targetMachineId, force = true)
            } else {
                val epoch = connectionEpoch.incrementAndGet()
                activeEpoch = epoch
                connectionJob?.cancel()
                recoveryJob?.cancel()
                recoveryJob = null
                connectionJob = scope.launch(createEpochExceptionHandler(epoch, "")) {
                    val primary = withContext(ioDispatcher) { machineDao.getPrimaryMachine() }
                    if (primary != null && synchronized(stateLock) { activeEpoch == epoch }) {
                        connect(machineId = primary.machineId, force = true)
                    }
                }
            }
        }
    }

    /**
     * Triggers an immediate reconnect when the OS reports a validated network recovery or
     * interface handoff (Wi-Fi <-> 5G / Tailscale), skipping offline demo sessions.
     */
    fun onNetworkAvailable(networkSwitched: Boolean) {
        val targetMachineId = synchronized(stateLock) { _activeMachineId.value } ?: return
        if (targetMachineId.isBlank() || targetMachineId == DemoModeConstants.DEMO_MACHINE_ID) return
        val status = _connectionState.value
        if (networkSwitched || status !is ConnectionStatus.Connected) {
            reconnect()
        }
    }

    fun disconnect() {
        synchronized(stateLock) {
            activeEpoch = connectionEpoch.incrementAndGet()
            connectionJob?.cancel()
            connectionJob = null
            recoveryJob?.cancel()
            recoveryJob = null
            _activeMachineId.value = null
            connectedSessionRef.set(null)
            _pendingServerRequests.value = emptyList()
            synchronized(connectionOpsLock) {
                settledConnectionOpSeq.clear()
                _pendingConnectionOperations.value = emptyList()
            }
            _serverCapabilities.value = emptySet()
            inFlightReloadKeys.clear()
            perMachineRevisions.clear()
            closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "client disconnect")
            _connectionState.value = ConnectionStatus.Disconnected
        }
    }

    private suspend fun runManagedSession(machineId: String, epoch: Long) = coroutineScope {
        val reconnectJob = launch {
            runReconnectLoop(machineId, epoch)
        }
        val expiryWatcher = if (DemoModeConstants.isDemoMachineId(machineId)) {
            null
        } else {
            launch {
                tokenRefreshCoordinator.sessionExpiredEvents.collect { expired ->
                    if (expired.machineId == machineId) {
                        val becameReauth = updateStateIfEpochCurrent(epoch) {
                            connectedSessionRef.set(null)
                            closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "session expired")
                            _connectionState.value = ConnectionStatus.ReauthRequired(
                                machineId = machineId,
                                reason = expired.detail,
                            )
                        }
                        if (becameReauth) {
                            reconnectJob.cancel()
                        }
                    }
                }
            }
        }

        try {
            reconnectJob.join()
        } finally {
            expiryWatcher?.cancel()
        }
    }

    private suspend fun runReconnectLoop(machineId: String, epoch: Long) {
        var reconnectAttempt = 0
        var refreshedAfter4401 = false

        while (currentCoroutineContext().isActive) {
            val stillValidBeforeTick = synchronized(stateLock) {
                activeEpoch == epoch && _connectionState.value !is ConnectionStatus.ReauthRequired
            }
            if (!stillValidBeforeTick) return

            val machine = withContext(ioDispatcher) { machineDao.getMachineById(machineId) }
            if (machine == null) {
                updateStateIfEpochCurrent(epoch) {
                    if (_connectionState.value !is ConnectionStatus.ReauthRequired) {
                        _connectionState.value = ConnectionStatus.Disconnected
                    }
                }
                return
            }

            val validEndpoint = try {
                withContext(ioDispatcher) {
                    endpointSecurityValidator.requireValid(
                        rawUrl = machine.baseUrl,
                        allowPrivateCleartext = machine.allowPrivateCleartext,
                    )
                }
            } catch (securityEx: EndpointSecurityException) {
                if (securityEx.reason == EndpointRejectionReason.DNS_RESOLUTION_FAILED) {
                    val backoffMs = scheduleBackoff(machineId, epoch, reconnectAttempt, securityEx.message) ?: return
                    reconnectAttempt++
                    delay(backoffMs)
                    continue
                }
                updateStateIfEpochCurrent(epoch) {
                    if (_connectionState.value !is ConnectionStatus.ReauthRequired) {
                        _connectionState.value = ConnectionStatus.Disconnected
                    }
                }
                return
            }

            val ticketResponse = try {
                restClient.mintWsTicket(
                    machineId = machine.machineId,
                    baseUrl = validEndpoint.normalizedBaseUrl,
                    allowPrivateCleartext = machine.allowPrivateCleartext,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                when (val err = netEx.error) {
                    is GatewayNetworkError.SessionExpired -> {
                        updateStateIfEpochCurrent(epoch) {
                            _connectionState.value = ConnectionStatus.ReauthRequired(
                                machineId = machineId,
                                reason = err.detail,
                            )
                        }
                        return
                    }
                    is GatewayNetworkError.EndpointRejected -> {
                        if (err.reason == EndpointRejectionReason.DNS_RESOLUTION_FAILED) {
                            val backoffMs = scheduleBackoff(machineId, epoch, reconnectAttempt, err.message) ?: return
                            reconnectAttempt++
                            delay(backoffMs)
                            continue
                        }
                        updateStateIfEpochCurrent(epoch) {
                            if (_connectionState.value !is ConnectionStatus.ReauthRequired) {
                                _connectionState.value = ConnectionStatus.Disconnected
                            }
                        }
                        return
                    }
                    else -> {
                        val backoffMs = scheduleBackoff(machineId, epoch, reconnectAttempt, err.message) ?: return
                        reconnectAttempt++
                        delay(backoffMs)
                        continue
                    }
                }
            } catch (unexpected: Throwable) {
                val backoffMs = scheduleBackoff(
                    machineId = machineId,
                    epoch = epoch,
                    attempt = reconnectAttempt,
                    errorMessage = unexpected.message ?: unexpected::class.java.simpleName,
                ) ?: return
                reconnectAttempt++
                delay(backoffMs)
                continue
            }

            val isDemo = DemoModeConstants.isDemoMachineId(machineId)
            val creds = if (isDemo) {
                null
            } else {
                withContext(ioDispatcher) {
                    credentialVault.getCredentials(machineId)
                }
            }
            val customHeaders = creds?.customHeaders.orEmpty()
            val accessTokenForSocket = if (isDemo) DemoModeConstants.DEMO_SENTINEL_TOKEN else creds?.accessToken

            val stillValidBeforeSocket = synchronized(stateLock) {
                activeEpoch == epoch && _connectionState.value !is ConnectionStatus.ReauthRequired
            }
            if (!stillValidBeforeSocket || !currentCoroutineContext().isActive) return

            val wsUrl = validEndpoint.toWebSocketUrl("/api/ws")
            val upgradeRequest = Request.Builder()
                .url(wsUrl)
                .withCleartextPolicy(allowPrivateCleartext = machine.allowPrivateCleartext)
                .applyCustomHeaders(customHeaders, allowAuthorization = false)
                .header("Sec-WebSocket-Protocol", buildSubprotocolHeaderValue(ticketResponse.ticket))
                .build()

            val socketContext = ActiveSocketContext(machineId = machineId, epoch = epoch)
            val webSocket = (webSocketFactory ?: wsHttpClient).newWebSocket(upgradeRequest, socketContext.listener)
            val socketHandle = ActiveSocketHandle(webSocket = webSocket, socketContext = socketContext)
            val registeredSocket = synchronized(stateLock) {
                if (activeEpoch != epoch || _connectionState.value is ConnectionStatus.ReauthRequired) {
                    false
                } else {
                    activeSocketHandleRef.set(socketHandle)
                    true
                }
            }
            if (!registeredSocket) {
                socketContext.failAll(SocketDisconnect.Closed(code = NORMAL_CLOSE_CODE, reason = "stale connection"))
                runCatching { webSocket.close(NORMAL_CLOSE_CODE, "stale connection") }
                return
            }
            var currentSessionHandle: ConnectedSocketSession? = null

            val disconnectOutcome: SocketDisconnect = try {
                val readyPayload = awaitOnIo(rpcTimeoutMs) {
                    socketContext.readyDeferred.await()
                }
                val handshakeOutcome = withContext(ioDispatcher) {
                    performAuthorityHandshake(
                        machine = machine,
                        normalizedBaseUrl = validEndpoint.normalizedBaseUrl,
                        webSocket = webSocket,
                        socketContext = socketContext,
                        readyPayload = readyPayload,
                    )
                }

                reconnectAttempt = 0
                refreshedAfter4401 = false
                withContext(ioDispatcher) {
                    machineDao.updateLastConnected(machineId, clockEpochMs())
                }

                // Publish connected session handle BEFORE ConnectionStatus.Connected so observers
                // reacting to Connected can immediately call sendRpc without racing a null ref.
                val publishedSession = ConnectedSocketSession(
                    machineId = machineId,
                    webSocket = webSocket,
                    socketContext = socketContext,
                )
                val published = synchronized(stateLock) {
                    if (activeEpoch != epoch || _connectionState.value is ConnectionStatus.ReauthRequired) {
                        false
                    } else {
                        currentSessionHandle = publishedSession
                        connectedSessionRef.set(publishedSession)
                        _serverCapabilities.value = handshakeOutcome.runtime
                            ?.capabilities
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            ?.toSet()
                            .orEmpty()
                        _connectionState.value = ConnectionStatus.Connected(
                            machineId = machineId,
                            runtime = handshakeOutcome.runtime,
                            usedClientHello = handshakeOutcome.usedClientHello,
                            skin = handshakeOutcome.runtime?.skin ?: readyPayload.skin,
                        )
                        true
                    }
                }
                if (!published) {
                    socketContext.failAll(SocketDisconnect.Closed(code = NORMAL_CLOSE_CODE, reason = "stale connection"))
                    runCatching { webSocket.close(NORMAL_CLOSE_CODE, "stale connection") }
                    return
                }

                awaitDisconnectWithPeriodicPing(
                    webSocket = webSocket,
                    socketContext = socketContext,
                )
            } catch (cancelled: CancellationException) {
                socketContext.failAll(SocketDisconnect.Closed(code = NORMAL_CLOSE_CODE, reason = "cancelled"))
                runCatching { webSocket.close(NORMAL_CLOSE_CODE, "cancelled") }
                if (currentSessionHandle != null) {
                    connectedSessionRef.compareAndSet(currentSessionHandle, null)
                }
                activeSocketHandleRef.compareAndSet(socketHandle, null)
                throw cancelled
            } catch (earlyClose: SocketClosedException) {
                earlyClose.disconnect
            } catch (handshakeError: Throwable) {
                if (handshakeError is GatewayNetworkException &&
                    handshakeError.error is GatewayNetworkError.SessionExpired
                ) {
                    socketContext.failAll(SocketDisconnect.Closed(code = NORMAL_CLOSE_CODE, reason = "session expired"))
                    runCatching { webSocket.close(NORMAL_CLOSE_CODE, "session expired") }
                    updateStateIfEpochCurrent(epoch) {
                        _connectionState.value = ConnectionStatus.ReauthRequired(
                            machineId = machineId,
                            reason = handshakeError.error.detail,
                        )
                    }
                    return
                }
                socketContext.failAll(SocketDisconnect.Failed(handshakeError, httpCode = null))
                runCatching { webSocket.close(PROTOCOL_RETRY_CLOSE_CODE, "handshake retry") }
                SocketDisconnect.Failed(handshakeError, httpCode = null)
            } finally {
                if (currentSessionHandle != null) {
                    connectedSessionRef.compareAndSet(currentSessionHandle, null)
                }
                activeSocketHandleRef.compareAndSet(socketHandle, null)
            }

            val shouldAbortReconnect = synchronized(stateLock) {
                activeEpoch != epoch || _connectionState.value is ConnectionStatus.ReauthRequired
            }
            if (shouldAbortReconnect) {
                return
            }

            val isWsAuthRejection = (disconnectOutcome is SocketDisconnect.Closed &&
                disconnectOutcome.code == WS_CLOSE_AUTH_REJECTED) ||
                (disconnectOutcome is SocketDisconnect.Failed && disconnectOutcome.httpCode == 401)

            if (isWsAuthRejection) {
                if (refreshedAfter4401) {
                    val expired = tokenRefreshCoordinator.markSessionExpired(
                        machineId = machineId,
                        detail = "Gateway rejected WebSocket credentials after refresh. Sign in again.",
                    )
                    updateStateIfEpochCurrent(epoch) {
                        _connectionState.value = ConnectionStatus.ReauthRequired(
                            machineId = machineId,
                            reason = expired.detail,
                        )
                    }
                    return
                }

                val refreshOutcome = tokenRefreshCoordinator.refresh(
                    machineId = machine.machineId,
                    baseUrl = validEndpoint.normalizedBaseUrl,
                    allowPrivateCleartext = machine.allowPrivateCleartext,
                    failedAccessToken = accessTokenForSocket,
                )
                when (refreshOutcome) {
                    is AuthRefreshOutcome.Refreshed -> {
                        refreshedAfter4401 = true
                        continue
                    }
                    is AuthRefreshOutcome.SessionExpired -> {
                        updateStateIfEpochCurrent(epoch) {
                            _connectionState.value = ConnectionStatus.ReauthRequired(
                                machineId = machineId,
                                reason = refreshOutcome.detail,
                            )
                        }
                        return
                    }
                    is AuthRefreshOutcome.TransientFailure -> {
                        val backoffMs = scheduleBackoff(
                            machineId = machineId,
                            epoch = epoch,
                            attempt = reconnectAttempt,
                            errorMessage = refreshOutcome.error.message,
                        ) ?: return
                        reconnectAttempt++
                        delay(backoffMs)
                        continue
                    }
                }
            }

            val disconnectSummary = when (disconnectOutcome) {
                is SocketDisconnect.Closed ->
                    "Connection closed (${disconnectOutcome.code}${disconnectOutcome.reason.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()})"
                is SocketDisconnect.Failed ->
                    disconnectOutcome.throwable.message ?: disconnectOutcome.throwable::class.java.simpleName
            }
            val backoffMs = scheduleBackoff(
                machineId = machineId,
                epoch = epoch,
                attempt = reconnectAttempt,
                errorMessage = disconnectSummary,
            ) ?: return
            reconnectAttempt++
            delay(backoffMs)
        }
    }

    private suspend fun performAuthorityHandshake(
        machine: MachineEntity,
        normalizedBaseUrl: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        readyPayload: GatewayReadyPayload,
    ): HandshakeOutcome {
        val normalizedIdentity = clientIdentity.normalizedForGateway()
        val capabilities = ClientCapabilitiesParams(
            serverRequests = true,
            client = normalizedIdentity,
        )
        var usedClientHello = false
        val trackedSnapshot = perMachineWatermarks[machine.machineId]?.toMap().orEmpty()

        if (readyPayload.resumedHandshake == true) {
            val watermarksMap = trackedSnapshot.mapValues { it.value.lastSequence }
            val epochsMap = trackedSnapshot
                .mapNotNull { (sid, wm) -> wm.replayEpoch.takeIf { it.isNotBlank() }?.let { sid to it } }
                .toMap()
            val profilesMap = trackedSnapshot
                .mapNotNull { (sid, wm) -> wm.profileName?.takeIf { it.isNotBlank() }?.let { sid to it } }
                .toMap()

            val helloParams = ClientHelloParams(
                capabilities = capabilities,
                watermarks = watermarksMap,
                sessionEpochs = epochsMap,
                sessionProfiles = profilesMap.takeIf { it.isNotEmpty() },
            )
            usedClientHello = sendRawRpcWithPostHold(
                machineId = machine.machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                method = GatewayMethods.CLIENT_HELLO,
                params = helloParams,
                paramsSerializer = ClientHelloParams.serializer(),
            ) { helloResponse ->
                val helloErr = helloResponse.error
                if (helloErr != null) {
                    if (helloErr.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                        false
                    } else {
                        throw GatewayRpcException(GatewayMethods.CLIENT_HELLO, helloErr)
                    }
                } else {
                    val resultElement = helloResponse.result
                        ?: throw IOException("client.hello response omitted result")
                    val resumed = json.decodeFromJsonElement(SessionResumedResult.serializer(), resultElement)
                    applyClientHelloReplay(
                        machineId = machine.machineId,
                        previousWatermarks = trackedSnapshot,
                        resumed = resumed,
                        webSocket = webSocket,
                        socketContext = socketContext,
                    )
                    true
                }
            }
            if (!usedClientHello) {
                pruneLegacyServerRequestsForMachine(machine.machineId)
                val capResult = sendClientCapabilitiesWithFallback(
                    machineId = machine.machineId,
                    webSocket = webSocket,
                    socketContext = socketContext,
                    capabilities = capabilities,
                )
                socketContext.declinesNotShown = capResult.declinesNotShown
                replayTrackedSessionsFallback(
                    machineId = machine.machineId,
                    webSocket = webSocket,
                    socketContext = socketContext,
                    tracked = trackedSnapshot,
                )
            }
        } else {
            pruneLegacyServerRequestsForMachine(machine.machineId)
            val capResult = sendClientCapabilitiesWithFallback(
                machineId = machine.machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                capabilities = capabilities,
            )
            socketContext.declinesNotShown = capResult.declinesNotShown
            replayTrackedSessionsFallback(
                machineId = machine.machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                tracked = trackedSnapshot,
            )
            usedClientHello = false
        }

        return coroutineScope {
            val runtimeDeferred = async {
                val resp = sendRawRpc(
                    webSocket = webSocket,
                    socketContext = socketContext,
                    method = GatewayMethods.RUNTIME_DESCRIBE,
                    params = EmptyRpcParams(),
                    paramsSerializer = EmptyRpcParams.serializer(),
                )
                val err = resp.error
                when {
                    err == null && resp.result != null ->
                        json.decodeFromJsonElement(RuntimeDescribeResult.serializer(), resp.result!!)
                    err != null && err.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> null
                    err != null -> throw GatewayRpcException(GatewayMethods.RUNTIME_DESCRIBE, err)
                    else -> null
                }
            }

            val profilesDeferred = async {
                val resp = sendRawRpc(
                    webSocket = webSocket,
                    socketContext = socketContext,
                    method = GatewayMethods.PROFILES_LIST,
                    params = ProfilesListParams(includeSessions = true),
                    paramsSerializer = ProfilesListParams.serializer(),
                )
                val err = resp.error
                val rpcProfiles = when {
                    err == null && resp.result != null ->
                        json.decodeFromJsonElement(ProfilesListResult.serializer(), resp.result!!)
                    err != null && err.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> null
                    err != null -> throw GatewayRpcException(GatewayMethods.PROFILES_LIST, err)
                    else -> null
                }
                if (rpcProfiles != null && rpcProfiles.profiles.isNotEmpty()) {
                    rpcProfiles
                } else {
                    try {
                        restClient.listProfiles(
                            machineId = machine.machineId,
                            baseUrl = normalizedBaseUrl,
                            allowPrivateCleartext = machine.allowPrivateCleartext,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (netEx: GatewayNetworkException) {
                        if (netEx.error is GatewayNetworkError.SessionExpired) throw netEx
                        rpcProfiles
                    } catch (_: Throwable) {
                        rpcProfiles
                    }
                }
            }

            val runtimeResult = runtimeDeferred.await()
            val profilesResult = profilesDeferred.await()

            if (profilesResult != null && profilesResult.profiles.isNotEmpty()) {
                withContext(ioDispatcher) {
                    agentProfileDao.syncDescriptorsForMachine(
                        machineId = machine.machineId,
                        descriptors = profilesResult.profiles,
                        updatedAtEpochMs = clockEpochMs(),
                    )
                    if (profilesResult.profiles.none { it.name == machine.activeProfileName }) {
                        val fallbackProfile = profilesResult.profiles.firstOrNull { it.isDefault }?.name
                            ?: profilesResult.profiles.first().name
                        machineDao.updateActiveProfile(machine.machineId, fallbackProfile)
                    }
                }
            }

            HandshakeOutcome(
                runtime = runtimeResult,
                usedClientHello = usedClientHello,
            )
        }
    }

    private suspend fun sendClientCapabilitiesWithFallback(
        machineId: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        capabilities: ClientCapabilitiesParams,
    ): ClientCapabilitiesResult {
        val firstResp = sendRawRpc(
            webSocket = webSocket,
            socketContext = socketContext,
            method = GatewayMethods.CLIENT_CAPABILITIES,
            params = capabilities,
            paramsSerializer = ClientCapabilitiesParams.serializer(),
        )
        val err = firstResp.error
        return if (err != null) {
            if (capabilities.client != null && (err.code == JsonRpcErrorCodes.INVALID_PARAMS || err.code == 4000 || err.code == 4001)) {
                sendTypedRpc(
                    machineId = machineId,
                    webSocket = webSocket,
                    socketContext = socketContext,
                    method = GatewayMethods.CLIENT_CAPABILITIES,
                    params = ClientCapabilitiesParams(serverRequests = capabilities.serverRequests),
                    paramsSerializer = ClientCapabilitiesParams.serializer(),
                    resultSerializer = ClientCapabilitiesResult.serializer(),
                )
            } else {
                throw GatewayRpcException(GatewayMethods.CLIENT_CAPABILITIES, err)
            }
        } else {
            val resultElement = firstResp.result
                ?: throw IOException("JSON-RPC response for '${GatewayMethods.CLIENT_CAPABILITIES}' omitted result.")
            json.decodeFromJsonElement(ClientCapabilitiesResult.serializer(), resultElement)
        }
    }

    private suspend fun replayTrackedSessionsFallback(
        machineId: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        tracked: Map<String, ReplayWatermark>,
    ) {
        for ((sessionId, previousWatermark) in tracked) {
            sendRawRpcWithPostHold(
                machineId = machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                method = GatewayMethods.SESSION_EVENTS_SINCE,
                params = CanonicalEventsParams(
                    sessionId = sessionId,
                    profile = previousWatermark.profileName,
                    lastSequence = previousWatermark.lastSequence,
                    lastSeen = previousWatermark.lastSequence,
                    replayEpoch = previousWatermark.replayEpoch.takeIf { it.isNotBlank() },
                ),
                paramsSerializer = CanonicalEventsParams.serializer(),
            ) { resp ->
                if (resp.error == null && resp.result != null) {
                    hydrateOpenRequestsFromJson(
                        machineId = machineId,
                        webSocket = webSocket,
                        socketContext = socketContext,
                        resultElement = resp.result!!,
                    )
                    val decoded = runCatching {
                        json.decodeFromJsonElement(CanonicalEventsResult.serializer(), resp.result!!)
                    }.getOrNull()
                    if (decoded != null) {
                        applyEventsSinceOutcome(
                            machineId = machineId,
                            sessionId = sessionId,
                            previousWatermark = previousWatermark,
                            profileName = previousWatermark.profileName,
                            result = decoded,
                            socketContext = socketContext,
                        )
                    }
                }
            }
        }
    }

    private fun pruneLegacyServerRequestsForMachine(machineId: String) {
        _pendingServerRequests.update { existing ->
            existing.filterNot { req ->
                req.machineId == machineId &&
                    req.transport is ServerRequestTransport.JsonRpcResponse
            }
        }
    }

    private fun pruneCanonicalControlRequestsForSession(machineId: String, sessionId: String) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        _pendingServerRequests.update { existing ->
            existing.filterNot { req ->
                req.machineId == machineId &&
                    req.sessionId == sessionId &&
                    req.transport is ServerRequestTransport.CanonicalControl
            }
        }
    }

    private fun pruneConnectionOperationsForSession(
        machineId: String,
        sessionId: String,
        alternateSessionId: String? = null,
    ) {
        if (machineId.isBlank()) return
        val ids = setOfNotNull(
            sessionId.takeIf { it.isNotBlank() },
            alternateSessionId?.takeIf { it.isNotBlank() },
        )
        if (ids.isEmpty()) return
        synchronized(connectionOpsLock) {
            _pendingConnectionOperations.update { existing ->
                existing.filterNot { op ->
                    op.machineId == machineId &&
                        (op.sessionId in ids || (op.storedSessionId.isNotBlank() && op.storedSessionId in ids))
                }
            }
        }
    }

    private fun markConnectionOperationSettled(
        machineId: String,
        opId: String,
        settledSeq: Long,
    ) {
        if (machineId.isBlank() || opId.isBlank()) return
        val key = "$machineId\u0000$opId"
        synchronized(connectionOpsLock) {
            val prev = settledConnectionOpSeq[key]
            if (prev == null || settledSeq >= prev) {
                settledConnectionOpSeq[key] = settledSeq
                while (settledConnectionOpSeq.size > MAX_ANSWERED_SERVER_REQUEST_IDS) {
                    val oldestKey = settledConnectionOpSeq.keys.firstOrNull() ?: break
                    settledConnectionOpSeq.remove(oldestKey)
                }
            }
            _pendingConnectionOperations.update { existing ->
                existing.filterNot { it.machineId == machineId && it.opId == opId }
            }
        }
    }

    private fun handleConnectionRequest(
        machineId: String,
        sessionId: String,
        payload: ConnectionRequestPayload,
        storedSessionId: String = "",
        profileName: String? = null,
    ) {
        val opId = payload.opId.trim()
        if (machineId.isBlank() || opId.isBlank()) return
        val cleanSessionId = sessionId.trim()
        val cleanStoredId = storedSessionId.trim()
        val key = "$machineId\u0000$opId"
        synchronized(connectionOpsLock) {
            val settledSeq = settledConnectionOpSeq[key]
            if (settledSeq != null && payload.seq <= settledSeq) {
                return
            }
            val currentList = _pendingConnectionOperations.value
            val existingIdx = currentList.indexOfFirst { it.machineId == machineId && it.opId == opId }
            val existing = currentList.getOrNull(existingIdx)
            if (existing != null && payload.seq <= existing.seq) {
                return
            }
            val resolvedProfile = profileName?.takeIf { it.isNotBlank() }
                ?: existing?.profileName?.takeIf { it.isNotBlank() }
                ?: cleanSessionId.takeIf { it.isNotBlank() }
                    ?.let { getSessionWatermark(machineId, it)?.profileName }
                    ?.takeIf { it.isNotBlank() }
            val next = PendingConnectionOperation(
                opId = opId,
                machineId = machineId,
                sessionId = cleanSessionId.ifBlank { existing?.sessionId.orEmpty() },
                storedSessionId = cleanStoredId.ifBlank { existing?.storedSessionId.orEmpty() },
                profileName = resolvedProfile,
                seq = payload.seq,
                deadlineAtEpochSeconds = payload.deadlineAt,
                timeoutSeconds = payload.timeoutSeconds.takeIf { it > 0.0 } ?: existing?.timeoutSeconds ?: 0.0,
                targets = payload.targets,
                toolCallId = payload.toolCallId ?: existing?.toolCallId,
                display = payload.display ?: existing?.display,
                lastDetail = existing?.lastDetail,
                receivedAtEpochMs = existing?.receivedAtEpochMs ?: clockEpochMs(),
            )
            _pendingConnectionOperations.value = if (existingIdx >= 0) {
                currentList.toMutableList().apply { this[existingIdx] = next }
            } else {
                // Only one open connection operation per session at a time; drop any older op for the same session.
                val filtered = if (next.sessionId.isNotBlank()) {
                    currentList.filterNot {
                        it.machineId == machineId && it.sessionId == next.sessionId && it.opId != opId
                    }
                } else {
                    currentList
                }
                filtered + next
            }
        }
    }

    private fun handleConnectionUpdate(
        machineId: String,
        envelopeSessionId: String,
        payload: ConnectionUpdatePayload,
    ) {
        val opId = payload.opId.trim()
        if (machineId.isBlank() || opId.isBlank()) return
        val ownerSessionId = payload.owner.sessionId?.trim().orEmpty().ifBlank { envelopeSessionId.trim() }
        val key = "$machineId\u0000$opId"
        synchronized(connectionOpsLock) {
            val settledSeq = settledConnectionOpSeq[key]
            if (settledSeq != null && payload.seq <= settledSeq) {
                return
            }
            val currentList = _pendingConnectionOperations.value
            val existingIdx = currentList.indexOfFirst { it.machineId == machineId && it.opId == opId }
            val existing = currentList.getOrNull(existingIdx)
            if (existing != null && payload.seq <= existing.seq) {
                return
            }
            if (payload.isSettled) {
                settledConnectionOpSeq[key] = payload.seq
                while (settledConnectionOpSeq.size > MAX_ANSWERED_SERVER_REQUEST_IDS) {
                    val oldestKey = settledConnectionOpSeq.keys.firstOrNull() ?: break
                    settledConnectionOpSeq.remove(oldestKey)
                }
                if (existingIdx >= 0) {
                    _pendingConnectionOperations.value = currentList.filterNot {
                        it.machineId == machineId && it.opId == opId
                    }
                }
                return
            }
            // Account-owned operations without an active session card are ignored in chat cards unless already tracked.
            if (!payload.owner.isSessionOwner && existing == null && ownerSessionId.isBlank()) {
                return
            }
            val resolvedSessionId = ownerSessionId.ifBlank { existing?.sessionId.orEmpty() }
            val resolvedProfile = existing?.profileName?.takeIf { it.isNotBlank() }
                ?: resolvedSessionId.takeIf { it.isNotBlank() }
                    ?.let { getSessionWatermark(machineId, it)?.profileName }
                    ?.takeIf { it.isNotBlank() }
            val next = PendingConnectionOperation(
                opId = opId,
                machineId = machineId,
                sessionId = resolvedSessionId,
                storedSessionId = existing?.storedSessionId.orEmpty(),
                profileName = resolvedProfile,
                seq = payload.seq,
                deadlineAtEpochSeconds = payload.deadlineAt,
                timeoutSeconds = existing?.timeoutSeconds ?: 0.0,
                targets = payload.targets,
                toolCallId = existing?.toolCallId,
                display = existing?.display,
                lastDetail = payload.detail?.takeIf { it.isNotBlank() } ?: existing?.lastDetail,
                receivedAtEpochMs = existing?.receivedAtEpochMs ?: clockEpochMs(),
            )
            _pendingConnectionOperations.value = if (existingIdx >= 0) {
                currentList.toMutableList().apply { this[existingIdx] = next }
            } else {
                currentList + next
            }
        }
    }

    private fun applyConnectionStatusSnapshot(
        machineId: String,
        sessionId: String,
        profileName: String?,
        status: ConnectionOperationStatus,
    ) {
        handleConnectionUpdate(
            machineId = machineId,
            envelopeSessionId = sessionId,
            payload = ConnectionUpdatePayload(
                opId = status.opId,
                seq = status.seq,
                deadlineAt = status.deadlineAt,
                settled = status.settled,
                settledAt = status.settledAt,
                settledBy = status.settledBy,
                targets = status.targets,
                owner = ConnectionOwner.session(sessionId),
            ),
        )
        if (!profileName.isNullOrBlank()) {
            synchronized(connectionOpsLock) {
                _pendingConnectionOperations.update { list ->
                    list.map { op ->
                        if (op.machineId == machineId && op.opId == status.opId && op.profileName.isNullOrBlank()) {
                            op.copy(profileName = profileName)
                        } else {
                            op
                        }
                    }
                }
            }
        }
    }

    private fun applyClientHelloReplay(
        machineId: String,
        previousWatermarks: Map<String, ReplayWatermark>,
        resumed: SessionResumedResult,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
    ) {
        socketContext.declinesNotShown = resumed.capabilitiesResult.declinesNotShown
        val activeOpenIds = resumed.openRequests.map { it.id }.toSet()
        _pendingServerRequests.update { existing ->
            existing.filter { req ->
                req.machineId != machineId ||
                    req.transport is ServerRequestTransport.CanonicalControl ||
                    req.id in activeOpenIds
            }
        }

        for (openReq in resumed.openRequests) {
            handleIncomingServerRequest(
                machineId = machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                id = openReq.id,
                rawId = JsonPrimitive(openReq.id),
                method = openReq.method,
                params = openReq.params,
                isReplayed = true,
            )
        }

        for (snapshot in resumed.perSessionReplay) {
            if (snapshot.error == "not_found") {
                removeSessionCursor(machineId, snapshot.sessionId)
                pruneCanonicalControlRequestsForSession(machineId, snapshot.sessionId)
                pruneConnectionOperationsForSession(machineId, snapshot.sessionId)
                continue
            }
            if (snapshot.error != null) {
                continue
            }
            val previous = previousWatermarks[snapshot.sessionId]
            val resolvedEpoch = snapshot.replayEpoch.ifBlank { snapshot.epoch }
            val epochChanged = previous != null &&
                previous.replayEpoch.isNotBlank() &&
                resolvedEpoch.isNotBlank() &&
                previous.replayEpoch != resolvedEpoch
            val reloadRequired = snapshot.snapshotRequired || snapshot.truncated || epochChanged
            if (reloadRequired) {
                deltaDeduplicator.resetSession(machineId, snapshot.sessionId)
            }

            val maxEventSeq = snapshot.events.maxOfOrNull { it.seq } ?: 0L
            val resolvedSeq = maxOf(snapshot.latestSeq, snapshot.lastSequence, maxEventSeq)
            if (resolvedSeq > 0L || resolvedEpoch.isNotBlank()) {
                updateSessionCursor(
                    machineId = machineId,
                    sessionId = snapshot.sessionId,
                    seq = resolvedSeq,
                    epoch = resolvedEpoch,
                    profileName = previous?.profileName,
                )
            }

            for (replayEvt in snapshot.events) {
                val decodedEvent = decodeGatewayEvent(replayEvt.type, replayEvt.payload, json)
                processAndEmitEvent(
                    machineId = machineId,
                    envelope = GatewayEventEnvelope(
                        event = decodedEvent,
                        sessionId = replayEvt.sessionId.ifBlank { snapshot.sessionId },
                        seq = replayEvt.seq,
                        replayEpoch = replayEvt.replayEpoch.ifBlank { resolvedEpoch }.takeIf { it.isNotBlank() },
                        authorityEpoch = replayEvt.authorityEpoch,
                        executionGeneration = replayEvt.executionGeneration,
                        admissionId = replayEvt.admissionId,
                        isReplay = true,
                    ),
                    socketContext = socketContext,
                )
            }

            if (reloadRequired) {
                val reason = when {
                    snapshot.snapshotRequired -> "snapshot_required"
                    snapshot.truncated -> "truncated"
                    else -> "replay_epoch_changed"
                }
                requestSnapshotReload(
                    machineId = machineId,
                    sessionId = snapshot.sessionId,
                    reason = reason,
                )
            }
        }
    }

    private fun applyEventsSinceOutcome(
        machineId: String,
        sessionId: String,
        previousWatermark: ReplayWatermark?,
        profileName: String?,
        result: CanonicalEventsResult,
        socketContext: ActiveSocketContext?,
    ): SessionCatchUpOutcome {
        val resolvedEpoch = result.replayEpoch.ifBlank { result.epoch }
        val epochChanged = previousWatermark != null &&
            previousWatermark.replayEpoch.isNotBlank() &&
            resolvedEpoch.isNotBlank() &&
            previousWatermark.replayEpoch != resolvedEpoch
        val reloadRequired = result.snapshotRequired || result.truncated || epochChanged
        if (reloadRequired) {
            deltaDeduplicator.resetSession(machineId, sessionId)
        }

        val maxEventSeq = result.events.maxOfOrNull { it.seq } ?: 0L
        val resolvedSeq = maxOf(result.latestSeq, result.lastSequence, maxEventSeq)
        if (resolvedSeq > 0L || resolvedEpoch.isNotBlank()) {
            updateSessionCursor(
                machineId = machineId,
                sessionId = sessionId,
                seq = resolvedSeq,
                epoch = resolvedEpoch,
                profileName = profileName ?: previousWatermark?.profileName,
            )
        }

        for (replayEvt in result.events) {
            val decodedEvent = decodeGatewayEvent(replayEvt.type, replayEvt.payload, json)
            processAndEmitEvent(
                machineId = machineId,
                envelope = GatewayEventEnvelope(
                    event = decodedEvent,
                    sessionId = replayEvt.sessionId.ifBlank { sessionId },
                    seq = replayEvt.seq,
                    replayEpoch = replayEvt.replayEpoch.ifBlank { resolvedEpoch }.takeIf { it.isNotBlank() },
                    authorityEpoch = replayEvt.authorityEpoch,
                    executionGeneration = replayEvt.executionGeneration,
                    admissionId = replayEvt.admissionId,
                    isReplay = true,
                ),
                socketContext = socketContext,
            )
        }

        if (reloadRequired) {
            val reason = when {
                result.snapshotRequired -> "snapshot_required"
                result.truncated -> "truncated"
                else -> "replay_epoch_changed"
            }
            requestSnapshotReload(
                machineId = machineId,
                sessionId = sessionId,
                reason = reason,
            )
        }

        return SessionCatchUpOutcome(
            sessionId = sessionId,
            eventsResult = result,
            replayEpochChanged = epochChanged,
            transcriptReloadRequired = reloadRequired,
        )
    }

    private fun processAndEmitEvent(
        machineId: String,
        envelope: GatewayEventEnvelope,
        socketContext: ActiveSocketContext?,
    ) {
        if (socketContext != null && socketContext.isStaleOrClosed()) {
            return
        }
        val sessionId = envelope.sessionId?.takeIf { it.isNotBlank() }
        if (sessionId != null && (envelope.seq != null || !envelope.replayEpoch.isNullOrBlank())) {
            updateSessionCursor(
                machineId = machineId,
                sessionId = sessionId,
                seq = envelope.seq ?: (getSessionWatermark(machineId, sessionId)?.lastSequence ?: 0L),
                epoch = envelope.replayEpoch,
                authorityEpoch = envelope.authorityEpoch,
            )
        }

        val filteredEvent = deltaDeduplicator.filterEvent(
            machineId = machineId,
            sessionId = sessionId,
            event = envelope.event,
        ) ?: return

        when (filteredEvent) {
            is GatewayEvent.GatewayReady -> {
                socketContext?.readyDeferred?.complete(filteredEvent.payload)
            }
            is GatewayEvent.SkinChanged -> {
                _connectionState.update { current ->
                    if (current is ConnectionStatus.Connected && current.machineId == machineId) {
                        current.copy(skin = filteredEvent.payload)
                    } else {
                        current
                    }
                }
            }
            is GatewayEvent.RequestCancel -> {
                val cancelledId = filteredEvent.payload.id
                if (cancelledId.isNotBlank()) {
                    socketContext?.markServerRequestSettled(cancelledId)
                    _pendingServerRequests.update { list ->
                        list.filterNot { it.machineId == machineId && it.id == cancelledId }
                    }
                }
            }
            is GatewayEvent.ApprovalRequest -> {
                handleCanonicalPendingPrompt(
                    machineId = machineId,
                    socketContext = socketContext,
                    sessionId = sessionId.orEmpty(),
                    prompt = filteredEvent.payload,
                    fallbackKind = ServerRequestMethods.APPROVAL,
                    fallbackExecutionGeneration = envelope.executionGeneration,
                    profileName = sessionId?.let { getSessionWatermark(machineId, it)?.profileName },
                    isReplayed = envelope.isReplay,
                )
            }
            is GatewayEvent.ClarifyRequest -> {
                handleCanonicalPendingPrompt(
                    machineId = machineId,
                    socketContext = socketContext,
                    sessionId = sessionId.orEmpty(),
                    prompt = filteredEvent.payload,
                    fallbackKind = ServerRequestMethods.CLARIFY,
                    fallbackExecutionGeneration = envelope.executionGeneration,
                    profileName = sessionId?.let { getSessionWatermark(machineId, it)?.profileName },
                    isReplayed = envelope.isReplay,
                )
            }
            is GatewayEvent.ApprovalSettled -> {
                val settledId = filteredEvent.payload.promptId
                if (settledId.isNotBlank()) {
                    socketContext?.markServerRequestSettled(settledId)
                    _pendingServerRequests.update { list ->
                        list.filterNot { it.machineId == machineId && it.id == settledId }
                    }
                }
            }
            is GatewayEvent.ClarifySettled -> {
                val settledId = filteredEvent.payload.promptId
                if (settledId.isNotBlank()) {
                    socketContext?.markServerRequestSettled(settledId)
                    _pendingServerRequests.update { list ->
                        list.filterNot { it.machineId == machineId && it.id == settledId }
                    }
                }
            }
            is GatewayEvent.ConnectionRequest -> {
                handleConnectionRequest(
                    machineId = machineId,
                    sessionId = sessionId.orEmpty(),
                    payload = filteredEvent.payload,
                    profileName = sessionId?.let { getSessionWatermark(machineId, it)?.profileName },
                )
            }
            is GatewayEvent.ConnectionUpdate -> {
                handleConnectionUpdate(
                    machineId = machineId,
                    envelopeSessionId = sessionId.orEmpty(),
                    payload = filteredEvent.payload,
                )
            }
            else -> Unit
        }

        val outboundEnvelope = envelope.copy(event = filteredEvent)
        if (isHighRateDeltaEvent(filteredEvent)) {
            if (!_deltaEvents.tryEmit(outboundEnvelope)) {
                if (!sessionId.isNullOrBlank()) {
                    requestSnapshotReload(machineId, sessionId, RELOAD_REASON_EVENT_BUFFER_OVERFLOW)
                }
            }
        } else {
            if (!_controlEvents.tryEmit(outboundEnvelope)) {
                if (!sessionId.isNullOrBlank()) {
                    requestSnapshotReload(machineId, sessionId, RELOAD_REASON_EVENT_BUFFER_OVERFLOW)
                } else {
                    enqueueControlOverflow(outboundEnvelope)
                }
            }
        }
    }

    private fun enqueueControlOverflow(envelope: GatewayEventEnvelope) {
        if (controlOverflowDrainStarted.compareAndSet(false, true)) {
            scope.launch {
                for (pending in controlOverflowChannel) {
                    _controlEvents.emit(pending)
                }
            }
        }
        controlOverflowChannel.trySend(envelope)
    }

    private fun requestSnapshotReload(machineId: String, sessionId: String, reason: String) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        if (_snapshotReloadRequired.subscriptionCount.value == 0) {
            return
        }
        val key = ReloadKey(machineId = machineId, sessionId = sessionId)
        val nowMs = clockEpochMs()
        val prevMs = inFlightReloadKeys[key]
        if (prevMs != null && nowMs - prevMs < RELOAD_DEBOUNCE_MS) {
            return
        }
        inFlightReloadKeys[key] = nowMs
        val signal = SessionReloadSignal(machineId = machineId, sessionId = sessionId, reason = reason)
        if (!_snapshotReloadRequired.tryEmit(signal)) {
            scope.launch {
                val emitted = runCatching { _snapshotReloadRequired.emit(signal); true }.getOrDefault(false)
                if (!emitted) {
                    inFlightReloadKeys.remove(key, nowMs)
                }
            }
        }
    }

    private fun handleIncomingServerRequest(
        machineId: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        id: String,
        rawId: JsonPrimitive,
        method: String,
        params: JsonObject,
        isReplayed: Boolean,
    ) {
        if (socketContext.isStaleOrClosed()) {
            return
        }
        if (id.isBlank() || socketContext.isServerRequestSettled(id)) {
            return
        }

        val payload = decodeServerRequestPayload(
            method = method,
            params = params,
            json = json,
        )
        when (payload) {
            is ServerRequestPayload.Unsupported -> {
                val errorCode = if (socketContext.declinesNotShown) {
                    JsonRpcErrorCodes.NOT_SHOWN
                } else {
                    JsonRpcErrorCodes.METHOD_NOT_FOUND
                }
                val errorMessage = if (socketContext.declinesNotShown) {
                    "not shown"
                } else {
                    "not implemented yet"
                }
                socketContext.replyErrorOnce(
                    webSocket = webSocket,
                    idString = id,
                    rawId = rawId,
                    code = errorCode,
                    message = errorMessage,
                )
            }

            is ServerRequestPayload.Approval -> {
                if (!payload.params.hasRequiredTarget()) {
                    socketContext.replyErrorOnce(
                        webSocket = webSocket,
                        idString = id,
                        rawId = rawId,
                        code = JsonRpcErrorCodes.INVALID_PARAMS,
                        message = "approval request missing required path or host",
                    )
                } else {
                    enqueuePendingServerRequest(
                        machineId = machineId,
                        id = id,
                        rawId = rawId,
                        method = method,
                        payload = payload,
                        isReplayed = isReplayed,
                    )
                }
            }

            is ServerRequestPayload.Clarify,
            is ServerRequestPayload.Sudo,
            is ServerRequestPayload.Secret,
            is ServerRequestPayload.VaultCode,
            is ServerRequestPayload.VaultUnlock,
            is ServerRequestPayload.VaultSaveLogin,
            is ServerRequestPayload.BrowserHandoff,
            -> {
                enqueuePendingServerRequest(
                    machineId = machineId,
                    id = id,
                    rawId = rawId,
                    method = method,
                    payload = payload,
                    isReplayed = isReplayed,
                )
            }
        }
    }

    private fun handleCanonicalPendingPrompt(
        machineId: String,
        socketContext: ActiveSocketContext?,
        sessionId: String,
        prompt: CanonicalPendingPrompt,
        fallbackKind: String?,
        fallbackExecutionGeneration: Long?,
        profileName: String?,
        isReplayed: Boolean,
    ) {
        val promptId = prompt.resolvedPromptId()
        if (promptId.isBlank() || socketContext?.isServerRequestSettled(promptId) == true) {
            return
        }
        val payload = prompt.toServerRequestPayload(
            sessionId = sessionId,
            fallbackKind = fallbackKind,
        ) ?: return
        if (payload is ServerRequestPayload.Approval && !payload.params.hasRequiredTarget()) {
            return
        }
        val resolvedGeneration = prompt.executionGeneration ?: fallbackExecutionGeneration ?: 0L
        val resolvedProfile = profileName?.takeIf { it.isNotBlank() }
            ?: sessionId.takeIf { it.isNotBlank() }?.let { getSessionWatermark(machineId, it)?.profileName }
        enqueuePendingServerRequest(
            machineId = machineId,
            id = promptId,
            rawId = JsonPrimitive(promptId),
            method = payload.method,
            payload = payload,
            isReplayed = isReplayed,
            transport = ServerRequestTransport.CanonicalControl(
                executionGeneration = resolvedGeneration,
                profileName = resolvedProfile,
            ),
        )
    }

    private fun enqueuePendingServerRequest(
        machineId: String,
        id: String,
        rawId: JsonPrimitive,
        method: String,
        payload: ServerRequestPayload,
        isReplayed: Boolean,
        transport: ServerRequestTransport = ServerRequestTransport.JsonRpcResponse,
    ) {
        val candidate = PendingServerRequest(
            id = id,
            rawId = rawId,
            machineId = machineId,
            sessionId = payload.sessionId,
            method = method,
            payload = payload,
            isReplayed = isReplayed,
            receivedAtEpochMs = clockEpochMs(),
            transport = transport,
        )
        _pendingServerRequests.update { current ->
            val existingIndex = current.indexOfFirst { it.machineId == machineId && it.id == id }
            if (existingIndex >= 0) {
                current.toMutableList().apply {
                    this[existingIndex] = candidate.copy(
                        receivedAtEpochMs = current[existingIndex].receivedAtEpochMs,
                    )
                }
            } else {
                current + candidate
            }
        }
    }

    private fun hydrateCanonicalPromptsFromJson(
        machineId: String,
        socketContext: ActiveSocketContext,
        resultElement: JsonElement,
        fallbackProfileName: String? = null,
    ) {
        val resultObj = resultElement as? JsonObject ?: return
        val promptsArray = resultObj["prompts"] as? JsonArray ?: return
        val runtimeSessionId = (resultObj["session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val storedSessionId = (resultObj["stored_session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val primarySessionId = runtimeSessionId.ifBlank { storedSessionId }
        val fallbackGeneration = (resultObj["execution_generation"] as? JsonPrimitive)?.longOrNull ?: 0L
        val infoProfile = ((resultObj["info"] as? JsonObject)?.get("profile_name") as? JsonPrimitive)?.contentOrNull
        val resolvedProfile = infoProfile?.takeIf { it.isNotBlank() }
            ?: fallbackProfileName?.takeIf { it.isNotBlank() }
            ?: primarySessionId.takeIf { it.isNotBlank() }?.let { getSessionWatermark(machineId, it)?.profileName }

        val decodedPrompts = promptsArray.mapNotNull { entryElement ->
            runCatching {
                json.decodeFromJsonElement(CanonicalPendingPrompt.serializer(), entryElement)
            }.getOrNull()
        }
        val activePromptIds = decodedPrompts
            .map { it.resolvedPromptId() }
            .filter { it.isNotBlank() }
            .toSet()
        val matchingSessionIds = setOf(runtimeSessionId, storedSessionId)
            .filter { it.isNotBlank() }
            .toSet()

        if (matchingSessionIds.isNotEmpty()) {
            _pendingServerRequests.update { existing ->
                existing.filter { req ->
                    val sameSessionCanonical = req.machineId == machineId &&
                        req.transport is ServerRequestTransport.CanonicalControl &&
                        req.sessionId in matchingSessionIds
                    !sameSessionCanonical || req.id in activePromptIds
                }
            }
        }

        for (prompt in decodedPrompts) {
            handleCanonicalPendingPrompt(
                machineId = machineId,
                socketContext = socketContext,
                sessionId = primarySessionId,
                prompt = prompt,
                fallbackKind = null,
                fallbackExecutionGeneration = fallbackGeneration,
                profileName = resolvedProfile,
                isReplayed = true,
            )
        }
    }

    private fun hydratePendingConnectionFromJson(
        machineId: String,
        method: String,
        resultElement: JsonElement,
        fallbackProfileName: String? = null,
    ) {
        val resultObj = resultElement as? JsonObject ?: return
        val runtimeSessionId = (resultObj["session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val storedSessionId = (resultObj["stored_session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val primarySessionId = runtimeSessionId.ifBlank { storedSessionId }
        val pendingEl = resultObj["pending_connection"]
        if (pendingEl == null || pendingEl is kotlinx.serialization.json.JsonNull) {
            if (
                (method == GatewayMethods.SESSION_RESUME || method == GatewayMethods.SESSION_CREATE) &&
                primarySessionId.isNotBlank()
            ) {
                pruneConnectionOperationsForSession(
                    machineId = machineId,
                    sessionId = primarySessionId,
                    alternateSessionId = storedSessionId.takeIf { it.isNotBlank() && it != primarySessionId },
                )
            }
            return
        }
        val decoded = runCatching {
            json.decodeFromJsonElement(ConnectionRequestPayload.serializer(), pendingEl)
        }.getOrNull() ?: return
        if (decoded.opId.isBlank()) return
        val infoProfile = ((resultObj["info"] as? JsonObject)?.get("profile_name") as? JsonPrimitive)?.contentOrNull
        val resolvedProfile = infoProfile?.takeIf { it.isNotBlank() }
            ?: fallbackProfileName?.takeIf { it.isNotBlank() }
            ?: primarySessionId.takeIf { it.isNotBlank() }?.let { getSessionWatermark(machineId, it)?.profileName }
        handleConnectionRequest(
            machineId = machineId,
            sessionId = primarySessionId,
            payload = decoded,
            storedSessionId = storedSessionId,
            profileName = resolvedProfile,
        )
    }

    private fun hydrateOpenRequestsFromJson(
        machineId: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        resultElement: JsonElement,
    ) {
        val resultObj = resultElement as? JsonObject ?: return
        val openArray = resultObj["open_requests"] as? JsonArray ?: return
        for (entryElement in openArray) {
            val openEntry = runCatching {
                json.decodeFromJsonElement(OpenRequestEntry.serializer(), entryElement)
            }.getOrNull() ?: continue
            handleIncomingServerRequest(
                machineId = machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                id = openEntry.id,
                rawId = JsonPrimitive(openEntry.id),
                method = openEntry.method,
                params = openEntry.params,
                isReplayed = true,
            )
        }
    }

    private fun hydrateSnapshotWatermarkIfPresent(
        machineId: String,
        method: String,
        resultElement: JsonElement,
        fallbackProfileName: String? = null,
    ) {
        if (method != GatewayMethods.SESSION_CREATE && method != GatewayMethods.SESSION_RESUME) {
            return
        }
        val obj = resultElement as? JsonObject ?: return
        val runtimeSessionId = (obj["session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val storedSessionId = (obj["stored_session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val primaryId = runtimeSessionId.ifBlank { storedSessionId }
        if (primaryId.isBlank()) return

        val lastSeq = (obj["last_sequence"] as? JsonPrimitive)?.longOrNull ?: 0L
        val replayEpoch = (obj["replay_epoch"] as? JsonPrimitive)?.contentOrNull
        val authorityEpoch = (obj["authority_epoch"] as? JsonPrimitive)?.longOrNull
        val profileName = ((obj["info"] as? JsonObject)?.get("profile_name") as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: fallbackProfileName?.takeIf { it.isNotBlank() }

        if (lastSeq > 0L || !replayEpoch.isNullOrBlank() || !profileName.isNullOrBlank()) {
            updateSessionCursor(
                machineId = machineId,
                sessionId = primaryId,
                seq = lastSeq,
                epoch = replayEpoch,
                authorityEpoch = authorityEpoch,
                profileName = profileName,
            )
            if (storedSessionId.isNotBlank() && storedSessionId != primaryId) {
                updateSessionCursor(
                    machineId = machineId,
                    sessionId = storedSessionId,
                    seq = lastSeq,
                    epoch = replayEpoch,
                    authorityEpoch = authorityEpoch,
                    profileName = profileName,
                )
            }
        }
    }

    private fun hydrateSessionRevisionFromResultIfPresent(
        machineId: String,
        method: String,
        resultElement: JsonElement,
        fallbackProfileName: String? = null,
        fallbackSessionId: String? = null,
    ) {
        val obj = resultElement as? JsonObject ?: return
        when (method) {
            GatewayMethods.SESSION_CREATE,
            GatewayMethods.SESSION_RESUME -> {
                val revision = (obj["revision"] as? JsonPrimitive)?.longOrNull ?: return
                val executionGeneration = (obj["execution_generation"] as? JsonPrimitive)?.longOrNull
                val runtimeSessionId = (obj["session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val storedSessionId = (obj["stored_session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val primaryId = runtimeSessionId.ifBlank { storedSessionId }.ifBlank { fallbackSessionId.orEmpty() }
                if (primaryId.isBlank()) return
                val profileName = ((obj["info"] as? JsonObject)?.get("profile_name") as? JsonPrimitive)?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: fallbackProfileName
                updateCachedSessionRevision(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = primaryId,
                    revision = revision,
                    executionGeneration = executionGeneration,
                )
                if (storedSessionId.isNotBlank() && storedSessionId != primaryId) {
                    updateCachedSessionRevision(
                        machineId = machineId,
                        profileName = profileName,
                        sessionId = storedSessionId,
                        revision = revision,
                        executionGeneration = executionGeneration,
                    )
                }
            }
            GatewayMethods.SESSION_MUTATE -> {
                val revision = (obj["revision"] as? JsonPrimitive)?.longOrNull ?: return
                val executionGeneration = (obj["execution_generation"] as? JsonPrimitive)?.longOrNull
                val sessionId = (obj["session_id"] as? JsonPrimitive)?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: fallbackSessionId
                    ?: return
                updateCachedSessionRevision(
                    machineId = machineId,
                    profileName = fallbackProfileName,
                    sessionId = sessionId,
                    revision = revision,
                    executionGeneration = executionGeneration,
                )
            }
        }
    }

    private fun hydrateSessionRevisionFromErrorIfPresent(
        machineId: String,
        method: String,
        error: JsonRpcError,
        fallbackProfileName: String?,
        fallbackSessionId: String?,
    ) {
        if (method != GatewayMethods.SESSION_MUTATE) return
        val errorData = error.data as? JsonObject ?: return
        val reason = (errorData["reason"] as? JsonPrimitive)?.contentOrNull ?: error.message
        if (reason != "revision_conflict" && reason != "stale_generation") return
        val freshRevision = (errorData["revision"] as? JsonPrimitive)?.longOrNull ?: return
        val freshGeneration = (errorData["execution_generation"] as? JsonPrimitive)?.longOrNull
        val sessionId = (errorData["session_id"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: fallbackSessionId
            ?: return
        updateCachedSessionRevision(
            machineId = machineId,
            profileName = fallbackProfileName,
            sessionId = sessionId,
            revision = freshRevision,
            executionGeneration = freshGeneration,
        )
    }

    private suspend fun awaitDisconnectWithPeriodicPing(
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
    ): SocketDisconnect = coroutineScope {
        val pingJob = launch {
            while (isActive && !socketContext.disconnectDeferred.isCompleted) {
                delay(pingIntervalMs)
                if (socketContext.disconnectDeferred.isCompleted) break
                try {
                    val pingResponse = withContext(ioDispatcher) {
                        sendRawRpc(
                            webSocket = webSocket,
                            socketContext = socketContext,
                            method = GatewayMethods.PING,
                            params = EmptyRpcParams(),
                            paramsSerializer = EmptyRpcParams.serializer(),
                        )
                    }
                    val err = pingResponse.error
                    if (err != null && err.code != JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                        throw GatewayRpcException(GatewayMethods.PING, err)
                    }
                    if (err == null && pingResponse.result == null) {
                        throw IOException("JSON-RPC response for '${GatewayMethods.PING}' omitted result.")
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (pingFailure: Throwable) {
                    runCatching { webSocket.close(PROTOCOL_RETRY_CLOSE_CODE, "ping timeout") }
                    socketContext.failAll(SocketDisconnect.Failed(pingFailure, httpCode = null))
                    break
                }
            }
        }

        try {
            socketContext.disconnectDeferred.await()
        } finally {
            pingJob.cancel()
        }
    }

    private suspend fun <P, R> sendTypedRpc(
        machineId: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        method: String,
        params: P,
        paramsSerializer: KSerializer<P>,
        resultSerializer: KSerializer<R>,
        timeoutMs: Long = rpcTimeoutMs,
    ): R {
        val processResponse: (IncomingRpcFrame.Response) -> R = { response ->
            val requestMeta: Pair<String?, String?> = when {
                params is SessionMutateParams -> params.profile to params.sessionId
                method == GatewayMethods.SESSION_CREATE ||
                    method == GatewayMethods.SESSION_RESUME ||
                    method == GatewayMethods.SESSION_MUTATE -> {
                    runCatching {
                        val encoded = json.encodeToJsonElement(paramsSerializer, params) as? JsonObject
                        val profile = (encoded?.get("profile") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        val sid = (encoded?.get("session_id") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        profile to sid
                    }.getOrDefault(null to null)
                }
                else -> null to null
            }
            val requestProfile = requestMeta.first
            val requestSessionId = requestMeta.second

            val err = response.error
            if (err != null) {
                hydrateSessionRevisionFromErrorIfPresent(
                    machineId = machineId,
                    method = method,
                    error = err,
                    fallbackProfileName = requestProfile,
                    fallbackSessionId = requestSessionId,
                )
                throw GatewayRpcException(method, err)
            }
            val resultElement = response.result
                ?: throw IOException("JSON-RPC response for '$method' omitted result.")

            // Update watermarks, revision cache, and re-deliver open_requests + canonical prompts BEFORE returning result (W2-D4, W2-D8)
            hydrateSnapshotWatermarkIfPresent(
                machineId = machineId,
                method = method,
                resultElement = resultElement,
                fallbackProfileName = requestProfile,
            )
            hydrateSessionRevisionFromResultIfPresent(
                machineId = machineId,
                method = method,
                resultElement = resultElement,
                fallbackProfileName = requestProfile,
                fallbackSessionId = requestSessionId,
            )
            hydrateOpenRequestsFromJson(
                machineId = machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                resultElement = resultElement,
            )
            hydrateCanonicalPromptsFromJson(
                machineId = machineId,
                socketContext = socketContext,
                resultElement = resultElement,
                fallbackProfileName = requestProfile,
            )
            hydratePendingConnectionFromJson(
                machineId = machineId,
                method = method,
                resultElement = resultElement,
                fallbackProfileName = requestProfile,
            )

            json.decodeFromJsonElement(resultSerializer, resultElement)
        }

        return if (method in HYDRATING_RPC_METHODS) {
            sendRawRpcWithPostHold(
                machineId = machineId,
                webSocket = webSocket,
                socketContext = socketContext,
                method = method,
                params = params,
                paramsSerializer = paramsSerializer,
                timeoutMs = timeoutMs,
                block = processResponse,
            )
        } else {
            val response = sendRawRpc(
                webSocket = webSocket,
                socketContext = socketContext,
                method = method,
                params = params,
                paramsSerializer = paramsSerializer,
                timeoutMs = timeoutMs,
            )
            processResponse(response)
        }
    }

    private suspend inline fun <P, T> sendRawRpcWithPostHold(
        machineId: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        method: String,
        params: P,
        paramsSerializer: KSerializer<P>,
        timeoutMs: Long = rpcTimeoutMs,
        block: (IncomingRpcFrame.Response) -> T,
    ): T {
        val id = "hylo-${requestIdCounter.incrementAndGet()}"
        socketContext.markRpcForPostResponseBuffering(id)
        return try {
            val response = sendRawRpcWithId(
                id = id,
                webSocket = webSocket,
                socketContext = socketContext,
                method = method,
                params = params,
                paramsSerializer = paramsSerializer,
                timeoutMs = timeoutMs,
            )
            block(response)
        } finally {
            val stillPending = socketContext.cancelRpcPostResponseBuffering(id)
            if (!stillPending) {
                socketContext.endFrameBufferingAndDrain { buffered ->
                    dispatchBufferedFrame(machineId, socketContext, buffered)
                }
            }
        }
    }

    private suspend fun <P> sendRawRpc(
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        method: String,
        params: P,
        paramsSerializer: KSerializer<P>,
        timeoutMs: Long = rpcTimeoutMs,
    ): IncomingRpcFrame.Response = sendRawRpcWithId(
        id = "hylo-${requestIdCounter.incrementAndGet()}",
        webSocket = webSocket,
        socketContext = socketContext,
        method = method,
        params = params,
        paramsSerializer = paramsSerializer,
        timeoutMs = timeoutMs,
    )

    private suspend fun <P> sendRawRpcWithId(
        id: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        method: String,
        params: P,
        paramsSerializer: KSerializer<P>,
        timeoutMs: Long = rpcTimeoutMs,
    ): IncomingRpcFrame.Response {
        val responseDeferred = CompletableDeferred<IncomingRpcFrame.Response>()
        socketContext.registerPendingRpc(id, responseDeferred)

        val encodedFrame = json.encodeToString(
            JsonRpcRequest.serializer(paramsSerializer),
            JsonRpcRequest(
                id = id,
                method = method,
                params = params,
            ),
        )

        val enqueued = webSocket.send(encodedFrame)
        if (!enqueued) {
            socketContext.removePendingRpc(id)
            val existingDisconnect = socketContext.currentDisconnectOrNull()
            if (existingDisconnect != null) {
                throw SocketClosedException(existingDisconnect)
            }
            throw IOException("Failed to enqueue JSON-RPC frame '$method' on WebSocket.")
        }

        return try {
            awaitWithRpcTimeout(timeoutMs) {
                responseDeferred.await()
            }
        } finally {
            socketContext.removePendingRpc(id)
        }
    }

    private fun dispatchBufferedFrame(
        machineId: String,
        socketContext: ActiveSocketContext,
        frame: BufferedIncomingFrame,
    ) {
        when (frame) {
            is BufferedIncomingFrame.ServerReq -> {
                handleIncomingServerRequest(
                    machineId = machineId,
                    webSocket = frame.webSocket,
                    socketContext = socketContext,
                    id = frame.frame.id,
                    rawId = frame.frame.rawId,
                    method = frame.frame.method,
                    params = frame.frame.params,
                    isReplayed = false,
                )
            }

            is BufferedIncomingFrame.Event -> {
                processAndEmitEvent(
                    machineId = machineId,
                    envelope = frame.envelope.toEnvelope(isReplay = false),
                    socketContext = socketContext,
                )
            }
        }
    }

    private suspend fun <T> awaitWithRpcTimeout(
        timeoutMs: Long,
        block: suspend () -> T,
    ): T = try {
        withTimeout(timeoutMs) {
            block()
        }
    } catch (_: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        throw IOException("RPC timeout")
    }

    private suspend fun <T> awaitOnIo(
        timeoutMs: Long,
        block: suspend () -> T,
    ): T = withContext(ioDispatcher) {
        awaitWithRpcTimeout(timeoutMs, block)
    }

    private fun scheduleBackoff(
        machineId: String,
        epoch: Long,
        attempt: Int,
        errorMessage: String?,
    ): Long? {
        val delayMs = computeReconnectDelayMs(
            attempt = attempt,
            initialDelayMs = initialBackoffMs,
            maxDelayMs = maxBackoffMs,
            jitterFraction = jitterFactorProvider(),
        )
        val updated = synchronized(stateLock) {
            if (activeEpoch != epoch || _connectionState.value is ConnectionStatus.ReauthRequired) {
                false
            } else {
                _connectionState.value = ConnectionStatus.Reconnecting(
                    machineId = machineId,
                    attempt = attempt + 1,
                    nextDelayMs = delayMs,
                    lastError = errorMessage,
                )
                true
            }
        }
        return if (updated) delayMs else null
    }

    private fun closeActiveSocketQuietly(code: Int, reason: String) {
        val existing = activeSocketHandleRef.getAndSet(null) ?: return
        existing.socketContext.failAll(SocketDisconnect.Closed(code = code, reason = reason))
        runCatching { existing.webSocket.close(code, reason) }
    }

    private data class ActiveSocketHandle(
        val webSocket: WebSocket,
        val socketContext: ActiveSocketContext,
    )

    private data class ConnectedSocketSession(
        val machineId: String,
        val webSocket: WebSocket,
        val socketContext: ActiveSocketContext,
    )

    private data class HandshakeOutcome(
        val runtime: RuntimeDescribeResult?,
        val usedClientHello: Boolean,
    )

    private sealed interface SocketDisconnect {
        data class Closed(val code: Int, val reason: String) : SocketDisconnect
        data class Failed(val throwable: Throwable, val httpCode: Int?) : SocketDisconnect
    }

    private class SocketClosedException(
        val disconnect: SocketDisconnect,
    ) : IOException("WebSocket closed: $disconnect")

    class GatewayRpcException(
        val method: String,
        val rpcError: JsonRpcError,
    ) : IOException("JSON-RPC '$method' failed (${rpcError.code}): ${rpcError.message}")

    private sealed interface BufferedIncomingFrame {
        data class ServerReq(val webSocket: WebSocket, val frame: ServerRequestFrame) : BufferedIncomingFrame
        data class Event(val envelope: IncomingRpcFrame.EventNotification) : BufferedIncomingFrame
    }

    private inner class ActiveSocketContext(
        private val machineId: String,
        private val epoch: Long,
    ) {
        @Volatile
        var declinesNotShown: Boolean = false
        val readyDeferred = CompletableDeferred<GatewayReadyPayload>()
        val disconnectDeferred = CompletableDeferred<SocketDisconnect>()
        private val pendingRpc = ConcurrentHashMap<String, CompletableDeferred<IncomingRpcFrame.Response>>()
        private val settledServerRequestIds = LinkedHashSet<String>()
        private val closedFlag = AtomicReference<SocketDisconnect?>(null)
        private val frameLock = Any()
        private var frameBufferingDepth = 0
        private var isDrainingFrames = false
        private val bufferedFrames = ArrayDeque<BufferedIncomingFrame>()
        private val hydratingRpcIds = ConcurrentHashMap.newKeySet<String>()

        fun isStaleOrClosed(): Boolean =
            closedFlag.get() != null || synchronized(stateLock) { activeEpoch != epoch }

        fun markRpcForPostResponseBuffering(id: String) {
            synchronized(frameLock) {
                hydratingRpcIds.add(id)
            }
        }

        fun cancelRpcPostResponseBuffering(id: String): Boolean =
            synchronized(frameLock) {
                hydratingRpcIds.remove(id)
            }

        fun endFrameBufferingAndDrain(dispatch: (BufferedIncomingFrame) -> Unit) {
            val shouldDrain = synchronized(frameLock) {
                if (frameBufferingDepth > 0) {
                    frameBufferingDepth--
                }
                if (frameBufferingDepth == 0 && !isDrainingFrames) {
                    isDrainingFrames = true
                    true
                } else {
                    false
                }
            }
            if (!shouldDrain) return
            try {
                while (true) {
                    val batch = synchronized(frameLock) {
                        if (bufferedFrames.isEmpty() || frameBufferingDepth > 0) {
                            isDrainingFrames = false
                            emptyList()
                        } else {
                            ArrayList<BufferedIncomingFrame>(bufferedFrames.size).also { out ->
                                while (bufferedFrames.isNotEmpty()) {
                                    out.add(bufferedFrames.removeFirst())
                                }
                            }
                        }
                    }
                    if (batch.isEmpty()) break
                    for (item in batch) {
                        if (isStaleOrClosed()) break
                        dispatch(item)
                    }
                }
            } finally {
                synchronized(frameLock) {
                    isDrainingFrames = false
                }
            }
        }

        private inline fun bufferOrRun(
            item: BufferedIncomingFrame,
            dispatchImmediate: () -> Unit,
        ) {
            val buffered = synchronized(frameLock) {
                if (frameBufferingDepth > 0 || isDrainingFrames || bufferedFrames.isNotEmpty()) {
                    bufferedFrames.addLast(item)
                    true
                } else {
                    false
                }
            }
            if (!buffered) {
                dispatchImmediate()
            }
        }

        fun currentDisconnectOrNull(): SocketDisconnect? = closedFlag.get()

        fun registerPendingRpc(
            id: String,
            deferred: CompletableDeferred<IncomingRpcFrame.Response>,
        ) {
            pendingRpc[id] = deferred
            val closed = closedFlag.get()
            if (closed != null) {
                pendingRpc.remove(id)?.completeExceptionally(SocketClosedException(closed))
            }
        }

        fun removePendingRpc(id: String) {
            pendingRpc.remove(id)
        }

        fun isServerRequestSettled(idString: String): Boolean =
            synchronized(settledServerRequestIds) { idString in settledServerRequestIds }

        fun unmarkServerRequestSettled(idString: String) {
            synchronized(settledServerRequestIds) {
                settledServerRequestIds.remove(idString)
            }
        }

        fun markServerRequestSettled(idString: String): Boolean =
            synchronized(settledServerRequestIds) {
                if (!settledServerRequestIds.add(idString)) {
                    false
                } else {
                    if (settledServerRequestIds.size > MAX_ANSWERED_SERVER_REQUEST_IDS) {
                        val iterator = settledServerRequestIds.iterator()
                        if (iterator.hasNext()) {
                            iterator.next()
                            iterator.remove()
                        }
                    }
                    true
                }
            }

        fun replyErrorOnce(
            webSocket: WebSocket,
            idString: String,
            rawId: JsonPrimitive,
            code: Int,
            message: String,
        ) {
            if (markServerRequestSettled(idString)) {
                webSocket.send(
                    buildJsonRpcErrorResponse(
                        id = rawId,
                        code = code,
                        message = message,
                        json = json,
                    ),
                )
            }
        }

        fun failAll(disconnect: SocketDisconnect) {
            closedFlag.compareAndSet(null, disconnect)
            val effective = closedFlag.get() ?: disconnect
            synchronized(frameLock) {
                hydratingRpcIds.clear()
                bufferedFrames.clear()
                frameBufferingDepth = 0
                isDrainingFrames = false
            }
            disconnectDeferred.complete(effective)
            val closedEx = SocketClosedException(effective)
            readyDeferred.completeExceptionally(closedEx)
            val iterator = pendingRpc.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                iterator.remove()
                entry.value.completeExceptionally(closedEx)
            }
        }

        val listener: WebSocketListener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (isStaleOrClosed()) return
                val parsed = runCatching { parseIncomingRpcFrame(text, json) }.getOrNull() ?: return
                if (isStaleOrClosed()) return
                when (parsed) {
                    is ServerRequestFrame -> {
                        bufferOrRun(BufferedIncomingFrame.ServerReq(webSocket, parsed)) {
                            handleIncomingServerRequest(
                                machineId = machineId,
                                webSocket = webSocket,
                                socketContext = this@ActiveSocketContext,
                                id = parsed.id,
                                rawId = parsed.rawId,
                                method = parsed.method,
                                params = parsed.params,
                                isReplayed = false,
                            )
                        }
                    }

                    is IncomingRpcFrame.Response -> {
                        val id = parsed.id?.content ?: return
                        synchronized(frameLock) {
                            if (hydratingRpcIds.remove(id)) {
                                frameBufferingDepth++
                            }
                        }
                        pendingRpc.remove(id)?.complete(parsed)
                    }

                    is IncomingRpcFrame.EventNotification -> {
                        bufferOrRun(BufferedIncomingFrame.Event(parsed)) {
                            processAndEmitEvent(
                                machineId = machineId,
                                envelope = parsed.toEnvelope(isReplay = false),
                                socketContext = this@ActiveSocketContext,
                            )
                        }
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                val validEchoCode = if (code in 1000..4999) code else NORMAL_CLOSE_CODE
                runCatching { webSocket.close(validEchoCode, reason.take(120)) }
                failAll(SocketDisconnect.Closed(code = code, reason = reason))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                failAll(SocketDisconnect.Closed(code = code, reason = reason))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                failAll(SocketDisconnect.Failed(throwable = t, httpCode = response?.code))
            }
        }
    }

    companion object {
        const val DEFAULT_PING_INTERVAL_MS: Long = 25_000L
        const val DEFAULT_RPC_TIMEOUT_MS: Long = 15_000L
        const val DEFAULT_EVENT_BUFFER_CAPACITY: Int = 256
        const val DEFAULT_CONTROL_EVENT_BUFFER_CAPACITY: Int = 256
        const val RELOAD_REASON_EVENT_BUFFER_OVERFLOW: String = "event_buffer_overflow"
        const val RELOAD_REASON_CANONICAL_PROMPT_RESPOND_FAILED: String = "canonical_prompt_respond_failed"
        const val DEFAULT_INITIAL_BACKOFF_MS: Long = 500L
        const val DEFAULT_MAX_BACKOFF_MS: Long = 30_000L
        const val DEFAULT_JITTER_RATIO: Double = 0.20

        const val WS_CLOSE_AUTH_REJECTED: Int = 4401
        private const val NORMAL_CLOSE_CODE: Int = 1000
        private const val PROTOCOL_RETRY_CLOSE_CODE: Int = 4000
        private const val MAX_ANSWERED_SERVER_REQUEST_IDS: Int = 256
        const val MAX_WATERMARKS_PER_MACHINE: Int = 200
        const val MAX_REVISIONS_PER_MACHINE: Int = 512
        private val HYDRATING_RPC_METHODS: Set<String> = setOf(
            GatewayMethods.SESSION_CREATE,
            GatewayMethods.SESSION_RESUME,
            GatewayMethods.SESSION_TRANSCRIPT,
            GatewayMethods.SESSION_EVENTS_SINCE,
        )

        internal fun isHighRateDeltaEvent(event: GatewayEvent): Boolean = when (event) {
            is GatewayEvent.MessageDelta,
            is GatewayEvent.ReasoningDelta,
            is GatewayEvent.ThinkingDelta,
            is GatewayEvent.ToolProgress,
            is GatewayEvent.AgentTerminalOutput -> true
            else -> false
        }

        internal fun formatCanonicalClarifyAnswer(
            questions: List<ClarifyQuestion>,
            clarifyResult: ClarifyResult,
        ): String {
            val answers = clarifyResult.answers.orEmpty()
            val nonBlankEntries = answers.entries
                .mapNotNull { (key, value) ->
                    value?.trim()?.takeIf { it.isNotEmpty() }?.let { key to it }
                }
            if (nonBlankEntries.isEmpty()) {
                return ""
            }
            if (questions.size <= 1 && answers.size <= 1 && nonBlankEntries.size == 1) {
                return nonBlankEntries.single().second
            }

            val seenKeys = LinkedHashSet<String>()
            val lines = mutableListOf<String>()

            for (q in questions) {
                val qid = q.qid.trim()
                val rawAnswer = answers[q.qid]?.trim()?.takeIf { it.isNotEmpty() }
                if (qid.isNotEmpty()) {
                    seenKeys.add(qid)
                }
                if (rawAnswer != null) {
                    val promptText = q.question.trim()
                    val label = when {
                        promptText.isNotEmpty() && qid.isNotEmpty() && !promptText.equals(qid, ignoreCase = true) ->
                            "[$qid] $promptText"
                        promptText.isNotEmpty() -> promptText
                        qid.isNotEmpty() -> qid
                        else -> "Question"
                    }
                    lines.add("- $label: $rawAnswer")
                }
            }

            for ((key, value) in nonBlankEntries) {
                if (key.trim() !in seenKeys) {
                    lines.add("- ${key.trim().ifBlank { "Answer" }}: $value")
                }
            }

            return lines.joinToString("\n")
        }

        /**
         * Computes capped exponential reconnect backoff (`500ms` -> `30s`) with bounded jitter (`D14`).
         */
        fun computeReconnectDelayMs(
            attempt: Int,
            initialDelayMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
            maxDelayMs: Long = DEFAULT_MAX_BACKOFF_MS,
            jitterFraction: Double = 0.0,
        ): Long {
            val safeShift = attempt.coerceIn(0, 16)
            val baseDelay = min(maxDelayMs, initialDelayMs * (1L shl safeShift))
            val clampedJitter = jitterFraction.coerceIn(-DEFAULT_JITTER_RATIO, DEFAULT_JITTER_RATIO)
            val jittered = (baseDelay * (1.0 + clampedJitter)).toLong()
            return jittered.coerceAtLeast(100L)
        }

        private const val RELOAD_DEBOUNCE_MS: Long = 750L
    }
}

suspend inline fun <reified Req, reified Res> GatewaySessionEngine.sendRpc(
    machineId: String,
    method: String,
    params: Req,
    timeoutMs: Long = GatewaySessionEngine.DEFAULT_RPC_TIMEOUT_MS,
): Res = sendRpc(
    machineId = machineId,
    method = method,
    params = params,
    paramsSerializer = serializer(),
    resultSerializer = serializer(),
    timeoutMs = timeoutMs,
)
