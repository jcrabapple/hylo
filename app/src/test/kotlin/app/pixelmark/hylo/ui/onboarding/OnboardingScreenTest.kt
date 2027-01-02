package app.pixelmark.hylo.ui.onboarding

import android.content.Context
import android.os.Looper
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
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
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import java.io.File
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class OnboardingScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: HyloDatabase
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var prefsScope: CoroutineScope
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
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefsFile = File(tempFolder.newFolder("onboarding_prefs"), "prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)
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
        prefsScope.cancel()
        runCatching { mockWebServer?.shutdown() }
        database.close()
    }

    private fun buildViewModel(): OnboardingViewModel = OnboardingViewModel(
        restClient = restClient,
        endpointSecurityValidator = validator,
        loopbackPkceServer = loopbackPkceServer,
        credentialVault = vault,
        machineDao = database.machineDao(),
        gatewaySessionEngine = sessionEngine,
        preferencesRepository = preferencesRepository,
    )

    private fun hasSemanticsErrorContaining(substring: String): SemanticsMatcher =
        SemanticsMatcher("SemanticsProperties.Error contains '$substring'") { node ->
            val err = node.config.getOrNull(SemanticsProperties.Error)
            err != null && err.contains(substring, ignoreCase = true)
        }

    private fun awaitMainLooperCondition(
        description: () -> String,
        timeoutMillis: Long = 5_000,
        predicate: () -> Boolean,
    ) {
        try {
            composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                predicate()
            }
        } catch (timeout: Throwable) {
            throw AssertionError("Timed out waiting for condition (${description()})", timeout)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    @Test
    fun cleartextUrlWithoutOptIn_attachesSemanticsErrorRevealsPrivateLanSwitchAndKeeps48dpTargets() {
        val viewModel = buildViewModel()

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // Hero microcopy, zero double-header or codename leak, and default hidden/off state for private-LAN opt-in
        composeTestRule.onNodeWithText("Link your gateway").assertIsDisplayed()
        composeTestRule.onNodeWithText("Atelier Switchboard", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Back to Studio Deck").assertDoesNotExist()
        assertFalse(viewModel.uiState.value.allowPrivateCleartext)
        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).assertDoesNotExist()

        val checkHostLeft = composeTestRule
            .onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON)
            .performScrollTo()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
            .left

        val advancedToggleLeft = composeTestRule
            .onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE)
            .performScrollTo()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
            .left

        val advancedLabelLeft = composeTestRule
            .onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE, useUnmergedTree = true)
            .onChildren()
            .onFirst()
            .fetchSemanticsNode()
            .boundsInRoot
            .left

        val urlInputLeft = composeTestRule
            .onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .fetchSemanticsNode()
            .boundsInRoot
            .left

        // W2-D9 & DIRECTION-wave2-chat.md §6: Advanced network options aligns flush with Gateway URL & Check host
        // (0.dp horizontal contentPadding -> label sits at exact 24.dp icon + 6.dp spacer = 30.dp, not 42.dp!)
        val expectedIconPlusSpacerPx = with(composeTestRule.density) { 30.dp.toPx() }
        assertEquals(urlInputLeft, advancedToggleLeft, 0.5f)
        assertEquals(checkHostLeft, advancedToggleLeft, 0.5f)
        assertEquals(urlInputLeft + expectedIconPlusSpacerPx, advancedLabelLeft, 1.5f)

        // Enter private-LAN HTTP URL without opting in
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .performTextInput("http://192.168.1.67:9121")

        composeTestRule
            .onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON)
            .performScrollTo()
            .performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.urlError != null && !viewModel.uiState.value.isProbing
        }

        // Error is attached inside SemanticsProperties.Error on the URL field AND supportingText
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .assert(hasSemanticsErrorContaining("Allow private LAN or Tailscale HTTP"))
            .assertHeightIsAtLeast(48.dp)

        // The private-LAN cleartext opt-in switch is automatically revealed with >= 48.dp bounds
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH)
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        assertFalse(viewModel.uiState.value.allowPrivateCleartext)
    }

    @Test
    fun probingInteractiveVsEmptyProviders_branchesBetweenSegmentedProviderCardsAndFlagSecureSessionTokenSheet() {
        val providersBodyRef = AtomicReference(
            """{"providers":[{"name":"nous","display_name":"Nous","supports_password":false},{"name":"basic","display_name":"Basic","supports_password":true}]}""",
        )
        val authMeStatusRef = AtomicReference(401)
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.path?.substringBefore('?')) {
                        "/api/status" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                        "/api/auth/providers" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(providersBodyRef.get())
                        "/api/auth/me" -> {
                            val code = authMeStatusRef.get()
                            if (code == 200) {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""{"user_id":"operator-1","display_name":"Operator","provider":"session-token"}""")
                            } else {
                                MockResponse()
                                    .setResponseCode(401)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""{"error":"unauthorized","detail":"Invalid deployment session token"}""")
                            }
                        }
                        "/api/auth/ws-ticket" -> MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"error":"offline_test"}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server
        val baseUrl = "http://127.0.0.1:${server.port}"

        val completedMachineIds = CopyOnWriteArrayList<String>()
        val viewModel = buildViewModel()

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = { machineId -> completedMachineIds.add(machineId) },
                )
            }
        }
        composeTestRule.waitForIdle()

        // Reveal advanced network options and opt into private-LAN cleartext
        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performScrollTo().performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        // Branch 1: Interactive providers render M3E SegmentedListItem action cards (>= 48.dp)
        composeTestRule.onNodeWithText("Sign-in methods").performScrollTo().assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}nous")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Nous Account").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}basic")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Gateway password").assertIsDisplayed()

        // FLAG_SECURE is NOT set while no session-token sheet is open
        assertEquals(
            0,
            composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        // Branch 2: Empty providers response switches cleanly to FLAG_SECURE Deployment Session Token sheet
        providersBodyRef.set("""{"providers":[]}""")
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost?.providers?.isEmpty() == true &&
                !viewModel.uiState.value.isProbing
        }

        composeTestRule.onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT).assertIsDisplayed()
        assertTrue(
            "Expected FLAG_SECURE set while Deployment Session Token sheet is open",
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        // Dismissing the Session Token sheet MUST clear FLAG_SECURE cleanly
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.DISMISS_SESSION_TOKEN_SHEET_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(
            "Expected FLAG_SECURE cleared on Session Token sheet dismiss",
            0,
            composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        // Re-open the sheet from the fallback card (must expose a single click target with zero nested buttons)
        val fallbackRow = composeTestRule
            .onNodeWithTag(OnboardingTestTags.OPEN_SESSION_TOKEN_SHEET_BUTTON)
            .performScrollTo()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        val nestedClickableChildren = fallbackRow.onChildren().fetchSemanticsNodes().count { child ->
            child.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }
        assertEquals(
            "Session token fallback row must have zero nested clickable descendants",
            0,
            nestedClickableChildren,
        )
        fallbackRow.performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            "Expected FLAG_SECURE re-applied when Session Token sheet re-opens",
            (composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        // Invalid token -> 401 attaches error & purges candidate token from vault
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT)
            .performTextInput("invalid-secret-token-value")
        assertFalse(
            "OnboardingUiState.toString() must redact raw session token input",
            viewModel.uiState.value.toString().contains("invalid-secret-token-value"),
        )
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.VERIFY_SESSION_TOKEN_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.sessionTokenError != null && !viewModel.uiState.value.isAuthenticating
        }
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT)
            .assert(hasSemanticsErrorContaining("401"))

        // Valid token -> 200 saves machine, clears FLAG_SECURE, and exits onboarding
        authMeStatusRef.set(200)
        composeTestRule.onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT).performTextClearance()
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT)
            .performTextInput("valid-deploy-token-999")
        composeTestRule.onNodeWithTag(OnboardingTestTags.VERIFY_SESSION_TOKEN_BUTTON).performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            completedMachineIds.isNotEmpty()
        }

        assertEquals(
            "Expected FLAG_SECURE cleared after Session Token verification completes",
            0,
            composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        val savedId = completedMachineIds.single()
        runBlocking {
            val savedMachine = database.machineDao().getPrimaryMachine()
            assertNotNull(savedMachine)
            assertEquals(savedId, savedMachine?.machineId)
            assertEquals(AuthKind.SESSION_TOKEN, savedMachine?.authKind)
            assertEquals("session-token", savedMachine?.authProviderName)
            assertFalse(savedMachine.toString().contains("valid-deploy-token-999"))

            val creds = vault.getCredentials(savedId)
            assertNotNull(creds)
            assertEquals("valid-deploy-token-999", creds?.sessionToken)
            assertNull(creds?.accessToken)
            assertTrue(preferencesRepository.preferences.first().postConnectionPermissionPromptPending)
        }
    }

    @Test
    fun completingPkceFlow_redeemsLoopbackCallbackSavesMachineAndTransitionsOutOfOnboarding() {
        val tokenRequests = CopyOnWriteArrayList<String>()
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.path?.substringBefore('?')) {
                        "/api/status" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                        "/api/auth/providers" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"providers":[{"name":"nous","display_name":"Nous","supports_password":false}]}""")
                        "/auth/native/token" -> {
                            tokenRequests.add(request.body.readUtf8())
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """{"access_token":"pkce_access_tok","refresh_token":"pkce_refresh_tok","token_type":"Bearer","expires_at":1950000000,"provider":"nous","user_id":"user_nous_7"}""",
                                )
                        }
                        "/api/auth/ws-ticket" -> MockResponse()
                            .setResponseCode(503)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"error":"ws_deferred"}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server
        val baseUrl = "http://127.0.0.1:${server.port}"

        val launchedAuthorizeUrls = CopyOnWriteArrayList<String>()
        val loopbackBounceHtml = AtomicReference<String?>(null)
        val fakeBrowserLauncher = NativeAuthTabLauncher { _, authorizeUrl ->
            launchedAuthorizeUrls.add(authorizeUrl)
            val parsed = authorizeUrl.toHttpUrl()
            val redirectUri = parsed.queryParameter("redirect_uri")!!
            val state = parsed.queryParameter("state")!!
            Thread {
                val callbackUrl = "$redirectUri?code=auth_code_xyz&state=$state"
                val client = OkHttpClient()
                client.newCall(Request.Builder().url(callbackUrl).get().build()).execute().use { resp ->
                    if (resp.code == 200) {
                        loopbackBounceHtml.set(resp.body?.string())
                    }
                }
            }.start()
        }

        val completedMachineIds = CopyOnWriteArrayList<String>()
        val viewModel = buildViewModel()

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = { machineId -> completedMachineIds.add(machineId) },
                    authTabLauncher = fakeBrowserLauncher,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performScrollTo().performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        // Tap Nous provider card to start LoopbackPkceServer + Custom Tab launch
        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}nous")
            .performScrollTo()
            .performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            completedMachineIds.isNotEmpty()
        }

        assertEquals(1, launchedAuthorizeUrls.size)
        val launchedUrl = launchedAuthorizeUrls.single().toHttpUrl()
        assertEquals("nous", launchedUrl.queryParameter("provider"))
        assertEquals("S256", launchedUrl.queryParameter("code_challenge_method"))
        assertTrue(
            "Expected strict 127.0.0.1 loopback redirect_uri",
            launchedUrl.queryParameter("redirect_uri")!!.startsWith("http://127.0.0.1:"),
        )

        val bounceBody = loopbackBounceHtml.get()
        assertNotNull(bounceBody)
        assertTrue(
            bounceBody!!.contains("intent://auth-complete#Intent;scheme=hylo;package=app.pixelmark.hylo;end"),
        )

        assertEquals(1, tokenRequests.size)
        assertTrue(tokenRequests.single().contains("\"code\":\"auth_code_xyz\""))
        assertTrue(tokenRequests.single().contains("\"code_verifier\":"))

        val savedMachineId = completedMachineIds.single()
        runBlocking {
            val primary = database.machineDao().getPrimaryMachine()
            assertNotNull(primary)
            assertEquals(savedMachineId, primary?.machineId)
            assertEquals(baseUrl, primary?.baseUrl)
            assertEquals(AuthKind.NATIVE_PKCE, primary?.authKind)
            assertEquals("nous", primary?.authProviderName)
            assertTrue(primary?.isPrimary == true)

            val storedCreds = vault.getCredentials(savedMachineId)
            assertNotNull(storedCreds)
            assertEquals("pkce_access_tok", storedCreds?.accessToken)
            assertEquals("pkce_refresh_tok", storedCreds?.refreshToken)
            assertEquals("nous", storedCreds?.provider)
            assertEquals("user_nous_7", storedCreds?.userId)
        }
    }

    @Test
    fun cancellingInFlightPkce_closesLoopbackListenerSavesNoCredentialsAndSurfacesCancelCopy() {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.path?.substringBefore('?')) {
                        "/api/status" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                        "/api/auth/providers" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"providers":[{"name":"self-hosted","display_name":"OIDC","supports_password":false}]}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server
        val baseUrl = "http://127.0.0.1:${server.port}"

        val capturedRedirectUri = AtomicReference<String?>(null)
        val noOpBrowserLauncher = NativeAuthTabLauncher { _, authorizeUrl ->
            capturedRedirectUri.set(authorizeUrl.toHttpUrl().queryParameter("redirect_uri"))
        }

        val viewModel = buildViewModel()
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                    authTabLauncher = noOpBrowserLauncher,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performScrollTo().performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}self-hosted")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Self-hosted OIDC").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}self-hosted")
            .performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.isAuthenticating && capturedRedirectUri.get() != null
        }

        composeTestRule
            .onNodeWithTag(OnboardingTestTags.CANCEL_PKCE_BUTTON)
            .performScrollTo()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()

        assertFalse(viewModel.uiState.value.isAuthenticating)
        composeTestRule
            .onNodeWithText(OnboardingViewModel.SIGN_IN_CANCELLED_COPY)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Retry")
            .assertDoesNotExist()

        // Verify the loopback socket was actually closed and zero machines were saved
        val closedRedirect = capturedRedirectUri.get()!!
        val connectionSucceededAfterCancel = runCatching {
            OkHttpClient().newCall(Request.Builder().url(closedRedirect).get().build()).execute().close()
            true
        }.getOrDefault(false)
        assertFalse("Expected 127.0.0.1 loopback PKCE socket to be closed on cancel", connectionSucceededAfterCancel)

        runBlocking {
            assertTrue(database.machineDao().listMachines().isEmpty())
        }
    }

    @Test
    fun oauthErrorCallback_surfacesDistinctSignInDeclinedCopyInsteadOfCancelled() {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.path?.substringBefore('?')) {
                        "/api/status" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                        "/api/auth/providers" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"providers":[{"name":"nous","display_name":"Nous","supports_password":false}]}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server
        val baseUrl = "http://127.0.0.1:${server.port}"

        val decliningBrowserLauncher = NativeAuthTabLauncher { _, authorizeUrl ->
            val parsed = authorizeUrl.toHttpUrl()
            val redirectUri = parsed.queryParameter("redirect_uri")!!
            val state = parsed.queryParameter("state")!!
            Thread {
                val callbackUrl = "$redirectUri?error=access_denied&state=$state"
                OkHttpClient().newCall(Request.Builder().url(callbackUrl).get().build()).execute().close()
            }.start()
        }

        val viewModel = buildViewModel()
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                    authTabLauncher = decliningBrowserLauncher,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performScrollTo().performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}nous")
            .performScrollTo()
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            !viewModel.uiState.value.isAuthenticating &&
                composeTestRule
                    .onAllNodes(androidx.compose.ui.test.hasText("Sign-in declined: access_denied"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
        }
        composeTestRule.onNodeWithText("Sign-in declined: access_denied").assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry").assertIsDisplayed()
        composeTestRule.onNodeWithText(OnboardingViewModel.SIGN_IN_CANCELLED_COPY).assertDoesNotExist()
    }

    @Test
    fun overlayOnboardingWithBackCallback_rendersCompactAddMachineOrReconnectTopBarWithoutCodenameLeak() {
        val viewModel = buildViewModel()
        var backClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                    onNavigateBack = { backClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Add machine").assertIsDisplayed()
        composeTestRule.onNodeWithText("Atelier Switchboard", substring = true).assertDoesNotExist()
        composeTestRule
            .onNodeWithContentDescription("Back to Studio Deck")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, backClicks)

        val existing = app.pixelmark.hylo.core.database.entity.MachineEntity(
            machineId = "machine-reauth-1",
            displayName = "Aurora",
            baseUrl = "https://hermes.snakepit.us",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        composeTestRule.runOnIdle {
            viewModel.configureForMachine(existing)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Reconnect gateway").assertIsDisplayed()
        composeTestRule.onNodeWithText("Atelier Switchboard", substring = true).assertDoesNotExist()
    }

    @Test
    fun onboardingScreen_hidesPermissionCardsAcrossFirstRunAddMachineAndReconnectFlows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val application = context as android.app.Application
        val powerManager = context.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, false)
        Shadows.shadowOf(application).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val viewModel = buildViewModel()
        val showBackState = androidx.compose.runtime.mutableStateOf(false)
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                    onNavigateBack = if (showBackState.value) ({}) else null,
                )
            }
        }
        composeTestRule.waitForIdle()

        // First-run onboarding
        composeTestRule.onNodeWithTag(OnboardingTestTags.BATTERY_OPTIMIZATION_CARD).assertDoesNotExist()
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOTIFICATION_PERMISSION_CARD).assertDoesNotExist()

        // Add-machine overlay flow
        composeTestRule.runOnIdle { showBackState.value = true }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Add machine").assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.BATTERY_OPTIMIZATION_CARD).assertDoesNotExist()
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOTIFICATION_PERMISSION_CARD).assertDoesNotExist()

        // Reconnect flow
        val existing = app.pixelmark.hylo.core.database.entity.MachineEntity(
            machineId = "machine-reauth-2",
            displayName = "Aurora",
            baseUrl = "https://hermes.snakepit.us",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        composeTestRule.runOnIdle { viewModel.configureForMachine(existing) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Reconnect gateway").assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.BATTERY_OPTIMIZATION_CARD).assertDoesNotExist()
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOTIFICATION_PERMISSION_CARD).assertDoesNotExist()
    }

    @Test
    fun probingHostOnCompactViewport_autoScrollsProbeErrorAndAuthSectionIntoView() {
        val statusCodeRef = AtomicReference(500)
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.path?.substringBefore('?')) {
                        "/api/status" -> {
                            if (statusCodeRef.get() == 200) {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                            } else {
                                MockResponse()
                                    .setResponseCode(500)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""{"error":"gateway_unreachable"}""")
                            }
                        }
                        "/api/auth/providers" -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"providers":[{"name":"nous","display_name":"Nous","supports_password":false}]}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server
        val baseUrl = "http://127.0.0.1:${server.port}"

        val viewModel = buildViewModel()
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performScrollTo().performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probeError != null && !viewModel.uiState.value.isProbing
        }

        // Probe error is rendered directly below GatewayEndpointFormCard and scrolled into view without manual scrolling
        composeTestRule.onNodeWithTag(OnboardingTestTags.PROBE_ERROR_CARD).assertIsDisplayed()

        // Now succeed and verify ProbedAuthSection is scrolled into view without manual scrolling
        statusCodeRef.set(200)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        composeTestRule.onNodeWithText("Sign-in methods").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}nous")
            .assertIsDisplayed()
    }

    @Test
    fun simultaneousProbeErrorAndProbedHost_prioritizesErrorCardInView() {
        val probe = app.pixelmark.hylo.core.network.GatewayHostProbe(
            normalizedBaseUrl = "https://hermes.example",
            status = app.pixelmark.hylo.core.protocol.GatewayStatusResponse(
                version = "0.9.4",
                gatewayRunning = true,
                gatewayState = "ready",
                authRequired = true,
            ),
            providers = listOf(
                app.pixelmark.hylo.core.protocol.AuthProviderDescriptor(
                    name = "nous",
                    displayName = "Nous",
                    supportsPassword = false,
                ),
            ),
        )
        val uiState = androidx.compose.runtime.mutableStateOf(
            OnboardingUiState(
                urlInput = "https://hermes.example",
                probedHost = probe,
                probeError = null,
            ),
        )
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingContent(
                    uiState = uiState.value,
                    snackbarHostState = androidx.compose.material3.SnackbarHostState(),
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
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}nous")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.runOnIdle {
            uiState.value = uiState.value.copy(
                probeError = "Native PKCE token exchange failed.",
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(OnboardingTestTags.PROBE_ERROR_CARD)
            .assertIsDisplayed()
    }

    @Test
    fun advancedOptions_clientCertPicker_selectsClearsAndPersistsAlias() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""",
                    )
                "/api/auth/providers" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"providers":[]}""")
                "/api/auth/me" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"user_id":"operator-1","display_name":"Operator","provider":"session-token"}""")
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(503)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"offline_test"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        mockWebServer = server
        val baseUrl = "http://127.0.0.1:${server.port}"

        val clientCertRegistry = app.pixelmark.hylo.core.network.ClientCertRegistry()
        val viewModel = OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = validator,
            loopbackPkceServer = loopbackPkceServer,
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            preferencesRepository = preferencesRepository,
            clientCertRegistry = clientCertRegistry,
        )
        val pickedAliases = ArrayDeque(listOf("corp-client-cert-1", "corp-client-cert-2"))
        var completedMachineId: String? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = { completedMachineId = it },
                    clientCertPickerLauncher = app.pixelmark.hylo.ui.common.ClientCertPickerLauncher { _, _, _, _, onAliasSelected ->
                        onAliasSelected(pickedAliases.removeFirstOrNull())
                    },
                )
            }
        }
        composeTestRule.waitForIdle()

        // Expand Advanced network options and verify client cert picker row appears.
        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_PICKER_ROW).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_CLEAR_BUTTON).assertDoesNotExist()

        // Select first alias -> displays alias and Clear button.
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_PICKER_ROW).performClick()
        composeTestRule.waitForIdle()
        assertEquals("corp-client-cert-1", viewModel.uiState.value.clientCertAlias)
        composeTestRule
            .onNodeWithTag(OnboardingTestTags.CLIENT_CERT_ALIAS_TEXT, useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_CLEAR_BUTTON).performScrollTo().assertIsDisplayed()

        // Clear alias -> removes alias and Clear button.
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_CLEAR_BUTTON).performClick()
        composeTestRule.waitForIdle()
        assertNull(viewModel.uiState.value.clientCertAlias)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_CLEAR_BUTTON).assertDoesNotExist()

        // Select second alias, enable cleartext for local MockWebServer, probe and authenticate via session token.
        composeTestRule.onNodeWithTag(OnboardingTestTags.CLIENT_CERT_PICKER_ROW).performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals("corp-client-cert-2", viewModel.uiState.value.clientCertAlias)

        composeTestRule.onNodeWithTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH).performScrollTo().performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performScrollTo().performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON).performScrollTo().performClick()

        awaitMainLooperCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        // Verify session token in the auto-opened sheet to complete onboarding.
        composeTestRule.onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.SESSION_TOKEN_INPUT).performTextInput("hylo-test-token")
        composeTestRule.onNodeWithTag(OnboardingTestTags.VERIFY_SESSION_TOKEN_BUTTON).performClick()

        awaitMainLooperCondition(description = { "completedMachineId=$completedMachineId" }) {
            completedMachineId != null
        }

        val savedMachine = runBlocking { database.machineDao().getMachineById(completedMachineId!!) }
        assertNotNull(savedMachine)
        assertEquals("corp-client-cert-2", savedMachine?.clientCertAlias)
    }

    @Test
    fun lanOrTailscaleUrlAutoExpandsAdvancedOptions_andSessionTokenFallbackStaysVisibleWithOAuthProviders() {
        val viewModel = buildViewModel()
        assertEquals(false, viewModel.uiState.value.advancedOptionsExpanded)

        viewModel.onUrlChanged("100.64.1.5:9120")
        assertTrue(viewModel.uiState.value.advancedOptionsExpanded)

        val viewModel2 = buildViewModel()
        viewModel2.onUrlChanged("http://192.168.1.50:9120")
        assertTrue(viewModel2.uiState.value.advancedOptionsExpanded)

        val probe = app.pixelmark.hylo.core.network.GatewayHostProbe(
            normalizedBaseUrl = "https://hermes.example",
            status = app.pixelmark.hylo.core.protocol.GatewayStatusResponse(
                version = "0.9.4",
                gatewayRunning = true,
                gatewayState = "ready",
                authRequired = true,
            ),
            providers = listOf(
                app.pixelmark.hylo.core.protocol.AuthProviderDescriptor(
                    name = "nous",
                    displayName = "Nous",
                    supportsPassword = false,
                ),
            ),
        )
        var tokenSheetOpened = false
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingContent(
                    uiState = OnboardingUiState(
                        urlInput = "https://hermes.example",
                        probedHost = probe,
                    ),
                    snackbarHostState = androidx.compose.material3.SnackbarHostState(),
                    onUrlChanged = {},
                    onDisplayNameChanged = {},
                    onToggleAdvancedOptions = {},
                    onAllowPrivateCleartextChanged = {},
                    onCheckHost = {},
                    onSelectProvider = {},
                    onCancelPkce = {},
                    onOpenSessionTokenSheet = { tokenSheetOpened = true },
                    onDismissSessionTokenSheet = {},
                    onSessionTokenChanged = {},
                    onToggleSessionTokenVisibility = {},
                    onVerifySessionToken = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(OnboardingTestTags.OPEN_SESSION_TOKEN_SHEET_BUTTON)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(tokenSheetOpened)
    }
}
