package app.pixelmark.hylo.ui.onboarding

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBannerTestTags
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.NousPortalClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.EndpointValidationResult
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class OnboardingLanDetectionAndRecoveryTest {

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
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        engineScope.cancel()
        runCatching { mockWebServer?.shutdown() }
        database.close()
    }

    private fun buildViewModel(
        customValidator: EndpointSecurityValidator = validator,
        loopbackPkceServer: LoopbackPkceServer = LoopbackPkceServer(),
        nousPortalClient: NousPortalClient? = null,
    ): OnboardingViewModel = if (nousPortalClient != null) {
        OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = customValidator,
            loopbackPkceServer = loopbackPkceServer,
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            nousPortalClient = nousPortalClient,
        )
    } else {
        OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = customValidator,
            loopbackPkceServer = loopbackPkceServer,
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
        )
    }

    private fun awaitCondition(
        timeoutMs: Long = 5_000L,
        description: () -> String,
        predicate: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeTestRule.waitForIdle()
            if (predicate()) return
            Thread.sleep(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
        assertTrue("Timed out waiting for condition: ${description()}", predicate())
    }

    @Test
    fun syntacticPrivateHostDetector_recognizesPrivateTargetsWithoutDnsCalls() {
        val dnsCallCount = AtomicInteger(0)
        val noDnsValidator = EndpointSecurityValidator {
            dnsCallCount.incrementAndGet()
            throw AssertionError("DNS must never be called during onUrlChanged typing")
        }
        val viewModel = buildViewModel(customValidator = noDnsValidator)

        val privateInputs = listOf(
            "192.168.1.50:8787",
            "http://192.168.1.50:8787",
            "http://10.0.0.5:8787",
            "http://172.16.0.1:8787",
            "http://172.31.255.254:8787",
            "http://100.64.0.1:8787",
            "http://100.127.255.255:8787",
            "http://127.0.0.1:8787",
            "http://localhost:8787",
            "http://[::1]:8787",
            "http://[fc00::1]:8787",
            "http://[fd12:3456::1]:8787",
            "http://hermes.local:8787",
            "http://studio.lan:8787",
            "http://workstation.tail1234.ts.net:8787",
        )
        for (input in privateInputs) {
            viewModel.onUrlChanged(input)
            assertTrue(
                "Expected '$input' to be detected as private host",
                viewModel.uiState.value.urlHints.isPrivateHost,
            )
        }

        val publicInputs = listOf(
            "https://hermes.example.com",
            "http://8.8.8.8:8787",
            "http://100.63.255.255:8787",
            "http://100.128.0.1:8787",
            "http://172.15.0.1:8787",
            "http://172.32.0.1:8787",
            "hermes.example.com",
        )
        for (input in publicInputs) {
            viewModel.onUrlChanged(input)
            assertFalse(
                "Expected '$input' NOT to be detected as private host",
                viewModel.uiState.value.urlHints.isPrivateHost,
            )
        }

        // Partial scheme typing must not prematurely flag missing scheme
        for (partial in listOf("h", "ht", "htt", "http", "http:", "http:/", "https", "https:", "https:/")) {
            viewModel.onUrlChanged(partial)
            assertFalse(
                "Partial prefix '$partial' must not trigger missing scheme",
                viewModel.uiState.value.urlHints.isMissingScheme,
            )
        }

        assertEquals("Typing must never invoke DNS", 0, dnsCallCount.get())
    }

    @Test
    fun enteringPrivateHttpHost_revealsInlineLocalHttpOptInBeforeCheckHostAndPreservesD11() {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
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
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server
        val localUrl = "http://127.0.0.1:${server.port}"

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

        // Initially no contextual card
        composeTestRule.onNodeWithTag(OnboardingTestTags.CONTEXTUAL_URL_CARD).assertDoesNotExist()

        // Entering http://127.0.0.1:<port> immediately reveals the inline Allow local HTTP card before Check host
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .performTextInput(localUrl)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.CONTEXTUAL_URL_CARD)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH)
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // D11 guardrail: allowPrivateCleartext MUST remain false until explicit user tap
        assertFalse(viewModel.uiState.value.allowPrivateCleartext)

        // Explicit tap enables local HTTP without forcing CLEARTEXT_NOT_OPTED_IN
        composeTestRule.onNodeWithTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH).performClick()
        assertTrue(viewModel.uiState.value.allowPrivateCleartext)

        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON)
            .performScrollTo()
            .performClick()

        awaitCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }
        assertNull(viewModel.uiState.value.urlError)
        composeTestRule.onNodeWithText("Sign in securely in your browser").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun enteringHostWithoutScheme_offersQuickFixChipsAndUpdatesUrlWithoutAutoEnablingCleartext() {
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

        // Private host without scheme -> shows both Use http:// (local) and Use https://
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .performTextInput("192.168.1.50:8787")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTP_CHIP)
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTPS_CHIP)
            .performScrollTo()
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Tap Use http:// (local) -> prepends http://, clears error, does NOT auto-enable cleartext
        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTP_CHIP).performClick()
        composeTestRule.waitForIdle()
        assertEquals("http://192.168.1.50:8787", viewModel.uiState.value.urlInput)
        assertFalse(viewModel.uiState.value.allowPrivateCleartext)
        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTP_CHIP).assertDoesNotExist()
        composeTestRule.onNodeWithTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH).assertIsDisplayed()

        // Public host without scheme -> shows ONLY Use https:// (no local HTTP chip)
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performTextClearance()
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT).performTextInput("hermes.example.com")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTPS_CHIP)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTP_CHIP).assertDoesNotExist()
        composeTestRule.onNodeWithTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH).assertDoesNotExist()

        composeTestRule.onNodeWithTag(OnboardingTestTags.USE_HTTPS_CHIP).performClick()
        composeTestRule.waitForIdle()
        assertEquals("https://hermes.example.com", viewModel.uiState.value.urlInput)
        composeTestRule.onNodeWithTag(OnboardingTestTags.CONTEXTUAL_URL_CARD).assertDoesNotExist()
    }

    @Test
    fun hostProbeFailure_rendersHubNoticeBannerWithRetryDetailsAndDismiss() {
        val statusCode = AtomicInteger(503)
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                    "/api/status" -> {
                        if (statusCode.get() == 200) {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                        } else {
                            MockResponse()
                                .setResponseCode(503)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"upstream token=sk-supersecret1234567890"}""")
                        }
                    }
                    "/api/auth/providers" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"providers":[{"name":"nous","display_name":"Nous","supports_password":false}]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = server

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

        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .performTextInput("http://127.0.0.1:${server.port}")
        composeTestRule.onNodeWithTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON)
            .performScrollTo()
            .performClick()

        awaitCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probeNotice != null && !viewModel.uiState.value.isProbing
        }

        // HubNoticeBanner preserves PROBE_ERROR_CARD tag and Assertive live region
        composeTestRule.onNodeWithTag(OnboardingTestTags.PROBE_ERROR_CARD)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))

        // Expandable details drawer shows redacted technical info without secret leak
        val detailsToggle = composeTestRule.onNode(
            hasTestTag(HyloStatusBannerTestTags.DETAILS_TOGGLE) and
                hasAnyAncestor(hasTestTag(OnboardingTestTags.PROBE_ERROR_CARD)),
        )
        detailsToggle.performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        val details = viewModel.uiState.value.probeNotice?.technicalDetails.orEmpty()
        assertFalse("Secret must be redacted in technical details", details.contains("sk-supersecret1234567890"))
        composeTestRule.onNode(
            hasTestTag(HyloStatusBannerTestTags.DETAILS_CONTENT) and
                hasAnyAncestor(hasTestTag(OnboardingTestTags.PROBE_ERROR_CARD)),
        ).assertIsDisplayed()

        // Retry button recovers cleanly once the host comes back online
        statusCode.set(200)
        composeTestRule.onNode(
            hasTestTag(HyloStatusBannerTestTags.ACTION_BUTTON) and
                hasAnyAncestor(hasTestTag(OnboardingTestTags.PROBE_ERROR_CARD)),
        ).performScrollTo().assertIsDisplayed().performClick()

        awaitCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }
        assertNull(viewModel.uiState.value.probeNotice)
        composeTestRule.onNodeWithTag(OnboardingTestTags.PROBE_ERROR_CARD).assertDoesNotExist()
    }

    @Test
    fun signInTokenExchangeFailureAndNousPortalFailure_mapThroughGatewayErrorMapperWithoutRawJargon() {
        val failingServer = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                    "/api/status" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready","auth_required":true}""")
                    "/api/auth/providers" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"providers":[{"name":"nous","display_name":"Nous","supports_password":false}]}""")
                    else -> MockResponse()
                        .setResponseCode(502)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"detail":"upstream token=sk-secret999888777666555"}""")
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        mockWebServer = failingServer
        val baseUrl = "http://127.0.0.1:${failingServer.port}"
        val portalClient = NousPortalClient(
            okHttpClient = okHttpClient,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            defaultPortalBaseUrl = baseUrl,
            allowPrivateCleartextPortal = true,
            delayFn = {},
        )

        val capturedAuthorizeUrl = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val fakeBrowser = NativeAuthTabLauncher { _, authorizeUrl ->
            capturedAuthorizeUrl.set(authorizeUrl)
        }

        val viewModel = buildViewModel(
            nousPortalClient = portalClient,
        )
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {},
                    authTabLauncher = fakeBrowser,
                )
            }
        }
        composeTestRule.waitForIdle()

        // 1. Trigger Nous Portal sign-in failure -> HubNoticeBanner rendered inside NousPortalCard
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_SIGN_IN_BUTTON)
            .performScrollTo()
            .performClick()

        awaitCondition(description = { viewModel.uiState.value.nousPortal.toString() }) {
            viewModel.uiState.value.nousPortal.errorNotice != null &&
                !viewModel.uiState.value.nousPortal.isStartingLogin
        }
        composeTestRule.onNodeWithTag(OnboardingTestTags.NOUS_PORTAL_ERROR_BANNER)
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))

        // Dismiss clears Nous Portal error banner
        composeTestRule.onNode(
            hasTestTag(HyloStatusBannerTestTags.DISMISS_BUTTON) and
                hasAnyAncestor(hasTestTag(OnboardingTestTags.NOUS_PORTAL_ERROR_BANNER)),
        ).performClick()
        composeTestRule.waitForIdle()
        assertNull(viewModel.uiState.value.nousPortal.errorNotice)

        // 2. Probe host, start browser sign-in, deliver loopback callback, fail token exchange with 502
        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .performTextInput(baseUrl)
        composeTestRule.onNodeWithTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH)
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON)
            .performScrollTo()
            .performClick()

        awaitCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probedHost != null && !viewModel.uiState.value.isProbing
        }

        composeTestRule.onNodeWithTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}nous")
            .performScrollTo()
            .performClick()

        awaitCondition(description = { "authorizeUrl=${capturedAuthorizeUrl.get()}" }) {
            capturedAuthorizeUrl.get() != null
        }

        val authHttpUrl = okhttp3.HttpUrl.Companion.run { capturedAuthorizeUrl.get()!!.toHttpUrl() }
        val redirectUri = authHttpUrl.queryParameter("redirect_uri")!!
        val state = authHttpUrl.queryParameter("state")!!
        val callbackUrl = "$redirectUri?code=test_code&state=$state"
        Thread {
            runCatching {
                OkHttpClient().newCall(okhttp3.Request.Builder().url(callbackUrl).get().build()).execute().close()
            }
        }.start()

        awaitCondition(description = { viewModel.uiState.value.toString() }) {
            viewModel.uiState.value.probeNotice != null && !viewModel.uiState.value.isAuthenticating
        }

        val notice = viewModel.uiState.value.probeNotice
        assertNotNull(notice)
        val combinedText = "${notice!!.message} ${notice.technicalDetails.orEmpty()}"
        assertFalse("Must not leak 127.0.0.1 loopback diagnostics: $combinedText", combinedText.contains("127.0.0.1"))
        assertFalse("Must not leak PKCE jargon: $combinedText", combinedText.contains("PKCE", ignoreCase = true))
        assertFalse("Must redact secret tokens: $combinedText", combinedText.contains("sk-secret999888777666555"))
        composeTestRule.onNodeWithTag(OnboardingTestTags.PROBE_ERROR_CARD).assertIsDisplayed()
    }

    @Test
    fun plainLanguageCopyAndPublicCleartextRejection_containNoForbiddenJargon() {
        val forbiddenTerms = listOf("PKCE", "OIDC", "RFC1918", "ULA", "100.64.0.0/10", "127.0.0.1")

        val providers = listOf(
            AuthProviderDescriptor(name = "nous", displayName = "Nous", supportsPassword = false),
            AuthProviderDescriptor(name = "self-hosted", displayName = "SSO", supportsPassword = false),
            AuthProviderDescriptor(name = "oidc", displayName = "OIDC", supportsPassword = false),
            AuthProviderDescriptor(name = "basic", displayName = "Basic", supportsPassword = true),
            AuthProviderDescriptor(name = "custom", displayName = "Workspace", supportsPassword = false),
        )
        for (provider in providers) {
            val presentation = provider.toOnboardingPresentation()
            val copy = "${presentation.title} ${presentation.subtitle}"
            for (term in forbiddenTerms) {
                assertFalse("Provider '${provider.name}' leaked '$term' in '$copy'", copy.contains(term, ignoreCase = true))
            }
        }

        // D11 public http:// rejection remains enforced and uses plain language
        val publicRejection = validator.validate(
            rawUrl = "http://8.8.8.8:8787",
            allowPrivateCleartext = true,
        )
        assertTrue(publicRejection is EndpointValidationResult.Invalid)
        val invalid = publicRejection as EndpointValidationResult.Invalid
        assertEquals(EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN, invalid.reason)
        for (term in forbiddenTerms) {
            assertFalse(
                "PUBLIC_CLEARTEXT_FORBIDDEN leaked '$term' in '${invalid.message}'",
                invalid.message.contains(term, ignoreCase = true),
            )
        }
    }
}
