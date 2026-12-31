package app.pixelmark.hylo.ui.routines

import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.InboxSortOrder
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.protocol.BrowserRecordedStep
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.core.protocol.CronBlueprintEntry
import app.pixelmark.hylo.core.protocol.CronDeliveryTarget
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CronRunRow
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveryItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.EventTriggerTestResponse
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.KanbanBoardMeta
import app.pixelmark.hylo.core.protocol.KanbanColumnSnapshot
import app.pixelmark.hylo.core.protocol.KanbanTaskDetailResponse
import app.pixelmark.hylo.core.protocol.KanbanTaskLogResponse
import app.pixelmark.hylo.core.protocol.KanbanWorkflowResponse
import app.pixelmark.hylo.ui.common.HubNotice

enum class RoutinesHubTab(val label: String) {
    CRON("Routines"),
    BLUEPRINTS("Blueprints"),
    INBOX("Inbox"),
    KANBAN("Kanban"),
}

enum class RoutineListFilter(val label: String) {
    ALL("All"),
    SCHEDULED("Scheduled"),
    EVENTS("Events"),
}

enum class GatewayInboxFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    ARCHIVED("Archived"),
}

data class GatewayInboxEntry(
    val profileName: String,
    val item: InboxItem,
    val isArchived: Boolean? = null,
)

sealed interface GatewayInboxFeedRow {
    val stableKey: String
    val representative: GatewayInboxEntry

    data class Single(
        val entry: GatewayInboxEntry,
    ) : GatewayInboxFeedRow {
        override val stableKey: String
            get() = "gw_single_${entry.profileName}_${entry.item.sessionId}_${entry.item.deliveredAt}"
        override val representative: GatewayInboxEntry get() = entry
    }

    data class JobGroup(
        val groupId: String,
        val profileName: String,
        val jobKey: String,
        val latest: GatewayInboxEntry,
        val otherRuns: List<GatewayInboxEntry>,
        val unreadCount: Int,
        val isExpanded: Boolean,
    ) : GatewayInboxFeedRow {
        override val stableKey: String get() = "gw_group_$groupId"
        override val representative: GatewayInboxEntry get() = latest
    }
}

private val BOT_DISPLAY_PREFIX_REGEX: Regex = Regex("^\\[bot:[^\\]]+\\]\\s*", RegexOption.IGNORE_CASE)

internal fun stripBotDisplayPrefix(raw: String): String =
    BOT_DISPLAY_PREFIX_REGEX.replace(raw, "").trim()

internal fun groupGatewayInboxEntries(
    entries: List<GatewayInboxEntry>,
    groupByJob: Boolean,
    sortOrder: InboxSortOrder,
    expandedGroupIds: Set<String>,
): List<GatewayInboxFeedRow> {
    if (entries.isEmpty()) return emptyList()
    val newestFirst = entries.sortedWith(
        compareByDescending<GatewayInboxEntry> { it.item.deliveredAt }
            .thenByDescending { it.item.sessionId },
    )
    if (!groupByJob) {
        val ordered = if (sortOrder == InboxSortOrder.OLDEST) newestFirst.reversed() else newestFirst
        return ordered.map { GatewayInboxFeedRow.Single(it) }
    }

    val buckets = LinkedHashMap<String, MutableList<GatewayInboxEntry>>()
    val singles = ArrayList<GatewayInboxEntry>()
    for (entry in newestFirst) {
        val jobKey = entry.item.jobId.trim().ifBlank {
            stripBotDisplayPrefix(entry.item.jobName)
        }.lowercase()
        if (jobKey.isNotEmpty()) {
            val profileKey = entry.profileName.trim().lowercase().ifBlank { "default" }
            buckets.getOrPut("$profileKey:$jobKey") { ArrayList() }.add(entry)
        } else {
            singles.add(entry)
        }
    }

    val rows = ArrayList<GatewayInboxFeedRow>(entries.size)
    singles.forEach { rows.add(GatewayInboxFeedRow.Single(it)) }
    buckets.forEach { (groupId, groupItems) ->
        if (groupItems.size < 2) {
            rows.add(GatewayInboxFeedRow.Single(groupItems.first()))
        } else {
            val latest = groupItems.first()
            rows.add(
                GatewayInboxFeedRow.JobGroup(
                    groupId = groupId,
                    profileName = latest.profileName,
                    jobKey = latest.item.jobId.trim().ifBlank { stripBotDisplayPrefix(latest.item.jobName) },
                    latest = latest,
                    otherRuns = groupItems.drop(1),
                    unreadCount = groupItems.count { it.item.unread && it.isArchived != true },
                    isExpanded = groupId in expandedGroupIds,
                ),
            )
        }
    }

    return if (sortOrder == InboxSortOrder.OLDEST) {
        rows.sortedWith(
            compareBy<GatewayInboxFeedRow> { it.representative.item.deliveredAt }
                .thenBy { it.representative.item.sessionId },
        )
    } else {
        rows.sortedWith(
            compareByDescending<GatewayInboxFeedRow> { it.representative.item.deliveredAt }
                .thenByDescending { it.representative.item.sessionId },
        )
    }
}

data class DraftSkillReviewState(
    val recordingId: String,
    val origin: String,
    val profileName: String,
    val skillName: String,
    val skillCategory: String,
    val skillMarkdown: String,
    val suggestedRoutineName: String,
    val suggestedSchedule: String,
    val suggestedPrompt: String,
    val steps: List<BrowserRecordedStep> = emptyList(),
    val placeholders: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
)

data class PendingCronDraft(
    val name: String,
    val prompt: String,
    val profileName: String = "default",
    val schedule: String = "every 1h",
    val requestId: Long = System.currentTimeMillis(),
)

data class RoutinesUiState(
    val machine: MachineEntity? = null,
    val activeProfileName: String = "default",
    val profiles: List<AgentProfileEntity> = emptyList(),
    val selectedTab: RoutinesHubTab = RoutinesHubTab.CRON,
    val isLoading: Boolean = false,
    val isBusy: Boolean = false,
    val notice: HubNotice? = null,
    // Cron Routines & Event Triggers (Phase 3A)
    val cronJobs: List<CronJobItem> = emptyList(),
    val deliveryTargets: List<CronDeliveryTarget> = emptyList(),
    val selectedJobForRuns: CronJobItem? = null,
    val selectedJobRuns: List<CronRunRow> = emptyList(),
    val isLoadingRuns: Boolean = false,
    val routineFilter: RoutineListFilter = RoutineListFilter.ALL,
    val routineSearchQuery: String = "",
    val routineProfileFilter: String? = null,
    val eventTriggers: List<EventTriggerItem> = emptyList(),
    val eventTriggersUnavailableReason: String? = null,
    val selectedTriggerForDeliveries: EventTriggerItem? = null,
    val selectedTriggerDeliveries: List<EventTriggerDeliveryItem> = emptyList(),
    val isLoadingTriggerDeliveries: Boolean = false,
    val activeTestTrigger: EventTriggerItem? = null,
    val lastTriggerTestResult: EventTriggerTestResponse? = null,
    val revealedTriggerSecret: Pair<String, String?>? = null,
    // Routine notification preferences
    val routineNotificationMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    val routineApprovalsNotificationsEnabled: Boolean = true,
    val routineAlertOverrides: Map<String, RoutineAlertOverride> = emptyMap(),
    // Show-Once Browser Workflow Capture ("Teach Routine", Phase 3B)
    val teachBrowserSessions: List<BrowserSessionDescriptor> = emptyList(),
    val isLoadingTeachSessions: Boolean = false,
    val teachRoutineUnavailableReason: String? = null,
    val activeTeachBrowserSession: BrowserSessionDescriptor? = null,
    val teachGoalHint: String = "",
    val teachTargetProfile: String = "default",
    val isSynthesizingDraftSkill: Boolean = false,
    val activeDraftSkill: DraftSkillReviewState? = null,
    // Saved manual routine templates & cross-tab Cron draft handoff (Phase 3 / B5)
    val savedTemplates: List<SavedRoutineTemplate> = emptyList(),
    val pendingCronDraft: PendingCronDraft? = null,
    // Automation Blueprints
    val blueprints: List<CronBlueprintEntry> = emptyList(),
    val blueprintCategoryFilter: String? = null,
    // Execution Inbox
    val inboxItems: List<InboxItem> = emptyList(),
    val unreadInboxCount: Int = 0,
    val gatewayInboxEntries: List<GatewayInboxEntry> = emptyList(),
    val gatewayInboxFilter: GatewayInboxFilter = GatewayInboxFilter.ALL,
    val gatewayInboxSearchQuery: String = "",
    val gatewayInboxSortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    val gatewayInboxGroupByJob: Boolean = true,
    val gatewayInboxExpandedGroupIds: Set<String> = emptySet(),
    val failedInboxProfiles: List<String> = emptyList(),
    val gatewayInboxStatusMessage: String? = null,
    val canUndoGatewayInboxAction: Boolean = false,
    // Native Kanban Board
    val kanbanBoards: List<KanbanBoardMeta> = emptyList(),
    val activeBoardSlug: String = "default",
    val kanbanWorkflow: KanbanWorkflowResponse? = null,
    val kanbanColumns: List<KanbanColumnSnapshot> = emptyList(),
    val kanbanAssignees: List<String> = emptyList(),
    val kanbanUnavailableReason: String? = null,
    val selectedTaskDetail: KanbanTaskDetailResponse? = null,
    val selectedTaskLog: KanbanTaskLogResponse? = null,
    val isLoadingTaskDetail: Boolean = false,
    val isLoadingTaskLog: Boolean = false,
) {
    val errorMessage: String?
        get() = notice?.takeIf { it.isError }?.message

    val bannerMessage: String?
        get() = notice?.takeIf { !it.isError }?.message

    val blueprintCategories: List<String>
        get() = blueprints
            .map { it.category.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

    val filteredBlueprints: List<CronBlueprintEntry>
        get() = if (blueprintCategoryFilter.isNullOrBlank()) {
            blueprints
        } else {
            blueprints.filter { it.category.equals(blueprintCategoryFilter, ignoreCase = true) }
        }

    val availableRoutineProfiles: List<String>
        get() = buildList {
            cronJobs.forEach { job ->
                val p = job.effectiveProfile.trim()
                if (p.isNotEmpty()) add(p)
            }
            eventTriggers.forEach { trigger ->
                val p = trigger.effectiveProfile.trim()
                if (p.isNotEmpty()) add(p)
            }
        }.distinct().sorted()

    val filteredCronJobs: List<CronJobItem>
        get() {
            val q = routineSearchQuery.trim()
            val prof = routineProfileFilter?.trim()
            return cronJobs.filter { job ->
                val matchesProfile = prof.isNullOrBlank() || job.effectiveProfile.equals(prof, ignoreCase = true)
                val matchesQuery = q.isBlank() ||
                    job.displayTitle.contains(q, ignoreCase = true) ||
                    job.prompt.contains(q, ignoreCase = true) ||
                    job.scheduleDisplay.contains(q, ignoreCase = true) ||
                    job.effectiveProfile.contains(q, ignoreCase = true) ||
                    job.deliverDisplay.contains(q, ignoreCase = true)
                matchesProfile && matchesQuery
            }
        }

    val filteredEventTriggers: List<EventTriggerItem>
        get() {
            val q = routineSearchQuery.trim()
            val prof = routineProfileFilter?.trim()
            return eventTriggers.filter { trigger ->
                val matchesProfile = prof.isNullOrBlank() || trigger.effectiveProfile.equals(prof, ignoreCase = true)
                val matchesQuery = q.isBlank() ||
                    trigger.displayTitle.contains(q, ignoreCase = true) ||
                    trigger.prompt.contains(q, ignoreCase = true) ||
                    trigger.source.contains(q, ignoreCase = true) ||
                    trigger.effectiveProfile.contains(q, ignoreCase = true) ||
                    trigger.deliver.contains(q, ignoreCase = true) ||
                    trigger.filterExpr.summary().contains(q, ignoreCase = true)
                matchesProfile && matchesQuery
            }
        }

    fun allowedTransitionsFor(status: String): List<String> {
        val fromWorkflow = kanbanWorkflow?.manual?.get(status)
        if (!fromWorkflow.isNullOrEmpty()) return fromWorkflow
        return DEFAULT_KANBAN_MOVE_TARGETS.filterNot { it == status }
    }

    fun routineAlertOverrideFor(routineKey: String): RoutineAlertOverride? =
        routineAlertOverrides[routineKey.trim()]

    fun effectiveRoutineBehavior(routineKey: String): RoutineAlertOverride {
        if (routineNotificationMode == RoutineNotificationMode.OFF) return RoutineAlertOverride.SILENT
        return routineAlertOverrideFor(routineKey) ?: when (routineNotificationMode) {
            RoutineNotificationMode.OFF,
            RoutineNotificationMode.SELECTED_ONLY,
            -> RoutineAlertOverride.SILENT
            RoutineNotificationMode.FAILURES_ONLY -> RoutineAlertOverride.FAILURES_ONLY
            RoutineNotificationMode.ALL -> RoutineAlertOverride.ALWAYS
        }
    }

    override fun toString(): String =
        "RoutinesUiState(machineId=${machine?.machineId}, profile=$activeProfileName, tab=$selectedTab, " +
            "hasRevealedTriggerSecret=${revealedTriggerSecret != null}, isLoading=$isLoading, isBusy=$isBusy)"

    companion object {
        val DEFAULT_KANBAN_MOVE_TARGETS = listOf(
            "triage",
            "todo",
            "scheduled",
            "ready",
            "blocked",
            "review",
            "done",
        )
    }
}

object RoutinesTestTags {
    const val ROOT = "routines_hub_root"
    const val TAB_PREFIX = "routines_tab_"
    const val NEW_CRON_BUTTON = "routines_new_cron_button"
    const val REFRESH_BUTTON = "routines_refresh_button"
    const val CRON_CARD_PREFIX = "routines_cron_card_"
    const val CRON_SHEET_NAME = "routines_cron_sheet_name"
    const val CRON_SHEET_SCHEDULE = "routines_cron_sheet_schedule"
    const val CRON_SHEET_PROMPT = "routines_cron_sheet_prompt"
    const val CRON_SHEET_SUBMIT = "routines_cron_sheet_submit"
    const val ROUTINE_FILTER_PREFIX = "routines_filter_"
    const val ROUTINE_ALERTS_POLICY_CHIP = "routines_alerts_policy_chip"
    const val CRON_ALERT_BUTTON_PREFIX = "routines_cron_alert_"
    const val TRIGGER_ALERT_BUTTON_PREFIX = "routines_trigger_alert_"
    const val ROUTINE_SEARCH_INPUT = "routines_search_input"
    const val ROUTINE_PROFILE_FILTER_PREFIX = "routines_profile_filter_"
    const val NEW_TRIGGER_BUTTON = "routines_new_trigger_button"
    const val TRIGGER_CARD_PREFIX = "routines_trigger_card_"
    const val TRIGGER_SHEET_NAME = "routines_trigger_sheet_name"
    const val TRIGGER_SHEET_PROMPT = "routines_trigger_sheet_prompt"
    const val TRIGGER_SHEET_SUBMIT = "routines_trigger_sheet_submit"
    const val TRIGGER_SECRET_DIALOG = "routines_trigger_secret_dialog"
    const val TRIGGER_DELIVERIES_SHEET = "routines_trigger_deliveries_sheet"
    const val TRIGGER_TEST_DIALOG = "routines_trigger_test_dialog"
    const val BLUEPRINT_CARD_PREFIX = "routines_blueprint_card_"
    const val BLUEPRINT_INSTANTIATE_SUBMIT = "routines_blueprint_instantiate_submit"
    const val INBOX_ITEM_PREFIX = "routines_inbox_item_"
    const val KANBAN_NEW_TASK_BUTTON = "routines_kanban_new_task"
    const val KANBAN_NEW_BOARD_BUTTON = "routines_kanban_new_board"
    const val KANBAN_DISPATCH_BUTTON = "routines_kanban_dispatch"
    const val KANBAN_BOARD_CHIP_PREFIX = "routines_kanban_board_"
    const val KANBAN_TASK_CARD_PREFIX = "routines_kanban_task_"
    const val KANBAN_TASK_TITLE_INPUT = "routines_kanban_task_title_input"
    const val KANBAN_TASK_SUBMIT = "routines_kanban_task_submit"
    const val KANBAN_COMMENT_INPUT = "routines_kanban_comment_input"
    const val KANBAN_COMMENT_SEND = "routines_kanban_comment_send"

    // Phase 3B: Teach Routine & Draft Skill Review
    const val TEACH_ROUTINE_BUTTON = "routines_teach_routine_button"
    const val TEACH_LAUNCHER_SHEET = "routines_teach_launcher_sheet"
    const val TEACH_START_URL_INPUT = "routines_teach_start_url_input"
    const val TEACH_GOAL_INPUT = "routines_teach_goal_input"
    const val TEACH_START_SESSION_BUTTON = "routines_teach_start_session_button"
    const val TEACH_ATTACH_SESSION_PREFIX = "routines_teach_attach_"
    const val DRAFT_SKILL_SHEET = "routines_draft_skill_sheet"
    const val DRAFT_SKILL_REDACTION_BANNER = "routines_draft_skill_redactions"
    const val DRAFT_SKILL_STEPS_TOGGLE = "routines_draft_skill_steps_toggle"
    const val DRAFT_SKILL_NAME_INPUT = "routines_draft_skill_name_input"
    const val DRAFT_SKILL_MARKDOWN_INPUT = "routines_draft_skill_markdown_input"
    const val DRAFT_SKILL_ROUTINE_SECTION_TOGGLE = "routines_draft_routine_toggle"
    const val DRAFT_SKILL_SCHEDULE_INPUT = "routines_draft_skill_schedule_input"
    const val DRAFT_SKILL_SAVE_BUTTON = "routines_draft_skill_save_button"
    const val DRAFT_SKILL_SAVE_AND_SCHEDULE_BUTTON = "routines_draft_skill_save_schedule_button"

    // Phase 3 / B5: Save Task as Routine templates
    const val SAVED_TEMPLATES_SECTION = "routines_saved_templates_section"
    const val SAVED_TEMPLATE_CARD_PREFIX = "routines_saved_template_"
    const val SAVED_TEMPLATE_RUN_PREFIX = "routines_saved_template_run_"
    const val SAVED_TEMPLATE_DELETE_PREFIX = "routines_saved_template_delete_"
    const val SAVE_TASK_ROUTINE_SHEET = "routines_save_task_sheet"
    const val SAVE_TASK_REDACTION_BANNER = "routines_save_task_redaction_banner"
    const val SAVE_TASK_NAME_INPUT = "routines_save_task_name_input"
    const val SAVE_TASK_PROMPT_INPUT = "routines_save_task_prompt_input"
    const val SAVE_TASK_SUGGESTION_PREFIX = "routines_save_task_suggestion_"
    const val SAVE_TASK_SAVE_TEMPLATE_BUTTON = "routines_save_task_save_template_button"
    const val SAVE_TASK_SCHEDULE_CRON_BUTTON = "routines_save_task_schedule_cron_button"
    const val RUN_TEMPLATE_SHEET = "routines_run_template_sheet"
    const val RUN_TEMPLATE_VAR_PREFIX = "routines_run_template_var_"
    const val RUN_TEMPLATE_EDIT_BUTTON = "routines_run_template_edit_button"
    const val RUN_TEMPLATE_SEND_BUTTON = "routines_run_template_send_button"
}
