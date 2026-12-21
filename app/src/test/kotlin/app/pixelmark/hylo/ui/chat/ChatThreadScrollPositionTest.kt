package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h800dp")
class ChatThreadScrollPositionTest {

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

    private fun buildHistory(
        prefix: String,
        turns: Int,
        closingMarker: String,
    ): List<TimelineItem> = buildList {
        for (i in 1..turns) {
            add(
                TimelineItem.UserMessage(
                    itemKey = "${prefix}_u_$i",
                    text = "${prefix}_USER_$i: Can you analyze section $i in detail?",
                    rowId = (i * 2 - 1).toLong(),
                ),
            )
            val body = if (i == turns) {
                buildString {
                    append("${prefix}_FINAL_TOP\n\n")
                    repeat(24) { line ->
                        append("Final reply detail paragraph $line explaining implementation notes.\n\n")
                    }
                    append(closingMarker)
                }
            } else {
                buildString {
                    append("${prefix}_ASSISTANT_$i: ")
                    repeat(4) { line ->
                        append("Response line $line for turn $i covering architecture details.\n\n")
                    }
                }
            }
            add(
                TimelineItem.AssistantTurn(
                    itemKey = "${prefix}_a_$i",
                    turnId = "${prefix}_turn_$i",
                    isTurnStreaming = false,
                    parts = listOf(
                        AssistantTurnPart.ProseSegment(
                            partId = "${prefix}_p_$i",
                            segmentIndex = 0,
                            rawText = body,
                            isSealed = true,
                        ),
                    ),
                ),
            )
        }
    }

    private fun mountChat(
        stateProvider: () -> ChatThreadUiState,
        onSendPrompt: (String?, Boolean) -> Unit = { _, _ -> },
        onLoadOlderTranscript: () -> Unit = {},
    ) {
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ChatThreadScreen(
                    uiState = stateProvider(),
                    genUiRepository = boardRepo,
                    genUiLivingRegistry = livingRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    onNavigateBack = {},
                    onDraftChanged = {},
                    onSendPrompt = onSendPrompt,
                    onRetryOutbox = {},
                    onStopTurn = {},
                    onSteerTurn = {},
                    onUndoLastTurn = {},
                    onLoadOlderTranscript = onLoadOlderTranscript,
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

    @Test
    fun openingPreviousSession_afterLoadingSpinner_landsAtBottomOfLatestMessage() {
        var uiState by mutableStateOf(
            ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-prev-1",
                storedSessionId = "sess-prev-1",
                isLoadingTranscript = true,
                timeline = emptyList(),
            ),
        )
        mountChat(stateProvider = { uiState })
        composeTestRule.waitForIdle()

        val loadedHistory = buildHistory(
            prefix = "PREV",
            turns = 12,
            closingMarker = "PREV_LATEST_CLOSING_MARKER",
        )
        composeTestRule.runOnIdle {
            uiState = uiState.copy(
                activeSessionId = "runtime-prev-1",
                storedSessionId = "sess-prev-1",
                isLoadingTranscript = false,
                nextTranscriptCursor = "older-cursor-1",
                timeline = loadedHistory,
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("PREV_LATEST_CLOSING_MARKER", substring = true).assertIsDisplayed()
        assertTrue(
            "Oldest message should be scrolled out of view when opening previous session",
            composeTestRule.onAllNodesWithText("PREV_USER_1:", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun switchingSessionsInPlace_resetsScrollAndOpensSecondSessionAtLatestMessage() {
        val sessionAHistory = buildHistory(
            prefix = "SESS_A",
            turns = 10,
            closingMarker = "SESS_A_CLOSING_MARKER",
        )
        var uiState by mutableStateOf(
            ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-a",
                storedSessionId = "sess-a",
                isLoadingTranscript = false,
                timeline = sessionAHistory,
            ),
        )
        mountChat(stateProvider = { uiState })
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SESS_A_CLOSING_MARKER", substring = true).assertIsDisplayed()

        // Scroll far up in Session A
        repeat(6) {
            composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TIMELINE_LIST).performTouchInput {
                swipeDown()
            }
            composeTestRule.waitForIdle()
        }

        // Switch in-place to Session B (loading -> loaded)
        composeTestRule.runOnIdle {
            uiState = ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-b",
                storedSessionId = "sess-b",
                isLoadingTranscript = true,
                timeline = emptyList(),
            )
        }
        composeTestRule.waitForIdle()

        val sessionBHistory = buildHistory(
            prefix = "SESS_B",
            turns = 12,
            closingMarker = "SESS_B_CLOSING_MARKER",
        )
        composeTestRule.runOnIdle {
            uiState = uiState.copy(
                isLoadingTranscript = false,
                timeline = sessionBHistory,
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("SESS_B_CLOSING_MARKER", substring = true).assertIsDisplayed()
        assertTrue(
            "Session B should not open on oldest message",
            composeTestRule.onAllNodesWithText("SESS_B_USER_1:", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun sendingSecondMessageAfterTallFirstResponse_staysPinnedToSecondResponseBottom() {
        val tallFirstResponse = buildString {
            append("FIRST_RESPONSE_TOP_HEADER\n\n")
            repeat(35) { i ->
                append("First response paragraph $i with enough text to push past the viewport height.\n\n")
            }
            append("FIRST_RESPONSE_BOTTOM_LINE")
        }
        val initialTimeline = listOf<TimelineItem>(
            TimelineItem.UserMessage(itemKey = "u1", text = "First user question", rowId = 1L),
            TimelineItem.AssistantTurn(
                itemKey = "turn_1",
                turnId = "turn_1",
                isTurnStreaming = false,
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "p1",
                        segmentIndex = 0,
                        rawText = tallFirstResponse,
                        isSealed = true,
                    ),
                ),
            ),
        )
        var uiState by mutableStateOf(
            ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-second-msg",
                storedSessionId = "sess-second-msg",
                timeline = initialTimeline,
                draftText = "Second user question",
            ),
        )
        mountChat(
            stateProvider = { uiState },
            onSendPrompt = { _, _ ->
                uiState = uiState.copy(
                    draftText = "",
                    pendingOutbox = listOf(
                        PendingSubmissionEntity(
                            submissionId = "sub-2",
                            machineId = "m1",
                            profileName = "default",
                            sessionId = "sess-second-msg",
                            text = "Second user question",
                            attachmentPathsJson = "[]",
                            queued = false,
                            status = PendingSubmissionStatus.PENDING,
                            createdAtEpochMs = 1_000L,
                        ),
                    ),
                )
            },
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("FIRST_RESPONSE_BOTTOM_LINE", substring = true).assertIsDisplayed()

        // Tap Send on second message
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Second user question").assertIsDisplayed()

        // Even if pendingOutbox briefly clears (e.g. queued/race) before UserMessage enters timeline,
        // the viewport must NOT scroll back up to FIRST_RESPONSE_TOP_HEADER.
        composeTestRule.runOnIdle {
            uiState = uiState.copy(pendingOutbox = emptyList())
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("FIRST_RESPONSE_TOP_HEADER", substring = true).assertIsNotDisplayed()
        composeTestRule.onNodeWithText("FIRST_RESPONSE_BOTTOM_LINE", substring = true).assertIsDisplayed()

        // Admit second user message + start streaming second assistant turn
        val user2 = TimelineItem.UserMessage(
            itemKey = "user_sub-2",
            text = "Second user question",
            rowId = 3L,
            submissionId = "sub-2",
        )
        composeTestRule.runOnIdle {
            uiState = uiState.copy(
                isRunning = true,
                timeline = initialTimeline + user2 + TimelineItem.AssistantTurn(
                    itemKey = "turn_2",
                    turnId = "turn_2",
                    isTurnStreaming = true,
                ),
            )
        }
        composeTestRule.waitForIdle()

        // Stream chunks growing the second response taller than the viewport
        var streamedText = "SECOND_RESPONSE_START\n\n"
        repeat(6) { chunk ->
            repeat(5) { line ->
                streamedText += "Second response chunk $chunk line $line with detailed analysis.\n\n"
            }
            val marker = if (chunk == 5) "SECOND_RESPONSE_FINAL_LINE" else "SECOND_CHUNK_$chunk"
            val snapshotText = streamedText + marker
            composeTestRule.runOnIdle {
                uiState = uiState.copy(
                    isRunning = true,
                    timeline = initialTimeline + user2 + TimelineItem.AssistantTurn(
                        itemKey = "turn_2",
                        turnId = "turn_2",
                        isTurnStreaming = true,
                        parts = listOf(
                            AssistantTurnPart.ProseSegment(
                                partId = "p2",
                                segmentIndex = 0,
                                rawText = snapshotText,
                                isSealed = false,
                            ),
                        ),
                    ),
                )
            }
            composeTestRule.waitForIdle()
        }

        // Complete the second response (isRunning -> false, action bar appears)
        val completedText = streamedText + "SECOND_RESPONSE_FINAL_LINE"
        composeTestRule.runOnIdle {
            uiState = uiState.copy(
                isRunning = false,
                timeline = initialTimeline + user2 + TimelineItem.AssistantTurn(
                    itemKey = "turn_2",
                    turnId = "turn_2",
                    isTurnStreaming = false,
                    parts = listOf(
                        AssistantTurnPart.ProseSegment(
                            partId = "p2",
                            segmentIndex = 0,
                            rawText = completedText,
                            isSealed = true,
                        ),
                    ),
                ),
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("SECOND_RESPONSE_FINAL_LINE", substring = true).assertIsDisplayed()
        assertTrue(
            "Viewport must stay at bottom of second response, not jump back to first response",
            composeTestRule.onAllNodesWithText("FIRST_RESPONSE_TOP_HEADER", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun scrollingUpDuringStreaming_unpinsAndShowsNewReplyPillAndJumpRestoresBottom() {
        val history = buildHistory(
            prefix = "HIST",
            turns = 10,
            closingMarker = "INITIAL_STREAM_LINE",
        )
        val streamingTail = TimelineItem.AssistantTurn(
            itemKey = "live_turn",
            turnId = "live_turn",
            isTurnStreaming = true,
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "live_p",
                    segmentIndex = 0,
                    rawText = "Streaming reply start...",
                    isSealed = false,
                ),
            ),
        )
        var uiState by mutableStateOf(
            ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-unpin",
                storedSessionId = "sess-unpin",
                isRunning = true,
                timeline = history + streamingTail,
            ),
        )
        mountChat(stateProvider = { uiState })
        composeTestRule.waitForIdle()

        // User scrolls UP away from bottom
        repeat(5) {
            composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TIMELINE_LIST).performTouchInput {
                swipeDown()
            }
            composeTestRule.waitForIdle()
        }

        // New streaming content arrives while user is reading history
        composeTestRule.runOnIdle {
            uiState = uiState.copy(
                timeline = history + streamingTail.copy(
                    parts = listOf(
                        AssistantTurnPart.ProseSegment(
                            partId = "live_p",
                            segmentIndex = 0,
                            rawText = "Streaming reply start...\n\nNEW_STREAMED_TAIL_MARKER",
                            isSealed = false,
                        ),
                    ),
                ),
            )
        }
        composeTestRule.waitForIdle()

        // User must NOT be yanked back down, and "New reply" pill must appear
        assertTrue(
            "Must not yank user back to bottom after manual scroll up",
            composeTestRule.onAllNodesWithText("NEW_STREAMED_TAIL_MARKER", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_JUMP_TO_BOTTOM_BUTTON).assertIsDisplayed()
        composeTestRule.onNodeWithText("New reply").assertIsDisplayed()

        // Tapping jump-to-bottom brings user smoothly to the latest streamed line
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_JUMP_TO_BOTTOM_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("NEW_STREAMED_TAIL_MARKER", substring = true).assertIsDisplayed()
    }

    @Test
    fun sendingMessageWhileScrolledUp_rePinsAndScrollsToLatestReply() {
        val history = buildHistory(
            prefix = "UP",
            turns = 10,
            closingMarker = "UP_PRIOR_LATEST",
        )
        var uiState by mutableStateOf(
            ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-send-from-up",
                storedSessionId = "sess-send-from-up",
                timeline = history,
                draftText = "Follow up from history",
            ),
        )
        val newUser = TimelineItem.UserMessage(
            itemKey = "user_followup",
            text = "Follow up from history",
            rowId = 101L,
            submissionId = "sub-followup",
        )
        val newReply = TimelineItem.AssistantTurn(
            itemKey = "turn_followup",
            turnId = "turn_followup",
            isTurnStreaming = false,
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p_followup",
                    segmentIndex = 0,
                    rawText = "REPLY_AFTER_SCROLLED_UP_SEND",
                    isSealed = true,
                ),
            ),
        )
        mountChat(
            stateProvider = { uiState },
            onSendPrompt = { _, _ ->
                uiState = uiState.copy(
                    draftText = "",
                    isRunning = true,
                    timeline = history + newUser,
                )
            },
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("UP_PRIOR_LATEST", substring = true).assertIsDisplayed()

        // User scrolls far up into history
        repeat(6) {
            composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TIMELINE_LIST).performTouchInput {
                swipeDown()
            }
            composeTestRule.waitForIdle()
        }
        assertTrue(
            "Should be scrolled away from latest message",
            composeTestRule.onAllNodesWithText("UP_PRIOR_LATEST", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        // Tap Send while scrolled up -> must re-pin and scroll down to the new message & reply
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Follow up from history").assertIsDisplayed()

        composeTestRule.runOnIdle {
            uiState = uiState.copy(
                isRunning = false,
                timeline = history + newUser + newReply,
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("REPLY_AFTER_SCROLLED_UP_SEND", substring = true).assertIsDisplayed()
    }

    @Test
    fun loadOlderTranscript_keepsUserAtOlderMessagesWithoutJumpingBackToBottom() {
        val recentHistory = buildHistory(
            prefix = "RECENT",
            turns = 10,
            closingMarker = "RECENT_LATEST_CLOSING_MARKER",
        )
        var uiState by mutableStateOf(
            ChatThreadUiState(
                machineId = "m1",
                profileName = "default",
                activeSessionId = "sess-load-older",
                storedSessionId = "sess-load-older",
                nextTranscriptCursor = "cursor-page-1",
                timeline = recentHistory,
            ),
        )
        val olderPage = buildHistory(
            prefix = "OLDER",
            turns = 5,
            closingMarker = "OLDER_PAGE_TAIL",
        )
        mountChat(
            stateProvider = { uiState },
            onLoadOlderTranscript = {
                uiState = uiState.copy(
                    isLoadingOlderTranscript = false,
                    nextTranscriptCursor = null,
                    timeline = olderPage + recentHistory,
                )
            },
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("RECENT_LATEST_CLOSING_MARKER", substring = true).assertIsDisplayed()

        // Scroll all the way up until Load older button is visible
        repeat(16) {
            if (composeTestRule.onAllNodesWithText("Load older").fetchSemanticsNodes().isNotEmpty()) {
                return@repeat
            }
            composeTestRule.onNodeWithTag(ChatTestTags.CHAT_TIMELINE_LIST).performTouchInput {
                swipeDown()
            }
            composeTestRule.waitForIdle()
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_LOAD_OLDER_TRANSCRIPT_BUTTON)
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            "Loading older messages must not jump back down to the latest message",
            composeTestRule.onAllNodesWithText("RECENT_LATEST_CLOSING_MARKER", substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }
}
