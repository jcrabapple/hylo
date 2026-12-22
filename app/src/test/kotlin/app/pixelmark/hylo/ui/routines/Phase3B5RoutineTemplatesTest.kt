package app.pixelmark.hylo.ui.routines

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.database.prefs.SavedRoutineVariable
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class Phase3B5RoutineTemplatesTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var vm: RoutinesViewModel

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(404)
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder().enforceCleartextEndpointSecurity(validator).build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        vm.viewModelScope.cancel()
        sessionEngine.disconnect()
        collectorScope.cancel()
        engineScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(50L)
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        runCatching { server.shutdown() }
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(10L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition was not met within ${timeoutMs}ms", predicate())
    }

    @Test
    fun templateEngine_parsesDuplicatesDefaultsEscapesAndPreservesReservedTokens() {
        val tpl = """
            Check {{repo}} and re-verify {{repo}} using {{branch:main}}.
            Keep literal \{\{not_a_var\}\}.
            Auth with {{vault:api.example.com}} and prompt {{ask_user:2fa}}.
        """.trimIndent()

        val specs = RoutineTemplateEngine.extractVariables(tpl)
        assertEquals(listOf("repo", "branch"), specs.map { it.name })
        assertTrue(specs[0].required)
        assertEquals("main", specs[1].defaultValue)
        assertFalse(specs[1].required)

        val missing = RoutineTemplateEngine.substitute(tpl, specs, emptyMap())
        assertFalse(missing.isValid)
        assertEquals(listOf("repo"), missing.missingRequired)

        val rendered = RoutineTemplateEngine.substitute(tpl, specs, mapOf("repo" to "Hylo"))
        assertTrue(rendered.isValid)
        assertTrue(rendered.renderedText.contains("Check Hylo and re-verify Hylo using main."))
        assertTrue(rendered.renderedText.contains("Keep literal {{not_a_var}}."))
        assertTrue(rendered.renderedText.contains("{{vault:api.example.com}}"))
        assertTrue(rendered.renderedText.contains("{{ask_user:2fa}}"))
    }

    @Test
    fun templateEngine_scrubsApiKeysJwtsLuhnCardsAssignmentsAndCredentialedUrls() {
        val raw = """
            Call https://alice:supersecret@api.example.com/v1/items
            Use sk-1234567890abcdef and eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abcDEF123456
            Card 4532 0151 1283 0366
            password=hunter2 token="tok_secret_value"
        """.trimIndent()

        val report = RoutineTemplateEngine.scrubPromptForRoutine(raw)
        assertTrue(report.redactionCount >= 5)
        assertFalse(report.scrubbedText.contains("supersecret"))
        assertFalse(report.scrubbedText.contains("sk-1234567890abcdef"))
        assertFalse(report.scrubbedText.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(report.scrubbedText.contains("4532 0151 1283 0366"))
        assertFalse(report.scrubbedText.contains("hunter2"))
        assertFalse(report.scrubbedText.contains("tok_secret_value"))
        assertTrue(report.scrubbedText.contains("{{vault:"))
        // Ensure scrubbed vault tokens are NEVER exposed as editable variables.
        assertTrue(RoutineTemplateEngine.extractVariables(report.scrubbedText).isEmpty())
    }

    @Test
    fun templateEngine_detectsAndReplacesConcreteUrlsDatesAndPaths() {
        val prompt = "Inspect https://github.com/org/repo on 2026-12-22 at /var/log/app/error.log"
        val candidates = RoutineTemplateEngine.detectSuggestedBlanks(prompt)
        assertEquals(listOf("URL", "Date", "Path"), candidates.map { it.kind })

        val updated = RoutineTemplateEngine.replaceCandidateWithPlaceholder(prompt, candidates.first())
        assertTrue(updated.contains("{{target_url:https://github.com/org/repo}}"))
    }

    @Test
    fun routinesViewModel_stageAndConsumePendingCronDraft_scrubsSecretsAndSwitchesTab() {
        vm.stageCronDraft(
            name = "Nightly check",
            prompt = "Run against https://ops:secretpass@host.internal/health",
            profileName = "ops",
            schedule = "0 2 * * *",
        )
        awaitCondition { vm.uiState.value.pendingCronDraft != null }
        val draft = vm.uiState.value.pendingCronDraft
        assertNotNull(draft)
        assertEquals(RoutinesHubTab.CRON, vm.uiState.value.selectedTab)
        assertEquals("Nightly check", draft!!.name)
        assertEquals("ops", draft.profileName)
        assertEquals("0 2 * * *", draft.schedule)
        assertFalse(draft.prompt.contains("secretpass"))

        vm.consumePendingCronDraft()
        awaitCondition { vm.uiState.value.pendingCronDraft == null }
        assertNull(vm.uiState.value.pendingCronDraft)
    }

    @Test
    fun saveTaskAsRoutineSheet_scrubsSecretsAndSavesTemplate() {
        var saved: SavedRoutineTemplate? = null

        composeTestRule.setContent {
            HyloExpressiveTheme {
                SaveTaskAsRoutineSheet(
                    initialName = "Release Check",
                    initialPrompt = "Check https://example.com/status password=abc",
                    defaultProfileName = "coder",
                    availableProfiles = listOf("coder", "ops"),
                    onSaveTemplate = { saved = it },
                    onScheduleAsCron = { _, _, _ -> },
                    onDismiss = {},
                )
            }
        }
        composeTestRule.onNodeWithTag(RoutinesTestTags.SAVE_TASK_ROUTINE_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesTestTags.SAVE_TASK_REDACTION_BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesTestTags.SAVE_TASK_SAVE_TEMPLATE_BUTTON).performClick()
        composeTestRule.waitForIdle()
        assertNotNull(saved)
        assertFalse(saved!!.promptTemplate.contains("password=abc"))
    }

    @Test
    fun runRoutineTemplateSheet_blocksMissingRequiredAndDispatchesOnFill() {
        var sentPair: Pair<String, String>? = null
        val template = SavedRoutineTemplate(
            id = "tpl-run",
            name = "Deploy Check",
            promptTemplate = "Check {{service}} on {{env:prod}}",
            defaultProfileName = "ops",
            variables = listOf(
                SavedRoutineVariable(name = "service", label = "Service", required = true),
                SavedRoutineVariable(name = "env", label = "Environment", defaultValue = "prod", required = false),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                RunRoutineTemplateSheet(
                    template = template,
                    onEditInComposer = { _, _ -> },
                    onSendNow = { profile, rendered -> sentPair = profile to rendered },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesTestTags.RUN_TEMPLATE_SEND_BUTTON).assertIsNotEnabled()
        composeTestRule.onNodeWithTag("${RoutinesTestTags.RUN_TEMPLATE_VAR_PREFIX}service")
            .performTextInput("billing")
        composeTestRule.onNodeWithTag(RoutinesTestTags.RUN_TEMPLATE_SEND_BUTTON)
            .assertIsEnabled()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals("ops" to "Check billing on prod", sentPair)
    }

    @Test
    fun routineTemplateEngine_allRegexFieldsUseIcuSafeBraces() {
        val regexFields = RoutineTemplateEngine::class.java.declaredFields.filter {
            Regex::class.java.isAssignableFrom(it.type)
        }
        assertTrue("Expected Regex fields on RoutineTemplateEngine", regexFields.isNotEmpty())
        val quantifierPrefix = Regex("""^\{\d+(?:,\d*)?\}""")
        for (field in regexFields) {
            field.isAccessible = true
            val pattern = (field.get(RoutineTemplateEngine) as Regex).pattern
            var i = 0
            var inCharClass = false
            while (i < pattern.length) {
                val c = pattern[i]
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (inCharClass) {
                    if (c == ']') inCharClass = false
                    i++
                    continue
                }
                if (c == '[') {
                    inCharClass = true
                    i++
                    continue
                }
                if (c == '{') {
                    val match = quantifierPrefix.find(pattern.substring(i))
                    assertTrue(
                        "Unescaped '{' in RoutineTemplateEngine.${field.name} at index $i: $pattern",
                        match != null,
                    )
                    i += match!!.value.length
                    continue
                }
                assertTrue(
                    "Unescaped '}' in RoutineTemplateEngine.${field.name} at index $i: $pattern",
                    c != '}',
                )
                i++
            }
        }
    }
}
