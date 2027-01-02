package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AttachedImageResult
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ImageAttachBytesParams
import app.pixelmark.hylo.core.protocol.StoredTranscriptParams
import app.pixelmark.hylo.core.protocol.StoredTranscriptResult
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
class GatewaySessionEngineDispatcherOffloadTest {

    private companion object {
        const val CALLER_THREAD_NAME = "test-main-caller"
        const val IO_THREAD_NAME = "test-gateway-io"
        const val SERVER_THREAD_NAME = "test-ws-reader"
        const val MACHINE_ID = "machine-offload-test"
    }

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient

    private lateinit var callerExecutor: ExecutorService
    private lateinit var ioExecutor: ExecutorService
    private lateinit var serverExecutor: ExecutorService
    private val callerBlockedNanos = AtomicLong(0L)
    private lateinit var callerDispatcher: CoroutineDispatcher
    private lateinit var ioDispatcher: CoroutineDispatcher

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.substringBefore('?') == "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"tkt_offload_1","ttl_seconds":60}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        credentialVault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator()
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )

        callerExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, CALLER_THREAD_NAME).apply { isDaemon = true }
        }
        ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, IO_THREAD_NAME).apply { isDaemon = true }
        }
        serverExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, SERVER_THREAD_NAME).apply { isDaemon = true }
        }
        callerBlockedNanos.set(0L)
        val measuringCallerExecutor = Executor { command ->
            callerExecutor.execute {
                val start = System.nanoTime()
                try {
                    command.run()
                } finally {
                    callerBlockedNanos.addAndGet(System.nanoTime() - start)
                }
            }
        }
        callerDispatcher = measuringCallerExecutor.asCoroutineDispatcher()
        ioDispatcher = ioExecutor.asCoroutineDispatcher()
    }

    @After
    fun tearDown() {
        callerExecutor.shutdownNow()
        ioExecutor.shutdownNow()
        serverExecutor.shutdownNow()
        okHttpClient.connectionPool.evictAll()
        db.close()
        server.shutdown()
    }

    private suspend fun seedMachine() {
        db.machineDao().upsert(
            MachineEntity(
                machineId = MACHINE_ID,
                displayName = "Offload Test Machine",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        credentialVault.saveNativeTokens(
            machineId = MACHINE_ID,
            accessToken = "at_offload_1",
            refreshToken = "rt_offload_1",
        )
    }

    private class RecordingSerializer<T>(
        private val delegate: KSerializer<T>,
        private val serializeThreads: MutableList<String>,
        private val deserializeThreads: MutableList<String>,
        private val onDeserialize: (() -> Unit)? = null,
    ) : KSerializer<T> {
        override val descriptor: SerialDescriptor = delegate.descriptor

        override fun serialize(encoder: Encoder, value: T) {
            serializeThreads.add(Thread.currentThread().name)
            delegate.serialize(encoder, value)
        }

        override fun deserialize(decoder: Decoder): T {
            deserializeThreads.add(Thread.currentThread().name)
            onDeserialize?.invoke()
            return delegate.deserialize(decoder)
        }
    }

    private inner class ScriptedWebSocketFactory(
        private val onRpcFrame: (ws: WebSocket, listener: WebSocketListener, id: String, method: String, rawText: String) -> Unit,
    ) : WebSocket.Factory {
        val sendThreads = CopyOnWriteArrayList<Pair<String, String>>()
        val activeSocket = AtomicReference<WebSocket?>()
        val activeListener = AtomicReference<WebSocketListener?>()

        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            val ws = object : WebSocket {
                override fun request(): Request = request
                override fun queueSize(): Long = 0L
                override fun send(text: String): Boolean {
                    val obj = runCatching { HyloJson.parseToJsonElement(text).jsonObject }.getOrNull()
                    val id = obj?.get("id")?.jsonPrimitive?.content.orEmpty()
                    val method = obj?.get("method")?.jsonPrimitive?.content.orEmpty()
                    sendThreads.add(method to Thread.currentThread().name)
                    when (method) {
                        GatewayMethods.CLIENT_CAPABILITIES -> {
                            deliverOnServerThread(listener, this, """{"jsonrpc":"2.0","id":"$id","result":{"ok":true}}""")
                        }
                        GatewayMethods.RUNTIME_DESCRIBE -> {
                            deliverOnServerThread(listener, this, """{"jsonrpc":"2.0","id":"$id","result":{"version":"1.0.0","capabilities":[]}}""")
                        }
                        GatewayMethods.PROFILES_LIST -> {
                            deliverOnServerThread(
                                listener,
                                this,
                                """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","is_default":true}]}}""",
                            )
                        }
                        else -> onRpcFrame(this, listener, id, method, text)
                    }
                    return true
                }

                override fun send(bytes: ByteString): Boolean = true
                override fun close(code: Int, reason: String?): Boolean {
                    serverExecutor.execute { listener.onClosed(this, code, reason.orEmpty()) }
                    return true
                }

                override fun cancel() {
                    serverExecutor.execute { listener.onClosed(this, 1000, "cancelled") }
                }
            }
            activeSocket.set(ws)
            activeListener.set(listener)
            serverExecutor.execute {
                val response = Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(101)
                    .message("Switching Protocols")
                    .build()
                listener.onOpen(ws, response)
                listener.onMessage(
                    ws,
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }
            return ws
        }

        fun deliverOnServerThread(listener: WebSocketListener, ws: WebSocket, payload: String) {
            serverExecutor.execute {
                listener.onMessage(ws, payload)
            }
        }
    }

    private suspend fun connectEngine(
        engine: GatewaySessionEngine,
    ) {
        engine.connect(MACHINE_ID)
        withTimeout(10_000L) {
            engine.connectionState.first { it is ConnectionStatus.Connected }
        }
    }

    @Test
    fun sendRpc_offloadsEncodeSendHydrationDecodeAndBufferedDrainToIoDispatcher() = runBlocking {
        seedMachine()

        val serializeThreads = CopyOnWriteArrayList<String>()
        val deserializeThreads = CopyOnWriteArrayList<String>()
        val hydrationAndDrainClockThreads = CopyOnWriteArrayList<String>()
        val recordingClock = AtomicBoolean(false)
        val bufferedEventDelivered = CountDownLatch(1)

        lateinit var wsFactory: ScriptedWebSocketFactory
        wsFactory = ScriptedWebSocketFactory { ws, listener, id, method, _ ->
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    val responseJson = """
                        {
                          "jsonrpc": "2.0",
                          "id": "$id",
                          "result": {
                            "session_id": "sess-1",
                            "last_sequence": 10,
                            "replay_epoch": "epoch-1"
                          }
                        }
                    """.trimIndent()
                    wsFactory.deliverOnServerThread(listener, ws, responseJson)
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val responseJson = """
                        {
                          "jsonrpc": "2.0",
                          "id": "$id",
                          "result": {
                            "session_id": "sess-1",
                            "rows": [
                              {"row_kind": "message", "role": "user", "text": "hello", "row_id": 1}
                            ]
                          }
                        }
                    """.trimIndent()
                    wsFactory.deliverOnServerThread(listener, ws, responseJson)
                }
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = engineScope,
            ioDispatcher = ioDispatcher,
            clockEpochMs = {
                if (recordingClock.get()) {
                    hydrationAndDrainClockThreads.add(Thread.currentThread().name)
                }
                10_000L
            },
            webSocketFactory = wsFactory,
        )

        try {
            connectEngine(engine)
            recordingClock.set(true)

            val paramsSpy = RecordingSerializer(
                delegate = StoredTranscriptParams.serializer(),
                serializeThreads = serializeThreads,
                deserializeThreads = deserializeThreads,
            )
            val resultSpy = RecordingSerializer(
                delegate = StoredTranscriptResult.serializer(),
                serializeThreads = serializeThreads,
                deserializeThreads = deserializeThreads,
                onDeserialize = {
                    // Deliver a live event while frameBufferingDepth == 1 so it is buffered and
                    // drained by endFrameBufferingAndDrain in sendRawRpcWithPostHold's finally block.
                    val ws = wsFactory.activeSocket.get()!!
                    val listener = wsFactory.activeListener.get()!!
                    val bufferedEvent = """
                        {
                          "jsonrpc": "2.0",
                          "method": "event",
                          "params": {
                            "type": "session.updated",
                            "session_id": "sess-1",
                            "seq": 12,
                            "replay_epoch": "epoch-1",
                            "title": "Buffered After Transcript"
                          }
                        }
                    """.trimIndent()
                    serverExecutor.execute {
                        listener.onMessage(ws, bufferedEvent)
                        bufferedEventDelivered.countDown()
                    }
                    assertTrue(
                        "Buffered event should arrive while post-response buffering is active",
                        bufferedEventDelivered.await(5, TimeUnit.SECONDS),
                    )
                },
            )

            val resumedThread = AtomicReference<String>()
            val result = withContext(callerDispatcher) {
                assertTrue(
                    "Expected caller thread to start with $CALLER_THREAD_NAME, was ${Thread.currentThread().name}",
                    Thread.currentThread().name.startsWith(CALLER_THREAD_NAME),
                )
                engine.sendRpc(
                    machineId = MACHINE_ID,
                    method = GatewayMethods.SESSION_RESUME,
                    params = JsonObject(emptyMap()),
                    paramsSerializer = JsonObject.serializer(),
                    resultSerializer = JsonObject.serializer(),
                )
                val res = engine.sendRpc(
                    machineId = MACHINE_ID,
                    method = GatewayMethods.SESSION_TRANSCRIPT,
                    params = StoredTranscriptParams(sessionId = "sess-1", profile = "default", limit = 100),
                    paramsSerializer = paramsSpy,
                    resultSerializer = resultSpy,
                )
                resumedThread.set(Thread.currentThread().name)
                res
            }

            assertEquals("sess-1", result.sessionId)
            assertEquals(1, result.rows.size)
            assertTrue(
                "Expected resume on $CALLER_THREAD_NAME, was ${resumedThread.get()}",
                resumedThread.get().startsWith(CALLER_THREAD_NAME),
            )

            // Request encoding ran exclusively on ioDispatcher.
            assertTrue("Expected params serialization to be recorded", serializeThreads.isNotEmpty())
            assertTrue(
                "Request encoding must run on $IO_THREAD_NAME, was $serializeThreads",
                serializeThreads.all { it.startsWith(IO_THREAD_NAME) },
            )

            // webSocket.send ran exclusively on ioDispatcher.
            val transcriptSends = wsFactory.sendThreads
                .filter { it.first == GatewayMethods.SESSION_TRANSCRIPT }
                .map { it.second }
            assertEquals(1, transcriptSends.size)
            assertTrue(
                "webSocket.send must run on $IO_THREAD_NAME, was $transcriptSends",
                transcriptSends.all { it.startsWith(IO_THREAD_NAME) },
            )

            // Response decoding ran exclusively on ioDispatcher.
            assertTrue("Expected result deserialization to be recorded", deserializeThreads.isNotEmpty())
            assertTrue(
                "Response decoding must run on $IO_THREAD_NAME, was $deserializeThreads",
                deserializeThreads.all { it.startsWith(IO_THREAD_NAME) },
            )

            // Both hydration (seq=10) and buffered frame drain (seq=12) updated the watermark on ioDispatcher.
            assertTrue(
                "Expected at least 2 clock calls (hydration + buffered drain), got $hydrationAndDrainClockThreads",
                hydrationAndDrainClockThreads.size >= 2,
            )
            assertTrue(
                "Hydration and buffered frame drain must run on $IO_THREAD_NAME, was $hydrationAndDrainClockThreads",
                hydrationAndDrainClockThreads.all { it.startsWith(IO_THREAD_NAME) },
            )
            assertFalse(
                "Caller thread must never run hydration or buffered drain",
                hydrationAndDrainClockThreads.any { it.startsWith(CALLER_THREAD_NAME) },
            )
            assertEquals(12L, engine.getSessionWatermark(MACHINE_ID, "sess-1")?.lastSequence)
        } finally {
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun catchUpSessionEvents_offloadsFullLifecycleAndNotFoundCleanupToIoDispatcher() = runBlocking {
        seedMachine()

        val clockThreads = CopyOnWriteArrayList<String>()
        val recordingClock = AtomicBoolean(false)
        val queuedBufferedEvent = AtomicBoolean(false)
        val bufferedEventDelivered = CountDownLatch(1)
        val returnNotFound = AtomicBoolean(false)

        lateinit var wsFactory: ScriptedWebSocketFactory
        wsFactory = ScriptedWebSocketFactory { ws, listener, id, method, _ ->
            if (method == GatewayMethods.SESSION_EVENTS_SINCE) {
                if (returnNotFound.get()) {
                    wsFactory.deliverOnServerThread(
                        listener,
                        ws,
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4040,"message":"session not_found"}}""",
                    )
                } else {
                    val responseJson = """
                        {
                          "jsonrpc": "2.0",
                          "id": "$id",
                          "result": {
                            "latest_seq": 20,
                            "last_sequence": 20,
                            "replay_epoch": "epoch-2",
                            "count": 1,
                            "events": [
                              {
                                "seq": 20,
                                "type": "session.updated",
                                "session_id": "sess-catchup",
                                "payload": {
                                  "type": "session.updated",
                                  "session_id": "sess-catchup",
                                  "seq": 20,
                                  "title": "Replayed"
                                }
                              }
                            ]
                          }
                        }
                    """.trimIndent()
                    wsFactory.deliverOnServerThread(listener, ws, responseJson)
                }
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = engineScope,
            ioDispatcher = ioDispatcher,
            clockEpochMs = {
                if (recordingClock.get()) {
                    clockThreads.add(Thread.currentThread().name)
                    if (queuedBufferedEvent.compareAndSet(false, true)) {
                        // Queue a live event while frameBufferingDepth == 1 so it drains in finally.
                        val ws = wsFactory.activeSocket.get()!!
                        val listener = wsFactory.activeListener.get()!!
                        val bufferedEvent = """
                            {
                              "jsonrpc": "2.0",
                              "method": "event",
                              "params": {
                                "type": "session.updated",
                                "session_id": "sess-catchup",
                                "seq": 21,
                                "replay_epoch": "epoch-2",
                                "title": "Buffered During CatchUp"
                              }
                            }
                        """.trimIndent()
                        serverExecutor.execute {
                            listener.onMessage(ws, bufferedEvent)
                            bufferedEventDelivered.countDown()
                        }
                        bufferedEventDelivered.await(5, TimeUnit.SECONDS)
                    }
                }
                20_000L
            },
            webSocketFactory = wsFactory,
        )

        try {
            connectEngine(engine)
            engine.updateSessionCursor(MACHINE_ID, "sess-catchup", seq = 5L, epoch = "epoch-2", profileName = "default")
            recordingClock.set(true)

            val outcome = withContext(callerDispatcher) {
                assertTrue(
                    "Expected caller thread to start with $CALLER_THREAD_NAME, was ${Thread.currentThread().name}",
                    Thread.currentThread().name.startsWith(CALLER_THREAD_NAME),
                )
                engine.catchUpSessionEvents(
                    machineId = MACHINE_ID,
                    sessionId = "sess-catchup",
                    profile = "default",
                )
            }

            assertEquals(20L, outcome.eventsResult?.latestSeq)
            assertEquals(1, outcome.eventsResult?.events?.size)
            assertEquals(21L, engine.getSessionWatermark(MACHINE_ID, "sess-catchup")?.lastSequence)

            val catchUpSends = wsFactory.sendThreads
                .filter { it.first == GatewayMethods.SESSION_EVENTS_SINCE }
                .map { it.second }
            assertEquals(1, catchUpSends.size)
            assertTrue(
                "catchUpSessionEvents webSocket.send must run on $IO_THREAD_NAME, was $catchUpSends",
                catchUpSends.all { it.startsWith(IO_THREAD_NAME) },
            )

            assertTrue("Expected hydration/apply/drain clock calls on $IO_THREAD_NAME", clockThreads.size >= 2)
            assertTrue(
                "All catchUpSessionEvents hydration/apply/drain work must run on $IO_THREAD_NAME, was $clockThreads",
                clockThreads.all { it.startsWith(IO_THREAD_NAME) },
            )

            // Verify not_found error cleans up cursor and propagates GatewayRpcException.
            returnNotFound.set(true)
            var thrown: Throwable? = null
            withContext(callerDispatcher) {
                try {
                    engine.catchUpSessionEvents(
                        machineId = MACHINE_ID,
                        sessionId = "sess-catchup",
                        profile = "default",
                    )
                } catch (ex: Throwable) {
                    thrown = ex
                }
            }
            assertTrue("Expected GatewayRpcException on not_found", thrown is GatewaySessionEngine.GatewayRpcException)
            assertNull(
                "Cursor should be removed on not_found",
                engine.getSessionWatermark(MACHINE_ID, "sess-catchup"),
            )
        } finally {
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun sendRawRpcWithPostHold_cancellationAndTimeout_releaseBufferingAndDrainOnIoDispatcher() = runBlocking {
        seedMachine()

        val clockThreads = CopyOnWriteArrayList<String>()
        val recordingClock = AtomicBoolean(false)
        val rpcMode = AtomicReference("hang")
        val hangRequestSent = CountDownLatch(1)
        val bufferedBeforeCancelDelivered = CountDownLatch(1)

        lateinit var wsFactory: ScriptedWebSocketFactory
        wsFactory = ScriptedWebSocketFactory { ws, listener, id, method, _ ->
            if (method == GatewayMethods.SESSION_TRANSCRIPT) {
                when (rpcMode.get()) {
                    "hang" -> hangRequestSent.countDown()
                    "respond" -> {
                        val responseJson = """
                            {
                              "jsonrpc": "2.0",
                              "id": "$id",
                              "result": {
                                "session_id": "sess-cancel",
                                "rows": []
                              }
                            }
                        """.trimIndent()
                        wsFactory.deliverOnServerThread(listener, ws, responseJson)
                    }
                }
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = engineScope,
            ioDispatcher = ioDispatcher,
            clockEpochMs = {
                if (recordingClock.get()) {
                    clockThreads.add(Thread.currentThread().name)
                }
                30_000L
            },
            webSocketFactory = wsFactory,
        )

        try {
            connectEngine(engine)

            // 1. Timeout during sendRawRpcWithPostHold throws IOException("RPC timeout") and does not stall events.
            rpcMode.set("hang")
            var timeoutEx: Throwable? = null
            withContext(callerDispatcher) {
                try {
                    engine.sendRpc(
                        machineId = MACHINE_ID,
                        method = GatewayMethods.SESSION_TRANSCRIPT,
                        params = StoredTranscriptParams(sessionId = "sess-cancel"),
                        paramsSerializer = StoredTranscriptParams.serializer(),
                        resultSerializer = StoredTranscriptResult.serializer(),
                        timeoutMs = 100L,
                    )
                } catch (ex: Throwable) {
                    timeoutEx = ex
                }
            }
            assertTrue("Expected IOException on RPC timeout, got $timeoutEx", timeoutEx is IOException)
            assertEquals("RPC timeout", timeoutEx?.message)

            // 2. Cancellation before response arrives cleans up pending RPC and buffering state.
            val cancelBeforeResponseJob = async(callerDispatcher) {
                engine.sendRpc(
                    machineId = MACHINE_ID,
                    method = GatewayMethods.SESSION_TRANSCRIPT,
                    params = StoredTranscriptParams(sessionId = "sess-cancel"),
                    paramsSerializer = StoredTranscriptParams.serializer(),
                    resultSerializer = StoredTranscriptResult.serializer(),
                    timeoutMs = 10_000L,
                )
            }
            assertTrue(hangRequestSent.await(5, TimeUnit.SECONDS))
            cancelBeforeResponseJob.cancel()
            var cancelledBeforeResp = false
            try {
                cancelBeforeResponseJob.await()
            } catch (_: CancellationException) {
                cancelledBeforeResp = true
            }
            assertTrue("Expected CancellationException", cancelledBeforeResp)

            // 3. Cancellation after response arrives (while frameBufferingDepth == 1 and a live event is buffered)
            //    must decrement frameBufferingDepth and drain the buffered frame on ioDispatcher.
            rpcMode.set("respond")
            recordingClock.set(true)
            val cancellingResultSerializer = object : KSerializer<StoredTranscriptResult> {
                override val descriptor: SerialDescriptor = StoredTranscriptResult.serializer().descriptor
                override fun serialize(encoder: Encoder, value: StoredTranscriptResult) =
                    StoredTranscriptResult.serializer().serialize(encoder, value)

                override fun deserialize(decoder: Decoder): StoredTranscriptResult {
                    val ws = wsFactory.activeSocket.get()!!
                    val listener = wsFactory.activeListener.get()!!
                    val bufferedEvent = """
                        {
                          "jsonrpc": "2.0",
                          "method": "event",
                          "params": {
                            "type": "session.updated",
                            "session_id": "sess-cancel",
                            "seq": 42,
                            "replay_epoch": "epoch-cancel",
                            "title": "Drained On Cancel"
                          }
                        }
                    """.trimIndent()
                    serverExecutor.execute {
                        listener.onMessage(ws, bufferedEvent)
                        bufferedBeforeCancelDelivered.countDown()
                    }
                    assertTrue(bufferedBeforeCancelDelivered.await(5, TimeUnit.SECONDS))
                    throw CancellationException("simulated cancellation during post-response processing")
                }
            }

            var cancelledPostResponse = false
            withContext(callerDispatcher) {
                try {
                    engine.sendRpc(
                        machineId = MACHINE_ID,
                        method = GatewayMethods.SESSION_TRANSCRIPT,
                        params = StoredTranscriptParams(sessionId = "sess-cancel"),
                        paramsSerializer = StoredTranscriptParams.serializer(),
                        resultSerializer = cancellingResultSerializer,
                    )
                } catch (_: CancellationException) {
                    cancelledPostResponse = true
                }
            }
            assertTrue("Expected CancellationException from post-response processing", cancelledPostResponse)
            assertEquals(
                "Buffered event must have been drained in finally block",
                42L,
                engine.getSessionWatermark(MACHINE_ID, "sess-cancel")?.lastSequence,
            )
            assertTrue(
                "Buffered frame drain on cancellation must execute on $IO_THREAD_NAME, was $clockThreads",
                clockThreads.isNotEmpty() && clockThreads.all { it.startsWith(IO_THREAD_NAME) },
            )

            // Subsequent live event must flow immediately (frameBufferingDepth == 0).
            val postEventLatch = CountDownLatch(1)
            val ws = wsFactory.activeSocket.get()!!
            val listener = wsFactory.activeListener.get()!!
            serverExecutor.execute {
                listener.onMessage(
                    ws,
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "session.updated",
                        "session_id": "sess-cancel",
                        "seq": 43,
                        "replay_epoch": "epoch-cancel",
                        "title": "Unblocked Followup"
                      }
                    }
                    """.trimIndent(),
                )
                postEventLatch.countDown()
            }
            assertTrue(postEventLatch.await(5, TimeUnit.SECONDS))
            assertEquals(43L, engine.getSessionWatermark(MACHINE_ID, "sess-cancel")?.lastSequence)
        } finally {
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun benchmark_callerThreadBlockingTime_multiMbImageUploadAnd100RowTranscript() = runBlocking {
        seedMachine()

        // Build fixed payloads: ~3 MB Base64 photo upload and 100-row transcript response.
        val multiMbBase64 = "A".repeat(3 * 1024 * 1024)
        val imageParams = ImageAttachBytesParams(
            sessionId = "sess-bench",
            profile = "default",
            contentBase64 = multiMbBase64,
            filename = "high_res_photo.jpg",
            ext = "jpg",
        )
        val transcriptRows = (1..100).map { idx ->
            StoredTranscriptRow(
                rowKind = "message",
                role = if (idx % 2 == 0) "assistant" else "user",
                text = "Transcript message #$idx: " + "Lorem ipsum dolor sit amet, consectetur adipiscing elit. ".repeat(24),
                reasoning = if (idx % 2 == 0) "Step-by-step reasoning #$idx: " + "Analyzing context. ".repeat(12) else null,
                timestamp = 1_700_000_000.0 + idx,
                rowId = idx.toLong(),
            )
        }
        val transcriptResultPayloadJson = HyloJson.encodeToString(
            StoredTranscriptResult.serializer(),
            StoredTranscriptResult(
                sessionId = "sess-bench",
                rows = transcriptRows,
                nextCursor = "cursor-100",
                reset = false,
            ),
        )
        val attachedImagePayloadJson = HyloJson.encodeToString(
            AttachedImageResult.serializer(),
            AttachedImageResult(
                attached = true,
                path = "/tmp/high_res_photo.jpg",
                mime = "image/jpeg",
                bytes = (3 * 1024 * 1024).toLong(),
            ),
        )

        suspend fun measureCallerBlockingNanos(
            targetIoDispatcher: CoroutineDispatcher,
            warmupIterations: Int = 2,
            measuredIterations: Int = 5,
        ): Pair<Long, Long> {
            lateinit var wsFactory: ScriptedWebSocketFactory
            wsFactory = ScriptedWebSocketFactory { ws, listener, id, method, _ ->
                when (method) {
                    GatewayMethods.IMAGE_ATTACH_BYTES -> {
                        wsFactory.deliverOnServerThread(
                            listener,
                            ws,
                            """{"jsonrpc":"2.0","id":"$id","result":$attachedImagePayloadJson}""",
                        )
                    }
                    GatewayMethods.SESSION_TRANSCRIPT -> {
                        wsFactory.deliverOnServerThread(
                            listener,
                            ws,
                            """{"jsonrpc":"2.0","id":"$id","result":$transcriptResultPayloadJson}""",
                        )
                    }
                }
            }
            val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
            val engine = GatewaySessionEngine(
                okHttpClient = okHttpClient,
                restClient = restClient,
                tokenRefreshCoordinator = refreshCoordinator,
                endpointSecurityValidator = validator,
                credentialVault = credentialVault,
                machineDao = db.machineDao(),
                agentProfileDao = db.agentProfileDao(),
                scope = scope,
                ioDispatcher = targetIoDispatcher,
                webSocketFactory = wsFactory,
            )
            try {
                connectEngine(engine)

                // Warmup both RPC paths.
                repeat(warmupIterations) {
                    withContext(callerDispatcher) {
                        val attached = engine.sendRpc(
                            machineId = MACHINE_ID,
                            method = GatewayMethods.IMAGE_ATTACH_BYTES,
                            params = imageParams,
                            paramsSerializer = ImageAttachBytesParams.serializer(),
                            resultSerializer = AttachedImageResult.serializer(),
                        )
                        assertTrue(attached.attached)
                        val transcript = engine.sendRpc(
                            machineId = MACHINE_ID,
                            method = GatewayMethods.SESSION_TRANSCRIPT,
                            params = StoredTranscriptParams(sessionId = "sess-bench", profile = "default", limit = 100),
                            paramsSerializer = StoredTranscriptParams.serializer(),
                            resultSerializer = StoredTranscriptResult.serializer(),
                        )
                        assertEquals(100, transcript.rows.size)
                    }
                }

                // Measure IMAGE_ATTACH_BYTES caller-thread blocking time.
                var imageTotalNanos = 0L
                repeat(measuredIterations) {
                    callerBlockedNanos.set(0L)
                    val attached = withContext(callerDispatcher) {
                        engine.sendRpc(
                            machineId = MACHINE_ID,
                            method = GatewayMethods.IMAGE_ATTACH_BYTES,
                            params = imageParams,
                            paramsSerializer = ImageAttachBytesParams.serializer(),
                            resultSerializer = AttachedImageResult.serializer(),
                        )
                    }
                    assertTrue(attached.attached)
                    // Drain any trailing runnable accounting on callerExecutor.
                    withContext(callerDispatcher) { }
                    imageTotalNanos += callerBlockedNanos.get()
                }

                // Measure 100-row SESSION_TRANSCRIPT caller-thread blocking time.
                var transcriptTotalNanos = 0L
                repeat(measuredIterations) {
                    callerBlockedNanos.set(0L)
                    val transcript = withContext(callerDispatcher) {
                        engine.sendRpc(
                            machineId = MACHINE_ID,
                            method = GatewayMethods.SESSION_TRANSCRIPT,
                            params = StoredTranscriptParams(sessionId = "sess-bench", profile = "default", limit = 100),
                            paramsSerializer = StoredTranscriptParams.serializer(),
                            resultSerializer = StoredTranscriptResult.serializer(),
                        )
                    }
                    assertEquals(100, transcript.rows.size)
                    withContext(callerDispatcher) { }
                    transcriptTotalNanos += callerBlockedNanos.get()
                }

                return (imageTotalNanos / measuredIterations) to (transcriptTotalNanos / measuredIterations)
            } finally {
                engine.disconnect()
                scope.cancel()
            }
        }

        // Before: RPC lifecycle runs on the caller thread.
        val (beforeImageNs, beforeTranscriptNs) = measureCallerBlockingNanos(targetIoDispatcher = callerDispatcher)
        // After: RPC lifecycle is offloaded to ioDispatcher.
        val (afterImageNs, afterTranscriptNs) = measureCallerBlockingNanos(targetIoDispatcher = ioDispatcher)

        val imageSpeedup = beforeImageNs.toDouble() / afterImageNs.coerceAtLeast(1L).toDouble()
        val transcriptSpeedup = beforeTranscriptNs.toDouble() / afterTranscriptNs.coerceAtLeast(1L).toDouble()

        println(
            buildString {
                appendLine("=== GatewaySessionEngine RPC Caller-Thread Blocking Benchmark ===")
                appendLine(
                    "IMAGE_ATTACH_BYTES (3 MB Base64): before=%.3f ms, after=%.3f ms, speedup=%.1fx".format(
                        beforeImageNs / 1_000_000.0,
                        afterImageNs / 1_000_000.0,
                        imageSpeedup,
                    ),
                )
                appendLine(
                    "SESSION_TRANSCRIPT (100 rows):    before=%.3f ms, after=%.3f ms, speedup=%.1fx".format(
                        beforeTranscriptNs / 1_000_000.0,
                        afterTranscriptNs / 1_000_000.0,
                        transcriptSpeedup,
                    ),
                )
            },
        )

        assertTrue(
            "Expected clear caller-thread blocking reduction for 3 MB IMAGE_ATTACH_BYTES " +
                "(before=${beforeImageNs / 1_000_000.0} ms, after=${afterImageNs / 1_000_000.0} ms)",
            afterImageNs < beforeImageNs && imageSpeedup >= 2.0,
        )
        assertTrue(
            "Expected clear caller-thread blocking reduction for 100-row SESSION_TRANSCRIPT " +
                "(before=${beforeTranscriptNs / 1_000_000.0} ms, after=${afterTranscriptNs / 1_000_000.0} ms)",
            afterTranscriptNs < beforeTranscriptNs && transcriptSpeedup >= 2.0,
        )
    }
}
