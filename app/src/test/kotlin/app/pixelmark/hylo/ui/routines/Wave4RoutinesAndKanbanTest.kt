package app.pixelmark.hylo.ui.routines

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Wave4RoutinesAndKanbanTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope

    private val receivedRestRequests = CopyOnWriteArrayList<Pair<String, String>>()
    private val receivedRpcMethods = CopyOnWriteArrayList<String>()
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val cronPausedRef = AtomicBoolean(false)
    private val createdCronTitleRef = CopyOnWriteArrayList<String>()
    private val createdKanbanTasks = CopyOnWriteArrayList<String>()
    private val taskMovedToReview = AtomicBoolean(false)
    private val commentsAdded = CopyOnWriteArrayList<String>()
    @Volatile
    private var customRpcResponder: ((WebSocket, String, String, JsonObject) -> String?)? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
        )

        server = MockWebServer()
        server.dispatcher = createWave4Dispatcher()
        server.start()

        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-w4", "session-token-w4")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-w4",
                    displayName = "Hermes Lab",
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
            database.agentProfileDao().upsertAll(
                listOf(
                    AgentProfileEntity(
                        machineId = "m-w4",
                        profileName = "default",
                        displayName = "Default",
                        description = "Default agent",
                        modelName = "gpt-5",
                        providerName = "openai",
                        seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
                        shapeId = AgentIdentityDefaults.DEFAULT_SHAPE_ID,
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1_797_300_000_000L,
                    ),
                    AgentProfileEntity(
                        machineId = "m-w4",
                        profileName = "coder",
                        displayName = "Coder",
                        description = "Coder agent",
                        modelName = "gpt-5",
                        providerName = "openai",
                        seedColorArgb = AgentIdentityDefaults.JADE_CANOPY_ARGB,
                        shapeId = "CLOVER_4",
                        isActiveOnHost = false,
                        updatedAtEpochMs = 1_797_300_000_000L,
                    ),
                ),
            )
        }
        sessionEngine.connect("m-w4", force = true)
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        engineScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun cronRoutinesListCreatePauseTriggerAndOpenRunSession() {
        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        val openedSessions = CopyOnWriteArrayList<String>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, sessionId, _, _ -> openedSessions.add(sessionId) },
                )
            }
        }

        waitUntil { viewModel.uiState.value.cronJobs.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${RoutinesTestTags.CRON_CARD_PREFIX}job-1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Morning Digest").assertIsDisplayed()

        // Pause & Trigger
        composeTestRule.onNodeWithText("Pause").performClick()
        waitUntil { cronPausedRef.get() && !viewModel.uiState.value.isBusy }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Run now").performClick()
        waitUntil {
            receivedRestRequests.any { it.first == "POST" && it.second.startsWith("/api/cron/jobs/job-1/trigger") } &&
                !viewModel.uiState.value.isBusy
        }
        composeTestRule.waitForIdle()

        // Open Runs history via overflow menu & jump into chat session
        composeTestRule.onNodeWithContentDescription("More actions for Morning Digest").performClick()
        composeTestRule.onNodeWithText("Runs").performClick()
        waitUntil { viewModel.uiState.value.selectedJobRuns.isNotEmpty() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Open in Chat").performClick()
        assertEquals(listOf("local-cron-sess-99"), openedSessions)

        // Create new routine via sheet
        composeTestRule.onNodeWithTag(RoutinesTestTags.NEW_CRON_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(RoutinesTestTags.CRON_SHEET_NAME).performTextInput("Nightly Audit")
        composeTestRule.onNodeWithTag(RoutinesTestTags.CRON_SHEET_PROMPT).performTextInput("Check dependencies")
        composeTestRule.onNodeWithTag(RoutinesTestTags.CRON_SHEET_SUBMIT).performClick()
        waitUntil { createdCronTitleRef.contains("Nightly Audit") }
    }

    @Test
    fun blueprintsInstantiateAndInboxReadFlow() {
        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, _, _, _ -> },
                )
            }
        }

        // Switch to Blueprints tab & instantiate
        composeTestRule.onNodeWithTag("${RoutinesTestTags.TAB_PREFIX}${RoutinesHubTab.BLUEPRINTS.name}").performClick()
        waitUntil { viewModel.uiState.value.blueprints.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Configure & Install").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(RoutinesTestTags.BLUEPRINT_INSTANTIATE_SUBMIT).performClick()
        waitUntil { receivedRestRequests.any { it.first == "POST" && it.second.startsWith("/api/cron/blueprints/instantiate") } }

        // Switch to Inbox tab & verify WS inbox.list + inbox.read
        composeTestRule.onNodeWithTag("${RoutinesTestTags.TAB_PREFIX}${RoutinesHubTab.INBOX.name}").performClick()
        waitUntil { viewModel.uiState.value.inboxItems.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Mark read").performClick()
        waitUntil { receivedRpcMethods.contains(GatewayMethods.INBOX_READ) }
    }

    @Test
    fun kanbanBoardCreateMoveCommentAndDispatchFlow() {
        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, _, _, _ -> },
                )
            }
        }

        composeTestRule.onNodeWithTag("${RoutinesTestTags.TAB_PREFIX}${RoutinesHubTab.KANBAN.name}").performClick()
        waitUntil { viewModel.uiState.value.kanbanColumns.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${RoutinesTestTags.KANBAN_TASK_CARD_PREFIX}task-1").assertIsDisplayed()

        // Create task
        composeTestRule.onNodeWithTag(RoutinesTestTags.KANBAN_NEW_TASK_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(RoutinesTestTags.KANBAN_TASK_TITLE_INPUT).performTextInput("Verify Wave 4 APK")
        composeTestRule.onNodeWithTag(RoutinesTestTags.KANBAN_TASK_SUBMIT).performClick()
        waitUntil { createdKanbanTasks.contains("Verify Wave 4 APK") }

        // Dispatch board
        composeTestRule.onNodeWithTag(RoutinesTestTags.KANBAN_DISPATCH_BUTTON).performClick()
        waitUntil { receivedRestRequests.any { it.first == "POST" && it.second.startsWith("/api/plugins/kanban/dispatch") } }

        // Open task detail, move column, add comment
        composeTestRule.onNodeWithTag("${RoutinesTestTags.KANBAN_TASK_CARD_PREFIX}task-1").performClick()
        waitUntil { viewModel.uiState.value.selectedTaskDetail != null }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasText("Review") and hasClickAction())
            .performScrollTo()
            .performClick()
        waitUntil { taskMovedToReview.get() && !viewModel.uiState.value.isBusy }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(RoutinesTestTags.KANBAN_COMMENT_INPUT)
            .performScrollTo()
            .performTextInput("Looks solid")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(RoutinesTestTags.KANBAN_COMMENT_SEND)
            .performScrollTo()
            .performClick()
        waitUntil { commentsAdded.contains("Looks solid") }
    }

    @Test
    fun routinesHub_omitsTopRefreshButton() {
        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true, animatePaletteTransition = false) {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, _, _, _ -> },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(RoutinesTestTags.REFRESH_BUTTON).assertDoesNotExist()
        composeTestRule.onNodeWithTag("${RoutinesTestTags.TAB_PREFIX}${RoutinesHubTab.CRON.name}").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${RoutinesTestTags.TAB_PREFIX}${RoutinesHubTab.KANBAN.name}").assertIsDisplayed()
    }

    private fun createWave4Dispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val method = request.method.orEmpty()
            val path = request.path.orEmpty()
            val body = request.body.readUtf8()
            receivedRestRequests.add(method to path)

            return when {
                path == "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"ws-ticket-w4"}""")
                path.startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(createWsListener())
                path.startsWith("/api/cron/jobs/job-1/pause") -> {
                    cronPausedRef.set(true)
                    jsonResponse("""{"id":"job-1","name":"Morning Digest","prompt":"Digest","schedule_display":"0 9 * * *","enabled":false,"state":"paused","deliver":"local","profile_name":"default"}""")
                }
                path.startsWith("/api/cron/jobs/job-1/trigger") -> {
                    jsonResponse("""{"id":"job-1","name":"Morning Digest","prompt":"Digest","schedule_display":"0 9 * * *","enabled":true,"state":"scheduled","deliver":"local","profile_name":"default"}""")
                }
                path.startsWith("/api/cron/jobs/job-1/runs") -> {
                    jsonResponse("""{"runs":[{"id":"local-cron-sess-99","source":"cron","title":"Morning Digest","preview":"All green","started_at":"2026-12-15T09:00:00Z","message_count":2,"tool_call_count":1,"model":"gpt-5"}],"limit":25}""")
                }
                method == "POST" && path.startsWith("/api/cron/jobs") -> {
                    val reqObj = HyloJson.parseToJsonElement(body).jsonObject
                    val name = reqObj["name"]?.jsonPrimitive?.content.orEmpty()
                    createdCronTitleRef.add(name)
                    jsonResponse("""{"id":"job-2","name":"$name","prompt":"Check dependencies","schedule_display":"every 1h","enabled":true,"state":"scheduled","deliver":"local","profile_name":"default"}""")
                }
                method == "GET" && path.startsWith("/api/cron/jobs") -> {
                    val paused = cronPausedRef.get()
                    val state = if (paused) "paused" else "scheduled"
                    jsonResponse("""[{"id":"job-1","name":"Morning Digest","prompt":"Digest","schedule_display":"0 9 * * *","enabled":${!paused},"state":"$state","deliver":"local","profile_name":"default"}]""")
                }
                path.startsWith("/api/cron/delivery-targets") -> {
                    jsonResponse("""{"targets":[{"id":"local","name":"Local","home_target_set":true},{"id":"inbox","name":"Inbox","home_target_set":true}]}""")
                }
                path.startsWith("/api/cron/blueprints/instantiate") -> {
                    jsonResponse("""{"id":"job-bp-1","name":"PR Triage","prompt":"Triage PRs","schedule_display":"0 10 * * *","enabled":true,"state":"scheduled","deliver":"inbox","profile_name":"default"}""")
                }
                path.startsWith("/api/cron/blueprints") -> {
                    jsonResponse("""{"blueprints":[{"key":"pr-triage","title":"PR Triage","description":"Daily PR summary","category":"GitHub","schedule":"0 10 * * *","scheduleHuman":"Daily 10:00","fields":[{"name":"repo","type":"text","label":"Repo","default":"owner/repo","optional":false}]}]}""")
                }
                path.startsWith("/api/plugins/kanban/boards") && method == "GET" -> {
                    jsonResponse("""{"boards":[{"slug":"default","name":"Main Board","is_current":true,"total":1}],"current":"default"}""")
                }
                path.startsWith("/api/plugins/kanban/workflow") -> {
                    jsonResponse("""{"columns":[{"key":"ready","label":"Ready","drag_target":true},{"key":"review","label":"Review","drag_target":true}],"manual":{"ready":["review","done"],"review":["ready","done"]},"archived":"archived"}""")
                }
                path.startsWith("/api/plugins/kanban/board") -> {
                    val status = if (taskMovedToReview.get()) "review" else "ready"
                    jsonResponse("""{"columns":[{"name":"ready","tasks":${if (status == "ready") """[{"id":"task-1","title":"Build Routines UI","status":"ready","assignee":"coder","priority":1,"comment_count":0}]""" else "[]"}},{"name":"review","tasks":${if (status == "review") """[{"id":"task-1","title":"Build Routines UI","status":"review","assignee":"coder","priority":1,"comment_count":${commentsAdded.size}}]""" else "[]"}}],"tenants":["default"],"assignees":["coder"],"latest_event_id":5,"now":1797299000}""")
                }
                path.startsWith("/api/plugins/kanban/tasks/task-1/comments") && method == "POST" -> {
                    val comment = HyloJson.parseToJsonElement(body).jsonObject["body"]?.jsonPrimitive?.content.orEmpty()
                    commentsAdded.add(comment)
                    jsonResponse("""{"ok":true}""")
                }
                path.startsWith("/api/plugins/kanban/tasks/task-1") && method == "GET" -> {
                    val commentsJson = commentsAdded.mapIndexed { idx, txt ->
                        """{"id":${idx + 1},"task_id":"task-1","author":"dashboard","body":"$txt","created_at":1797299001}"""
                    }.joinToString(",")
                    jsonResponse("""{"task":{"id":"task-1","title":"Build Routines UI","body":"Ship Wave 4","status":"${if (taskMovedToReview.get()) "review" else "ready"}","assignee":"coder","priority":1},"comments":[$commentsJson],"events":[],"runs":[]}""")
                }
                path.startsWith("/api/plugins/kanban/tasks/task-1") && method == "PATCH" -> {
                    val reqObj = HyloJson.parseToJsonElement(body).jsonObject
                    if (reqObj["status"]?.jsonPrimitive?.content == "review") {
                        taskMovedToReview.set(true)
                    }
                    jsonResponse("""{"task":{"id":"task-1","title":"Build Routines UI","status":"review","assignee":"coder","priority":1}}""")
                }
                path.startsWith("/api/plugins/kanban/tasks") && method == "POST" -> {
                    val title = HyloJson.parseToJsonElement(body).jsonObject["title"]?.jsonPrimitive?.content.orEmpty()
                    createdKanbanTasks.add(title)
                    jsonResponse("""{"task":{"id":"task-2","title":"$title","status":"todo","priority":0}}""")
                }
                path.startsWith("/api/plugins/kanban/dispatch") && method == "POST" -> {
                    jsonResponse("""{"spawned":[["task-1","coder","/tmp/ws"]],"promoted":[]}""")
                }
                else -> jsonResponse("""{"ok":true}""")
            }
        }
    }

    private fun createWsListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-w4","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text).jsonObject
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            receivedRpcMethods.add(method)
            val params = frame["params"] as? JsonObject ?: JsonObject(emptyMap())
            val custom = customRpcResponder?.invoke(webSocket, id, method, params)
            if (custom != null) {
                webSocket.send(custom)
                return
            }
            val resultJson = when (method) {
                GatewayMethods.CLIENT_HELLO -> """{"protocol_version":"hermes-gateway-v1","server_version":"0.9.0","capabilities":{"session_authority":true}}"""
                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST -> """{"profiles":[{"name":"default","is_default":true,"active":true}]}"""
                GatewayMethods.SESSION_LIST -> """{"sessions":[{"session_id":"sess-inbox-1","title":"Morning Digest","started_at":1797298900.0,"last_active_at":1797299000.0}],"scope":"stored"}"""
                GatewayMethods.INBOX_LIST -> """{"items":[{"session_id":"sess-inbox-1","job_id":"job-1","job_name":"Morning Digest","delivered_at":1797299000.0,"preview":"Everything passed.","unread":true,"running":false}],"unread_count":1}"""
                GatewayMethods.INBOX_READ -> """{"session_id":"sess-inbox-1","unread":false}"""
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
            val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
            shadowLooper.idle()
            if (predicate()) return
            shadowLooper.idleFor(java.time.Duration.ofMillis(25))
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun switchingPrimaryMachine_clearsStaleCronJobsAndRevealedTriggerSecrets() {
        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, _, _, _ -> },
                )
            }
        }
        waitUntil { viewModel.uiState.value.cronJobs.isNotEmpty() }

        // Simulate empty cron response on second machine -> old machine's cronJobs must be cleared
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/cron/jobs") -> jsonResponse("[]")
                    path.startsWith("/api/cron/delivery-targets") -> jsonResponse("""{"targets":[]}""")
                    path.startsWith("/api/triggers") -> jsonResponse("""{"triggers":[]}""")
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-routines-2",
                    displayName = "Host 2",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_797_305_000_000L,
                ),
            )
        }
        waitUntil {
            viewModel.uiState.value.machine?.machineId == "m-routines-2" &&
                viewModel.uiState.value.cronJobs.isEmpty()
        }
    }

    @Test
    fun gatewayInbox_stripPrefixGroupingAndArchiveHelpersWork() {
        assertEquals("Morning Digest", stripBotDisplayPrefix("[bot:ops] Morning Digest"))
        assertEquals("Plain Job", stripBotDisplayPrefix("Plain Job"))

        val e1 = GatewayInboxEntry(
            profileName = "ops",
            item = app.pixelmark.hylo.core.protocol.InboxItem(
                sessionId = "s-2",
                jobId = "j-1",
                jobName = "[bot:ops] Daily Check",
                deliveredAt = 200.0,
                unread = true,
            ),
            isArchived = false,
        )
        val e2 = GatewayInboxEntry(
            profileName = "ops",
            item = app.pixelmark.hylo.core.protocol.InboxItem(
                sessionId = "s-1",
                jobId = "j-1",
                jobName = "[bot:ops] Daily Check",
                deliveredAt = 100.0,
                unread = true,
            ),
            isArchived = false,
        )
        val rows = groupGatewayInboxEntries(
            entries = listOf(e1, e2),
            groupByJob = true,
            sortOrder = app.pixelmark.hylo.core.database.prefs.InboxSortOrder.NEWEST,
            expandedGroupIds = emptySet(),
        )
        assertEquals(1, rows.size)
        val grp = rows.single() as GatewayInboxFeedRow.JobGroup
        assertEquals("s-2", grp.latest.item.sessionId)
        assertEquals(listOf("s-1"), grp.otherRuns.map { it.item.sessionId })
        assertEquals(2, grp.unreadCount)
    }

    @Test
    fun gatewayInbox_multiProfileFanOutPartialFailureAndSessionsChangedLiveRefresh() {
        runBlocking {
            // Re-seed coder profile after setUp()'s initial PROFILES_LIST sync.
            database.agentProfileDao().upsert(
                AgentProfileEntity(
                    machineId = "m-w4",
                    profileName = "coder",
                    displayName = "Coder",
                    description = "Coder agent",
                    modelName = "gpt-5",
                    providerName = "openai",
                    seedColorArgb = AgentIdentityDefaults.JADE_CANOPY_ARGB,
                    shapeId = "CLOVER_4",
                    isActiveOnHost = false,
                    updatedAtEpochMs = 1_797_300_000_000L,
                ),
            )
        }
        val seenLimits = CopyOnWriteArrayList<Int>()
        val coderShouldFail = AtomicBoolean(false)
        val inboxListCalls = java.util.concurrent.atomic.AtomicInteger(0)
        customRpcResponder = { _, id, method, params ->
            when (method) {
                GatewayMethods.INBOX_LIST -> {
                    inboxListCalls.incrementAndGet()
                    params["limit"]?.jsonPrimitive?.content?.toIntOrNull()?.let(seenLimits::add)
                    val prof = params["profile"]?.jsonPrimitive?.content.orEmpty()
                    if (prof == "coder" && coderShouldFail.get()) {
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":-32603,"message":"profile offline"}}"""
                    } else if (prof == "coder") {
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"session_id":"s-cod-1","job_id":"j-cod","job_name":"Coder Job","delivered_at":200.0,"preview":"old","unread":true}],"unread_count":1}}"""
                    } else {
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"session_id":"s-def-1","job_id":"j-def","job_name":"Default Job","delivered_at":300.0,"preview":"fresh","unread":true}],"unread_count":1}}"""
                    }
                }
                GatewayMethods.SESSION_LIST ->
                    """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[{"session_id":"s-def-1","last_active_at":300.0},{"session_id":"s-cod-1","last_active_at":200.0}],"scope":"stored"}}"""
                else -> null
            }
        }

        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            sessionSummaryDao = database.sessionSummaryDao(),
        )
        val collector = engineScope.launch { viewModel.uiState.collect {} }
        try {
            waitUntil { viewModel.uiState.value.profiles.size == 2 }
            viewModel.selectTab(RoutinesHubTab.INBOX)
            waitUntil {
                viewModel.uiState.value.gatewayInboxEntries.map { it.item.sessionId }.toSet() == setOf("s-def-1", "s-cod-1")
            }
            assertTrue("Expected inbox.list limit=200", seenLimits.all { it == 200 })
            assertTrue(viewModel.uiState.value.failedInboxProfiles.isEmpty())

            // Fail only coder profile on subsequent refresh -> retain s-cod-1 and list coder in failedInboxProfiles
            coderShouldFail.set(true)
            val beforeCalls = inboxListCalls.get()
            trackedSockets.last().send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"sessions.changed","payload":{"profile":"default","reason":"archived"}}}""",
            )
            waitUntil(timeoutMs = 5_000L) {
                inboxListCalls.get() >= beforeCalls + 2 &&
                    viewModel.uiState.value.failedInboxProfiles == listOf("coder")
            }
            assertTrue(
                "Stale coder item must be retained on partial failure",
                viewModel.uiState.value.gatewayInboxEntries.any { it.item.sessionId == "s-cod-1" },
            )
            assertTrue(
                viewModel.uiState.value.gatewayInboxEntries.any { it.item.sessionId == "s-def-1" },
            )
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun gatewayInbox_twoWayArchiveRetriesConflictsSkipsRunningAndUndoes() {
        runBlocking {
            database.sessionSummaryDao().upsert(
                app.pixelmark.hylo.core.database.entity.SessionSummaryEntity(
                    machineId = "m-w4",
                    profileName = "default",
                    sessionId = "s-arch-1",
                    title = "Archivable",
                    preview = "",
                    lastReply = "",
                    model = "gpt-5",
                    isArchived = false,
                    updatedAtEpochMs = 1_000L,
                ),
            )
        }
        val mutateAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val inboxReadCalls = CopyOnWriteArrayList<String>()
        customRpcResponder = { _, id, method, params ->
            when (method) {
                GatewayMethods.INBOX_LIST -> {
                    val prof = params["profile"]?.jsonPrimitive?.content.orEmpty()
                    if (prof == "default") {
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"session_id":"s-arch-1","job_id":"j-1","job_name":"Nightly","delivered_at":200.0,"unread":true,"running":false},{"session_id":"s-run-1","job_id":"j-2","job_name":"Live","delivered_at":250.0,"unread":true,"running":true}],"unread_count":2}}"""
                    } else {
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[],"unread_count":0}}"""
                    }
                }
                GatewayMethods.SESSION_LIST ->
                    """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[{"session_id":"s-arch-1","last_active_at":200.0}],"scope":"stored"}}"""
                GatewayMethods.SESSION_MUTATE -> {
                    val n = mutateAttempts.incrementAndGet()
                    if (n <= 2) {
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4009,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":$n}}}"""
                    } else {
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-arch-1","operation":"archive","revision":$n,"archived":true}}"""
                    }
                }
                GatewayMethods.INBOX_READ -> {
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val readFlag = params["read"]?.jsonPrimitive?.content.orEmpty()
                    inboxReadCalls.add("$sid:$readFlag")
                    """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","unread":${readFlag == "false"}}}"""
                }
                else -> null
            }
        }

        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            sessionSummaryDao = database.sessionSummaryDao(),
        )
        val collector = engineScope.launch { viewModel.uiState.collect {} }
        try {
            viewModel.selectTab(RoutinesHubTab.INBOX)
            waitUntil { viewModel.uiState.value.gatewayInboxEntries.size == 2 }
            val runningEntry = viewModel.uiState.value.gatewayInboxEntries.first { it.item.sessionId == "s-run-1" }
            val archEntry = viewModel.uiState.value.gatewayInboxEntries.first { it.item.sessionId == "s-arch-1" }

            // Running entry must be skipped
            viewModel.archiveGatewayInboxEntries(listOf(runningEntry), archived = true)
            waitUntil { viewModel.uiState.value.gatewayInboxStatusMessage?.contains("Running") == true }
            assertEquals(0, mutateAttempts.get())

            // Archivable entry retries 2 revision_conflicts then succeeds, updates Room, marks read
            viewModel.archiveGatewayInboxEntries(listOf(archEntry), archived = true)
            waitUntil {
                viewModel.uiState.value.gatewayInboxStatusMessage == "Archived 1 session" &&
                    viewModel.uiState.value.canUndoGatewayInboxAction
            }
            assertEquals(3, mutateAttempts.get())
            assertTrue(inboxReadCalls.contains("s-arch-1:true"))
            runBlocking {
                assertEquals(true, database.sessionSummaryDao().getSession("m-w4", "default", "s-arch-1")?.isArchived)
            }

            // Undo restores both Room archived flag and unread state
            viewModel.undoLastGatewayInboxAction()
            waitUntil { viewModel.uiState.value.gatewayInboxStatusMessage == "Undone" }
            assertTrue(inboxReadCalls.contains("s-arch-1:false"))
            runBlocking {
                assertEquals(false, database.sessionSummaryDao().getSession("m-w4", "default", "s-arch-1")?.isArchived)
            }
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun gatewayInbox_threeTierArchivedInference_cacheListTruncationProbesAndCircuitBreakers() {
        runBlocking {
            // Tier 1 warm cache hit
            database.sessionSummaryDao().upsert(
                app.pixelmark.hylo.core.database.entity.SessionSummaryEntity(
                    machineId = "m-w4",
                    profileName = "default",
                    sessionId = "s-t1-arch",
                    title = "Cached Archived",
                    preview = "",
                    lastReply = "",
                    model = "gpt-5",
                    isArchived = true,
                    updatedAtEpochMs = 1_000L,
                ),
            )
            // Keep only default profile for deterministic probe counts
            database.agentProfileDao().deleteAllForMachine("m-w4")
            database.agentProfileDao().upsertAll(
                listOf(
                    AgentProfileEntity(
                        machineId = "m-w4",
                        profileName = "default",
                        displayName = "Default",
                        description = "Default agent",
                        modelName = "gpt-5",
                        providerName = "openai",
                        seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
                        shapeId = AgentIdentityDefaults.DEFAULT_SHAPE_ID,
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1_797_300_000_000L,
                    ),
                ),
            )
        }

        // Case A: truncated 200-row pinned-only session.list -> Tier 3 bounded at <=6 probes + 4000 profile strip
        val probeIds = CopyOnWriteArrayList<String>()
        val probeHasProfile = CopyOnWriteArrayList<Boolean>()
        val returnMethodNotFound = AtomicBoolean(false)
        val pinnedOnly200Json = (1..200).joinToString(",") { idx ->
            """{"session_id":"pinned-$idx","pinned":true,"last_active_at":99999.0}"""
        }
        val unknownItemsJson = (1..8).joinToString(",") { idx ->
            """{"session_id":"unk-$idx","job_id":"j-$idx","job_name":"Job $idx","delivered_at":500.0,"unread":false}"""
        }
        customRpcResponder = { _, id, method, params ->
            when (method) {
                GatewayMethods.INBOX_LIST ->
                    """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"session_id":"s-t1-arch","job_id":"j-t1","job_name":"T1","delivered_at":400.0,"unread":false},$unknownItemsJson],"unread_count":0}}"""
                GatewayMethods.SESSION_LIST -> {
                    assertEquals(200, params["limit"]?.jsonPrimitive?.content?.toIntOrNull())
                    assertEquals("stored", params["scope"]?.jsonPrimitive?.content)
                    assertEquals("true", params["picker"]?.jsonPrimitive?.content)
                    """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[$pinnedOnly200Json],"scope":"stored"}}"""
                }
                GatewayMethods.SESSION_INFO -> {
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val hasProfile = params.containsKey("profile")
                    if (returnMethodNotFound.get()) {
                        probeIds.add(sid)
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"Method not found"}}"""
                    } else if (hasProfile) {
                        probeHasProfile.add(true)
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4000,"message":"Extra inputs are not permitted"}}"""
                    } else {
                        probeIds.add(sid)
                        probeHasProfile.add(false)
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","archived":${sid == "unk-1"}}}"""
                    }
                }
                else -> null
            }
        }

        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            sessionSummaryDao = database.sessionSummaryDao(),
        )
        val collector = engineScope.launch { viewModel.uiState.collect {} }
        try {
            waitUntil { viewModel.uiState.value.profiles.size == 1 }
            viewModel.selectTab(RoutinesHubTab.INBOX)
            waitUntil { probeIds.size >= 6 }
            waitUntil {
                viewModel.uiState.value.gatewayInboxEntries.firstOrNull { it.item.sessionId == "unk-1" }?.isArchived == true
            }
            assertEquals("Tier 3 must cap at 6 session.info probes per refresh", 6, probeIds.size)
            assertEquals(true, viewModel.uiState.value.gatewayInboxEntries.first { it.item.sessionId == "s-t1-arch" }.isArchived)
            assertEquals(false, viewModel.uiState.value.gatewayInboxEntries.first { it.item.sessionId == "unk-2" }.isArchived)
            assertEquals("profile should only be sent once before 4000 fallback caches omitProfile", 1, probeHasProfile.count { it })

            // Case B: -32601 circuit breaker stops further session.info probes for this machine
            returnMethodNotFound.set(true)
            probeIds.clear()
            viewModel.refreshCurrentTab()
            waitUntil { probeIds.size == 1 }
            Thread.sleep(200L)
            assertEquals("Circuit breaker must halt probes after -32601", 1, probeIds.size)
        } finally {
            collector.cancel()
        }
    }
}
