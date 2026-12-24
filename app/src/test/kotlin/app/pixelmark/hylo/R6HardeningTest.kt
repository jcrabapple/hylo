package app.pixelmark.hylo

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveryItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.RoomEvent
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.agents.AgentsStudioTab
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import app.pixelmark.hylo.ui.routines.cronInboxItemKey
import app.pixelmark.hylo.ui.routines.cronJobItemKey
import app.pixelmark.hylo.ui.routines.cronTriggerItemKey
import app.pixelmark.hylo.ui.routines.eventTriggerDeliveryItemKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R6HardeningTest {

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private lateinit var testMainScope: CoroutineScope

    private val recordedRequests = CopyOnWriteArrayList<String>()
    private val wsListRequests = AtomicInteger(0)
    private val wsStateRequests = AtomicInteger(0)
    private val wsLogRequests = AtomicInteger(0)
    private val activeSockets = CopyOnWriteArrayList<WebSocket>()

    private val wsListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            activeSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-r6","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text) as? JsonObject ?: return
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            val result = when (method) {
                GatewayMethods.CLIENT_HELLO ->
                    """{"protocol_version":"hermes-gateway-v1","server_version":"0.9.0","capabilities":{"session_authority":true}}"""

                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST ->
                    """{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gpt-5","provider":"openai"},{"name":"coder","display_name":"Coder","is_default":false,"model":"gpt-5","provider":"openai"}]}"""

                GatewayMethods.GROUPS_LIST -> {
                    wsListRequests.incrementAndGet()
                    """{"rooms":[{"room_id":"room-1","name":"Alpha","members":[],"authority_gateway_id":"gw-r6","authority_epoch":1,"revision":1,"latest_seq":2}]}"""
                }

                GatewayMethods.GROUPS_STATE -> {
                    wsStateRequests.incrementAndGet()
                    """{"room":{"room_id":"room-1","name":"Alpha","latest_seq":2},"driver_status":{"running":false,"working":false,"blocked":false},"context":{"purpose":"","notes":"","routing":"everyone","lead_member_id":""}}"""
                }

                GatewayMethods.GROUPS_LOG -> {
                    wsLogRequests.incrementAndGet()
                    """{"events":[{"room_id":"room-1","seq":1,"event_id":"ev-1","kind":"message","actor":{"kind":"member","id":"default","profile":"default"},"payload":{},"created_at":1.0}],"cursor":1,"latest_seq":1,"has_more":false}"""
                }

                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$result}""")
        }
    }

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
        testMainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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
        setDispatcher { _, _, _ -> null }
        server.start()

        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-r6", "session-token-r6")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-r6",
                    displayName = "Hermes R6",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    lastConnectedAtEpochMs = 1_797_500_000_000L,
                    createdAtEpochMs = 1_797_490_000_000L,
                ),
            )
            database.agentProfileDao().upsertAll(
                listOf(
                    AgentProfileEntity(
                        machineId = "m-r6",
                        profileName = "default",
                        displayName = "Default",
                        description = "Default agent",
                        modelName = "gpt-5",
                        providerName = "openai",
                        seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB,
                        shapeId = AgentIdentityDefaults.DEFAULT_SHAPE_ID,
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1_797_500_000_000L,
                    ),
                    AgentProfileEntity(
                        machineId = "m-r6",
                        profileName = "coder",
                        displayName = "Coder",
                        description = "Coder agent",
                        modelName = "gpt-5",
                        providerName = "openai",
                        seedColorArgb = AgentIdentityDefaults.JADE_CANOPY_ARGB,
                        shapeId = "CLOVER_4",
                        isActiveOnHost = false,
                        updatedAtEpochMs = 1_797_500_000_000L,
                    ),
                ),
            )
        }
    }

    @After
    fun tearDown() {
        activeSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        testMainScope.cancel()
        engineScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private fun setDispatcher(handler: (method: String, path: String, body: String) -> MockResponse?) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val method = request.method.orEmpty()
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                recordedRequests += "$method $path"
                if (path == "/api/auth/ws-ticket") {
                    return jsonResponse("""{"ticket":"tk-r6","expires_in":30}""")
                }
                if (path.startsWith("/api/ws")) {
                    return MockResponse().withWebSocketUpgrade(wsListener)
                }
                return handler(method, path, body) ?: jsonResponse("""{"ok":true}""")
            }
        }
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun waitUntil(timeoutMs: Long = 6_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    private fun collectUiState(stateFlow: StateFlow<*>) {
        testMainScope.launch { stateFlow.collect {} }
    }

    private fun idle(millis: Long) {
        val deadline = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    // ── APP-02: epoch-gated Routines loaders ─────────────────────────────────────────────────────

    @Test
    fun app02_routinesStaleCronResponseDroppedAfterProfileSwitch() {
        val firstPostStarted = CountDownLatch(1)
        val releaseFirstPost = CountDownLatch(1)
        val postCalls = AtomicInteger(0)
        setDispatcher { method, path, _ ->
            when {
                method == "POST" && path.startsWith("/api/cron/jobs") -> {
                    postCalls.incrementAndGet()
                    firstPostStarted.countDown()
                    releaseFirstPost.await(6, TimeUnit.SECONDS)
                    jsonResponse(
                        """{"id":"stale-job","name":"Stale Routine","prompt":"old","schedule_display":"0 1 * * *","enabled":true,"state":"scheduled","deliver":"local","profile_name":"default"}""",
                    )
                }

                method == "GET" && path.startsWith("/api/cron/jobs") -> jsonResponse("""[]""")
                path.startsWith("/api/cron/delivery-targets") -> jsonResponse("""{"targets":[]}""")
                path.startsWith("/api/triggers") -> jsonResponse("""{"triggers":[]}""")
                else -> null
            }
        }

        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        collectUiState(vm.uiState)
        waitUntil { vm.uiState.value.machine?.machineId == "m-r6" }

        vm.createCronRoutine(
            name = "Stale Routine",
            schedule = "0 1 * * *",
            prompt = "old",
            deliver = "local",
        )
        waitUntil { postCalls.get() >= 1 }

        runBlocking {
            val current = database.machineDao().getPrimaryMachine()!!
            database.machineDao().upsertAsPrimary(current.copy(activeProfileName = "coder"))
        }
        waitUntil {
            vm.uiState.value.activeProfileName == "coder" && !vm.uiState.value.isBusy
        }

        releaseFirstPost.countDown()
        idle(500L)

        val banner = vm.uiState.value.bannerMessage.orEmpty()
        assertFalse(
            "stale pre-switch createCronRoutine response must not write a banner after profile switch: $banner",
            banner.contains("Stale Routine"),
        )
        assertFalse(vm.uiState.value.isBusy)
    }

    // ── APP-02: epoch-gated Agents mutations ─────────────────────────────────────────────────────

    @Test
    fun app02_agentsStaleAssignModelResponseDroppedAfterProfileSwitch() {
        val firstSetStarted = CountDownLatch(1)
        val releaseFirstSet = CountDownLatch(1)
        val setCalls = AtomicInteger(0)
        setDispatcher { method, path, _ ->
            when {
                method == "POST" && path.startsWith("/api/model/set") -> {
                    val call = setCalls.incrementAndGet()
                    if (call == 1) {
                        firstSetStarted.countDown()
                        releaseFirstSet.await(6, TimeUnit.SECONDS)
                    }
                    jsonResponse("""{"ok":true,"scope":"main","provider":"openai","model":"gpt-5"}""")
                }

                method == "GET" && path == "/api/profiles" -> jsonResponse(
                    """{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gpt-5","provider":"openai"},{"name":"coder","display_name":"Coder","is_default":false,"model":"gpt-5","provider":"openai"}]}""",
                )

                else -> null
            }
        }

        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        collectUiState(vm.uiState)
        waitUntil { vm.uiState.value.activeProfile?.profileName == "default" }

        vm.assignModel(scope = "main", provider = "openai", model = "gpt-5")
        waitUntil { setCalls.get() >= 1 }

        runBlocking {
            val current = database.machineDao().getPrimaryMachine()!!
            database.machineDao().upsertAsPrimary(current.copy(activeProfileName = "coder"))
        }
        waitUntil { vm.uiState.value.activeProfileName == "coder" }
        waitUntil { !vm.uiState.value.isSavingModels }

        releaseFirstSet.countDown()
        idle(500L)

        val notice = vm.uiState.value.statusNotice.orEmpty()
        assertFalse(
            "stale assignModel response must not write a success notice after profile switch: $notice",
            notice.contains("Profile default model set to"),
        )
        assertFalse(vm.uiState.value.isSavingModels)
    }

    // ── APP-04: stable LazyColumn keys ───────────────────────────────────────────────────────────

    @Test
    fun app04_inboxDuplicateSessionIdAndMultiProfileKeysAreUnique() {
        val inboxA = InboxItem(sessionId = "sess-1", jobId = "job-a", deliveredAt = 1.0)
        val inboxB = InboxItem(sessionId = "sess-1", jobId = "job-b", deliveredAt = 2.0)
        assertEquals("inbox_job-a_sess-1_1.0#0", cronInboxItemKey(inboxA, 0))
        assertNotEquals(cronInboxItemKey(inboxA, 0), cronInboxItemKey(inboxB, 1))
        assertNotEquals(cronInboxItemKey(inboxA, 0), cronInboxItemKey(inboxA, 1))

        val triggerDefault = EventTriggerItem(id = "trig-1", name = "Triage", profile = "default")
        val triggerCoder = EventTriggerItem(id = "trig-1", name = "Triage", profile = "coder")
        assertEquals("trigger_default_trig-1#0", cronTriggerItemKey(triggerDefault, 0))
        assertNotEquals(
            cronTriggerItemKey(triggerDefault, 0),
            cronTriggerItemKey(triggerCoder, 1),
        )
        val blankIdA = EventTriggerItem(id = "", name = "Same Name", profile = "default")
        assertNotEquals(cronTriggerItemKey(blankIdA, 0), cronTriggerItemKey(blankIdA, 1))

        val cronDefault = CronJobItem(id = "job-1", name = "Digest", profile = "default")
        val cronCoder = CronJobItem(id = "job-1", name = "Digest", profile = "coder")
        assertEquals("cron_default_job-1#0", cronJobItemKey(cronDefault, 0))
        assertNotEquals(cronJobItemKey(cronDefault, 0), cronJobItemKey(cronCoder, 1))
        val blankCron = CronJobItem(id = "", name = "Same Cron", profile = "default")
        assertNotEquals(cronJobItemKey(blankCron, 0), cronJobItemKey(blankCron, 1))

        val delivery = EventTriggerDeliveryItem(id = "", receivedAt = "2026-12-18T00:00:00Z", summary = "evt")
        assertNotEquals(
            eventTriggerDeliveryItemKey(triggerDefault, delivery, 0),
            eventTriggerDeliveryItemKey(triggerCoder, delivery, 1),
        )
        assertNotEquals(
            eventTriggerDeliveryItemKey(triggerDefault, delivery, 0),
            eventTriggerDeliveryItemKey(triggerDefault, delivery, 1),
        )
    }

    // ── APP-06: Kanban comment draft clears only on REST success ────────────────────────────────

    @Test
    fun app06_kanbanCommentOnSuccessInvokedOnlyAfterRestSuccess() {
        val commentAttempts = AtomicInteger(0)
        setDispatcher { method, path, _ ->
            when {
                method == "POST" && path.startsWith("/api/plugins/kanban/tasks/task-1/comments") -> {
                    val attempt = commentAttempts.incrementAndGet()
                    if (attempt == 1) {
                        MockResponse().setResponseCode(500).setBody("""{"detail":"boom"}""")
                    } else {
                        jsonResponse("""{"ok":true}""")
                    }
                }

                method == "GET" && path.startsWith("/api/plugins/kanban/boards") -> jsonResponse(
                    """{"boards":[{"slug":"default","name":"Main Board","is_current":true,"total":1}],"current":"default"}""",
                )

                method == "GET" && path.startsWith("/api/plugins/kanban/workflow") -> jsonResponse(
                    """{"columns":[{"key":"ready","label":"Ready","drag_target":true}],"manual":{},"archived":"archived"}""",
                )

                method == "GET" && path.startsWith("/api/plugins/kanban/board") -> jsonResponse(
                    """{"columns":[{"name":"ready","tasks":[]}],"tenants":["default"],"assignees":[],"latest_event_id":1,"now":1}""",
                )

                method == "GET" && path.startsWith("/api/plugins/kanban/tasks/task-1") -> jsonResponse(
                    """{"task":{"id":"task-1","title":"Task","body":"","status":"ready","assignee":"default","priority":1},"comments":[],"events":[],"runs":[]}""",
                )

                path.startsWith("/api/cron/jobs") -> jsonResponse("""[]""")
                path.startsWith("/api/cron/delivery-targets") -> jsonResponse("""{"targets":[]}""")
                path.startsWith("/api/triggers") -> jsonResponse("""{"triggers":[]}""")
                else -> null
            }
        }

        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        collectUiState(vm.uiState)
        waitUntil { vm.uiState.value.machine?.machineId == "m-r6" }

        val successCount = AtomicInteger(0)
        vm.addKanbanComment("task-1", "Looks solid") { successCount.incrementAndGet() }
        waitUntil { !vm.uiState.value.isBusy && commentAttempts.get() == 1 }
        idle(200L)
        assertEquals(0, successCount.get())
        val notice = vm.uiState.value.notice
        assertNotNull(notice)
        assertTrue("Expected error notice, got: $notice", notice!!.isError)
        assertTrue(
            "Expected HTTP 500 in technicalDetails, got: ${notice.technicalDetails}",
            notice.technicalDetails?.contains("500") == true,
        )

        vm.addKanbanComment("task-1", "Looks solid") { successCount.incrementAndGet() }
        waitUntil { successCount.get() == 1 }
        assertEquals(1, successCount.get())
        assertEquals(2, commentAttempts.get())
    }

    // ── MED-15: Group Rooms reconnect refresh, off-tab guard & memory cap ───────────────────────

    @Test
    fun med15_mergeRoomEventsCapsAtMax() {
        val existing = (1..350).map { seq ->
            RoomEvent(roomId = "room-1", seq = seq.toLong(), eventId = "ev-$seq", kind = "message")
        }
        val merged = AgentsStudioViewModel.mergeRoomEvents(emptyList(), existing)
        assertEquals(AgentsStudioViewModel.MAX_ACTIVE_ROOM_EVENTS, merged.size)
        assertEquals(350L, merged.last().seq)
        assertEquals(350L - AgentsStudioViewModel.MAX_ACTIVE_ROOM_EVENTS + 1L, merged.first().seq)

        val mergedExistingOnly = AgentsStudioViewModel.mergeRoomEvents(existing, emptyList())
        assertEquals(AgentsStudioViewModel.MAX_ACTIVE_ROOM_EVENTS, mergedExistingOnly.size)
    }

    @Test
    fun med15_groupRoomsReconnectRefreshesActiveRoomAndSkipsSyncOffTab() {
        setDispatcher { _, _, _ -> null }
        sessionEngine.connect("m-r6", force = true)
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        collectUiState(vm.uiState)
        waitUntil { vm.uiState.value.activeProfile?.profileName == "default" }

        vm.selectTab(AgentsStudioTab.ROOMS)
        waitUntil { vm.uiState.value.rooms.any { it.roomId == "room-1" } }

        vm.openRoom("room-1")
        waitUntil {
            vm.uiState.value.activeRoom?.roomId == "room-1" &&
                vm.uiState.value.activeRoomEvents.isNotEmpty()
        }
        val stateBeforeReconnect = wsStateRequests.get()
        val logBeforeReconnect = wsLogRequests.get()

        // Reconnect: the connectionState collector refreshes rooms and the active room incrementally.
        sessionEngine.disconnect()
        idle(200L)
        sessionEngine.connect("m-r6", force = true)
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }
        waitUntil {
            wsStateRequests.get() > stateBeforeReconnect &&
                wsLogRequests.get() > logBeforeReconnect
        }

        // Off-tab: groups.changed must not trigger rooms or active-room syncs.
        vm.selectTab(AgentsStudioTab.AGENTS)
        waitUntil { vm.uiState.value.selectedTab == AgentsStudioTab.AGENTS }
        idle(250L)
        val listBeforePush = wsListRequests.get()
        val logBeforePush = wsLogRequests.get()
        activeSockets.lastOrNull()?.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"groups.changed","payload":{"room_ids":["room-1"]}}}""",
        )
        idle(500L)
        assertEquals(listBeforePush, wsListRequests.get())
        assertEquals(logBeforePush, wsLogRequests.get())

        // Back on ROOMS: groups.changed resumes syncing.
        vm.selectTab(AgentsStudioTab.ROOMS)
        waitUntil { vm.uiState.value.selectedTab == AgentsStudioTab.ROOMS }
        idle(250L)
        val logBeforeOnTabPush = wsLogRequests.get()
        activeSockets.lastOrNull()?.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"groups.changed","payload":{"room_ids":["room-1"]}}}""",
        )
        waitUntil { wsLogRequests.get() > logBeforeOnTabPush }
    }
}
