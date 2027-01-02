package app.pixelmark.hylo.ui.routines

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoutinesBulkRpcBenchmarkTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var server: MockWebServer
    private lateinit var rpcScheduler: ScheduledExecutorService
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, String, String, JsonObject) -> Boolean)?>(null)
    private val activeProfilesRef = AtomicReference<List<String>>(listOf("p1", "p2", "p3", "p4"))

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        rpcScheduler = Executors.newScheduledThreadPool(12)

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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-rt","profile_id":"p1","authority_epoch":1,"capabilities":["sessions-v1"]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> {
                        val profilesJson = activeProfilesRef.get().mapIndexed { idx, name ->
                            """{"name":"$name","display_name":"${name.uppercase()}","is_default":${idx == 0}}"""
                        }.joinToString(",")
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[$profilesJson]}}""",
                        )
                    }
                }
            }
        }

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_rt","ttl_seconds":30}""")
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
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        rpcScheduler.shutdownNow()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private suspend fun seedAndConnect(profileNames: List<String>) {
        activeProfilesRef.set(profileNames)
        val baseUrl = "http://127.0.0.1:${server.port}"
        database.machineDao().upsert(
            MachineEntity(
                machineId = "m-rt",
                displayName = "Routines Host",
                baseUrl = baseUrl,
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = profileNames.first(),
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        database.agentProfileDao().upsertAll(
            profileNames.mapIndexed { idx, name ->
                AgentProfileEntity(
                    machineId = "m-rt",
                    profileName = name,
                    displayName = name.uppercase(),
                    description = "Profile $name",
                    modelName = "gpt-5",
                    providerName = "openai",
                    seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
                    shapeId = AgentIdentityDefaults.DEFAULT_SHAPE_ID,
                    isActiveOnHost = idx == 0,
                    updatedAtEpochMs = 1_000L,
                )
            },
        )
        vault.saveNativeTokens(
            machineId = "m-rt",
            accessToken = "at_rt",
            refreshToken = "rt_rt",
            provider = "nous",
            userId = "tester",
        )
        sessionEngine.connect("m-rt", force = true)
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
    fun archiveAndUndo10UnreadEntries_parallelizesRpcsAndBatchesRoomWrites_benchmark() {
        val profiles = listOf("p1", "p2")
        runBlocking {
            seedAndConnect(profiles)
            val summaries = (1..10).map { idx ->
                val prof = if (idx <= 5) "p1" else "p2"
                SessionSummaryEntity(
                    machineId = "m-rt",
                    profileName = prof,
                    sessionId = "run-$idx",
                    title = "Run $idx",
                    preview = "",
                    lastReply = "",
                    model = "gpt-5",
                    isArchived = false,
                    updatedAtEpochMs = 1_000L,
                )
            }
            database.sessionSummaryDao().upsertAll(summaries)
        }

        // Track authoritative server revisions starting at 3 for each session and warm engine cache
        val serverRevisions = ConcurrentHashMap<String, Long>()
        (1..10).forEach { idx ->
            val prof = if (idx <= 5) "p1" else "p2"
            serverRevisions["run-$idx"] = 3L
            sessionEngine.updateCachedSessionRevision("m-rt", prof, "run-$idx", revision = 3L)
        }

        val mutateCount = AtomicInteger(0)
        val conflictCount = AtomicInteger(0)
        val inboxReadCount = AtomicInteger(0)
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val latencyMs = 50L

        rpcHandlerRef.set { ws, id, method, params ->
            when (method) {
                GatewayMethods.INBOX_LIST -> {
                    val prof = params["profile"]?.jsonPrimitive?.content.orEmpty()
                    val range = if (prof == "p1") 1..5 else 6..10
                    val itemsJson = range.joinToString(",") { idx ->
                        """{"session_id":"run-$idx","job_id":"job-$idx","job_name":"Job $idx","delivered_at":${100.0 + idx},"unread":true,"running":false}"""
                    }
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"items":[$itemsJson],"unread_count":5}}""")
                    true
                }
                GatewayMethods.SESSION_LIST -> {
                    val prof = params["profile"]?.jsonPrimitive?.content.orEmpty()
                    val range = if (prof == "p1") 1..5 else 6..10
                    val sessionsJson = range.joinToString(",") { idx ->
                        """{"session_id":"run-$idx","last_active_at":${100.0 + idx}}"""
                    }
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"sessions":[$sessionsJson],"scope":"stored"}}""")
                    true
                }
                GatewayMethods.SESSION_MUTATE -> {
                    val cur = inFlight.incrementAndGet()
                    maxInFlight.accumulateAndGet(cur, ::maxOf)
                    mutateCount.incrementAndGet()
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val expectedRev = params["expected_revision"]?.jsonPrimitive?.longOrNull ?: -1L
                    rpcScheduler.schedule(
                        {
                            inFlight.decrementAndGet()
                            val actualRev = serverRevisions[sid] ?: 0L
                            if (expectedRev != actualRev) {
                                conflictCount.incrementAndGet()
                                ws.send(
                                    """{"jsonrpc":"2.0","id":"$id","error":{"code":4009,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":$actualRev}}}""",
                                )
                            } else {
                                val nextRev = actualRev + 1L
                                serverRevisions[sid] = nextRev
                                ws.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"archive","revision":$nextRev,"archived":true}}""",
                                )
                            }
                        },
                        latencyMs,
                        TimeUnit.MILLISECONDS,
                    )
                    true
                }
                GatewayMethods.INBOX_READ -> {
                    val cur = inFlight.incrementAndGet()
                    maxInFlight.accumulateAndGet(cur, ::maxOf)
                    inboxReadCount.incrementAndGet()
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val readFlag = params["read"]?.jsonPrimitive?.content.orEmpty()
                    rpcScheduler.schedule(
                        {
                            inFlight.decrementAndGet()
                            ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","unread":${readFlag == "false"}}}""")
                        },
                        latencyMs,
                        TimeUnit.MILLISECONDS,
                    )
                    true
                }
                else -> false
            }
        }

        val countingDao = CountingSessionSummaryDao(database.sessionSummaryDao())
        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            sessionSummaryDao = countingDao,
        )
        val collector = engineScope.launch { vm.uiState.collect {} }
        try {
            waitUntil { vm.uiState.value.profiles.size == 2 }
            vm.selectTab(RoutinesHubTab.INBOX)
            waitUntil { vm.uiState.value.gatewayInboxEntries.size == 10 }
            val entries = vm.uiState.value.gatewayInboxEntries

            // --- Benchmark 1: 10-item bulk archive ---
            val archiveStart = System.nanoTime()
            vm.archiveGatewayInboxEntries(entries, archived = true)
            waitUntil {
                vm.uiState.value.gatewayInboxStatusMessage == "Archived 10 sessions" &&
                    vm.uiState.value.canUndoGatewayInboxAction
            }
            val archiveElapsedMs = (System.nanoTime() - archiveStart) / 1_000_000L

            assertEquals("Zero revision conflicts expected for cached sessions", 0, conflictCount.get())
            assertEquals(10, mutateCount.get())
            assertEquals(10, inboxReadCount.get())
            assertEquals(0, countingDao.singleSetArchivedCalls.get())
            assertEquals("Expected 2 batched Room updates (1 per profile)", 2, countingDao.batchSetArchivedCalls.get())
            assertTrue("Expected concurrent RPCs (maxInFlight=${maxInFlight.get()})", maxInFlight.get() > 1)
            assertTrue("Concurrency must stay <= ${RoutinesViewModel.BULK_RPC_CONCURRENCY}", maxInFlight.get() <= RoutinesViewModel.BULK_RPC_CONCURRENCY)
            // Serial baseline: 20 RPCs * 50ms = 1000ms (or 1500ms with rev-0 conflicts); 4 bounded waves ~= 200ms
            assertTrue("Bulk archive should be multi-fold faster than 1000ms serial baseline (elapsed=${archiveElapsedMs}ms)", archiveElapsedMs < 700L)
            assertEquals(0, vm.uiState.value.unreadInboxCount)
            runBlocking {
                assertEquals(5, database.sessionSummaryDao().listForProfile("m-rt", "p1", includeArchived = true).count { it.isArchived })
                assertEquals(5, database.sessionSummaryDao().listForProfile("m-rt", "p2", includeArchived = true).count { it.isArchived })
            }

            // --- Benchmark 2: 10-item undo ---
            mutateCount.set(0)
            inboxReadCount.set(0)
            maxInFlight.set(0)
            countingDao.batchSetArchivedCalls.set(0)

            val undoStart = System.nanoTime()
            vm.undoLastGatewayInboxAction()
            waitUntil {
                vm.uiState.value.gatewayInboxStatusMessage == "Undone" &&
                    !vm.uiState.value.canUndoGatewayInboxAction
            }
            val undoElapsedMs = (System.nanoTime() - undoStart) / 1_000_000L

            assertEquals("Undo must reuse cached post-archive revisions with 0 conflicts", 0, conflictCount.get())
            assertEquals(10, mutateCount.get())
            assertEquals(10, inboxReadCount.get())
            assertEquals(0, countingDao.singleSetArchivedCalls.get())
            assertEquals("Expected 2 batched Room updates on undo (1 per profile)", 2, countingDao.batchSetArchivedCalls.get())
            assertTrue("Expected concurrent RPCs on undo (maxInFlight=${maxInFlight.get()})", maxInFlight.get() > 1)
            assertTrue("Concurrency on undo must stay <= ${RoutinesViewModel.BULK_RPC_CONCURRENCY}", maxInFlight.get() <= RoutinesViewModel.BULK_RPC_CONCURRENCY)
            assertTrue("Bulk undo should be multi-fold faster than 1000ms serial baseline (elapsed=${undoElapsedMs}ms)", undoElapsedMs < 700L)
            assertEquals(10, vm.uiState.value.unreadInboxCount)
            runBlocking {
                assertEquals(0, database.sessionSummaryDao().listForProfile("m-rt", "p1", includeArchived = true).count { it.isArchived })
                assertEquals(0, database.sessionSummaryDao().listForProfile("m-rt", "p2", includeArchived = true).count { it.isArchived })
            }
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun syncGatewayInboxArchivedStates_4ProfilesAnd6Probes_runsConcurrently_benchmark() {
        val profiles = listOf("p1", "p2", "p3", "p4")
        runBlocking { seedAndConnect(profiles) }

        val pinnedOnly200Json = (1..200).joinToString(",") { idx ->
            """{"session_id":"pinned-$idx","pinned":true,"last_active_at":99999.0}"""
        }
        val listInFlight = AtomicInteger(0)
        val maxListInFlight = AtomicInteger(0)
        val infoInFlight = AtomicInteger(0)
        val maxInfoInFlight = AtomicInteger(0)
        val infoCount = AtomicInteger(0)
        val latencyMs = 50L

        rpcHandlerRef.set { ws, id, method, params ->
            when (method) {
                GatewayMethods.INBOX_LIST -> {
                    val prof = params["profile"]?.jsonPrimitive?.content.orEmpty()
                    val itemsJson = (1..2).joinToString(",") { idx ->
                        """{"session_id":"$prof-unk-$idx","job_id":"job-$prof-$idx","job_name":"Job $prof $idx","delivered_at":500.0,"unread":false,"running":false}"""
                    }
                    rpcScheduler.schedule(
                        { ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"items":[$itemsJson],"unread_count":0}}""") },
                        latencyMs,
                        TimeUnit.MILLISECONDS,
                    )
                    true
                }
                GatewayMethods.SESSION_LIST -> {
                    val cur = listInFlight.incrementAndGet()
                    maxListInFlight.accumulateAndGet(cur, ::maxOf)
                    rpcScheduler.schedule(
                        {
                            listInFlight.decrementAndGet()
                            ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"sessions":[$pinnedOnly200Json],"scope":"stored"}}""")
                        },
                        latencyMs,
                        TimeUnit.MILLISECONDS,
                    )
                    true
                }
                GatewayMethods.SESSION_INFO -> {
                    val cur = infoInFlight.incrementAndGet()
                    maxInfoInFlight.accumulateAndGet(cur, ::maxOf)
                    infoCount.incrementAndGet()
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    rpcScheduler.schedule(
                        {
                            infoInFlight.decrementAndGet()
                            ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","archived":${sid.endsWith("-1")}}}""")
                        },
                        latencyMs,
                        TimeUnit.MILLISECONDS,
                    )
                    true
                }
                else -> false
            }
        }

        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            sessionSummaryDao = database.sessionSummaryDao(),
        )
        val collector = engineScope.launch { vm.uiState.collect {} }
        try {
            waitUntil { vm.uiState.value.profiles.size == 4 }
            val startNanos = System.nanoTime()
            vm.selectTab(RoutinesHubTab.INBOX)
            waitUntil {
                vm.uiState.value.gatewayInboxEntries.count { it.isArchived != null } == 6
            }
            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

            // 4 profiles of session.list ran concurrently
            assertTrue("Expected concurrent session.list across 4 profiles (maxListInFlight=${maxListInFlight.get()})", maxListInFlight.get() > 1)
            // Tier 3 capped at 6 probes and remaining probes ran concurrently after canary
            assertEquals("Tier 3 must cap at 6 probes", 6, infoCount.get())
            assertTrue("Expected concurrent session.info probes (maxInfoInFlight=${maxInfoInFlight.get()})", maxInfoInFlight.get() > 1)
            assertTrue("Probe concurrency must stay <= ${RoutinesViewModel.BULK_RPC_CONCURRENCY}", maxInfoInFlight.get() <= RoutinesViewModel.BULK_RPC_CONCURRENCY)
            // Serial baseline: 1 inbox wave (50ms) + 4 serial session.list (200ms) + 6 serial session.info (300ms) = 550ms;
            // Parallel: 1 inbox wave (50ms) + 1 session.list wave (50ms) + 2 session.info waves (100ms) ~= 200ms
            assertTrue("4-profile sync + 6 probes should beat 550ms serial baseline (elapsed=${elapsedMs}ms)", elapsedMs < 450L)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun openGatewayInboxEntry_marksOlderUnreadRunsConcurrentlyAndUndoes() {
        runBlocking { seedAndConnect(listOf("p1")) }
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val readCalls = CopyOnWriteArrayList<String>()
        val latencyMs = 40L

        rpcHandlerRef.set { ws, id, method, params ->
            when (method) {
                GatewayMethods.INBOX_LIST -> {
                    val itemsJson = (1..7).joinToString(",") { idx ->
                        """{"session_id":"job-run-$idx","job_id":"job-nightly","job_name":"Nightly","delivered_at":${100.0 + idx},"unread":true,"running":false}"""
                    }
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"items":[$itemsJson],"unread_count":7}}""")
                    true
                }
                GatewayMethods.SESSION_LIST -> {
                    val sessionsJson = (1..7).joinToString(",") { idx ->
                        """{"session_id":"job-run-$idx","last_active_at":${100.0 + idx}}"""
                    }
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"sessions":[$sessionsJson],"scope":"stored"}}""")
                    true
                }
                GatewayMethods.INBOX_READ -> {
                    val cur = inFlight.incrementAndGet()
                    maxInFlight.accumulateAndGet(cur, ::maxOf)
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val readFlag = params["read"]?.jsonPrimitive?.content.orEmpty()
                    readCalls.add("$sid:$readFlag")
                    rpcScheduler.schedule(
                        {
                            inFlight.decrementAndGet()
                            ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","unread":${readFlag == "false"}}}""")
                        },
                        latencyMs,
                        TimeUnit.MILLISECONDS,
                    )
                    true
                }
                else -> false
            }
        }

        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            sessionSummaryDao = database.sessionSummaryDao(),
        )
        val collector = engineScope.launch { vm.uiState.collect {} }
        try {
            waitUntil { vm.uiState.value.profiles.size == 1 }
            vm.selectTab(RoutinesHubTab.INBOX)
            waitUntil { vm.uiState.value.gatewayInboxEntries.size == 7 }

            val newest = vm.uiState.value.gatewayInboxEntries.first { it.item.sessionId == "job-run-7" }
            vm.openGatewayInboxEntry(newest)
            waitUntil {
                vm.uiState.value.gatewayInboxStatusMessage == "Settled 6 older runs" &&
                    vm.uiState.value.canUndoGatewayInboxAction &&
                    vm.uiState.value.unreadInboxCount == 0
            }
            assertTrue("Expected concurrent INBOX_READ calls (maxInFlight=${maxInFlight.get()})", maxInFlight.get() > 1)
            assertTrue("Concurrency must stay <= ${RoutinesViewModel.BULK_RPC_CONCURRENCY}", maxInFlight.get() <= RoutinesViewModel.BULK_RPC_CONCURRENCY)
            assertEquals(7, readCalls.count { it.endsWith(":true") })

            maxInFlight.set(0)
            vm.undoLastGatewayInboxAction()
            waitUntil {
                vm.uiState.value.gatewayInboxStatusMessage == "Undone" &&
                    vm.uiState.value.unreadInboxCount == 7
            }
            assertTrue("Expected concurrent INBOX_READ calls on undo (maxInFlight=${maxInFlight.get()})", maxInFlight.get() > 1)
            assertEquals(7, readCalls.count { it.endsWith(":false") })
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
