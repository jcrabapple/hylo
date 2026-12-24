package app.pixelmark.hylo.ui.routines

import org.junit.Assert.assertEquals
import org.junit.Test
import app.pixelmark.hylo.core.protocol.CronJobItem

class RoutinesAndKanbanPolishTest {

    @Test
    fun partitionDeliveryTargets_deduplicatesInboxAndFormatsChannelsAndTeammates() {
        val (channels, teammates) = partitionDeliveryTargets(
            listOf(
                "local",
                "matrix",
                "slack",
                "hermes_inbox",
                "google_chat",
                "bot-chat:default",
                "bot-chat:qa",
                "bot-chat:coder",
            ),
        )

        assertEquals(
            listOf(
                "local" to "Local",
                "matrix" to "Matrix",
                "slack" to "Slack",
                "hermes_inbox" to "Inbox",
                "google_chat" to "Google Chat",
            ),
            channels,
        )
        assertEquals(
            listOf(
                "bot-chat:default" to "@Default",
                "bot-chat:qa" to "@QA",
                "bot-chat:coder" to "@Coder",
            ),
            teammates,
        )

        val (fallbackChannels, fallbackTeammates) = partitionDeliveryTargets(emptyList())
        assertEquals(listOf("local" to "Local", "inbox" to "Inbox"), fallbackChannels)
        assertEquals(emptyList<Pair<String, String>>(), fallbackTeammates)
    }

    @Test
    fun filterCronJobsByStatus_filtersActivePausedAndErrorsAccurately() {
        val jobs = listOf(
            CronJobItem(id = "j1", enabled = true, state = "scheduled"),
            CronJobItem(id = "j2", enabled = false, state = "paused"),
            CronJobItem(id = "j3", enabled = true, state = "error", lastError = "timeout"),
            CronJobItem(id = "j4", enabled = true, state = "scheduled", lastError = "delivery failed"),
        )

        assertEquals(4, filterCronJobsByStatus(jobs, CronStatusFilter.ALL).size)
        assertEquals(listOf("j1", "j4"), filterCronJobsByStatus(jobs, CronStatusFilter.ACTIVE).map { it.id })
        assertEquals(listOf("j2"), filterCronJobsByStatus(jobs, CronStatusFilter.PAUSED).map { it.id })
        assertEquals(listOf("j3", "j4"), filterCronJobsByStatus(jobs, CronStatusFilter.ERRORS).map { it.id })
    }

    @Test
    fun formatBlueprintCategory_capitalizesLowercaseAndPreservesMixedCase() {
        assertEquals("Daily", formatBlueprintCategory("daily"))
        assertEquals("Weekly", formatBlueprintCategory("weekly"))
        assertEquals("GitHub", formatBlueprintCategory("GitHub"))
    }

    @Test
    fun formatKanbanColumnLabel_usesWorkflowLabelAndTitleCasesFallback() {
        val labels = mapOf("ready" to "Ready", "in_progress" to "In Progress")
        assertEquals("In Progress", formatKanbanColumnLabel("in_progress", labels))
        assertEquals("Needs Review", formatKanbanColumnLabel("needs_review", labels))
        assertEquals("Todo", formatKanbanColumnLabel("todo", emptyMap()))
    }

    @Test
    fun formatDeliveryTargetLabel_humanizesWireValuesForRoutineCards() {
        assertEquals("Inbox: Digest", formatDeliveryTargetLabel("hermes_inbox:digest"))
        assertEquals("Inbox", formatDeliveryTargetLabel("hermes_inbox"))
        assertEquals("Local", formatDeliveryTargetLabel("local"))
        assertEquals("Google Chat", formatDeliveryTargetLabel("google_chat"))
        assertEquals("@Default", formatDeliveryTargetLabel("bot-chat:default"))
    }

    @Test
    fun formatRoutineStateLabel_capitalizesRoutineStatesCleanly() {
        assertEquals("Scheduled", formatRoutineStateLabel("scheduled"))
        assertEquals("Paused", formatRoutineStateLabel("paused"))
        assertEquals("Error", formatRoutineStateLabel("error"))
        assertEquals("Scheduled", formatRoutineStateLabel(" "))
    }
}
