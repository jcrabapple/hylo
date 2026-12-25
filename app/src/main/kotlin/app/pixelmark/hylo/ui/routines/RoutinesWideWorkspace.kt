@file:OptIn(ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CronRunRow
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveryItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.ui.inbox.formatInboxJobRuleBadgeLabel
import app.pixelmark.hylo.ui.inbox.inboxJobRuleBadgeStyle
import app.pixelmark.hylo.ui.inbox.isInboxJobRuleAlertActive
import app.pixelmark.hylo.ui.settings.formatRoutineAlertBadgeLabel
import app.pixelmark.hylo.ui.settings.routineAlertBadgeStyle

// ── Adaptive Breakpoints & Layout Modes ──────────────────────────────────────────────────────────

enum class RoutinesLayoutMode {
    COMPACT,
    TWO_PANE,
    THREE_PANE,
}

fun resolveRoutinesLayoutMode(availableWidthDp: Float): RoutinesLayoutMode = when {
    availableWidthDp < 840f -> RoutinesLayoutMode.COMPACT
    availableWidthDp < 1120f -> RoutinesLayoutMode.TWO_PANE
    else -> RoutinesLayoutMode.THREE_PANE
}

object RoutinesWideTestTags {
    const val TWO_PANE = "routines_wide_two_pane"
    const val THREE_PANE = "routines_wide_three_pane"
    const val DETAIL_PANE = "routines_detail_pane"
    const val RUNS_PANE = "routines_runs_pane"
    const val DETAIL_ACTION_RUN = "routines_detail_action_run"
    const val DETAIL_ACTION_PAUSE_RESUME = "routines_detail_action_pause_resume"
    const val DETAIL_ACTION_ALERTS = "routines_detail_action_alerts"
    const val DETAIL_ACTION_EDIT = "routines_detail_action_edit"
    const val DETAIL_ACTION_STOP = "routines_detail_action_stop"
    const val DETAIL_ACTION_DELETE = "routines_detail_action_delete"
}

// ── Selection Model ──────────────────────────────────────────────────────────────────────────────

internal sealed interface SelectedRoutineItem {
    val identity: String

    data class CronJob(val job: CronJobItem) : SelectedRoutineItem {
        override val identity: String get() = selectedCronIdentity(job)
    }

    data class EventTrigger(val trigger: EventTriggerItem) : SelectedRoutineItem {
        override val identity: String get() = selectedTriggerIdentity(trigger)
    }
}

internal fun selectedCronIdentity(job: CronJobItem): String = "cron:${cronJobIdentity(job)}"

internal fun selectedTriggerIdentity(trigger: EventTriggerItem): String =
    "trigger:${eventTriggerIdentity(trigger)}"

internal fun resolveSelectedRoutine(
    selectedIdentity: String?,
    triggers: List<EventTriggerItem>,
    jobs: List<CronJobItem>,
    autoSelectFirst: Boolean,
): SelectedRoutineItem? {
    if (!selectedIdentity.isNullOrBlank()) {
        triggers.firstOrNull {
            selectedTriggerIdentity(it) == selectedIdentity || eventTriggerIdentity(it) == selectedIdentity
        }?.let { return SelectedRoutineItem.EventTrigger(it) }
        jobs.firstOrNull {
            selectedCronIdentity(it) == selectedIdentity || cronJobIdentity(it) == selectedIdentity
        }?.let { return SelectedRoutineItem.CronJob(it) }
    }
    if (!autoSelectFirst) return null
    triggers.firstOrNull()?.let { return SelectedRoutineItem.EventTrigger(it) }
    jobs.firstOrNull()?.let { return SelectedRoutineItem.CronJob(it) }
    return null
}

// ── Wide Workspace Layout Container ──────────────────────────────────────────────────────────────

@Composable
internal fun RoutinesWideWorkspace(
    layoutMode: RoutinesLayoutMode,
    uiState: RoutinesUiState,
    selectedItem: SelectedRoutineItem?,
    hasActiveFilters: Boolean,
    isEventsFilter: Boolean,
    onClearFilters: () -> Unit,
    onTriggerJob: (CronJobItem) -> Unit,
    onPauseOrResumeJob: (CronJobItem) -> Unit,
    onConfigureAlerts: (routineKey: String) -> Unit,
    onEditJob: (CronJobItem) -> Unit,
    onCancelJob: (CronJobItem) -> Unit,
    onDeleteJob: (CronJobItem) -> Unit,
    onRefreshJobRuns: (CronJobItem) -> Unit,
    onTestTrigger: (EventTriggerItem) -> Unit,
    onPauseOrResumeTrigger: (EventTriggerItem) -> Unit,
    onEditTrigger: (EventTriggerItem) -> Unit,
    onRotateTriggerSecret: (EventTriggerItem) -> Unit,
    onDeleteTrigger: (EventTriggerItem) -> Unit,
    onRefreshTriggerDeliveries: (EventTriggerItem) -> Unit,
    onOpenSession: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    listPane: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    isPairedInbox: Boolean = false,
    findPairedJobRule: ((profileName: String, jobId: String) -> InboxJobRuleEntity?)? = null,
    onConfigureCronAlerts: ((CronJobItem) -> Unit)? = null,
) {
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val machineId = uiState.machine?.machineId.orEmpty()
    val hasMachine = uiState.machine != null

    when (layoutMode) {
        RoutinesLayoutMode.TWO_PANE -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .testTag(RoutinesWideTestTags.TWO_PANE),
            ) {
                listPane(
                    Modifier
                        .width(380.dp)
                        .fillMaxHeight(),
                )
                VerticalDivider(
                    thickness = 1.dp,
                    color = dividerColor,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    if (selectedItem == null) {
                        RoutineEmptyDetailPane(
                            hasFilters = hasActiveFilters,
                            isEventsFilter = isEventsFilter,
                            onClearFilters = onClearFilters,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            when (selectedItem) {
                                is SelectedRoutineItem.CronJob -> {
                                    val job = selectedItem.job
                                    val cronKey = RoutineNotificationKey.cron(job.effectiveProfile, job.id)
                                    val runsMatched = uiState.selectedJobForRuns?.let {
                                        cronJobIdentity(it) == cronJobIdentity(job)
                                    } == true
                                    RoutineDetailPane(
                                        job = job,
                                        profiles = uiState.profiles,
                                        isBusy = uiState.isBusy,
                                        alertOverride = uiState.routineAlertOverrideFor(cronKey),
                                        effectiveAlertBehavior = uiState.effectiveRoutineBehavior(cronKey),
                                        globalAlertMode = uiState.routineNotificationMode,
                                        isPairedInbox = isPairedInbox,
                                        pairedJobRule = if (isPairedInbox) {
                                            findPairedJobRule?.invoke(job.effectiveProfile, job.id)
                                        } else {
                                            null
                                        },
                                        onTrigger = { onTriggerJob(job) },
                                        onPauseOrResume = { onPauseOrResumeJob(job) },
                                        onConfigureAlerts = {
                                            if (onConfigureCronAlerts != null) {
                                                onConfigureCronAlerts(job)
                                            } else {
                                                onConfigureAlerts(cronKey)
                                            }
                                        },
                                        onEdit = { onEditJob(job) },
                                        onCancel = { onCancelJob(job) },
                                        onDelete = { onDeleteJob(job) },
                                        scrollable = false,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = dividerColor,
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    )
                                    RoutineRunsPane(
                                        job = job,
                                        runs = if (runsMatched) uiState.selectedJobRuns else emptyList(),
                                        isLoading = if (runsMatched) uiState.isLoadingRuns else hasMachine,
                                        machineId = machineId,
                                        onOpenSession = { sessionId, title, model ->
                                            onOpenSession(machineId, job.effectiveProfile, sessionId, title, model)
                                        },
                                        onRefresh = { onRefreshJobRuns(job) },
                                        embedded = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }

                                is SelectedRoutineItem.EventTrigger -> {
                                    val trigger = selectedItem.trigger
                                    val triggerKey = RoutineNotificationKey.trigger(trigger.effectiveProfile, trigger.id)
                                    val deliveriesMatched = uiState.selectedTriggerForDeliveries?.let {
                                        eventTriggerIdentity(it) == eventTriggerIdentity(trigger)
                                    } == true
                                    EventTriggerDetailPane(
                                        trigger = trigger,
                                        profiles = uiState.profiles,
                                        isBusy = uiState.isBusy,
                                        alertOverride = uiState.routineAlertOverrideFor(triggerKey),
                                        effectiveAlertBehavior = uiState.effectiveRoutineBehavior(triggerKey),
                                        globalAlertMode = uiState.routineNotificationMode,
                                        onTest = { onTestTrigger(trigger) },
                                        onPauseOrResume = { onPauseOrResumeTrigger(trigger) },
                                        onConfigureAlerts = { onConfigureAlerts(triggerKey) },
                                        onEdit = { onEditTrigger(trigger) },
                                        onRotateSecret = { onRotateTriggerSecret(trigger) },
                                        onDelete = { onDeleteTrigger(trigger) },
                                        scrollable = false,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = dividerColor,
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    )
                                    TriggerDeliveriesPane(
                                        trigger = trigger,
                                        deliveries = if (deliveriesMatched) uiState.selectedTriggerDeliveries else emptyList(),
                                        isLoading = if (deliveriesMatched) uiState.isLoadingTriggerDeliveries else hasMachine,
                                        onOpenSession = { sessionId, title ->
                                            onOpenSession(machineId, trigger.effectiveProfile, sessionId, title, "")
                                        },
                                        onRefresh = { onRefreshTriggerDeliveries(trigger) },
                                        embedded = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp + LocalHyloFloatingBarInset.current))
                        }
                    }
                }
            }
        }

        RoutinesLayoutMode.THREE_PANE -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .testTag(RoutinesWideTestTags.THREE_PANE),
            ) {
                listPane(
                    Modifier
                        .width(340.dp)
                        .fillMaxHeight(),
                )
                VerticalDivider(
                    thickness = 1.dp,
                    color = dividerColor,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    when (selectedItem) {
                        null -> RoutineEmptyDetailPane(
                            hasFilters = hasActiveFilters,
                            isEventsFilter = isEventsFilter,
                            onClearFilters = onClearFilters,
                            modifier = Modifier.fillMaxSize(),
                        )

                        is SelectedRoutineItem.CronJob -> {
                            val job = selectedItem.job
                            val cronKey = RoutineNotificationKey.cron(job.effectiveProfile, job.id)
                            RoutineDetailPane(
                                job = job,
                                profiles = uiState.profiles,
                                isBusy = uiState.isBusy,
                                alertOverride = uiState.routineAlertOverrideFor(cronKey),
                                effectiveAlertBehavior = uiState.effectiveRoutineBehavior(cronKey),
                                globalAlertMode = uiState.routineNotificationMode,
                                isPairedInbox = isPairedInbox,
                                pairedJobRule = if (isPairedInbox) {
                                    findPairedJobRule?.invoke(job.effectiveProfile, job.id)
                                } else {
                                    null
                                },
                                onTrigger = { onTriggerJob(job) },
                                onPauseOrResume = { onPauseOrResumeJob(job) },
                                onConfigureAlerts = {
                                    if (onConfigureCronAlerts != null) {
                                        onConfigureCronAlerts(job)
                                    } else {
                                        onConfigureAlerts(cronKey)
                                    }
                                },
                                onEdit = { onEditJob(job) },
                                onCancel = { onCancelJob(job) },
                                onDelete = { onDeleteJob(job) },
                                scrollable = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        is SelectedRoutineItem.EventTrigger -> {
                            val trigger = selectedItem.trigger
                            val triggerKey = RoutineNotificationKey.trigger(trigger.effectiveProfile, trigger.id)
                            EventTriggerDetailPane(
                                trigger = trigger,
                                profiles = uiState.profiles,
                                isBusy = uiState.isBusy,
                                alertOverride = uiState.routineAlertOverrideFor(triggerKey),
                                effectiveAlertBehavior = uiState.effectiveRoutineBehavior(triggerKey),
                                globalAlertMode = uiState.routineNotificationMode,
                                onTest = { onTestTrigger(trigger) },
                                onPauseOrResume = { onPauseOrResumeTrigger(trigger) },
                                onConfigureAlerts = { onConfigureAlerts(triggerKey) },
                                onEdit = { onEditTrigger(trigger) },
                                onRotateSecret = { onRotateTriggerSecret(trigger) },
                                onDelete = { onDeleteTrigger(trigger) },
                                scrollable = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                VerticalDivider(
                    thickness = 1.dp,
                    color = dividerColor,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    when (selectedItem) {
                        null -> RoutineEmptyRunsPane(
                            isEventsFilter = isEventsFilter,
                            modifier = Modifier.fillMaxSize(),
                        )

                        is SelectedRoutineItem.CronJob -> {
                            val job = selectedItem.job
                            val runsMatched = uiState.selectedJobForRuns?.let {
                                cronJobIdentity(it) == cronJobIdentity(job)
                            } == true
                            RoutineRunsPane(
                                job = job,
                                runs = if (runsMatched) uiState.selectedJobRuns else emptyList(),
                                isLoading = if (runsMatched) uiState.isLoadingRuns else hasMachine,
                                machineId = machineId,
                                onOpenSession = { sessionId, title, model ->
                                    onOpenSession(machineId, job.effectiveProfile, sessionId, title, model)
                                },
                                onRefresh = { onRefreshJobRuns(job) },
                                embedded = false,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        is SelectedRoutineItem.EventTrigger -> {
                            val trigger = selectedItem.trigger
                            val deliveriesMatched = uiState.selectedTriggerForDeliveries?.let {
                                eventTriggerIdentity(it) == eventTriggerIdentity(trigger)
                            } == true
                            TriggerDeliveriesPane(
                                trigger = trigger,
                                deliveries = if (deliveriesMatched) uiState.selectedTriggerDeliveries else emptyList(),
                                isLoading = if (deliveriesMatched) uiState.isLoadingTriggerDeliveries else hasMachine,
                                onOpenSession = { sessionId, title ->
                                    onOpenSession(machineId, trigger.effectiveProfile, sessionId, title, "")
                                },
                                onRefresh = { onRefreshTriggerDeliveries(trigger) },
                                embedded = false,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }

        RoutinesLayoutMode.COMPACT -> {
            listPane(modifier.fillMaxSize())
        }
    }
}

// ── Pane 2: Selected Cron Routine Detail ─────────────────────────────────────────────────────────

@Composable
internal fun RoutineDetailPane(
    job: CronJobItem,
    profiles: List<AgentProfileEntity> = emptyList(),
    isBusy: Boolean = false,
    alertOverride: RoutineAlertOverride? = null,
    effectiveAlertBehavior: RoutineAlertOverride = RoutineAlertOverride.SILENT,
    globalAlertMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    isPairedInbox: Boolean = false,
    pairedJobRule: InboxJobRuleEntity? = null,
    onTrigger: () -> Unit = {},
    onPauseOrResume: () -> Unit = {},
    onConfigureAlerts: () -> Unit = {},
    onEdit: () -> Unit = {},
    onCancel: () -> Unit = {},
    onDelete: () -> Unit = {},
    scrollable: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val isPaused = !job.enabled || job.state.equals("paused", ignoreCase = true)
    val effectiveState = job.state.ifBlank { if (isPaused) "paused" else "scheduled" }
    val stateColor = when (effectiveState.lowercase()) {
        "error" -> MaterialTheme.colorScheme.errorContainer
        "paused" -> MaterialTheme.colorScheme.surfaceContainerHighest
        "completed" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val onStateColor = when (effectiveState.lowercase()) {
        "error" -> MaterialTheme.colorScheme.onErrorContainer
        "paused" -> MaterialTheme.colorScheme.onSurfaceVariant
        "completed" -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val matchingProfile = remember(profiles, job.effectiveProfile) {
        profiles.firstOrNull { it.profileName.equals(job.effectiveProfile, ignoreCase = true) }
    }
    val profileShapeId = AgentShapeId.fromIdOrDefault(
        matchingProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(job.effectiveProfile),
    )
    val profileSeedArgb = matchingProfile?.seedColorArgb
        ?: AgentIdentityDefaults.defaultSeedArgbForProfile(job.effectiveProfile)
    val formattedDelivery = remember(job.deliverDisplay) {
        formatDeliveryTargetLabel(job.deliverDisplay)
    }
    val (alertBg, alertFg, alertIcon) = if (isPairedInbox) {
        inboxJobRuleBadgeStyle(pairedJobRule)
    } else {
        routineAlertBadgeStyle(effectiveAlertBehavior)
    }
    val alertLabel = if (isPairedInbox) {
        formatInboxJobRuleBadgeLabel(pairedJobRule)
    } else {
        formatRoutineAlertBadgeLabel(
            override = alertOverride,
            effective = effectiveAlertBehavior,
            globalMode = globalAlertMode,
        )
    }
    val isAlertActive = if (isPairedInbox) {
        isInboxJobRuleAlertActive(pairedJobRule)
    } else {
        globalAlertMode != RoutineNotificationMode.OFF &&
            effectiveAlertBehavior != RoutineAlertOverride.SILENT
    }
    val attachedSkills = remember(job.skills, job.skill) {
        buildList {
            job.skills.map { it.trim() }.filter { it.isNotEmpty() }.forEach(::add)
            job.skill?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }.distinct()
    }

    val scrollModifier = if (scrollable) {
        Modifier.verticalScroll(rememberScrollState())
    } else {
        Modifier
    }
    val bottomPad = if (scrollable) 20.dp + LocalHyloFloatingBarInset.current else 20.dp

    Column(
        modifier = modifier
            .then(scrollModifier)
            .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = bottomPad)
            .testTag(RoutinesWideTestTags.DETAIL_PANE),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Title & status pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = job.displayTitle,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = HyloShapeTokens.Full,
                color = stateColor,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(onStateColor),
                    )
                    Text(
                        text = formatRoutineStateLabel(effectiveState),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = onStateColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // Schedule chip, profile badge, delivery target, optional config metadata
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = job.scheduleDisplay.ifBlank { "Custom" },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Surface(
                shape = HyloShapeTokens.Small,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    AgentPolygonBadge(
                        shapeId = profileShapeId,
                        monogram = job.effectiveProfile.take(1).uppercase(),
                        visualSize = 16.dp,
                        containerColor = Color(profileSeedArgb).copy(alpha = 0.24f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "@${job.effectiveProfile}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            if (formattedDelivery.isNotBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "→ $formattedDelivery",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }

            job.timezone?.takeIf { it.isNotBlank() }?.let { tz ->
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = tz,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }

            job.model?.takeIf { it.isNotBlank() }?.let { model ->
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = model,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }

            val repeatSpec = job.repeat
            val repeatTotal = repeatSpec?.times
            if (repeatTotal != null) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = "${repeatSpec.completed}/$repeatTotal runs",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // Full action bar with >= 48.dp touch targets
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = {
                    haptics(HyloHapticEvent.TAP)
                    onTrigger()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesWideTestTags.DETAIL_ACTION_RUN),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Run now", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }

            FilledTonalButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onPauseOrResume()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesWideTestTags.DETAIL_ACTION_PAUSE_RESUME),
            ) {
                Icon(
                    imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isPaused) "Resume" else "Pause",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            FilledTonalButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onConfigureAlerts()
                },
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isAlertActive) alertBg else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (isAlertActive) alertFg else MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesWideTestTags.DETAIL_ACTION_ALERTS),
            ) {
                Icon(alertIcon, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Alerts · $alertLabel",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            OutlinedButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onEdit()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesWideTestTags.DETAIL_ACTION_EDIT),
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Edit", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onCancel()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesWideTestTags.DETAIL_ACTION_STOP),
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stop", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onDelete()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(RoutinesWideTestTags.DETAIL_ACTION_DELETE),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Delete", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }
        }

        // Next / Last run timestamps
        val nextFormatted = job.nextRunAt?.takeIf { it.isNotBlank() }?.let { formatRoutineTimestamp(it) }
        val lastFormatted = job.lastRunAt?.takeIf { it.isNotBlank() }?.let { formatRoutineTimestamp(it) }
        if (nextFormatted != null || lastFormatted != null || !job.lastStatus.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Schedule & Execution",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    nextFormatted?.let { ts ->
                        RoutineKeyValueRow(label = "Next run", value = ts, highlightValue = true)
                    }
                    lastFormatted?.let { ts ->
                        RoutineKeyValueRow(label = "Last run", value = ts)
                    }
                    job.lastStatus?.takeIf { it.isNotBlank() }?.let { status ->
                        val suffix = if (job.failureStreak > 0) " (${job.failureStreak} consecutive failures)" else ""
                        RoutineKeyValueRow(label = "Last status", value = "${formatRoutineStateLabel(status)}$suffix")
                    }
                    job.workdir?.takeIf { it.isNotBlank() }?.let { dir ->
                        RoutineKeyValueRow(label = "Working dir", value = dir)
                    }
                }
            }
        }

        // Last error card (full selectable text)
        val combinedError = listOfNotNull(
            job.lastError?.takeIf { it.isNotBlank() },
            job.lastDeliveryError?.takeIf { it.isNotBlank() }?.let { "Delivery error: $it" },
        ).joinToString("\n")
        if (combinedError.isNotBlank()) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Last Error",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        SelectionContainer {
                            Text(
                                text = combinedError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }

        // Full prompt (unclipped & selectable)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Prompt",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = job.prompt.ifBlank { "No prompt configured for this routine." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (job.prompt.isNotBlank()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            }
        }

        if (attachedSkills.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Skills",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    attachedSkills.forEach { skill ->
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = skill,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Pane 2 (Event Trigger Variant): Selected Event Trigger Detail ────────────────────────────────

@Composable
internal fun EventTriggerDetailPane(
    trigger: EventTriggerItem,
    profiles: List<AgentProfileEntity> = emptyList(),
    isBusy: Boolean = false,
    alertOverride: RoutineAlertOverride? = null,
    effectiveAlertBehavior: RoutineAlertOverride = RoutineAlertOverride.SILENT,
    globalAlertMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    onTest: () -> Unit = {},
    onPauseOrResume: () -> Unit = {},
    onConfigureAlerts: () -> Unit = {},
    onEdit: () -> Unit = {},
    onRotateSecret: () -> Unit = {},
    onDelete: () -> Unit = {},
    scrollable: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val matchingProfile = remember(profiles, trigger.effectiveProfile) {
        profiles.firstOrNull { it.profileName.equals(trigger.effectiveProfile, ignoreCase = true) }
    }
    val profileShapeId = AgentShapeId.fromIdOrDefault(
        matchingProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(trigger.effectiveProfile),
    )
    val profileSeedArgb = matchingProfile?.seedColorArgb
        ?: AgentIdentityDefaults.defaultSeedArgbForProfile(trigger.effectiveProfile)
    val formattedDelivery = remember(trigger.deliver) {
        formatDeliveryTargetLabel(trigger.deliver)
    }
    val badgeBg = if (trigger.enabled) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFg = if (trigger.enabled) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val (alertBg, alertFg, alertIcon) = routineAlertBadgeStyle(effectiveAlertBehavior)
    val alertLabel = formatRoutineAlertBadgeLabel(
        override = alertOverride,
        effective = effectiveAlertBehavior,
        globalMode = globalAlertMode,
    )
    val isAlertActive = globalAlertMode != RoutineNotificationMode.OFF &&
        effectiveAlertBehavior != RoutineAlertOverride.SILENT

    val scrollModifier = if (scrollable) {
        Modifier.verticalScroll(rememberScrollState())
    } else {
        Modifier
    }
    val bottomPad = if (scrollable) 20.dp + LocalHyloFloatingBarInset.current else 20.dp

    Column(
        modifier = modifier
            .then(scrollModifier)
            .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = bottomPad)
            .testTag(RoutinesWideTestTags.DETAIL_PANE),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = trigger.displayTitle,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = HyloShapeTokens.Full,
                color = badgeBg,
                contentColor = badgeFg,
            ) {
                Text(
                    text = if (trigger.enabled) trigger.sourceDisplayLabel else "Paused",
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = badgeFg,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    AgentPolygonBadge(
                        shapeId = profileShapeId,
                        monogram = trigger.effectiveProfile.take(1).uppercase(),
                        visualSize = 16.dp,
                        containerColor = Color(profileSeedArgb).copy(alpha = 0.24f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "@${trigger.effectiveProfile}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (formattedDelivery.isNotBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "→ $formattedDelivery",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }

            Surface(
                shape = HyloShapeTokens.Small,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Text(
                    text = "${trigger.runsToday}/${trigger.maxRunsPerDay} today · ${trigger.cooldownSeconds}s cooldown",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onTest()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Test", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }

            FilledTonalButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onPauseOrResume()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = if (trigger.enabled) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (trigger.enabled) "Pause" else "Resume",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            FilledTonalButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onConfigureAlerts()
                },
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isAlertActive) alertBg else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (isAlertActive) alertFg else MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(alertIcon, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Alerts · $alertLabel",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            OutlinedButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onEdit()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Edit", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onRotateSecret()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Rotate secret", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onDelete()
                },
                enabled = !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Delete", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
            }
        }

        // Filter expression & execution status
        Surface(
            shape = HyloShapeTokens.Large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Match Filter",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = trigger.filterExpr.summary(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                trigger.lastTriggeredAt?.takeIf { it.isNotBlank() }?.let { ts ->
                    RoutineKeyValueRow(label = "Last triggered", value = formatRoutineTimestamp(ts))
                }
                trigger.lastStatus?.takeIf { it.isNotBlank() }?.let { st ->
                    RoutineKeyValueRow(label = "Last status", value = st)
                }
            }
        }

        val triggerError = trigger.lastError
        if (!triggerError.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                    )
                    SelectionContainer {
                        Text(
                            text = triggerError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Prompt",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = trigger.prompt.ifBlank { "No prompt configured for this trigger." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (trigger.prompt.isNotBlank()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            }
        }
    }
}

// ── Pane 3: Selected Routine Run History ─────────────────────────────────────────────────────────

@Composable
internal fun RoutineRunsPane(
    job: CronJobItem,
    runs: List<CronRunRow>,
    isLoading: Boolean,
    machineId: String,
    onOpenSession: (sessionId: String, title: String, model: String) -> Unit,
    onRefresh: (() -> Unit)? = null,
    embedded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val floatingInset = LocalHyloFloatingBarInset.current
    Column(
        modifier = modifier
            .padding(
                start = 20.dp,
                top = 16.dp,
                end = 20.dp,
                bottom = if (embedded) 12.dp else 0.dp,
            )
            .testTag(RoutinesWideTestTags.RUNS_PANE),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Run History",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (runs.isNotEmpty()) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = runs.size.toString(),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (onRefresh != null) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh run history",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HyloLoadingIndicator(contentDescription = "Loading runs")
                        Text(
                            text = "Loading run history…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            runs.isEmpty() -> {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = "No recorded runs yet",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Runs will appear here after \"${job.displayTitle}\" executes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            embedded -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    runs.forEach { run ->
                        RoutineRunCard(
                            job = job,
                            run = run,
                            machineId = machineId,
                            onOpenSession = onOpenSession,
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 20.dp + floatingInset),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(runs, key = { idx, run -> cronRunItemKey(job, run, idx) }) { _, run ->
                        RoutineRunCard(
                            job = job,
                            run = run,
                            machineId = machineId,
                            onOpenSession = onOpenSession,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutineRunCard(
    job: CronJobItem,
    run: CronRunRow,
    machineId: String,
    onOpenSession: (sessionId: String, title: String, model: String) -> Unit,
) {
    Surface(
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = run.title?.takeIf { it.isNotBlank() } ?: run.id,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (run.isActive) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "running",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            val metricsLine = remember(run) {
                buildList {
                    if (run.startedAtDisplay.isNotBlank()) {
                        add(formatRoutineTimestamp(run.startedAtDisplay))
                    }
                    if (run.messageCount > 0 || run.toolCallCount > 0) {
                        add("${run.messageCount} msgs, ${run.toolCallCount} tools")
                    }
                    val totalTokens = run.inputTokens + run.outputTokens
                    if (totalTokens > 0) {
                        add("$totalTokens tok")
                    }
                    run.model?.takeIf { it.isNotBlank() }?.let(::add)
                }.joinToString(" · ")
            }
            if (metricsLine.isNotBlank()) {
                Text(
                    text = metricsLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val previewText = run.preview
            if (!previewText.isNullOrBlank()) {
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (run.canOpenInChat && machineId.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        onOpenSession(
                            run.id,
                            run.title?.takeIf { it.isNotBlank() } ?: job.displayTitle,
                            run.model.orEmpty(),
                        )
                    },
                    shape = HyloShapeTokens.Full,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open in Chat", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

// ── Pane 3 (Event Trigger Variant): Trigger Deliveries ───────────────────────────────────────────

@Composable
internal fun TriggerDeliveriesPane(
    trigger: EventTriggerItem,
    deliveries: List<EventTriggerDeliveryItem>,
    isLoading: Boolean,
    onOpenSession: (sessionId: String, title: String) -> Unit,
    onRefresh: (() -> Unit)? = null,
    embedded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val floatingInset = LocalHyloFloatingBarInset.current
    Column(
        modifier = modifier
            .padding(
                start = 20.dp,
                top = 16.dp,
                end = 20.dp,
                bottom = if (embedded) 12.dp else 0.dp,
            )
            .testTag(RoutinesWideTestTags.RUNS_PANE),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Deliveries",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (deliveries.isNotEmpty()) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = deliveries.size.toString(),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (onRefresh != null) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh trigger deliveries",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(contentDescription = "Loading trigger deliveries")
                }
            }

            deliveries.isEmpty() -> {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = "No inbound events yet",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        Text(
                            text = "Events matching \"${trigger.displayTitle}\" will appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            embedded -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    deliveries.forEach { item ->
                        TriggerDeliveryCard(
                            trigger = trigger,
                            item = item,
                            onOpenSession = onOpenSession,
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 20.dp + floatingInset),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        deliveries,
                        key = { idx, item -> eventTriggerDeliveryItemKey(trigger, item, idx) },
                    ) { _, item ->
                        TriggerDeliveryCard(
                            trigger = trigger,
                            item = item,
                            onOpenSession = onOpenSession,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TriggerDeliveryCard(
    trigger: EventTriggerItem,
    item: EventTriggerDeliveryItem,
    onOpenSession: (sessionId: String, title: String) -> Unit,
) {
    val isRejected = item.status in setOf("signature_failed", "rate_limited", "failed")
    Surface(
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isRejected) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                ) {
                    Text(
                        text = item.status.ifBlank { "received" },
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = if (isRejected) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                val receivedAt = item.receivedAt
                if (!receivedAt.isNullOrBlank()) {
                    Text(
                        text = formatRoutineTimestamp(receivedAt),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (item.summary.isNotBlank()) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.reason.isNotBlank()) {
                Text(
                    text = item.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val runSid = item.runSessionId?.trim().orEmpty()
            if (runSid.isNotEmpty()) {
                OutlinedButton(
                    onClick = { onOpenSession(runSid, trigger.displayTitle) },
                    shape = HyloShapeTokens.Full,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open in Chat", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

// ── Shared Empty & Key-Value Helpers ─────────────────────────────────────────────────────────────

@Composable
private fun RoutineKeyValueRow(
    label: String,
    value: String,
    highlightValue: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
            color = if (highlightValue) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun RoutineEmptyDetailPane(
    hasFilters: Boolean,
    isEventsFilter: Boolean,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(24.dp)
            .testTag(RoutinesWideTestTags.DETAIL_PANE),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isEventsFilter) Icons.Rounded.Bolt else Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = when {
                    hasFilters -> "No matching routines selected"
                    isEventsFilter -> "Select an event trigger"
                    else -> "Select a routine to inspect"
                },
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (hasFilters) {
                    "Clear your search or filters to view routines."
                } else {
                    "Full prompt, schedule, controls, and run history will appear here."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (hasFilters) {
                TextButton(
                    onClick = onClearFilters,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Clear filters")
                }
            }
        }
    }
}

@Composable
private fun RoutineEmptyRunsPane(
    isEventsFilter: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(24.dp)
            .testTag(RoutinesWideTestTags.RUNS_PANE),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isEventsFilter) Icons.Rounded.Bolt else Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = if (isEventsFilter) "Deliveries" else "Run History",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (isEventsFilter) {
                    "Inbound deliveries will appear here when a trigger is selected."
                } else {
                    "Execution history will appear here when a routine is selected."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
