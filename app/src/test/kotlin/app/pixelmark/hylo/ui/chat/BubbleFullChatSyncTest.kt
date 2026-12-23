package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Bundle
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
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
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloNotificationActionReceiver
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BubbleFullChatSyncTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var sharedCoordinator: ChatSessionSyncCoordinator
    private lateinit var fullVm: ChatThreadViewModel
    private lateinit var bubbleVm: ChatThreadViewModel
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)
    private val subIdCounter = AtomicInteger(0)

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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-sync","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_sync","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-sync",
                displayName = "Sync Host",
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
                accessToken = "at_sync",
                refreshToken = "rt_sync",
            )
        }

        sharedCoordinator = ChatSessionSyncCoordinator()
        fullVm = createThreadVm(prefix = "full")
        bubbleVm = createThreadVm(prefix = "bubble")
        collectorScope.launch { fullVm.uiState.collect {} }
        collectorScope.launch { bubbleVm.uiState.collect {} }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        collectorScope.cancel()
        fullVm.viewModelScope.cancel()
        bubbleVm.viewModelScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun createThreadVm(prefix: String): ChatThreadViewModel = ChatThreadViewModel(
        machineDao = database.machineDao(),
        agentProfileDao = database.agentProfileDao(),
        sessionSummaryDao = database.sessionSummaryDao(),
        pendingSubmissionDao = database.pendingSubmissionDao(),
        gatewaySessionEngine = sessionEngine,
        genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
        genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
        photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        submissionIdProvider = { "${prefix}-sub-${subIdCounter.incrementAndGet()}" },
        sessionSyncCoordinator = sharedCoordinator,
    )

    private fun connectAndAwait() {
        sessionEngine.connect("m-sync")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedSockets.isNotEmpty()
        }
    }

    private fun snapshot(
        sessionId: String,
        storedSessionId: String = sessionId,
        running: Boolean = false,
    ): CanonicalSnapshot = CanonicalSnapshot(
        sessionId = sessionId,
        storedSessionId = storedSessionId,
        running = running,
        authorityEpoch = 1L,
        revision = 1L,
        executionGeneration = 1L,
        info = CanonicalSnapshotInfo(
            title = "Synced Thread",
            model = "anthropic/claude-opus-4-6",
            contextLength = 200_000L,
        ),
    )

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if (predicate()) return
            Thread.sleep(10L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for: $description", predicate())
    }

    @Test
    fun bubbleSentMessages_appearInFullChatWhenPromptSubmitResolvesBeforeMessageStart() {
        connectAndAwait()
        val rowIdCounter = AtomicInteger(40)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                val rowId = rowIdCounter.incrementAndGet()
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-$rowId","status":"started","authority_epoch":1,"execution_generation":2,"user_row_id":$rowId,"ref":{"profile_id":"default","session_id":"sess-bubble-rt"}}}""",
                )
                true
            } else {
                false
            }
        }

        // Open the same session in both MainActivity (full chat) and HyloBubbleChatActivity (bubble).
        fullVm.openCreatedSession("m-sync", "default", snapshot("sess-bubble-rt", storedSessionId = "sess-bubble-stored"))
        bubbleVm.openCreatedSession("m-sync", "default", snapshot("sess-bubble-rt", storedSessionId = "sess-bubble-stored"))
        awaitCondition("both views open on same session") {
            fullVm.uiState.value.activeSessionId == "sess-bubble-rt" &&
                bubbleVm.uiState.value.activeSessionId == "sess-bubble-rt"
        }

        // Turn 1: User sends message from the bubble.
        bubbleVm.sendPrompt(textOverride = "Hello from bubble")
        awaitCondition("turn 1 user message synced to both bubble and full chat") {
            val bubbleUsers = bubbleVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            val fullUsers = fullVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            bubbleUsers.size == 1 &&
                bubbleUsers[0].text == "Hello from bubble" &&
                bubbleUsers[0].rowId == 41L &&
                fullUsers.size == 1 &&
                fullUsers[0].text == "Hello from bubble" &&
                fullUsers[0].rowId == 41L
        }

        // Gateway streams message.start (with NO display_text) + delta + complete.
        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-bubble-rt","payload":{"turn_id":"turn-1"}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-bubble-rt","payload":{"turn_id":"turn-1","segment":0,"offset":0,"text":"Reply one"}}}""")
        awaitCondition("turn 1 delta received in both bubble and full chat") {
            val hasDelta: (ChatThreadUiState) -> Boolean = { state ->
                state.timeline.any { item ->
                    item is TimelineItem.AssistantTurn &&
                        item.parts.any { it is AssistantTurnPart.ProseSegment && it.rawText == "Reply one" }
                }
            }
            hasDelta(fullVm.uiState.value) && hasDelta(bubbleVm.uiState.value)
        }
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":3,"session_id":"sess-bubble-rt","payload":{"turn_id":"turn-1","text":"Reply one"}}}""")

        awaitCondition("turn 1 complete in both bubble and full chat without duplicate user rows") {
            val fullTimeline = fullVm.uiState.value.timeline
            val bubbleTimeline = bubbleVm.uiState.value.timeline
            !fullVm.uiState.value.isRunning &&
                !bubbleVm.uiState.value.isRunning &&
                fullTimeline.size == 2 &&
                bubbleTimeline.size == 2 &&
                (fullTimeline[0] as? TimelineItem.UserMessage)?.text == "Hello from bubble" &&
                (fullTimeline[1] as? TimelineItem.AssistantTurn)?.parts?.any {
                    it is AssistantTurnPart.ProseSegment && it.rawText == "Reply one"
                } == true
        }

        // Turn 2: User sends a follow-up message from the bubble.
        bubbleVm.sendPrompt(textOverride = "Second message from bubble")
        awaitCondition("turn 2 user message synced to full chat") {
            val fullUsers = fullVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            fullUsers.map { it.text } == listOf("Hello from bubble", "Second message from bubble")
        }
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":4,"session_id":"sess-bubble-rt","payload":{"turn_id":"turn-2"}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":5,"session_id":"sess-bubble-rt","payload":{"turn_id":"turn-2","text":"Reply two"}}}""")

        awaitCondition("both turns present in full chat in exact order") {
            val tl = fullVm.uiState.value.timeline
            !fullVm.uiState.value.isRunning &&
                tl.size == 4 &&
                (tl[0] as? TimelineItem.UserMessage)?.text == "Hello from bubble" &&
                tl[1] is TimelineItem.AssistantTurn &&
                (tl[2] as? TimelineItem.UserMessage)?.text == "Second message from bubble" &&
                tl[3] is TimelineItem.AssistantTurn
        }
    }

    @Test
    fun bubbleSentMessage_appearsInFullChatWhenMessageStartArrivesBeforePromptSubmitResolves() {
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

        fullVm.openCreatedSession("m-sync", "default", snapshot("sess-race"))
        bubbleVm.openCreatedSession("m-sync", "default", snapshot("sess-race"))
        awaitCondition("both views open") {
            fullVm.uiState.value.activeSessionId == "sess-race" &&
                bubbleVm.uiState.value.activeSessionId == "sess-race"
        }

        bubbleVm.sendPrompt(textOverride = "Bubble race message")
        awaitCondition("prompt.submit reached server while response is held") {
            heldSubmit.get() != null
        }

        // Server streams message.start (no display_text) + delta BEFORE prompt.submit resolves.
        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-race","payload":{"turn_id":"turn-race"}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-race","payload":{"turn_id":"turn-race","segment":0,"offset":0,"text":"Streaming answer"}}}""")

        awaitCondition("full chat displays user message before streaming assistant turn") {
            val tl = fullVm.uiState.value.timeline
            tl.size == 2 &&
                (tl[0] as? TimelineItem.UserMessage)?.text == "Bubble race message" &&
                (tl[1] as? TimelineItem.AssistantTurn)?.isTurnStreaming == true
        }

        // Now prompt.submit resolves with user_row_id=99 -> merges rowId without duplicating.
        val (submitWs, rpcId) = heldSubmit.get()!!
        submitWs.send(
            """{"jsonrpc":"2.0","id":"$rpcId","result":{"admission_id":"adm-race","status":"started","authority_epoch":1,"execution_generation":2,"user_row_id":99}}""",
        )
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":3,"session_id":"sess-race","payload":{"turn_id":"turn-race","text":"Streaming answer"}}}""")

        awaitCondition("rowId merged without duplication in full chat") {
            val users = fullVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            !fullVm.uiState.value.isRunning &&
                fullVm.uiState.value.pendingOutbox.isEmpty() &&
                users.size == 1 &&
                users.single().text == "Bubble race message" &&
                users.single().rowId == 99L
        }
    }

    @Test
    fun bubbleSteerSideAgentAndRewind_syncToFullChat() {
        connectAndAwait()
        val transcriptReloads = AtomicInteger(0)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_STEER -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"ok","authority_epoch":2,"execution_generation":3}}""")
                    true
                }
                GatewayMethods.PROMPT_BTW -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"task_id":"btw-1","status":"started"}}""")
                    true
                }
                GatewayMethods.SESSION_MUTATE -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"ok":true,"revision":4,"execution_generation":4}}""")
                    true
                }
                GatewayMethods.SESSION_RESUME -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-mut","stored_session_id":"sess-mut","messages":[],"messages_omitted":true,"running":false,"authority_epoch":2,"revision":4,"execution_generation":4,"pending":[],"prompts":[],"info":{"title":"Synced Thread","model":"anthropic/claude-opus-4-6"}}}""",
                    )
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    transcriptReloads.incrementAndGet()
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-mut","reset":true,"rows":[{"id":1,"role":"user","content":"Kept prompt"},{"id":2,"role":"assistant","content":"Kept reply"}]}}""",
                    )
                    true
                }
                else -> false
            }
        }

        fullVm.openCreatedSession("m-sync", "default", snapshot("sess-mut", running = true))
        bubbleVm.openCreatedSession("m-sync", "default", snapshot("sess-mut", running = true))
        awaitCondition("both running on sess-mut") {
            fullVm.uiState.value.isRunning && bubbleVm.uiState.value.isRunning
        }

        // Steer in bubble -> appears in full chat.
        bubbleVm.steerTurn(textOverride = "Steer from bubble")
        awaitCondition("steer synced to full chat") {
            fullVm.uiState.value.timeline.any {
                it is TimelineItem.UserMessage && it.text == "Steer from bubble" && it.isSteer
            }
        }

        // /btw side command in bubble -> appears in full chat.
        bubbleVm.sendPrompt(textOverride = "/btw quick status check")
        awaitCondition("side agent prompt synced to full chat") {
            fullVm.uiState.value.timeline.any {
                it is TimelineItem.UserMessage && it.text == "/btw quick status check"
            }
        }

        // Settle running state, then rewind in bubble -> full chat reloads transcript.
        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":10,"session_id":"sess-mut","payload":{"text":"Done"}}}""")
        awaitCondition("both idle") { !fullVm.uiState.value.isRunning && !bubbleVm.uiState.value.isRunning }

        bubbleVm.rewindToUserMessage(rowId = 10L)
        awaitCondition("rewind reloaded transcript in both bubble and full chat") {
            val fullUsers = fullVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            transcriptReloads.get() >= 2 &&
                fullUsers.size == 1 &&
                fullUsers.single().text == "Kept prompt"
        }
    }

    @Test
    fun notificationQuickReply_appearsInBothFullChatAndBubbleChat() {
        connectAndAwait()
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-qr","status":"started","authority_epoch":1,"execution_generation":2,"user_row_id":55}}""",
                )
                true
            } else {
                false
            }
        }

        fullVm.openCreatedSession("m-sync", "default", snapshot("sess-qr"))
        bubbleVm.openCreatedSession("m-sync", "default", snapshot("sess-qr"))
        awaitCondition("both open on sess-qr") {
            fullVm.uiState.value.activeSessionId == "sess-qr" &&
                bubbleVm.uiState.value.activeSessionId == "sess-qr"
        }

        val receiver = HyloNotificationActionReceiver().apply {
            gatewaySessionEngine = sessionEngine
            engineScope = this@BubbleFullChatSyncTest.engineScope
            pendingSubmissionDao = database.pendingSubmissionDao()
            chatSessionSyncCoordinator = sharedCoordinator
        }
        val intent = HyloSystemIntents.notificationQuickReplyIntent(
            context = context,
            machineId = "m-sync",
            profileName = "default",
            sessionId = "sess-qr",
            notificationId = 700,
        )
        val remoteResults = Bundle().apply {
            putCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, "Reply from shade")
        }
        val handled = runBlocking { receiver.handleAction(context, intent, remoteResults) }
        assertTrue(handled)

        awaitCondition("quick reply visible in both full chat and bubble") {
            fullVm.uiState.value.timeline.any {
                it is TimelineItem.UserMessage && it.text == "Reply from shade" && it.rowId == 55L
            } && bubbleVm.uiState.value.timeline.any {
                it is TimelineItem.UserMessage && it.text == "Reply from shade" && it.rowId == 55L
            }
        }
    }

    @Test
    fun reconnectOutboxFlush_dispatchesOnceAndSyncsToBothSurfaces() {
        val submitCount = AtomicInteger(0)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-outbox","stored_session_id":"sess-outbox","messages":[],"messages_omitted":true,"running":false,"authority_epoch":1,"revision":1,"execution_generation":1,"pending":[],"prompts":[],"info":{"title":"Outbox Thread"}}}""",
                    )
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-outbox","reset":false,"rows":[]}}""")
                    true
                }
                GatewayMethods.PROMPT_SUBMIT -> {
                    submitCount.incrementAndGet()
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-ob","status":"started","authority_epoch":1,"execution_generation":2,"user_row_id":88}}""",
                    )
                    true
                }
                else -> false
            }
        }

        fullVm.openCreatedSession("m-sync", "default", snapshot("sess-outbox"))
        bubbleVm.openCreatedSession("m-sync", "default", snapshot("sess-outbox"))
        awaitCondition("both open before connect") {
            fullVm.uiState.value.activeSessionId == "sess-outbox" &&
                bubbleVm.uiState.value.activeSessionId == "sess-outbox"
        }

        runBlocking {
            database.pendingSubmissionDao().enqueueIdempotent(
                PendingSubmissionEntity(
                    submissionId = "offline-sub-1",
                    machineId = "m-sync",
                    profileName = "default",
                    sessionId = "sess-outbox",
                    text = "Offline queued prompt",
                    attachmentPathsJson = "[]",
                    queued = false,
                    status = PendingSubmissionStatus.PENDING,
                    createdAtEpochMs = 1_500L,
                ),
            )
        }

        connectAndAwait()
        awaitCondition("offline prompt flushed once and synced to both surfaces") {
            val fullUsers = fullVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            val bubbleUsers = bubbleVm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>()
            fullUsers.any { it.text == "Offline queued prompt" && it.rowId == 88L } &&
                bubbleUsers.any { it.text == "Offline queued prompt" && it.rowId == 88L }
        }
        assertEquals("Shared coordinator must prevent duplicate outbox dispatch", 1, submitCount.get())
        assertFalse(fullVm.uiState.value.pendingOutbox.isNotEmpty())
        assertFalse(bubbleVm.uiState.value.pendingOutbox.isNotEmpty())
    }
}
