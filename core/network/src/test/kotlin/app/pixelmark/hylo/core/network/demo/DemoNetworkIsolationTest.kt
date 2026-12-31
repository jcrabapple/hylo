package app.pixelmark.hylo.core.network.demo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.NousPortalClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.checkHermesUpdate
import app.pixelmark.hylo.core.network.createKanbanTask
import app.pixelmark.hylo.core.network.di.NetworkModule
import app.pixelmark.hylo.core.network.getBackgroundActionStatus
import app.pixelmark.hylo.core.network.getConfigSchema
import app.pixelmark.hylo.core.network.getGitStatus
import app.pixelmark.hylo.core.network.getHostLogs
import app.pixelmark.hylo.core.network.getKanbanBoard
import app.pixelmark.hylo.core.network.getProfileSoul
import app.pixelmark.hylo.core.network.getRawConfigYaml
import app.pixelmark.hylo.core.network.getUsageAnalytics
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiException
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseEvent
import app.pixelmark.hylo.core.network.inbox.InboxMutationRequest
import app.pixelmark.hylo.core.network.inbox.InboxServerConfig
import app.pixelmark.hylo.core.network.listCronBlueprints
import app.pixelmark.hylo.core.network.listCronJobs
import app.pixelmark.hylo.core.network.listEnvVars
import app.pixelmark.hylo.core.network.listFsDirectory
import app.pixelmark.hylo.core.network.listKanbanBoards
import app.pixelmark.hylo.core.network.pushGitBranch
import app.pixelmark.hylo.core.network.readFsTextFile
import app.pixelmark.hylo.core.network.runHostDoctor
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.network.triggerCronJob
import app.pixelmark.hylo.core.network.updateProfileSoul
import app.pixelmark.hylo.core.network.uploadChatFile
import app.pixelmark.hylo.core.protocol.AttachedImageResult
import app.pixelmark.hylo.core.protocol.CanonicalListParams
import app.pixelmark.hylo.core.protocol.CanonicalListResult
import app.pixelmark.hylo.core.protocol.CanonicalSubmitParams
import app.pixelmark.hylo.core.protocol.FileAttachParams
import app.pixelmark.hylo.core.protocol.FileAttachResult
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GroupsCreateResult
import app.pixelmark.hylo.core.protocol.GroupsDisbandParams
import app.pixelmark.hylo.core.protocol.GroupsMembersUpdateParams
import app.pixelmark.hylo.core.protocol.ImageAttachBytesParams
import app.pixelmark.hylo.core.protocol.ImageDetachParams
import app.pixelmark.hylo.core.protocol.ImageDetachResult
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.KanbanCreateTaskRequest
import app.pixelmark.hylo.core.protocol.ProfileDescriptor
import app.pixelmark.hylo.core.protocol.ProfilesListResult
import app.pixelmark.hylo.core.protocol.PromptSideAgentParams
import app.pixelmark.hylo.core.protocol.PromptSideAgentResult
import app.pixelmark.hylo.core.protocol.PromptSubmitResult
import app.pixelmark.hylo.core.protocol.ReloadMcpParams
import app.pixelmark.hylo.core.protocol.ReloadMcpResult
import app.pixelmark.hylo.core.protocol.RoomMemberInput
import app.pixelmark.hylo.core.protocol.SessionInterruptParams
import app.pixelmark.hylo.core.protocol.StoredTranscriptParams
import app.pixelmark.hylo.core.protocol.StoredTranscriptResult
import app.pixelmark.hylo.core.security.DnsResolver
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class DemoNetworkIsolationTest {

    private lateinit var db: HyloDatabase
    private lateinit var mockWebServer: MockWebServer
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var demoModeState: DemoModeState
    private lateinit var demoGatewayBackend: DemoGatewayBackend
    private lateinit var demoInboxBackend: DemoInboxBackend
    private lateinit var dnsCallCount: AtomicInteger
    private lateinit var terminalNetworkHitCount: AtomicInteger
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        mockWebServer = MockWebServer()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        mockWebServer.start(InetAddress.getByName("127.0.0.1"), 0)

        credentialVault = InMemoryCredentialVault()
        demoModeState = DemoModeState(initialActive = true)
        demoGatewayBackend = DemoGatewayBackend(streamChunkDelayMs = 0L)
        demoInboxBackend = DemoInboxBackend()
        dnsCallCount = AtomicInteger(0)
        terminalNetworkHitCount = AtomicInteger(0)

        val countingFailingDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                dnsCallCount.incrementAndGet()
                throw UnknownHostException("Delegate DNS must never be called in demo mode ($hostname)")
            }
        }

        validator = EndpointSecurityValidator.withNetworkBlockGuard(
            isNetworkBlocked = { demoModeState.isActive },
            dnsResolver = DnsResolver { host ->
                dnsCallCount.incrementAndGet()
                throw UnknownHostException("Validator DNS must never be called in demo mode ($host)")
            },
        )

        val base = NetworkModule.provideOkHttpClient(
            endpointSecurityValidator = validator,
            demoModeState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            demoInboxBackend = demoInboxBackend,
        )
        okHttpClient = base.newBuilder()
            .dns(DemoBlockingDns(demoModeState = demoModeState, delegate = countingFailingDns))
            .addNetworkInterceptor(
                Interceptor { chain ->
                    terminalNetworkHitCount.incrementAndGet()
                    chain.proceed(chain.request())
                },
            )
            .build()

        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val nousClient = NousPortalClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            cloudPassMinter = { nousClient.mintCloudAgentPassForRefresh(it) },
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { mockWebServer.shutdown() }
        db.close()
    }

    @Test
    fun t1_zeroRealNetworkAndZeroDnsLeakWhenDemoModeActive() = runBlocking {
        val mockBaseUrl = "http://127.0.0.1:${mockWebServer.port}"
        val nousClient = NousPortalClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )

        // 1. Direct OkHttp request to MockWebServer must fail closed via DemoModeOkHttpInterceptor
        try {
            okHttpClient.newCall(
                Request.Builder().url("https://real-gateway.example.com/api/status").build(),
            ).execute()
            fail("Expected DemoOfflineBlockedException for non-demo HTTPS host")
        } catch (expected: DemoOfflineBlockedException) {
            assertTrue(expected.message.orEmpty().contains("offline demo mode"))
        }

        // 2. HermesGatewayRestClient.probeHost against MockWebServer must fail closed before DNS/HTTP
        try {
            restClient.probeHost(baseUrl = mockBaseUrl, allowPrivateCleartext = true)
            fail("Expected GatewayNetworkException for real host during demo mode")
        } catch (expected: GatewayNetworkException) {
            assertNotNull(expected.error)
        }

        // 3. NousPortalClient.requestDeviceCode must fail closed
        try {
            nousClient.requestDeviceCode()
            fail("Expected Nous Portal request to fail closed in demo mode")
        } catch (expected: GatewayNetworkException) {
            assertTrue(
                expected.error is GatewayNetworkError.EndpointRejected ||
                    expected.cause is DemoOfflineBlockedException ||
                    expected.error is GatewayNetworkError.Unreachable,
            )
        }

        // 4. HermesInboxApiClient against MockWebServer must fail closed
        val inboxClient = HermesInboxApiClient(
            config = InboxServerConfig(
                baseUrl = mockBaseUrl,
                bearerToken = "hi_test_token",
                allowInsecureLanHttp = true,
            ),
            baseOkHttpClient = okHttpClient,
        )
        try {
            inboxClient.getSummary()
            fail("Expected Inbox API request to fail closed in demo mode")
        } catch (_: HermesInboxApiException) {
            // Expected fail-closed behavior
        }

        // 5. HermesInboxSseClient against MockWebServer must emit Error + Disconnected with 0 requests
        val sseClient = HermesInboxSseClient(
            config = InboxServerConfig(
                baseUrl = mockBaseUrl,
                bearerToken = "hi_test_token",
                allowInsecureLanHttp = true,
            ),
            baseOkHttpClient = okHttpClient,
        )
        val sseEvents = mutableListOf<HermesInboxSseEvent>()
        sseClient.observeEvents().take(2).collect { sseEvents += it }
        assertTrue(sseEvents.any { it is HermesInboxSseEvent.Error })

        // 6. DemoAwareWebSocketFactory for non-demo host must fail closed without dialing
        val wsFactory = DemoAwareWebSocketFactory(
            realFactory = okHttpClient,
            demoState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            scope = scope,
        )
        val wsFailureFuture = CompletableFuture<Throwable>()
        wsFactory.newWebSocket(
            Request.Builder().url("https://real-gateway.example.com/api/ws").build(),
            object : WebSocketListener() {
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    wsFailureFuture.complete(t)
                }
            },
        )
        val wsFailure = wsFailureFuture.get()
        assertTrue(wsFailure is DemoOfflineBlockedException)

        // 7. EndpointSecurityValidator.resolveForConnect must fail closed before DNS
        try {
            validator.resolveForConnect("real-gateway.example.com", isCleartext = true, allowPrivateCleartext = true)
            fail("Expected UnknownHostException when network is blocked")
        } catch (_: UnknownHostException) {
            // Expected
        } catch (_: EndpointSecurityException) {
            // Expected
        }

        assertEquals("MockWebServer must receive 0 requests", 0, mockWebServer.requestCount)
        assertEquals("Delegate DNS must receive 0 lookups", 0, dnsCallCount.get())
        assertEquals("Terminal network interceptor must observe 0 sockets", 0, terminalNetworkHitCount.get())

        // 8. Layer-2 DNS inheritance in HermesInboxApiClient & HermesInboxSseClient (without Layer-1 interceptor)
        val dnsOnlyClient = OkHttpClient.Builder()
            .dns(
                DemoBlockingDns(
                    demoModeState = demoModeState,
                    delegate = object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            dnsCallCount.incrementAndGet()
                            throw UnknownHostException("Delegate DNS must never be called ($hostname)")
                        }
                    },
                ),
            )
            .build()
        val inheritedApiClient = HermesInboxApiClient(
            config = InboxServerConfig(
                baseUrl = "https://real-gateway.example.com",
                bearerToken = "hi_test_token",
            ),
            baseOkHttpClient = dnsOnlyClient,
        )
        try {
            inheritedApiClient.getSummary()
            fail("Expected DemoBlockingDns to block real host via inherited baseOkHttpClient.dns")
        } catch (expected: HermesInboxApiException.NetworkError) {
            assertTrue(expected.message.orEmpty().contains("offline demo mode"))
        }
        val inheritedSseClient = HermesInboxSseClient(
            config = InboxServerConfig(
                baseUrl = "https://real-gateway.example.com",
                bearerToken = "hi_test_token",
            ),
            baseOkHttpClient = dnsOnlyClient,
        )
        val inheritedSseEvents = mutableListOf<HermesInboxSseEvent>()
        inheritedSseClient.observeEvents().take(2).collect { inheritedSseEvents += it }
        assertTrue(
            inheritedSseEvents.any {
                it is HermesInboxSseEvent.Error && it.message.contains("offline demo mode")
            },
        )
        assertEquals("Inherited DemoBlockingDns must prevent delegate DNS lookup", 0, dnsCallCount.get())
    }

    @Test
    fun t2_demoGatewayHttpAndGenUiRoundTripSucceedsInMemory() = runBlocking {
        val machine = DemoGatewaySeedData.buildDemoMachine()

        val status = restClient.probeStatus(machine.baseUrl, machine.allowPrivateCleartext)
        assertTrue(status.gatewayRunning)
        assertEquals(DemoModeConstants.DEMO_MACHINE_ID, status.installId)

        val ticket = restClient.mintWsTicket(machine.machineId, machine.baseUrl, machine.allowPrivateCleartext)
        assertTrue(ticket.ticket.isNotBlank())

        val profiles = restClient.listProfiles(machine.machineId, machine.baseUrl, machine.allowPrivateCleartext)
        assertEquals(4, profiles.profiles.size)

        val soul = restClient.getProfileSoul(machine, "default")
        assertTrue(soul.exists)
        assertTrue(soul.content.contains("Mara"))
        restClient.updateProfileSoul(machine, "default", "# Mara\nUpdated in demo memory.")
        assertTrue(restClient.getProfileSoul(machine, "default").content.contains("Updated in demo memory."))

        val board = restClient.getGenUiBoard(machine, DemoModeConstants.DEMO_GENUI_BOARD_ID)
        assertEquals(4, board.blocks.size)
        val ack = restClient.putGenUiBoardState(
            machine = machine,
            blockId = DemoModeConstants.DEMO_GENUI_BOARD_ID,
            state = buildJsonObject { put("checklist_0", "updated") },
        )
        assertTrue(ack.ok)

        val crons = restClient.listCronJobs(machine, profile = "all")
        assertEquals(3, crons.size)
        val triggered = restClient.triggerCronJob(machine, crons.first().id, crons.first().effectiveProfile)
        assertEquals(DemoActionCopy.ROUTINE_COMPLETED, triggered.message)
        assertEquals(3, restClient.listCronBlueprints(machine, profile = null).blueprints.size)

        val uploadRes = restClient.uploadChatFile(
            machine = machine,
            fileName = "release-notes.md",
            bytes = "# Release notes".toByteArray(),
            mimeType = "text/markdown",
            profile = "default",
        )
        assertTrue(uploadRes.ok)
        assertTrue(uploadRes.path.endsWith("/release-notes.md"))

        val boards = restClient.listKanbanBoards(machine, profile = null)
        assertEquals(DemoModeConstants.DEMO_KANBAN_BOARD_SLUG, boards.current)
        val snapshot = restClient.getKanbanBoard(machine, board = DemoModeConstants.DEMO_KANBAN_BOARD_SLUG, profile = null)
        assertEquals(6, snapshot.columns.sumOf { it.tasks.size })
        val createdTask = restClient.createKanbanTask(
            machine = machine,
            board = DemoModeConstants.DEMO_KANBAN_BOARD_SLUG,
            profile = null,
            request = KanbanCreateTaskRequest(title = "Verify demo task creation", assignee = "default"),
        )
        assertEquals("Verify demo task creation", createdTask.task!!.title)

        val fsEntries = restClient.listFsDirectory(machine, DemoModeConstants.DEMO_WORKSPACE_ROOT, profile = null)
        assertTrue(fsEntries.entries.any { it.name == "README.md" })
        val readme = restClient.readFsTextFile(machine, "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/README.md", profile = null)
        assertTrue(readme.text.contains("Release Desk"))

        val gitStatus = restClient.getGitStatus(machine, DemoModeConstants.DEMO_WORKSPACE_ROOT)!!
        assertEquals("main", gitStatus.branch)
        val pushMsg = restClient.pushGitBranch(machine, DemoModeConstants.DEMO_WORKSPACE_ROOT)
        assertEquals(DemoActionCopy.GIT_PUSH_SIMULATED, pushMsg.message)

        val schema = restClient.getConfigSchema(machine, profile = null)
        assertTrue(schema.fields.containsKey("stream.flush_interval_ms"))
        val rawYaml = restClient.getRawConfigYaml(machine, profile = null)
        assertTrue(rawYaml.yaml.contains("flush_interval_ms: 16"))

        val envVars = restClient.listEnvVars(machine, profile = null)
        assertTrue(envVars.containsKey("DEMO_GATEWAY_MODE"))
        assertTrue(envVars.containsKey("DEMO_MODEL_PROVIDER"))

        val analytics = restClient.getUsageAnalytics(machine, days = 7, profile = null)
        assertEquals(7, analytics.daily.size)
        val logs = restClient.getHostLogs(machine, profile = null)
        assertTrue(logs.lines.size >= 15)

        val updateCheck = restClient.checkHermesUpdate(machine, profile = null)
        assertFalse(updateCheck.updateAvailable)
        val doctorStart = restClient.runHostDoctor(machine, profile = null)
        assertTrue(doctorStart.ok)
        val doctorStatus = restClient.getBackgroundActionStatus(machine, doctorStart.name)
        assertFalse(doctorStatus.running)
        assertEquals(0, doctorStatus.exitCode)

        assertEquals(0, dnsCallCount.get())
        assertEquals(0, terminalNetworkHitCount.get())
    }

    @Test
    fun t3_simulatedWebSocketHandshakeAndStreamingReplyAndInterrupt() = runBlocking {
        val machine = DemoGatewaySeedData.buildDemoMachine()
        db.machineDao().upsertAsPrimary(machine)

        val wsFactory = DemoAwareWebSocketFactory(
            realFactory = okHttpClient,
            demoState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            scope = scope,
        )
        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = scope,
            webSocketFactory = wsFactory,
        )

        try {
            engine.connect(DemoModeConstants.DEMO_MACHINE_ID, force = true)
            withTimeout(5_000L) {
                engine.connectionState.first { it is ConnectionStatus.Connected }
            }

            val profilesRes = engine.sendRpc<Unit, ProfilesListResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.PROFILES_LIST,
                params = Unit,
            )
            assertEquals(4, profilesRes.profiles.size)

            val sessionsRes = engine.sendRpc<CanonicalListParams, CanonicalListResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.SESSION_LIST,
                params = CanonicalListParams(scope = "stored"),
            )
            assertEquals(5, sessionsRes.sessions.size)

            val archivedInfo = engine.sendRpc<app.pixelmark.hylo.core.protocol.SessionInfoParams, app.pixelmark.hylo.core.protocol.SessionInfoResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.SESSION_INFO,
                params = app.pixelmark.hylo.core.protocol.SessionInfoParams(
                    sessionId = DemoModeConstants.SESSION_ARCHIVE_ID,
                ),
            )
            assertEquals(true, archivedInfo.archived)

            val transcript = engine.sendRpc<StoredTranscriptParams, StoredTranscriptResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.SESSION_TRANSCRIPT,
                params = StoredTranscriptParams(sessionId = DemoModeConstants.SESSION_BRIEF_ID),
            )
            assertTrue(
                transcript.rows.any {
                    it.text.orEmpty().contains("::blocks{id=\"${DemoModeConstants.DEMO_GENUI_BOARD_ID}\"}")
                },
            )
            assertTrue(transcript.rows.any { it.rowKind == "tool" })
            assertTrue(transcript.rows.any { !it.reasoning.isNullOrBlank() })

            // Collect streaming events while submitting a prompt
            val collectedEvents = mutableListOf<GatewayEvent>()
            val collectorJob = launch {
                engine.events.collect { env ->
                    if (env.sessionId == DemoModeConstants.SESSION_BRIEF_ID) {
                        collectedEvents += env.event
                    }
                }
            }
            // Allow collector coroutine to subscribe
            kotlinx.coroutines.delay(50L)

            val submitRes = engine.sendRpc<CanonicalSubmitParams, PromptSubmitResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.PROMPT_SUBMIT,
                params = CanonicalSubmitParams(
                    sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                    text = "Show the launch board",
                    submissionId = "demo-test-sub-1",
                ),
            )
            assertEquals("admitted", submitRes.status)

            withTimeout(5_000L) {
                while (!collectedEvents.any { it is GatewayEvent.MessageComplete }) {
                    kotlinx.coroutines.delay(20L)
                }
            }
            collectorJob.cancel()

            assertTrue(collectedEvents.any { it is GatewayEvent.MessageStart })
            assertTrue(collectedEvents.any { it is GatewayEvent.ThinkingDelta })
            val toolStart = collectedEvents.filterIsInstance<GatewayEvent.ToolStart>().single()
            assertEquals(DemoGatewaySeedData.STREAM_TOOL_LABEL, toolStart.payload.labels?.firstOrNull()?.name)
            val toolComplete = collectedEvents.filterIsInstance<GatewayEvent.ToolComplete>().single()
            assertEquals(DemoGatewaySeedData.STREAM_TOOL_LABEL, toolComplete.payload.labels?.firstOrNull()?.name)
            assertTrue(collectedEvents.count { it is GatewayEvent.MessageDelta } >= 3)
            val completeEvent = collectedEvents.filterIsInstance<GatewayEvent.MessageComplete>().last()
            assertTrue(completeEvent.payload.text.contains("Offline demo reply."))
            assertTrue(completeEvent.payload.text.contains("25% canary"))

            val updatedTranscript = engine.sendRpc<StoredTranscriptParams, StoredTranscriptResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.SESSION_TRANSCRIPT,
                params = StoredTranscriptParams(sessionId = DemoModeConstants.SESSION_BRIEF_ID),
            )
            assertTrue(updatedTranscript.rows.any { it.role == "user" && it.text == "Show the launch board" })
            assertTrue(
                updatedTranscript.rows.any {
                    it.rowKind == "tool" &&
                        it.name == DemoGatewaySeedData.STREAM_TOOL_NAME &&
                        it.labels?.firstOrNull()?.name == DemoGatewaySeedData.STREAM_TOOL_LABEL
                },
            )
            assertTrue(updatedTranscript.rows.any { it.role == "assistant" && it.text.orEmpty().contains("Offline demo reply.") })

            // Secondary WS RPC methods return calm simulated responses instead of METHOD_NOT_FOUND
            val mcpReloadRes = engine.sendRpc<ReloadMcpParams, ReloadMcpResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.RELOAD_MCP,
                params = ReloadMcpParams(confirm = true),
            )
            assertEquals(DemoActionCopy.GENERIC_FALLBACK, mcpReloadRes.message)

            val fileAttachRes = engine.sendRpc<FileAttachParams, FileAttachResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.FILE_ATTACH,
                params = FileAttachParams(
                    sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                    profile = "default",
                    path = "${DemoModeConstants.DEMO_WORKSPACE_ROOT}/uploads/notes.md",
                    name = "notes.md",
                ),
            )
            assertTrue(fileAttachRes.attached)
            assertEquals(DemoActionCopy.GENERIC_FALLBACK, fileAttachRes.message)

            val imageAttachRes = engine.sendRpc<ImageAttachBytesParams, AttachedImageResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.IMAGE_ATTACH_BYTES,
                params = ImageAttachBytesParams(
                    sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                    profile = "default",
                    contentBase64 = "AA==",
                    filename = "screen.png",
                    ext = "png",
                ),
            )
            assertTrue(imageAttachRes.attached)
            assertNotNull(imageAttachRes.path)

            val imageDetachRes = engine.sendRpc<ImageDetachParams, ImageDetachResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.IMAGE_DETACH,
                params = ImageDetachParams(
                    sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                    path = imageAttachRes.path!!,
                    profile = "default",
                ),
            )
            assertTrue(imageDetachRes.detached)

            val sideBtwRes = engine.sendRpc<PromptSideAgentParams, PromptSideAgentResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.PROMPT_BTW,
                params = PromptSideAgentParams(
                    sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                    text = "Check canary status",
                    profile = "default",
                ),
            )
            assertTrue(sideBtwRes.taskId.isNotBlank())

            val sideBgRes = engine.sendRpc<PromptSideAgentParams, PromptSideAgentResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.PROMPT_BACKGROUND,
                params = PromptSideAgentParams(
                    sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                    text = "Check logs",
                    profile = "default",
                ),
            )
            assertTrue(sideBgRes.taskId.isNotBlank())

            val roomMembersRes = engine.sendRpc<GroupsMembersUpdateParams, GroupsCreateResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.GROUPS_MEMBERS_UPDATE,
                params = GroupsMembersUpdateParams(
                    roomId = DemoModeConstants.DEMO_ROOM_ID,
                    eventId = "evt-members-1",
                    expectedRevision = 4L,
                    members = listOf(
                        RoomMemberInput(memberId = "m-default", profile = "default", handle = "mara", displayName = "Mara"),
                    ),
                ),
            )
            assertEquals(1, roomMembersRes.room.members.size)

            val disbandRes = engine.sendRpc<GroupsDisbandParams, JsonObject>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.GROUPS_DISBAND,
                params = GroupsDisbandParams(roomId = DemoModeConstants.DEMO_ROOM_ID),
            )
            assertEquals(DemoActionCopy.GENERIC_FALLBACK, disbandRes["message"]?.jsonPrimitive?.content)

            // Unknown method outside GatewayMethods still fails closed with METHOD_NOT_FOUND
            try {
                engine.sendRpc<Unit, JsonObject>(
                    machineId = DemoModeConstants.DEMO_MACHINE_ID,
                    method = "unknown.bogus.method",
                    params = Unit,
                )
                fail("Expected METHOD_NOT_FOUND for unrecognized method")
            } catch (expected: GatewaySessionEngine.GatewayRpcException) {
                assertEquals(JsonRpcErrorCodes.METHOD_NOT_FOUND, expected.rpcError.code)
            }

            // Verify session.interrupt cancels an in-flight stream cleanly and persists streamed partial reply
            demoGatewayBackend.streamChunkDelayMs = 60L
            val interruptEvents = mutableListOf<GatewayEvent>()
            val interruptCollector = launch {
                engine.events.collect { env ->
                    if (env.sessionId == DemoModeConstants.SESSION_OPS_ID) {
                        interruptEvents += env.event
                    }
                }
            }
            kotlinx.coroutines.delay(50L)

            engine.sendRpc<CanonicalSubmitParams, PromptSubmitResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.PROMPT_SUBMIT,
                params = CanonicalSubmitParams(
                    sessionId = DemoModeConstants.SESSION_OPS_ID,
                    text = "Demonstrate Markdown",
                    submissionId = "demo-test-sub-2",
                ),
            )
            withTimeout(3_000L) {
                while (!interruptEvents.any { it is GatewayEvent.MessageDelta }) {
                    kotlinx.coroutines.delay(15L)
                }
            }
            val interruptRes = engine.sendRpc<SessionInterruptParams, JsonObject>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.SESSION_INTERRUPT,
                params = SessionInterruptParams(sessionId = DemoModeConstants.SESSION_OPS_ID),
            )
            assertEquals(DemoActionCopy.REPLY_STOPPED, interruptRes["message"]?.jsonPrimitive?.content)
            withTimeout(3_000L) {
                while (!interruptEvents.any { it is GatewayEvent.MessageComplete && it.payload.status == "interrupted" }) {
                    kotlinx.coroutines.delay(20L)
                }
            }
            interruptCollector.cancel()

            val interruptedTranscript = engine.sendRpc<StoredTranscriptParams, StoredTranscriptResult>(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                method = GatewayMethods.SESSION_TRANSCRIPT,
                params = StoredTranscriptParams(sessionId = DemoModeConstants.SESSION_OPS_ID),
            )
            assertTrue(
                interruptedTranscript.rows.any {
                    it.role == "assistant" && it.text.orEmpty().contains("Offline demo reply.")
                },
            )

            assertEquals(0, dnsCallCount.get())
            assertEquals(0, terminalNetworkHitCount.get())
        } finally {
            engine.disconnect()
        }
    }

    @Test
    fun t4_demoInboxHttpAndSseShortCircuitZeroNetwork() = runBlocking {
        val demoConfig = InboxServerConfig(
            baseUrl = DemoModeConstants.DEMO_INBOX_BASE_URL,
            bearerToken = DemoModeConstants.DEMO_SENTINEL_TOKEN,
            allowInsecureLanHttp = false,
        )
        val inboxClient = HermesInboxApiClient(
            config = demoConfig,
            baseOkHttpClient = okHttpClient,
        )

        val summary = inboxClient.getSummary()
        assertEquals(9, summary.views.inbox + summary.views.activity)
        assertEquals(1, summary.views.archive)
        assertEquals(14, summary.autoArchive?.days)
        assertEquals(false, summary.autoArchive?.locked)

        val sync = inboxClient.sync(sinceRev = 0L)
        assertEquals(10, sync.items.size)
        val item1001 = sync.items.first { it.id == 1001L }
        val item1002 = sync.items.first { it.id == 1002L }
        assertEquals("cron", item1001.source)
        assertEquals("delivery", item1001.lane)
        assertEquals("routine", item1002.source)
        assertEquals("delivery", item1002.lane)
        assertTrue(sync.items.any { it.id == 1008L && it.wokeAt != null })
        assertTrue(sync.items.any { it.id == 1009L && it.snoozedUntil != null })
        assertTrue(sync.items.any { it.id == 1010L && it.archived == 1 })

        // GET /api/settings/auto-archive returns 200; POST returns 403 to paired device tokens
        val autoArchive = inboxClient.getAutoArchiveSettings()
        assertEquals(14, autoArchive.days)
        assertFalse(autoArchive.locked)
        val postAutoArchive = okHttpClient.newCall(
            Request.Builder()
                .url("${DemoModeConstants.DEMO_INBOX_BASE_URL}/api/settings/auto-archive")
                .post("""{"days":7}""".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build(),
        ).execute()
        assertEquals(403, postAutoArchive.code)

        // Bulk snooze rejects past timestamp with HTTP 400 and accepts future timestamp
        try {
            inboxClient.bulkMutate(
                app.pixelmark.hylo.core.network.inbox.InboxBulkMutationRequest(
                    action = "snooze",
                    ids = listOf(1001L),
                    snoozedUntil = 1.0,
                ),
            )
            fail("Expected HTTP 400 for past bulk snooze")
        } catch (err: HermesInboxApiException.HttpError) {
            assertEquals(400, err.statusCode)
        }
        val futureSnooze = (System.currentTimeMillis() / 1_000.0) + 3_600.0
        assertTrue(
            inboxClient.bulkMutate(
                app.pixelmark.hylo.core.network.inbox.InboxBulkMutationRequest(
                    action = "snooze",
                    ids = listOf(1001L),
                    snoozedUntil = futureSnooze,
                ),
            ).ok,
        )
        assertTrue(
            inboxClient.bulkMutate(
                app.pixelmark.hylo.core.network.inbox.InboxBulkMutationRequest(
                    action = "unsnooze",
                    ids = listOf(1001L),
                ),
            ).ok,
        )

        // Verify DemoInboxBackend never emits an invented capabilities array
        val rawSummary = okHttpClient.newCall(
            Request.Builder().url("${DemoModeConstants.DEMO_INBOX_BASE_URL}/api/summary").build(),
        ).execute().body?.string().orEmpty()
        assertFalse("Summary must never include capabilities array: $rawSummary", rawSummary.contains("capabilities"))

        val rules = inboxClient.getRules()
        assertEquals(3, rules.jobs.size)
        assertEquals(2, rules.schedules.size)

        val jobs = inboxClient.getJobs()
        assertEquals(3, jobs.jobs.size)

        val notifications = inboxClient.getNotifications()
        assertEquals(3, notifications.events.size)

        val mutated = inboxClient.mutateItem(
            itemId = 1001L,
            request = InboxMutationRequest(read = true, starred = true),
        )
        assertTrue(mutated.ok)

        val sseClient = HermesInboxSseClient(
            config = demoConfig,
            baseOkHttpClient = okHttpClient,
        )
        val firstEvent = withTimeout(2_000L) {
            sseClient.observeEvents().first()
        }
        assertTrue(firstEvent is HermesInboxSseEvent.Connected)

        assertEquals(0, dnsCallCount.get())
        assertEquals(0, terminalNetworkHitCount.get())
    }

    @Test
    fun t5_demoGatewayInboxStatefulReadCanonicalSessionInfoAndNoArchivedScope() = runBlocking {
        val rawList = demoGatewayBackend.handleRpcFrame(
            rawJson = """{"jsonrpc":"2.0","id":"r1","method":"${GatewayMethods.INBOX_LIST}","params":{"limit":200}}""",
            emitEvent = {},
            streamScope = scope,
        ).orEmpty()
        val listJson = app.pixelmark.hylo.core.protocol.HyloJson.parseToJsonElement(rawList)
            .let { it as JsonObject }["result"] as JsonObject
        val items = listJson["items"] as kotlinx.serialization.json.JsonArray
        assertTrue("Expected >=2 demo cron runs for grouping", items.size >= 2)

        val rawRead = demoGatewayBackend.handleRpcFrame(
            rawJson = """{"jsonrpc":"2.0","id":"r2","method":"${GatewayMethods.INBOX_READ}","params":{"session_id":"${DemoModeConstants.SESSION_CRON_ID}","read":false}}""",
            emitEvent = {},
            streamScope = scope,
        ).orEmpty()
        assertTrue(rawRead.contains("\"unread\":true"))

        val rawInfo = demoGatewayBackend.handleRpcFrame(
            rawJson = """{"jsonrpc":"2.0","id":"r3","method":"${GatewayMethods.SESSION_INFO}","params":{"session_id":"${DemoModeConstants.SESSION_ARCHIVE_ID}"}}""",
            emitEvent = {},
            streamScope = scope,
        ).orEmpty()
        assertTrue(rawInfo.contains("\"archived\":true"))
        assertFalse("Canonical session.info must not emit revision", rawInfo.contains("\"revision\""))
        assertFalse("Canonical session.info must not emit running", rawInfo.contains("\"running\""))

        val rawArchivedScope = demoGatewayBackend.handleRpcFrame(
            rawJson = """{"jsonrpc":"2.0","id":"r4","method":"${GatewayMethods.SESSION_LIST}","params":{"scope":"archived"}}""",
            emitEvent = {},
            streamScope = scope,
        ).orEmpty()
        assertFalse(
            "Non-canonical scope=archived must not return archived sessions",
            rawArchivedScope.contains(DemoModeConstants.SESSION_ARCHIVE_ID),
        )
    }
}
