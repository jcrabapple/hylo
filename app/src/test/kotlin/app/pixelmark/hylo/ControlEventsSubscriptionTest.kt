package app.pixelmark.hylo

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayEventEnvelope
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.LiveTurnStage
import app.pixelmark.hylo.ui.agents.AgentsStudioTab
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.chat.ChatsHubViewModel
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ControlEventsSubscriptionTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private lateinit var testMainScope: CoroutineScope

    private val activeSockets = CopyOnWriteArrayList<WebSocket>()
    private val cronFetchCalls = AtomicInteger(0)
    private val groupsListCalls = AtomicInteger(0)

    private val wsListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            activeSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-ctrl","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text) as? JsonObject ?: return
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            val result = when (method) {
                GatewayMethods.CLIENT_HELLO ->
                    """{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}"""

                GatewayMethods.CLIENT_CAPABILITIES ->
                    """{"server_requests":[]}"""

                GatewayMethods.RUNTIME_DESCRIBE ->
                    """{"instance_id":"inst-ctrl","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"]}"""

                GatewayMethods.PROFILES_LIST ->
                    """{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gpt-5","provider":"openai"}]}"""

                GatewayMethods.GROUPS_LIST -> {
                    groupsListCalls.incrementAndGet()
                    """{"rooms":[]}"""
                }

                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$result}""")
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        testMainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val validator = EndpointSecurityValidator()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            eventBufferCapacity = 1,
            jitterFactorProvider = { 0.0 },
        )

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"wst_ctrl_1","ttl_seconds":30}""")
                    path == "/api/ws" -> MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(wsListener)

                    path.startsWith("/api/cron/jobs") -> {
                        cronFetchCalls.incrementAndGet()
                        jsonResponse("""[]""")
                    }

                    path.startsWith("/api/cron/delivery-targets") -> jsonResponse("""{"targets":[]}""")
                    path.startsWith("/api/triggers") -> jsonResponse("""{"triggers":[]}""")
                    path.startsWith("/api/sessions") -> jsonResponse("""{"scope":"stored","sessions":[]}""")
                    path.startsWith("/api/profiles") -> jsonResponse(
                        """{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gpt-5","provider":"openai"}]}""",
                    )

                    path.startsWith("/api/fs/default-cwd") -> jsonResponse("""{"cwd":"/repo","branch":"main"}""")
                    path.startsWith("/api/fs/list") -> jsonResponse("""{"entries":[]}""")
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val baseUrl = "http://127.0.0.1:${server.port}"
        runBlocking {
            vault.saveSessionToken("m-ctrl", "session-token-ctrl")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-ctrl",
                    displayName = "Aurora Studio",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "local",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            database.agentProfileDao().upsertAll(
                listOf(
                    AgentProfileEntity(
                        machineId = "m-ctrl",
                        profileName = "default",
                        displayName = "Default",
                        description = "",
                        modelName = "gpt-5",
                        providerName = "openai",
                        seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
                        shapeId = AgentIdentityDefaults.DEFAULT_SHAPE_ID,
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1_000L,
                    ),
                ),
            )
            database.sessionSummaryDao().upsertAll(
                listOf(
                    SessionSummaryEntity(
                        machineId = "m-ctrl",
                        profileName = "default",
                        sessionId = "sess-title-1",
                        title = "Initial Title",
                        preview = "",
                        lastReply = "",
                        model = "gpt-5",
                        updatedAtEpochMs = 1_000L,
                    ),
                ),
            )
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in activeSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        testMainScope.cancel()
        engineScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        server.shutdown()
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun collectUiState(stateFlow: StateFlow<*>) {
        testMainScope.launch { stateFlow.collect {} }
    }

    private fun waitUntil(timeoutMs: Long = 6_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS)
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS)
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun nonStreamingViewModels_subscribeToControlEventsOnly_andNeverObserveDeltaBurst() {
        val chatsHubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        )
        val routinesVm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        val agentsVm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        collectUiState(chatsHubVm.uiState)
        collectUiState(routinesVm.uiState)
        collectUiState(agentsVm.uiState)

        waitUntil { sessionEngine.controlEventSubscriberCount == 3 }
        assertEquals(
            "ChatsHubViewModel, RoutinesViewModel, and AgentsStudioViewModel must not subscribe to deltaEvents/events",
            0,
            sessionEngine.deltaEventSubscriberCount,
        )

        agentsVm.selectTab(AgentsStudioTab.ROOMS)
        waitUntil {
            chatsHubVm.uiState.value.machineId == "m-ctrl" &&
                routinesVm.uiState.value.machine?.machineId == "m-ctrl" &&
                agentsVm.uiState.value.selectedTab == AgentsStudioTab.ROOMS
        }

        // Add a stalled collector on merged `events` and a probe on `controlEvents`.
        val observedControlEnvelopes = CopyOnWriteArrayList<GatewayEventEnvelope>()
        engineScope.launch {
            sessionEngine.events.collect { delay(60_000L) }
        }
        engineScope.launch {
            sessionEngine.controlEvents.collect { observedControlEnvelopes.add(it) }
        }
        waitUntil {
            sessionEngine.deltaEventSubscriberCount == 1 &&
                sessionEngine.controlEventSubscriberCount == 5
        }

        sessionEngine.connect("m-ctrl")
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }
        waitUntil { observedControlEnvelopes.any { it.event is GatewayEvent.GatewayReady } }

        val cronCallsBeforeBurst = cronFetchCalls.get()
        val groupCallsBeforeBurst = groupsListCalls.get()
        val serverWs = activeSockets.last()

        // Burst all 5 high-rate delta event types across the WebSocket while the `events` collector is stalled.
        repeat(5) { idx ->
            val baseSeq = idx * 5 + 1
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"sess-burst","seq":$baseSeq,"payload":{"turn_id":"t-1","text":"chunk-$idx"}}}""",
            )
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"reasoning.delta","session_id":"sess-burst","seq":${baseSeq + 1},"payload":{"turn_id":"t-1","text":"reason-$idx"}}}""",
            )
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"thinking.delta","session_id":"sess-burst","seq":${baseSeq + 2},"payload":{"turn_id":"t-1","text":"think-$idx"}}}""",
            )
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"tool.progress","session_id":"sess-burst","seq":${baseSeq + 3},"payload":{"name":"shell","message":"step-$idx","percent":50}}}""",
            )
            serverWs.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"agent.terminal.output","session_id":"sess-burst","seq":${baseSeq + 4},"payload":{"process_id":"proc-burst","chunk":"line-$idx\n"}}}""",
            )
        }

        // Send control events that the 3 migrated ViewModels handle immediately after the burst.
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.title","session_id":"sess-title-1","seq":101,"payload":{"session_id":"sess-title-1","title":"Migrated Control Title"}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"cron.changed","seq":102,"payload":{"profiles":["default"]}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"groups.changed","seq":103,"payload":{"room_ids":["room-other"]}}}""",
        )

        waitUntil {
            observedControlEnvelopes.any { it.event is GatewayEvent.SessionTitle } &&
                observedControlEnvelopes.any { it.event is GatewayEvent.CronChanged } &&
                observedControlEnvelopes.any { it.event is GatewayEvent.GroupsChanged }
        }

        // None of the 25 high-rate delta frames ever enter `controlEvents`.
        val leakedDeltas = observedControlEnvelopes.filter {
            it.event is GatewayEvent.MessageDelta ||
                it.event is GatewayEvent.ReasoningDelta ||
                it.event is GatewayEvent.ThinkingDelta ||
                it.event is GatewayEvent.ToolProgress ||
                it.event is GatewayEvent.AgentTerminalOutput
        }
        assertTrue("controlEvents must never emit delta envelopes, got $leakedDeltas", leakedDeltas.isEmpty())

        // All 3 ViewModels still react promptly to control events despite the stalled `events` collector.
        waitUntil {
            val updated = runBlocking {
                database.sessionSummaryDao().getSession("m-ctrl", "default", "sess-title-1")
            }
            updated?.title == "Migrated Control Title"
        }
        waitUntil { cronFetchCalls.get() > cronCallsBeforeBurst }
        waitUntil { groupsListCalls.get() > groupCallsBeforeBurst }
    }

    @Test
    fun deltaAwareCollectors_hostControlAndLiveUpdate_retainMergedEventsSubscription() {
        val app = context as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val hostVm = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        val liveUpdateManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )

        collectUiState(hostVm.uiState)
        liveUpdateManager.startObserving()

        // HostControlViewModel handles AgentTerminalOutput and HyloLiveUpdateManager handles MessageDelta + ToolProgress,
        // so both intentionally stay on `gatewaySessionEngine.events`.
        waitUntil { sessionEngine.deltaEventSubscriberCount == 2 }

        sessionEngine.connect("m-ctrl")
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        val serverWs = activeSockets.last()
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"agent.terminal.output","seq":1,"payload":{"process_id":"proc-live","chunk":"pty-output-ok\n"}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"sess-live","seq":2,"payload":{"turn_id":"t-live"}}}""",
        )
        waitUntil { hostVm.uiState.value.liveProcessOutputs["proc-live"] == "pty-output-ok\n" }
        waitUntil { liveUpdateManager.activeTurn.value?.stage == LiveTurnStage.THINKING }

        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"sess-live","seq":3,"payload":{"turn_id":"t-live","text":"streaming"}}}""",
        )
        waitUntil { liveUpdateManager.activeTurn.value?.stage == LiveTurnStage.STREAMING }
    }
}
