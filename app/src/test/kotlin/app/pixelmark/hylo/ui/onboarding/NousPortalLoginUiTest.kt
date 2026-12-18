package app.pixelmark.hylo.ui.onboarding

import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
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
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.NousPortalClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.NousCloudAgent
import app.pixelmark.hylo.core.protocol.NousDeviceCodeResponse
import app.pixelmark.hylo.core.protocol.NousPortalOrg
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import app.pixelmark.hylo.ui.agents.AgentsStudioTestTags
import app.pixelmark.hylo.ui.agents.NousGatewayAccountCard
import app.pixelmark.hylo.ui.agents.NousGatewayAccountState
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class NousPortalLoginUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var engineScope: CoroutineScope
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var loopbackPkceServer: LoopbackPkceServer
    private var mockWebServer: MockWebServer? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        refreshCoordinator = TokenRefreshCoordinator(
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
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
        loopbackPkceServer = LoopbackPkceServer()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        engineScope.cancel()
        runCatching { mockWebServer?.shutdown() }
        database.close()
    }

    @Test
    fun onboardingNousPortalCard_signedOut_rendersAccessibleSignInButton() {
        val signInClicked = AtomicBoolean(false)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                OnboardingContent(
                    uiState = OnboardingUiState(),
                    snackbarHostState = SnackbarHostState(),
                    onUrlChanged = {},
                    onDisplayNameChanged = {},
                    onToggleAdvancedOptions = {},
                    onAllowPrivateCleartextChanged = {},
                    onCheckHost = {},
                    onSelectProvider = {},
                    onCancelPkce = {},
                    onOpenSessionTokenSheet = {},
                    onDismissSessionTokenSheet = {},
                    onSessionTokenChanged = {},
                    onToggleSessionTokenVisibility = {},
                    onVerifySessionToken = {},
                    onStartNousPortalSignIn = { signInClicked.set(true) },
                )
            }
        }

        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_SIGN_IN_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(signInClicked.get())
    }

    @Test
    fun onboardingNousPortalCard_deviceCodeState_rendersCodeCopiesAndHandlesActions() {
        val openedBrowser = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                OnboardingContent(
                    uiState = OnboardingUiState(
                        nousPortal = NousPortalOnboardingState(
                            isStartingLogin = true,
                            activeDeviceCode = NousDeviceCodeResponse(
                                deviceCode = "dev_1",
                                userCode = "CODE-7788",
                                verificationUri = "https://portal.nousresearch.com/device",
                                verificationUriComplete = "https://portal.nousresearch.com/device?user_code=CODE-7788",
                            ),
                        ),
                    ),
                    snackbarHostState = SnackbarHostState(),
                    onUrlChanged = {},
                    onDisplayNameChanged = {},
                    onToggleAdvancedOptions = {},
                    onAllowPrivateCleartextChanged = {},
                    onCheckHost = {},
                    onSelectProvider = {},
                    onCancelPkce = {},
                    onOpenSessionTokenSheet = {},
                    onDismissSessionTokenSheet = {},
                    onSessionTokenChanged = {},
                    onToggleSessionTokenVisibility = {},
                    onVerifySessionToken = {},
                    onOpenNousPortalBrowser = { openedBrowser.set(true) },
                    onCancelNousPortalSignIn = { cancelled.set(true) },
                )
            }
        }

        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_DEVICE_CODE_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_USER_CODE_TEXT).assertIsDisplayed()
        composeTestRule.onNodeWithText("Waiting for approval in Nous Portal...").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Copy verification code")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("CODE-7788", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_OPEN_BROWSER_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(openedBrowser.get())

        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_CANCEL_LOGIN_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(cancelled.get())
    }

    @Test
    fun onboardingNousPortalCard_signedInMultiOrgAndSleepingAgentWithoutDashboardUrl_remainsEnabled() {
        val selectedOrg = AtomicReference<NousPortalOrg?>(null)
        val connectedAgent = AtomicReference<NousCloudAgent?>(null)
        val runningAgent = NousCloudAgent(
            id = "ag_run",
            name = "Mercury",
            status = "RUNNING",
            isSleeping = false,
            health = "HEALTHY",
            dashboardUrl = "https://mercury.cloud.nousresearch.com",
        )
        val sleepingAgent = NousCloudAgent(
            id = "ag_sleep",
            name = "Dormant Box",
            status = "STOPPED",
            isSleeping = true,
            dashboardUrl = null,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                OnboardingContent(
                    uiState = OnboardingUiState(
                        nousPortal = NousPortalOnboardingState(
                            isSignedIn = true,
                            accountLabel = "pilot@nousresearch.com",
                            selectedOrgId = "org_1",
                            selectedOrgName = "Research",
                            availableOrgs = listOf(
                                NousPortalOrg(id = "org_1", slug = "research", name = "Research"),
                                NousPortalOrg(id = "org_2", slug = "personal", name = "Personal", isPersonal = true),
                            ),
                            cloudAgents = listOf(runningAgent, sleepingAgent),
                        ),
                    ),
                    snackbarHostState = SnackbarHostState(),
                    onUrlChanged = {},
                    onDisplayNameChanged = {},
                    onToggleAdvancedOptions = {},
                    onAllowPrivateCleartextChanged = {},
                    onCheckHost = {},
                    onSelectProvider = {},
                    onCancelPkce = {},
                    onOpenSessionTokenSheet = {},
                    onDismissSessionTokenSheet = {},
                    onSessionTokenChanged = {},
                    onToggleSessionTokenVisibility = {},
                    onVerifySessionToken = {},
                    onSelectNousPortalOrg = { selectedOrg.set(it) },
                    onConnectNousCloudAgent = { connectedAgent.set(it) },
                )
            }
        }

        composeTestRule.onNodeWithTag("${OnboardingTestTags.NOUS_PORTAL_ORG_CHIP_PREFIX}org_2").performClick()
        assertEquals("org_2", selectedOrg.get()?.id)

        composeTestRule.onNodeWithText("Connect").assertIsDisplayed()
        composeTestRule.onNodeWithText("Wake & Connect").assertIsDisplayed()

        // Critical edge case: sleeping agent without pre-populated dashboardUrl must remain enabled so click wakes it.
        composeTestRule.onNodeWithTag("${OnboardingTestTags.NOUS_PORTAL_CONNECT_AGENT_PREFIX}ag_sleep")
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("ag_sleep", connectedAgent.get()?.id)
    }

    @Test
    fun onboardingViewModel_oneTapCloudConnect_wakesMintsPassAndCompletesMachinePersistence() {
        val server = MockWebServer().also { mockWebServer = it }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val portalAndAgentUrl = "http://127.0.0.1:${server.port}"

        val header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"RS256"}""".toByteArray(Charsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(
                """{"sub":"usr_1","email":"pilot@nousresearch.com","org_id":"org_1","exp":1899999999}"""
                    .toByteArray(Charsets.UTF_8),
            )
        val portalJwt = "$header.$payload.sig"
        val passJwt = "$header.$payload.pass"

        kotlinx.coroutines.runBlocking {
            vault.saveNousPortalCredentials(
                accessToken = portalJwt,
                refreshToken = "rt_1",
                expiresAtEpochSeconds = 1_899_999_999L,
                portalBaseUrl = portalAndAgentUrl,
                userId = "usr_1",
                accountLabel = "pilot@nousresearch.com",
                orgId = "org_1",
                orgName = "Acme",
                scope = "inference:invoke cloud_agents:manage",
            )
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/agents?") || path == "/api/agents" -> MockResponse().setResponseCode(200).setBody(
                        """{"org":{"id":"org_1","name":"Acme"},"agents":[{"id":"ag_wake","name":"Wakeful Hermes","status":"STOPPED","isSleeping":true,"dashboardUrl":null}]}""",
                    )
                    path == "/api/agents/ag_wake/start" -> MockResponse().setResponseCode(200).setBody(
                        """{"agent":{"id":"ag_wake","name":"Wakeful Hermes","status":"RUNNING","isSleeping":false,"health":"HEALTHY","dashboardUrl":"$portalAndAgentUrl"}}""",
                    )
                    path == "/api/oauth/token" -> MockResponse().setResponseCode(200).setBody(
                        """{"access_token":"$passJwt","token_type":"Bearer","expires_in":900}""",
                    )
                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }

        val portalClient = NousPortalClient(
            okHttpClient = okHttpClient,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            defaultPortalBaseUrl = portalAndAgentUrl,
            allowPrivateCleartextPortal = true,
            delayFn = {},
        )
        val viewModel = OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = validator,
            loopbackPkceServer = loopbackPkceServer,
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            nousPortalClient = portalClient,
        )
        viewModel.onAllowPrivateCleartextChanged(true)

        val completedMachine = AtomicReference<String?>(null)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = { completedMachine.set(it) },
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            viewModel.uiState.value.nousPortal.cloudAgents.isNotEmpty()
        }

        composeTestRule.onNodeWithTag("${OnboardingTestTags.NOUS_PORTAL_CONNECT_AGENT_PREFIX}ag_wake")
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            completedMachine.get() != null
        }

        assertEquals("cloud_ag_wake", completedMachine.get())
        val savedMachine = kotlinx.coroutines.runBlocking {
            database.machineDao().getMachineById("cloud_ag_wake")
        }
        assertNotNull(savedMachine)
        assertEquals(AuthKind.NOUS_CLOUD_PASS, savedMachine?.authKind)
        val savedPass = kotlinx.coroutines.runBlocking {
            vault.getCredentials("cloud_ag_wake")
        }
        assertEquals(passJwt, savedPass?.accessToken)
    }

    @Test
    fun nousGatewayAccountCard_rendersDeviceCodeCopyAndOpenBrowser() {
        val openedUrl = AtomicReference<String?>(null)
        val cancelled = AtomicBoolean(false)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                NousGatewayAccountCard(
                    account = NousGatewayAccountState(
                        supported = true,
                        loggedIn = false,
                        activeSessionId = "gw_s1",
                        userCode = "NOUS-4242",
                        launchUrl = "https://portal.nousresearch.com/device",
                    ),
                    onStartSignIn = {},
                    onOpenBrowser = { openedUrl.set(it) },
                    onCancelSignIn = { cancelled.set(true) },
                    onDisconnect = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_NOUS_ACCOUNT_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_NOUS_DEVICE_CODE_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("NOUS-4242").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open browser").performClick()
        assertEquals("https://portal.nousresearch.com/device", openedUrl.get())
        composeTestRule.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled.get())
    }

    @Test
    fun nousGatewayAccountCard_signedOutAndExpiringDisconnectStatesWork() {
        val started = AtomicBoolean(false)
        val disconnected = AtomicBoolean(false)
        var cardState by mutableStateOf(
            NousGatewayAccountState(
                supported = true,
                loggedIn = false,
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                NousGatewayAccountCard(
                    account = cardState,
                    machineDisplayName = "Hylo Lab",
                    onStartSignIn = { started.set(true) },
                    onOpenBrowser = {},
                    onCancelSignIn = {},
                    onDisconnect = { disconnected.set(true) },
                )
            }
        }
        composeTestRule.runOnUiThread {
            cardState = cardState.copy(phoneAccountLabel = "pilot@nousresearch.com")
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_NOUS_PHONE_CONTEXT_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithText("Authorize Hylo Lab").assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_NOUS_SIGN_IN_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(started.get())

        started.set(false)
        composeTestRule.runOnUiThread {
            cardState = NousGatewayAccountState(
                supported = true,
                loggedIn = true,
                accountEmail = "pilot@nousresearch.com",
                planName = "Hermes Max",
                grantExpiresAt = "2027-02-01",
                grantExpiring = true,
                disconnectable = true,
                tokenPreview = "eyJ...ab12",
                sourceLabel = "Nous Portal",
                inheritedFromDefault = true,
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Nous Portal").assertIsDisplayed()
        composeTestRule.onNodeWithText("pilot@nousresearch.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hylo Lab").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hermes Max").assertIsDisplayed()
        composeTestRule.onNodeWithText("Token eyJ...ab12").assertIsDisplayed()
        composeTestRule.onNodeWithText("Inherited from default").assertIsDisplayed()
        composeTestRule.onNodeWithText("Re-sign in").performClick()
        assertTrue(started.get())

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_NOUS_DISCONNECT_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertFalse(disconnected.get())
        composeTestRule.onNodeWithText("Disconnect Nous Portal?").assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_NOUS_DISCONNECT_CONFIRM_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(disconnected.get())
    }
}
