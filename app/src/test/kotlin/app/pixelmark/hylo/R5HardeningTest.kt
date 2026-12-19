package app.pixelmark.hylo

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.protocol.TranscriptMessage
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import app.pixelmark.hylo.system.widget.WidgetInboxCache
import app.pixelmark.hylo.ui.chat.AndroidPhotoAttachmentEncoder
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import app.pixelmark.hylo.ui.chat.ChatsHubViewModel
import app.pixelmark.hylo.ui.chat.TimelineItem
import app.pixelmark.hylo.ui.chat.mapStoredRowsToTimelineWithRanges
import app.pixelmark.hylo.ui.chat.mapTranscriptMessagesToTimelineWithRanges
import app.pixelmark.hylo.ui.host.HostControlTab
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.onboarding.OnboardingEffect
import app.pixelmark.hylo.ui.onboarding.OnboardingViewModel
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R5HardeningTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var prefsScope: CoroutineScope
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var server: MockWebServer
    private val recordedRequests = CopyOnWriteArrayList<Pair<String, String>>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 25L,
            maxBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )
        val dsFile = File(context.filesDir, "r5_prefs_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { dsFile },
            ),
        )
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        engineScope.cancel()
        collectorScope.cancel()
        prefsScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        runCatching { server.shutdown() }
    }

    private fun jsonResponse(body: String, code: Int = 200): MockResponse =
        MockResponse()
            .setResponseCode(code)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    private fun seedMachine(
        machineId: String = "m-1",
        activeProfileName: String = "default",
    ): MachineEntity {
        val machine = MachineEntity(
            machineId = machineId,
            displayName = "Host 1",
            baseUrl = server.url("/").toString().trimEnd('/'),
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = true,
            activeProfileName = activeProfileName,
            isPrimary = true,
            createdAtEpochMs = 1L,
        )
        runBlocking {
            vault.saveSessionToken(machineId, "session-token-$machineId")
            database.machineDao().upsertAsPrimary(machine)
        }
        return machine
    }

    private fun awaitCondition(
        description: String,
        timeoutMs: Long = 5_000L,
        predicate: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) throw AssertionError("Timed out waiting for: $description")
    }

    private fun awaitLatch(
        description: String,
        latch: CountDownLatch,
        timeoutMs: Long = 5_000L,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (latch.await(20L, TimeUnit.MILLISECONDS)) return
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!latch.await(20L, TimeUnit.MILLISECONDS)) {
            throw AssertionError("Timed out waiting for: $description")
        }
    }

    private fun startCollecting(vm: ChatsHubViewModel) {
        collectorScope.launch { vm.uiState.collect { } }
    }

    private fun startCollecting(vm: HostControlViewModel) {
        collectorScope.launch { vm.uiState.collect { } }
    }

    // ── APP-01 ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun app01_pruneEmptySessionsUsesFocusedBotProfileInsteadOfActiveDefaultProfile() {
        seedMachine(activeProfileName = "default")
        runBlocking {
            database.agentProfileDao().upsertAll(
                listOf(
                    AgentProfileEntity(
                        machineId = "m-1",
                        profileName = "default",
                        displayName = "Default",
                        description = "",
                        modelName = "m",
                        providerName = "p",
                        seedColorArgb = 0,
                        shapeId = "COOKIE_9",
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1L,
                    ),
                    AgentProfileEntity(
                        machineId = "m-1",
                        profileName = "coder",
                        displayName = "Coder",
                        description = "",
                        modelName = "m",
                        providerName = "p",
                        seedColorArgb = 0,
                        shapeId = "COOKIE_9",
                        isActiveOnHost = true,
                        updatedAtEpochMs = 1L,
                    ),
                ),
            )
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests += request.method.orEmpty() to request.path.orEmpty()
                return when {
                    request.path.orEmpty().startsWith("/api/sessions/empty") ->
                        jsonResponse("""{"ok":true,"deleted":2}""")
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        val hub = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        )
        startCollecting(hub)
        awaitCondition("hub machine loaded") { hub.uiState.value.machineId == "m-1" }

        hub.setAppModeOverrideForTesting(AppExperienceMode.BOT_FIRST)
        awaitCondition("bot-first mode active") { hub.uiState.value.appMode == AppExperienceMode.BOT_FIRST }
        hub.focusBotSessions("coder")
        awaitCondition("focused bot profile set") { hub.uiState.value.focusedBotProfile == "coder" }

        hub.pruneEmptySessions()
        awaitCondition("delete empty sessions request") {
            recordedRequests.any { it.first == "DELETE" && it.second.startsWith("/api/sessions/empty") }
        }
        val path = recordedRequests.first { it.first == "DELETE" && it.second.startsWith("/api/sessions/empty") }.second
        assertTrue("Expected focused profile 'coder' in $path", path.contains("profile=coder"))
    }

    // ── APP-02 Host ──────────────────────────────────────────────────────────────────────────

    @Test
    fun app02_hostStaleGitDiffResponseIsDroppedAfterCoordinateEpochChanges() {
        seedMachine()
        val diffRequested = CountDownLatch(1)
        val releaseDiff = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests += request.method.orEmpty() to request.path.orEmpty()
                return when {
                    request.path.orEmpty().startsWith("/api/fs/default-cwd") ->
                        jsonResponse("""{"cwd":"/repo","branch":"main"}""")
                    request.path.orEmpty().startsWith("/api/fs/list") ->
                        jsonResponse("""{"entries":[]}""")
                    request.path.orEmpty().startsWith("/api/git/review/diff") -> {
                        diffRequested.countDown()
                        releaseDiff.await(5, TimeUnit.SECONDS)
                        jsonResponse("""{"diff":"+stale line"}""")
                    }
                    request.path.orEmpty().startsWith("/api/config/schema") ->
                        jsonResponse("""{"fields":{},"category_order":[]}""")
                    request.path.orEmpty().startsWith("/api/config/issues") ->
                        jsonResponse("""{"issues":[]}""")
                    request.path.orEmpty().startsWith("/api/config") ->
                        jsonResponse("""{}""")
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        startCollecting(viewModel)
        awaitCondition("workspace path loaded") {
            viewModel.uiState.value.machine != null && viewModel.uiState.value.currentPath == "/repo"
        }

        viewModel.openGitDiff("README.md", staged = false)
        awaitLatch("git diff request should start", diffRequested)

        // Navigate away while the diff RPC is in flight: bumps coordinateEpoch.
        viewModel.selectTab(HostControlTab.CONFIG)
        releaseDiff.countDown()
        awaitCondition("config refresh settled") {
            recordedRequests.any { it.second.startsWith("/api/config") }
        }
        Thread.sleep(250L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertNull("Stale diff must not populate activeDiffFile", viewModel.uiState.value.activeDiffFile)
        assertNull("Stale diff must not populate activeDiffText", viewModel.uiState.value.activeDiffText)
        assertNull("Stale diff must not surface an error", viewModel.uiState.value.errorMessage)
    }

    // ── APP-03 ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun app03_abortOverlayFlowsCancelsInFlightProbeWithoutCancelNotice() {
        val probeRequested = CountDownLatch(1)
        val releaseProbe = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests += request.method.orEmpty() to request.path.orEmpty()
                return when {
                    request.path.orEmpty().startsWith("/api/status") -> {
                        probeRequested.countDown()
                        releaseProbe.await(5, TimeUnit.SECONDS)
                        jsonResponse("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                    }
                    request.path.orEmpty().startsWith("/api/auth/providers") ->
                        jsonResponse("""{"providers":[{"name":"self-hosted","display_name":"OIDC","supports_password":false}]}""")
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        val viewModel = OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = validator,
            loopbackPkceServer = LoopbackPkceServer(),
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
        )
        collectorScope.launch { viewModel.uiState.collect { } }
        viewModel.onAllowPrivateCleartextChanged(true)
        viewModel.onUrlChanged(server.url("/").toString().trimEnd('/'))
        viewModel.probeHost()
        awaitLatch("probe request should start", probeRequested)
        awaitCondition("isProbing true") { viewModel.uiState.value.isProbing }

        viewModel.abortOverlayFlows()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(viewModel.uiState.value.isProbing)
        assertFalse(viewModel.uiState.value.isAuthenticating)
        assertNull(viewModel.uiState.value.statusNotice)

        releaseProbe.countDown()
        Thread.sleep(200L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Cancelled probe must stay stopped", viewModel.uiState.value.isProbing)
        assertNull("Cancelled probe must not populate probedHost", viewModel.uiState.value.probedHost)
        assertNull(viewModel.uiState.value.probeError)
    }

    @Test
    fun app03_abortOverlayFlowsCancelsActiveLoopbackPkceAndResetsAuthState() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests += request.method.orEmpty() to request.path.orEmpty()
                return when {
                    request.path.orEmpty().startsWith("/api/status") ->
                        jsonResponse("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                    request.path.orEmpty().startsWith("/api/auth/providers") ->
                        jsonResponse("""{"providers":[{"name":"self-hosted","display_name":"OIDC","supports_password":false}]}""")
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        val viewModel = OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = validator,
            loopbackPkceServer = LoopbackPkceServer(),
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
        )
        val capturedRedirect = AtomicReference<String?>(null)
        collectorScope.launch { viewModel.uiState.collect { } }
        collectorScope.launch {
            viewModel.effects.collect { effect ->
                if (effect is OnboardingEffect.LaunchAuthTab) {
                    capturedRedirect.set(
                        runCatching {
                            effect.authorizeUrl.toHttpUrl().queryParameter("redirect_uri")
                        }.getOrNull(),
                    )
                }
            }
        }
        viewModel.onAllowPrivateCleartextChanged(true)
        viewModel.onUrlChanged(server.url("/").toString().trimEnd('/'))
        viewModel.probeHost()
        awaitCondition("probe completed") {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }
        viewModel.startInteractivePkce(
            AuthProviderDescriptor(
                name = "self-hosted",
                displayName = "Self-hosted OIDC",
                supportsPassword = false,
            ),
        )
        awaitCondition("pkce in flight") {
            viewModel.uiState.value.isAuthenticating && capturedRedirect.get() != null
        }

        viewModel.abortOverlayFlows()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertFalse(viewModel.uiState.value.isAuthenticating)
        assertNull(viewModel.uiState.value.activeAuthProvider)
        assertNull("Abort from overlay dismissal should not show cancel copy", viewModel.uiState.value.statusNotice)
        val redirect = capturedRedirect.get()!!
        val connectionSucceeded = runCatching {
            OkHttpClient().newCall(Request.Builder().url(redirect).get().build()).execute().close()
            true
        }.getOrDefault(false)
        assertFalse("Loopback PKCE socket must close on abortOverlayFlows", connectionSucceeded)
    }

    // ── APP-04 ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun app04_timelineMappingTracksRowIdRangesForAssistantAndCompactionItemsAndKeepsKeysUnique() {
        val rows = listOf(
            StoredTranscriptRow(rowKind = "message", role = "assistant", text = "first", rowId = 10L),
            StoredTranscriptRow(rowKind = "message", role = "tool", name = "terminal", content = null, rowId = 11L),
            StoredTranscriptRow(rowKind = "message", role = "assistant", text = "second", rowId = 12L),
            StoredTranscriptRow(rowKind = "compaction", role = "compaction", compactedMessages = 4, rowId = 13L),
            StoredTranscriptRow(rowKind = "message", role = "user", text = "hello", rowId = 14L),
            StoredTranscriptRow(rowKind = "message", role = "assistant", text = "third", rowId = 15L),
        )
        val mapped = mapStoredRowsToTimelineWithRanges(rows, keyPrefix = "hist_test")
        val assistant = mapped.items.filterIsInstance<TimelineItem.AssistantTurn>()
        val compaction = mapped.items.filterIsInstance<TimelineItem.CompactionDivider>()
        val user = mapped.items.filterIsInstance<TimelineItem.UserMessage>()

        assertEquals(2, assistant.size)
        assertEquals(1, compaction.size)
        assertEquals(1, user.size)
        assertEquals("Every timeline item key must be unique", mapped.items.size, mapped.items.map { it.itemKey }.toSet().size)

        // First assistant turn spans rows 10..12 (prose + tool + prose).
        assertEquals(10L..12L, mapped.rowIdRangesByKey[assistant[0].itemKey])
        // Compaction divider tracks its own row range.
        assertEquals(13L..13L, mapped.rowIdRangesByKey[compaction[0].itemKey])
        // User message tracks its row id.
        assertEquals(14L..14L, mapped.rowIdRangesByKey[user[0].itemKey])
        // Second assistant turn tracks its row id.
        assertEquals(15L..15L, mapped.rowIdRangesByKey[assistant[1].itemKey])

        // Transcript message mapping must also route all synthesized keys uniquely with ranges.
        val transcriptMapped = mapTranscriptMessagesToTimelineWithRanges(
            listOf(
                TranscriptMessage(role = "assistant", text = "a", rowId = 30L),
                TranscriptMessage(role = "assistant", text = "b", rowId = 31L),
                TranscriptMessage(role = "compaction", rowId = 32L, displayKind = "compaction"),
                TranscriptMessage(role = "user", text = "u", rowId = 33L),
            ),
        )
        assertEquals(
            transcriptMapped.items.size,
            transcriptMapped.items.map { it.itemKey }.toSet().size,
        )
        val transcriptAssistant = transcriptMapped.items.filterIsInstance<TimelineItem.AssistantTurn>().first()
        assertEquals(30L..31L, transcriptMapped.rowIdRangesByKey[transcriptAssistant.itemKey])
        val transcriptCompaction = transcriptMapped.items.filterIsInstance<TimelineItem.CompactionDivider>().first()
        assertEquals(32L..32L, transcriptMapped.rowIdRangesByKey[transcriptCompaction.itemKey])
    }

    @Test
    fun app04_duplicateSeqMessageStartEnvelopesYieldUniqueTimelineItemKeys() {
        seedMachine()
        val sockets = CopyOnWriteArrayList<WebSocket>()
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sockets.add(webSocket)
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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-r5","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"wst_r5","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        sessionEngine.connect("m-1", force = true)
        awaitCondition("session engine connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected && sockets.isNotEmpty()
        }

        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        try {
            collectorScope.launch { vm.uiState.collect { } }
            vm.openCreatedSession(
                machineId = "m-1",
                profileName = "default",
                snapshot = CanonicalSnapshot(
                    sessionId = "sess-app04-dupseq",
                    storedSessionId = "sess-app04-dupseq",
                    running = false,
                    authorityEpoch = 1L,
                    executionGeneration = 1L,
                    info = CanonicalSnapshotInfo(title = "APP-04 Dup Seq"),
                ),
            )
            awaitCondition("session opened") { vm.uiState.value.activeSessionId == "sess-app04-dupseq" }

            val ws = sockets.last()
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":7,"is_replay":true,"session_id":"sess-app04-dupseq","payload":{"display_text":"First non-tail prompt","turn_id":"turn-a"}}}""",
            )
            awaitCondition("first turn started") {
                vm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>().size == 1 &&
                    vm.uiState.value.timeline.any { it is TimelineItem.AssistantTurn && it.turnId == "turn-a" }
            }
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","seq":8,"is_replay":true,"session_id":"sess-app04-dupseq","payload":{"turn_id":"turn-a","text":"First reply"}}}""",
            )
            awaitCondition("first turn completed") {
                !vm.uiState.value.isRunning &&
                    vm.uiState.value.timeline.any { it is TimelineItem.AssistantTurn && it.turnId == "turn-a" && !it.isTurnStreaming }
            }

            // Second replayed MessageStart carrying the exact same seq=7 for a subsequent prompt.
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","seq":7,"is_replay":true,"session_id":"sess-app04-dupseq","payload":{"display_text":"Second non-tail prompt","turn_id":"turn-b"}}}""",
            )
            awaitCondition("second user prompt appended") {
                vm.uiState.value.timeline.filterIsInstance<TimelineItem.UserMessage>().size == 2 &&
                    vm.uiState.value.timeline.any { it is TimelineItem.AssistantTurn && it.turnId == "turn-b" }
            }

            val keys = vm.uiState.value.timeline.map { it.itemKey }
            assertEquals("Expected unique timeline itemKeys, got $keys", keys.size, keys.toSet().size)
        } finally {
            vm.viewModelScope.cancel()
            sockets.forEach { runCatching { it.close(1000, "done") } }
        }
    }

    // ── APP-05 ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun app05_removeMachinePurgesDataStoreOverridesWidgetCacheAndRuntimeWatermarks() {
        seedMachine(machineId = "m-purge", activeProfileName = "coder")
        runBlocking {
            preferencesRepository.setPinnedTodayBoard("board-1", "coder")
            preferencesRepository.setCachedLivingBriefJson("""{"kpi":[]}""")
            preferencesRepository.setChatDisplayOverrides(
                "coder::sess-1",
                ChatDisplayOverrides(showThinking = false),
            )
            preferencesRepository.setRoutineAlertOverride(
                "cron:coder:job-1",
                RoutineAlertOverride.SILENT,
            )
        }
        WidgetInboxCache.updateCounts(context, "m-purge", mapOf("coder" to 4))
        assertTrue(WidgetInboxCache.readCounts(context, "m-purge").isNotEmpty())

        val purgedMachines = CopyOnWriteArrayList<String>()
        val deck = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = kotlinx.coroutines.flow.MutableStateFlow(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
            onPurgeMachineRuntimeState = { machineId -> purgedMachines += machineId },
        )
        collectorScope.launch { deck.uiState.collect { } }
        awaitCondition("primary machine loaded") { deck.uiState.value.primaryMachine?.machineId == "m-purge" }

        deck.removeMachine("m-purge")
        awaitCondition("machine purged") { purgedMachines.contains("m-purge") }
        awaitCondition("machine deleted") {
            runBlocking { database.machineDao().listMachines().none { it.machineId == "m-purge" } }
        }
        awaitCondition("preferences cleared") {
            val prefs = runBlocking { preferencesRepository.preferences.first() }
            prefs.pinnedTodayBoardId == null &&
                prefs.cachedLivingBriefJson == null &&
                prefs.chatDisplayOverrides.isEmpty() &&
                prefs.routineAlertOverrides.isEmpty()
        }
        awaitCondition("widget inbox cache cleared") {
            WidgetInboxCache.readCounts(context, "m-purge").isEmpty()
        }
    }

    // ── APP-06 ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun app06_commitGitOnlyInvokesSuccessCallbackAfterSuccessfulCommit() {
        seedMachine()
        val commitAttempts = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests += request.method.orEmpty() to request.path.orEmpty()
                return when {
                    request.path.orEmpty().startsWith("/api/fs/default-cwd") ->
                        jsonResponse("""{"cwd":"/repo","branch":"main"}""")
                    request.path.orEmpty().startsWith("/api/fs/list") ->
                        jsonResponse("""{"entries":[]}""")
                    request.path.orEmpty().startsWith("/api/git/review/commit") -> {
                        val attempt = commitAttempts.incrementAndGet()
                        if (attempt == 1) {
                            jsonResponse("""{"ok":false,"error":"git commit failed"}""", code = 500)
                        } else {
                            jsonResponse("""{"ok":true}""")
                        }
                    }
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        startCollecting(viewModel)
        awaitCondition("workspace path loaded") {
            viewModel.uiState.value.machine != null && viewModel.uiState.value.currentPath == "/repo"
        }

        val successCallbacks = AtomicInteger(0)
        viewModel.commitGit("draft commit message", push = false) { successCallbacks.incrementAndGet() }
        awaitCondition("first commit attempt completed") {
            commitAttempts.get() == 1 && !viewModel.uiState.value.isBusy
        }
        assertEquals("Failed commit must not clear the draft via onSuccess", 0, successCallbacks.get())
        assertNotNull("Failed commit should surface an error", viewModel.uiState.value.errorMessage)

        viewModel.commitGit("draft commit message", push = false) { successCallbacks.incrementAndGet() }
        awaitCondition("second commit attempt completed") {
            commitAttempts.get() == 2 && successCallbacks.get() == 1
        }
        assertEquals(1, successCallbacks.get())
    }

    // ── HOST-01 ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun host01_workspaceUploadStreamsInBoundedChunksAndDoesNotBufferWholeFile() {
        seedMachine()
        val uploadReceived = CountDownLatch(1)
        val uploadedBodySize = AtomicInteger(-1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests += request.method.orEmpty() to request.path.orEmpty()
                return when {
                    request.path.orEmpty().startsWith("/api/fs/default-cwd") ->
                        jsonResponse("""{"cwd":"/repo","branch":"main"}""")
                    request.path.orEmpty().startsWith("/api/fs/list") ->
                        jsonResponse("""{"entries":[]}""")
                    request.path.orEmpty().startsWith("/api/files/upload-stream") -> {
                        val body = request.body.readByteArray()
                        uploadedBodySize.set(body.size)
                        uploadReceived.countDown()
                        jsonResponse("""{"ok":true,"path":"/repo/upload.bin"}""")
                    }
                    else -> jsonResponse("""{"ok":true}""")
                }
            }
        }
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        startCollecting(viewModel)
        awaitCondition("workspace path loaded") {
            viewModel.uiState.value.machine != null && viewModel.uiState.value.currentPath == "/repo"
        }

        val payload = ByteArray(300 * 1024) { index -> (index % 251).toByte() }
        val guardedStream = GuardedReadBufferInputStream(payload)
        val uri = Uri.parse("content://app.pixelmark.hylo.test/upload.bin")
        Shadows.shadowOf(context.contentResolver).registerInputStream(uri, guardedStream)

        viewModel.uploadDocumentUriToWorkspace(context, uri)
        awaitLatch("upload should complete", uploadReceived)
        awaitCondition("upload banner") {
            viewModel.uiState.value.bannerMessage?.startsWith("Uploaded 'upload.bin'") == true
        }
        assertTrue(
            "Streaming upload must read with <= 64 KiB buffers, max was ${guardedStream.maxRequestedBuffer}",
            guardedStream.maxRequestedBuffer in 1..(64 * 1024),
        )
        assertTrue(
            "Multipart body should contain the full streamed payload (got ${uploadedBodySize.get()} bytes)",
            uploadedBodySize.get() >= payload.size,
        )
    }

    private class GuardedReadBufferInputStream(private val data: ByteArray) : InputStream() {
        var maxRequestedBuffer: Int = 0
            private set
        private var position = 0

        override fun read(): Int {
            if (position >= data.size) return -1
            return data[position++].toInt() and 0xFF
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            maxRequestedBuffer = maxOf(maxRequestedBuffer, length)
            if (position >= data.size) return -1
            val count = minOf(length, data.size - position)
            System.arraycopy(data, position, buffer, offset, count)
            position += count
            return count
        }
    }
}
