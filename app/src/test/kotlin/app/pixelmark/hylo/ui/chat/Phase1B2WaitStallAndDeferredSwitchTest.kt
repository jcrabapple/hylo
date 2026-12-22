package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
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
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class Phase1B2WaitStallAndDeferredSwitchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var genUiRepo: GenUiBoardRepository
    private lateinit var genUiRegistry: GenUiLivingBoardRegistry
    private lateinit var vm: ChatThreadViewModel
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val activeSocketRef = AtomicReference<WebSocket?>(null)
    private val recordedRpcs = CopyOnWriteArrayList<Pair<String, JsonObject>>()
    private val fakeClockMs = AtomicLong(1_000L)
    private val mutateCount = AtomicInteger(0)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                activeSocketRef.set(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                recordedRpcs += method to frame
                when (method) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-b2","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                    GatewayMethods.SESSION_RESUME -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-b2","stored_session_id":"sess-b2","running":false,"revision":1,"execution_generation":1,"info":{"title":"B2 Chat","model":"openai/gpt-4o","provider":"openai"}}}""",
                    )
                    GatewayMethods.SESSION_TRANSCRIPT -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"rows":[],"running":false}}""",
                    )
                    GatewayMethods.SESSION_INTERRUPT -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"ok":true}}""",
                    )
                    GatewayMethods.SESSION_MUTATE -> {
                        val seq = mutateCount.incrementAndGet()
                        val params = frame["params"]?.jsonObject
                        val op = params?.get("operation")?.jsonPrimitive?.contentOrNull
                        val payload = params?.get("payload")?.jsonObject
                        val model = payload?.get("model")?.jsonPrimitive?.contentOrNull
                        val effort = payload?.get("effort")?.jsonPrimitive?.contentOrNull
                        if (op == "reasoning") {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"status":"applied","revision":${seq + 1},"execution_generation":1,"effort":${effort?.let { "\"$it\"" } ?: "null"}}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"status":"applied","revision":${seq + 1},"execution_generation":1,"model":"${model ?: "openai/gpt-4o"}","provider":"anthropic"}}""",
                            )
                        }
                    }
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_b2","ttl_seconds":30}""")
                request.path == "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                request.path?.startsWith("/api/config") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"fallback_providers":[{"provider":"anthropic","model":"claude-sonnet-4-5"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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
        )
        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-b2",
                    displayName = "B2 Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            vault.saveNativeTokens("m-b2", "at_b2", "rt_b2")
        }
        genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        genUiRegistry = GenUiLivingBoardRegistry()
        vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            restClient = restClient,
            clockMs = { fakeClockMs.get() },
            waitStallThresholdSeconds = 60,
            waitTickIntervalMs = 20L,
        )
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        trackedSockets.forEach { runCatching { it.close(1000, "tearDown") } }
        collectorScope.cancel()
        vm.viewModelScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
        if (!predicate()) throw AssertionError("Timed out waiting for: $description")
    }

    private fun connectAndOpenSession(): WebSocket {
        sessionEngine.connect("m-b2")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
        vm.openExistingSession("m-b2", "default", "sess-b2", fallbackTitle = "B2 Chat", fallbackModel = "openai/gpt-4o")
        awaitCondition("session loaded and fallbacks fetched") {
            vm.uiState.value.activeSessionId == "sess-b2" &&
                !vm.uiState.value.isLoadingTranscript &&
                vm.uiState.value.nextFallbackCandidate != null
        }
        return activeSocketRef.get()!!
    }

    private fun sendEvent(ws: WebSocket, type: String, payloadJson: String, sessionId: String = "sess-b2") {
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"$type","session_id":"$sessionId","payload":$payloadJson}}""",
        )
    }

    @Test
    fun waitTimer_ticksStallsAndClearsOnFirstDeltaOrReasoningOrTool() {
        val ws = connectAndOpenSession()
        fakeClockMs.set(10_000L)
        sendEvent(ws, "message.start", """{"turn_id":"t1"}""")
        awaitCondition("wait started at 0s") {
            vm.uiState.value.isRunning && vm.uiState.value.waitElapsedSeconds != null
        }

        fakeClockMs.set(24_000L)
        awaitCondition("wait shows 14s") {
            vm.uiState.value.waitElapsedSeconds == 14 && !vm.uiState.value.isTurnStalled
        }

        fakeClockMs.set(71_000L)
        awaitCondition("stall surfaced at >= 60s") {
            vm.uiState.value.isTurnStalled
        }

        sendEvent(ws, "message.delta", """{"turn_id":"t1","text":"Hello"}""")
        awaitCondition("first delta clears wait and stall") {
            vm.uiState.value.waitElapsedSeconds == null && !vm.uiState.value.isTurnStalled
        }

        // Next turn: reasoning clears wait state too.
        fakeClockMs.set(80_000L)
        sendEvent(ws, "message.complete", """{"turn_id":"t1","text":"Hello"}""")
        awaitCondition("turn 1 settled") { !vm.uiState.value.isRunning }

        sendEvent(ws, "message.start", """{"turn_id":"t2"}""")
        awaitCondition("turn 2 waiting") { vm.uiState.value.waitElapsedSeconds != null }
        sendEvent(ws, "reasoning.delta", """{"turn_id":"t2","text":"Thinking..."}""")
        awaitCondition("reasoning clears wait state") { vm.uiState.value.waitElapsedSeconds == null }

        // Next turn: tool.start clears wait state.
        sendEvent(ws, "message.complete", """{"turn_id":"t2","text":"Done"}""")
        awaitCondition("turn 2 settled") { !vm.uiState.value.isRunning }
        sendEvent(ws, "message.start", """{"turn_id":"t3"}""")
        awaitCondition("turn 3 waiting") { vm.uiState.value.waitElapsedSeconds != null }
        sendEvent(ws, "tool.start", """{"tool_id":"tc1","name":"terminal","args":{}}""")
        awaitCondition("tool.start clears wait state") { vm.uiState.value.waitElapsedSeconds == null }
    }

    @Test
    fun stallGuard_pausesDuringPendingApprovalAndClearsOnStop() {
        val ws = connectAndOpenSession()
        fakeClockMs.set(10_000L)
        sendEvent(ws, "message.start", """{"turn_id":"t1"}""")
        awaitCondition("wait started") { vm.uiState.value.waitElapsedSeconds != null }

        // Emit an approval server_request so the stall clock must pause.
        ws.send(
            """{"jsonrpc":"2.0","id":"srq-1","method":"approval","params":{"session_id":"sess-b2","command":"echo hi"}}""",
        )
        awaitCondition("approval queued") {
            sessionEngine.pendingServerRequests.value.any { it.id == "srq-1" }
        }

        // Advance past 60s while waiting on approval and let multiple wait-timer ticks run.
        fakeClockMs.set(95_000L)
        repeat(5) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
            Thread.sleep(10L)
        }
        assertFalse("Must not mark stalled while awaiting approval", vm.uiState.value.isTurnStalled)

        vm.stopTurn()
        awaitCondition("stop clears wait state") {
            vm.uiState.value.waitElapsedSeconds == null && !vm.uiState.value.isTurnStalled
        }
    }

    @Test
    fun queuedModelAndReasoningSwitch_waitsForMessageCompleteAndFiresOnce() {
        val ws = connectAndOpenSession()
        recordedRpcs.clear()

        sendEvent(ws, "message.start", """{"turn_id":"t1"}""")
        awaitCondition("turn running") { vm.uiState.value.isRunning }

        vm.selectSessionModel(modelId = "claude-sonnet-4-5", providerSlug = "anthropic")
        vm.selectReasoningEffort("high")

        awaitCondition("deferred switch queued") {
            vm.uiState.value.pendingDeferredSwitch?.modelId == "claude-sonnet-4-5" &&
                vm.uiState.value.pendingDeferredSwitch?.reasoningEffort == "high"
        }
        assertEquals(
            "Must NOT send session.mutate while turn is running",
            0,
            recordedRpcs.count { it.first == GatewayMethods.SESSION_MUTATE },
        )

        // Complete the turn: queued model & reasoning switches should fire exactly once each.
        sendEvent(ws, "message.complete", """{"turn_id":"t1","text":"Finished"}""")
        awaitCondition("deferred switches dispatched once") {
            recordedRpcs.count { it.first == GatewayMethods.SESSION_MUTATE } == 2 &&
                vm.uiState.value.pendingDeferredSwitch == null &&
                vm.uiState.value.modelLabel == "claude-sonnet-4-5" &&
                vm.uiState.value.reasoningEffort == "high"
        }

        // Duplicate message.complete must not re-fire mutations.
        sendEvent(ws, "message.complete", """{"turn_id":"t1","text":"Finished"}""")
        Thread.sleep(80L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, recordedRpcs.count { it.first == GatewayMethods.SESSION_MUTATE })

        // Verify stopTurn clears queued switch without sending RPC.
        recordedRpcs.clear()
        sendEvent(ws, "message.start", """{"turn_id":"t2"}""")
        awaitCondition("turn 2 running") { vm.uiState.value.isRunning }
        vm.selectSessionModel(modelId = "gemini-3-pro", providerSlug = "google")
        awaitCondition("turn 2 deferred switch queued") {
            vm.uiState.value.pendingDeferredSwitch?.modelId == "gemini-3-pro"
        }
        vm.stopTurn()
        awaitCondition("stopTurn clears deferred switch") {
            vm.uiState.value.pendingDeferredSwitch == null
        }
        Thread.sleep(60L)
        assertEquals(0, recordedRpcs.count { it.first == GatewayMethods.SESSION_MUTATE })
    }

    @Test
    fun tryFallbackModelNow_bypassesQueueInterruptsAndSwitchesImmediately() {
        val ws = connectAndOpenSession()
        recordedRpcs.clear()
        fakeClockMs.set(1_000L)
        sendEvent(ws, "message.start", """{"turn_id":"t1"}""")
        awaitCondition("turn running") { vm.uiState.value.isRunning }
        fakeClockMs.set(70_000L)
        awaitCondition("turn stalled") { vm.uiState.value.isTurnStalled }

        val triggered = vm.tryFallbackModelNow()
        assertTrue(triggered)

        awaitCondition("interrupt and immediate model switch dispatched") {
            recordedRpcs.any { it.first == GatewayMethods.SESSION_INTERRUPT } &&
                recordedRpcs.any { it.first == GatewayMethods.SESSION_MUTATE } &&
                vm.uiState.value.modelLabel == "claude-sonnet-4-5" &&
                !vm.uiState.value.isTurnStalled &&
                vm.uiState.value.waitElapsedSeconds == null
        }
    }

    @Test
    fun chatThreadScreen_rendersWaitRailStallActionsAndDismissibleQueuedSwitchChip() {
        var fallbackClicked = false
        var dismissed = false
        val state = ChatThreadUiState(
            machineId = "m-b2",
            profileName = "default",
            activeSessionId = "sess-b2",
            sessionTitle = "B2 Chat",
            modelLabel = "openai/gpt-4o",
            connectionStatus = ConnectionStatus.Connected("m-b2"),
            isRunning = true,
            waitElapsedSeconds = 65,
            isTurnStalled = true,
            fallbackCandidates = listOf(FallbackModelCandidate("claude-sonnet-4-5", "anthropic")),
            pendingDeferredSwitch = PendingDeferredSwitch(modelId = "claude-sonnet-4-5", providerSlug = "anthropic"),
        )
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ChatThreadScreen(
                    uiState = state,
                    genUiRepository = genUiRepo,
                    genUiLivingRegistry = genUiRegistry,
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
                    onTryFallbackModel = {
                        fallbackClicked = true
                        true
                    },
                    onClearPendingDeferredSwitch = { dismissed = true },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_WAIT_STATUS_RAIL).assertIsDisplayed()
        composeTestRule.onNode(
            hasText("Waiting for model… 65s") and hasAnyAncestor(hasTestTag(ChatTestTags.CHAT_WAIT_STATUS_RAIL)),
        ).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_STALL_FALLBACK_BUTTON).assertIsDisplayed().performClick()
        assertTrue(fallbackClicked)
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_STALL_SWITCH_MODEL_BUTTON).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_SWITCH_CHIP).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_SWITCH_DISMISS).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun twoStepModelEffortSheet_opensDirectlyOnModelStepAndShowsQueuedChip() {
        var dismissed = false
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                TwoStepModelEffortSheet(
                    profileName = "default",
                    currentModel = "openai/gpt-4o",
                    activeProviderSlug = "openai",
                    currentModelCapabilities = null,
                    currentReasoningEffort = "",
                    currentReasoningWire = "",
                    availableReasoningEfforts = null,
                    isSwitchingReasoning = false,
                    providers = listOf(
                        ModelOptionProvider(
                            slug = "anthropic",
                            name = "Anthropic",
                            models = listOf("claude-sonnet-4-5"),
                            isCurrent = true,
                            authenticated = true,
                        ),
                    ),
                    isLoading = false,
                    isSwitching = false,
                    initialOpenModelStep = true,
                    pendingDeferredSwitch = PendingDeferredSwitch(modelId = "claude-sonnet-4-5", providerSlug = "anthropic"),
                    onDismissDeferredSwitch = { dismissed = true },
                    onRefresh = {},
                    onSelectModel = { _, _ -> },
                    onSelectReasoningEffort = {},
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_SEARCH).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_SWITCH_CHIP).assertIsDisplayed()
        composeTestRule.onNodeWithText("Switches to claude-sonnet-4-5 after this reply").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_SWITCH_DISMISS).performClick()
        assertTrue(dismissed)
    }
}
