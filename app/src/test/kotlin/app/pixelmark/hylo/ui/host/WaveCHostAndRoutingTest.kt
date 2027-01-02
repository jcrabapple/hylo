package app.pixelmark.hylo.ui.host

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.AuxiliaryTaskSlot
import app.pixelmark.hylo.core.protocol.MoaConfigResponse
import app.pixelmark.hylo.core.protocol.MoaModelSlot
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ProcessEntry
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.agents.AgentsStudioTestTags
import app.pixelmark.hylo.ui.agents.AgentsStudioUiState
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.agents.ModelRoutingStudioPane
import app.pixelmark.hylo.ui.chat.ModelChooserStep
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class WaveCHostAndRoutingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun hostControlViewModel_openAndSaveBuiltinMemoryFile_handles404AsEmptyAndPersists() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = HyloDatabase.buildInMemory(context)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        val sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )

        val return404 = AtomicBoolean(true)
        val savedBodies = CopyOnWriteArrayList<String>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/config/raw") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "application/json")
                        .setBody("""{"yaml":"","path":"/home/tester/.hermes/config.yaml"}""")
                    path.startsWith("/api/fs/read-text") -> {
                        if (return404.get()) {
                            MockResponse().setResponseCode(404).setBody("""{"detail":"not found"}""")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .addHeader("Content-Type", "application/json")
                                .setBody("""{"binary":false,"byte_size":11,"language":"markdown","mime_type":"text/markdown","path":"/home/tester/.hermes/memories/MEMORY.md","text":"hello world"}""")
                        }
                    }
                    path.startsWith("/api/fs/write-text") -> {
                        savedBodies.add(request.body.readUtf8())
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "application/json")
                            .setBody("""{"ok":true,"path":"/home/tester/.hermes/memories/MEMORY.md","byte_size":12}""")
                    }
                    else -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "application/json")
                        .setBody("""{}""")
                }
            }
        }
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')

        val vm = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        try {
            runBlocking {
                vault.saveSessionToken("m-c1", "tok-c1")
                database.machineDao().upsertAsPrimary(
                    MachineEntity(
                        machineId = "m-c1",
                        displayName = "WaveC Host",
                        baseUrl = baseUrl,
                        authKind = AuthKind.SESSION_TOKEN,
                        authProviderName = "",
                        allowPrivateCleartext = true,
                        activeProfileName = "default",
                        isPrimary = true,
                        lastConnectedAtEpochMs = 1_000L,
                        createdAtEpochMs = 1_000L,
                    ),
                )
            }
            composeTestRule.setContent {
                vm.uiState.collectAsStateWithLifecycle().value
            }
            waitFor { vm.uiState.value.machine?.machineId == "m-c1" }

            vm.openBuiltinMemoryFile("MEMORY.md")
            waitFor { vm.uiState.value.openedMemoryFile != null }
            assertEquals("/home/tester/.hermes/memories/MEMORY.md", vm.uiState.value.openedMemoryFile?.path)
            assertEquals("", vm.uiState.value.openedMemoryFile?.content)

            vm.saveBuiltinMemoryFile("MEMORY.md", "/home/tester/.hermes/memories/MEMORY.md", "updated note")
            waitFor { savedBodies.isNotEmpty() }
            assertTrue(savedBodies.first().contains("updated note"))

            return404.set(false)
            vm.openBuiltinMemoryFile("MEMORY.md")
            waitFor { vm.uiState.value.openedMemoryFile?.content == "hello world" }
        } finally {
            vm.viewModelScope.cancel()
            engineScope.cancel()
            database.close()
            server.shutdown()
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }

    @Test
    fun runtimeAndMemoryPane_resolvesLiveProcessOutputsByNumericPid() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = HyloDatabase.buildInMemory(context)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        val sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        val vm = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        try {
            composeTestRule.setContent {
                HyloExpressiveTheme(animatePaletteTransition = false) {
                    RuntimeAndMemoryPane(
                        uiState = HostControlUiState(
                            selectedTab = HostControlTab.RUNTIME,
                            runtimeSubMode = RuntimeSubMode.PROCESSES,
                            backgroundProcesses = listOf(
                                ProcessEntry(sessionId = "proc-sess-99", pid = 4242, command = "tail -f app.log", status = "running"),
                            ),
                            liveProcessOutputs = mapOf("4242" to "LIVE_PID_CHUNK_OK"),
                        ),
                        viewModel = vm,
                    )
                }
            }

            composeTestRule.onNodeWithText("LIVE_PID_CHUNK_OK", substring = true).assertIsDisplayed()
        } finally {
            vm.viewModelScope.cancel()
            engineScope.cancel()
            database.close()
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }

    @Test
    fun modelRoutingStudioPane_uncapsPicker_showsAuxReset_andValidatesMoaRefs() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = HyloDatabase.buildInMemory(context)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        val sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        val twentyModels = (1..20).map { "model-$it" }
        val state = AgentsStudioUiState(
            activeProfileName = "default",
            modelProviders = listOf(
                ModelOptionProvider(slug = "openai", name = "OpenAI", models = twentyModels),
            ),
            auxiliaryTasks = listOf(
                AuxiliaryTaskSlot(task = "vision", provider = "openai", model = "model-1", label = "Vision"),
            ),
            moaConfig = MoaConfigResponse(
                enabled = true,
                referenceModels = listOf(MoaModelSlot(provider = "openai", model = "model-2", enabled = true)),
                aggregator = MoaModelSlot(provider = "openai", model = "model-1", enabled = true),
            ),
        )

        try {
            composeTestRule.setContent {
                HyloExpressiveTheme(animatePaletteTransition = false) {
                    ModelRoutingStudioPane(uiState = state, viewModel = vm)
                }
            }

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag(AgentsStudioTestTags.MODELS_ADVANCED_TOGGLE))
            composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_ADVANCED_TOGGLE).performClick()

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag(AgentsStudioTestTags.MODELS_AUX_TOGGLE))
            composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_AUX_TOGGLE).performClick()

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag("routing_aux_reset_vision"))
            composeTestRule.onNodeWithTag("routing_aux_reset_vision").assertIsDisplayed()

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag("${AgentsStudioTestTags.MODELS_MOA_REF_REMOVE_PREFIX}0"))
            composeTestRule.onNodeWithTag("${AgentsStudioTestTags.MODELS_MOA_REF_REMOVE_PREFIX}0").performClick()

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag("routing_moa_validation_error"))
            composeTestRule.onNodeWithTag("routing_moa_validation_error").assertIsDisplayed()

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag("models_moa_save_button"))
            composeTestRule.onNodeWithTag("models_moa_save_button").assertIsNotEnabled()

            composeTestRule.onNodeWithTag("routing_studio_list")
                .performScrollToNode(hasTestTag(AgentsStudioTestTags.MODELS_MOA_ADD_REF_BUTTON))
            composeTestRule.onNodeWithTag(AgentsStudioTestTags.MODELS_MOA_ADD_REF_BUTTON).performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("routing_model_picker_list")
                .performScrollToNode(hasTestTag("routing_model_opt_openai_model-20"))
            composeTestRule.onNodeWithTag("routing_model_opt_openai_model-20").assertIsDisplayed()
        } finally {
            vm.viewModelScope.cancel()
            engineScope.cancel()
            database.close()
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }

    @Test
    fun chatModelChooserStep_showsAllModelsButtonPast40AndExpands() {
        val fiftyModels = (1..50).map { "catalog-model-$it" }
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ModelChooserStep(
                    currentModel = "catalog-model-1",
                    activeProviderSlug = "openrouter",
                    currentReasoningEffort = "medium",
                    providers = listOf(
                        ModelOptionProvider(slug = "openrouter", name = "OpenRouter", models = fiftyModels),
                    ),
                    starredModels = emptyList(),
                    isLoading = false,
                    isSwitching = false,
                    onBack = {},
                    onRefresh = {},
                    onSelectModel = { _, _ -> },
                    onToggleStarModel = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("chat_model_show_all_openrouter").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("catalog-model-45").performScrollTo().assertIsDisplayed()
    }

    private fun waitFor(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        throw AssertionError("Condition not met within ${timeoutMs}ms")
    }
}
