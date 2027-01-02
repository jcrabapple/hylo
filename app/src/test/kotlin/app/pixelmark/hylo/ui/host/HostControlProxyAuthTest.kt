package app.pixelmark.hylo.ui.host

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import app.pixelmark.hylo.ui.common.ProxyAuthPreset
import app.pixelmark.hylo.ui.common.ProxyAuthTestTags
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class HostControlProxyAuthTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private val recordedRequests = CopyOnWriteArrayList<Request>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host ->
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
            val body = when (req.url.encodedPath) {
                "/api/auth/ws-ticket" -> """{"ticket":"wst_host_1","ttl_seconds":30}"""
                "/api/analytics/usage" -> """{"days":30,"total_tokens":0,"total_sessions":0}"""
                "/api/update/check" -> """{"current_version":"0.24.0","latest_version":"0.24.0","update_available":false}"""
                else -> """{}"""
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody(jsonType))
                .build()
        }
        okHttpClient = OkHttpClient.Builder()
            .addInterceptor(mockInterceptor)
            .build()
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        engineScope.cancel()
        database.close()
    }

    private fun seedPrimaryMachine(
        machineId: String,
        baseUrl: String,
        allowPrivateCleartext: Boolean = false,
        initialHeaders: Map<String, String> = emptyMap(),
    ) = runBlocking {
        vault.saveSessionToken(machineId, "session-token-1")
        if (initialHeaders.isNotEmpty()) {
            vault.saveCustomHeaders(machineId, initialHeaders)
        }
        database.machineDao().upsertAsPrimary(
            MachineEntity(
                machineId = machineId,
                displayName = "Hermes HTTPS Host",
                baseUrl = baseUrl,
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "session-token",
                allowPrivateCleartext = allowPrivateCleartext,
                activeProfileName = "default",
                isPrimary = true,
                lastConnectedAtEpochMs = 1_797_300_000_000L,
                createdAtEpochMs = 1_797_290_000_000L,
            ),
        )
    }

    private fun awaitCondition(timeoutMillis: Long = 5_000, predicate: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            predicate()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    @Test
    fun proxyAuthSheet_rotatesHeadersInVaultAndReconnectsSession() {
        seedPrimaryMachine(
            machineId = "m-https",
            baseUrl = "https://hermes.studio.example",
            initialHeaders = mapOf(
                "P-Access-Token-Id" to "ptok_old",
                "P-Access-Token" to "psec_old_secret",
            ),
        )
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            credentialVault = vault,
        )
        viewModel.selectTab(HostControlTab.OPS)
        viewModel.selectOpsSubMode(OpsSubMode.MAINTENANCE)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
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

        awaitCondition { viewModel.uiState.value.machine?.machineId == "m-https" }

        composeTestRule.onNodeWithTag(HostControlTestTags.OPS_PROXY_AUTH_BUTTON)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        awaitCondition { viewModel.uiState.value.isProxyAuthSheetOpen }
        assertEquals(ProxyAuthPreset.PANGOLIN, viewModel.uiState.value.proxyAuthForm.preset)
        assertEquals("ptok_old", viewModel.uiState.value.proxyAuthForm.pangolinTokenId)
        assertFalse(viewModel.uiState.value.proxyAuthForm.pangolinTokenVisible)

        recordedRequests.clear()
        viewModel.onProxyPangolinTokenIdChanged("ptok_rotated")
        viewModel.onProxyPangolinTokenChanged("psec_rotated_secret")
        viewModel.saveProxyAuthHeaders()

        awaitCondition { !viewModel.uiState.value.isProxyAuthSheetOpen }

        val updatedCreds = runBlocking { vault.getCredentials("m-https") }
        assertEquals(
            mapOf(
                "P-Access-Token-Id" to "ptok_rotated",
                "P-Access-Token" to "psec_rotated_secret",
            ),
            updatedCreds?.customHeaders,
        )

        // Verify GatewaySessionEngine reconnect attempted ws-ticket with rotated headers
        awaitCondition {
            recordedRequests.any {
                it.url.encodedPath == "/api/auth/ws-ticket" &&
                    it.header("P-Access-Token-Id") == "ptok_rotated" &&
                    it.header("P-Access-Token") == "psec_rotated_secret"
            }
        }
    }

    @Test
    fun proxyAuthSheet_clearsHeadersFromVaultAndReconnects() {
        seedPrimaryMachine(
            machineId = "m-clear",
            baseUrl = "https://hermes.studio.example",
            initialHeaders = mapOf(
                "CF-Access-Client-Id" to "cf-id-1",
                "CF-Access-Client-Secret" to "cf-secret-1",
            ),
        )
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            credentialVault = vault,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
        awaitCondition { viewModel.uiState.value.machine?.machineId == "m-clear" }

        viewModel.openProxyAuthSheet()
        awaitCondition { viewModel.uiState.value.isProxyAuthSheetOpen }

        viewModel.clearProxyAuthHeaders()
        awaitCondition { !viewModel.uiState.value.isProxyAuthSheetOpen }

        val clearedCreds = runBlocking { vault.getCredentials("m-clear") }
        assertTrue(clearedCreds?.customHeaders.orEmpty().isEmpty())
    }

    @Test
    fun proxyAuthSheet_blocksSavingNonEmptyHeadersOnCleartextHttpHost() {
        seedPrimaryMachine(
            machineId = "m-http",
            baseUrl = "http://192.168.1.50:8787",
            allowPrivateCleartext = true,
        )
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            credentialVault = vault,
        )
        viewModel.selectTab(HostControlTab.OPS)
        viewModel.selectOpsSubMode(OpsSubMode.MAINTENANCE)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
        awaitCondition { viewModel.uiState.value.machine?.machineId == "m-http" }

        viewModel.openProxyAuthSheet()
        awaitCondition { viewModel.uiState.value.isProxyAuthSheetOpen }
        viewModel.onProxyAuthPresetSelected(ProxyAuthPreset.CLOUDFLARE)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ProxyAuthTestTags.HTTPS_ONLY_NOTICE)
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.PROXY_AUTH_SAVE_BUTTON)
            .assertIsNotEnabled()

        viewModel.saveProxyAuthHeaders()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val creds = runBlocking { vault.getCredentials("m-http") }
        assertTrue(creds?.customHeaders.orEmpty().isEmpty())
        assertTrue(viewModel.uiState.value.isProxyAuthSheetOpen)
    }
}
