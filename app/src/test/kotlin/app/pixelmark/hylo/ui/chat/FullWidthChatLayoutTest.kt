package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
class FullWidthChatLayoutTest {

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

    private fun mountThread(
        isExpandedWidth: Boolean,
        chatStyle: ChatStyle,
        agentName: String,
    ) {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m1",
                        profileName = agentName.lowercase(),
                        activeSessionId = "sess-full-width",
                        sessionTitle = "Full Width Layout",
                        agentDisplayName = agentName,
                        agentShapeId = AgentShapeId.SUNNY,
                        timeline = listOf(
                            TimelineItem.UserMessage(
                                itemKey = "u1",
                                text = "Short prompt",
                                rowId = 10L,
                            ),
                            TimelineItem.AssistantTurn(
                                itemKey = "t1",
                                turnId = "t1",
                                isTurnStreaming = false,
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p1",
                                        segmentIndex = 0,
                                        rawText = "Short reply.",
                                        isSealed = true,
                                    ),
                                ),
                            ),
                        ),
                        pendingOutbox = listOf(
                            PendingSubmissionEntity(
                                submissionId = "sub-pending-1",
                                machineId = "m1",
                                profileName = agentName.lowercase(),
                                sessionId = "sess-full-width",
                                text = "Pending prompt",
                                status = PendingSubmissionStatus.PENDING,
                                createdAtEpochMs = 1_000L,
                            ),
                        ),
                    ),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = isExpandedWidth,
                    showBackButton = !isExpandedWidth,
                    chatStyle = chatStyle,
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
    }

    private fun assertWidthMatchesExpected(tag: String, minExpected: Dp) {
        val bounds = composeTestRule
            .onNodeWithTag(tag)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val width = bounds.right - bounds.left
        assertTrue(
            "Expected $tag width ($width) >= $minExpected",
            width >= minExpected,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun phoneStandard_userAgentAndPendingMessagesFillFullWidthWithSpeakerHeaders() {
        mountThread(isExpandedWidth = false, chatStyle = ChatStyle.STANDARD, agentName = "Default")
        val expectedMin = 412.dp - 32.dp - 2.dp

        assertWidthMatchesExpected("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}u1", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}t1", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}sub-pending-1", expectedMin)

        composeTestRule
            .onNode(
                hasText("You") and hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_USER_HEADER_PREFIX}u1")),
                useUnmergedTree = true,
            )
            .assertIsDisplayed()
        composeTestRule
            .onNode(
                hasText("Default") and hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_ASSISTANT_HEADER_PREFIX}t1")),
                useUnmergedTree = true,
            )
            .assertIsDisplayed()
        composeTestRule
            .onNode(
                hasText("Waiting to reconnect") and
                    hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}sub-pending-1")),
                useUnmergedTree = true,
            )
            .assertIsDisplayed()

        // Tapping the user card reveals >= 48dp action buttons
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}u1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}u1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_STAR_MESSAGE_PREFIX}u1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag("${ChatTestTags.CHAT_REWIND_MESSAGE_PREFIX}u1")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun phoneBubbles_assistantCardFillsFullWidth() {
        mountThread(isExpandedWidth = false, chatStyle = ChatStyle.BUBBLES, agentName = "Iris")
        val expectedMin = 412.dp - 32.dp - 2.dp

        assertWidthMatchesExpected("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}u1", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}t1", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_ASSISTANT_BUBBLE_PREFIX}p1_0", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}sub-pending-1", expectedMin)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h1000dp")
    fun tabletStandardAndBubbles_userAgentAndPendingMessagesFillFullWidth() {
        mountThread(isExpandedWidth = true, chatStyle = ChatStyle.BUBBLES, agentName = "Iris")
        val expectedMin = 840.dp - 48.dp - 2.dp

        assertWidthMatchesExpected("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}u1", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}t1", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_ASSISTANT_BUBBLE_PREFIX}p1_0", expectedMin)
        assertWidthMatchesExpected("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}sub-pending-1", expectedMin)

        composeTestRule
            .onNode(
                hasText("You") and hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_USER_HEADER_PREFIX}u1")),
                useUnmergedTree = true,
            )
            .assertIsDisplayed()
        composeTestRule
            .onNode(
                hasText("Iris") and hasAnyAncestor(hasTestTag("${ChatTestTags.CHAT_ASSISTANT_HEADER_PREFIX}t1")),
                useUnmergedTree = true,
            )
            .assertIsDisplayed()
    }
}
