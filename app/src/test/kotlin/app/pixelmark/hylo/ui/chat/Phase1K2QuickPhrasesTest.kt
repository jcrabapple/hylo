package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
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
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.QuickPhraseKind
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.settings.ChatSettingsSubScreen
import app.pixelmark.hylo.ui.host.HostControlTestTags
import java.io.File
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class Phase1K2QuickPhrasesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var quickPhrasesRepository: QuickPhrasesRepository
    private val createdViewModels = mutableListOf<ChatThreadViewModel>()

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

        val phrasesFile = File(tempFolder.newFolder("k2_phrases"), "quick_phrases.preferences_pb")
        quickPhrasesRepository = QuickPhrasesRepository(
            PreferenceDataStoreFactory.create(scope = engineScope, produceFile = { phrasesFile }),
        )

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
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

        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-k2",
                    displayName = "Host K2",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        createdViewModels.clear()
        sessionEngine.disconnect()
        collectorScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun newThreadVm(): ChatThreadViewModel {
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            quickPhrasesRepository = quickPhrasesRepository,
        )
        createdViewModels += vm
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return vm
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) throw AssertionError("Timed out waiting for: $description")
    }

    @Test
    fun pureHelpers_appendSnippetAndPrependInstructionCleanly() {
        assertEquals("Hello", appendSnippetToDraft("", "Hello"))
        assertEquals("Draft\nHello", appendSnippetToDraft("Draft", "Hello"))
        assertEquals("Draft\nHello", appendSnippetToDraft("Draft\n", "Hello"))
        assertEquals("Draft Hello", appendSnippetToDraft("Draft ", "Hello"))

        val instruction = QuickPhrase(
            id = "inst-1",
            title = "Concise",
            content = "Be brief.",
            kind = QuickPhraseKind.INSTRUCTION,
        )
        assertEquals("[Instruction: Be brief.]\n\nExplain Gradle", composePromptWithInstruction(instruction, "Explain Gradle"))
        assertEquals("Explain Gradle", composePromptWithInstruction(null, "Explain Gradle"))
        assertEquals("", composePromptWithInstruction(instruction, ""))
    }

    @Test
    fun chatThreadViewModel_snippetPreservesDraftAndInstructionPrependsOnceThenClears() {
        val vm = newThreadVm()
        vm.openCreatedSession(
            machineId = "m-k2",
            profileName = "default",
            snapshot = CanonicalSnapshot(
                sessionId = "sess-k2-1",
                storedSessionId = "sess-k2-1",
                info = CanonicalSnapshotInfo(title = "Quick phrase chat"),
            ),
        )
        awaitCondition("starter phrases emitted") {
            vm.uiState.value.quickPhrases.isNotEmpty()
        }

        vm.onDraftChanged("Existing context")
        vm.applyQuickPhrase(
            QuickPhrase(
                id = "snip-1",
                title = "Diff",
                content = "Focus on minimal diff.",
                kind = QuickPhraseKind.SNIPPET,
            ),
        )
        awaitCondition("snippet appended to draft") {
            vm.uiState.value.draftText == "Existing context\nFocus on minimal diff."
        }

        val instruction = QuickPhrase(
            id = "inst-cite",
            title = "Cite sources",
            content = "Cite exact file paths.",
            kind = QuickPhraseKind.INSTRUCTION,
        )
        vm.applyQuickPhrase(instruction)
        awaitCondition("instruction armed") {
            vm.uiState.value.armedInstruction?.id == "inst-cite"
        }

        vm.sendPrompt()
        awaitCondition("outbox contains instruction-prefixed prompt and armed chip cleared") {
            val pending = runBlocking { database.pendingSubmissionDao().observeForSessionIds("m-k2", "default", "sess-k2-1", "sess-k2-1").first() }
            pending.any { it.text == "[Instruction: Cite exact file paths.]\n\nExisting context\nFocus on minimal diff." } &&
                vm.uiState.value.armedInstruction == null &&
                vm.uiState.value.draftText.isEmpty()
        }

        // Switching sessions also clears any armed instruction.
        vm.applyQuickPhrase(instruction)
        awaitCondition("instruction re-armed") { vm.uiState.value.armedInstruction != null }
        vm.openCreatedSession(
            machineId = "m-k2",
            profileName = "default",
            snapshot = CanonicalSnapshot(
                sessionId = "sess-k2-2",
                storedSessionId = "sess-k2-2",
                info = CanonicalSnapshotInfo(title = "Second chat"),
            ),
        )
        awaitCondition("instruction cleared on session switch") {
            vm.uiState.value.armedInstruction == null
        }
    }

    @Test
    fun quickPhrasesSheet_filtersCreatesAndSelectsCard() {
        val saved = mutableListOf<QuickPhrase>()
        val selected = mutableListOf<QuickPhrase>()
        val phrases = listOf(
            QuickPhrase(
                id = "i-1",
                title = "Concise",
                content = "Keep it short.",
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = true,
            ),
            QuickPhrase(
                id = "s-1",
                title = "Summarize",
                content = "Summarize key bullets.",
                kind = QuickPhraseKind.SNIPPET,
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                QuickPhrasesSheet(
                    phrases = phrases,
                    onSelectPhrase = { selected += it },
                    onSavePhrase = { saved += it },
                    onDeletePhrase = {},
                    onTogglePin = {},
                    onMovePhrase = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUICK_PHRASES_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_QUICK_PHRASE_ROW_PREFIX}i-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_QUICK_PHRASE_ROW_PREFIX}s-1").assertIsDisplayed()

        // Filter to snippets only
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_QUICK_PHRASE_FILTER_PREFIX}SNIPPET").performClick()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_QUICK_PHRASE_ROW_PREFIX}s-1").performClick()
        assertEquals(listOf("s-1"), selected.map { it.id })

        // Create a new card via dialog
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUICK_PHRASE_ADD_BUTTON).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUICK_PHRASE_TITLE_INPUT).performTextInput("Bug hunt")
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUICK_PHRASE_CONTENT_INPUT).performTextInput("Find root cause first.")
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUICK_PHRASE_SAVE_BUTTON).performClick()
        assertEquals(1, saved.size)
        assertEquals("Bug hunt", saved[0].title)
        assertEquals("Find root cause first.", saved[0].content)
    }

    @Test
    fun chatThreadScreen_showsArmedInstructionChipAndClearCallback() {
        var cleared = false
        val instruction = QuickPhrase(
            id = "inst-active",
            title = "Cite sources",
            content = "Cite URLs.",
            kind = QuickPhraseKind.INSTRUCTION,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-k2",
                        profileName = "default",
                        activeSessionId = "sess-1",
                        armedInstruction = instruction,
                    ),
                    genUiRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
                    genUiLivingRegistry = GenUiLivingBoardRegistry(),
                    isExpandedWidth = false,
                    showBackButton = true,
                    onNavigateBack = {},
                    onDraftChanged = {},
                    onSendPrompt = { _, _ -> },
                    onRetryOutbox = {},
                    onStopTurn = {},
                    onSteerTurn = {},
                    onUndoLastTurn = {},
                    onLoadOlderTranscript = {},
                    onSteerQueuedAdmission = {},
                    onReplaceQueuedAdmission = { _, _ -> },
                    onResumeHeldQueue = {},
                    onAttachPhotos = {},
                    onRemoveAttachment = {},
                    onRenameSession = {},
                    onArchiveSession = {},
                    onDeleteSession = {},
                    onOpenAgentSwitcher = {},
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                    onClearArmedInstruction = { cleared = true },
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ARMED_INSTRUCTION_CHIP).assertIsDisplayed()
        composeTestRule.onNodeWithText("Cite sources").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_ARMED_INSTRUCTION_CLEAR).performClick()
        assertTrue(cleared)
    }

    @Test
    fun chatSettingsSubScreen_quickPhrasesRowDispatchesOpenAction() {
        val actions = mutableListOf<ChatSettingsAction>()
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatSettingsSubScreen(
                    preferences = UserPreferences(),
                    onAction = { actions += it },
                    onBack = {},
                    calmerMotion = true,
                    categoryBackEdge = 0,
                    categoryBackProgress = 0f,
                )
            }
        }

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_QUICK_PHRASES_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_QUICK_PHRASES_ROW).performClick()
        assertTrue(actions.contains(ChatSettingsAction.OpenQuickPhrases))
    }
}
