package app.pixelmark.hylo.ui.chat

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingConnectionOperation
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.ConnectionAnswer
import app.pixelmark.hylo.core.protocol.ConnectionAnswerStatus
import app.pixelmark.hylo.core.protocol.ConnectionOperationTarget
import app.pixelmark.hylo.core.protocol.ConnectionSettleReasons
import app.pixelmark.hylo.core.protocol.ConnectionTargetActions
import app.pixelmark.hylo.core.protocol.ConnectionTargetEnvField
import app.pixelmark.hylo.core.protocol.ConnectionTargetKinds
import app.pixelmark.hylo.core.protocol.ConnectionTargetLaunch
import app.pixelmark.hylo.core.protocol.ConnectionTargetLaunchKinds
import app.pixelmark.hylo.core.protocol.ConnectionTargetStates
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class ConnectionApprovalCardTest {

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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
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
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ui","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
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
                    .setBody("""{"ticket":"wst_ui","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-ui",
                displayName = "UI Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            vault.saveSessionToken("m-ui", "tok_ui")
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        trackedSockets.forEach { runCatching { it.close(1000, "tearDown") } }
        collectorScope.cancel()
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun awaitCondition(desc: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if (predicate()) return
            Thread.sleep(10L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for: $desc", predicate())
    }

    @Test
    fun connectionOperationCard_rendersMcpLaunchEnforcesFlagSecureAndSubmitsEnvOnApprove() {
        val capturedAnswer = AtomicReference<ConnectionAnswer?>(null)
        val operation = PendingConnectionOperation(
            opId = "op-ui-1",
            machineId = "m-ui",
            sessionId = "sess-ui-1",
            seq = 1L,
            deadlineAtEpochSeconds = (System.currentTimeMillis() / 1_000L + 120L).toDouble(),
            timeoutSeconds = 120.0,
            targets = listOf(
                ConnectionOperationTarget(
                    name = "sharp-search",
                    kind = ConnectionTargetKinds.MCP,
                    action = ConnectionTargetActions.INSTALL,
                    state = ConnectionTargetStates.PENDING,
                    description = "Containerized search MCP",
                    launch = ConnectionTargetLaunch(
                        kind = ConnectionTargetLaunchKinds.STDIO,
                        target = "podman run -i --rm ghcr.io/example/sharp-search:latest",
                        env = listOf("SHARP_API_KEY"),
                        cwd = "/tmp",
                    ),
                    requiredEnv = listOf(
                        ConnectionTargetEnvField(
                            name = "SHARP_API_KEY",
                            required = true,
                            secret = true,
                            default = "",
                            prompt = "API key for Sharp Search",
                        ),
                    ),
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ServerRequestDeck(
                    inlineRequests = emptyList(),
                    inlineConnectionOperations = listOf(operation),
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondConnection = { _, answer -> capturedAnswer.set(answer) },
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CONNECTION_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("podman run -i --rm ghcr.io/example/sharp-search:latest").assertIsDisplayed()
        composeTestRule.onNodeWithText("cwd: /tmp").assertIsDisplayed()
        composeTestRule.onNodeWithText("env: SHARP_API_KEY").assertIsDisplayed()
        composeTestRule.onNodeWithText("FLAG_SECURE · SECRETS NEVER LOGGED").assertIsDisplayed()

        // Activity window must have FLAG_SECURE enabled while secret env field is rendered
        val windowFlags = composeTestRule.activity.window.attributes.flags
        assertTrue(
            "FLAG_SECURE must be active when secret required_env field is visible",
            (windowFlags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        // Approve button disabled until required secret field is filled
        val approveTag = "${ChatTestTags.CONNECTION_TARGET_APPROVE_PREFIX}sharp-search"
        composeTestRule.onNodeWithTag(approveTag).assertIsNotEnabled()

        composeTestRule.onNodeWithTag("${ChatTestTags.CONNECTION_ENV_INPUT_PREFIX}sharp-search_SHARP_API_KEY")
            .performScrollTo()
            .performTextInput("secret-token-123")
        composeTestRule.onNodeWithTag(approveTag)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeTestRule.waitForIdle()

        val answer = capturedAnswer.get()
        assertNotNull(answer)
        assertNull("Approve must not prematurely settle with continue", answer!!.settledBy)
        assertEquals(1, answer.targets.size)
        assertEquals("sharp-search", answer.targets[0].name)
        assertEquals(ConnectionAnswerStatus.APPROVED, answer.targets[0].status)
        assertEquals("secret-token-123", answer.targets[0].env?.get("SHARP_API_KEY"))

        // Tapping Dismiss/Continue sends settled_by="continue"
        composeTestRule.onNodeWithTag(ChatTestTags.CONNECTION_CONTINUE_BUTTON).performClick()
        composeTestRule.waitForIdle()
        val dismissAnswer = capturedAnswer.get()!!
        assertEquals(ConnectionSettleReasons.CONTINUE, dismissAnswer.settledBy)
        assertTrue(dismissAnswer.targets.isEmpty())
    }

    @Test
    fun connectionRequest_surfacesInChatThreadNeedsAttentionAndTapToOpenBackgroundNotification() {
        sessionEngine.connect("m-ui")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected && trackedSockets.isNotEmpty()
        }

        val chatVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val hubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        )
        val liveUpdateManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )
        liveUpdateManager.startObserving()
        liveUpdateManager.setAppInForeground(false)

        val c1 = collectorScope.launch { chatVm.uiState.collect {} }
        val c2 = collectorScope.launch { hubVm.uiState.collect {} }
        try {
            chatVm.openCreatedSession(
                machineId = "m-ui",
                profileName = "default",
                snapshot = CanonicalSnapshot(
                    sessionId = "sess-live-conn",
                    storedSessionId = "sess-live-conn",
                    running = true,
                    info = CanonicalSnapshotInfo(title = "MCP Install Thread"),
                ),
            )
            awaitCondition("chat opened") { chatVm.uiState.value.activeSessionId == "sess-live-conn" }

            // Emit connection.request with a secret required_env field
            val ws = trackedSockets.last()
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.request","session_id":"sess-live-conn","payload":{"op_id":"op-notif-1","seq":1,"deadline_at":1800000900.0,"timeout_seconds":120.0,"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"pending","required_env":[{"name":"API_SECRET","required":true,"secret":true,"default":""}],"launch":{"kind":"stdio","target":"podman run -i --rm sharp-search"}}]}}}""",
            )

            // 1. ChatThreadViewModel surfaces inlineConnectionOperations
            awaitCondition("inlineConnectionOperations populated") {
                chatVm.uiState.value.inlineConnectionOperations.singleOrNull()?.opId == "op-notif-1"
            }

            // 2. ChatsHubViewModel includes CONNECTION item in Needs Attention banner
            awaitCondition("Needs Attention banner includes connection op") {
                hubVm.uiState.value.attentionItems.any {
                    it.requestId == "conn:op-notif-1" &&
                        it.badgeLabel == "CONNECTION" &&
                        it.sessionId == "sess-live-conn"
                }
            }

            // 3. Background notification is strictly tap-to-open (0 action buttons, private visibility)
            val nm = context.getSystemService(NotificationManager::class.java)
            val shadowNm = Shadows.shadowOf(nm)
            val notifId = HyloLiveUpdateManager.connectionNotificationId("op-notif-1")
            awaitCondition("background connection notification posted") {
                shadowNm.getNotification(notifId) != null
            }
            val posted = shadowNm.getNotification(notifId)!!
            assertEquals(Notification.VISIBILITY_PRIVATE, posted.visibility)
            assertNotNull(posted.contentIntent)
            assertTrue("Connection alert must be tap-to-open only (no quick-approve actions)", posted.actions.isNullOrEmpty())

            // 4. Settlement clears inline card, Needs Attention item, and notification
            ws.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"connection.update","session_id":"sess-live-conn","payload":{"op_id":"op-notif-1","seq":2,"deadline_at":1800000900.0,"settled":true,"settled_at":1800000800.0,"settled_by":"all_resolved","owner":{"type":"session","session_id":"sess-live-conn"},"targets":[{"name":"sharp-search","kind":"mcp","action":"install","state":"connected","resolved":true}]}}}""",
            )
            awaitCondition("settlement cleared card, attention item, and notification") {
                chatVm.uiState.value.inlineConnectionOperations.isEmpty() &&
                    hubVm.uiState.value.attentionItems.none { it.requestId == "conn:op-notif-1" } &&
                    shadowNm.getNotification(notifId) == null
            }
        } finally {
            c1.cancel()
            c2.cancel()
            chatVm.viewModelScope.cancel()
            hubVm.viewModelScope.cancel()
        }
    }
}
