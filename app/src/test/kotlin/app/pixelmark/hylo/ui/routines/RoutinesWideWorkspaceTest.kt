package app.pixelmark.hylo.ui.routines

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CronRunRow
import app.pixelmark.hylo.core.protocol.EventTriggerItem

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h900dp")
class RoutinesWideWorkspaceTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun resolveRoutinesLayoutMode_matchesCompactTwoPaneAndThreePaneBreakpoints() {
        assertEquals(RoutinesLayoutMode.COMPACT, resolveRoutinesLayoutMode(360f))
        assertEquals(RoutinesLayoutMode.COMPACT, resolveRoutinesLayoutMode(412f))
        assertEquals(RoutinesLayoutMode.COMPACT, resolveRoutinesLayoutMode(600f))
        assertEquals(RoutinesLayoutMode.COMPACT, resolveRoutinesLayoutMode(839.5f))

        assertEquals(RoutinesLayoutMode.TWO_PANE, resolveRoutinesLayoutMode(840f))
        assertEquals(RoutinesLayoutMode.TWO_PANE, resolveRoutinesLayoutMode(1000f))
        assertEquals(RoutinesLayoutMode.TWO_PANE, resolveRoutinesLayoutMode(1119f))

        assertEquals(RoutinesLayoutMode.THREE_PANE, resolveRoutinesLayoutMode(1120f))
        assertEquals(RoutinesLayoutMode.THREE_PANE, resolveRoutinesLayoutMode(1280f))
    }

    @Test
    fun resolveSelectedRoutine_autoSelectsFirstVisibleAndRecoversWhenFilteredOut() {
        val jobA = CronJobItem(id = "job-a", name = "Morning Brief", profileName = "default")
        val jobB = CronJobItem(id = "job-b", name = "Nightly Audit", profileName = "ops")
        val triggerA = EventTriggerItem(id = "trig-a", name = "PR Opened", profile = "reviewer")

        val firstTrigger = resolveSelectedRoutine(
            selectedIdentity = null,
            triggers = listOf(triggerA),
            jobs = listOf(jobA, jobB),
            autoSelectFirst = true,
        )
        assertEquals(SelectedRoutineItem.EventTrigger(triggerA), firstTrigger)

        val preservedJob = resolveSelectedRoutine(
            selectedIdentity = cronJobIdentity(jobB),
            triggers = listOf(triggerA),
            jobs = listOf(jobA, jobB),
            autoSelectFirst = true,
        )
        assertEquals(SelectedRoutineItem.CronJob(jobB), preservedJob)

        val recoveredAfterFilter = resolveSelectedRoutine(
            selectedIdentity = selectedCronIdentity(jobB),
            triggers = emptyList(),
            jobs = listOf(jobA),
            autoSelectFirst = true,
        )
        assertEquals(SelectedRoutineItem.CronJob(jobA), recoveredAfterFilter)

        val compactNoAutoSelect = resolveSelectedRoutine(
            selectedIdentity = null,
            triggers = emptyList(),
            jobs = listOf(jobA),
            autoSelectFirst = false,
        )
        assertNull(compactNoAutoSelect)
    }

    @Test
    fun routineDetailPane_showsFullPromptErrorAnd48dpActionButtons() {
        val longPrompt = buildString {
            appendLine("Line 1: Collect overnight CI build status across main and release branches.")
            appendLine("Line 2: Compare test duration regressions against the 7-day rolling baseline.")
            appendLine("Line 3: Highlight flaky suites with more than two consecutive retries.")
            appendLine("Line 4: Summarize open security advisories affecting core dependencies.")
            append("Line 5: Deliver an executive bullet summary to the engineering inbox.")
        }
        val job = CronJobItem(
            id = "job-brief",
            name = "Morning Engineering Digest",
            prompt = longPrompt,
            scheduleDisplay = "0 8 * * 1-5",
            enabled = true,
            state = "scheduled",
            deliver = JsonPrimitive("hermes_inbox"),
            profileName = "ops",
            nextRunAt = "2026-12-25T08:00:00Z",
            lastRunAt = "2026-12-24T08:00:00Z",
            lastError = "Upstream webhook returned HTTP 503 during delivery retry.",
        )

        var triggered = false
        var paused = false
        var configuredAlerts = false
        var edited = false
        var stopped = false
        var deleted = false

        composeTestRule.setContent {
            HyloExpressiveTheme {
                RoutineDetailPane(
                    job = job,
                    alertOverride = RoutineAlertOverride.ALWAYS,
                    effectiveAlertBehavior = RoutineAlertOverride.ALWAYS,
                    globalAlertMode = RoutineNotificationMode.SELECTED_ONLY,
                    onTrigger = { triggered = true },
                    onPauseOrResume = { paused = true },
                    onConfigureAlerts = { configuredAlerts = true },
                    onEdit = { edited = true },
                    onCancel = { stopped = true },
                    onDelete = { deleted = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesWideTestTags.DETAIL_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithText("Morning Engineering Digest").assertIsDisplayed()
        composeTestRule.onNodeWithText("0 8 * * 1-5").assertIsDisplayed()
        composeTestRule.onNodeWithText("@ops").assertIsDisplayed()
        composeTestRule.onNodeWithText("→ Inbox").assertIsDisplayed()
        composeTestRule.onNodeWithText(longPrompt).performScrollTo().assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Upstream webhook returned HTTP 503 during delivery retry.")
            .performScrollTo()
            .assertIsDisplayed()

        val actionTags = listOf(
            RoutinesWideTestTags.DETAIL_ACTION_RUN,
            RoutinesWideTestTags.DETAIL_ACTION_PAUSE_RESUME,
            RoutinesWideTestTags.DETAIL_ACTION_ALERTS,
            RoutinesWideTestTags.DETAIL_ACTION_EDIT,
            RoutinesWideTestTags.DETAIL_ACTION_STOP,
            RoutinesWideTestTags.DETAIL_ACTION_DELETE,
        )
        actionTags.forEach { tag ->
            composeTestRule
                .onNodeWithTag(tag)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .performClick()
        }

        assertTrue(triggered)
        assertTrue(paused)
        assertTrue(configuredAlerts)
        assertTrue(edited)
        assertTrue(stopped)
        assertTrue(deleted)
    }

    @Test
    fun routineRunsPane_showsRunMetricsPreviewAndInvokesOpenInChatCallback() {
        val job = CronJobItem(
            id = "job-digest",
            name = "Morning Engineering Digest",
            profileName = "ops",
        )
        val run = CronRunRow(
            id = "sess-run-42",
            source = "cron",
            title = "Digest Run #42",
            preview = "All 14 suites green; zero regressions detected.",
            startedAt = JsonPrimitive("2026-12-24T08:00:00Z"),
            messageCount = 6,
            toolCallCount = 3,
            inputTokens = 1200,
            outputTokens = 450,
            model = "gemini-2.5-pro",
        )

        var openedTriple: Triple<String, String, String>? = null

        composeTestRule.setContent {
            HyloExpressiveTheme {
                RoutineRunsPane(
                    job = job,
                    runs = listOf(run),
                    isLoading = false,
                    machineId = "machine-wide-1",
                    onOpenSession = { sessionId, title, model ->
                        openedTriple = Triple(sessionId, title, model)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesWideTestTags.RUNS_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithText("Digest Run #42").assertIsDisplayed()
        composeTestRule
            .onNodeWithText("All 14 suites green; zero regressions detected.")
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Open in Chat")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(
            Triple("sess-run-42", "Digest Run #42", "gemini-2.5-pro"),
            openedTriple,
        )
    }

    @Test
    fun routinesWideWorkspace_rendersTwoPaneAndThreePaneLayoutsWithDistinctTags() {
        val job = CronJobItem(
            id = "job-wide",
            name = "Weekly Dependency Check",
            prompt = "Check outdated Gradle plugins and open summary.",
            scheduleDisplay = "0 9 * * 1",
            profileName = "default",
        )
        val run = CronRunRow(
            id = "sess-wide-1",
            source = "cron",
            title = "Weekly Run #1",
            preview = "Found 2 patch updates.",
        )
        val uiState = RoutinesUiState(
            machine = MachineEntity(
                machineId = "m-wide",
                displayName = "Workstation",
                baseUrl = "https://hylo.example",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "token",
                allowPrivateCleartext = false,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
            cronJobs = listOf(job),
            selectedJobForRuns = job,
            selectedJobRuns = listOf(run),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                RoutinesWideWorkspace(
                    layoutMode = RoutinesLayoutMode.THREE_PANE,
                    uiState = uiState,
                    selectedItem = SelectedRoutineItem.CronJob(job),
                    hasActiveFilters = false,
                    isEventsFilter = false,
                    onClearFilters = {},
                    onTriggerJob = {},
                    onPauseOrResumeJob = {},
                    onConfigureAlerts = {},
                    onEditJob = {},
                    onCancelJob = {},
                    onDeleteJob = {},
                    onRefreshJobRuns = {},
                    onTestTrigger = {},
                    onPauseOrResumeTrigger = {},
                    onEditTrigger = {},
                    onRotateTriggerSecret = {},
                    onDeleteTrigger = {},
                    onRefreshTriggerDeliveries = {},
                    onOpenSession = { _, _, _, _, _ -> },
                    listPane = { mod ->
                        Box(modifier = mod) {
                            Text("List Pane")
                        }
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesWideTestTags.THREE_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesWideTestTags.DETAIL_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesWideTestTags.RUNS_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithText("Weekly Dependency Check").assertIsDisplayed()
        composeTestRule.onNodeWithText("Weekly Run #1").assertIsDisplayed()
    }

    @Test
    fun routinesWideWorkspace_rendersTwoPaneLayoutWithStackedDetailAndRuns() {
        val job = CronJobItem(
            id = "job-two",
            name = "Hourly Uptime Probe",
            prompt = "Verify gateway health endpoints and report latency spikes.",
            scheduleDisplay = "every 1h",
            profileName = "default",
        )
        val run = CronRunRow(
            id = "sess-two-1",
            source = "cron",
            title = "Probe Run #7",
            preview = "All regions < 45ms.",
        )
        val uiState = RoutinesUiState(
            machine = MachineEntity(
                machineId = "m-two",
                displayName = "Workstation",
                baseUrl = "https://hylo.example",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "token",
                allowPrivateCleartext = false,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
            cronJobs = listOf(job),
            selectedJobForRuns = job,
            selectedJobRuns = listOf(run),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                RoutinesWideWorkspace(
                    layoutMode = RoutinesLayoutMode.TWO_PANE,
                    uiState = uiState,
                    selectedItem = SelectedRoutineItem.CronJob(job),
                    hasActiveFilters = false,
                    isEventsFilter = false,
                    onClearFilters = {},
                    onTriggerJob = {},
                    onPauseOrResumeJob = {},
                    onConfigureAlerts = {},
                    onEditJob = {},
                    onCancelJob = {},
                    onDeleteJob = {},
                    onRefreshJobRuns = {},
                    onTestTrigger = {},
                    onPauseOrResumeTrigger = {},
                    onEditTrigger = {},
                    onRotateTriggerSecret = {},
                    onDeleteTrigger = {},
                    onRefreshTriggerDeliveries = {},
                    onOpenSession = { _, _, _, _, _ -> },
                    listPane = { mod ->
                        Box(modifier = mod) {
                            Text("List Pane")
                        }
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesWideTestTags.TWO_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesWideTestTags.DETAIL_PANE).assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesWideTestTags.RUNS_PANE).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Hourly Uptime Probe").assertIsDisplayed()
        composeTestRule.onNodeWithText("Probe Run #7").performScrollTo().assertIsDisplayed()
    }
}
