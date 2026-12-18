package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.junit.Assert.assertFalse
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
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.host.HostControlScreen
import app.pixelmark.hylo.ui.host.HostControlTab
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.HostControlViewModel
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class BotModeHubTest {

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
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val prefsFile = File(tempFolder.newFolder("bot_mode_prefs"), "bot_mode.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)

        vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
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
        )

        server = MockWebServer()
        server.dispatcher = createConfigDispatcher()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        engineScope.cancel()
        prefsScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun botMode_rendersBotTreeWithRecentSessionsOverflowRowAndNoTeammatesStrip() {
        val hermes = sampleProfile("default", "Hermes", isPinned = true)
        val coder = sampleProfile("coder", "Coder")
        val s1 = sampleSession("default", "sess-1", "Use camoufox for ghost bot", lastActiveAtEpochMs = 1_797_300_300_000L)
        val s2 = sampleSession("default", "sess-2", "Install whiteboard plugin", lastActiveAtEpochMs = 1_797_300_200_000L)
        val s3 = sampleSession("default", "sess-3", "Review Bot Mode UX", lastActiveAtEpochMs = 1_797_300_100_000L)
        val coderSess = sampleSession("coder", "sess-coder-1", "Refactor Room migration", lastActiveAtEpochMs = 1_797_300_050_000L)

        val uiState = ChatsHubUiState(
            machineId = "m1",
            appMode = AppExperienceMode.BOT_FIRST,
            activeProfileName = "default",
            profiles = listOf(hermes, coder),
            botGroups = listOf(
                BotRosterGroup(
                    profile = hermes,
                    recentSessions = listOf(s1, s2, s3),
                    totalSessionCount = 5,
                    isCollapsed = false,
                    isRunning = false,
                    hasUnread = true,
                    pendingAttentionCount = 0,
                    latestActivityMs = 1_797_300_300_000L,
                ),
                BotRosterGroup(
                    profile = coder,
                    recentSessions = listOf(coderSess),
                    totalSessionCount = 1,
                    isCollapsed = false,
                    isRunning = false,
                    hasUnread = false,
                    pendingAttentionCount = 0,
                    latestActivityMs = 1_797_300_050_000L,
                ),
            ),
            hiddenBotCount = 1,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatsHubScreen(
                    uiState = uiState,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_TEAMMATES_STRIP).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_LIST).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_ROW_PREFIX}default").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_SESSION_PREFIX}sess-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_MORE_SESSIONS_PREFIX}default").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 more sessions").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_LIST)
            .performScrollToNode(hasTestTag("${ChatTestTags.BOT_MODE_ROW_PREFIX}coder"))
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_ROW_PREFIX}coder").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_LIST)
            .performScrollToNode(hasTestTag(ChatTestTags.BOT_MODE_HIDDEN_FOOTER))
        composeTestRule.onNodeWithText("1 hidden bot · Show").assertIsDisplayed()
    }

    @Test
    fun botMode_shortTapOpensBotThreadAndLongPressOpensActionSheet() {
        val coder = sampleProfile("coder", "Coder")
        val research = sampleProfile("research", "Research")
        val coderSess = sampleSession("coder", "sess-c1", "Build Bot Mode tree")
        val openedBotRef = AtomicReference<String?>(null)
        val routinesBotRef = AtomicReference<String?>(null)
        val collapsedBotRef = AtomicReference<String?>(null)

        val uiState = ChatsHubUiState(
            machineId = "m1",
            appMode = AppExperienceMode.BOT_FIRST,
            activeProfileName = "coder",
            profiles = listOf(coder, research),
            botGroups = listOf(
                BotRosterGroup(
                    profile = coder,
                    recentSessions = listOf(coderSess),
                    totalSessionCount = 4,
                    isCollapsed = false,
                    isRunning = true,
                    hasUnread = false,
                    pendingAttentionCount = 0,
                    latestActivityMs = 1_797_300_300_000L,
                ),
                BotRosterGroup(
                    profile = research,
                    recentSessions = emptyList(),
                    totalSessionCount = 0,
                    isCollapsed = false,
                    isRunning = false,
                    hasUnread = false,
                    pendingAttentionCount = 0,
                    latestActivityMs = 0L,
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatsHubScreen(
                    uiState = uiState,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                    onOpenTeammate = { openedBotRef.set(it.profileName) },
                    onToggleBotCollapsed = { collapsedBotRef.set(it) },
                    onViewBotRoutines = { routinesBotRef.set(it) },
                )
            }
        }

        // Short tap opens canonical/latest bot thread
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_ROW_PREFIX}coder").performClick()
        assertEquals("coder", openedBotRef.get())

        // Trailing chevron collapses/expands without triggering bot thread open
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_COLLAPSE_PREFIX}coder").performClick()
        assertEquals("coder", collapsedBotRef.get())

        // Long press opens Bot Action Sheet with New session, All sessions, View routines, Pin/Hide
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_ROW_PREFIX}coder")
            .performTouchInput { longClick() }
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_ACTION_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("New session").assertIsDisplayed()
        composeTestRule.onNodeWithText("All sessions (4)").assertIsDisplayed()
        composeTestRule.onNodeWithText("View routines").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pin bot").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hide bot").assertIsDisplayed()

        composeTestRule.onNodeWithText("View routines").performClick()
        assertEquals("coder", routinesBotRef.get())
    }

    @Test
    fun botMode_drillDownMoreSessionsAndBackNavigation() {
        val coder = sampleProfile("coder", "Coder")
        val s1 = sampleSession("coder", "sess-c1", "Latest Coder Session", lastActiveAtEpochMs = 1_797_300_300_000L)
        val s2 = sampleSession("coder", "sess-c2", "Archive Bug Triage", lastActiveAtEpochMs = 1_797_300_200_000L)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                var focusedBot by remember { mutableStateOf<String?>(null) }
                val uiState = ChatsHubUiState(
                    machineId = "m1",
                    appMode = AppExperienceMode.BOT_FIRST,
                    activeProfileName = "coder",
                    profiles = listOf(coder),
                    focusedBotProfile = focusedBot,
                    focusedBotDisplayName = if (focusedBot != null) "Coder" else null,
                    sessions = if (focusedBot == "coder") listOf(s1, s2) else emptyList(),
                    botGroups = listOf(
                        BotRosterGroup(
                            profile = coder,
                            recentSessions = listOf(s1),
                            totalSessionCount = 2,
                            isCollapsed = false,
                            isRunning = false,
                            hasUnread = false,
                            pendingAttentionCount = 0,
                            latestActivityMs = 1_797_300_300_000L,
                        ),
                    ),
                )

                ChatsHubScreen(
                    uiState = uiState,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                    onFocusBotSessions = { focusedBot = it },
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_LIST).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.BOT_MODE_MORE_SESSIONS_PREFIX}coder").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_LIST).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_DRILLDOWN_HEADER).assertIsDisplayed()
        composeTestRule.onNode(
            hasText("@coder") and hasAnyAncestor(hasTestTag(ChatTestTags.BOT_MODE_DRILLDOWN_HEADER)),
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText("Archive Bug Triage").assertIsDisplayed()

        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_DRILLDOWN_BACK).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_DRILLDOWN_HEADER).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_LIST).assertIsDisplayed()
    }

    @Test
    fun configSettings_appModeRowOpensPickerAndSwitchesToBotMode() {
        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-bot-mode", "token-bot-mode")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-bot-mode",
                    displayName = "Hermes Host",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    lastConnectedAtEpochMs = 1_797_300_000_000L,
                    createdAtEpochMs = 1_797_290_000_000L,
                ),
            )
        }
        sessionEngine.connect("m-bot-mode", force = true)
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(UserPreferences())
                HostControlScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    appMode = prefs.appMode,
                    onAppModeChange = { mode ->
                        prefsScope.launch { preferencesRepository.setAppMode(mode) }
                    },
                    onOpenAppearanceSheet = {},
                    onOpenMachineSheet = {},
                    onRequestAddMachine = {},
                    onLaunchExternalUrl = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.CONFIG.name}").performClick()
        waitUntil { viewModel.uiState.value.configSchemaFields.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_MODE_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_MODE_ROW).assertIsDisplayed().performClick()

        composeTestRule.onNodeWithTag(HostControlTestTags.APP_MODE_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_MODE_BOT_CARD).assertIsDisplayed().performClick()

        waitUntil {
            runBlocking { preferencesRepository.preferences.first().appMode == AppExperienceMode.BOT_FIRST }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_MODE_SHEET).assertDoesNotExist()
        composeTestRule.onNodeWithText("Bot Mode", substring = true).assertIsDisplayed()
    }

    private fun sampleProfile(
        name: String,
        displayName: String,
        isPinned: Boolean = false,
        isHidden: Boolean = false,
    ): AgentProfileEntity = AgentProfileEntity(
        machineId = "m1",
        profileName = name,
        displayName = displayName,
        description = "$displayName specialist",
        modelName = "gemini-4-carbon",
        providerName = "google",
        seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(name),
        shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(name),
        isActiveOnHost = true,
        updatedAtEpochMs = 1_797_300_000_000L,
        canonicalSessionId = "sess-$name-dm",
        isPinned = isPinned,
        isHidden = isHidden,
    )

    private fun sampleSession(
        profileName: String,
        sessionId: String,
        title: String,
        lastActiveAtEpochMs: Long = 1_797_300_000_000L,
    ): SessionSummaryEntity = SessionSummaryEntity(
        machineId = "m1",
        profileName = profileName,
        sessionId = sessionId,
        title = title,
        preview = "Preview for $title",
        lastReply = "Done",
        model = "gemini-4-carbon",
        lastActiveAtEpochMs = lastActiveAtEpochMs,
        updatedAtEpochMs = lastActiveAtEpochMs,
    )

    private fun createConfigDispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
                path == "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"ws-ticket-bot"}""")
                path.startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(createWsListener())
                path.startsWith("/api/config/schema") -> jsonResponse(
                    """{"fields":{"lsp.enabled":{"type":"bool","description":"Enable LSP","category":"lsp"}},"category_order":["lsp"]}""",
                )
                path.startsWith("/api/config/issues") -> jsonResponse("""{"issues":[]}""")
                path.startsWith("/api/config") -> jsonResponse("""{"lsp":{"enabled":true}}""")
                else -> jsonResponse("""{"ok":true}""")
            }
        }
    }

    private fun createWsListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-bot","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text).jsonObject
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            val resultJson = when (method) {
                GatewayMethods.CLIENT_HELLO -> """{"protocol_version":"hermes-gateway-v1","server_version":"1.0.5","capabilities":{"session_authority":true}}"""
                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST -> """{"profiles":[{"name":"default","is_default":true,"active":true}]}"""
                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$resultJson}""")
        }
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun chatsHub_messageStartAndCompleteUpdateIsRunningAcrossNonActiveProfiles() {
        runBlocking {
            val machine = MachineEntity(
                machineId = "m1",
                displayName = "Hub Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "token",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            vault.saveSessionToken("m1", "tok-1")
            database.agentProfileDao().upsertAll(
                listOf(sampleProfile("default", "Default"), sampleProfile("research", "Research")),
            )
            database.sessionSummaryDao().upsert(
                sampleSession(profileName = "research", sessionId = "sess-r1", title = "Research thread"),
            )
        }

        val chatsHubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            preferencesRepository = preferencesRepository,
        )
        val collectJob = engineScope.launch { chatsHubVm.uiState.collect { } }
        try {
            sessionEngine.connect("m1")
            waitUntil {
                sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                    trackedSockets.isNotEmpty()
            }

            val ws = trackedSockets.last()
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"sess-r1","payload":{"display_text":"Working"}}}""",
            )
            waitUntil {
                runBlocking {
                    database.sessionSummaryDao().getSession("m1", "research", "sess-r1")?.isRunning == true
                }
            }
            assertTrue(
                runBlocking {
                    database.sessionSummaryDao().getSession("m1", "research", "sess-r1")?.isRunning == true
                },
            )

            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-r1","payload":{"text":"Done"}}}""",
            )
            waitUntil {
                runBlocking {
                    database.sessionSummaryDao().getSession("m1", "research", "sess-r1")?.isRunning == false
                }
            }
            assertFalse(
                runBlocking {
                    database.sessionSummaryDao().getSession("m1", "research", "sess-r1")?.isRunning ?: true
                },
            )
        } finally {
            collectJob.cancel()
        }
    }
}
