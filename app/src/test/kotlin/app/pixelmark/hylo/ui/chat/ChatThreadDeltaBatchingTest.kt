package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatThreadDeltaBatchingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var genUiRepo: GenUiBoardRepository
    private lateinit var genUiRegistry: GenUiLivingBoardRegistry
    private lateinit var favoritesRepository: MessageFavoritesRepository
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val activeViewModels = CopyOnWriteArrayList<ChatThreadViewModel>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val favFile = File(tempFolder.newFolder("delta_batch_favs"), "favorites.preferences_pb")
        favoritesRepository = MessageFavoritesRepository(
            PreferenceDataStoreFactory.create(scope = engineScope, produceFile = { favFile }),
        )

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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-batch","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_batch","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-batch",
                displayName = "Batch Host",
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
                accessToken = "batch-token",
                refreshToken = "batch-refresh",
            )
        }

        genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        genUiRegistry = GenUiLivingBoardRegistry()

        sessionEngine.connect("m-batch")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        collectorScope.cancel()
        for (vm in activeViewModels) {
            vm.viewModelScope.cancel()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun createViewModel(deltaBatchIntervalMs: Long = ChatThreadViewModel.DEFAULT_DELTA_BATCH_INTERVAL_MS): ChatThreadViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            messageFavoritesRepository = favoritesRepository,
            deltaBatchIntervalMs = deltaBatchIntervalMs,
        )
        activeViewModels.add(vm)
        collectorScope.launch { vm.uiState.collect {} }
        return vm
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(15L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) {
            val tl = activeViewModels.lastOrNull()?.uiState?.value?.timeline
            val isRunning = activeViewModels.lastOrNull()?.uiState?.value?.isRunning
            val flushes = activeViewModels.lastOrNull()?.deltaFlushCountForTesting()
            throw AssertionError("Timed out waiting for: $description (isRunning=$isRunning, flushes=$flushes, timeline=$tl)")
        }
    }

    private fun snapshot(sessionId: String, running: Boolean = true) = CanonicalSnapshot(
        sessionId = sessionId,
        storedSessionId = sessionId,
        running = running,
        authorityEpoch = 1L,
        executionGeneration = 1L,
        info = CanonicalSnapshotInfo(title = "Chat $sessionId"),
    )

    @Test
    fun rapidDeltaBurst_coalescesAtFrameCadenceAndUsesTailFastPathsAndMemoization() {
        val vm = createViewModel(deltaBatchIntervalMs = 24L)
        vm.openCreatedSession("m-batch", "default", snapshot("sess-burst"))
        awaitCondition("session open") { vm.uiState.value.activeSessionId == "sess-burst" }

        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-burst","payload":{"turn_id":"turn-burst"}}}""")
        awaitCondition("turn started") { vm.uiState.value.timeline.isNotEmpty() }

        val submissionComputesBefore = vm.submissionIdsComputeCountForTesting()
        val starredComputesBefore = vm.starredIdsComputeCountForTesting()
        val copiesBefore = vm.timelineCopyCountForTesting()

        // Fire 120 rapid deltas (reasoning + thinking + prose).
        var seq = 2
        repeat(20) { i ->
            ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"reasoning.delta","seq":${seq++},"session_id":"sess-burst","payload":{"text":"r$i "}}}""")
        }
        repeat(10) { i ->
            ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"thinking.delta","seq":${seq++},"session_id":"sess-burst","payload":{"text":"t$i "}}}""")
        }
        val expectedProse = StringBuilder()
        var offset = 0
        repeat(90) { i ->
            val chunk = "tok$i "
            expectedProse.append(chunk)
            ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":${seq++},"session_id":"sess-burst","payload":{"turn_id":"turn-burst","segment":0,"offset":$offset,"text":"$chunk"}}}""")
            offset += chunk.length
        }

        awaitCondition("all rapid deltas flushed") {
            val turn = vm.uiState.value.timeline.lastOrNull() as? TimelineItem.AssistantTurn
            val text = turn?.parts?.filterIsInstance<AssistantTurnPart.ProseSegment>()
                ?.joinToString("") { it.rawText }
                .orEmpty()
            text == expectedProse.toString()
        }

        val turn = vm.uiState.value.timeline.last() as TimelineItem.AssistantTurn
        val expectedReasoning = (0 until 20).joinToString("") { "r$it " } +
            (0 until 10).joinToString("") { "t$it " }
        assertEquals(expectedReasoning, turn.reasoning)

        // Regression guard: 120 rapid deltas must coalesce into far fewer than 120 flushes.
        val flushes = vm.deltaFlushCountForTesting()
        assertTrue("Expected frame-paced batching to coalesce 120 deltas into <=30 flushes, got $flushes", flushes in 1..30)
        // Regression guard: tail updates must not copy the full timeline list.
        assertEquals(
            "Expected zero full-timeline copies during tail streaming updates",
            copiesBefore,
            vm.timelineCopyCountForTesting(),
        )
        // Regression guard: tail-update cache fast paths must be exercised.
        assertTrue(
            "Expected TimelineMessageIdCache tail fast path to be hit",
            vm.messageIdTailFastPathCountForTesting() > 0,
        )
        assertTrue(
            "Expected TimelineBoardOccurrenceCache tail fast path to be hit",
            vm.boardOccurrenceTailFastPathCountForTesting() > 0,
        )
        // Regression guard: memoized submissionIds and starredMessageIds must not recompute during assistant tail updates.
        assertEquals(submissionComputesBefore, vm.submissionIdsComputeCountForTesting())
        assertEquals(starredComputesBefore, vm.starredIdsComputeCountForTesting())
    }

    @Test
    fun barrierEvents_flushBufferedDeltasSynchronouslyWithoutReorderingSegments() {
        // Use a long batch interval so ONLY synchronous barrier flushes can materialize deltas immediately.
        val vm = createViewModel(deltaBatchIntervalMs = 5_000L)
        vm.openCreatedSession("m-batch", "default", snapshot("sess-barriers"))
        awaitCondition("session open") { vm.uiState.value.activeSessionId == "sess-barriers" }

        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-barriers","payload":{"turn_id":"turn-b"}}}""")
        awaitCondition("turn started") { vm.uiState.value.timeline.isNotEmpty() }

        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-barriers","payload":{"turn_id":"turn-b","segment":0,"offset":0,"text":"Seg0-A "}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":3,"session_id":"sess-barriers","payload":{"turn_id":"turn-b","segment":0,"offset":7,"text":"Seg0-B"}}}""")
        // Segment seal barrier (text == null) arrives on the same _deltaEvents stream.
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":4,"session_id":"sess-barriers","payload":{"turn_id":"turn-b","segment":0,"text":null}}}""")
        awaitCondition("segment 0 flushed and sealed by text==null barrier") {
            val turn = vm.uiState.value.timeline.lastOrNull() as? TimelineItem.AssistantTurn
            val seg0 = turn?.parts?.filterIsInstance<AssistantTurnPart.ProseSegment>()?.firstOrNull()
            seg0 != null && seg0.rawText == "Seg0-A Seg0-B" && seg0.isSealed
        }

        // Buffer segment 1 delta, then trigger MessageInterim + ToolGenerating barriers.
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":5,"session_id":"sess-barriers","payload":{"turn_id":"turn-b","segment":1,"offset":0,"text":"Seg1-A"}}}""")
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.interim","seq":6,"session_id":"sess-barriers","payload":{"turn_id":"turn-b","segment":1,"text":"-Interim","already_streamed":false}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"tool.generating","seq":7,"session_id":"sess-barriers","payload":{"name":"search"}}}""")
        awaitCondition("segment 1 flushed by MessageInterim and ToolGenerating") {
            val turn = vm.uiState.value.timeline.lastOrNull() as? TimelineItem.AssistantTurn
            val seg1 = turn?.parts?.filterIsInstance<AssistantTurnPart.ProseSegment>()?.getOrNull(1)
            seg1 != null && seg1.rawText == "Seg1-A-Interim" && seg1.isSealed
        }

        // Buffer segment 2 delta, then trigger MessageComplete barrier.
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":8,"session_id":"sess-barriers","payload":{"turn_id":"turn-b","segment":2,"offset":0,"text":"Seg2-Final"}}}""")
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":9,"session_id":"sess-barriers","payload":{"text":"Seg0-A Seg0-B\n\nSeg1-A-Interim\n\nSeg2-Final"}}}""")

        awaitCondition("turn completed via barrier flushes well before 5s timer") {
            !vm.uiState.value.isRunning && vm.uiState.value.timeline.isNotEmpty()
        }

        val turn = vm.uiState.value.timeline.last() as TimelineItem.AssistantTurn
        val proseSegments = turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
        assertEquals(3, proseSegments.size)
        assertEquals("Seg0-A Seg0-B", proseSegments[0].rawText)
        assertTrue(proseSegments[0].isSealed)
        assertEquals("Seg1-A-Interim", proseSegments[1].rawText)
        assertTrue(proseSegments[1].isSealed)
        assertEquals("Seg2-Final", proseSegments[2].rawText)
    }

    @Test
    fun toggleStarMessage_midStream_flushesPendingDeltasBeforeComputingFingerprint() {
        val vm = createViewModel(deltaBatchIntervalMs = 5_000L)
        vm.openCreatedSession("m-batch", "default", snapshot("sess-star"))
        awaitCondition("session open") { vm.uiState.value.activeSessionId == "sess-star" }

        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-star","payload":{"turn_id":"turn-star"}}}""")
        awaitCondition("turn created") { vm.uiState.value.timeline.isNotEmpty() }

        val turnKey = vm.uiState.value.timeline.last().itemKey
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-star","payload":{"turn_id":"turn-star","segment":0,"offset":0,"text":"Buffered "}}}""")
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":3,"session_id":"sess-star","payload":{"turn_id":"turn-star","segment":0,"offset":9,"text":"tokens!"}}}""")

        // Give WebSocket -> GatewaySessionEngine -> collector a moment to buffer the two deltas without firing the 5s timer.
        Thread.sleep(100L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Calling toggleStarMessage must flush pending deltas synchronously before reading workingState.value.
        vm.toggleStarMessage(turnKey)

        awaitCondition("favorite persisted with full flushed tokens") {
            val favs = runBlocking { favoritesRepository.favorites.first() }
            favs.any { it.fullMarkdown == "Buffered tokens!" }
        }

        val fav = runBlocking { favoritesRepository.favorites.first() }
            .firstOrNull { it.fullMarkdown == "Buffered tokens!" }
        assertNotNull(fav)
        val expectedId = computeTimelineMessageIds(vm.uiState.value.timeline)[turnKey]
        assertEquals(expectedId, fav!!.messageId)
    }

    @Test
    fun sessionSwitch_flushesAndDoesNotLeakBufferedDeltasIntoNextSession() {
        val vm = createViewModel(deltaBatchIntervalMs = 5_000L)
        vm.openCreatedSession("m-batch", "default", snapshot("sess-A"))
        awaitCondition("session A open") { vm.uiState.value.activeSessionId == "sess-A" }

        val ws = trackedSockets.last()
        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":1,"session_id":"sess-A","payload":{"turn_id":"turn-a"}}}""")
        awaitCondition("turn A started") { vm.uiState.value.timeline.isNotEmpty() }

        ws.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","seq":2,"session_id":"sess-A","payload":{"turn_id":"turn-a","segment":0,"offset":0,"text":"Session A buffered"}}}""")
        Thread.sleep(60L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Switching to session B must flush/reset cleanly and never leak session A deltas into session B.
        vm.openCreatedSession("m-batch", "default", snapshot("sess-B", running = false))
        awaitCondition("session B open") { vm.uiState.value.activeSessionId == "sess-B" }
        assertTrue(vm.uiState.value.timeline.isEmpty())
    }
}
