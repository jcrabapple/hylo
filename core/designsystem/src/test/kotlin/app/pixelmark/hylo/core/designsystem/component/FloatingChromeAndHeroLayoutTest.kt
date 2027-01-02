package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class FloatingChromeAndHeroLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun floatingChromeInsets_exposesStructuredDefaultsAndProviderValues() {
        assertEquals(0.dp, HyloFloatingChromeInsets.Zero.barHeight)
        assertEquals(0.dp, HyloFloatingChromeInsets.Zero.scrimClearance)
        assertEquals(0.dp, HyloFloatingChromeInsets.Zero.containerBottomPadding)

        val custom = HyloFloatingChromeInsets(barHeight = 76.dp, scrimClearance = 12.dp)
        assertEquals(88.dp, custom.containerBottomPadding)

        var observed: HyloFloatingChromeInsets? = null
        var observedLegacyInset = 0.dp
        composeTestRule.setContent {
            HyloExpressiveTheme {
                CompositionLocalProvider(
                    LocalHyloFloatingChromeInsets provides custom,
                    LocalHyloFloatingBarInset provides custom.containerBottomPadding,
                ) {
                    observed = LocalHyloFloatingChromeInsets.current
                    observedLegacyInset = LocalHyloFloatingBarInset.current
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(custom, observed)
        assertEquals(88.dp, observedLegacyInset)
    }

    @Test
    fun floatingBottomBarWithScrim_rendersAboveGestureAreaAndDispatchesSelection() {
        var selectedIndex by mutableIntStateOf(0)
        val items = listOf(
            HyloNavBarItem(
                key = "chats",
                label = "Chats",
                selectedIcon = Icons.Rounded.ChatBubble,
                unselectedIcon = Icons.Outlined.ChatBubbleOutline,
                testTag = "nav_chats",
            ),
            HyloNavBarItem(
                key = "agents",
                label = "Agents",
                selectedIcon = Icons.Rounded.Hub,
                unselectedIcon = Icons.Outlined.Hub,
                testTag = "nav_agents",
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        HyloFloatingBottomBar(
                            items = items,
                            selectedIndex = selectedIndex,
                            onSelectIndex = { selectedIndex = it },
                            modifier = Modifier.testTag("floating_bar"),
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("floating_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_chats")
            .assertWidthIsAtLeast(HyloMotion.MinimumTouchTarget)
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
        composeTestRule.onNodeWithTag("nav_agents")
            .assertWidthIsAtLeast(HyloMotion.MinimumTouchTarget)
            .assertHeightIsAtLeast(HyloMotion.MinimumTouchTarget)
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals(1, selectedIndex)
    }

    @Test
    fun heroActionBar_compactPhone_placesFullWidthPrimaryAboveBalanced2x2SecondaryGrid() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(
                    modifier = Modifier
                        .width(358.dp)
                        .padding(16.dp),
                ) {
                    HyloHeroActionBar(
                        primaryAction = { modifier ->
                            Button(
                                onClick = {},
                                modifier = modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("hero_primary"),
                            ) {
                                Text("Open Bot Chat")
                            }
                        },
                        secondaryActions = listOf(
                            { modifier ->
                                FilledTonalButton(
                                    onClick = {},
                                    modifier = modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("hero_sec_0"),
                                ) { Text("SOUL.md") }
                            },
                            { modifier ->
                                FilledTonalButton(
                                    onClick = {},
                                    modifier = modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("hero_sec_1"),
                                ) { Text("Guardrails") }
                            },
                            { modifier ->
                                FilledTonalButton(
                                    onClick = {},
                                    modifier = modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("hero_sec_2"),
                                ) { Text("Identity") }
                            },
                            { modifier ->
                                OutlinedButton(
                                    onClick = {},
                                    modifier = modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("hero_sec_3"),
                                ) { Text("Export") }
                            },
                        ),
                    )
                }
            }
        }

        val primary = composeTestRule.onNodeWithTag("hero_primary")
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val s0 = composeTestRule.onNodeWithTag("hero_sec_0")
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val s1 = composeTestRule.onNodeWithTag("hero_sec_1")
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val s2 = composeTestRule.onNodeWithTag("hero_sec_2")
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val s3 = composeTestRule.onNodeWithTag("hero_sec_3")
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot

        // Primary spans the full width of the 2x2 grid below it
        assertTrue(
            "Primary left (${primary.left}) should align with sec_0 left (${s0.left})",
            abs(primary.left - s0.left) <= 1.5f,
        )
        assertTrue(
            "Primary right (${primary.right}) should align with sec_1 right (${s1.right})",
            abs(primary.right - s1.right) <= 1.5f,
        )
        // Row 1 is below primary; Row 2 is below Row 1; zero vertical overlap
        assertTrue(primary.bottom <= s0.top + 0.5f)
        assertTrue(primary.bottom <= s1.top + 0.5f)
        assertTrue(abs(s0.top - s1.top) <= 1.5f)
        assertTrue(s0.right <= s1.left + 0.5f)

        assertTrue(s0.bottom <= s2.top + 0.5f)
        assertTrue(s1.bottom <= s3.top + 0.5f)
        assertTrue(abs(s2.top - s3.top) <= 1.5f)
        assertTrue(s2.right <= s3.left + 0.5f)

        // Balanced equal widths in both secondary rows
        assertTrue(abs(s0.width - s1.width) <= 2f)
        assertTrue(abs(s2.width - s3.width) <= 2f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h844dp")
    fun heroActionBar_wideViewport_flowsHorizontallyInSingleRow() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(modifier = Modifier.width(720.dp)) {
                    HyloHeroActionBar(
                        primaryAction = { modifier ->
                            Button(onClick = {}, modifier = modifier.testTag("wide_primary")) {
                                Text("Open Bot Chat")
                            }
                        },
                        secondaryActions = listOf(
                            { modifier ->
                                FilledTonalButton(onClick = {}, modifier = modifier.testTag("wide_sec_0")) {
                                    Text("SOUL.md")
                                }
                            },
                            { modifier ->
                                FilledTonalButton(onClick = {}, modifier = modifier.testTag("wide_sec_1")) {
                                    Text("Guardrails")
                                }
                            },
                        ),
                    )
                }
            }
        }

        val primary = composeTestRule.onNodeWithTag("wide_primary").fetchSemanticsNode().boundsInRoot
        val s0 = composeTestRule.onNodeWithTag("wide_sec_0").fetchSemanticsNode().boundsInRoot
        val s1 = composeTestRule.onNodeWithTag("wide_sec_1").fetchSemanticsNode().boundsInRoot

        assertTrue(abs(primary.top - s0.top) <= 1.5f)
        assertTrue(abs(s0.top - s1.top) <= 1.5f)
        assertTrue(primary.right <= s0.left + 0.5f)
        assertTrue(s0.right <= s1.left + 0.5f)
    }
}
