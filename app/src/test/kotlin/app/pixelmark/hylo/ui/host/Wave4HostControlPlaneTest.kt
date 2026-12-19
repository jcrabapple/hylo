package app.pixelmark.hylo.ui.host

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Wave4HostControlPlaneTest {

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
    private val receivedRpcMethods = CopyOnWriteArrayList<String>()
    private val receivedRpcFrames = CopyOnWriteArrayList<JsonObject>()
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val savedFileContent = AtomicReference("")
    private val gitCommitMessage = AtomicReference("")
    private val envSavedKey = AtomicReference("")
    private val savedConfigPatch = AtomicReference("")
    private val uploadedMultipartReceived = AtomicBoolean(false)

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
            vault.saveSessionToken("m-host", "session-token-host")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-host",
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
        sessionEngine.connect("m-host", force = true)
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
    fun workspaceFilesEditUploadAndGitStageCommitFlow() {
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

        waitUntil {
            viewModel.uiState.value.directoryEntries.isNotEmpty() &&
                !viewModel.uiState.value.isLoading &&
                !viewModel.uiState.value.isBusy
        }
        composeTestRule.waitForIdle()

        // Open and edit README.md
        composeTestRule.onNodeWithTag("${HostControlTestTags.FILE_ROW_PREFIX}README.md").performClick()
        waitUntil { viewModel.uiState.value.openFile != null && !viewModel.uiState.value.isBusy }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.FILE_EDITOR_INPUT).performTextInput("\nWave 4 verified")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.FILE_EDITOR_SAVE).assertIsEnabled().performClick()
        waitUntil {
            savedFileContent.get().contains("Wave 4 verified") &&
                !viewModel.uiState.value.isBusy &&
                viewModel.uiState.value.bannerMessage?.startsWith("Saved ") == true
        }
        viewModel.closeTextFile()
        composeTestRule.waitForIdle()

        // Multipart streaming upload
        viewModel.uploadFileToWorkspace("hello.txt", "hi".toByteArray(), "text/plain")
        waitUntil {
            uploadedMultipartReceived.get() &&
                !viewModel.uiState.value.isBusy &&
                viewModel.uiState.value.bannerMessage?.startsWith("Uploaded 'hello.txt'") == true
        }
        composeTestRule.waitForIdle()

        // Switch to Git submode, stage all, and commit
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${WorkspaceSubMode.GIT.name}").performClick()
        waitUntil {
            viewModel.uiState.value.workspaceSubMode == WorkspaceSubMode.GIT &&
                viewModel.uiState.value.gitStatus != null &&
                !viewModel.uiState.value.isLoading &&
                !viewModel.uiState.value.isBusy
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.GIT_STAGE_ALL_BUTTON).assertIsEnabled().performClick()
        waitUntil {
            receivedRestRequests.any { it.first == "POST" && it.second.startsWith("/api/git/review/stage") } &&
                !viewModel.uiState.value.isBusy &&
                viewModel.uiState.value.bannerMessage == "Staged all changes."
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.GIT_COMMIT_INPUT).performTextInput("feat: ship wave 4")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.GIT_COMMIT_BUTTON).assertIsEnabled().performClick()
        waitUntil {
            gitCommitMessage.get() == "feat: ship wave 4" &&
                !viewModel.uiState.value.isBusy &&
                viewModel.uiState.value.bannerMessage == "Committed staged changes."
        }
    }

    @Test
    fun runtimeSubagentsProcessesAndMemoryGraphFlow() {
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

        // Runtime -> Subagents
        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.RUNTIME.name}").performClick()
        waitUntil { viewModel.uiState.value.activeSubagentSnapshots.isNotEmpty() && !viewModel.uiState.value.isLoading }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBAGENT_CARD_PREFIX}sub-1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Tail").performClick()
        waitUntil { receivedRpcMethods.contains(GatewayMethods.SUBAGENT_TAIL) && !viewModel.uiState.value.isBusy }
        viewModel.closeSubagentTail()
        composeTestRule.waitForIdle()

        // Runtime -> Processes
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${RuntimeSubMode.PROCESSES.name}").performClick()
        waitUntil { viewModel.uiState.value.backgroundProcesses.isNotEmpty() && !viewModel.uiState.value.isLoading }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HostControlTestTags.PROCESS_CARD_PREFIX}proc-1").assertIsDisplayed()

        // Runtime -> Memory & Learning Graph
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${RuntimeSubMode.MEMORY.name}").performClick()
        waitUntil { viewModel.uiState.value.learningGraph != null && !viewModel.uiState.value.isLoading }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HostControlTestTags.MEMORY_NODE_PREFIX}mem-1").assertIsDisplayed()

        // Destructive "Reset Memory" guard requires explicit AlertDialog confirmation
        composeTestRule.onNodeWithText("Reset Memory").performClick()
        composeTestRule.onNodeWithText("Reset memory store?").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").performClick()
        composeTestRule.onNodeWithText("Reset memory store?").assertDoesNotExist()
    }

    @Test
    fun configEnvEnforcesFlagSecureAndOpsRunsDoctorAndLogs() {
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

        // Switch to Config -> .env Secrets and assert FLAG_SECURE is active on host window
        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.CONFIG.name}").performClick()
        waitUntil { viewModel.uiState.value.configSchemaFields.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${ConfigSubMode.ENV.name}").performClick()
        waitUntil { viewModel.uiState.value.envVars.isNotEmpty() }
        composeTestRule.waitForIdle()

        val flagsWhileInEnv = composeTestRule.activity.window.attributes.flags
        assertTrue(
            "Expected FLAG_SECURE to be set while viewing .env secrets",
            (flagsWhileInEnv and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        // Add secret via sheet
        composeTestRule.onNodeWithTag(HostControlTestTags.ENV_ADD_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.ENV_KEY_INPUT).performTextInput("CUSTOM_KEY")
        composeTestRule.onNodeWithTag(HostControlTestTags.ENV_VALUE_INPUT).performTextInput("secret-val-123")
        composeTestRule.onNodeWithTag(HostControlTestTags.ENV_SAVE_BUTTON).performClick()
        waitUntil { envSavedKey.get() == "CUSTOM_KEY" && !viewModel.uiState.value.isBusy }
        composeTestRule.waitForIdle()

        // Navigate away to Ops -> FLAG_SECURE must be cleared
        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.OPS.name}").performClick()
        waitUntil { viewModel.uiState.value.usageAnalytics != null }
        composeTestRule.waitForIdle()

        val flagsAfterLeavingEnv = composeTestRule.activity.window.attributes.flags
        assertFalse(
            "Expected FLAG_SECURE to be cleared after leaving .env secrets",
            (flagsAfterLeavingEnv and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        // Check Live Logs
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${OpsSubMode.LOGS.name}").performClick()
        waitUntil { viewModel.uiState.value.logLines.isNotEmpty() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.LOG_LINES_BOX).assertIsDisplayed()

        // Check Maintenance: Doctor + Security Audit
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${OpsSubMode.MAINTENANCE.name}").performClick()
        waitUntil { viewModel.uiState.value.updateCheck != null }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.OPS_DOCTOR_BUTTON).performClick()
        waitUntil { viewModel.uiState.value.activeOpsAction?.name == "doctor" }
        assertEquals(0, viewModel.uiState.value.activeOpsAction?.exitCode)
    }

    @Test
    fun killBackgroundProcess_confirmsViaDialogAndSendsOwningSessionIdWithProcessId() {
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
        waitUntil { viewModel.uiState.value.subagentRoster.isNotEmpty() && !viewModel.uiState.value.isLoading }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${RuntimeSubMode.PROCESSES.name}").performClick()
        waitUntil { viewModel.uiState.value.backgroundProcesses.any { it.sessionId == "proc-child-9" } }
        composeTestRule.waitForIdle()

        assertEquals("sess-root-1", viewModel.uiState.value.processOwnerSessions["proc-child-9"])
        composeTestRule.onNodeWithTag("${HostControlTestTags.PROCESS_CARD_PREFIX}proc-child-9").assertIsDisplayed()

        // Tap Kill on the child process card (last Kill button belongs to proc-child-9 card)
        composeTestRule.onAllNodesWithText("Kill").onLast().performClick()
        composeTestRule.onNodeWithText("Terminate background process?").assertIsDisplayed()
        assertFalse(
            "PROCESS_KILL must wait for AlertDialog confirmation",
            receivedRpcMethods.contains(GatewayMethods.PROCESS_KILL),
        )

        // Confirm inside AlertDialog
        composeTestRule.onAllNodesWithText("Kill").onLast().performClick()
        waitUntil { receivedRpcMethods.contains(GatewayMethods.PROCESS_KILL) }

        val killFrame = receivedRpcFrames.last {
            it["method"]?.jsonPrimitive?.content == GatewayMethods.PROCESS_KILL
        }
        val params = killFrame["params"]!!.jsonObject
        assertEquals("sess-root-1", params["session_id"]?.jsonPrimitive?.content)
        assertEquals("proc-child-9", params["process_id"]?.jsonPrimitive?.content)
    }

    @Test
    fun configSettings_organizesCategoriesBehindMenusSearchAndEditSheet() {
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

        // Open Config -> Settings: lands on top-level categorized menu with fields hidden
        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.CONFIG.name}").performClick()
        waitUntil { viewModel.uiState.value.configSchemaFields.isNotEmpty() }
        composeTestRule.waitForIdle()

        assertEquals(null, viewModel.uiState.value.selectedConfigCategory)
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}agent"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}agent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_FIELD_ROW_PREFIX}agent.max_turns").assertDoesNotExist()

        // Drill into Agent category -> compact setting row shown
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}agent").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_FIELD_ROW_PREFIX}agent.max_turns").assertIsDisplayed()

        // Tap setting row -> focused edit sheet opens & saves numeric JSON
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_FIELD_ROW_PREFIX}agent.max_turns").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_EDIT_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_EDIT_INPUT).performTextReplacement("40")
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_EDIT_SAVE).performClick()
        waitUntil { savedConfigPatch.get().contains("\"max_turns\":40") && !viewModel.uiState.value.isBusy }
        composeTestRule.waitForIdle()

        // Back button returns to categories menu; search finds field directly across categories
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_MENU_LIST)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}agent"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}agent").assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_SEARCH_INPUT).performTextInput("max turns")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${HostControlTestTags.CONFIG_FIELD_ROW_PREFIX}agent.max_turns").assertIsDisplayed()
    }

    @Test
    fun hostScreen_removesTopRefreshAndMovesAppSettingsToConfigSettings() {
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        var appearanceOpenedCount = 0
        var linkPreviewsEnabled by mutableStateOf(true)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                HostControlScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenAppearanceSheet = { appearanceOpenedCount += 1 },
                    onOpenMachineSheet = {},
                    onRequestAddMachine = {},
                    onLaunchExternalUrl = {},
                    linkPreviewsEnabled = linkPreviewsEnabled,
                    onLinkPreviewsChange = { linkPreviewsEnabled = it },
                )
            }
        }

        // Top-right Host refresh icon button removed
        composeTestRule.onNodeWithTag(HostControlTestTags.REFRESH_BUTTON).assertDoesNotExist()

        // Config > Settings now hosts APP SETTINGS (Appearance, Android 16 System, Link previews)
        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.CONFIG.name}").performClick()
        waitUntil { viewModel.uiState.value.configSchemaFields.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("APP SETTINGS").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_APPEARANCE_ROW).performClick()
        assertEquals(1, appearanceOpenedCount)

        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LINK_PREVIEWS_SWITCH).performClick()
        assertFalse(linkPreviewsEnabled)

        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Android 16 System").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LIVE_UPDATES_ROW).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_PIN_WIDGET_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_PIN_WIDGET_ROW).assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_APPEARANCE_ROW).assertIsDisplayed()

        // Searching filters App Settings and clears query when drilling into Android 16 System
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_SEARCH_INPUT).performTextInput("appearance")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_APPEARANCE_ROW).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).assertDoesNotExist()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_SEARCH_INPUT).performTextReplacement("widget")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_PIN_WIDGET_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_PIN_WIDGET_ROW).assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).performClick()
        composeTestRule.waitForIdle()

        // Ops > Ops & Update no longer shows Android 16 System or Appearance
        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.OPS.name}").performClick()
        composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${OpsSubMode.MAINTENANCE.name}").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Android 16 System").assertDoesNotExist()
        composeTestRule.onNodeWithText("Live Updates Settings").assertDoesNotExist()
        composeTestRule.onNodeWithText("Pin Home Widget").assertDoesNotExist()
        composeTestRule.onNodeWithText("Appearance").assertDoesNotExist()
        composeTestRule.onNodeWithText("Paired Hosts").assertIsDisplayed()
        composeTestRule.onNodeWithText("Manage Hosts").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add Host").assertIsDisplayed()
    }

    @Test
    fun hostConfig_showsBatteryOptimizationStatusAndDarkModeLightInk() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val powerManager = context.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, false)

        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        var capturedDarkContentColor = Color.Unspecified

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true, animatePaletteTransition = false) {
                capturedDarkContentColor = LocalContentColor.current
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

        assertTrue(
            "Expected light root ink in dark Host screen, got $capturedDarkContentColor",
            capturedDarkContentColor.luminance() > 0.5f,
        )

        composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}${HostControlTab.CONFIG.name}").performClick()
        waitUntil { viewModel.uiState.value.configSchemaFields.isNotEmpty() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.APP_BATTERY_OPTIMIZATION_ROW).assertIsDisplayed()
        composeTestRule.onNodeWithText("Recommended: open App Info", substring = true).assertIsDisplayed()

        // Searchable by "battery"
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_SEARCH_INPUT).performTextInput("battery")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_BATTERY_OPTIMIZATION_ROW).assertIsDisplayed()

        // Drill into Android 16 System screen (resets query) and verify Background Reliability section
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_SEARCH_INPUT).performTextReplacement("")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("BACKGROUND RELIABILITY").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_SYSTEM_BATTERY_OPTIMIZATION_ROW).assertIsDisplayed()

        // Simulate user granting unrestricted battery optimization and returning (ON_RESUME)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, true)
        composeTestRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        composeTestRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Unrestricted", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Unrestricted", substring = true).assertIsDisplayed()
    }

    private fun createHostDispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val method = request.method.orEmpty()
            val path = request.path.orEmpty()
            val body = request.body.readUtf8()
            receivedRestRequests.add(method to path)

            return when {
                path == "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"ws-ticket-host"}""")
                path.startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(createWsListener())
                path.startsWith("/api/fs/default-cwd") -> jsonResponse("""{"cwd":"/home/jason/projects/Hylo","branch":"main"}""")
                path.startsWith("/api/fs/list") -> jsonResponse("""{"entries":[{"name":"docs","path":"/home/jason/projects/Hylo/docs","isDirectory":true},{"name":"README.md","path":"/home/jason/projects/Hylo/README.md","isDirectory":false}]}""")
                path.startsWith("/api/fs/read-text") -> jsonResponse("""{"binary":false,"byteSize":12,"language":"markdown","mimeType":"text/markdown","path":"/home/jason/projects/Hylo/README.md","text":"# Hylo","truncated":false}""")
                path.startsWith("/api/fs/write-text") -> {
                    val content = HyloJson.parseToJsonElement(body).jsonObject["content"]?.jsonPrimitive?.content.orEmpty()
                    savedFileContent.set(content)
                    jsonResponse("""{"ok":true,"path":"/home/jason/projects/Hylo/README.md","byteSize":${content.length}}""")
                }
                path.startsWith("/api/files/upload-stream") -> {
                    if (request.getHeader("Content-Type")?.startsWith("multipart/form-data") == true) {
                        uploadedMultipartReceived.set(true)
                    }
                    jsonResponse("""{"ok":true,"path":"/home/jason/projects/Hylo/hello.txt"}""")
                }
                path.startsWith("/api/git/status") -> jsonResponse("""{"branch":"main","ahead":1,"behind":0,"staged":1,"unstaged":1,"untracked":0,"added":10,"removed":2,"files":[{"path":"README.md","staged":false,"unstaged":true,"untracked":false,"conflicted":false}]}""")
                path.startsWith("/api/git/review/list") -> jsonResponse("""{"files":[{"path":"README.md","added":10,"removed":2,"status":"modified","staged":false}],"base":"main"}""")
                path.startsWith("/api/git/branches") -> jsonResponse("""{"branches":[{"name":"main","checkedOut":true,"isDefault":true,"isRemote":false}]}""")
                path.startsWith("/api/git/worktrees") -> jsonResponse("""{"worktrees":[{"path":"/home/jason/projects/Hylo","branch":"main","isMain":true,"detached":false,"locked":false}]}""")
                path.startsWith("/api/git/review/ship-info") -> jsonResponse("""{"ghReady":true,"pr":null}""")
                path.startsWith("/api/git/review/pr-list") -> jsonResponse("""{"ghReady":true,"prs":[]}""")
                path.startsWith("/api/git/review/commit") -> {
                    gitCommitMessage.set(HyloJson.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content.orEmpty())
                    jsonResponse("""{"ok":true}""")
                }
                path.startsWith("/api/memory") -> jsonResponse("""{"active":"built-in","providers":[],"builtin_files":{"memory":1200,"user":400}}""")
                path.startsWith("/api/learning/graph") -> jsonResponse("""{"nodes":[{"id":"mem-1","label":"Use Compose ModalBottomSheet","kind":"memory","category":"android","useCount":4}],"edges":[],"clusters":[],"memory":[],"stats":{"nodes":1,"related_edges":0,"linked_nodes":0,"memory_nodes":1,"learned_skills":0,"categories":1}}""")
                path.startsWith("/api/curator") -> jsonResponse("""{"enabled":true,"paused":false}""")
                path.startsWith("/api/config/schema") -> jsonResponse("""{"fields":{"agent.max_turns":{"type":"int","description":"Max turns per session","category":"agent"}},"category_order":["agent"]}""")
                path.startsWith("/api/config/issues") -> jsonResponse("""{"issues":[]}""")
                path.startsWith("/api/config") && method == "GET" -> jsonResponse("""{"agent":{"max_turns":25}}""")
                path.startsWith("/api/config") && method == "PUT" -> {
                    savedConfigPatch.set(body)
                    jsonResponse("""{"ok":true}""")
                }
                path.startsWith("/api/env") && method == "GET" -> jsonResponse("""{"OPENAI_API_KEY":{"is_set":true,"redacted_value":"sk-***99","description":"OpenAI key","category":"providers","is_password":true}}""")
                path.startsWith("/api/env") && method == "PUT" -> {
                    envSavedKey.set(HyloJson.parseToJsonElement(body).jsonObject["key"]?.jsonPrimitive?.content.orEmpty())
                    jsonResponse("""{"ok":true,"key":"${envSavedKey.get()}","config_updates":[]}""")
                }
                path.startsWith("/api/analytics/usage") -> jsonResponse("""{"period_days":30,"daily":[],"by_model":[{"model":"gemini-4","provider":"google","input_tokens":5000,"output_tokens":2000,"estimated_cost":0.12,"sessions":4,"api_calls":12}],"totals":{"total_input":5000,"total_output":2000,"total_estimated_cost":0.12,"total_sessions":4,"total_api_calls":12},"tools":[{"tool":"terminal","count":9,"percentage":75.0}]}""")
                path.startsWith("/api/logs") -> jsonResponse("""{"file":"agent","lines":["2026-12-15 INFO Gateway started","2026-12-15 INFO Ready"]}""")
                path.startsWith("/api/hermes/update/check") -> jsonResponse("""{"install_method":"git","current_version":"0.9.0","update_available":false,"can_apply":true,"channel_selectable":true,"channel":"stable","update_command":"hermes update"}""")
                path.startsWith("/api/ops/doctor") -> jsonResponse("""{"ok":true,"pid":4242,"name":"doctor"}""")
                path.startsWith("/api/actions/doctor/status") -> jsonResponse("""{"name":"doctor","running":false,"exit_code":0,"pid":4242,"lines":["[ok] SQLite healthy","[ok] Gateway reachable"]}""")
                else -> jsonResponse("""{"ok":true}""")
            }
        }
    }

    private fun createWsListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-host","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text).jsonObject
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            receivedRpcMethods.add(method)
            receivedRpcFrames.add(frame)
            val resultJson = when (method) {
                GatewayMethods.CLIENT_HELLO -> """{"protocol_version":"hermes-gateway-v1","server_version":"0.9.0","capabilities":{"session_authority":true}}"""
                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST -> """{"profiles":[{"name":"default","is_default":true,"active":true}]}"""
                GatewayMethods.SUBAGENT_ROSTER -> """{"sessions":[{"session_id":"sess-root-1","subagents":1,"background":0,"tasks":[{"subagent_id":"sub-1","goal":"Run tests","status":"running","started_at":1797299000.0}]}]}"""
                GatewayMethods.DELEGATION_STATUS -> """{"active":[{"subagent_id":"sub-1","goal":"Run tests","status":"running","model":"gpt-5","tool_count":3,"owner_agent_session_id":"sess-root-1"}],"paused":false,"max_spawn_depth":2,"max_concurrent_children":4}"""
                GatewayMethods.SUBAGENT_LIST -> """{"subagents":[{"subagent_id":"sub-1","goal":"Run tests","status":"running","model":"gpt-5","tool_count":3}],"delegations":[]}"""
                GatewayMethods.SUBAGENT_TAIL -> """{"subagent_id":"sub-1","available":true,"text":"Running pytest... OK","truncated":false}"""
                GatewayMethods.AGENTS_LIST -> """{"processes":[{"session_id":"proc-1","command":"./gradlew test","status":"running","uptime":14}]}"""
                GatewayMethods.PROCESS_LIST -> {
                    val reqSid = frame["params"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content
                    if (reqSid == "sess-root-1") {
                        """{"processes":[{"session_id":"proc-child-9","command":"pytest -v","status":"running","uptime":12}]}"""
                    } else {
                        """{"processes":[]}"""
                    }
                }
                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$resultJson}""")
        }
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun waitUntil(timeoutMs: Long = 15_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun securityAndStateHygiene_blocksPathTraversalAndResetsOnMachineSwitchAndToleratesTransientPollingErrors() {
        assertEquals(
            "authorized_keys",
            HostControlViewModel.sanitizeWorkspaceEntryName("../../.ssh/authorized_keys"),
        )
        assertEquals(null, HostControlViewModel.sanitizeWorkspaceEntryName(".."))
        assertEquals(null, HostControlViewModel.sanitizeWorkspaceEntryName("."))
        assertEquals(null, HostControlViewModel.sanitizeWorkspaceEntryName("   "))

        val doctorPollAttempt = AtomicInteger(0)
        val envSecret = AtomicReference("super-secret-token")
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

        // Wait until default workspace path is loaded before testing upload sanitization
        waitUntil { viewModel.uiState.value.currentPath.isNotBlank() }

        // Traversal filename is rejected before any PUT/upload reaches the host
        val reqCountBefore = receivedRestRequests.size
        viewModel.createNewWorkspaceFile("../../.ssh/authorized_keys", "ssh-rsa bad")
        assertTrue(viewModel.uiState.value.errorMessage?.contains("Invalid") == true)
        viewModel.uploadFileToWorkspace("../escape.txt", "bad".toByteArray(), "text/plain")
        assertTrue(viewModel.uiState.value.errorMessage?.contains("Invalid") == true)
        assertEquals(reqCountBefore, receivedRestRequests.size)

        // Blank currentPath guard: keep /api/fs/default-cwd failing so currentPath stays blank
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().startsWith("/api/fs/default-cwd")) {
                    return MockResponse().setResponseCode(503).setBody("""{"detail":"starting"}""")
                }
                return createHostDispatcher().dispatch(request)
            }
        }
        val blankVm = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        val blankCollectorScope = CoroutineScope(Dispatchers.Main.immediate)
        blankCollectorScope.launch { blankVm.uiState.collect { } }
        waitUntil { !blankVm.uiState.value.isLoading && blankVm.uiState.value.machine != null }
        assertTrue(blankVm.uiState.value.currentPath.isBlank())
        blankVm.createNewWorkspaceFile("root_escape.txt", "nope")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val blankError = blankVm.uiState.value.errorMessage
        blankCollectorScope.cancel()
        assertTrue(blankError?.contains("loading") == true)

        // Transient HTTP 503 during background action polling recovers instead of leaving running = true stuck
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val method = request.method.orEmpty()
                val path = request.path.orEmpty()
                if (path.startsWith("/api/env/reveal") && method == "POST") {
                    return jsonResponse("""{"key":"OPENAI_API_KEY","value":"${envSecret.get()}"}""")
                }
                if (path.startsWith("/api/actions/doctor/status")) {
                    val attempt = doctorPollAttempt.incrementAndGet()
                    return if (attempt <= 2) {
                        MockResponse().setResponseCode(503).setBody("""{"detail":"restarting"}""")
                    } else {
                        jsonResponse("""{"name":"doctor","running":false,"exit_code":0,"pid":9001,"lines":["[ok] Recovered"]}""")
                    }
                }
                return createHostDispatcher().dispatch(request)
            }
        }
        viewModel.runDoctor()
        val pollDeadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < pollDeadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(250))
            if (doctorPollAttempt.get() >= 3 &&
                viewModel.uiState.value.activeOpsAction?.running == false &&
                viewModel.uiState.value.activeOpsAction?.lines?.contains("[ok] Recovered") == true
            ) {
                break
            }
            Thread.sleep(15)
        }
        assertTrue(doctorPollAttempt.get() >= 3)
        assertEquals(false, viewModel.uiState.value.activeOpsAction?.running)
        assertTrue(viewModel.uiState.value.activeOpsAction?.lines?.contains("[ok] Recovered") == true)

        // Switching primary machine clears stale workspace, env, and ops polling state
        runBlocking {
            vault.saveSessionToken("m-host-2", "session-token-host-2")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-host-2",
                    displayName = "Second Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_797_295_000_000L,
                ),
            )
            envSecret.set("second-secret")
        }
        waitUntil { viewModel.uiState.value.machine?.machineId == "m-host-2" }
        assertEquals(null, viewModel.uiState.value.activeOpsAction)
        assertTrue(viewModel.uiState.value.revealedEnvValues.isEmpty())

        // Explicit clearRevealedEnvValues clears revealed .env secrets when navigating away
        viewModel.selectTab(HostControlTab.CONFIG)
        viewModel.selectConfigSubMode(ConfigSubMode.ENV)
        waitUntil { viewModel.uiState.value.envVars.containsKey("OPENAI_API_KEY") }
        viewModel.revealEnvSecret("OPENAI_API_KEY")
        waitUntil { viewModel.uiState.value.revealedEnvValues["OPENAI_API_KEY"] == "second-secret" }
        assertFalse(viewModel.uiState.value.toString().contains("second-secret"))
        viewModel.clearRevealedEnvValues()
        assertTrue(viewModel.uiState.value.revealedEnvValues.isEmpty())
    }
}
