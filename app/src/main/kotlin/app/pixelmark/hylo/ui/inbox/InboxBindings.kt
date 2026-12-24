package app.pixelmark.hylo.ui.inbox

import android.content.Context
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import app.pixelmark.hylo.system.notifications.InboxPushTransport
import java.time.ZoneId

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
    val pendingPairUri: String? = null,
    val onConsumePendingPairUri: () -> Unit = {},
) {
    val server: InboxServerEntity?
        get() = uiState.server

    val isPaired: Boolean
        get() = uiState.isPaired

    val totalUnreadCount: Int
        get() = uiState.unreadInboxCount + uiState.unreadDigestsCount

    val latestUnreadExplicitItem: InboxItemEntity?
        get() = uiState.items.firstOrNull { !it.read && !it.archived && it.lane != InboxItemEntity.LANE_ACTIVITY }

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

fun buildInboxHubBindings(
    context: Context,
    uiState: HermesInboxUiState,
    viewModel: HermesInboxViewModel,
    pushTransport: InboxPushTransport?,
    pendingPairUri: String? = null,
    onConsumePendingPairUri: () -> Unit = {},
): InboxHubBindings {
    val activePushTransport = pushTransport?.takeIf { it.isSupported }
    val isFoss = activePushTransport != null
    val distributors = activePushTransport?.findInstalledDistributors(context).orEmpty()
    val activeDist = uiState.server?.pushDistributor?.takeIf { it.isNotBlank() }
        ?: activePushTransport?.readConfiguredDistributor(context)
    val blocked = InboxNotificationChannels.detectBlockedChannels(context)

    return InboxHubBindings(
        uiState = uiState,
        isFossFlavor = isFoss,
        installedDistributors = distributors,
        activeDistributor = activeDist,
        blockedChannels = blocked,
        onSelectLane = viewModel::selectLane,
        onSelectFilter = { filter ->
            when (filter) {
                InboxWorkspaceFilter.LATEST_PER_JOB ->
                    viewModel.setActivityLatestPerJob(!uiState.activityLatestPerJob)
                InboxWorkspaceFilter.ALL -> {
                    viewModel.selectInboxFilter(InboxFilterChip.ALL)
                    viewModel.selectDigestFilter(DigestCategoryChip.ALL)
                }
                InboxWorkspaceFilter.ATTENTION -> viewModel.selectInboxFilter(InboxFilterChip.ATTENTION)
                InboxWorkspaceFilter.KANBAN -> viewModel.selectInboxFilter(InboxFilterChip.KANBAN)
                InboxWorkspaceFilter.FILES -> viewModel.selectInboxFilter(InboxFilterChip.FILES)
                InboxWorkspaceFilter.STARRED -> {
                    if (uiState.selectedLane == InboxWorkspaceLane.DIGESTS) {
                        viewModel.selectDigestFilter(DigestCategoryChip.STARRED)
                    } else {
                        viewModel.selectInboxFilter(InboxFilterChip.STARRED)
                    }
                }
                InboxWorkspaceFilter.SNOOZED -> viewModel.selectInboxFilter(InboxFilterChip.SNOOZED)
                InboxWorkspaceFilter.ARCHIVE -> {
                    if (uiState.selectedLane == InboxWorkspaceLane.DIGESTS) {
                        viewModel.selectDigestFilter(DigestCategoryChip.ARCHIVE)
                    } else {
                        viewModel.selectInboxFilter(InboxFilterChip.ARCHIVE)
                    }
                }
            }
        },
        onSelectDigestCategory = { category ->
            val chip = when (category?.lowercase()) {
                "digest", "digests" -> DigestCategoryChip.DIGESTS
                "report", "reports" -> DigestCategoryChip.REPORTS
                "briefing", "briefings" -> DigestCategoryChip.BRIEFINGS
                else -> DigestCategoryChip.ALL
            }
            viewModel.selectDigestFilter(chip)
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
            pushTransport?.unregisterDistributor(context)
            viewModel.unpairServer()
        },
        onMuteAll = viewModel::muteAll,
        onSetHardDnd = viewModel::setHardDnd,
        onSetQuietBreakthrough = viewModel::setQuietBreakthrough,
        onUpdateQuietWindow = { edit ->
            val machineId = uiState.machineId ?: return@InboxHubBindings
            val existingQuiet = uiState.schedules.firstOrNull { it.kind == InboxScheduleEntity.KIND_QUIET_HOURS }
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
            val others = uiState.schedules.filterNot { it.scheduleId == updatedQuiet.scheduleId }
            viewModel.updateSchedules(others + updatedQuiet)
        },
        onToggleDigestSchedule = { schedule, enabled ->
            val updated = uiState.schedules.map {
                if (it.scheduleId == schedule.scheduleId) it.copy(enabled = enabled) else it
            }
            viewModel.updateSchedules(updated)
        },
        onDeliverDigestNow = viewModel::flushDigestNow,
        onUpdateJobRule = viewModel::updateJobRule,
        onSelectPushDistributor = { distributor ->
            val machineId = uiState.machineId
            if (!machineId.isNullOrBlank()) {
                pushTransport?.registerDistributor(context, machineId, distributor)
            }
        },
        onDisablePush = {
            pushTransport?.unregisterDistributor(context)
        },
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
        pendingPairUri = pendingPairUri,
        onConsumePendingPairUri = onConsumePendingPairUri,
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
        InboxWorkspaceLane.ACTIVITY -> if (uiState.activityLatestPerJob) {
            InboxWorkspaceFilter.LATEST_PER_JOB
        } else {
            InboxWorkspaceFilter.ALL
        }
    }
    val digestCategory = when (uiState.digestFilter) {
        DigestCategoryChip.DIGESTS -> "digest"
        DigestCategoryChip.REPORTS -> "report"
        DigestCategoryChip.BRIEFINGS -> "briefing"
        else -> null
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
        selectedItemId = uiState.selectedItem?.remoteId,
        selectedItem = uiState.selectedItem,
        isLoadingFullBody = uiState.isLoadingItemDetail,
        isRefreshing = uiState.isSyncing,
        activeLane = uiState.selectedLane,
        activeFilter = activeFilter,
        selectedDigestCategory = digestCategory,
        availableDigestCategories = listOf("digest", "report", "briefing"),
        selectedProfileFilter = uiState.selectedProfile,
        availableProfiles = uiState.availableProfiles,
        searchQuery = uiState.searchQuery,
        inboxUnreadCount = uiState.unreadInboxCount,
        digestsUnreadCount = uiState.unreadDigestsCount,
        attentionCount = uiState.unreadAttentionCount,
        isMutedAll = isMutedAll,
        isQuietActive = server?.dndHard == true || (server?.heldQuietCount ?: 0) > 0,
        syncError = uiState.errorMessage ?: server?.lastSyncError,
        profiles = profiles,
        fallbackGatewayItems = fallbackGatewayItems,
        activeProfileName = activeProfileName,
        knownCronJobs = knownCronJobs,
        activeKanbanBoardSlug = activeKanbanBoardSlug,
        notificationProvenanceByItemId = provenanceByItem,
    )
}
