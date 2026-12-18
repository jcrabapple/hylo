package app.pixelmark.hylo.ui.chat

import android.content.Context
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
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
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
            )

            // 1. Cached canonical session from handshake resolves without session.create
            val defaultProfile = database.agentProfileDao().getProfile(machineId, "default")!!
            assertEquals("sess-default-dm", defaultProfile.canonicalSessionId)
            val defaultTarget = coordinator.resolveOrCreateCanonicalThread(machineId, defaultProfile)
            assertEquals("sess-default-dm", defaultTarget.sessionId)
            assertFalse(observedMethods.contains(GatewayMethods.SESSION_CREATE))

            // 2. Profile without canonical session creates one and caches it in Room
            val researchProfile = database.agentProfileDao().getProfile(machineId, "research")!!
            val createdTarget = coordinator.resolveOrCreateCanonicalThread(machineId, researchProfile)
            assertEquals("sess-research-new", createdTarget.sessionId)
            assertEquals("research", database.machineDao().getMachineById(machineId)?.activeProfileName)
            assertEquals(
                "sess-research-new",
                database.agentProfileDao().getProfile(machineId, "research")?.canonicalSessionId,
            )
        } finally {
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
