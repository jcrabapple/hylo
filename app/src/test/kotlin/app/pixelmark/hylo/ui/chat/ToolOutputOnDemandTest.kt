package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow

@RunWith(RobolectricTestRunner::class)
class ToolOutputOnDemandTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun isLongToolOutput_checksCharAndLineThresholds() {
        assertFalse(isLongToolOutput("short output"))
        assertFalse(isLongToolOutput("a".repeat(1_600)))
        assertTrue(isLongToolOutput("a".repeat(1_601)))

        val twentyEightLines = (1..28).joinToString("\n") { "line $it" }
        val twentyNineLines = (1..29).joinToString("\n") { "line $it" }
        assertFalse(isLongToolOutput(twentyEightLines))
        assertTrue(isLongToolOutput(twentyNineLines))
    }

    @Test
    fun toolCallItem_effectiveOutputAndNeedsFullOutputFetch() {
        val truncatedPreview = ToolCallItem(
            id = "call-1",
            name = "terminal",
            status = ToolExecutionStatus.COMPLETED,
            outputPreview = "preview snippet... [truncated]",
            rowId = 101L,
            outputTruncated = true,
        )
        assertEquals("preview snippet... [truncated]", truncatedPreview.effectiveOutput)
        assertTrue(truncatedPreview.needsFullOutputFetch)

        val hydrated = truncatedPreview.copy(
            fullOutput = "complete untruncated output body",
            outputTruncated = false,
        )
        assertEquals("complete untruncated output body", hydrated.effectiveOutput)
        assertFalse(hydrated.needsFullOutputFetch)

        val blankFullFallback = truncatedPreview.copy(fullOutput = "   ")
        assertEquals("preview snippet... [truncated]", blankFullFallback.effectiveOutput)
        assertFalse(blankFullFallback.needsFullOutputFetch)

        val untruncated = ToolCallItem(
            id = "call-2",
            name = "read_file",
            status = ToolExecutionStatus.COMPLETED,
            outputPreview = "hello world",
            outputTruncated = false,
        )
        assertEquals("hello world", untruncated.effectiveOutput)
        assertFalse(untruncated.needsFullOutputFetch)
    }

    @Test
    fun mapStoredRowsToTimeline_propagatesRowIdAndTruncatedFlag() {
        val rows = listOf(
            StoredTranscriptRow(
                rowKind = "message",
                role = "tool",
                name = "terminal",
                toolCallId = "tc-trunc-1",
                rowId = 42L,
                text = "first 20 lines... [truncated]",
                truncated = true,
            ),
            StoredTranscriptRow(
                rowKind = "tool",
                role = "",
                name = "read_file",
                toolCallId = "tc-trunc-2",
                rowId = 43L,
                text = "partial file contents",
                truncated = true,
            ),
            StoredTranscriptRow(
                rowKind = "message",
                role = "tool",
                name = "search_files",
                toolCallId = "tc-full-3",
                rowId = 44L,
                text = "3 matches found",
                truncated = false,
            ),
        )

        val timeline = mapStoredRowsToTimeline(rows = rows, keyPrefix = "test")
        assertEquals(1, timeline.size)
        val turn = timeline.single() as TimelineItem.AssistantTurn
        val group = turn.parts.single() as AssistantTurnPart.ToolGroup
        assertEquals(3, group.tools.size)

        val first = group.tools[0]
        assertEquals("tc-trunc-1", first.id)
        assertEquals(42L, first.rowId)
        assertTrue(first.outputTruncated)
        assertTrue(first.needsFullOutputFetch)
        assertEquals("first 20 lines... [truncated]", first.effectiveOutput)
        assertNull(first.fullOutput)

        val second = group.tools[1]
        assertEquals("tc-trunc-2", second.id)
        assertEquals(43L, second.rowId)
        assertTrue(second.outputTruncated)
        assertTrue(second.needsFullOutputFetch)

        val third = group.tools[2]
        assertEquals("tc-full-3", third.id)
        assertEquals(44L, third.rowId)
        assertFalse(third.outputTruncated)
        assertFalse(third.needsFullOutputFetch)
    }

    @Test
    fun isLiveToolOutputTruncated_detectsResultFlagAndTruncationMarkers() {
        assertTrue(
            isLiveToolOutputTruncated(
                result = JsonObject(mapOf("truncated" to JsonPrimitive(true))),
                outputPreview = "short preview",
            ),
        )
        assertTrue(
            isLiveToolOutputTruncated(
                result = null,
                outputPreview = "stdout chunk ... [truncated]",
            ),
        )
        assertTrue(
            isLiveToolOutputTruncated(
                result = null,
                outputPreview = "${"x".repeat(180)}…",
            ),
        )
        assertFalse(
            isLiveToolOutputTruncated(
                result = JsonObject(mapOf("truncated" to JsonPrimitive(false))),
                outputPreview = "Completed cleanly.",
            ),
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun toolDetailsSheet_showsLoadFullOutputForTruncatedToolAndInvokesCallback() {
        var toolState by mutableStateOf(
            ToolCallItem(
                id = "tool-trunc-1",
                name = "terminal",
                argSummary = "journalctl -n 200",
                status = ToolExecutionStatus.COMPLETED,
                outputPreview = "Preview log line 1\nPreview log line 2... [truncated]",
                rowId = 77L,
                outputTruncated = true,
            ),
        )
        val requestedTools = mutableListOf<ToolCallItem>()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ToolDetailsSheet(
                    tools = listOf(toolState),
                    initialToolId = toolState.id,
                    onDismiss = {},
                    onLoadFullToolOutput = { clicked ->
                        requestedTools += clicked
                    },
                )
            }
        }

        val loadButtonTag = "${ChatTestTags.TOOL_LOAD_FULL_OUTPUT_PREFIX}${toolState.id}"
        composeTestRule
            .onNodeWithTag(loadButtonTag)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Load full output").assertIsDisplayed()

        composeTestRule.onNodeWithTag(loadButtonTag).performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, requestedTools.size)
        assertEquals("tool-trunc-1", requestedTools.single().id)
        assertEquals(77L, requestedTools.single().rowId)

        // Loading state disables the button and shows progress text.
        toolState = toolState.copy(isLoadingFullOutput = true)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(loadButtonTag).assertIsNotEnabled()
        composeTestRule.onNodeWithText("Loading full output…").assertIsDisplayed()

        // Non-alarmist server-preview-only message preserves preview untouched.
        toolState = toolState.copy(
            isLoadingFullOutput = false,
            fullOutputError = ChatThreadViewModel.SERVER_PREVIEW_ONLY_MESSAGE,
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(ChatThreadViewModel.SERVER_PREVIEW_ONLY_MESSAGE).assertIsDisplayed()
        composeTestRule.onNodeWithText("Preview log line 1\nPreview log line 2... [truncated]").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h900dp")
    fun toolDetailsSheet_longOutputOpensFullViewerAndTogglesLineWrappingWithAccessibleTargets() {
        val longLog = (1..40).joinToString("\n") { idx ->
            "2026-12-24T07:00:${idx.toString().padStart(2, '0')}Z INFO worker-$idx completed verification pass with payload checksum=abcdef0123456789"
        }
        val tool = ToolCallItem(
            id = "tool-long-1",
            name = "terminal",
            argSummary = "gradle test",
            status = ToolExecutionStatus.COMPLETED,
            outputPreview = longLog,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ToolDetailsSheet(
                    tools = listOf(tool),
                    initialToolId = tool.id,
                    onDismiss = {},
                )
            }
        }

        val openViewerTag = "${ChatTestTags.TOOL_OPEN_FULL_VIEWER_PREFIX}${tool.id}"
        composeTestRule
            .onNodeWithTag(openViewerTag)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.TOOL_FULL_OUTPUT_SHEET).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(ChatTestTags.TOOL_FULL_OUTPUT_WRAP_TOGGLE)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .assertContentDescriptionEquals("Disable line wrap")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Line wrap on"))

        composeTestRule
            .onNodeWithContentDescription("Copy full Output")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)

        composeTestRule
            .onNodeWithContentDescription("Close full output viewer")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)

        // Toggle line wrap off and back on.
        composeTestRule.onNodeWithTag(ChatTestTags.TOOL_FULL_OUTPUT_WRAP_TOGGLE).performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag(ChatTestTags.TOOL_FULL_OUTPUT_WRAP_TOGGLE)
            .assertContentDescriptionEquals("Enable line wrap")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Line wrap off"))

        composeTestRule.onNodeWithTag(ChatTestTags.TOOL_FULL_OUTPUT_WRAP_TOGGLE).performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag(ChatTestTags.TOOL_FULL_OUTPUT_WRAP_TOGGLE)
            .assertContentDescriptionEquals("Disable line wrap")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Line wrap on"))
    }
}
