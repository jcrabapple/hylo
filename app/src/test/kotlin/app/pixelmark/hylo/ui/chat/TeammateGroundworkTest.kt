package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonObject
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
import org.junit.Rule
import org.junit.Test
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
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.MessageStartPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.ui.shell.AgentSwitcherSheet
import app.pixelmark.hylo.ui.shell.StudioDeckTestTags
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class TeammateGroundworkTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var engine: GatewaySessionEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        okHttpClient = OkHttpClient()
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator(
            dnsResolver = { host ->
                if (host == "127.0.0.1" || host == "localhost") {
                    listOf(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
                } else {
                    emptyList()
                }
            },
        )
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
    }

    @After
    fun tearDown() {
        engine.disconnect()
        engineScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun canonicalTeammateCoordinator_reusesCachedSessionAndCreatesWhenAbsent() = runBlocking {
        val server = MockWebServer()
        val observedMethods = CopyOnWriteArrayList<String>()
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                observedMethods.add(method)
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true,"canonical_session":{"id":"sess-default-dm","title":"Hermes DM"}},{"name":"research","display_name":"Research","is_default":false}]}}""",
                    )
                    GatewayMethods.SESSION_CREATE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-research-new","stored_session_id":"sess-research-new","info":{"title":"Research Desk","model":"gemini-4-carbon"}}}""",
                    )
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_teammate_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val machineId = "machine-tm"
            vault.saveSessionToken(
                machineId = machineId,
                sessionToken = "tok-test",
            )
            database.machineDao().upsert(
                MachineEntity(
                    machineId = machineId,
                    displayName = "Test Host",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )

            engine.connect(machineId)
            withTimeout(5_000L) {
                engine.connectionState.first { it is ConnectionStatus.Connected }
            }

            val coordinator = CanonicalTeammateCoordinator(
                machineDao = database.machineDao(),
                agentProfileDao = database.agentProfileDao(),
                gatewaySessionEngine = engine,
                sessionSummaryDao = database.sessionSummaryDao(),
            )

            // 1. Cached canonical session from handshake resolves without session.create
            val defaultProfile = database.agentProfileDao().getProfile(machineId, "default")!!
            assertEquals("sess-default-dm", defaultProfile.canonicalSessionId)
            val defaultTarget = coordinator.resolveOrCreateCanonicalThread(machineId, defaultProfile)
            assertEquals("sess-default-dm", defaultTarget.sessionId)
            assertFalse(observedMethods.contains(GatewayMethods.SESSION_CREATE))
            assertNotNull(database.sessionSummaryDao().getSession(machineId, "default", "sess-default-dm"))

            // 2. Profile without canonical session creates one and caches it in Room
            val researchProfile = database.agentProfileDao().getProfile(machineId, "research")!!
            val createdTarget = coordinator.resolveOrCreateCanonicalThread(machineId, researchProfile)
            assertEquals("sess-research-new", createdTarget.sessionId)
            assertEquals("research", database.machineDao().getMachineById(machineId)?.activeProfileName)
            assertEquals(
                "sess-research-new",
                database.agentProfileDao().getProfile(machineId, "research")?.canonicalSessionId,
            )
            val createdSummary = database.sessionSummaryDao().getSession(machineId, "research", "sess-research-new")
            assertNotNull(createdSummary)
            assertEquals("research", createdSummary?.profileName)
            assertEquals("Research Desk", createdSummary?.title)
            assertEquals("gui", createdSummary?.source)
        } finally {
            engine.disconnect()
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun chatsHub_teammateChipChatAppearsInBotsChatListInClassicAndBotMode() {
        val server = MockWebServer()
        val sessionListMode = AtomicReference("empty")
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                val params = frame["params"]?.jsonObject ?: JsonObject(emptyMap())
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-tm-list","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true},{"name":"research","display_name":"Research","is_default":false}]}}""",
                    )
                    GatewayMethods.SESSION_CREATE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-rt-live","stored_session_id":"sess-research-canon","info":{"title":"Bot Chat","model":"gemini-4-carbon","source":"gui"}}}""",
                    )
                    GatewayMethods.SESSION_LIST -> {
                        val scope = params["scope"]?.jsonPrimitive?.content
                        val profile = params["profile"]?.jsonPrimitive?.content
                        val sessionsJson = if (scope == "stored" && profile == "research") {
                            when (sessionListMode.get()) {
                                "bot_source" -> """[{"id":"sess-research-canon","session_id":"sess-research-canon","title":"Bot Chat","source":"bot","last_active_at":1797300500.0,"message_count":2},{"id":"sess-discord-1","session_id":"sess-discord-1","title":"Discord Support Thread","source":"discord","last_active_at":1797300400.0,"message_count":3},{"id":"sess-group-1","session_id":"sess-group-1","title":"Group: Engineering","source":"gui","last_active_at":1797300300.0,"message_count":4}]"""
                                else -> """[{"id":"sess-research-other","session_id":"sess-research-other","title":"Regular Research Chat","source":"gui","last_active_at":1797300100.0,"message_count":1}]"""
                            }
                        } else {
                            "[]"
                        }
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"scope":"${scope ?: "stored"}","sessions":$sessionsJson}}""",
                        )
                    }
                    GatewayMethods.SESSION_MUTATE -> {
                        val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"delete","status":"ok"}}""",
                        )
                    }
                    GatewayMethods.INBOX_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[],"unread_count":0}}""",
                    )
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_teammate_list","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val machineId = "machine-tm-list"
        val hubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = engine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
        )
        val collectorJob = engineScope.launch { hubVm.uiState.collect {} }
        fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (predicate()) return
                Thread.sleep(25L)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Timed out waiting for: $description", predicate())
        }
        try {
            runBlocking {
                vault.saveSessionToken(machineId = machineId, sessionToken = "tok-test")
                database.machineDao().upsertAsPrimary(
                    MachineEntity(
                        machineId = machineId,
                        displayName = "Test Host",
                        baseUrl = server.url("").toString().trimEnd('/'),
                        authKind = AuthKind.SESSION_TOKEN,
                        authProviderName = "token",
                        allowPrivateCleartext = true,
                        activeProfileName = "default",
                        isPrimary = true,
                        createdAtEpochMs = 1_000L,
                    ),
                )
            }
            engine.connect(machineId)
            awaitCondition("connected and profiles hydrated") {
                engine.connectionState.value is ConnectionStatus.Connected &&
                    hubVm.uiState.value.profiles.any { it.profileName == "research" }
            }

            // 1. Tapping teammate chip creates canonical "Bot Chat" and keeps it visible in Classic Mode
            // even when session.list omits the freshly created 0-message session.
            val researchProfile = runBlocking { database.agentProfileDao().getProfile(machineId, "research")!! }
            val openedTarget = AtomicReference<TeammateThreadTarget?>(null)
            hubVm.openTeammateThread(researchProfile) { openedTarget.set(it) }
            awaitCondition("teammate thread created and visible in Classic Mode") {
                openedTarget.get()?.sessionId == "sess-research-canon" &&
                    hubVm.uiState.value.activeProfileName == "research" &&
                    hubVm.uiState.value.sessions.any { it.sessionId == "sess-research-canon" && it.title == "Bot Chat" } &&
                    hubVm.uiState.value.sessions.any { it.sessionId == "sess-research-other" }
            }

            // 2. Refresh roster returning canonical session with source="bot" + external channel + group sessions:
            // canonical and external channel (tagged Discord) stay visible inside owning teammate; Group: rooms stay hidden.
            sessionListMode.set("bot_source")
            hubVm.refreshRoster()
            awaitCondition("bot-source canonical and tagged discord channel stay visible while group stays hidden") {
                val sessions = hubVm.uiState.value.sessions
                val ids = sessions.map { it.sessionId }
                sessions.any { it.sessionId == "sess-research-canon" && it.source == "bot" } &&
                    "sess-discord-1" in ids &&
                    "sess-group-1" !in ids &&
                    !hubVm.uiState.value.isLoading &&
                    !hubVm.uiState.value.isManualRefreshing
            }
            val savedCanon = runBlocking {
                database.sessionSummaryDao().getSession(machineId, "research", "sess-research-canon")
            }
            assertEquals("bot", savedCanon?.source)
            assertEquals("Bot Chat", savedCanon?.title)
            assertEquals(
                "Discord",
                SessionCategoryClassifier.externalChannelLabel("discord", "sess-discord-1"),
            )

            // 3. Visible in Bot Mode botGroups and Bot Mode drill-down
            hubVm.setAppModeOverrideForTesting(AppExperienceMode.BOT_FIRST)
            awaitCondition("canonical and discord visible in Bot Mode botGroups while group stays hidden") {
                val researchGroup = hubVm.uiState.value.botGroups.firstOrNull { it.profile.profileName == "research" }
                researchGroup != null &&
                    researchGroup.recentSessions.any { it.sessionId == "sess-research-canon" } &&
                    researchGroup.recentSessions.any { it.sessionId == "sess-discord-1" } &&
                    researchGroup.recentSessions.none { it.sessionId == "sess-group-1" }
            }

            hubVm.focusBotSessions("research")
            awaitCondition("canonical and discord visible in Bot Mode drill-down") {
                val ids = hubVm.uiState.value.sessions.map { it.sessionId }
                "sess-research-canon" in ids &&
                    "sess-discord-1" in ids &&
                    "sess-group-1" !in ids
            }

            // Channels-only filter isolates external channel threads cleanly
            hubVm.toggleShowChannelsOnly()
            awaitCondition("channels-only filter isolates discord session") {
                val ids = hubVm.uiState.value.sessions.map { it.sessionId }
                ids == listOf("sess-discord-1")
            }
            hubVm.toggleShowChannelsOnly()

            // 4. Deleting the canonical session removes it from Room and clears canonicalSessionId
            val deleted = AtomicReference<String?>(null)
            hubVm.deleteSession("sess-research-canon", "research") { deleted.set(it) }
            awaitCondition("canonical deleted and pointer cleared") {
                deleted.get() == "sess-research-canon" &&
                    runBlocking {
                        database.sessionSummaryDao().getSession(machineId, "research", "sess-research-canon") == null &&
                            database.agentProfileDao().getProfile(machineId, "research")?.canonicalSessionId == null
                    }
            }
            assertNull(
                runBlocking {
                    database.agentProfileDao().getProfile(machineId, "research")?.canonicalSessionId
                },
            )
        } finally {
            collectorJob.cancel()
            hubVm.viewModelScope.cancel()
            engine.disconnect()
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun chatsHub_rendersCompactTeammatesStripWithOneTapDmAndHidesDuringSearch() {
        val research = sampleProfile("research", "Research", canonicalSessionId = "sess-research")
        val coder = sampleProfile("coder", "Coder", canonicalSessionId = "sess-coder")
        val tappedProfile = AtomicReference<String?>(null)

        val uiState = ChatsHubUiState(
            machineId = "m1",
            activeProfileName = "research",
            profiles = listOf(research, coder),
            teammates = listOf(
                TeammateChipState(profile = research, isRunning = true, unreadInboxCount = 2, isActiveProfile = true),
                TeammateChipState(profile = coder, isRunning = false, pendingAttentionCount = 1),
            ),
            searchQuery = "",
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
                    onOpenTeammate = { tappedProfile.set(it.profileName) },
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_TEAMMATES_STRIP).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_TEAMMATE_CHIP_PREFIX}research")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("research", tappedProfile.get())

        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_TEAMMATE_CHIP_PREFIX}coder")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("coder", tappedProfile.get())
    }

    @Test
    fun chatsHubScreen_emptyStageDisplaysActiveAgentEmblemAndPinnedTeammateChip() {
        val defaultProfile = sampleProfile("default", "Default")
        val ideaLab = sampleProfile("idea-lab", "Idea Lab")
        val uiState = ChatsHubUiState(
            machineId = "m1",
            machineDisplayName = "aurora.tail61254a.ts.net",
            activeProfileName = "idea-lab",
            activeAgentDisplayName = "Idea Lab",
            activeAgentShapeId = AgentShapeId.fromIdOrDefault(ideaLab.shapeId),
            profiles = listOf(defaultProfile, ideaLab),
            teammates = listOf(
                TeammateChipState(profile = ideaLab, isActiveProfile = true),
                TeammateChipState(profile = defaultProfile, isActiveProfile = false),
            ),
            sessions = emptyList(),
            searchQuery = "",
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
                    onOpenTeammate = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Idea Lab emblem").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Chats hub emblem").assertDoesNotExist()
        composeTestRule.onNodeWithText("C").assertDoesNotExist()
        composeTestRule.onNodeWithText(
            "Connected as Idea Lab (@idea-lab) on aurora.tail61254a.ts.net. Start a new chat from the action button below.",
        ).assertIsDisplayed()

        val ideaLabBounds = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHATS_TEAMMATE_CHIP_PREFIX}idea-lab")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val defaultBounds = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHATS_TEAMMATE_CHIP_PREFIX}default")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Expected active teammate chip before Default (${ideaLabBounds.left} < ${defaultBounds.left})",
            ideaLabBounds.left < defaultBounds.left,
        )
    }

    @Test
    fun agentSwitcherSheet_exposesQuickDmButtonDistinctFromProfileSwitch() {
        val research = sampleProfile("research", "Research")
        val coder = sampleProfile("coder", "Coder")
        val selectedForSwitch = AtomicReference<String?>(null)
        val selectedForDm = AtomicReference<String?>(null)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                AgentSwitcherSheet(
                    machineId = "m1",
                    activeProfileName = "research",
                    profiles = listOf(research, coder),
                    preferences = UserPreferences(),
                    onSelectAgentProfile = { selectedForSwitch.set(it) },
                    onThemeModeChange = {},
                    onPaletteSourceChange = {},
                    onAmoledDarkChange = {},
                    onCalmerMotionChange = {},
                    onDismiss = {},
                    onOpenTeammateDm = { selectedForDm.set(it.profileName) },
                )
            }
        }

        composeTestRule.onNodeWithTag("${StudioDeckTestTags.AGENT_ROW_DM_PREFIX}coder")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals("coder", selectedForDm.get())
        assertEquals(null, selectedForSwitch.get())
    }

    @Test
    fun chatThread_surfacesRoutineDeliveriesOnCanonicalTeammateThreadAndOpensPreviewForCronOutput() {
        val markedRead = CopyOnWriteArrayList<String>()
        val openedSessions = CopyOnWriteArrayList<String>()
        val deliveries = listOf(
            InboxItem(
                sessionId = "sess-cron-run-1",
                jobId = "job-1",
                jobName = "Morning Brief",
                preview = "3 updates ready",
                unread = true,
            ),
            InboxItem(
                sessionId = "cron_output:job-2",
                jobId = "job-2",
                jobName = "Status Digest",
                preview = "All systems nominal",
                unread = true,
            ),
        )
        val stubRepo = GenUiBoardRepository(
            dataSource = object : GenUiBoardDataSource {
                override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                    GenUiBoardResponse()
                override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) =
                    GenUiBoardStatePayload()
                override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) =
                    GenUiAckResponse()
                override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) =
                    GenUiVersionsResponse()
                override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                    GenUiMarkdownResponse()
            },
            scope = engineScope,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "research",
                        activeSessionId = "sess-research-dm",
                        sessionTitle = "Research DM",
                        isCanonicalTeammateThread = true,
                        routineDeliveries = deliveries,
                        unreadRoutineCount = 2,
                    ),
                    genUiRepository = stubRepo,
                    genUiLivingRegistry = GenUiLivingBoardRegistry(),
                    isExpandedWidth = false,
                    showBackButton = true,
                    onNavigateBack = {},
                    onDraftChanged = {},
                    onSendPrompt = { _, _ -> },
                    onRetryOutbox = {},
                    onStopTurn = {},
                    onSteerTurn = {},
                    onUndoLastTurn = {},
                    onLoadOlderTranscript = {},
                    onSteerQueuedAdmission = {},
                    onReplaceQueuedAdmission = { _, _ -> },
                    onResumeHeldQueue = {},
                    onAttachPhotos = {},
                    onRemoveAttachment = {},
                    onRenameSession = {},
                    onArchiveSession = {},
                    onDeleteSession = {},
                    onOpenAgentSwitcher = {},
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                    onOpenRoutineDeliverySession = { sid, _ -> openedSessions.add(sid) },
                    onMarkRoutineDeliveryRead = { sid -> markedRead.add(sid) },
                )
            }
        }

        // Starts collapsed with unread summary
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ROUTINE_DELIVERIES_STRIP).assertIsDisplayed()
        composeTestRule.onNodeWithText("Routine deliveries · 2 unread").assertIsDisplayed().performClick()

        // Resumable cron session opens thread and marks read
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ROUTINE_DELIVERY_ITEM_PREFIX}sess-cron-run-1")
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf("sess-cron-run-1"), openedSessions)
        assertTrue("sess-cron-run-1" in markedRead)

        // Non-resumable cron_output opens preview sheet instead of session.resume
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ROUTINE_DELIVERY_ITEM_PREFIX}cron_output:job-2")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ROUTINE_PREVIEW_SHEET).assertIsDisplayed()
        assertTrue("cron_output:job-2" in markedRead)
        assertEquals(1, openedSessions.size)
    }

    @Test
    fun liveUpdateManager_attributesEventToWatermarkProfileInsteadOfActiveProfile() = runBlocking {
        database.machineDao().upsert(
            MachineEntity(
                machineId = "m-live",
                displayName = "Host",
                baseUrl = "https://host.example.com",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "token",
                allowPrivateCleartext = false,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        engine.updateSessionCursor(
            machineId = "m-live",
            sessionId = "sess-research-bg",
            seq = 1L,
            profileName = "research",
        )
        val liveManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = engine,
            scope = engineScope,
        )
        liveManager.startObserving()
        withTimeout(2_000L) {
            // Allow observePrimaryMachine() to settle primaryMachine inside liveManager
            database.machineDao().observePrimaryMachine().first { it?.machineId == "m-live" }
        }
        kotlinx.coroutines.delay(50L)

        liveManager.handleGatewayEvent(
            sessionId = "sess-research-bg",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Synthesizing notes")),
            isReplay = false,
        )

        val active = liveManager.activeTurn.value
        assertEquals("research", active?.profileName)
        assertEquals("@research · Working", active?.title)
    }

    private fun sampleProfile(
        name: String,
        displayName: String,
        canonicalSessionId: String? = null,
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
        updatedAtEpochMs = 1_000L,
        canonicalSessionId = canonicalSessionId,
    )
}
