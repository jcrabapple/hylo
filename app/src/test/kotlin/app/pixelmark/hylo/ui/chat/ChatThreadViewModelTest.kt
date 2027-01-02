package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.CanonicalPendingAdmission
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatThreadViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var genUiRepo: GenUiBoardRepository
    private lateinit var genUiRegistry: GenUiLivingBoardRegistry
    private lateinit var vm: ChatThreadViewModel
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
                if (rpcHandlerRef.get()?.invoke(webSocket, frame) == true) return
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-vm","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_vm","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-vm",
                displayName = "VM Host",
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
                accessToken = "at_vm",
                refreshToken = "rt_vm",
            )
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
        )
        // Keep WhileSubscribed uiState active for tests that inspect vm.uiState.value directly.
        collectorScope.launch {
            vm.uiState.collect { }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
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
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) {
            throw AssertionError("Timed out waiting for: $description")
        }
    }

    private fun connectAndAwait() {
        sessionEngine.connect("m-vm")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
    }

    private fun snapshot(sessionId: String, running: Boolean = false) = CanonicalSnapshot(
        sessionId = sessionId,
        storedSessionId = sessionId,
        running = running,
        authorityEpoch = 1L,
        executionGeneration = 1L,
        info = CanonicalSnapshotInfo(title = "Chat $sessionId"),
    )

    @Test
    fun switchingSessionsMidFlight_dropsStaleLoadOlderTranscriptAndSteerResponses() {
        connectAndAwait()

        val initialLoadDone = CountDownLatch(1)
        val transcriptStarted = CountDownLatch(1)
        val transcriptRelease = CountDownLatch(1)
        val steerStarted = CountDownLatch(1)
        val steerRelease = CountDownLatch(1)

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-1","stored_session_id":"sess-1","running":true,"authority_epoch":1,"execution_generation":1,"info":{"title":"Chat sess-1"}}}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val params = frame["params"]?.jsonObject
                    val cursor = (params?.get("cursor") as? JsonPrimitive)?.contentOrNull
                    if (cursor == null) {
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-1","rows":[{"row_kind":"message","role":"user","text":"Recent sess-1","row_id":200}],"next_cursor":"c-page-1","reset":false}}""",
                        )
                        initialLoadDone.countDown()
                    } else {
                        Thread {
                            transcriptStarted.countDown()
                            transcriptRelease.await(3, TimeUnit.SECONDS)
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-1","rows":[{"row_kind":"message","role":"user","text":"Stale older from sess-1","row_id":100}],"next_cursor":null,"reset":false}}""",
                            )
                        }.start()
                    }
                    true
                }
                GatewayMethods.SESSION_STEER -> {
                    Thread {
                        steerStarted.countDown()
                        steerRelease.await(3, TimeUnit.SECONDS)
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","error":{"code":-32000,"message":"Steer failed for sess-1"}}""",
                        )
                    }.start()
                    true
                }
                else -> false
            }
        }

        vm.openExistingSession("m-vm", "default", "sess-1")
        awaitCondition("sess-1 cursor ready") {
            initialLoadDone.count == 0L &&
                vm.uiState.value.activeSessionId == "sess-1" &&
                !vm.uiState.value.nextTranscriptCursor.isNullOrBlank() &&
                !vm.uiState.value.isLoadingTranscript
        }

        vm.loadOlderTranscript()
        awaitCondition("loadOlderTranscript RPC started") { transcriptStarted.count == 0L }

        vm.onDraftChanged("Steer sess-1 text")
        vm.steerTurn()
        awaitCondition("steerTurn RPC started") { steerStarted.count == 0L }

        // Switch to sess-2 mid-flight and set its own draft
        vm.openCreatedSession("m-vm", "default", snapshot("sess-2", running = false))
        vm.onDraftChanged("Draft in sess-2")
        awaitCondition("sess-2 active") {
            vm.uiState.value.activeSessionId == "sess-2" && vm.uiState.value.draftText == "Draft in sess-2"
        }

        // Release both in-flight sess-1 RPCs
        transcriptRelease.countDown()
        steerRelease.countDown()
        Thread.sleep(150L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val sess2State = vm.uiState.value
        assertEquals("sess-2", sess2State.activeSessionId)
        assertFalse(sess2State.isLoadingOlderTranscript)
        assertTrue(sess2State.timeline.isEmpty())
        assertEquals("Draft in sess-2", sess2State.draftText)
        assertNull(sess2State.statusNotice)

        // Switching back to sess-1 finds its failed steer draft safely restored into sess-1's draft
        vm.openCreatedSession("m-vm", "default", snapshot("sess-1", running = true))
        awaitCondition("sess-1 restored steer draft") {
            vm.uiState.value.activeSessionId == "sess-1" && vm.uiState.value.draftText == "Steer sess-1 text"
        }
    }

    @Test
    fun cancellingSlashCompleteDebounce_doesNotWipeNewerSuggestions() {
        connectAndAwait()
        val firstStarted = CountDownLatch(1)
        val firstRelease = CountDownLatch(1)

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method != GatewayMethods.COMPLETE_SLASH) return@set false
            val query = frame["params"]?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
            if (query == "/mo") {
                Thread {
                    firstStarted.countDown()
                    firstRelease.await(3, TimeUnit.SECONDS)
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/model","display":"/model"}],"replace_from":0}}""",
                    )
                }.start()
            } else if (query == "/he") {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/he-initial","display":"/he-initial"}],"replace_from":0}}""",
                )
            } else {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/help","display":"/help"}],"replace_from":0}}""",
                )
            }
            true
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-slash"))
        vm.onDraftChanged("/he")
        awaitCondition("/he suggestion populated") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            vm.uiState.value.slashSuggestions.map { it.text } == listOf("/he-initial")
        }

        // Start a second completion for "/mo", wait for RPC in flight, then cancel via "/help"
        vm.onDraftChanged("/mo")
        awaitCondition("/mo RPC started") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            firstStarted.count == 0L
        }
        vm.onDraftChanged("/help")
        firstRelease.countDown()
        // Immediately after cancellation (before 140ms debounce for /help fires), suggestions are NOT wiped
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(vm.uiState.value.slashSuggestions.isEmpty())

        awaitCondition("/help suggestion completes cleanly") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            vm.uiState.value.slashSuggestions.map { it.text } == listOf("/help")
        }
    }

    @Test
    fun outbox_stopsRetryingAfterMaxCapAndFailsImmediatelyOnMalformedResponse() {
        val submitAttempts = AtomicInteger(0)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                val attempt = submitAttempts.incrementAndGet()
                if (attempt <= ChatThreadViewModel.MAX_OUTBOX_RETRIES) {
                    // Drop WebSocket cleanly to trigger SocketClosedException (IOException) and reconnect retry
                    ws.close(1012, "transient drop #$attempt")
                } else {
                    // Attempt #6 (new prompt): return malformed JSON -> SerializationException
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":"unexpected-string-payload"}""")
                }
                true
            } else {
                false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-outbox"))
        runBlocking {
            database.pendingSubmissionDao().enqueueIdempotent(
                PendingSubmissionEntity(
                    submissionId = "sub-cap-1",
                    machineId = "m-vm",
                    profileName = "default",
                    sessionId = "sess-outbox",
                    text = "Persist across brief offline",
                    attachmentPathsJson = """[{"path":"uploads/cap.png","mime":"image/png"}]""",
                    queued = false,
                    status = PendingSubmissionStatus.PENDING,
                    createdAtEpochMs = 2_000L,
                ),
            )
        }
        connectAndAwait()

        awaitCondition("outbox retries reached cap and cleared row") {
            submitAttempts.get() >= ChatThreadViewModel.MAX_OUTBOX_RETRIES &&
                runBlocking {
                    database.pendingSubmissionDao()
                        .listPendingForMachine("m-vm", PendingSubmissionStatus.PENDING)
                        .isEmpty()
                } &&
                vm.uiState.value.draftText == "Persist across brief offline" &&
                vm.uiState.value.draftAttachments.singleOrNull()?.remoteAttachment?.path == "uploads/cap.png"
        }
        assertEquals(ChatThreadViewModel.MAX_OUTBOX_RETRIES, submitAttempts.get())
        assertTrue(vm.uiState.value.statusNotice?.contains("${ChatThreadViewModel.MAX_OUTBOX_RETRIES} attempts") == true)

        // Wait for reconnect after the 5th drop, then verify malformed response fails immediately on 1st attempt
        awaitCondition("reconnected after drops") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
        vm.sendPrompt(textOverride = "Malformed response test")
        awaitCondition("malformed response fails immediately and restores draft") {
            vm.uiState.value.draftText.contains("Malformed response test") &&
                vm.uiState.value.statusNotice?.contains("malformed", ignoreCase = true) == true
        }
        assertEquals(ChatThreadViewModel.MAX_OUTBOX_RETRIES + 1, submitAttempts.get())
        val remaining = runBlocking {
            database.pendingSubmissionDao()
                .listPendingForMachine("m-vm", PendingSubmissionStatus.PENDING)
        }
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun interleavedSteerAndBtwDuringStreamingTurn_keepsUniqueItemKeysAndSettlesTurns() {
        connectAndAwait()
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.SESSION_STEER) {
                ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-interleave","authority_epoch":1,"execution_generation":2}}""")
                true
            } else {
                false
            }
        }
        vm.openCreatedSession("m-vm", "default", snapshot("sess-interleave", running = true))
        awaitCondition("session open") { vm.uiState.value.activeSessionId == "sess-interleave" }

        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-interleave","payload":{"turn_id":"turn-1"}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-interleave","payload":{"turn_id":"turn-1","segment":0,"offset":0,"text":"First chunk "}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"btw.complete","seq":3,"session_id":"sess-interleave","payload":{"task_id":"btw-a","text":"Quick answer"}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":4,"session_id":"sess-interleave","payload":{"turn_id":"turn-1","segment":0,"offset":12,"text":"more pre-steer"}}}""")

        awaitCondition("pre-steer interleaved delta applied") {
            vm.uiState.value.timeline.any { item ->
                item is TimelineItem.AssistantTurn &&
                    item.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                        .joinToString("") { it.rawText }
                        .contains("more pre-steer")
            }
        }

        vm.steerTurn("Adjust direction")
        awaitCondition("steer message appended and prior turn settled") {
            val tl = vm.uiState.value.timeline
            tl.any { it is TimelineItem.UserMessage && it.isSteer } &&
                tl.none { it is TimelineItem.AssistantTurn && it.isTurnStreaming }
        }

        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":5,"session_id":"sess-interleave","payload":{"turn_id":"turn-1","segment":0,"offset":26,"text":"Post-steer continuation"}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":6,"session_id":"sess-interleave","payload":{"text":"Post-steer continuation"}}}""")

        awaitCondition("post-steer turn settled") {
            val tl = vm.uiState.value.timeline
            !vm.uiState.value.isRunning &&
                tl.any { item ->
                    item is TimelineItem.AssistantTurn &&
                        item.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                            .joinToString("") { it.rawText }
                            .contains("Post-steer continuation")
                }
        }

        val timeline = vm.uiState.value.timeline
        val itemKeys = timeline.map { it.itemKey }
        assertEquals("All LazyColumn itemKeys must be unique", itemKeys.size, itemKeys.toSet().size)
        assertTrue(timeline.none { it is TimelineItem.AssistantTurn && it.isTurnStreaming })
    }

    @Test
    fun mergeTranscriptWithUnpersistedTail_doesNotResurrectRewoundRowOrStaleStreamingTail() {
        val persistedTail = TimelineItem.UserMessage(
            itemKey = "user_sub-1",
            text = "Rewound prompt",
            rowId = 42L,
            submissionId = "sub-1",
        )
        val staleStreaming = TimelineItem.AssistantTurn(
            itemKey = "turn_stale",
            turnId = "stale",
            isTurnStreaming = true,
        )
        val mergedStopped = mergeTranscriptWithUnpersistedTail(
            mappedItems = emptyList(),
            currentTimeline = listOf(persistedTail, staleStreaming),
            isSessionRunning = false,
        )
        assertTrue("Rewound rowId!=null user msg and stopped tail must not resurrect", mergedStopped.isEmpty())

        val freshLocalUser = TimelineItem.UserMessage(
            itemKey = "user_sub-2",
            text = "Unpersisted prompt",
            rowId = null,
            submissionId = "sub-2",
        )
        val activeStreaming = TimelineItem.AssistantTurn(
            itemKey = "turn_live",
            turnId = "live",
            isTurnStreaming = true,
        )
        val mergedRunning = mergeTranscriptWithUnpersistedTail(
            mappedItems = emptyList(),
            currentTimeline = listOf(freshLocalUser, activeStreaming),
            isSessionRunning = true,
        )
        assertEquals(2, mergedRunning.size)
    }

    @Test
    fun regenerateLastTurn_fencesSessionSwitchAndPreservesImageAttachments() {
        connectAndAwait()
        val rewindGate = CountDownLatch(1)
        val releaseRewindImmediately = AtomicInteger(1)
        val submittedPrompts = CopyOnWriteArrayList<Pair<String, String>>()

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject
            when (method) {
                GatewayMethods.SESSION_MUTATE -> {
                    if (releaseRewindImmediately.get() == 0) {
                        Thread {
                            rewindGate.await(3, TimeUnit.SECONDS)
                            ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-fence","revision":2,"execution_generation":2}}""")
                        }.start()
                    } else {
                        ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-fence","revision":2,"execution_generation":2}}""")
                    }
                    true
                }
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-fence","stored_session_id":"sess-fence","running":false,"authority_epoch":1,"execution_generation":2,"info":{"title":"Fence"}}}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val reqSid = params?.get("session_id")?.jsonPrimitive?.content
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$reqSid","rows":[],"next_cursor":null,"reset":false}}""")
                    true
                }
                GatewayMethods.PROMPT_SUBMIT -> {
                    val sid = params?.get("session_id")?.jsonPrimitive?.content.orEmpty()
                    submittedPrompts.add(sid to frame.toString())
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"admitted","admission_id":"adm-${submittedPrompts.size}","user_row_id":10,"ref":{"profile_id":"default","session_id":"$sid"}}}""")
                    true
                }
                else -> false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-fence", running = false))
        awaitCondition("sess-fence opened") { vm.uiState.value.activeSessionId == "sess-fence" }

        // Submit image-only prompt so user row has rowId=10 and image attachment
        vm.sendPrompt(
            textOverride = "",
            queued = false,
            attachmentsOverride = listOf(CanonicalAttachment(path = "uploads/pic.png", mime = "image/png")),
        )
        awaitCondition("image-only user prompt admitted") {
            vm.uiState.value.isRunning &&
                vm.uiState.value.timeline.any { it is TimelineItem.UserMessage && it.rowId == 10L && it.attachments.isNotEmpty() }
        }
        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":1,"session_id":"sess-fence","payload":{"text":"Image response"}}}""")
        awaitCondition("turn settled") { !vm.uiState.value.isRunning }

        // Test 1: Unobstructed regenerate on image-only user turn preserves image attachment
        submittedPrompts.clear()
        vm.regenerateLastTurn()
        awaitCondition("image-only prompt re-submitted and admitted with attachment") {
            submittedPrompts.any { (sid, json) -> sid == "sess-fence" && json.contains("uploads/pic.png") } &&
                vm.uiState.value.isRunning
        }

        // Complete that regenerated turn and verify session-switch fencing during slow rewind
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":2,"session_id":"sess-fence","payload":{"text":"Image response 2"}}}""")
        awaitCondition("second turn settled") {
            !vm.uiState.value.isRunning &&
                vm.uiState.value.timeline.any { it is TimelineItem.UserMessage && it.rowId == 10L }
        }
        submittedPrompts.clear()
        releaseRewindImmediately.set(0)
        vm.regenerateLastTurn()
        vm.openCreatedSession("m-vm", "default", snapshot("sess-other", running = false))
        awaitCondition("switched to sess-other") { vm.uiState.value.activeSessionId == "sess-other" }
        rewindGate.countDown()
        Thread.sleep(150L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Regenerate must not submit into newly opened sess-other", submittedPrompts.none { it.first == "sess-other" })
        assertTrue("Regenerate must not submit after session switch", submittedPrompts.isEmpty())
    }

    @Test
    fun failedNonAdmittedRow_survivesAcrossViewModelRestartAndClearsWhenDraftEmptied() {
        runBlocking {
            database.pendingSubmissionDao().enqueueIdempotent(
                PendingSubmissionEntity(
                    submissionId = "sub-dead-proc",
                    machineId = "m-vm",
                    profileName = "default",
                    sessionId = "sess-recover",
                    text = "Saved before crash",
                    attachmentPathsJson = """[{"path":"uploads/saved.png","mime":"image/png"}]""",
                    queued = false,
                    status = PendingSubmissionStatus.FAILED_NON_ADMITTED,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
        vm.openCreatedSession("m-vm", "default", snapshot("sess-recover", running = false))
        awaitCondition("failed row restored into composer") {
            vm.uiState.value.draftText == "Saved before crash" &&
                vm.uiState.value.draftAttachments.singleOrNull()?.remoteAttachment?.path == "uploads/saved.png"
        }

        // Remove attachment and clear text -> DB row should be deleted
        val attId = vm.uiState.value.draftAttachments.single().localId
        vm.removeDraftAttachment(attId)
        vm.onDraftChanged("")
        awaitCondition("FAILED_NON_ADMITTED row cleared once draft cleared") {
            runBlocking { database.pendingSubmissionDao().getById("sub-dead-proc") == null }
        }
    }

    @Test
    fun splitMarkdownForIncrementalParse_matchesFullAstParseOnRichDocument() {
        val richDoc = buildString {
            append("# Architectural Notes\n\n")
            append("Introductory paragraph explaining the pipeline across multiple sentences with **bold** and `inline` spans, ensuring enough total characters for the incremental split threshold.\n\n")
            append("- Item one\n\n  Indented list continuation with additional explanatory detail.\n\n")
            append("```kotlin\nfun demo() {\n\n    println(\"ok\")\n}\n```\n\n")
            append("$$\nx = \\frac{1}{2}\n\n+ y\n$$\n\n")
            append("> Quoted block\n> continues here\n\n")
            append("Final streaming paragraph with extra length so incremental split definitely engages at a top-level boundary.\n")
        }
        assertTrue(richDoc.length >= 400)
        val (prefix, tail) = splitMarkdownForIncrementalParse(richDoc)
        assertTrue("Expected non-empty sealed prefix", prefix.isNotEmpty())
        assertTrue("Expected non-empty active tail", tail.isNotEmpty())
        val expected = parseMarkdownBlocks(richDoc)
        val combined = parseMarkdownBlocks(prefix) + parseMarkdownBlocks(tail)
        assertEquals(expected, combined)
    }

    @Test
    fun normalSendOnIdleSession_withQueuedGatewayReceiptAndSessionInfo_doesNotFlashQueuedStrip() {
        connectAndAwait()

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-hermes-q","rows":[],"next_cursor":null,"reset":false}}""")
                    true
                }
                GatewayMethods.PROMPT_SUBMIT -> {
                    ws.send(
                        """{"jsonrpc":"2.0","method":"event","params":{"type":"session.info","seq":1,"session_id":"sess-hermes-q","payload":{"stored_session_id":"sess-hermes-q","running":false,"queue_held":false,"pending":[{"admission_id":"adm-1","ref":{"profile_id":"default","session_id":"sess-hermes-q"},"sequence":1,"status":"queued","authority_epoch":1,"text":"Hello Hermes","controls":["steer","replace"]}]}}}""",
                    )
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-1","status":"queued","authority_epoch":1,"execution_generation":1,"user_row_id":11,"ref":{"profile_id":"default","session_id":"sess-hermes-q"}}}""",
                    )
                    true
                }
                else -> false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-hermes-q", running = false))
        awaitCondition("idle session opened") { vm.uiState.value.activeSessionId == "sess-hermes-q" }

        val nonEmptyPendingSnapshots = CopyOnWriteArrayList<List<CanonicalPendingAdmission>>()
        val watcher = collectorScope.launch {
            vm.uiState.collect { st ->
                if (st.activeSessionId == "sess-hermes-q" && st.pendingAdmissions.isNotEmpty()) {
                    nonEmptyPendingSnapshots.add(st.pendingAdmissions)
                }
            }
        }
        try {
            vm.sendPrompt(textOverride = "Hello Hermes", queued = false)
            awaitCondition("prompt admitted into timeline without flashing queued strip") {
                vm.uiState.value.isRunning &&
                    vm.uiState.value.timeline.any { it is TimelineItem.UserMessage && it.text == "Hello Hermes" }
            }
            assertTrue(
                "Normal send on idle session must never populate pendingAdmissions, saw: $nonEmptyPendingSnapshots",
                nonEmptyPendingSnapshots.isEmpty(),
            )

            val ws = trackedSockets.last()
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"session.info","seq":2,"session_id":"sess-hermes-q","payload":{"stored_session_id":"sess-hermes-q","running":true,"queue_held":false,"pending":[{"admission_id":"adm-1","ref":{"profile_id":"default","session_id":"sess-hermes-q"},"sequence":1,"status":"started","authority_epoch":1,"execution_generation":1,"text":"Hello Hermes","controls":[]}]}}}""",
            )
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(vm.uiState.value.isRunning)
            assertTrue(vm.uiState.value.pendingAdmissions.isEmpty())

            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":3,"session_id":"sess-hermes-q","admission_id":"adm-1","execution_generation":1,"payload":{"turn_id":"t-1","display_text":"Hello Hermes"}}}""",
            )
            awaitCondition("assistant turn started") {
                vm.uiState.value.timeline.any { it is TimelineItem.AssistantTurn && it.isTurnStreaming }
            }
            assertEquals(1, vm.uiState.value.timeline.count { it is TimelineItem.UserMessage })
            assertTrue(nonEmptyPendingSnapshots.isEmpty())

            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":4,"session_id":"sess-hermes-q","execution_generation":1,"payload":{"turn_id":"t-1","text":"Hi there!"}}}""",
            )
            awaitCondition("turn settled") { !vm.uiState.value.isRunning }
            assertTrue(vm.uiState.value.pendingAdmissions.isEmpty())
        } finally {
            watcher.cancel()
        }
    }

    @Test
    fun resumeMidTurnSnapshot_excludesStartedAdmissionAndRetainsOnlyQueuedFollowUps() {
        connectAndAwait()

        vm.openCreatedSession(
            "m-vm",
            "default",
            CanonicalSnapshot(
                sessionId = "sess-resume-active",
                storedSessionId = "sess-resume-active",
                running = true,
                authorityEpoch = 1L,
                executionGeneration = 2L,
                queueHeld = false,
                pending = listOf(
                    CanonicalPendingAdmission(
                        admissionId = "adm-active",
                        status = "started",
                        text = "Currently running prompt",
                        controls = emptyList(),
                    ),
                ),
                info = CanonicalSnapshotInfo(title = "Running chat"),
            ),
        )
        awaitCondition("running snapshot excludes started admission") {
            vm.uiState.value.activeSessionId == "sess-resume-active" && vm.uiState.value.isRunning
        }
        assertTrue(vm.uiState.value.pendingAdmissions.isEmpty())

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-resume-2","stored_session_id":"sess-resume-2","running":true,"authority_epoch":1,"execution_generation":3,"queue_held":false,"pending":[{"admission_id":"adm-running","status":"started","sequence":1,"text":"Active turn","controls":[]},{"admission_id":"adm-next","status":"queued","sequence":2,"text":"Next follow up","controls":["steer","replace"]}],"info":{"title":"Two admissions"}}}""",
                    )
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-resume-2","rows":[{"row_kind":"message","role":"user","text":"Active turn","row_id":1}],"next_cursor":null,"reset":false}}""")
                    true
                }
                else -> false
            }
        }

        vm.openExistingSession(
            machineId = "m-vm",
            profileName = "default",
            sessionId = "sess-resume-2",
            fallbackTitle = "Two admissions",
            fallbackModel = "claude-sonnet-4-5",
        )
        awaitCondition("resumed session exposes only genuinely queued admission") {
            vm.uiState.value.activeSessionId == "sess-resume-2" &&
                vm.uiState.value.isRunning &&
                vm.uiState.value.pendingAdmissions.map { it.admissionId } == listOf("adm-next")
        }

        val ws = trackedSockets.last()
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.info","seq":5,"session_id":"sess-resume-2","payload":{"stored_session_id":"sess-resume-2","running":true,"queue_held":false,"pending":[{"admission_id":"adm-next","status":"started","sequence":2,"text":"Next follow up","controls":[]}]}}}""",
        )
        awaitCondition("promoted queued admission removed once started") {
            vm.uiState.value.isRunning && vm.uiState.value.pendingAdmissions.isEmpty()
        }
    }

    @Test
    fun messageStartBeforeQueuedSubmitResponse_forImageOnlyPrompt_doesNotQueueOrStick() {
        connectAndAwait()
        val heldSubmit = AtomicReference<Pair<WebSocket, String>?>(null)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                heldSubmit.set(ws to id)
                true
            } else {
                false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-img-race", running = false))
        awaitCondition("session open") { vm.uiState.value.activeSessionId == "sess-img-race" }

        vm.sendPrompt(
            textOverride = "",
            queued = false,
            attachmentsOverride = listOf(
                CanonicalAttachment(path = "/tmp/cat.jpg", mime = "image/jpeg"),
            ),
        )
        awaitCondition("prompt.submit held") { heldSubmit.get() != null }

        val ws = trackedSockets.last()
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":2,"session_id":"sess-img-race","payload":{"turn_id":"turn-img-1"}}}""",
        )
        awaitCondition("message.start marked session running with image user message") {
            vm.uiState.value.isRunning &&
                vm.uiState.value.timeline.any { it is TimelineItem.UserMessage && it.attachments.isNotEmpty() }
        }

        val (submitWs, rpcId) = heldSubmit.get()!!
        submitWs.send(
            """{"jsonrpc":"2.0","id":"$rpcId","result":{"admission_id":"adm-img-1","status":"queued","authority_epoch":1,"execution_generation":1,"user_row_id":12}}""",
        )
        awaitCondition("outbox drained without misclassifying active turn as queued") {
            vm.uiState.value.pendingOutbox.isEmpty() &&
                vm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
                    .singleOrNull()?.rowId == 12L
        }
        assertTrue(vm.uiState.value.pendingAdmissions.isEmpty())

        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":3,"session_id":"sess-img-race","payload":{"turn_id":"turn-img-1","text":"Cute cat!"}}}""",
        )
        awaitCondition("turn settled cleanly with empty pendingAdmissions") {
            !vm.uiState.value.isRunning && vm.uiState.value.pendingAdmissions.isEmpty()
        }
    }

    @Test
    fun sessionInfo_queueHeldClearsOptimisticRunningAndMessageStartWithoutAdmissionIdClearsOptimistic() {
        connectAndAwait()
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-opt-1","status":"queued","authority_epoch":1,"execution_generation":1,"user_row_id":21}}""",
                )
                true
            } else {
                false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-opt-clear", running = false))
        awaitCondition("session open") { vm.uiState.value.activeSessionId == "sess-opt-clear" }

        vm.sendPrompt(textOverride = "First prompt", queued = false)
        awaitCondition("optimistically running after idle queued submit") {
            vm.uiState.value.isRunning && vm.uiState.value.pendingAdmissions.isEmpty()
        }

        val ws = trackedSockets.last()
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.info","seq":2,"session_id":"sess-opt-clear","payload":{"running":false,"queue_held":true,"pending":[{"admission_id":"adm-opt-1","status":"queued","sequence":1,"text":"First prompt"}]}}}""",
        )
        awaitCondition("queue_held stops pinning isRunning true") {
            !vm.uiState.value.isRunning && vm.uiState.value.queueHeld == true
        }

        // Start a second turn without admission_id, then verify session.info(running=false) isn't pinned true.
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.info","seq":3,"session_id":"sess-opt-clear","payload":{"running":false,"queue_held":false,"pending":[]}}}""",
        )
        awaitCondition("queue resumed idle") {
            vm.uiState.value.queueHeld == false && !vm.uiState.value.isRunning
        }

        vm.sendPrompt(textOverride = "Second prompt", queued = false)
        awaitCondition("optimistically running again") {
            vm.uiState.value.isRunning && vm.uiState.value.pendingOutbox.isEmpty()
        }
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":4,"session_id":"sess-opt-clear","payload":{"turn_id":"t-opt-2"}}}""",
        )
        awaitCondition("turn 2 streaming") {
            vm.uiState.value.timeline.any { it is TimelineItem.AssistantTurn && it.isTurnStreaming }
        }
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.info","seq":5,"session_id":"sess-opt-clear","payload":{"running":false,"queue_held":false,"pending":[{"admission_id":"adm-opt-1","status":"queued","sequence":2,"text":"Second prompt"}]}}}""",
        )
        awaitCondition("stale optimistic id cleared on message.start so server running=false wins") {
            !vm.uiState.value.isRunning && vm.uiState.value.pendingAdmissions.isEmpty()
        }
    }

    @Test
    fun sendSecondPrompt_admittedTransitionNeverRevertsTailBackToFirstAssistantResponse() {
        connectAndAwait()
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-second","status":"started","authority_epoch":1,"execution_generation":2,"user_row_id":12}}""",
                )
                true
            } else {
                false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-tail-atomic", running = false))
        awaitCondition("session opened") { vm.uiState.value.activeSessionId == "sess-tail-atomic" }

        // Seed a completed first exchange (user #1 + assistant #1)
        val ws = trackedSockets.last()
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-tail-atomic","payload":{"turn_id":"turn-1","display_text":"First prompt"}}}""",
        )
        ws.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":2,"session_id":"sess-tail-atomic","payload":{"turn_id":"turn-1","text":"First long assistant reply"}}}""",
        )
        awaitCondition("first turn complete") {
            !vm.uiState.value.isRunning &&
                vm.uiState.value.timeline.lastOrNull() is TimelineItem.AssistantTurn
        }
        val firstTurnKey = vm.uiState.value.timeline.last().itemKey

        val observedTailKeys = CopyOnWriteArrayList<String>()
        val collector = collectorScope.launch {
            vm.uiState.collect { state ->
                val tailKey = state.pendingOutbox.lastOrNull()?.let { "outbox_${it.submissionId}" }
                    ?: state.timeline.lastOrNull()?.itemKey
                if (tailKey != null) {
                    observedTailKeys += tailKey
                }
            }
        }
        try {
            vm.sendPrompt(textOverride = "Second prompt", queued = false)
            awaitCondition("second prompt admitted into timeline and removed from outbox") {
                vm.uiState.value.pendingOutbox.isEmpty() &&
                    vm.uiState.value.timeline.lastOrNull().let {
                        it is TimelineItem.UserMessage && it.text == "Second prompt"
                    }
            }
        } finally {
            collector.cancel()
        }

        val firstSecondPromptIdx = observedTailKeys.indexOfFirst { it != firstTurnKey }
        assertTrue("Expected second prompt tail key to be observed", firstSecondPromptIdx >= 0)
        val tailAfterSecondPrompt = observedTailKeys.drop(firstSecondPromptIdx)
        assertFalse(
            "Tail must never revert back to first assistant turn ($firstTurnKey) during outbox-to-timeline handoff: $observedTailKeys",
            firstTurnKey in tailAfterSecondPrompt,
        )
    }

    @Test
    fun draftTypingAndWaitTimerTicks_invokeZeroBoardParses() {
        connectAndAwait()
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-wait","status":"started","authority_epoch":1,"execution_generation":2,"user_row_id":20}}""",
                )
                true
            } else {
                false
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeClockMs = AtomicLong(1_000L)
        val timerVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            clockMs = { fakeClockMs.get() },
            waitTickIntervalMs = 20L,
        )
        val collector = collectorScope.launch {
            timerVm.uiState.collect { }
        }
        try {
            timerVm.openCreatedSession("m-vm", "default", snapshot("sess-board-perf", running = false))
            awaitCondition("session opened") {
                timerVm.uiState.value.activeSessionId == "sess-board-perf"
            }

            // Seed a completed assistant turn containing a Living Board directive.
            val ws = trackedSockets.last()
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-board-perf","payload":{"turn_id":"turn-board-1","display_text":"Show board"}}}""",
            )
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":2,"session_id":"sess-board-perf","payload":{"turn_id":"turn-board-1","text":"Board ready:\n::blocks{id=\"a1b2c3d4\"}"}}}""",
            )
            awaitCondition("board turn settled") {
                !timerVm.uiState.value.isRunning &&
                    timerVm.uiState.value.timeline.any { it is TimelineItem.AssistantTurn && !it.isTurnStreaming }
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // 1) Draft keystrokes mutate workingState.draftText without changing activeSessionId or timeline.
            val resolvesBeforeDraft = timerVm.boardOccurrenceResolveCountForTesting()
            val parsesBeforeDraft = timerVm.boardOccurrenceParseCountForTesting()
            for (i in 1..25) {
                timerVm.onDraftChanged("Draft message keystroke $i")
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
            assertEquals("Draft keystroke updated UI state", "Draft message keystroke 25", timerVm.uiState.value.draftText)
            assertEquals(
                "onDraftChanged must not trigger board occurrence resolves",
                0,
                timerVm.boardOccurrenceResolveCountForTesting() - resolvesBeforeDraft,
            )
            assertEquals(
                "onDraftChanged must not trigger board parses",
                0,
                timerVm.boardOccurrenceParseCountForTesting() - parsesBeforeDraft,
            )

            // 2) Start a new assistant turn without streaming deltas yet so the wait timer ticks and mutates workingState.
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":3,"session_id":"sess-board-perf","payload":{"turn_id":"turn-wait-2"}}}""",
            )
            awaitCondition("wait timer started") {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
                timerVm.uiState.value.isRunning && timerVm.uiState.value.waitElapsedSeconds != null
            }

            val resolvesBeforeTicks = timerVm.boardOccurrenceResolveCountForTesting()
            val parsesBeforeTicks = timerVm.boardOccurrenceParseCountForTesting()

            // Advance the fake clock across multiple wait-timer ticks so waitElapsedSeconds mutates workingState.
            fakeClockMs.addAndGet(3_500L)
            awaitCondition("wait timer updated waitElapsedSeconds") {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
                (timerVm.uiState.value.waitElapsedSeconds ?: 0) >= 3
            }
            fakeClockMs.addAndGet(2_000L)
            awaitCondition("wait timer advanced further") {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
                (timerVm.uiState.value.waitElapsedSeconds ?: 0) >= 5
            }

            assertEquals(
                "Wait timer ticks must not trigger board occurrence resolves",
                0,
                timerVm.boardOccurrenceResolveCountForTesting() - resolvesBeforeTicks,
            )
            assertEquals(
                "Wait timer ticks must not trigger board parses",
                0,
                timerVm.boardOccurrenceParseCountForTesting() - parsesBeforeTicks,
            )
        } finally {
            collector.cancel()
            timerVm.viewModelScope.cancel()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun exportSession_offlineFromInMemoryTimeline_supportsMarkdownJsonPlainTextAndConsume() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            sessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val collector = collectorScope.launch {
            exportVm.uiState.collect { }
        }
        try {
            connectAndAwait()
            exportVm.openCreatedSession(
                "m-vm",
                "default",
                snapshot("sess-export-mem", running = false).copy(info = CanonicalSnapshotInfo(title = "Sprint Review")),
            )
            awaitCondition("session opened") {
                exportVm.uiState.value.activeSessionId == "sess-export-mem"
            }

            val ws = trackedSockets.last()
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-export-mem","payload":{"turn_id":"t-exp-1","display_text":"What shipped today?"}}}""",
            )
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":2,"session_id":"sess-export-mem","payload":{"turn_id":"t-exp-1","text":"Offline multi-format export shipped."}}}""",
            )
            awaitCondition("timeline populated") {
                exportVm.uiState.value.timeline.size >= 2 && !exportVm.uiState.value.isRunning
            }

            // Disconnect completely so any live RPC would fail.
            sessionEngine.disconnect()
            awaitCondition("disconnected") {
                exportVm.uiState.value.connectionStatus !is ConnectionStatus.Connected
            }

            // Markdown export offline
            exportVm.exportSession(format = ChatExportFormat.MARKDOWN, delivery = ChatExportDelivery.SHARE)
            awaitCondition("markdown exported offline") {
                exportVm.uiState.value.exportedTranscriptEvent?.format == ChatExportFormat.MARKDOWN
            }
            val mdEvent = exportVm.uiState.value.exportedTranscriptEvent!!
            assertEquals("sprint-review.md", mdEvent.filename)
            assertEquals("text/markdown", mdEvent.mimeType)
            assertEquals(ChatExportDelivery.SHARE, mdEvent.delivery)
            assertTrue(mdEvent.content.contains("## User"))
            assertTrue(mdEvent.content.contains("What shipped today?"))
            assertTrue(mdEvent.content.contains("## Assistant"))
            assertTrue(mdEvent.content.contains("Offline multi-format export shipped."))

            // Consume clears exportedTranscriptEvent
            exportVm.consumeExportedTranscript()
            awaitCondition("exported event consumed") {
                exportVm.uiState.value.exportedTranscriptEvent == null
            }

            // JSON export offline for SAF save
            exportVm.exportSession(format = ChatExportFormat.JSON, delivery = ChatExportDelivery.SAVE_TO_DEVICE)
            awaitCondition("json exported offline") {
                exportVm.uiState.value.exportedTranscriptEvent?.format == ChatExportFormat.JSON
            }
            val jsonEvent = exportVm.uiState.value.exportedTranscriptEvent!!
            assertEquals("sprint-review.json", jsonEvent.filename)
            assertEquals("application/json", jsonEvent.mimeType)
            assertEquals(ChatExportDelivery.SAVE_TO_DEVICE, jsonEvent.delivery)
            val parsed = HyloJson.decodeFromString(ExportedTranscriptDocument.serializer(), jsonEvent.content)
            assertEquals("Sprint Review", parsed.title)
            assertEquals(2, parsed.turns.size)
            assertEquals("user", parsed.turns[0].role)
            assertEquals("assistant", parsed.turns[1].role)

            exportVm.consumeExportedTranscript()
            awaitCondition("json event consumed") {
                exportVm.uiState.value.exportedTranscriptEvent == null
            }

            // Plain text export offline
            exportVm.exportSession(format = ChatExportFormat.PLAIN_TEXT, delivery = ChatExportDelivery.SHARE)
            awaitCondition("plain text exported offline") {
                exportVm.uiState.value.exportedTranscriptEvent?.format == ChatExportFormat.PLAIN_TEXT
            }
            val txtEvent = exportVm.uiState.value.exportedTranscriptEvent!!
            assertEquals("sprint-review.txt", txtEvent.filename)
            assertEquals("text/plain", txtEvent.mimeType)
            assertTrue(txtEvent.content.contains("User:\nWhat shipped today?"))
            assertTrue(txtEvent.content.contains("Assistant:\nOffline multi-format export shipped."))
        } finally {
            collector.cancel()
            exportVm.viewModelScope.cancel()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun exportSession_offlineFallsBackToRoomTranscriptCacheWhenTimelineEmpty() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            sessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val collector = collectorScope.launch {
            exportVm.uiState.collect { }
        }
        try {
            // Stay disconnected; open a session with an empty timeline first.
            exportVm.openCreatedSession(
                "m-vm",
                "default",
                snapshot("sess-cache-only", running = false).copy(info = CanonicalSnapshotInfo(title = "New chat")),
            )
            awaitCondition("empty session opened") {
                exportVm.uiState.value.activeSessionId == "sess-cache-only" &&
                    exportVm.uiState.value.timeline.isEmpty()
            }

            // Seed Room session_transcript_cache after open so timeline remains empty and export must read DAO.
            runBlocking {
                database.sessionTranscriptCacheDao().upsertAndEvict(
                    SessionTranscriptCacheEntity.fromRows(
                        machineId = "m-vm",
                        profileName = "default",
                        sessionId = "sess-cache-only",
                        rows = listOf(
                            StoredTranscriptRow(rowId = 1L, role = "user", text = "Cached prompt"),
                            StoredTranscriptRow(rowId = 2L, role = "assistant", text = "Cached reply"),
                        ),
                        sessionTitle = "Offline Room Chat",
                        modelLabel = "claude-sonnet-4",
                        cachedAtEpochMs = 50_000L,
                    ),
                )
            }

            exportVm.exportSession(format = ChatExportFormat.JSON, delivery = ChatExportDelivery.SHARE)
            awaitCondition("cached session exported") {
                exportVm.uiState.value.exportedTranscriptEvent != null
            }
            val event = exportVm.uiState.value.exportedTranscriptEvent!!
            assertEquals("offline-room-chat.json", event.filename)
            assertEquals("application/json", event.mimeType)
            val doc = HyloJson.decodeFromString(ExportedTranscriptDocument.serializer(), event.content)
            assertEquals("Offline Room Chat", doc.title)
            assertEquals("claude-sonnet-4", doc.model)
            assertEquals(2, doc.turns.size)
            assertEquals("Cached prompt", doc.turns[0].text)
            assertEquals("Cached reply", doc.turns[1].text)
        } finally {
            collector.cancel()
            exportVm.viewModelScope.cancel()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun exportSession_emptyTimelineAndNoCacheShowsNoticeWithoutEmittingExportEvent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            sessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val collector = collectorScope.launch {
            exportVm.uiState.collect { }
        }
        try {
            exportVm.openCreatedSession(
                "m-vm",
                "default",
                snapshot("sess-empty-export", running = false).copy(info = CanonicalSnapshotInfo(title = "Empty")),
            )
            awaitCondition("empty session opened") {
                exportVm.uiState.value.activeSessionId == "sess-empty-export"
            }

            exportVm.exportSession(format = ChatExportFormat.MARKDOWN)
            awaitCondition("empty export notice shown") {
                exportVm.uiState.value.notice != null
            }
            assertNull(exportVm.uiState.value.exportedTranscriptEvent)
            assertTrue(
                exportVm.uiState.value.notice!!.message.contains("Nothing to export", ignoreCase = true),
            )
        } finally {
            collector.cancel()
            exportVm.viewModelScope.cancel()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
