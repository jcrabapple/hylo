package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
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
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.common.HubRecoveryAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatsHubBulkArchiveBenchmarkTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var server: MockWebServer
    private lateinit var rpcScheduler: ScheduledExecutorService
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, String, String, JsonObject) -> Boolean)?>(null)
    private val createdViewModels = mutableListOf<ChatsHubViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        rpcScheduler = Executors.newScheduledThreadPool(8)

        vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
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
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                val params = frame["params"] as? JsonObject ?: JsonObject(emptyMap())
                if (rpcHandlerRef.get()?.invoke(webSocket, id, method, params) == true) return
                when (method) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-bulk","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                    GatewayMethods.SESSION_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[],"scope":"stored"}}""",
                    )
                }
            }
        }

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_bulk","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        collectorScope.cancel()
        createdViewModels.forEach { it.viewModelScope.cancel() }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        rpcScheduler.shutdownNow()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private suspend fun seedAndConnect(sessionCount: Int) {
        val baseUrl = "http://127.0.0.1:${server.port}"
        database.machineDao().upsert(
            MachineEntity(
                machineId = "m-bulk",
                displayName = "Bulk Host",
                baseUrl = baseUrl,
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        database.agentProfileDao().upsert(
            AgentProfileEntity(
                machineId = "m-bulk",
                profileName = "default",
                displayName = "Default",
                description = "Default",
                modelName = "gpt-5",
                providerName = "openai",
                seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
                shapeId = AgentIdentityDefaults.DEFAULT_SHAPE_ID,
                isActiveOnHost = true,
                updatedAtEpochMs = 1_000L,
            ),
        )
        vault.saveNativeTokens(
            machineId = "m-bulk",
            accessToken = "at_bulk",
            refreshToken = "rt_bulk",
            provider = "nous",
            userId = "tester",
        )
        val rows = (1..sessionCount).map { idx ->
            SessionSummaryEntity(
                machineId = "m-bulk",
                profileName = "default",
                sessionId = "chat-$idx",
                title = "Chat $idx",
                preview = "Preview $idx",
                lastReply = "",
                model = "gpt-5",
                isArchived = false,
                lastActiveAtEpochMs = 10_000L + idx,
                updatedAtEpochMs = 10_000L + idx,
            )
        }
        database.sessionSummaryDao().upsertAll(rows)

        sessionEngine.connect("m-bulk", force = true)
        withTimeout(5_000L) {
            sessionEngine.connectionState.first { it is ConnectionStatus.Connected }
        }
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition not met within ${timeoutMs}ms", condition())
    }

    @Test
    fun bulkArchiveSelected_10Chats_batchesRoomWritesAndParallelizesCachedRevisionRpcs_benchmark() {
        runBlocking { seedAndConnect(10) }
        val countingDao = CountingSessionSummaryDao(database.sessionSummaryDao())

        // Pre-populate cached revisions (rev = 5) for all 10 chats
        (1..10).forEach { idx ->
            sessionEngine.updateCachedSessionRevision("m-bulk", "default", "chat-$idx", revision = 5L)
        }

        val mutateRpcCount = AtomicInteger(0)
        val conflictCount = AtomicInteger(0)
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val latencyMs = 50L

        rpcHandlerRef.set { ws, id, method, params ->
            if (method == GatewayMethods.SESSION_MUTATE) {
                val cur = inFlight.incrementAndGet()
                maxInFlight.accumulateAndGet(cur, ::maxOf)
                mutateRpcCount.incrementAndGet()
                val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                val expectedRev = params["expected_revision"]?.jsonPrimitive?.longOrNull ?: -1L
                rpcScheduler.schedule(
                    {
                        inFlight.decrementAndGet()
                        if (expectedRev != 5L) {
                            conflictCount.incrementAndGet()
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","error":{"code":4009,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":5}}}""",
                            )
                        } else {
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"archive","revision":6,"archived":true}}""",
                            )
                        }
                    },
                    latencyMs,
                    TimeUnit.MILLISECONDS,
                )
                true
            } else {
                false
            }
        }

        val vm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = countingDao,
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
        ).also { createdViewModels += it }

        val collector = collectorScope.launch { vm.uiState.collect {} }
        try {
            waitUntil { vm.uiState.value.sessions.size == 10 }
            val sessions = vm.uiState.value.sessions
            vm.enterSelectionMode(sessions.first())
            sessions.drop(1).forEach { vm.toggleSessionSelected(it) }
            waitUntil { vm.uiState.value.selectedSessionKeys.size == 10 }

            val closedIds = CopyOnWriteArrayList<String>()
            val startNanos = System.nanoTime()
            vm.bulkArchiveSelected(archive = true) { ids -> closedIds.addAll(ids) }
            waitUntil {
                !vm.uiState.value.isBulkOperating &&
                    vm.uiState.value.notice?.message == "Archived 10 chat(s)"
            }
            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

            // 1) Regression check: 1 RPC per chat (zero revision_conflict retries!)
            assertEquals("Cached revisions must avoid revision_conflict retries", 0, conflictCount.get())
            assertEquals("Expected exactly 10 session.mutate RPCs for 10 chats", 10, mutateRpcCount.get())

            // 2) Room writes reduced from 10 to 1 batched call for the profile
            assertEquals("Expected 0 single-row setArchived calls", 0, countingDao.singleSetArchivedCalls.get())
            assertEquals("Expected 1 batched setArchivedForSessions call per profile", 1, countingDao.batchSetArchivedCalls.get())

            // 3) Bounded parallel execution (>1 concurrent in flight, <=6 permit cap)
            assertTrue("Expected concurrent RPC execution (maxInFlight=${maxInFlight.get()})", maxInFlight.get() > 1)
            assertTrue("Concurrency must stay <= ${ChatsHubViewModel.BULK_RPC_CONCURRENCY} (got ${maxInFlight.get()})", maxInFlight.get() <= ChatsHubViewModel.BULK_RPC_CONCURRENCY)

            // 4) Wall-clock speedup vs serial baseline (serial 10*50ms=500ms; with rev-0 retry 20*50ms=1000ms)
            assertTrue("Expected multi-fold speedup vs 500ms/1000ms serial baseline, elapsed=${elapsedMs}ms", elapsedMs < 400L)

            // 5) Exact state & callback parity
            assertEquals(10, closedIds.size)
            assertFalse(vm.uiState.value.isSelectionMode)
            assertTrue(vm.uiState.value.selectedSessionKeys.isEmpty())
            assertFalse(vm.uiState.value.notice!!.isError)
            runBlocking {
                val allArchived = database.sessionSummaryDao().listForProfile("m-bulk", "default", includeArchived = true)
                assertEquals(10, allArchived.count { it.isArchived })
            }
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun bulkArchiveSelected_partialHostSyncFailure_preservesNoticeAndRetryAction() {
        runBlocking { seedAndConnect(4) }
        val countingDao = CountingSessionSummaryDao(database.sessionSummaryDao())

        rpcHandlerRef.set { ws, id, method, params ->
            if (method == GatewayMethods.SESSION_MUTATE) {
                val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                if (sid == "chat-2" || sid == "chat-4") {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":5000,"message":"internal_error"}}""",
                    )
                } else {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"archive","revision":1,"archived":true}}""",
                    )
                }
                true
            } else {
                false
            }
        }

        val vm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = countingDao,
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
        ).also { createdViewModels += it }

        val collector = collectorScope.launch { vm.uiState.collect {} }
        try {
            waitUntil { vm.uiState.value.sessions.size == 4 }
            val sessions = vm.uiState.value.sessions
            vm.enterSelectionMode(sessions.first())
            sessions.drop(1).forEach { vm.toggleSessionSelected(it) }
            waitUntil { vm.uiState.value.selectedSessionKeys.size == 4 }

            val closedIds = CopyOnWriteArrayList<String>()
            vm.bulkArchiveSelected(archive = true) { ids -> closedIds.addAll(ids) }
            waitUntil {
                !vm.uiState.value.isBulkOperating &&
                    vm.uiState.value.notice != null
            }

            assertEquals(setOf("chat-1", "chat-2", "chat-3", "chat-4"), closedIds.toSet())
            assertEquals(1, countingDao.batchSetArchivedCalls.get())
            assertEquals(0, countingDao.singleSetArchivedCalls.get())
            val notice = vm.uiState.value.notice
            assertNotNull(notice)
            assertTrue(notice!!.isError)
            assertEquals("Archived 4 chat(s); 2 host sync issue(s)", notice.message)
            assertEquals(HubRecoveryAction.RETRY, notice.recoveryAction)
            assertNotNull(notice.retryAction)
            assertFalse(vm.uiState.value.isSelectionMode)
            assertTrue(vm.uiState.value.selectedSessionKeys.isEmpty())
        } finally {
            collector.cancel()
        }
    }

    private class CountingSessionSummaryDao(
        private val delegate: SessionSummaryDao,
    ) : SessionSummaryDao by delegate {
        val singleSetArchivedCalls = AtomicInteger(0)
        val batchSetArchivedCalls = AtomicInteger(0)

        override suspend fun setArchived(
            machineId: String,
            profileName: String,
            sessionId: String,
            isArchived: Boolean,
            updatedAtEpochMs: Long,
        ) {
            singleSetArchivedCalls.incrementAndGet()
            delegate.setArchived(machineId, profileName, sessionId, isArchived, updatedAtEpochMs)
        }

        override suspend fun setArchivedForSessions(
            machineId: String,
            profileName: String,
            sessionIds: List<String>,
            isArchived: Boolean,
            updatedAtEpochMs: Long,
        ) {
            batchSetArchivedCalls.incrementAndGet()
            delegate.setArchivedForSessions(machineId, profileName, sessionIds, isArchived, updatedAtEpochMs)
        }
    }
}
