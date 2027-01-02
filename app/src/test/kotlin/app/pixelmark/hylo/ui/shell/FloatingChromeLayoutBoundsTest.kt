package app.pixelmark.hylo.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.designsystem.component.HyloFloatingBottomBar
import app.pixelmark.hylo.core.designsystem.component.HyloFloatingChromeInsets
import app.pixelmark.hylo.core.designsystem.component.HyloNavBarItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingChromeInsets
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.KanbanColumnSnapshot
import app.pixelmark.hylo.core.protocol.KanbanTaskCard
import app.pixelmark.hylo.ui.agents.ActiveAgentHeroCard
import app.pixelmark.hylo.ui.agents.AgentsStudioTestTags
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.ChatsHubScreen
import app.pixelmark.hylo.ui.chat.ChatsHubUiState
import app.pixelmark.hylo.ui.routines.KanbanColumnLane
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class FloatingChromeLayoutBoundsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val navItems = listOf(
        HyloNavBarItem("CHATS", "Chats", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
        HyloNavBarItem("AGENTS", "Agents", Icons.Rounded.Hub, Icons.Outlined.Hub),
        HyloNavBarItem("ROUTINES", "Routines", Icons.Rounded.Schedule, Icons.Outlined.Schedule),
        HyloNavBarItem("HOST", "Host", Icons.Rounded.Dns, Icons.Outlined.Dns),
    )

    @Test
    fun chatsHub_on390x844_placesNewChatInTopBarWithZeroOverlapAgainstChatRows() {
        val sessions = (1..6).map { index ->
            SessionSummaryEntity(
                machineId = "m1",
                profileName = "default",
                sessionId = "sess-$index",
                title = if (index == 5) "Nightly Canary Smoke Runbook" else "Conversation $index",
                preview = "Added alert thresholds and automated rollback",
                lastReply = "Added alert thresholds and automated rollback",
                model = "gemini-4-hydrogen",
                messageCount = 5,
                updatedAtEpochMs = 1_797_300_000_000L - index * 600_000L,
                isArchived = false,
                isPinned = false,
            )
        }
        val uiState = ChatsHubUiState(
            machineId = "m1",
            activeProfileName = "default",
            sessions = sessions,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val density = LocalDensity.current
                var barHeightPx by remember { mutableIntStateOf(0) }
                val measured = if (barHeightPx > 0) with(density) { barHeightPx.toDp() } else 92.dp
                val chromeInsets = HyloFloatingChromeInsets(
                    barHeight = (measured - 12.dp).coerceAtLeast(0.dp),
                    scrimClearance = 12.dp,
                    containerBottomPadding = measured,
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalHyloFloatingBarInset provides chromeInsets.containerBottomPadding,
                        LocalHyloFloatingChromeInsets provides chromeInsets,
                    ) {
                        ChatsHubScreen(
                            uiState = uiState,
                            selectedSessionId = null,
                            isTwoPaneBench = false,
                            onSearchQueryChanged = {},
                            onClearSearchQuery = {},
                            onOpenSession = {},
                            onTogglePin = {},
                            onArchiveSession = {},
                            onRenameSession = { _, _, _ -> },
                            onDeleteSession = { _, _ -> },
                            onLoadOlderSessions = {},
                            onCreateNewChat = {},
                            onOpenAgentSwitcher = {},
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { barHeightPx = it.height },
                    ) {
                        HyloFloatingBottomBar(
                            items = navItems,
                            selectedIndex = 0,
                            onSelectIndex = {},
                            modifier = Modifier.testTag(StudioDeckTestTags.SHORT_NAV),
                        )
                    }
                }
            }
        }

        val newChatBounds = composeTestRule.onNodeWithTag(ChatTestTags.CHATS_FAB_NEW_CHAT)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(HyloMotion.MinimumTouchTarget)
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .fetchSemanticsNode()
            .boundsInRoot

        val searchBounds = composeTestRule.onNodeWithTag(ChatTestTags.CHATS_SEARCH_INPUT)
            .fetchSemanticsNode()
            .boundsInRoot

        // New Chat button sits inline in the top bar beside the search field
        assertTrue(
            "Expected New Chat button to the right of search input",
            searchBounds.right <= newChatBounds.left + 2f,
        )

        // Zero overlap between the New Chat button and any rendered chat row
        for (index in 1..5) {
            val rowBounds = composeTestRule
                .onNodeWithTag("${ChatTestTags.CHATS_SESSION_ROW_PREFIX}sess-$index")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
            assertTrue(
                "Expected New Chat button bottom (${newChatBounds.bottom}) <= row $index top (${rowBounds.top})",
                newChatBounds.bottom <= rowBounds.top + 1f,
            )
        }
    }

    @Test
    fun kanbanColumnLane_on390x844_terminatesBorderCleanlyAboveFloatingBottomBar() {
        val column = KanbanColumnSnapshot(
            name = "ready",
            tasks = listOf(
                KanbanTaskCard(
                    id = "t1",
                    title = "Capture 1080x2400 Store Screenshots",
                    status = "ready",
                    assignee = "writer",
                    priority = 2,
                ),
                KanbanTaskCard(
                    id = "t2",
                    title = "Verify HTTP/3 Pacing Metrics",
                    status = "ready",
                    assignee = "research",
                    priority = 1,
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val density = LocalDensity.current
                var barHeightPx by remember { mutableIntStateOf(0) }
                val measured = if (barHeightPx > 0) with(density) { barHeightPx.toDp() } else 92.dp
                val chromeInsets = HyloFloatingChromeInsets(
                    barHeight = (measured - 12.dp).coerceAtLeast(0.dp),
                    scrimClearance = 12.dp,
                    containerBottomPadding = measured,
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalHyloFloatingBarInset provides chromeInsets.containerBottomPadding,
                        LocalHyloFloatingChromeInsets provides chromeInsets,
                    ) {
                        LazyRow(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            item {
                                KanbanColumnLane(
                                    column = column,
                                    displayLabel = "Ready",
                                    workflowLabels = mapOf("ready" to "Ready"),
                                    allowedTargets = emptyList(),
                                    onOpenTask = {},
                                    onMoveTask = { _, _ -> },
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { barHeightPx = it.height },
                    ) {
                        HyloFloatingBottomBar(
                            items = navItems,
                            selectedIndex = 2,
                            onSelectIndex = {},
                            modifier = Modifier.testTag(StudioDeckTestTags.SHORT_NAV),
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val laneBounds = composeTestRule
            .onNodeWithTag("kanban_column_lane_ready")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val navBarBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.SHORT_NAV)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "Expected Kanban column border bottom (${laneBounds.bottom}) to terminate above floating nav bar top (${navBarBounds.top})",
            laneBounds.bottom <= navBarBounds.top + 1f,
        )
    }

    @Test
    fun activeAgentHeroCard_on390x844_rendersFullWidthBotChatAboveBalanced2x2Grid() {
        val profile = AgentProfileEntity(
            machineId = "m1",
            profileName = "default",
            displayName = "Default",
            description = "Primary full-stack engineering teammate & architecture partner.",
            modelName = "gemini-4-hydrogen",
            providerName = "google",
            seedColorArgb = 0xFF6246EA.toInt(),
            shapeId = "COOKIE_9",
            isActiveOnHost = true,
            updatedAtEpochMs = 1_797_300_000_000L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(modifier = Modifier.padding(16.dp)) {
                    ActiveAgentHeroCard(
                        profile = profile,
                        hasBotChat = true,
                        isBusy = false,
                        onOpenSoul = {},
                        onOpenGuardrails = {},
                        onCustomizeIdentity = {},
                        onOpenBotChat = {},
                        onExport = {},
                        onEditDetails = {},
                        onRename = {},
                        onDelete = null,
                    )
                }
            }
        }

        val botChat = composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_BOT_CHAT_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val soul = composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_SOUL_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val guardrails = composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_GUARDRAILS_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val identity = composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_IDENTITY_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .fetchSemanticsNode().boundsInRoot
        val export = composeTestRule.onNodeWithTag(AgentsStudioTestTags.AGENT_EXPORT_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .fetchSemanticsNode().boundsInRoot

        // Open Bot Chat spans full width above the 2x2 secondary grid
        assertTrue(abs(botChat.left - soul.left) <= 1.5f)
        assertTrue(abs(botChat.right - guardrails.right) <= 1.5f)
        assertTrue(botChat.bottom <= soul.top + 0.5f)
        assertTrue(botChat.bottom <= guardrails.top + 0.5f)

        // Row 1: SOUL.md & Guardrails side-by-side with equal widths
        assertTrue(abs(soul.top - guardrails.top) <= 1.5f)
        assertTrue(soul.right <= guardrails.left + 0.5f)
        assertTrue(abs(soul.width - guardrails.width) <= 2f)

        // Row 2: Identity & Export side-by-side below Row 1 with equal widths (zero orphaned Export pill)
        assertTrue(soul.bottom <= identity.top + 0.5f)
        assertTrue(guardrails.bottom <= export.top + 0.5f)
        assertTrue(abs(identity.top - export.top) <= 1.5f)
        assertTrue(identity.right <= export.left + 0.5f)
        assertTrue(abs(identity.width - export.width) <= 2f)
    }
}
