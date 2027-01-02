package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rXA-w360dp-h740dp")
class HyloConnectedButtonGroupLocalizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersExpandedPseudoLocaleLabelsWithoutClippingOrSingleLineTruncation() {
        // ~40% expanded en-XA-style tab labels on a compact 320dp phone width
        val tabs = listOf(
            "[Chats one two]",
            "[Inbox one two]",
            "[Agents one two]",
        )

        composeRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                Box(modifier = Modifier.width(320.dp)) {
                    HyloConnectedButtonGroup(
                        items = tabs,
                        selectedItem = tabs.first(),
                        onSelect = {},
                        labelProvider = { it },
                        itemTestTag = { label -> "seg_${tabs.indexOf(label)}" },
                    )
                }
            }
        }

        tabs.forEachIndexed { index, label ->
            val segmentNode = composeRule.onNodeWithTag("seg_$index")
            segmentNode.assertIsDisplayed()

            val textNode = composeRule.onNodeWithText(label, useUnmergedTree = true)
            textNode.assertIsDisplayed()

            val semanticsNode = textNode.fetchSemanticsNode()
            val layoutResults = mutableListOf<TextLayoutResult>()
            val getTextLayoutResult = semanticsNode.config[SemanticsActions.GetTextLayoutResult]
            val invoked = getTextLayoutResult.action?.invoke(layoutResults) == true
            assertTrue("Expected text layout result for segment $index", invoked && layoutResults.isNotEmpty())

            val layout = layoutResults.first()
            assertTrue("Expected softWrap = true for translation expansion", layout.layoutInput.softWrap)
            assertTrue("Expected maxLines >= 2 instead of forced single-line marquee", layout.layoutInput.maxLines >= 2)
            assertFalse(
                "Expanded en-XA label '$label' should not clip or overflow horizontally",
                layout.didOverflowWidth,
            )
            assertFalse(
                "Expanded en-XA label '$label' should not clip vertically",
                layout.didOverflowHeight,
            )
            assertTrue(
                "Expected text to stay readable across 1-3 wrapped lines",
                layout.lineCount in 1..3,
            )
            assertTrue(
                "Expected SemanticsProperties.Text to retain full label",
                semanticsNode.config[SemanticsProperties.Text].any { it.text == label },
            )
        }
    }
}
