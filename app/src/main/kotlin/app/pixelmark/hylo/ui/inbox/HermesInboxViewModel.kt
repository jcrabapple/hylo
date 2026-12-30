package app.pixelmark.hylo.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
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

data class HermesInboxUiState(
    val machineId: String? = null,
    val server: InboxServerEntity? = null,
    val isPaired: Boolean = false,
    val selectedLane: InboxWorkspaceLane = InboxWorkspaceLane.INBOX,
    val inboxFilter: InboxFilterChip = InboxFilterChip.ALL,
    val digestFilter: DigestCategoryChip = DigestCategoryChip.ALL,
    val activityFilter: ActivityFilterChip = ActivityFilterChip.ALL,
    val activityLatestPerJob: Boolean = true,
    val selectedProfile: String? = null,
    val selectedTypeFilter: String? = null,
    val availableProfiles: List<String> = emptyList(),
    val searchQuery: String = "",
    val items: List<InboxItemEntity> = emptyList(),
    val unreadInboxCount: Int = 0,
    val unreadDigestsCount: Int = 0,
    val unreadAttentionCount: Int = 0,
    val latestUnreadExplicitItem: InboxItemEntity? = null,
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
    val selectedProfile: String? = null,
    val selectedTypeFilter: String? = null,
    val searchQuery: String = "",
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
    val latestUnreadExplicitItem: InboxItemEntity? = null,
)

private data class InboxRulesSnapshot(
    val jobRules: List<InboxJobRuleEntity> = emptyList(),
    val schedules: List<InboxScheduleEntity> = emptyList(),
    val notificationEvents: List<InboxNotificationEventEntity> = emptyList(),
)

private data class InboxMachineDataSnapshot(
    val machineId: String? = null,
    val server: InboxServerEntity? = null,
    val items: List<InboxItemEntity> = emptyList(),
    val counts: InboxCountsSnapshot = InboxCountsSnapshot(),
    val rules: InboxRulesSnapshot = InboxRulesSnapshot(),
    val distinctProfiles: List<String> = emptyList(),
    val selectedItem: InboxItemEntity? = null,
)

private sealed interface InboxUndoAction {
    val machineId: String
    val remoteId: Long

    data class Read(
        override val machineId: String,
        override val remoteId: Long,
        val previousRead: Boolean,
    ) : InboxUndoAction

    data class Starred(
        override val machineId: String,
        override val remoteId: Long,
        val previousStarred: Boolean,
    ) : InboxUndoAction

    data class Archived(
        override val machineId: String,
        override val remoteId: Long,
        val previousArchived: Boolean,
    ) : InboxUndoAction

    data class Snoozed(
        override val machineId: String,
        override val remoteId: Long,
        val previousSnoozedUntilEpochSec: Double?,
    ) : InboxUndoAction
}

private data class SseTarget(
    val machineId: String,
    val serverUrl: String,
    val deviceId: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HermesInboxViewModel @Inject constructor(
    private val machineDao: MachineDao,
    private val repository: HermesInboxRepository,
) : ViewModel() {

    private val controlsState = MutableStateFlow(InboxControlsState())
    private val transientState = MutableStateFlow(InboxTransientState())
    private val selectedItemRemoteId = MutableStateFlow<Long?>(null)
    private val isForegrounded = MutableStateFlow(false)
    private val latestPrimaryMachineId = MutableStateFlow<String?>(null)
    private val clockSecFlow = MutableStateFlow(System.currentTimeMillis() / 1_000.0)

    private var detailLoadJob: Job? = null
    private var sseJob: Job? = null
    private var activeSseTarget: SseTarget? = null
    private var lastUndoAction: InboxUndoAction? = null

    private val activeMachineIdFlow: Flow<String?> = machineDao.observePrimaryMachine()
        .map { it?.machineId }
        .distinctUntilChanged()

    private val machineDataFlow: Flow<InboxMachineDataSnapshot> = activeMachineIdFlow
        .flatMapLatest { machineId ->
            if (machineId == null) {
                flowOf(InboxMachineDataSnapshot())
            } else {
                val serverFlow = repository.observeServer(machineId)
                val itemsFlow = combine(controlsState, clockSecFlow) { controls, nowSec ->
                    controls to nowSec
                }.flatMapLatest { (controls, nowSec) ->
                    repository.observeItems(
                        machineId = machineId,
                        lane = controls.selectedLane.toRepositoryLane(),
                        filter = controls.activeFilterKey(),
                        profile = controls.selectedProfile,
                        searchQuery = controls.searchQuery,
                        nowSec = nowSec,
                        typeFilter = controls.selectedTypeFilter,
                    ).map { items ->
                        if (controls.selectedLane == InboxWorkspaceLane.ACTIVITY && controls.activityLatestPerJob) {
                            collapseActivityLatestPerJob(items)
                        } else {
                            items
                        }
                    }
                }
                val countsFlow = clockSecFlow.flatMapLatest { nowSec ->
                    combine(
                        repository.observeUnreadCounts(machineId, nowSec),
                        repository.observePendingMutationCount(machineId),
                        repository.observeUnreadExplicitItems(machineId, limit = 1, nowSec = nowSec),
                    ) { counts, pendingMutations, latestExplicitList ->
                        InboxCountsSnapshot(
                            unreadInboxCount = counts.inboxUnread,
                            unreadDigestsCount = 0,
                            unreadAttentionCount = counts.attentionUnread,
                            pendingMutationCount = pendingMutations,
                            latestUnreadExplicitItem = latestExplicitList.firstOrNull(),
                        )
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
                    combine(serverFlow, itemsFlow, countsFlow) { server, items, counts ->
                        Triple(server, items, counts)
                    },
                    combine(rulesFlow, distinctProfilesFlow, selectedItemFlow) { rules, profiles, selectedItem ->
                        Triple(rules, profiles, selectedItem)
                    },
                ) { (server, items, counts), (rules, distinctProfiles, selectedItem) ->
                    InboxMachineDataSnapshot(
                        machineId = machineId,
                        server = server,
                        items = items,
                        counts = counts,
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
    ) { data, controls, transient ->
        val profiles = buildSet {
            data.distinctProfiles.forEach { name ->
                name.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
            data.rules.jobRules.forEach { rule ->
                rule.profileName.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
            controls.selectedProfile?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }.sortedWith(String.CASE_INSENSITIVE_ORDER)

        HermesInboxUiState(
            machineId = data.machineId,
            server = data.server,
            isPaired = data.server != null,
            selectedLane = controls.selectedLane,
            inboxFilter = controls.inboxFilter,
            digestFilter = controls.digestFilter,
            activityFilter = controls.activityFilter,
            activityLatestPerJob = controls.activityLatestPerJob,
            selectedProfile = controls.selectedProfile,
            selectedTypeFilter = controls.selectedTypeFilter,
            availableProfiles = profiles,
            searchQuery = controls.searchQuery,
            items = data.items,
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
        controlsState.update { it.copy(selectedLane = lane) }
    }

    fun selectInboxFilter(filter: InboxFilterChip) {
        controlsState.update { it.copy(inboxFilter = filter) }
    }

    fun selectDigestFilter(filter: DigestCategoryChip) {
        controlsState.update { it.copy(digestFilter = filter) }
    }

    fun selectActivityFilter(filter: ActivityFilterChip) {
        controlsState.update { it.copy(activityFilter = filter) }
    }

    fun setActivityLatestPerJob(enabled: Boolean) {
        controlsState.update { it.copy(activityLatestPerJob = enabled) }
    }

    fun selectProfile(profile: String?) {
        val normalized = profile?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }
        controlsState.update { it.copy(selectedProfile = normalized) }
    }

    fun selectTypeFilter(type: String?) {
        val normalized = type?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "all" }
        controlsState.update { it.copy(selectedTypeFilter = normalized) }
    }

    fun updateSearchQuery(query: String) {
        controlsState.update { it.copy(searchQuery = query) }
    }

    // ── Reader Lifecycle ──────────────────────────────────────────────────

    fun openItem(remoteId: Long) {
        selectedItemRemoteId.value = remoteId
        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val currentItem = uiState.value.items.firstOrNull { it.remoteId == remoteId }
                ?: uiState.value.selectedItem?.takeIf { it.remoteId == remoteId }

            if (currentItem != null && !currentItem.read) {
                repository.setItemRead(machineId, remoteId, read = true)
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
            lastUndoAction = null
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
            stopSseConnection()
            lastUndoAction = null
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
            val undoAction = InboxUndoAction.Read(
                machineId = machineId,
                remoteId = remoteId,
                previousRead = existing?.read ?: !read,
            )
            lastUndoAction = undoAction
            val result = repository.setItemRead(machineId, remoteId, read)
            handleActionResult(
                result = result,
                successMessage = if (read) "Marked read" else "Marked unread",
                undoAction = undoAction,
            )
        }
    }

    fun setItemStarred(remoteId: Long, starred: Boolean) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoAction = InboxUndoAction.Starred(
                machineId = machineId,
                remoteId = remoteId,
                previousStarred = existing?.starred ?: !starred,
            )
            lastUndoAction = undoAction
            val result = repository.setItemStarred(machineId, remoteId, starred)
            handleActionResult(
                result = result,
                successMessage = if (starred) "Starred" else "Removed star",
                undoAction = undoAction,
            )
        }
    }

    fun setItemArchived(remoteId: Long, archived: Boolean) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoAction = InboxUndoAction.Archived(
                machineId = machineId,
                remoteId = remoteId,
                previousArchived = existing?.archived ?: !archived,
            )
            lastUndoAction = undoAction
            if (archived && selectedItemRemoteId.value == remoteId) {
                closeItem()
            }
            val result = repository.setItemArchived(machineId, remoteId, archived)
            handleActionResult(
                result = result,
                successMessage = if (archived) "Archived" else "Restored from archive",
                undoAction = undoAction,
            )
        }
    }

    fun snoozeItem(remoteId: Long, snoozedUntilEpochSec: Double?) {
        viewModelScope.launch {
            val machineId = resolveActiveMachineId() ?: return@launch
            val existing = findCachedItem(remoteId)
            val undoAction = InboxUndoAction.Snoozed(
                machineId = machineId,
                remoteId = remoteId,
                previousSnoozedUntilEpochSec = existing?.snoozedUntilEpochSec,
            )
            lastUndoAction = undoAction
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
                undoAction = undoAction,
            )
        }
    }

    fun undoLastItemAction() {
        val action = lastUndoAction ?: return
        lastUndoAction = null
        transientState.update {
            it.copy(
                statusMessage = null,
                canUndoLastAction = false,
            )
        }
        viewModelScope.launch {
            val result = when (action) {
                is InboxUndoAction.Read ->
                    repository.setItemRead(action.machineId, action.remoteId, action.previousRead)
                is InboxUndoAction.Starred ->
                    repository.setItemStarred(action.machineId, action.remoteId, action.previousStarred)
                is InboxUndoAction.Archived ->
                    repository.setItemArchived(action.machineId, action.remoteId, action.previousArchived)
                is InboxUndoAction.Snoozed ->
                    repository.snoozeItem(action.machineId, action.remoteId, action.previousSnoozedUntilEpochSec)
            }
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
                    lastUndoAction = null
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
        lastUndoAction = null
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

    private fun findCachedItem(remoteId: Long): InboxItemEntity? =
        uiState.value.selectedItem?.takeIf { it.remoteId == remoteId }
            ?: uiState.value.items.firstOrNull { it.remoteId == remoteId }

    private fun handleActionResult(
        result: Result<Unit>,
        successMessage: String?,
        undoAction: InboxUndoAction? = null,
    ) {
        result.fold(
            onSuccess = {
                val undoStillAvailable = if (undoAction != null) {
                    lastUndoAction == undoAction
                } else {
                    lastUndoAction = null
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
                val clearedCurrentUndo = undoAction != null && lastUndoAction == undoAction
                if (clearedCurrentUndo) {
                    lastUndoAction = null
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

    private fun collapseActivityLatestPerJob(items: List<InboxItemEntity>): List<InboxItemEntity> {
        val seenKeys = HashSet<String>(items.size)
        return items.filter { item ->
            val normalizedProfile = item.profileName.trim().lowercase(Locale.ROOT)
            val normalizedGroup = item.groupKey.trim().ifBlank { item.title.trim() }.lowercase(Locale.ROOT)
            val jobKey = "$normalizedProfile:$normalizedGroup"
            seenKeys.add(jobKey)
        }
    }
}
