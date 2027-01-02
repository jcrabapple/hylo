package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class FailedTurnRecoveryUiTest {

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
    fun failedAssistantTurnWithEmptyProse_showsSanitizedCardCollapsibleDetailsRetryAndSwitchModel() {
        val turnKey = "a_failed_empty_1"
        val retryClicks = AtomicInteger(0)
        val switchModelClicks = AtomicInteger(0)
        val turn = TimelineItem.AssistantTurn(
            itemKey = turnKey,
            turnId = "turn_failed_1",
            isTurnStreaming = false,
            parts = emptyList(),
            turnError = "Couldn't complete this reply. The model hit a temporary rate limit.",
            turnErrorDetails = "HTTP 429: Authorization: [redacted]",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                AssistantTurnBlock(
                    turn = turn,
                    sessionId = "sess-failed",
                    genUiTarget = null,
                    genUiRepository = GenUiBoardRepository(restClient = restClient, scope = scope),
                    genUiLivingRegistry = GenUiLivingBoardRegistry(),
                    isLatestAssistantTurn = true,
                    canRegenerate = true,
                    onRegenerate = { retryClicks.incrementAndGet() },
                    onSwitchModel = { switchModelClicks.incrementAndGet() },
                    onSendGenUiPrompt = {},
                    onPrefillComposer = {},
                    onJumpToOwner = {},
                )
            }
        }

        // Error card has polite live region and displays plain-language summary.
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TURN_ERROR_CARD_PREFIX}$turnKey")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeTestRule
            .onNodeWithText("Couldn't complete this reply. The model hit a temporary rate limit.")
            .assertIsDisplayed()

        // Copy and read-aloud actions stay hidden when no prose exists.
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}$turnKey").assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_READ_ALOUD_PREFIX}$turnKey").assertDoesNotExist()

        // Technical details are collapsed by default and expand on tap.
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TURN_ERROR_DETAILS_CONTENT_PREFIX}$turnKey")
            .assertDoesNotExist()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TURN_ERROR_DETAILS_TOGGLE_PREFIX}$turnKey")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TURN_ERROR_DETAILS_CONTENT_PREFIX}$turnKey")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("HTTP 429: Authorization: [redacted]")
            .assertIsDisplayed()

        // Inline Retry and Switch model buttons meet 48dp minimum touch targets and fire callbacks.
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_REGENERATE_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TURN_ERROR_SWITCH_MODEL_PREFIX}$turnKey")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, retryClicks.get())
        assertEquals(1, switchModelClicks.get())
    }

    @Test
    fun attachmentOnlyPromptWithFailedTurn_allowsInlineRetryAndOpensModelPickerSheet() {
        val turnKey = "a_attach_failed_1"
        val regenerateClicks = AtomicInteger(0)
        val uiState = ChatThreadUiState(
            machineId = "m1",
            profileName = "default",
            activeSessionId = "sess-attach-fail",
            sessionTitle = "Attachment Retry",
            agentDisplayName = "Default",
            connectionStatus = ConnectionStatus.Connected(machineId = "m1"),
            isRunning = false,
            timeline = listOf(
                TimelineItem.UserMessage(
                    itemKey = "u_attach_1",
                    text = "",
                    attachments = listOf(
                        CanonicalAttachment(
                            path = "uploads/diagram.png",
                            mime = "image/png",
                        ),
                    ),
                    rowId = 42L,
                ),
                TimelineItem.AssistantTurn(
                    itemKey = turnKey,
                    turnId = "turn_attach_fail",
                    isTurnStreaming = false,
                    parts = emptyList(),
                    turnError = "Couldn't complete this reply. Try again or switch models.",
                    turnErrorDetails = "Provider returned 503",
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = uiState,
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
                    onRegenerateLastTurn = { regenerateClicks.incrementAndGet() },
                )
            }
        }

        // Attachment-only user row unlocks inline Retry on the failed assistant turn.
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_REGENERATE_BUTTON)
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, regenerateClicks.get())

        // Tapping Switch model opens the model picker sheet.
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_TURN_ERROR_SWITCH_MODEL_PREFIX}$turnKey")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET)
            .assertIsDisplayed()
    }

    @Test
    fun pendingOutboxCapsule_showsVisibleRetryButtonOnlyWhenConnected() {
        val retryClicks = AtomicInteger(0)
        val entity = PendingSubmissionEntity(
            submissionId = "sub-retry-1",
            machineId = "m1",
            profileName = "default",
            sessionId = "sess-outbox",
            text = "Check p99 latency on the staging cluster.",
            status = PendingSubmissionStatus.PENDING,
            createdAtEpochMs = 1_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                PendingOutboxCapsule(
                    entity = entity,
                    isConnected = true,
                    onRetry = { retryClicks.incrementAndGet() },
                )
            }
        }

        composeTestRule.onNodeWithText("Sending...").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_PENDING_RETRY_PREFIX}sub-retry-1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, retryClicks.get())
    }

    @Test
    fun pendingOutboxCapsule_hidesRetryButtonWhenDisconnected() {
        val entity = PendingSubmissionEntity(
            submissionId = "sub-offline-1",
            machineId = "m1",
            profileName = "default",
            sessionId = "sess-outbox",
            text = "Offline queued prompt.",
            status = PendingSubmissionStatus.PENDING,
            createdAtEpochMs = 1_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                PendingOutboxCapsule(
                    entity = entity,
                    isConnected = false,
                    onRetry = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Waiting to reconnect").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_PENDING_RETRY_PREFIX}sub-offline-1")
            .assertDoesNotExist()
    }
}
