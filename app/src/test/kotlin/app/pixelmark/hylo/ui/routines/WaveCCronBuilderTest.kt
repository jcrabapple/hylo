package app.pixelmark.hylo.ui.routines

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.protocol.CronJobItem
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class WaveCCronBuilderTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun visualCronHelpers_roundTripIntervalDailyWeeklyAndRejectComplex() {
        val interval = VisualCronDraft(CronVisualMode.INTERVAL, intervalAmount = 30, intervalUnit = CronIntervalUnit.MINUTES)
        assertEquals("every 30m", buildVisualCronExpression(interval))
        assertEquals(interval, parseCronToVisual("every 30m"))
        assertEquals("Every 30 minutes", describeScheduleHuman("every 30m"))

        val hourly = VisualCronDraft(CronVisualMode.INTERVAL, intervalAmount = 2, intervalUnit = CronIntervalUnit.HOURS)
        assertEquals("every 2h", buildVisualCronExpression(hourly))
        assertEquals("Every 2 hours", describeScheduleHuman("every 2h"))

        val daily = VisualCronDraft(CronVisualMode.DAILY, hour = 9, minute = 0)
        assertEquals("0 9 * * *", buildVisualCronExpression(daily))
        assertEquals(daily, parseCronToVisual("0 9 * * *"))
        assertEquals("Daily at 09:00", describeScheduleHuman("0 9 * * *"))

        val weekdays = VisualCronDraft(CronVisualMode.WEEKLY, hour = 9, minute = 0, weekdays = setOf(1, 2, 3, 4, 5))
        assertEquals("0 9 * * 1-5", buildVisualCronExpression(weekdays))
        assertEquals(weekdays, parseCronToVisual("0 9 * * 1-5"))
        assertEquals("Mon–Fri at 09:00", describeScheduleHuman("0 9 * * 1-5"))

        val customDays = VisualCronDraft(CronVisualMode.WEEKLY, hour = 8, minute = 30, weekdays = setOf(1, 3, 5))
        assertEquals("30 8 * * 1,3,5", buildVisualCronExpression(customDays))
        assertEquals(customDays, parseCronToVisual("30 8 * * 1,3,5"))
        assertEquals("Mon, Wed, Fri at 08:30", describeScheduleHuman("30 8 * * 1,3,5"))

        assertNull(parseCronToVisual("*/15 9-17 * * 1-5"))
        assertTrue(describeScheduleHuman("*/15 9-17 * * 1-5").contains("Custom cron:"))
    }

    @Test
    fun cronJobEditorSheet_visualControlsProfilePickerAndExistingAdvancedFields() {
        var savedSchedule = ""
        var savedProfile: String? = null
        val profiles = listOf(
            AgentProfileEntity(
                machineId = "m-1",
                profileName = "default",
                displayName = "Default",
                description = "",
                modelName = "gpt-5",
                providerName = "openai",
                seedColorArgb = 0,
                shapeId = "cookie_9",
                isActiveOnHost = true,
                updatedAtEpochMs = 1_000L,
            ),
            AgentProfileEntity(
                machineId = "m-1",
                profileName = "ops",
                displayName = "Ops",
                description = "",
                modelName = "gpt-5",
                providerName = "openai",
                seedColorArgb = 0,
                shapeId = "pill",
                isActiveOnHost = false,
                updatedAtEpochMs = 1_000L,
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                CronJobEditorSheet(
                    existingJob = null,
                    deliveryTargets = listOf("local", "inbox"),
                    availableProfiles = profiles,
                    initialSchedule = "0 9 * * *",
                    initialPrompt = "Run morning digest",
                    isBusy = false,
                    onDismiss = {},
                    onSave = { _, schedule, _, _, _, _, profileOverride ->
                        savedSchedule = schedule
                        savedProfile = profileOverride
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag("cron_schedule_human_preview").assertIsDisplayed()
        composeTestRule.onNodeWithText("Daily at 09:00").assertIsDisplayed()
        composeTestRule.onNodeWithTag("cron_profile_chip_ops").performClick()
        composeTestRule.onNodeWithText("Weekly").performClick()
        composeTestRule.onNodeWithText("Mon–Fri at 09:00").assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesTestTags.CRON_SHEET_SUBMIT).performScrollTo().performClick()

        assertEquals("0 9 * * 1-5", savedSchedule)
        assertEquals("ops", savedProfile)
    }

    @Test
    fun cronJobEditorSheet_existingJobExposesAndPreservesModelAndWorkdir() {
        var savedModel: String? = null
        var savedWorkdir: String? = null
        val existing = CronJobItem(
            id = "job-42",
            name = "Nightly Audit",
            prompt = "Audit logs",
            scheduleDisplay = "0 2 * * *",
            deliver = JsonPrimitive("inbox"),
            model = "openai/gpt-5",
            workdir = "/srv/hermes",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                CronJobEditorSheet(
                    existingJob = existing,
                    deliveryTargets = listOf("local", "inbox"),
                    isBusy = false,
                    onDismiss = {},
                    onSave = { _, _, _, _, model, workdir, _ ->
                        savedModel = model
                        savedWorkdir = workdir
                    },
                )
            }
        }

        composeTestRule.onNodeWithText("openai/gpt-5").performScrollTo().performTextReplacement("anthropic/claude-sonnet")
        composeTestRule.onNodeWithText("/srv/hermes").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesTestTags.CRON_SHEET_SUBMIT).performScrollTo().performClick()

        assertEquals("anthropic/claude-sonnet", savedModel)
        assertEquals("/srv/hermes", savedWorkdir)
    }
}
