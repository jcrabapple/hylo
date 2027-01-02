package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.coil.HardenedCoilImageLoader
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingConnectionOperation
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.ApprovalChoice
import app.pixelmark.hylo.core.protocol.ApprovalKind
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.ConnectionOperationTarget
import app.pixelmark.hylo.core.protocol.ConnectionTargetActions
import app.pixelmark.hylo.core.protocol.ConnectionTargetEnvField
import app.pixelmark.hylo.core.protocol.ConnectionTargetKinds
import app.pixelmark.hylo.core.protocol.ConnectionTargetStates
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ReasoningEffortLadder
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.ValueResult
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.settings.AppSettingsTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckShell
import app.pixelmark.hylo.ui.shell.StudioDeckTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class Wave2ChatAndCardsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var engineScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var hardenedOkHttp: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var genUiRepository: GenUiBoardRepository
    private lateinit var genUiLivingRegistry: GenUiLivingBoardRegistry

    private val trackedServerSockets = CopyOnWriteArrayList<WebSocket>()
    private val mountedViewModels = CopyOnWriteArrayList<ViewModel>()
    private val receivedRpcFrames = CopyOnWriteArrayList<JsonObject>()
    private val receivedClientResponses = CopyOnWriteArrayList<JsonObject>()
    private val wsUpgradeEnabled = AtomicBoolean(true)
    private val customRpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)
    private val genUiBoardsById = java.util.concurrent.ConcurrentHashMap<String, String>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val prefsFile = File(tempFolder.newFolder("datastore"), "wave2_prefs.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)

        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        hardenedOkHttp = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = hardenedOkHttp,
            credentialVault = vault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = hardenedOkHttp,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
        sessionEngine = GatewaySessionEngine(
            okHttpClient = hardenedOkHttp,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 80L,
            maxBackoffMs = 150L,
            jitterFactorProvider = { 0.0 },
        )
        genUiRepository = GenUiBoardRepository(
            restClient = restClient,
            scope = engineScope,
        )
        genUiLivingRegistry = GenUiLivingBoardRegistry()

        installDefaultGatewayDispatcher()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedServerSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        for (vm in mountedViewModels) {
            vm.viewModelScope.cancel()
        }
        mountedViewModels.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        prefsScope.cancel()
        hardenedOkHttp.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.port}"

    private suspend fun seedPairedMachine(
        activeProfile: String = "coder",
    ): MachineEntity {
        val machine = MachineEntity(
            machineId = "machine-w2",
            displayName = "Aurora Bench",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = activeProfile,
            isPrimary = true,
            lastConnectedAtEpochMs = 1_797_280_000_000L,
            createdAtEpochMs = 1_797_270_000_000L,
        )
        database.machineDao().upsertAsPrimary(machine)
        vault.saveNativeTokens(
            machineId = machine.machineId,
            accessToken = "at_wave2_valid",
            refreshToken = "rt_wave2_valid",
            provider = "nous",
            userId = "jason",
        )
        database.agentProfileDao().upsertAll(
            listOf(
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "coder",
                    displayName = "Coder",
                    description = "Implementation engineer",
                    modelName = "claude-opus-4-6",
                    providerName = "anthropic",
                    seedColorArgb = HyloColorTokens.CopperSpark.toArgb(),
                    shapeId = "GEM",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_797_280_000_000L,
                ),
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "researcher",
                    displayName = "Researcher",
                    description = "Deep research specialist",
                    modelName = "gemini-3-pro",
                    providerName = "google",
                    seedColorArgb = HyloColorTokens.JadeCanopy.toArgb(),
                    shapeId = "CLOVER_4",
                    isActiveOnHost = false,
                    updatedAtEpochMs = 1_797_280_000_000L,
                ),
            ),
        )
        return machine
    }

    private fun installDefaultGatewayDispatcher() {
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedServerSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-w2"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                if (frame["method"] == null && (frame["result"] != null || frame["error"] != null)) {
                    receivedClientResponses.add(frame)
                    return
                }
                receivedRpcFrames.add(frame)

                val customHandler = customRpcHandlerRef.get()
                if (customHandler != null && customHandler.invoke(webSocket, frame)) {
                    return
                }

                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["approval","clarify","sudo","secret","vault.code","vault.unlock_prompt","vault.save_login"]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                        )
                    }
                    GatewayMethods.RUNTIME_DESCRIBE -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-w2","profile_id":"coder","authority_epoch":4,"capabilities":["sessions-v1"],"session_create":{"sources":["gui","webapp"],"parameters":["client"]}}}""",
                        )
                    }
                    GatewayMethods.PROFILES_LIST -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"coder","display_name":"Coder","is_default":true,"model":"claude-opus-4-6","provider":"anthropic"},{"name":"researcher","display_name":"Researcher","is_default":false,"model":"gemini-3-pro","provider":"google"}],"bot_mode_protocol":true,"install_id":"inst-w2"}}""",
                        )
                    }
                    GatewayMethods.SESSION_LIST -> {
                        val scope = frame["params"]?.jsonObject?.get("scope")?.jsonPrimitive?.content
                        val requestedProfile = frame["params"]?.jsonObject?.get("profile")?.jsonPrimitive?.content ?: "coder"
                        if (requestedProfile == "researcher") {
                            if (scope == "live") {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"scope":"live","sessions":[]}}""",
                                )
                            } else {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"scope":"stored","sessions":[{"session_id":"sess-researcher-1","id":"sess-researcher-1","title":"Researcher Literature Review","source":"gui","preview":"Synthesized papers","message_count":4,"running":false,"last_active_at":1797281500.0}]}}""",
                                )
                            }
                        } else if (scope == "live") {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"scope":"live","sessions":[{"session_id":"sess-live-1","id":"sess-live-1","title":"Active Build Loop","source":"gui","preview":"Running gradle checks","message_count":9,"running":true,"git_branch":"feat/wave2","last_active_at":1797283900.0}]}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"scope":"stored","sessions":[{"session_id":"sess-pinned-1","id":"sess-pinned-1","title":"Pinned Architecture","source":"local","preview":"Approved W2-D1..W2-D10","message_count":14,"running":false,"pinned":true,"git_branch":"main","last_active_at":1797282000.0},{"session_id":"sess-stored-2","id":"sess-stored-2","title":"Database Migration v2","source":"desktop","preview":"Exported 2.json schema","message_count":6,"running":false,"git_branch":"feat/room-v2","last_active_at":1797281000.0},{"session_id":"local-cron-99","id":"local-cron-99","title":"Mastodon Welcome Bot · Dec 14","source":"cron","preview":"Checked new signups","message_count":2,"running":false,"last_active_at":1797283800.0},{"session_id":"sess-discord-bot-1","id":"sess-discord-bot-1","title":"Discord Support Thread","source":"discord","preview":"Answered bot mention","message_count":3,"running":false,"last_active_at":1797283700.0}]}}""",
                            )
                        }
                    }
                    GatewayMethods.SESSION_CREATE -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-new-gui-1","stored_session_id":"sess-new-gui-1","messages":[],"message_count":0,"running":false,"authority_epoch":4,"replay_epoch":"ep-w2","last_sequence":1,"subscription_id":"sub-new-1","revision":1,"execution_generation":1,"pending":[],"prompts":[],"info":{"desktop_protocol":"hermes-gateway-v1","source":"gui","profile_name":"coder","title":"Fresh GUI Thread","model":"anthropic/claude-opus-4-6","context_length":200000}}}""",
                        )
                    }
                    GatewayMethods.SESSION_RESUME -> {
                        val sid = frame["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content ?: "sess-stored-2"
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","stored_session_id":"$sid","messages":[],"messages_omitted":true,"message_count":6,"running":false,"authority_epoch":4,"replay_epoch":"ep-w2","last_sequence":5,"subscription_id":"sub-res-1","revision":2,"execution_generation":2,"pending":[],"prompts":[],"info":{"desktop_protocol":"hermes-gateway-v1","source":"gui","profile_name":"coder","title":"Database Migration v2","model":"anthropic/claude-opus-4-6","context_length":200000}}}""",
                        )
                    }
                    GatewayMethods.SESSION_TRANSCRIPT -> {
                        val cursor = frame["params"]?.jsonObject?.get("cursor")?.jsonPrimitive?.content
                        if (cursor == "older-reset-cursor") {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-stored-2","reset":true,"rows":[{"row_kind":"compaction","compacted_messages":8,"row_id":1},{"row_kind":"message","role":"user","text":"Reset replacement user row","row_id":2},{"row_kind":"message","role":"assistant","text":"Reset replacement assistant reply","row_id":3}]}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-stored-2","next_cursor":"older-reset-cursor","reset":false,"rows":[{"row_kind":"message","role":"user","text":"Verify Room v1 to v2 migration","row_id":10},{"row_kind":"message","role":"assistant","text":"Migration 1 -> 2 verified cleanly.","row_id":11}]}}""",
                            )
                        }
                    }
                    GatewayMethods.PROMPT_SUBMIT -> {
                        val subId = frame["params"]?.jsonObject?.get("submission_id")?.jsonPrimitive?.content ?: "adm-1"
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"admission_id":"adm-$subId","status":"started","authority_epoch":4,"execution_generation":3,"user_row_id":42}}""",
                        )
                    }
                    GatewayMethods.IMAGE_ATTACH_BYTES -> {
                        val filename = frame["params"]?.jsonObject?.get("filename")?.jsonPrimitive?.content ?: "photo.jpg"
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"attached":true,"path":"uploads/$filename","name":"$filename","mime":"image/jpeg"}}""",
                        )
                    }
                    GatewayMethods.MODEL_OPTIONS -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"model":"claude-opus-4-6","provider":"anthropic","providers":[{"slug":"anthropic","name":"Anthropic","is_current":true,"authenticated":true,"featured_models":["claude-opus-4-6","claude-sonnet-4-6"],"models":["claude-opus-4-6","claude-sonnet-4-6"]},{"slug":"openrouter","name":"OpenRouter","is_current":false,"authenticated":true,"models":["google/gemini-3-pro"]}]}}""",
                        )
                    }
                    GatewayMethods.CONFIG_SET -> {
                        val key = frame["params"]?.jsonObject?.get("key")?.jsonPrimitive?.content.orEmpty()
                        if (key == "model") {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","error":{"code":4001,"message":"use_session_mutation_model","data":{"reason":"use_session_mutation_model"}}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"key":"$key","value":"ok"}}""",
                            )
                        }
                    }
                    GatewayMethods.SESSION_MUTATE -> {
                        val params = frame["params"]?.jsonObject
                        val sid = params?.get("session_id")?.jsonPrimitive?.content.orEmpty()
                        val op = params?.get("operation")?.jsonPrimitive?.content.orEmpty()
                        val expectedRev = params?.get("expected_revision")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                        val expectedGen = params?.get("expected_generation")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                        val payload = params?.get("payload")?.jsonObject
                        val model = payload?.get("model")?.jsonPrimitive?.content.orEmpty()
                        val provider = payload?.get("provider")?.jsonPrimitive?.content.orEmpty()
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"$op","revision":${expectedRev + 1},"execution_generation":${expectedGen + 1},"model":"$model","provider":"$provider"}}""",
                        )
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                runCatching { webSocket.close(code, reason) }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?').orEmpty()
                return when {
                    path == "/api/auth/ws-ticket" -> {
                        if (!wsUpgradeEnabled.get()) {
                            MockResponse().setResponseCode(503).setBody("""{"error":"offline"}""")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"ticket":"wst_w2_live","ttl_seconds":30}""")
                        }
                    }
                    path == "/api/ws" -> {
                        if (!wsUpgradeEnabled.get()) {
                            MockResponse().setResponseCode(503)
                        } else {
                            MockResponse()
                                .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                                .withWebSocketUpgrade(wsListener)
                        }
                    }
                    path.startsWith("/api/plugins/hermes-genui/blocks/") -> {
                        val tail = path.removePrefix("/api/plugins/hermes-genui/blocks/")
                        val blockId = tail.substringBefore('/')
                        val subRoute = tail.substringAfter('/', missingDelimiterValue = "")
                        when (subRoute) {
                            "" -> {
                                val body = genUiBoardsById[blockId]
                                if (body != null) {
                                    MockResponse()
                                        .setResponseCode(200)
                                        .setHeader("Content-Type", "application/json")
                                        .setBody(body)
                                } else {
                                    MockResponse().setResponseCode(404).setBody("""{"error":"not_found"}""")
                                }
                            }
                            "state" -> MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(if (request.method == "PUT") """{"ok":true}""" else """{"state":{}}""")
                            "versions" -> MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"versions":[{"version":1,"updated_at":1797283000.0}]}""")
                            "markdown" -> MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"markdown":"### Fallback Markdown"}""")
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                    path == "/img.png" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "image/png")
                        .setBody("PNG")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
    }

    /**
     * `W2-D5`: the outbox flush sends every pending row on the machine, whichever session is open.
     * A row the gateway refuses must hand its text and images back to its own session's draft.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun outbox_rejectedPromptForAnotherSessionReturnsToThatSessionsDraftWithItsAttachment() {
        wsUpgradeEnabled.set(false)
        runBlocking {
            seedPairedMachine()
            database.pendingSubmissionDao().enqueueIdempotent(
                PendingSubmissionEntity(
                    submissionId = "sub-other-session",
                    machineId = "machine-w2",
                    profileName = "coder",
                    sessionId = "sess-other-chat",
                    text = "Queued in another chat",
                    attachmentPathsJson = """[{"path":"uploads/chart.png","mime":"image/png"}]""",
                    queued = false,
                    status = PendingSubmissionStatus.PENDING,
                    createdAtEpochMs = 1L,
                ),
            )
        }
        assertNotNull(runBlocking { database.pendingSubmissionDao().getById("sub-other-session") })

        customRpcHandlerRef.set { ws, frame ->
            if (frame["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT) {
                val id = frame["id"]!!.jsonPrimitive.content
                ws.send("""{"jsonrpc":"2.0","id":"$id","error":{"code":-32000,"message":"Session locked by another run"}}""")
                true
            } else {
                false
            }
        }

        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()
        wsUpgradeEnabled.set(true)
        sessionEngine.connect("machine-w2", force = true)

        awaitCondition("rejected outbox row marked FAILED_NON_ADMITTED with a notice in the open thread") {
            runBlocking {
                database.pendingSubmissionDao().getById("sub-other-session")?.status == PendingSubmissionStatus.FAILED_NON_ADMITTED
            } &&
                chatThreadVm.uiState.value.statusNotice?.contains("another chat") == true
        }

        chatThreadVm.openExistingSession("machine-w2", "coder", "sess-other-chat")
        awaitCondition("the refused prompt is back in its own session's draft with its image") {
            !chatThreadVm.uiState.value.isLoadingTranscript &&
                chatThreadVm.uiState.value.activeSessionId == "sess-other-chat" &&
                chatThreadVm.uiState.value.draftText == "Queued in another chat" &&
                chatThreadVm.uiState.value.draftAttachments.size == 1 &&
                chatThreadVm.uiState.value.draftAttachments.single().remoteAttachment?.path == "uploads/chart.png"
        }
    }

    /** Moves the `Always` arming clock without waiting; starts at a non-zero value. */
    private val approvalArmClockNowMs = java.util.concurrent.atomic.AtomicLong(1_000L)

    private fun awaitCondition(
        description: String = "condition",
        timeoutMillis: Long = 6_000L,
        predicate: () -> Boolean,
    ) {
        try {
            composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                predicate()
            }
        } catch (err: Throwable) {
            throw AssertionError("Timed out waiting for $description", err)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    private fun mountStudioDeckWithWave2Chat(
        submissionIdProvider: () -> String = { java.util.UUID.randomUUID().toString() },
        autoTitleInitialGraceMs: Long = ChatThreadViewModel.DEFAULT_AUTO_TITLE_INITIAL_GRACE_MS,
        autoTitlePendingTimeoutMs: Long = ChatThreadViewModel.DEFAULT_AUTO_TITLE_PENDING_TIMEOUT_MS,
        linkPreviewFetcher: ChatLinkPreviewFetcher? = null,
    ): Triple<StudioDeckViewModel, ChatsHubViewModel, ChatThreadViewModel> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deckVm = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            gatewaySessionEngine = sessionEngine,
            credentialVault = vault,
            savedStateHandle = SavedStateHandle(),
        )
        val chatsHubVm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = genUiLivingRegistry,
        )
        val chatThreadVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepository,
            genUiLivingBoardRegistry = genUiLivingRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            submissionIdProvider = submissionIdProvider,
            autoTitleInitialGraceMs = autoTitleInitialGraceMs,
            autoTitlePendingTimeoutMs = autoTitlePendingTimeoutMs,
        )
        mountedViewModels.addAll(listOf(deckVm, chatsHubVm, chatThreadVm))

        composeTestRule.setContent {
            val deckState by deckVm.uiState.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalApprovalArmClock provides { approvalArmClockNowMs.get() },
                LocalChatLinkPreviewFetcher provides (linkPreviewFetcher ?: LocalChatLinkPreviewFetcher.current),
            ) {
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = deckState.resolvedPaletteSource,
                amoledBlack = deckState.preferences.amoledDark,
                calmerMotion = deckState.preferences.calmerMotion,
                animatePaletteTransition = false,
            ) {
                StudioDeckShell(
                    uiState = deckState,
                    onSelectDestination = deckVm::selectDestination,
                    onSelectAgentProfile = deckVm::selectAgentProfile,
                    onOpenAgentSwitcher = deckVm::openAgentSwitcher,
                    onDismissAgentSwitcher = deckVm::dismissAgentSwitcher,
                    onOpenAppearanceSheet = deckVm::openAppearanceSheet,
                    onDismissAppearanceSheet = deckVm::dismissAppearanceSheet,
                    onOpenMachineSheet = deckVm::openMachineDiagnosticsSheet,
                    onDismissMachineSheet = deckVm::dismissMachineDiagnosticsSheet,
                    onOpenSettings = deckVm::openSettings,
                    onDismissSettings = deckVm::dismissSettings,
                    onSelectPrimaryMachine = deckVm::switchPrimaryMachine,
                    onThemeModeChange = deckVm::setThemeMode,
                    onPaletteSourceChange = deckVm::setPaletteSource,
                    onAmoledDarkChange = deckVm::setAmoledDark,
                    onCalmerMotionChange = deckVm::setCalmerMotion,
                    onLinkPreviewsChange = deckVm::setLinkPreviewsEnabled,
                    onChatSettingsAction = deckVm::applyChatSettingsAction,
                    onReconnect = deckVm::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                    chatsHubViewModel = chatsHubVm,
                    chatThreadViewModel = chatThreadVm,
                )
            }
            }
        }
        return Triple(deckVm, chatsHubVm, chatThreadVm)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun compact360dp_chatsHubMergesLiveAndStoredRosterCreatesGuiNewChatHidesShortNavAndReturnsOnBack() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("merged live + stored roster in ChatsHubViewModel") {
            chatsHubVm.uiState.value.sessions.size == 4
        }

        // Compact roster shows ShortNavigationBar, PINNED strip, LIVE badge, and unsegmented rows
        composeTestRule.onNodeWithTag(StudioDeckTestTags.SHORT_NAV).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_PINNED_STRIP).assertIsDisplayed()
        composeTestRule.onNodeWithText("PINNED").assertIsDisplayed()
        composeTestRule.onNodeWithText("Active Build Loop").assertIsDisplayed()
        composeTestRule.onNodeWithText("LIVE").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_ROSTER_PANE).performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Database Migration v2").assertIsDisplayed()

        //Search filter narrows visible rows cleanly (advance mainClock past 180ms keystroke debounce)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_SEARCH_INPUT).performTextInput("room-v2")
        composeTestRule.mainClock.advanceTimeBy(250L)
        awaitCondition("search filter applied") {
            chatsHubVm.uiState.value.sessions.size == 1
        }
        assertEquals("sess-stored-2", chatsHubVm.uiState.value.sessions.single().sessionId)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_SEARCH_CLEAR).performClick()
        awaitCondition("search filter cleared") {
            chatsHubVm.uiState.value.sessions.size == 4
        }

        // Single primary FAB starts a new chat directly passing source="gui" + client=webapp/hylo (W2-D2);
        // redundant secondary bots FAB is removed in favor of the Teammates strip & Agent Switcher.
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT_AGENT)
            .assertDoesNotExist()

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT)
            .assertWidthIsAtLeast(56.dp)
            .assertHeightIsAtLeast(56.dp)
            .performClick()

        awaitCondition("new GUI session created and opened in Active Chat") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val createRpc = receivedRpcFrames.lastOrNull {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_CREATE
        }
        assertNotNull("Expected session.create JSON-RPC request", createRpc)
        val createParams = createRpc!!["params"]!!.jsonObject
        assertEquals("gui", createParams["source"]?.jsonPrimitive?.content)
        assertEquals("coder", createParams["profile"]?.jsonPrimitive?.content)
        val createClient = createParams["client"]?.jsonObject
        assertNotNull("session.create must include CanonicalClientIdentity", createClient)
        assertEquals("webapp", createClient?.get("kind")?.jsonPrimitive?.content)
        assertEquals("hylo", createClient?.get("name")?.jsonPrimitive?.content)

        // W2-D9: On compact (< 600dp), opening Active Chat hides ShortNavigationBar for 100% prose + Floating Composer Dock
        composeTestRule.onNodeWithTag(StudioDeckTestTags.SHORT_NAV).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_THREAD_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_COMPOSER_BAR).assertIsDisplayed()
        composeTestRule.onNodeWithText("Fresh GUI Thread").assertIsDisplayed()

        // Predictive back / top-bar back button closes Active Chat and restores ShortNavigationBar + Roster
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_BACK_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("returned to compact Chats roster") {
            !chatThreadVm.uiState.value.hasActiveSession
        }
        composeTestRule.onNodeWithTag(StudioDeckTestTags.SHORT_NAV).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_ROSTER_PANE).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    fun expanded840dp_rendersTwoPaneRoster360dpAndActiveChatInsideWideNavigationRailAndHonorsTranscriptReset() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("840dp roster loaded") {
            chatsHubVm.uiState.value.sessions.size == 4
        }

        // WideNavigationRail is shown; ShortNavigationBar is hidden; Two-Pane split renders Roster + Empty Stage
        composeTestRule.onNodeWithTag(StudioDeckTestTags.WIDE_RAIL).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.SHORT_NAV).assertDoesNotExist()

        val rosterBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHATS_ROSTER_PANE)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val emptyStageBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHATS_TWO_PANE_EMPTY_STAGE)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        composeTestRule.onNodeWithText("Select a thread").assertIsDisplayed()

        // Left Roster bench is 360.dp on >= 840.dp and sits cleanly to the left of the right Active Chat stage
        assertEquals(360f, rosterBounds.width, 1.5f)
        assertTrue(
            "Expected left roster (${rosterBounds.right}) beside right stage (${emptyStageBounds.left})",
            rosterBounds.right <= emptyStageBounds.left + 1.5f,
        )

        // Tap stored session row in left bench -> attaches in right pane while keeping left bench visible!
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHATS_SESSION_ROW_PREFIX}sess-stored-2")
            .performClick()

        awaitCondition("stored session attached and transcript loaded") {
            chatThreadVm.uiState.value.activeSessionId == "sess-stored-2" &&
                chatThreadVm.uiState.value.timeline.size == 2
        }

        // Verify session.resume passed omit_messages = true
        val resumeParams = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_RESUME
        }["params"]!!.jsonObject
        assertEquals("sess-stored-2", resumeParams["session_id"]?.jsonPrimitive?.content)
        assertEquals(true, resumeParams["omit_messages"]?.jsonPrimitive?.booleanOrNull)

        // Both panes stay visible side-by-side; Two-Pane top bar omits compact Back button
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_ROSTER_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_THREAD_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BACK_BUTTON).assertDoesNotExist()
        composeTestRule.onNodeWithText("Verify Room v1 to v2 migration").assertIsDisplayed()
        composeTestRule.onNodeWithText("Migration 1 -> 2 verified cleanly.").assertIsDisplayed()

        // Tap "Load older" -> mock returns reset=true + compaction row, replacing previous rows cleanly (W2-D3)
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_LOAD_OLDER_TRANSCRIPT_BUTTON)
            .performClick()

        awaitCondition("transcript reset=true applied with compaction divider") {
            chatThreadVm.uiState.value.timeline.any { it is TimelineItem.CompactionDivider }
        }
        composeTestRule.onNodeWithText("Context compacted").assertIsDisplayed()
        composeTestRule.onNodeWithText("Reset replacement assistant reply").assertIsDisplayed()
        composeTestRule.onNodeWithText("Verify Room v1 to v2 migration").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h1000dp")
    fun streamingAssistantTurn_rendersMarkdownActiveThenSettledWavyToolPillInlineGenUiBoardAndSubmitsFollowUpPrompt() {
        genUiBoardsById["7f3a09bc"] = """
            {
              "version": 1,
              "follow_ups": [
                {"label": "Compare Q4 latency", "run": "Compare Q4 p99 latency across regions"},
                {"label": "Unsafe slash", "run": "/wipe_workspace"}
              ],
              "blocks": [
                {"type": "heading", "text": "Cluster Throughput"},
                {"type": "kpis", "items": [
                  {"label": "Requests/sec", "value": "14.2k", "delta": "+18%"}
                ]},
                {"type": "checklist", "title": "Rollout", "items": ["Canary healthy"]}
              ]
            }
        """.trimIndent()

        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("socket connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }

        // Open new GUI session directly
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("active session sess-new-gui-1 open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val serverWs = trackedServerSockets.last()

        // 1. Stream message.start + reasoning + active tool.start -> verify Thinking & HyloWavyProgressBar
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"sess-new-gui-1","seq":2,"replay_epoch":"ep-w2","authority_epoch":4,"execution_generation":2,"payload":{"turn_id":"turn-genui-1"}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"reasoning.delta","session_id":"sess-new-gui-1","seq":3,"replay_epoch":"ep-w2","payload":{"text":"Inspecting regional telemetry..."}}}""",
        )
        awaitCondition("streaming reasoning header visible") {
            composeTestRule.onAllNodesWithText("Thinking...").fetchSemanticsNodes().isNotEmpty()
        }

        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"reasoning.available","session_id":"sess-new-gui-1","seq":4,"replay_epoch":"ep-w2","payload":{"text":"Inspecting regional telemetry..."}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"tool.start","session_id":"sess-new-gui-1","seq":5,"replay_epoch":"ep-w2","payload":{"tool_id":"tc-1","name":"show_blocks","preview":"title=Cluster Throughput"}}}""",
        )

        awaitCondition("active tool group pill with HyloWavyProgressBar rendered") {
            val turn = chatThreadVm.uiState.value.timeline.filterIsInstance<TimelineItem.AssistantTurn>().lastOrNull()
            val group = turn?.parts?.filterIsInstance<AssistantTurnPart.ToolGroup>()?.firstOrNull()
            group != null && group.runningCount == 1
        }
        val toolGroupPart = chatThreadVm.uiState.value.timeline
            .filterIsInstance<TimelineItem.AssistantTurn>()
            .single()
            .parts
            .filterIsInstance<AssistantTurnPart.ToolGroup>()
            .single()

        composeTestRule.onNodeWithText("Running show_blocks").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}${toolGroupPart.partId}")
            .assertIsDisplayed()

        // 2. Complete tool -> wavy bar MUST disappear and settle into "Used 1 tool" (Anti-Pattern #3)
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"tool.complete","session_id":"sess-new-gui-1","seq":6,"replay_epoch":"ep-w2","payload":{"tool_id":"tc-1","name":"show_blocks","duration_s":0.8,"summary":"Board 7f3a09bc ready"}}}""",
        )
        awaitCondition("tool group settled") {
            val turn = chatThreadVm.uiState.value.timeline.filterIsInstance<TimelineItem.AssistantTurn>().single()
            turn.parts.filterIsInstance<AssistantTurnPart.ToolGroup>().single().runningCount == 0
        }
        composeTestRule.onNodeWithText("Used 1 tool").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}${toolGroupPart.partId}")
            .assertDoesNotExist()

        // 3. Stream Markdown + inline ::blocks{id="7f3a09bc"} + session.usage + message.complete
        val markdownWithBoard = "### Telemetry Summary\\nHere is the live regional breakdown:\\n::blocks{id=\\\"7f3a09bc\\\"}\\nAll SLOs green."
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"sess-new-gui-1","seq":7,"replay_epoch":"ep-w2","payload":{"turn_id":"turn-genui-1","segment":0,"offset":0,"text":"$markdownWithBoard"}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.usage","session_id":"sess-new-gui-1","seq":8,"replay_epoch":"ep-w2","payload":{"model":"anthropic/claude-opus-4-6","context_tokens":84000,"context_length":200000,"prompt_tokens":80000,"completion_tokens":4000}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-new-gui-1","seq":9,"replay_epoch":"ep-w2","payload":{"text":"$markdownWithBoard","status":"complete"}}}""",
        )

        // Wait for GenUiBoardRepository to fetch /api/plugins/hermes-genui/blocks/7f3a09bc and mount inline!
        awaitCondition("inline GenUI board Cluster Throughput rendered") {
            composeTestRule.onAllNodesWithText("Cluster Throughput").fetchSemanticsNodes().isNotEmpty()
        }

        // Raw ::blocks tag is stripped; Markdown prose, composer context hairline ("84k · 42%"), and GenUI board are visible
        composeTestRule.onNodeWithText("::blocks", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Telemetry Summary").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cluster Throughput").assertIsDisplayed()
        composeTestRule.onNodeWithText("14.2k").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_USAGE_CHIP)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Context window usage 84k · 42%")

        // 4. Unsafe slash follow-up ("/wipe_workspace") MUST be stripped by GenUiSafetyFilter and never rendered
        composeTestRule.onNodeWithText("Unsafe slash").assertDoesNotExist()
        val submitsBefore = receivedRpcFrames.count {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT
        }

        // 5. Tap valid GenUI follow-up "Compare Q4 latency" -> dispatches real prompt.submit turn!
        composeTestRule
            .onNodeWithText("Compare Q4 latency")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("GenUI follow-up prompt.submit dispatched") {
            receivedRpcFrames.count { it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT } == submitsBefore + 1
        }
        val submitParams = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT
        }["params"]!!.jsonObject
        assertEquals("sess-new-gui-1", submitParams["session_id"]?.jsonPrimitive?.content)
        assertEquals("Compare Q4 p99 latency across regions", submitParams["text"]?.jsonPrimitive?.content)
        assertEquals(true, submitParams["clarify_batch"]?.jsonPrimitive?.booleanOrNull)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun crashDurableOutbox_persistsPendingSubmissionAcrossDisconnectAndRetriesWithExactSameSubmissionId() {
        runBlocking { seedPairedMachine() }
        val generatedIds = listOf("sub-durable-001", "sub-durable-002", "sub-durable-003")
        val idCursor = AtomicInteger(0)

        val (_, _, chatThreadVm) = mountStudioDeckWithWave2Chat(
            submissionIdProvider = { generatedIds[idCursor.getAndIncrement()] },
        )

        awaitCondition("connected before creating session") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session sess-new-gui-1 open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        // Take gateway offline BEFORE user taps Send
        wsUpgradeEnabled.set(false)
        sessionEngine.disconnect()
        awaitCondition("gateway disconnected") {
            sessionEngine.connectionState.value is ConnectionStatus.Disconnected
        }

        // User types a message in Floating M3E Composer Dock and taps Send while offline
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_COMPOSER_INPUT)
            .performTextInput("Ship Wave 2 release candidate")
        awaitCondition("draft updated in ViewModel") {
            chatThreadVm.uiState.value.draftText == "Ship Wave 2 release candidate"
        }
        composeTestRule
            .onNodeWithContentDescription("Send message")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        // Outbox persists PendingSubmissionEntity with exact "sub-durable-001" and renders optimistic capsule
        awaitCondition("pending outbox row stored in Room") {
            chatThreadVm.uiState.value.pendingOutbox.size == 1
        }
        assertEquals("", chatThreadVm.uiState.value.draftText)
        assertEquals("sub-durable-001", chatThreadVm.uiState.value.pendingOutbox.single().submissionId)
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}sub-durable-001")
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Waiting to reconnect").assertIsDisplayed()

        runBlocking {
            val dbRow = database.pendingSubmissionDao().getById("sub-durable-001")
            assertNotNull(dbRow)
            assertEquals(PendingSubmissionStatus.PENDING, dbRow?.status)
            assertEquals("Ship Wave 2 release candidate", dbRow?.text)
        }

        // Restore connectivity -> reconnect flushes outbox reusing EXACT "sub-durable-001" (never "sub-durable-002"!)
        wsUpgradeEnabled.set(true)
        sessionEngine.connect("machine-w2", force = true)

        awaitCondition("outbox flushed on reconnect and admitted to timeline") {
            chatThreadVm.uiState.value.pendingOutbox.isEmpty() &&
                chatThreadVm.uiState.value.timeline.any {
                    it is TimelineItem.UserMessage && it.text == "Ship Wave 2 release candidate"
                }
        }

        val submitFrames = receivedRpcFrames.filter {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT
        }
        assertEquals(1, submitFrames.size)
        val flushedParams = submitFrames.single()["params"]!!.jsonObject
        assertEquals(
            "Outbox retry MUST reuse original client-generated submission_id",
            "sub-durable-001",
            flushedParams["submission_id"]?.jsonPrimitive?.content,
        )
        assertEquals("Ship Wave 2 release candidate", flushedParams["text"]?.jsonPrimitive?.content)
        assertEquals(1, idCursor.get())

        runBlocking {
            assertEquals(null, database.pendingSubmissionDao().getById("sub-durable-001"))
        }

        // Settle the admitted turn so the session returns to idle ("Send message" mode)
        val reconnectedServerWs = trackedServerSockets.last()
        reconnectedServerWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-new-gui-1","seq":15,"replay_epoch":"ep-w2","payload":{"text":"Release candidate shipped.","status":"complete"}}}""",
        )
        awaitCondition("turn settled back to idle") {
            !chatThreadVm.uiState.value.isRunning
        }

        // Also verify definitive non-admission JSON-RPC error clears outbox row and restores user draft (W2-D5)
        customRpcHandlerRef.set { ws, frame ->
            if (frame["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT) {
                val id = frame["id"]!!.jsonPrimitive.content
                ws.send("""{"jsonrpc":"2.0","id":"$id","error":{"code":-32000,"message":"Session locked by another run"}}""")
                true
            } else {
                false
            }
        }

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_COMPOSER_INPUT)
            .performTextInput("Draft to restore on reject")
        awaitCondition("second draft ready") {
            chatThreadVm.uiState.value.draftText == "Draft to restore on reject"
        }
        composeTestRule.onNodeWithContentDescription("Send message").performClick()

        awaitCondition("non-admitted prompt restores draft and clears outbox") {
            chatThreadVm.uiState.value.pendingOutbox.isEmpty() &&
                chatThreadVm.uiState.value.draftText == "Draft to restore on reject" &&
                chatThreadVm.uiState.value.statusNotice == "Session locked by another run"
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun approvalCard_enforcesTwoStepAlwaysArmingGuardAndSupportsNetworkDenyReason() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val serverWs = trackedServerSockets.last()

        // 1. Push high-risk command approval -> test 2-step arming guard on Always!
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-ap-always","method":"approval","params":{"session_id":"sess-new-gui-1","request_id":"ap-1","kind":"command","command":"rm -rf build/tmp-cache","risk":"high","choices":["once","session","always","deny"]}}""",
        )

        awaitCondition("ApprovalCard displayed") {
            chatThreadVm.uiState.value.inlineServerRequests.size == 1
        }
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_APPROVAL_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("Approval needed").assertIsDisplayed()
        composeTestRule.onNodeWithText("HIGH RISK").assertIsDisplayed()
        composeTestRule.onNodeWithText("rm -rf build/tmp-cache").assertIsDisplayed()

        // First tap on Always MUST NOT send RPC response; MUST arm with "Tap again to save rule"!
        composeTestRule
            .onNodeWithTag(ChatTestTags.APPROVAL_BTN_ALWAYS)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            "First tap on Always must NEVER send an immediate approval response",
            receivedClientResponses.none { it["id"]?.jsonPrimitive?.content == "srq-ap-always" },
        )
        composeTestRule.onNodeWithText("Tap again to save rule").assertIsDisplayed()
        assertEquals(1, chatThreadVm.uiState.value.inlineServerRequests.size)

        // A tap inside the double-tap window after arming is ignored, not read as a confirmation
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_BTN_ALWAYS).performClick()
        composeTestRule.waitForIdle()
        assertTrue(
            "Tap within 400ms of arming must not approve",
            receivedClientResponses.none { it["id"]?.jsonPrimitive?.content == "srq-ap-always" },
        )
        composeTestRule.onNodeWithText("Tap again to save rule").assertIsDisplayed()

        // Deliberate second tap (after the double-tap window) sends {"choice":"always"} and clears the card
        approvalArmClockNowMs.addAndGet(1_000L)
        composeTestRule
            .onNodeWithTag(ChatTestTags.APPROVAL_BTN_ALWAYS)
            .performClick()

        awaitCondition("Always approval response delivered") {
            receivedClientResponses.any { it["id"]?.jsonPrimitive?.content == "srq-ap-always" } &&
                chatThreadVm.uiState.value.inlineServerRequests.isEmpty()
        }
        val alwaysReply = receivedClientResponses.single {
            it["id"]?.jsonPrimitive?.content == "srq-ap-always"
        }
        assertEquals("always", alwaysReply["result"]?.jsonObject?.get("choice")?.jsonPrimitive?.content)

        // 2. Push network approval -> verify optional deny reason submission
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-ap-net","method":"approval","params":{"session_id":"sess-new-gui-1","request_id":"ap-2","kind":"network","host":"untrusted.example.org:443","choices":["once","deny"]}}""",
        )
        awaitCondition("Network approval card displayed") {
            chatThreadVm.uiState.value.inlineServerRequests.size == 1
        }
        composeTestRule
            .onNodeWithTag(ChatTestTags.APPROVAL_DENY_REASON_INPUT)
            .performTextInput("External host blocked by policy")
        composeTestRule
            .onNodeWithTag(ChatTestTags.APPROVAL_BTN_DENY)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("Network deny response sent") {
            receivedClientResponses.any { it["id"]?.jsonPrimitive?.content == "srq-ap-net" }
        }
        val denyResult = receivedClientResponses.single {
            it["id"]?.jsonPrimitive?.content == "srq-ap-net"
        }["result"]!!.jsonObject
        assertEquals("deny", denyResult["choice"]?.jsonPrimitive?.content)
        assertEquals("External host blocked by policy", denyResult["reason"]?.jsonPrimitive?.content)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun clarifyCard_stepsMultiQuestionChipsAndCustomInputAndSubmitsCanonicalAnswers() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val serverWs = trackedServerSockets.last()
        serverWs.send(
            """
            {
              "jsonrpc": "2.0",
              "id": "srq-clarify-1",
              "method": "clarify",
              "params": {
                "session_id": "sess-new-gui-1",
                "questions": [
                  {"qid": "env", "question": "Target environment?", "choices": ["Staging", "Production"], "multi_select": false},
                  {"qid": "checks", "question": "Verification gates?", "choices": ["Unit tests", "Lint"], "multi_select": true}
                ]
              }
            }
            """.trimIndent(),
        )

        awaitCondition("ClarifyCard displayed") {
            chatThreadVm.uiState.value.inlineServerRequests.size == 1
        }
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CLARIFY_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("Agent question").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithText("Target environment?").assertIsDisplayed()

        // Step 1: Select single-choice "Staging" and tap "Next"
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CLARIFY_CHIP_PREFIX}env_0")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CLARIFY_NEXT_SUBMIT_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        // Step 2: Select both multi-select chips + custom "Other..." text and tap "Submit answers"
        composeTestRule.onNodeWithText("2 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithText("Verification gates?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CLARIFY_CHIP_PREFIX}checks_0").performClick()
        composeTestRule.onNodeWithTag("${ChatTestTags.CLARIFY_CHIP_PREFIX}checks_1").performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CLARIFY_OTHER_INPUT).performTextInput("APK size check")
        composeTestRule.onNodeWithTag(ChatTestTags.CLARIFY_NEXT_SUBMIT_BUTTON).performClick()

        awaitCondition("ClarifyResult delivered over /api/ws") {
            receivedClientResponses.any { it["id"]?.jsonPrimitive?.content == "srq-clarify-1" } &&
                chatThreadVm.uiState.value.inlineServerRequests.isEmpty()
        }

        val clarifyResult = receivedClientResponses.single {
            it["id"]?.jsonPrimitive?.content == "srq-clarify-1"
        }["result"]!!.jsonObject
        assertEquals("submitted", clarifyResult["outcome"]?.jsonPrimitive?.content)
        val answers = clarifyResult["answers"]!!.jsonObject
        assertEquals("Staging", answers["env"]?.jsonPrimitive?.content)
        assertEquals("Unit tests, Lint, APK size check", answers["checks"]?.jsonPrimitive?.content)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun secretVaultSheet_appliesFlagSecureOnOpenSubmitsRedactedCredentialsAndClearsFlagSecureOnCancelAndSubmit() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        // Baseline: FLAG_SECURE is NOT set before a secret/vault server_request arrives
        assertEquals(
            0,
            composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        val serverWs = trackedServerSockets.last()

        // 1. Push sudo request -> verify FLAG_SECURE set, then Cancel clears FLAG_SECURE reliably
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-sudo-1","method":"sudo","params":{"session_id":"sess-new-gui-1","command":"systemctl restart hermes-gateway"}}""",
        )
        awaitCondition("sudo SecretVaultSheet mounted") {
            chatThreadVm.uiState.value.activeSecretRequest?.id == "srq-sudo-1"
        }
        composeTestRule.onNodeWithText("FLAG_SECURE · NEVER LOGGED").assertIsDisplayed()
        assertTrue(
            "Expected FLAG_SECURE set while sudo SecretVaultSheet is open",
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        composeTestRule
            .onNodeWithTag(ChatTestTags.SECRET_VAULT_CANCEL_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("sudo SecretVaultSheet dismissed on Cancel") {
            chatThreadVm.uiState.value.activeSecretRequest == null &&
                receivedClientResponses.any { it["id"]?.jsonPrimitive?.content == "srq-sudo-1" }
        }
        assertEquals(
            "Expected FLAG_SECURE cleared immediately after cancelling SecretVaultSheet",
            0,
            composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )
        val sudoCancelReply = receivedClientResponses.single {
            it["id"]?.jsonPrimitive?.content == "srq-sudo-1"
        }
        assertNotNull("Cancelling sudo must send JSON-RPC error response", sudoCancelReply["error"])

        // 2. Push vault.save_login -> verify FLAG_SECURE re-applied, submit dual credentials, and verify cleanup + redaction
        serverWs.send(
            """{"jsonrpc":"2.0","id":"srq-vault-save-1","method":"vault.save_login","params":{"session_id":"sess-new-gui-1","site":"github.com","origin":"https://github.com"}}""",
        )
        awaitCondition("vault.save_login SecretVaultSheet mounted") {
            chatThreadVm.uiState.value.activeSecretRequest?.id == "srq-vault-save-1"
        }
        composeTestRule.onNodeWithText("Save host login").assertIsDisplayed()
        assertTrue(
            "Expected FLAG_SECURE re-applied for vault.save_login sheet",
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        composeTestRule
            .onNodeWithTag(ChatTestTags.SECRET_VAULT_PRIMARY_INPUT)
            .performTextInput("operator@snakepit.us")
        composeTestRule
            .onNodeWithTag(ChatTestTags.SECRET_VAULT_SECONDARY_INPUT)
            .performTextInput("ultra-secret-vault-pw-99")

        // Verify ValueResult redacts toString()
        val sampleValueResult = ValueResult(value = "ultra-secret-vault-pw-99")
        assertFalse(sampleValueResult.toString().contains("ultra-secret-vault-pw-99"))
        assertTrue(sampleValueResult.toString().contains("[REDACTED]"))

        composeTestRule
            .onNodeWithTag(ChatTestTags.SECRET_VAULT_SUBMIT_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("vault.save_login response delivered and sheet dismissed") {
            chatThreadVm.uiState.value.activeSecretRequest == null &&
                receivedClientResponses.any { it["id"]?.jsonPrimitive?.content == "srq-vault-save-1" }
        }
        assertEquals(
            "Expected FLAG_SECURE cleared after submitting SecretVaultSheet",
            0,
            composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        val saveReplyValue = receivedClientResponses.single {
            it["id"]?.jsonPrimitive?.content == "srq-vault-save-1"
        }["result"]!!.jsonObject["value"]!!.jsonPrimitive.content
        val decodedLogin = HyloJson.parseToJsonElement(saveReplyValue).jsonObject
        assertEquals("operator@snakepit.us", decodedLogin["identifier"]?.jsonPrimitive?.content)
        assertEquals("ultra-secret-vault-pw-99", decodedLogin["password"]?.jsonPrimitive?.content)
    }

    @Test
    fun hardenedCoilImageLoaderAndPhotoAttachmentEncoder_enforceCleartextPolicyDownscale2048pxAndRedactBase64() {
        // 1. Verify HardenedCoilImageLoader traverses Hylo's cleartext-enforcing OkHttpClient (D11, W2-D1, W2-D7)
        val allowPrivateCleartext = AtomicBoolean(false)
        val callFactory = HardenedCoilImageLoader.createCallFactory(
            sharedOkHttpClient = hardenedOkHttp,
            allowPrivateCleartextProvider = { allowPrivateCleartext.get() },
            pairedOriginProvider = { baseUrl().toHttpUrlOrNull() },
        )

        val privateHttpImageRequest = Request.Builder()
            .url("${baseUrl()}/img.png")
            .get()
            .build()

        // Default allowPrivateCleartext == false MUST block cleartext HTTP even to 127.0.0.1!
        try {
            callFactory.newCall(privateHttpImageRequest).execute().close()
            fail("Expected cleartext HTTP image fetch to fail closed when allowPrivateCleartext is false")
        } catch (_: IOException) {
            // Expected fail-closed rejection
        }

        // Opting into allowPrivateCleartext == true permits private/loopback HTTP image fetch
        allowPrivateCleartext.set(true)
        callFactory.newCall(privateHttpImageRequest).execute().use { response ->
            assertEquals(200, response.code)
        }

        // Public-IP cleartext HTTP MUST STILL fail closed even when allowPrivateCleartext == true!
        val publicHttpImageRequest = Request.Builder()
            .url("http://93.184.216.34/img.png")
            .get()
            .build()
        try {
            callFactory.newCall(publicHttpImageRequest).execute().close()
            fail("Expected public-IP cleartext HTTP image fetch to be blocked unconditionally")
        } catch (_: IOException) {
            // Expected unconditional rejection of public cleartext HTTP
        }

        // Cross-origin private/loopback HTTP & HTTPS MUST fail closed even when allowPrivateCleartext == true!
        val foreignCallFactory = HardenedCoilImageLoader.createCallFactory(
            sharedOkHttpClient = hardenedOkHttp,
            allowPrivateCleartextProvider = { true },
            pairedOriginProvider = { "https://gateway.example:8443".toHttpUrlOrNull() },
        )
        for (ssrfUrl in listOf(
            "${baseUrl()}/img.png",
            "https://127.0.0.1:${baseUrl().toHttpUrlOrNull()?.port ?: 8443}/img.png",
            "https://192.168.1.50/img.png",
        )) {
            try {
                foreignCallFactory.newCall(Request.Builder().url(ssrfUrl).get().build()).execute().close()
                fail("Expected cross-origin private image fetch to fail closed for $ssrfUrl")
            } catch (_: IOException) {
                // Expected PublicOnlyDns / third-party cleartext rejection
            }
        }

        // 2. Verify AndroidPhotoAttachmentEncoder downscales > 2048px images to <= 2048px and redacts base64 toString()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val oversizedFile = File(tempFolder.newFolder("photos"), "oversized_capture.jpg")
        val sourceBitmap = Bitmap.createBitmap(3000, 1500, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(42, 120, 210))
        }
        FileOutputStream(oversizedFile).use { out ->
            assertTrue(sourceBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
        }
        sourceBitmap.recycle()

        val oversizedContentUri = Uri.parse("content://com.example.gallery/photos/9001")
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            oversizedContentUri,
            ByteArrayInputStream(oversizedFile.readBytes()),
        )

        val encoder = AndroidPhotoAttachmentEncoder(context = context)
        val encoded = runBlocking {
            encoder.encode(oversizedContentUri)
        }

        assertEquals(2048, encoded.width)
        assertEquals(1024, encoded.height)
        assertEquals("image/jpeg", encoded.mime)
        assertEquals("jpg", encoded.ext)
        assertTrue(encoded.base64Data.isNotBlank())
        assertFalse(
            "EncodedPhotoAttachment.toString() must redact raw base64 payload",
            encoded.toString().contains(encoded.base64Data),
        )
        assertTrue(encoded.toString().contains("base64Data=[REDACTED]"))

        // 3. Verify N6 max input size cap rejects oversize files cleanly before Bitmap decoding
        val cappedEncoder = AndroidPhotoAttachmentEncoder(
            context = context,
            maxInputBytes = 1_024L,
        )
        val oversizeBytesFile = File(tempFolder.newFolder("oversize_bytes"), "too_big.jpg").apply {
            writeBytes(ByteArray(2_048) { 0x5A })
        }
        val oversizeContentUri = Uri.parse("content://com.example.gallery/photos/9002")
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            oversizeContentUri,
            ByteArrayInputStream(oversizeBytesFile.readBytes()),
        )
        try {
            runBlocking { cappedEncoder.encode(oversizeContentUri) }
            fail("Expected AndroidPhotoAttachmentEncoder to reject input exceeding maxInputBytes")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("larger than"))
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun attachPhotos_capsTotalDraftAttachmentsAtFourAcrossMultiplePicks() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val resolverShadow = Shadows.shadowOf(ApplicationProvider.getApplicationContext<Context>().contentResolver)
        val dir = tempFolder.newFolder("cap_photos")
        val uris = (1..6).map { index ->
            val file = File(dir, "pic_$index.jpg")
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
                eraseColor(AndroidColor.rgb(10 * index, 80, 140))
            }
            FileOutputStream(file).use { out ->
                assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG, 80, out))
            }
            bmp.recycle()
            val contentUri = Uri.parse("content://com.example.gallery/photos/910$index")
            resolverShadow.registerInputStream(contentUri, ByteArrayInputStream(file.readBytes()))
            contentUri
        }

        // First pick adds 3 images, second pick tries 3 more -> total caps strictly at 4
        chatThreadVm.attachPhotos(uris.take(3))
        awaitCondition("first 3 photos uploaded") {
            chatThreadVm.uiState.value.draftAttachments.size == 3 &&
                chatThreadVm.uiState.value.draftAttachments.all { !it.isUploading && it.remoteAttachment != null }
        }

        chatThreadVm.attachPhotos(uris.drop(3))
        awaitCondition("fourth photo uploaded and total capped at 4") {
            chatThreadVm.uiState.value.draftAttachments.size == ChatThreadViewModel.MAX_DRAFT_ATTACHMENTS &&
                chatThreadVm.uiState.value.draftAttachments.all { !it.isUploading && it.remoteAttachment != null }
        }

        // One more pick while already at cap -> rejected cleanly with status notice
        chatThreadVm.attachPhotos(listOf(uris.last()))
        awaitCondition("cap notice displayed") {
            chatThreadVm.uiState.value.statusNotice?.contains("at most 4 images") == true
        }
        assertEquals(ChatThreadViewModel.MAX_DRAFT_ATTACHMENTS, chatThreadVm.uiState.value.draftAttachments.size)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun chatsHub_hidesCronBotAndOtherProfileSessionsByDefaultAndRevealsViaFilterChips() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, _) = mountStudioDeckWithWave2Chat()

        awaitCondition("default roster shows interactive and tagged channel sessions for active profile") {
            chatsHubVm.uiState.value.sessions.size == 4
        }
        assertTrue(chatsHubVm.uiState.value.sessions.none { it.sessionId == "local-cron-99" })
        assertTrue(chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-discord-bot-1" })
        assertTrue(chatsHubVm.uiState.value.sessions.none { it.sessionId == "sess-researcher-1" })
        composeTestRule.onNodeWithText("Mastodon Welcome Bot · Dec 14").assertDoesNotExist()
        composeTestRule.onNodeWithText("Discord Support Thread").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_CHANNEL_BADGE_PREFIX}sess-discord-bot-1", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("Researcher Literature Review").assertDoesNotExist()

        // Enable Channels filter -> isolates external channel sessions only
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_CHANNELS).performClick()
        awaitCondition("channels-only filter isolates discord session") {
            chatsHubVm.uiState.value.sessions.map { it.sessionId } == listOf("sess-discord-bot-1")
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_CHANNELS).performClick()

        // Enable Cron filter -> cron run appears while other-profile rows stay hidden
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_CRON).performClick()
        awaitCondition("cron session visible after enabling Cron filter") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "local-cron-99" }
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_BOTS).assertDoesNotExist()

        // Enable Other profiles filter -> reveals sibling-profile sessions
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_OTHER_PROFILES).performClick()
        awaitCondition("other-profile sessions visible after enabling Other profiles filter") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-researcher-1" } &&
                chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-discord-bot-1" }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun activeChat_switchesSessionModelWithSessionFlagWithoutAlteringNewChatProfileDefault() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("new chat opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        // Open per-chat model picker from centered ActiveChatTopBar header
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("model options loaded into picker sheet") {
            chatThreadVm.uiState.value.modelProviders.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_STEP_OPEN_MODELS)
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_MODEL_PROVIDER_TOGGLE_PREFIX}openrouter")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}openrouter_google/gemini-3-pro")
            .performScrollTo()
            .performClick()

        awaitCondition("active chat switched to selected model") {
            chatThreadVm.uiState.value.modelLabel == "google/gemini-3-pro"
        }

        assertTrue(
            "Canonical gateway refuses config.set(key='model'); must never call config.set",
            receivedRpcFrames.none { it["method"]?.jsonPrimitive?.content == GatewayMethods.CONFIG_SET },
        )
        val mutateRpc = receivedRpcFrames.lastOrNull {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE
        }
        assertNotNull("Expected canonical session.mutate JSON-RPC call", mutateRpc)
        val mutateParams = mutateRpc!!["params"]!!.jsonObject
        assertEquals("sess-new-gui-1", mutateParams["session_id"]?.jsonPrimitive?.content)
        assertEquals("model", mutateParams["operation"]?.jsonPrimitive?.content)
        assertEquals("1", mutateParams["expected_revision"]?.jsonPrimitive?.content)
        assertEquals("1", mutateParams["expected_generation"]?.jsonPrimitive?.content)
        assertEquals("coder", mutateParams["profile"]?.jsonPrimitive?.content)
        assertTrue(
            "session.mutate must carry a non-blank request_id",
            !mutateParams["request_id"]?.jsonPrimitive?.content.isNullOrBlank(),
        )
        val mutatePayload = mutateParams["payload"]!!.jsonObject
        assertEquals("google/gemini-3-pro", mutatePayload["model"]?.jsonPrimitive?.content)
        assertEquals("openrouter", mutatePayload["provider"]?.jsonPrimitive?.content)

        // Starting another new chat MUST NOT pass any model/provider override -> inherits profile default
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BACK_BUTTON).performClick()
        awaitCondition("back on roster") { !chatThreadVm.uiState.value.hasActiveSession }
        val createsBefore = receivedRpcFrames.count {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_CREATE
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("second new chat created") {
            receivedRpcFrames.count { it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_CREATE } == createsBefore + 1
        }
        val latestCreateParams = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_CREATE
        }["params"]!!.jsonObject
        assertEquals("coder", latestCreateParams["profile"]?.jsonPrimitive?.content)
        assertTrue(
            "New chats must inherit the profile default model without sending a model override",
            latestCreateParams["model"] == null && latestCreateParams["provider"] == null,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun activeChat_modelMutationRetriesRevisionConflictAndHandlesConfirmToken() {
        runBlocking { seedPairedMachine() }
        val mutateAttempt = AtomicInteger(0)
        customRpcHandlerRef.set { webSocket, frame ->
            if (frame["method"]?.jsonPrimitive?.content != GatewayMethods.SESSION_MUTATE) {
                return@set false
            }
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject ?: return@set false
            val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
            val payload = params["payload"]?.jsonObject
            val confirm = payload?.get("confirm")?.jsonPrimitive?.content
            when (mutateAttempt.incrementAndGet()) {
                1 -> {
                    // Simulate stale revision; Hermes returns fresh fences on error.data
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4001,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":5,"execution_generation":3}}}""",
                    )
                }

                2 -> {
                    // Automatic retry with fresh fences hits selection guard -> returns bound confirm token
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"model","status":"confirmation_required","confirm_required":true,"confirm":"tok-sha256-abc","target_model":"google/gemini-3-pro","target_provider":"openrouter","confirm_message":"Confirm switching to google/gemini-3-pro"}}""",
                    )
                }

                else -> {
                    assertEquals("tok-sha256-abc", confirm)
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"model","revision":6,"execution_generation":4,"model":"google/gemini-3-pro","provider":"openrouter"}}""",
                    )
                }
            }
            true
        }

        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("new chat opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        chatThreadVm.selectSessionModel(modelId = "google/gemini-3-pro", providerSlug = "openrouter")

        awaitCondition("confirmation prompt surfaced after automatic revision_conflict retry") {
            chatThreadVm.uiState.value.pendingExpensiveModelConfirmation?.confirmToken == "tok-sha256-abc"
        }

        chatThreadVm.confirmPendingExpensiveModelSwitch()

        awaitCondition("model committed after confirming bound token") {
            chatThreadVm.uiState.value.modelLabel == "google/gemini-3-pro" &&
                chatThreadVm.uiState.value.pendingExpensiveModelConfirmation == null
        }

        val mutateCalls = receivedRpcFrames.filter {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE
        }
        assertEquals(3, mutateCalls.size)
        val firstParams = mutateCalls[0]["params"]!!.jsonObject
        val retryParams = mutateCalls[1]["params"]!!.jsonObject
        val confirmParams = mutateCalls[2]["params"]!!.jsonObject
        assertEquals("1", firstParams["expected_revision"]?.jsonPrimitive?.content)
        assertEquals("5", retryParams["expected_revision"]?.jsonPrimitive?.content)
        assertEquals("3", retryParams["expected_generation"]?.jsonPrimitive?.content)
        assertTrue(
            "Conflict retry must mint a fresh request_id",
            firstParams["request_id"]?.jsonPrimitive?.content != retryParams["request_id"]?.jsonPrimitive?.content,
        )
        assertEquals("5", confirmParams["expected_revision"]?.jsonPrimitive?.content)
        assertEquals("3", confirmParams["expected_generation"]?.jsonPrimitive?.content)
        assertEquals("tok-sha256-abc", confirmParams["payload"]!!.jsonObject["confirm"]?.jsonPrimitive?.content)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun activeChat_reasoningEffortPickerMutationsDeferredNoticeAndNoAutoWire() {
        runBlocking { seedPairedMachine() }
        customRpcHandlerRef.set { webSocket, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.MODEL_OPTIONS -> {
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"model":"claude-opus-4-6","provider":"anthropic","providers":[{"slug":"anthropic","name":"Anthropic","is_current":true,"authenticated":true,"featured_models":["claude-opus-4-6"],"models":["claude-opus-4-6"],"capabilities":{"claude-opus-4-6":{"reasoning":true,"can_disable_reasoning":false,"reasoning_efforts":["low","medium","high"]}}}]}}""",
                    )
                    true
                }

                GatewayMethods.SESSION_MUTATE -> {
                    val params = frame["params"]?.jsonObject ?: return@set false
                    val op = params["operation"]?.jsonPrimitive?.content
                    if (op != "reasoning") return@set false
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val expectedRev = params["expected_revision"]?.jsonPrimitive?.content?.toLongOrNull() ?: 1L
                    val expectedGen = params["expected_generation"]?.jsonPrimitive?.content?.toLongOrNull() ?: 1L
                    val effortElem = params["payload"]?.jsonObject?.get("effort")
                    if (effortElem == null || effortElem is JsonNull) {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"reasoning","revision":${expectedRev + 1},"execution_generation":$expectedGen,"effort":null}}""",
                        )
                    } else {
                        val effort = effortElem.jsonPrimitive.content
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"reasoning","status":"deferred","note":"Applies on next turn","revision":${expectedRev + 1},"execution_generation":$expectedGen,"effort":"$effort"}}""",
                        )
                    }
                    true
                }

                else -> false
            }
        }

        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("new chat opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON).performClick()
        awaitCondition("model options with capabilities loaded") {
            chatThreadVm.uiState.value.modelProviders.any { it.capabilities.isNotEmpty() }
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_REASONING_SECTION).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_REASONING_PICKER_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}none").assertDoesNotExist()

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}high").performClick()
        awaitCondition("reasoning effort updated with deferred notice") {
            chatThreadVm.uiState.value.reasoningEffort == "high" &&
                chatThreadVm.uiState.value.statusNotice == "Applies on next turn"
        }
        assertFalse(chatThreadVm.uiState.value.statusNoticeIsError)

        val setCall = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE &&
                it["params"]?.jsonObject?.get("operation")?.jsonPrimitive?.content == "reasoning"
        }
        assertEquals(
            "high",
            setCall["params"]!!.jsonObject["payload"]!!.jsonObject["effort"]!!.jsonPrimitive.content,
        )

        // Reset via Default item in the spinner dropdown -> sends JSON null
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_REASONING_PICKER_BUTTON).performClick()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}default").performClick()
        awaitCondition("reasoning effort reset to default") {
            chatThreadVm.uiState.value.reasoningEffort.isEmpty()
        }
        val resetCall = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE &&
                it["params"]?.jsonObject?.get("operation")?.jsonPrimitive?.content == "reasoning"
        }
        assertTrue(resetCall["params"]!!.jsonObject["payload"]!!.jsonObject["effort"] is JsonNull)

        // Rejects non-canonical "auto" without hitting wire
        val countBeforeAuto = receivedRpcFrames.size
        chatThreadVm.selectReasoningEffort("auto")
        assertEquals(countBeforeAuto, receivedRpcFrames.size)
        assertFalse(chatThreadVm.uiState.value.statusNoticeIsError)
        assertEquals("Use Default or a specific effort level.", chatThreadVm.uiState.value.statusNotice)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun activeChat_slashAutocompleteContextBreakdownCompactAndUndoConfirmation() {
        runBlocking { seedPairedMachine() }
        val compressCalled = AtomicBoolean(false)
        val undoCalled = AtomicBoolean(false)
        customRpcHandlerRef.set { webSocket, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.COMPLETE_SLASH -> {
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/btw","display":"/btw <question>","meta":"Ask a quick side question","kind":"command"}],"replace_from":0}}""",
                    )
                    true
                }

                GatewayMethods.SESSION_CONTEXT_BREAKDOWN -> {
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"categories":[{"id":"system","label":"System prompt","color":"#6246EA","tokens":1200}],"context_max":128000,"context_percent":12,"context_used":15360,"estimated_total":15360,"model":"claude-opus-4-6","context_files":[]}}""",
                    )
                    true
                }

                GatewayMethods.SESSION_MUTATE -> {
                    val params = frame["params"]?.jsonObject ?: return@set false
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val op = params["operation"]?.jsonPrimitive?.content
                    when (op) {
                        "compress" -> {
                            compressCalled.set(true)
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"compress","summary":"Compacted 6 messages"}}""",
                            )
                            true
                        }
                        "rewind" -> {
                            val targetMsgId = params["payload"]?.jsonObject?.get("target_message_id")?.jsonPrimitive?.content?.toLongOrNull()
                            assertEquals(10L, targetMsgId)
                            undoCalled.set(true)
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"rewind","rewound_count":2,"revision":3,"execution_generation":2}}""",
                            )
                            true
                        }
                        else -> false
                    }
                }

                else -> false
            }
        }

        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        // Only Cron & Other profiles filter chips exist (no Bots chip)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_CRON).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_OTHER_PROFILES).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_BOTS).assertDoesNotExist()

        awaitCondition("stored session appears on roster") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-stored-2" }
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_ROSTER_PANE).performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHATS_SESSION_ROW_PREFIX}sess-stored-2")
            .performClick()
        awaitCondition("stored chat and transcript opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-stored-2" &&
                chatThreadVm.uiState.value.timeline.isNotEmpty()
        }

        // Slash autocomplete card appears cleanly and inserts command
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_COMPOSER_INPUT).performTextInput("/bt")
        awaitCondition("slash suggestions loaded") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            chatThreadVm.uiState.value.slashSuggestions.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_SLASH_AUTOCOMPLETE_LIST).assertIsDisplayed()
        composeTestRule.onNodeWithText("/btw <question>").performClick()
        awaitCondition("slash suggestion applied to draft") {
            chatThreadVm.uiState.value.draftText == "/btw "
        }
        chatThreadVm.onDraftChanged("")

        // Context breakdown sheet + Compact confirmation AlertDialog
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.onNodeWithText("Context breakdown").performClick()
        awaitCondition("context breakdown loaded") {
            chatThreadVm.uiState.value.contextBreakdown != null
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_CONTEXT_BREAKDOWN_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_COMPACT_BUTTON).performClick()
        composeTestRule.onNodeWithText("Compact conversation context?").assertIsDisplayed()
        assertFalse("Compact RPC must wait for explicit dialog confirmation", compressCalled.get())
        composeTestRule.onNodeWithText("Compact").performClick()
        awaitCondition("compact RPC completed after confirmation") { compressCalled.get() }
        composeTestRule.onNodeWithText("Close").performClick()

        // Undo last turn requires confirmation AlertDialog
        awaitCondition("transcript ready for undo") {
            !chatThreadVm.uiState.value.isCompactingContext &&
                chatThreadVm.uiState.value.timeline.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.onNodeWithText("Undo last turn").performClick()
        composeTestRule.onNodeWithText("Undo last turn?").assertIsDisplayed()
        assertFalse("Undo RPC must wait for explicit dialog confirmation", undoCalled.get())
        composeTestRule.onNodeWithText("Undo turn").performClick()
        awaitCondition("undo RPC completed after confirmation") { undoCalled.get() }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun chatsHub_deleteArchiveRenameAndPinUseCanonicalSessionMutateWithConflictRetry() {
        runBlocking { seedPairedMachine() }
        val legacyDeleteFallbackActive = AtomicBoolean(false)
        val deleteMutateAttempts = AtomicInteger(0)
        val archiveMutateAttempts = AtomicInteger(0)
        val legacyDeleteCalled = AtomicBoolean(false)

        customRpcHandlerRef.set { webSocket, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject ?: return@set false
            when (method) {
                GatewayMethods.SESSION_MUTATE -> {
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val op = params["operation"]?.jsonPrimitive?.content.orEmpty()
                    val expectedRev = params["expected_revision"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                    val expectedGen = params["expected_generation"]?.jsonPrimitive?.content?.toLongOrNull()
                    val payload = params["payload"]?.jsonObject ?: kotlinx.serialization.json.JsonObject(emptyMap())
                    when (op) {
                        "delete" -> {
                            if (legacyDeleteFallbackActive.get()) {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"unknown method: session.mutate"}}""",
                                )
                                return@set true
                            }
                            if (sid == "sess-live-1") {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","error":{"code":4009,"message":"session_busy","data":{"reason":"session_busy"}}}""",
                                )
                                return@set true
                            }
                            val attempt = deleteMutateAttempts.incrementAndGet()
                            if (attempt == 1) {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","error":{"code":4001,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":4,"execution_generation":2}}}""",
                                )
                            } else {
                                assertEquals(4L, expectedRev)
                                assertEquals(2L, expectedGen)
                                assertTrue(payload.isEmpty())
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"delete","revision":5,"execution_generation":2,"deleted_ids":["$sid"]}}""",
                                )
                            }
                            true
                        }

                        "archive" -> {
                            assertEquals(true, payload["archived"]?.jsonPrimitive?.booleanOrNull)
                            if (archiveMutateAttempts.incrementAndGet() == 1) {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","error":{"code":4001,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":7}}}""",
                                )
                            } else {
                                assertEquals(7L, expectedRev)
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"archive","revision":8,"archived":true}}""",
                                )
                            }
                            true
                        }

                        "rename" -> {
                            val title = payload["title"]?.jsonPrimitive?.content.orEmpty()
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"rename","revision":9,"title":"$title"}}""",
                            )
                            true
                        }

                        "sidebar" -> {
                            val pinned = payload["pinned"]?.jsonPrimitive?.booleanOrNull == true
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"sidebar","revision":10,"pinned":$pinned}}""",
                            )
                            true
                        }

                        else -> false
                    }
                }

                GatewayMethods.SESSION_DELETE -> {
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    legacyDeleteCalled.set(true)
                    webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"deleted":"$sid"}}""")
                    true
                }

                else -> false
            }
        }

        val (_, chatsHubVm, _) = mountStudioDeckWithWave2Chat()
        awaitCondition("sessions loaded") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-stored-2" } &&
                chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-live-1" } &&
                chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-pinned-1" }
        }

        // 1. Canonical delete retries revision_conflict with fresh revision/generation & fresh request_id
        chatsHubVm.deleteSession(sessionId = "sess-stored-2", profileName = "coder")
        awaitCondition("sess-stored-2 removed cleanly after conflict retry") {
            chatsHubVm.uiState.value.sessions.none { it.sessionId == "sess-stored-2" } &&
                deleteMutateAttempts.get() == 2
        }
        assertEquals(null, chatsHubVm.uiState.value.statusNotice)
        assertFalse(legacyDeleteCalled.get())

        val deleteCalls = receivedRpcFrames.filter {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE &&
                it["params"]?.jsonObject?.get("operation")?.jsonPrimitive?.content == "delete" &&
                it["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content == "sess-stored-2"
        }
        assertEquals(2, deleteCalls.size)
        val firstDel = deleteCalls[0]["params"]!!.jsonObject
        val retryDel = deleteCalls[1]["params"]!!.jsonObject
        assertEquals("0", firstDel["expected_revision"]?.jsonPrimitive?.content)
        assertEquals("0", firstDel["expected_generation"]?.jsonPrimitive?.content)
        assertEquals("4", retryDel["expected_revision"]?.jsonPrimitive?.content)
        assertEquals("2", retryDel["expected_generation"]?.jsonPrimitive?.content)
        assertTrue(
            "Conflict retry must allocate a fresh request_id",
            firstDel["request_id"]?.jsonPrimitive?.content != retryDel["request_id"]?.jsonPrimitive?.content,
        )

        // 2. session_busy keeps local row intact and surfaces clear error banner
        chatsHubVm.deleteSession(sessionId = "sess-live-1", profileName = "coder")
        awaitCondition("session_busy statusNotice shown") {
            chatsHubVm.uiState.value.statusNotice == "Can't delete a chat while it is running. Stop the turn first."
        }
        assertTrue(chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-live-1" })

        // 3. rename, togglePin (sidebar), and archive use canonical session.mutate
        val pinnedSession = chatsHubVm.uiState.value.sessions.first { it.sessionId == "sess-pinned-1" }
        chatsHubVm.renameSession(sessionId = "sess-pinned-1", profileName = "coder", newTitle = "Renamed Architecture")
        chatsHubVm.togglePin(pinnedSession)
        awaitCondition("rename and sidebar RPCs observed") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE &&
                    it["params"]?.jsonObject?.get("operation")?.jsonPrimitive?.content == "rename"
            } && receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_MUTATE &&
                    it["params"]?.jsonObject?.get("operation")?.jsonPrimitive?.content == "sidebar"
            }
        }

        chatsHubVm.archiveSessionById(sessionId = "sess-live-1", profileName = "coder")
        awaitCondition("archive retried conflict and succeeded") {
            archiveMutateAttempts.get() == 2 &&
                chatsHubVm.uiState.value.sessions.none { it.sessionId == "sess-live-1" }
        }

        // 4. -32601 on session.mutate falls back cleanly to legacy session.delete
        legacyDeleteFallbackActive.set(true)
        chatsHubVm.deleteSession(sessionId = "sess-pinned-1", profileName = "coder")
        awaitCondition("legacy session.delete fallback removed sess-pinned-1") {
            legacyDeleteCalled.get() &&
                chatsHubVm.uiState.value.sessions.none { it.sessionId == "sess-pinned-1" }
        }
        assertEquals(null, chatsHubVm.uiState.value.statusNotice)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun autoSessionTitle_serverImmediateAndPendingAndFallbackUpdateLiveChatHeaderAndRoom() {
        runBlocking { seedPairedMachine() }
        val mode = AtomicReference("immediate")
        val renameCalls = CopyOnWriteArrayList<JsonObject>()

        customRpcHandlerRef.set { webSocket, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject ?: return@set false
            when (method) {
                GatewayMethods.SESSION_CREATE -> {
                    val createdId = when (mode.get()) {
                        "immediate" -> "sess-auto-1"
                        "pending" -> "sess-auto-2"
                        else -> "sess-auto-3"
                    }
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$createdId","stored_session_id":"$createdId","messages":[],"message_count":0,"running":false,"authority_epoch":4,"replay_epoch":"ep-w2","last_sequence":1,"subscription_id":"sub-$createdId","revision":1,"execution_generation":1,"pending":[],"prompts":[],"info":{"desktop_protocol":"hermes-gateway-v1","source":"gui","profile_name":"coder","title":"","model":"anthropic/claude-opus-4-6"}}}""",
                    )
                    true
                }

                GatewayMethods.SESSION_TITLE -> {
                    val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                    val suppliedTitle = (params["title"] as? JsonPrimitive)?.contentOrNull
                    if (suppliedTitle == null) {
                        when (mode.get()) {
                            "immediate" -> {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"title":"Quantum Fourier Transform","session_key":"coder:$sid","pending":false}}""",
                                )
                            }
                            "pending" -> {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","result":{"title":"","session_key":"coder:$sid","pending":true}}""",
                                )
                            }
                            else -> {
                                webSocket.send(
                                    """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"unknown method: session.title"}}""",
                                )
                            }
                        }
                    } else {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"title":"$suppliedTitle","session_key":"coder:$sid","pending":false}}""",
                        )
                    }
                    true
                }

                GatewayMethods.SESSION_MUTATE -> {
                    if (params["operation"]?.jsonPrimitive?.content == "rename") {
                        renameCalls.add(params)
                        val sid = params["session_id"]?.jsonPrimitive?.content.orEmpty()
                        val title = params["payload"]?.jsonObject?.get("title")?.jsonPrimitive?.content.orEmpty()
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"$sid","operation":"rename","revision":2,"title":"$title"}}""",
                        )
                        true
                    } else {
                        false
                    }
                }

                else -> false
            }
        }

        val (_, _, chatThreadVm) = mountStudioDeckWithWave2Chat(
            autoTitleInitialGraceMs = 20L,
            autoTitlePendingTimeoutMs = 1_500L,
        )
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        val serverWs = trackedServerSockets.first()

        // 1. Immediate server session.title(title=null) updates live header and Room
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("sess-auto-1 opened untitled") {
            chatThreadVm.uiState.value.activeSessionId == "sess-auto-1" &&
                chatThreadVm.uiState.value.sessionTitle == "New chat"
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TOPBAR_PROVIDER_BUTTON, useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("New chat").assertIsDisplayed()

        chatThreadVm.onDraftChanged("Explain quantum Fourier transform clearly")
        chatThreadVm.sendPrompt()
        awaitCondition("prompt submitted on sess-auto-1") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT &&
                    it["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content == "sess-auto-1"
            } && chatThreadVm.uiState.value.timeline.any { it is TimelineItem.UserMessage }
        }
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-auto-1","seq":2,"replay_epoch":"ep-w2","payload":{"text":"Here is an overview.","status":"complete"}}}""",
        )
        awaitCondition("server immediate auto-title applied to live header") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            chatThreadVm.uiState.value.sessionTitle == "Quantum Fourier Transform"
        }
        composeTestRule.onNodeWithText("Quantum Fourier Transform").assertIsDisplayed()
        val stored1 = runBlocking { database.sessionSummaryDao().getSession("machine-w2", "coder", "sess-auto-1") }
        assertEquals("Quantum Fourier Transform", stored1?.title)

        // 2. Pending response -> async GatewayEvent.SessionTitle matched via session_key updates live header
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BACK_BUTTON).performClick()
        mode.set("pending")
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("sess-auto-2 opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-auto-2"
        }
        chatThreadVm.onDraftChanged("Compare vector databases")
        chatThreadVm.sendPrompt()
        awaitCondition("prompt submitted on sess-auto-2") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT &&
                    it["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content == "sess-auto-2"
            } && chatThreadVm.uiState.value.timeline.any { it is TimelineItem.UserMessage }
        }
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-auto-2","seq":3,"replay_epoch":"ep-w2","payload":{"text":"Comparison complete.","status":"complete"}}}""",
        )
        awaitCondition("session.title pending RPC observed for sess-auto-2") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.SESSION_TITLE &&
                    it["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content == "sess-auto-2" &&
                    it["params"]?.jsonObject?.get("title").let { el -> el == null || el is JsonNull }
            }
        }
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.title","seq":4,"replay_epoch":"ep-w2","payload":{"session_key":"coder:sess-auto-2","title":"Vector Database Guide"}}}""",
        )
        awaitCondition("async GatewayEvent.SessionTitle applied via session_key") {
            chatThreadVm.uiState.value.sessionTitle == "Vector Database Guide"
        }
        composeTestRule.onNodeWithText("Vector Database Guide").assertIsDisplayed()
        val stored2 = runBlocking { database.sessionSummaryDao().getSession("machine-w2", "coder", "sess-auto-2") }
        assertEquals("Vector Database Guide", stored2?.title)

        // 3. Unsupported session.title (-32601) -> fallback title from first prompt updates live header & persists via session.mutate
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BACK_BUTTON).performClick()
        mode.set("fallback")
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("sess-auto-3 opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-auto-3"
        }
        chatThreadVm.onDraftChanged("Please design an offline sync engine")
        chatThreadVm.sendPrompt()
        awaitCondition("prompt submitted on sess-auto-3") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT &&
                    it["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content == "sess-auto-3"
            } && chatThreadVm.uiState.value.timeline.any { it is TimelineItem.UserMessage }
        }
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-auto-3","seq":5,"replay_epoch":"ep-w2","payload":{"text":"Here is the architecture.","status":"complete"}}}""",
        )
        awaitCondition("fallback auto-title applied and persisted via session.mutate") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            chatThreadVm.uiState.value.sessionTitle == "Design an offline sync engine" &&
                renameCalls.any { it["session_id"]?.jsonPrimitive?.content == "sess-auto-3" }
        }
        composeTestRule.onNodeWithText("Design an offline sync engine").assertIsDisplayed()
        val stored3 = runBlocking { database.sessionSummaryDao().getSession("machine-w2", "coder", "sess-auto-3") }
        assertEquals("Design an offline sync engine", stored3?.title)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun autoSessionTitle_manualRenameNotOverwrittenAndSessionUpdatedHeaderSyncs() {
        runBlocking { seedPairedMachine() }
        val serverTitleCalls = AtomicInteger(0)
        customRpcHandlerRef.set { webSocket, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject ?: return@set false
            when (method) {
                GatewayMethods.SESSION_CREATE -> {
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-manual-1","stored_session_id":"sess-manual-1","messages":[],"message_count":0,"running":false,"authority_epoch":4,"replay_epoch":"ep-w2","last_sequence":1,"subscription_id":"sub-manual","revision":1,"execution_generation":1,"pending":[],"prompts":[],"info":{"desktop_protocol":"hermes-gateway-v1","source":"gui","profile_name":"coder","title":"","model":"anthropic/claude-opus-4-6"}}}""",
                    )
                    true
                }
                GatewayMethods.SESSION_TITLE -> {
                    serverTitleCalls.incrementAndGet()
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"title":"Server Auto Title","pending":false}}""",
                    )
                    true
                }
                else -> false
            }
        }

        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat(
            autoTitleInitialGraceMs = 20L,
            autoTitlePendingTimeoutMs = 200L,
        )
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        val serverWs = trackedServerSockets.first()

        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("sess-manual-1 opened") {
            chatThreadVm.uiState.value.activeSessionId == "sess-manual-1"
        }
        chatThreadVm.updateLocalTitle("Custom User Title")
        chatThreadVm.onDraftChanged("Summarize Rust lifetimes")
        chatThreadVm.sendPrompt()
        awaitCondition("prompt submitted") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.PROMPT_SUBMIT &&
                    it["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content == "sess-manual-1"
            }
        }
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-manual-1","seq":2,"replay_epoch":"ep-w2","payload":{"text":"Lifetimes ensure references remain valid.","status":"complete"}}}""",
        )
        composeTestRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(80))
        assertEquals(0, serverTitleCalls.get())
        assertEquals("Custom User Title", chatThreadVm.uiState.value.sessionTitle)
        composeTestRule.onNodeWithText("Custom User Title").assertIsDisplayed()

        // Roster rename syncing via Room also updates the live header when not overridden
        chatsHubVm.renameSession("sess-manual-1", "coder", "Hub Synced Header")
        chatThreadVm.updateLocalTitle("Hub Synced Header")
        awaitCondition("live header updated to Hub Synced Header") {
            chatThreadVm.uiState.value.sessionTitle == "Hub Synced Header"
        }
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"session.updated","session_id":"sess-manual-1","seq":3,"replay_epoch":"ep-w2","payload":{"title":"Gateway Updated Header"}}}""",
        )
        awaitCondition("session.updated title synced to live header") {
            chatThreadVm.uiState.value.sessionTitle == "Gateway Updated Header"
        }
        composeTestRule.onNodeWithText("Gateway Updated Header").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun sentUserMessage_appearsBeforeStreamingTurnWhenMessageStartArrivesFirstAndAcrossTranscriptReload() {
        runBlocking { seedPairedMachine() }
        val heldPromptSubmit = AtomicReference<Triple<WebSocket, String, String>?>(null)
        val submitCount = AtomicInteger(0)
        val promptReleased = AtomicBoolean(false)
        val transcriptReloadCount = AtomicInteger(0)

        customRpcHandlerRef.set { webSocket, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            val params = frame["params"]?.jsonObject
            when (method) {
                GatewayMethods.CLIENT_HELLO -> {
                    if (promptReleased.get()) {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"ok":true,"capabilities":[]},"skin_etag":"w2-etag","per_session_replay":[{"session_id":"sess-race-rt-1","events":[],"latest_seq":5,"replay_epoch":"ep-w2-reset","snapshot_required":true,"truncated":false}],"open_requests":[]}}""",
                        )
                        true
                    } else {
                        false
                    }
                }

                GatewayMethods.SESSION_CREATE -> {
                    webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-race-rt-1","stored_session_id":"sess-race-stored-1","messages":[],"message_count":0,"running":false,"authority_epoch":4,"replay_epoch":"ep-w2","last_sequence":1,"subscription_id":"sub-race-1","revision":1,"execution_generation":1,"pending":[],"prompts":[],"info":{"desktop_protocol":"hermes-gateway-v1","source":"gui","profile_name":"coder","title":"Race Reproduction","model":"anthropic/claude-opus-4-6","context_length":200000}}}""",
                    )
                    true
                }

                GatewayMethods.PROMPT_SUBMIT -> {
                    val subId = params?.get("submission_id")?.jsonPrimitive?.content ?: "adm-race"
                    submitCount.incrementAndGet()
                    heldPromptSubmit.set(Triple(webSocket, id, subId))
                    true
                }

                GatewayMethods.SESSION_RESUME -> {
                    val sid = params?.get("session_id")?.jsonPrimitive?.content.orEmpty()
                    if (sid == "sess-race-rt-1" || sid == "sess-race-stored-1") {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-race-rt-1","stored_session_id":"sess-race-stored-1","messages":[],"messages_omitted":true,"message_count":0,"running":true,"authority_epoch":5,"replay_epoch":"ep-w2","last_sequence":5,"subscription_id":"sub-race-2","revision":2,"execution_generation":2,"pending":[],"prompts":[],"info":{"desktop_protocol":"hermes-gateway-v1","source":"gui","profile_name":"coder","title":"Race Reproduction","model":"anthropic/claude-opus-4-6","context_length":200000}}}""",
                        )
                        true
                    } else {
                        false
                    }
                }

                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val sid = params?.get("session_id")?.jsonPrimitive?.content.orEmpty()
                    if (sid == "sess-race-rt-1" || sid == "sess-race-stored-1") {
                        if (promptReleased.get()) {
                            transcriptReloadCount.incrementAndGet()
                        }
                        // Gateway has not persisted the brand-new turn to transcript yet
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-race-rt-1","reset":false,"rows":[]}}""",
                        )
                        true
                    } else {
                        false
                    }
                }

                else -> false
            }
        }

        val subIdCounter = AtomicInteger(0)
        val (_, _, chatThreadVm) = mountStudioDeckWithWave2Chat(
            submissionIdProvider = { "sub-race-00${subIdCounter.incrementAndGet()}" },
        )

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session sess-race-rt-1 open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-race-rt-1"
        }

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_COMPOSER_INPUT)
            .performTextInput("Explain why user message vanished")
        composeTestRule
            .onNodeWithContentDescription("Send message")
            .performClick()

        awaitCondition("prompt.submit frame arrived at server while response is held") {
            heldPromptSubmit.get() != null
        }

        // Server streams message.start (no display_text) + delta BEFORE prompt.submit resolves
        val serverWs = trackedServerSockets.last()
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"sess-race-rt-1","seq":2,"replay_epoch":"ep-w2","authority_epoch":4,"execution_generation":2,"payload":{"turn_id":"turn-race-1"}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"sess-race-rt-1","seq":3,"replay_epoch":"ep-w2","payload":{"turn_id":"turn-race-1","segment":0,"offset":0,"text":"Here is the answer."}}}""",
        )

        awaitCondition("user message rendered immediately above streaming assistant turn") {
            val timeline = chatThreadVm.uiState.value.timeline
            val userIdx = timeline.indexOfFirst {
                it is TimelineItem.UserMessage && it.text == "Explain why user message vanished"
            }
            val turnIdx = timeline.indexOfFirst {
                it is TimelineItem.AssistantTurn && it.turnId == "turn-race-1"
            }
            val hasDeltaText = (timeline.getOrNull(turnIdx) as? TimelineItem.AssistantTurn)
                ?.parts
                ?.filterIsInstance<AssistantTurnPart.ProseSegment>()
                ?.any { it.rawText.contains("Here is the answer.") } == true
            userIdx >= 0 && turnIdx > userIdx && hasDeltaText
        }
        composeTestRule.onNodeWithText("Explain why user message vanished").assertIsDisplayed()
        composeTestRule.onNodeWithText("Here is the answer.").assertIsDisplayed()

        // Resolve held prompt.submit using stored_session_id alias -> updates metadata without duplicating
        val (submitWs, rpcId, subId) = heldPromptSubmit.get()!!
        promptReleased.set(true)
        submitWs.send(
            """{"jsonrpc":"2.0","id":"$rpcId","result":{"admission_id":"adm-$subId","status":"started","authority_epoch":4,"execution_generation":2,"user_row_id":77,"session_id":"sess-race-stored-1"}}""",
        )

        awaitCondition("admitted prompt metadata merged without duplicate") {
            val timeline = chatThreadVm.uiState.value.timeline
            val userMsgs = timeline.filterIsInstance<TimelineItem.UserMessage>()
            chatThreadVm.uiState.value.pendingOutbox.isEmpty() &&
                userMsgs.size == 1 &&
                userMsgs.single().rowId == 77L
        }
        val postAdmitTimeline = chatThreadVm.uiState.value.timeline
        assertTrue(
            postAdmitTimeline.indexOfFirst { it is TimelineItem.UserMessage } <
                postAdmitTimeline.indexOfFirst { it is TimelineItem.AssistantTurn },
        )

        // Force disconnect + reconnect -> gateway snapshot/transcript still omits fresh turn; user message must remain!
        sessionEngine.disconnect()
        awaitCondition("disconnected before snapshot reload") {
            sessionEngine.connectionState.value is ConnectionStatus.Disconnected
        }
        sessionEngine.connect("machine-w2", force = true)

        awaitCondition("reconnected and snapshot/transcript reloaded") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                transcriptReloadCount.get() >= 1
        }
        composeTestRule.waitForIdle()

        val afterReloadTimeline = chatThreadVm.uiState.value.timeline
        val userIdxAfterReload = afterReloadTimeline.indexOfFirst {
            it is TimelineItem.UserMessage && it.text == "Explain why user message vanished"
        }
        val turnIdxAfterReload = afterReloadTimeline.indexOfFirst {
            it is TimelineItem.AssistantTurn
        }
        assertEquals(1, afterReloadTimeline.count { it is TimelineItem.UserMessage })
        assertTrue(userIdxAfterReload >= 0 && turnIdxAfterReload > userIdxAfterReload)
        composeTestRule.onNodeWithText("Explain why user message vanished").assertIsDisplayed()
        composeTestRule.onNodeWithText("Here is the answer.").assertIsDisplayed()

        // Complete turn 1 and send the exact same text again -> must append a distinct second UserMessage
        val reconnectedWs = trackedServerSockets.last()
        reconnectedWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-race-rt-1","seq":6,"replay_epoch":"ep-w2","payload":{"turn_id":"turn-race-1","text":"Here is the answer.","status":"complete"}}}""",
        )
        awaitCondition("turn 1 settled before repeat prompt") {
            !chatThreadVm.uiState.value.isRunning
        }

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_COMPOSER_INPUT)
            .performTextInput("Explain why user message vanished")
        composeTestRule
            .onNodeWithContentDescription("Send message")
            .performClick()

        awaitCondition("second prompt.submit arrived while held") {
            submitCount.get() == 2 && heldPromptSubmit.get()?.third == "sub-race-002"
        }

        reconnectedWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"sess-race-rt-1","seq":7,"replay_epoch":"ep-w2","authority_epoch":5,"execution_generation":3,"payload":{"turn_id":"turn-race-2"}}}""",
        )
        awaitCondition("repeated identical user prompt rendered for turn 2") {
            chatThreadVm.uiState.value.timeline.count {
                it is TimelineItem.UserMessage && it.text == "Explain why user message vanished"
            } == 2
        }

        val (submitWs2, rpcId2, subId2) = heldPromptSubmit.get()!!
        submitWs2.send(
            """{"jsonrpc":"2.0","id":"$rpcId2","result":{"admission_id":"adm-$subId2","status":"started","authority_epoch":5,"execution_generation":3,"user_row_id":78,"session_id":"sess-race-rt-1"}}""",
        )
        awaitCondition("second prompt admitted without extra duplicate") {
            chatThreadVm.uiState.value.pendingOutbox.isEmpty() &&
                chatThreadVm.uiState.value.timeline.count {
                    it is TimelineItem.UserMessage && it.text == "Explain why user message vanished"
                } == 2
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun linkPreviews_toggleInSettingsControlsChatPreviewCardVisibility() {
        runBlocking { seedPairedMachine() }
        val fetchCount = AtomicInteger(0)
        val fakeFetcher = object : ChatLinkPreviewFetcher {
            override suspend fun fetchPreview(url: String): LinkPreviewMetadata? {
                fetchCount.incrementAndGet()
                return if (url == "https://kotlinlang.org/docs/compose.html") {
                    LinkPreviewMetadata(
                        url = url,
                        domain = "kotlinlang.org",
                        title = "Jetpack Compose Docs",
                        description = "Modern declarative UI toolkit for Android.",
                        siteName = "Kotlin",
                    )
                } else {
                    null
                }
            }
        }

        val (deckVm, _, chatThreadVm) = mountStudioDeckWithWave2Chat(
            linkPreviewFetcher = fakeFetcher,
        )

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session sess-new-gui-1 open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val serverWs = trackedServerSockets.last()
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.start","session_id":"sess-new-gui-1","seq":2,"replay_epoch":"ep-w2","authority_epoch":4,"execution_generation":2,"payload":{"turn_id":"turn-link-1"}}}""",
        )
        serverWs.send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"message.complete","session_id":"sess-new-gui-1","seq":3,"replay_epoch":"ep-w2","payload":{"turn_id":"turn-link-1","text":"Read https://kotlinlang.org/docs/compose.html for details.","status":"complete"}}}""",
        )

        awaitCondition("link preview card rendered") {
            composeTestRule.onAllNodesWithText("Jetpack Compose Docs").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(fetchCount.get() >= 1)
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Jetpack Compose Docs").assertIsDisplayed()

        // Toggle link previews OFF via AppSettingsScreen -> Chat
        composeTestRule.runOnIdle { deckVm.openSettings() }
        awaitCondition("app settings screen visible") {
            runCatching {
                composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        composeTestRule
            .onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW).performClick()
        awaitCondition("chat settings screen visible") {
            runCatching {
                composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        composeTestRule
            .onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH))
        composeTestRule
            .onNodeWithTag(HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("linkPreviewsEnabled persisted as false") {
            !deckVm.uiState.value.preferences.linkPreviewsEnabled
        }
        composeTestRule.runOnIdle { deckVm.dismissSettings() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertDoesNotExist()
        composeTestRule.onNodeWithText("Jetpack Compose Docs").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun uxAccessibilityAndArchiveUndo_exposesCustomActionsRenamesFromTitleAndUndoesArchive() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("sessions loaded in chats hub") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-pinned-1" }
        }

        // A1: Session row exposes TalkBack CustomAccessibilityActions for Pin/Rename/Archive/Delete
        val rowNode = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHATS_SESSION_ROW_PREFIX}sess-pinned-1")
            .fetchSemanticsNode()
        val actionLabels = rowNode.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
            .map { it.label }
        assertTrue(actionLabels.containsAll(listOf("Unpin", "Rename", "Archive", "Delete")))

        // E2: Invoking Archive via accessibility action shows Undo snackbar and Archived filter chip
        composeTestRule.runOnIdle {
            rowNode.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
                .first { it.label == "Archive" }
                .action()
        }
        awaitCondition("archive undo snackbar shown") {
            composeTestRule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Undo").performClick()
        awaitCondition("archived session restored via Undo") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-pinned-1" }
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_ARCHIVED).assertIsDisplayed().performClick()
        awaitCondition("archived filter toggled") {
            chatsHubVm.uiState.value.showArchivedSessions
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FILTER_ARCHIVED).performClick()

        // C3: ActiveChatTopBar separates Title (Rename) from Model/Thinking pill (Model Picker)
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("new chat open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }
        val providerBtnNode = composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_TOPBAR_PROVIDER_BUTTON, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertEquals(
            "Model and thinking",
            providerBtnNode.config[androidx.compose.ui.semantics.SemanticsActions.OnClick].label,
        )
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TITLE_BUTTON).assertDoesNotExist()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_TOPBAR_PROVIDER_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        awaitCondition("model picker opened from provider button") {
            composeTestRule.onAllNodesWithText("Model for this chat").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun chatsHub_longPressSessionOpensCenteredDialogMenu() {
        runBlocking { seedPairedMachine() }
        val (_, chatsHubVm, _) = mountStudioDeckWithWave2Chat()

        awaitCondition("sessions loaded in chats hub") {
            chatsHubVm.uiState.value.sessions.any { it.sessionId == "sess-pinned-1" }
        }

        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHATS_SESSION_ROW_PREFIX}sess-pinned-1")
            .performTouchInput { longClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(isDialog()).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_SESSION_CONTEXT_MENU).assertIsDisplayed()
        composeTestRule.onNodeWithText("Unpin").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rename").assertIsDisplayed()
        composeTestRule.onNodeWithText("Archive").assertIsDisplayed()
        composeTestRule.onNodeWithText("Delete").assertIsDisplayed()

        // Invoke Unpin from centered menu and verify menu dismisses and session unpins
        composeTestRule.onNodeWithText("Unpin").performClick()
        awaitCondition("session unpinned from centered context menu") {
            chatsHubVm.uiState.value.sessions.firstOrNull { it.sessionId == "sess-pinned-1" }?.isPinned == false
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_SESSION_CONTEXT_MENU).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun serverRequestDeck_minimizesAndExpandsClarifyCardWhilePreservingDraftAnswers() {
        runBlocking { seedPairedMachine() }
        val (_, _, chatThreadVm) = mountStudioDeckWithWave2Chat()

        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                trackedServerSockets.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT).performClick()
        awaitCondition("session open") {
            chatThreadVm.uiState.value.activeSessionId == "sess-new-gui-1"
        }

        val serverWs = trackedServerSockets.last()
        serverWs.send(
            """
            {
              "jsonrpc": "2.0",
              "id": "srq-clarify-min",
              "method": "clarify",
              "params": {
                "session_id": "sess-new-gui-1",
                "questions": [
                  {"qid": "env", "question": "Target environment?", "choices": ["Staging", "Production"], "multi_select": false},
                  {"qid": "checks", "question": "Verification gates?", "choices": ["Unit tests", "Lint"], "multi_select": true}
                ]
              }
            }
            """.trimIndent(),
        )

        awaitCondition("ClarifyCard displayed") {
            chatThreadVm.uiState.value.inlineServerRequests.size == 1
        }
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CLARIFY_CARD).assertIsDisplayed()

        // Step 1: pick "Staging" and advance to step 2
        composeTestRule.onNodeWithTag("${ChatTestTags.CLARIFY_CHIP_PREFIX}env_0").performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CLARIFY_NEXT_SUBMIT_BUTTON).performClick()
        composeTestRule.waitForIdle()

        // Step 2: pick "Unit tests" and type custom text
        composeTestRule.onNodeWithText("2 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CLARIFY_CHIP_PREFIX}checks_0").performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CLARIFY_OTHER_INPUT).performTextInput("APK size check")

        // Minimize into compact pill without cancelling the request
        composeTestRule
            .onNodeWithTag(ChatTestTags.SERVER_REQ_MINIMIZE_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CLARIFY_CARD).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).assertIsDisplayed()
        composeTestRule.onNodeWithText("Agent question").assertIsDisplayed()
        composeTestRule.onNodeWithText("Verification gates?").assertIsDisplayed()
        assertTrue(
            "Minimizing ClarifyCard must not send a cancelled response",
            receivedClientResponses.none { it["id"]?.jsonPrimitive?.content == "srq-clarify-min" },
        )

        // Expand pill and verify step index + previous answers are preserved on submit
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CLARIFY_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("2 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithText("Verification gates?").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CLARIFY_NEXT_SUBMIT_BUTTON).performClick()

        awaitCondition("ClarifyResult delivered after minimize/expand") {
            receivedClientResponses.any { it["id"]?.jsonPrimitive?.content == "srq-clarify-min" } &&
                chatThreadVm.uiState.value.inlineServerRequests.isEmpty()
        }

        val clarifyResult = receivedClientResponses.single {
            it["id"]?.jsonPrimitive?.content == "srq-clarify-min"
        }["result"]!!.jsonObject
        assertEquals("submitted", clarifyResult["outcome"]?.jsonPrimitive?.content)
        val answers = clarifyResult["answers"]!!.jsonObject
        assertEquals("Staging", answers["env"]?.jsonPrimitive?.content)
        assertEquals("Unit tests, APK size check", answers["checks"]?.jsonPrimitive?.content)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun serverRequestDeck_minimizesApprovalCardResetsAlwaysArmingPreservesDenyReasonAndAutoExpandsOnNewFrontRequest() {
        val highRiskCmd = PendingServerRequest(
            id = "req-high-risk",
            rawId = JsonPrimitive("req-high-risk"),
            machineId = "m1",
            method = "approval",
            sessionId = "sess-1",
            receivedAtEpochMs = 1_797_280_000_000L,
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "ap-high",
                    kind = ApprovalKind.COMMAND,
                    command = "rm -rf /var/lib/hermes/snapshots/staging-2026-*",
                    risk = "high",
                    choices = listOf(
                        ApprovalChoice.ONCE,
                        ApprovalChoice.SESSION,
                        ApprovalChoice.ALWAYS,
                        ApprovalChoice.DENY,
                    ),
                ),
            ),
        )
        val networkApproval = PendingServerRequest(
            id = "req-network",
            rawId = JsonPrimitive("req-network"),
            machineId = "m1",
            method = "approval",
            sessionId = "sess-1",
            receivedAtEpochMs = 1_797_280_001_000L,
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "ap-net",
                    kind = ApprovalKind.NETWORK,
                    host = "api.example.org:443",
                    choices = listOf(ApprovalChoice.ONCE, ApprovalChoice.DENY),
                ),
            ),
        )

        var requestsState by mutableStateOf(listOf(highRiskCmd, networkApproval))
        val capturedResults = CopyOnWriteArrayList<Pair<String, ApprovalResult>>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ServerRequestDeck(
                    inlineRequests = requestsState,
                    onRespondApproval = { id, result -> capturedResults.add(id to result) },
                    onRespondClarify = { _, _ -> },
                )
            }
        }

        // Arm Always, then minimize: pill shows HIGH RISK + 1 / 2 queue counter
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_BTN_ALWAYS).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Tap again to save rule").assertIsDisplayed()

        composeTestRule
            .onNodeWithTag(ChatTestTags.SERVER_REQ_MINIMIZE_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_APPROVAL_CARD).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).assertIsDisplayed()
        composeTestRule.onNodeWithText("Approval needed").assertIsDisplayed()
        composeTestRule.onNodeWithText("HIGH RISK").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 / 2").assertIsDisplayed()

        // Expand pill: alwaysArmed must be reset for safety
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_APPROVAL_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("Tap again to save rule").assertDoesNotExist()

        // Collapse again, then advance queue to new front request -> must auto-expand!
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_MINIMIZE_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).assertIsDisplayed()

        composeTestRule.runOnUiThread {
            requestsState = listOf(networkApproval)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_APPROVAL_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("api.example.org:443").assertIsDisplayed()

        // Typed deny reason must survive minimize/expand round-trip
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_DENY_REASON_INPUT).performTextInput("Blocked by policy")
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_MINIMIZE_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_BTN_DENY).performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, capturedResults.size)
        assertEquals("req-network", capturedResults.single().first)
        assertEquals(ApprovalChoice.DENY, capturedResults.single().second.choice)
        assertEquals("Blocked by policy", capturedResults.single().second.reason)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun serverRequestDeck_connectionOperationCardOmitsMinimizeWhenHasSecretFieldsAndAllowsWhenNonSecret() {
        val secretOp = PendingConnectionOperation(
            opId = "op-secret",
            machineId = "m1",
            sessionId = "sess-1",
            seq = 1L,
            deadlineAtEpochSeconds = (System.currentTimeMillis() / 1_000L + 120L).toDouble(),
            targets = listOf(
                ConnectionOperationTarget(
                    name = "secret-mcp",
                    kind = ConnectionTargetKinds.MCP,
                    action = ConnectionTargetActions.INSTALL,
                    state = ConnectionTargetStates.PENDING,
                    requiredEnv = listOf(
                        ConnectionTargetEnvField(
                            name = "API_KEY",
                            required = true,
                            secret = true,
                        ),
                    ),
                ),
            ),
        )
        val nonSecretOp = PendingConnectionOperation(
            opId = "op-plain",
            machineId = "m1",
            sessionId = "sess-1",
            seq = 2L,
            deadlineAtEpochSeconds = (System.currentTimeMillis() / 1_000L + 120L).toDouble(),
            targets = listOf(
                ConnectionOperationTarget(
                    name = "plain-mcp",
                    kind = ConnectionTargetKinds.MCP,
                    action = ConnectionTargetActions.INSTALL,
                    state = ConnectionTargetStates.PENDING,
                    requiredEnv = listOf(
                        ConnectionTargetEnvField(
                            name = "REGION",
                            required = false,
                            secret = false,
                        ),
                    ),
                ),
            ),
        )

        var opsState by mutableStateOf(listOf(secretOp))

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ServerRequestDeck(
                    inlineRequests = emptyList(),
                    inlineConnectionOperations = opsState,
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                )
            }
        }

        // Secret connection operation must omit minimize button so secrets are not wiped on dispose
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CONNECTION_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_MINIMIZE_BUTTON).assertDoesNotExist()

        // Non-secret connection operation can be minimized and expanded
        composeTestRule.runOnUiThread {
            opsState = listOf(nonSecretOp)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CONNECTION_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_MINIMIZE_BUTTON).assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CONNECTION_CARD).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).assertIsDisplayed()
        composeTestRule.onNodeWithText("Connection approval").assertIsDisplayed()

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_COLLAPSED_PILL).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_CONNECTION_CARD).assertIsDisplayed()
    }
}
