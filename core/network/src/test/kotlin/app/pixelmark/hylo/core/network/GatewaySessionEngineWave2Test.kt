package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.ApprovalChoice
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.ClarifyResult
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalClientIdentity
import app.pixelmark.hylo.core.protocol.CanonicalCreateParams
import app.pixelmark.hylo.core.protocol.CanonicalListParams
import app.pixelmark.hylo.core.protocol.CanonicalListResult
import app.pixelmark.hylo.core.protocol.CanonicalResumeParams
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.ValueResult
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GatewaySessionEngineWave2Test {

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var agentProfileDao: AgentProfileDao
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient

    private val trackedServerSockets = CopyOnWriteArrayList<WebSocket>()

    private abstract inner class ServerWsListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedServerSockets.add(webSocket)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            runCatching { webSocket.close(code, reason) }
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        machineDao = db.machineDao()
        agentProfileDao = db.agentProfileDao()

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
    }

    @After
    fun tearDown() {
        for (ws in trackedServerSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        okHttpClient.connectionPool.evictAll()
        db.close()
        server.shutdown()
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.port}"

    private suspend fun seedMachine(
        machineId: String = "machine-w2",
    ): MachineEntity {
        val entity = MachineEntity(
            machineId = machineId,
            displayName = "Aurora Studio",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "coder",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        machineDao.upsert(entity)
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_w2_live",
            refreshToken = "rt_w2_live",
            provider = "nous",
            userId = "jason",
        )
        return entity
    }

    private suspend fun <T> Channel<T>.receiveRealTime(timeoutMs: Long = 5_000L): T =
        withContext(Dispatchers.Default) {
            withTimeout(timeoutMs) { receive() }
        }

    private fun parseJson(raw: String): JsonObject =
        HyloJson.parseToJsonElement(raw).jsonObject

    private fun replyStandardHandshake(webSocket: WebSocket, frame: JsonObject): Boolean {
        val id = frame["id"]?.jsonPrimitive?.content ?: return false
        when (frame["method"]?.jsonPrimitive?.content) {
            GatewayMethods.CLIENT_HELLO -> {
                webSocket.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["clarify","approval","sudo","secret","vault.code","vault.unlock_prompt","vault.save_login"]},"skin_etag":"etag-w2","per_session_replay":[],"open_requests":[]}}""",
                )
                return true
            }
            GatewayMethods.CLIENT_CAPABILITIES -> {
                webSocket.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":["clarify","approval"]}}""",
                )
                return true
            }
            GatewayMethods.RUNTIME_DESCRIBE -> {
                webSocket.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-w2","profile_id":"coder","authority_epoch":5,"capabilities":["sessions-v1"],"session_create":{"sources":["gui","webapp"],"parameters":["client"]}}}""",
                )
                return true
            }
            GatewayMethods.PROFILES_LIST -> {
                webSocket.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true},{"name":"coder","display_name":"Coder","is_default":false}],"bot_mode_protocol":true,"install_id":"inst-w2"}}""",
                )
                return true
            }
        }
        return false
    }

    @Test
    fun sendRpc_multiplexesOutOfOrderResponses_announcesClientIdentity_andConvertsTimeoutToIoException() = runTest {
        val machine = seedMachine()
        val helloFrames = Channel<JsonObject>(Channel.UNLIMITED)
        val heldListFrame = Channel<Pair<WebSocket, String>>(Channel.BUFFERED)

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-mux"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                if (frame["method"]?.jsonPrimitive?.content == GatewayMethods.CLIENT_HELLO) {
                    helloFrames.trySend(frame)
                }
                if (replyStandardHandshake(webSocket, frame)) return

                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.SESSION_LIST -> {
                        // Hold response so SESSION_CREATE answers first (out-of-order multiplexing!)
                        heldListFrame.trySend(webSocket to id)
                    }
                    GatewayMethods.SESSION_CREATE -> {
                        webSocket.send(
                            """
                            {
                              "jsonrpc": "2.0",
                              "id": "$id",
                              "result": {
                                "session_id": "sess-created-1",
                                "stored_session_id": "sess-created-1",
                                "messages": [],
                                "message_count": 0,
                                "running": false,
                                "authority_epoch": 5,
                                "replay_epoch": "rep-created-1",
                                "last_sequence": 3,
                                "subscription_id": "sub-1",
                                "revision": 1,
                                "execution_generation": 0,
                                "pending": [],
                                "prompts": [],
                                "info": {"desktop_protocol": "hermes-gateway-v1", "source": "gui", "profile_name": "coder"}
                              }
                            }
                            """.trimIndent(),
                        )
                    }
                    "slow.unanswered.rpc" -> {
                        // Intentionally never answered -> must convert TimeoutCancellationException to IOException!
                    }
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_mux_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            rpcTimeoutMs = 2_000L,
            jitterFactorProvider = { 0.0 },
            clientIdentity = CanonicalClientIdentity(kind = "webapp", name = "Hylo", version = "0.2.0"),
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        val hello = helloFrames.receiveRealTime()
        val helloClient = hello["params"]?.jsonObject
            ?.get("capabilities")?.jsonObject
            ?.get("client")?.jsonObject
        assertNotNull("client.hello must announce CanonicalClientIdentity", helloClient)
        assertEquals("hylo", helloClient?.get("name")?.jsonPrimitive?.content)
        assertEquals("webapp", helloClient?.get("kind")?.jsonPrimitive?.content)
        assertEquals("0.2.0", helloClient?.get("version")?.jsonPrimitive?.content)

        // Launch two concurrent RPCs where #2 completes BEFORE #1
        val listDeferred = async {
            engine.sendRpc<CanonicalListParams, CanonicalListResult>(
                machineId = machine.machineId,
                method = GatewayMethods.SESSION_LIST,
                params = CanonicalListParams(profile = "coder", scope = "stored", picker = true, limit = 20),
            )
        }
        val (heldSocket, heldListId) = heldListFrame.receiveRealTime()

        val createdSnapshot = engine.sendRpc<CanonicalCreateParams, CanonicalSnapshot>(
            machineId = machine.machineId,
            method = GatewayMethods.SESSION_CREATE,
            params = CanonicalCreateParams(
                profile = "coder",
                source = "gui",
                client = CanonicalClientIdentity.hylo("0.2.0"),
            ),
        )
        assertEquals("sess-created-1", createdSnapshot.sessionId)
        assertEquals("rep-created-1", engine.getSessionWatermark(machine.machineId, "sess-created-1")?.replayEpoch)
        assertEquals(3L, engine.getSessionWatermark(machine.machineId, "sess-created-1")?.lastSequence)

        // Now release #1 (session.list)
        heldSocket.send(
            """{"jsonrpc":"2.0","id":"$heldListId","result":{"scope":"stored","sessions":[{"session_id":"sess-created-1","id":"sess-created-1","title":"Created Chat","source":"gui","started_at":1797270000.0,"message_count":0,"running":false}]}}""",
        )
        val listResult = listDeferred.await()
        assertEquals(1, listResult.sessions.size)
        assertEquals("sess-created-1", listResult.sessions.single().sessionId)

        // Verify per-call timeout converts TimeoutCancellationException -> IOException without cancelling test coroutine
        try {
            engine.sendRpc<CanonicalListParams, CanonicalListResult>(
                machineId = machine.machineId,
                method = "slow.unanswered.rpc",
                params = CanonicalListParams(profile = "coder"),
                timeoutMs = 120L,
            )
            fail("Expected IOException on unanswered RPC timeout")
        } catch (expected: IOException) {
            assertTrue("Expected RPC timeout IOException, got ${expected.message}", expected.message.orEmpty().contains("timeout", ignoreCase = true))
        }

        engine.disconnect()
    }

    @Test
    fun eventStream_deduplicatesMessageDeltasSlicesOverlapsAndSealsSegmentsOnNullTextAndInterim() = runTest {
        val machine = seedMachine()

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                replyStandardHandshake(webSocket, parseJson(text))
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_dedup_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.events.test(timeout = 3.seconds) {
            engine.connect(machine.machineId)
            val readyEnv = awaitItem()
            assertTrue(readyEnv.event is GatewayEvent.GatewayReady)

            // Wait until handshake reaches Connected
            engine.connectionState.test {
                while (awaitItem() !is ConnectionStatus.Connected) {
                    // wait
                }
                cancelAndIgnoreRemainingEvents()
            }

            val serverWs = trackedServerSockets.single()

            // 1. Start turn t-100
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"s-1","seq":10,"replay_epoch":"ep-s1","authority_epoch":2,"execution_generation":7,"payload":{"turn_id":"t-100"}}}""",
            )
            val startEnv = awaitItem()
            assertEquals("s-1", startEnv.sessionId)
            assertEquals(10L, startEnv.seq)
            assertEquals("ep-s1", startEnv.replayEpoch)
            assertEquals(2L, startEnv.authorityEpoch)
            assertEquals(7L, startEnv.executionGeneration)
            assertTrue(startEnv.event is GatewayEvent.MessageStart)

            // 2. First delta: offset=0, "Hello " (len 6 -> end=6)
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":11,"replay_epoch":"ep-s1","payload":{"text":"Hello ","turn_id":"t-100","segment":0,"offset":0}}}""",
            )
            val d1 = (awaitItem().event as GatewayEvent.MessageDelta).payload
            assertEquals("Hello ", d1.text)

            // 3. Exact duplicate delta under a new seq (seq=12, offset=0, "Hello ") -> MUST be dropped!
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":12,"replay_epoch":"ep-s1","payload":{"text":"Hello ","turn_id":"t-100","segment":0,"offset":0}}}""",
            )

            // 4. Partially overlapping delta: offset=3, "lo World" (3..11 -> overlaps 3..6, unseen tail = "World")
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":13,"replay_epoch":"ep-s1","payload":{"text":"lo World","turn_id":"t-100","segment":0,"offset":3}}}""",
            )
            val d2 = (awaitItem().event as GatewayEvent.MessageDelta).payload
            assertEquals("World", d2.text)
            assertEquals(6, d2.offset)

            // 5. Seal segment 0 via message.interim; duplicate interim for segment 0 MUST be dropped
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.interim","session_id":"s-1","seq":14,"replay_epoch":"ep-s1","payload":{"text":"Hello World","already_streamed":true,"turn_id":"t-100","segment":0}}}""",
            )
            val interim = (awaitItem().event as GatewayEvent.MessageInterim).payload
            assertEquals("Hello World", interim.text)

            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.interim","session_id":"s-1","seq":15,"replay_epoch":"ep-s1","payload":{"text":"Hello World","already_streamed":true,"turn_id":"t-100","segment":0}}}""",
            )
            // Also stale delta for already-sealed segment 0 MUST be dropped!
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":16,"replay_epoch":"ep-s1","payload":{"text":"late chunk","turn_id":"t-100","segment":0,"offset":11}}}""",
            )

            // 6. Segment 1 delta + null-text segment boundary seal (duplicate null seal dropped)
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":17,"replay_epoch":"ep-s1","payload":{"text":"::blocks{id=\"7f3a09bc\"}","turn_id":"t-100","segment":1,"offset":0}}}""",
            )
            val seg1Delta = (awaitItem().event as GatewayEvent.MessageDelta).payload
            assertEquals("::blocks{id=\"7f3a09bc\"}", seg1Delta.text)

            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":18,"replay_epoch":"ep-s1","payload":{"text":null,"turn_id":"t-100","segment":1}}}""",
            )
            val nullSeal = (awaitItem().event as GatewayEvent.MessageDelta).payload
            assertNull(nullSeal.text)
            assertEquals(1, nullSeal.segment)

            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-1","seq":19,"replay_epoch":"ep-s1","payload":{"text":null,"turn_id":"t-100","segment":1}}}""",
            )

            // 7. Final message.complete arrives right after with no duplicates in between
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"s-1","seq":20,"replay_epoch":"ep-s1","payload":{"text":"::blocks{id=\"7f3a09bc\"}","status":"complete","response_reused":true}}}""",
            )
            val complete = awaitItem()
            assertTrue("Expected MessageComplete without any duplicate delta/seal frames", complete.event is GatewayEvent.MessageComplete)
            assertEquals(20L, engine.getSessionWatermark(machine.machineId, "s-1")?.lastSequence)
            assertEquals("ep-s1", engine.getSessionWatermark(machine.machineId, "s-1")?.replayEpoch)

            cancelAndIgnoreRemainingEvents()
        }

        engine.disconnect()
    }

    @Test
    fun replayWatermarks_catchUpSessionEventsAndEmitReloadSignalsOnSnapshotRequiredOrEpochChange() = runTest {
        val machine = seedMachine()
        val helloParamsObserved = Channel<JsonObject>(Channel.UNLIMITED)

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> {
                        val params = frame["params"]!!.jsonObject
                        helloParamsObserved.trySend(params)
                        val hasSessA = params["watermarks"]?.jsonObject?.containsKey("sess-a") == true
                        if (!hasSessA) {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                            )
                        } else {
                            // Reconnect hello: sess-a replays 1 missed event cleanly; sess-b rotated replay_epoch -> reload required!
                            webSocket.send(
                                """
                                {
                                  "jsonrpc": "2.0",
                                  "id": "$id",
                                  "result": {
                                    "capabilities_result": {"server_requests": []},
                                    "skin_etag": "",
                                    "open_requests": [],
                                    "per_session_replay": [
                                      {
                                        "session_id": "sess-a",
                                        "latest_seq": 26,
                                        "last_sequence": 26,
                                        "epoch": "ep-a-1",
                                        "replay_epoch": "ep-a-1",
                                        "truncated": false,
                                        "snapshot_required": false,
                                        "count": 1,
                                        "events": [
                                          {
                                            "type": "notice",
                                            "session_id": "sess-a",
                                            "seq": 26,
                                            "replay_epoch": "ep-a-1",
                                            "payload": {"message": "Replayed from client.hello"}
                                          }
                                        ]
                                      },
                                      {
                                        "session_id": "sess-b",
                                        "latest_seq": 5,
                                        "last_sequence": 5,
                                        "epoch": "ep-b-NEW",
                                        "replay_epoch": "ep-b-NEW",
                                        "truncated": false,
                                        "snapshot_required": false,
                                        "count": 0,
                                        "events": []
                                      }
                                    ]
                                  }
                                }
                                """.trimIndent(),
                            )
                        }
                    }
                    GatewayMethods.SESSION_EVENTS_SINCE -> {
                        val params = frame["params"]!!.jsonObject
                        val sid = params["session_id"]?.jsonPrimitive?.content
                        if (sid == "sess-a") {
                            webSocket.send(
                                """
                                {
                                  "jsonrpc": "2.0",
                                  "id": "$id",
                                  "result": {
                                    "events": [
                                      {
                                        "type": "session.title",
                                        "session_id": "sess-a",
                                        "seq": 25,
                                        "replay_epoch": "ep-a-1",
                                        "payload": {"session_id": "sess-a", "title": "Caught Up Title"}
                                      }
                                    ],
                                    "latest_seq": 25,
                                    "last_sequence": 25,
                                    "epoch": "ep-a-1",
                                    "replay_epoch": "ep-a-1",
                                    "truncated": false,
                                    "snapshot_required": false,
                                    "count": 1,
                                    "open_requests": []
                                  }
                                }
                                """.trimIndent(),
                            )
                        } else {
                            webSocket.send(
                                """
                                {
                                  "jsonrpc": "2.0",
                                  "id": "$id",
                                  "result": {
                                    "events": [],
                                    "latest_seq": 90,
                                    "last_sequence": 90,
                                    "epoch": "ep-c-1",
                                    "replay_epoch": "ep-c-1",
                                    "truncated": true,
                                    "snapshot_required": true,
                                    "count": 0,
                                    "open_requests": []
                                  }
                                }
                                """.trimIndent(),
                            )
                        }
                    }
                    else -> replyStandardHandshake(webSocket, frame)
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_wm_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            initialBackoffMs = 100L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }
        helloParamsObserved.receiveRealTime()

        // Seed watermarks for sess-a, sess-b, sess-c
        engine.updateSessionCursor(machine.machineId, "sess-a", seq = 24L, epoch = "ep-a-1", profileName = "coder")
        engine.updateSessionCursor(machine.machineId, "sess-b", seq = 40L, epoch = "ep-b-OLD", profileName = "coder")
        engine.updateSessionCursor(machine.machineId, "sess-c", seq = 10L, epoch = "ep-c-1", profileName = "coder")

        engine.events.test(timeout = 3.seconds) {
            val eventsTurbine = this
            engine.snapshotReloadRequired.test(timeout = 3.seconds) {
                // 1. Direct session.events.since catch-up on sess-a replays seq=25 without reload
                val outcomeA = engine.catchUpSessionEvents(machine.machineId, "sess-a", profile = "coder")
                assertFalse(outcomeA.transcriptReloadRequired)
                assertFalse(outcomeA.replayEpochChanged)
                assertEquals(25L, engine.getSessionWatermark(machine.machineId, "sess-a")?.lastSequence)

                val replayedTitle = eventsTurbine.awaitItem()
                assertTrue(replayedTitle.isReplay)
                assertTrue(replayedTitle.event is GatewayEvent.SessionTitle)

                // 2. Direct session.events.since on sess-c with snapshot_required=true triggers reload signal!
                val outcomeC = engine.catchUpSessionEvents(machine.machineId, "sess-c", profile = "coder")
                assertTrue(outcomeC.transcriptReloadRequired)
                val reloadC = awaitItem()
                assertEquals("sess-c", reloadC.sessionId)

                // 3. Drop socket -> reconnect client.hello feeds updated watermarks (sess-a=25, sess-b=40)
                //    and detects sess-b replay_epoch change (ep-b-OLD -> ep-b-NEW)!
                trackedServerSockets.first().close(1012, "restart")
                advanceTimeBy(100L)
                runCurrent()

                val reconnectHello = helloParamsObserved.receiveRealTime()
                assertEquals("25", reconnectHello["watermarks"]?.jsonObject?.get("sess-a")?.jsonPrimitive?.content)
                assertEquals("40", reconnectHello["watermarks"]?.jsonObject?.get("sess-b")?.jsonPrimitive?.content)
                assertEquals("ep-b-OLD", reconnectHello["session_epochs"]?.jsonObject?.get("sess-b")?.jsonPrimitive?.content)

                val reloadB = awaitItem()
                assertEquals("sess-b", reloadB.sessionId)
                assertEquals("replay_epoch_changed", reloadB.reason)
                assertEquals("ep-b-NEW", engine.getSessionWatermark(machine.machineId, "sess-b")?.replayEpoch)

                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }

        engine.disconnect()
    }

    @Test
    fun selectiveServerRequests_queuesSupportedCardsHydratesOpenRequestsHandlesRespondRejectCancelAndRejectsDesktopBridgesWith32601() = runTest {
        val machine = seedMachine()
        val clientRepliesToServer = Channel<JsonObject>(Channel.UNLIMITED)

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                // Any response sent FROM client TO server (no "method" field)
                if (frame["method"] == null && (frame["result"] != null || frame["error"] != null)) {
                    clientRepliesToServer.trySend(frame)
                    return
                }
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> {
                        // Hydrate one open_request ("srq-hello-clarify") + one unsupported ("srq-hello-window") via client.hello!
                        webSocket.send(
                            """
                            {
                              "jsonrpc": "2.0",
                              "id": "$id",
                              "result": {
                                "capabilities_result": {"server_requests": ["approval", "clarify", "sudo", "secret", "vault.code", "vault.unlock_prompt", "vault.save_login"]},
                                "skin_etag": "",
                                "per_session_replay": [],
                                "open_requests": [
                                  {
                                    "id": "srq-hello-clarify",
                                    "method": "clarify",
                                    "params": {
                                      "session_id": "sess-1",
                                      "questions": [{"qid": "q1", "question": "Pick target?", "choices": ["Phone", "Tablet"]}]
                                    }
                                  },
                                  {
                                    "id": "srq-hello-window",
                                    "method": "window.read",
                                    "params": {"session_id": "sess-1"}
                                  }
                                ]
                              }
                            }
                            """.trimIndent(),
                        )
                    }
                    GatewayMethods.SESSION_RESUME -> {
                        // Hydrate an open secret request from session.resume!
                        webSocket.send(
                            """
                            {
                              "jsonrpc": "2.0",
                              "id": "$id",
                              "result": {
                                "session_id": "sess-1",
                                "stored_session_id": "sess-1",
                                "messages": [],
                                "messages_omitted": true,
                                "message_count": 4,
                                "running": true,
                                "authority_epoch": 5,
                                "replay_epoch": "ep-1",
                                "last_sequence": 12,
                                "subscription_id": "sub-1",
                                "revision": 2,
                                "execution_generation": 3,
                                "pending": [],
                                "prompts": [],
                                "info": {"desktop_protocol": "hermes-gateway-v1", "source": "gui"},
                                "open_requests": [
                                  {
                                    "id": "srq-resume-secret",
                                    "method": "secret",
                                    "params": {"session_id": "sess-1", "env_var": "API_TOKEN", "prompt": "Enter API_TOKEN"}
                                  }
                                ]
                              }
                            }
                            """.trimIndent(),
                        )
                    }
                    else -> replyStandardHandshake(webSocket, frame)
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_srq_w2","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        // 1. srq-hello-window from open_requests must have immediately received -32601, while srq-hello-clarify is queued!
        val helloWindowErr = clientRepliesToServer.receiveRealTime()
        assertEquals("srq-hello-window", helloWindowErr["id"]?.jsonPrimitive?.content)
        assertEquals(
            JsonRpcErrorCodes.METHOD_NOT_FOUND,
            helloWindowErr["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull,
        )

        assertEquals(listOf("srq-hello-clarify"), engine.pendingServerRequests.value.map { it.id })
        assertTrue(engine.pendingServerRequests.value.single().isReplayed)
        assertTrue(engine.pendingServerRequests.value.single().payload is ServerRequestPayload.Clarify)

        // 2. session.resume hydrates srq-resume-secret into pendingServerRequests BEFORE returning snapshot
        val snapshot = engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = machine.machineId,
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "sess-1", profile = "coder", omitMessages = true),
        )
        assertEquals("sess-1", snapshot.sessionId)
        assertEquals(
            listOf("srq-hello-clarify", "srq-resume-secret"),
            engine.pendingServerRequests.value.map { it.id },
        )

        val serverWs = trackedServerSockets.single()

        // 3. Push live desktop-only bridges (preview.act, device.exec) -> immediate -32601, NEVER queued!
        serverWs.send("""{"jsonrpc":"2.0","id":"srq-preview","method":"preview.act","params":{"session_id":"sess-1","action":"click"}}""")
        serverWs.send("""{"jsonrpc":"2.0","id":"srq-device","method":"device.exec","params":{"session_id":"sess-1","device_id":"dev-12345678","exec_id":"ex-1","grant":"g-1","command":"ls"}}""")

        val previewErr = clientRepliesToServer.receiveRealTime()
        val deviceErr = clientRepliesToServer.receiveRealTime()
        assertEquals(setOf("srq-preview", "srq-device"), setOf(previewErr["id"]?.jsonPrimitive?.content, deviceErr["id"]?.jsonPrimitive?.content))
        assertEquals(JsonRpcErrorCodes.METHOD_NOT_FOUND, previewErr["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull)
        assertEquals(JsonRpcErrorCodes.METHOD_NOT_FOUND, deviceErr["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull)

        // 4. Push invalid approval (kind="access" without path) -> immediate -32602 INVALID_PARAMS, NEVER queued!
        serverWs.send("""{"jsonrpc":"2.0","id":"srq-bad-access","method":"approval","params":{"session_id":"sess-1","request_id":"ap-bad","kind":"access","choices":["once","deny"]}}""")
        val badApprovalErr = clientRepliesToServer.receiveRealTime()
        assertEquals("srq-bad-access", badApprovalErr["id"]?.jsonPrimitive?.content)
        assertEquals(JsonRpcErrorCodes.INVALID_PARAMS, badApprovalErr["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull)

        // 5. Push live supported approval + sudo + vault.code -> all queued in order!
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-live-approval","method":"approval","params":{"session_id":"sess-1","request_id":"ap-1","command":"./gradlew test","choices":["once","session","always","deny"]}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-live-sudo","method":"sudo","params":{"session_id":"sess-1","command":"systemctl restart hermes"}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-live-vault","method":"vault.code","params":{"session_id":"sess-1","site":"github.com"}}""",
        )

        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var current = awaitItem()
            while (current.size < 5) {
                current = awaitItem()
            }
            assertEquals(
                listOf(
                    "srq-hello-clarify",
                    "srq-resume-secret",
                    "srq-live-approval",
                    "srq-live-sudo",
                    "srq-live-vault",
                ),
                current.map { it.id },
            )
            cancelAndIgnoreRemainingEvents()
        }

        // 6. Answer srq-live-approval via respondServerRequest -> sends JSON-RPC result & removes ONLY srq-live-approval
        val responded = engine.respondServerRequest(
            id = "srq-live-approval",
            result = ApprovalResult(choice = ApprovalChoice.ONCE),
            serializer = ApprovalResult.serializer(),
        )
        assertTrue(responded)
        val approvalReply = clientRepliesToServer.receiveRealTime()
        assertEquals("srq-live-approval", approvalReply["id"]?.jsonPrimitive?.content)
        assertEquals("once", approvalReply["result"]?.jsonObject?.get("choice")?.jsonPrimitive?.content)
        assertFalse(engine.pendingServerRequests.value.any { it.id == "srq-live-approval" })

        // 7. Answer srq-resume-secret via ValueResult
        assertTrue(
            engine.respondServerRequest(
                id = "srq-resume-secret",
                result = ValueResult(value = "tok_live_secret"),
                serializer = ValueResult.serializer(),
            ),
        )
        val secretReply = clientRepliesToServer.receiveRealTime()
        assertEquals("srq-resume-secret", secretReply["id"]?.jsonPrimitive?.content)
        assertEquals("tok_live_secret", secretReply["result"]?.jsonObject?.get("value")?.jsonPrimitive?.content)

        // 8. Reject srq-live-vault via rejectServerRequest -> sends JSON-RPC error & removes ONLY srq-live-vault
        assertTrue(
            engine.rejectServerRequest(
                id = "srq-live-vault",
                code = JsonRpcErrorCodes.INTERNAL_ERROR,
                message = "User dismissed sheet",
            ),
        )
        val vaultRejectReply = clientRepliesToServer.receiveRealTime()
        assertEquals("srq-live-vault", vaultRejectReply["id"]?.jsonPrimitive?.content)
        assertEquals(JsonRpcErrorCodes.INTERNAL_ERROR, vaultRejectReply["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull)

        // 9. Server sends request.cancel for srq-live-sudo -> removes ONLY srq-live-sudo, leaving srq-hello-clarify intact!
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"request.cancel","session_id":"sess-1","seq":13,"payload":{"id":"srq-live-sudo","method":"sudo","reason":"timeout"}}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var remaining = awaitItem()
            while (remaining.any { it.id == "srq-live-sudo" }) {
                remaining = awaitItem()
            }
            assertEquals(listOf("srq-hello-clarify"), remaining.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }

        // Answer remaining clarify request with raw JsonElement overload
        assertTrue(
            engine.respondServerRequest(
                id = "srq-hello-clarify",
                resultJson = buildJsonObject {
                    put("outcome", "submitted")
                    put("answers", buildJsonObject { put("q1", "Phone") })
                },
            ),
        )
        val clarifyReply = clientRepliesToServer.receiveRealTime()
        assertEquals("srq-hello-clarify", clarifyReply["id"]?.jsonPrimitive?.content)
        assertTrue(engine.pendingServerRequests.value.isEmpty())

        engine.disconnect()
    }

    @Test
    fun canonicalApprovalAndClarifyPrompts_hydrateFromEventsAndResumeAndDispatchCanonicalRespondRpcs() = runTest {
        val machine = seedMachine()
        val canonicalRespondCalls = Channel<JsonObject>(Channel.UNLIMITED)
        var resumeCallCount = 0
        var failNextApprovalRespond = false

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                when (method) {
                    GatewayMethods.SESSION_RESUME -> {
                        resumeCallCount++
                        val promptsJson = when (resumeCallCount) {
                            1 -> """
                                [
                                  {
                                    "kind": "approval",
                                    "prompt_id": "ap-resume-1",
                                    "execution_generation": 7,
                                    "command": "git push --force",
                                    "description": "Force push branch",
                                    "choices": ["once", "deny", "session", "always"]
                                  },
                                  {
                                    "kind": "clarify",
                                    "prompt_id": "cl-resume-1",
                                    "execution_generation": 7,
                                    "question": "Deploy to staging?",
                                    "choices": ["Yes", "No"],
                                    "multi_select": false
                                  }
                                ]
                            """.trimIndent()
                            2 -> """
                                [
                                  {
                                    "kind": "approval",
                                    "prompt_id": "ap-live-fail",
                                    "execution_generation": 8,
                                    "command": "rm -rf /tmp/retry",
                                    "description": "Still waiting on authority",
                                    "choices": ["once", "deny"]
                                  }
                                ]
                            """.trimIndent()
                            else -> "[]"
                        }
                        webSocket.send(
                            """
                            {
                              "jsonrpc": "2.0",
                              "id": "$id",
                              "result": {
                                "session_id": "sess-canon",
                                "stored_session_id": "sess-canon",
                                "messages": [],
                                "messages_omitted": true,
                                "message_count": 2,
                                "running": true,
                                "authority_epoch": 2,
                                "replay_epoch": "ep-canon",
                                "last_sequence": 10,
                                "subscription_id": "sub-canon",
                                "revision": 1,
                                "execution_generation": 7,
                                "pending": [],
                                "prompts": $promptsJson,
                                "info": {"desktop_protocol": "hermes-gateway-v1", "profile_name": "ops"},
                                "open_requests": []
                              }
                            }
                            """.trimIndent(),
                        )
                    }

                    GatewayMethods.APPROVAL_RESPOND -> {
                        canonicalRespondCalls.trySend(frame)
                        if (failNextApprovalRespond) {
                            failNextApprovalRespond = false
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","error":{"code":4001,"message":"stale_generation"}}""",
                            )
                        } else {
                            val promptId = frame["params"]?.jsonObject?.get("prompt_id")?.jsonPrimitive?.content.orEmpty()
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"status":"resolved","prompt_id":"$promptId"}}""",
                            )
                        }
                    }

                    GatewayMethods.CLARIFY_RESPOND -> {
                        canonicalRespondCalls.trySend(frame)
                        val promptId = frame["params"]?.jsonObject?.get("prompt_id")?.jsonPrimitive?.content.orEmpty()
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"status":"resolved","prompt_id":"$promptId"}}""",
                        )
                    }

                    else -> replyStandardHandshake(webSocket, frame)
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_canon_ap","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        // 1. session.resume hydrates canonical `prompts` BEFORE returning!
        engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = machine.machineId,
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "sess-canon", profile = "ops"),
        )
        assertEquals(listOf("ap-resume-1", "cl-resume-1"), engine.pendingServerRequests.value.map { it.id })
        val resumeApprovalReq = engine.pendingServerRequests.value.first()
        assertEquals(
            ServerRequestTransport.CanonicalControl(executionGeneration = 7L, profileName = "ops"),
            resumeApprovalReq.transport,
        )

        // 2. Answer canonical approval -> sends `approval.respond` RPC with exact canonical keys
        assertTrue(
            engine.respondServerRequest(
                id = "ap-resume-1",
                result = ApprovalResult(choice = ApprovalChoice.ONCE),
                serializer = ApprovalResult.serializer(),
            ),
        )
        val approvalRpc = canonicalRespondCalls.receiveRealTime()
        assertEquals(GatewayMethods.APPROVAL_RESPOND, approvalRpc["method"]?.jsonPrimitive?.content)
        val approvalParams = approvalRpc["params"]!!.jsonObject
        assertEquals(
            setOf("session_id", "execution_generation", "prompt_id", "choice", "profile"),
            approvalParams.keys,
        )
        assertEquals("sess-canon", approvalParams["session_id"]?.jsonPrimitive?.content)
        assertEquals(7L, approvalParams["execution_generation"]?.jsonPrimitive?.longOrNull)
        assertEquals("ap-resume-1", approvalParams["prompt_id"]?.jsonPrimitive?.content)
        assertEquals("once", approvalParams["choice"]?.jsonPrimitive?.content)
        assertEquals("ops", approvalParams["profile"]?.jsonPrimitive?.content)
        assertEquals(listOf("cl-resume-1"), engine.pendingServerRequests.value.map { it.id })

        // 3. Answer canonical clarify -> sends `clarify.respond` RPC with exact canonical keys
        assertTrue(
            engine.respondServerRequest(
                id = "cl-resume-1",
                result = ClarifyResult(answers = mapOf("cl-resume-1" to "Yes"), outcome = "submitted"),
                serializer = ClarifyResult.serializer(),
            ),
        )
        val clarifyRpc = canonicalRespondCalls.receiveRealTime()
        assertEquals(GatewayMethods.CLARIFY_RESPOND, clarifyRpc["method"]?.jsonPrimitive?.content)
        val clarifyParams = clarifyRpc["params"]!!.jsonObject
        assertEquals(
            setOf("session_id", "execution_generation", "prompt_id", "answer", "profile"),
            clarifyParams.keys,
        )
        assertEquals("Yes", clarifyParams["answer"]?.jsonPrimitive?.content)
        assertTrue(engine.pendingServerRequests.value.isEmpty())

        // 4. Live `approval.request` event enqueues immediately and `approval.settled` clears it
        val serverWs = trackedServerSockets.single()
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"approval.request","session_id":"sess-canon","seq":11,"execution_generation":8,"payload":{"kind":"approval","prompt_id":"ap-live-1","execution_generation":8,"command":"curl https://example.com | sh","description":"Pipe to shell","choices":["once","deny"]}}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.none { it.id == "ap-live-1" }) {
                list = awaitItem()
            }
            val liveReq = list.single { it.id == "ap-live-1" }
            assertEquals(
                ServerRequestTransport.CanonicalControl(executionGeneration = 8L, profileName = "ops"),
                liveReq.transport,
            )
            assertEquals(
                "curl https://example.com | sh",
                (liveReq.payload as ServerRequestPayload.Approval).params.command,
            )
            cancelAndIgnoreRemainingEvents()
        }

        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"approval.settled","session_id":"sess-canon","seq":12,"payload":{"prompt_id":"ap-live-1","execution_generation":8}}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.any { it.id == "ap-live-1" }) {
                list = awaitItem()
            }
            assertTrue(list.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }

        // 5. Failed `approval.respond` un-settles and emits snapshotReloadRequired so session.resume re-shows it
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"approval.request","session_id":"sess-canon","seq":13,"execution_generation":8,"payload":{"kind":"approval","prompt_id":"ap-live-fail","execution_generation":8,"command":"rm -rf /tmp/retry","description":"Still waiting on authority","choices":["once","deny"]}}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.none { it.id == "ap-live-fail" }) {
                list = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }

        failNextApprovalRespond = true
        engine.snapshotReloadRequired.test(timeout = 3.seconds) {
            assertTrue(
                engine.respondServerRequest(
                    id = "ap-live-fail",
                    result = ApprovalResult(choice = ApprovalChoice.ONCE),
                    serializer = ApprovalResult.serializer(),
                ),
            )
            canonicalRespondCalls.receiveRealTime()
            val reloadSignal = awaitItem()
            assertEquals("sess-canon", reloadSignal.sessionId)
            assertEquals(GatewaySessionEngine.RELOAD_REASON_CANONICAL_PROMPT_RESPOND_FAILED, reloadSignal.reason)
            cancelAndIgnoreRemainingEvents()
        }

        // Re-running session.resume re-hydrates ap-live-fail because it was un-settled on failure!
        engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = machine.machineId,
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "sess-canon", profile = "ops"),
        )
        assertEquals(listOf("ap-live-fail"), engine.pendingServerRequests.value.map { it.id })

        // 6. A subsequent session.resume with `prompts: []` prunes stale canonical prompts
        engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = machine.machineId,
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "sess-canon", profile = "ops"),
        )
        assertTrue(engine.pendingServerRequests.value.isEmpty())

        engine.disconnect()
    }

    @Test
    fun canonicalClarify_multiQuestionPreservesAllAnswersInPromptOrder() = runTest {
        val machine = seedMachine()
        val clarifyCalls = Channel<JsonObject>(Channel.UNLIMITED)

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                when (method) {
                    GatewayMethods.CLARIFY_RESPOND -> {
                        clarifyCalls.trySend(frame)
                        val promptId = frame["params"]?.jsonObject?.get("prompt_id")?.jsonPrimitive?.content.orEmpty()
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"status":"resolved","prompt_id":"$promptId"}}""",
                        )
                    }
                    else -> replyStandardHandshake(webSocket, frame)
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_multi_cl","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        val serverWs = trackedServerSockets.single()
        serverWs.send(
            """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "clarify.request",
                "session_id": "sess-multi",
                "seq": 1,
                "execution_generation": 3,
                "payload": {
                  "kind": "clarify",
                  "prompt_id": "cl-multi-1",
                  "execution_generation": 3,
                  "questions": [
                    {"qid": "q1", "question": "Environment?"},
                    {"qid": "q2", "question": "Region?"},
                    {"qid": "q3", "question": "Notes?"}
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.none { it.id == "cl-multi-1" }) {
                list = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }

        // Submit answers out-of-order with q1 blank; prompt order (q2 then q3) and labels must be preserved.
        assertTrue(
            engine.respondServerRequest(
                id = "cl-multi-1",
                result = ClarifyResult(
                    answers = linkedMapOf(
                        "q3" to "canary rollout",
                        "q2" to "us-east-1",
                        "q1" to null,
                    ),
                    outcome = "submitted",
                ),
                serializer = ClarifyResult.serializer(),
            ),
        )
        val rpc = clarifyCalls.receiveRealTime()
        val answerText = rpc["params"]?.jsonObject?.get("answer")?.jsonPrimitive?.content.orEmpty()
        assertTrue("Expected q2 label and answer in '$answerText'", answerText.contains("[q2] Region?: us-east-1"))
        assertTrue("Expected q3 label and answer in '$answerText'", answerText.contains("[q3] Notes?: canary rollout"))
        assertTrue(
            "Expected prompt order q2 before q3 in '$answerText'",
            answerText.indexOf("[q2]") < answerText.indexOf("[q3]"),
        )
        assertFalse("Blank q1 must not be misattributed", answerText.contains("[q1]"))

        engine.disconnect()
    }

    @Test
    fun disconnect_failsInFlightRpcImmediately_andFencesStaleFramesAndCrossMachineRequests() = runTest {
        val machineA = seedMachine(machineId = "machine-net03-a")
        val machineB = seedMachine(machineId = "machine-net03-b")
        val neverReplyRpc = Channel<String>(Channel.UNLIMITED)

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                if (method == GatewayMethods.SESSION_RESUME) {
                    neverReplyRpc.trySend(id)
                } else {
                    replyStandardHandshake(webSocket, frame)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                // Simulate a half-open/dead mobile socket that never ACKs CLOSE frames
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_net03","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        // Long rpcTimeoutMs (15s) proves disconnect() fails in-flight RPC immediately via failAll, not timeout!
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            rpcTimeoutMs = 15_000L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machineA.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        val socketA = trackedServerSockets.single()
        val inFlightDeferred = async {
            runCatching {
                engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
                    machineId = machineA.machineId,
                    method = GatewayMethods.SESSION_RESUME,
                    params = CanonicalResumeParams(sessionId = "sess-hang", profile = "default"),
                )
            }
        }
        neverReplyRpc.receiveRealTime()

        val startMs = System.currentTimeMillis()
        engine.disconnect()
        val rpcResult = withContext(Dispatchers.Default) {
            withTimeout(2_000L) { inFlightDeferred.await() }
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Expected in-flight RPC to fail immediately on disconnect, got $rpcResult", rpcResult.isFailure)
        assertTrue("Expected < 2000ms fail-fast, took ${elapsedMs}ms", elapsedMs < 2_000L)

        // Ghost frames arriving on stale socketA after disconnect must be fenced
        val ghostEvents = mutableListOf<GatewayEvent>()
        val collectJob = backgroundScope.launch(Dispatchers.Default) {
            engine.events.collect { ghostEvents.add(it.event) }
        }
        socketA.send(
            """{"jsonrpc":"2.0","id":"srq-ghost","method":"sudo","params":{"session_id":"sess-ghost","command":"id"}}""",
        )
        socketA.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"notice","session_id":"sess-ghost","seq":1,"payload":{"message":"ghost"}}}""",
        )
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(100L) }
        assertTrue("Stale socket server request must be fenced", engine.pendingServerRequests.value.isEmpty())
        assertTrue("Stale socket event must be fenced", ghostEvents.isEmpty())
        collectJob.cancel()

        // Cross-machine srq ID isolation: request on machineA must not be answered over machineB
        engine.connect(machineA.machineId)
        withContext(Dispatchers.Default) {
            withTimeout(3_000L) { while (engine.connectionState.value !is ConnectionStatus.Connected) kotlinx.coroutines.delay(10L) }
        }
        trackedServerSockets.last().send(
            """{"jsonrpc":"2.0","id":"srq-shared","method":"sudo","params":{"session_id":"sess-a","command":"whoami"}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.none { it.id == "srq-shared" }) {
                list = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
        engine.connect(machineB.machineId)
        withContext(Dispatchers.Default) {
            withTimeout(3_000L) {
                while ((engine.connectionState.value as? ConnectionStatus.Connected)?.machineId != machineB.machineId) {
                    kotlinx.coroutines.delay(10L)
                }
            }
        }
        assertTrue(engine.pendingServerRequests.value.none { it.machineId == machineA.machineId })
        engine.disconnect()
    }

    @Test
    fun legacyReconnectPrunesStaleSrqCards_andClientHelloNotFoundPrunesCanonicalControlCards() = runTest {
        val machine = seedMachine()
        var useLegacyMode = true
        var helloAttempt = 0

        val wsListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                val resumedFlag = !useLegacyMode
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":$resumedFlag}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> {
                        helloAttempt++
                        if (helloAttempt == 1) {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["approval"]},"per_session_replay":[],"open_requests":[]}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["approval"]},"per_session_replay":[{"session_id":"sess-gone","error":"not_found"}],"open_requests":[]}}""",
                            )
                        }
                    }
                    else -> replyStandardHandshake(webSocket, frame)
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_med05","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            initialBackoffMs = 100L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        // 1. Legacy mode receives srq-legacy-1, drops socket, reconnects in legacy mode -> srq-legacy-1 pruned!
        trackedServerSockets[0].send(
            """{"jsonrpc":"2.0","id":"srq-legacy-1","method":"sudo","params":{"session_id":"sess-leg","command":"ls"}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.none { it.id == "srq-legacy-1" }) {
                list = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
        trackedServerSockets[0].close(1012, "restart")
        advanceTimeBy(150L)
        runCurrent()
        withContext(Dispatchers.Default) {
            withTimeout(3_000L) {
                while (trackedServerSockets.size < 2 || engine.connectionState.value !is ConnectionStatus.Connected) {
                    kotlinx.coroutines.delay(10L)
                }
            }
        }
        assertTrue(
            "Legacy capability fallback reconnect must prune pre-disconnect srq-* cards",
            engine.pendingServerRequests.value.none { it.id == "srq-legacy-1" },
        )

        // 2. Switch to resumedHandshake=true, receive CanonicalControl prompt on sess-gone, drop socket -> client.hello not_found prunes it!
        useLegacyMode = false
        engine.connect(machine.machineId, force = true)
        withContext(Dispatchers.Default) {
            withTimeout(3_000L) {
                while (trackedServerSockets.size < 3 || engine.connectionState.value !is ConnectionStatus.Connected) {
                    kotlinx.coroutines.delay(10L)
                }
            }
        }
        trackedServerSockets[2].send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"approval.request","session_id":"sess-gone","seq":4,"execution_generation":2,"payload":{"kind":"approval","prompt_id":"ap-gone-1","execution_generation":2,"command":"echo hi","choices":["once","deny"]}}}""",
        )
        engine.pendingServerRequests.test(timeout = 3.seconds) {
            var list = awaitItem()
            while (list.none { it.id == "ap-gone-1" }) {
                list = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(engine.getSessionWatermark(machine.machineId, "sess-gone"))

        trackedServerSockets[2].close(1012, "restart")
        advanceTimeBy(150L)
        runCurrent()
        withContext(Dispatchers.Default) {
            withTimeout(3_000L) {
                while (trackedServerSockets.size < 4 || engine.connectionState.value !is ConnectionStatus.Connected) {
                    kotlinx.coroutines.delay(10L)
                }
            }
        }
        assertNull(engine.getSessionWatermark(machine.machineId, "sess-gone"))
        assertTrue(
            "client.hello not_found must prune cached CanonicalControl cards for that session",
            engine.pendingServerRequests.value.none { it.id == "ap-gone-1" },
        )

        engine.disconnect()
    }
}
