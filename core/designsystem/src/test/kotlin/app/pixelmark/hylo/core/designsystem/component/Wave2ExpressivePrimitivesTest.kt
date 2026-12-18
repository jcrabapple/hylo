package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Wave2ExpressivePrimitivesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun wavyProgressBar_exposesTalkBackSemanticsAndFlattensAmplitudeUnderCalmerMotion() {
        var calmerMotion by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(calmerMotion = calmerMotion) {
                Column {
                    HyloWavyProgressBar(
                        modifier = Modifier.testTag("indeterminate_wavy"),
                    )
                    HyloWavyProgressBar(
                        progress = { 0.5f },
                        modifier = Modifier.testTag("determinate_wavy"),
                        contentDescription = "Running 2/4 tools",
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Tools running").assertExists()
        composeTestRule.onNodeWithContentDescription("Running 2/4 tools").assertExists()

        val initialIndeterminateAmp = composeTestRule
            .onNodeWithTag("indeterminate_wavy")
            .fetchSemanticsNode()
            .config
            .getOrNull(HyloWavyAmplitudeKey)
        val initialDeterminateAmp = composeTestRule
            .onNodeWithTag("determinate_wavy")
            .fetchSemanticsNode()
            .config
            .getOrNull(HyloWavyAmplitudeKey)

        assertEquals(1f, initialIndeterminateAmp)
        assertEquals(1f, initialDeterminateAmp)

        composeTestRule.runOnIdle {
            calmerMotion = true
        }
        composeTestRule.waitForIdle()

        val calmerIndeterminateAmp = composeTestRule
            .onNodeWithTag("indeterminate_wavy")
            .fetchSemanticsNode()
            .config
            .getOrNull(HyloWavyAmplitudeKey)
        val calmerDeterminateAmp = composeTestRule
            .onNodeWithTag("determinate_wavy")
            .fetchSemanticsNode()
            .config
            .getOrNull(HyloWavyAmplitudeKey)

        assertEquals(0f, calmerIndeterminateAmp)
        assertEquals(0f, calmerDeterminateAmp)
    }

    @Test
    fun fabMenu_enforces56dpToggleAnd48dpMenuPillsAndDispatchesActions() {
        var expanded by mutableStateOf(false)
        var newChatClicks = 0
        var pickAgentClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HyloFabMenu(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    toggleTestTag = "fab_toggle",
                    items = listOf(
                        HyloFabMenuAction(
                            label = "New chat",
                            icon = Icons.Rounded.ChatBubbleOutline,
                            testTag = "fab_new_chat",
                            onClick = {
                                newChatClicks++
                                expanded = false
                            },
                        ),
                        HyloFabMenuAction(
                            label = "New chat with agent...",
                            icon = Icons.Rounded.SmartToy,
                            isSecondary = true,
                            testTag = "fab_new_chat_agent",
                            onClick = {
                                pickAgentClicks++
                                expanded = false
                            },
                        ),
                    ),
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("fab_toggle")
            .assertWidthIsAtLeast(56.dp)
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(expanded)

        composeTestRule
            .onNodeWithTag("fab_new_chat")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, newChatClicks)
        assertEquals(false, expanded)

        composeTestRule.onNodeWithTag("fab_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("fab_new_chat_agent")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, pickAgentClicks)
    }

    @Test
    fun floatingComposerBarAndSplitSendButton_enforce48dpTouchTargetsModesAndDropdownActions() {
        var mode by mutableStateOf(HyloSplitSendMode.SEND)
        var enabled by mutableStateOf(false)
        var expanded by mutableStateOf(false)
        var leadClicks = 0
        var undoClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true, amoledBlack = true) {
                HyloFloatingComposerBar(
                    modifier = Modifier.testTag("composer_bar"),
                    topContent = {
                        Text("1 image attached")
                    },
                ) {
                    Text(
                        text = "Ask Iris...\nLine 2\nLine 3",
                        modifier = Modifier.weight(1f),
                    )
                    HyloSplitSendButton(
                        mode = mode,
                        enabled = enabled,
                        expanded = expanded,
                        onLeadClick = { leadClicks++ },
                        onExpandToggle = { expanded = it },
                        dropdownContent = {
                            DropdownMenuItem(
                                text = { Text("Undo last turn") },
                                onClick = {
                                    undoClicks++
                                    expanded = false
                                },
                            )
                        },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("1 image attached").assertExists()
        composeTestRule
            .onNodeWithContentDescription("Send message")
            .assertIsNotEnabled()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.runOnIdle {
            enabled = true
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("Send message")
            .performClick()
        assertEquals(1, leadClicks)

        composeTestRule
            .onNodeWithContentDescription("More send actions")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(expanded)

        composeTestRule.onNodeWithText("Undo last turn").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, undoClicks)

        composeTestRule.runOnIdle {
            mode = HyloSplitSendMode.STEER
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Steer turn").assertExists()

        composeTestRule.runOnIdle {
            mode = HyloSplitSendMode.STOP
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Stop turn").performClick()
        assertEquals(2, leadClicks)
    }
}
