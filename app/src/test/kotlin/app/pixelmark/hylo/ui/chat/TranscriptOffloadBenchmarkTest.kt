package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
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
import app.pixelmark.hylo.core.protocol.StoredTranscriptResult
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.lang.management.ManagementFactory
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class TranscriptOffloadBenchmarkTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val createdViewModels = mutableListOf<ChatThreadViewModel>()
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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-bench","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_bench","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-bench",
                displayName = "Bench Host",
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
                accessToken = "at_bench",
                refreshToken = "rt_bench",
            )
        }
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        createdViewModels.clear()
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        collectorScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun build100RowTranscript(startRowId: Long): List<StoredTranscriptRow> {
        val rows = ArrayList<StoredTranscriptRow>(100)
        val markdownBody = buildString {
            append("## Analysis summary\n\n")
            append("Here are the **key findings** from the run:\n")
            append("- Verified `ChatThreadViewModel` hydration path\n")
            append("- Checked `SessionTranscriptCacheDao` eviction bounds\n\n")
            append("```kotlin\nfun sample(x: Int): Int = x * 2 + 1\n```\n")
            append("Additional context paragraph with [links](https://example.com) and inline `code` spans.\n")
        }
        val toolOutput = (1..12).joinToString("\n") { line ->
            "line $line: status=ok duration_ms=${line * 7} path=/app/hylo/module_$line/File.kt"
        }
        var rowId = startRowId
        // 25 turns * 4 rows each = 100 rows (user, assistant tool call, tool result, assistant markdown reply)
        for (turn in 0 until 25) {
            val tsBase = 1_700_000_000.0 + (startRowId + turn * 4).toDouble()
            rows += StoredTranscriptRow(
                rowKind = "message",
                role = "user",
                text = "Turn $turn: Please inspect module $turn and summarize the markdown report and tool output.",
                timestamp = tsBase,
                rowId = rowId++,
            )
            val callId = "call_${startRowId}_$turn"
            rows += StoredTranscriptRow(
                rowKind = "tool_call",
                role = "assistant",
                name = "read_file",
                toolCallId = callId,
                args = buildJsonObject {
                    put("path", JsonPrimitive("/app/hylo/src/Module$turn.kt"))
                    put("start_line", JsonPrimitive(1))
                    put("end_line", JsonPrimitive(200))
                },
                reasoning = "Inspecting module $turn to verify transcript mapping and cache persistence behavior.",
                timestamp = tsBase + 1.0,
                rowId = rowId++,
            )
            rows += StoredTranscriptRow(
                rowKind = "tool_result",
                role = "tool",
                name = "read_file",
                toolCallId = callId,
                text = toolOutput,
                timestamp = tsBase + 2.0,
                rowId = rowId++,
            )
            rows += StoredTranscriptRow(
                rowKind = "message",
                role = "assistant",
                text = "Turn $turn:\n$markdownBody",
                reasoning = "Synthesizing findings for turn $turn across all inspected files.",
                timestamp = tsBase + 3.0,
                rowId = rowId++,
            )
        }
        return rows
    }

    private fun newVm(): ChatThreadViewModel {
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            clockMs = { 50_000L },
            sessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
        )
        createdViewModels += vm
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return vm
    }

    private fun awaitMeasuringMainThreadCpuNs(
        description: String,
        timeoutMs: Long = 10_000L,
        predicate: () -> Boolean,
    ): Long {
        val threadBean = ManagementFactory.getThreadMXBean()
        var mainCpuNs = 0L
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val startCpu = threadBean.currentThreadCpuTime
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            mainCpuNs += (threadBean.currentThreadCpuTime - startCpu)
            if (predicate()) return mainCpuNs
            Thread.sleep(5L)
        }
        val startCpu = threadBean.currentThreadCpuTime
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        mainCpuNs += (threadBean.currentThreadCpuTime - startCpu)
        if (!predicate()) {
            throw AssertionError("Timed out waiting for: $description")
        }
        return mainCpuNs
    }

    @Test
    fun benchmark100RowTranscriptMainThreadCpuTime() {
        val latestRows = build100RowTranscript(startRowId = 101L)
        val olderRows = build100RowTranscript(startRowId = 1L)

        val latestTranscriptResultJson = HyloJson.encodeToString(
            StoredTranscriptResult.serializer(),
            StoredTranscriptResult(
                sessionId = "sess-bench",
                rows = latestRows,
                nextCursor = "cursor-page-2",
            ),
        )
        val olderTranscriptResultJson = HyloJson.encodeToString(
            StoredTranscriptResult.serializer(),
            StoredTranscriptResult(
                sessionId = "sess-bench",
                rows = olderRows,
                nextCursor = null,
            ),
        )
        val snapJson = HyloJson.encodeToString(
            CanonicalSnapshot.serializer(),
            CanonicalSnapshot(
                sessionId = "sess-bench",
                storedSessionId = "sess-bench",
                info = CanonicalSnapshotInfo(title = "Benchmark Chat", model = "gemini-4-carbon"),
            ),
        )

        runBlocking {
            database.sessionTranscriptCacheDao().upsertAndEvict(
                SessionTranscriptCacheEntity.fromRows(
                    machineId = "m-bench",
                    profileName = "default",
                    sessionId = "sess-bench",
                    rows = latestRows,
                    nextCursor = "cursor-page-2",
                    sessionTitle = "Benchmark Chat",
                    modelLabel = "gemini-4-carbon",
                    cachedAtEpochMs = 40_000L,
                ),
            )
        }

        val warmupIterations = 2
        val measuredIterations = 5
        val hydrationSamplesMs = mutableListOf<Double>()
        val reloadSamplesMs = mutableListOf<Double>()
        val paginationSamplesMs = mutableListOf<Double>()

        // 1. Measure cached hydration offline
        for (i in 0 until (warmupIterations + measuredIterations)) {
            val vm = newVm()
            val threadBean = ManagementFactory.getThreadMXBean()
            val startCpu = threadBean.currentThreadCpuTime
            vm.openExistingSession(
                machineId = "m-bench",
                profileName = "default",
                sessionId = "sess-bench",
                fallbackTitle = "Benchmark Chat",
            )
            var cpuNs = threadBean.currentThreadCpuTime - startCpu
            cpuNs += awaitMeasuringMainThreadCpuNs("cached hydration iter $i") {
                val s = vm.uiState.value
                !s.isLoadingTranscript && s.isShowingCachedTranscript && s.timeline.size == 50
            }
            if (i >= warmupIterations) {
                hydrationSamplesMs += cpuNs / 1_000_000.0
            }
            vm.viewModelScope.cancel()
        }

        // 2. Connect gateway and measure network reload + older-page pagination
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val cursor = frame["params"]?.jsonObject?.get("cursor")?.jsonPrimitive?.content
                    val body = if (cursor == "cursor-page-2") olderTranscriptResultJson else latestTranscriptResultJson
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$body}""")
                    true
                }
                else -> false
            }
        }
        sessionEngine.connect("m-bench")
        awaitMeasuringMainThreadCpuNs("gateway connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }

        for (i in 0 until (warmupIterations + measuredIterations)) {
            val vm = newVm()
            val threadBean = ManagementFactory.getThreadMXBean()

            // Reload (open uncached session id or retryLoadTranscript after opening)
            val startReloadCpu = threadBean.currentThreadCpuTime
            vm.openExistingSession(
                machineId = "m-bench",
                profileName = "default",
                sessionId = "sess-bench",
                fallbackTitle = "Benchmark Chat",
            )
            var reloadCpuNs = threadBean.currentThreadCpuTime - startReloadCpu
            reloadCpuNs += awaitMeasuringMainThreadCpuNs("network reload iter $i") {
                val s = vm.uiState.value
                !s.isLoadingTranscript && !s.isShowingCachedTranscript && s.timeline.size == 50 && s.nextTranscriptCursor == "cursor-page-2"
            }

            // Pagination (loadOlderTranscript)
            val startPageCpu = threadBean.currentThreadCpuTime
            vm.loadOlderTranscript()
            var pageCpuNs = threadBean.currentThreadCpuTime - startPageCpu
            pageCpuNs += awaitMeasuringMainThreadCpuNs("older pagination iter $i") {
                val s = vm.uiState.value
                !s.isLoadingOlderTranscript && s.timeline.size == 100
            }

            if (i >= warmupIterations) {
                reloadSamplesMs += reloadCpuNs / 1_000_000.0
                paginationSamplesMs += pageCpuNs / 1_000_000.0
            }
            vm.viewModelScope.cancel()
        }

        fun List<Double>.median(): Double = sorted()[size / 2]
        println(
            "BENCHMARK_RESULT hydration_median_ms=${"%.3f".format(hydrationSamplesMs.median())} " +
                "reload_median_ms=${"%.3f".format(reloadSamplesMs.median())} " +
                "pagination_median_ms=${"%.3f".format(paginationSamplesMs.median())} " +
                "hydration_all=${hydrationSamplesMs.map { "%.2f".format(it) }} " +
                "reload_all=${reloadSamplesMs.map { "%.2f".format(it) }} " +
                "pagination_all=${paginationSamplesMs.map { "%.2f".format(it) }}",
        )
        assertTrue(hydrationSamplesMs.isNotEmpty())
        assertTrue(reloadSamplesMs.isNotEmpty())
        assertTrue(paginationSamplesMs.isNotEmpty())
    }
}
