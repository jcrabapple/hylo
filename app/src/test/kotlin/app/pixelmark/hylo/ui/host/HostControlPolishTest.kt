package app.pixelmark.hylo.ui.host

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertFalse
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
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class HostControlPolishTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope

    private val receivedRestRequests = CopyOnWriteArrayList<Pair<String, String>>()
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()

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
        server.dispatcher = createHostDispatcher()
        server.start()

        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-polish", "session-token-polish")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-polish",
                    displayName = "Hermes Workstation",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    lastConnectedAtEpochMs = 1_797_300_000_000L,
                    createdAtEpochMs = 1_797_290_000_000L,
                ),
            )
        }
        sessionEngine.connect("m-polish", force = true)
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        engineScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun workspaceFiles_hidesDotfilesByDefaultAndRevealsOnToggle() {
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                HostControlScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = {},
                    onOpenMachineSheet = {},
                    onRequestAddMachine = {},
                    onLaunchExternalUrl = {},
                )
            }
        }

        waitUntil { viewModel.uiState.value.directoryEntries.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HostControlTestTags.FILE_ROW_PREFIX}docs").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.FILE_ROW_PREFIX}README.md").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.FILE_ROW_PREFIX}.android").assertDoesNotExist()
        composeTestRule.onNodeWithText("2 items · 1 hidden").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.WORKSPACE_SHOW_HIDDEN_TOGGLE).assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.WORKSPACE_SHOW_HIDDEN_TOGGLE).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HostControlTestTags.FILE_ROW_PREFIX}.android").assertIsDisplayed()
    }

    @Test
    fun runtimeMemory_rendersMemoryEntriesFiltersKindsFormatsCountsAndShowsCuratorOutput() {
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                HostControlScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = {},
                    onOpenMachineSheet = {},
                    onRequestAddMachine = {},
                    onLaunchExternalUrl = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.RUNTIME.name}").performClick()
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${RuntimeSubMode.MEMORY.name}").performClick()
        waitUntil { viewModel.uiState.value.learningGraph != null }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_NODE_PREFIX}skill-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_ENTRY_PREFIX}fp-1").assertIsDisplayed()
        composeTestRule.onNodeWithText("7,685 uses").assertIsDisplayed()
        composeTestRule.onNodeWithText("skill · skills", substring = true).assertDoesNotExist()

        // Filter to Memory only
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_FILTER_PREFIX}MEMORY").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_ENTRY_PREFIX}fp-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_NODE_PREFIX}skill-1").assertDoesNotExist()

        // Filter to Skills only
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_FILTER_PREFIX}SKILLS").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_NODE_PREFIX}skill-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_ENTRY_PREFIX}fp-1").assertDoesNotExist()

        // Run Curator renders live curator output directly inside Memory pane
        composeTestRule.onNodeWithText("Run Curator").performClick()
        waitUntil {
            val action = viewModel.uiState.value.activeOpsAction
            action != null && !action.running && action.name.contains("curator", ignoreCase = true)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("[ok] Curated 1 memory entry", substring = true).assertIsDisplayed()
    }

    @Test
    fun configSettings_formatsLspMoaAcronymsAndCategorizesOtherItems() {
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                HostControlScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = {},
                    onOpenMachineSheet = {},
                    onRequestAddMachine = {},
                    onLaunchExternalUrl = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.CONFIG.name}").performClick()
        waitUntil { viewModel.uiState.value.configSchemaFields.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("OTHER").assertDoesNotExist()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}lsp"))
        composeTestRule.onNodeWithText("LSP").assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}moa"))
        composeTestRule.onNodeWithText("MoA").assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}slack"))
        composeTestRule.onNodeWithText("Slack").assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}vault"))
        composeTestRule.onNodeWithText("Vault").assertIsDisplayed()
    }

    @Test
    fun opsAnalyticsAndMaintenance_fixesPluralizationFormatsCountsConfirmsChannelSwitchAndShowsActiveHost() {
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                HostControlScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = {},
                    onOpenMachineSheet = {},
                    onRequestAddMachine = {},
                    onLaunchExternalUrl = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.OPS.name}").performClick()
        waitUntil { viewModel.uiState.value.usageAnalytics != null }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("1,591").assertIsDisplayed()
        composeTestRule.onNodeWithText("11,515").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 session · 254 calls").assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.OPS_TOP_TOOLS_TOGGLE).performScrollTo()
        composeTestRule.onNodeWithText("tool_10").assertDoesNotExist()
        composeTestRule.onNodeWithText("Show all 10 tools").assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.OPS_TOP_TOOLS_TOGGLE).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("tool_10").performScrollTo()
        composeTestRule.onNodeWithText("tool_10").assertIsDisplayed()

        // Maintenance sub-tab: active host info + Manage Hosts + confirmed channel switch
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${OpsSubMode.MAINTENANCE.name}").performClick()
        waitUntil { viewModel.uiState.value.updateCheck != null }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Hermes Workstation").performScrollTo()
        composeTestRule.onNodeWithText("Hermes Workstation").assertIsDisplayed()
        composeTestRule.onNodeWithText("Manage Hosts").assertIsDisplayed()

        composeTestRule.onNodeWithText("canary").performScrollTo()
        composeTestRule.onNodeWithText("canary").performClick()
        composeTestRule.onNodeWithText("Switch update channel?").assertIsDisplayed()
        assertFalse(
            "Channel switch must require confirmation dialog",
            receivedRestRequests.any { it.second.startsWith("/api/hermes/update/channel") },
        )

        composeTestRule.onNodeWithText("Switch").performClick()
        waitUntil {
            receivedRestRequests.any {
                it.first == "POST" && it.second.startsWith("/api/hermes/update/channel")
            }
        }
    }

    private fun createHostDispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val method = request.method.orEmpty()
            val path = request.path.orEmpty()
            receivedRestRequests.add(method to path)

            return when {
                path == "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"ws-ticket-polish"}""")
                path.startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(createWsListener())
                path.startsWith("/api/fs/default-cwd") -> jsonResponse("""{"cwd":"/var/home/jason/projects/Hylo","branch":"main"}""")
                path.startsWith("/api/fs/list") -> jsonResponse(
                    """{"entries":[""" +
                        """{"name":".android","path":"/var/home/jason/.android","isDirectory":true},""" +
                        """{"name":"docs","path":"/var/home/jason/docs","isDirectory":true},""" +
                        """{"name":"README.md","path":"/var/home/jason/README.md","isDirectory":false}]}""",
                )
                path.startsWith("/api/memory") -> jsonResponse("""{"active":"built-in","providers":[],"builtin_files":{"memory":4014,"user":3012}}""")
                path.startsWith("/api/learning/graph") -> jsonResponse(
                    """{"nodes":[{"id":"skill-1","label":"overseerr","kind":"skill","category":"skills","useCount":7685}],""" +
                        """"edges":[],"clusters":[],""" +
                        """"memory":[{"source":"MEMORY.md","title":"User Prefers AMOLED","body":"Always test dark mode contrast","fingerprint":"fp-1"}],""" +
                        """"stats":{"nodes":2,"related_edges":1,"linked_nodes":1,"memory_nodes":1,"learned_skills":1,"categories":1}}""",
                )
                path.startsWith("/api/curator/run") -> jsonResponse("""{"ok":true,"pid":5151,"name":"curator-run"}""")
                path.startsWith("/api/curator") -> jsonResponse("""{"enabled":true,"paused":false}""")
                path.startsWith("/api/actions/curator-run/status") -> jsonResponse(
                    """{"name":"curator-run","running":false,"exit_code":0,"pid":5151,"lines":["[ok] Curated 1 memory entry"]}""",
                )
                path.startsWith("/api/config/schema") -> jsonResponse(
                    """{"fields":{""" +
                        """"lsp.enabled":{"type":"bool","description":"Enable LSP","category":"lsp"},""" +
                        """"moa.enabled":{"type":"bool","description":"Enable MoA","category":"moa"},""" +
                        """"slack.bot_token":{"type":"str","description":"Slack token","category":"slack"},""" +
                        """"vault.path":{"type":"str","description":"Vault path","category":"vault"}""" +
                        """},"category_order":["lsp","moa","slack","vault"]}""",
                )
                path.startsWith("/api/config/issues") -> jsonResponse("""{"issues":[]}""")
                path.startsWith("/api/config") -> jsonResponse("""{"lsp":{"enabled":true},"moa":{"enabled":false}}""")
                path.startsWith("/api/analytics/usage") -> {
                    val toolsJson = (1..10).joinToString(",") { idx ->
                        """{"tool":"tool_$idx","count":${110 - idx * 5},"percentage":10.0}"""
                    }
                    jsonResponse(
                        """{"period_days":30,"daily":[],""" +
                            """"by_model":[{"model":"gemini-4-argon","provider":"gemini","input_tokens":5900000,"output_tokens":0,"estimated_cost":12.5,"sessions":1,"api_calls":254}],""" +
                            """"totals":{"total_input":5900000,"total_output":0,"total_estimated_cost":12.5,"total_actual_cost":0.0,"total_sessions":1591,"total_api_calls":11515},""" +
                            """"tools":[$toolsJson]}""",
                    )
                }
                path.startsWith("/api/hermes/update/channel") -> jsonResponse(
                    """{"install_method":"git","current_version":"1.0.5","update_available":false,"can_apply":true,"channel_selectable":true,"channel":"canary","update_command":"hermes update"}""",
                )
                path.startsWith("/api/hermes/update/check") -> jsonResponse(
                    """{"install_method":"git","current_version":"1.0.5","update_available":false,"can_apply":true,"channel_selectable":true,"channel":"stable","update_command":"hermes update"}""",
                )
                else -> jsonResponse("""{"ok":true}""")
            }
        }
    }

    private fun createWsListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-polish","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text).jsonObject
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            val resultJson = when (method) {
                GatewayMethods.CLIENT_HELLO -> """{"protocol_version":"hermes-gateway-v1","server_version":"1.0.5","capabilities":{"session_authority":true}}"""
                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST -> """{"profiles":[{"name":"default","is_default":true,"active":true}]}"""
                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$resultJson}""")
        }
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }
}
