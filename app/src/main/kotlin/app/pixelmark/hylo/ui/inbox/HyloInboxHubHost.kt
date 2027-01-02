package app.pixelmark.hylo.ui.inbox

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.network.inbox.parseHermesInboxPairUri
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import app.pixelmark.hylo.ui.routines.CronInboxPane
import app.pixelmark.hylo.ui.routines.GatewayInboxEntry
import app.pixelmark.hylo.ui.routines.RoutinesUiState
import app.pixelmark.hylo.ui.routines.RoutinesViewModel

/**
 * Reusable Hermes Inbox workspace + companion modal sheets (Pairing, Create Kanban Card,
 * Job Rule Editor, and Notification Rules sheet). Shared between the promoted top-level
 * Inbox destination and the fallback `Routines > Inbox` tab when the user hides Inbox
 * from the primary navigation bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyloInboxHubHost(
    routinesUiState: RoutinesUiState,
    routinesViewModel: RoutinesViewModel,
    onOpenSession: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    modifier: Modifier = Modifier,
    onLaunchTemplatePrompt: (profileName: String, prompt: String, sendImmediately: Boolean) -> Unit = { _, _, _ -> },
    inboxBindings: InboxHubBindings? = null,
    onOpenNotificationSettings: (() -> Unit)? = null,
    onOpenKanbanTask: ((boardSlug: String?, taskId: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var showPairingSheet by rememberSaveable { mutableStateOf(false) }
    var pairingInitialUri by rememberSaveable { mutableStateOf<String?>(null) }
    var showRulesSheet by rememberSaveable { mutableStateOf(false) }
    var editingJobRule by remember { mutableStateOf<InboxJobRuleEntity?>(null) }
    var pendingKanbanCardDraft by remember { mutableStateOf<KanbanCardDraft?>(null) }

    val pendingUri = inboxBindings?.pendingPairUri
    LaunchedEffect(pendingUri) {
        if (!pendingUri.isNullOrBlank()) {
            pairingInitialUri = pendingUri
            showPairingSheet = true
            inboxBindings.onConsumePendingPairUri()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (inboxBindings != null) {
            val workspaceState = remember(
                inboxBindings.uiState,
                routinesUiState.profiles,
                routinesUiState.inboxItems,
                routinesUiState.gatewayInboxEntries,
                routinesUiState.gatewayInboxFilter,
                routinesUiState.gatewayInboxSearchQuery,
                routinesUiState.gatewayInboxSortOrder,
                routinesUiState.gatewayInboxGroupByJob,
                routinesUiState.gatewayInboxExpandedGroupIds,
                routinesUiState.failedInboxProfiles,
                routinesUiState.gatewayInboxStatusMessage,
                routinesUiState.canUndoGatewayInboxAction,
                routinesUiState.activeProfileName,
                routinesUiState.cronJobs,
                routinesUiState.activeBoardSlug,
            ) {
                mapToWorkspaceState(
                    uiState = inboxBindings.uiState,
                    profiles = routinesUiState.profiles,
                    fallbackGatewayItems = routinesUiState.inboxItems,
                    activeProfileName = routinesUiState.activeProfileName,
                    knownCronJobs = routinesUiState.cronJobs,
                    activeKanbanBoardSlug = routinesUiState.activeBoardSlug,
                ).copy(
                    gatewayInboxEntries = routinesUiState.gatewayInboxEntries,
                    gatewayInboxFilter = routinesUiState.gatewayInboxFilter,
                    gatewayInboxSearchQuery = routinesUiState.gatewayInboxSearchQuery,
                    gatewayInboxSortOrder = routinesUiState.gatewayInboxSortOrder,
                    gatewayInboxGroupByJob = routinesUiState.gatewayInboxGroupByJob,
                    gatewayInboxExpandedGroupIds = routinesUiState.gatewayInboxExpandedGroupIds,
                    failedInboxProfiles = routinesUiState.failedInboxProfiles,
                    gatewayInboxStatusMessage = routinesUiState.gatewayInboxStatusMessage,
                    canUndoGatewayInboxAction = routinesUiState.canUndoGatewayInboxAction,
                )
            }
            HermesInboxWorkspace(
                state = workspaceState,
                onSelectLane = inboxBindings.onSelectLane,
                onSelectFilter = inboxBindings.onSelectFilter,
                onSelectDigestCategory = inboxBindings.onSelectDigestCategory,
                onSelectProfileFilter = inboxBindings.onSelectProfile,
                onSearchQueryChange = inboxBindings.onSearchQueryChange,
                onRefresh = {
                    inboxBindings.onRefresh()
                    routinesViewModel.requestInboxRefresh(forceArchivedSync = true)
                },
                onSelectItem = { item -> inboxBindings.onSelectItem(item.remoteId) },
                onDismissSelectedItem = inboxBindings.onDismissSelectedItem,
                onToggleRead = { item -> inboxBindings.onToggleRead(item.remoteId, !item.read) },
                onToggleStar = { item -> inboxBindings.onToggleStar(item.remoteId, !item.starred) },
                onSnoozeUntil = { item, until -> inboxBindings.onSnoozeUntil(item.remoteId, until) },
                onToggleArchive = { item -> inboxBindings.onToggleArchive(item.remoteId, !item.archived) },
                onUndoLastItemAction = inboxBindings.onUndoLastItemAction,
                onDismissStatus = inboxBindings.onDismissStatus,
                onDismissError = inboxBindings.onDismissError,
                onMarkAllRead = inboxBindings.onMarkAllRead,
                onSetGroupByJob = inboxBindings.onSetGroupByJob,
                onSetSortOrder = inboxBindings.onSetSortOrder,
                onToggleGroupExpanded = inboxBindings.onToggleGroupExpanded,
                onEnterSelectionMode = inboxBindings.onEnterSelectionMode,
                onToggleItemSelection = inboxBindings.onToggleItemSelection,
                onSelectAllVisible = inboxBindings.onSelectAllVisible,
                onClearSelection = inboxBindings.onClearSelection,
                onBulkSetRead = inboxBindings.onBulkSetRead,
                onBulkSetArchived = inboxBindings.onBulkSetArchived,
                onBulkSnooze = inboxBindings.onBulkSnooze,
                onLoadMore = inboxBindings.onLoadMore,
                onDiscussInChat = { item ->
                    val prompt = HermesInboxRepository.buildDiscussInChatPrompt(item)
                    val targetProfile = item.profileName.ifBlank { routinesUiState.activeProfileName }
                    onLaunchTemplatePrompt(targetProfile, prompt, false)
                },
                onExecuteAction = { action ->
                    when (action) {
                        is InboxItemAction.OpenKanbanCard -> {
                            if (onOpenKanbanTask != null) {
                                onOpenKanbanTask(action.boardSlug, action.taskId)
                            } else {
                                routinesViewModel.openKanbanCardFromInbox(
                                    boardSlug = action.boardSlug,
                                    taskId = action.taskId,
                                )
                            }
                        }
                        is InboxItemAction.CreateKanbanCard -> {
                            routinesViewModel.ensureKanbanBoardsLoaded()
                            pendingKanbanCardDraft = action.draft
                        }
                        is InboxItemAction.OpenExternalUrl -> {
                            openSafeHyloUrl(context, action.url)
                        }
                        is InboxItemAction.ChatWithPrompt -> {
                            val targetProfile = action.profileName
                                ?.takeIf { it.isNotBlank() }
                                ?: routinesUiState.activeProfileName
                            onLaunchTemplatePrompt(targetProfile, action.prompt, false)
                        }
                        is InboxItemAction.TriggerRoutine -> {
                            val matchedJob = routinesUiState.cronJobs.firstOrNull { job ->
                                job.id.equals(action.jobId, ignoreCase = true) &&
                                    job.effectiveProfile.equals(action.profileName, ignoreCase = true)
                            } ?: routinesUiState.cronJobs.firstOrNull { job ->
                                job.id.equals(action.jobId, ignoreCase = true)
                            }
                            if (matchedJob != null) {
                                if (action.isResume) {
                                    routinesViewModel.pauseOrResumeCronRoutine(matchedJob)
                                } else {
                                    routinesViewModel.triggerCronRoutine(matchedJob)
                                }
                            }
                        }
                        is InboxItemAction.OpenSourceSession -> {
                            onOpenSession(
                                routinesUiState.machine?.machineId.orEmpty(),
                                action.profileName.ifBlank { routinesUiState.activeProfileName },
                                action.sessionId,
                                action.sessionTitle.ifBlank { "Source Chat" },
                                "",
                            )
                        }
                    }
                },
                onOpenRules = {
                    if (onOpenNotificationSettings != null) {
                        onOpenNotificationSettings()
                    } else {
                        showRulesSheet = true
                    }
                },
                onOpenJobRules = { item ->
                    val rule = inboxBindings.findJobRule(item.profileName, item.groupKey)
                    if (rule != null) {
                        editingJobRule = rule
                    } else {
                        showRulesSheet = true
                    }
                },
                onOpenPairing = {
                    pairingInitialUri = null
                    showPairingSheet = true
                },
                onOpenFallbackGatewayItem = { item ->
                    val entry = GatewayInboxEntry(
                        profileName = routinesUiState.activeProfileName,
                        item = item,
                    )
                    routinesViewModel.openGatewayInboxEntry(entry)
                    onOpenSession(
                        routinesUiState.machine?.machineId.orEmpty(),
                        routinesUiState.activeProfileName,
                        item.sessionId,
                        item.jobName.ifBlank { "Routine Run" },
                        "",
                    )
                },
                onToggleFallbackGatewayItemRead = { item ->
                    routinesViewModel.markInboxItemRead(
                        item.sessionId,
                        read = item.unread,
                        profileOverride = routinesUiState.activeProfileName,
                    )
                },
                onSelectGatewayFilter = routinesViewModel::selectGatewayInboxFilter,
                onGatewaySearchQueryChange = routinesViewModel::updateGatewayInboxSearchQuery,
                onToggleGatewaySortOrder = routinesViewModel::toggleGatewayInboxSortOrder,
                onToggleGatewayGroupByJob = routinesViewModel::toggleGatewayInboxGroupByJob,
                onToggleGatewayGroupExpanded = routinesViewModel::toggleGatewayInboxGroupExpanded,
                onOpenGatewayEntry = { entry ->
                    routinesViewModel.openGatewayInboxEntry(entry)
                    onOpenSession(
                        routinesUiState.machine?.machineId.orEmpty(),
                        entry.profileName.ifBlank { routinesUiState.activeProfileName },
                        entry.item.sessionId,
                        entry.item.jobName.ifBlank { "Routine Run" },
                        "",
                    )
                },
                onToggleGatewayEntryRead = { entry ->
                    routinesViewModel.markInboxItemRead(
                        entry.item.sessionId,
                        read = entry.item.unread,
                        profileOverride = entry.profileName,
                    )
                },
                onArchiveGatewayEntry = { entry, archived ->
                    routinesViewModel.archiveGatewayInboxEntries(listOf(entry), archived = archived)
                },
                onUndoGatewayAction = routinesViewModel::undoLastGatewayInboxAction,
                onDismissGatewayStatus = routinesViewModel::dismissGatewayInboxStatus,
                onOpenExternalUrl = { url -> openSafeHyloUrl(context, url) },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CronInboxPane(
                uiState = routinesUiState,
                viewModel = routinesViewModel,
                onOpenSession = onOpenSession,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (showPairingSheet && inboxBindings != null) {
        InboxPairingSheet(
            onDismiss = {
                showPairingSheet = false
                pairingInitialUri = null
                inboxBindings.onDismissError()
            },
            onSubmit = { submission ->
                inboxBindings.onPairServer(submission) {
                    showPairingSheet = false
                    pairingInitialUri = null
                }
            },
            initialPairUri = pairingInitialUri?.let { parseHermesInboxPairUri(it) },
            isSubmitting = inboxBindings.uiState.isBusy,
            errorMessage = inboxBindings.uiState.errorMessage,
        )
    }

    val kanbanDraftTarget = pendingKanbanCardDraft
    if (kanbanDraftTarget != null) {
        val assigneeOptions = remember(routinesUiState.profiles, routinesUiState.kanbanAssignees) {
            (routinesUiState.profiles.map { it.profileName } + routinesUiState.kanbanAssignees)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        }
        InboxCreateKanbanCardSheet(
            draft = kanbanDraftTarget,
            boards = routinesUiState.kanbanBoards,
            activeBoardSlug = routinesUiState.activeBoardSlug,
            assigneeOptions = assigneeOptions,
            isBusy = routinesUiState.isBusy,
            onDismiss = { pendingKanbanCardDraft = null },
            onCreate = { boardSlug, title, body, assignee, priority, openBoardAfter ->
                routinesViewModel.createKanbanTask(
                    title = title,
                    body = body,
                    assignee = assignee,
                    priority = priority,
                    boardOverride = boardSlug,
                    openAfterCreate = openBoardAfter,
                    onComplete = { pendingKanbanCardDraft = null },
                )
            },
        )
    }

    val ruleTarget = editingJobRule
    if (ruleTarget != null && inboxBindings != null) {
        JobRuleBottomSheet(
            rule = ruleTarget,
            onDismiss = { editingJobRule = null },
            onSave = { request ->
                inboxBindings.onUpdateJobRule(ruleTarget.profileName, ruleTarget.jobId, request)
                editingJobRule = null
            },
        )
    }

    if (showRulesSheet && inboxBindings != null) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        HyloBottomSheet(
            onDismissRequest = { showRulesSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.inbox_notification_rules_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                NotificationControlPlanePane(
                    blockedChannels = inboxBindings.blockedChannels,
                    muteAllUntilEpochSec = inboxBindings.server?.muteAllUntilEpochSec,
                    schedules = inboxBindings.schedules,
                    quietBreakthrough = inboxBindings.server?.quietBreakthrough ?: "critical",
                    dndHard = inboxBindings.server?.dndHard == true,
                    heldDigestCount = inboxBindings.server?.heldDigestCount ?: 0,
                    nextDigestAtEpochSec = inboxBindings.server?.nextDigestAtEpochSec,
                    isDigestBusy = inboxBindings.uiState.isBusy,
                    auditEvents = inboxBindings.notificationEvents,
                    server = inboxBindings.server,
                    isFossFlavor = inboxBindings.isFossFlavor,
                    installedDistributors = inboxBindings.installedDistributors,
                    activeDistributor = inboxBindings.activeDistributor,
                    pushRegistered = inboxBindings.server?.pushEnabled == true,
                    onOpenChannelSettings = inboxBindings.onOpenChannelSettings,
                    onMuteDurationSeconds = { sec -> inboxBindings.onMuteAll(sec) },
                    onMuteUntil8Am = { sec -> inboxBindings.onMuteAll(sec) },
                    onResumeAlerts = { inboxBindings.onMuteAll(null) },
                    onSelectBreakthrough = inboxBindings.onSetQuietBreakthrough,
                    onToggleHardDnd = inboxBindings.onSetHardDnd,
                    onEditQuietWindow = inboxBindings.onUpdateQuietWindow,
                    onDeliverDigestNow = inboxBindings.onDeliverDigestNow,
                    onToggleSchedule = { scheduleId, enabled ->
                        inboxBindings.schedules.firstOrNull { it.scheduleId == scheduleId }?.let { sched ->
                            inboxBindings.onToggleDigestSchedule(sched, enabled)
                        }
                    },
                    onPairServer = {
                        showRulesSheet = false
                        showPairingSheet = true
                    },
                    onUnpairServer = {
                        inboxBindings.onUnpairServer()
                        showRulesSheet = false
                    },
                    onSelectDistributor = inboxBindings.onSelectPushDistributor,
                    onDisablePush = inboxBindings.onDisablePush,
                    errorMessage = inboxBindings.uiState.errorMessage,
                    statusMessage = inboxBindings.uiState.statusMessage,
                    onDismissError = inboxBindings.onDismissError,
                    onDismissStatus = inboxBindings.onDismissStatus,
                )
            }
        }
    }
}
