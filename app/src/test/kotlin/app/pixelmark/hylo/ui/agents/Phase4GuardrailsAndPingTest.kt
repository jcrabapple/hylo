package app.pixelmark.hylo.ui.agents

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.ApprovalChoice
import app.pixelmark.hylo.core.protocol.ApprovalKind
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ServerRequestMethods
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.chat.AgentPingToolMeta
import app.pixelmark.hylo.ui.chat.AgentPingToolPill
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.LocalApprovalArmClock
import app.pixelmark.hylo.ui.chat.ServerRequestDeck
import app.pixelmark.hylo.ui.chat.ToolCallItem
import app.pixelmark.hylo.ui.chat.ToolExecutionStatus
import app.pixelmark.hylo.ui.chat.extractAgentPingReply
import app.pixelmark.hylo.ui.chat.mergeAgentPingMeta
import app.pixelmark.hylo.ui.chat.parseAgentPingMeta
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Phase4GuardrailsAndPingTest {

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
    private val recordedRestRequests = CopyOnWriteArrayList<Pair<String, String>>()
    private val return404ForApprovalRules = AtomicBoolean(false)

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
        val refreshCoordinator = TokenRefreshCoordinator(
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
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        engineScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private fun awaitCondition(
        description: String,
        timeoutMillis: Long = 6_000L,
        predicate: () -> Boolean,
    ) {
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

    private suspend fun seedMachineAndProfiles(): MachineEntity {
        val machine = MachineEntity(
            machineId = "m-p4",
            displayName = "snakepit-p4",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_797_400_000_000L,
            createdAtEpochMs = 1_797_390_000_000L,
        )
        vault.saveSessionToken(machine.machineId, "test-token-p4")
        database.machineDao().upsertAsPrimary(machine)
        database.agentProfileDao().upsertAll(
            listOf(
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "default",
                    displayName = "Default",
                    description = "Primary coordinator",
                    modelName = "claude-opus-4-6",
                    providerName = "anthropic",
                    seedColorArgb = HyloColorTokens.IrisRelay.toArgb(),
                    shapeId = "COOKIE_9",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_797_400_000_000L,
                ),
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "research",
                    displayName = "Researcher",
                    description = "Deep research specialist",
                    modelName = "gemini-3-pro",
                    providerName = "google",
                    seedColorArgb = HyloColorTokens.JadeCanopy.toArgb(),
                    shapeId = "CLOVER_4",
                    isActiveOnHost = false,
                    updatedAtEpochMs = 1_797_400_000_000L,
                ),
            ),
        )
        return machine
    }

    private fun installMockGateway() {
        val serverRules = mutableListOf(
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

        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-p4"}}}""",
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
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-p4","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"]}}""",
                    )

                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"claude-opus-4-6","provider":"anthropic"},{"name":"research","display_name":"Researcher","is_default":false,"model":"gemini-3-pro","provider":"google"}]}}""",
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
                recordedRestRequests += "$method $path" to body

                if (path.startsWith("/api/profiles/") && path.contains("/approval-rules") &&
                    return404ForApprovalRules.get()
                ) {
                    return MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}""")
                }

                return when {
                    path == "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ticket":"tk-p4","expires_in":30}""")

                    path == "/api/ws" -> MockResponse().withWebSocketUpgrade(wsListener)

                    path == "/api/profiles" && method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"profiles":[{"name":"default","display_name":"Default","is_default":true,"model":"claude-opus-4-6","provider":"anthropic"},{"name":"research","display_name":"Researcher","is_default":false,"model":"gemini-3-pro","provider":"google"}]}""")

                    path == "/api/profiles/default/approval-rules" && method == "GET" -> {
                        val rulesJson = HyloJson.encodeToString(
                            kotlinx.serialization.builtins.ListSerializer(ApprovalRuleItem.serializer()),
                            serverRules,
                        )
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"profile":"default","tier0_summary":["Protect ~/.ssh and .env secrets","Block destructive disk wiping"],"rules":$rulesJson}""")
                    }

                    path.startsWith("/api/profiles/default/approval-rules/") && method == "PUT" -> {
                        val ruleId = path.substringAfterLast('/')
                        val reqObj = HyloJson.decodeFromString(
                            app.pixelmark.hylo.core.protocol.ApprovalRuleUpsertRequest.serializer(),
                            body,
                        )
                        val idx = serverRules.indexOfFirst { it.id == ruleId }
                        if (idx >= 0) {
                            val updated = serverRules[idx].copy(enabled = reqObj.enabled)
                            serverRules[idx] = updated
                            val ruleJson = HyloJson.encodeToString(ApprovalRuleItem.serializer(), updated)
                            MockResponse().setResponseCode(200).setBody("""{"ok":true,"rule":$ruleJson}""")
                        } else {
                            MockResponse().setResponseCode(404)
                        }
                    }

                    path.startsWith("/api/profiles/default/approval-rules/") && method == "DELETE" -> {
                        val ruleId = path.substringAfterLast('/')
                        serverRules.removeAll { it.id == ruleId }
                        MockResponse().setResponseCode(200).setBody("""{"ok":true,"deleted":true,"id":"$ruleId"}""")
                    }

                    path == "/api/profiles/default/approval-rules/compile" && method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"proposed_rules":[{"id":"","effect":"always_allow","kind":"network","host":"api.github.com","context":"interactive","label":"Allow GitHub API","enabled":true}],"warnings":["Host rules apply to all paths on api.github.com."],"rejected_tier0":["Cannot waive Tier 0 secret file protection (.env)"]}""",
                        )

                    path == "/api/profiles/default/approval-rules" && method == "POST" -> {
                        val created = ApprovalRuleItem(
                            id = "rule-saved-gh",
                            effect = ApprovalRuleItem.EFFECT_ALWAYS_ALLOW,
                            kind = ApprovalRuleItem.KIND_NETWORK,
                            host = "api.github.com",
                            context = ApprovalRuleItem.CONTEXT_INTERACTIVE,
                            label = "Allow GitHub API",
                            enabled = true,
                        )
                        serverRules += created
                        val ruleJson = HyloJson.encodeToString(ApprovalRuleItem.serializer(), created)
                        MockResponse().setResponseCode(200).setBody("""{"ok":true,"rule":$ruleJson}""")
                    }

                    path == "/api/profiles/default/approval-rules/simulate" && method == "POST" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"tier":0,"effect":"deny","reason":"Blocked by Tier 0 Protected Floor","tier0_blocked":true}""",
                        )

                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }
    }

    @Test
    fun approvalCard_armedAlwaysDisplaysStandingRuleScopePreview() {
        val armClockMs = AtomicLong(5_000L)
        val emittedResult = AtomicReference<ApprovalResult?>(null)
        val req = PendingServerRequest(
            id = "req-net-gh",
            rawId = JsonPrimitive("req-net-gh"),
            machineId = "m1",
            sessionId = "sess-1",
            method = ServerRequestMethods.APPROVAL,
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "ap-net-1",
                    kind = ApprovalKind.NETWORK,
                    host = "api.github.com",
                    choices = listOf(ApprovalChoice.ONCE, ApprovalChoice.ALWAYS, ApprovalChoice.DENY),
                ),
            ),
            receivedAtEpochMs = 1_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                CompositionLocalProvider(LocalApprovalArmClock provides { armClockMs.get() }) {
                    ServerRequestDeck(
                        inlineRequests = listOf(req),
                        profileName = "research",
                        onRespondApproval = { _, result -> emittedResult.set(result) },
                        onRespondClarify = { _, _ -> },
                    )
                }
            }
        }

        // Before arming Always, the scope preview is hidden.
        assertTrue(
            composeTestRule.onAllNodesWithTag(ChatTestTags.APPROVAL_ALWAYS_SCOPE_PREVIEW)
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        // First tap arms Always and shows the structured scope preview.
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_BTN_ALWAYS)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Tap again to save rule").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_ALWAYS_SCOPE_PREVIEW).assertIsDisplayed()
        composeTestRule.onNodeWithText("Always allow: NETWORK api.github.com for @research").assertIsDisplayed()
        assertEquals(null, emittedResult.get())

        // After the 400ms double-tap debounce, second tap confirms Always.
        armClockMs.addAndGet(1_000L)
        composeTestRule.onNodeWithTag(ChatTestTags.APPROVAL_BTN_ALWAYS).performClick()
        composeTestRule.waitForIdle()
        assertEquals(ApprovalChoice.ALWAYS, emittedResult.get()?.choice)
    }

    @Test
    fun guardrailsSheet_rendersTier0ToggleDeleteCompilePreviewThenExplicitSaveAndSimulate() {
        runBlocking { seedMachineAndProfiles() }
        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        sessionEngine.connect("m-p4", force = true)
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

        // Open Guardrails from ActiveAgentHeroCard.
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_GUARDRAILS_BUTTON)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("guardrails loaded") {
            vm.uiState.value.guardrailsEditor?.isLoading == false
        }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_TIER0_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("• Protect ~/.ssh and .env secrets").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_ROW_PREFIX}rule-deny-push")
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_ROW_PREFIX}rule-allow-notes")
            .assertIsDisplayed()

        // Toggle rule switch -> PUT.
        val notesToggleTag = "${AgentsStudioTestTags.GUARDRAILS_RULE_TOGGLE_PREFIX}rule-allow-notes"
        composeTestRule.onNodeWithTag(notesToggleTag).assertIsOn().performClick()
        awaitCondition("rule toggled off") {
            vm.uiState.value.guardrailsEditor?.rules
                ?.firstOrNull { it.id == "rule-allow-notes" }?.enabled == false
        }
        composeTestRule.onNodeWithTag(notesToggleTag).assertIsOff()
        assertTrue(
            recordedRestRequests.any { it.first == "PUT /api/profiles/default/approval-rules/rule-allow-notes" },
        )

        // Delete Deny rule -> confirmation dialog first (MED-16), then DELETE.
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_DELETE_PREFIX}rule-deny-push")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Delete Deny guardrail?").assertIsDisplayed()
        assertTrue(
            vm.uiState.value.guardrailsEditor?.rules?.any { it.id == "rule-deny-push" } == true,
        )
        assertFalse(
            recordedRestRequests.any { it.first == "DELETE /api/profiles/default/approval-rules/rule-deny-push" },
        )
        composeTestRule.onNodeWithText("Delete rule").performClick()
        awaitCondition("rule deleted") {
            vm.uiState.value.guardrailsEditor?.rules?.none { it.id == "rule-deny-push" } == true
        }
        assertTrue(
            recordedRestRequests.any { it.first == "DELETE /api/profiles/default/approval-rules/rule-deny-push" },
        )

        // Plain-English compile -> preview shown, zero automatic POST before confirmation.
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_COMPILE_INPUT)
            .performScrollTo()
            .performTextInput("Always allow GitHub API and reading .env")
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_COMPILE_BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("compile preview rendered") {
            vm.uiState.value.guardrailsEditor?.compiledProposals?.isNotEmpty() == true
        }
        assertFalse(
            "Compiling plain English must never POST /approval-rules automatically",
            recordedRestRequests.any { it.first == "POST /api/profiles/default/approval-rules" },
        )
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_COMPILED_PREVIEW)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Blocked by Tier 0 Protected Floor").assertIsDisplayed()

        // Confirm Save Rule -> sends POST and adds rule to active rules list.
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_SAVE_COMPILED_PREFIX}0")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("compiled rule persisted") {
            vm.uiState.value.guardrailsEditor?.rules?.any { it.id == "rule-saved-gh" } == true
        }
        assertTrue(
            recordedRestRequests.any { it.first == "POST /api/profiles/default/approval-rules" },
        )
        composeTestRule.onNodeWithTag("${AgentsStudioTestTags.GUARDRAILS_RULE_ROW_PREFIX}rule-saved-gh")
            .performScrollTo()
            .assertIsDisplayed()

        // Expand Simulate section and run simulation.
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_TOGGLE)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_INPUT)
            .performScrollTo()
            .performTextInput("cat ~/.ssh/id_rsa")
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitCondition("simulate result shown") {
            vm.uiState.value.guardrailsEditor?.simulationResult != null
        }
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_SIMULATE_RESULT)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Blocked (Tier 0)").assertIsDisplayed()
    }

    @Test
    fun guardrailsSheet_degradesGracefullyOnStockGateway404() {
        return404ForApprovalRules.set(true)
        runBlocking { seedMachineAndProfiles() }
        val vm = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        sessionEngine.connect("m-p4", force = true)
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
        awaitCondition("guardrails fallback banner rendered") {
            vm.uiState.value.guardrailsEditor?.isLoading == false
        }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_UNAVAILABLE_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.GUARDRAILS_TIER0_CARD).assertIsDisplayed()
        assertTrue(
            composeTestRule.onAllNodesWithTag(AgentsStudioTestTags.GUARDRAILS_COMPILE_INPUT)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun agentPingPill_andParsersRenderRunningToExpandedReply() {
        // Verify JSON argument/result parsing helpers directly.
        val args = buildJsonObject {
            put("target_profile", "research")
            put("question", "Summarize latest coding benchmarks")
            put("read_only", true)
        }
        val startedMeta = parseAgentPingMeta(toolName = "agent.ping", args = args, argsText = null)
        assertNotNull(startedMeta)
        assertEquals("research", startedMeta?.targetProfile)
        assertEquals("Summarize latest coding benchmarks", startedMeta?.question)
        assertTrue(startedMeta?.readOnly == true)

        val resultJson = buildJsonObject {
            put("reply", "Qwen 3.5 leads on SWE-bench Verified with 74.2%.")
            put("call_chain", JsonArray(listOf(JsonPrimitive("default"), JsonPrimitive("research"))))
        }
        val completedMeta = mergeAgentPingMeta(
            existing = startedMeta,
            incoming = parseAgentPingMeta(toolName = "agent.ping", args = null, argsText = null, result = resultJson),
        )
        assertEquals(listOf("default", "research"), completedMeta?.callChain)
        assertEquals(
            "Qwen 3.5 leads on SWE-bench Verified with 74.2%.",
            extractAgentPingReply(result = resultJson, resultText = null, summary = null),
        )

        // Verify AgentPingToolPill UI transitions from running -> completed -> expanded reply.
        val researchProfile = AgentProfileEntity(
            machineId = "m-p4",
            profileName = "research",
            displayName = "Researcher",
            description = "Deep research specialist",
            modelName = "gemini-3-pro",
            providerName = "google",
            seedColorArgb = HyloColorTokens.JadeCanopy.toArgb(),
            shapeId = "CLOVER_4",
            isActiveOnHost = false,
            updatedAtEpochMs = 1_000L,
        )
        var toolState by mutableStateOf(
            ToolCallItem(
                id = "ping-1",
                name = "agent.ping",
                argSummary = "Summarize latest coding benchmarks",
                status = ToolExecutionStatus.RUNNING,
                pingMeta = startedMeta,
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false, animatePaletteTransition = false) {
                AgentPingToolPill(
                    tool = toolState,
                    availableProfiles = listOf(researchProfile),
                )
            }
        }

        val pillTag = "${ChatTestTags.CHAT_AGENT_PING_PILL_PREFIX}ping-1"
        val wavyTag = "${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}ping-1"
        composeTestRule.onNodeWithTag(pillTag).assertIsDisplayed()
        composeTestRule.onNodeWithText("Asking Researcher…").assertIsDisplayed()
        composeTestRule.onNodeWithText("@research").assertIsDisplayed()
        composeTestRule.onNodeWithText("Read-only").assertIsDisplayed()
        composeTestRule.onNodeWithText("Summarize latest coding benchmarks").assertIsDisplayed()
        composeTestRule.onNodeWithTag(wavyTag).assertIsDisplayed()

        // Complete the consultation and expand the pill to inspect reply and call chain.
        toolState = toolState.copy(
            status = ToolExecutionStatus.COMPLETED,
            durationSeconds = 1.8,
            outputPreview = "Qwen 3.5 leads on SWE-bench Verified with 74.2%.",
            pingMeta = completedMeta,
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Asked Researcher").assertIsDisplayed()
        composeTestRule.onNodeWithText("1.8s").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithTag(wavyTag).fetchSemanticsNodes().isEmpty())

        composeTestRule.onNodeWithTag(pillTag).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Chain: @default → @research").assertIsDisplayed()
        composeTestRule.onNodeWithText("Qwen 3.5 leads on SWE-bench Verified with 74.2%.").assertIsDisplayed()
    }
}
