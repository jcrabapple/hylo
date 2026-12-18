package app.pixelmark.hylo.ui.chat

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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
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
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.BrowserHandoffRequestParams
import app.pixelmark.hylo.core.protocol.ServerRequestMethods
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.ui.host.HostControlScreen
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.host.RuntimeSubMode
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Phase2LiveBrowserTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var engine: GatewaySessionEngine
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        okHttpClient = OkHttpClient()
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
    }

    @After
    fun tearDown() {
        engine.disconnect()
        scope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun browserHandoffCard_rendersOriginReasonAnd48dpTakeControlAction() {
        val takeControlClicks = AtomicInteger(0)
        val cancelClicks = AtomicInteger(0)
        val req = PendingServerRequest(
            id = "srq-bh-1",
            rawId = JsonPrimitive("srq-bh-1"),
            machineId = "m1",
            sessionId = "sess-1",
            method = ServerRequestMethods.BROWSER_HANDOFF,
            payload = ServerRequestPayload.BrowserHandoff(
                BrowserHandoffRequestParams(
                    sessionId = "sess-1",
                    browserSessionId = "profile-research",
                    profile = "research",
                    reason = "SSO sign-in required on portal",
                    category = "auth",
                    origin = "https://portal.example.com",
                ),
            ),
            receivedAtEpochMs = 1_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ServerRequestDeck(
                    inlineRequests = listOf(req),
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onTakeBrowserControl = { _, _ -> takeControlClicks.incrementAndGet() },
                    onCancelBrowserHandoff = { cancelClicks.incrementAndGet() },
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.SERVER_REQ_BROWSER_HANDOFF_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("https://portal.example.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("SSO sign-in required on portal").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.BROWSER_HANDOFF_TAKE_CONTROL_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, takeControlClicks.get())

        composeTestRule.onNodeWithTag(ChatTestTags.BROWSER_HANDOFF_CANCEL_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, cancelClicks.get())
    }

    @Test
    fun liveBrowserSheet_enforcesFlagSecureOnMountRestoresOnDisposeAndConfirmsHandBack() {
        var sheetVisible by mutableStateOf(true)
        val handedBack = AtomicBoolean(false)
        val machine = MachineEntity(
            machineId = "m1",
            displayName = "Host",
            baseUrl = "https://host.example.com",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = false,
            activeProfileName = "research",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                if (sheetVisible) {
                    LiveBrowserSheet(
                        machine = machine,
                        browserSessionId = "profile-research",
                        initialOrigin = "https://sso.example.com",
                        initialReason = "Complete 2FA login",
                        initialInteractive = true,
                        streamClientFactory = null,
                        onHandBackToBot = {
                            handedBack.set(true)
                            sheetVisible = false
                        },
                        onCancelHandoff = { sheetVisible = false },
                        onDismiss = { sheetVisible = false },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        val hasSecureWhileOpen =
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        assertTrue("FLAG_SECURE must be active while LiveBrowserSheet is open", hasSecureWhileOpen)

        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_ORIGIN_BAR).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_CANVAS).assertIsDisplayed()

        // Explicit confirmation dialog before resolving handoff back to bot
        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_HAND_BACK_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertFalse("onHandBackToBot must wait for confirmation dialog", handedBack.get())

        composeTestRule.onNodeWithTag(ChatTestTags.LIVE_BROWSER_HAND_BACK_CONFIRM_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(handedBack.get())

        composeTestRule.waitForIdle()
        val hasSecureAfterClose =
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        assertFalse("FLAG_SECURE must clear after LiveBrowserSheet disposes", hasSecureAfterClose)
    }

    @Test
    fun liveUpdateManager_browserHandoffNotificationIsTapToOpenWithZeroActions() {
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = engine,
            scope = scope,
        )
        val request = PendingServerRequest(
            id = "srq-bh-notif",
            rawId = JsonPrimitive("srq-bh-notif"),
            machineId = "m1",
            sessionId = "sess-1",
            method = ServerRequestMethods.BROWSER_HANDOFF,
            payload = ServerRequestPayload.BrowserHandoff(
                BrowserHandoffRequestParams(
                    sessionId = "sess-1",
                    browserSessionId = "profile-research",
                    origin = "https://github.com/login",
                ),
            ),
            receivedAtEpochMs = 1_000L,
        )

        val notification = manager.buildApprovalNotification(request)
        assertTrue(notification.actions.isNullOrEmpty())
        val title = notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        assertEquals("Browser takeover needed", title)
    }

    @Test
    fun hostRuntimeBrowsers_handlesStock404GracefullyAndRendersActiveBrowsers() {
        val server = MockWebServer()
        val return404 = AtomicBoolean(true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path?.startsWith("/api/browser/sessions") == true ||
                    request.path?.startsWith("/api/plugins/hylo-browser/sessions") == true -> {
                    if (return404.get()) {
                        MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}""")
                    } else {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """{"sessions":[{"session_id":"profile-research","profile":"research","url":"https://docs.example.com","title":"Docs Portal","viewport_width":1280,"viewport_height":800,"status":"active","idle_s":12.0}]}""",
                            )
                    }
                }
                else -> MockResponse().setResponseCode(200).setBody("""{"entries":[],"cwd":"/tmp"}""")
            }
        }
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            runBlocking {
                vault.saveSessionToken("m-browser-host", "tok-host")
                database.machineDao().upsertAsPrimary(
                    MachineEntity(
                        machineId = "m-browser-host",
                        displayName = "Host",
                        baseUrl = baseUrl,
                        authKind = AuthKind.SESSION_TOKEN,
                        authProviderName = "token",
                        allowPrivateCleartext = true,
                        activeProfileName = "research",
                        isPrimary = true,
                        createdAtEpochMs = 1_000L,
                    ),
                )
            }
            val vm = HostControlViewModel(
                machineDao = database.machineDao(),
                restClient = restClient,
                gatewaySessionEngine = engine,
            )

            composeTestRule.setContent {
                HyloExpressiveTheme {
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    HostControlScreen(
                        uiState = state,
                        viewModel = vm,
                        onOpenAppearanceSheet = {},
                        onOpenMachineSheet = {},
                        onRequestAddMachine = {},
                        onLaunchExternalUrl = {},
                    )
                }
            }

            composeTestRule.onNodeWithTag("${HostControlTestTags.TAB_PREFIX}RUNTIME").performClick()
            composeTestRule.onNodeWithTag("${HostControlTestTags.SUBMODE_PREFIX}${RuntimeSubMode.BROWSERS.name}")
                .performClick()

            composeTestRule.waitUntil(5_000L) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.browsersUnavailableReason != null
            }
            composeTestRule.onNodeWithText("Live browsers unavailable").assertIsDisplayed()

            // Switch server to return an active browser session and refresh
            return404.set(false)
            vm.refreshCurrentSection()
            composeTestRule.waitUntil(5_000L) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.browserSessions.isNotEmpty()
            }
            composeTestRule.onNodeWithTag("${HostControlTestTags.BROWSER_SESSION_CARD_PREFIX}profile-research")
                .assertIsDisplayed()
            composeTestRule.onNodeWithText("Docs Portal").assertIsDisplayed()
            composeTestRule.onNodeWithText("Peek").assertIsDisplayed()
            composeTestRule.onNodeWithText("Take Control").assertIsDisplayed()
        } finally {
            runCatching { server.shutdown() }
        }
    }
}
