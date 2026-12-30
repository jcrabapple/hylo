package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class ChatsHubLegacySessionListTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val viewModelsToClear = CopyOnWriteArrayList<androidx.lifecycle.ViewModel>()
    private val recordedSessionListParams = CopyOnWriteArrayList<JsonObject>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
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
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO,
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-legacy","profile_id":"default","authority_epoch":1,"capabilities":[]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                    GatewayMethods.SESSION_LIST -> {
                        val params = frame["params"]?.jsonObject ?: JsonObject(emptyMap())
                        recordedSessionListParams.add(params)
                        val extraKeys = params.keys.intersect(setOf("scope", "picker", "query", "cursor"))
                        if (extraKeys.isNotEmpty()) {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","error":{"code":4000,"message":"invalid params for session.list: scope: Extra inputs are not permitted"}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[{"id":"sess-legacy-1","title":"Morning Triage","preview":"Checked inbox cleanly","started_at":1797280000.0,"message_count":4,"source":"gui"},{"id":"sess-legacy-2","title":"Deploy Checklist","preview":"Verified release notes","started_at":1797280500.0,"message_count":2,"source":"local"}]}}""",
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
                    .setBody("""{"ticket":"wst_legacy","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-legacy",
                    displayName = "Stock Hermes v1.0.6",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            database.agentProfileDao().upsert(
                AgentProfileEntity(
                    machineId = "m-legacy",
                    profileName = "default",
                    displayName = "Hermes",
                    description = "",
                    modelName = "",
                    providerName = "",
                    seedColorArgb = 0xFF6750A4.toInt(),
                    shapeId = "cookie",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_000L,
                ),
            )
            vault.saveSessionToken("m-legacy", "tok-legacy")
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        for (vm in viewModelsToClear) {
            vm.viewModelScope.cancel()
        }
        engineScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        runCatching { server.shutdown() }
    }

    private fun waitUntil(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return@waitUntil true
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            predicate()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    @Test
    fun chatsHub_retriesLegacySessionListWithoutScopeOnStockHermesAndSkipsLiveRetry() {
        val hubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        ).also(viewModelsToClear::add)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                hubVm.uiState.collectAsStateWithLifecycle().value
            }
        }

        sessionEngine.connect("m-legacy")
        waitUntil {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                hubVm.uiState.value.sessions.size == 2 &&
                !hubVm.uiState.value.isLoading &&
                recordedSessionListParams.any { it["scope"]?.jsonPrimitive?.content == "live" }
        }

        val state = hubVm.uiState.value
        assertNull(state.statusNotice)
        assertEquals(
            listOf("Deploy Checklist", "Morning Triage"),
            state.sessions.map { it.title }.sorted(),
        )

        val paramsSnapshot = recordedSessionListParams.toList()
        val legacyRetries = paramsSnapshot.filter { params ->
            params.keys.intersect(setOf("scope", "picker", "query", "cursor")).isEmpty()
        }
        val liveAttempts = paramsSnapshot.filter { params ->
            params["scope"]?.jsonPrimitive?.content == "live"
        }
        assertTrue(liveAttempts.isNotEmpty())
        assertTrue(legacyRetries.isNotEmpty())
        assertTrue(
            "All legacy retries must carry stored limit and skip scope=live",
            legacyRetries.all { it.containsKey("limit") },
        )
        val retryParams = legacyRetries.last()
        assertEquals("default", retryParams["profile"]?.jsonPrimitive?.content)
        assertTrue(retryParams.containsKey("limit"))
        assertFalse(retryParams.containsKey("scope"))
        assertFalse(retryParams.containsKey("picker"))

        // Trigger search against the legacy backend and verify query is stripped on fallback and filtered cleanly
        val countBeforeSearch = recordedSessionListParams.size
        hubVm.onSearchQueryChanged("Triage")
        waitUntil {
            recordedSessionListParams.size > countBeforeSearch &&
                hubVm.uiState.value.sessions.map { it.title } == listOf("Morning Triage")
        }
        assertNull(hubVm.uiState.value.statusNotice)
    }

    @Test
    fun chatsHub_clearsErrorNoticeWhenPrimaryMachineChanges() {
        val hubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        ).also(viewModelsToClear::add)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                hubVm.uiState.collectAsStateWithLifecycle().value
            }
        }

        waitUntil { hubVm.uiState.value.machineId == "m-legacy" }

        // Trigger a failure notice while disconnected on m-legacy
        hubVm.deleteSession(sessionId = "s-fail", profileName = "default")
        waitUntil { hubVm.uiState.value.notice != null }

        // Switch primary machine -> stale error notice must be cleared immediately
        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-second",
                    displayName = "Second Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 2_000L,
                ),
            )
        }
        waitUntil { hubVm.uiState.value.machineId == "m-second" && hubVm.uiState.value.notice == null }
        assertNull(hubVm.uiState.value.notice)
    }

    @Test
    fun chatsHub_sessionsChangedRefreshesSilentlyWithoutPullToRefreshSpinner() {
        val hubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        ).also(viewModelsToClear::add)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                hubVm.uiState.collectAsStateWithLifecycle().value
            }
        }

        sessionEngine.connect("m-legacy")
        waitUntil {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                hubVm.uiState.value.sessions.size == 2 &&
                !hubVm.uiState.value.isLoading &&
                !hubVm.uiState.value.isManualRefreshing
        }

        val countBeforeEvents = recordedSessionListParams.size
        val socket = trackedSockets.last()
        // Burst of 3 background sessions.changed events should never trigger pull-to-refresh spinner
        repeat(3) {
            socket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"sessions.changed","payload":{"changes":[{"profile":"default"}]}}}""",
            )
        }
        // Assert right after events arrive and through debounce completion
        assertFalse(hubVm.uiState.value.isManualRefreshing)
        waitUntil(timeoutMs = 5_000L) {
            assertFalse(
                "Background sessions.changed must never set isManualRefreshing",
                hubVm.uiState.value.isManualRefreshing,
            )
            recordedSessionListParams.size > countBeforeEvents
        }
        assertFalse(hubVm.uiState.value.isManualRefreshing)
        assertFalse(hubVm.uiState.value.isLoading)

        // Manual pull-to-refresh must still clear cleanly
        val countBeforeManual = recordedSessionListParams.size
        hubVm.refreshRoster()
        waitUntil {
            recordedSessionListParams.size > countBeforeManual &&
                !hubVm.uiState.value.isManualRefreshing &&
                !hubVm.uiState.value.isLoading
        }
        assertFalse(hubVm.uiState.value.isManualRefreshing)
    }
}
