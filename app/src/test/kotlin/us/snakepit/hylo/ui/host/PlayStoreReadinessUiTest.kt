package us.snakepit.hylo.ui.host

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import us.snakepit.hylo.BuildConfig
import us.snakepit.hylo.core.designsystem.theme.HyloExpressiveTheme
import us.snakepit.hylo.ui.onboarding.OnboardingContent
import us.snakepit.hylo.ui.onboarding.OnboardingTestTags
import us.snakepit.hylo.ui.onboarding.OnboardingUiState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class PlayStoreReadinessUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aboutHyloSubScreen_displaysVersionPrivacyRepoAndLicensesSheet() {
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                AboutHyloSubScreen(
                    openLinksInApp = true,
                    onBack = {},
                    calmerMotion = true,
                    categoryBackEdge = 0,
                    categoryBackProgress = 0f,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.ABOUT_HYLO_SCREEN).assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithTag(HostControlTestTags.ABOUT_PRIVACY_POLICY_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)

        composeTestRule
            .onNodeWithTag(HostControlTestTags.ABOUT_SOURCE_REPO_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)

        composeTestRule
            .onNodeWithTag(HostControlTestTags.ABOUT_LICENSES_ROW)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(HostControlTestTags.ABOUT_LICENSES_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("Google Sans Flex").assertIsDisplayed()
        composeTestRule.onNodeWithText("JetBrains Mono").assertIsDisplayed()
        composeTestRule.onNodeWithText("Copyright (c) 2026 Jason Crabtree · us.snakepit.hylo").assertIsDisplayed()
        composeTestRule.onNodeWithText("CommonMark Java").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun onboardingContent_displaysPrivacyPolicyLinkWithAccessibleTarget() {
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                OnboardingContent(
                    uiState = OnboardingUiState(),
                    snackbarHostState = androidx.compose.material3.SnackbarHostState(),
                    onUrlChanged = {},
                    onDisplayNameChanged = {},
                    onToggleAdvancedOptions = {},
                    onAllowPrivateCleartextChanged = {},
                    onCheckHost = {},
                    onSelectProvider = {},
                    onCancelPkce = {},
                    onOpenSessionTokenSheet = {},
                    onDismissSessionTokenSheet = {},
                    onSessionTokenChanged = {},
                    onToggleSessionTokenVisibility = {},
                    onVerifySessionToken = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(OnboardingTestTags.PRIVACY_POLICY_LINK)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }
}
