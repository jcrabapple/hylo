package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.ProfileDescriptor
import app.pixelmark.hylo.core.security.DnsResolver
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GatewaySessionEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var agentProfileDao: AgentProfileDao
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient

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

    private val trackedServerSockets = CopyOnWriteArrayList<WebSocket>()

    private abstract inner class ServerWsListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedServerSockets.add(webSocket)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            runCatching { webSocket.close(code, reason) }
        }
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
        machineId: String = "machine-aurora",
        accessToken: String = "at_live_1",
        refreshToken: String = "rt_live_1",
    ): MachineEntity {
        val entity = MachineEntity(
            machineId = machineId,
            displayName = "Aurora Studio",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        machineDao.upsert(entity)
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = accessToken,
            refreshToken = refreshToken,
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

    @Test
    fun upgradeRequest_mintsTicketAndCarriesSubprotocolWithZeroQueryCredentials() = runTest {
        val machine = seedMachine(accessToken = "at_initial_secret")
        val ticketRequests = CopyOnWriteArrayList<RecordedRequest>()
        val wsUpgradeRequests = CopyOnWriteArrayList<RecordedRequest>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": true,
                          "session_authority": true,
                          "replay_epoch": "ep-1"
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val root = parseJson(text)
                val id = root["id"]?.jsonPrimitive?.content ?: return
                when (root["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["clarify","approval"]},"skin_etag":"etag-1","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"default","authority_epoch":7,"capabilities":["plugin-rpc-v1"],"session_create":{"sources":["webapp"],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-1"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                "/api/auth/ws-ticket" -> {
                    ticketRequests.add(request)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_single_use_778899","ttl_seconds":30}""")
                }
                "/api/ws" -> {
                    wsUpgradeRequests.add(request)
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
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

            val connecting = awaitItem()
            assertTrue("Expected Connecting, got $connecting", connecting is ConnectionStatus.Connecting)

            val connected = awaitItem()
            assertTrue("Expected Connected, got $connected", connected is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(1, ticketRequests.size)
        assertEquals("POST", ticketRequests.single().method)
        assertEquals("Bearer at_initial_secret", ticketRequests.single().getHeader("Authorization"))

        assertEquals(1, wsUpgradeRequests.size)
        val upgradeReq = wsUpgradeRequests.single()
        assertEquals("/api/ws", upgradeReq.path)
        assertNull("WS upgrade URL must carry zero query parameters", upgradeReq.requestUrl?.query)
        assertFalse(upgradeReq.path.orEmpty().contains("ticket"))
        assertFalse(upgradeReq.path.orEmpty().contains("token"))
        assertNull("WS upgrade must not put Bearer token in Authorization header", upgradeReq.getHeader("Authorization"))
        assertEquals(
            "hermes-gateway-v1, hermes-gateway-ticket.wst_single_use_778899",
            upgradeReq.getHeader("Sec-WebSocket-Protocol"),
        )

        engine.disconnect()
    }

    @Test
    fun resumedHandshakeReady_sendsClientHelloRuntimeDescribeAndProfilesList_preservingCustomAppearance() = runTest {
        val machine = seedMachine()

        // Pre-seed customized "coder" profile in Room to verify appearance preservation across WS hydration
        agentProfileDao.syncDescriptorsForMachine(
            machineId = machine.machineId,
            descriptors = listOf(
                ProfileDescriptor(
                    name = "coder",
                    displayName = "Old Coder Name",
                    description = "Old description",
                    model = "old-model",
                    provider = "old-provider",
                ),
            ),
            updatedAtEpochMs = 1_000L,
        )
        agentProfileDao.updateAppearance(
            machineId = machine.machineId,
            profileName = "coder",
            seedColorArgb = AgentIdentityDefaults.PLUM_EDITORIAL_ARGB,
            shapeId = "GEM",
            updatedAtEpochMs = 2_000L,
        )

        val receivedClientFrames = Channel<JsonObject>(Channel.UNLIMITED)

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": true,
                          "session_authority": true,
                          "replay_epoch": "ep-42"
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                receivedClientFrames.trySend(frame)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["clarify"]},"skin_etag":"etag-2","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-aurora","profile_id":"default","authority_epoch":12,"capabilities":["sessions-v1"],"session_create":{"sources":["webapp"],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """
                        {
                          "jsonrpc": "2.0",
                          "id": "$id",
                          "result": {
                            "profiles": [
                              {
                                "name": "default",
                                "display_name": "Hermes",
                                "description": "Primary Studio Orchestrator",
                                "model": "gemini-4-hydrogen",
                                "provider": "google",
                                "is_default": true,
                                "gateway_running": true
                              },
                              {
                                "name": "coder",
                                "display_name": "Software Engineer",
                                "description": "Implementation & TDD specialist",
                                "model": "gemini-4-carbon",
                                "provider": "google",
                                "is_default": false,
                                "gateway_running": true,
                                "bot_title": "Coder DM",
                                "canonical_session": {
                                  "id": "sess-canon-coder",
                                  "title": "Coder DM",
                                  "last_active": 1797250000.0
                                }
                              }
                            ],
                            "bot_mode_protocol": true,
                            "install_id": "inst-aurora"
                          }
                        }
                        """.trimIndent(),
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_hello_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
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
        engine.updateSessionCursor(
            machineId = machine.machineId,
            sessionId = "sess-77",
            seq = 18L,
            epoch = "sess-ep-77",
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)

            val connected = awaitItem() as ConnectionStatus.Connected
            assertTrue(connected.usedClientHello)
            assertEquals("inst-aurora", connected.runtime?.instanceId)
            assertEquals(12L, connected.runtime?.authorityEpoch)
            cancelAndIgnoreRemainingEvents()
        }

        val helloFrame = receivedClientFrames.receiveRealTime()
        assertEquals(GatewayMethods.CLIENT_HELLO, helloFrame["method"]?.jsonPrimitive?.content)
        val helloParams = helloFrame["params"]!!.jsonObject
        assertEquals(
            true,
            helloParams["capabilities"]?.jsonObject?.get("server_requests")?.jsonPrimitive?.booleanOrNull,
        )
        assertEquals("18", helloParams["watermarks"]?.jsonObject?.get("sess-77")?.jsonPrimitive?.content)
        assertEquals("sess-ep-77", helloParams["session_epochs"]?.jsonObject?.get("sess-77")?.jsonPrimitive?.content)

        val secondFrame = receivedClientFrames.receiveRealTime()
        val thirdFrame = receivedClientFrames.receiveRealTime()
        assertEquals(
            setOf(GatewayMethods.RUNTIME_DESCRIBE, GatewayMethods.PROFILES_LIST),
            setOf(
                secondFrame["method"]?.jsonPrimitive?.content,
                thirdFrame["method"]?.jsonPrimitive?.content,
            ),
        )
        val profilesListFrame = listOf(secondFrame, thirdFrame)
            .first { it["method"]?.jsonPrimitive?.content == GatewayMethods.PROFILES_LIST }
        assertEquals(
            true,
            profilesListFrame["params"]?.jsonObject?.get("include_sessions")?.jsonPrimitive?.booleanOrNull,
        )
        assertTrue(engine.hasServerCapability("sessions-v1"))
        assertEquals(setOf("sessions-v1"), engine.serverCapabilities.value)

        val profiles = agentProfileDao.getProfilesForMachine(machine.machineId).associateBy { it.profileName }
        assertEquals(2, profiles.size)
        assertEquals("Hermes", profiles.getValue("default").displayName)
        val coder = profiles.getValue("coder")
        assertEquals("Software Engineer", coder.displayName)
        assertEquals("gemini-4-carbon", coder.modelName)
        assertEquals("sess-canon-coder", coder.canonicalSessionId)
        assertEquals("Coder DM", coder.botTitle)
        assertEquals(AgentIdentityDefaults.PLUM_EDITORIAL_ARGB, coder.seedColorArgb)
        assertEquals("GEM", coder.shapeId)

        engine.disconnect()
        assertTrue(engine.serverCapabilities.value.isEmpty())
    }

    @Test
    fun clientHello32601_fallsBackOnSameSocketToClientCapabilitiesAndRuntimeDescribe() = runTest {
        val machine = seedMachine()
        val wsUpgrades = AtomicInteger(0)
        val observedMethods = CopyOnWriteArrayList<String>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": true,
                          "replay_epoch": "ep-legacy"
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                observedMethods.add(method)
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"Method not found: client.hello"}}""",
                    )
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":["clarify","approval"]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-fallback","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-fallback"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_fb_1","ttl_seconds":30}""")
                "/api/ws" -> {
                    wsUpgrades.incrementAndGet()
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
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

            val connected = awaitItem() as ConnectionStatus.Connected
            assertFalse("Fallback connection must report usedClientHello = false", connected.usedClientHello)
            assertEquals("inst-fallback", connected.runtime?.instanceId)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals("Fallback must reuse the SAME WebSocket without redialing", 1, wsUpgrades.get())
        assertEquals(GatewayMethods.CLIENT_HELLO, observedMethods[0])
        assertEquals(GatewayMethods.CLIENT_CAPABILITIES, observedMethods[1])
        assertTrue(observedMethods.contains(GatewayMethods.RUNTIME_DESCRIBE))
        assertTrue(observedMethods.contains(GatewayMethods.PROFILES_LIST))

        engine.disconnect()
    }

    @Test
    fun incomingServerRequest_immediatelyReceives32601MethodNotFoundErrorResponse() = runTest {
        val machine = seedMachine()
        val serverReplies = Channel<JsonObject>(Channel.UNLIMITED)
        val activeServerSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                activeServerSockets.add(webSocket)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": false
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                if (frame["method"] == null && frame["error"] != null) {
                    serverReplies.trySend(frame)
                    return
                }
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":["window.read"]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-srq","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-srq"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_srq_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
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

        // Server pushes an unhandled Wave 1 server->client request (plus duplicate ID -> answered once)
        activeServerSockets.single().send(
            """{"jsonrpc":"2.0","id":"srq-9","method":"window.read","params":{}}""",
        )
        activeServerSockets.single().send(
            """{"jsonrpc":"2.0","id":"srq-9","method":"window.read","params":{}}""",
        )

        val errorReply = serverReplies.receiveRealTime()
        assertEquals("2.0", errorReply["jsonrpc"]?.jsonPrimitive?.content)
        assertEquals("srq-9", errorReply["id"]?.jsonPrimitive?.content)
        val errObj = errorReply["error"]!!.jsonObject
        assertEquals(JsonRpcErrorCodes.METHOD_NOT_FOUND, errObj["code"]?.jsonPrimitive?.intOrNull)

        // Verify bounded FIFO ring (> 256 distinct server requests complete cleanly)
        for (i in 1..260) {
            activeServerSockets.single().send(
                """{"jsonrpc":"2.0","id":"srq-bulk-$i","method":"window.read","params":{}}""",
            )
            val reply = serverReplies.receiveRealTime()
            assertEquals("srq-bulk-$i", reply["id"]?.jsonPrimitive?.content)
        }

        engine.disconnect()
    }

    @Test
    fun periodicPingFiresAt25sVirtualTime_andDisconnectReconnectsWithFreshTicketAndCappedBackoff() = runTest {
        // Verify pure capped exponential backoff & jitter math (500ms -> 30s + 20% jitter)
        assertEquals(500L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 0, jitterFraction = 0.0))
        assertEquals(1_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 1, jitterFraction = 0.0))
        assertEquals(2_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 2, jitterFraction = 0.0))
        assertEquals(16_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 5, jitterFraction = 0.0))
        assertEquals(30_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 6, jitterFraction = 0.0))
        assertEquals(30_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 20, jitterFraction = 0.0))
        assertEquals(600L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 0, jitterFraction = 0.20))
        assertEquals(400L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 0, jitterFraction = -0.20))

        val machine = seedMachine()
        val mintedTicketSeq = AtomicInteger(0)
        val upgradedProtocols = CopyOnWriteArrayList<String>()
        val pingFrames = Channel<JsonObject>(Channel.UNLIMITED)
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                serverSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ping","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-ping"}}""",
                    )
                    GatewayMethods.PING -> {
                        pingFrames.trySend(frame)
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"pong":true}}""")
                    }
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> {
                    val seq = mintedTicketSeq.incrementAndGet()
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_seq_$seq","ttl_seconds":30}""")
                }
                "/api/ws" -> {
                    upgradedProtocols.add(request.getHeader("Sec-WebSocket-Protocol").orEmpty())
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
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
            pingIntervalMs = 25_000L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)

            // Advance virtual clock by 25s -> periodic ping must fire immediately without wall-clock sleep
            advanceTimeBy(25_000L)
            runCurrent()
            val ping = pingFrames.receiveRealTime()
            assertEquals(GatewayMethods.PING, ping["method"]?.jsonPrimitive?.content)

            // Drop socket from server -> engine transitions to Reconnecting(500ms) -> reconnects withwst_seq_2
            serverSockets.first().close(1011, "server restarting")

            val reconnecting = awaitItem()
            assertTrue("Expected Reconnecting, got $reconnecting", reconnecting is ConnectionStatus.Reconnecting)
            assertEquals(500L, (reconnecting as ConnectionStatus.Reconnecting).nextDelayMs)

            advanceTimeBy(500L)
            runCurrent()

            val reconnected = awaitItem()
            assertTrue("Expected Connected after backoff, got $reconnected", reconnected is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(2, mintedTicketSeq.get())
        assertEquals(
            listOf(
                "hermes-gateway-v1, hermes-gateway-ticket.wst_seq_1",
                "hermes-gateway-v1, hermes-gateway-ticket.wst_seq_2",
            ),
            upgradedProtocols.toList(),
        )

        engine.disconnect()
    }

    @Test
    fun wsClose4401_triggersSingleflightRefreshBeforeRedial_andFencesReauthRequiredWhenExpired() = runTest {
        val machine = seedMachine(accessToken = "at_gen_1", refreshToken = "rt_gen_1")
        val refreshAttempts = AtomicInteger(0)
        val ticketAuthHeaders = CopyOnWriteArrayList<String>()
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                val socketIndex = serverSockets.size
                serverSockets.add(webSocket)
                if (socketIndex == 0) {
                    // First socket immediately closes with 4401 to exercise WS auth-rejection refresh
                    webSocket.close(4401, "auth: ticket_invalid")
                } else {
                    webSocket.send(
                        """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                    )
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-4401","profile_id":"default","authority_epoch":2,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-4401"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> {
                    val auth = request.getHeader("Authorization").orEmpty()
                    ticketAuthHeaders.add(auth)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_${ticketAuthHeaders.size}","ttl_seconds":30}""")
                }
                "/auth/native/refresh" -> {
                    val attempt = refreshAttempts.incrementAndGet()
                    if (attempt == 1) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_gen_2",
                                  "refresh_token": "rt_gen_2",
                                  "token_type": "Bearer",
                                  "expires_at": 1797350000.0,
                                  "provider": "nous",
                                  "user_id": "jason"
                                }
                                """.trimIndent(),
                            )
                    } else {
                        MockResponse()
                            .setResponseCode(401)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"error":"session_expired","detail":"Refresh token revoked"}""")
                    }
                }
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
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

            // First socket closed 4401 -> refresh #1 rotated at_gen_1 -> at_gen_2 -> redialed & connected!
            val connected = awaitItem()
            assertTrue("Expected Connected after 4401 refresh recovery, got $connected", connected is ConnectionStatus.Connected)
            assertEquals(1, refreshAttempts.get())
            assertEquals(listOf("Bearer at_gen_1", "Bearer at_gen_2"), ticketAuthHeaders.toList())

            // Now server closes second active socket with 4401 and refresh #2 returns 401 session_expired
            serverSockets[1].close(4401, "auth: session_revoked")

            val reauth = awaitItem()
            assertTrue("Expected ReauthRequired on terminal 4401 expiry, got $reauth", reauth is ConnectionStatus.ReauthRequired)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(2, refreshAttempts.get())
        assertNull("Auth tokens must be cleared on terminal ReauthRequired", credentialVault.getCredentials(machine.machineId))

        engine.disconnect()
    }

    @Test
    fun preFlightRejectionAndExternalRestSessionExpiry_fenceEngineCleanly() = runTest {
        // 1. Cleartext machine without opt-in must fail closed pre-flight with 0 network requests
        val disallowedCleartextMachine = MachineEntity(
            machineId = "machine-disallowed-http",
            displayName = "Unopted LAN Host",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = false,
            createdAtEpochMs = 500L,
        )
        machineDao.upsert(disallowedCleartextMachine)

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
            engine.connect(disallowedCleartextMachine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals("Pre-flight rejection must open zero HTTP or WS sockets", 0, server.requestCount)

        // 2. External REST 401 -> session_expired transitions live Connected engine to ReauthRequired
        val validMachine = seedMachine(machineId = "machine-live-expiry")
        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-live","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-live"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_live_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
                "/api/auth/me" -> MockResponse().setResponseCode(401)
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"session_expired","detail":"Session revoked on host"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(validMachine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)

            runCatching {
                restClient.fetchAuthMe(
                    machineId = validMachine.machineId,
                    baseUrl = baseUrl(),
                    allowPrivateCleartext = true,
                )
            }

            val reauth = awaitItem()
            assertTrue("Expected live engine to transition to ReauthRequired, got $reauth", reauth is ConnectionStatus.ReauthRequired)
            cancelAndIgnoreRemainingEvents()
        }

        engine.disconnect()
    }

    @Test
    fun missingGatewayReady_timesOutInAwaitOnIoTransitionsToReconnectingAndRedialsWithFreshTicket() = runTest {
        val machine = seedMachine()
        val mintedTickets = CopyOnWriteArrayList<String>()
        val upgradedProtocols = CopyOnWriteArrayList<String>()
        val wsUpgrades = AtomicInteger(0)

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                val attempt = wsUpgrades.incrementAndGet()
                if (attempt >= 2) {
                    webSocket.send(
                        """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                    )
                }
                // Attempt 1 intentionally omits gateway.ready to trigger rpcTimeoutMs inside awaitOnIo!
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ready-timeout","profile_id":"default","authority_epoch":3,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-ready-timeout"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> {
                    val ticket = "wst_ready_${mintedTickets.size + 1}"
                    mintedTickets.add(ticket)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"$ticket","ttl_seconds":30}""")
                }
                "/api/ws" -> {
                    upgradedProtocols.add(request.getHeader("Sec-WebSocket-Protocol").orEmpty())
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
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
            rpcTimeoutMs = 150L,
            initialBackoffMs = 100L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test(timeout = 2.seconds) {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)

            // TimeoutCancellationException in awaitOnIo MUST convert to IOException -> Reconnecting!
            val reconnecting = awaitItem()
            assertTrue("Expected Reconnecting after missing gateway.ready, got $reconnecting", reconnecting is ConnectionStatus.Reconnecting)
            assertEquals(1, (reconnecting as ConnectionStatus.Reconnecting).attempt)
            assertEquals("RPC timeout", reconnecting.lastError)

            advanceTimeBy(100L)
            runCurrent()

            val connected = awaitItem()
            assertTrue("Expected Connected on second upgrade, got $connected", connected is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(listOf("wst_ready_1", "wst_ready_2"), mintedTickets.toList())
        assertEquals(
            listOf(
                "hermes-gateway-v1, hermes-gateway-ticket.wst_ready_1",
                "hermes-gateway-v1, hermes-gateway-ticket.wst_ready_2",
            ),
            upgradedProtocols.toList(),
        )
        assertEquals(2, wsUpgrades.get())

        engine.disconnect()
    }

    @Test
    fun ignoredPingOnHalfOpenSocket_closesSocketAndRedialsWithFreshTicket_whilePing32601StaysConnected() = runTest {
        val machine = seedMachine()
        val mintedTickets = CopyOnWriteArrayList<String>()
        val upgradedProtocols = CopyOnWriteArrayList<String>()
        val firstSocketClosedByClient = Channel<Int>(Channel.BUFFERED)
        val secondSocketPings = Channel<JsonObject>(Channel.UNLIMITED)
        val socketSeq = AtomicInteger(0)

        val serverSocketListener = object : ServerWsListener() {
            private val mySocketNumber = AtomicInteger(0)

            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                mySocketNumber.set(socketSeq.incrementAndGet())
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ping-timeout","profile_id":"default","authority_epoch":4,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-ping-timeout"}}""",
                    )
                    GatewayMethods.PING -> {
                        if (widgetSocketIndex(webSocket) == 1) {
                            // Half-open socket #1: deliberately ignore ping so awaitOnIo times out!
                        } else {
                            // Socket #2: gateway returns -32601 Method not found -> must be treated as alive!
                            secondSocketPings.trySend(frame)
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"Method not found: ping"}}""",
                            )
                        }
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (widgetSocketIndex(webSocket) == 1) {
                    firstSocketClosedByClient.trySend(code)
                }
                super.onClosing(webSocket, code, reason)
            }

            private fun widgetSocketIndex(webSocket: WebSocket): Int =
                trackedServerSockets.indexOf(webSocket) + 1
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> {
                    val ticket = "wst_ping_${mintedTickets.size + 1}"
                    mintedTickets.add(ticket)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"$ticket","ttl_seconds":30}""")
                }
                "/api/ws" -> {
                    upgradedProtocols.add(request.getHeader("Sec-WebSocket-Protocol").orEmpty())
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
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
            pingIntervalMs = 200L,
            rpcTimeoutMs = 150L,
            initialBackoffMs = 100L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test(timeout = 2.seconds) {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)

            // Trigger ping #1 on half-open socket #1 -> server ignores -> client closes & transitions to Reconnecting
            advanceTimeBy(200L)
            runCurrent()

            val closeCode = firstSocketClosedByClient.receiveRealTime(2_000L)
            assertEquals(4000, closeCode)

            val reconnecting = awaitItem()
            assertTrue("Expected Reconnecting after ignored ping, got $reconnecting", reconnecting is ConnectionStatus.Reconnecting)

            advanceTimeBy(100L)
            runCurrent()

            val reconnected = awaitItem()
            assertTrue("Expected Connected after redial with fresh ticket, got $reconnected", reconnected is ConnectionStatus.Connected)

            // Trigger ping on socket #2 where server answers -32601 -> socket MUST stay Connected!
            advanceTimeBy(200L)
            runCurrent()
            val pingOnSecond = secondSocketPings.receiveRealTime(2_000L)
            assertEquals(GatewayMethods.PING, pingOnSecond["method"]?.jsonPrimitive?.content)
            expectNoEvents()
            assertTrue(engine.connectionState.value is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(listOf("wst_ping_1", "wst_ping_2"), mintedTickets.toList())
        assertEquals(
            listOf(
                "hermes-gateway-v1, hermes-gateway-ticket.wst_ping_1",
                "hermes-gateway-v1, hermes-gateway-ticket.wst_ping_2",
            ),
            upgradedProtocols.toList(),
        )

        engine.disconnect()
    }

    @Test
    fun profilesHydrationGuard_fallsBackToRestOn32601AndPreservesCachedProfilesOnEmptyRoster() = runTest {
        val machine = seedMachine()
        agentProfileDao.syncDescriptorsForMachine(
            machineId = machine.machineId,
            descriptors = listOf(
                ProfileDescriptor(
                    name = "coder",
                    displayName = "Cached Coder",
                    model = "cached-model",
                    provider = "google",
                ),
            ),
            updatedAtEpochMs = 1_000L,
        )
        agentProfileDao.updateAppearance(
            machineId = machine.machineId,
            profileName = "coder",
            seedColorArgb = AgentIdentityDefaults.PLUM_EDITORIAL_ARGB,
            shapeId = "GEM",
            updatedAtEpochMs = 2_000L,
        )

        val returnEmptyRoster = AtomicBoolean(false)
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                serverSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-guard","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> {
                        if (returnEmptyRoster.get()) {
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"profiles":[]}}""")
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"Method not found"}}""",
                            )
                        }
                    }
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_guard","ttl_seconds":30}""")
                "/api/profiles" -> {
                    val body = if (returnEmptyRoster.get()) {
                        """{"profiles":[]}"""
                    } else {
                        """{"profiles":[{"name":"default","display_name":"Hermes","is_default":true},{"name":"coder","display_name":"Coder via REST","model":"gemini-4-carbon","provider":"google"}]}"""
                    }
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(body)
                }
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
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

            // 1. REST fallback hydrated roster while preserving custom appearance
            val afterRestFallback = agentProfileDao.getProfilesForMachine(machine.machineId).associateBy { it.profileName }
            assertEquals(setOf("default", "coder"), afterRestFallback.keys)
            assertEquals("Coder via REST", afterRestFallback.getValue("coder").displayName)
            assertEquals(AgentIdentityDefaults.PLUM_EDITORIAL_ARGB, afterRestFallback.getValue("coder").seedColorArgb)
            assertEquals("GEM", afterRestFallback.getValue("coder").shapeId)

            // 2. Reconnect when both RPC and REST return empty profiles -> cached profiles MUST remain intact!
            returnEmptyRoster.set(true)
            serverSockets.first().close(1012, "restart")
            assertTrue(awaitItem() is ConnectionStatus.Reconnecting)
            advanceTimeBy(100L)
            runCurrent()
            assertTrue(awaitItem() is ConnectionStatus.Connected)

            val afterEmptySync = agentProfileDao.getProfilesForMachine(machine.machineId).associateBy { it.profileName }
            assertEquals(setOf("default", "coder"), afterEmptySync.keys)
            assertEquals(AgentIdentityDefaults.PLUM_EDITORIAL_ARGB, afterEmptySync.getValue("coder").seedColorArgb)
            assertEquals("GEM", afterEmptySync.getValue("coder").shapeId)
            cancelAndIgnoreRemainingEvents()
        }

        engine.disconnect()
    }

    @Test
    fun reconnectLoop_retriesTransientDnsFailuresInPreFlightAndMintTicketAndStopsOnPublicCleartext() = runTest {
        val dnsLookups = AtomicInteger(0)
        val returnPublicIp = AtomicBoolean(false)
        val flakyValidator = EndpointSecurityValidator(
            dnsResolver = DnsResolver {
                val count = dnsLookups.incrementAndGet()
                if (returnPublicIp.get()) {
                    listOf(InetAddress.getByName("93.184.216.34"))
                } else if (count == 1 || count == 3) {
                    // Attempt 1 fails pre-flight validation; attempt 2 passes pre-flight (#2)
                    // and fails mintWsTicket's validatePreFlight (#3) before recovering (#4+).
                    throw UnknownHostException("temporary dns outage #$count")
                } else {
                    listOf(InetAddress.getByName("127.0.0.1"))
                }
            },
        )
        val flakyHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(flakyValidator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val flakyRefresh = TokenRefreshCoordinator(
            okHttpClient = flakyHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = flakyValidator,
        )
        val flakyRest = HermesGatewayRestClient(
            okHttpClient = flakyHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = flakyValidator,
            tokenRefreshCoordinator = flakyRefresh,
        )

        val entity = MachineEntity(
            machineId = "machine-dns",
            displayName = "DNS Test",
            baseUrl = "http://gateway.lan:${server.port}",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        machineDao.upsert(entity)
        credentialVault.saveNativeTokens(
            machineId = entity.machineId,
            accessToken = "at_dns",
            refreshToken = "rt_dns",
        )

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
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-dns","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_dns","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = flakyHttpClient,
            restClient = flakyRest,
            tokenRefreshCoordinator = flakyRefresh,
            endpointSecurityValidator = flakyValidator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            initialBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(entity.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)

            // Retry #1: pre-flight DNS failure
            val retry1 = awaitItem()
            assertTrue("Expected Reconnecting on pre-flight DNS failure, got $retry1", retry1 is ConnectionStatus.Reconnecting)
            advanceTimeBy(50L)
            runCurrent()

            // Retry #2: mintWsTicket validatePreFlight DNS failure
            val retry2 = awaitItem()
            assertTrue("Expected Reconnecting on ticket DNS failure, got $retry2", retry2 is ConnectionStatus.Reconnecting)
            advanceTimeBy(100L)
            runCurrent()

            // Lookup #4+ succeeds -> Connected
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            assertTrue(dnsLookups.get() >= 4)

            // Non-transient policy rejection (PUBLIC_CLEARTEXT_FORBIDDEN) must stop in Disconnected
            returnPublicIp.set(true)
            trackedServerSockets.first().close(1012, "restart")
            assertTrue(awaitItem() is ConnectionStatus.Reconnecting)
            advanceTimeBy(50L)
            runCurrent()
            assertEquals(ConnectionStatus.Disconnected, awaitItem())

            cancelAndIgnoreRemainingEvents()
        }

        engine.disconnect()
        flakyHttpClient.connectionPool.evictAll()
    }

    @Test
    fun rootExceptionHandler_transitionsToReconnectingAndSchedulesActualReconnect() = runTest {
        val machine = seedMachine(accessToken = "at_recover")
        val daoCalls = AtomicInteger(0)
        val flakyMachineDao = object : MachineDao by machineDao {
            override suspend fun getMachineById(machineId: String): MachineEntity? {
                if (daoCalls.incrementAndGet() == 1) {
                    throw IllegalStateException("Transient storage error")
                }
                return machineDao.getMachineById(machineId)
            }
        }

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
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-rec","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_rec","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val supervisorEngineScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = flakyMachineDao,
            agentProfileDao = agentProfileDao,
            scope = supervisorEngineScope,
            initialBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )

        try {
            engine.connectionState.test {
                assertEquals(ConnectionStatus.Disconnected, awaitItem())
                engine.connect(machine.machineId)
                assertTrue(awaitItem() is ConnectionStatus.Connecting)

                val reconnecting = awaitItem()
                assertTrue("Expected Reconnecting after uncaught error, got $reconnecting", reconnecting is ConnectionStatus.Reconnecting)

                advanceTimeBy(50L)
                runCurrent()

                var recovered = awaitItem()
                if (recovered is ConnectionStatus.Connecting) {
                    recovered = awaitItem()
                }
                assertTrue("Expected Connected after recovery, got $recovered", recovered is ConnectionStatus.Connected)
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            engine.disconnect()
            supervisorEngineScope.cancel()
        }
    }

    @Test
    fun tokenRefreshCoordinator_boundsOversizedResponseBody() = runTest {
        val machine = seedMachine(accessToken = "at_old", refreshToken = "rt_old")
        val oversizedBody = """{"access_token":"${"x".repeat(128 * 1024)}","refresh_token":"rt_new"}"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(oversizedBody)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val outcome = refreshCoordinator.refresh(
            machineId = machine.machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            failedAccessToken = "at_old",
        )
        assertTrue("Expected TransientFailure on truncated oversized payload, got $outcome", outcome is AuthRefreshOutcome.TransientFailure)
        val transient = outcome as AuthRefreshOutcome.TransientFailure
        assertTrue(transient.error is GatewayNetworkError.MalformedResponse)
    }

    @Test
    fun sessionExpiredDuringHandshake_keepsReauthRequiredWithoutOverwritingConnected() = runTest {
        val machine = seedMachine(accessToken = "at_expiring", refreshToken = "rt_expiring")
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
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-exp","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    // Empty profiles triggers fallback REST GET /api/profiles
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[]}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_exp","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                "/api/profiles", "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"invalid_grant","detail":"Session revoked"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
        )
        try {
            engine.connect(machine.machineId)
            val deadline = System.currentTimeMillis() + 5_000L
            while (engine.connectionState.value !is ConnectionStatus.ReauthRequired && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertTrue(
                "Expected ReauthRequired when fallback /api/profiles expires session, got ${engine.connectionState.value}",
                engine.connectionState.value is ConnectionStatus.ReauthRequired,
            )
            // Ensure no delayed reconnect/handshake write overwrites ReauthRequired
            Thread.sleep(150)
            assertTrue(engine.connectionState.value is ConnectionStatus.ReauthRequired)
        } finally {
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun clientHello_serializesLiveEventsAndServerRequestsAfterReplayHydration() = runTest {
        val machine = seedMachine()
        val observedEvents = CopyOnWriteArrayList<Long>()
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
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> {
                        webSocket.send(
                            """
                            {
                              "jsonrpc": "2.0",
                              "id": "$id",
                              "result": {
                                "open_requests": [
                                  {"id": "srq-replayed", "method": "approval", "params": {"session_id": "s-ord", "request_id": "srq-replayed", "command": "ls"}}
                                ],
                                "per_session_replay": [
                                  {
                                    "session_id": "s-ord",
                                    "replay_epoch": "ep-ord",
                                    "last_sequence": 1,
                                    "latest_seq": 1,
                                    "events": [
                                      {"seq": 1, "type": "message.delta", "session_id": "s-ord", "payload": {"turn_id": "t1", "segment": 0, "offset": 0, "text": "hello "}}
                                    ]
                                  }
                                ]
                              }
                            }
                            """.trimIndent(),
                        )
                        // Immediately follow with live seq=2 and live server request in the same reader burst
                        webSocket.send(
                            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-ord","seq":2,"replay_epoch":"ep-ord","payload":{"turn_id":"t1","segment":0,"offset":6,"text":"world"}}}""",
                        )
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"srq-live","method":"approval","params":{"session_id":"s-ord","request_id":"srq-live","command":"pwd"}}""",
                        )
                    }
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ord","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_ord","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
        )
        engine.updateSessionCursor(machine.machineId, "s-ord", seq = 0L, epoch = "ep-ord")
        val collectorJob = engineScope.launch {
            engine.events.collect { env ->
                env.seq?.let { observedEvents += it }
            }
        }
        try {
            engine.connect(machine.machineId)
            val deadline = System.currentTimeMillis() + 5_000L
            while ((observedEvents.size < 2 || engine.pendingServerRequests.value.size < 2) &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(20)
            }
            assertEquals(listOf(1L, 2L), observedEvents.toList())
            val pendingIds = engine.pendingServerRequests.value.map { it.id }.toSet()
            assertTrue(pendingIds.contains("srq-replayed"))
            assertTrue(pendingIds.contains("srq-live"))
        } finally {
            collectorJob.cancel()
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun disconnectDuringConnecting_fencesInFlightTicketFromClobberingDisconnected() = runTest {
        val machine = seedMachine()
        val ticketGate = java.util.concurrent.CountDownLatch(1)
        val ticketStarted = java.util.concurrent.CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                "/api/auth/ws-ticket" -> {
                    ticketStarted.countDown()
                    ticketGate.await(5, java.util.concurrent.TimeUnit.SECONDS)
                    MockResponse()
                        .setResponseCode(401)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"detail":"stale"}""")
                }
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"invalid_grant"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
        )
        try {
            engine.connect(machine.machineId)
            assertTrue(ticketStarted.await(5, java.util.concurrent.TimeUnit.SECONDS))
            engine.disconnect()
            ticketGate.countDown()
            Thread.sleep(150)
            assertEquals(ConnectionStatus.Disconnected, engine.connectionState.value)
        } finally {
            ticketGate.countDown()
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun ws4401_passesFailedAccessTokenToSingleflightRefresh_avoidingDuplicateRefresh() = runTest {
        val machine = seedMachine(accessToken = "at_initial", refreshToken = "rt_initial")
        val refreshCalls = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when (path) {
                    "/auth/native/refresh" -> {
                        refreshCalls.incrementAndGet()
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """{"access_token":"at_rotated_ws","refresh_token":"rt_rotated_ws","expires_in":3600}""",
                            )
                    }
                    "/api/auth/ws-ticket" -> {
                        val ticket = if (request.getHeader("Authorization") == "Bearer at_rotated_ws") {
                            "wst_fresh"
                        } else {
                            "wst_stale"
                        }
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"ticket":"$ticket","ttl_seconds":30}""")
                    }
                    "/api/ws" -> {
                        val proto = request.getHeader("Sec-WebSocket-Protocol").orEmpty()
                        val isFresh = proto.contains("wst_fresh")
                        MockResponse()
                            .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                            .withWebSocketUpgrade(
                                object : ServerWsListener() {
                                    override fun onOpen(webSocket: WebSocket, response: Response) {
                                        super.onOpen(webSocket, response)
                                        if (!isFresh) {
                                            webSocket.close(4401, "token expired")
                                        } else {
                                            webSocket.send(
                                                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                                            )
                                        }
                                    }

                                    override fun onMessage(webSocket: WebSocket, text: String) {
                                        val frame = parseJson(text)
                                        val id = frame["id"]?.jsonPrimitive?.content ?: return
                                        when (frame["method"]?.jsonPrimitive?.content) {
                                            GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                                                """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                                            )
                                            GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                                                """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"default","authority_epoch":1,"capabilities":[]}}""",
                                            )
                                            GatewayMethods.PROFILES_LIST -> webSocket.send(
                                                """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                                            )
                                        }
                                    }
                                },
                            )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
            initialBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )
        try {
            engine.connect(machine.machineId)
            val deadline = System.currentTimeMillis() + 5_000L
            while (engine.connectionState.value !is ConnectionStatus.Connected &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(20)
            }
            assertTrue(engine.connectionState.value is ConnectionStatus.Connected)
            assertEquals(1, refreshCalls.get())

            // Calling refresh again with the already-rotated "at_initial" reuses singleflight result
            val secondOutcome = refreshCoordinator.refresh(
                machineId = machine.machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
                failedAccessToken = "at_initial",
            )
            assertTrue(secondOutcome is AuthRefreshOutcome.Refreshed)
            assertEquals(1, refreshCalls.get())
        } finally {
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun epochChanged_replayResetsDeduplicatorBeforeEvents_soNewEpochCursorsSurvive() = runTest {
        val machine = seedMachine()
        val observedDeltas = CopyOnWriteArrayList<Pair<Long?, String>>()
        val deduplicator = StreamDeltaDeduplicator()

        val listener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> {
                        webSocket.send(
                            """
                            {
                              "jsonrpc":"2.0",
                              "id":"$id",
                              "result":{
                                "open_requests":[],
                                "per_session_replay":[
                                  {
                                    "session_id":"s-ep",
                                    "replay_epoch":"ep-2",
                                    "latest_seq":1,
                                    "events":[
                                      {
                                        "type":"message.delta",
                                        "session_id":"s-ep",
                                        "seq":1,
                                        "replay_epoch":"ep-2",
                                        "payload":{"turn_id":"t-1","segment":0,"offset":0,"text":"replay-new"}
                                      }
                                    ]
                                  }
                                ]
                              }
                            }
                            """.trimIndent(),
                        )
                        // Duplicate chunk (offset=0, len=10) in ep-2 MUST be deduplicated (cursor survived),
                        // while offset=10 in ep-2 must pass through.
                        webSocket.send(
                            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-ep","seq":1,"replay_epoch":"ep-2","payload":{"turn_id":"t-1","segment":0,"offset":0,"text":"replay-new"}}}""",
                        )
                        webSocket.send(
                            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"s-ep","seq":2,"replay_epoch":"ep-2","payload":{"turn_id":"t-1","segment":0,"offset":10,"text":"-live"}}}""",
                        )
                    }
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ep","profile_id":"default","authority_epoch":1,"capabilities":[]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_ep","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
            deltaDeduplicator = deduplicator,
        )
        // Pre-seed old epoch seq=5 AND higher offset (17 chars) on turn t-1 so replay (10 chars)
        // would be wrongly dropped if reset did not happen before replay.
        engine.updateSessionCursor(machine.machineId, "s-ep", seq = 5L, epoch = "ep-1")
        deduplicator.filterEvent(
            machine.machineId,
            "s-ep",
            app.pixelmark.hylo.core.protocol.GatewayEvent.MessageDelta(
                app.pixelmark.hylo.core.protocol.MessageDeltaPayload(
                    turnId = "t-1",
                    segment = 0,
                    offset = 0,
                    text = "stale-epoch-prior",
                ),
            ),
        )
        val collectJob = engineScope.launch {
            engine.events.collect { env ->
                val delta = env.event as? app.pixelmark.hylo.core.protocol.GatewayEvent.MessageDelta ?: return@collect
                observedDeltas += env.seq to delta.payload.text.orEmpty()
            }
        }
        try {
            engine.connect(machine.machineId)
            val deadline = System.currentTimeMillis() + 5_000L
            while (observedDeltas.size < 2 && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertEquals(listOf(1L to "replay-new", 2L to "-live"), observedDeltas.toList())
            assertEquals(15, deduplicator.getCursor(machine.machineId, "s-ep")?.end)
        } finally {
            collectJob.cancel()
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun perMachineWatermarks_capsEntriesAt200() = runTest {
        var nowMs = 1_000L
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
            clockEpochMs = {
                nowMs += 10L
                nowMs
            },
        )
        try {
            val totalInserted = GatewaySessionEngine.MAX_WATERMARKS_PER_MACHINE + 20
            for (i in 1..totalInserted) {
                engine.updateSessionCursor("m-cap", "s-$i", seq = i.toLong(), epoch = "ep-1")
            }
            val retainedCount = (1..totalInserted).count { i ->
                engine.getSessionWatermark("m-cap", "s-$i") != null
            }
            assertEquals(GatewaySessionEngine.MAX_WATERMARKS_PER_MACHINE, retainedCount)
            assertNull(engine.getSessionWatermark("m-cap", "s-1"))
            assertNotNull(engine.getSessionWatermark("m-cap", "s-$totalInserted"))
        } finally {
            engineScope.cancel()
        }
    }

    @Test
    fun concurrentRespondServerRequest_sendsOnlySingleWebSocketFrame() = runTest {
        val machine = seedMachine()
        val receivedResponses = CopyOnWriteArrayList<String>()

        val listener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content
                val method = frame["method"]?.jsonPrimitive?.content
                if (id != null && method != null) {
                    when (method) {
                        GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                        )
                        GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"default","authority_epoch":1,"capabilities":[]}}""",
                        )
                        GatewayMethods.PROFILES_LIST -> {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                            )
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"srq-once","method":"approval","params":{"session_id":"s-1","request_id":"srq-once","command":"ls","risk":"low"}}""",
                            )
                        }
                    }
                } else if (id == "srq-once") {
                    receivedResponses += text
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_conc","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = engineScope,
        )
        try {
            engine.connect(machine.machineId)
            val deadline = System.currentTimeMillis() + 5_000L
            while (
                (engine.connectionState.value !is ConnectionStatus.Connected ||
                    engine.pendingServerRequests.value.none { it.id == "srq-once" }) &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(20)
            }
            assertTrue(engine.connectionState.value is ConnectionStatus.Connected)

            val startGate = java.util.concurrent.CountDownLatch(1)
            val doneGate = java.util.concurrent.CountDownLatch(2)
            val results = CopyOnWriteArrayList<Boolean>()
            repeat(2) {
                Thread {
                    startGate.await(2, java.util.concurrent.TimeUnit.SECONDS)
                    results += engine.respondServerRequest(
                        id = "srq-once",
                        result = app.pixelmark.hylo.core.protocol.ApprovalResult(
                            choice = app.pixelmark.hylo.core.protocol.ApprovalChoice.ONCE,
                        ),
                        serializer = app.pixelmark.hylo.core.protocol.ApprovalResult.serializer(),
                    )
                    doneGate.countDown()
                }.start()
            }
            startGate.countDown()
            assertTrue(doneGate.await(3, java.util.concurrent.TimeUnit.SECONDS))
            Thread.sleep(100)

            assertEquals(listOf(true, true), results.toList())
            assertEquals(1, receivedResponses.size)
        } finally {
            engine.disconnect()
            engineScope.cancel()
        }
    }

    @Test
    fun unsupportedServerRequest_returns4404WhenDeclinesNotShownAnd32601Otherwise() = runTest {
        suspend fun runWithDeclinesNotShown(declinesNotShown: Boolean): Int {
            val machine = seedMachine()
            val errorCodes = CopyOnWriteArrayList<Int>()
            val listener = object : ServerWsListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    super.onOpen(webSocket, response)
                    webSocket.send(
                        """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                    )
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val frame = parseJson(text)
                    val id = frame["id"]?.jsonPrimitive?.content
                    val method = frame["method"]?.jsonPrimitive?.content
                    if (id != null && method != null) {
                        when (method) {
                            GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[],"declines_not_shown":$declinesNotShown}}""",
                            )
                            GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"default","authority_epoch":1,"capabilities":[]}}""",
                            )
                            GatewayMethods.PROFILES_LIST -> {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                                )
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"srq-unsup-$declinesNotShown","method":"desktop.magic_widget","params":{"session_id":"s-1"}}""",
                                )
                            }
                        }
                    } else if (id == "srq-unsup-$declinesNotShown") {
                        frame["error"]?.jsonObject?.get("code")?.jsonPrimitive?.content?.toIntOrNull()?.let {
                            errorCodes += it
                        }
                    }
                }
            }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_unsup","ttl_seconds":30}""")
                    "/api/ws" -> MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(listener)
                    else -> MockResponse().setResponseCode(404)
                }
            }

            val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val engine = GatewaySessionEngine(
                okHttpClient = okHttpClient,
                restClient = restClient,
                tokenRefreshCoordinator = refreshCoordinator,
                endpointSecurityValidator = validator,
                credentialVault = credentialVault,
                machineDao = machineDao,
                agentProfileDao = agentProfileDao,
                scope = engineScope,
            )
            return try {
                engine.connect(machine.machineId)
                val deadline = System.currentTimeMillis() + 5_000L
                while (errorCodes.isEmpty() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(20)
                }
                errorCodes.firstOrNull() ?: error("Timed out waiting for unsupported server request error response")
            } finally {
                engine.disconnect()
                engineScope.cancel()
            }
        }

        assertEquals(app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes.NOT_SHOWN, runWithDeclinesNotShown(true))
        assertEquals(app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes.METHOD_NOT_FOUND, runWithDeclinesNotShown(false))
    }
}
