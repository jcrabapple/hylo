package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloPullToRefreshBoxTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun refreshingState_exposesSingleMergedTalkBackNodeWithoutDuplicateLabels() {
        var isRefreshing by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text("Roster content")
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Roster content").assertExists()
        composeTestRule.onAllNodesWithContentDescription("Refreshing").assertCountEquals(0)

        composeTestRule.runOnIdle {
            isRefreshing = true
        }
        composeTestRule.waitForIdle()

        val nodes = composeTestRule.onAllNodesWithContentDescription("Refreshing")
        nodes.assertCountEquals(1)

        val semanticsNode = composeTestRule
            .onNodeWithContentDescription("Refreshing")
            .fetchSemanticsNode()
        assertEquals(
            LiveRegionMode.Polite,
            semanticsNode.config.getOrNull(SemanticsProperties.LiveRegion),
        )
        assertEquals(
            ProgressBarRangeInfo.Indeterminate,
            semanticsNode.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo),
        )

        composeTestRule.runOnIdle {
            isRefreshing = false
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithContentDescription("Refreshing").assertCountEquals(0)
    }

    @Test
    fun pullDownGesture_invokesOnRefreshCallback() {
        var refreshCount by mutableIntStateOf(0)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloPullToRefreshBox(
                    isRefreshing = false,
                    onRefresh = { refreshCount++ },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("pull_to_refresh_box"),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("refreshable_list"),
                    ) {
                        items(20) { index ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("Session $index")
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(0, refreshCount)

        composeTestRule.onNodeWithTag("refreshable_list").performTouchInput {
            swipeDown(
                startY = top + 20f,
                endY = bottom - 20f,
                durationMillis = 300L,
            )
        }
        composeTestRule.waitForIdle()

        assertEquals(1, refreshCount)
    }

    @Test
    fun customIndicatorAndContentAlignment_areSupported() {
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloPullToRefreshBox(
                    isRefreshing = true,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                    indicator = {
                        Text(
                            text = "Custom indicator",
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    },
                ) {
                    Text("Centered content")
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Custom indicator").assertExists()
        composeTestRule.onNodeWithText("Centered content").assertExists()
    }

    @Test
    fun calmerMotionAndAllThemes_renderIndicatorWithWcagAaContrast() {
        val configs = listOf(
            Triple(false, false, PaletteSource.Signature),
            Triple(true, false, PaletteSource.Signature),
            Triple(true, true, PaletteSource.Signature),
            Triple(false, false, PaletteSource.AgentSeed(HyloColorTokens.IrisRelay)),
            Triple(true, false, PaletteSource.AgentSeed(HyloColorTokens.IrisRelay)),
            Triple(true, true, PaletteSource.AgentSeed(HyloColorTokens.IrisRelay)),
        )

        var activeIndex by mutableIntStateOf(0)
        var capturedContainerColor = Color.Unspecified
        var capturedIndicatorColor = Color.Unspecified

        composeTestRule.setContent {
            val (darkTheme, amoledBlack, paletteSource) = configs[activeIndex]
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                amoledBlack = amoledBlack,
                paletteSource = paletteSource,
                calmerMotion = true,
                animatePaletteTransition = false,
            ) {
                capturedContainerColor = MaterialTheme.colorScheme.primaryContainer
                capturedIndicatorColor = MaterialTheme.colorScheme.onPrimaryContainer
                HyloPullToRefreshBox(
                    isRefreshing = true,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text("Theme $activeIndex")
                }
            }
        }

        configs.indices.forEach { index ->
            composeTestRule.runOnIdle { activeIndex = index }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithContentDescription("Refreshing").assertExists()
            val ratio = contrastRatio(capturedContainerColor, capturedIndicatorColor)
            assertTrue(
                "Expected >= 4.5:1 contrast for config $index, got $ratio",
                ratio >= 4.5,
            )
        }
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
