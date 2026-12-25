@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.ui.chat.LiveBrowserSheet
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.ui.settings.RoutineAlertOverrideSheet
import app.pixelmark.hylo.ui.settings.RoutineGlobalPolicySheet
import app.pixelmark.hylo.ui.settings.formatRoutineAlertBadgeLabel
import app.pixelmark.hylo.ui.settings.routineAlertBadgeStyle
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloGroupedRowContainer
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.CronBlueprintEntry
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CronRunRow
import app.pixelmark.hylo.core.protocol.EventTriggerDeliveryItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.ui.inbox.HermesInboxRepository
import app.pixelmark.hylo.ui.inbox.formatInboxJobRuleBadgeLabel
import app.pixelmark.hylo.ui.inbox.inboxJobRuleBadgeStyle
import app.pixelmark.hylo.ui.inbox.isInboxJobRuleAlertActive
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// ── Cron Routines Tab ────────────────────────────────────────────────────────────────────────────

@Composable
internal fun CronRoutinesPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier,
    onLaunchTemplatePrompt: (profileName: String, prompt: String, sendImmediately: Boolean) -> Unit = { _, _, _ -> },
    isPairedInbox: Boolean = false,
    isPairedInboxGlobalMuted: Boolean = false,
    findPairedJobRule: ((profileName: String, jobId: String) -> InboxJobRuleEntity?)? = null,
    onOpenPairedJobRule: ((CronJobItem) -> Unit)? = null,
    onOpenPairedInboxRules: (() -> Unit)? = null,
) {
    var isCreateSheetOpen by rememberSaveable { mutableStateOf(false) }
    var runningTemplate by remember { mutableStateOf<SavedRoutineTemplate?>(null) }
    var editingJobKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteJobKey by rememberSaveable { mutableStateOf<String?>(null) }
    var isCreateTriggerOpen by rememberSaveable { mutableStateOf(false) }
    var editingTriggerKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteTriggerKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showAlertsPolicySheet by rememberSaveable { mutableStateOf(false) }
    var showTeachLauncherSheet by rememberSaveable { mutableStateOf(false) }
    var alertSheetRoutineKey by rememberSaveable { mutableStateOf<String?>(null) }
    var cronStatusFilterName by rememberSaveable { mutableStateOf(CronStatusFilter.ALL.name) }
    var selectedRoutineIdentity by rememberSaveable { mutableStateOf<String?>(null) }
    val cronStatusFilter = CronStatusFilter.entries.firstOrNull { it.name == cronStatusFilterName }
        ?: CronStatusFilter.ALL
    val editingJob = editingJobKey?.let { key ->
        uiState.cronJobs.firstOrNull { cronJobIdentity(it) == key }
    }
    val pendingDeleteJob = pendingDeleteJobKey?.let { key ->
        uiState.cronJobs.firstOrNull { cronJobIdentity(it) == key }
    }
    val editingTrigger = editingTriggerKey?.let { key ->
        uiState.eventTriggers.firstOrNull { eventTriggerIdentity(it) == key }
    }
    val pendingDeleteTrigger = pendingDeleteTriggerKey?.let { key ->
        uiState.eventTriggers.firstOrNull { eventTriggerIdentity(it) == key }
    }
    val alertSheetTarget: Triple<String, String, String>? = alertSheetRoutineKey?.let { routineKey ->
        val job = uiState.cronJobs.firstOrNull {
            RoutineNotificationKey.cron(it.effectiveProfile, it.id) == routineKey
        }
        val trigger = uiState.eventTriggers.firstOrNull {
            RoutineNotificationKey.trigger(it.effectiveProfile, it.id) == routineKey
        }
        Triple(
            routineKey,
            job?.displayTitle ?: trigger?.displayTitle ?: routineKey,
            job?.effectiveProfile ?: trigger?.effectiveProfile ?: "",
        )
    }

    val triggersSupported = uiState.eventTriggersUnavailableReason == null
    val showEventsSection = (uiState.routineFilter == RoutineListFilter.ALL ||
        uiState.routineFilter == RoutineListFilter.EVENTS) && triggersSupported
    val showCronSection = uiState.routineFilter == RoutineListFilter.ALL ||
        uiState.routineFilter == RoutineListFilter.SCHEDULED
    val filteredTriggers = if (showEventsSection) uiState.filteredEventTriggers else emptyList()
    val filteredJobs = if (showCronSection) {
        filterCronJobsByStatus(uiState.filteredCronJobs, cronStatusFilter)
    } else {
        emptyList()
    }
    val totalAllItems = uiState.cronJobs.size + uiState.eventTriggers.size
    val activeCronCount = remember(uiState.cronJobs) {
        uiState.cronJobs.count {
            it.enabled && !it.state.equals("paused", ignoreCase = true) && !it.state.equals("error", ignoreCase = true)
        }
    }
    val pausedCronCount = remember(uiState.cronJobs) {
        uiState.cronJobs.count {
            !it.enabled || it.state.equals("paused", ignoreCase = true)
        }
    }
    val errorCronCount = remember(uiState.cronJobs) {
        uiState.cronJobs.count {
            it.state.equals("error", ignoreCase = true) || !it.lastError.isNullOrBlank()
        }
    }
    val profileCounts = remember(uiState.cronJobs, uiState.eventTriggers) {
        buildMap<String, Int> {
            uiState.cronJobs.forEach { job ->
                val p = job.effectiveProfile.trim()
                if (p.isNotEmpty()) put(p, (get(p) ?: 0) + 1)
            }
            uiState.eventTriggers.forEach { trigger ->
                val p = trigger.effectiveProfile.trim()
                if (p.isNotEmpty()) put(p, (get(p) ?: 0) + 1)
            }
        }
    }
    val hasActiveFilters = uiState.routineSearchQuery.isNotBlank() ||
        uiState.routineProfileFilter != null ||
        (showCronSection && cronStatusFilter != CronStatusFilter.ALL)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val layoutMode = resolveRoutinesLayoutMode(maxWidth.value)
        val isWideMode = layoutMode != RoutinesLayoutMode.COMPACT
        val resolvedSelection = remember(selectedRoutineIdentity, filteredTriggers, filteredJobs, isWideMode) {
            resolveSelectedRoutine(
                selectedIdentity = selectedRoutineIdentity,
                triggers = filteredTriggers,
                jobs = filteredJobs,
                autoSelectFirst = isWideMode,
            )
        }

        var wasWideMode by remember { mutableStateOf(isWideMode) }
        LaunchedEffect(isWideMode) {
            if (wasWideMode && !isWideMode) {
                if (uiState.selectedJobForRuns != null) viewModel.closeCronJobRuns()
                if (uiState.selectedTriggerForDeliveries != null) viewModel.dismissTriggerDeliveries()
            }
            wasWideMode = isWideMode
        }

        LaunchedEffect(isWideMode, resolvedSelection?.identity) {
            if (!isWideMode) return@LaunchedEffect
            if (selectedRoutineIdentity != resolvedSelection?.identity) {
                selectedRoutineIdentity = resolvedSelection?.identity
            }
            when (val current = resolvedSelection) {
                is SelectedRoutineItem.CronJob -> {
                    val alreadyLoaded = uiState.selectedJobForRuns?.let {
                        cronJobIdentity(it) == cronJobIdentity(current.job)
                    } == true
                    if (!alreadyLoaded) {
                        viewModel.openCronJobRuns(current.job)
                    }
                }

                is SelectedRoutineItem.EventTrigger -> {
                    val alreadyLoaded = uiState.selectedTriggerForDeliveries?.let {
                        eventTriggerIdentity(it) == eventTriggerIdentity(current.trigger)
                    } == true
                    if (!alreadyLoaded) {
                        viewModel.openTriggerDeliveries(current.trigger)
                    }
                }

                null -> Unit
            }
        }

        val listPaneContent: @Composable (Modifier) -> Unit = { paneModifier ->
            PullToRefreshBox(
                isRefreshing = uiState.isLoading,
                onRefresh = viewModel::refreshCurrentTab,
                modifier = paneModifier,
            ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 6.dp,
                end = 16.dp,
                bottom = 12.dp + LocalHyloFloatingBarInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item(key = "cron_header_actions") {
                val haptics = rememberHyloHaptics()
                val headerCount = when (uiState.routineFilter) {
                    RoutineListFilter.EVENTS -> filteredTriggers.size
                    RoutineListFilter.SCHEDULED -> filteredJobs.size
                    RoutineListFilter.ALL -> filteredJobs.size + filteredTriggers.size
                }
                val headerTitle = when (uiState.routineFilter) {
                    RoutineListFilter.EVENTS -> "$headerCount ${if (headerCount == 1) "Trigger" else "Triggers"}"
                    else -> "$headerCount ${if (headerCount == 1) "Routine" else "Routines"}"
                }
                val headerSubtitle = when {
                    uiState.routineFilter == RoutineListFilter.EVENTS -> {
                        val activeTriggers = uiState.eventTriggers.count { it.enabled }
                        val pausedTriggers = uiState.eventTriggers.size - activeTriggers
                        if (uiState.eventTriggers.isEmpty()) {
                            "Webhooks & event monitors"
                        } else {
                            buildList {
                                add("$activeTriggers active")
                                if (pausedTriggers > 0) add("$pausedTriggers paused")
                            }.joinToString(" · ")
                        }
                    }

                    uiState.cronJobs.isEmpty() && uiState.eventTriggers.isEmpty() ->
                        "Automations across your profiles"

                    else -> buildList {
                        add("$activeCronCount active")
                        if (pausedCronCount > 0) add("$pausedCronCount paused")
                        if (errorCronCount > 0) add("$errorCronCount errors")
                    }.joinToString(" · ")
                }

                val enabledOverrideCount = uiState.routineAlertOverrides.values.count {
                    it == RoutineAlertOverride.ALWAYS || it == RoutineAlertOverride.FAILURES_ONLY
                }
                val alertsActive = if (isPairedInbox) {
                    !isPairedInboxGlobalMuted
                } else {
                    when (uiState.routineNotificationMode) {
                        RoutineNotificationMode.OFF -> false
                        RoutineNotificationMode.SELECTED_ONLY -> enabledOverrideCount > 0
                        RoutineNotificationMode.FAILURES_ONLY,
                        RoutineNotificationMode.ALL,
                        -> true
                    }
                }
                val alertsChipLabel = if (isPairedInbox) {
                    if (isPairedInboxGlobalMuted) "Hermes Inbox: Muted" else "Hermes Inbox Rules"
                } else {
                    when (uiState.routineNotificationMode) {
                        RoutineNotificationMode.OFF -> "Alerts: Off"
                        RoutineNotificationMode.SELECTED_ONLY ->
                            if (enabledOverrideCount > 0) "Alerts: Selected ($enabledOverrideCount)" else "Alerts: Silent"
                        RoutineNotificationMode.FAILURES_ONLY -> "Alerts: Failures"
                        RoutineNotificationMode.ALL -> "Alerts: All"
                    }
                }
                val alertsChipIcon = if (alertsActive) {
                    Icons.Rounded.NotificationsActive
                } else {
                    Icons.Rounded.NotificationsOff
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 7.dp),
                ) {
                    val showTeachLabel = maxWidth >= 350.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = headerSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (errorCronCount > 0 && uiState.routineFilter != RoutineListFilter.EVENTS) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (isPairedInbox && onOpenPairedInboxRules != null) {
                                        onOpenPairedInboxRules()
                                    } else {
                                        showAlertsPolicySheet = true
                                    }
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (alertsActive) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (alertsActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                ),
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(RoutinesTestTags.ROUTINE_ALERTS_POLICY_CHIP),
                            ) {
                                Icon(
                                    imageVector = alertsChipIcon,
                                    contentDescription = alertsChipLabel,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            if (showTeachLabel) {
                                FilledTonalButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        viewModel.loadTeachBrowserSessions()
                                        showTeachLauncherSheet = true
                                    },
                                    shape = HyloShapeTokens.Full,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(RoutinesTestTags.TEACH_ROUTINE_BUTTON),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FiberManualRecord,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(10.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Teach",
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            } else {
                                FilledTonalIconButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        viewModel.loadTeachBrowserSessions()
                                        showTeachLauncherSheet = true
                                    },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        )
                                        .testTag(RoutinesTestTags.TEACH_ROUTINE_BUTTON),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FiberManualRecord,
                                        contentDescription = "Teach Routine",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }

                            if (uiState.routineFilter == RoutineListFilter.EVENTS && triggersSupported) {
                                Button(
                                    onClick = {
                                        haptics(HyloHapticEvent.TAP)
                                        isCreateTriggerOpen = true
                                    },
                                    shape = HyloShapeTokens.Full,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(RoutinesTestTags.NEW_TRIGGER_BUTTON),
                                ) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Trigger", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        haptics(HyloHapticEvent.TAP)
                                        isCreateSheetOpen = true
                                    },
                                    shape = HyloShapeTokens.Full,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(RoutinesTestTags.NEW_CRON_BUTTON),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            if (totalAllItems >= 2 || uiState.routineSearchQuery.isNotBlank()) {
                item(key = "routine_search_bar") {
                    RoutinesSearchPill(
                        query = uiState.routineSearchQuery,
                        onQueryChange = viewModel::setRoutineSearchQuery,
                        onClear = { viewModel.setRoutineSearchQuery("") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 5.dp),
                    )
                }
            }

            item(key = "routine_filters_bar") {
                val haptics = rememberHyloHaptics()
                val primaryFilters = if (triggersSupported) {
                    RoutineListFilter.entries
                } else {
                    listOf(RoutineListFilter.ALL, RoutineListFilter.EVENTS)
                }
                val selectedPrimaryFilter = primaryFilters.firstOrNull { it == uiState.routineFilter }
                    ?: RoutineListFilter.ALL
                val scopeChipColors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                val refineChipColors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                val errorChipColors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    labelColor = MaterialTheme.colorScheme.onErrorContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                )
                var profileMenuExpanded by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    primaryFilters.forEach { filter ->
                        val isSelected = selectedPrimaryFilter == filter
                        val countSuffix = when (filter) {
                            RoutineListFilter.ALL -> if (totalAllItems > 0) " ($totalAllItems)" else ""
                            RoutineListFilter.SCHEDULED -> if (uiState.cronJobs.isNotEmpty()) " (${uiState.cronJobs.size})" else ""
                            RoutineListFilter.EVENTS -> if (uiState.eventTriggers.isNotEmpty()) " (${uiState.eventTriggers.size})" else ""
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                viewModel.setRoutineFilter(filter)
                                if (filter == RoutineListFilter.ALL) {
                                    cronStatusFilterName = CronStatusFilter.ALL.name
                                }
                            },
                            shape = HyloShapeTokens.Full,
                            colors = scopeChipColors,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                selectedBorderColor = Color.Transparent,
                            ),
                            label = {
                                Text(
                                    text = "${filter.label}$countSuffix",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${RoutinesTestTags.ROUTINE_FILTER_PREFIX}${filter.name}"),
                        )
                    }

                    val hasProfileFilter = uiState.availableRoutineProfiles.size > 1
                    val hasStatusFilters = showCronSection && uiState.cronJobs.size >= 2
                    if (hasProfileFilter || hasStatusFilters) {
                        VerticalDivider(
                            modifier = Modifier
                                .height(20.dp)
                                .padding(horizontal = 2.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }

                    if (hasProfileFilter) {
                        val isProfileSelected = uiState.routineProfileFilter != null
                        Box {
                            FilterChip(
                                selected = isProfileSelected,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    profileMenuExpanded = true
                                },
                                shape = HyloShapeTokens.Full,
                                colors = refineChipColors,
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isProfileSelected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    selectedBorderColor = Color.Transparent,
                                ),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = uiState.routineProfileFilter?.let { "@$it" } ?: "Profiles",
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                            HyloSegmentedDropdownMenu(
                                expanded = profileMenuExpanded,
                                onDismissRequest = { profileMenuExpanded = false },
                            ) {
                                HyloSegmentedMenuItem(
                                    text = "All profiles ($totalAllItems)",
                                    icon = if (uiState.routineProfileFilter == null) Icons.Rounded.Check else Icons.Rounded.PersonOutline,
                                    onClick = {
                                        profileMenuExpanded = false
                                        viewModel.setRoutineProfileFilter(null)
                                    },
                                )
                                uiState.availableRoutineProfiles.forEach { profileName ->
                                    val count = profileCounts[profileName] ?: 0
                                    val selected = uiState.routineProfileFilter.equals(profileName, ignoreCase = true)
                                    HyloSegmentedMenuItem(
                                        text = if (count > 0) "@$profileName ($count)" else "@$profileName",
                                        icon = if (selected) Icons.Rounded.Check else null,
                                        onClick = {
                                            profileMenuExpanded = false
                                            viewModel.setRoutineProfileFilter(profileName)
                                        },
                                        modifier = Modifier.testTag("${RoutinesTestTags.ROUTINE_PROFILE_FILTER_PREFIX}$profileName"),
                                    )
                                }
                            }
                        }
                    }

                    if (hasStatusFilters) {
                        val statusOptions = buildList {
                            add(CronStatusFilter.ACTIVE to activeCronCount)
                            add(CronStatusFilter.PAUSED to pausedCronCount)
                            if (errorCronCount > 0 || cronStatusFilter == CronStatusFilter.ERRORS) {
                                add(CronStatusFilter.ERRORS to errorCronCount)
                            }
                        }
                        statusOptions.forEach { (statusOption, count) ->
                            val isSelected = cronStatusFilter == statusOption
                            val label = if (count > 0) "${statusOption.label} ($count)" else statusOption.label
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    cronStatusFilterName = if (isSelected) {
                                        CronStatusFilter.ALL.name
                                    } else {
                                        statusOption.name
                                    }
                                },
                                shape = HyloShapeTokens.Full,
                                colors = if (statusOption == CronStatusFilter.ERRORS) errorChipColors else refineChipColors,
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    selectedBorderColor = Color.Transparent,
                                ),
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                        }
                    }

                    if (uiState.routineProfileFilter != null || (showCronSection && cronStatusFilter != CronStatusFilter.ALL)) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                viewModel.setRoutineProfileFilter(null)
                                cronStatusFilterName = CronStatusFilter.ALL.name
                            },
                            shape = HyloShapeTokens.Full,
                            colors = refineChipColors,
                            border = null,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }
            }

            if (uiState.savedTemplates.isNotEmpty()) {
                item(key = "saved_templates_section") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 9.dp)
                            .testTag(RoutinesTestTags.SAVED_TEMPLATES_SECTION),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "Saved Templates (${uiState.savedTemplates.size})",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                        uiState.savedTemplates.forEachIndexed { index, template ->
                            HyloGroupedRowContainer(
                                index = index,
                                count = uiState.savedTemplates.size,
                                outerRadius = 22.dp,
                                innerRadius = 6.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.testTag("${RoutinesTestTags.SAVED_TEMPLATE_CARD_PREFIX}${template.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = template.name,
                                            style = MaterialTheme.typography.titleSmallEmphasized,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "@${template.defaultProfileName} · ${template.variables.size} blank(s)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { runningTemplate = template },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("${RoutinesTestTags.SAVED_TEMPLATE_RUN_PREFIX}${template.id}"),
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Run")
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteManualTemplate(template.id) },
                                        modifier = Modifier
                                            .defaultMinSize(
                                                minWidth = HyloMotion.MinimumTouchTarget,
                                                minHeight = HyloMotion.MinimumTouchTarget,
                                            )
                                            .testTag("${RoutinesTestTags.SAVED_TEMPLATE_DELETE_PREFIX}${template.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete template ${template.name}",
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.routineFilter == RoutineListFilter.EVENTS && uiState.eventTriggersUnavailableReason != null) {
                item(key = "triggers_unavailable") {
                    Surface(
                        shape = HyloShapeTokens.LargeIncreased,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                            Text("Event triggers unavailable", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = uiState.eventTriggersUnavailableReason.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else if (filteredTriggers.isEmpty() && filteredJobs.isEmpty()) {
                item(key = "cron_empty") {
                    Surface(
                        shape = HyloShapeTokens.LargeIncreased,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (uiState.routineFilter == RoutineListFilter.EVENTS) {
                                    Icons.Rounded.Bolt
                                } else {
                                    Icons.Rounded.Schedule
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = when {
                                    hasActiveFilters -> "No matching routines"
                                    uiState.routineFilter == RoutineListFilter.EVENTS -> "No event triggers yet"
                                    else -> "No scheduled routines yet"
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = when {
                                    hasActiveFilters -> "Try clearing your search or filters."
                                    uiState.routineFilter == RoutineListFilter.EVENTS ->
                                        "Create a webhook, email, or GitHub trigger to wake a teammate automatically."
                                    else -> "Create a custom schedule or pick a ready-made template from Blueprints."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (hasActiveFilters) {
                                TextButton(
                                    onClick = {
                                        viewModel.setRoutineSearchQuery("")
                                        viewModel.setRoutineProfileFilter(null)
                                        cronStatusFilterName = CronStatusFilter.ALL.name
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text("Clear filters")
                                }
                            }
                        }
                    }
                }
            } else {
                if (filteredTriggers.isNotEmpty()) {
                    if (uiState.routineFilter == RoutineListFilter.ALL && filteredJobs.isNotEmpty()) {
                        item(key = "section_triggers_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp, bottom = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Event Triggers (${filteredTriggers.size})",
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (triggersSupported) {
                                    TextButton(
                                        onClick = { isCreateTriggerOpen = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(RoutinesTestTags.NEW_TRIGGER_BUTTON),
                                    ) {
                                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("New Trigger", style = MaterialTheme.typography.labelMediumEmphasized)
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = filteredTriggers,
                        key = { idx, trigger -> cronTriggerItemKey(trigger, idx) },
                    ) { idx, trigger ->
                        val triggerKey = RoutineNotificationKey.trigger(trigger.effectiveProfile, trigger.id)
                        val isSelected = isWideMode && resolvedSelection?.identity == selectedTriggerIdentity(trigger)
                        val triggerCardShape = HyloShapeTokens.segmentedItemShape(
                            index = idx,
                            count = filteredTriggers.size,
                            outerRadius = 22.dp,
                            innerRadius = 6.dp,
                        )
                        Box(
                            modifier = if (isSelected) {
                                Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                        shape = triggerCardShape,
                                    )
                            } else {
                                Modifier.fillMaxWidth()
                            },
                        ) {
                            EventTriggerCard(
                                trigger = trigger,
                                profiles = uiState.profiles,
                                index = idx,
                                count = filteredTriggers.size,
                                isBusy = uiState.isBusy,
                                alertOverride = uiState.routineAlertOverrideFor(triggerKey),
                                effectiveAlertBehavior = uiState.effectiveRoutineBehavior(triggerKey),
                                globalAlertMode = uiState.routineNotificationMode,
                                onConfigureAlerts = {
                                    alertSheetRoutineKey = triggerKey
                                },
                                onTest = { viewModel.openTriggerTestDialog(trigger) },
                                onPauseOrResume = { viewModel.pauseOrResumeEventTrigger(trigger) },
                                onOpenDeliveries = {
                                    if (isWideMode) {
                                        selectedRoutineIdentity = selectedTriggerIdentity(trigger)
                                    }
                                    viewModel.openTriggerDeliveries(trigger)
                                },
                                onEdit = { editingTriggerKey = eventTriggerIdentity(trigger) },
                                onRotateSecret = { viewModel.rotateTriggerSecret(trigger) },
                                onDelete = { pendingDeleteTriggerKey = eventTriggerIdentity(trigger) },
                            )
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clip(triggerCardShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f)),
                                )
                            }
                        }
                    }
                }

                if (filteredJobs.isNotEmpty()) {
                    if (uiState.routineFilter == RoutineListFilter.ALL && filteredTriggers.isNotEmpty()) {
                        item(key = "section_cron_header") {
                            Text(
                                text = "Scheduled Routines (${filteredJobs.size})",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 11.dp, bottom = 5.dp),
                            )
                        }
                    }
                    itemsIndexed(
                        items = filteredJobs,
                        key = { idx, job -> cronJobItemKey(job, idx) },
                    ) { idx, job ->
                        val cronKey = RoutineNotificationKey.cron(job.effectiveProfile, job.id)
                        val isSelected = isWideMode && resolvedSelection?.identity == selectedCronIdentity(job)
                        val pairedRule = if (isPairedInbox) {
                            findPairedJobRule?.invoke(job.effectiveProfile, job.id)
                        } else {
                            null
                        }
                        CronJobCard(
                            job = job,
                            profiles = uiState.profiles,
                            index = idx,
                            count = filteredJobs.size,
                            isBusy = uiState.isBusy,
                            isSelected = isSelected,
                            alertOverride = uiState.routineAlertOverrideFor(cronKey),
                            effectiveAlertBehavior = uiState.effectiveRoutineBehavior(cronKey),
                            globalAlertMode = uiState.routineNotificationMode,
                            isPairedInbox = isPairedInbox,
                            pairedJobRule = pairedRule,
                            onConfigureAlerts = {
                                if (isPairedInbox && onOpenPairedJobRule != null) {
                                    onOpenPairedJobRule(job)
                                } else {
                                    alertSheetRoutineKey = cronKey
                                }
                            },
                            onInvestigate = {
                                val prompt = HermesInboxRepository.buildInvestigateRoutinePrompt(
                                    jobName = job.displayTitle,
                                    schedule = job.scheduleDisplay.ifBlank { "Custom schedule" },
                                    errorText = job.lastError,
                                    lastOutput = null,
                                )
                                onLaunchTemplatePrompt(job.effectiveProfile, prompt, false)
                            },
                            onTrigger = { viewModel.triggerCronRoutine(job) },
                            onPauseOrResume = { viewModel.pauseOrResumeCronRoutine(job) },
                            onOpenRuns = {
                                if (isWideMode) {
                                    selectedRoutineIdentity = selectedCronIdentity(job)
                                }
                                viewModel.openCronJobRuns(job)
                            },
                            onEdit = { editingJobKey = cronJobIdentity(job) },
                            onCancel = { viewModel.cancelCronRoutine(job) },
                            onDelete = { pendingDeleteJobKey = cronJobIdentity(job) },
                        )
                    }
                }
            }
        }
            }
        }

        if (layoutMode == RoutinesLayoutMode.COMPACT) {
            listPaneContent(Modifier.fillMaxSize())
        } else {
            RoutinesWideWorkspace(
                layoutMode = layoutMode,
                uiState = uiState,
                selectedItem = resolvedSelection,
                hasActiveFilters = hasActiveFilters,
                isEventsFilter = uiState.routineFilter == RoutineListFilter.EVENTS,
                onClearFilters = {
                    viewModel.setRoutineSearchQuery("")
                    viewModel.setRoutineProfileFilter(null)
                    cronStatusFilterName = CronStatusFilter.ALL.name
                },
                onTriggerJob = viewModel::triggerCronRoutine,
                onPauseOrResumeJob = viewModel::pauseOrResumeCronRoutine,
                onConfigureAlerts = { routineKey -> alertSheetRoutineKey = routineKey },
                isPairedInbox = isPairedInbox,
                findPairedJobRule = findPairedJobRule,
                onConfigureCronAlerts = if (isPairedInbox && onOpenPairedJobRule != null) {
                    onOpenPairedJobRule
                } else {
                    null
                },
                onEditJob = { job -> editingJobKey = cronJobIdentity(job) },
                onCancelJob = viewModel::cancelCronRoutine,
                onDeleteJob = { job -> pendingDeleteJobKey = cronJobIdentity(job) },
                onRefreshJobRuns = viewModel::openCronJobRuns,
                onTestTrigger = viewModel::openTriggerTestDialog,
                onPauseOrResumeTrigger = viewModel::pauseOrResumeEventTrigger,
                onEditTrigger = { trigger -> editingTriggerKey = eventTriggerIdentity(trigger) },
                onRotateTriggerSecret = viewModel::rotateTriggerSecret,
                onDeleteTrigger = { trigger -> pendingDeleteTriggerKey = eventTriggerIdentity(trigger) },
                onRefreshTriggerDeliveries = viewModel::openTriggerDeliveries,
                onOpenSession = onOpenSession,
                listPane = listPaneContent,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!isWideMode) {
            uiState.selectedJobForRuns?.let { job ->
                CronRunsSheet(
                    job = job,
                    runs = uiState.selectedJobRuns,
                    isLoading = uiState.isLoadingRuns,
                    machineId = uiState.machine?.machineId.orEmpty(),
                    onDismiss = viewModel::closeCronJobRuns,
                    onOpenSession = { sessionId, title, model ->
                        viewModel.closeCronJobRuns()
                        onOpenSession(
                            uiState.machine?.machineId.orEmpty(),
                            job.effectiveProfile,
                            sessionId,
                            title,
                            model,
                        )
                    },
                )
            }

            uiState.selectedTriggerForDeliveries?.let { trigger ->
                EventTriggerDeliveriesSheet(
                    trigger = trigger,
                    deliveries = uiState.selectedTriggerDeliveries,
                    isLoading = uiState.isLoadingTriggerDeliveries,
                    onDismiss = viewModel::dismissTriggerDeliveries,
                    onOpenSession = { sessionId, title ->
                        viewModel.dismissTriggerDeliveries()
                        onOpenSession(
                            uiState.machine?.machineId.orEmpty(),
                            trigger.effectiveProfile,
                            sessionId,
                            title,
                            "",
                        )
                    },
                )
            }
        }
    }

    val deleteTargetJob = pendingDeleteJob
    if (deleteTargetJob != null) {
        val haptics = rememberHyloHaptics()
        AlertDialog(
            onDismissRequest = { pendingDeleteJobKey = null },
            title = { Text("Delete routine?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Permanently delete cron routine \"${deleteTargetJob.displayTitle}\"?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingDeleteJobKey = null
                        viewModel.deleteCronRoutine(deleteTargetJob)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteJobKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val pendingDraft = uiState.pendingCronDraft
    if (isCreateSheetOpen || pendingDraft != null) {
        CronJobEditorSheet(
            existingJob = null,
            initialName = pendingDraft?.name.orEmpty(),
            initialSchedule = pendingDraft?.schedule.orEmpty().ifBlank { "every 1h" },
            initialPrompt = pendingDraft?.prompt.orEmpty(),
            initialProfileName = pendingDraft?.profileName.orEmpty(),
            deliveryTargets = uiState.deliveryTargets.map { it.id }.ifEmpty { listOf("local", "inbox") },
            isBusy = uiState.isBusy,
            onDismiss = {
                isCreateSheetOpen = false
                if (pendingDraft != null) viewModel.consumePendingCronDraft()
            },
            onSave = { name, schedule, prompt, deliver, model, workdir ->
                viewModel.createCronRoutine(
                    name = name,
                    schedule = schedule,
                    prompt = prompt,
                    deliver = deliver,
                    model = model,
                    workdir = workdir,
                    profileOverride = pendingDraft?.profileName,
                    onComplete = {
                        isCreateSheetOpen = false
                        if (pendingDraft != null) viewModel.consumePendingCronDraft()
                    },
                )
            },
        )
    }

    runningTemplate?.let { template ->
        RunRoutineTemplateSheet(
            template = template,
            onEditInComposer = { profileName, renderedPrompt ->
                runningTemplate = null
                onLaunchTemplatePrompt(profileName, renderedPrompt, false)
            },
            onSendNow = { profileName, renderedPrompt ->
                runningTemplate = null
                onLaunchTemplatePrompt(profileName, renderedPrompt, true)
            },
            onDismiss = { runningTemplate = null },
        )
    }

    editingJob?.let { job ->
        CronJobEditorSheet(
            existingJob = job,
            deliveryTargets = uiState.deliveryTargets.map { it.id }.ifEmpty { listOf("local", "inbox") },
            isBusy = uiState.isBusy,
            onDismiss = { editingJobKey = null },
            onSave = { name, schedule, prompt, deliver, _, _ ->
                viewModel.updateCronRoutine(
                    job = job,
                    name = name,
                    schedule = schedule,
                    prompt = prompt,
                    deliver = deliver,
                    onComplete = { editingJobKey = null },
                )
            },
        )
    }

    val deleteTargetTrigger = pendingDeleteTrigger
    if (deleteTargetTrigger != null) {
        val haptics = rememberHyloHaptics()
        AlertDialog(
            onDismissRequest = { pendingDeleteTriggerKey = null },
            title = { Text("Delete event trigger?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Permanently delete trigger \"${deleteTargetTrigger.displayTitle}\"?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingDeleteTriggerKey = null
                        viewModel.deleteEventTrigger(deleteTargetTrigger)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteTriggerKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (isCreateTriggerOpen) {
        EventTriggerEditorSheet(
            existingTrigger = null,
            profiles = uiState.profiles,
            activeProfileName = uiState.activeProfileName,
            deliveryTargets = uiState.deliveryTargets.map { it.id },
            isBusy = uiState.isBusy,
            onDismiss = { isCreateTriggerOpen = false },
            onSave = { name, source, profile, filterExpr, prompt, deliver, cooldown, maxRuns ->
                viewModel.createEventTrigger(
                    name = name,
                    source = source,
                    profile = profile,
                    filterExpr = filterExpr,
                    prompt = prompt,
                    deliver = deliver,
                    cooldownSeconds = cooldown,
                    maxRunsPerDay = maxRuns,
                    onComplete = { isCreateTriggerOpen = false },
                )
            },
        )
    }

    editingTrigger?.let { trigger ->
        EventTriggerEditorSheet(
            existingTrigger = trigger,
            profiles = uiState.profiles,
            activeProfileName = uiState.activeProfileName,
            deliveryTargets = uiState.deliveryTargets.map { it.id },
            isBusy = uiState.isBusy,
            onRotateSecret = { viewModel.rotateTriggerSecret(trigger) },
            onDismiss = { editingTriggerKey = null },
            onSave = { name, source, profile, filterExpr, prompt, deliver, cooldown, maxRuns ->
                viewModel.updateEventTrigger(
                    trigger = trigger,
                    name = name,
                    source = source,
                    profile = profile,
                    filterExpr = filterExpr,
                    prompt = prompt,
                    deliver = deliver,
                    cooldownSeconds = cooldown,
                    maxRunsPerDay = maxRuns,
                    onComplete = { editingTriggerKey = null },
                )
            },
        )
    }

    uiState.activeTestTrigger?.let { trigger ->
        EventTriggerTestDialog(
            trigger = trigger,
            lastResult = uiState.lastTriggerTestResult,
            isBusy = uiState.isBusy,
            onRunTest = { jsonPayload -> viewModel.runEventTriggerTest(trigger, jsonPayload) },
            onDismiss = viewModel::dismissTriggerTestDialog,
        )
    }

    uiState.revealedTriggerSecret?.let { (secret, url) ->
        EventTriggerSecretDialog(
            secret = secret,
            webhookUrl = url,
            onDismiss = viewModel::clearRevealedTriggerSecret,
        )
    }

    if (showAlertsPolicySheet) {
        RoutineGlobalPolicySheet(
            currentMode = uiState.routineNotificationMode,
            routineApprovalsEnabled = uiState.routineApprovalsNotificationsEnabled,
            onSelectMode = { mode ->
                viewModel.setRoutineNotificationMode(mode)
            },
            onToggleRoutineApprovals = { enabled ->
                viewModel.setRoutineApprovalsNotificationsEnabled(enabled)
            },
            onDismiss = { showAlertsPolicySheet = false },
        )
    }

    alertSheetTarget?.let { (routineKey, routineTitle, profileName) ->
        RoutineAlertOverrideSheet(
            routineTitle = routineTitle,
            profileName = profileName,
            globalMode = uiState.routineNotificationMode,
            currentOverride = uiState.routineAlertOverrideFor(routineKey),
            onSelectOverride = { nextOverride ->
                alertSheetRoutineKey = null
                viewModel.setRoutineAlertOverride(routineKey, nextOverride)
            },
            onDismiss = { alertSheetRoutineKey = null },
        )
    }

    if (showTeachLauncherSheet) {
        TeachRoutineLauncherSheet(
            profiles = uiState.profiles,
            activeProfileName = uiState.activeProfileName,
            activeBrowserSessions = uiState.teachBrowserSessions,
            isLoadingSessions = uiState.isLoadingTeachSessions,
            unavailableReason = uiState.teachRoutineUnavailableReason,
            isBusy = uiState.isBusy,
            onRefreshSessions = viewModel::loadTeachBrowserSessions,
            onStartNewSession = { profileName, startUrl, goalHint ->
                viewModel.startTeachBrowserSession(
                    profileName = profileName,
                    startUrl = startUrl,
                    goalHint = goalHint,
                    onLaunched = { showTeachLauncherSheet = false },
                )
            },
            onAttachSession = { session, goalHint ->
                viewModel.attachTeachBrowserSession(
                    session = session,
                    goalHint = goalHint,
                    onAttached = { showTeachLauncherSheet = false },
                )
            },
            onDismiss = { showTeachLauncherSheet = false },
        )
    }

    val teachSession = uiState.activeTeachBrowserSession
    val activeMachine = uiState.machine
    if (teachSession != null && activeMachine != null) {
        LiveBrowserSheet(
            machine = activeMachine,
            browserSessionId = teachSession.sessionId,
            initialOrigin = teachSession.url.ifBlank { teachSession.sessionId },
            initialReason = uiState.teachGoalHint.takeIf { it.isNotBlank() }
                ?: "Demonstrate the workflow once, then tap Stop & Draft Skill.",
            initialInteractive = true,
            streamClientFactory = viewModel.browserStreamClientFactory,
            profileName = teachSession.profile.takeIf { it.isNotBlank() }
                ?: uiState.teachTargetProfile.takeIf { it.isNotBlank() },
            initialRecording = true,
            onStopAndDraftSkill = { recordingId, origin, steps ->
                viewModel.synthesizeRecordedWorkflow(
                    recordingId = recordingId,
                    origin = origin,
                    steps = steps,
                    profileName = uiState.teachTargetProfile,
                    goalHint = uiState.teachGoalHint,
                )
            },
            onDismiss = viewModel::dismissTeachBrowserSession,
        )
    }

    if (uiState.isSynthesizingDraftSkill) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Drafting skill...", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(24.dp),
                        contentDescription = "Synthesizing captured browser workflow",
                    )
                    Text(
                        text = "Compiling your recorded steps into a scrubbed SKILL.md draft.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {},
        )
    }

    uiState.activeDraftSkill?.let { draft ->
        DraftSkillReviewSheet(
            draft = draft,
            deliveryTargets = uiState.deliveryTargets.map { it.id },
            isBusy = uiState.isBusy,
            errorMessage = uiState.errorMessage,
            onDismiss = viewModel::dismissDraftSkillReview,
            onSaveSkill = viewModel::saveDraftSkill,
        )
    }
}

@Composable
private fun RoutinesSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val searchFieldState = remember { TextFieldState(initialText = query) }
    var lastExternalQuery by remember { mutableStateOf(query) }
    val pendingEchoedQueries = remember { ArrayDeque<String>() }
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)

    LaunchedEffect(query) {
        val echoIdx = pendingEchoedQueries.indexOf(query)
        if (echoIdx >= 0) {
            repeat(echoIdx + 1) { pendingEchoedQueries.removeFirst() }
            lastExternalQuery = query
            return@LaunchedEffect
        }
        lastExternalQuery = query
        if (searchFieldState.text.toString() != query) {
            pendingEchoedQueries.clear()
            searchFieldState.setTextAndPlaceCursorAtEnd(query)
        }
    }
    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { latest ->
            if (latest != lastExternalQuery || pendingEchoedQueries.isNotEmpty()) {
                while (pendingEchoedQueries.size >= 64) {
                    pendingEchoedQueries.removeFirst()
                }
                pendingEchoedQueries.addLast(latest)
            }
            latestOnQueryChange(latest)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        shape = HyloShapeTokens.Full,
        color = colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search routines…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                BasicTextField(
                    state = searchFieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Search routines"
                        }
                        .testTag(RoutinesTestTags.ROUTINE_SEARCH_INPUT),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = "Clear routine search",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CronJobCard(
    job: CronJobItem,
    profiles: List<AgentProfileEntity>,
    index: Int,
    count: Int,
    isBusy: Boolean,
    isSelected: Boolean = false,
    alertOverride: RoutineAlertOverride? = null,
    effectiveAlertBehavior: RoutineAlertOverride = RoutineAlertOverride.SILENT,
    globalAlertMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    isPairedInbox: Boolean = false,
    pairedJobRule: InboxJobRuleEntity? = null,
    onConfigureAlerts: () -> Unit = {},
    onInvestigate: (() -> Unit)? = null,
    onTrigger: () -> Unit,
    onPauseOrResume: () -> Unit,
    onOpenRuns: () -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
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

    val cardShape = HyloShapeTokens.segmentedItemShape(
        index = index,
        count = count,
        outerRadius = 22.dp,
        innerRadius = 6.dp,
    )

    HyloGroupedRowContainer(
        index = index,
        count = count,
        outerRadius = 22.dp,
        innerRadius = 6.dp,
        containerColor = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        onClick = onOpenRuns,
        modifier = Modifier
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        shape = cardShape,
                    )
                } else {
                    Modifier
                },
            )
            .testTag("${RoutinesTestTags.CRON_CARD_PREFIX}${job.id}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = job.displayTitle,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = if (isPaused) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = HyloShapeTokens.Full,
                    color = stateColor,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(onStateColor),
                        )
                        Text(
                            text = formatRoutineStateLabel(effectiveState),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = onStateColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = job.scheduleDisplay.ifBlank { "Custom" },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (formattedDelivery.isNotBlank()) {
                    Text(
                        text = "→ $formattedDelivery",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (job.prompt.isNotBlank()) {
                Text(
                    text = job.prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!job.nextRunAt.isNullOrBlank() || !job.lastRunAt.isNullOrBlank()) {
                val nextFormatted = job.nextRunAt?.takeIf { it.isNotBlank() }?.let { formatRoutineTimestamp(it) }
                val lastFormatted = job.lastRunAt?.takeIf { it.isNotBlank() }?.let { formatRoutineTimestamp(it) }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    nextFormatted?.let { ts ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Next",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                text = ts,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    lastFormatted?.let { ts ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Last",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                text = ts,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            if (!job.lastError.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(14.dp),
                            )
                            Text(
                                text = "Last error: ${job.lastError}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onInvestigate != null) {
                            TextButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TAP)
                                    onInvestigate()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Investigate in chat",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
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
            val showAlertBadgePill = isPairedInbox || isAlertActive
            var cronOverflowExpanded by remember { mutableStateOf(false) }

            val runButton: @Composable () -> Unit = {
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Run now", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1, softWrap = false)
                }
            }
            val pauseButton: @Composable () -> Unit = {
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isPaused) "Resume" else "Pause",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            val alertButton: @Composable () -> Unit = {
                if (showAlertBadgePill) {
                    FilledTonalButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onConfigureAlerts()
                        },
                        shape = HyloShapeTokens.Full,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = alertBg,
                            contentColor = alertFg,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("${RoutinesTestTags.CRON_ALERT_BUTTON_PREFIX}${job.id}"),
                    ) {
                        Icon(alertIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(alertLabel, style = MaterialTheme.typography.labelMediumEmphasized, maxLines = 1, softWrap = false)
                    }
                } else {
                    IconButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onConfigureAlerts()
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag("${RoutinesTestTags.CRON_ALERT_BUTTON_PREFIX}${job.id}"),
                    ) {
                        Icon(
                            imageVector = alertIcon,
                            contentDescription = "Alerts: $alertLabel",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            val overflowButton: @Composable () -> Unit = {
                Box {
                    IconButton(
                        onClick = { cronOverflowExpanded = true },
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More actions for ${job.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HyloSegmentedDropdownMenu(
                        expanded = cronOverflowExpanded,
                        onDismissRequest = { cronOverflowExpanded = false },
                    ) {
                        HyloSegmentedMenuItem(
                            text = "Notifications",
                            icon = Icons.Rounded.Notifications,
                            onClick = {
                                cronOverflowExpanded = false
                                onConfigureAlerts()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Runs",
                            icon = Icons.Rounded.History,
                            onClick = {
                                cronOverflowExpanded = false
                                onOpenRuns()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Edit",
                            icon = Icons.Rounded.Edit,
                            onClick = {
                                cronOverflowExpanded = false
                                onEdit()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Stop",
                            icon = Icons.Rounded.Stop,
                            enabled = !isBusy,
                            onClick = {
                                cronOverflowExpanded = false
                                onCancel()
                            },
                        )
                        HyloSegmentedMenuItem(
                            text = "Delete",
                            icon = Icons.Rounded.Delete,
                            isDestructive = true,
                            enabled = !isBusy,
                            onClick = {
                                cronOverflowExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val singleRowThreshold = if (isAlertActive) 340.dp else 308.dp
                if (maxWidth >= singleRowThreshold) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            runButton()
                            pauseButton()
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            alertButton()
                            overflowButton()
                        }
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        runButton()
                        pauseButton()
                        alertButton()
                        overflowButton()
                    }
                }
            }
        }
    }
}

@Composable
private fun CronJobEditorSheet(
    existingJob: CronJobItem?,
    deliveryTargets: List<String>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, schedule: String, prompt: String, deliver: String, model: String?, workdir: String?) -> Unit,
    initialName: String = "",
    initialSchedule: String = "every 1h",
    initialPrompt: String = "",
    initialProfileName: String = "",
) {
    val draftKey = existingJob?.id ?: "new:$initialName:$initialPrompt:$initialProfileName"
    var name by rememberSaveable(draftKey) { mutableStateOf(existingJob?.name ?: initialName) }
    var schedule by rememberSaveable(draftKey) {
        mutableStateOf(existingJob?.scheduleDisplay.orEmpty().ifBlank { initialSchedule.ifBlank { "every 1h" } })
    }
    var prompt by rememberSaveable(draftKey) { mutableStateOf(existingJob?.prompt ?: initialPrompt) }
    var deliver by rememberSaveable(draftKey) { mutableStateOf(existingJob?.deliverDisplay ?: "local") }
    var model by rememberSaveable(draftKey) { mutableStateOf(existingJob?.model.orEmpty()) }
    var workdir by rememberSaveable(draftKey) { mutableStateOf(existingJob?.workdir.orEmpty()) }
    var showAdvanced by rememberSaveable(draftKey) { mutableStateOf(false) }
    val (channelTargets, teammateTargets) = remember(deliveryTargets) {
        partitionDeliveryTargets(deliveryTargets)
    }
    val haptics = rememberHyloHaptics()

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (existingJob == null) "New Cron Routine" else "Edit Routine",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            if (existingJob == null && initialProfileName.isNotBlank()) {
                Text(
                    text = "Target agent profile: @$initialProfileName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Routine Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.CRON_SHEET_NAME),
            )

            OutlinedTextField(
                value = schedule,
                onValueChange = { schedule = it },
                label = { Text("Schedule") },
                supportingText = { Text("Cron expression or interval like 'every 30m'") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.CRON_SHEET_SCHEDULE),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "Every 30m" to "every 30m",
                    "Every 2h" to "every 2h",
                    "Daily 9 AM" to "0 9 * * *",
                    "Weekdays 9 AM" to "0 9 * * 1-5",
                ).forEach { (presetLabel, presetExpr) ->
                    FilterChip(
                        selected = schedule.trim() == presetExpr,
                        onClick = { schedule = presetExpr },
                        label = {
                            Text(
                                text = presetLabel,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                    )
                }
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Prompt") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.CRON_SHEET_PROMPT),
            )

            Text(
                text = "Delivery Target",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                channelTargets.forEach { (wireValue, label) ->
                    FilterChip(
                        selected = deliver.equals(wireValue, ignoreCase = true),
                        onClick = { deliver = wireValue },
                        label = { Text(label, maxLines = 1, softWrap = false) },
                    )
                }
            }

            if (teammateTargets.isNotEmpty()) {
                Text(
                    text = "Teammate Chat",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    teammateTargets.forEach { (wireValue, label) ->
                        FilterChip(
                            selected = deliver.equals(wireValue, ignoreCase = true),
                            onClick = { deliver = wireValue },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                        )
                    }
                }
            }

            if (existingJob == null) {
                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(
                        if (showAdvanced) "Hide advanced options" else "Advanced options (model & workdir)",
                    )
                }
                if (showAdvanced) {
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model Override (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = workdir,
                        onValueChange = { workdir = it },
                        label = { Text("Working Directory (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onSave(name, schedule, prompt, deliver, model, workdir)
                    },
                    enabled = !isBusy && schedule.isNotBlank() && (existingJob != null || prompt.isNotBlank()),
                    modifier = Modifier.testTag(RoutinesTestTags.CRON_SHEET_SUBMIT),
                ) {
                    Text(if (existingJob == null) "Create Routine" else "Save Changes")
                }
            }
        }
    }
}

@Composable
private fun CronRunsSheet(
    job: CronJobItem,
    runs: List<app.pixelmark.hylo.core.protocol.CronRunRow>,
    isLoading: Boolean,
    machineId: String,
    onDismiss: () -> Unit,
    onOpenSession: (sessionId: String, title: String, model: String) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Runs · ${job.displayTitle}",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(contentDescription = "Loading runs")
                }
            } else if (runs.isEmpty()) {
                Text(
                    text = "No recorded runs yet for this routine.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(runs, key = { idx, run -> cronRunItemKey(job, run, idx) }) { _, run ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = run.title?.takeIf { it.isNotBlank() } ?: run.id,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (run.isActive) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "running",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = buildString {
                                        if (run.startedAtDisplay.isNotBlank()) append(run.startedAtDisplay)
                                        if (run.messageCount > 0 || run.toolCallCount > 0) {
                                            if (isNotEmpty()) append(" · ")
                                            append("${run.messageCount} msgs, ${run.toolCallCount} tools")
                                        }
                                        if (run.inputTokens + run.outputTokens > 0) {
                                            if (isNotEmpty()) append(" · ")
                                            append("${run.inputTokens + run.outputTokens} tok")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val previewText = run.preview
                                if (!previewText.isNullOrBlank()) {
                                    Text(
                                        text = previewText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (run.canOpenInChat && machineId.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            onOpenSession(
                                                run.id,
                                                run.title ?: job.displayTitle,
                                                run.model.orEmpty(),
                                            )
                                        },
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open in Chat")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

// ── Automation Blueprints Gallery Tab ────────────────────────────────────────────────────────────

@Composable
internal fun BlueprintsGalleryPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    modifier: Modifier = Modifier,
) {
    var selectedBlueprintKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedBlueprint = selectedBlueprintKey?.let { key ->
        uiState.blueprints.firstOrNull { it.key == key }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.blueprintCategories.isNotEmpty()) {
            item(key = "blueprint_categories") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.blueprintCategoryFilter == null,
                        onClick = { viewModel.setBlueprintCategoryFilter(null) },
                        label = { Text("All (${uiState.blueprints.size})", maxLines = 1, softWrap = false) },
                    )
                    uiState.blueprintCategories.forEach { category ->
                        FilterChip(
                            selected = uiState.blueprintCategoryFilter.equals(category, ignoreCase = true),
                            onClick = { viewModel.setBlueprintCategoryFilter(category) },
                            label = {
                                Text(
                                    text = formatBlueprintCategory(category),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                        )
                    }
                }
            }
        }

        if (uiState.filteredBlueprints.isEmpty()) {
            item(key = "blueprints_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Text("No blueprints available", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        } else {
            itemsIndexed(
                items = uiState.filteredBlueprints,
                key = { idx, blueprint -> "${blueprint.key}#$idx" },
            ) { idx, blueprint ->
                HyloGroupedRowContainer(
                    index = idx,
                    count = uiState.filteredBlueprints.size,
                    outerRadius = 20.dp,
                    innerRadius = 6.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.testTag("${RoutinesTestTags.BLUEPRINT_CARD_PREFIX}${blueprint.key}"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = blueprint.title.ifBlank { blueprint.key },
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                modifier = Modifier.weight(1f),
                            )
                            if (blueprint.category.isNotBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = formatBlueprintCategory(blueprint.category),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        if (blueprint.description.isNotBlank()) {
                            Text(
                                text = blueprint.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val scheduleLabel = blueprint.scheduleHuman.ifBlank { blueprint.schedule }
                        if (scheduleLabel.isNotBlank()) {
                            Text(
                                text = "Schedule: ${scheduleLabel.trim().replaceFirstChar { it.uppercase() }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            FilledTonalButton(
                                onClick = { selectedBlueprintKey = blueprint.key },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Configure & Install")
                            }
                        }
                    }
                }
            }
        }
    }

    selectedBlueprint?.let { bp ->
        BlueprintInstantiateSheet(
            blueprint = bp,
            isBusy = uiState.isBusy,
            onDismiss = { selectedBlueprintKey = null },
            onInstantiate = { values ->
                viewModel.instantiateBlueprint(
                    blueprintKey = bp.key,
                    values = values,
                    onComplete = { selectedBlueprintKey = null },
                )
            },
        )
    }
}

@Composable
private fun BlueprintInstantiateSheet(
    blueprint: CronBlueprintEntry,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onInstantiate: (Map<String, String>) -> Unit,
) {
    var fieldValues by rememberSaveable(blueprint.key) {
        mutableStateOf(
            blueprint.fields.associate { field -> field.name to field.defaultString },
        )
    }
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = blueprint.title.ifBlank { blueprint.key },
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            if (blueprint.description.isNotBlank()) {
                Text(
                    text = blueprint.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()

            blueprint.fields.forEach { field ->
                val current = fieldValues[field.name].orEmpty()
                val labelText = buildString {
                    append(field.label.ifBlank { field.name })
                    if (!field.optional) append(" *")
                }
                val optionLabels = field.optionLabels
                if (optionLabels.isNotEmpty() && field.strict) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(labelText, style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            optionLabels.forEach { opt ->
                                FilterChip(
                                    selected = current == opt,
                                    onClick = { fieldValues = fieldValues + (field.name to opt) },
                                    label = { Text(opt) },
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { fieldValues = fieldValues + (field.name to it) },
                        label = { Text(labelText) },
                        supportingText = if (field.help.isNotBlank()) {
                            { Text(field.help) }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (optionLabels.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            optionLabels.take(6).forEach { opt ->
                                FilterChip(
                                    selected = current == opt,
                                    onClick = { fieldValues = fieldValues + (field.name to opt) },
                                    label = { Text(opt) },
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onInstantiate(fieldValues.toMap())
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag(RoutinesTestTags.BLUEPRINT_INSTANTIATE_SUBMIT),
                ) {
                    Text("Schedule Blueprint")
                }
            }
        }
    }
}

// ── Execution Inbox Tab (`inbox.list` / `inbox.read`) ────────────────────────────────────────────

@Composable
internal fun CronInboxPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.inboxItems.isEmpty()) {
            item(key = "inbox_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AgentPolygonAvatar(
                            shapeId = AgentShapeId.CLOVER_4,
                            contentDescription = null,
                            visualSize = 56.dp,
                            content = {
                                Icon(
                                    Icons.Rounded.Inbox,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                            },
                        )
                        Text(
                            text = "Routine Inbox is clear",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Scheduled runs delivered to Inbox will appear here for review.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = uiState.inboxItems,
                key = { idx, item -> cronInboxItemKey(item, idx) },
            ) { idx, item ->
                InboxEntryCard(
                    item = item,
                    index = idx,
                    count = uiState.inboxItems.size,
                    onOpen = {
                        if (item.unread) viewModel.markInboxItemRead(item.sessionId, read = true)
                        onOpenSession(
                            uiState.machine?.machineId.orEmpty(),
                            uiState.activeProfileName,
                            item.sessionId,
                            item.jobName.ifBlank { "Routine Run" },
                            "",
                        )
                    },
                    onToggleRead = { viewModel.markInboxItemRead(item.sessionId, read = item.unread) },
                )
            }
        }
    }
}

@Composable
private fun InboxEntryCard(
    item: InboxItem,
    index: Int,
    count: Int,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
) {
    HyloGroupedRowContainer(
        index = index,
        count = count,
        outerRadius = 20.dp,
        innerRadius = 6.dp,
        containerColor = if (item.unread) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (item.unread) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier.testTag("${RoutinesTestTags.INBOX_ITEM_PREFIX}${item.sessionId}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.jobName.ifBlank { item.jobId.ifBlank { "Cron Delivery" } },
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.running) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "running",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                } else if (item.unread) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                        Text(
                            text = "new",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (item.preview.isNotBlank()) {
                Text(
                    text = item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onOpen,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Session")
                }
                FilledTonalButton(
                    onClick = onToggleRead,
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (item.unread) "Mark read" else "Mark unread")
                }
            }
        }
    }
}

internal fun cronJobIdentity(job: CronJobItem): String =
    "${job.effectiveProfile}|${job.id.ifBlank { job.name }}"

internal fun eventTriggerIdentity(trigger: EventTriggerItem): String =
    "${trigger.effectiveProfile}|${trigger.id.ifBlank { trigger.name }}"

internal fun cronInboxItemKey(item: InboxItem, idx: Int): String =
    "inbox_${item.jobId}_${item.sessionId}_${item.deliveredAt}#$idx"

internal fun cronTriggerItemKey(trigger: EventTriggerItem, idx: Int): String =
    "trigger_${trigger.effectiveProfile}_${trigger.id.ifBlank { trigger.name }}#$idx"

internal fun cronJobItemKey(job: CronJobItem, idx: Int): String =
    "cron_${job.effectiveProfile}_${job.id.ifBlank { job.name }}#$idx"

internal fun cronRunItemKey(job: CronJobItem, run: CronRunRow, idx: Int): String =
    "run_${job.effectiveProfile}_${run.id.ifBlank { run.startedAtDisplay }}#$idx"

internal fun eventTriggerDeliveryItemKey(
    trigger: EventTriggerItem,
    item: EventTriggerDeliveryItem,
    idx: Int,
): String =
    "delivery_${trigger.effectiveProfile}_${item.id.ifBlank { "${item.receivedAt.orEmpty()}_${item.summary}" }}#$idx"

internal enum class CronStatusFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    PAUSED("Paused"),
    ERRORS("Errors"),
}

internal fun filterCronJobsByStatus(
    jobs: List<CronJobItem>,
    filter: CronStatusFilter,
): List<CronJobItem> = when (filter) {
    CronStatusFilter.ALL -> jobs
    CronStatusFilter.ACTIVE -> jobs.filter {
        it.enabled && !it.state.equals("paused", ignoreCase = true) && !it.state.equals("error", ignoreCase = true)
    }
    CronStatusFilter.PAUSED -> jobs.filter {
        !it.enabled || it.state.equals("paused", ignoreCase = true)
    }
    CronStatusFilter.ERRORS -> jobs.filter {
        it.state.equals("error", ignoreCase = true) || !it.lastError.isNullOrBlank()
    }
}

internal fun formatBlueprintCategory(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    if (!clean.contains('_') && clean.any { it.isUpperCase() }) {
        return clean
    }
    return clean.split(Regex("[_\\-\\s]+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { token ->
            token.lowercase().replaceFirstChar { it.uppercase() }
        }
}

internal fun formatRoutineStateLabel(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return "Scheduled"
    return clean.split(Regex("[_\\-\\s]+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { token ->
            token.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
        }
}

internal fun formatDeliveryTargetLabel(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    val lower = clean.lowercase(Locale.ROOT)
    return when {
        lower.startsWith("bot-chat:") -> {
            val profile = clean.substringAfter(":").trim()
            if (profile.isEmpty()) clean else "@${AgentProfileEntity.formatDefaultProfileDisplayName(profile)}"
        }
        lower == "local" -> "Local"
        lower == "inbox" || lower == "hermes_inbox" -> "Inbox"
        lower.startsWith("hermes_inbox:") -> {
            val sub = clean.substringAfter(":").trim()
            if (sub.isEmpty()) "Inbox" else "Inbox: ${formatBlueprintCategory(sub)}"
        }
        lower == "google_chat" -> "Google Chat"
        lower == "matrix" -> "Matrix"
        lower == "slack" -> "Slack"
        else -> clean.split(Regex("[_\\-]+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { it.lowercase(Locale.ROOT).replaceFirstChar { c -> c.uppercase() } }
    }
}

internal fun partitionDeliveryTargets(
    rawTargets: List<String>,
): Pair<List<Pair<String, String>>, List<Pair<String, String>>> {
    val deduped = linkedMapOf<String, String>()
    rawTargets.map { it.trim() }.filter { it.isNotEmpty() }.forEach { item ->
        deduped.putIfAbsent(item.lowercase(Locale.ROOT), item)
    }
    if ("local" !in deduped) {
        deduped["local"] = "local"
    }
    val hasInbox = deduped.keys.any {
        it == "inbox" || it == "hermes_inbox" || it.startsWith("hermes_inbox:")
    }
    if (!hasInbox) {
        deduped["inbox"] = "inbox"
    }

    val channels = mutableListOf<Pair<String, String>>()
    val teammates = mutableListOf<Pair<String, String>>()
    for (wireValue in deduped.values) {
        val lower = wireValue.lowercase(Locale.ROOT)
        val label = formatDeliveryTargetLabel(wireValue)
        if (lower.startsWith("bot-chat:")) {
            teammates += wireValue to label
        } else {
            channels += wireValue to label
        }
    }
    return channels to teammates
}

internal fun formatRoutineTimestamp(
    raw: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    val zoned = runCatching { OffsetDateTime.parse(clean).atZoneSameInstant(zoneId) }.getOrNull()
        ?: runCatching { Instant.parse(clean).atZone(zoneId) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(clean).atZone(zoneId) }.getOrNull()
        ?: return clean
    val currentYear = ZonedDateTime.now(zoneId).year
    val pattern = if (zoned.year == currentYear) {
        "EEE, MMM d, h:mm a"
    } else {
        "MMM d, yyyy, h:mm a"
    }
    return zoned.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}
