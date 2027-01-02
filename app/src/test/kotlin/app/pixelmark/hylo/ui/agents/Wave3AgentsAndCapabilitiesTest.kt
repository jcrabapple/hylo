package app.pixelmark.hylo.ui.agents

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.RoomMemberInput
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Wave3AgentsAndCapabilitiesTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope

    private val receivedRpcFrames = CopyOnWriteArrayList<JsonObject>()
    private val receivedRestRequests = CopyOnWriteArrayList<Pair<String, String>>()
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val serverSoulRef = AtomicReference("# Coder Soul\nShip clean Kotlin.")
    private val roomLogAfterPushRef = AtomicReference(false)
    private val serverMoaEnabledRef = AtomicReference(false)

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
        val validator = EndpointSecurityValidator()
        val refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = vault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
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
        installWave3MockServer()
        server.start()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        engineScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private fun awaitCondition(
        description: String,
        timeoutMillis: Long = 6_000L,
        predicate: () -> Boolean,
    ) {
        try {
            composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                predicate()
            }
        } catch (err: AssertionError) {
            throw AssertionError("Timed out waiting for: $description", err)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    private suspend fun seedMachineAndProfiles(): MachineEntity {
        val baseUrl = "http://127.0.0.1:${server.port}"
        val machine = MachineEntity(
            machineId = "m-w3",
            displayName = "snakepit-w3",
            baseUrl = baseUrl,
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_797_300_000_000L,
            createdAtEpochMs = 1_797_290_000_000L,
        )
        vault.saveSessionToken(machine.machineId, "test-token-w3")
        database.machineDao().upsertAsPrimary(machine)
        database.agentProfileDao().upsertAll(
            listOf(
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "default",
                    displayName = "Default",
                    description = "Primary coordinator",
                    modelName = "claude-opus-4-6",
                    providerName = "anthropic",
                    seedColorArgb = HyloColorTokens.IrisRelay.toArgb(),
                    shapeId = "COOKIE_9",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_797_300_000_000L,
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
                    updatedAtEpochMs = 1_797_300_000_000L,
                ),
            ),
        )
        return machine
    }

    private fun installWave3MockServer() {
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-w3"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                receivedRpcFrames.add(frame)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val params = frame["params"]?.jsonObject
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["approval","clarify"]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                        )
                    }
                    GatewayMethods.RUNTIME_DESCRIBE -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-w3","profile_id":"default","authority_epoch":5,"capabilities":["sessions-v1"]}}""",
                        )
                    }
                    GatewayMethods.PROFILES_LIST -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"claude-opus-4-6","provider":"anthropic","description":"Primary coordinator","canonical_session":{"id":"sess-bot-default","resolved_id":"sess-bot-default","title":"Bot Chat","message_count":3}},{"name":"researcher","display_name":"Researcher","is_default":false,"model":"gemini-3-pro","provider":"google","description":"Deep research specialist"}],"bot_mode_protocol":true,"install_id":"inst-w3"}}""",
                        )
                    }
                    GatewayMethods.GROUPS_LIST -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"rooms":[{"room_id":"room_arch","name":"Arch Guild","members":[{"member_id":"default","profile":"default","handle":"default","display_name":"Default"},{"member_id":"researcher","profile":"researcher","handle":"researcher","display_name":"Researcher"}],"revision":2}]}}""",
                        )
                    }
                    GatewayMethods.GROUPS_CREATE -> {
                        val roomId = params?.get("room_id")?.jsonPrimitive?.content ?: "room_new"
                        val name = params?.get("name")?.jsonPrimitive?.content ?: "New Room"
                        val members = params?.get("members")?.toString() ?: "[]"
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"room":{"room_id":"$roomId","name":"$name","members":$members,"revision":1}}}""",
                        )
                    }
                    GatewayMethods.GROUPS_STATE -> {
                        val roomId = params?.get("room_id")?.jsonPrimitive?.content ?: "room_arch"
                        val pendingJson = if (roomLogAfterPushRef.get()) {
                            """[{"kind":"approval","member_id":"researcher","task_id":"task-77","execution_generation":2,"request_id":"req-99","command":"rm -rf tmp/cache"}]"""
                        } else {
                            "[]"
                        }
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"room":{"room_id":"$roomId","name":"Arch Guild","members":[{"member_id":"default","profile":"default","handle":"default","display_name":"Default"},{"member_id":"researcher","profile":"researcher","handle":"researcher","display_name":"Researcher"}],"revision":2},"driver_status":{"running":false,"working":false,"blocked":${roomLogAfterPushRef.get()},"pending_actions":$pendingJson,"member_activity":[]},"context":{"purpose":"Architecture reviews","notes":"","routing":"everyone","lead_member_id":""},"change_events":true}}""",
                        )
                    }
                    GatewayMethods.GROUPS_LOG -> {
                        val roomId = params?.get("room_id")?.jsonPrimitive?.content ?: "room_arch"
                        val sinceSeq = params?.get("since_seq")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                        val eventsJson = if (roomLogAfterPushRef.get() && sinceSeq < 2L) {
                            """[{"room_id":"$roomId","seq":2,"event_id":"evt-member-2","kind":"message.member","actor":{"kind":"member","id":"researcher","profile":"researcher","display_name":"Researcher"},"payload":{"text":"I verified the M3E contrast tokens."}}]"""
                        } else {
                            "[]"
                        }
                        val latestSeq = if (roomLogAfterPushRef.get()) 2L else 1L
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"events":$eventsJson,"cursor":$latestSeq,"latest_seq":$latestSeq,"has_more":false}}""",
                        )
                    }
                    GatewayMethods.GROUPS_SEND -> {
                        val roomId = params?.get("room_id")?.jsonPrimitive?.content ?: "room_arch"
                        val eventId = params?.get("event_id")?.jsonPrimitive?.content ?: "evt-1"
                        val msgText = params?.get("payload")?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"event":{"room_id":"$roomId","seq":1,"event_id":"$eventId","kind":"message.user","actor":{"kind":"user","id":"me"},"payload":{"text":"$msgText","thread_id":"main"}},"client_event_id":"$eventId","accepted":true,"driver_started":true}}""",
                        )
                    }
                    GatewayMethods.GROUPS_APPROVE -> {
                        roomLogAfterPushRef.set(false)
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"approved":true}}""")
                    }
                    GatewayMethods.GROUPS_MEMBERS_UPDATE -> {
                        val roomId = params?.get("room_id")?.jsonPrimitive?.content ?: "room_arch"
                        val members = params?.get("members")?.toString() ?: "[]"
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"room":{"room_id":"$roomId","name":"Arch Guild","members":$members,"revision":3}}}""",
                        )
                    }
                    GatewayMethods.MODEL_OPTIONS -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"model":"claude-opus-4-6","provider":"anthropic","providers":[{"slug":"anthropic","name":"Anthropic","is_current":true,"authenticated":true,"featured_models":["claude-opus-4-6","claude-sonnet-4-6"],"models":["claude-opus-4-6","claude-sonnet-4-6"],"plan_usage":{"kind":"subscription","plan":"Pro","gauges":[{"label":"5h window","left_fraction":0.62,"scope":"account","title":"5h window"}]}},{"slug":"openrouter","name":"OpenRouter","is_current":false,"authenticated":true,"models":["google/gemini-3-pro"]}]}}""",
                        )
                    }
                    GatewayMethods.USAGE_BARS -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"ok":true,"available":true,"plan_name":"Nous Pro","total_spendable_display":"$18.40","plan_bar":{"kind":"plan","remaining_display":"$14.40","total_display":"$20.00","spent_display":"$5.60","pct_used":28,"fill_fraction":0.28}}}""",
                        )
                    }
                    GatewayMethods.PLUGINS_MANAGE -> {
                        val action = params?.get("action")?.jsonPrimitive?.content
                        if (action == "list") {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"ok":true,"plugins":[{"name":"hermes-genui","version":"1.2.0","description":"Interactive native blocks","source":"user","runtime_status":"enabled","enabled":true}]}}""",
                            )
                        } else {
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"ok":true,"name":"hermes-genui"}}""")
                        }
                    }
                    GatewayMethods.MCP_SERVERS_STATUS -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"servers":[{"name":"github","transport":"http","tools":12,"connected":true,"disabled":false,"status":"connected","needs_auth":false}],"checked_at":1797300000}}""",
                        )
                    }
                    GatewayMethods.RELOAD_MCP -> {
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"reloaded","message":"MCP reloaded"}}""")
                    }
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?').orEmpty()
                val body = request.body.readUtf8()
                receivedRestRequests.add("${request.method} $path" to body)

                return when {
                    path == "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ticket":"tk-w3","expires_in":30}""")
                    path == "/api/ws" -> MockResponse().withWebSocketUpgrade(wsListener)
                    path == "/api/profiles" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"claude-opus-4-6","provider":"anthropic","description":"Primary coordinator"},{"name":"researcher","display_name":"Researcher","is_default":false,"model":"gemini-3-pro","provider":"google","description":"Deep research specialist"}]}""")
                    path == "/api/profiles" && request.method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"name":"writer","path":"/tmp/writer","soul_set":true}""")
                    path == "/api/profiles/default/soul" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"content":${HyloJson.encodeToString(kotlinx.serialization.serializer<String>(), serverSoulRef.get())},"exists":true}""")
                    path == "/api/profiles/default/soul" && request.method == "PUT" -> {
                        val content = HyloJson.parseToJsonElement(body).jsonObject["content"]?.jsonPrimitive?.content.orEmpty()
                        serverSoulRef.set(content)
                        MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    }
                    path == "/api/profiles/default/export" && request.method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"archive":"/tmp/default-export.tar.gz"}""")
                    path == "/api/model/info" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"model":"claude-opus-4-6","provider":"anthropic","effective_context_length":200000,"capabilities":{"supports_tools":true,"supports_vision":true,"supports_reasoning":true}}""")
                    path == "/api/model/auxiliary" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"tasks":[{"task":"vision","label":"Vision","provider":"anthropic","model":"claude-sonnet-4-6"}],"main":{"provider":"anthropic","model":"claude-opus-4-6"}}""")
                    path == "/api/model/moa" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"default_preset":"default","enabled":${serverMoaEnabledRef.get()},"aggregator":{"provider":"anthropic","model":"claude-opus-4-6","enabled":true},"reference_models":[{"provider":"openrouter","model":"google/gemini-3-pro","enabled":true}],"degraded_reference_policy":"loud"}""")
                    path == "/api/model/moa" && request.method == "PUT" -> {
                        serverMoaEnabledRef.set(true)
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"ok":true,"default_preset":"default","enabled":true,"aggregator":{"provider":"anthropic","model":"claude-opus-4-6","enabled":true},"reference_models":[{"provider":"openrouter","model":"google/gemini-3-pro","enabled":true}],"degraded_reference_policy":"loud"}""")
                    }
                    path == "/api/model/set" && request.method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"scope":"main","provider":"openrouter","model":"google/gemini-3-pro"}""")
                    path == "/api/credentials/pool" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"providers":[{"provider":"openrouter","entries":[{"index":1,"id":"c1","label":"primary","last_status":"ok","request_count":14,"token_preview":"sk-or-***91"}]}]}""")
                    path == "/api/credentials/pool" && request.method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"provider":"openrouter","count":2}""")
                    path == "/api/config" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"fallback_providers":[{"provider":"openrouter","model":"google/gemini-3-pro"}]}""")
                    path == "/api/skills" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"name":"compose-audit","description":"Audits Compose screens","category":"ui","locked":false,"enabled":true,"usage":5,"provenance":"bundled"}]""")
                    path == "/api/skills/hub/official" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"skills":[{"name":"git-review","description":"Structured PR review","source":"official","identifier":"official/git-review","trust_level":"official","category":"dev","installed":false}]}""")
                    path == "/api/skills/hub/updates" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"updates":[]}""")
                    path == "/api/skills/toggle" && request.method == "PUT" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"name":"compose-audit","enabled":false}""")
                    path == "/api/skills/content" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"name":"compose-audit","content":"# Compose Audit\nCheck 48dp targets.","path":"/skills/compose-audit/SKILL.md"}""")
                    path == "/api/skills/content" && request.method == "PUT" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"success":true,"message":"Updated","path":"/skills/compose-audit/SKILL.md"}""")
                    path == "/api/tools/toolsets" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"name":"terminal","label":"Terminal","description":"Run shell commands","platform":"local","enabled":true,"available":true,"configured":true,"tools":["exec","ps"]}]""")
                    path == "/api/tools/toolsets/terminal" && request.method == "PUT" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"name":"terminal","platform":"local","enabled":false}""")
                    path == "/api/mcp/servers" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"servers":[{"name":"github","transport":"http","url":"https://mcp.github.example/mcp","auth":"oauth","enabled":true,"source":"config"}]}""")
                    path == "/api/mcp/servers/github/test" && request.method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"tools":[{"name":"list_issues","description":"List repo issues"}]}""")
                    path == "/api/mcp/servers/github/auth" && request.method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"flow_id":"flow-gh-1","server_name":"github","status":"pending","authorization_url":"https://github.com/login/oauth/authorize?state=abc"}""")
                    path == "/api/mcp/oauth/flows/flow-gh-1" && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"flow_id":"flow-gh-1","server_name":"github","status":"completed"}""")
                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }
    }

    private fun mountStudio(
        onOpenBotChat: (String, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
        onLaunchExternalUrl: (String) -> Unit = {},
    ): AgentsStudioViewModel {
        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        sessionEngine.connect("m-w3", force = true)
        composeTestRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                animatePaletteTransition = false,
            ) {
                AgentsStudioScreen(
                    uiState = state,
                    viewModel = vm,
                    onOpenBotChat = onOpenBotChat,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                )
            }
        }
        return vm
    }

    @Test
    fun agentsHub_crudSoulIdentityExportAndBotChat() {
        runBlocking { seedMachineAndProfiles() }
        val openedBotChatRef = AtomicReference<String?>(null)
        val vm = mountStudio(
            onOpenBotChat = { _, _, sessionId, _, _ -> openedBotChatRef.set(sessionId) },
        )

        awaitCondition("connected and canonical Bot Chat discovered") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                vm.uiState.value.canonicalSessionsByProfile["default"]?.id == "sess-bot-default"
        }

        // Open SOUL.md editor, edit, and save
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_SOUL_BUTTON).performClick()
        awaitCondition("SOUL.md loaded") {
            vm.uiState.value.soulEditor?.isLoading == false &&
                vm.uiState.value.soulEditor?.content?.contains("Coder Soul") == true
        }
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_SOUL_EDITOR_INPUT)
            .performTextReplacement("# Updated Wave 3 Soul")
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_SOUL_SAVE_BUTTON).performClick()
        awaitCondition("SOUL.md saved to host") {
            serverSoulRef.get() == "# Updated Wave 3 Soul"
        }

        // Customize polygon shape + HCT seed hue and verify persisted in Room
        vm.updateAgentIdentity(
            profileName = "default",
            seedColorArgb = HyloColorTokens.CopperSpark.toArgb(),
            shapeId = AgentShapeId.GEM,
        )
        awaitCondition("identity persisted in Room") {
            runBlocking { database.agentProfileDao().getProfile("m-w3", "default") }
                ?.let { it.shapeId == "GEM" && it.seedColorArgb == HyloColorTokens.CopperSpark.toArgb() } == true
        }

        // Create new profile via dialog
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_CREATE_BUTTON).performClick()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_CREATE_NAME_INPUT).performTextInput("writer")
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_CREATE_CONFIRM_BUTTON).performClick()
        awaitCondition("POST /api/profiles sent") {
            receivedRestRequests.any { it.first == "POST /api/profiles" && it.second.contains("writer") }
        }

        // Export active profile
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_EXPORT_BUTTON).performClick()
        awaitCondition("export archive returned") {
            vm.uiState.value.lastExportedArchivePath == "/tmp/default-export.tar.gz"
        }

        // Open canonical Bot Chat
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_BOT_CHAT_BUTTON).performClick()
        awaitCondition("canonical Bot Chat opened") {
            openedBotChatRef.get() == "sess-bot-default"
        }
    }

    @Test
    fun groupRooms_createSendIncrementalGroupsChangedAndApprove() {
        runBlocking { seedMachineAndProfiles() }
        // Verify member validation rules directly
        assertNotNull(AgentsStudioViewModel.validateRoomMembers(listOf(RoomMemberInput("a", "default", "default"))))
        assertNotNull(
            AgentsStudioViewModel.validateRoomMembers(
                listOf(
                    RoomMemberInput("a", "default", "all"),
                    RoomMemberInput("b", "researcher", "researcher"),
                ),
            ),
        )

        val vm = mountStudio()
        awaitCondition("connected") { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.ROOMS.name}").performClick()
        awaitCondition("rooms listed") { vm.uiState.value.rooms.any { it.roomId == "room_arch" } }

        // Open existing room and send a message
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.ROOM_ROW_PREFIX}room_arch").performClick()
        awaitCondition("room stage opened") { vm.uiState.value.activeRoom?.roomId == "room_arch" }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.ROOM_COMPOSER_INPUT)
            .performTextInput("@researcher verify contrast")
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.ROOM_SEND_BUTTON).performClick()
        awaitCondition("groups.send committed") {
            receivedRpcFrames.any { it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_SEND }
        }
        val sendParams = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_SEND
        }["params"]!!.jsonObject
        assertEquals("room_arch", sendParams["room_id"]?.jsonPrimitive?.content)
        assertTrue(!sendParams["event_id"]?.jsonPrimitive?.content.isNullOrBlank())
        assertEquals("@researcher verify contrast", sendParams["payload"]!!.jsonObject["text"]?.jsonPrimitive?.content)
        assertEquals("main", sendParams["payload"]!!.jsonObject["thread_id"]?.jsonPrimitive?.content)

        // Push `groups.changed` WS event -> incremental groups.log + approval card appears
        roomLogAfterPushRef.set(true)
        trackedSockets.last().send(
            """{"jsonrpc":"2.0","method":"event","params":{"type":"groups.changed","payload":{"room_ids":["room_arch"],"broadcast_id":"bc-1"}}}""",
        )
        awaitCondition("member reply and pending approval loaded via groups.changed") {
            vm.uiState.value.activeRoomEvents.any { it.kind == "message.member" } &&
                vm.uiState.value.activeRoomDriverStatus?.pendingActions?.any { it.requestId == "req-99" } == true
        }

        // Approve pending action via canonical groups.approve(choice = "once")
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.ROOM_APPROVE_ONCE_PREFIX}req-99").performClick()
        awaitCondition("groups.approve sent") {
            receivedRpcFrames.any { it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_APPROVE }
        }
        val approveParams = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_APPROVE
        }["params"]!!.jsonObject
        assertEquals("once", approveParams["choice"]?.jsonPrimitive?.content)
        assertEquals("req-99", approveParams["request_id"]?.jsonPrimitive?.content)
        assertEquals("task-77", approveParams["task_id"]?.jsonPrimitive?.content)
        assertEquals("2", approveParams["execution_generation"]?.jsonPrimitive?.content)

        // Update members enforces expected_revision
        vm.updateActiveRoomMembers(
            listOf(
                RoomMemberInput("default", "default", "lead"),
                RoomMemberInput("researcher", "researcher", "res"),
            ),
        )
        awaitCondition("groups.members.update sent") {
            receivedRpcFrames.any { it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_MEMBERS_UPDATE }
        }
        val membersParams = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_MEMBERS_UPDATE
        }["params"]!!.jsonObject
        assertEquals("2", membersParams["expected_revision"]?.jsonPrimitive?.content)
        assertEquals(2, membersParams["members"]!!.jsonArray.size)
    }

    @Test
    fun modelRoutingStudio_quotaRingsModelAssignMoaAndCredentialPool() {
        runBlocking { seedMachineAndProfiles() }
        val vm = mountStudio()
        awaitCondition("connected") { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.MODELS.name}").performClick()
        awaitCondition("models, quotas, MoA, and credential pool loaded") {
            vm.uiState.value.quotaRings.size >= 2 &&
                vm.uiState.value.moaConfig != null &&
                vm.uiState.value.credentialPool.isNotEmpty()
        }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.QUOTA_RINGS_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.QUOTA_RING_PREFIX}nous_plan").assertIsDisplayed()

        // Assign new profile default model
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MAIN_PICKER_BUTTON).performClick()
        composeTestRule.onNodeWithTag("routing_model_opt_openrouter_google/gemini-3-pro")
            .performScrollTo()
            .performClick()
        awaitCondition("POST /api/model/set called") {
            receivedRestRequests.any { it.first == "POST /api/model/set" && it.second.contains("google/gemini-3-pro") }
        }

        // Toggle & save MoA
        vm.saveMoaConfig(
            enabled = true,
            referenceModels = vm.uiState.value.moaConfig?.referenceModels.orEmpty(),
            aggregator = vm.uiState.value.moaConfig!!.aggregator,
        )
        awaitCondition("PUT /api/model/moa persisted") {
            vm.uiState.value.moaConfig?.enabled == true &&
                receivedRestRequests.any { it.first == "PUT /api/model/moa" }
        }

        // Add credential pool key
        vm.addCredentialPoolKey("openrouter", "sk-or-test-key-2", "secondary")
        awaitCondition("POST /api/credentials/pool sent") {
            receivedRestRequests.any { it.first == "POST /api/credentials/pool" && it.second.contains("secondary") }
        }
    }

    @Test
    fun capabilitiesHub_skillsCarouselToolsetsPluginsAndMcpOAuth() {
        runBlocking { seedMachineAndProfiles() }
        val launchedAuthUrl = AtomicReference<String?>(null)
        val vm = mountStudio(onLaunchExternalUrl = { launchedAuthUrl.set(it) })
        awaitCondition("connected") { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.CAPABILITIES.name}").performClick()
        awaitCondition("skills and hub featured carousel loaded") {
            vm.uiState.value.installedSkills.isNotEmpty() &&
                vm.uiState.value.featuredHubSkills.isNotEmpty()
        }
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.SKILLS_CAROUSEL).assertIsDisplayed()

        // Toggle installed skill + edit SKILL.md
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.SKILLS_TOGGLE_PREFIX}compose-audit").performClick()
        awaitCondition("PUT /api/skills/toggle called") {
            receivedRestRequests.any { it.first == "PUT /api/skills/toggle" && it.second.contains("compose-audit") }
        }
        vm.openSkillEditor("compose-audit")
        awaitCondition("SKILL.md content loaded") {
            vm.uiState.value.skillEditor?.content?.contains("Check 48dp targets") == true
        }
        vm.onSkillEditorChanged(content = "# Compose Audit v2")
        vm.saveSkillEditor()
        awaitCondition("PUT /api/skills/content called") {
            receivedRestRequests.any { it.first == "PUT /api/skills/content" && it.second.contains("Compose Audit v2") }
        }

        // Toolsets sub-tab + toggle
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.CAP_SUBTAB_PREFIX}${CapabilitiesSubTab.TOOLSETS.name}").performClick()
        awaitCondition("toolsets loaded") { vm.uiState.value.toolsets.any { it.name == "terminal" } }
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TOOLSET_TOGGLE_PREFIX}terminal").performClick()
        awaitCondition("PUT /api/tools/toolsets/terminal sent") {
            receivedRestRequests.any { it.first == "PUT /api/tools/toolsets/terminal" }
        }

        // Plugins sub-tab + profile-scoped plugins.manage toggle
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.CAP_SUBTAB_PREFIX}${CapabilitiesSubTab.PLUGINS.name}").performClick()
        awaitCondition("plugins loaded") { vm.uiState.value.plugins.any { it.name == "hermes-genui" } }
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.PLUGIN_TOGGLE_PREFIX}hermes-genui").performClick()
        awaitCondition("plugins.manage toggle RPC sent") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.PLUGINS_MANAGE &&
                    it["params"]?.jsonObject?.get("action")?.jsonPrimitive?.content == "toggle"
            }
        }

        // MCP sub-tab + live status + test + OAuth + reload
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.CAP_SUBTAB_PREFIX}${CapabilitiesSubTab.MCP.name}").performClick()
        awaitCondition("MCP config merged with live status") {
            vm.uiState.value.mcpServers.firstOrNull { it.name == "github" }?.statusLabel == "connected"
        }
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.MCP_TEST_BUTTON_PREFIX}github").performClick()
        awaitCondition("MCP probe discovered tools") {
            vm.uiState.value.mcpServers.firstOrNull { it.name == "github" }?.lastTestTools?.any { it.name == "list_issues" } == true
        }
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.MCP_OAUTH_BUTTON_PREFIX}github").performClick()
        awaitCondition("MCP OAuth browser URL launched") {
            launchedAuthUrl.get()?.startsWith("https://github.com/login/oauth/authorize") == true
        }
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MCP_RELOAD_BUTTON).performClick()
        awaitCondition("reload.mcp RPC sent") {
            receivedRpcFrames.any { it["method"]?.jsonPrimitive?.content == GatewayMethods.RELOAD_MCP }
        }
    }

    @Test
    fun switchingProfile_resetsStudioWorkingStateAndBlocksPartialLoadDestructiveSaves() {
        runBlocking { seedMachineAndProfiles() }
        val vm = mountStudio()
        awaitCondition("connected") { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.MODELS.name}").performClick()
        awaitCondition("models loaded") { vm.uiState.value.modelProviders.isNotEmpty() }

        vm.openNewSkillEditor()
        awaitCondition("skill editor opened") { vm.uiState.value.skillEditor != null }

        // Switching active profile on same host resets stale studio state & editor
        runBlocking {
            val current = database.machineDao().getPrimaryMachine()!!
            database.machineDao().upsertAsPrimary(current.copy(activeProfileName = "researcher"))
        }
        awaitCondition("studio switched to researcher and cleared stale state") {
            vm.uiState.value.activeProfileName == "researcher" &&
                vm.uiState.value.skillEditor == null
        }

        // Simulate partial /api/config/raw failure while keeping other model calls healthy -> saveFallbackProviders must refuse
        val prevDispatcher = server.dispatcher
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.startsWith("/api/config") == true && request.method == "GET") {
                    return MockResponse().setResponseCode(500).setBody("""{"detail":"config read failed"}""")
                }
                return prevDispatcher.dispatch(request)
            }
        }
        vm.refreshModelRouting(forceModelRefresh = false)
        awaitCondition("model routing reload finished after config failure") {
            !vm.uiState.value.isLoadingModels
        }
        val putCallsBefore = receivedRestRequests.count { it.first.startsWith("PUT /api/config") }
        vm.saveFallbackProviders(emptyList())
        assertTrue(vm.uiState.value.isErrorNotice)
        assertEquals(putCallsBefore, receivedRestRequests.count { it.first.startsWith("PUT /api/config") })
    }

    @Test
    fun groupRooms_paginatedLogDrainsHasMoreAndEditMembersPreservesHandlesIdsTargetsAndRemote() {
        runBlocking { seedMachineAndProfiles() }
        val wsHolder = AtomicReference<WebSocket?>(null)
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                wsHolder.set(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-room"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                receivedRpcFrames.add(frame)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val params = frame["params"]?.jsonObject
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-w3","profile_id":"default","authority_epoch":5,"capabilities":["sessions-v1"]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Default","is_default":true}]}}""",
                    )
                    GatewayMethods.GROUPS_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"rooms":[{"room_id":"room_remote","name":"Remote Guild","members":[{"member_id":"lead_custom_id","profile":"default","handle":"architect","display_name":"Default"},{"member_id":"rem-sage-1","profile":"remote_sage","handle":"sage_peer","display_name":"Remote Sage","target":{"kind":"remote","profile":"remote_sage","peer_id":"peer-9"}}],"revision":4}]}}""",
                    )
                    GatewayMethods.GROUPS_STATE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"room":{"room_id":"room_remote","name":"Remote Guild","members":[{"member_id":"lead_custom_id","profile":"default","handle":"architect","display_name":"Default"},{"member_id":"rem-sage-1","profile":"remote_sage","handle":"sage_peer","display_name":"Remote Sage","target":{"kind":"remote","profile":"remote_sage","peer_id":"peer-9"}}],"revision":4},"driver_status":{"running":false,"working":false,"blocked":false,"pending_actions":[],"member_activity":[]},"context":{"purpose":"","notes":"","routing":"everyone","lead_member_id":""},"change_events":true}}""",
                    )
                    GatewayMethods.GROUPS_LOG -> {
                        val sinceSeq = params?.get("since_seq")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
                        val body = if (sinceSeq == 0L) {
                            """{"events":[{"room_id":"room_remote","seq":1,"event_id":"e1","kind":"message.member","actor":{"kind":"member","id":"lead_custom_id","profile":"default","display_name":"Default"},"payload":{"text":"One"}}],"cursor":1,"latest_seq":3,"has_more":true}"""
                        } else {
                            """{"events":[{"room_id":"room_remote","seq":2,"event_id":"e2","kind":"message.member","actor":{"kind":"member","id":"rem-sage-1","profile":"remote_sage","display_name":"Remote Sage"},"payload":{"text":"Two"}},{"room_id":"room_remote","seq":3,"event_id":"e3","kind":"message.member","actor":{"kind":"member","id":"lead_custom_id","profile":"default","display_name":"Default"},"payload":{"text":"Three"}}],"cursor":3,"latest_seq":3,"has_more":false}"""
                        }
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$body}""")
                    }
                    GatewayMethods.GROUPS_MEMBERS_UPDATE -> {
                        val members = params?.get("members")?.toString() ?: "[]"
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"room":{"room_id":"room_remote","name":"Remote Guild","members":$members,"revision":5}}}""",
                        )
                    }
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse().setResponseCode(200).setBody("""{"ticket":"wst-r"}""")
                "/api/ws" -> MockResponse().setHeader("Sec-WebSocket-Protocol", "hermes.gateway.v1").withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }

        val vm = mountStudio()
        awaitCondition("connected") { sessionEngine.connectionState.value is ConnectionStatus.Connected }
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.ROOMS.name}").performClick()
        awaitCondition("remote guild listed") { vm.uiState.value.rooms.any { it.roomId == "room_remote" } }

        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.ROOM_ROW_PREFIX}room_remote").performClick()
        awaitCondition("all 3 paginated room events loaded without skipping seq 2") {
            vm.uiState.value.activeRoomEvents.size == 3 &&
                vm.uiState.value.activeRoomEvents.any { it.seq == 2L } &&
                vm.uiState.value.activeRoomCursor == 3L
        }

        // Open Settings -> Edit Members -> Save members immediately without unchecking uncached remote_sage
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.ROOM_MEMBERS_BUTTON).performClick()
        composeTestRule.onNodeWithText("Edit members").performClick()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.ROOM_CREATE_SUBMIT_BUTTON).performClick()

        awaitCondition("groups.members.update preserves custom handle, memberId, target, and remote member") {
            receivedRpcFrames.any { it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_MEMBERS_UPDATE }
        }
        val membersArray = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.GROUPS_MEMBERS_UPDATE
        }["params"]!!.jsonObject["members"]!!.jsonArray
        assertEquals(2, membersArray.size)
        val rawMembersStr = membersArray.toString()
        assertTrue(rawMembersStr.contains("\"member_id\":\"lead_custom_id\""))
        assertTrue(rawMembersStr.contains("\"handle\":\"architect\""))
        assertTrue(rawMembersStr.contains("\"member_id\":\"rem-sage-1\""))
        assertTrue(rawMembersStr.contains("\"profile\":\"remote_sage\""))
        assertTrue(rawMembersStr.contains("\"handle\":\"sage_peer\""))
        assertTrue(rawMembersStr.contains("\"peer_id\":\"peer-9\""))
    }

    @Test
    fun modelRoutingStudio_fetchesOnDemandGoogleAiUltraUsageAndBuildsMinimalMetrics() {
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-ultra"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                val params = frame["params"] as? JsonObject
                receivedRpcFrames.add(frame)

                when (method) {
                    GatewayMethods.CLIENT_HELLO -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["approval","clarify"]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                        )
                    }
                    GatewayMethods.RUNTIME_DESCRIBE -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ultra","profile_id":"default","authority_epoch":5,"capabilities":["sessions-v1"]}}""",
                        )
                    }
                    GatewayMethods.PROFILES_LIST -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gemini-helium","provider":"google-ai-ultra"}],"bot_mode_protocol":true,"install_id":"inst-ultra"}}""",
                        )
                    }
                    GatewayMethods.MODEL_OPTIONS -> {
                        val isPickerUsage = params?.get("picker_usage")?.jsonPrimitive?.content == "true"
                        if (isPickerUsage) {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"providers":[{"slug":"google-ai-ultra","name":"Google AI Ultra plan","models":[],"usage":{"on_demand":true,"display_mode":"persistent","precision":1,"warn_used_percent":80.0,"danger_used_percent":95.0,"show_unavailable":true,"unavailable":false,"windows":[{"label":"Monthly allowance","used_percent":58.9,"resets_at":"2027-01-01T08:00:00+00:00","scope":"account"}],"model_shares":[{"model_id":"gemini-helium","percent":100.0}]}}]}}""",
                            )
                        } else {
                            webSocket.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"model":"gemini-helium","provider":"google-ai-ultra","providers":[{"slug":"google-ai-ultra","name":"Google AI Ultra plan","is_current":true,"authenticated":true,"models":["gemini-helium"],"usage":{"on_demand":true,"display_mode":"persistent","precision":1,"warn_used_percent":80.0,"danger_used_percent":95.0,"show_unavailable":true}},{"slug":"opencode-go","name":"OpenCode Go","authenticated":true,"models":["glm-5"],"usage":{"windows":[{"label":"Rolling window","used_percent":14.0,"scope":"account"},{"label":"Weekly","used_percent":77.0,"scope":"account"},{"label":"Monthly","used_percent":57.0,"scope":"account"}]}}]}}""",
                            )
                        }
                    }
                    GatewayMethods.USAGE_BARS -> {
                        webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"ok":true,"available":true,"plan_name":"Free","renews_display":"Jan 5, 2027","total_spendable_display":"$13.11","topup_bar":{"kind":"topup","remaining_display":"$13.11","total_display":"$13.11","fill_fraction":1.0}}}""",
                        )
                    }
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?').orEmpty()
                return when {
                    path == "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ticket":"tk-ultra","expires_in":30}""")
                    path == "/api/ws" -> MockResponse().withWebSocketUpgrade(wsListener)
                    path == "/api/profiles" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gemini-helium","provider":"google-ai-ultra"}]}""")
                    path == "/api/model/info" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"model":"gemini-helium","provider":"google-ai-ultra","effective_context_length":1000000}""")
                    path == "/api/model/auxiliary" -> MockResponse().setResponseCode(200).setBody("""{"tasks":[]}""")
                    path == "/api/model/moa" -> MockResponse().setResponseCode(200).setBody("""{"enabled":false}""")
                    path == "/api/credentials/pool" -> MockResponse().setResponseCode(200).setBody("""{"providers":[]}""")
                    path == "/api/config" -> MockResponse().setResponseCode(200).setBody("""{}""")
                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }

        runBlocking { seedMachineAndProfiles() }
        val vm = mountStudio()
        awaitCondition("connected") { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.MODELS.name}").performClick()
        awaitCondition("picker_usage fetched and Google AI Ultra ring populated") {
            receivedRpcFrames.any {
                it["method"]?.jsonPrimitive?.content == GatewayMethods.MODEL_OPTIONS &&
                    (it["params"] as? JsonObject)?.get("picker_usage")?.jsonPrimitive?.content == "true"
            } && vm.uiState.value.quotaRings.any { it.id == "win_google-ai-ultra_0" }
        }

        val state = vm.uiState.value
        val ultraProvider = state.modelProviders.first { it.slug == "google-ai-ultra" }
        assertEquals(listOf("gemini-helium"), ultraProvider.models)

        val ultraMetric = state.quotaRings.first { it.id == "win_google-ai-ultra_0" }
        assertEquals("Google AI Ultra", ultraMetric.groupLabel)
        assertEquals("Monthly", ultraMetric.label)
        assertEquals("58.9%", ultraMetric.valueLabel)
        assertTrue(ultraMetric.isUsedPercent)
        assertTrue(ultraMetric.showProgressBar)
        assertFalse(ultraMetric.isWarning)

        val opencodeRolling = state.quotaRings.first { it.id == "win_opencode-go_0" }
        assertEquals("OpenCode Go", opencodeRolling.groupLabel)
        assertEquals("Rolling", opencodeRolling.label)
        assertEquals("14%", opencodeRolling.valueLabel)

        val nousTopup = state.quotaRings.first { it.id == "nous_topup" }
        assertEquals("Nous", nousTopup.groupLabel)
        assertEquals("$13.11", nousTopup.valueLabel)
        assertFalse(nousTopup.showProgressBar)

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.QUOTA_RINGS_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.QUOTA_RING_PREFIX}win_google-ai-ultra_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.QUOTA_RING_PREFIX}nous_topup").assertIsDisplayed()
        composeTestRule.onNodeWithText("Google AI Ultra").assertIsDisplayed()
        composeTestRule.onNodeWithText("58.9%").assertIsDisplayed()
    }

    @Test
    fun buildQuotaRings_respectsWarnThresholdAndShowsUnavailableOnDemandProvider() {
        val unavailable = AgentsStudioViewModel.mergeOnDemandUsage(
            existingProviders = listOf(
                app.pixelmark.hylo.core.protocol.ModelOptionProvider(
                    slug = "google-ai-ultra",
                    name = "Google AI Ultra plan",
                    models = listOf("gemini-helium"),
                    usage = app.pixelmark.hylo.core.protocol.ProviderUsageSummary(
                        onDemand = true,
                        showUnavailable = true,
                        warnUsedPercent = 80.0,
                        precision = 1,
                    ),
                ),
            ),
            usageProviders = listOf(
                app.pixelmark.hylo.core.protocol.ModelOptionProvider(
                    slug = "google-ai-ultra",
                    name = "Google AI Ultra plan",
                    usage = app.pixelmark.hylo.core.protocol.ProviderUsageSummary(
                        onDemand = true,
                        unavailable = true,
                        showUnavailable = true,
                        warnUsedPercent = 80.0,
                        precision = 1,
                    ),
                ),
            ),
        )
        val unavailableRings = AgentsStudioViewModel.buildQuotaRings(null, unavailable)
        assertEquals(1, unavailableRings.size)
        assertEquals("unavailable_google-ai-ultra", unavailableRings[0].id)
        assertEquals("Google AI Ultra", unavailableRings[0].groupLabel)
        assertEquals("Unavailable", unavailableRings[0].valueLabel)
        assertTrue(unavailableRings[0].isUnavailable)
        assertFalse(unavailableRings[0].showProgressBar)

        val warningRings = AgentsStudioViewModel.buildQuotaRings(
            usageBars = null,
            providers = listOf(
                app.pixelmark.hylo.core.protocol.ModelOptionProvider(
                    slug = "google-ai-ultra",
                    name = "Google AI Ultra plan",
                    usage = app.pixelmark.hylo.core.protocol.ProviderUsageSummary(
                        onDemand = true,
                        precision = 1,
                        warnUsedPercent = 80.0,
                        windows = listOf(
                            app.pixelmark.hylo.core.protocol.ProviderUsageWindow(
                                label = "Monthly allowance",
                                usedPercent = 82.4,
                                resetsAt = "2027-01-01T08:00:00+00:00",
                            ),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(1, warningRings.size)
        assertTrue(warningRings[0].isWarning)
        assertEquals("82.4%", warningRings[0].valueLabel)
        assertEquals("Jan 1", AgentsStudioViewModel.formatQuotaResetLabel("2027-01-01T08:00:00+00:00", java.time.ZoneOffset.UTC))
    }

    @Test
    fun modelRoutingStudio_progressiveDisclosureFullMoaEditorAndPlainCopy() {
        runBlocking { seedMachineAndProfiles() }
        val vm = mountStudio()
        awaitCondition("connected and active profile loaded") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                vm.uiState.value.activeProfile != null &&
                !vm.uiState.value.isLoadingProfiles &&
                vm.uiState.value.canonicalSessionsByProfile["default"]?.id == "sess-bot-default"
        }

        // Agents tab: Instructions label replaces SOUL.md
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_SOUL_BUTTON).assertIsDisplayed()
        composeTestRule.onAllNodesWithText("SOUL.md").assertCountEquals(0)
        composeTestRule.onAllNodesWithText("Instructions").fetchSemanticsNodes().let {
            assertTrue("Expected Instructions button on Agents tab", it.isNotEmpty())
        }

        // Switch to Models tab
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.TAB_PREFIX}${AgentsStudioTab.MODELS.name}").performClick()
        awaitCondition("models and MoA loaded") {
            vm.uiState.value.modelProviders.isNotEmpty() &&
                vm.uiState.value.moaConfig != null &&
                !vm.uiState.value.isLoadingModels
        }

        // Primary cards visible above the fold; Advanced routing collapsed by default
        composeTestRule.onNodeWithText("Default model and account usage").assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MAIN_PICKER_BUTTON).assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.QUOTA_RINGS_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_ADVANCED_TOGGLE)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onAllNodesWithTag(AgentsStudioTestTags.MODELS_MOA_TOGGLE).assertCountEquals(0)
        composeTestRule.onAllNodesWithTag(AgentsStudioTestTags.MODELS_MOA_SAVE_BUTTON).assertCountEquals(0)

        // Expand Advanced routing and keys
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_ADVANCED_TOGGLE).performClick()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_AUX_TOGGLE)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_TOGGLE)
            .performScrollTo()
            .assertIsDisplayed()

        // Plain copy checks: no raw Loud / Silent labels
        composeTestRule.onAllNodesWithText("Loud").assertCountEquals(0)
        composeTestRule.onAllNodesWithText("Silent").assertCountEquals(0)

        // Pick new aggregator via RoutingModelPickerSheet
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_AGGREGATOR_PICKER)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("routing_model_opt_anthropic_claude-sonnet-4-6")
            .performScrollTo()
            .performClick()

        // Add a reference model via RoutingModelPickerSheet
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_ADD_REF_BUTTON)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("routing_model_opt_anthropic_claude-opus-4-6")
            .performScrollTo()
            .performClick()

        // Toggle the newly added second reference model off, then remove the first reference model
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.MODELS_MOA_REF_TOGGLE_PREFIX}1")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.MODELS_MOA_REF_REMOVE_PREFIX}0")
            .performScrollTo()
            .performClick()

        // Choose plain-language failure policy and enable synthesis; with only a disabled
        // reference model remaining, validation prevents saving until an enabled model is added
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.MODELS_MOA_POLICY_PREFIX}silent")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_TOGGLE)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("routing_moa_validation_error")
            .performScrollTo()
            .assertIsDisplayed()

        // Add an enabled reference model so synthesis can be saved while keeping claude-opus-4-6 disabled
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_ADD_REF_BUTTON)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("routing_model_opt_anthropic_claude-sonnet-4-6")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_SAVE_BUTTON)
            .performScrollTo()
            .performClick()

        awaitCondition("PUT /api/model/moa sent with edited aggregator, referenceModels, and policy") {
            receivedRestRequests.any { (methodPath, body) ->
                methodPath == "PUT /api/model/moa" &&
                    body.contains("claude-sonnet-4-6") &&
                    body.contains("claude-opus-4-6") &&
                    !body.contains("google/gemini-3-pro") &&
                    body.contains("\"enabled\":false") &&
                    body.contains("\"degraded_reference_policy\":\"silent\"")
            }
        }
    }
}
