package app.pixelmark.hylo.ui.routines

import android.content.Context
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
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
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.UserPreferences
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
import app.pixelmark.hylo.ui.agents.AgentsStudioScreen
import app.pixelmark.hylo.ui.agents.AgentsStudioTab
import app.pixelmark.hylo.ui.agents.AgentsStudioTestTags
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.shell.AgentSwitcherSheet
import app.pixelmark.hylo.ui.shell.StudioDeckTestTags
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Phase3EventTriggersAndPolishTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var engine: GatewaySessionEngine
    private lateinit var scope: CoroutineScope
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val validator = EndpointSecurityValidator()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
        engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = scope,
        )
        server = MockWebServer()
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        engine.disconnect()
        scope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun formatRoutineTimestamp_turnsIsoMicrosecondsIntoHumanReadableString() {
        val formatted = formatRoutineTimestamp(
            raw = "2026-12-11T14:15:45.743301-05:00",
            zoneId = ZoneId.of("America/New_York"),
        )
        assertFalse(formatted.contains("743301"))
        assertFalse(formatted.contains("T"))
        assertTrue(formatted.contains("Dec"))
        assertTrue(formatted.contains("2:15"))
    }

    @Test
    fun routinesHub_supportsFilteringSearchFallbackCreateDryRunDeliveriesAndFlagSecureSecret() {
        val triggersAvailable = AtomicBoolean(false)
        val createdTriggers = CopyOnWriteArrayList<String>()
        val openedSessions = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val method = request.method.orEmpty()
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path == "/api/auth/ws-ticket" -> json("""{"ticket":"ws-t-3a"}""")
                    path.startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(wsListener())
                    method == "GET" && path.startsWith("/api/cron/jobs") -> json(
                        """[{"id":"job-music","name":"Weekly New Music Digest","prompt":"Music","schedule_display":"0 14 * * 5","enabled":true,"state":"scheduled","deliver":"inbox","next_run_at":"2026-12-18T14:00:00-05:00","last_run_at":"2026-12-11T14:15:45.743301-05:00","profile_name":"default"}]""",
                    )
                    path.startsWith("/api/cron/delivery-targets") ->
                        json("""{"targets":[{"id":"local","name":"Local"},{"id":"inbox","name":"Inbox"}]}""")
                    method == "GET" && path.startsWith("/api/triggers") -> {
                        if (!triggersAvailable.get()) {
                            MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}""")
                        } else if (path.contains("/deliveries")) {
                            json(
                                """{"deliveries":[{"id":"del-1","status":"dispatched","received_at":"2026-12-16T09:12:00Z","summary":"PR #42 opened","reason":"matched repo=snakepit/hylo","run_session_id":"sess-trig-run-42"}]}""",
                            )
                        } else {
                            val listJson = if (createdTriggers.contains("Deploy Monitor")) {
                                """{"triggers":[{"id":"trig-1","name":"GitHub Issue Triage","source":"github","profile":"reviewer","enabled":true,"filter_expr":{"event_type":"issues.opened","repo":"snakepit/hylo"},"prompt":"Triage new issues","deliver":"teammate","runs_today":2,"max_runs_per_day":25,"last_triggered_at":"2026-12-16T09:12:00Z","last_status":"dispatched","webhook_url":"https://h.example/hooks/trig-1","has_signing_secret":true},{"id":"trig-2","name":"Deploy Monitor","source":"webhook","profile":"default","enabled":true,"filter_expr":{},"prompt":"Verify deploy","deliver":"teammate","runs_today":0,"max_runs_per_day":25,"webhook_url":"https://h.example/hooks/trig-2","has_signing_secret":true}]}"""
                            } else {
                                """{"triggers":[{"id":"trig-1","name":"GitHub Issue Triage","source":"github","profile":"reviewer","enabled":true,"filter_expr":{"event_type":"issues.opened","repo":"snakepit/hylo"},"prompt":"Triage new issues","deliver":"teammate","runs_today":2,"max_runs_per_day":25,"last_triggered_at":"2026-12-16T09:12:00Z","last_status":"dispatched","webhook_url":"https://h.example/hooks/trig-1","has_signing_secret":true}]}"""
                            }
                            json(listJson)
                        }
                    }
                    method == "POST" && path == "/api/triggers" -> {
                        val name = HyloJson.parseToJsonElement(body).jsonObject["name"]?.jsonPrimitive?.content.orEmpty()
                        createdTriggers.add(name)
                        json("""{"id":"trig-2","name":"$name","source":"webhook","profile":"default","enabled":true,"prompt":"Verify deploy","deliver":"teammate","webhook_url":"https://h.example/hooks/trig-2","has_signing_secret":true,"signing_secret":"whsec_phase3a_secret_987"}""")
                    }
                    method == "POST" && path == "/api/triggers/trig-1/test" -> {
                        json("""{"matched":true,"rendered_prompt":"Triage issue on snakepit/hylo","reason":"event_type=issues.opened matched"}""")
                    }
                    else -> json("""{"ok":true}""")
                }
            }
        }
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-p3a", "tok-p3a")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-p3a",
                    displayName = "Host",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            database.agentProfileDao().upsertAll(
                listOf(
                    sampleProfile("m-p3a", "default", "Default"),
                    sampleProfile("m-p3a", "reviewer", "Reviewer"),
                ),
            )
        }
        engine.connect("m-p3a", force = true)
        awaitCondition { engine.connectionState.value is ConnectionStatus.Connected }

        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = engine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val state by vm.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = state,
                    viewModel = vm,
                    onOpenSession = { _, _, sid, _, _ -> openedSessions.add(sid) },
                )
            }
        }

        // Filter & search checks
        awaitCondition { vm.uiState.value.cronJobs.isNotEmpty() && vm.uiState.value.eventTriggersUnavailableReason != null }
        composeTestRule.onNodeWithText("Weekly New Music Digest").assertIsDisplayed()

        // Events filter shows graceful unavailable fallback when gateway returns 404
        composeTestRule.onNodeWithTag("${RoutinesTestTags.ROUTINE_FILTER_PREFIX}${RoutineListFilter.EVENTS.name}")
            .performClick()
        composeTestRule.onNodeWithText("Event triggers unavailable").assertIsDisplayed()

        // Enable triggers endpoint and refresh
        triggersAvailable.set(true)
        vm.refreshCurrentTab()
        awaitCondition { vm.uiState.value.eventTriggers.isNotEmpty() }

        composeTestRule.onNodeWithTag("${RoutinesTestTags.TRIGGER_CARD_PREFIX}trig-1").assertIsDisplayed()
        composeTestRule.onNodeWithText("GitHub Issue Triage").assertIsDisplayed()

        // Search filter narrows items cleanly
        composeTestRule.onNodeWithTag("${RoutinesTestTags.ROUTINE_FILTER_PREFIX}${RoutineListFilter.ALL.name}")
            .performClick()
        composeTestRule.onNodeWithTag(RoutinesTestTags.ROUTINE_SEARCH_INPUT).performTextInput("GitHub Issue")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("GitHub Issue Triage").assertIsDisplayed()
        composeTestRule.onNodeWithText("Weekly New Music Digest").assertDoesNotExist()
        vm.setRoutineSearchQuery("")

        // Dry-run test
        composeTestRule.onNodeWithTag("${RoutinesTestTags.ROUTINE_FILTER_PREFIX}${RoutineListFilter.EVENTS.name}")
            .performClick()
        composeTestRule.onNodeWithText("Test").performClick()
        composeTestRule.onNodeWithTag(RoutinesTestTags.TRIGGER_TEST_DIALOG).assertIsDisplayed()
        composeTestRule.onNodeWithText("Run dry test").performClick()
        awaitCondition { vm.uiState.value.lastTriggerTestResult?.matched == true }
        composeTestRule.onNodeWithText("Matched filter").assertIsDisplayed()
        composeTestRule.onNodeWithText("Close").performClick()

        // Delivery history deep link
        composeTestRule.onNodeWithText("Logs").performClick()
        awaitCondition { vm.uiState.value.selectedTriggerDeliveries.isNotEmpty() }
        composeTestRule.onNodeWithTag(RoutinesTestTags.TRIGGER_DELIVERIES_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("Open in Chat").performClick()
        assertEquals(listOf("sess-trig-run-42"), openedSessions)

        // Create trigger -> FLAG_SECURE one-time secret dialog -> restores on dismiss
        composeTestRule.onNodeWithTag(RoutinesTestTags.NEW_TRIGGER_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(RoutinesTestTags.TRIGGER_SHEET_NAME).performTextInput("Deploy Monitor")
        composeTestRule.onNodeWithTag(RoutinesTestTags.TRIGGER_SHEET_PROMPT).performTextInput("Verify deploy")
        composeTestRule.onNodeWithTag(RoutinesTestTags.TRIGGER_SHEET_SUBMIT)
            .performScrollTo()
            .performClick()

        awaitCondition { vm.uiState.value.revealedTriggerSecret != null }
        composeTestRule.waitForIdle()
        val hasSecureOnDialog =
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        assertTrue("FLAG_SECURE must be active while EventTriggerSecretDialog is visible", hasSecureOnDialog)
        composeTestRule.onNodeWithTag(RoutinesTestTags.TRIGGER_SECRET_DIALOG).assertIsDisplayed()

        composeTestRule.onNodeWithText("Done").performClick()
        composeTestRule.waitForIdle()
        val hasSecureAfterDismiss =
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        assertFalse("FLAG_SECURE must restore after dismissing EventTriggerSecretDialog", hasSecureAfterDismiss)
    }

    @Test
    fun polishFixes_tabLabelAlignedDmIconModelDeduplicationAndAgentsNoDuplicateHero() {
        assertEquals("Tools", AgentsStudioTab.CAPABILITIES.label)

        var showSwitcher by mutableStateOf(true)
        val profiles = listOf(
            sampleProfile(
                machineId = "m-polish",
                profileName = "default",
                displayName = "Default",
                provider = "gemini",
                model = "gemini-4-hydrogen",
            ),
            sampleProfile(
                machineId = "m-polish",
                profileName = "architect",
                displayName = "Architect",
                provider = "",
                model = "default",
            ),
            sampleProfile(
                machineId = "m-polish",
                profileName = "qa",
                displayName = "Qa",
                provider = "",
                model = "default",
            ),
        )

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = json("""{"ok":true}""")
        }
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-polish", "tok-polish")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-polish",
                    displayName = "Host",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            database.agentProfileDao().upsertAll(profiles)
        }

        val agentsVm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = engine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val studioState by agentsVm.uiState.collectAsStateWithLifecycle()
                AgentsStudioScreen(
                    uiState = studioState,
                    viewModel = agentsVm,
                    onOpenBotChat = { _, _, _, _, _ -> },
                    onLaunchExternalUrl = {},
                )
                if (showSwitcher) {
                    AgentSwitcherSheet(
                        machineId = "m-polish",
                        activeProfileName = "default",
                        profiles = profiles,
                        preferences = UserPreferences(),
                        onSelectAgentProfile = {},
                        onThemeModeChange = {},
                        onPaletteSourceChange = {},
                        onAmoledDarkChange = {},
                        onCalmerMotionChange = {},
                        onDismiss = { showSwitcher = false },
                        onOpenTeammateDm = {},
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        // Deduplicated model name without redundant "gemini/gemini-4-hydrogen" prefix wrap
        composeTestRule.onNodeWithText("@default • gemini-4-hydrogen").assertIsDisplayed()
        // Acronym normalization on cached "Qa" profile (mounted in both AgentsStudioScreen and AgentSwitcherSheet)
        assertTrue(composeTestRule.onAllNodesWithText("QA").fetchSemanticsNodes().isNotEmpty())

        // Trailing DM icons on active ("default") vs inactive ("architect") rows share the same right edge
        val defaultDmBounds = composeTestRule
            .onNodeWithTag("${StudioDeckTestTags.AGENT_ROW_DM_PREFIX}default")
            .fetchSemanticsNode()
            .boundsInRoot
        val archDmBounds = composeTestRule
            .onNodeWithTag("${StudioDeckTestTags.AGENT_ROW_DM_PREFIX}architect")
            .fetchSemanticsNode()
            .boundsInRoot
        assertEquals(defaultDmBounds.right, archDmBounds.right, 1f)
        assertEquals(defaultDmBounds.left, archDmBounds.left, 1f)

        // Close switcher and inspect AgentsStudioScreen: Hero shows Default once, list shows Other profiles (2)
        showSwitcher = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Tools").assertIsDisplayed()
        composeTestRule.onNodeWithText("Other profiles (2)").assertIsDisplayed()
        assertEquals(1, composeTestRule.onAllNodesWithText("Default").fetchSemanticsNodes().size)
    }

    private fun sampleProfile(
        machineId: String,
        profileName: String,
        displayName: String,
        provider: String = "google",
        model: String = "gemini-4-hydrogen",
    ): AgentProfileEntity = AgentProfileEntity(
        machineId = machineId,
        profileName = profileName,
        displayName = displayName,
        description = "Teammate profile",
        modelName = model,
        providerName = provider,
        seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(profileName),
        shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(profileName),
        isActiveOnHost = profileName == "default",
        updatedAtEpochMs = 1_000L,
    )

    private fun wsListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-p3a","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text).jsonObject
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            val result = when (method) {
                GatewayMethods.CLIENT_HELLO -> """{"protocol_version":"hermes-gateway-v1","server_version":"0.9.0","capabilities":{"session_authority":true}}"""
                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST -> """{"profiles":[{"name":"default","is_default":true,"active":true}]}"""
                GatewayMethods.INBOX_LIST -> """{"items":[],"unread_count":0}"""
                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$result}""")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            runCatching { webSocket.close(code, reason) }
        }
    }

    private fun json(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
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
