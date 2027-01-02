package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.CanonicalPendingAdmission
import app.pixelmark.hylo.core.protocol.ModelCapabilities
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
class ChatThreadRedesignTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var boardScope: CoroutineScope

    @Before
    fun setUp() {
        boardScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        okHttpClient = OkHttpClient()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
    }

    @After
    fun tearDown() {
        boardScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun newChat_showsExpressiveEmptyStageCapabilitiesAndInteractiveStarters() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        val draftHistory = mutableListOf<String>()
        var agentSwitcherClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true, amoledBlack = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-empty-1",
                        agentDisplayName = "Default",
                        agentShapeId = AgentShapeId.COOKIE_9,
                        modelLabel = "gemini/gemini-4-hydrogen",
                        activeProviderSlug = "gemini",
                        reasoningEffort = "medium",
                        sessionCwd = "/home/jason",
                        modelProviders = listOf(
                            ModelOptionProvider(
                                slug = "gemini",
                                name = "Gemini",
                                models = listOf("gemini/gemini-4-hydrogen"),
                                capabilities = mapOf(
                                    "gemini/gemini-4-hydrogen" to ModelCapabilities(
                                        reasoning = true,
                                        fast = true,
                                        contextWindow = 1_000_000L,
                                    ),
                                ),
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    onNavigateBack = {},
                    onDraftChanged = { draftHistory += it },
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
                    onOpenAgentSwitcher = { agentSwitcherClicks++ },
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_EMPTY_STAGE).assertIsDisplayed()
        composeTestRule.onNodeWithText("Default").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ready in ~").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ask Default").assertDoesNotExist()
        composeTestRule.onNodeWithText("ctx 1.0M").assertDoesNotExist()
        composeTestRule.onNodeWithText("reasoning").assertDoesNotExist()
        composeTestRule.onNodeWithText("fast").assertDoesNotExist()

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_PROVIDER_BADGE)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Gemini model provider")
        composeTestRule.onNodeWithText("~").assertIsDisplayed()
        composeTestRule.onNodeWithText("gemini-4-hydrogen").assertDoesNotExist()
        composeTestRule.onNodeWithText(" (Med)").assertDoesNotExist()

        listOf("briefing", "workspace", "plan", "commands").forEach { id ->
            composeTestRule
                .onNodeWithTag("${ChatTestTags.CHAT_STARTER_CARD_PREFIX}$id")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }

        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_STARTER_CARD_PREFIX}commands")
            .performClick()
        assertEquals("/", draftHistory.last())

        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_STARTER_CARD_PREFIX}workspace")
            .performClick()
        assertTrue(draftHistory.last().isNotBlank() && draftHistory.last() != "/")

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("Model for this chat").assertIsDisplayed()
        composeTestRule.onNodeWithText("Context").assertIsDisplayed()
        composeTestRule.onNodeWithText("Switch agent").assertIsDisplayed().performClick()
        assertEquals(1, agentSwitcherClicks)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun composer_slashTriggerTogglesSlashDraftAndEnforces48dpTargets() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var currentDraft = ""

        composeTestRule.setContent {
            var draftState by remember { mutableStateOf("") }
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-slash-1",
                        agentDisplayName = "Default",
                        draftText = draftState,
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    onNavigateBack = {},
                    onDraftChanged = {
                        draftState = it
                        currentDraft = it
                    },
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

        val idleComposerBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_COMPOSER_BAR)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val idleHeight = idleComposerBounds.bottom - idleComposerBounds.top
        assertTrue("Expected compact 1-row composer height <= 68dp, was $idleHeight", idleHeight <= 68.dp)

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_ATTACH_PHOTO_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_SLASH_TRIGGER_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals("/", currentDraft)

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_SLASH_TRIGGER_BUTTON)
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals("", currentDraft)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h1000dp")
    fun activeConversation_hidesEmptyStageShowsAgentHeaderSteerBadgeAndTabletLayout() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "iris",
                        activeSessionId = "sess-active-tablet",
                        sessionTitle = "Performance Profiling",
                        agentDisplayName = "Iris",
                        agentShapeId = AgentShapeId.SUNNY,
                        modelLabel = "anthropic/claude-sonnet-4-5",
                        usageSummary = ContextUsageSummary(contextPercent = 42),
                        timeline = listOf(
                            TimelineItem.UserMessage(
                                itemKey = "u1",
                                text = "Focus on performance",
                                isSteer = true,
                            ),
                            TimelineItem.AssistantTurn(
                                itemKey = "t1",
                                turnId = "t1",
                                isTurnStreaming = false,
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = "Profiling trace looks clean.",
                                        isSealed = true,
                                    ),
                                ),
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = true,
                    showBackButton = false,
                    chatStyle = ChatStyle.BUBBLES,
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

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_EMPTY_STAGE).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_BACK_BUTTON).assertDoesNotExist()
        composeTestRule.onNodeWithText("Steered").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_HEADER_PREFIX}t1").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Iris").assertCountEquals(2)
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_PROVIDER_BADGE)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Anthropic model provider")
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_BUBBLE_PREFIX}p1_0").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_USAGE_CHIP)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Context window usage 42%")
        composeTestRule.onNodeWithText("42%").assertDoesNotExist()

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("42%").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun streamingTurnAndComposer_omitRedundantThinkingAndGeneratingLabels() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-streaming-clean",
                        sessionTitle = "Streaming Cleanliness",
                        agentDisplayName = "Default",
                        isRunning = true,
                        draftText = "",
                        timeline = listOf(
                            TimelineItem.UserMessage(
                                itemKey = "u1",
                                text = "Explain how this works",
                            ),
                            TimelineItem.AssistantTurn(
                                itemKey = "t1",
                                turnId = "t1",
                                reasoning = "Analyzing modules",
                                isReasoningStreaming = true,
                                isTurnStreaming = true,
                                parts = listOf(
                                    AssistantTurnPart.ToolGroup(
                                        partId = "tg1",
                                        tools = listOf(
                                            ToolCallItem(
                                                id = "tc1",
                                                name = "read_file",
                                                status = ToolExecutionStatus.RUNNING,
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_HEADER_PREFIX}t1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Thinking...").assertIsDisplayed()
        composeTestRule.onNodeWithText("Running read_file").assertIsDisplayed()
        composeTestRule.onNodeWithText("0/1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}tg1").assertIsDisplayed()
        composeTestRule.onNodeWithText("Thinking").assertDoesNotExist()
        composeTestRule.onNodeWithText("Responding").assertDoesNotExist()
        composeTestRule.onNodeWithText("Generating...").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun queuedAdmissionsStrip_hidesSteerNowWhenIdleOrMissingControlAndShowsWhenRunningWithSteer() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var isRunningState by mutableStateOf(false)
        var pendingState by mutableStateOf(
            listOf(
                CanonicalPendingAdmission(
                    admissionId = "adm-q1",
                    status = "queued",
                    text = "Follow up question",
                    controls = listOf("steer", "replace"),
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-queued-strip",
                        sessionTitle = "Queued Strip Test",
                        agentDisplayName = "Default",
                        isRunning = isRunningState,
                        queueHeld = true,
                        pendingAdmissions = pendingState,
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_STRIP).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_RESUME).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_STEER_NOW).assertDoesNotExist()

        composeTestRule.runOnIdle {
            isRunningState = true
        }
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_QUEUED_STEER_NOW)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.runOnIdle {
            pendingState = listOf(
                CanonicalPendingAdmission(
                    admissionId = "adm-q2",
                    status = "queued",
                    text = "Replace only prompt",
                    controls = listOf("replace"),
                ),
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_STEER_NOW).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_EDIT).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun composer_runningWithDraftSeparatesStopAndSteerByAtLeast12dpAndLongPressOpensQueueMenu() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-steer-gap",
                        agentDisplayName = "Default",
                        isRunning = true,
                        draftText = "Pivot to tests",
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        val stopBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_DEDICATED_STOP_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .getUnclippedBoundsInRoot()

        val sendBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .getUnclippedBoundsInRoot()

        val gap = sendBounds.left - stopBounds.right
        assertTrue("Expected >= 12dp gap between Stop (${stopBounds.right}) and Steer (${sendBounds.left}), was $gap", gap >= 12.dp)

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON)
            .performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_QUEUE).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun composer_idleHidesQueueAndSteerOptionsAndQueuedStripWithoutHeldQueue() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-idle-no-queue",
                        agentDisplayName = "Default",
                        isRunning = false,
                        queueHeld = false,
                        pendingAdmissions = listOf(
                            CanonicalPendingAdmission(
                                admissionId = "adm-stale",
                                status = "queued",
                                text = "Stale queued prompt",
                                controls = listOf("steer", "replace"),
                            ),
                        ),
                        draftText = "Hello",
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_QUEUED_STRIP).assertDoesNotExist()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON)
            .performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_QUEUE).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_STEER).assertDoesNotExist()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_STOP).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun structuredUserPrompt_rendersSectionsKeyValuesAndRoutes() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-structured",
                        sessionTitle = "Costa Rica Trip",
                        agentDisplayName = "Default",
                        timeline = listOf(
                            TimelineItem.UserMessage(
                                itemKey = "u-structured",
                                text = "— Interests —\nPace: Balanced\nFlights: Confirm seats\nIAD -> IAH  06:30-08:36",
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        composeTestRule.onNodeWithText("INTERESTS").assertIsDisplayed()
        composeTestRule.onNodeWithText("PACE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Balanced").assertIsDisplayed()
        composeTestRule.onNodeWithText("FLIGHTS").assertIsDisplayed()
        composeTestRule.onNodeWithText("Confirm seats").assertIsDisplayed()
        composeTestRule.onNodeWithText("IAD -> IAH").assertIsDisplayed()
        composeTestRule.onNodeWithText("06:30-08:36").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h640dp")
    fun compact320dpHeader_keepsLocationSubtitleVisibleWhileRunning() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-320",
                        sessionTitle = "Chat Settings QA",
                        sessionCwd = "/var/home/jason/projects/Hylo",
                        sessionProjectName = "Hylo Project",
                        isRunning = true,
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    showWorkspaceLocationInHeader = true,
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

        val pickerBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .getUnclippedBoundsInRoot()
        val locBounds = composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(pickerBounds.bottom > pickerBounds.top)
        assertTrue(locBounds.right - locBounds.left > 0.dp)
        composeTestRule.onNodeWithText("~/projects/Hylo").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun composer_highContextShowsSubtleWarningChipOnlyAt85PercentOrHigher() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var contextPct by mutableStateOf(42)

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-ctx-warn",
                        agentDisplayName = "Default",
                        usageSummary = ContextUsageSummary(contextPercent = contextPct),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_USAGE_CHIP)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Context window usage 42%")
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_CONTEXT_WARNING_CHIP).assertDoesNotExist()

        composeTestRule.runOnIdle {
            contextPct = 88
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_CONTEXT_WARNING_CHIP)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("88% context · Compact").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun markdownCodeWrapToggleTableCopyAndCompactionCount_workCleanly() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        val richMarkdown = """
            Intro paragraph before blocks.

            ```bash
            hermes gateway status --verbose --include-logs
            ```

            | Col1 | Col2 |
            | --- | --- |
            | A | B |
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-md-craft",
                        agentDisplayName = "Default",
                        usageSummary = ContextUsageSummary(contextPercent = 34),
                        timeline = listOf(
                            TimelineItem.CompactionDivider(itemKey = "cmp-1"),
                            TimelineItem.CompactionDivider(itemKey = "cmp-2"),
                            TimelineItem.AssistantTurn(
                                itemKey = "t1",
                                turnId = "t1",
                                isTurnStreaming = false,
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = richMarkdown,
                                        isSealed = true,
                                    ),
                                ),
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                )
            }
        }

        val wrapNode = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_CODE_WRAP_PREFIX}p1_md_0_1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("Wrap long code lines")
        wrapNode.performClick()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_CODE_WRAP_PREFIX}p1_md_0_1")
            .assertContentDescriptionEquals("Disable line wrap")

        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TABLE_COPY_PREFIX}p1_md_0_2")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithText("Copied").assertIsDisplayed()

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("×2").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun topBar_deduplicatesModelPickerPromotesFindAndGroupsOverflowMenu() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var agentSwitcherClicks = 0
        var findOpen by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "researcher",
                        activeSessionId = "sess-topbar-1",
                        agentDisplayName = "Researcher",
                        sessionTitle = "Sprint architecture review",
                        modelLabel = "gemini-4-hydrogen",
                        activeProviderSlug = "gemini",
                        timeline = listOf(
                            TimelineItem.UserMessage(
                                itemKey = "u1",
                                text = "Review the session sync layer",
                                rowId = 1L,
                            ),
                            TimelineItem.AssistantTurn(
                                itemKey = "a1",
                                turnId = "t1",
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = "Sync pipeline looks solid.",
                                        isSealed = true,
                                    ),
                                ),
                            ),
                        ),
                        starredMessageIds = setOf("u1", "a1"),
                        sessionStarredMessages = listOf(
                            StarredMessageRecord(
                                machineId = "m1",
                                profileName = "researcher",
                                sessionId = "sess-topbar-1",
                                sessionTitle = "Sprint architecture review",
                                messageId = "u1",
                                role = "user",
                                excerpt = "Review the session sync layer",
                                fullMarkdown = "Review the session sync layer",
                            ),
                            StarredMessageRecord(
                                machineId = "m1",
                                profileName = "researcher",
                                sessionId = "sess-topbar-1",
                                sessionTitle = "Sprint architecture review",
                                messageId = "a1",
                                role = "assistant",
                                excerpt = "Sync pipeline looks solid.",
                                fullMarkdown = "Sync pipeline looks solid.",
                            ),
                        ),
                        isFindBarOpen = findOpen,
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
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
                    onOpenAgentSwitcher = { agentSwitcherClicks++ },
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                    onOpenFindBar = { findOpen = true },
                    onCloseFindBar = { findOpen = false },
                )
            }
        }

        // Single-tap Find in chat button in top bar meets >= 48dp target and opens inline find bar
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_BAR).assertDoesNotExist()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_TOPBAR_FIND_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("Find in chat")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_BAR).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_FIND_CLOSE_BUTTON).performClick()
        composeTestRule.waitForIdle()

        // Long-pressing the header identity area still triggers Switch agent
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON)
            .performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        assertEquals(1, agentSwitcherClicks)

        // Overflow menu groups actions into View, Agent & context, Session, and Danger without duplicates
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_VIEW).assertIsDisplayed()
        composeTestRule.onNodeWithText("VIEW").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_AGENT_CONTEXT).assertIsDisplayed()
        composeTestRule.onNodeWithText("AGENT & CONTEXT").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_SESSION).assertIsDisplayed()
        composeTestRule.onNodeWithText("SESSION").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_DANGER).assertIsDisplayed()
        composeTestRule.onNodeWithText("DANGER").assertIsDisplayed()

        // Removed duplicate/promoted items are absent from the overflow menu
        composeTestRule.onNodeWithText("Model & thinking").assertDoesNotExist()
        composeTestRule.onNodeWithText("Find in chat").assertDoesNotExist()

        // Key items in each section are displayed
        composeTestRule.onNodeWithText("Reading mode").assertIsDisplayed()
        composeTestRule.onNodeWithText("Chat display").assertIsDisplayed()
        composeTestRule.onNodeWithText("Starred in chat").assertIsDisplayed()
        composeTestRule.onNodeWithText("2").assertIsDisplayed()
        composeTestRule.onNodeWithText("Switch agent").assertIsDisplayed()
        composeTestRule.onNodeWithText("Context breakdown").assertIsDisplayed()
        composeTestRule.onNodeWithText("Checkpoints").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rename session").assertIsDisplayed()
        composeTestRule.onNodeWithText("Branch chat").assertIsDisplayed()
        composeTestRule.onNodeWithText("Export Markdown").assertIsDisplayed()
        composeTestRule.onNodeWithText("Undo last turn").assertIsDisplayed()
        composeTestRule.onNodeWithText("Archive").assertIsDisplayed()
        composeTestRule.onNodeWithText("Delete").assertIsDisplayed()

        // Verify section ordering top-to-bottom: View < Agent & context < Session < Danger
        val viewTop = composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_VIEW).getUnclippedBoundsInRoot().top
        val agentTop = composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_AGENT_CONTEXT).getUnclippedBoundsInRoot().top
        val sessionTop = composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_SESSION).getUnclippedBoundsInRoot().top
        val dangerTop = composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_SECTION_DANGER).getUnclippedBoundsInRoot().top
        assertTrue("View must precede Agent & context", viewTop < agentTop)
        assertTrue("Agent & context must precede Session", agentTop < sessionTop)
        assertTrue("Session must precede Danger", sessionTop < dangerTop)

        // Switch agent item inside Agent & context invokes onOpenAgentSwitcher
        composeTestRule.onNodeWithText("Switch agent").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, agentSwitcherClicks)
    }
}
