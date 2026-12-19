package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * `W2-D4`: when a slow collector has filled the event buffer, an event must not vanish silently
 * after its watermark was already advanced. The engine asks for a transcript reload instead.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GatewaySessionEngineEventOverflowTest {

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var agentProfileDao: AgentProfileDao
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var engine: GatewaySessionEngine

    private val trackedServerSockets = CopyOnWriteArrayList<WebSocket>()

    private val wsListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedServerSockets.add(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val id = Regex("\"id\":\"([^\"]+)\"").find(text)?.groupValues?.get(1) ?: return
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{}}""")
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
        okHttpClient = OkHttpClient.Builder().build()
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
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_ovf","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    /** A one-slot buffer makes the overflow reachable with two events once a collector stalls. */
    private fun buildEngine(scope: kotlinx.coroutines.CoroutineScope): GatewaySessionEngine =
        GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = scope,
            eventBufferCapacity = 1,
        )

    @After
    fun tearDown() {
        for (ws in trackedServerSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        okHttpClient.connectionPool.evictAll()
        db.close()
        server.shutdown()
    }

    @Test
    fun eventBufferOverflow_requestsTranscriptReloadInsteadOfDroppingTheEvent() = runTest {
        machineDao.upsert(
            MachineEntity(
                machineId = "machine-ovf",
                displayName = "Aurora Studio",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "coder",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        credentialVault.saveNativeTokens(
            machineId = "machine-ovf",
            accessToken = "at_ovf",
            refreshToken = "rt_ovf",
            provider = "nous",
            userId = "jason",
        )

        engine = buildEngine(backgroundScope)

        val reloads = Channel<SessionReloadSignal>(Channel.UNLIMITED)
        backgroundScope.launch { engine.snapshotReloadRequired.collect { reloads.send(it) } }

        engine.connect("machine-ovf")
        withContext(Dispatchers.Default) {
            withTimeout(5_000L) { while (trackedServerSockets.isEmpty()) delay(10L) }
        }

        // A collector that takes one event and then stops demanding: the buffer fills behind it.
        backgroundScope.launch(Dispatchers.Default) { engine.events.collect { delay(60_000L) } }
        withContext(Dispatchers.Default) { delay(50L) }

        val serverSocket = trackedServerSockets.last()
        repeat(4) { seq ->
            serverSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"sess-ovf","seq":$seq,"payload":{"turn_id":"t1","text":"chunk$seq"}}}""",
            )
        }

        val signal = withContext(Dispatchers.Default) { withTimeout(5_000L) { reloads.receive() } }
        assertEquals("machine-ovf", signal.machineId)
        assertEquals("sess-ovf", signal.sessionId)
        assertEquals(GatewaySessionEngine.RELOAD_REASON_EVENT_BUFFER_OVERFLOW, signal.reason)
        engine.disconnect()
    }

    @Test
    fun deltaBurstOverflow_neverDropsControlOrEphemeralEventsAcross6Collectors_andCoalescesReloads() = runTest {
        machineDao.upsert(
            MachineEntity(
                machineId = "machine-ovf-2",
                displayName = "Aurora Studio",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "coder",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        credentialVault.saveNativeTokens(
            machineId = "machine-ovf-2",
            accessToken = "at_ovf2",
            refreshToken = "rt_ovf2",
            provider = "nous",
            userId = "jason",
        )

        engine = buildEngine(backgroundScope)

        val reloads = CopyOnWriteArrayList<SessionReloadSignal>()
        backgroundScope.launch(Dispatchers.Default) {
            engine.snapshotReloadRequired.collect {
                reloads.add(it)
                delay(150L)
            }
        }

        // 1 stalled collector (like a slow UI subscriber) + 5 fast collectors (6 collectors total)
        backgroundScope.launch(Dispatchers.Default) { engine.events.collect { delay(60_000L) } }
        val fastCollectorEvents = List(5) { Channel<GatewayEvent>(Channel.UNLIMITED) }
        fastCollectorEvents.forEach { ch ->
            backgroundScope.launch(Dispatchers.Default) {
                engine.events.collect { env ->
                    if (!GatewaySessionEngine.isHighRateDeltaEvent(env.event)) {
                        ch.send(env.event)
                    }
                }
            }
        }
        withContext(Dispatchers.Default) { delay(50L) }

        engine.connect("machine-ovf-2")
        withContext(Dispatchers.Default) {
            withTimeout(5_000L) { while (trackedServerSockets.isEmpty()) delay(10L) }
        }
        val serverSocket = trackedServerSockets.last()

        // Burst 50 message.delta frames to overflow the 1-slot delta buffer
        repeat(50) { seq ->
            serverSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"sess-burst","seq":${seq + 1},"payload":{"turn_id":"t1","text":"chunk$seq"}}}""",
            )
        }

        // Follow with critical control & ephemeral events
        serverSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-burst","seq":51,"payload":{"text":"done","status":"complete"}}}""")
        serverSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"session.title","session_id":"sess-burst","seq":52,"payload":{"session_id":"sess-burst","title":"Final Title"}}}""")
        serverSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"btw.complete","session_id":"sess-burst","seq":53,"payload":{"task_id":"b1","text":"aside"}}}""")
        serverSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"error","session_id":"sess-burst","seq":54,"payload":{"message":"quota notice"}}}""")
        serverSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"notice","session_id":"sess-burst","seq":55,"payload":{"message":"heads up"}}}""")
        serverSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"terminal.close","session_id":"sess-burst","seq":56,"payload":{"process_id":"p1"}}}""")

        withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                for (ch in fastCollectorEvents) {
                    val received = mutableListOf<String>()
                    repeat(6) {
                        received += ch.receive().eventName
                    }
                    assertEquals(
                        listOf(
                            GatewayEvent.EVENT_MESSAGE_COMPLETE,
                            GatewayEvent.EVENT_SESSION_TITLE,
                            GatewayEvent.EVENT_BTW_COMPLETE,
                            GatewayEvent.EVENT_ERROR,
                            GatewayEvent.EVENT_NOTICE,
                            GatewayEvent.EVENT_TERMINAL_CLOSE,
                        ),
                        received,
                    )
                }
            }
            // Wait briefly for any extra reload signals to flush and verify coalescing
            delay(100L)
        }

        val burstReloads = reloads.filter { it.sessionId == "sess-burst" }
        assertEquals(
            "Expected coalesced reload signal instead of unbounded duplicates, got $burstReloads",
            1,
            burstReloads.size,
        )
        engine.disconnect()
    }
}
