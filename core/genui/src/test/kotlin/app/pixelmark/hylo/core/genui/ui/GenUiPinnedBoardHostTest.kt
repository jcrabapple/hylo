package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/** `P5-5B` pin / unpin overflow controls and status chip on [GenUiBoardHost] (`P5-D1`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h1200dp")
class GenUiPinnedBoardHostTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val target = GenUiGatewayTarget(
        machineId = "machine-1",
        baseUrl = "https://gateway.example.com",
        allowPrivateCleartext = false,
        profile = "coder",
    )

    private val blockId = "7f3a09bc"

    private fun repository(): GenUiBoardRepository {
        val board = HyloJson.decodeFromString(
            GenUiBoardResponse.serializer(),
            """{"version":1,"blocks":[{"type":"heading","text":"Daily Brief"}]}""",
        )
        val source = object : GenUiBoardDataSource {
            override suspend fun getBoard(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiBoardResponse = board

            override suspend fun getBoardState(
                target: GenUiGatewayTarget,
                blockId: String,
            ): GenUiBoardStatePayload = GenUiBoardStatePayload()

            override suspend fun putBoardState(
                target: GenUiGatewayTarget,
                blockId: String,
                state: JsonObject,
            ): GenUiAckResponse = GenUiAckResponse(ok = true)

            override suspend fun getBoardVersions(
                target: GenUiGatewayTarget,
                blockId: String,
            ): GenUiVersionsResponse =
                GenUiVersionsResponse(versions = listOf(GenUiVersionEntry(version = 1, current = true)))

            override suspend fun getBoardMarkdown(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiMarkdownResponse = throw IOException("no markdown")
        }
        return GenUiBoardRepository(
            dataSource = source,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            statePutDebounceMs = 0L,
        )
    }

    @Test
    fun overflowMenu_pinToTeammateAndToday_invokeCallbacksAndFoldCopyOnCompactWidth() {
        val events = CopyOnWriteArrayList<String>()
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = target,
                        repository = repository(),
                        livingRegistry = GenUiLivingBoardRegistry(),
                        onSendPrompt = {},
                        pinnedTeammateLabel = "coder",
                        onPinToTeammate = { events += "pin_teammate" },
                        onPinToToday = { events += "pin_today" },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // `< 420dp`: Copy lives in overflow, so no inline copy button before the menu opens.
        composeTestRule.onNodeWithTag("genui_copy_markdown_$blockId").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genui_more_$blockId")
            .performScrollTo()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.onNodeWithTag("genui_menu_pin_teammate_$blockId")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("genui_menu_pin_today_$blockId").assertIsDisplayed()
        composeTestRule.onNodeWithTag("genui_copy_markdown_$blockId").assertIsDisplayed()
        composeTestRule.onNodeWithTag("genui_menu_unpin_$blockId").assertDoesNotExist()

        composeTestRule.onNodeWithTag("genui_menu_pin_teammate_$blockId").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_more_$blockId").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("genui_menu_pin_today_$blockId").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf("pin_teammate", "pin_today"), events.toList())
    }

    @Test
    fun pinnedToBoth_showsStatusChipAndTwoDistinctUnpinItemsInsteadOfPinItems() {
        val events = CopyOnWriteArrayList<String>()
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = target,
                        repository = repository(),
                        livingRegistry = GenUiLivingBoardRegistry(),
                        onSendPrompt = {},
                        isPinnedToTeammate = true,
                        isPinnedToToday = true,
                        pinnedTeammateLabel = "coder",
                        onPinToTeammate = { events += "pin_teammate" },
                        onPinToToday = { events += "pin_today" },
                        onUnpinFromTeammate = { events += "unpin_teammate" },
                        onUnpinFromToday = { events += "unpin_today" },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genui_pinned_chip_$blockId").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("genui_more_$blockId").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("genui_menu_pin_teammate_$blockId").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genui_menu_pin_today_$blockId").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genui_menu_unpin_teammate_$blockId")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_more_$blockId").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("genui_menu_unpin_today_$blockId").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf("unpin_teammate", "unpin_today"), events.toList())
    }

    @Test
    fun embeddedPinnedSurface_hidesChipAndOffersSingleUnpinAndRefresh() {
        val events = CopyOnWriteArrayList<String>()
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = GenUiLivingBoardRegistry.pinnedProfileSessionKey("coder"),
                        occurrenceKey = "hero_coder_$blockId",
                        target = target,
                        repository = repository(),
                        livingRegistry = GenUiLivingBoardRegistry(),
                        onSendPrompt = {},
                        isPinnedToTeammate = true,
                        showPinnedIndicator = false,
                        onUnpin = { events += "unpin" },
                        onRefresh = { events += "refresh" },
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genui_pinned_chip_$blockId").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genui_more_$blockId").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("genui_menu_refresh_$blockId").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_more_$blockId").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("genui_menu_unpin_$blockId").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf("refresh", "unpin"), events.toList())
    }

    @Test
    fun legacyCallers_withoutPinCallbacks_keepInlineCopyAndRenderNoOverflow() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = target,
                        repository = repository(),
                        livingRegistry = GenUiLivingBoardRegistry(),
                        onSendPrompt = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genui_copy_markdown_$blockId").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("genui_more_$blockId").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genui_pinned_chip_$blockId").assertDoesNotExist()
    }

    @Test
    fun wideBoard_keepsCopyInlineAlongsideOverflow() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.requiredWidth(640.dp)) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = target,
                        repository = repository(),
                        livingRegistry = GenUiLivingBoardRegistry(),
                        onSendPrompt = {},
                        onPinToToday = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genui_copy_markdown_$blockId").assertExists()
        composeTestRule.onNodeWithTag("genui_more_$blockId").assertExists()
    }

    @Test
    fun pinnedProfileScopeAndTranscriptOccurrence_ownIndependentlyWithoutJumpPill() {
        val registry = GenUiLivingBoardRegistry()
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = target,
                        repository = repository(),
                        livingRegistry = registry,
                        onSendPrompt = {},
                    )
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = GenUiLivingBoardRegistry.pinnedProfileSessionKey("coder"),
                        occurrenceKey = "hero_coder_$blockId",
                        target = target,
                        repository = repository(),
                        livingRegistry = registry,
                        onSendPrompt = {},
                        showPinnedIndicator = false,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("genui_jump_pill_$blockId").assertDoesNotExist()
    }
}

