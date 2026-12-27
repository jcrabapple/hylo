package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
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
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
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
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class RoomTranscriptCacheTest {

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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-cache","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_cache","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-cache",
                displayName = "Cache Host",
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
                accessToken = "at_cache",
                refreshToken = "rt_cache",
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

    private fun newVm(
        nowMs: () -> Long = { 10_000L },
        cacheDao: SessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
        draftPersistScope: CoroutineScope? = null,
        defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ChatThreadViewModel {
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            clockMs = nowMs,
            draftPersistScope = draftPersistScope,
            sessionTranscriptCacheDao = cacheDao,
            defaultDispatcher = defaultDispatcher,
            ioDispatcher = ioDispatcher,
        )
        createdViewModels += vm
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return vm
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
        sessionEngine.connect("m-cache")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
    }

    @Test
    fun cachedChat_opensOfflineImmediatelyAndRefreshesOnReconnect() {
        // 1. Seed Room transcript cache (simulating a previously opened chat before cold start)
        runBlocking {
            database.sessionTranscriptCacheDao().upsertAndEvict(
                SessionTranscriptCacheEntity.fromRows(
                    machineId = "m-cache",
                    profileName = "default",
                    sessionId = "sess-cached-1",
                    rows = listOf(
                        StoredTranscriptRow(role = "user", text = "Cached question", rowId = 1L),
                        StoredTranscriptRow(role = "assistant", text = "Cached answer", rowId = 2L),
                    ),
                    sessionTitle = "Cached Session",
                    modelLabel = "gemini-4-carbon",
                    cachedAtEpochMs = 5_000L,
                ),
            )
        }

        // 2. Open existing session while offline in a fresh ViewModel (cold start)
        val vm = newVm(nowMs = { 20_000L })
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-cached-1",
            fallbackTitle = "Cached Session",
        )

        awaitCondition("cached timeline hydrated offline") {
            val state = vm.uiState.value
            !state.isLoadingTranscript &&
                state.isShowingCachedTranscript &&
                state.timeline.size == 2
        }

        val offlineState = vm.uiState.value
        assertNull(offlineState.transcriptLoadError)
        assertTrue(offlineState.isShowingCachedTranscript)
        assertEquals(5_000L, offlineState.cachedTranscriptUpdatedAtEpochMs)
        assertEquals("Cached question", (offlineState.timeline[0] as TimelineItem.UserMessage).text)

        // 3. Reconnect gateway with fresh transcript turns -> must refresh in place and clear offline banner
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    val snapJson = HyloJson.encodeToString(
                        CanonicalSnapshot.serializer(),
                        CanonicalSnapshot(
                            sessionId = "sess-cached-1",
                            storedSessionId = "sess-cached-1",
                            info = CanonicalSnapshotInfo(title = "Cached Session", model = "gemini-4-carbon"),
                        ),
                    )
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-cached-1","rows":[""" +
                            """{"row_kind":"message","role":"user","text":"Cached question","row_id":1},""" +
                            """{"row_kind":"message","role":"assistant","text":"Cached answer","row_id":2},""" +
                            """{"row_kind":"message","role":"user","text":"Fresh turn after reconnect","row_id":3}""" +
                            """]}}""",
                    )
                    true
                }
                else -> false
            }
        }

        connectAndAwait()

        awaitCondition("live transcript refreshed on reconnect") {
            val state = vm.uiState.value
            !state.isShowingCachedTranscript &&
                state.transcriptLoadError == null &&
                state.timeline.size == 3
        }

        var cachedAfterRefresh: SessionTranscriptCacheEntity? = null
        awaitCondition("async transcript cache persisted after refresh") {
            cachedAfterRefresh = runBlocking {
                database.sessionTranscriptCacheDao().get("m-cache", "default", "sess-cached-1")
            }
            cachedAfterRefresh?.decodeRows()?.size == 3
        }
        assertNotNull(cachedAfterRefresh)
        assertEquals(3, cachedAfterRefresh!!.decodeRows().size)
        assertEquals("Fresh turn after reconnect", cachedAfterRefresh!!.decodeRows()[2].text)
    }

    @Test
    fun reloadSessionSnapshotAndTranscript_updatesUiTimelineWhileCacheUpsertIsBlockedOnLatch() {
        val upsertEntered = CountDownLatch(1)
        val releaseUpsert = CountDownLatch(1)
        val blockingDao = object : SessionTranscriptCacheDao by database.sessionTranscriptCacheDao() {
            override suspend fun upsertAndEvict(
                entry: SessionTranscriptCacheEntity,
                maxEntriesPerMachine: Int,
            ) {
                upsertEntered.countDown()
                assertTrue("Timed out waiting for releaseUpsert", releaseUpsert.await(5, TimeUnit.SECONDS))
                database.sessionTranscriptCacheDao().upsertAndEvict(entry, maxEntriesPerMachine)
            }
        }

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    val snapJson = HyloJson.encodeToString(
                        CanonicalSnapshot.serializer(),
                        CanonicalSnapshot(
                            sessionId = "sess-latch-1",
                            storedSessionId = "sess-latch-1",
                            info = CanonicalSnapshotInfo(title = "Latch Chat", model = "gemini-4-carbon"),
                        ),
                    )
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-latch-1","rows":[""" +
                            """{"row_kind":"message","role":"user","text":"Hello without waiting for Room","row_id":1},""" +
                            """{"row_kind":"message","role":"assistant","text":"Fresh reply rendered immediately","row_id":2}""" +
                            """]}}""",
                    )
                    true
                }
                else -> false
            }
        }

        connectAndAwait()
        val vm = newVm(cacheDao = blockingDao)
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-latch-1",
            fallbackTitle = "Latch Chat",
        )

        // UI state MUST update before releaseUpsert is opened
        awaitCondition("uiState.timeline updated while upsertAndEvict is still blocked") {
            val state = vm.uiState.value
            !state.isLoadingTranscript &&
                !state.isShowingCachedTranscript &&
                state.timeline.size == 2
        }
        assertEquals(
            "Hello without waiting for Room",
            (vm.uiState.value.timeline[0] as TimelineItem.UserMessage).text,
        )
        assertTrue(
            "Expected background upsertAndEvict to start",
            upsertEntered.await(5, TimeUnit.SECONDS),
        )
        // Cache should not yet be written because releaseUpsert is still held
        assertNull(runBlocking { database.sessionTranscriptCacheDao().get("m-cache", "default", "sess-latch-1") })

        releaseUpsert.countDown()
        awaitCondition("background cache write completed after latch release") {
            runBlocking {
                database.sessionTranscriptCacheDao().get("m-cache", "default", "sess-latch-1")
            }?.decodeRows()?.size == 2
        }
    }

    @Test
    fun transcriptHydrationReloadAndPagination_executeOnInjectedCpuAndIoDispatchersOffMainThread() {
        val mainThreadName = Thread.currentThread().name
        val cpuExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "hylo-test-cpu").apply { isDaemon = true }
        }
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "hylo-test-io").apply { isDaemon = true }
        }
        val cpuDispatcher = cpuExecutor.asCoroutineDispatcher()
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val observedOps = ConcurrentHashMap<String, String>()
            val daoThreads = ConcurrentHashMap<String, String>()
            val recordingDao = object : SessionTranscriptCacheDao by database.sessionTranscriptCacheDao() {
                override suspend fun getAndTouch(
                    machineId: String,
                    profileName: String,
                    sessionId: String,
                    accessedAtEpochMs: Long,
                ): SessionTranscriptCacheEntity? {
                    daoThreads["getAndTouch"] = Thread.currentThread().name
                    return database.sessionTranscriptCacheDao().getAndTouch(
                        machineId,
                        profileName,
                        sessionId,
                        accessedAtEpochMs,
                    )
                }

                override suspend fun upsertAndEvict(
                    entry: SessionTranscriptCacheEntity,
                    maxEntriesPerMachine: Int,
                ) {
                    daoThreads["upsertAndEvict"] = Thread.currentThread().name
                    database.sessionTranscriptCacheDao().upsertAndEvict(entry, maxEntriesPerMachine)
                }
            }

            runBlocking {
                database.sessionTranscriptCacheDao().upsertAndEvict(
                    SessionTranscriptCacheEntity.fromRows(
                        machineId = "m-cache",
                        profileName = "default",
                        sessionId = "sess-dispatch-1",
                        rows = listOf(
                            StoredTranscriptRow(role = "user", text = "Cached prompt", rowId = 10L),
                            StoredTranscriptRow(role = "assistant", text = "Cached reply", rowId = 11L),
                        ),
                        sessionTitle = "Dispatch Test",
                        modelLabel = "gemini-4-carbon",
                        cachedAtEpochMs = 5_000L,
                    ),
                )
            }

            val vm = newVm(
                cacheDao = recordingDao,
                defaultDispatcher = cpuDispatcher,
                ioDispatcher = ioDispatcher,
            )
            vm.transcriptWorkObserverForTesting = { op, threadName ->
                observedOps[op] = threadName
            }

            // 1. Offline cached hydration
            vm.openExistingSession(
                machineId = "m-cache",
                profileName = "default",
                sessionId = "sess-dispatch-1",
                fallbackTitle = "Dispatch Test",
            )
            awaitCondition("cached hydration finished") {
                vm.uiState.value.isShowingCachedTranscript && vm.uiState.value.timeline.size == 2
            }

            // 2. Network reload + async cache write
            rpcHandlerRef.set { ws, frame ->
                val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.SESSION_RESUME -> {
                        val snapJson = HyloJson.encodeToString(
                            CanonicalSnapshot.serializer(),
                            CanonicalSnapshot(
                                sessionId = "sess-dispatch-1",
                                storedSessionId = "sess-dispatch-1",
                                info = CanonicalSnapshotInfo(title = "Dispatch Test", model = "gemini-4-carbon"),
                            ),
                        )
                        ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                        true
                    }
                    GatewayMethods.SESSION_TRANSCRIPT -> {
                        val cursor = frame["params"]?.jsonObject?.get("cursor")?.jsonPrimitive?.content
                        if (cursor == "cursor-older") {
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-dispatch-1","rows":[""" +
                                    """{"row_kind":"message","role":"user","text":"Older prompt","row_id":1},""" +
                                    """{"row_kind":"message","role":"assistant","text":"Older reply","row_id":2}""" +
                                    """]}}""",
                            )
                        } else {
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-dispatch-1","next_cursor":"cursor-older","rows":[""" +
                                    """{"row_kind":"message","role":"user","text":"Fresh prompt","row_id":10},""" +
                                    """{"row_kind":"message","role":"assistant","text":"Fresh reply","row_id":11}""" +
                                    """]}}""",
                            )
                        }
                        true
                    }
                    else -> false
                }
            }
            connectAndAwait()
            awaitCondition("network reload completed") {
                val s = vm.uiState.value
                !s.isShowingCachedTranscript && s.nextTranscriptCursor == "cursor-older" && s.timeline.size == 2
            }
            awaitCondition("async cache write completed") {
                daoThreads.containsKey("upsertAndEvict") && observedOps.containsKey("persist.fromRows")
            }

            // 3. Older-page pagination
            vm.loadOlderTranscript()
            awaitCondition("older transcript page loaded") {
                val s = vm.uiState.value
                !s.isLoadingOlderTranscript && s.timeline.size == 4
            }

            val expectedCpuOps = listOf(
                "hydrate.decodeRows",
                "hydrate.normalizeChronologicalOrder",
                "hydrate.mapStoredRowsToTimelineWithRanges",
                "reload.normalizeChronologicalOrder",
                "reload.mapStoredRowsToTimelineWithRanges",
                "persist.fromRows",
                "pagination.normalizeChronologicalOrder",
                "pagination.mapStoredRowsToTimelineWithRanges",
            )
            for (op in expectedCpuOps) {
                val thread = observedOps[op]
                assertTrue(
                    "Expected $op on injected CPU dispatcher, but was $thread",
                    thread?.startsWith("hylo-test-cpu") == true,
                )
                assertFalse("Expected $op off main thread", thread == mainThreadName)
            }
            assertTrue(
                "Expected getAndTouch on injected IO dispatcher, but was ${daoThreads["getAndTouch"]}",
                daoThreads["getAndTouch"]?.startsWith("hylo-test-io") == true,
            )
            assertTrue(
                "Expected upsertAndEvict on injected IO dispatcher, but was ${daoThreads["upsertAndEvict"]}",
                daoThreads["upsertAndEvict"]?.startsWith("hylo-test-io") == true,
            )
        } finally {
            cpuDispatcher.close()
            ioDispatcher.close()
            cpuExecutor.shutdownNow()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun supersedingCacheWrite_preventsEarlierReloadFromOverwritingNewerCachedPage() {
        val firstWriteStarted = CountDownLatch(1)
        val releaseFirstWrite = CountDownLatch(1)
        val writeAttempt = AtomicInteger(0)

        val gatedDao = object : SessionTranscriptCacheDao by database.sessionTranscriptCacheDao() {
            override suspend fun upsertAndEvict(
                entry: SessionTranscriptCacheEntity,
                maxEntriesPerMachine: Int,
            ) {
                val attempt = writeAttempt.incrementAndGet()
                if (attempt == 1) {
                    firstWriteStarted.countDown()
                    releaseFirstWrite.await(5, TimeUnit.SECONDS)
                }
                database.sessionTranscriptCacheDao().upsertAndEvict(entry, maxEntriesPerMachine)
            }
        }

        val reloadCount = AtomicInteger(0)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    val snapJson = HyloJson.encodeToString(
                        CanonicalSnapshot.serializer(),
                        CanonicalSnapshot(
                            sessionId = "sess-supersede-1",
                            storedSessionId = "sess-supersede-1",
                            info = CanonicalSnapshotInfo(title = "Supersede Chat"),
                        ),
                    )
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val n = reloadCount.incrementAndGet()
                    val text = if (n == 1) "Stale page 1" else "Fresh page 2"
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-supersede-1","rows":[""" +
                            """{"row_kind":"message","role":"user","text":"$text","row_id":$n}""" +
                            """]}}""",
                    )
                    true
                }
                else -> false
            }
        }

        connectAndAwait()
        val vm = newVm(cacheDao = gatedDao)
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-supersede-1",
            fallbackTitle = "Supersede Chat",
        )

        awaitCondition("first reload rendered") {
            (vm.uiState.value.timeline.firstOrNull() as? TimelineItem.UserMessage)?.text == "Stale page 1"
        }
        assertTrue("first cache write started", firstWriteStarted.await(5, TimeUnit.SECONDS))

        // Trigger a second reload while the first write is still in flight
        vm.retryLoadTranscript()
        awaitCondition("second reload rendered") {
            (vm.uiState.value.timeline.firstOrNull() as? TimelineItem.UserMessage)?.text == "Fresh page 2"
        }

        // Release the first write; the second write must wait for it and win
        releaseFirstWrite.countDown()
        awaitCondition("newer page persisted as final cache state") {
            val cached = runBlocking {
                database.sessionTranscriptCacheDao().get("m-cache", "default", "sess-supersede-1")
            }
            cached?.decodeRows()?.singleOrNull()?.text == "Fresh page 2"
        }
    }

    @Test
    fun switchingSessions_allowsCompletedReloadCacheWriteOnDraftPersistScopeWithoutCorruptingActiveSession() {
        val writeStarted = CountDownLatch(1)
        val releaseWrite = CountDownLatch(1)
        val gatedDao = object : SessionTranscriptCacheDao by database.sessionTranscriptCacheDao() {
            override suspend fun upsertAndEvict(
                entry: SessionTranscriptCacheEntity,
                maxEntriesPerMachine: Int,
            ) {
                if (entry.sessionId == "sess-a") {
                    writeStarted.countDown()
                    releaseWrite.await(5, TimeUnit.SECONDS)
                }
                database.sessionTranscriptCacheDao().upsertAndEvict(entry, maxEntriesPerMachine)
            }
        }

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val sid = frame["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content ?: "sess-a"
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    val snapJson = HyloJson.encodeToString(
                        CanonicalSnapshot.serializer(),
                        CanonicalSnapshot(
                            sessionId = sid,
                            storedSessionId = sid,
                            info = CanonicalSnapshotInfo(title = "Title $sid"),
                        ),
                    )
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","rows":[""" +
                            """{"row_kind":"message","role":"user","text":"Message for $sid","row_id":1}""" +
                            """]}}""",
                    )
                    true
                }
                else -> false
            }
        }

        connectAndAwait()
        val vm = newVm(cacheDao = gatedDao, draftPersistScope = engineScope)
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-a",
            fallbackTitle = "Title sess-a",
        )
        awaitCondition("session A rendered") {
            vm.uiState.value.activeSessionId == "sess-a" &&
                (vm.uiState.value.timeline.firstOrNull() as? TimelineItem.UserMessage)?.text == "Message for sess-a"
        }
        assertTrue("session A cache write started", writeStarted.await(5, TimeUnit.SECONDS))

        // Switch to session B while session A's cache write is still blocked
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-b",
            fallbackTitle = "Title sess-b",
        )
        awaitCondition("session B rendered") {
            vm.uiState.value.activeSessionId == "sess-b" &&
                (vm.uiState.value.timeline.firstOrNull() as? TimelineItem.UserMessage)?.text == "Message for sess-b"
        }

        // Release session A's cache write; it should finish on draftPersistScope without affecting session B
        releaseWrite.countDown()
        awaitCondition("both session A and session B persisted in cache") {
            runBlocking {
                val a = database.sessionTranscriptCacheDao().get("m-cache", "default", "sess-a")
                val b = database.sessionTranscriptCacheDao().get("m-cache", "default", "sess-b")
                a?.decodeRows()?.singleOrNull()?.text == "Message for sess-a" &&
                    b?.decodeRows()?.singleOrNull()?.text == "Message for sess-b"
            }
        }
        assertEquals("sess-b", vm.uiState.value.activeSessionId)
        assertEquals(
            "Message for sess-b",
            (vm.uiState.value.timeline.single() as TimelineItem.UserMessage).text,
        )
    }

    @Test
    fun uncachedChat_surfacesExplicitErrorOfflineAndRecoversOnManualRetry() {
        val vm = newVm()
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-uncached-1",
            fallbackTitle = "Older Chat",
        )

        awaitCondition("explicit transcript load error surfaced") {
            val state = vm.uiState.value
            !state.isLoadingTranscript && state.transcriptLoadError != null
        }

        val errorState = vm.uiState.value
        assertTrue(errorState.timeline.isEmpty())
        assertFalse(errorState.isShowingCachedTranscript)
        assertNotNull(errorState.transcriptLoadError)

        // Connect with a failing transcript RPC first, then succeed on manual Retry
        val transcriptAttempts = AtomicInteger(0)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    val snapJson = HyloJson.encodeToString(
                        CanonicalSnapshot.serializer(),
                        CanonicalSnapshot(
                            sessionId = "sess-uncached-1",
                            storedSessionId = "sess-uncached-1",
                            info = CanonicalSnapshotInfo(title = "Older Chat"),
                        ),
                    )
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snapJson}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    if (transcriptAttempts.incrementAndGet() == 1) {
                        ws.send("""{"jsonrpc":"2.0","id":"$id","error":{"code":-32000,"message":"Temporary backend failure"}}""")
                    } else {
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-uncached-1","rows":[""" +
                                """{"row_kind":"message","role":"user","text":"Recovered message","row_id":10}""" +
                                """]}}""",
                        )
                    }
                    true
                }
                else -> false
            }
        }

        connectAndAwait()

        awaitCondition("first connected attempt failed and kept error state") {
            transcriptAttempts.get() >= 1 &&
                !vm.uiState.value.isLoadingTranscript &&
                vm.uiState.value.transcriptLoadError != null
        }

        // Manual retry succeeds and clears error
        vm.retryLoadTranscript()

        awaitCondition("manual retry restored transcript and cleared error") {
            val state = vm.uiState.value
            state.transcriptLoadError == null &&
                !state.isLoadingTranscript &&
                state.timeline.size == 1
        }
        assertEquals("Recovered message", (vm.uiState.value.timeline[0] as TimelineItem.UserMessage).text)
    }

    @Test
    fun autoResume_preservesSilentCleanupWhenBothResumeAndTranscriptRpcsFail() {
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            when (frame["method"]?.jsonPrimitive?.content) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","error":{"code":-32004,"message":"Session not found"}}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","error":{"code":-32004,"message":"Session not found"}}""")
                    true
                }
                else -> false
            }
        }
        connectAndAwait()

        val vm = newVm()
        vm.openExistingSession(
            machineId = "m-cache",
            profileName = "default",
            sessionId = "sess-deleted-on-host",
            fallbackTitle = "Deleted Chat",
            isAutoResume = true,
        )

        awaitCondition("auto-resumed deleted session closed silently") {
            vm.uiState.value.activeSessionId == null &&
                vm.uiState.value.transcriptLoadError == null
        }
    }

    @Test
    fun chatThreadScreen_showsOfflineBannerForCachedTimelineAndErrorRetryInsteadOfEmptyStage() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var retryClicks = 0

        val errorUiState = ChatThreadUiState(
            machineId = "m-cache",
            profileName = "default",
            activeSessionId = "sess-err-1",
            sessionTitle = "Uncached Chat",
            connectionStatus = ConnectionStatus.Disconnected,
            isLoadingTranscript = false,
            transcriptLoadError = "You're offline. Connect to your gateway and tap Retry to load this conversation.",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true, amoledBlack = true) {
                ChatThreadScreen(
                    uiState = errorUiState,
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                    onRetryLoadTranscript = { retryClicks++ },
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
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TRANSCRIPT_ERROR_STATE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_EMPTY_STAGE).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TRANSCRIPT_RETRY_BUTTON).assertIsDisplayed().performClick()
        assertEquals(1, retryClicks)
    }

    @Test
    fun chatThreadScreen_showsOfflineCacheBannerWhenDisplayingCachedTranscript() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        val cachedUiState = ChatThreadUiState(
            machineId = "m-cache",
            profileName = "default",
            activeSessionId = "sess-cached-ui",
            sessionTitle = "Offline Thread",
            connectionStatus = ConnectionStatus.Disconnected,
            isLoadingTranscript = false,
            isShowingCachedTranscript = true,
            cachedTranscriptUpdatedAtEpochMs = 5_000L,
            timeline = listOf(
                TimelineItem.UserMessage(
                    itemKey = "cache_u1",
                    text = "Hello from offline cache",
                    rowId = 1L,
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true, amoledBlack = true) {
                ChatThreadScreen(
                    uiState = cachedUiState,
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                    onRetryLoadTranscript = {},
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
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_OFFLINE_CACHE_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithText("Hello from offline cache").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_EMPTY_STAGE).assertDoesNotExist()
    }
}
