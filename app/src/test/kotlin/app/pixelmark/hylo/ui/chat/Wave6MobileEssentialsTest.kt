package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.util.Base64
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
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
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Wave6MobileEssentialsTest {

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
    private val activeSocketRef = AtomicReference<WebSocket?>(null)
    private val rpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)
    private val httpHandlerRef = AtomicReference<((RecordedRequest) -> MockResponse?)?>(null)
    private val viewModelsToClear = CopyOnWriteArrayList<androidx.lifecycle.ViewModel>()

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
                activeSocketRef.set(webSocket)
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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-w6","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                    GatewayMethods.SESSION_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[]}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                httpHandlerRef.get()?.invoke(request)?.let { return it }
                return when (request.path) {
                    "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_w6","ttl_seconds":30}""")
                    "/api/ws" -> MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(wsListener)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-w6",
                displayName = "Wave6 Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            vault.saveNativeTokens("m-w6", "at_w6", "rt_w6")
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        for (vm in viewModelsToClear) {
            vm.viewModelScope.cancel()
        }
        collectorScope.cancel()
        engineScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        server.shutdown()
    }

    @Test
    fun chatsHub_attentionStripSearchEmptyPruneAndBulkActionsWorkEndToEnd() {
        val emptyCount = AtomicInteger(2)
        val deletedBulkIds = CopyOnWriteArrayList<String>()
        val legacyDeleteIds = CopyOnWriteArrayList<String>()
        val archivedIds = CopyOnWriteArrayList<String>()
        val return404ForBulkDelete = AtomicBoolean(false)

        httpHandlerRef.set { req ->
            val path = req.path.orEmpty()
            when {
                path.startsWith("/api/sessions/empty/count") -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"count":${emptyCount.get()}}""")
                path.startsWith("/api/sessions/empty") && req.method == "DELETE" -> {
                    val prev = emptyCount.getAndSet(0)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ok":true,"deleted":$prev}""")
                }
                path.startsWith("/api/sessions/search") -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"results":[{"id":"sess-remote-hit","session_id":"sess-remote-hit","profile":"default","is_default_profile":true,"title":"Staging Deploy","snippet":"Restarted canary pods after health check","message_count":4,"last_active":1797300000.0}]}""",
                    )
                path.startsWith("/api/sessions/bulk-delete") && req.method == "POST" -> {
                    if (return404ForBulkDelete.get()) {
                        MockResponse().setResponseCode(404).setBody("""{"detail":"not found"}""")
                    } else {
                        val bodyJson = HyloJson.parseToJsonElement(req.body.readUtf8()).jsonObject
                        val ids = bodyJson["ids"] as? JsonArray ?: JsonArray(emptyList())
                        ids.forEach { el -> el.jsonPrimitive.contentOrNull?.let(deletedBulkIds::add) }
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"ok":true,"deleted":${ids.size},"skipped_active":[]}""")
                    }
                }
                else -> null
            }
        }

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject ?: JsonObject(emptyMap())
            when (method) {
                GatewayMethods.SESSION_ARCHIVE -> {
                    params["session_id"]?.jsonPrimitive?.contentOrNull?.let(archivedIds::add)
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"archived":true}}""")
                    true
                }
                GatewayMethods.SESSION_MUTATE -> {
                    val op = params["operation"]?.jsonPrimitive?.contentOrNull
                    val sid = params["session_id"]?.jsonPrimitive?.contentOrNull
                    if (op == "archive" && sid != null) archivedIds += sid
                    if (op == "delete" && sid != null) legacyDeleteIds += sid
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"${sid.orEmpty()}","operation":"${op.orEmpty()}","status":"ok"}}""")
                    true
                }
                else -> false
            }
        }

        runBlocking {
            database.sessionSummaryDao().upsertAll(
                listOf(
                    SessionSummaryEntity(
                        machineId = "m-w6",
                        profileName = "default",
                        sessionId = "sess-a",
                        title = "Alpha Chat",
                        preview = "First message",
                        lastReply = "",
                        model = "hermes-3",
                        messageCount = 2,
                        lastActiveAtEpochMs = 2_000L,
                        updatedAtEpochMs = 2_000L,
                    ),
                    SessionSummaryEntity(
                        machineId = "m-w6",
                        profileName = "default",
                        sessionId = "sess-b",
                        title = "Beta Chat",
                        preview = "Second message",
                        lastReply = "",
                        model = "hermes-3",
                        messageCount = 3,
                        lastActiveAtEpochMs = 1_500L,
                        updatedAtEpochMs = 1_500L,
                    ),
                    SessionSummaryEntity(
                        machineId = "m-w6",
                        profileName = "default",
                        sessionId = "sess-c",
                        title = "Gamma Chat",
                        preview = "Third message",
                        lastReply = "",
                        model = "hermes-3",
                        messageCount = 1,
                        lastActiveAtEpochMs = 1_000L,
                        updatedAtEpochMs = 1_000L,
                    ),
                ),
            )
        }

        val hubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        ).also(viewModelsToClear::add)
        collectorScope.launch { hubVm.uiState.collect {} }

        sessionEngine.connect("m-w6")
        awaitCondition("Gateway connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                activeSocketRef.get() != null
        }

        // Push pending high-risk approval server_request so Needs Attention strip mounts
        activeSocketRef.get()!!.send(
            """{"jsonrpc":"2.0","id":"attn-req-1","method":"approval","params":{"session_id":"sess-a","request_id":"attn-req-1","command":"chmod 777 /var/tmp","risk":"high"}}""",
        )
        awaitCondition("Attention item & empty count visible") {
            hubVm.uiState.value.attentionItems.any { it.requestId == "attn-req-1" } &&
                hubVm.uiState.value.emptySessionsCount == 2
        }

        val openedAttention = AtomicReference<AttentionSessionItem?>(null)
        composeTestRule.setContent {
            val state by hubVm.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                ChatsHubScreen(
                    uiState = state,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = hubVm::onSearchQueryChanged,
                    onClearSearchQuery = hubVm::clearSearchQuery,
                    onOpenSession = {},
                    onTogglePin = hubVm::togglePin,
                    onArchiveSession = hubVm::archiveSession,
                    onRenameSession = { sid, profile, title -> hubVm.renameSession(sid, profile, title) },
                    onDeleteSession = { sid, profile -> hubVm.deleteSession(sid, profile) },
                    onLoadOlderSessions = hubVm::loadOlderSessions,
                    onCreateNewChat = { profile -> hubVm.createNewChat(profile) { _, _, _ -> } },
                    onOpenAgentSwitcher = {},
                    onOpenAttentionItem = { item -> openedAttention.set(item) },
                    onEnterSelectionMode = hubVm::enterSelectionMode,
                    onToggleSessionSelected = hubVm::toggleSessionSelected,
                    onSelectAllSessions = hubVm::selectAllVisibleSessions,
                    onExitSelectionMode = hubVm::exitSelectionMode,
                    onBulkArchiveSelected = { archive -> hubVm.bulkArchiveSelected(archive) },
                    onBulkDeleteSelected = { hubVm.bulkDeleteSelected() },
                    onPruneEmptySessions = hubVm::pruneEmptySessions,
                )
            }
        }

        // 1. Attention strip renders and tapping opens that session
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_ATTENTION_STRIP).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_ATTENTION_ITEM_PREFIX}attn-req-1")
            .assertIsDisplayed()
            .performClick()
        assertEquals("sess-a", openedAttention.get()?.sessionId)

        // 2. Prune empty chip opens confirmation and calls DELETE /api/sessions/empty
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_PRUNE_EMPTY_CHIP).assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Clean up").performClick()
        awaitCondition("Empty count decremented to 0 after prune") {
            hubVm.uiState.value.emptySessionsCount == 0
        }

        // 3. Backend search merges remote hit and displays snippet
        hubVm.onSearchQueryChanged("canary")
        awaitCondition("Remote search snippet visible") {
            hubVm.uiState.value.sessions.any { it.sessionId == "sess-remote-hit" }
        }
        composeTestRule.onNodeWithTag(
            "${ChatTestTags.CHATS_SEARCH_SNIPPET_PREFIX}sess-remote-hit",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        hubVm.clearSearchQuery()
        awaitCondition("Local sessions restored after clearing search") {
            hubVm.uiState.value.sessions.any { it.sessionId == "sess-a" }
        }

        // 4. Multi-select bulk archive & bulk delete + 404 RPC fallback
        val sessA = hubVm.uiState.value.sessions.first { it.sessionId == "sess-a" }
        val sessB = hubVm.uiState.value.sessions.first { it.sessionId == "sess-b" }
        val sessC = hubVm.uiState.value.sessions.first { it.sessionId == "sess-c" }

        hubVm.enterSelectionMode(sessA)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_SELECTION_BAR).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_BATCH_ARCHIVE_BUTTON).performClick()
        awaitCondition("Bulk archive completed") {
            "sess-a" in archivedIds && !hubVm.uiState.value.isSelectionMode
        }

        // Bulk delete via /api/sessions/bulk-delete
        hubVm.enterSelectionMode(sessB)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_BATCH_DELETE_BUTTON).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_DELETE_CONFIRM_BUTTON).performClick()
        awaitCondition("Bulk delete REST completed") {
            "sess-b" in deletedBulkIds && !hubVm.uiState.value.isSelectionMode
        }

        // HTTP 404 fallback to per-session session.mutate delete RPC
        return404ForBulkDelete.set(true)
        hubVm.enterSelectionMode(sessC)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_BATCH_DELETE_BUTTON).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_DELETE_CONFIRM_BUTTON).performClick()
        awaitCondition("Bulk delete HTTP 404 fallback RPC completed") {
            "sess-c" in legacyDeleteIds && !hubVm.uiState.value.isSelectionMode
        }
    }

    @Test
    fun attachSheetOpensAndCameraPlusFileUploadsPrependFileRefOnSend() {
        val uploadedFileNames = CopyOnWriteArrayList<String>()
        val rpcAttachedImages = CopyOnWriteArrayList<String>()
        val rpcAttachedFiles = CopyOnWriteArrayList<String>()
        val submittedPromptTexts = CopyOnWriteArrayList<String>()

        httpHandlerRef.set { req ->
            if (req.path.orEmpty().startsWith("/api/chat/file-upload") && req.method == "POST") {
                val bodyText = req.body.readUtf8()
                val match = Regex("""filename="([^"]+)"""").find(bodyText)
                val name = match?.groupValues?.get(1) ?: "upload.bin"
                uploadedFileNames += name
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ok":true,"path":"/workspace/uploads/$name","size":128,"staged_upload":{"token":"st_1"}}""")
            } else {
                null
            }
        }

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject ?: JsonObject(emptyMap())
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    val snap = HyloJson.encodeToString(
                        CanonicalSnapshot.serializer(),
                        CanonicalSnapshot(
                            sessionId = "sess-attach",
                            storedSessionId = "sess-attach",
                            messages = emptyList(),
                        ),
                    )
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":$snap}""")
                    true
                }
                GatewayMethods.IMAGE_ATTACH_BYTES -> {
                    val fname = params["filename"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    rpcAttachedImages += fname
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"attached":true,"path":"/tmp/images/$fname","name":"$fname","mime":"image/jpeg"}}""")
                    true
                }
                GatewayMethods.FILE_ATTACH -> {
                    val name = params["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val path = params["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    rpcAttachedFiles += path
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"attached":true,"name":"$name","path":"$path","ref_path":"uploads/$name","ref_text":"@file:uploads/$name","uploaded":true}}""")
                    true
                }
                GatewayMethods.PROMPT_SUBMIT -> {
                    submittedPromptTexts += params["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-1","status":"accepted","outcome":"accepted"}}""")
                    true
                }
                else -> false
            }
        }

        // Security guard: encodeCameraCapture rejects files outside cacheDir/camera_captures/
        val encoder = AndroidPhotoAttachmentEncoder(context)
        val outsideFile = File(context.cacheDir, "outside_illegal.jpg").apply {
            writeBytes(createJpegBytes(12, 12))
        }
        try {
            runBlocking {
                try {
                    encoder.encodeCameraCapture(outsideFile)
                    fail("Expected encodeCameraCapture to reject paths outside camera_captures/")
                } catch (_: IOException) {
                    // Expected security boundary
                }
            }
        } finally {
            outsideFile.delete()
        }

        // Inside cacheDir/camera_captures/ succeeds and produces clean camera capture
        val captureDir = CameraCaptureStorage.cameraCaptureDir(context)
        val validCapture = File(captureDir, "hylo_cam_test.jpg").apply {
            writeBytes(createJpegBytes(32, 24))
        }
        val encodedCapture = runBlocking { encoder.encodeCameraCapture(validCapture) }
        assertTrue(encodedCapture.width > 0)
        assertTrue(encodedCapture.base64Data.isNotBlank())

        val genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val genUiRegistry = GenUiLivingBoardRegistry()
        val fakeFileReader = FileAttachmentReader { uri ->
            EncodedFileAttachment(
                displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "report.pdf",
                mime = "application/pdf",
                bytes = "%PDF-1.4 sample".toByteArray(),
            )
        }
        val threadVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = encoder,
            cameraCaptureEncoder = encoder,
            restClient = restClient,
            fileAttachmentReader = fakeFileReader,
            cameraCaptureCleanup = { CameraCaptureStorage.deleteIfInsideCameraCaptureDir(context, it) },
        ).also(viewModelsToClear::add)
        collectorScope.launch { threadVm.uiState.collect {} }

        sessionEngine.connect("m-w6")
        awaitCondition("Gateway connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
        threadVm.openExistingSession("m-w6", "default", "sess-attach", "Attach Bench", "hermes-3")
        awaitCondition("Active session opened") {
            threadVm.uiState.value.activeSessionId == "sess-attach"
        }

        composeTestRule.setContent {
            val state by threadVm.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                ChatThreadScreen(
                    uiState = state,
                    genUiRepository = genUiRepo,
                    genUiLivingRegistry = genUiRegistry,
                    isExpandedWidth = false,
                    showBackButton = false,
                    onNavigateBack = {},
                    onDraftChanged = threadVm::onDraftChanged,
                    onSendPrompt = threadVm::sendPrompt,
                    onRetryOutbox = threadVm::retryPendingOutbox,
                    onStopTurn = threadVm::stopTurn,
                    onSteerTurn = { threadVm.steerTurn() },
                    onUndoLastTurn = threadVm::undoLastTurn,
                    onLoadOlderTranscript = threadVm::loadOlderTranscript,
                    onSteerQueuedAdmission = threadVm::steerQueuedAdmission,
                    onReplaceQueuedAdmission = threadVm::replaceQueuedAdmission,
                    onResumeHeldQueue = threadVm::resumeHeldQueue,
                    onAttachPhotos = threadVm::attachPhotos,
                    onAttachCameraPhoto = threadVm::attachCameraPhoto,
                    onAttachFiles = threadVm::attachFiles,
                    onRemoveAttachment = threadVm::removeDraftAttachment,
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

        // Tapping Attach icon opens unified Attach sheet with all 3 rows
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ATTACH_PHOTO_BUTTON).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ATTACH_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ATTACH_TAKE_PHOTO).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ATTACH_PHOTO_LIBRARY).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ATTACH_FILES).assertIsDisplayed()

        // Attach camera photo & PDF file
        threadVm.attachCameraPhoto(validCapture)
        threadVm.attachFiles(listOf("content://org.example.docs/spec.pdf".toUri()))
        awaitCondition("Camera image and PDF file finished uploading") {
            val list = threadVm.uiState.value.draftAttachments
            list.size == 2 &&
                list.none { it.isUploading } &&
                list.any { it.remoteAttachment?.path == "/tmp/images/hylo_cam_test.jpg" } &&
                list.any { it.isFileAttachment && it.fileRefText == "@file:uploads/spec.pdf" }
        }
        assertTrue(threadVm.uiState.value.hasReadyAttachments)
        assertTrue("spec.pdf" in uploadedFileNames)
        assertTrue("/workspace/uploads/spec.pdf" in rpcAttachedFiles)
        assertTrue("hylo_cam_test.jpg" in rpcAttachedImages)

        // Sending prompt prepends @file ref, submits cleanly, and deletes temporary camera capture
        threadVm.sendPrompt(textOverride = null, queued = false)
        awaitCondition("Prompt submitted with @file ref") {
            submittedPromptTexts.isNotEmpty()
        }
        assertTrue(submittedPromptTexts.first().startsWith("@file:uploads/spec.pdf"))
        assertFalse(validCapture.exists())
    }

    @Test
    fun markdownRemoteMediaExtractsImagesRendersInlineAndOpensLightbox() {
        val rawMarkdown = """
            Here is the chart:
            ![Sales Chart](/tmp/chart.png)

            MEDIA:/tmp/generated.png

            Inline prose MEDIA:not_a_block stays literal.

            ```
            MEDIA:/tmp/code_literal.png
            ```
        """.trimIndent()

        val blocks = parseMarkdownBlocks(rawMarkdown)
        val imageBlocks = blocks.filterIsInstance<MdBlockNode.ImageBlock>()
        assertEquals(2, imageBlocks.size)
        assertEquals("/tmp/chart.png", imageBlocks[0].source)
        assertEquals("Sales Chart", imageBlocks[0].alt)
        assertEquals("/tmp/generated.png", imageBlocks[1].source)

        val pngBytes = createPngBytes(20, 20)
        val pngBase64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        val svgDataUrl = "data:image/svg+xml;base64," +
            Base64.encodeToString("<svg/>".toByteArray(), Base64.NO_WRAP)

        // Verify AuthenticatedGatewayMediaLoader against MockWebServer and SVG fallback
        val proxyRequestedPaths = mutableListOf<String>()
        httpHandlerRef.set { req ->
            val path = req.path.orEmpty()
            when {
                path.startsWith("/api/media/proxy?") -> {
                    proxyRequestedPaths += path
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"data_url":"data:image/png;base64,$pngBase64"}""")
                }
                path.startsWith("/api/media?path=") &&
                    req.getHeader("Authorization") == "Bearer at_w6" -> {
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"data_url":"data:image/png;base64,$pngBase64"}""")
                }
                else -> MockResponse().setResponseCode(401)
            }
        }
        val realLoader = AuthenticatedGatewayMediaLoader(database.machineDao(), restClient)
        runBlocking {
            assertNotNull(realLoader.loadMedia("data:image/png;base64,$pngBase64"))
            assertNotNull(realLoader.loadMedia("/api/media?path=/tmp/remote.png"))
            assertNull(realLoader.loadMedia(svgDataUrl))
            // External cleartext http:// URL must be blocked even when primary machine opted into allowPrivateCleartext
            assertNull(realLoader.loadMedia("http://evil.thirdparty.test/secret.png"))
            assertTrue(proxyRequestedPaths.none { it.contains("evil.thirdparty.test") })
            // Same-origin paired host http:// URL is allowed when allowPrivateCleartext == true
            assertNotNull(realLoader.loadMedia("http://127.0.0.1:${server.port}/preview.png"))
            assertTrue(proxyRequestedPaths.any { it.contains("127.0.0.1") })
        }

        // Verify MarkdownContent renders CHAT_MEDIA_IMAGE_PREFIX and tapping opens lightbox with Share/Close
        val fakeLoader = GatewayMediaLoader { source ->
            val bitmap = android.graphics.Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            DecodedGatewayMedia(
                bitmap = bitmap.asImageBitmapCompat(),
                rawBytes = pngBytes,
                mime = "image/png",
            )
        }
        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                CompositionLocalProvider(LocalGatewayMediaLoader provides fakeLoader) {
                    MarkdownContent(
                        markdown = "![Result](/tmp/chart.png)",
                        onOpenUrl = {},
                    )
                }
            }
        }

        val imgNode = composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_IMAGE_PREFIX}md_0")
        awaitCondition("Remote image rendered in MarkdownContent") {
            runCatching { imgNode.assertIsDisplayed(); true }.getOrDefault(false)
        }
        imgNode.performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_SHARE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_CLOSE).assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX).assertDoesNotExist()
    }

    @Test
    fun generatedMediaLoadsViaGatewayFsReadDataUrlWhenMediaRootsReturn403() {
        val rawMarkdown = """
            MEDIA: /home/jason/projects/Hylo/logo_03.png

            MEDIA:"/tmp/my folder/concept 02.png"

            **MEDIA:/tmp/_draft_/bold_h.png**

            `MEDIA:file:///tmp/rendered%20sheet.png`

            Inline prose MEDIA:not_a_block stays literal.

            ```
            MEDIA:/tmp/code_literal.png
            ```
        """.trimIndent()

        val imageBlocks = parseMarkdownBlocks(rawMarkdown).filterIsInstance<MdBlockNode.ImageBlock>()
        assertEquals(4, imageBlocks.size)
        assertEquals("/home/jason/projects/Hylo/logo_03.png", imageBlocks[0].source)
        assertEquals("/tmp/my folder/concept 02.png", imageBlocks[1].source)
        assertEquals("/tmp/_draft_/bold_h.png", imageBlocks[2].source)
        assertEquals("file:///tmp/rendered%20sheet.png", imageBlocks[3].source)

        val pngBytes = createPngBytes(20, 20)
        val pngBase64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        val fsRequests = mutableListOf<String>()
        val legacyMediaRequests = mutableListOf<String>()

        httpHandlerRef.set { req ->
            val path = req.path.orEmpty()
            when {
                path.startsWith("/api/media?") -> {
                    legacyMediaRequests += path
                    if (path.contains("legacy_only.png")) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"data_url":"data:image/png;base64,$pngBase64"}""")
                    } else {
                        MockResponse()
                            .setResponseCode(403)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"detail":"Path outside media roots"}""")
                    }
                }
                path.startsWith("/api/fs/read-data-url?") &&
                    req.getHeader("Authorization") == "Bearer at_w6" -> {
                    fsRequests += path
                    when {
                        path.contains("legacy_only.png") -> MockResponse().setResponseCode(404)
                        path.contains("session_id=ephemeral-session") -> MockResponse()
                            .setResponseCode(404)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"detail":"Session not found"}""")
                        else -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"dataUrl":"data:image/png;base64,$pngBase64"}""")
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val realLoader = AuthenticatedGatewayMediaLoader(database.machineDao(), restClient)
        val designerScope = GatewayMediaScope(
            machineId = "m-w6",
            profile = "designer",
            sessionId = "sess-designer-1",
        )
        runBlocking {
            // Workspace/profile generated image loads via /api/fs/read-data-url even though /api/media returns 403
            assertNotNull(realLoader.loadMedia("/home/jason/projects/Hylo/logo_03.png", designerScope))
            assertTrue(
                fsRequests.any {
                    it.contains("profile=designer") && it.contains("session_id=sess-designer-1")
                },
            )
            // Local file:/// URI decodes and routes through /api/fs/read-data-url
            assertNotNull(realLoader.loadMedia("file:///tmp/rendered%20sheet.png", designerScope))
            // Unpersisted session_id 404 falls back to profile-only /api/fs/read-data-url
            assertNotNull(
                realLoader.loadMedia(
                    "/tmp/retry_without_session.png",
                    designerScope.copy(sessionId = "ephemeral-session"),
                ),
            )
            assertTrue(
                fsRequests.any {
                    it.contains("retry_without_session.png") &&
                        it.contains("profile=designer") &&
                        !it.contains("session_id=")
                },
            )
            // Explicit /api/media?path=... falls back to /api/fs/read-data-url when /api/media returns 403
            assertNotNull(realLoader.loadMedia("/api/media?path=/tmp/outside_roots.png", designerScope))
            // Older gateways without /api/fs/read-data-url still fall back to /api/media
            assertNotNull(realLoader.loadMedia("/home/u/.hermes/images/legacy_only.png", designerScope))
            assertTrue(legacyMediaRequests.any { it.contains("legacy_only.png") })
        }
    }

    @Test
    fun nonImageMediaAttachmentsParseAsFileCardsDownloadViaFallbacksAndRenderActions() {
        val rawMarkdown = """
            MEDIA:~/.hermes/cache/scratch/east_coast_weekend_getaways.xlsx

            MEDIA:"/tmp/my folder/Q1 Report.pdf"

            **MEDIA:/tmp/_draft_/summary.docx**

            `MEDIA:file:///tmp/export%20data.csv`

            MEDIA:/tmp/chart.png

            ![Budget Sheet](/tmp/budget_2027.xlsx)
        """.trimIndent()

        val blocks = groupConsecutiveImageBlocks(parseMarkdownBlocks(rawMarkdown))
        val fileBlocks = blocks.filterIsInstance<MdBlockNode.FileAttachmentBlock>()
        val imageBlocks = blocks.filterIsInstance<MdBlockNode.ImageBlock>()

        assertEquals(5, fileBlocks.size)
        assertEquals("~/.hermes/cache/scratch/east_coast_weekend_getaways.xlsx", fileBlocks[0].source)
        assertEquals("east_coast_weekend_getaways.xlsx", fileBlocks[0].label)
        assertEquals("/tmp/my folder/Q1 Report.pdf", fileBlocks[1].source)
        assertEquals("Q1 Report.pdf", fileBlocks[1].label)
        assertEquals("/tmp/_draft_/summary.docx", fileBlocks[2].source)
        assertEquals("summary.docx", fileBlocks[2].label)
        assertEquals("file:///tmp/export%20data.csv", fileBlocks[3].source)
        assertEquals("export data.csv", fileBlocks[3].label)
        assertEquals("/tmp/budget_2027.xlsx", fileBlocks[4].source)
        assertEquals("Budget Sheet", fileBlocks[4].label)

        assertEquals(1, imageBlocks.size)
        assertEquals("/tmp/chart.png", imageBlocks[0].source)

        val xlsxBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x06, 0x00)
        val xlsxBase64 = Base64.encodeToString(xlsxBytes, Base64.NO_WRAP)
        val csvBytes = "town,state\nPortland,ME\n".toByteArray()
        val csvBase64 = Base64.encodeToString(csvBytes, Base64.NO_WRAP)
        val downloadRequests = mutableListOf<String>()
        val dataUrlRequests = mutableListOf<String>()
        val managedRequests = mutableListOf<String>()

        httpHandlerRef.set { req ->
            val path = req.path.orEmpty()
            if (req.getHeader("Authorization") != "Bearer at_w6") {
                return@set MockResponse().setResponseCode(401)
            }
            when {
                path.startsWith("/api/fs/download?") -> {
                    downloadRequests += path
                    when {
                        path.contains("east_coast_weekend_getaways.xlsx") -> MockResponse()
                            .setResponseCode(200)
                            .setHeader(
                                "Content-Type",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            )
                            .setHeader(
                                "Content-Disposition",
                                """attachment; filename="east_coast_weekend_getaways.xlsx"""",
                            )
                            .setBody(okio.Buffer().write(xlsxBytes))
                        path.contains("spa_fallback.csv") -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/html; charset=utf-8")
                            .setBody("<!doctype html><html><body>SPA</body></html>")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
                path.startsWith("/api/fs/read-data-url?") -> {
                    dataUrlRequests += path
                    when {
                        path.contains("spa_fallback.csv") && path.contains("session_id=ephemeral") ->
                            MockResponse().setResponseCode(404)
                        path.contains("spa_fallback.csv") -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"dataUrl":"data:text/csv;base64,$csvBase64"}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
                path.startsWith("/api/files/download?") -> {
                    managedRequests += path
                    if (path.contains("managed_only.pdf")) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/pdf")
                            .setBody(okio.Buffer().write("%PDF-1.4".toByteArray()))
                    } else {
                        MockResponse().setResponseCode(404)
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val realLoader = AuthenticatedGatewayMediaLoader(database.machineDao(), restClient)
        val scope = GatewayMediaScope(machineId = "m-w6", profile = "default", sessionId = "sess-1")
        runBlocking {
            // 1. Primary streaming /api/fs/download succeeds for tilde .xlsx path
            val xlsxFile = realLoader.loadFile(
                "~/.hermes/cache/scratch/east_coast_weekend_getaways.xlsx",
                scope,
            )
            assertNotNull(xlsxFile)
            assertTrue(xlsxBytes.contentEquals(xlsxFile!!.rawBytes))
            assertEquals("east_coast_weekend_getaways.xlsx", xlsxFile.fileName)
            assertEquals(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                xlsxFile.mime,
            )

            // 2. Unexpected HTML SPA fallback from /api/fs/download falls back to /api/fs/read-data-url
            //    and drops ephemeral session_id on 404
            val csvFile = realLoader.loadFile(
                "file:///tmp/spa_fallback.csv",
                scope.copy(sessionId = "ephemeral"),
            )
            assertNotNull(csvFile)
            assertEquals("town,state\nPortland,ME\n", csvFile!!.rawBytes.decodeToString())
            assertEquals("text/csv", csvFile.mime)
            assertEquals("spa_fallback.csv", csvFile.fileName)
            assertTrue(dataUrlRequests.any { it.contains("spa_fallback.csv") && !it.contains("session_id=") })

            // 3. Falls back to /api/files/download when /api/fs/* returns 404
            val managedPdf = realLoader.loadFile("/workspace/managed_only.pdf", scope)
            assertNotNull(managedPdf)
            assertEquals("application/pdf", managedPdf!!.mime)
            assertTrue(managedRequests.any { it.contains("managed_only.pdf") })

            // 4. Inline non-image data URL decodes directly without network
            val inlineXlsx = realLoader.loadFile(
                "data:application/vnd.openxmlformats-officedocument.spreadsheetml.sheet;base64,$xlsxBase64",
                scope,
            )
            assertNotNull(inlineXlsx)
            assertTrue(xlsxBytes.contentEquals(inlineXlsx!!.rawBytes))
            assertEquals("attachment.xlsx", inlineXlsx.fileName)
        }

        // Verify Compose UI renders a file attachment card (not an image placeholder) and downloads on demand
        val fileLoadCalls = CopyOnWriteArrayList<String>()
        val fakeLoader = object : GatewayMediaLoader {
            override suspend fun loadMedia(source: String): DecodedGatewayMedia? = null
            override suspend fun loadFile(
                source: String,
                scope: GatewayMediaScope,
            ): DownloadedGatewayFile? {
                fileLoadCalls += source
                return DownloadedGatewayFile(
                    rawBytes = xlsxBytes,
                    mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    fileName = "east_coast_weekend_getaways.xlsx",
                )
            }
        }
        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                CompositionLocalProvider(LocalGatewayMediaLoader provides fakeLoader) {
                    MarkdownContent(
                        markdown = "MEDIA:~/.hermes/cache/scratch/east_coast_weekend_getaways.xlsx\n\nRe-attached from scratch.",
                        onOpenUrl = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FILE_CARD_PREFIX}md_0").assertIsDisplayed()
        composeTestRule.onNodeWithText("east_coast_weekend_getaways.xlsx").assertIsDisplayed()
        composeTestRule.onNodeWithText("XLSX · Tap to open").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FILE_SAVE_PREFIX}md_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FILE_SHARE_PREFIX}md_0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Generated media").assertDoesNotExist()
        assertTrue("Non-image file must download on demand, not eagerly on render", fileLoadCalls.isEmpty())

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FILE_SHARE_PREFIX}md_0").performClick()
        awaitCondition("On-demand file download triggered on tap") {
            fileLoadCalls.size == 1
        }
        assertEquals("~/.hermes/cache/scratch/east_coast_weekend_getaways.xlsx", fileLoadCalls.single())
    }

    private fun awaitCondition(
        label: String,
        timeoutMs: Long = 5_000L,
        predicate: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeTestRule.waitForIdle()
            if (predicate()) {
                composeTestRule.waitForIdle()
                return
            }
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for: $label", predicate())
    }

    private fun createJpegBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun createPngBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun Bitmap.asImageBitmapCompat() = this.asImageBitmap()

    @Test
    fun windowSecureGuard_refCountsOverlappingWindowsAndRedactsStateStrings() {
        val window = composeTestRule.activity.window
        val initiallySecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        assertFalse(initiallySecure)

        app.pixelmark.hylo.ui.common.WindowSecureGuard.acquire(window)
        assertEquals(1, app.pixelmark.hylo.ui.common.WindowSecureGuard.activeCountForTest(window))
        assertTrue((window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)

        app.pixelmark.hylo.ui.common.WindowSecureGuard.acquire(window)
        assertEquals(2, app.pixelmark.hylo.ui.common.WindowSecureGuard.activeCountForTest(window))
        app.pixelmark.hylo.ui.common.WindowSecureGuard.release(window)
        assertEquals(1, app.pixelmark.hylo.ui.common.WindowSecureGuard.activeCountForTest(window))
        assertTrue(
            "Releasing one overlapping guard must keep FLAG_SECURE active",
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        app.pixelmark.hylo.ui.common.WindowSecureGuard.release(window)
        assertEquals(0, app.pixelmark.hylo.ui.common.WindowSecureGuard.activeCountForTest(window))
        assertFalse(
            "Final release must clear FLAG_SECURE when window was not originally secure",
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        val hostStr = app.pixelmark.hylo.ui.host.HostControlUiState(
            revealedEnvValues = mapOf("OPENAI_API_KEY" to "sk-secret-value-123"),
        ).toString()
        assertFalse(hostStr.contains("sk-secret-value-123"))
        assertTrue(hostStr.contains("revealedEnvCount=1"))

        val routinesStr = app.pixelmark.hylo.ui.routines.RoutinesUiState(
            revealedTriggerSecret = "whsec_super_secret_987" to "https://hook.test",
        ).toString()
        assertFalse(routinesStr.contains("whsec_super_secret_987"))
        assertTrue(routinesStr.contains("hasRevealedTriggerSecret=true"))
    }
}
