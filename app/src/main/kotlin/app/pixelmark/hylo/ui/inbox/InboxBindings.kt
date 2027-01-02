package app.pixelmark.hylo.ui.inbox

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxListItem
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.prefs.InboxSortOrder
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.system.notifications.HyloUnifiedPushTransport
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import app.pixelmark.hylo.system.notifications.InboxPushTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Immutable snapshot of OS notification channel and UnifiedPush distributor state loaded off the
 * main thread so Compose recompositions never run synchronous Binder IPC or disk reads.
 */
@Immutable
data class InboxSystemStatusSnapshot(
    val installedDistributors: List<String> = emptyList(),
    val configuredDistributor: String? = null,
    val blockedChannels: List<InboxNotificationChannels.Spec> = emptyList(),
    val pushRegistered: Boolean = false,
)

internal fun loadInboxSystemStatusSnapshot(
    context: Context,
    pushTransport: InboxPushTransport?,
    detectBlockedChannels: (Context) -> List<InboxNotificationChannels.Spec> =
        InboxNotificationChannels::detectBlockedChannels,
): InboxSystemStatusSnapshot {
    val activePushTransport = pushTransport?.takeIf { it.isSupported }
    return InboxSystemStatusSnapshot(
        installedDistributors = activePushTransport?.findInstalledDistributors(context).orEmpty(),
        configuredDistributor = activePushTransport?.readConfiguredDistributor(context),
        blockedChannels = detectBlockedChannels(context),
        pushRegistered = activePushTransport != null && HyloUnifiedPushTransport.isPushRegistered(context),
    )
}

/**
 * Unified UI bridge carrying reactive Hermes Inbox state and actions into
 * `RoutinesHubScreen`, `ChatsHubScreen`, `AppSettingsScreen`, and `NotificationSettingsSubScreen`
 * without breaking existing test constructors.
 */
data class InboxHubBindings(
    val uiState: HermesInboxUiState,
    val isFossFlavor: Boolean = BuildConfig.ENABLE_KEEP_ALIVE_FGS,
    val installedDistributors: List<String> = emptyList(),
    val activeDistributor: String? = null,
    val blockedChannels: List<InboxNotificationChannels.Spec> = emptyList(),
    val pushRegistered: Boolean = false,
    val onSelectLane: (InboxWorkspaceLane) -> Unit = {},
    val onSelectFilter: (InboxWorkspaceFilter) -> Unit = {},
    val onSelectDigestCategory: (String?) -> Unit = {},
    val onSelectProfile: (String?) -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSelectItem: (Long) -> Unit = {},
    val onDismissSelectedItem: () -> Unit = {},
    val onToggleRead: (Long, Boolean) -> Unit = { _, _ -> },
    val onToggleStar: (Long, Boolean) -> Unit = { _, _ -> },
    val onSnoozeUntil: (Long, Double?) -> Unit = { _, _ -> },
    val onToggleArchive: (Long, Boolean) -> Unit = { _, _ -> },
    val onUndoLastItemAction: () -> Unit = {},
    val onMarkAllRead: () -> Unit = {},
    val onPairServer: (InboxPairingSubmission, () -> Unit) -> Unit = { _, _ -> },
    val onUnpairServer: () -> Unit = {},
    val onMuteAll: (Double?) -> Unit = {},
    val onSetHardDnd: (Boolean) -> Unit = {},
    val onSetQuietBreakthrough: (String) -> Unit = {},
    val onUpdateQuietWindow: (QuietWindowEdit) -> Unit = {},
    val onToggleDigestSchedule: (InboxScheduleEntity, Boolean) -> Unit = { _, _ -> },
    val onDeliverDigestNow: () -> Unit = {},
    val onUpdateJobRule: (profileName: String, jobId: String, request: InboxJobRuleUpdateRequest) -> Unit = { _, _, _ -> },
    val onSelectPushDistributor: (String) -> Unit = {},
    val onDisablePush: () -> Unit = {},
    val onOpenChannelSettings: (String) -> Unit = {},
    val onDismissStatus: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSetGroupByJob: (Boolean) -> Unit = {},
    val onSetSortOrder: (InboxSortOrder) -> Unit = {},
    val onToggleGroupExpanded: (String) -> Unit = {},
    val onEnterSelectionMode: (Long) -> Unit = {},
    val onToggleItemSelection: (Long) -> Unit = {},
    val onSelectAllVisible: () -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onBulkSetRead: (Boolean) -> Unit = {},
    val onBulkSetArchived: (Boolean) -> Unit = {},
    val onBulkSnooze: (Double?) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val pendingPairUri: String? = null,
    val onConsumePendingPairUri: () -> Unit = {},
) {
    val server: InboxServerEntity?
        get() = uiState.server

    val isPaired: Boolean
        get() = uiState.isPaired

    val totalUnreadCount: Int
        get() = uiState.unreadInboxCount

    val latestUnreadExplicitItem: InboxListItem?
        get() = uiState.latestUnreadExplicitItem

    val jobRules: List<InboxJobRuleEntity>
        get() = uiState.jobRules

    val schedules: List<InboxScheduleEntity>
        get() = uiState.schedules

    val notificationEvents: List<InboxNotificationEventEntity>
        get() = uiState.notificationEvents

    fun findJobRule(profileName: String, jobId: String): InboxJobRuleEntity? =
        uiState.jobRules.firstOrNull {
            it.profileName.equals(profileName, ignoreCase = true) && it.jobId == jobId
        }
}

private class InboxHubCallbacks(
    val onSelectLane: (InboxWorkspaceLane) -> Unit,
    val onSelectFilter: (InboxWorkspaceFilter) -> Unit,
    val onSelectDigestCategory: (String?) -> Unit,
    val onSelectProfile: (String?) -> Unit,
    val onSearchQueryChange: (String) -> Unit,
    val onRefresh: () -> Unit,
    val onSelectItem: (Long) -> Unit,
    val onDismissSelectedItem: () -> Unit,
    val onToggleRead: (Long, Boolean) -> Unit,
    val onToggleStar: (Long, Boolean) -> Unit,
    val onSnoozeUntil: (Long, Double?) -> Unit,
    val onToggleArchive: (Long, Boolean) -> Unit,
    val onUndoLastItemAction: () -> Unit,
    val onMarkAllRead: () -> Unit,
    val onPairServer: (InboxPairingSubmission, () -> Unit) -> Unit,
    val onUnpairServer: () -> Unit,
    val onMuteAll: (Double?) -> Unit,
    val onSetHardDnd: (Boolean) -> Unit,
    val onSetQuietBreakthrough: (String) -> Unit,
    val onUpdateQuietWindow: (QuietWindowEdit) -> Unit,
    val onToggleDigestSchedule: (InboxScheduleEntity, Boolean) -> Unit,
    val onDeliverDigestNow: () -> Unit,
    val onUpdateJobRule: (profileName: String, jobId: String, request: InboxJobRuleUpdateRequest) -> Unit,
    val onSelectPushDistributor: (String) -> Unit,
    val onDisablePush: () -> Unit,
    val onOpenChannelSettings: (String) -> Unit,
    val onDismissStatus: () -> Unit,
    val onDismissError: () -> Unit,
    val onSetGroupByJob: (Boolean) -> Unit,
    val onSetSortOrder: (InboxSortOrder) -> Unit,
    val onToggleGroupExpanded: (String) -> Unit,
    val onEnterSelectionMode: (Long) -> Unit,
    val onToggleItemSelection: (Long) -> Unit,
    val onSelectAllVisible: () -> Unit,
    val onClearSelection: () -> Unit,
    val onBulkSetRead: (Boolean) -> Unit,
    val onBulkSetArchived: (Boolean) -> Unit,
    val onBulkSnooze: (Double?) -> Unit,
    val onLoadMore: () -> Unit,
    val onConsumePendingPairUri: () -> Unit,
)

private fun createInboxHubCallbacks(
    context: Context,
    viewModel: HermesInboxViewModel,
    currentUiState: () -> HermesInboxUiState,
    onUnpairPush: () -> Unit,
    onSelectPushDistributorAction: (machineId: String, distributor: String) -> Unit,
    onDisablePushAction: () -> Unit,
    onConsumePendingPairUri: () -> Unit,
): InboxHubCallbacks = InboxHubCallbacks(
    onSelectLane = viewModel::selectLane,
    onSelectFilter = { filter ->
        val state = currentUiState()
        when (filter) {
            InboxWorkspaceFilter.LATEST_PER_JOB ->
                viewModel.setActivityLatestPerJob(!state.activityLatestPerJob)
            InboxWorkspaceFilter.ALL -> {
                when (state.selectedLane) {
                    InboxWorkspaceLane.INBOX -> viewModel.selectInboxFilter(InboxFilterChip.ALL)
                    InboxWorkspaceLane.DIGESTS -> viewModel.selectDigestFilter(DigestCategoryChip.ALL)
                    InboxWorkspaceLane.ACTIVITY -> viewModel.selectActivityFilter(ActivityFilterChip.ALL)
                }
            }
            InboxWorkspaceFilter.UNREAD -> viewModel.selectInboxFilter(InboxFilterChip.UNREAD)
            InboxWorkspaceFilter.ATTENTION -> {
                if (state.selectedLane == InboxWorkspaceLane.ACTIVITY) {
                    viewModel.selectActivityFilter(ActivityFilterChip.ATTENTION)
                } else {
                    viewModel.selectInboxFilter(InboxFilterChip.ATTENTION)
                }
            }
            InboxWorkspaceFilter.KANBAN -> viewModel.selectInboxFilter(InboxFilterChip.KANBAN)
            InboxWorkspaceFilter.FILES -> viewModel.selectInboxFilter(InboxFilterChip.FILES)
            InboxWorkspaceFilter.STARRED -> {
                when (state.selectedLane) {
                    InboxWorkspaceLane.DIGESTS -> viewModel.selectDigestFilter(DigestCategoryChip.STARRED)
                    InboxWorkspaceLane.ACTIVITY -> viewModel.selectActivityFilter(ActivityFilterChip.STARRED)
                    InboxWorkspaceLane.INBOX -> viewModel.selectInboxFilter(InboxFilterChip.STARRED)
                }
            }
            InboxWorkspaceFilter.SNOOZED -> viewModel.selectInboxFilter(InboxFilterChip.SNOOZED)
            InboxWorkspaceFilter.ARCHIVE -> {
                when (state.selectedLane) {
                    InboxWorkspaceLane.DIGESTS -> viewModel.selectDigestFilter(DigestCategoryChip.ARCHIVE)
                    InboxWorkspaceLane.ACTIVITY -> viewModel.selectActivityFilter(ActivityFilterChip.ARCHIVE)
                    InboxWorkspaceLane.INBOX -> viewModel.selectInboxFilter(InboxFilterChip.ARCHIVE)
                }
            }
        }
    },
    onSelectDigestCategory = { category ->
        if (currentUiState().selectedLane == InboxWorkspaceLane.DIGESTS) {
            val chip = when (category?.lowercase()) {
                "digest", "digests" -> DigestCategoryChip.DIGESTS
                "report", "reports" -> DigestCategoryChip.REPORTS
                "briefing", "briefings" -> DigestCategoryChip.BRIEFINGS
                else -> DigestCategoryChip.ALL
            }
            viewModel.selectDigestFilter(chip)
        } else {
            viewModel.selectTypeFilter(category)
            if (category == null) {
                viewModel.selectDigestFilter(DigestCategoryChip.ALL)
            }
        }
    },
    onSelectProfile = viewModel::selectProfile,
    onSearchQueryChange = viewModel::updateSearchQuery,
    onRefresh = { viewModel.syncNow(includeRulesAndEvents = true) },
    onSelectItem = viewModel::openItem,
    onDismissSelectedItem = viewModel::closeItem,
    onToggleRead = viewModel::setItemRead,
    onToggleStar = viewModel::setItemStarred,
    onSnoozeUntil = viewModel::snoozeItem,
    onToggleArchive = viewModel::setItemArchived,
    onUndoLastItemAction = viewModel::undoLastItemAction,
    onMarkAllRead = viewModel::markAllRead,
    onPairServer = { submission, onSuccess ->
        viewModel.pairServer(
            serverUrl = submission.serverUrl,
            pairCode = submission.pairCode,
            deviceName = submission.deviceName,
            allowInsecureLanHttp = submission.allowInsecureLanHttp,
            cfAccessId = submission.cfAccessClientId,
            cfAccessSecret = submission.cfAccessClientSecret,
            onSuccess = onSuccess,
        )
    },
    onUnpairServer = {
        onUnpairPush()
        viewModel.unpairServer()
    },
    onMuteAll = viewModel::muteAll,
    onSetHardDnd = viewModel::setHardDnd,
    onSetQuietBreakthrough = viewModel::setQuietBreakthrough,
    onUpdateQuietWindow = { edit ->
        val state = currentUiState()
        val machineId = state.machineId ?: return@InboxHubCallbacks
        val existingQuiet = state.schedules.firstOrNull { it.kind == InboxScheduleEntity.KIND_QUIET_HOURS }
        val updatedQuiet = (existingQuiet ?: InboxScheduleEntity(
            machineId = machineId,
            scheduleId = 1,
            kind = InboxScheduleEntity.KIND_QUIET_HOURS,
            label = "Quiet Hours",
            enabled = edit.enabled,
            startMinute = edit.startMinute,
            endMinute = edit.endMinute,
            weekdayMask = edit.weekdayMask,
            timezone = ZoneId.systemDefault().id,
            slotMinute = null,
        )).copy(
            enabled = edit.enabled,
            startMinute = edit.startMinute,
            endMinute = edit.endMinute,
            weekdayMask = edit.weekdayMask,
        )
        val others = state.schedules.filterNot { it.scheduleId == updatedQuiet.scheduleId }
        viewModel.updateSchedules(others + updatedQuiet)
    },
    onToggleDigestSchedule = { schedule, enabled ->
        val updated = currentUiState().schedules.map {
            if (it.scheduleId == schedule.scheduleId) it.copy(enabled = enabled) else it
        }
        viewModel.updateSchedules(updated)
    },
    onDeliverDigestNow = viewModel::flushDigestNow,
    onUpdateJobRule = viewModel::updateJobRule,
    onSelectPushDistributor = { distributor ->
        val machineId = currentUiState().machineId
        if (!machineId.isNullOrBlank()) {
            onSelectPushDistributorAction(machineId, distributor)
        }
    },
    onDisablePush = onDisablePushAction,
    onOpenChannelSettings = { channelId ->
        runCatching {
            context.startActivity(
                InboxNotificationChannels.channelSettingsIntent(context, channelId).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    },
    onDismissStatus = viewModel::dismissStatusMessage,
    onDismissError = viewModel::dismissErrorMessage,
    onSetGroupByJob = viewModel::setGroupByJob,
    onSetSortOrder = viewModel::setSortOrder,
    onToggleGroupExpanded = viewModel::toggleGroupExpanded,
    onEnterSelectionMode = viewModel::enterSelectionMode,
    onToggleItemSelection = viewModel::toggleItemSelection,
    onSelectAllVisible = viewModel::selectAllVisible,
    onClearSelection = viewModel::clearSelection,
    onBulkSetRead = viewModel::bulkSetRead,
    onBulkSetArchived = viewModel::bulkSetArchived,
    onBulkSnooze = viewModel::bulkSnooze,
    onLoadMore = viewModel::loadMoreItems,
    onConsumePendingPairUri = onConsumePendingPairUri,
)

private fun assembleInboxHubBindings(
    uiState: HermesInboxUiState,
    isFossFlavor: Boolean,
    systemStatus: InboxSystemStatusSnapshot,
    pendingPairUri: String?,
    callbacks: InboxHubCallbacks,
): InboxHubBindings {
    val activeDist = uiState.server?.pushDistributor?.takeIf { it.isNotBlank() }
        ?: systemStatus.configuredDistributor
    return InboxHubBindings(
        uiState = uiState,
        isFossFlavor = isFossFlavor,
        installedDistributors = systemStatus.installedDistributors,
        activeDistributor = activeDist,
        blockedChannels = systemStatus.blockedChannels,
        pushRegistered = uiState.server?.pushEnabled == true || systemStatus.pushRegistered,
        onSelectLane = callbacks.onSelectLane,
        onSelectFilter = callbacks.onSelectFilter,
        onSelectDigestCategory = callbacks.onSelectDigestCategory,
        onSelectProfile = callbacks.onSelectProfile,
        onSearchQueryChange = callbacks.onSearchQueryChange,
        onRefresh = callbacks.onRefresh,
        onSelectItem = callbacks.onSelectItem,
        onDismissSelectedItem = callbacks.onDismissSelectedItem,
        onToggleRead = callbacks.onToggleRead,
        onToggleStar = callbacks.onToggleStar,
        onSnoozeUntil = callbacks.onSnoozeUntil,
        onToggleArchive = callbacks.onToggleArchive,
        onUndoLastItemAction = callbacks.onUndoLastItemAction,
        onMarkAllRead = callbacks.onMarkAllRead,
        onPairServer = callbacks.onPairServer,
        onUnpairServer = callbacks.onUnpairServer,
        onMuteAll = callbacks.onMuteAll,
        onSetHardDnd = callbacks.onSetHardDnd,
        onSetQuietBreakthrough = callbacks.onSetQuietBreakthrough,
        onUpdateQuietWindow = callbacks.onUpdateQuietWindow,
        onToggleDigestSchedule = callbacks.onToggleDigestSchedule,
        onDeliverDigestNow = callbacks.onDeliverDigestNow,
        onUpdateJobRule = callbacks.onUpdateJobRule,
        onSelectPushDistributor = callbacks.onSelectPushDistributor,
        onDisablePush = callbacks.onDisablePush,
        onOpenChannelSettings = callbacks.onOpenChannelSettings,
        onDismissStatus = callbacks.onDismissStatus,
        onDismissError = callbacks.onDismissError,
        onSetGroupByJob = callbacks.onSetGroupByJob,
        onSetSortOrder = callbacks.onSetSortOrder,
        onToggleGroupExpanded = callbacks.onToggleGroupExpanded,
        onEnterSelectionMode = callbacks.onEnterSelectionMode,
        onToggleItemSelection = callbacks.onToggleItemSelection,
        onSelectAllVisible = callbacks.onSelectAllVisible,
        onClearSelection = callbacks.onClearSelection,
        onBulkSetRead = callbacks.onBulkSetRead,
        onBulkSetArchived = callbacks.onBulkSetArchived,
        onBulkSnooze = callbacks.onBulkSnooze,
        onLoadMore = callbacks.onLoadMore,
        pendingPairUri = pendingPairUri,
        onConsumePendingPairUri = callbacks.onConsumePendingPairUri,
    )
}

/**
 * Remembers [InboxHubBindings] across recompositions while loading OS notification channel and
 * UnifiedPush distributor status asynchronously on [ioDispatcher].
 *
 * Refreshes are triggered on initial composition, every [Lifecycle.Event.ON_RESUME] from
 * [LocalLifecycleOwner], and after push registration/unregistration actions. Overlapping refresh
 * requests are conflated and cancelled on composition disposal.
 */
@Composable
fun rememberInboxHubBindings(
    uiState: HermesInboxUiState,
    viewModel: HermesInboxViewModel,
    pushTransport: InboxPushTransport?,
    pendingPairUri: String? = null,
    onConsumePendingPairUri: () -> Unit = {},
    context: Context = LocalContext.current,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    detectBlockedChannels: (Context) -> List<InboxNotificationChannels.Spec> =
        InboxNotificationChannels::detectBlockedChannels,
): InboxHubBindings {
    val appContext = remember(context) { context.applicationContext ?: context }
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val latestUiState = rememberUpdatedState(uiState)
    val latestOnConsumePendingPairUri = rememberUpdatedState(onConsumePendingPairUri)
    val latestDetectBlockedChannels = rememberUpdatedState(detectBlockedChannels)

    var systemStatus by remember(appContext, pushTransport) {
        mutableStateOf(InboxSystemStatusSnapshot())
    }

    val refreshChannel = remember(appContext, pushTransport, ioDispatcher) {
        Channel<Unit>(Channel.CONFLATED).also { it.trySend(Unit) }
    }
    val triggerRefresh = remember(refreshChannel) {
        {
            refreshChannel.trySend(Unit)
            Unit
        }
    }

    LaunchedEffect(refreshChannel, appContext, pushTransport, ioDispatcher) {
        refreshChannel.receiveAsFlow().collectLatest {
            val refreshed = withContext(ioDispatcher) {
                loadInboxSystemStatusSnapshot(
                    context = appContext,
                    pushTransport = pushTransport,
                    detectBlockedChannels = latestDetectBlockedChannels.value,
                )
            }
            systemStatus = refreshed
        }
    }

    DisposableEffect(lifecycleOwner, triggerRefresh) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                triggerRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val callbacks = remember(
        viewModel,
        pushTransport,
        appContext,
        triggerRefresh,
        coroutineScope,
        ioDispatcher,
    ) {
        createInboxHubCallbacks(
            context = appContext,
            viewModel = viewModel,
            currentUiState = { latestUiState.value },
            onUnpairPush = {
                coroutineScope.launch(ioDispatcher) {
                    pushTransport?.unregisterDistributor(appContext)
                    triggerRefresh()
                }
            },
            onSelectPushDistributorAction = { machineId, distributor ->
                coroutineScope.launch(ioDispatcher) {
                    pushTransport?.registerDistributor(appContext, machineId, distributor)
                    triggerRefresh()
                }
            },
            onDisablePushAction = {
                coroutineScope.launch(ioDispatcher) {
                    pushTransport?.unregisterDistributor(appContext)
                    triggerRefresh()
                }
            },
            onConsumePendingPairUri = { latestOnConsumePendingPairUri.value.invoke() },
        )
    }

    val isFoss = pushTransport?.isSupported == true
    return remember(uiState, isFoss, systemStatus, pendingPairUri, callbacks) {
        assembleInboxHubBindings(
            uiState = uiState,
            isFossFlavor = isFoss,
            systemStatus = systemStatus,
            pendingPairUri = pendingPairUri,
            callbacks = callbacks,
        )
    }
}

/**
 * Pure helper assembling [InboxHubBindings] from a precomputed [InboxSystemStatusSnapshot] without
 * performing synchronous OS IPC or disk reads.
 */
fun buildInboxHubBindings(
    context: Context,
    uiState: HermesInboxUiState,
    viewModel: HermesInboxViewModel,
    pushTransport: InboxPushTransport?,
    systemStatus: InboxSystemStatusSnapshot = InboxSystemStatusSnapshot(),
    pendingPairUri: String? = null,
    onConsumePendingPairUri: () -> Unit = {},
): InboxHubBindings {
    val isFoss = pushTransport?.isSupported == true
    val callbacks = createInboxHubCallbacks(
        context = context,
        viewModel = viewModel,
        currentUiState = { uiState },
        onUnpairPush = { pushTransport?.unregisterDistributor(context) },
        onSelectPushDistributorAction = { machineId, distributor ->
            pushTransport?.registerDistributor(context, machineId, distributor)
        },
        onDisablePushAction = { pushTransport?.unregisterDistributor(context) },
        onConsumePendingPairUri = onConsumePendingPairUri,
    )
    return assembleInboxHubBindings(
        uiState = uiState,
        isFossFlavor = isFoss,
        systemStatus = systemStatus,
        pendingPairUri = pendingPairUri,
        callbacks = callbacks,
    )
}

internal fun mapToWorkspaceState(
    uiState: HermesInboxUiState,
    profiles: List<app.pixelmark.hylo.core.database.entity.AgentProfileEntity>,
    fallbackGatewayItems: List<app.pixelmark.hylo.core.protocol.InboxItem>,
    activeProfileName: String = "default",
    knownCronJobs: List<CronJobItem> = emptyList(),
    activeKanbanBoardSlug: String? = null,
): HermesInboxWorkspaceState {
    val activeFilter = when (uiState.selectedLane) {
        InboxWorkspaceLane.INBOX -> when (uiState.inboxFilter) {
            InboxFilterChip.ALL -> InboxWorkspaceFilter.ALL
            InboxFilterChip.UNREAD -> InboxWorkspaceFilter.UNREAD
            InboxFilterChip.ATTENTION -> InboxWorkspaceFilter.ATTENTION
            InboxFilterChip.KANBAN -> InboxWorkspaceFilter.KANBAN
            InboxFilterChip.FILES -> InboxWorkspaceFilter.FILES
            InboxFilterChip.STARRED -> InboxWorkspaceFilter.STARRED
            InboxFilterChip.SNOOZED -> InboxWorkspaceFilter.SNOOZED
            InboxFilterChip.ARCHIVE -> InboxWorkspaceFilter.ARCHIVE
        }
        InboxWorkspaceLane.DIGESTS -> when (uiState.digestFilter) {
            DigestCategoryChip.STARRED -> InboxWorkspaceFilter.STARRED
            DigestCategoryChip.ARCHIVE -> InboxWorkspaceFilter.ARCHIVE
            else -> InboxWorkspaceFilter.ALL
        }
        InboxWorkspaceLane.ACTIVITY -> when (uiState.activityFilter) {
            ActivityFilterChip.ALL -> InboxWorkspaceFilter.ALL
            ActivityFilterChip.ATTENTION -> InboxWorkspaceFilter.ATTENTION
            ActivityFilterChip.STARRED -> InboxWorkspaceFilter.STARRED
            ActivityFilterChip.ARCHIVE -> InboxWorkspaceFilter.ARCHIVE
        }
    }
    val digestCategory = if (uiState.selectedLane == InboxWorkspaceLane.DIGESTS) {
        when (uiState.digestFilter) {
            DigestCategoryChip.DIGESTS -> "digest"
            DigestCategoryChip.REPORTS -> "report"
            DigestCategoryChip.BRIEFINGS -> "briefing"
            else -> null
        }
    } else {
        uiState.selectedTypeFilter
    }
    val nowSec = System.currentTimeMillis() / 1000.0
    val server = uiState.server
    val isMutedAll = server?.muteAllUntilEpochSec?.let { it > nowSec } == true
    val provenanceByItem = uiState.notificationEvents
        .mapNotNull { evt ->
            val id = evt.itemId ?: return@mapNotNull null
            id to "${evt.decision.replace('_', ' ')}: ${evt.reason}".trim().removeSuffix(":")
        }
        .toMap()

    return HermesInboxWorkspaceState(
        server = server,
        items = uiState.items,
        feedRows = uiState.feedRows,
        hasMoreItems = uiState.hasMoreItems,
        selectedItemId = uiState.selectedItem?.remoteId,
        selectedItem = uiState.selectedItem,
        isLoadingFullBody = uiState.isLoadingItemDetail,
        isRefreshing = uiState.isSyncing,
        activeLane = uiState.selectedLane,
        activeFilter = activeFilter,
        activityLatestPerJob = uiState.activityLatestPerJob,
        groupByJob = uiState.groupByJob,
        sortOrder = uiState.sortOrder,
        expandedGroupIds = uiState.expandedGroupIds,
        isSelectionMode = uiState.isSelectionMode,
        selectedRemoteIds = uiState.selectedRemoteIds,
        autoArchiveDays = uiState.autoArchiveDays,
        autoArchiveLocked = uiState.autoArchiveLocked,
        selectedDigestCategory = digestCategory,
        availableDigestCategories = listOf("digest", "report", "briefing", "kanban", "files", "routine"),
        selectedProfileFilter = uiState.selectedProfile,
        availableProfiles = uiState.availableProfiles,
        profileUnreadCounts = uiState.profileUnreadCounts,
        searchQuery = uiState.searchQuery,
        inboxUnreadCount = uiState.unreadInboxCount,
        digestsUnreadCount = 0,
        attentionCount = uiState.unreadAttentionCount,
        isMutedAll = isMutedAll,
        isQuietActive = server?.dndHard == true || (server?.heldQuietCount ?: 0) > 0,
        syncError = uiState.errorMessage,
        statusMessage = uiState.statusMessage,
        canUndoLastAction = uiState.canUndoLastAction,
        profiles = profiles,
        fallbackGatewayItems = fallbackGatewayItems,
        activeProfileName = activeProfileName,
        knownCronJobs = knownCronJobs,
        activeKanbanBoardSlug = activeKanbanBoardSlug,
        notificationProvenanceByItemId = provenanceByItem,
    )
}
