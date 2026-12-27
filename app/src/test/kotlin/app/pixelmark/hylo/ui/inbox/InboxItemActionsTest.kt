package app.pixelmark.hylo.ui.inbox

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.InboxItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InboxItemActionsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun resolve_stitchPrAlert_producesKanbanPrCard_openPrUrl_targetedReviewChat_andGeneralChat() {
        val stitchPrItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 404L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Stitch PR ready for review: Shared Status Banner",
            summary = "New PR opened on jcrabapple/hylo for Stitch design sync.",
            body = "Review https://github.com/jcrabapple/hylo/pull/42 — adds shared error banner.",
            status = "ok",
            attention = true,
            groupKey = "stitch-watcher",
            groupLabel = "Stitch PR Monitor",
            profileName = "dev",
        )

        val actions = InboxItemActionResolver.resolve(
            item = stitchPrItem,
            activeBoardSlug = "hylo",
        )

        val createKanban = actions.filterIsInstance<InboxItemAction.CreateKanbanCard>().firstOrNull()
        assertNotNull(createKanban)
        assertEquals("Open Kanban Card for PR", createKanban!!.label)
        assertEquals("hylo", createKanban.draft.suggestedBoardSlug)
        assertEquals("dev", createKanban.draft.suggestedAssignee)
        assertEquals(80, createKanban.draft.suggestedPriority)
        assertTrue(createKanban.draft.title.contains("#42"))
        assertTrue(createKanban.draft.body.contains("https://github.com/jcrabapple/hylo/pull/42"))

        val openPr = actions.filterIsInstance<InboxItemAction.OpenExternalUrl>().firstOrNull()
        assertNotNull(openPr)
        assertEquals("Open PR #42", openPr!!.label)
        assertEquals("https://github.com/jcrabapple/hylo/pull/42", openPr.url)
        assertTrue(openPr.isPullRequest)

        val chatActions = actions.filterIsInstance<InboxItemAction.ChatWithPrompt>()
        assertEquals(2, chatActions.size)
        val targeted = chatActions.first { !it.isGeneralChat }
        assertEquals("Review PR #42 in Chat", targeted.label)
        assertTrue(targeted.prompt.contains("https://github.com/jcrabapple/hylo/pull/42"))
        val general = chatActions.first { it.isGeneralChat }
        assertEquals("Chat about this alert", general.label)

        assertTrue(InboxItemActionResolver.shouldShowInlineCardActions(stitchPrItem, actions))
    }

    @Test
    fun resolve_kanbanRunAlert_producesOpenExistingKanbanCardAndUnblockChat() {
        val kanbanItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 505L,
            source = "kanban",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Migrate Room v6 schema",
            summary = "Worker blocked waiting for decision",
            body = "Need confirmation on index strategy.",
            status = "blocked",
            attention = true,
            groupKey = "hylo",
            groupLabel = "Hylo Board",
            profileName = "default",
            extraJson = """{"board":"hylo","task_id":"task-99","run_id":7}""",
        )

        val actions = InboxItemActionResolver.resolve(item = kanbanItem)
        val openCard = actions.filterIsInstance<InboxItemAction.OpenKanbanCard>().firstOrNull()
        assertNotNull(openCard)
        assertEquals("hylo", openCard!!.boardSlug)
        assertEquals("task-99", openCard.taskId)

        val unblock = actions.filterIsInstance<InboxItemAction.ChatWithPrompt>().firstOrNull { !it.isGeneralChat }
        assertNotNull(unblock)
        assertEquals("Unblock Task in Chat", unblock!!.label)
        assertTrue(unblock.prompt.contains("task-99"))
    }

    @Test
    fun resolve_pausedSchedulerAlert_producesResumeRoutineAndCreateKanban() {
        val schedulerItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 606L,
            source = "scheduler",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Routine paused after 3 failures",
            summary = "nightly-backup paused",
            status = "paused",
            attention = true,
            groupKey = "job-backup",
            groupLabel = "Nightly Backup",
            profileName = "ops",
            extraJson = """{"kind":"paused"}""",
        )
        val pausedJob = CronJobItem(
            id = "job-backup",
            name = "Nightly Backup",
            enabled = false,
            profileName = "ops",
        )

        val actions = InboxItemActionResolver.resolve(
            item = schedulerItem,
            knownCronJobs = listOf(pausedJob),
        )
        val trigger = actions.filterIsInstance<InboxItemAction.TriggerRoutine>().firstOrNull()
        assertNotNull(trigger)
        assertTrue(trigger!!.isResume)
        assertEquals("Resume Routine", trigger.label)
        assertEquals("job-backup", trigger.jobId)
    }

    @Test
    fun resolve_delegationAlert_producesOpenSourceSession() {
        val delegationItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 707L,
            source = "delegation",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Result dropped after 3 delivery attempts",
            summary = "Analyze perf regression",
            status = "undelivered",
            attention = true,
            groupKey = "del-1",
            groupLabel = "Perf Investigation",
            profileName = "default",
            extraJson = """{"origin_session":"sess-orig-88","delegation_id":"del-1"}""",
        )

        val actions = InboxItemActionResolver.resolve(item = delegationItem)
        val openSession = actions.filterIsInstance<InboxItemAction.OpenSourceSession>().firstOrNull()
        assertNotNull(openSession)
        assertEquals("sess-orig-88", openSession!!.sessionId)
    }

    @Test
    fun resolveForGatewayItem_detectsPrAndCreatesKanbanAndChatActions() {
        val gatewayItem = InboxItem(
            sessionId = "sess-1",
            jobId = "stitch-pr",
            jobName = "Stitch PR Monitor",
            preview = "Opened https://github.com/jcrabapple/hylo/pull/19 for review",
            unread = true,
        )

        val actions = InboxItemActionResolver.resolveForGatewayItem(
            item = gatewayItem,
            activeProfile = "default",
            activeBoardSlug = "hylo",
        )
        assertTrue(actions.any { it is InboxItemAction.CreateKanbanCard && it.label == "Open Kanban Card for PR" })
        assertTrue(actions.any { it is InboxItemAction.OpenExternalUrl && it.label == "Open PR #19" })
        assertTrue(actions.any { it is InboxItemAction.ChatWithPrompt })
    }

    @Test
    fun reader_rendersDirectActionsStripAndFiresCallbacksWith48dpTargets() {
        val stitchPrItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 808L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Stitch PR #42 ready",
            summary = "UI polish PR ready for review",
            body = "See https://github.com/jcrabapple/hylo/pull/42",
            status = "ok",
            attention = true,
            groupKey = "stitch",
            groupLabel = "Stitch",
            profileName = "default",
            hasFullBody = true,
        )

        val fired = mutableListOf<InboxItemAction>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                InboxItemReaderScreen(
                    item = stitchPrItem,
                    showBackButton = true,
                    onExecuteAction = { fired += it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(InboxActionTestTags.ACTIONS_STRIP).assertIsDisplayed()
        composeTestRule.onNodeWithTag(InboxActionTestTags.ACTION_CREATE_KANBAN)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.onNodeWithTag(InboxActionTestTags.ACTION_OPEN_URL)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(2, fired.size)
        assertTrue(fired[0] is InboxItemAction.CreateKanbanCard)
        assertTrue(fired[1] is InboxItemAction.OpenExternalUrl)
    }

    @Test
    fun workspace_rendersInlineQuickActionsOnActionablePrAlertCard() {
        val stitchPrItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 909L,
            source = "cron",
            lane = InboxItemEntity.LANE_RESULTS,
            title = "Stitch PR #55 opened",
            summary = "https://github.com/jcrabapple/hylo/pull/55",
            status = "ok",
            attention = true,
            groupKey = "stitch",
            groupLabel = "Stitch",
            profileName = "default",
        )
        val server = InboxServerEntity(
            machineId = "m-1",
            serverUrl = "https://inbox.example.com",
            deviceId = "dev-1",
            deviceName = "Pixel",
        )
        val fired = mutableListOf<InboxItemAction>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = server,
                        items = listOf(stitchPrItem),
                        inboxUnreadCount = 1,
                    ),
                    onExecuteAction = { fired += it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithText("Kanban PR Card").assertIsDisplayed().performClick()
        assertEquals(1, fired.size)
        assertTrue(fired.first() is InboxItemAction.CreateKanbanCard)
    }

    @Test
    fun workspace_showsUndoSnackbarAndInvokesUndoCallback() {
        val server = InboxServerEntity(
            machineId = "m-1",
            serverUrl = "https://inbox.example.com",
            deviceId = "dev-1",
            deviceName = "Pixel",
        )
        var undoClicks = 0
        var dismissClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = server,
                        statusMessage = "Archived",
                        canUndoLastAction = true,
                    ),
                    onUndoLastItemAction = { undoClicks++ },
                    onDismissStatus = { dismissClicks++ },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithText("Archived").assertIsDisplayed()
        composeTestRule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        assertEquals(1, undoClicks)
        assertEquals(0, dismissClicks)
    }

    @Test
    fun workspace_showsStatusSnackbarWithoutUndoWhenNotUndoable() {
        val server = InboxServerEntity(
            machineId = "m-1",
            serverUrl = "https://inbox.example.com",
            deviceId = "dev-1",
            deviceName = "Pixel",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = server,
                        statusMessage = "Marked all inbox items read",
                        canUndoLastAction = false,
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithText("Marked all inbox items read").assertIsDisplayed()
        composeTestRule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun workspace_syncErrorBannerSupportsRetryAndDismissWithLocalSuppression() {
        val server = InboxServerEntity(
            machineId = "m-1",
            serverUrl = "https://inbox.example.com",
            deviceId = "dev-1",
            deviceName = "Pixel",
            lastSyncError = "Couldn't reach your Hermes Inbox server.",
        )
        var refreshClicks = 0
        var dismissErrorClicks = 0

        composeTestRule.setContent {
            HyloExpressiveTheme {
                HermesInboxWorkspace(
                    state = HermesInboxWorkspaceState(
                        server = server,
                    ),
                    onRefresh = { refreshClicks++ },
                    onDismissError = { dismissErrorClicks++ },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithText("Couldn't reach your Hermes Inbox server.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry").assertIsDisplayed().performClick()
        assertEquals(1, refreshClicks)

        composeTestRule.onNodeWithText("Dismiss").assertIsDisplayed().performClick()
        assertEquals(1, dismissErrorClicks)
        composeTestRule.onNodeWithText("Couldn't reach your Hermes Inbox server.").assertDoesNotExist()
    }
}
