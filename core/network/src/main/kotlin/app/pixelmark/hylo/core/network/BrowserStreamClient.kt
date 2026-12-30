package app.pixelmark.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.demo.DemoActionCopy
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.protocol.BrowserRecordRedactor
import app.pixelmark.hylo.core.protocol.BrowserRecordedStep
import app.pixelmark.hylo.core.protocol.BrowserStreamAck
import app.pixelmark.hylo.core.protocol.BrowserStreamKey
import app.pixelmark.hylo.core.protocol.BrowserStreamMetaEvent
import app.pixelmark.hylo.core.protocol.BrowserStreamMode
import app.pixelmark.hylo.core.protocol.BrowserStreamNav
import app.pixelmark.hylo.core.protocol.BrowserStreamRecordCommand
import app.pixelmark.hylo.core.protocol.BrowserStreamRecordStateEvent
import app.pixelmark.hylo.core.protocol.BrowserStreamRecordStepEvent
import app.pixelmark.hylo.core.protocol.BrowserStreamScroll
import app.pixelmark.hylo.core.protocol.BrowserStreamTap
import app.pixelmark.hylo.core.protocol.BrowserStreamText
import app.pixelmark.hylo.core.protocol.BrowserStreamViewport
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.buildSubprotocolHeaderValue
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

sealed interface BrowserStreamConnectionState {
    data object Idle : BrowserStreamConnectionState
    data object Connecting : BrowserStreamConnectionState
    data object Connected : BrowserStreamConnectionState
    data class Closed(val code: Int, val reason: String) : BrowserStreamConnectionState
    data class Error(val message: String) : BrowserStreamConnectionState
}

class BrowserStreamFrame(
    val frameId: Int,
    val imageBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is BrowserStreamFrame && frameId == other.frameId)

    override fun hashCode(): Int = frameId

    override fun toString(): String = "BrowserStreamFrame(frameId=$frameId, bytes=${imageBytes.size})"
}

data class BrowserStreamState(
    val connectionState: BrowserStreamConnectionState = BrowserStreamConnectionState.Idle,
    val meta: BrowserStreamMetaEvent? = null,
    val latestFrame: BrowserStreamFrame? = null,
    val interactive: Boolean = false,
    val errorMessage: String? = null,
    val recordingSupported: Boolean = true,
    val recordingId: String? = null,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordedSteps: List<BrowserRecordedStep> = emptyList(),
    val recordingStepCount: Int = 0,
    val recordingRedactedCount: Int = 0,
    val recordingError: String? = null,
)

class BrowserStreamClientFactory(
    private val okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val credentialVault: CredentialVault? = null,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    fun create(): BrowserStreamClient = BrowserStreamClient(
        okHttpClient = okHttpClient,
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        credentialVault = credentialVault,
        json = json,
        ioDispatcher = ioDispatcher,
    )
}

/**
 * Ticket-authenticated WebSocket client for `/api/browser/stream/{session}` (Teammate Mode Phase 2).
 *
 * - Validates endpoint security and enforces cleartext opt-in before dialing.
 * - Mints a single-use ticket via `POST /api/auth/ws-ticket` and sends it via `Sec-WebSocket-Protocol`
 *   (zero credentials in URLs).
 * - Relays backpressure `ack` frames immediately after accepting each binary `0x01 + frame_id` frame.
 * - Drops `latestFrame` and fences stale socket callbacks immediately on [close].
 */
class BrowserStreamClient(
    okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val credentialVault: CredentialVault? = null,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val wsHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _state = MutableStateFlow(BrowserStreamState())
    val state: StateFlow<BrowserStreamState> = _state.asStateFlow()

    private val socketLock = Any()
    private val socketRef = AtomicReference<WebSocket?>(null)
    private val connectionEpoch = AtomicLong(0L)
    private val isClosed = AtomicBoolean(false)
    private val activeHandshake = AtomicReference<CompletableDeferred<HandshakeOutcome>?>(null)

    private sealed interface HandshakeOutcome {
        data object Opened : HandshakeOutcome
        data object FallbackToPlugin : HandshakeOutcome
        data object FailedOrClosed : HandshakeOutcome
    }

    suspend fun connect(
        machine: MachineEntity,
        browserSessionId: String,
        interactive: Boolean,
        startRecording: Boolean = false,
        profile: String? = null,
    ) {
        val trimmedSession = browserSessionId.trim()
        if (trimmedSession.isEmpty()) {
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error("Browser session ID is missing."),
                    errorMessage = "Browser session ID is missing.",
                )
            }
            return
        }
        if (trimmedSession == "." ||
            trimmedSession == ".." ||
            trimmedSession.any { it == '/' || it == '\\' || it == '?' || it == '#' || it < ' ' }
        ) {
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error("Invalid browser session ID."),
                    errorMessage = "Invalid browser session ID.",
                )
            }
            return
        }
        if (DemoModeConstants.isDemoMachineId(machine.machineId)) {
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error(DemoActionCopy.BROWSER_UNAVAILABLE),
                    errorMessage = DemoActionCopy.BROWSER_UNAVAILABLE,
                )
            }
            return
        }

        isClosed.set(false)
        connectionEpoch.incrementAndGet()
        activeHandshake.getAndSet(null)?.complete(HandshakeOutcome.FailedOrClosed)
        closeActiveSocketQuietly()
        val effectiveInteractive = interactive || startRecording
        _state.value = BrowserStreamState(
            connectionState = BrowserStreamConnectionState.Connecting,
            interactive = effectiveInteractive,
            isRecording = startRecording,
        )

        try {
            val validEndpoint = withContext(ioDispatcher) {
                endpointSecurityValidator.requireValid(
                    rawUrl = machine.baseUrl,
                    allowPrivateCleartext = machine.allowPrivateCleartext,
                )
            }
            val customHeaders = withContext(ioDispatcher) {
                credentialVault?.getCredentials(machine.machineId)?.customHeaders.orEmpty()
            }
            val encodedId = URLEncoder.encode(trimmedSession, "UTF-8").replace("+", "%20")
            val primaryPath = "/api/browser/stream/$encodedId"
            val outcome = dialStreamPath(
                machine = machine,
                validEndpoint = validEndpoint,
                customHeaders = customHeaders,
                streamPath = primaryPath,
                effectiveInteractive = effectiveInteractive,
                startRecording = startRecording,
                allowPluginFallback = true,
            )
            if (outcome == HandshakeOutcome.FallbackToPlugin && !isClosed.get()) {
                val cleanProfile = profile?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }
                val pluginPath = if (cleanProfile != null) {
                    val encodedProfile = URLEncoder.encode(cleanProfile, "UTF-8").replace("+", "%20")
                    "/api/plugins/$HYLO_BROWSER_PLUGIN_NAME/stream/$encodedId?target_profile=$encodedProfile"
                } else {
                    "/api/plugins/$HYLO_BROWSER_PLUGIN_NAME/stream/$encodedId"
                }
                dialStreamPath(
                    machine = machine,
                    validEndpoint = validEndpoint,
                    customHeaders = customHeaders,
                    streamPath = pluginPath,
                    effectiveInteractive = effectiveInteractive,
                    startRecording = startRecording,
                    allowPluginFallback = false,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            val message = err.message ?: "Unable to connect to live browser stream."
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error(message),
                    errorMessage = message,
                )
            }
        }
    }

    private suspend fun dialStreamPath(
        machine: MachineEntity,
        validEndpoint: app.pixelmark.hylo.core.security.EndpointValidationResult.Valid,
        customHeaders: Map<String, String>,
        streamPath: String,
        effectiveInteractive: Boolean,
        startRecording: Boolean,
        allowPluginFallback: Boolean,
    ): HandshakeOutcome {
        if (isClosed.get()) return HandshakeOutcome.FailedOrClosed
        val ticket = restClient.mintWsTicket(
            machineId = machine.machineId,
            baseUrl = validEndpoint.normalizedBaseUrl,
            allowPrivateCleartext = machine.allowPrivateCleartext,
        )
        if (isClosed.get()) return HandshakeOutcome.FailedOrClosed

        val wsUrl = validEndpoint.toWebSocketUrl(streamPath)
        val handshake = CompletableDeferred<HandshakeOutcome>()
        activeHandshake.getAndSet(handshake)?.complete(HandshakeOutcome.FailedOrClosed)

        val dialEpoch = connectionEpoch.incrementAndGet()
        val request = Request.Builder()
            .url(wsUrl)
            .withCleartextPolicy(allowPrivateCleartext = machine.allowPrivateCleartext)
            .applyCustomHeaders(customHeaders, allowAuthorization = false)
            .header("Sec-WebSocket-Protocol", buildSubprotocolHeaderValue(ticket.ticket))
            .build()

        var previousSocket: WebSocket? = null
        val socket: WebSocket? = synchronized(socketLock) {
            if (isClosed.get() || connectionEpoch.get() != dialEpoch) {
                null
            } else {
                val created = wsHttpClient.newWebSocket(
                    request,
                    createListener(
                        dialEpoch = dialEpoch,
                        initialInteractive = effectiveInteractive,
                        startRecording = startRecording,
                        handshake = handshake,
                        allowPluginFallback = allowPluginFallback,
                    ),
                )
                previousSocket = socketRef.getAndSet(created)
                created
            }
        }
        previousSocket?.takeIf { it !== socket }?.let { prev ->
            runCatching { prev.close(NORMAL_CLOSE_CODE, "superseded") }
        }
        if (socket == null) {
            activeHandshake.compareAndSet(handshake, null)
            handshake.complete(HandshakeOutcome.FailedOrClosed)
            return HandshakeOutcome.FailedOrClosed
        }

        val outcome = try {
            handshake.await()
        } catch (cancelled: CancellationException) {
            synchronized(socketLock) {
                if (socketRef.get() === socket) {
                    socketRef.set(null)
                }
            }
            runCatching { socket.close(NORMAL_CLOSE_CODE, "cancelled") }
            throw cancelled
        } finally {
            activeHandshake.compareAndSet(handshake, null)
        }
        if (outcome != HandshakeOutcome.Opened) {
            synchronized(socketLock) {
                if (socketRef.get() === socket) {
                    socketRef.set(null)
                }
            }
            runCatching { socket.cancel() }
        }
        return outcome
    }

    fun setInteractive(interactive: Boolean): Boolean {
        _state.update { it.copy(interactive = interactive) }
        return sendPayload(BrowserStreamMode.serializer(), BrowserStreamMode(interactive = interactive))
    }

    fun setRecording(
        enabled: Boolean,
        paused: Boolean = false,
    ): Boolean {
        val current = _state.value
        if (enabled && !current.interactive) {
            setInteractive(true)
        }
        val effectivePaused = enabled && paused
        _state.update {
            it.copy(
                isRecording = enabled,
                isRecordingPaused = effectivePaused,
                recordingError = if (enabled) null else it.recordingError,
            )
        }
        return sendPayload(
            BrowserStreamRecordCommand.serializer(),
            BrowserStreamRecordCommand(
                enabled = enabled,
                paused = effectivePaused,
                recordingId = current.recordingId,
            ),
        )
    }

    fun clearRecording() {
        _state.update {
            it.copy(
                recordingId = null,
                isRecording = false,
                isRecordingPaused = false,
                recordedSteps = emptyList(),
                recordingStepCount = 0,
                recordingRedactedCount = 0,
                recordingError = null,
            )
        }
    }

    fun sendTap(
        xNorm: Double,
        yNorm: Double,
        button: String = "left",
        clickCount: Int = 1,
    ): Boolean = sendPayload(
        BrowserStreamTap.serializer(),
        BrowserStreamTap(
            xNorm = xNorm.coerceIn(0.0, 1.0),
            yNorm = yNorm.coerceIn(0.0, 1.0),
            button = button,
            clickCount = clickCount,
        ),
    )

    fun sendScroll(
        xNorm: Double,
        yNorm: Double,
        deltaX: Double,
        deltaY: Double,
    ): Boolean = sendPayload(
        BrowserStreamScroll.serializer(),
        BrowserStreamScroll(
            xNorm = xNorm.coerceIn(0.0, 1.0),
            yNorm = yNorm.coerceIn(0.0, 1.0),
            deltaX = deltaX,
            deltaY = deltaY,
        ),
    )

    fun sendText(value: String): Boolean {
        if (value.isEmpty()) return false
        return sendPayload(BrowserStreamText.serializer(), BrowserStreamText(value = value))
    }

    fun sendKey(key: String): Boolean {
        if (key.isBlank()) return false
        return sendPayload(BrowserStreamKey.serializer(), BrowserStreamKey(key = key))
    }

    fun sendNav(action: String): Boolean {
        if (action.isBlank()) return false
        return sendPayload(BrowserStreamNav.serializer(), BrowserStreamNav(action = action))
    }

    fun sendViewport(width: Int, height: Int, mobile: Boolean): Boolean = sendPayload(
        BrowserStreamViewport.serializer(),
        BrowserStreamViewport(width = width, height = height, mobile = mobile),
    )

    fun close() {
        isClosed.set(true)
        connectionEpoch.incrementAndGet()
        activeHandshake.getAndSet(null)?.complete(HandshakeOutcome.FailedOrClosed)
        closeActiveSocketQuietly()
        _state.value = BrowserStreamState(
            connectionState = BrowserStreamConnectionState.Closed(NORMAL_CLOSE_CODE, "closed"),
            meta = null,
            latestFrame = null,
            interactive = false,
            errorMessage = null,
        )
    }

    private fun closeActiveSocketQuietly() {
        val existing = synchronized(socketLock) {
            socketRef.getAndSet(null)
        }
        existing?.let { ws ->
            runCatching { ws.close(NORMAL_CLOSE_CODE, "client closed") }
        }
    }

    private fun isActiveSocket(webSocket: WebSocket, dialEpoch: Long): Boolean =
        !isClosed.get() &&
            connectionEpoch.get() == dialEpoch &&
            synchronized(socketLock) {
                !isClosed.get() &&
                    connectionEpoch.get() == dialEpoch &&
                    socketRef.get() === webSocket
            }

    private fun <T> sendPayload(
        serializer: KSerializer<T>,
        payload: T,
    ): Boolean {
        val ws = socketRef.get() ?: return false
        val encoded = json.encodeToString(serializer, payload)
        return ws.send(encoded)
    }

    private fun createListener(
        dialEpoch: Long,
        initialInteractive: Boolean,
        startRecording: Boolean,
        handshake: CompletableDeferred<HandshakeOutcome>,
        allowPluginFallback: Boolean,
    ): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!isActiveSocket(webSocket, dialEpoch)) {
                handshake.complete(HandshakeOutcome.FailedOrClosed)
                runCatching { webSocket.close(NORMAL_CLOSE_CODE, "closed") }
                return
            }
            handshake.complete(HandshakeOutcome.Opened)
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Connected,
                    errorMessage = null,
                )
            }
            val modeFrame = json.encodeToString(
                BrowserStreamMode.serializer(),
                BrowserStreamMode(interactive = initialInteractive),
            )
            webSocket.send(modeFrame)
            if (startRecording) {
                val recordFrame = json.encodeToString(
                    BrowserStreamRecordCommand.serializer(),
                    BrowserStreamRecordCommand(enabled = true, paused = false),
                )
                webSocket.send(recordFrame)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (!isActiveSocket(webSocket, dialEpoch)) return
            if (bytes.size <= 5 || bytes.size > MAX_FRAME_BYTES || bytes[0] != FRAME_TYPE_IMAGE) return
            val frameId = ((bytes[1].toInt() and 0xFF) shl 24) or
                ((bytes[2].toInt() and 0xFF) shl 16) or
                ((bytes[3].toInt() and 0xFF) shl 8) or
                (bytes[4].toInt() and 0xFF)
            val imageBytes = bytes.substring(5).toByteArray()
            if (!isActiveSocket(webSocket, dialEpoch)) return
            val frame = BrowserStreamFrame(frameId = frameId, imageBytes = imageBytes)
            _state.update { current ->
                if (!isActiveSocket(webSocket, dialEpoch)) return@update current
                current.copy(
                    connectionState = BrowserStreamConnectionState.Connected,
                    latestFrame = frame,
                )
            }
            val ackJson = json.encodeToString(
                BrowserStreamAck.serializer(),
                BrowserStreamAck(frameId = frameId),
            )
            webSocket.send(ackJson)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!isActiveSocket(webSocket, dialEpoch)) return
            val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            when (type) {
                "meta" -> {
                    val meta = runCatching {
                        json.decodeFromJsonElement(BrowserStreamMetaEvent.serializer(), obj)
                    }.getOrNull() ?: return
                    _state.update { current ->
                        if (!isActiveSocket(webSocket, dialEpoch)) return@update current
                        val nextSupported = meta.recordSupported ?: current.recordingSupported
                        val nextRecording = if (!nextSupported) false else (meta.recordingActive || current.isRecording)
                        current.copy(
                            meta = meta,
                            errorMessage = meta.error ?: current.errorMessage,
                            recordingSupported = nextSupported,
                            recordingId = meta.recordingId?.takeIf { id -> id.isNotBlank() } ?: current.recordingId,
                            isRecording = nextRecording,
                            isRecordingPaused = if (meta.recordingActive) meta.recordingPaused else current.isRecordingPaused,
                            recordingStepCount = maxOf(current.recordingStepCount, meta.recordingStepCount ?: 0),
                        )
                    }
                }
                "record_state" -> {
                    val evt = runCatching {
                        json.decodeFromJsonElement(BrowserStreamRecordStateEvent.serializer(), obj)
                    }.getOrNull() ?: return
                    _state.update { current ->
                        if (!isActiveSocket(webSocket, dialEpoch)) return@update current
                        val nextStepsCount = maxOf(evt.stepCount, current.recordedSteps.size)
                        val nextRedacted = maxOf(evt.redactedCount, current.recordedSteps.count { it.redacted })
                        current.copy(
                            recordingSupported = evt.supported,
                            recordingId = evt.recordingId.takeIf { it.isNotBlank() } ?: current.recordingId,
                            isRecording = evt.enabled && evt.supported,
                            isRecordingPaused = evt.paused && evt.enabled,
                            recordingStepCount = nextStepsCount,
                            recordingRedactedCount = nextRedacted,
                            recordingError = evt.error,
                        )
                    }
                }
                "record_step" -> {
                    val evt = runCatching {
                        json.decodeFromJsonElement(BrowserStreamRecordStepEvent.serializer(), obj)
                    }.getOrNull() ?: return
                    _state.update { current ->
                        if (!isActiveSocket(webSocket, dialEpoch)) return@update current
                        val scrubbed = BrowserRecordRedactor.scrubStep(
                            step = evt.step,
                            fallbackOrigin = current.meta?.url.orEmpty(),
                        )
                        val existingIdx = if (scrubbed.stepIndex > 0) {
                            current.recordedSteps.indexOfFirst { it.stepIndex == scrubbed.stepIndex }
                        } else {
                            -1
                        }
                        val nextSteps = if (existingIdx >= 0) {
                            current.recordedSteps.toMutableList().apply { set(existingIdx, scrubbed) }
                        } else {
                            (current.recordedSteps + scrubbed).takeLast(MAX_RECORDED_STEPS)
                        }
                        current.copy(
                            recordingId = evt.recordingId.takeIf { it.isNotBlank() } ?: current.recordingId,
                            recordedSteps = nextSteps,
                            recordingStepCount = maxOf(current.recordingStepCount, nextSteps.size),
                            recordingRedactedCount = maxOf(
                                current.recordingRedactedCount,
                                nextSteps.count { it.redacted },
                            ),
                        )
                    }
                }
                "error" -> {
                    val msg = (obj["message"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["error"] as? JsonPrimitive)?.contentOrNull
                        ?: "Browser stream error"
                    _state.update { current ->
                        if (!isActiveSocket(webSocket, dialEpoch)) return@update current
                        current.copy(errorMessage = msg)
                    }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            runCatching { webSocket.close(code, reason) }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            val wasActive = synchronized(socketLock) {
                val matches = connectionEpoch.get() == dialEpoch && socketRef.get() === webSocket
                if (matches) {
                    socketRef.set(null)
                }
                matches
            }
            handshake.complete(HandshakeOutcome.FailedOrClosed)
            if (wasActive && !isClosed.get()) {
                _state.update {
                    it.copy(connectionState = BrowserStreamConnectionState.Closed(code, reason))
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val wasActive = synchronized(socketLock) {
                val matches = connectionEpoch.get() == dialEpoch && socketRef.get() === webSocket
                if (matches) {
                    socketRef.set(null)
                }
                matches
            }
            val statusCode = response?.code
            if (wasActive &&
                !handshake.isCompleted &&
                allowPluginFallback &&
                !isClosed.get() &&
                statusCode in PLUGIN_FALLBACK_STATUS_CODES
            ) {
                handshake.complete(HandshakeOutcome.FallbackToPlugin)
                return
            }
            handshake.complete(HandshakeOutcome.FailedOrClosed)
            if (wasActive && !isClosed.get()) {
                val msg = t.message ?: response?.message ?: "Browser stream disconnected"
                _state.update {
                    it.copy(
                        connectionState = BrowserStreamConnectionState.Error(msg),
                        errorMessage = msg,
                    )
                }
            }
        }
    }

    companion object {
        const val MAX_FRAME_BYTES: Int = 8 * 1024 * 1024
        private const val FRAME_TYPE_IMAGE: Byte = 0x01
        private const val NORMAL_CLOSE_CODE: Int = 1000
        private const val MAX_RECORDED_STEPS: Int = 200
        private val PLUGIN_FALLBACK_STATUS_CODES = setOf(404, 405, 501)
    }
}
