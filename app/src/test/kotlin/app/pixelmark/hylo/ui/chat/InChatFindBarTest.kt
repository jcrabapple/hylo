package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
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
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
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
import app.pixelmark.hylo.core.protocol.TranscriptMessage
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class InChatFindBarTest {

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
    private val createdVms = mutableListOf<ChatThreadViewModel>()
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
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
                if (rpcHandlerRef.get()?.invoke(webSocket, frame) == true) return
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-find","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_find","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-find",
                displayName = "Find Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            vault.saveNativeTokens(
                machineId = machine.machineId,
                accessToken = "at_find",
                refreshToken = "rt_find",
            )
        }

        genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        genUiRegistry = GenUiLivingBoardRegistry()
    }

    private fun newThreadVm(): ChatThreadViewModel {
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        createdVms += vm
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return vm
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        collectorScope.cancel()
        createdVms.forEach { it.viewModelScope.cancel() }
        createdVms.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25L))
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) {
            throw AssertionError("Timed out waiting for: $description")
        }
    }

    private fun connectAndAwait() {
        sessionEngine.connect("m-find")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
    }

    @Test
    fun computeTimelineFindMatches_matchesCaseInsensitiveAcrossUserAndAssistant() {
        val timeline = listOf(
            TimelineItem.UserMessage(
                itemKey = "u_1",
                text = "Check the AUTH token and auth refresh flow.",
                rowId = 10L,
            ),
            TimelineItem.AssistantTurn(
                itemKey = "a_1",
                turnId = "t_1",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "p_1",
                        segmentIndex = 0,
                        rawText = "No match here.",
                        isSealed = true,
                    ),
                ),
            ),
            TimelineItem.AssistantTurn(
                itemKey = "a_2",
                turnId = "t_2",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "p_2",
                        segmentIndex = 0,
                        rawText = "Auth middleware validates JWTs.",
                        isSealed = true,
                    ),
                ),
            ),
        )

        val messageIds = computeTimelineMessageIds(timeline)
        assertTrue(computeTimelineFindMatches(timeline, "   ", messageIds).isEmpty())

        val matches = computeTimelineFindMatches(timeline, "auth", messageIds)
        assertEquals(3, matches.size)
        assertEquals("u_1", matches[0].itemKey)
        assertEquals(10L, matches[0].rowId)
        assertEquals(0, matches[0].occurrenceIndexInItem)
        assertNotNull(matches[0].messageId)
        assertEquals("u_1", matches[1].itemKey)
        assertEquals(1, matches[1].occurrenceIndexInItem)
        assertEquals("a_2", matches[2].itemKey)
        assertEquals(0, matches[2].occurrenceIndexInItem)
    }

    @Test
    fun computeTimelineFindMatches_scansReasoningAndToolOutputsWithMonotonicIndices() {
        val timeline = listOf(
            TimelineItem.AssistantTurn(
                itemKey = "a_tools",
                turnId = "t_tools",
                reasoning = "Need to inspect deploy_token before running deploy script.",
                parts = listOf(
                    AssistantTurnPart.ToolGroup(
                        partId = "tg_1",
                        tools = listOf(
                            ToolCallItem(
                                id = "tc_1",
                                name = "deploy_cli",
                                argSummary = "--env=deploy",
                                inputText = "run deploy check",
                                outputPreview = "preview ignored because fullOutput exists",
                                fullOutput = "deploy succeeded cleanly",
                                inlineDiff = "+deploy_version=2",
                                rowId = 42L,
                            ),
                            ToolCallItem(
                                id = "tc_2",
                                name = "shell",
                                outputPreview = "secondary deploy output",
                                rowId = 43L,
                            ),
                        ),
                    ),
                    AssistantTurnPart.ProseSegment(
                        partId = "p_after",
                        segmentIndex = 0,
                        rawText = "Finished deploy verification.",
                        isSealed = true,
                    ),
                ),
            ),
        )

        val messageIds = computeTimelineMessageIds(timeline)
        val matches = computeTimelineFindMatches(timeline, "deploy", messageIds)

        // Expected order within item a_tools:
        // 0, 1: reasoning ("deploy_token", "deploy script")
        // 2: tc_1.name ("deploy_cli")
        // 3: tc_1.argSummary ("--env=deploy")
        // 4: tc_1.inputText ("run deploy check")
        // 5: tc_1.effectiveOutput (uses fullOutput "deploy succeeded cleanly", NOT outputPreview)
        // 6: tc_1.inlineDiff ("+deploy_version=2")
        // 7: tc_2.effectiveOutput (falls back to outputPreview "secondary deploy output")
        // 8: prose ("Finished deploy verification.")
        assertEquals(9, matches.size)
        assertEquals((0 until 9).toList(), matches.map { it.occurrenceIndexInItem })
        assertTrue(matches.all { it.itemKey == "a_tools" })
        assertEquals(null, matches[0].rowId)
        assertEquals(null, matches[1].rowId)
        assertEquals(42L, matches[2].rowId)
        assertEquals(42L, matches[6].rowId)
        assertEquals(43L, matches[7].rowId)
        assertEquals(null, matches[8].rowId)
    }

    @Test
    fun resolveAnchoredFindMatchIndex_keepsFocusedMatchWhenOlderPagesPrepend() {
        val before = listOf(
            ChatFindMatch(itemKey = "u_10", messageId = "msg_10", rowId = 10L, occurrenceIndexInItem = 0),
            ChatFindMatch(itemKey = "a_11", messageId = "msg_11", rowId = 11L, occurrenceIndexInItem = 0),
        )
        val afterPrepend = listOf(
            ChatFindMatch(itemKey = "u_1", messageId = "msg_1", rowId = 1L, occurrenceIndexInItem = 0),
            ChatFindMatch(itemKey = "a_2", messageId = "msg_2", rowId = 2L, occurrenceIndexInItem = 0),
            ChatFindMatch(itemKey = "u_10", messageId = "msg_10", rowId = 10L, occurrenceIndexInItem = 0),
            ChatFindMatch(itemKey = "a_11", messageId = "msg_11", rowId = 11L, occurrenceIndexInItem = 0),
        )

        assertEquals(2, resolveAnchoredFindMatchIndex(before, 0, afterPrepend))
        assertEquals(-1, resolveAnchoredFindMatchIndex(before, 0, emptyList()))
    }

    @Test
    fun applyFindHighlights_preservesExistingSpansAndMarksAllMatches() {
        val base = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append("Auth")
            }
            append(" token and auth key")
        }
        val highlight = SpanStyle(background = Color.Yellow, color = Color.Black)

        val highlighted = applyFindHighlights(base, "auth", highlight)
        assertEquals("Auth token and auth key", highlighted.text)
        // Original bold span (0..4) + 2 highlight spans (0..4 and 15..19)
        assertTrue(highlighted.spanStyles.any { it.start == 0 && it.end == 4 && it.item.fontWeight == FontWeight.Bold })
        assertTrue(highlighted.spanStyles.any { it.start == 0 && it.end == 4 && it.item.background == Color.Yellow })
        assertTrue(highlighted.spanStyles.any { it.start == 15 && it.end == 19 && it.item.background == Color.Yellow })
    }

    @Test
    fun viewModel_findDebouncesNavigatesWithWrapAroundAndClosesCleanly() {
        val vm = newThreadVm()
        val snapshot = CanonicalSnapshot(
            sessionId = "sess-find-nav",
            storedSessionId = "sess-find-nav",
            info = CanonicalSnapshotInfo(title = "Auth Audit"),
            messages = listOf(
                TranscriptMessage(role = "user", text = "First auth question", rowId = 1L),
                TranscriptMessage(role = "assistant", text = "Unrelated reply", rowId = 2L),
                TranscriptMessage(role = "user", text = "Second auth follow-up", rowId = 3L),
                TranscriptMessage(role = "assistant", text = "Third AUTH answer", rowId = 4L),
            ),
        )
        vm.openCreatedSession("m-find", "default", snapshot)
        awaitCondition("timeline loaded") { vm.uiState.value.timeline.size == 4 }

        vm.openFindBar()
        awaitCondition("find bar open") { vm.uiState.value.isFindBarOpen }

        vm.updateFindQuery("auth")
        awaitCondition("find query reflected") { vm.uiState.value.findQuery == "auth" }
        // Wait for 150ms debounce to commit and select newest match (index 2 of 3)
        awaitCondition("find matches computed after debounce") {
            vm.uiState.value.findCommittedQuery == "auth" &&
                vm.uiState.value.findMatchCount == 3
        }
        assertEquals(2, vm.uiState.value.findActiveMatchIndex)
        assertEquals("3 of 3", vm.uiState.value.findCounterLabel)
        assertNotNull(vm.uiState.value.pendingScrollToMessageId)

        // Step previous -> 2 of 3, then 1 of 3, then wrap to 3 of 3
        vm.stepToPreviousFindMatch()
        awaitCondition("step prev to index 1") { vm.uiState.value.findActiveMatchIndex == 1 }
        assertEquals("2 of 3", vm.uiState.value.findCounterLabel)

        vm.stepToPreviousFindMatch()
        awaitCondition("step prev to index 0") { vm.uiState.value.findActiveMatchIndex == 0 }
        assertEquals("1 of 3", vm.uiState.value.findCounterLabel)

        vm.stepToPreviousFindMatch()
        awaitCondition("step prev wraps to index 2") { vm.uiState.value.findActiveMatchIndex == 2 }

        // Step next -> wraps to 1 of 3
        vm.stepToNextFindMatch()
        awaitCondition("step next wraps to index 0") { vm.uiState.value.findActiveMatchIndex == 0 }
        assertEquals("1 of 3", vm.uiState.value.findCounterLabel)

        // Closing resets all find state
        vm.closeFindBar()
        awaitCondition("find bar closed") { !vm.uiState.value.isFindBarOpen }
        val closed = vm.uiState.value
        assertEquals("", closed.findQuery)
        assertEquals("", closed.findCommittedQuery)
        assertTrue(closed.findMatches.isEmpty())
        assertEquals(-1, closed.findActiveMatchIndex)
    }

    @Test
    fun viewModel_handedOffQueryAutoLoadsOlderPagesAndStopsEarlyOnMatch() {
        val vm = newThreadVm()
        connectAndAwait()
        val olderPagesLoaded = AtomicInteger(0)

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-handoff","stored_session_id":"sess-handoff","running":false,"authority_epoch":1,"execution_generation":1,"info":{"title":"Gateway Logs"}}}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val cursor = (frame["params"]?.jsonObject?.get("cursor") as? JsonPrimitive)?.contentOrNull
                    when (cursor) {
                        null -> ws.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-handoff","rows":[{"row_kind":"message","role":"user","text":"Latest turn without keyword","row_id":30}],"next_cursor":"c-page-1","reset":false}}""",
                        )
                        "c-page-1" -> {
                            olderPagesLoaded.incrementAndGet()
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-handoff","rows":[{"row_kind":"message","role":"assistant","text":"Still no match on page 1","row_id":20}],"next_cursor":"c-page-2","reset":false}}""",
                            )
                        }
                        "c-page-2" -> {
                            olderPagesLoaded.incrementAndGet()
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-handoff","rows":[{"row_kind":"message","role":"assistant","text":"Found deployment rollback details here","row_id":10}],"next_cursor":"c-page-3","reset":false}}""",
                            )
                        }
                        else -> {
                            olderPagesLoaded.incrementAndGet()
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-handoff","rows":[{"row_kind":"message","role":"user","text":"Should not be fetched automatically","row_id":1}],"next_cursor":null,"reset":false}}""",
                            )
                        }
                    }
                    true
                }
                else -> false
            }
        }

        vm.openExistingSession("m-find", "default", "sess-handoff", initialFindQuery = "rollback")
        awaitCondition("auto-load found match on page 2 and stopped early") {
            val state = vm.uiState.value
            state.isFindBarOpen &&
                !state.isAutoSearchingOlderForFind &&
                state.findMatchCount == 1 &&
                state.findActiveMatch?.messageId != null
        }

        assertEquals(2, olderPagesLoaded.get())
        assertEquals("c-page-3", vm.uiState.value.nextTranscriptCursor)
        assertEquals("1 of 1", vm.uiState.value.findCounterLabel)
        assertEquals(vm.uiState.value.findActiveMatch?.messageId, vm.uiState.value.pendingScrollToMessageId)
    }

    @Test
    fun viewModel_handedOffQueryCapsAutoLoadAtFiveOlderPagesAndManualLoadAnchorsMatch() {
        val vm = newThreadVm()
        connectAndAwait()
        val olderPagesLoaded = AtomicInteger(0)

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-cap","stored_session_id":"sess-cap","running":false,"authority_epoch":1,"execution_generation":1,"info":{"title":"Deep History"}}}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val cursor = (frame["params"]?.jsonObject?.get("cursor") as? JsonPrimitive)?.contentOrNull
                    if (cursor == null) {
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-cap","rows":[{"row_kind":"message","role":"user","text":"Recent message","row_id":100}],"next_cursor":"page-1","reset":false}}""",
                        )
                    } else {
                        val pageNum = cursor.removePrefix("page-").toInt()
                        olderPagesLoaded.incrementAndGet()
                        val next = if (pageNum < 8) "\"page-${pageNum + 1}\"" else "null"
                        val text = if (pageNum == 6) "Needle finally on page 6" else "Nothing on page $pageNum"
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-cap","rows":[{"row_kind":"message","role":"assistant","text":"$text","row_id":${100 - pageNum * 10}}],"next_cursor":$next,"reset":false}}""",
                        )
                    }
                    true
                }
                else -> false
            }
        }

        vm.openExistingSession("m-find", "default", "sess-cap", initialFindQuery = "needle")
        awaitCondition("auto-load capped at 5 pages") {
            val state = vm.uiState.value
            state.activeSessionId == "sess-cap" &&
                state.isFindBarOpen &&
                !state.isLoadingTranscript &&
                !state.isAutoSearchingOlderForFind &&
                olderPagesLoaded.get() == ChatThreadViewModel.MAX_FIND_AUTO_LOAD_OLDER_PAGES
        }

        assertEquals(0, vm.uiState.value.findMatchCount)
        assertEquals("page-6", vm.uiState.value.nextTranscriptCursor)

        // Manual "Load older matches" loads page 6 and finds the match
        vm.loadOlderTranscript()
        awaitCondition("manual load older finds match on page 6") {
            vm.uiState.value.findMatchCount == 1 && !vm.uiState.value.isLoadingOlderTranscript
        }
        val anchoredKey = vm.uiState.value.findActiveMatchItemKey
        assertNotNull(anchoredKey)

        // Loading one more older page keeps the focused match anchored
        vm.loadOlderTranscript()
        awaitCondition("page 7 loaded") {
            olderPagesLoaded.get() == 7 && !vm.uiState.value.isLoadingOlderTranscript
        }
        assertEquals(anchoredKey, vm.uiState.value.findActiveMatchItemKey)
    }

    @Test
    fun chatsHubScreen_forwardsActiveSearchQueryOnSessionTap() {
        var openedSessionId: String? = null
        var forwardedQuery: String? = "UNSET"
        val session = SessionSummaryEntity(
            machineId = "m-find",
            profileName = "default",
            sessionId = "sess-search-hit",
            title = "Gateway Auth Debug",
            preview = "Discussed OAuth token refresh",
            lastReply = "Refresh tokens rotate on expiry.",
            model = "claude-sonnet-4",
            source = "mobile",
            messageCount = 12,
            updatedAtEpochMs = 1_700_000_000_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatsHubScreen(
                    uiState = ChatsHubUiState(
                        machineId = "m-find",
                        searchQuery = "  token refresh  ",
                        sessions = listOf(session),
                    ),
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onOpenSessionWithQuery = { summary, query ->
                        openedSessionId = summary.sessionId
                        forwardedQuery = query
                    },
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

        composeTestRule.onNodeWithText("Gateway Auth Debug").assertIsDisplayed().performClick()
        assertEquals("sess-search-hit", openedSessionId)
        assertEquals("token refresh", forwardedQuery)
    }

    @Test
    fun chatThreadScreen_overflowMenuOpensFindBarAndWiresControls() {
        var findOpen by mutableStateOf(false)
        var prevClicks = 0
        var nextClicks = 0
        var loadOlderClicks = 0

        val matches = listOf(
            ChatFindMatch(itemKey = "u_1", messageId = "m_1", rowId = 1L, occurrenceIndexInItem = 0),
            ChatFindMatch(itemKey = "a_1", messageId = "m_2", rowId = 2L, occurrenceIndexInItem = 0),
            ChatFindMatch(itemKey = "a_2", messageId = "m_3", rowId = 3L, occurrenceIndexInItem = 0),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-find",
                        profileName = "default",
                        activeSessionId = "sess-ui",
                        nextTranscriptCursor = "cursor-older",
                        isFindBarOpen = findOpen,
                        findQuery = if (findOpen) "token" else "",
                        findCommittedQuery = if (findOpen) "token" else "",
                        findMatches = if (findOpen) matches else emptyList(),
                        findActiveMatchIndex = if (findOpen) 1 else -1,
                        timeline = listOf(
                            TimelineItem.UserMessage(itemKey = "u_1", text = "Rotate token please", rowId = 1L),
                            TimelineItem.AssistantTurn(
                                itemKey = "a_1",
                                turnId = "t_1",
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p_1",
                                        segmentIndex = 0,
                                        rawText = "Here is the updated **token** workflow.",
                                        isSealed = true,
                                    ),
                                ),
                            ),
                        ),
                    ),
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
                    onLoadOlderTranscript = { loadOlderClicks++ },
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
                    onOpenFindBar = { findOpen = true },
                    onCloseFindBar = { findOpen = false },
                    onFindQueryChanged = {},
                    onPreviousFindMatch = { prevClicks++ },
                    onNextFindMatch = { nextClicks++ },
                )
            }
        }

        // Open overflow menu and tap "Find in chat"
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_BAR).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_FIND_IN_CHAT).assertIsDisplayed().performClick()

        // Docked find bar is visible with counter, navigation buttons, and Load older matches pill
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_BAR).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_COUNTER).assertTextEquals("2 of 3")
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_PREV_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_NEXT_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_LOAD_OLDER_BUTTON).assertIsDisplayed().performClick()

        assertEquals(1, prevClicks)
        assertEquals(1, nextClicks)
        assertEquals(1, loadOlderClicks)

        // Closing hides the find bar
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_CLOSE_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_BAR).assertDoesNotExist()
    }
}
