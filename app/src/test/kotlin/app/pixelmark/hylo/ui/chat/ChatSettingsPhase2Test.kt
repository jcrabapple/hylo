package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.ChatReadingTypography
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.ReadingFontFamily
import app.pixelmark.hylo.core.database.prefs.ReadingLineSpacing
import app.pixelmark.hylo.core.database.prefs.ReadingParagraphSpacing
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.RoomDescriptor
import app.pixelmark.hylo.core.protocol.RoomDriverStatus
import app.pixelmark.hylo.core.protocol.RoomMember
import app.pixelmark.hylo.core.protocol.RoomMemberActivity
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.agents.AgentsStudioTab
import app.pixelmark.hylo.ui.agents.AgentsStudioTestTags
import app.pixelmark.hylo.ui.agents.AgentsStudioUiState
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.agents.GroupRoomsStage
import app.pixelmark.hylo.ui.agents.resolveRoomActivityEmoji
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.settings.AppSettingsScreen
import app.pixelmark.hylo.ui.settings.AppSettingsTestTags
import app.pixelmark.hylo.ui.host.HostControlViewModel
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class ChatSettingsPhase2Test {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var engineScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val prefsFile = File(tempFolder.newFolder("chat_settings_prefs"), "chat_settings.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)

        vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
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

        server = MockWebServer()
        server.dispatcher = createDispatcher()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        engineScope.cancel()
        prefsScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun chatSettingsSubScreen_rendersAllSectionsAndPersistsChanges() {
        val baseUrl = server.url("/").toString().trimEnd('/')
        runBlocking {
            vault.saveSessionToken("m-chat-prefs", "token-chat-prefs")
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-chat-prefs",
                    displayName = "Hermes Host",
                    baseUrl = baseUrl,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    lastConnectedAtEpochMs = 1_797_300_000_000L,
                    createdAtEpochMs = 1_797_290_000_000L,
                ),
            )
        }
        sessionEngine.connect("m-chat-prefs", force = true)
        waitUntil { sessionEngine.connectionState.value is ConnectionStatus.Connected }

        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(UserPreferences())
                AppSettingsScreen(
                    userPreferences = prefs,
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = {},
                    onChatSettingsAction = { action ->
                        prefsScope.launch {
                            when (action) {
                                is ChatSettingsAction.SetChatStyle ->
                                    preferencesRepository.setChatStyle(action.style)
                                ChatSettingsAction.OpenQuickPhrases -> Unit
                                is ChatSettingsAction.SetResumeLastChat ->
                                    preferencesRepository.setResumeLastChatEnabled(action.enabled)
                                is ChatSettingsAction.SetDismissKeyboardOnSend ->
                                    preferencesRepository.setDismissKeyboardOnSend(action.enabled)
                                is ChatSettingsAction.SetShowWorkspaceLocationInHeader ->
                                    preferencesRepository.setShowWorkspaceLocationInHeader(action.enabled)
                                is ChatSettingsAction.SetStreamReplies ->
                                    preferencesRepository.setStreamReplies(action.enabled)
                                is ChatSettingsAction.SetDefaultShowToolCalls ->
                                    preferencesRepository.setDefaultShowToolCalls(action.enabled)
                                is ChatSettingsAction.SetDefaultShowThinking ->
                                    preferencesRepository.setDefaultShowThinking(action.enabled)
                                is ChatSettingsAction.SetDefaultFoldFinishedTurns ->
                                    preferencesRepository.setDefaultFoldFinishedTurns(action.enabled)
                                is ChatSettingsAction.SetDefaultLinkPreviews ->
                                    preferencesRepository.setLinkPreviewsEnabled(action.enabled)
                                is ChatSettingsAction.SetShowConversationMinimap ->
                                    preferencesRepository.setShowConversationMinimap(action.enabled)
                                is ChatSettingsAction.SetDefaultShowMemoryUpdates ->
                                    preferencesRepository.setDefaultShowMemoryUpdates(action.enabled)
                                is ChatSettingsAction.SetOpenLinksInApp ->
                                    preferencesRepository.setOpenLinksInApp(action.enabled)
                                is ChatSettingsAction.SetShowRoomActivityEmoji ->
                                    preferencesRepository.setShowRoomActivityEmoji(action.enabled)
                                is ChatSettingsAction.SetReadingFontFamily ->
                                    preferencesRepository.setReadingFontFamily(action.family)
                                is ChatSettingsAction.SetReadingTextScalePercent ->
                                    preferencesRepository.setReadingTextScalePercent(action.percent)
                                is ChatSettingsAction.SetReadingLineSpacing ->
                                    preferencesRepository.setReadingLineSpacing(action.spacing)
                                is ChatSettingsAction.SetReadingParagraphSpacing ->
                                    preferencesRepository.setReadingParagraphSpacing(action.spacing)
                                is ChatSettingsAction.SetReadingCodeScalePercent ->
                                    preferencesRepository.setReadingCodeScalePercent(action.percent)
                                is ChatSettingsAction.SetReadingWrapCodeLines ->
                                    preferencesRepository.setReadingWrapCodeLines(action.wrap)
                                is ChatSettingsAction.SetReadingWideTextSpacing ->
                                    preferencesRepository.setReadingWideTextSpacing(action.wide)
                                ChatSettingsAction.ResetReadingTypography ->
                                    preferencesRepository.resetReadingTypography()
                                is ChatSettingsAction.SetTtsSpeechRate ->
                                    preferencesRepository.setTtsSpeechRate(action.rate)
                                is ChatSettingsAction.SetTtsVoiceName ->
                                    preferencesRepository.setTtsVoiceName(action.voiceName)
                                is ChatSettingsAction.SetTtsAutoStopOnDictation ->
                                    preferencesRepository.setTtsAutoStopOnDictation(action.enabled)
                                is ChatSettingsAction.SetUserProfile ->
                                    preferencesRepository.setUserProfile(
                                        displayName = action.displayName,
                                        avatarFilePath = action.avatarFilePath,
                                    )
                            }
                        }
                    },
                    onNotificationSettingsAction = {},
                    onSystemReliabilityAction = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW).performClick()
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN).assertIsDisplayed()

        // Style card -> Bubbles
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_STYLE_BUBBLES_CARD).performClick()

        // Reading & Typography preview + controls
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_READING_PREVIEW_CARD))
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_READING_PREVIEW_CARD).assertIsDisplayed()

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CHAT_READING_FONT_PREFIX}${ReadingFontFamily.SERIF.name}"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CHAT_READING_FONT_PREFIX}${ReadingFontFamily.SERIF.name}")
            .performClick()

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_READING_TEXT_SCALE_SLIDER))
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_READING_TEXT_SCALE_SLIDER)
            .performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CHAT_READING_LINE_SPACING_PREFIX}${ReadingLineSpacing.AIRY.name}"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CHAT_READING_LINE_SPACING_PREFIX}${ReadingLineSpacing.AIRY.name}")
            .performClick()

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CHAT_READING_PARAGRAPH_SPACING_PREFIX}${ReadingParagraphSpacing.GENEROUS.name}"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CHAT_READING_PARAGRAPH_SPACING_PREFIX}${ReadingParagraphSpacing.GENEROUS.name}")
            .performClick()

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CHAT_READING_CODE_SIZE_PREFIX}115"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CHAT_READING_CODE_SIZE_PREFIX}115")
            .performClick()

        val switchTags = listOf(
            HostControlTestTags.CHAT_READING_WRAP_CODE_SWITCH,
            HostControlTestTags.CHAT_READING_WIDE_SPACING_SWITCH,
            HostControlTestTags.CHAT_DISMISS_KEYBOARD_SWITCH,
            HostControlTestTags.CHAT_WORKSPACE_LOCATION_SWITCH,
            HostControlTestTags.CHAT_STREAM_REPLIES_SWITCH,
            HostControlTestTags.CHAT_DEFAULT_TOOLS_SWITCH,
            HostControlTestTags.CHAT_DEFAULT_THINKING_SWITCH,
            HostControlTestTags.CHAT_DEFAULT_FOLD_SWITCH,
            HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH,
            HostControlTestTags.CHAT_DEFAULT_MEMORY_SWITCH,
            HostControlTestTags.CHAT_OPEN_LINKS_IN_APP_SWITCH,
            HostControlTestTags.CHAT_ROOM_ACTIVITY_EMOJI_SWITCH,
        )
        for (tag in switchTags) {
            composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
                .performScrollToNode(hasTestTag(tag))
            composeTestRule.onNodeWithTag(tag).performClick()
        }

        waitUntil {
            runBlocking {
                val p = preferencesRepository.preferences.first()
                p.chatStyle == ChatStyle.BUBBLES &&
                    p.readingTypography == ChatReadingTypography(
                        fontFamily = ReadingFontFamily.SERIF,
                        textScalePercent = 120,
                        lineSpacing = ReadingLineSpacing.AIRY,
                        paragraphSpacing = ReadingParagraphSpacing.GENEROUS,
                        codeScalePercent = 115,
                        wrapCodeLines = true,
                        wideTextSpacing = true,
                    ) &&
                    !p.dismissKeyboardOnSend &&
                    !p.showWorkspaceLocationInHeader &&
                    !p.streamReplies &&
                    !p.defaultShowToolCalls &&
                    !p.defaultShowThinking &&
                    !p.defaultFoldFinishedTurns &&
                    !p.linkPreviewsEnabled &&
                    p.defaultShowMemoryUpdates &&
                    !p.openLinksInApp &&
                    !p.showRoomActivityEmoji
            }
        }

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_READING_RESET_BUTTON))
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_READING_RESET_BUTTON).performClick()
        waitUntil {
            runBlocking {
                preferencesRepository.preferences.first().readingTypography == ChatReadingTypography.DEFAULT
            }
        }
    }

    @Test
    fun chatThread_appliesStyleHeaderLocationBufferingFoldAndMemoryNotes() {
        val boardRepo = stubBoardRepository()
        val livingRegistry = GenUiLivingBoardRegistry()

        var isStreamingState by mutableStateOf(true)
        var showWorkspaceLocState by mutableStateOf(true)
        var showMemoryNoteState by mutableStateOf(true)

        composeTestRule.setContent {
            val prefs = UserPreferences(
                chatStyle = ChatStyle.BUBBLES,
                showWorkspaceLocationInHeader = showWorkspaceLocState,
                streamReplies = false,
                defaultShowToolCalls = true,
                defaultShowThinking = true,
                defaultFoldFinishedTurns = true,
                defaultShowMemoryUpdates = showMemoryNoteState,
                linkPreviewsEnabled = false,
            )
            val turn = TimelineItem.AssistantTurn(
                itemKey = "t1",
                turnId = "t1",
                reasoning = "Inspecting config schema",
                isReasoningStreaming = false,
                isTurnStreaming = isStreamingState,
                parts = listOf(
                    AssistantTurnPart.ToolGroup(
                        partId = "tg1",
                        tools = listOf(
                            ToolCallItem(
                                id = "tc1",
                                name = "memory",
                                status = ToolExecutionStatus.COMPLETED,
                                durationSeconds = 0.4,
                            ),
                        ),
                    ),
                    AssistantTurnPart.ProseSegment(
                        partId = "p1",
                        segmentIndex = 0,
                        rawText = "Finished answer from Hermes.",
                        isSealed = !isStreamingState,
                    ),
                ),
                memoryUpdateNote = "Updated memory",
            )
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-1",
                        sessionTitle = "Chat Settings QA",
                        sessionCwd = "/var/home/jason/projects/Hylo",
                        sessionProjectName = "Hylo Project",
                        timeline = listOf(turn),
                        isRunning = isStreamingState,
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    chatStyle = prefs.chatStyle,
                    showWorkspaceLocationInHeader = prefs.showWorkspaceLocationInHeader,
                    streamReplies = prefs.streamReplies,
                    displaySettings = prefs.resolveChatDisplay("m1::default::sess-1"),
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
                )
            }
        }

        // Header shows workspace path collapsed to ~ when showWorkspaceLocationInHeader = true
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE).assertIsDisplayed()
        composeTestRule.onNodeWithText("~/projects/Hylo").assertIsDisplayed()

        // Buffering when streamReplies = false hides streaming prose behind Writing reply... pill
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BUFFERING_REPLY_PILL).assertIsDisplayed()
        composeTestRule.onNodeWithText("Finished answer from Hermes.").assertDoesNotExist()

        // Settling turn reveals Bubbles card, folded finished turn row, and memory update badge
        isStreamingState = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BUFFERING_REPLY_PILL).assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_BUBBLE_PREFIX}p1_0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Finished answer from Hermes.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEMORY_UPDATE_PREFIX}t1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Updated memory").assertIsDisplayed()

        // Folded finished turn collapses reasoning + tools until tapped
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FOLDED_TURN_PREFIX}t1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Thought · Used 1 tool").assertIsDisplayed()
        composeTestRule.onNodeWithText("Inspecting config schema").assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FOLDED_TURN_PREFIX}t1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Used 1 tool").assertIsDisplayed()

        // Toggling workspace location off switches header to project name; disabling memory hides note
        showWorkspaceLocState = false
        showMemoryNoteState = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hylo Project").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEMORY_UPDATE_PREFIX}t1").assertDoesNotExist()
    }

    @Test
    fun chatThread_perChatDisplaySheetTogglesAndResetsOverrides() {
        val boardRepo = stubBoardRepository()
        val livingRegistry = GenUiLivingBoardRegistry()
        val basePrefs = UserPreferences(
            defaultShowToolCalls = true,
            defaultShowMemoryUpdates = false,
        )

        composeTestRule.setContent {
            var overrides by remember { mutableStateOf(ChatDisplayOverrides()) }
            val sessionKey = "m1::default::sess-display"
            val effective = basePrefs.copy(
                chatDisplayOverrides = if (overrides.hasAnyOverride) mapOf(sessionKey to overrides) else emptyMap(),
            ).resolveChatDisplay(sessionKey)

            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-display",
                        sessionTitle = "Per-chat display",
                        timeline = listOf(
                            TimelineItem.AssistantTurn(
                                itemKey = "t1",
                                turnId = "t1",
                                isTurnStreaming = false,
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = "Hello",
                                        isSealed = true,
                                    ),
                                ),
                                memoryUpdateNote = "Updated memory",
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    displaySettings = effective,
                    currentDisplayOverrides = overrides,
                    onUpdateDisplayOverrides = { overrides = it },
                    onResetDisplayOverrides = { overrides = ChatDisplayOverrides() },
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
                )
            }
        }

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEMORY_UPDATE_PREFIX}t1").assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_DISPLAY_SETTINGS).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_DISPLAY_SETTINGS_SHEET).assertIsDisplayed()

        // Enable memory updates only for this chat
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_DISPLAY_TOGGLE_MEMORY).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEMORY_UPDATE_PREFIX}t1").assertIsDisplayed()

        // Reset to defaults clears custom override
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_DISPLAY_RESET_DEFAULTS).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEMORY_UPDATE_PREFIX}t1").assertDoesNotExist()
    }

    @Test
    fun groupRoom_activityEmojiRespectsSettingAndMapsActiveTool() {
        assertEquals(
            "\uD83D\uDCBB",
            resolveRoomActivityEmoji(
                RoomDriverStatus(
                    working = true,
                    memberActivity = listOf(RoomMemberActivity(memberId = "m1", status = "running", tool = "terminal")),
                ),
            ),
        )
        assertEquals(
            "\uD83D\uDD0D",
            resolveRoomActivityEmoji(
                RoomDriverStatus(
                    working = true,
                    memberActivity = listOf(RoomMemberActivity(memberId = "m1", status = "running", tool = "web_search")),
                ),
            ),
        )
        assertEquals(
            "\u270B",
            resolveRoomActivityEmoji(RoomDriverStatus(blocked = true)),
        )
        assertNull(resolveRoomActivityEmoji(RoomDriverStatus(working = false, running = false)))

        val room = RoomDescriptor(
            roomId = "room_emoji",
            name = "Design Sync",
            members = listOf(RoomMember(memberId = "m1", profile = "default", handle = "default")),
        )
        val viewModel = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )
        var showEmoji by mutableStateOf(true)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                GroupRoomsStage(
                    uiState = AgentsStudioUiState(
                        selectedTab = AgentsStudioTab.ROOMS,
                        rooms = listOf(room),
                        activeRoom = room,
                        activeRoomDriverStatus = RoomDriverStatus(
                            running = true,
                            working = true,
                            memberActivity = listOf(
                                RoomMemberActivity(memberId = "m1", status = "running", tool = "terminal"),
                            ),
                        ),
                    ),
                    viewModel = viewModel,
                    showRoomActivityEmoji = showEmoji,
                )
            }
        }

        composeTestRule.onNodeWithTag(AgentsStudioTestTags.ROOM_ACTIVITY_EMOJI).assertIsDisplayed()
        composeTestRule.onNodeWithText("\uD83D\uDCBB").assertIsDisplayed()

        showEmoji = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AgentsStudioTestTags.ROOM_ACTIVITY_EMOJI).assertDoesNotExist()
    }

    private fun stubBoardRepository(): GenUiBoardRepository =
        GenUiBoardRepository(restClient = restClient, scope = engineScope)

    private fun createDispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
                path == "/api/auth/ws-ticket" -> jsonResponse("""{"ticket":"ws-ticket-chat-prefs"}""")
                path.startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(createWsListener())
                path.startsWith("/api/config/schema") -> jsonResponse(
                    """{"fields":{"lsp.enabled":{"type":"bool","description":"Enable LSP","category":"lsp"}},"category_order":["lsp"]}""",
                )
                path.startsWith("/api/config/issues") -> jsonResponse("""{"issues":[]}""")
                path.startsWith("/api/config") -> jsonResponse("""{"lsp":{"enabled":true}}""")
                else -> jsonResponse("""{"ok":true}""")
            }
        }
    }

    private fun createWsListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedSockets.add(webSocket)
            webSocket.send(
                """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"change_events":true,"replay_epoch":"ep-chat-prefs","session_authority":true}}}""",
            )
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HyloJson.parseToJsonElement(text).jsonObject
            val id = frame["id"]?.jsonPrimitive?.content ?: return
            val method = frame["method"]?.jsonPrimitive?.content ?: return
            val resultJson = when (method) {
                GatewayMethods.CLIENT_HELLO -> """{"protocol_version":"hermes-gateway-v1","server_version":"1.0.5","capabilities":{"session_authority":true}}"""
                GatewayMethods.CLIENT_CAPABILITIES -> """{"applied":["session_authority"]}"""
                GatewayMethods.RUNTIME_DESCRIBE -> """{"active_profile":"default"}"""
                GatewayMethods.PROFILES_LIST -> """{"profiles":[{"name":"default","is_default":true,"active":true}]}"""
                else -> """{"ok":true}"""
            }
            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":$resultJson}""")
        }
    }

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .addHeader("Content-Type", "application/json")
        .setBody(body)

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }
}
