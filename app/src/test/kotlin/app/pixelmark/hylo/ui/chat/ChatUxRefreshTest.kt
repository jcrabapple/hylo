package app.pixelmark.hylo.ui.chat

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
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
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.ModelCapabilities
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class ChatUxRefreshTest {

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
    fun formatRunningToolsPreview_handlesSingleMultipleAndSameToolCalls() {
        assertNull(formatRunningToolsPreview(emptyList()))
        assertNull(
            formatRunningToolsPreview(
                listOf(ToolCallItem(id = "t0", name = "read_file", status = ToolExecutionStatus.GENERATING)),
            ),
        )
        assertEquals(
            "df -h /mnt/nas",
            formatRunningToolsPreview(
                listOf(
                    ToolCallItem(
                        id = "t1",
                        name = "terminal",
                        argSummary = "  df -h   /mnt/nas\nsecond line",
                        status = ToolExecutionStatus.RUNNING,
                    ),
                ),
            ),
        )
        assertEquals(
            "Scanning 42 files...",
            formatRunningToolsPreview(
                listOf(
                    ToolCallItem(
                        id = "t2",
                        name = "search_files",
                        outputPreview = "\nScanning 42 files...\nextra",
                        status = ToolExecutionStatus.RUNNING,
                    ),
                ),
            ),
        )
        assertEquals(
            "read_file, search_files",
            formatRunningToolsPreview(
                listOf(
                    ToolCallItem(id = "t3", name = "read_file", argSummary = "Foo.kt", status = ToolExecutionStatus.RUNNING),
                    ToolCallItem(id = "t4", name = "search_files", argSummary = "bar", status = ToolExecutionStatus.RUNNING),
                ),
            ),
        )
        assertEquals(
            "read_file · Foo.kt, Bar.kt",
            formatRunningToolsPreview(
                listOf(
                    ToolCallItem(id = "t5", name = "read_file", argSummary = "Foo.kt", status = ToolExecutionStatus.RUNNING),
                    ToolCallItem(id = "t6", name = "read_file", argSummary = "Bar.kt", status = ToolExecutionStatus.RUNNING),
                ),
            ),
        )
    }

    @Test
    fun liveToolCalls_collapsedByDefaultWithRunningPreviewStableHeightAndExpandableDetails() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var toolsState by mutableStateOf(
            listOf(
                ToolCallItem(
                    id = "call-1",
                    name = "terminal",
                    argSummary = "df -h /mnt/nas",
                    status = ToolExecutionStatus.RUNNING,
                    startedAtMs = 1_000L,
                    inputText = "command: df -h /mnt/nas",
                    outputPreview = "Filesystem Size Used Avail Use%",
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-live-tools-collapsed",
                        isRunning = true,
                        timeline = listOf(
                            TimelineItem.AssistantTurn(
                                itemKey = "t-live",
                                turnId = "t-live",
                                isTurnStreaming = true,
                                parts = listOf(
                                    AssistantTurnPart.ToolGroup(
                                        partId = "tg-live",
                                        tools = toolsState,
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

        // 1. Collapsed by default while running: timeline rows are NOT shown, short preview IS shown
        composeTestRule.onNodeWithText("Running terminal").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TOOL_RUNNING_PREVIEW_PREFIX}tg-live", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("df -h /mnt/nas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-1").assertDoesNotExist()
        val singleRunningBounds = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}t-live")
            .getUnclippedBoundsInRoot()
        val singleRunningHeight = singleRunningBounds.bottom - singleRunningBounds.top

        // 2. Multiple concurrent running tools stay collapsed with updated preview and zero height jump
        toolsState = listOf(
            toolsState.first().copy(status = ToolExecutionStatus.COMPLETED, durationSeconds = 0.6),
            ToolCallItem(
                id = "call-2",
                name = "read_file",
                argSummary = "ChatThreadScreen.kt",
                status = ToolExecutionStatus.RUNNING,
                startedAtMs = 1_600L,
            ),
            ToolCallItem(
                id = "call-3",
                name = "search_files",
                argSummary = "UnifiedTurnProcessRail",
                status = ToolExecutionStatus.RUNNING,
                startedAtMs = 1_700L,
            ),
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Running 2 tools").assertIsDisplayed()
        composeTestRule.onNodeWithText("read_file, search_files").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-1").assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-2").assertDoesNotExist()
        val multiRunningBounds = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}t-live")
            .getUnclippedBoundsInRoot()
        val multiRunningHeight = multiRunningBounds.bottom - multiRunningBounds.top
        assertTrue(
            "Expected stable collapsed height between 1 tool ($singleRunningHeight) and 2 running tools ($multiRunningHeight)",
            abs((multiRunningHeight - singleRunningHeight).value) <= 1f,
        )

        // 3. Tapping collapsed bar expands all tool calls and tapping a row opens Tool Details sheet
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_GROUP_PREFIX}tg-live").performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TOOL_RUNNING_PREVIEW_PREFIX}tg-live", useUnmergedTree = true)
            .assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-3").assertIsDisplayed()

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TOOL_DETAILS_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("command: df -h /mnt/nas").assertIsDisplayed()

        // Close sheet and collapse tool bar again
        composeTestRule.onNodeWithContentDescription("Close tool details").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_GROUP_PREFIX}tg-live").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-1").assertDoesNotExist()

        // 4. Completing all tools settles into "Used 3 tools" at the exact same collapsed height (no jump)
        toolsState = toolsState.map {
            it.copy(status = ToolExecutionStatus.COMPLETED, durationSeconds = 0.5)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Used 3 tools").assertIsDisplayed()
        val settledBounds = composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}t-live")
            .getUnclippedBoundsInRoot()
        val settledHeight = settledBounds.bottom - settledBounds.top
        assertTrue(
            "Expected stable collapsed height between running ($singleRunningHeight) and settled ($settledHeight)",
            abs((settledHeight - singleRunningHeight).value) <= 1f,
        )
    }

    @Test
    fun streamingProse_finishingStreamDoesNotShiftTextHorizontally() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var isStreaming by mutableStateOf(true)

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-stream-rail-stable",
                        isRunning = isStreaming,
                        timeline = listOf(
                            TimelineItem.AssistantTurn(
                                itemKey = "t-prose",
                                turnId = "t-prose",
                                isTurnStreaming = isStreaming,
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p-prose",
                                        segmentIndex = 0,
                                        rawText = "Streaming paragraph that should stay aligned when finished.",
                                        isSealed = !isStreaming,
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

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_STREAMING_RAIL_PREFIX}p-prose_0").assertIsDisplayed()
        val streamingBounds = composeTestRule
            .onNodeWithText("Streaming paragraph that should stay aligned when finished.")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        isStreaming = false
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_STREAMING_RAIL_PREFIX}p-prose_0").assertDoesNotExist()
        val settledBounds = composeTestRule
            .onNodeWithText("Streaming paragraph that should stay aligned when finished.")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected zero horizontal shift on stream finish (streaming left=${streamingBounds.left}, settled left=${settledBounds.left})",
            abs((settledBounds.left - streamingBounds.left).value) <= 0.5f,
        )
        assertTrue(
            "Expected identical prose width on stream finish (streaming width=${streamingBounds.right - streamingBounds.left}, settled width=${settledBounds.right - settledBounds.left})",
            abs(((settledBounds.right - settledBounds.left) - (streamingBounds.right - streamingBounds.left)).value) <= 0.5f,
        )
    }

    @Test
    fun contextHairlineColors_haveClearContrastBetweenTrackAndFillInDarkAndLightThemes() {
        fun contrastRatio(a: Color, b: Color): Float {
            val l1 = maxOf(a.luminance(), b.luminance())
            val l2 = minOf(a.luminance(), b.luminance())
            return (l1 + 0.05f) / (l2 + 0.05f)
        }

        val schemes = listOf(
            "dark" to darkColorScheme(),
            "light" to lightColorScheme(),
        )
        val percents = listOf(25, 75, 92)

        for ((label, scheme) in schemes) {
            for (pct in percents) {
                val (track, fill) = resolveContextHairlineColors(scheme, pct)
                assertEquals("Fill for $label@$pct% must be full opacity", 1f, fill.alpha, 0.001f)
                val compositedTrack = track.compositeOver(scheme.surfaceContainerHigh)
                val ratio = contrastRatio(fill, compositedTrack)
                assertTrue(
                    "Expected >= 3.0 contrast between fill and track for $label@$pct%, was $ratio",
                    ratio >= 3.0f,
                )
            }
        }
    }

    @Test
    fun computeToolTimelineOffsets_formatsRelativeSecondsAndMinutes() {
        val base = 1_700_000_000_000L
        val tools = listOf(
            ToolCallItem(id = "t1", name = "read_file", startedAtMs = base),
            ToolCallItem(id = "t2", name = "terminal", startedAtMs = base + 1_450L),
            ToolCallItem(id = "t3", name = "patch", startedAtMs = base + 65_000L),
        )
        assertEquals(listOf("+0.0s", "+1.5s", "+1m 5s"), computeToolTimelineOffsets(tools))
    }

    @Test
    fun groupConsecutiveImageBlocks_groupsAdjacentImagesAndKeepsSingletons() {
        val blocks = listOf(
            MdBlockNode.ImageBlock(source = "/api/media?path=solo.png", alt = "Solo"),
            MdBlockNode.ParagraphBlock(listOf(MdInlineNode.Plain("Between"))),
            MdBlockNode.ImageBlock(source = "/api/media?path=one.png", alt = "One"),
            MdBlockNode.ImageBlock(source = "/api/media?path=two.png", alt = "Two"),
        )
        val grouped = groupConsecutiveImageBlocks(blocks)
        assertEquals(3, grouped.size)
        assertTrue(grouped[0] is MdBlockNode.ImageBlock)
        assertTrue(grouped[1] is MdBlockNode.ParagraphBlock)
        val gallery = grouped[2] as MdBlockNode.ImageGalleryBlock
        assertEquals(2, gallery.images.size)
        assertEquals("One", gallery.images[0].alt)
        assertEquals("Two", gallery.images[1].alt)
    }

    @Test
    fun foldedActivity_singleTapShowsCompactTimelineAndOpensToolDetailsSheet() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        val longReasoning = buildString {
            repeat(12) { idx ->
                append("Step ${idx + 1}: Inspecting backup rotation logs and verifying disk usage across snapshots.\n")
            }
        }
        assertTrue(isLongReasoningSection(longReasoning))

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-tools",
                        timeline = listOf(
                            TimelineItem.AssistantTurn(
                                itemKey = "t1",
                                turnId = "t1",
                                reasoning = longReasoning,
                                parts = listOf(
                                    AssistantTurnPart.ToolGroup(
                                        partId = "tg1",
                                        tools = listOf(
                                            ToolCallItem(
                                                id = "call-1",
                                                name = "terminal",
                                                argSummary = "df -h /mnt/nas",
                                                status = ToolExecutionStatus.COMPLETED,
                                                durationSeconds = 0.8,
                                                startedAtMs = 1_000L,
                                                inputText = "command: df -h /mnt/nas",
                                                outputPreview = "Filesystem Size Used Avail Use%\n/dev/sdb1 2.0T 2.0T 0 100%",
                                            ),
                                        ),
                                    ),
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = "The NAS share is full.",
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

        // Collapsed by default into single pill
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_FOLDED_TURN_PREFIX}t1").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        // Single tap reveals compact tool timeline row AND long reasoning details trigger (no double-disclosure)
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_REASONING_OPEN_DETAILS_PREFIX}t1_folded").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}call-1")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Tapping tool row opens dedicated Tool Details sheet with full input & output
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TOOL_DETAILS_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("Tool details").assertIsDisplayed()
        composeTestRule.onNodeWithText("command: df -h /mnt/nas").assertIsDisplayed()
    }

    @Test
    fun twoStepModelSheet_effortFirstThenCollapsibleProvidersAndFavorites() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        var selectedEffort: String? = "initial"
        var selectedModel: String? = null

        composeTestRule.setContent {
            var starred by remember { mutableStateOf(emptyList<String>()) }
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-model-two-step",
                        modelLabel = "claude-sonnet-4-6",
                        activeProviderSlug = "anthropic",
                        reasoningEffort = "medium",
                        modelProviders = listOf(
                            ModelOptionProvider(
                                slug = "anthropic",
                                name = "Anthropic",
                                models = listOf("claude-sonnet-4-6", "claude-opus-4-6"),
                                capabilities = mapOf(
                                    "claude-sonnet-4-6" to ModelCapabilities(
                                        reasoning = true,
                                        reasoningEfforts = listOf("low", "medium", "high"),
                                    ),
                                ),
                            ),
                            ModelOptionProvider(
                                slug = "openrouter",
                                name = "OpenRouter",
                                models = listOf("google/gemini-3-pro"),
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    starredModels = starred,
                    onToggleStarModel = { key ->
                        starred = if (key in starred) starred - key else starred + key
                    },
                    onSelectReasoningEffort = { selectedEffort = it },
                    onSelectSessionModel = { model, _ -> selectedModel = model },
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

        // Open sheet -> Step 1 shows effort slider & chips inline (no nested dialog)
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_EFFORT_SLIDER).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}high").performClick()
        assertEquals("high", selectedEffort)

        // Step 2: tap current model row -> active provider expanded, secondary provider collapsed
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MODEL_STEP_OPEN_MODELS).performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}anthropic_claude-opus-4-6").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}openrouter_google/gemini-3-pro").assertDoesNotExist()

        // Star a model -> Favorites section appears
        val starKey = modelStarKey("anthropic", "claude-opus-4-6")
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MODEL_STAR_PREFIX}$starKey")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("FAVORITES").assertIsDisplayed()

        // Expand collapsed secondary provider and select model
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MODEL_PROVIDER_TOGGLE_PREFIX}openrouter")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}openrouter_google/gemini-3-pro")
            .performScrollTo()
            .performClick()
        assertEquals("google/gemini-3-pro", selectedModel)
    }

    @Test
    fun inlineMediaGallery_showsCounterThumbnailsAndBelowPreviewActions() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).asImageBitmap()
        val fakeMedia = DecodedGatewayMedia(bitmap = bmp, rawBytes = byteArrayOf(1, 2, 3), mime = "image/png")
        val fakeLoader = GatewayMediaLoader { fakeMedia }

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                CompositionLocalProvider(LocalGatewayMediaLoader provides fakeLoader) {
                    InlineMediaGalleryCard(
                        images = listOf(
                            MdBlockNode.ImageBlock(source = "/api/media?path=first.png", alt = "First chart"),
                            MdBlockNode.ImageBlock(source = "/api/media?path=second.png", alt = "Second chart"),
                        ),
                        blockKey = "g1",
                        linkPreviewsEnabled = true,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_GALLERY_PREFIX}g1").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/2 · First chart").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_SAVE_PREFIX}g1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_SHARE_PREFIX}g1").assertIsDisplayed()

        // Tapping preview opens gallery lightbox with Save & Share actions
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_IMAGE_PREFIX}g1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX).assertIsDisplayed()
        composeTestRule.onNodeWithText("1 / 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_SAVE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MEDIA_LIGHTBOX_SHARE).assertIsDisplayed()
    }

    @Test
    fun inlineMediaGallery_preservesLoadedImageWhenGalleryExpandsDuringStreaming() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).asImageBitmap()
        val fakeMedia = DecodedGatewayMedia(bitmap = bmp, rawBytes = byteArrayOf(1, 2, 3), mime = "image/png")
        val fakeLoader = GatewayMediaLoader { fakeMedia }
        val imagesState = mutableStateOf(
            listOf(MdBlockNode.ImageBlock(source = "/tmp/concept_1.png", alt = "Generated media")),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                CompositionLocalProvider(LocalGatewayMediaLoader provides fakeLoader) {
                    InlineMediaGalleryCard(
                        images = imagesState.value,
                        blockKey = "stream_g1",
                        linkPreviewsEnabled = true,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_SAVE_PREFIX}stream_g1").assertIsDisplayed()

        // Expand gallery with a second streamed image; first image must stay loaded rather than
        // resetting to the "Generated media" fallback placeholder.
        imagesState.value = listOf(
            MdBlockNode.ImageBlock(source = "/tmp/concept_1.png", alt = "Generated media"),
            MdBlockNode.ImageBlock(source = "/tmp/concept_2.png", alt = "Generated media"),
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("1/2 · Generated media").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_SAVE_PREFIX}stream_g1").assertIsDisplayed()
    }

    @Test
    fun delegateTask_rendersInlineSubagentTimelineStopAndInspectorSheet() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        val stoppedIds = mutableListOf<String>()

        val delegateArgs = JsonObject(
            mapOf(
                "tasks" to JsonArray(
                    listOf(
                        JsonObject(mapOf("goal" to JsonPrimitive("Check SMART disk health"))),
                    ),
                ),
            ),
        )
        val parsedMeta = parseDelegateTaskMeta(
            toolName = "delegate_task",
            args = delegateArgs,
            argsText = null,
        )
        assertFalse(parsedMeta?.tasks.isNullOrEmpty())

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-subagent",
                        isRunning = true,
                        activeSubagents = listOf(
                            SubagentSnapshot(
                                subagentId = "sub-42",
                                goal = "Check SMART disk health",
                                model = "anthropic/claude-haiku-4-5",
                                status = "running",
                                toolCount = 3,
                                lastTool = "smartctl -H /dev/sdb",
                            ),
                        ),
                        timeline = listOf(
                            TimelineItem.AssistantTurn(
                                itemKey = "t-sub",
                                turnId = "t-sub",
                                isTurnStreaming = true,
                                parts = listOf(
                                    AssistantTurnPart.ToolGroup(
                                        partId = "tg-sub",
                                        tools = listOf(
                                            ToolCallItem(
                                                id = "del-1",
                                                name = "delegate_task",
                                                argSummary = "Check SMART disk health",
                                                status = ToolExecutionStatus.RUNNING,
                                                delegateMeta = parsedMeta,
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
                    onStopSubagent = { stoppedIds += it },
                    onLoadSubagentTail = { id ->
                        SubagentTailResult(
                            subagentId = id,
                            available = true,
                            text = "Running smartctl on /dev/sdb: PASSED",
                        )
                    },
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

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_SUBAGENT_GROUP_PREFIX}del-1").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 subagent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_SUBAGENT_STOP_PREFIX}sub-42")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("sub-42"), stoppedIds)

        // Tap row to peek, then tap "Inspect ›" to open in-place inspector sheet
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_SUBAGENT_ROW_PREFIX}subtask_0").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Inspect ›").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_SUBAGENT_INSPECTOR_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("Running smartctl on /dev/sdb: PASSED").assertIsDisplayed()
    }

    @Test
    fun chatThreadCopyActions_writePlainTextViaLocalClipboard() {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        val clipboardManager = composeTestRule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = "default",
                        activeSessionId = "sess-copy",
                        timeline = listOf(
                            TimelineItem.UserMessage(
                                itemKey = "u1",
                                rowId = 1L,
                                text = "Check disk usage on NAS",
                            ),
                            TimelineItem.AssistantTurn(
                                itemKey = "a1",
                                turnId = "a1",
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = "The NAS share is at 100%.",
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

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}u1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}u1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "Check disk usage on NAS",
            clipboardManager.primaryClip?.getItemAt(0)?.text?.toString(),
        )

        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}a1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "The NAS share is at 100%.",
            clipboardManager.primaryClip?.getItemAt(0)?.text?.toString(),
        )
    }

    @Test
    fun toolAndLongSectionSheets_copyActionsWritePlainTextViaLocalClipboard() {
        val clipboardManager = composeTestRule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val showToolSheet = mutableStateOf(true)
        val showReasoningSheet = mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                if (showToolSheet.value) {
                    ToolDetailsSheet(
                        tools = listOf(
                            ToolCallItem(
                                id = "call-copy",
                                name = "edit_file",
                                argSummary = "README.md",
                                status = ToolExecutionStatus.COMPLETED,
                                inputText = "{\"path\":\"README.md\"}",
                                inlineDiff = "-old line\n+new line",
                                outputPreview = "Updated README.md",
                            ),
                        ),
                        initialToolId = "call-copy",
                        onDismiss = { showToolSheet.value = false },
                    )
                }
                if (showReasoningSheet.value) {
                    LongSectionDetailsSheet(
                        title = "Reasoning",
                        markdownBody = "Step 1: Verify clipboard entry.",
                        onDismiss = { showReasoningSheet.value = false },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Copy Input").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "{\"path\":\"README.md\"}",
            clipboardManager.primaryClip?.getItemAt(0)?.text?.toString(),
        )

        composeTestRule.onNodeWithContentDescription("Copy Diff").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "-old line\n+new line",
            clipboardManager.primaryClip?.getItemAt(0)?.text?.toString(),
        )

        composeTestRule.onNodeWithContentDescription("Copy Output").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "Updated README.md",
            clipboardManager.primaryClip?.getItemAt(0)?.text?.toString(),
        )

        composeTestRule.runOnIdle {
            showToolSheet.value = false
            showReasoningSheet.value = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Copy text").performClick()
        composeTestRule.waitForIdle()
        assertEquals(
            "Step 1: Verify clipboard entry.",
            clipboardManager.primaryClip?.getItemAt(0)?.text?.toString(),
        )
    }
}
