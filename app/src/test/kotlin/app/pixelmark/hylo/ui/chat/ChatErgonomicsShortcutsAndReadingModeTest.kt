package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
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
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class ChatErgonomicsShortcutsAndReadingModeTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var scope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder().build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
    }

    @After
    fun tearDown() {
        scope.cancel()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun resolveSlideCaptureTarget_coversVerticalZonesDeadzoneAndHorizontalCancel() {
        val stepPx = 100f
        val cancelX = 120f

        // Origin and deadzone / downward drag cancel cleanly
        assertNull(resolveSlideCaptureTarget(dragDeltaY = 0f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = cancelX))
        assertNull(resolveSlideCaptureTarget(dragDeltaY = -49f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = cancelX))
        assertNull(resolveSlideCaptureTarget(dragDeltaY = 30f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = cancelX))

        // Vertical zones: Files (zone 1) -> Photo library (zone 2) -> Camera (zone 3)
        assertEquals(
            CaptureShortcutAction.FILES,
            resolveSlideCaptureTarget(dragDeltaY = -50f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = cancelX),
        )
        assertEquals(
            CaptureShortcutAction.FILES,
            resolveSlideCaptureTarget(dragDeltaY = -100f, dragDeltaX = 20f, stepPx = stepPx, cancelHorizontalPx = cancelX),
        )
        assertEquals(
            CaptureShortcutAction.PHOTO_LIBRARY,
            resolveSlideCaptureTarget(dragDeltaY = -150f, dragDeltaX = -25f, stepPx = stepPx, cancelHorizontalPx = cancelX),
        )
        assertEquals(
            CaptureShortcutAction.PHOTO_LIBRARY,
            resolveSlideCaptureTarget(dragDeltaY = -200f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = cancelX),
        )
        assertEquals(
            CaptureShortcutAction.CAMERA,
            resolveSlideCaptureTarget(dragDeltaY = -250f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = cancelX),
        )
        assertEquals(
            CaptureShortcutAction.CAMERA,
            resolveSlideCaptureTarget(dragDeltaY = -360f, dragDeltaX = 40f, stepPx = stepPx, cancelHorizontalPx = cancelX),
        )

        // Horizontal slide-away cancels regardless of vertical zone
        assertNull(resolveSlideCaptureTarget(dragDeltaY = -200f, dragDeltaX = 120f, stepPx = stepPx, cancelHorizontalPx = cancelX))
        assertNull(resolveSlideCaptureTarget(dragDeltaY = -300f, dragDeltaX = -140f, stepPx = stepPx, cancelHorizontalPx = cancelX))

        // Invalid thresholds fail safely
        assertNull(resolveSlideCaptureTarget(dragDeltaY = -200f, dragDeltaX = 0f, stepPx = 0f, cancelHorizontalPx = cancelX))
        assertNull(resolveSlideCaptureTarget(dragDeltaY = -200f, dragDeltaX = 0f, stepPx = stepPx, cancelHorizontalPx = 0f))
    }

    @Test
    fun classifyComposerKeyShortcut_matchesHardwareChordsAndIgnoresPlainOrModifiedEnter() {
        assertEquals(
            ComposerKeyShortcut.SEND,
            classifyComposerKeyShortcut(
                key = Key.Enter,
                type = KeyEventType.KeyDown,
                isCtrlPressed = true,
                isMetaPressed = false,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertEquals(
            ComposerKeyShortcut.SEND,
            classifyComposerKeyShortcut(
                key = Key.NumPadEnter,
                type = KeyEventType.KeyDown,
                isCtrlPressed = true,
                isMetaPressed = false,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertEquals(
            ComposerKeyShortcut.SEND,
            classifyComposerKeyShortcut(
                key = Key.Enter,
                type = KeyEventType.KeyDown,
                isCtrlPressed = false,
                isMetaPressed = true,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertNull(
            classifyComposerKeyShortcut(
                key = Key.Enter,
                type = KeyEventType.KeyDown,
                isCtrlPressed = false,
                isMetaPressed = false,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertNull(
            classifyComposerKeyShortcut(
                key = Key.Enter,
                type = KeyEventType.KeyDown,
                isCtrlPressed = false,
                isMetaPressed = false,
                isShiftPressed = true,
                isAltPressed = false,
            ),
        )
        assertNull(
            classifyComposerKeyShortcut(
                key = Key.Enter,
                type = KeyEventType.KeyDown,
                isCtrlPressed = true,
                isMetaPressed = false,
                isShiftPressed = true,
                isAltPressed = false,
            ),
        )
        assertEquals(
            ComposerKeyShortcut.TOGGLE_SIDEBAR,
            classifyComposerKeyShortcut(
                key = Key.B,
                type = KeyEventType.KeyDown,
                isCtrlPressed = true,
                isMetaPressed = false,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertEquals(
            ComposerKeyShortcut.TOGGLE_SIDEBAR,
            classifyComposerKeyShortcut(
                key = Key.B,
                type = KeyEventType.KeyDown,
                isCtrlPressed = false,
                isMetaPressed = true,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertEquals(
            ComposerKeyShortcut.TOGGLE_READING_MODE,
            classifyComposerKeyShortcut(
                key = Key.Period,
                type = KeyEventType.KeyDown,
                isCtrlPressed = true,
                isMetaPressed = false,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
        assertNull(
            classifyComposerKeyShortcut(
                key = Key.Enter,
                type = KeyEventType.KeyUp,
                isCtrlPressed = true,
                isMetaPressed = false,
                isShiftPressed = false,
                isAltPressed = false,
            ),
        )
    }

    @Test
    fun holdSlideCaptureOverlay_rendersAllThreeTargetsWithAccessibleMinHeight() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                HoldSlideCaptureOverlay(
                    hoveredAction = CaptureShortcutAction.PHOTO_LIBRARY,
                )
            }
        }

        composeTestRule
            .onNodeWithTag(ChatErgonomicsTestTags.CAPTURE_SLIDE_OVERLAY)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(ChatErgonomicsTestTags.CAPTURE_SLIDE_CAMERA)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag(ChatErgonomicsTestTags.CAPTURE_SLIDE_PHOTOS)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag(ChatErgonomicsTestTags.CAPTURE_SLIDE_FILES)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Camera").assertIsDisplayed()
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed()
        composeTestRule.onNodeWithText("Files").assertIsDisplayed()
    }

    @Test
    fun readingModeExitPill_meetsMinimumTouchTargetAndTriggersCallback() {
        var exited = false
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ReadingModeExitPill(onExit = { exited = true })
            }
        }

        composeTestRule
            .onNodeWithTag(ChatErgonomicsTestTags.CHAT_READING_MODE_EXIT_PILL)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertTrue(exited)
    }

    @Test
    fun chatThreadScreen_readingModePreservesDraftAndRendersSequenceBadges() {
        val attachments = listOf(
            DraftImageAttachment(
                localId = "att_1",
                displayName = "first.jpg",
                mime = "image/jpeg",
            ),
            DraftImageAttachment(
                localId = "att_2",
                displayName = "second.jpg",
                mime = "image/jpeg",
            ),
        )
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-ergo",
                        profileName = "default",
                        activeSessionId = "sess-ergo",
                        draftText = "Keep my draft intact",
                        draftAttachments = attachments,
                        timeline = listOf(
                            TimelineItem.UserMessage(itemKey = "u_1", text = "Hello reading mode"),
                            TimelineItem.AssistantTurn(
                                itemKey = "a_1",
                                turnId = "t_1",
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p_1",
                                        segmentIndex = 0,
                                        rawText = "Full-screen reading response.",
                                        isSealed = true,
                                    ),
                                ),
                            ),
                        ),
                    ),
                    genUiRepository = GenUiBoardRepository(restClient = restClient, scope = scope),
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
                )
            }
        }

        // Sequence badges + accessible descriptions appear when >= 2 attachments are pending
        composeTestRule
            .onNodeWithTag("${ChatErgonomicsTestTags.ATTACHMENT_SEQUENCE_BADGE_PREFIX}att_1", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${ChatErgonomicsTestTags.ATTACHMENT_SEQUENCE_BADGE_PREFIX}att_2", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Attachment 1 of 2: first.jpg")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Attachment 2 of 2: second.jpg")
            .assertIsDisplayed()

        // Enter Reading Mode via overflow menu
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.onNodeWithTag(ChatErgonomicsTestTags.CHAT_MENU_READING_MODE).performClick()

        // Bottom composer hides, Exit reading pill meets >= 48dp touch target
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_COMPOSER_BAR).assertDoesNotExist()
        composeTestRule
            .onNodeWithTag(ChatErgonomicsTestTags.CHAT_READING_MODE_EXIT_PILL)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        // Exiting reading mode restores composer with draft untouched
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_COMPOSER_INPUT)
            .assertIsDisplayed()
            .assertTextContains("Keep my draft intact")
    }
}
