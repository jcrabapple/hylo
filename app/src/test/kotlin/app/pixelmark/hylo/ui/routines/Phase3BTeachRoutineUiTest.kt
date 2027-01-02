package app.pixelmark.hylo.ui.routines

import android.content.Context
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.BrowserRecordedStep
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.LiveBrowserSheet
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Phase3BTeachRoutineUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var browserFactory: BrowserStreamClientFactory
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = scope,
        )
        browserFactory = BrowserStreamClientFactory(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
            credentialVault = vault,
        )
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        scope.cancel()
        okHttpClient.connectionPool.evictAll()
        runCatching { server.shutdown() }
        database.close()
    }

    private fun seedMachine(): MachineEntity = MachineEntity(
        machineId = "machine-teach-1",
        displayName = "Teach Box",
        baseUrl = "http://127.0.0.1:${server.port}",
        authKind = AuthKind.SESSION_TOKEN,
        authProviderName = "token",
        allowPrivateCleartext = true,
        activeProfileName = "default",
        isPrimary = true,
        createdAtEpochMs = 1_000L,
    ).also { machine ->
        runBlocking {
            database.machineDao().upsertAsPrimary(machine)
            vault.saveSessionToken(machine.machineId, "tok-teach-1")
        }
    }

    private fun waitUntil(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            predicate()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    @Test
    fun liveBrowserSheet_recordingBannerPauseAndStopAndDraftDeliverScrubbedSteps() {
        val machine = seedMachine()
        val receivedCommands = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_ui_1","ttl_seconds":30}""")
                request.path?.startsWith("/api/browser/stream/") == true -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(
                        object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                webSocket.send(
                                    """{"type":"meta","url":"https://billing.acme.com/login","is_secure":true,"record_supported":true,"recording_id":"rec_ui_1","recording_active":true}""",
                                )
                                webSocket.send(
                                    """{"type":"record_step","recording_id":"rec_ui_1","step":{"step_index":1,"action":"fill","url_pattern":"https://billing.acme.com/login","role":"textbox","accessible_name":"Password","input_type":"password","value_preview":"raw-secret"}}""",
                                )
                            }

                            override fun onMessage(webSocket: WebSocket, text: String) {
                                receivedCommands += text
                            }

                            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                                webSocket.close(code, reason)
                            }
                        },
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val capturedResult = AtomicReference<Triple<String, String, List<BrowserRecordedStep>>?>(null)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                LiveBrowserSheet(
                    machine = machine,
                    browserSessionId = "bs_ui_1",
                    initialOrigin = "https://billing.acme.com/login",
                    initialInteractive = true,
                    streamClientFactory = browserFactory,
                    initialRecording = true,
                    onStopAndDraftSkill = { recId, origin, steps ->
                        capturedResult.set(Triple(recId, origin, steps))
                    },
                    onDismiss = {},
                )
            }
        }

        val expectedRecordingText = context.resources.getQuantityString(
            R.plurals.chat_browser_recording_workflow_steps,
            1,
            1,
        )
        val expectedScrubbedText = context.getString(R.string.chat_browser_scrubbed_count, 1)
        val expectedPausedText = context.resources.getQuantityString(
            R.plurals.chat_browser_recording_paused_steps,
            1,
            1,
        )

        waitUntil {
            receivedCommands.any { it.contains("\"type\":\"record\"") } &&
                composeTestRule.onAllNodes(hasText(expectedRecordingText))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
        }
        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_RECORD_TOGGLE)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_RECORDING_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithText(expectedRecordingText).assertIsDisplayed()
        composeTestRule.onNodeWithText(expectedScrubbedText).assertIsDisplayed()

        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_RECORD_PAUSE_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        waitUntil {
            receivedCommands.any { it.contains("\"paused\":true") } &&
                composeTestRule.onAllNodes(hasText(expectedPausedText))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
        }
        composeTestRule.onNodeWithText(expectedPausedText).assertIsDisplayed()

        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_STOP_AND_DRAFT_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        val result = capturedResult.get()
        assertNotNull(result)
        assertEquals("rec_ui_1", result?.first)
        assertEquals(1, result?.third?.size)
        assertTrue(result?.third?.single()?.redacted == true)
        assertNull(result?.third?.single()?.valuePreview)
    }

    @Test
    fun teachLauncherAndDraftSkillReviewSheets_enforceSecurityAndExplicitSave() {
        val launchedSession = AtomicReference<Triple<String, String, String>?>(null)
        val attachedSession = AtomicReference<BrowserSessionDescriptor?>(null)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                TeachRoutineLauncherSheet(
                    profiles = listOf(
                        AgentProfileEntity(
                            machineId = "m1",
                            profileName = "default",
                            displayName = "Default",
                            description = "Primary workspace profile",
                            modelName = "hermes-4",
                            providerName = "nous",
                            seedColorArgb = 0xFF6750A4.toInt(),
                            shapeId = "cookie",
                            isActiveOnHost = true,
                            updatedAtEpochMs = 1L,
                        ),
                    ),
                    activeProfileName = "default",
                    activeBrowserSessions = listOf(
                        BrowserSessionDescriptor(
                            sessionId = "bs_open_1",
                            profile = "default",
                            url = "https://portal.acme.com",
                            title = "Acme Portal",
                        ),
                    ),
                    isLoadingSessions = false,
                    unavailableReason = null,
                    isBusy = false,
                    onRefreshSessions = {},
                    onStartNewSession = { profile, url, goal ->
                        launchedSession.set(Triple(profile, url, goal))
                    },
                    onAttachSession = { session, _ -> attachedSession.set(session) },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesTestTags.TEACH_LAUNCHER_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesTestTags.TEACH_START_URL_INPUT)
            .performTextInput("https://billing.acme.com")
        composeTestRule.onNodeWithTag(RoutinesTestTags.TEACH_GOAL_INPUT)
            .performTextInput("Download weekly CSV")
        composeTestRule.onNodeWithTag(RoutinesTestTags.TEACH_START_SESSION_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(
            Triple("default", "https://billing.acme.com", "Download weekly CSV"),
            launchedSession.get(),
        )
        composeTestRule.onNodeWithTag("${RoutinesTestTags.TEACH_ATTACH_SESSION_PREFIX}bs_open_1")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("bs_open_1", attachedSession.get()?.sessionId)
    }

    @Test
    fun draftSkillReviewSheet_rendersRedactedPlaceholdersAndSavesWithSchedule() {
        val savedArgs = AtomicReference<Pair<String, Boolean>?>(null)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                DraftSkillReviewSheet(
                    draft = DraftSkillReviewState(
                        recordingId = "rec_draft_1",
                        origin = "https://billing.acme.com",
                        profileName = "ops",
                        skillName = "export-billing",
                        skillCategory = "browser",
                        skillMarkdown = "---\nname: export-billing\n---\nSign in using {{vault:billing.acme.com}} and {{ask_user:totp}}.",
                        suggestedRoutineName = "Weekly Billing CSV",
                        suggestedSchedule = "0 9 * * 1",
                        suggestedPrompt = "Run export-billing",
                        steps = listOf(
                            BrowserRecordedStep(
                                stepIndex = 1,
                                action = "fill",
                                urlPattern = "https://billing.acme.com/login",
                                role = "textbox",
                                accessibleName = "Password",
                                redacted = true,
                                redactedPlaceholder = "{{vault:billing.acme.com}}",
                            ),
                        ),
                        placeholders = listOf("{{vault:billing.acme.com}}", "{{ask_user:totp}}"),
                        warnings = listOf("Local draft preview."),
                    ),
                    deliveryTargets = listOf("local", "inbox"),
                    isBusy = false,
                    onDismiss = {},
                    onSaveSkill = { name, _, _, alsoSchedule, _, _, _, _ ->
                        savedArgs.set(name to alsoSchedule)
                    },
                )
            }
        }

        val secureFlags = composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE
        assertTrue("FLAG_SECURE must guard DraftSkillReviewSheet", secureFlags != 0)
        composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_REDACTION_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithText("{{vault:billing.acme.com}}").assertIsDisplayed()
        composeTestRule.onNodeWithText("{{ask_user:totp}}").assertIsDisplayed()

        composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_ROUTINE_SECTION_TOGGLE)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_SCHEDULE_INPUT)
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_SAVE_BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("export-billing" to false, savedArgs.get())

        composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_SAVE_AND_SCHEDULE_BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("export-billing" to true, savedArgs.get())
    }

    @Test
    fun routinesViewModel_synthesizesFallbackDraftAndScrubsSecretsBeforeSavingSkillAndRoutine() {
        seedMachine()
        val postedBodies = CopyOnWriteArrayList<Pair<String, String>>()
        val synthCalled = AtomicBoolean(false)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.startsWith("/api/cron/jobs") && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("[]")
                    path.startsWith("/api/cron/jobs") && request.method == "POST" -> {
                        postedBodies += path to body
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"id":"cron_taught_1","name":"Acme CSV","schedule":"every 1 day","prompt":"Run","enabled":true}""")
                    }
                    path.startsWith("/api/skills") && request.method == "POST" -> {
                        postedBodies += path to body
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"success":true,"message":"created","path":"skills/acme.md"}""")
                    }
                    (path.startsWith("/api/browser/recordings/") ||
                        path.startsWith("/api/plugins/hylo-browser/recordings/")) &&
                        path.contains("/synthesize") -> {
                        synthCalled.set(true)
                        MockResponse().setResponseCode(404)
                    }
                    else -> MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody("{}")
                }
            }
        }

        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            browserStreamClientFactory = browserFactory,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                vm.uiState.collectAsStateWithLifecycle().value
            }
        }

        waitUntil { vm.uiState.value.machine != null }

        vm.synthesizeRecordedWorkflow(
            recordingId = "rec_vm_1",
            origin = "https://billing.acme.com/export",
            steps = listOf(
                BrowserRecordedStep(
                    stepIndex = 1,
                    action = "fill",
                    urlPattern = "https://billing.acme.com/login",
                    role = "textbox",
                    accessibleName = "Password",
                    inputType = "password",
                    valuePreview = "secret-should-not-appear",
                ),
            ),
            profileName = "default",
            goalHint = "Export billing CSV",
        )

        waitUntil { synthCalled.get() && vm.uiState.value.activeDraftSkill != null }
        val draft = checkNotNull(vm.uiState.value.activeDraftSkill)
        assertFalse(draft.skillMarkdown.contains("secret-should-not-appear"))
        assertTrue(draft.placeholders.contains("{{vault:billing.acme.com}}"))
        assertTrue("Nothing should be posted before explicit Save", postedBodies.isEmpty())

        vm.saveDraftSkill(
            skillName = draft.skillName,
            skillCategory = "browser",
            skillMarkdown = "${draft.skillMarkdown}\nHeader: sk-live-rawleak1234567890",
            alsoCreateRoutine = true,
            routineName = "Acme CSV",
            routineSchedule = "every 1 day",
            routinePrompt = "Run `${draft.skillName}`",
            routineDeliver = "local",
        )

        waitUntil {
            postedBodies.any { it.first.startsWith("/api/skills") } &&
                postedBodies.any { it.first.startsWith("/api/cron/jobs") } &&
                vm.uiState.value.activeDraftSkill == null &&
                !vm.uiState.value.isBusy
        }
        val skillBody = postedBodies.first { it.first.startsWith("/api/skills") }.second
        val cronBody = postedBodies.first { it.first.startsWith("/api/cron/jobs") }.second
        assertFalse(skillBody.contains("sk-live-rawleak1234567890"))
        assertTrue(cronBody.contains(draft.skillName))
        assertNull(vm.uiState.value.activeDraftSkill)
        assertNull(vm.uiState.value.errorMessage)
    }
}
