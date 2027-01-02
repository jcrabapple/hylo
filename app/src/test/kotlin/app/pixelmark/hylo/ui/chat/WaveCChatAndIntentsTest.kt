package app.pixelmark.hylo.ui.chat

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.RollbackCheckpoint
import app.pixelmark.hylo.core.protocol.RollbackDiffResult
import app.pixelmark.hylo.core.protocol.RollbackListResult
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.network.NetworkTransitionTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class WaveCChatAndIntentsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun systemIntents_partitionsUniversalFilesImagesRejectsInternalAndParsesConnectLink() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val pdfUri = Uri.parse("content://com.example.docs/file/report.pdf")
        val singlePdf = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
        }
        val parsedPdf = HyloSystemIntents.parseSystemAction(context, singlePdf) as HyloSystemAction.StartNewChat
        assertTrue(parsedPdf.sharedImageUris.isEmpty())
        assertEquals(listOf(pdfUri), parsedPdf.sharedFileUris)

        val imgUri = Uri.parse("content://media/external/images/media/42")
        val csvUri = Uri.parse("content://com.example.docs/file/data.csv")
        val internalUri = Uri.parse("content://${context.packageName}.files/secret.txt")
        val mixed = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(imgUri, csvUri, internalUri))
        }
        val parsedMixed = HyloSystemIntents.parseSystemAction(context, mixed) as HyloSystemAction.StartNewChat
        // Without a ContentResolver MIME stub returning image/*, mixed URIs with type "*/*" route safely as files
        // and the internal package URI must be rejected.
        assertEquals(listOf(imgUri, csvUri), parsedMixed.sharedImageUris + parsedMixed.sharedFileUris)
        assertFalse((parsedMixed.sharedImageUris + parsedMixed.sharedFileUris).contains(internalUri))

        val connectIntent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("hylo://connect?url=https://hermes.example.com")
        }
        val parsedConnect = HyloSystemIntents.parseSystemAction(context, connectIntent) as HyloSystemAction.PairGateway
        assertEquals("https://hermes.example.com", parsedConnect.rawUrl)
        HyloSystemIntents.clearConsumedSystemAction(connectIntent)
        assertNull(HyloSystemIntents.parseSystemAction(context, connectIntent))
    }

    @Test
    fun subagentInspectorSheet_steersLiveSubagentAndOpensChildSession() {
        var steered: Pair<String, String>? = null
        var openedSession: Pair<String, String>? = null
        val task = DelegateSubtaskItem(
            key = "sub-1",
            goal = "Audit API latency",
            subagentId = "sa-1",
            childSessionId = "child-sess-7",
            status = ToolExecutionStatus.RUNNING,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                SubagentInspectorSheet(
                    task = task,
                    onLoadTail = null,
                    onStop = null,
                    onDismiss = {},
                    onSteer = { id, text -> steered = id to text },
                    onOpenChildSession = { sid, title -> openedSession = sid to title },
                )
            }
        }

        composeTestRule.onNodeWithTag("chat_subagent_steer_input").performTextInput("Focus on /api/search")
        composeTestRule.onNodeWithTag("chat_subagent_steer_send").performClick()
        assertEquals("sa-1" to "Focus on /api/search", steered)

        composeTestRule.onNodeWithTag("chat_subagent_open_session").assertIsDisplayed().performClick()
        assertEquals("child-sess-7" to "Audit API latency", openedSession)
    }

    @Test
    fun checkpointsSheet_loadsDiffPreviewAndPassesIncludeUserEdits() {
        var restored: Pair<String, Boolean>? = null
        val rollback = RollbackListResult(
            enabled = true,
            checkpoints = listOf(
                RollbackCheckpoint(hash = "abcdef123456", timestamp = "10:00", message = "Refactor auth"),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                CheckpointsSheet(
                    rollbackState = rollback,
                    isLoading = false,
                    isRestoring = false,
                    isRunning = false,
                    onLoadCheckpointDiff = {
                        RollbackDiffResult(
                            stat = "1 file changed, 1 insertion(+), 1 deletion(-)",
                            diff = "-oldLine\n+newLine",
                        )
                    },
                    onRestoreCheckpoint = { hash, includeEdits -> restored = hash to includeEdits },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Restore").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("chat_checkpoint_diff_preview").assertIsDisplayed()
        composeTestRule.onNodeWithText("+newLine").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chat_checkpoint_include_user_edits").performClick()
        composeTestRule.onNodeWithTag("chat_checkpoint_confirm_restore").performClick()
        assertEquals("abcdef123456" to true, restored)
    }

    @Test
    fun contextBreakdownSheet_passesFocusInstructionToCompact() {
        var capturedFocus: String? = null
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ContextBreakdownSheet(
                    usage = ContextUsageSummary(
                        contextPercent = 72,
                        contextUsedTokens = 72_000L,
                        contextMaxTokens = 100_000L,
                        promptTokens = 60_000L,
                        completionTokens = 12_000L,
                        model = "gemini-4-hydrogen",
                    ),
                    breakdown = null,
                    isLoading = false,
                    isCompacting = false,
                    isRunning = false,
                    onCompactContext = { capturedFocus = it },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("chat_compact_focus_input").performTextInput("Keep API schema decisions")
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_COMPACT_BUTTON).performClick()
        composeTestRule.onNodeWithText("Compact").performClick()
        assertEquals("Keep API schema decisions", capturedFocus)
    }

    @Test
    fun networkTransitionTracker_handlesInitialRecoverySwitchAndDuplicates() {
        val tracker = NetworkTransitionTracker()
        assertNull(tracker.onAvailable(10L)) // initial network ignored
        assertNull(tracker.onAvailable(10L)) // duplicate ignored
        assertEquals(true, tracker.onAvailable(20L)) // Wi-Fi -> 5G handoff
        tracker.onLost(20L)
        assertEquals(false, tracker.onAvailable(20L)) // offline -> online recovery
        assertNull(tracker.onAvailable(20L)) // duplicate ignored
    }
}
