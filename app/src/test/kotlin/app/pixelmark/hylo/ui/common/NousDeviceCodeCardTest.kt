package app.pixelmark.hylo.ui.common

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp")
class NousDeviceCodeCardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun copyButton_copiesToClipboardTogglesConfirmationAndResetsOnCodeChange() {
        var currentCode by mutableStateOf("CODE-1234")
        val copiedCodes = mutableListOf<String>()

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                NousDeviceCodeCard(
                    userCode = currentCode,
                    title = "Approve sign-in in Nous Portal",
                    onOpenBrowser = {},
                    onCancel = {},
                    onCodeCopied = { copiedCodes += it },
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Copy verification code")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("Nous verification code", clipboard.primaryClip?.description?.label?.toString())
        assertEquals("CODE-1234", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(listOf("CODE-1234"), copiedCodes)
        composeTestRule.onNodeWithContentDescription("Copied code").assertIsDisplayed()

        composeTestRule.runOnUiThread {
            currentCode = "CODE-5678"
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("CODE-5678").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Copy verification code").assertIsDisplayed()
    }

    @Test
    fun optionalSubtitleAndLoadingIndicator_respectParameters() {
        var subtitle by mutableStateOf<String?>("Enter this verification code at Nous Portal:")
        var showLoading by mutableStateOf(true)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                NousDeviceCodeCard(
                    userCode = "NOUS-9999",
                    title = "Approve sign-in",
                    subtitle = subtitle,
                    showLoadingIndicator = showLoading,
                    loadingContentDescription = "Waiting for Nous Portal approval",
                    onOpenBrowser = {},
                    onCancel = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Enter this verification code at Nous Portal:").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Waiting for Nous Portal approval").assertIsDisplayed()
        composeTestRule.onNodeWithText("Waiting for approval in Nous Portal...").assertIsDisplayed()

        composeTestRule.runOnUiThread {
            subtitle = null
            showLoading = false
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Enter this verification code at Nous Portal:").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Waiting for Nous Portal approval").assertDoesNotExist()
        composeTestRule.onNodeWithText("Waiting for approval in Nous Portal...").assertDoesNotExist()
    }

    @Test
    fun openBrowserDisabledState_disablesOpenBrowserWhileCancelRemainsEnabled() {
        var openBrowserClicks = 0
        var cancelClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                NousDeviceCodeCard(
                    userCode = "NOUS-0001",
                    title = "Approve Gateway Nous Portal sign-in",
                    openBrowserEnabled = false,
                    onOpenBrowser = { openBrowserClicks++ },
                    onCancel = { cancelClicks++ },
                    openBrowserButtonTestTag = "test_open_browser",
                    cancelButtonTestTag = "test_cancel",
                )
            }
        }

        composeTestRule.onNodeWithTag("test_open_browser")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(48.dp)
        assertEquals(0, openBrowserClicks)

        composeTestRule.onNodeWithTag("test_cancel")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, cancelClicks)
    }

    @Test
    fun customTestTags_attachToCardCodeAndActionButtons() {
        var openBrowserClicks = 0
        var cancelClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                NousDeviceCodeCard(
                    userCode = "TAG-4242",
                    title = "Approve sign-in",
                    onOpenBrowser = { openBrowserClicks++ },
                    onCancel = { cancelClicks++ },
                    modifier = Modifier.testTag("custom_card_tag"),
                    userCodeTestTag = "custom_code_tag",
                    cancelButtonTestTag = "custom_cancel_tag",
                    openBrowserButtonTestTag = "custom_open_browser_tag",
                )
            }
        }

        composeTestRule.onNodeWithTag("custom_card_tag").assertIsDisplayed()
        composeTestRule.onNodeWithTag("custom_code_tag").assertIsDisplayed()

        composeTestRule.onNodeWithTag("custom_open_browser_tag")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, openBrowserClicks)

        composeTestRule.onNodeWithTag("custom_cancel_tag")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, cancelClicks)
    }
}
