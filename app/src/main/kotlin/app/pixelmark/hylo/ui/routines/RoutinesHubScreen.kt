package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.network.inbox.parseHermesInboxPairUri
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import app.pixelmark.hylo.ui.common.HubNoticeBanner
import app.pixelmark.hylo.ui.inbox.HermesInboxRepository
import app.pixelmark.hylo.ui.inbox.HermesInboxWorkspace
import app.pixelmark.hylo.ui.inbox.InboxCreateKanbanCardSheet
import app.pixelmark.hylo.ui.inbox.InboxHubBindings
import app.pixelmark.hylo.ui.inbox.InboxItemAction
import app.pixelmark.hylo.ui.inbox.InboxPairingSheet
import app.pixelmark.hylo.ui.inbox.JobRuleBottomSheet
import app.pixelmark.hylo.ui.inbox.KanbanCardDraft
import app.pixelmark.hylo.ui.inbox.NotificationControlPlanePane
import app.pixelmark.hylo.ui.inbox.mapToWorkspaceState
import app.pixelmark.hylo.ui.inbox.resolveOrDraftJobRule
import app.pixelmark.hylo.ui.inbox.secondsUntilNext8Am

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesHubScreen(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    modifier: Modifier = Modifier,
    onLaunchTemplatePrompt: (profileName: String, prompt: String, sendImmediately: Boolean) -> Unit = { _, _, _ -> },
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
    inboxBindings: InboxHubBindings? = null,
    onOpenNotificationSettings: (() -> Unit)? = null,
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

    val effectiveUnreadInboxCount = if (inboxBindings?.isPaired == true) {
        inboxBindings.totalUnreadCount
    } else {
        uiState.unreadInboxCount
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(RoutinesTestTags.ROOT),
    ) {
        // Sub-navigation segmented strip
        HyloConnectedButtonGroup(
            items = RoutinesHubTab.entries,
            selectedItem = uiState.selectedTab,
            onSelect = viewModel::selectTab,
            labelProvider = { tab ->
                if (tab == RoutinesHubTab.INBOX && effectiveUnreadInboxCount > 0) {
                    "${tab.label} ($effectiveUnreadInboxCount)"
                } else {
                    tab.label
                }
            },
            itemTestTag = { "${RoutinesTestTags.TAB_PREFIX}${it.name}" },
            accessibilityRole = Role.Tab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        // Inline status / error banner
        val notice = uiState.notice
        if (notice != null && notice.message.isNotBlank()) {
            HubNoticeBanner(
                notice = notice,
                onDismiss = viewModel::clearBanner,
                onReconnect = onReconnect,
                onSignInAgain = onSignInAgain,
                onRetryFallback = viewModel::refreshCurrentTab,
                dismissContentDescription = "Dismiss message",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (uiState.isLoading && uiState.cronJobs.isEmpty() && uiState.eventTriggers.isEmpty() && uiState.blueprints.isEmpty() && uiState.kanbanColumns.isEmpty() && uiState.inboxItems.isEmpty() && inboxBindings?.isPaired != true) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                HyloLoadingIndicator(contentDescription = "Loading routines")
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (uiState.selectedTab) {
                    RoutinesHubTab.CRON -> {
                        val pairedBindings = inboxBindings?.takeIf { it.isPaired }
                        val isPairedInbox = pairedBindings != null
                        val nowEpochSec = System.currentTimeMillis() / 1000.0
                        val isGlobalMuted = pairedBindings != null && (
                            pairedBindings.server?.dndHard == true ||
                                (pairedBindings.server?.muteAllUntilEpochSec ?: 0.0) > nowEpochSec
                            )
                        CronRoutinesPane(
                            uiState = uiState,
                            viewModel = viewModel,
                            onOpenSession = onOpenSession,
                            onLaunchTemplatePrompt = onLaunchTemplatePrompt,
                            isPairedInbox = isPairedInbox,
                            isPairedInboxGlobalMuted = isGlobalMuted,
                            findPairedJobRule = if (pairedBindings != null) {
                                { profileName, jobId -> pairedBindings.findJobRule(profileName, jobId) }
                            } else {
                                null
                            },
                            onOpenPairedJobRule = if (pairedBindings != null) {
                                { job ->
                                    editingJobRule = pairedBindings.resolveOrDraftJobRule(job)
                                }
                            } else {
                                null
                            },
                            onOpenPairedInboxRules = if (pairedBindings != null) {
                                {
                                    if (onOpenNotificationSettings != null) {
                                        onOpenNotificationSettings()
                                    } else {
                                        showRulesSheet = true
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }

                    RoutinesHubTab.BLUEPRINTS -> BlueprintsGalleryPane(
                        uiState = uiState,
                        viewModel = viewModel,
                    )

                    RoutinesHubTab.INBOX -> {
                        if (inboxBindings != null) {
                            val workspaceState = remember(
                                inboxBindings.uiState,
                                uiState.profiles,
                                uiState.inboxItems,
                                uiState.gatewayInboxEntries,
                                uiState.gatewayInboxFilter,
                                uiState.gatewayInboxSearchQuery,
                                uiState.gatewayInboxSortOrder,
                                uiState.gatewayInboxGroupByJob,
                                uiState.gatewayInboxExpandedGroupIds,
                                uiState.failedInboxProfiles,
                                uiState.gatewayInboxStatusMessage,
                                uiState.canUndoGatewayInboxAction,
                                uiState.activeProfileName,
                                uiState.cronJobs,
                                uiState.activeBoardSlug,
                            ) {
                                mapToWorkspaceState(
                                    uiState = inboxBindings.uiState,
                                    profiles = uiState.profiles,
                                    fallbackGatewayItems = uiState.inboxItems,
                                    activeProfileName = uiState.activeProfileName,
                                    knownCronJobs = uiState.cronJobs,
                                    activeKanbanBoardSlug = uiState.activeBoardSlug,
                                ).copy(
                                    gatewayInboxEntries = uiState.gatewayInboxEntries,
                                    gatewayInboxFilter = uiState.gatewayInboxFilter,
                                    gatewayInboxSearchQuery = uiState.gatewayInboxSearchQuery,
                                    gatewayInboxSortOrder = uiState.gatewayInboxSortOrder,
                                    gatewayInboxGroupByJob = uiState.gatewayInboxGroupByJob,
                                    gatewayInboxExpandedGroupIds = uiState.gatewayInboxExpandedGroupIds,
                                    failedInboxProfiles = uiState.failedInboxProfiles,
                                    gatewayInboxStatusMessage = uiState.gatewayInboxStatusMessage,
                                    canUndoGatewayInboxAction = uiState.canUndoGatewayInboxAction,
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
                                    viewModel.refreshCurrentTab()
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
                                    val targetProfile = item.profileName.ifBlank { uiState.activeProfileName }
                                    onLaunchTemplatePrompt(targetProfile, prompt, false)
                                },
                                onExecuteAction = { action ->
                                    when (action) {
                                        is InboxItemAction.OpenKanbanCard -> {
                                            viewModel.openKanbanCardFromInbox(
                                                boardSlug = action.boardSlug,
                                                taskId = action.taskId,
                                            )
                                        }
                                        is InboxItemAction.CreateKanbanCard -> {
                                            viewModel.ensureKanbanBoardsLoaded()
                                            pendingKanbanCardDraft = action.draft
                                        }
                                        is InboxItemAction.OpenExternalUrl -> {
                                            openSafeHyloUrl(context, action.url)
                                        }
                                        is InboxItemAction.ChatWithPrompt -> {
                                            val targetProfile = action.profileName
                                                ?.takeIf { it.isNotBlank() }
                                                ?: uiState.activeProfileName
                                            onLaunchTemplatePrompt(targetProfile, action.prompt, false)
                                        }
                                        is InboxItemAction.TriggerRoutine -> {
                                            val matchedJob = uiState.cronJobs.firstOrNull { job ->
                                                job.id.equals(action.jobId, ignoreCase = true) &&
                                                    job.effectiveProfile.equals(action.profileName, ignoreCase = true)
                                            } ?: uiState.cronJobs.firstOrNull { job ->
                                                job.id.equals(action.jobId, ignoreCase = true)
                                            }
                                            if (matchedJob != null) {
                                                if (action.isResume) {
                                                    viewModel.pauseOrResumeCronRoutine(matchedJob)
                                                } else {
                                                    viewModel.triggerCronRoutine(matchedJob)
                                                }
                                            }
                                        }
                                        is InboxItemAction.OpenSourceSession -> {
                                            onOpenSession(
                                                uiState.machine?.machineId.orEmpty(),
                                                action.profileName.ifBlank { uiState.activeProfileName },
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
                                    val entry = GatewayInboxEntry(profileName = uiState.activeProfileName, item = item)
                                    viewModel.openGatewayInboxEntry(entry)
                                    onOpenSession(
                                        uiState.machine?.machineId.orEmpty(),
                                        uiState.activeProfileName,
                                        item.sessionId,
                                        item.jobName.ifBlank { "Routine Run" },
                                        "",
                                    )
                                },
                                onToggleFallbackGatewayItemRead = { item ->
                                    viewModel.markInboxItemRead(item.sessionId, read = item.unread, profileOverride = uiState.activeProfileName)
                                },
                                onSelectGatewayFilter = viewModel::selectGatewayInboxFilter,
                                onGatewaySearchQueryChange = viewModel::updateGatewayInboxSearchQuery,
                                onToggleGatewaySortOrder = viewModel::toggleGatewayInboxSortOrder,
                                onToggleGatewayGroupByJob = viewModel::toggleGatewayInboxGroupByJob,
                                onToggleGatewayGroupExpanded = viewModel::toggleGatewayInboxGroupExpanded,
                                onOpenGatewayEntry = { entry ->
                                    viewModel.openGatewayInboxEntry(entry)
                                    onOpenSession(
                                        uiState.machine?.machineId.orEmpty(),
                                        entry.profileName.ifBlank { uiState.activeProfileName },
                                        entry.item.sessionId,
                                        entry.item.jobName.ifBlank { "Routine Run" },
                                        "",
                                    )
                                },
                                onToggleGatewayEntryRead = { entry ->
                                    viewModel.markInboxItemRead(entry.item.sessionId, read = entry.item.unread, profileOverride = entry.profileName)
                                },
                                onArchiveGatewayEntry = { entry, archived ->
                                    viewModel.archiveGatewayInboxEntries(listOf(entry), archived = archived)
                                },
                                onUndoGatewayAction = viewModel::undoLastGatewayInboxAction,
                                onDismissGatewayStatus = viewModel::dismissGatewayInboxStatus,
                                onOpenExternalUrl = { url -> openSafeHyloUrl(context, url) },
                            )
                        } else {
                            CronInboxPane(
                                uiState = uiState,
                                viewModel = viewModel,
                                onOpenSession = onOpenSession,
                            )
                        }
                    }

                    RoutinesHubTab.KANBAN -> KanbanBoardPane(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenSession = onOpenSession,
                    )
                }
            }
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
        val assigneeOptions = remember(uiState.profiles, uiState.kanbanAssignees) {
            (uiState.profiles.map { it.profileName } + uiState.kanbanAssignees)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        }
        InboxCreateKanbanCardSheet(
            draft = kanbanDraftTarget,
            boards = uiState.kanbanBoards,
            activeBoardSlug = uiState.activeBoardSlug,
            assigneeOptions = assigneeOptions,
            isBusy = uiState.isBusy,
            onDismiss = { pendingKanbanCardDraft = null },
            onCreate = { boardSlug, title, body, assignee, priority, openBoardAfter ->
                viewModel.createKanbanTask(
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
                    text = "Inbox Notification Rules",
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

