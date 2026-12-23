package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalResumeParams
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.ConnectionAnswer
import app.pixelmark.hylo.core.protocol.ConnectionAnswerStatus
import app.pixelmark.hylo.core.protocol.ConnectionAnswerTarget
import app.pixelmark.hylo.core.protocol.ConnectionSettleReasons
import app.pixelmark.hylo.core.protocol.ConnectionTargetStates
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GatewayConnectionOperationsTest {

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var engine: GatewaySessionEngine
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val recordedRpcs = CopyOnWriteArrayList<JsonObject>()
    private val customRpcHandler = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
        engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 25L,
            maxBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )

        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                recordedRpcs.add(frame)
                if (customRpcHandler.get()?.invoke(webSocket, frame) == true) return
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-conn","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_conn","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-conn",
                displayName = "Conn Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            vault.saveSessionToken("m-conn", "tok_conn")
        }
    }

    @After
    fun tearDown() {
        engine.disconnect()
        trackedSockets.forEach { runCatching { it.close(1000, "tearDown") } }
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun connectAndAwait() {
        engine.connect("m-conn")
        awaitCondition("connected") {
            engine.connectionState.value is ConnectionStatus.Connected && trackedSockets.isNotEmpty()
        }
    }

    private fun awaitCondition(desc: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(10L)
        }
        assertTrue("Timed out waiting for: $desc", predicate())
    }

    @Test
    fun monotonicSeqGating_ignoresStaleUpdatesAndClearsOnSettlementWithoutResurrection() {
        connectAndAwait()
        val ws = trackedSockets.last()

        // Open operation at seq=2
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.request","session_id":"sess-1","payload":{"op_id":"op-1","seq":2,"deadline_at":1800000300.0,"timeout_seconds":120.0,"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"pending","launch":{"kind":"stdio","target":"podman run -i --rm sharp-search"}}]}}}""",
        )
        awaitCondition("op-1 tracked at seq=2") {
            engine.pendingConnectionOperations.value.singleOrNull()?.let {
                it.opId == "op-1" && it.seq == 2L && it.targets[0].state == ConnectionTargetStates.PENDING
            } == true
        }

        // Stale update (seq=1) and equal update (seq=2) must be ignored
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.update","session_id":"sess-1","payload":{"op_id":"op-1","seq":1,"deadline_at":1800000300.0,"settled":false,"owner":{"type":"session","session_id":"sess-1"},"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"failed"}]}}}""",
        )
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.update","session_id":"sess-1","payload":{"op_id":"op-1","seq":2,"deadline_at":1800000300.0,"settled":false,"owner":{"type":"session","session_id":"sess-1"},"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"expired"}]}}}""",
        )
        Thread.sleep(50L)
        assertEquals(ConnectionTargetStates.PENDING, engine.pendingConnectionOperations.value.single().targets[0].state)

        // Newer update (seq=3) transitions to initiated
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.update","session_id":"sess-1","payload":{"op_id":"op-1","seq":3,"deadline_at":1800000300.0,"settled":false,"owner":{"type":"session","session_id":"sess-1"},"target":"sharp-search","from":"pending","to":"initiated","targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"initiated"}]}}}""",
        )
        awaitCondition("op-1 advanced to seq=3 initiated") {
            engine.pendingConnectionOperations.value.singleOrNull()?.let {
                it.seq == 3L && it.targets[0].state == ConnectionTargetStates.INITIATED
            } == true
        }

        // Settlement update (seq=4) removes the operation
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.update","session_id":"sess-1","payload":{"op_id":"op-1","seq":4,"deadline_at":1800000300.0,"settled":true,"settled_at":1800000180.0,"settled_by":"all_resolved","owner":{"type":"session","session_id":"sess-1"},"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"connected","resolved":true}]}}}""",
        )
        awaitCondition("op-1 removed on settlement") {
            engine.pendingConnectionOperations.value.isEmpty()
        }

        // Replayed older connection.request (seq=2) must NOT resurrect settled op-1
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.request","session_id":"sess-1","payload":{"op_id":"op-1","seq":2,"deadline_at":1800000300.0,"timeout_seconds":120.0,"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"pending"}]}}}""",
        )
        Thread.sleep(50L)
        assertTrue(engine.pendingConnectionOperations.value.isEmpty())
    }

    @Test
    fun sessionResume_hydratesPendingConnectionAndRespondSendsExactWireShape() = runBlocking {
        connectAndAwait()
        var resumeReturnsPending = true
        customRpcHandler.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    val pendingJson = if (resumeReturnsPending) {
                        """, "pending_connection": {"op_id":"op-resume-9","seq":5,"deadline_at":1800000500.0,"timeout_seconds":120.0,"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"pending","launch":{"kind":"stdio","target":"podman run -i --rm sharp-search"}}]}"""
                    } else {
                        """, "pending_connection": null"""
                    }
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-rt-9","stored_session_id":"sess-stored-9","running":true,"info":{"profile_name":"coder"}$pendingJson}}""",
                    )
                    true
                }
                GatewayMethods.CONNECTION_RESPOND -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"ok","settled":true}}""")
                    true
                }
                GatewayMethods.CONNECTORS_OPERATION_WAKE -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"ok"}}""")
                    true
                }
                GatewayMethods.CONNECTORS_OPERATION_STATUS -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"op_id":"op-resume-9","seq":6,"deadline_at":1800000500.0,"settled":false,"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"initiated"}]}}""",
                    )
                    true
                }
                else -> false
            }
        }

        // Hydrate from session.resume
        engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = "m-conn",
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "sess-stored-9", profile = "coder", omitMessages = true),
        )
        val hydrated = engine.pendingConnectionOperations.value.single()
        assertEquals("op-resume-9", hydrated.opId)
        assertEquals("sess-rt-9", hydrated.sessionId)
        assertEquals("sess-stored-9", hydrated.storedSessionId)
        assertEquals("coder", hydrated.profileName)

        // Poll status + wake
        val wakeRes = engine.wakeConnectionOperation("m-conn", "sess-stored-9", "op-resume-9")
        assertEquals("ok", wakeRes.status)
        val statusRes = engine.getConnectionOperationStatus("m-conn", "sess-stored-9", "op-resume-9")
        assertEquals(6L, statusRes.seq)
        assertEquals(ConnectionTargetStates.INITIATED, engine.pendingConnectionOperations.value.single().targets[0].state)

        // Respond with approval + env
        val respondRes = engine.respondConnectionOperation(
            machineId = "m-conn",
            sessionId = "sess-stored-9",
            opId = "op-resume-9",
            answer = ConnectionAnswer(
                targets = listOf(
                    ConnectionAnswerTarget(
                        name = "sharp-search",
                        status = ConnectionAnswerStatus.APPROVED,
                        env = mapOf("API_KEY" to "secret-xyz"),
                    ),
                ),
                settledBy = ConnectionSettleReasons.CONTINUE,
            ),
        )
        assertTrue(respondRes.settled)
        assertTrue(engine.pendingConnectionOperations.value.isEmpty())

        // Verify exact wire contract on connection.respond
        val respondFrame = recordedRpcs.last { it["method"]?.jsonPrimitive?.content == GatewayMethods.CONNECTION_RESPOND }
        val params = respondFrame["params"]!!.jsonObject
        assertEquals("session", params["owner"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("sess-rt-9", params["owner"]!!.jsonObject["session_id"]!!.jsonPrimitive.content)
        assertEquals("op-resume-9", params["op_id"]!!.jsonPrimitive.content)
        assertEquals("coder", params["profile"]!!.jsonPrimitive.content)
        val resultObj = params["result"]!!.jsonObject
        assertEquals("continue", resultObj["settled_by"]!!.jsonPrimitive.content)
        val target0 = resultObj["targets"]!!.jsonArray[0].jsonObject
        assertEquals("sharp-search", target0["name"]!!.jsonPrimitive.content)
        assertEquals("approved", target0["status"]!!.jsonPrimitive.content)
        assertEquals("secret-xyz", target0["env"]!!.jsonObject["API_KEY"]!!.jsonPrimitive.content)

        // Re-hydrate another op and verify session.resume with pending_connection=null prunes it
        resumeReturnsPending = false
        trackedSockets.last().send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.request","session_id":"sess-rt-9","payload":{"op_id":"op-stale-10","seq":1,"deadline_at":1800000500.0,"timeout_seconds":120.0,"targets":[{"name":"foo","kind":"mcp","action":"install","state":"pending"}]}}}""",
        )
        awaitCondition("op-stale-10 tracked") {
            engine.pendingConnectionOperations.value.any { it.opId == "op-stale-10" }
        }
        engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = "m-conn",
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "sess-stored-9", profile = "coder", omitMessages = true),
        )
        assertFalse(engine.pendingConnectionOperations.value.any { it.opId == "op-stale-10" })
    }
}
