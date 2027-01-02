package app.pixelmark.hylo.ui.shell

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.chat.AndroidPhotoAttachmentEncoder
import app.pixelmark.hylo.ui.chat.AssistantTurnPart
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import app.pixelmark.hylo.ui.chat.LocalChatsHubRecompositionObserver
import app.pixelmark.hylo.ui.chat.TimelineItem
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w840dp-h900dp")
class StudioDeckWideStreamingIsolationTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var engineScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var chatThreadViewModel: ChatThreadViewModel
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val prefsFile = File(tempFolder.newFolder("datastore"), "wide_streaming_prefs.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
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
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-wide","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_wide","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-wide",
                displayName = "Wide Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                lastConnectedAtEpochMs = 1_797_270_000_000L,
                createdAtEpochMs = 1_797_260_000_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            database.agentProfileDao().upsertAll(
                listOf(
                    AgentProfileEntity(
                        machineId = machine.machineId,
                        profileName = "default",
                        displayName = "Default",
                        description = "Primary profile",
                        modelName = "claude-opus-4-6",
                        providerName = "anthropic",
                        seedColorArgb = HyloColorTokens.IrisRelay.toArgb(),
                        shapeId = "COOKIE_9",
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1_797_270_000_000L,
                    ),
                ),
            )
            vault.saveNativeTokens(
                machineId = machine.machineId,
                accessToken = "at_wide",
                refreshToken = "rt_wide",
            )
        }

        chatThreadViewModel = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        chatThreadViewModel.viewModelScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        prefsScope.cancel()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun awaitMainLooper(
        timeoutMillis: Long = 5_000,
        predicate: () -> Boolean,
    ) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            predicate()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    @Test
    fun wideScreenStreamingTokens_doNotRecomposeChatsHubScreen() {
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = "m-wide"),
        )
        val deckViewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )
        val chatsHubRecompositions = AtomicInteger(0)

        composeTestRule.setContent {
            val state by deckViewModel.uiState.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalChatsHubRecompositionObserver provides { chatsHubRecompositions.incrementAndGet() },
            ) {
                HyloExpressiveTheme(
                    darkTheme = false,
                    paletteSource = state.resolvedPaletteSource,
                    amoledBlack = state.preferences.amoledDark,
                    calmerMotion = true,
                    animatePaletteTransition = false,
                ) {
                    StudioDeckShell(
                        uiState = state,
                        onSelectDestination = deckViewModel::selectDestination,
                        onSelectAgentProfile = deckViewModel::selectAgentProfile,
                        onOpenAgentSwitcher = deckViewModel::openAgentSwitcher,
                        onDismissAgentSwitcher = deckViewModel::dismissAgentSwitcher,
                        onOpenAppearanceSheet = deckViewModel::openAppearanceSheet,
                        onDismissAppearanceSheet = deckViewModel::dismissAppearanceSheet,
                        onOpenMachineSheet = deckViewModel::openMachineDiagnosticsSheet,
                        onDismissMachineSheet = deckViewModel::dismissMachineDiagnosticsSheet,
                        onSelectPrimaryMachine = deckViewModel::switchPrimaryMachine,
                        onThemeModeChange = deckViewModel::setThemeMode,
                        onPaletteSourceChange = deckViewModel::setPaletteSource,
                        onAmoledDarkChange = deckViewModel::setAmoledDark,
                        onCalmerMotionChange = deckViewModel::setCalmerMotion,
                        onLinkPreviewsChange = deckViewModel::setLinkPreviewsEnabled,
                        onReconnect = deckViewModel::reconnect,
                        onRequestReauth = {},
                        onRequestAddMachine = {},
                        chatThreadViewModel = chatThreadViewModel,
                    )
                }
            }
        }

        // Connect gateway engine and open an active session in the right-hand wide pane.
        sessionEngine.connect("m-wide")
        awaitMainLooper {
            deckViewModel.uiState.value.primaryMachine != null &&
                sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedSockets.isNotEmpty()
        }

        chatThreadViewModel.openCreatedSession(
            machineId = "m-wide",
            profileName = "default",
            snapshot = CanonicalSnapshot(
                sessionId = "sess-wide-stream",
                storedSessionId = "sess-wide-stream",
                running = true,
                authorityEpoch = 1L,
                executionGeneration = 1L,
                info = CanonicalSnapshotInfo(
                    title = "Wide Streaming Test",
                    model = "claude-opus-4-6",
                ),
            ),
        )
        awaitMainLooper {
            chatThreadViewModel.uiState.value.activeSessionId == "sess-wide-stream" &&
                chatThreadViewModel.uiState.value.hasActiveSession
        }

        val ws = trackedSockets.last()
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-wide-stream","payload":{"turn_id":"turn-wide-1"}}}""",
        )
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-wide-stream","payload":{"turn_id":"turn-wide-1","segment":0,"offset":0,"text":"Initial stream "}}}""",
        )
        awaitMainLooper {
            chatThreadViewModel.uiState.value.timeline.any { item ->
                item is TimelineItem.AssistantTurn &&
                    item.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                        .any { it.rawText.contains("Initial stream") }
            }
        }

        // Record baseline ChatsHubScreen composition count once the active session is settled.
        val countBeforeStreaming = chatsHubRecompositions.get()
        assertTrue("Expected ChatsHubScreen to have composed initially", countBeforeStreaming > 0)

        // Emit 15 streaming token updates on the active session.
        var offset = "Initial stream ".length
        for (i in 1..15) {
            val chunk = "tok$i "
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":${i + 2},"session_id":"sess-wide-stream","payload":{"turn_id":"turn-wide-1","segment":0,"offset":$offset,"text":"$chunk"}}}""",
            )
            offset += chunk.length
        }

        awaitMainLooper {
            chatThreadViewModel.uiState.value.timeline.any { item ->
                item is TimelineItem.AssistantTurn &&
                    item.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                        .any { it.rawText.contains("tok15") }
            }
        }

        // Verify the right-hand ChatThreadScreen received the streamed tokens...
        composeTestRule.onNodeWithText("tok15", substring = true).assertExists()

        // ...while ChatsHubScreen recorded ZERO recompositions during active token streaming.
        assertEquals(
            "ChatsHubScreen must not recompose during active wide-screen token streaming",
            countBeforeStreaming,
            chatsHubRecompositions.get(),
        )
    }
}
