package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloR3DesignSystemHardeningTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun connectedButtonGroup_roleTab_setsSemanticsSelectedProperty() {
        var selected by mutableStateOf("Alpha")

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HyloConnectedButtonGroup(
                    items = listOf("Alpha", "Beta"),
                    selectedItem = selected,
                    onSelect = { selected = it },
                    labelProvider = { it },
                    accessibilityRole = Role.Tab,
                    itemTestTag = { "tab_$it" },
                )
            }
        }

        composeTestRule.waitForIdle()
        val alphaNode = composeTestRule.onNodeWithTag("tab_Alpha").fetchSemanticsNode()
        val betaNode = composeTestRule.onNodeWithTag("tab_Beta").fetchSemanticsNode()
        assertEquals(Role.Tab, alphaNode.config.getOrNull(SemanticsProperties.Role))
        assertEquals(Role.Tab, betaNode.config.getOrNull(SemanticsProperties.Role))
        composeTestRule.onNodeWithTag("tab_Alpha").assertIsSelected()
        composeTestRule.onNodeWithTag("tab_Beta").assertIsNotSelected()

        composeTestRule.runOnIdle { selected = "Beta" }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tab_Alpha").assertIsNotSelected()
        composeTestRule.onNodeWithTag("tab_Beta").assertIsSelected()
    }

    @Test
    fun backdropState_notifySourceRecorded_doesNotMutateStateInDrawAndFlushesTrailingSub16msFrame() {
        composeTestRule.mainClock.autoAdvance = false
        lateinit var state: HyloBackdropState

        composeTestRule.setContent {
            HyloExpressiveTheme {
                state = rememberHyloBackdropState()
            }
        }

        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals(0L, state.overlayDrawTick)

        // First recorded frame during Draw must NOT mutate Compose state synchronously
        state.notifySourceRecorded(nowNanos = 1_000_000_000L)
        assertEquals(
            "notifySourceRecorded must not mutate overlayDrawTick synchronously during Draw",
            0L,
            state.overlayDrawTick,
        )

        // Flushing coroutine processes the first frame outside Draw
        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals(1L, state.overlayDrawTick)

        // Second frame arrives 8ms later (< 16ms at 120Hz) and then scrolling settles
        state.notifySourceRecorded(nowNanos = 1_008_000_000L)
        assertEquals(1L, state.overlayDrawTick)

        // Advancing past the trailing 16ms window must flush the settled frame instead of dropping it
        composeTestRule.mainClock.advanceTimeBy(24L)
        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals(2L, state.overlayDrawTick)
    }
}
