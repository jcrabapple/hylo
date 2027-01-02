package app.pixelmark.hylo.ui.chat

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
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
class Phase2K4ConversationMinimapTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var scope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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

    private fun buildTurnTimeline(turnCount: Int): List<TimelineItem> = buildList {
        for (i in 1..turnCount) {
            if (i % 2 == 1) {
                add(
                    TimelineItem.UserMessage(
                        itemKey = "u_$i",
                        text = if (i == 1) "Fix gradle build\nsecond line ignored" else "Prompt $i",
                    ),
                )
            } else {
                add(
                    TimelineItem.AssistantTurn(
                        itemKey = "a_$i",
                        turnId = "t_$i",
                        parts = if (i == 2) {
                            listOf(
                                AssistantTurnPart.ToolGroup(
                                    partId = "tg_$i",
                                    tools = listOf(ToolCallItem(id = "tool_$i", name = "shell")),
                                ),
                            )
                        } else {
                            listOf(
                                AssistantTurnPart.ProseSegment(
                                    partId = "p_$i",
                                    segmentIndex = 0,
                                    rawText = "Answer $i with a very long sentence that should be truncated cleanly",
                                    isSealed = true,
                                ),
                            )
                        },
                    ),
                )
            }
        }
    }

    @Test
    fun buildMinimapMarkers_enforcesThresholdSkipsDividersAndFlagsStarred() {
        assertTrue(buildMinimapMarkers(buildTurnTimeline(MINIMAP_MIN_TURNS - 1)).isEmpty())

        val timelineWithDivider = buildList {
            addAll(buildTurnTimeline(6))
            add(TimelineItem.CompactionDivider(itemKey = "cmp_1", compactedMessages = 4))
            addAll(buildTurnTimeline(4).map {
                when (it) {
                    is TimelineItem.UserMessage -> it.copy(itemKey = "late_${it.itemKey}")
                    is TimelineItem.AssistantTurn -> it.copy(itemKey = "late_${it.itemKey}")
                    is TimelineItem.CompactionDivider -> it
                }
            })
        }
        val msgIds = computeTimelineMessageIds(timelineWithDivider)
        val starredId = msgIds["a_4"]!!

        val markers = buildMinimapMarkers(
            timeline = timelineWithDivider,
            headerOffset = 1,
            starredMessageIds = setOf(starredId),
            messageIdsByItemKey = msgIds,
        )

        assertEquals(10, markers.size)
        assertEquals(0f, markers.first().fraction, 0.0001f)
        assertEquals(1f, markers.last().fraction, 0.0001f)
        assertEquals(1, markers.first().listIndex)
        // Divider sits at timeline index 6, so turn 7 is at timeline index 7 -> listIndex 8
        assertEquals(8, markers[6].listIndex)
        assertEquals("Fix gradle build", markers[0].previewLabel)
        assertEquals("Tool activity", markers[1].previewLabel)
        assertTrue(markers[2].previewLabel.length <= 28)
        assertTrue(markers[3].isStarred)
        assertFalse(markers[0].isStarred)
        assertTrue(markers[0].isUser)
        assertFalse(markers[1].isUser)
    }

    @Test
    fun fractionAndIndexClamping_stayWithinBounds() {
        assertNull(resolveMinimapMarkerForFraction(0.5f, emptyList()))
        val markers = buildMinimapMarkers(buildTurnTimeline(10))
        assertEquals(1, resolveMinimapMarkerForFraction(-0.5f, markers)?.turnNumber)
        assertEquals(10, resolveMinimapMarkerForFraction(1.8f, markers)?.turnNumber)
        assertNotNull(resolveMinimapMarkerForFraction(0.5f, markers))

        assertEquals(0, clampMinimapTargetListIndex(5, totalItemsCount = 0))
        assertEquals(0, clampMinimapTargetListIndex(-3, totalItemsCount = 12))
        assertEquals(11, clampMinimapTargetListIndex(99, totalItemsCount = 12))
    }

    @Test
    fun chatThreadScreen_showsMinimapOnlyForTenOrMoreTurns() {
        val shortTimeline = buildTurnTimeline(6)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-k4",
                        profileName = "default",
                        activeSessionId = "sess-short",
                        timeline = shortTimeline,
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
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MINIMAP_RAIL).assertDoesNotExist()
    }

    @Test
    fun chatThreadScreen_rendersMinimapRailForLongThread() {
        val longTimeline = buildTurnTimeline(12)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-k4",
                        profileName = "default",
                        activeSessionId = "sess-long",
                        timeline = longTimeline,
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
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MINIMAP_RAIL, useUnmergedTree = true).assertExists()
    }

    @Test
    fun chatThreadScreen_hidesMinimapWhenDisabledInSettings() {
        val longTimeline = buildTurnTimeline(12)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-k4",
                        profileName = "default",
                        activeSessionId = "sess-long-off",
                        timeline = longTimeline,
                    ),
                    genUiRepository = GenUiBoardRepository(restClient = restClient, scope = scope),
                    genUiLivingRegistry = GenUiLivingBoardRegistry(),
                    isExpandedWidth = false,
                    showBackButton = true,
                    showConversationMinimap = false,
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
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MINIMAP_RAIL, useUnmergedTree = true).assertDoesNotExist()
    }
}
