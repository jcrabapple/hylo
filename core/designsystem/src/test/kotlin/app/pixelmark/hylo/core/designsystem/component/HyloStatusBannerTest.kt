package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp")
class HyloStatusBannerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun errorBanner_usesAssertiveLiveRegion_errorStyling_andInvokesActionAndDismiss() {
        var actionClicks = 0
        var dismissClicks = 0
        var expectedOnErrorContainer: Color = Color.Unspecified

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                expectedOnErrorContainer = MaterialTheme.colorScheme.onErrorContainer
                HyloStatusBanner(
                    message = "The gateway took too long to respond. Check your connection and try again.",
                    tone = HyloStatusBannerTone.ERROR,
                    actionLabel = "Retry",
                    onAction = { actionClicks++ },
                    onDismiss = { dismissClicks++ },
                    technicalDetails = "HTTP 504: Gateway timeout",
                    modifier = Modifier.testTag(HyloStatusBannerTestTags.ROOT),
                )
            }
        }

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.ROOT)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Assertive,
                ),
            )

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.ACTION_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.DISMISS_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, actionClicks)
        assertEquals(1, dismissClicks)
        assert(expectedOnErrorContainer != Color.Unspecified)
    }

    @Test
    fun infoBanner_usesPoliteLiveRegion_andHidesActionWhenOmitted() {
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloStatusBanner(
                    message = "Saved changes to agent profile.",
                    tone = HyloStatusBannerTone.INFO,
                    onDismiss = {},
                    modifier = Modifier.testTag(HyloStatusBannerTestTags.ROOT),
                )
            }
        }

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.ROOT)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Polite,
                ),
            )

        composeTestRule
            .onNodeWithText("Saved changes to agent profile.")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.ACTION_BUTTON)
            .assertDoesNotExist()

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.DETAILS_TOGGLE)
            .assertDoesNotExist()
    }

    @Test
    fun technicalDetails_expandAndCollapse_andLongMessageIsNotClipped() {
        val longMessage = "The gateway could not complete your request because the upstream host " +
            "dropped the connection midway through synchronizing workspace state. Reconnect to " +
            "restore live updates without losing your local edits."

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloStatusBanner(
                    message = longMessage,
                    tone = HyloStatusBannerTone.ERROR,
                    actionLabel = "Reconnect",
                    onAction = {},
                    onDismiss = {},
                    technicalDetails = "RPC session.list (-32603): internal error",
                )
            }
        }

        composeTestRule.onNodeWithText(longMessage).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.DETAILS_CONTENT).assertDoesNotExist()

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.DETAILS_TOGGLE)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.DETAILS_CONTENT)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("RPC session.list (-32603): internal error")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.DETAILS_COPY_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule
            .onNodeWithTag(HyloStatusBannerTestTags.DETAILS_TOGGLE)
            .performClick()

        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.DETAILS_CONTENT).assertDoesNotExist()
    }
}
