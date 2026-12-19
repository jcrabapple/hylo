package app.pixelmark.hylo.ui.agents

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class R6GuardrailsDeleteConfirmTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope

    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val recordedRestRequests = CopyOnWriteArrayList<String>()
    private val serverRules = mutableListOf(
        ApprovalRuleItem(
            id = "rule-deny-push",
            effect = ApprovalRuleItem.EFFECT_DENY,
            kind = ApprovalRuleItem.KIND_COMMAND,
            commandPattern = "git push --force*",
            context = ApprovalRuleItem.CONTEXT_ANY,
            label = "Block force push",
            enabled = true,
        ),
        ApprovalRuleItem(
            id = "rule-allow-notes",
            effect = ApprovalRuleItem.EFFECT_ALWAYS_ALLOW,
            kind = ApprovalRuleItem.KIND_ACCESS,
            access = "read",
            pathGlob = "~/notes/**",
            context = ApprovalRuleItem.CONTEXT_INTERACTIVE,
            label = "Read personal notes",
            enabled = true,
        ),
    )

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
        installMockGateway()
        server.start()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        engineScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private fun awaitCondition(description: String, timeoutMillis: Long = 6_000L, predicate: () -> Boolean) {
        try {
            composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                predicate()
            }
        } catch (err: AssertionError) {
            throw AssertionError("Timed out waiting for: $description", err)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    private suspend fun seedMachineAndProfiles() {
        val machine = MachineEntity(
            machineId = "m-r6g",
            displayName = "snakepit-r6g",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_797_500_000_000L,
            createdAtEpochMs = 1_797_490_000_000L,
        )
        vault.saveSessionToken(machine.machineId, "test-token-r6g")
        database.machineDao().upsertAsPrimary(machine)
        database.agentProfileDao().upsertAll(
            listOf(
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "default",
                    displayName = "Default",
                    description = "Primary coordinator",
                    modelName = "gpt-5",
                    providerName = "openai",
                    seedColorArgb = HyloColorTokens.IrisRelay.toArgb(),
                    shapeId = "COOKIE_9",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_797_500_000_000L,
                ),
            ),
        )
    }

    private fun installMockGateway() {
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-r6g"}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text) as? JsonObject ?: return
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["approval","clarify"]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )

                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-r6g","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"]}}""",
                    )

                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gpt-5","provider":"openai"}]}}""",
                    )

                    else -> webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{}}""")
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?').orEmpty()
                val method = request.method.orEmpty()
                val body = request.body.readUtf8()
                recordedRestRequests += "$method $path"
                return when {
                    path == "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ticket":"tk-r6g","expires_in":30}""")

                    path == "/api/ws" -> MockResponse().withWebSocketUpgrade(wsListener)

                    path == "/api/profiles" && method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"gpt-5","provider":"openai"}]}""")

                    path == "/api/profiles/default/approval-rules" && method == "GET" -> {
                        val rulesJson = HyloJson.encodeToString(
                            kotlinx.serialization.builtins.ListSerializer(ApprovalRuleItem.serializer()),
                            serverRules,
                        )
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"profile":"default","tier0_summary":["Protect ~/.ssh and .env secrets"],"rules":$rulesJson}""")
                    }

                    path.startsWith("/api/profiles/default/approval-rules/") && method == "DELETE" -> {
                        val ruleId = path.substringAfterLast('/')
                        serverRules.removeAll { it.id == ruleId }
                        MockResponse().setResponseCode(200).setBody("""{"ok":true,"deleted":true,"id":"$ruleId"}""")
                    }

                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }
    }

    @Test
    fun med16_denyGuardrailDeleteRequiresConfirmation() {
        runBlocking { seedMachineAndProfiles() }
        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        sessionEngine.connect("m-r6g", force = true)
        composeTestRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                AgentsStudioScreen(
                    uiState = state,
                    viewModel = vm,
                    onOpenBotChat = { _, _, _, _, _ -> },
                    onLaunchExternalUrl = {},
                )
            }
        }

        awaitCondition("connected and active profile loaded") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected &&
                vm.uiState.value.activeProfile != null
        }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_GUARDRAILS_BUTTON).performClick()
        awaitCondition("guardrails loaded") {
            vm.uiState.value.guardrailsEditor?.isLoading == false
        }

        // First tap opens confirmation; rule and server remain untouched.
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_DELETE_PREFIX}rule-deny-push")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Delete Deny guardrail?").assertIsDisplayed()
        assertTrue(vm.uiState.value.guardrailsEditor?.rules?.any { it.id == "rule-deny-push" } == true)
        assertFalse(recordedRestRequests.any { it.startsWith("DELETE /api/profiles/default/approval-rules/rule-deny-push") })

        // Cancel keeps the rule.
        composeTestRule.onNodeWithText("Cancel").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Delete Deny guardrail?").assertDoesNotExist()
        assertTrue(vm.uiState.value.guardrailsEditor?.rules?.any { it.id == "rule-deny-push" } == true)

        // Confirming deletes the Deny rule.
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_DELETE_PREFIX}rule-deny-push")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Delete rule").performClick()
        awaitCondition("deny rule deleted") {
            vm.uiState.value.guardrailsEditor?.rules?.none { it.id == "rule-deny-push" } == true
        }
        assertTrue(recordedRestRequests.any { it.startsWith("DELETE /api/profiles/default/approval-rules/rule-deny-push") })

        // Non-Deny (Always allow) rule deletes without a confirmation dialog.
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_DELETE_PREFIX}rule-allow-notes")
            .performScrollTo()
            .performClick()
        awaitCondition("allow rule deleted without confirmation") {
            vm.uiState.value.guardrailsEditor?.rules?.none { it.id == "rule-allow-notes" } == true
        }
        composeTestRule.onNodeWithText("Delete Deny guardrail?").assertDoesNotExist()
        assertTrue(recordedRestRequests.any { it.startsWith("DELETE /api/profiles/default/approval-rules/rule-allow-notes") })
    }
}
