package app.pixelmark.hylo.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pixelmark.hylo.core.database.dao.INBOX_DEFAULT_LIST_LIMIT
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemListRow
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxListItem
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.InboxSortOrder
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiException
import app.pixelmark.hylo.core.network.inbox.InboxDigestFlushResponse
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.network.inbox.InboxSecretRedactor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

enum class InboxFilterChip(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    ATTENTION("Attention"),
    KANBAN("Kanban"),
    FILES("Files"),
    STARRED("Starred"),
    SNOOZED("Snoozed"),
    ARCHIVE("Archive"),
}

enum class DigestCategoryChip(val label: String) {
    ALL("All"),
    DIGESTS("Digests"),
    REPORTS("Reports"),
    BRIEFINGS("Briefings"),
    STARRED("Starred"),
    ARCHIVE("Archive"),
}

enum class ActivityFilterChip(val label: String) {
    ALL("All"),
    ATTENTION("Attention"),
    STARRED("Starred"),
    ARCHIVE("Archive"),
}

sealed interface InboxFeedRow {
    val stableKey: String
    val representativeItem: InboxListItem

    data class Single(
        val item: InboxListItem,
    ) : InboxFeedRow {
        override val stableKey: String get() = "inbox_item_${item.machineId}_${item.remoteId}"
        override val representativeItem: InboxListItem get() = item
    }

    data class JobGroup(
        val groupId: String,
        val profileName: String,
        val groupKey: String,
        val latestItem: InboxListItem,
        val otherRuns: List<InboxListItem>,
        val unreadCount: Int,
        val isExpanded: Boolean,
    ) : InboxFeedRow {
        override val stableKey: String get() = "inbox_group_$groupId"
        override val representativeItem: InboxListItem get() = latestItem
        val allItems: List<InboxListItem> get() = listOf(latestItem) + otherRuns
    }
}

internal fun inboxEffectiveRankEpochSec(item: InboxListItem): Double =
    maxOf(item.tsEpochSec, item.wokeAtEpochSec ?: 0.0)

/**
 * Groups strictly `source == "cron"` runs sharing `(profileName, groupKey)` when at least 2 runs
 * exist. Non-cron sources (`delivery`, `scheduler`, `routine`, `kanban`, `artifact`, `note`,
 * `delegation`, `process`) are never grouped in v1.
 */
internal fun groupCronItems(
    items: List<InboxListItem>,
    groupByJob: Boolean,
    sortOrder: InboxSortOrder,
    expandedGroupIds: Set<String>,
): List<InboxFeedRow> {
    if (items.isEmpty()) return emptyList()
    val newestFirst = items.sortedWith(
        compareByDescending<InboxListItem> { inboxEffectiveRankEpochSec(it) }
            .thenByDescending { it.remoteId },
    )
    if (!groupByJob) {
        val ordered = if (sortOrder == InboxSortOrder.OLDEST) newestFirst.reversed() else newestFirst
        return ordered.map { InboxFeedRow.Single(it) }
    }

    val buckets = LinkedHashMap<String, MutableList<InboxListItem>>()
    val singles = ArrayList<InboxListItem>()
    for (item in newestFirst) {
        if (item.source.equals("cron", ignoreCase = true)) {
            val normalizedProfile = item.profileName.trim().lowercase(Locale.ROOT)
            val normalizedGroup = item.groupKey.trim().ifBlank { item.title.trim() }.lowercase(Locale.ROOT)
            val groupId = "$normalizedProfile:$normalizedGroup"
            buckets.getOrPut(groupId) { ArrayList() }.add(item)
        } else {
            singles.add(item)
        }
    }

    val rows = ArrayList<InboxFeedRow>(items.size)
    singles.forEach { rows.add(InboxFeedRow.Single(it)) }
    buckets.forEach { (groupId, groupItems) ->
        if (groupItems.size < 2) {
            rows.add(InboxFeedRow.Single(groupItems.first()))
        } else {
            val latest = groupItems.first()
            val others = groupItems.drop(1)
            rows.add(
                InboxFeedRow.JobGroup(
                    groupId = groupId,
                    profileName = latest.profileName,
                    groupKey = latest.groupKey,
                    latestItem = latest,
                    otherRuns = others,
                    unreadCount = groupItems.count { !it.read && !it.archived },
                    isExpanded = groupId in expandedGroupIds,
                ),
            )
        }
    }

    return if (sortOrder == InboxSortOrder.OLDEST) {
        rows.sortedWith(
            compareBy<InboxFeedRow> { inboxEffectiveRankEpochSec(it.representativeItem) }
                .thenBy { it.representativeItem.remoteId },
        )
    } else {
        rows.sortedWith(
            compareByDescending<InboxFeedRow> { inboxEffectiveRankEpochSec(it.representativeItem) }
                .thenByDescending { it.representativeItem.remoteId },
        )
    }
}

data class HermesInboxUiState(
    val machineId: String? = null,
    val server: InboxServerEntity? = null,
    val isPaired: Boolean = false,
    val selectedLane: InboxWorkspaceLane = InboxWorkspaceLane.INBOX,
    val inboxFilter: InboxFilterChip = InboxFilterChip.ALL,
    val digestFilter: DigestCategoryChip = DigestCategoryChip.ALL,
    val activityFilter: ActivityFilterChip = ActivityFilterChip.ALL,
    val activityLatestPerJob: Boolean = true,
    val groupByJob: Boolean = true,
    val sortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    val expandedGroupIds: Set<String> = emptySet(),
    val selectedProfile: String? = null,
    val selectedTypeFilter: String? = null,
    val availableProfiles: List<String> = emptyList(),
    val profileUnreadCounts: Map<String, Int> = emptyMap(),
    val searchQuery: String = "",
    val items: List<InboxListItem> = emptyList(),
    val feedRows: List<InboxFeedRow> = emptyList(),
    val hasMoreItems: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedRemoteIds: Set<Long> = emptySet(),
    val autoArchiveDays: Int? = null,
    val autoArchiveLocked: Boolean = false,
    val unreadInboxCount: Int = 0,
    val unreadDigestsCount: Int = 0,
    val unreadAttentionCount: Int = 0,
    val latestUnreadExplicitItem: InboxListItem? = null,
    val selectedItem: InboxItemEntity? = null,
    val isLoadingItemDetail: Boolean = false,
    val jobRules: List<InboxJobRuleEntity> = emptyList(),
    val schedules: List<InboxScheduleEntity> = emptyList(),
    val notificationEvents: List<InboxNotificationEventEntity> = emptyList(),
    val pendingMutationCount: Int = 0,
    val isSyncing: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val canUndoLastAction: Boolean = false,
    val errorMessage: String? = null,
)

private data class InboxControlsState(
    val selectedLane: InboxWorkspaceLane = InboxWorkspaceLane.INBOX,
    val inboxFilter: InboxFilterChip = InboxFilterChip.ALL,
    val digestFilter: DigestCategoryChip = DigestCategoryChip.ALL,
    val activityFilter: ActivityFilterChip = ActivityFilterChip.ALL,
    val activityLatestPerJob: Boolean = true,
    val expandedGroupIds: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val selectedRemoteIds: Set<Long> = emptySet(),
    val selectedProfile: String? = null,
    val selectedTypeFilter: String? = null,
    val searchQuery: String = "",
    val listWindowLimit: Int = INBOX_DEFAULT_LIST_LIMIT,
)

private data class InboxTransientState(
    val isLoadingItemDetail: Boolean = false,
    val isSyncing: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val canUndoLastAction: Boolean = false,
    val errorMessage: String? = null,
)

private data class InboxCountsSnapshot(
    val unreadInboxCount: Int = 0,
    val unreadDigestsCount: Int = 0,
    val unreadAttentionCount: Int = 0,
    val pendingMutationCount: Int = 0,
    val latestUnreadExplicitItem: InboxListItem? = null,
)

private data class InboxRulesSnapshot(
    val jobRules: List<InboxJobRuleEntity> = emptyList(),
    val schedules: List<InboxScheduleEntity> = emptyList(),
    val notificationEvents: List<InboxNotificationEventEntity> = emptyList(),
)

private data class InboxMachineDataSnapshot(
    val machineId: String? = null,
    val server: InboxServerEntity? = null,
    val autoArchiveLocked: Boolean = false,
    val items: List<InboxItemListRow> = emptyList(),
    val hasMoreItems: Boolean = false,
    val counts: InboxCountsSnapshot = InboxCountsSnapshot(),
    val profileUnreadCounts: Map<String, Int> = emptyMap(),
    val rules: InboxRulesSnapshot = InboxRulesSnapshot(),
    val distinctProfiles: List<String> = emptyList(),
    val selectedItem: InboxItemEntity? = null,
)

private enum class InboxUndoField {
    READ,
    STARRED,
    ARCHIVED,
    SNOOZED,
}

private data class InboxItemUndoSnapshot(
    val remoteId: Long,
    val previousRead: Boolean,
    val previousStarred: Boolean,
    val previousArchived: Boolean,
    val previousSnoozedUntilEpochSec: Double?,
)

private data class InboxUndoBatch(
    val machineId: String,
    val field: InboxUndoField,
    val snapshots: List<InboxItemUndoSnapshot>,
)

private data class SseTarget(
    val machineId: String,
    val serverUrl: String,
    val deviceId: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HermesInboxViewModel private constructor(
    private val machineDao: MachineDao,
    private val repository: HermesInboxRepository,
    private val preferencesRepository: HyloPreferencesRepository?,
    @Suppress("UNUSED_PARAMETER") internalMarker: Boolean,
) : ViewModel() {

    @Inject
    constructor(
        machineDao: MachineDao,
        repository: HermesInboxRepository,
        preferencesRepository: HyloPreferencesRepository,
    ) : this(
        machineDao = machineDao,
        repository = repository,
        preferencesRepository = preferencesRepository,
        internalMarker = true,
    )

    internal constructor(
        machineDao: MachineDao,
        repository: HermesInboxRepository,
    ) : this(
        machineDao = machineDao,
        repository = repository,
        preferencesRepository = null,
        internalMarker = true,
    )

    private val fallbackPreferences = MutableStateFlow(UserPreferences())
    private val preferencesFlow: Flow<UserPreferences> = preferencesRepository?.preferences ?: fallbackPreferences

    private val controlsState = MutableStateFlow(InboxControlsState())
    private val transientState = MutableStateFlow(InboxTransientState())
    private val selectedItemRemoteId = MutableStateFlow<Long?>(null)
    private val isForegrounded = MutableStateFlow(false)
    private val latestPrimaryMachineId = MutableStateFlow<String?>(null)
    private val clockSecFlow = MutableStateFlow(System.currentTimeMillis() / 1_000.0)
    private val latestAllLaneItems = MutableStateFlow<List<InboxItemListRow>>(emptyList())

    private var detailLoadJob: Job? = null
    private var sseJob: Job? = null
    private var activeSseTarget: SseTarget? = null
    private var lastUndoBatch: InboxUndoBatch? = null

    private val activeMachineIdFlow: Flow<String?> = machineDao.observePrimaryMachine()
        .map { it?.machineId }
        .distinctUntilChanged()

    private val machineDataFlow: Flow<InboxMachineDataSnapshot> = activeMachineIdFlow
        .flatMapLatest { machineId ->
            if (machineId == null) {
                flowOf(InboxMachineDataSnapshot())
            } else {
                val serverFlow = combine(
                    repository.observeServer(machineId),
                    repository.observeAutoArchiveLocked(machineId),
                ) { server, locked -> server to locked }
                val itemsFlow = combine(controlsState, clockSecFlow) { controls, nowSec ->
                    controls to nowSec
                }.flatMapLatest { (controls, nowSec) ->
                    val windowLimit = controls.listWindowLimit.coerceIn(1, MAX_LIST_WINDOW_LIMIT)
                    val fetchLimit = if (windowLimit < MAX_LIST_WINDOW_LIMIT) windowLimit + 1 else windowLimit
                    repository.observeItems(
                        machineId = machineId,
                        lane = controls.selectedLane.toRepositoryLane(),
                        filter = controls.activeFilterKey(),
                        profile = controls.selectedProfile,
                        searchQuery = controls.searchQuery,
                        nowSec = nowSec,
                        typeFilter = controls.selectedTypeFilter,
                        limit = fetchLimit,
                    ).map { rawItems ->
                        val hasMore = rawItems.size > windowLimit
                        val bounded = if (hasMore) rawItems.take(windowLimit) else rawItems
                        bounded to hasMore
                    }
                }
                val countsFlow = clockSecFlow.flatMapLatest { nowSec ->
                    combine(
                        repository.observeUnreadCounts(machineId, nowSec),
                        repository.observePendingMutationCount(machineId),
                        repository.observeUnreadExplicitItems(machineId, limit = 1, nowSec = nowSec),
                        repository.observeUnreadCountsByProfile(machineId, nowSec),
                    ) { counts, pendingMutations, latestExplicitList, profileCounts ->
                        val countMap = LinkedHashMap<String, Int>(profileCounts.size)
                        profileCounts.forEach { row ->
                            val key = row.profileName.trim().lowercase(Locale.ROOT)
                            countMap[key] = (countMap[key] ?: 0) + row.unreadCount
                        }
                        InboxCountsSnapshot(
                            unreadInboxCount = counts.inboxUnread,
                            unreadDigestsCount = 0,
                            unreadAttentionCount = counts.attentionUnread,
                            pendingMutationCount = pendingMutations,
                            latestUnreadExplicitItem = latestExplicitList.firstOrNull(),
                        ) to countMap
                    }
                }
                val distinctProfilesFlow = repository.observeDistinctProfiles(machineId)
                val rulesFlow = combine(
                    repository.observeJobRules(machineId),
                    repository.observeSchedules(machineId),
                    repository.observeNotificationEvents(machineId),
                ) { jobRules, schedules, events ->
                    InboxRulesSnapshot(
                        jobRules = jobRules,
                        schedules = schedules,
                        notificationEvents = events,
                    )
                }
                val selectedItemFlow = selectedItemRemoteId.flatMapLatest { remoteId ->
                    if (remoteId == null) {
                        flowOf(null)
                    } else {
                        repository.observeItemDetail(machineId, remoteId)
                    }
                }

                combine(
                    combine(serverFlow, itemsFlow, countsFlow) { serverPair, itemsPair, countsPair ->
                        Triple(serverPair, itemsPair, countsPair)
                    },
                    combine(rulesFlow, distinctProfilesFlow, selectedItemFlow) { rules, profiles, selectedItem ->
                        Triple(rules, profiles, selectedItem)
                    },
                ) { (serverPair, itemsPair, countsPair), (rules, distinctProfiles, selectedItem) ->
                    val (items, hasMoreItems) = itemsPair
                    latestAllLaneItems.value = items
                    InboxMachineDataSnapshot(
                        machineId = machineId,
                        server = serverPair.first,
                        autoArchiveLocked = serverPair.second,
                        items = items,
                        hasMoreItems = hasMoreItems,
                        counts = countsPair.first,
                        profileUnreadCounts = countsPair.second,
                        rules = rules,
                        distinctProfiles = distinctProfiles,
                        selectedItem = selectedItem,
                    )
                }
            }
        }

    val uiState: StateFlow<HermesInboxUiState> = combine(
        machineDataFlow,
        controlsState,
        transientState,
        preferencesFlow,
    ) { data, controls, transient, prefs ->
        val profiles = buildSet {
            data.distinctProfiles.forEach { name ->
                name.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
            data.rules.jobRules.forEach { rule ->
                rule.profileName.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
            controls.selectedProfile?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }.sortedWith(String.CASE_INSENSITIVE_ORDER)

        val shouldGroup = when (controls.selectedLane) {
            InboxWorkspaceLane.INBOX -> prefs.inboxGroupByJob
            InboxWorkspaceLane.ACTIVITY -> controls.activityLatestPerJob
            InboxWorkspaceLane.DIGESTS -> false
        }
        val feedRows = groupCronItems(
            items = data.items,
            groupByJob = shouldGroup,
            sortOrder = prefs.inboxSortOrder,
            expandedGroupIds = controls.expandedGroupIds,
        )
        val exposedItems = if (controls.selectedLane == InboxWorkspaceLane.ACTIVITY && controls.activityLatestPerJob) {
            feedRows.flatMap { row ->
                when (row) {
                    is InboxFeedRow.Single -> listOf(row.item)
                    is InboxFeedRow.JobGroup -> if (row.isExpanded) row.allItems else listOf(row.latestItem)
                }
            }
        } else {
            val ordered = data.items.sortedWith(
                compareByDescending<InboxListItem> { inboxEffectiveRankEpochSec(it) }
                    .thenByDescending { it.remoteId },
            )
            if (prefs.inboxSortOrder == InboxSortOrder.OLDEST) ordered.reversed() else ordered
        }

        val validSelectedIds = if (controls.isSelectionMode) {
            val visibleIds = data.items.map { it.remoteId }.toHashSet()
            controls.selectedRemoteIds.intersect(visibleIds)
        } else {
            emptySet()
        }

        HermesInboxUiState(
            machineId = data.machineId,
            server = data.server,
            isPaired = data.server != null,
            selectedLane = controls.selectedLane,
            inboxFilter = controls.inboxFilter,
            digestFilter = controls.digestFilter,
            activityFilter = controls.activityFilter,
            activityLatestPerJob = controls.activityLatestPerJob,
            groupByJob = prefs.inboxGroupByJob,
            sortOrder = prefs.inboxSortOrder,
            expandedGroupIds = controls.expandedGroupIds,
            selectedProfile = controls.selectedProfile,
            selectedTypeFilter = controls.selectedTypeFilter,
            availableProfiles = profiles,
            profileUnreadCounts = data.profileUnreadCounts,
            searchQuery = controls.searchQuery,
            items = exposedItems,
            feedRows = feedRows,
            hasMoreItems = data.hasMoreItems,
            isSelectionMode = controls.isSelectionMode,
            selectedRemoteIds = validSelectedIds,
            autoArchiveDays = data.server?.autoArchiveDays,
            autoArchiveLocked = data.autoArchiveLocked,
            unreadInboxCount = data.counts.unreadInboxCount,
            unreadDigestsCount = 0,
            unreadAttentionCount = data.counts.unreadAttentionCount,
            latestUnreadExplicitItem = data.counts.latestUnreadExplicitItem,
            selectedItem = data.selectedItem,
            isLoadingItemDetail = transient.isLoadingItemDetail,
            jobRules = data.rules.jobRules,
            schedules = data.rules.schedules,
            notificationEvents = data.rules.notificationEvents,
            pendingMutationCount = data.counts.pendingMutationCount,
            isSyncing = transient.isSyncing,
            isBusy = transient.isBusy,
            statusMessage = transient.statusMessage,
            canUndoLastAction = transient.canUndoLastAction,
            errorMessage = transient.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HermesInboxUiState(),
    )

    init {
        viewModelScope.launch {
            activeMachineIdFlow.collectLatest { machineId ->
                val previous = latestPrimaryMachineId.value
                latestPrimaryMachineId.value = machineId
                if (previous != null && previous != machineId) {
                    closeItem()
                    clearSelection()
                    latestAllLaneItems.value = emptyList()
                }
            }
        }

        // Advance clockSecFlow automatically when the earliest snoozed item expires.
        viewModelScope.launch {
            combine(activeMachineIdFlow, clockSecFlow) { machineId, nowSec ->
                machineId to nowSec
            }.flatMapLatest { (machineId, nowSec) ->
                if (machineId == null) {
                    flowOf(null)
                } else {
                    repository.observeNextSnoozeExpiry(machineId, nowSec)
                }
            }.collectLatest { nextExpirySec ->
                if (nextExpirySec == null) return@collectLatest
                val waitMs = ((nextExpirySec - (System.currentTimeMillis() / 1_000.0)) * 1_000.0)
                    .toLong()
                    .coerceAtLeast(0L) + 50L
                delay(waitMs.coerceAtMost(24L * 60L * 60L * 1_000L))
                clockSecFlow.value = System.currentTimeMillis() / 1_000.0
            }
        }

        // Automatically attach/detach foreground SSE as foreground state or paired server changes.
        viewModelScope.launch {
            combine(
                isForegrounded,
                activeMachineIdFlow.flatMapLatest { machineId ->
                    if (machineId == null) {
                        flowOf(null)
                    } else {
                        repository.observeServer(machineId).map { server ->
                            server?.let {
                                SseTarget(
                                    machineId = machineId,
                                    serverUrl = it.serverUrl,
                                    deviceId = it.deviceId,
                                )
                            }
                        }
                    }
                },
            ) { foreground, target ->
                if (foreground) target else null
            }
                .distinctUntilChanged()
                .collect { desiredTarget ->
                    updateSseConnection(desiredTarget)
                }
        }
    }

    // ── Navigation, Filtering & Search ────────────────────────────────────

    fun selectLane(lane: InboxWorkspaceLane) {
        controlsState.update {
            it.copy(
                selectedLane = lane,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun selectInboxFilter(filter: InboxFilterChip) {
        controlsState.update {
            it.copy(
                inboxFilter = filter,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun selectDigestFilter(filter: DigestCategoryChip) {
        controlsState.update {
            it.copy(
                digestFilter = filter,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun selectActivityFilter(filter: ActivityFilterChip) {
        controlsState.update {
            it.copy(
                activityFilter = filter,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun setActivityLatestPerJob(enabled: Boolean) {
        controlsState.update { it.copy(activityLatestPerJob = enabled) }
    }

    fun setGroupByJob(enabled: Boolean) {
        if (preferencesRepository != null) {
            viewModelScope.launch { preferencesRepository.setInboxGroupByJob(enabled) }
        } else {
            fallbackPreferences.update { it.copy(inboxGroupByJob = enabled) }
        }
    }

    fun setSortOrder(order: InboxSortOrder) {
        if (preferencesRepository != null) {
            viewModelScope.launch { preferencesRepository.setInboxSortOrder(order) }
        } else {
            fallbackPreferences.update { it.copy(inboxSortOrder = order) }
        }
    }

    fun toggleGroupExpanded(groupId: String) {
        if (groupId.isBlank()) return
        controlsState.update { current ->
            val next = if (groupId in current.expandedGroupIds) {
                current.expandedGroupIds - groupId
            } else {
                current.expandedGroupIds + groupId
            }
            current.copy(expandedGroupIds = next)
        }
    }

    fun selectProfile(profile: String?) {
        val normalized = profile?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }
        controlsState.update {
            it.copy(
                selectedProfile = normalized,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun selectTypeFilter(type: String?) {
        val normalized = type?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "all" }
        controlsState.update {
            it.copy(
                selectedTypeFilter = normalized,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        controlsState.update {
            it.copy(
                searchQuery = query,
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
                listWindowLimit = DEFAULT_LIST_WINDOW_LIMIT,
            )
        }
    }

    fun loadMoreItems() {
        controlsState.update { current ->
            val next = (current.listWindowLimit + LIST_WINDOW_STEP).coerceAtMost(MAX_LIST_WINDOW_LIMIT)
            if (next == current.listWindowLimit) current else current.copy(listWindowLimit = next)
        }
    }

    // ── Multi-Select & Bulk Actions ───────────────────────────────────────

    fun enterSelectionMode(remoteId: Long) {
        controlsState.update {
            it.copy(
                isSelectionMode = true,
                selectedRemoteIds = setOf(remoteId),
            )
        }
    }

    fun toggleItemSelection(remoteId: Long) {
        controlsState.update { current ->
            val next = if (remoteId in current.selectedRemoteIds) {
                current.selectedRemoteIds - remoteId
            } else {
                current.selectedRemoteIds + remoteId
            }
            current.copy(
                isSelectionMode = next.isNotEmpty(),
                selectedRemoteIds = next,
            )
        }
    }

    fun selectAllVisible() {
        val allIds = latestAllLaneItems.value.map { it.remoteId }.toSet()
        if (allIds.isEmpty()) return
        controlsState.update {
            it.copy(
                isSelectionMode = true,
                selectedRemoteIds = allIds,
            )
        }
    }

    fun clearSelection() {
        controlsState.update {
            it.copy(
                isSelectionMode = false,
                selectedRemoteIds = emptySet(),
            )
        }
    }

    fun bulkSetRead(read: Boolean) {
        val targetIds = controlsState.value.selectedRemoteIds.toList()
        if (targetIds.isEmpty()) return
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val snapshots = captureSnapshots(targetIds)
            val batch = InboxUndoBatch(machineId = machineId, field = InboxUndoField.READ, snapshots = snapshots)
            lastUndoBatch = batch
            clearSelection()
            val result = repository.bulkMutateItems(machineId, targetIds, if (read) "read" else "unread")
            val label = if (read) "Marked ${targetIds.size} read" else "Marked ${targetIds.size} unread"
            handleActionResult(result.map { }, label, batch)
        }
    }

    fun bulkSetArchived(archived: Boolean) {
        val targetIds = controlsState.value.selectedRemoteIds.toList()
        if (targetIds.isEmpty()) return
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val snapshots = captureSnapshots(targetIds)
            val batch = InboxUndoBatch(machineId = machineId, field = InboxUndoField.ARCHIVED, snapshots = snapshots)
            lastUndoBatch = batch
            if (archived && selectedItemRemoteId.value in targetIds) {
                closeItem()
            }
            clearSelection()
            val result = repository.bulkMutateItems(machineId, targetIds, if (archived) "archive" else "unarchive")
            val label = if (archived) "Archived ${targetIds.size}" else "Restored ${targetIds.size}"
            handleActionResult(result.map { }, label, batch)
        }
    }

    fun bulkSnooze(snoozedUntilEpochSec: Double?) {
        val targetIds = controlsState.value.selectedRemoteIds.toList()
        if (targetIds.isEmpty()) return
        val cleanUntil = snoozedUntilEpochSec?.takeIf { it.isFinite() && it > 0.0 }
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val snapshots = captureSnapshots(targetIds)
            val batch = InboxUndoBatch(machineId = machineId, field = InboxUndoField.SNOOZED, snapshots = snapshots)
            lastUndoBatch = batch
            if (cleanUntil != null && selectedItemRemoteId.value in targetIds) {
                closeItem()
            }
            clearSelection()
            val result = if (cleanUntil != null) {
                repository.bulkMutateItems(machineId, targetIds, "snooze", snoozedUntilEpochSec = cleanUntil)
            } else {
                repository.bulkMutateItems(machineId, targetIds, "unsnooze")
            }
            val label = if (cleanUntil != null) "Snoozed ${targetIds.size}" else "Cleared snooze on ${targetIds.size}"
            handleActionResult(result.map { }, label, batch)
        }
    }

    // ── Reader Lifecycle ──────────────────────────────────────────────────

    fun openItem(remoteId: Long) {
        selectedItemRemoteId.value = remoteId
        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val currentItem = findCachedItem(remoteId)

            if (currentItem != null && !currentItem.read) {
                repository.setItemRead(machineId, remoteId, read = true)
            }

            // Client-side cron-only settle-older-on-open (never double-mutates with server settle_older).
            val controls = controlsState.value
            val isGroupedView = (controls.selectedLane == InboxWorkspaceLane.INBOX && uiState.value.groupByJob) ||
                (controls.selectedLane == InboxWorkspaceLane.ACTIVITY && controls.activityLatestPerJob)
            if (isGroupedView &&
                currentItem != null &&
                currentItem.source.equals("cron", ignoreCase = true) &&
                currentItem.groupKey.isNotBlank() &&
                !currentItem.archived
            ) {
                val nowSec = System.currentTimeMillis() / 1_000.0
                val olderUnread = latestAllLaneItems.value.filter { other ->
                    other.remoteId != currentItem.remoteId &&
                        other.source.equals("cron", ignoreCase = true) &&
                        other.profileName.equals(currentItem.profileName, ignoreCase = true) &&
                        other.groupKey.equals(currentItem.groupKey, ignoreCase = true) &&
                        !other.archived &&
                        !other.read &&
                        other.snoozedUntilEpochSec.let { it == null || it <= nowSec } &&
                        (other.tsEpochSec < currentItem.tsEpochSec ||
                            (other.tsEpochSec == currentItem.tsEpochSec && other.remoteId < currentItem.remoteId))
                }
                if (olderUnread.isNotEmpty()) {
                    val settledIds = olderUnread.map { it.remoteId }
                    val snapshots = olderUnread.map { it.toUndoSnapshot() }
                    val batch = InboxUndoBatch(
                        machineId = machineId,
                        field = InboxUndoField.READ,
                        snapshots = snapshots,
                    )
                    lastUndoBatch = batch
                    val settleResult = repository.bulkMutateItems(machineId, settledIds, "read")
                    handleActionResult(
                        result = settleResult.map { },
                        successMessage = "Settled ${settledIds.size} older ${if (settledIds.size == 1) "run" else "runs"}",
                        undoBatch = batch,
                    )
                }
            }

            if (currentItem == null || !currentItem.hasFullBody) {
                transientState.update { it.copy(isLoadingItemDetail = true, errorMessage = null) }
                val result = repository.fetchItemDetail(machineId, remoteId)
                val fetched = result.getOrNull()
                if (currentItem == null && fetched != null && !fetched.read) {
                    repository.setItemRead(machineId, remoteId, read = true)
                }
                transientState.update { current ->
                    current.copy(
                        isLoadingItemDetail = false,
                        errorMessage = result.exceptionOrNull()?.let(::formatError) ?: current.errorMessage,
                    )
                }
            }
        }
    }

    fun closeItem() {
        detailLoadJob?.cancel()
        detailLoadJob = null
        selectedItemRemoteId.value = null
        transientState.update { it.copy(isLoadingItemDetail = false) }
    }

    // ── Pairing & Sync ────────────────────────────────────────────────────

    fun pairServer(
        serverUrl: String,
        pairCode: String,
        deviceName: String,
        allowInsecureLanHttp: Boolean = false,
        cfAccessId: String? = null,
        cfAccessSecret: String? = null,
        onSuccess: (() -> Unit)? = null,
    ) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId()
            if (machineId == null) {
                transientState.update { it.copy(errorMessage = "Select a machine before pairing Hermes Inbox") }
                return@launch
            }
            transientState.update {
                it.copy(
                    isBusy = true,
                    errorMessage = null,
                    statusMessage = null,
                    canUndoLastAction = false,
                )
            }
            lastUndoBatch = null
            val result = repository.pairServer(
                machineId = machineId,
                serverUrl = serverUrl,
                pairCode = pairCode,
                deviceName = deviceName,
                allowInsecureLanHttp = allowInsecureLanHttp,
                cfAccessId = cfAccessId,
                cfAccessSecret = cfAccessSecret,
            )
            result.fold(
                onSuccess = {
                    transientState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Hermes Inbox paired",
                            canUndoLastAction = false,
                            errorMessage = null,
                        )
                    }
                    onSuccess?.invoke()
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = formatError(error),
                        )
                    }
                },
            )
        }
    }

    fun unpairServer() {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            closeItem()
            clearSelection()
            stopSseConnection()
            lastUndoBatch = null
            transientState.update {
                it.copy(
                    isBusy = true,
                    errorMessage = null,
                    statusMessage = null,
                    canUndoLastAction = false,
                )
            }
            val result = repository.unpairServer(machineId)
            result.fold(
                onSuccess = {
                    transientState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Hermes Inbox unpaired",
                            canUndoLastAction = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = formatError(error),
                        )
                    }
                },
            )
        }
    }

    fun syncNow(includeRulesAndEvents: Boolean = true) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            transientState.update { it.copy(isSyncing = true, errorMessage = null) }
            val result = repository.syncNow(
                machineId = machineId,
                includeRulesAndEvents = includeRulesAndEvents,
            )
            result.fold(
                onSuccess = {
                    transientState.update { it.copy(isSyncing = false) }
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isSyncing = false,
                            errorMessage = formatError(error),
                        )
                    }
                },
            )
        }
    }

    // ── Offline-First Item Actions & Undo ─────────────────────────────────

    fun setItemRead(remoteId: Long, read: Boolean) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoBatch = InboxUndoBatch(
                machineId = machineId,
                field = InboxUndoField.READ,
                snapshots = listOf(
                    existing?.toUndoSnapshot() ?: InboxItemUndoSnapshot(
                        remoteId = remoteId,
                        previousRead = !read,
                        previousStarred = false,
                        previousArchived = false,
                        previousSnoozedUntilEpochSec = null,
                    ),
                ),
            )
            lastUndoBatch = undoBatch
            val result = repository.setItemRead(machineId, remoteId, read)
            handleActionResult(
                result = result,
                successMessage = if (read) "Marked read" else "Marked unread",
                undoBatch = undoBatch,
            )
        }
    }

    fun setItemStarred(remoteId: Long, starred: Boolean) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoBatch = InboxUndoBatch(
                machineId = machineId,
                field = InboxUndoField.STARRED,
                snapshots = listOf(
                    existing?.toUndoSnapshot() ?: InboxItemUndoSnapshot(
                        remoteId = remoteId,
                        previousRead = false,
                        previousStarred = !starred,
                        previousArchived = false,
                        previousSnoozedUntilEpochSec = null,
                    ),
                ),
            )
            lastUndoBatch = undoBatch
            val result = repository.setItemStarred(machineId, remoteId, starred)
            handleActionResult(
                result = result,
                successMessage = if (starred) "Starred" else "Removed star",
                undoBatch = undoBatch,
            )
        }
    }

    fun setItemArchived(remoteId: Long, archived: Boolean) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoBatch = InboxUndoBatch(
                machineId = machineId,
                field = InboxUndoField.ARCHIVED,
                snapshots = listOf(
                    existing?.toUndoSnapshot() ?: InboxItemUndoSnapshot(
                        remoteId = remoteId,
                        previousRead = false,
                        previousStarred = false,
                        previousArchived = !archived,
                        previousSnoozedUntilEpochSec = null,
                    ),
                ),
            )
            lastUndoBatch = undoBatch
            if (archived && selectedItemRemoteId.value == remoteId) {
                closeItem()
            }
            val result = repository.setItemArchived(machineId, remoteId, archived)
            handleActionResult(
                result = result,
                successMessage = if (archived) "Archived" else "Restored from archive",
                undoBatch = undoBatch,
            )
        }
    }

    fun snoozeItem(remoteId: Long, snoozedUntilEpochSec: Double?) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoBatch = InboxUndoBatch(
                machineId = machineId,
                field = InboxUndoField.SNOOZED,
                snapshots = listOf(
                    existing?.toUndoSnapshot() ?: InboxItemUndoSnapshot(
                        remoteId = remoteId,
                        previousRead = false,
                        previousStarred = false,
                        previousArchived = false,
                        previousSnoozedUntilEpochSec = null,
                    ),
                ),
            )
            lastUndoBatch = undoBatch
            if (snoozedUntilEpochSec != null && snoozedUntilEpochSec > 0.0 && selectedItemRemoteId.value == remoteId) {
                closeItem()
            }
            val result = repository.snoozeItem(machineId, remoteId, snoozedUntilEpochSec)
            handleActionResult(
                result = result,
                successMessage = if (snoozedUntilEpochSec != null && snoozedUntilEpochSec > 0.0) {
                    "Snoozed"
                } else {
                    "Snooze cleared"
                },
                undoBatch = undoBatch,
            )
        }
    }

    fun undoLastItemAction() {
        val batch = lastUndoBatch ?: return
        lastUndoBatch = null
        transientState.update {
            it.copy(
                statusMessage = null,
                canUndoLastAction = false,
            )
        }
        viewModelScope.launch {
            var firstFailure: Throwable? = null
            when (batch.field) {
                InboxUndoField.READ -> {
                    batch.snapshots.groupBy { it.previousRead }.forEach { (prevRead, snaps) ->
                        val ids = snaps.map { it.remoteId }
                        val res = if (ids.size == 1) {
                            repository.setItemRead(batch.machineId, ids.first(), prevRead)
                        } else {
                            repository.bulkMutateItems(batch.machineId, ids, if (prevRead) "read" else "unread").map { }
                        }
                        if (firstFailure == null) firstFailure = res.exceptionOrNull()
                    }
                }
                InboxUndoField.STARRED -> {
                    batch.snapshots.forEach { snap ->
                        val res = repository.setItemStarred(batch.machineId, snap.remoteId, snap.previousStarred)
                        if (firstFailure == null) firstFailure = res.exceptionOrNull()
                    }
                }
                InboxUndoField.ARCHIVED -> {
                    batch.snapshots.groupBy { it.previousArchived }.forEach { (prevArchived, snaps) ->
                        val ids = snaps.map { it.remoteId }
                        val res = if (ids.size == 1) {
                            repository.setItemArchived(batch.machineId, ids.first(), prevArchived)
                        } else {
                            repository.bulkMutateItems(batch.machineId, ids, if (prevArchived) "archive" else "unarchive").map { }
                        }
                        if (firstFailure == null) firstFailure = res.exceptionOrNull()
                    }
                }
                InboxUndoField.SNOOZED -> {
                    batch.snapshots.groupBy { it.previousSnoozedUntilEpochSec?.takeIf { s -> s.isFinite() && s > 0.0 } }
                        .forEach { (prevUntil, snaps) ->
                            val ids = snaps.map { it.remoteId }
                            val res = if (ids.size == 1) {
                                repository.snoozeItem(batch.machineId, ids.first(), prevUntil)
                            } else if (prevUntil == null) {
                                repository.bulkMutateItems(batch.machineId, ids, "unsnooze").map { }
                            } else {
                                repository.bulkMutateItems(batch.machineId, ids, "snooze", snoozedUntilEpochSec = prevUntil).map { }
                            }
                            if (firstFailure == null) firstFailure = res.exceptionOrNull()
                        }
                }
            }
            val result = if (firstFailure != null) Result.failure(firstFailure!!) else Result.success(Unit)
            handleActionResult(result = result, successMessage = "Undone")
        }
    }

    fun markAllRead(lane: InboxWorkspaceLane = controlsState.value.selectedLane) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val state = uiState.value
            val hasRefinements = state.searchQuery.isNotBlank() ||
                state.selectedProfile != null ||
                state.selectedTypeFilter != null ||
                (lane == InboxWorkspaceLane.INBOX && state.inboxFilter != InboxFilterChip.ALL) ||
                (lane == InboxWorkspaceLane.DIGESTS && state.digestFilter != DigestCategoryChip.ALL) ||
                (lane == InboxWorkspaceLane.ACTIVITY && state.activityFilter != ActivityFilterChip.ALL)
            if (hasRefinements) {
                val visibleUnreadIds = state.items.filter { !it.read && !it.archived }.map { it.remoteId }
                if (visibleUnreadIds.isEmpty()) return@launch
                val result = repository.markReadByRemoteIds(machineId, visibleUnreadIds)
                handleActionResult(
                    result = result.map { },
                    successMessage = "Marked ${visibleUnreadIds.size} ${if (visibleUnreadIds.size == 1) "item" else "items"} read",
                )
            } else {
                val result = repository.markAllReadInLane(machineId, lane.toRepositoryLane())
                handleActionResult(
                    result = result,
                    successMessage = "Marked all ${lane.label.lowercase(Locale.ROOT)} items read",
                )
            }
        }
    }

    // ── Notification Rules & Digests ──────────────────────────────────────

    fun muteAll(durationSeconds: Double?) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val result = repository.muteAll(machineId, durationSeconds)
            handleActionResult(
                result = result,
                successMessage = if (durationSeconds != null && durationSeconds > 0.0) {
                    "Notifications muted"
                } else {
                    "Notifications unmuted"
                },
            )
        }
    }

    fun setHardDnd(enabled: Boolean) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            transientState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = repository.setHardDnd(machineId, enabled)
            transientState.update { it.copy(isBusy = false) }
            handleActionResult(
                result = result,
                successMessage = if (enabled) "Hard Do Not Disturb enabled" else "Hard Do Not Disturb disabled",
            )
        }
    }

    fun setQuietBreakthrough(level: String) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            transientState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = repository.setQuietBreakthrough(machineId, level)
            transientState.update { it.copy(isBusy = false) }
            handleActionResult(
                result = result,
                successMessage = "Quiet hours breakthrough updated",
            )
        }
    }

    fun updateSchedules(schedules: List<InboxScheduleEntity>) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val result = repository.updateSchedules(machineId, schedules)
            handleActionResult(
                result = result,
                successMessage = "Schedules updated",
            )
        }
    }

    fun flushDigestNow(onFlushed: ((InboxDigestFlushResponse) -> Unit)? = null) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            transientState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = repository.flushDigestNow(machineId)
            result.fold(
                onSuccess = { response ->
                    lastUndoBatch = null
                    transientState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = if (response.flushed > 0) {
                                "Flushed ${response.flushed} held digest item(s)"
                            } else {
                                "No held digest items to flush"
                            },
                            canUndoLastAction = false,
                            errorMessage = null,
                        )
                    }
                    onFlushed?.invoke(response)
                },
                onFailure = { error ->
                    transientState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = formatError(error),
                        )
                    }
                },
            )
        }
    }

    fun updateJobRule(
        profileName: String,
        jobId: String,
        update: InboxJobRuleUpdateRequest,
    ) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val result = repository.updateJobRule(
                machineId = machineId,
                profileName = profileName,
                jobId = jobId,
                update = update,
            )
            handleActionResult(
                result = result,
                successMessage = "Routine notification rule updated",
            )
        }
    }

    fun dismissStatusMessage() {
        lastUndoBatch = null
        transientState.update {
            it.copy(
                statusMessage = null,
                canUndoLastAction = false,
            )
        }
    }

    fun dismissErrorMessage() {
        transientState.update { it.copy(errorMessage = null) }
    }

    // ── Foreground / Background SSE Lifecycle ─────────────────────────────

    fun onAppForegrounded() {
        isForegrounded.value = true
    }

    fun onAppBackgrounded() {
        isForegrounded.value = false
        stopSseConnection()
    }

    override fun onCleared() {
        stopSseConnection()
        super.onCleared()
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private suspend fun resolveActiveMachineId(): String? =
        latestPrimaryMachineId.value ?: machineDao.getPrimaryMachine()?.machineId

    private fun findCachedItem(remoteId: Long): InboxListItem? =
        uiState.value.selectedItem?.takeIf { it.remoteId == remoteId }
            ?: latestAllLaneItems.value.firstOrNull { it.remoteId == remoteId }
            ?: uiState.value.items.firstOrNull { it.remoteId == remoteId }

    private fun captureSnapshots(remoteIds: List<Long>): List<InboxItemUndoSnapshot> =
        remoteIds.map { id ->
            findCachedItem(id)?.toUndoSnapshot() ?: InboxItemUndoSnapshot(
                remoteId = id,
                previousRead = false,
                previousStarred = false,
                previousArchived = false,
                previousSnoozedUntilEpochSec = null,
            )
        }

    private fun InboxListItem.toUndoSnapshot(): InboxItemUndoSnapshot = InboxItemUndoSnapshot(
        remoteId = remoteId,
        previousRead = read,
        previousStarred = starred,
        previousArchived = archived,
        previousSnoozedUntilEpochSec = snoozedUntilEpochSec,
    )

    private fun handleActionResult(
        result: Result<Unit>,
        successMessage: String?,
        undoBatch: InboxUndoBatch? = null,
    ) {
        result.fold(
            onSuccess = {
                val undoStillAvailable = if (undoBatch != null) {
                    lastUndoBatch == undoBatch
                } else {
                    lastUndoBatch = null
                    false
                }
                transientState.update {
                    it.copy(
                        statusMessage = successMessage,
                        canUndoLastAction = undoStillAvailable,
                        errorMessage = null,
                    )
                }
            },
            onFailure = { error ->
                val clearedCurrentUndo = undoBatch != null && lastUndoBatch == undoBatch
                if (clearedCurrentUndo) {
                    lastUndoBatch = null
                }
                transientState.update {
                    it.copy(
                        canUndoLastAction = if (clearedCurrentUndo) false else it.canUndoLastAction,
                        errorMessage = formatError(error),
                    )
                }
            },
        )
    }

    private fun updateSseConnection(desiredTarget: SseTarget?) {
        if (desiredTarget == activeSseTarget && sseJob?.isActive == true) {
            return
        }
        stopSseConnection()
        if (desiredTarget != null) {
            activeSseTarget = desiredTarget
            sseJob = repository.startForegroundSse(
                machineId = desiredTarget.machineId,
                scope = viewModelScope,
            )
        }
    }

    private fun stopSseConnection() {
        sseJob?.cancel()
        sseJob = null
        activeSseTarget = null
    }

    internal fun formatError(error: Throwable): String {
        val message = when (error) {
            is HermesInboxApiException.Unauthorized ->
                "Your Hermes Inbox device token is no longer valid. Pair this device again."

            is HermesInboxApiException.Forbidden ->
                "Access to Hermes Inbox was denied. Check your server permissions or pairing."

            is HermesInboxApiException.SecurityBlocked ->
                if (error.cloudflareAccessLocation != null) {
                    "Cloudflare Access blocked this request. Check your Access service token in pairing settings."
                } else {
                    "Connection blocked by security policy. Use HTTPS or enable local network HTTP in pairing settings."
                }

            is HermesInboxApiException.NetworkError ->
                "Couldn't reach your Hermes Inbox server. Check your connection and try again."

            is HermesInboxApiException.HttpError -> when (error.statusCode) {
                in 500..599 -> "Hermes Inbox server error (HTTP ${error.statusCode}). Try again in a moment."
                404 -> "This Hermes Inbox endpoint wasn't found (HTTP 404). Update your server or re-pair."
                429 -> "Too many requests to Hermes Inbox (HTTP 429). Wait a moment and try again."
                else -> "Hermes Inbox rejected the request (HTTP ${error.statusCode})."
            }

            else ->
                error.message?.takeIf { it.isNotBlank() } ?: "Something went wrong. Please try again."
        }
        return InboxSecretRedactor.redact(message)
    }

    private fun InboxWorkspaceLane.toRepositoryLane(): String = when (this) {
        InboxWorkspaceLane.INBOX -> InboxItemEntity.LANE_RESULTS
        InboxWorkspaceLane.DIGESTS -> InboxItemEntity.LANE_DELIVERY
        InboxWorkspaceLane.ACTIVITY -> InboxItemEntity.LANE_ACTIVITY
    }

    private fun InboxControlsState.activeFilterKey(): String = when (selectedLane) {
        InboxWorkspaceLane.INBOX -> when (inboxFilter) {
            InboxFilterChip.ALL -> HermesInboxRepository.FILTER_ALL
            InboxFilterChip.UNREAD -> HermesInboxRepository.FILTER_UNREAD
            InboxFilterChip.ATTENTION -> HermesInboxRepository.FILTER_ATTENTION
            InboxFilterChip.KANBAN -> HermesInboxRepository.FILTER_KANBAN
            InboxFilterChip.FILES -> HermesInboxRepository.FILTER_FILES
            InboxFilterChip.STARRED -> HermesInboxRepository.FILTER_STARRED
            InboxFilterChip.SNOOZED -> HermesInboxRepository.FILTER_SNOOZED
            InboxFilterChip.ARCHIVE -> HermesInboxRepository.FILTER_ARCHIVE
        }

        InboxWorkspaceLane.DIGESTS -> when (digestFilter) {
            DigestCategoryChip.ALL -> HermesInboxRepository.FILTER_ALL
            DigestCategoryChip.DIGESTS -> HermesInboxRepository.FILTER_DIGESTS
            DigestCategoryChip.REPORTS -> HermesInboxRepository.FILTER_REPORTS
            DigestCategoryChip.BRIEFINGS -> HermesInboxRepository.FILTER_BRIEFINGS
            DigestCategoryChip.STARRED -> HermesInboxRepository.FILTER_STARRED
            DigestCategoryChip.ARCHIVE -> HermesInboxRepository.FILTER_ARCHIVE
        }

        InboxWorkspaceLane.ACTIVITY -> when (activityFilter) {
            ActivityFilterChip.ALL -> HermesInboxRepository.FILTER_ALL
            ActivityFilterChip.ATTENTION -> HermesInboxRepository.FILTER_ATTENTION
            ActivityFilterChip.STARRED -> HermesInboxRepository.FILTER_STARRED
            ActivityFilterChip.ARCHIVE -> HermesInboxRepository.FILTER_ARCHIVE
        }
    }

    companion object {
        const val DEFAULT_LIST_WINDOW_LIMIT: Int = INBOX_DEFAULT_LIST_LIMIT
        const val LIST_WINDOW_STEP: Int = 200
        const val MAX_LIST_WINDOW_LIMIT: Int = 5_000
    }
}
