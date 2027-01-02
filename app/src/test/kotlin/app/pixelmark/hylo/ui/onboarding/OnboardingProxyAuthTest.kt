package app.pixelmark.hylo.ui.onboarding

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import app.pixelmark.hylo.ui.common.ProxyAuthPreset
import app.pixelmark.hylo.ui.common.ProxyAuthTestTags
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class OnboardingProxyAuthTest {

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

    private val recordedRequests = CopyOnWriteArrayList<Request>()
    private val authMeStatusCode = AtomicInteger(200)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host ->
            if (host == "192.168.1.50" || host == "127.0.0.1") {
                listOf(InetAddress.getByName(host))
            } else {
                listOf(InetAddress.getByAddress(host, byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
            }
        }
        val mockInterceptor = Interceptor { chain ->
            val req = chain.request()
            recordedRequests += req
            val jsonType = "application/json; charset=utf-8".toMediaType()
            val (code, body) = when (req.url.encodedPath) {
                "/api/status" -> 200 to """{"gateway_state":"running","version":"0.24.0"}"""
                "/api/auth/providers" -> 200 to """{"providers":[]}"""
                "/api/auth/me" -> {
                    val status = authMeStatusCode.get()
                    if (status == 200) {
                        200 to """{"authenticated":true,"user_id":"user-proxy","provider":"session-token"}"""
                    } else {
                        status to """{"detail":"Unauthorized"}"""
                    }
                }
                "/api/auth/ws-ticket" -> 200 to """{"ticket":"wst_proxy_1","ttl_seconds":30}"""
                else -> 404 to """{"detail":"Not found"}"""
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Error")
                .body(body.toResponseBody(jsonType))
                .build()
        }
        okHttpClient = OkHttpClient.Builder()
            .addInterceptor(mockInterceptor)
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
        database.close()
    }

    private fun buildViewModel(): OnboardingViewModel = OnboardingViewModel(
        restClient = restClient,
        endpointSecurityValidator = validator,
        loopbackPkceServer = loopbackPkceServer,
        credentialVault = vault,
        machineDao = database.machineDao(),
        gatewaySessionEngine = sessionEngine,
    )

    private fun awaitCondition(timeoutMillis: Long = 5_000, predicate: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            predicate()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    @Test
    fun pangolinPreset_sendsHeadersOnProbeAndAuth_andPersistsOnCompletion() {
        val viewModel = buildViewModel()
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(viewModel = viewModel, onOnboardingComplete = {})
            }
        }

        composeTestRule.onNodeWithTag(OnboardingTestTags.URL_INPUT)
            .performScrollTo()
            .performTextInput("https://hermes.studio.example")
        composeTestRule.onNodeWithTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE)
            .performScrollTo()
            .performClick()

        val pangolinBtn = composeTestRule.onNodeWithTag("${ProxyAuthTestTags.PRESET_PREFIX}pangolin")
        pangolinBtn.performScrollTo().assertHeightIsAtLeast(48.dp).performClick()

        composeTestRule.onNodeWithTag(ProxyAuthTestTags.PANGOLIN_TOKEN_ID_INPUT)
            .performScrollTo()
            .performTextInput("ptok_9f3a8c21")
        composeTestRule.onNodeWithTag(ProxyAuthTestTags.PANGOLIN_TOKEN_INPUT)
            .performScrollTo()
            .performTextInput("psec_live_token")

        composeTestRule.onNodeWithTag(OnboardingTestTags.CHECK_HOST_BUTTON)
            .performScrollTo()
            .performClick()

        awaitCondition { viewModel.uiState.value.probedHost != null }

        val probeRequests = recordedRequests.filter {
            it.url.encodedPath == "/api/status" || it.url.encodedPath == "/api/auth/providers"
        }
        assertEquals(2, probeRequests.size)
        probeRequests.forEach { req ->
            assertEquals("ptok_9f3a8c21", req.header("P-Access-Token-Id"))
            assertEquals("psec_live_token", req.header("P-Access-Token"))
        }

        // Complete onboarding with session token and verify vault persistence
        viewModel.onSessionTokenChanged("dash-session-token-123")
        viewModel.verifyAndSaveSessionToken()
        awaitCondition { viewModel.uiState.value.completedMachineId != null }

        val authMeReq = recordedRequests.last { it.url.encodedPath == "/api/auth/me" }
        assertEquals("ptok_9f3a8c21", authMeReq.header("P-Access-Token-Id"))
        assertEquals("psec_live_token", authMeReq.header("P-Access-Token"))

        val completedMachineId = viewModel.uiState.value.completedMachineId!!
        val savedCreds = runBlocking { vault.getCredentials(completedMachineId) }
        assertEquals(
            mapOf(
                "P-Access-Token-Id" to "ptok_9f3a8c21",
                "P-Access-Token" to "psec_live_token",
            ),
            savedCreds?.customHeaders,
        )
    }

    @Test
    fun failedAuth_doesNotPersistProxyHeadersToVault() {
        authMeStatusCode.set(401)
        val viewModel = buildViewModel()
        viewModel.onUrlChanged("https://hermes.studio.example")
        viewModel.onProxyAuthPresetSelected(ProxyAuthPreset.CLOUDFLARE)
        viewModel.onProxyCfClientIdChanged("cf-client-id")
        viewModel.onProxyCfClientSecretChanged("cf-client-secret")

        viewModel.probeHost()
        awaitCondition { viewModel.uiState.value.probedHost != null }

        viewModel.onSessionTokenChanged("bad-token")
        viewModel.verifyAndSaveSessionToken()
        awaitCondition { viewModel.uiState.value.sessionTokenError != null }

        val primaryMachine = runBlocking { database.machineDao().getPrimaryMachine() }
        assertNull(primaryMachine)
        assertNull(viewModel.uiState.value.completedMachineId)
    }

    @Test
    fun cleartextHttpUrl_disablesProxyInputsShowsNoticeAndSendsZeroCustomHeaders() {
        val viewModel = buildViewModel()
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(viewModel = viewModel, onOnboardingComplete = {})
            }
        }

        viewModel.onUrlChanged("http://192.168.1.50:8787")
        viewModel.onAllowPrivateCleartextChanged(true)
        viewModel.onProxyAuthPresetSelected(ProxyAuthPreset.CLOUDFLARE)
        viewModel.onProxyCfClientIdChanged("cf-never-send")
        viewModel.onProxyCfClientSecretChanged("cf-secret-never-send")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ProxyAuthTestTags.HTTPS_ONLY_NOTICE)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(ProxyAuthTestTags.CF_CLIENT_ID_INPUT)
            .performScrollTo()
            .assertIsNotEnabled()
        composeTestRule.onNodeWithTag(ProxyAuthTestTags.CF_CLIENT_SECRET_INPUT)
            .performScrollTo()
            .assertIsNotEnabled()

        viewModel.probeHost()
        awaitCondition { viewModel.uiState.value.probedHost != null }

        assertTrue(recordedRequests.isNotEmpty())
        recordedRequests.forEach { req ->
            assertNull(req.header("CF-Access-Client-Id"))
            assertNull(req.header("CF-Access-Client-Secret"))
        }
    }

    @Test
    fun reservedCustomHeader_showsInlineErrorAndBlocksProbe() {
        val viewModel = buildViewModel()
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingScreen(viewModel = viewModel, onOnboardingComplete = {})
            }
        }

        viewModel.onUrlChanged("https://hermes.studio.example")
        viewModel.toggleAdvancedOptions()
        viewModel.onProxyAuthPresetSelected(ProxyAuthPreset.CUSTOM)
        val rowId = viewModel.uiState.value.proxyAuth.customRows.single().id
        viewModel.onProxyCustomHeaderNameChanged(rowId, "Authorization")
        viewModel.onProxyCustomHeaderValueChanged(rowId, "Bearer spoofed")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Authorization is reserved", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        viewModel.probeHost()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()

        assertTrue("Reserved header must block probeHost", recordedRequests.isEmpty())
    }

    @Test
    fun configureForMachine_prefillsExistingHeadersWithSecretsMasked() = runBlocking {
        val machine = MachineEntity(
            machineId = "m-reauth",
            displayName = "Studio Box",
            baseUrl = "https://hermes.studio.example",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "session-token",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_700_000_000L,
            createdAtEpochMs = 1_699_000_000L,
        )
        vault.saveCustomHeaders(
            machineId = machine.machineId,
            customHeaders = mapOf(
                "CF-Access-Client-Id" to "cf-reauth-id",
                "CF-Access-Client-Secret" to "cf-reauth-secret",
            ),
        )

        val viewModel = buildViewModel()
        viewModel.configureForMachine(machine)
        awaitCondition { viewModel.uiState.value.proxyAuth.preset == ProxyAuthPreset.CLOUDFLARE }

        val proxyAuth = viewModel.uiState.value.proxyAuth
        assertEquals("cf-reauth-id", proxyAuth.cfClientId)
        assertEquals("cf-reauth-secret", proxyAuth.cfClientSecret)
        assertFalse("Existing secret must remain masked by default", proxyAuth.cfSecretVisible)
        assertTrue(viewModel.uiState.value.advancedOptionsExpanded)
    }
}
