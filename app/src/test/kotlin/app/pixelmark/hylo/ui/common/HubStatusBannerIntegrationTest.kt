package app.pixelmark.hylo.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBannerTestTags
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.ChatsHubScreen
import app.pixelmark.hylo.ui.chat.ChatsHubUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp")
class HubStatusBannerIntegrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun hubNoticeBanner_routesRetryReconnectAndSignInAgainCallbacks() {
        var retryClicks = 0
        var reconnectClicks = 0
        var signInClicks = 0
        var dismissClicks = 0

        val retryNotice = GatewayErrorMapper.map(
            throwable = GatewayNetworkException(GatewayNetworkError.Timeout("GET /api/sessions timed out")),
            fallbackMessage = "Could not load sessions.",
            retryAction = { retryClicks++ },
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HubNoticeBanner(
                    notice = retryNotice,
                    onDismiss = { dismissClicks++ },
                    onReconnect = { reconnectClicks++ },
                    onSignInAgain = { signInClicks++ },
                    modifier = Modifier.testTag(HyloStatusBannerTestTags.ROOT),
                )
            }
        }

        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.ACTION_BUTTON).performClick()
        assertEquals(1, retryClicks)
        assertEquals(0, reconnectClicks)
        assertEquals(0, signInClicks)

        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.DISMISS_BUTTON).performClick()
        assertEquals(1, dismissClicks)
    }

    @Test
    fun hubNoticeBanner_routesReconnectForDisconnectedError() {
        var reconnectClicks = 0
        val offlineNotice = GatewayErrorMapper.map(
            throwable = GatewayNetworkException(GatewayNetworkError.Unreachable("Connection refused")),
            fallbackMessage = "Could not reach gateway.",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HubNoticeBanner(
                    notice = offlineNotice,
                    onDismiss = {},
                    onReconnect = { reconnectClicks++ },
                    onSignInAgain = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Reconnect").assertIsDisplayed().performClick()
        assertEquals(1, reconnectClicks)
    }

    @Test
    fun chatsHubScreen_rendersErrorNoticeWithAssertiveLiveRegionSignInActionAndRedactedDetails() {
        var signInClicks = 0
        var dismissClicks = 0

        val authNotice = GatewayErrorMapper.map(
            throwable = GatewayNetworkException(
                GatewayNetworkError.HttpStatus(
                    statusCode = 401,
                    detail = "Unauthorized: Authorization: Bearer eyJsecret.jwt.token",
                ),
            ),
            fallbackMessage = "Could not refresh chats.",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ChatsHubScreen(
                    uiState = ChatsHubUiState(
                        machineId = "m-1",
                        machineDisplayName = "Dev Host",
                        notice = authNotice,
                    ),
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onToggleShowCronSessions = {},
                    onToggleShowBotSessions = {},
                    onToggleShowOtherProfiles = {},
                    onToggleShowArchivedSessions = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onUnarchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                    onRefresh = {},
                    onDismissStatusNotice = { dismissClicks++ },
                    onReconnect = {},
                    onSignInAgain = { signInClicks++ },
                )
            }
        }

        composeTestRule
            .onNodeWithTag(ChatTestTags.CHATS_STATUS_BANNER)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.LiveRegion,
                    LiveRegionMode.Assertive,
                ),
            )

        composeTestRule.onNodeWithText("Sign in again").assertIsDisplayed().performClick()
        assertEquals(1, signInClicks)

        // Expand technical details and verify Bearer token is redacted
        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.DETAILS_TOGGLE).performClick()
        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.DETAILS_CONTENT).assertIsDisplayed()
        composeTestRule.onNodeWithText("eyJsecret.jwt.token", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("HTTP 401", substring = true).assertIsDisplayed()

        composeTestRule.onNodeWithTag(HyloStatusBannerTestTags.DISMISS_BUTTON).performClick()
        assertEquals(1, dismissClicks)
    }

    @Test
    fun hubNoticeBanner_rendersLongMappedMessageWithoutTruncation() {
        val longMessage = "The Hermes gateway returned a temporary server error while syncing your workspace configuration and active agent sessions. Please wait a moment and try again."
        val notice = HubNotice.error(
            message = longMessage,
            technicalDetails = "HTTP 503: Service Unavailable",
            recoveryAction = HubRecoveryAction.RETRY,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HubNoticeBanner(
                    notice = notice,
                    onDismiss = {},
                    onReconnect = {},
                    onSignInAgain = {},
                    onRetryFallback = {},
                )
            }
        }

        composeTestRule.onNodeWithText(longMessage).assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry").assertIsDisplayed()
    }
}
