package app.pixelmark.hylo.ui.routines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.InboxSortOrder
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.RoutineTemplatesRepository
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.SessionInfoProbeOutcome
import app.pixelmark.hylo.core.network.addKanbanTaskComment
import app.pixelmark.hylo.core.network.cancelCronJob
import app.pixelmark.hylo.core.network.createBrowserSession
import app.pixelmark.hylo.core.network.createCronJob
import app.pixelmark.hylo.core.network.createEventTrigger
import app.pixelmark.hylo.core.network.createKanbanBoard
import app.pixelmark.hylo.core.network.createKanbanTask
import app.pixelmark.hylo.core.network.createSkill
import app.pixelmark.hylo.core.network.deleteCronJob
import app.pixelmark.hylo.core.network.deleteEventTrigger
import app.pixelmark.hylo.core.network.deleteKanbanTask
import app.pixelmark.hylo.core.network.dispatchKanbanBoard
import app.pixelmark.hylo.core.network.getCronJobRuns
import app.pixelmark.hylo.core.network.getKanbanBoard
import app.pixelmark.hylo.core.network.getKanbanTaskDetail
import app.pixelmark.hylo.core.network.getKanbanTaskLog
import app.pixelmark.hylo.core.network.getKanbanWorkflow
import app.pixelmark.hylo.core.network.getSessionInfoWithFallback
import app.pixelmark.hylo.core.network.instantiateCronBlueprint
import app.pixelmark.hylo.core.network.listBrowserSessions
import app.pixelmark.hylo.core.network.listCronBlueprints
import app.pixelmark.hylo.core.network.listCronDeliveryTargets
import app.pixelmark.hylo.core.network.listCronJobs
import app.pixelmark.hylo.core.network.listEventTriggerDeliveries
import app.pixelmark.hylo.core.network.listEventTriggers
import app.pixelmark.hylo.core.network.listKanbanBoards
import app.pixelmark.hylo.core.network.listSessionsWithLegacyFallback
import app.pixelmark.hylo.core.network.mutateSessionArchiveWithRetry
import app.pixelmark.hylo.core.network.pauseCronJob
import app.pixelmark.hylo.core.network.pauseEventTrigger
import app.pixelmark.hylo.core.network.resumeCronJob
import app.pixelmark.hylo.core.network.resumeEventTrigger
import app.pixelmark.hylo.core.network.rotateEventTriggerSecret
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.network.switchKanbanBoard
import app.pixelmark.hylo.core.network.synthesizeBrowserRecording
import app.pixelmark.hylo.core.network.testEventTrigger
import app.pixelmark.hylo.core.network.triggerCronJob
import app.pixelmark.hylo.core.network.updateCronJob
import app.pixelmark.hylo.core.network.updateEventTrigger
import app.pixelmark.hylo.core.network.updateKanbanTask
import app.pixelmark.hylo.core.protocol.BrowserRecordRedactor
import app.pixelmark.hylo.core.protocol.BrowserRecordedStep
import app.pixelmark.hylo.core.protocol.BrowserRecordingSynthesizeRequest
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.core.protocol.CanonicalListParams
import app.pixelmark.hylo.core.protocol.CronJobCreateRequest
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.EventTriggerFilter
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.EventTriggerTestRequest
import app.pixelmark.hylo.core.protocol.EventTriggerUpsertRequest
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.InboxListParams
import app.pixelmark.hylo.core.protocol.InboxListResult
import app.pixelmark.hylo.core.protocol.InboxReadParams
import app.pixelmark.hylo.core.protocol.InboxReadResult
import app.pixelmark.hylo.core.protocol.KanbanCreateBoardRequest
import app.pixelmark.hylo.core.protocol.KanbanCreateTaskRequest
import app.pixelmark.hylo.core.protocol.KanbanUpdateTaskRequest
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import app.pixelmark.hylo.ui.common.HubNotice
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

private sealed interface GatewayInboxUndoBatch {
    data class Read(
        val machineId: String,
        val entries: List<Pair<String, String>>, // profileName to sessionId
        val previousUnreadByKey: Map<Pair<String, String>, Boolean>,
    ) : GatewayInboxUndoBatch

    data class Archived(
        val machineId: String,
        val entries: List<Pair<String, String>>,
        val previousArchived: Boolean,
        val previousUnreadByKey: Map<Pair<String, String>, Boolean>,
    ) : GatewayInboxUndoBatch
}

private class RoutinesBrowserFactoryHolder(
    val factory: BrowserStreamClientFactory?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RoutinesViewModel private constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val restClient: HermesGatewayRestClient,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val preferencesRepository: HyloPreferencesRepository?,
    private val routineTemplatesRepository: RoutineTemplatesRepository?,
    private val sessionSummaryDao: SessionSummaryDao?,
    browserFactoryHolder: RoutinesBrowserFactoryHolder,
) : ViewModel() {

    val browserStreamClientFactory: BrowserStreamClientFactory? = browserFactoryHolder.factory

    @Inject
    constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        preferencesRepository: HyloPreferencesRepository,
        routineTemplatesRepository: RoutineTemplatesRepository,
        browserStreamClientFactory: BrowserStreamClientFactory,
        sessionSummaryDao: SessionSummaryDao,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        preferencesRepository = preferencesRepository,
        routineTemplatesRepository = routineTemplatesRepository,
        sessionSummaryDao = sessionSummaryDao,
        browserFactoryHolder = RoutinesBrowserFactoryHolder(browserStreamClientFactory),
    )

    internal constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        browserStreamClientFactory: BrowserStreamClientFactory? = null,
        routineTemplatesRepository: RoutineTemplatesRepository? = null,
        sessionSummaryDao: SessionSummaryDao? = null,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        preferencesRepository = null,
        routineTemplatesRepository = routineTemplatesRepository,
        sessionSummaryDao = sessionSummaryDao,
        browserFactoryHolder = RoutinesBrowserFactoryHolder(browserStreamClientFactory),
    )

    private val primaryMachineFlow = machineDao.observePrimaryMachine()
    private val fallbackPreferences = MutableStateFlow(UserPreferences())
    private val preferencesFlow = preferencesRepository?.preferences ?: fallbackPreferences

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId == null) flowOf(emptyList()) else agentProfileDao.observeProfilesForMachine(machineId)
        }

    private val _state = MutableStateFlow(RoutinesUiState())
    private val templatesFlow = routineTemplatesRepository?.templates ?: flowOf(emptyList())

    val uiState: StateFlow<RoutinesUiState> = combine(
        primaryMachineFlow,
        profilesFlow,
        preferencesFlow,
        templatesFlow,
        _state,
    ) { machine, profiles, prefs, templates, local ->
        val activeProfile = machine?.activeProfileName?.takeIf { it.isNotBlank() } ?: "default"
        local.copy(
            machine = machine,
            activeProfileName = activeProfile,
            profiles = profiles,
            routineNotificationMode = prefs.routineNotificationMode,
            routineApprovalsNotificationsEnabled = prefs.routineApprovalsNotificationsEnabled,
            routineAlertOverrides = prefs.routineAlertOverrides,
            savedTemplates = templates,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RoutinesUiState(),
    )

    private var currentMachine: MachineEntity? = null
    private var tabRefreshJob: Job? = null
    private val coordinateEpoch = AtomicLong(0L)
    private val lastArchivedSyncByProfile = ConcurrentHashMap<Pair<String, String>, Long>()
    private val probedSessionInfoKeysThisEpoch = ConcurrentHashMap.newKeySet<Pair<String, String>>()
    private val sessionInfoUnsupportedMachines = ConcurrentHashMap.newKeySet<String>()
    private val sessionInfoOmitProfileMachines = ConcurrentHashMap.newKeySet<String>()
    private var lastGatewayInboxUndo: GatewayInboxUndoBatch? = null

    private fun nextCoordinateEpoch(): Long {
        probedSessionInfoKeysThisEpoch.clear()
        return coordinateEpoch.incrementAndGet()
    }

    private fun isEpochCurrent(epoch: Long): Boolean = coordinateEpoch.get() == epoch

    /**
     * Epoch-gated state update (APP-02): drops writes from async loaders/mutations that started
     * before a machine/profile/tab change. Overloads the flow `update` name so existing
     * `return@update` labels inside transforms stay valid.
     */
    private inline fun <T> MutableStateFlow<T>.update(epoch: Long, crossinline transform: (T) -> T) {
        update { current ->
            if (!isEpochCurrent(epoch)) current else transform(current)
        }
    }

    init {
        viewModelScope.launch {
            var previousMachineId: String? = null
            var previousProfile: String? = null
            primaryMachineFlow
                .distinctUntilChanged { a, b ->
                    a?.machineId == b?.machineId && a?.activeProfileName == b?.activeProfileName
                }
                .collectLatest { machine ->
                    val nextMachineId = machine?.machineId
                    val nextProfile = machine?.activeProfileName?.takeIf { it.isNotBlank() } ?: "default"
                    if (previousMachineId != null &&
                        (previousMachineId != nextMachineId || previousProfile != nextProfile)
                    ) {
                        nextCoordinateEpoch()
                        tabRefreshJob?.cancel()
                        _state.update { prev ->
                            RoutinesUiState(
                                selectedTab = prev.selectedTab,
                                routineFilter = prev.routineFilter,
                            )
                        }
                    }
                    previousMachineId = nextMachineId
                    previousProfile = nextProfile
                    currentMachine = machine
                    if (machine != null) {
                        refreshActiveTab(machine)
                    }
                }
        }

        // Refresh WS-backed Inbox whenever WebSocket transitions to Connected.
        viewModelScope.launch {
            gatewaySessionEngine.connectionState
                .map { it is ConnectionStatus.Connected }
                .distinctUntilChanged()
                .collect { connected ->
                    val machine = currentMachine
                    if (connected && machine != null) {
                        refreshInbox(silent = true)
                    }
                }
        }

        // Live refresh Cron Jobs, Triggers & Inbox when server pushes `cron.changed`, `triggers.changed`, or `sessions.changed`.
        viewModelScope.launch {
            var cronRefreshJob: Job? = null
            gatewaySessionEngine.controlEvents.collect { envelope ->
                if (envelope.event is GatewayEvent.CronChanged ||
                    envelope.event is GatewayEvent.TriggersChanged ||
                    envelope.event is GatewayEvent.SessionsChanged
                ) {
                    val machine = currentMachine ?: return@collect
                    val isSessionsOnly = envelope.event is GatewayEvent.SessionsChanged
                    cronRefreshJob?.cancel()
                    cronRefreshJob = viewModelScope.launch {
                        delay(350L)
                        if (!isSessionsOnly) {
                            refreshCronJobs(machine, silent = true)
                        }
                        refreshInbox(silent = true)
                    }
                }
            }
        }
    }

    fun selectTab(tab: RoutinesHubTab) {
        _state.update { it.copy(selectedTab = tab, notice = null) }
        val machine = currentMachine ?: return
        nextCoordinateEpoch()
        tabRefreshJob?.cancel()
        tabRefreshJob = viewModelScope.launch {
            when (tab) {
                RoutinesHubTab.CRON -> refreshCronJobs(machine)
                RoutinesHubTab.BLUEPRINTS -> refreshBlueprints(machine)
                RoutinesHubTab.INBOX -> refreshInbox(forceArchivedSync = true)
                RoutinesHubTab.KANBAN -> refreshKanban(machine)
            }
        }
    }

    fun refreshCurrentTab() {
        val machine = currentMachine ?: return
        nextCoordinateEpoch()
        tabRefreshJob?.cancel()
        tabRefreshJob = viewModelScope.launch { refreshActiveTab(machine) }
    }

    fun requestInboxRefresh(
        silent: Boolean = false,
        forceArchivedSync: Boolean = false,
    ) {
        if (currentMachine == null) return
        viewModelScope.launch {
            refreshInbox(silent = silent, forceArchivedSync = forceArchivedSync)
        }
    }

    fun clearBanner() {
        _state.update { it.copy(notice = null) }
    }

    fun setRoutineNotificationMode(mode: RoutineNotificationMode) {
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.setRoutineNotificationMode(mode)
            }
        } else {
            fallbackPreferences.update {
                it.copy(
                    routineNotificationMode = mode,
                    cronNotificationsEnabled = mode != RoutineNotificationMode.OFF,
                )
            }
        }
    }

    fun setRoutineApprovalsNotificationsEnabled(enabled: Boolean) {
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.setRoutineApprovalsNotificationsEnabled(enabled)
            }
        } else {
            fallbackPreferences.update {
                it.copy(routineApprovalsNotificationsEnabled = enabled)
            }
        }
    }

    fun setRoutineAlertOverride(
        routineKey: String,
        override: RoutineAlertOverride?,
    ) {
        val trimmed = routineKey.trim()
        if (trimmed.isEmpty()) return
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.setRoutineAlertOverride(trimmed, override)
            }
        } else {
            fallbackPreferences.update { current ->
                val next = LinkedHashMap(current.routineAlertOverrides)
                if (override == null) {
                    next.remove(trimmed)
                } else {
                    next[trimmed] = override
                }
                current.copy(routineAlertOverrides = next)
            }
        }
    }

    private suspend fun refreshActiveTab(machine: MachineEntity) {
        when (_state.value.selectedTab) {
            RoutinesHubTab.CRON -> {
                refreshCronJobs(machine)
                refreshInbox(silent = true)
            }
            RoutinesHubTab.BLUEPRINTS -> refreshBlueprints(machine)
            RoutinesHubTab.INBOX -> refreshInbox()
            RoutinesHubTab.KANBAN -> refreshKanban(machine)
        }
    }

    // ── Pillar 1: Cron Routines CRUD, Controls & Runs ────────────────────────────────────────────

    private suspend fun refreshCronJobs(
        machine: MachineEntity,
        silent: Boolean = false,
    ) {
        val epoch = coordinateEpoch.get()
        if (!silent) {
            _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            coroutineScope {
                val jobsDeferred = async { restClient.listCronJobs(machine, profile = "all") }
                val targetsDeferred = async {
                    runCatching { restClient.listCronDeliveryTargets(machine, profile = profile) }.getOrNull()
                }
                val triggersDeferred = async { fetchEventTriggersSafely(machine) }
                val jobs = jobsDeferred.await()
                val targets = targetsDeferred.await()?.targets.orEmpty()
                val (triggersResult, triggersUnavailable) = triggersDeferred.await()
                _state.update(epoch) { current ->
                    current.copy(
                        isLoading = false,
                        cronJobs = jobs,
                        deliveryTargets = if (targets.isNotEmpty()) targets else current.deliveryTargets,
                        eventTriggers = triggersResult ?: current.eventTriggers,
                        eventTriggersUnavailableReason = when {
                            triggersResult != null && triggersUnavailable == null -> null
                            triggersUnavailable != null -> triggersUnavailable
                            else -> current.eventTriggersUnavailableReason
                        },
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = if (silent) {
                        it.notice
                    } else {
                        GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load cron jobs.",
                            retryAction = ::refreshCurrentTab,
                        )
                    },
                )
            }
        }
    }

    private suspend fun fetchEventTriggersSafely(
        machine: MachineEntity,
    ): Pair<List<EventTriggerItem>?, String?> = try {
        restClient.listEventTriggers(machine, profile = "all").triggers to null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (netEx: GatewayNetworkException) {
        val status = (netEx.error as? GatewayNetworkError.HttpStatus)?.statusCode
        if (status == 404 || status == 501 || status == 503) {
            emptyList<EventTriggerItem>() to
                "Event triggers require a Hermes Gateway host with event_triggers_v1 enabled."
        } else {
            null to null
        }
    } catch (_: Throwable) {
        null to null
    }

    fun setRoutineFilter(filter: RoutineListFilter) {
        _state.update { it.copy(routineFilter = filter) }
    }

    fun setRoutineSearchQuery(query: String) {
        _state.update { it.copy(routineSearchQuery = query) }
    }

    fun setRoutineProfileFilter(profile: String?) {
        _state.update { current ->
            val normalized = profile?.trim()?.takeIf { it.isNotBlank() }
            current.copy(
                routineProfileFilter = if (current.routineProfileFilter.equals(normalized, ignoreCase = true)) {
                    null
                } else {
                    normalized
                },
            )
        }
    }

    fun openRoutinesForProfile(profile: String) {
        val normalized = profile.trim().takeIf { it.isNotBlank() }
        _state.update { current ->
            current.copy(
                selectedTab = RoutinesHubTab.CRON,
                routineProfileFilter = normalized,
                routineSearchQuery = "",
                notice = null,
            )
        }
        val machine = currentMachine ?: return
        nextCoordinateEpoch()
        viewModelScope.launch { refreshCronJobs(machine, silent = true) }
    }

    fun createEventTrigger(
        name: String,
        source: String,
        profile: String,
        filterExpr: EventTriggerFilter,
        prompt: String,
        deliver: String,
        cooldownSeconds: Int,
        maxRunsPerDay: Int,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val cleanName = name.trim()
        val cleanPrompt = prompt.trim()
        if (cleanName.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Trigger name is required.")) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val created = restClient.createEventTrigger(
                    machine = machine,
                    request = EventTriggerUpsertRequest(
                        name = cleanName,
                        source = source.trim().ifBlank { EventTriggerItem.SOURCE_WEBHOOK },
                        profile = profile.trim().ifBlank { "default" },
                        enabled = true,
                        filterExpr = filterExpr,
                        prompt = cleanPrompt,
                        deliver = deliver.trim().ifBlank { "teammate" },
                        cooldownSeconds = cooldownSeconds.coerceAtLeast(0),
                        maxRunsPerDay = maxRunsPerDay.coerceIn(1, 500),
                    ),
                )
                val secret = created.signingSecret?.trim()?.takeIf { it.isNotEmpty() }
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Created trigger '${created.displayTitle}'."),
                        revealedTriggerSecret = secret?.let { s -> s to created.webhookUrl },
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshCronJobs(machine, silent = true)
                    onComplete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not create trigger.",
                            retryAction = {
                                createEventTrigger(
                                    name = name,
                                    source = source,
                                    profile = profile,
                                    filterExpr = filterExpr,
                                    prompt = prompt,
                                    deliver = deliver,
                                    cooldownSeconds = cooldownSeconds,
                                    maxRunsPerDay = maxRunsPerDay,
                                    onComplete = onComplete,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun updateEventTrigger(
        trigger: EventTriggerItem,
        name: String,
        source: String,
        profile: String,
        filterExpr: EventTriggerFilter,
        prompt: String,
        deliver: String,
        cooldownSeconds: Int,
        maxRunsPerDay: Int,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val updated = restClient.updateEventTrigger(
                    machine = machine,
                    triggerId = trigger.id,
                    request = EventTriggerUpsertRequest(
                        name = name.trim().ifBlank { trigger.displayTitle },
                        source = source.trim().ifBlank { trigger.source },
                        profile = profile.trim().ifBlank { trigger.effectiveProfile },
                        enabled = trigger.enabled,
                        filterExpr = filterExpr,
                        prompt = prompt.trim(),
                        skills = trigger.skills,
                        deliver = deliver.trim().ifBlank { trigger.deliver },
                        cooldownSeconds = cooldownSeconds.coerceAtLeast(0),
                        maxRunsPerDay = maxRunsPerDay.coerceIn(1, 500),
                    ),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Updated trigger '${updated.displayTitle}'."),
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshCronJobs(machine, silent = true)
                    onComplete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not update trigger.",
                            retryAction = {
                                updateEventTrigger(
                                    trigger = trigger,
                                    name = name,
                                    source = source,
                                    profile = profile,
                                    filterExpr = filterExpr,
                                    prompt = prompt,
                                    deliver = deliver,
                                    cooldownSeconds = cooldownSeconds,
                                    maxRunsPerDay = maxRunsPerDay,
                                    onComplete = onComplete,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun pauseOrResumeEventTrigger(trigger: EventTriggerItem) {
        val machine = currentMachine ?: return
        val shouldResume = !trigger.enabled
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val updated = if (shouldResume) {
                    restClient.resumeEventTrigger(machine, trigger.id)
                } else {
                    restClient.pauseEventTrigger(machine, trigger.id)
                }
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(
                            if (shouldResume) {
                                "Resumed trigger '${updated.displayTitle}'."
                            } else {
                                "Paused trigger '${updated.displayTitle}'."
                            },
                        ),
                    )
                }
                if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Trigger update failed.",
                            retryAction = { pauseOrResumeEventTrigger(trigger) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteEventTrigger(trigger: EventTriggerItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.deleteEventTrigger(machine, trigger.id)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Deleted trigger '${trigger.displayTitle}'."),
                    )
                }
                if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not delete trigger.",
                            retryAction = { deleteEventTrigger(trigger) },
                        ),
                    )
                }
            }
        }
    }

    fun openTriggerTestDialog(trigger: EventTriggerItem) {
        _state.update {
            it.copy(
                activeTestTrigger = trigger,
                lastTriggerTestResult = null,
                notice = null,
            )
        }
    }

    fun runEventTriggerTest(
        trigger: EventTriggerItem,
        sampleJsonText: String,
    ) {
        val machine = currentMachine ?: return
        val parsedObj = try {
            val trimmed = sampleJsonText.trim().ifBlank { "{}" }
            HyloJson.parseToJsonElement(trimmed) as? JsonObject
        } catch (_: Throwable) {
            null
        }
        if (parsedObj == null) {
            _state.update { it.copy(notice = HubNotice.error("Sample payload must be a valid JSON object.")) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val result = restClient.testEventTrigger(
                    machine = machine,
                    triggerId = trigger.id,
                    request = EventTriggerTestRequest(samplePayload = parsedObj),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        lastTriggerTestResult = result,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Dry-run test failed.",
                            retryAction = { runEventTriggerTest(trigger, sampleJsonText) },
                        ),
                    )
                }
            }
        }
    }

    fun dismissTriggerTestDialog() {
        _state.update {
            it.copy(
                activeTestTrigger = null,
                lastTriggerTestResult = null,
            )
        }
    }

    fun openTriggerDeliveries(trigger: EventTriggerItem) {
        val machine = currentMachine ?: return
        _state.update {
            it.copy(
                selectedTriggerForDeliveries = trigger,
                selectedTriggerDeliveries = emptyList(),
                isLoadingTriggerDeliveries = true,
                notice = null,
            )
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            try {
                val response = restClient.listEventTriggerDeliveries(machine, trigger.id, limit = 25)
                _state.update(epoch) {
                    if (it.selectedTriggerForDeliveries?.id != trigger.id) return@update it
                    it.copy(
                        isLoadingTriggerDeliveries = false,
                        selectedTriggerDeliveries = response.deliveries,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    if (it.selectedTriggerForDeliveries?.id != trigger.id) return@update it
                    it.copy(
                        isLoadingTriggerDeliveries = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load trigger deliveries.",
                            retryAction = { openTriggerDeliveries(trigger) },
                        ),
                    )
                }
            }
        }
    }

    fun dismissTriggerDeliveries() {
        _state.update {
            it.copy(
                selectedTriggerForDeliveries = null,
                selectedTriggerDeliveries = emptyList(),
                isLoadingTriggerDeliveries = false,
            )
        }
    }

    fun rotateTriggerSecret(trigger: EventTriggerItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val rotated = restClient.rotateEventTriggerSecret(machine, trigger.id)
                val secret = rotated.signingSecret.trim()
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        revealedTriggerSecret = if (secret.isNotEmpty()) {
                            secret to (rotated.webhookUrl ?: trigger.webhookUrl)
                        } else {
                            null
                        },
                        notice = HubNotice.info("Rotated signing secret for '${trigger.displayTitle}'."),
                    )
                }
                if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not rotate secret.",
                            retryAction = { rotateTriggerSecret(trigger) },
                        ),
                    )
                }
            }
        }
    }

    fun clearRevealedTriggerSecret() {
        _state.update { it.copy(revealedTriggerSecret = null) }
    }

    fun createCronRoutine(
        name: String,
        schedule: String,
        prompt: String,
        deliver: String,
        model: String? = null,
        workdir: String? = null,
        profileOverride: String? = null,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val trimmedSchedule = schedule.trim()
        if (trimmedSchedule.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Schedule expression is required.")) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = profileOverride?.trim()?.takeIf { it.isNotBlank() }
                    ?: machine.activeProfileName.takeIf { it.isNotBlank() }
                    ?: "default"
                val created = restClient.createCronJob(
                    machine = machine,
                    profile = profile,
                    request = CronJobCreateRequest(
                        schedule = trimmedSchedule,
                        prompt = prompt.trim(),
                        name = name.trim(),
                        deliver = deliver.trim().ifBlank { "local" },
                        model = model?.trim()?.takeIf { it.isNotBlank() },
                        workdir = workdir?.trim()?.takeIf { it.isNotBlank() },
                    ),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Created routine '${created.displayTitle}'."),
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshCronJobs(machine, silent = true)
                    onComplete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not create routine.",
                            retryAction = {
                                createCronRoutine(
                                    name = name,
                                    schedule = schedule,
                                    prompt = prompt,
                                    deliver = deliver,
                                    model = model,
                                    workdir = workdir,
                                    profileOverride = profileOverride,
                                    onComplete = onComplete,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun updateCronRoutine(
        job: CronJobItem,
        name: String,
        schedule: String,
        prompt: String,
        deliver: String,
        model: String? = null,
        workdir: String? = null,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val updates = buildJsonObject {
                    put("name", JsonPrimitive(name.trim()))
                    if (schedule.isNotBlank()) put("schedule", JsonPrimitive(schedule.trim()))
                    put("prompt", JsonPrimitive(prompt.trim()))
                    if (deliver.isNotBlank()) put("deliver", JsonPrimitive(deliver.trim()))
                    val trimmedModel = model?.trim()
                    if (!trimmedModel.isNullOrEmpty() || (model != null && !job.model.isNullOrBlank())) {
                        put("model", JsonPrimitive(trimmedModel.orEmpty()))
                    }
                    val trimmedWorkdir = workdir?.trim()
                    if (!trimmedWorkdir.isNullOrEmpty() || (workdir != null && !job.workdir.isNullOrBlank())) {
                        put("workdir", JsonPrimitive(trimmedWorkdir.orEmpty()))
                    }
                }
                val updated = restClient.updateCronJob(
                    machine = machine,
                    jobId = job.id,
                    profile = job.effectiveProfile,
                    updates = updates,
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Updated '${updated.displayTitle}'."),
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshCronJobs(machine, silent = true)
                    onComplete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not update routine.",
                            retryAction = {
                                updateCronRoutine(
                                    job = job,
                                    name = name,
                                    schedule = schedule,
                                    prompt = prompt,
                                    deliver = deliver,
                                    model = model,
                                    workdir = workdir,
                                    onComplete = onComplete,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun pauseOrResumeCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        val shouldResume = !job.enabled || job.state.equals("paused", ignoreCase = true)
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val updated = if (shouldResume) {
                    restClient.resumeCronJob(machine, job.id, job.effectiveProfile)
                } else {
                    restClient.pauseCronJob(machine, job.id, job.effectiveProfile)
                }
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(
                            if (shouldResume) {
                                "Resumed '${updated.displayTitle}'."
                            } else {
                                "Paused '${updated.displayTitle}'."
                            },
                        ),
                    )
                }
                if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Routine state update failed.",
                            retryAction = { pauseOrResumeCronRoutine(job) },
                        ),
                    )
                }
            }
        }
    }

    fun triggerCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val updated = restClient.triggerCronJob(machine, job.id, job.effectiveProfile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(
                            updated.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Triggered '${updated.displayTitle}'.",
                        ),
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshCronJobs(machine, silent = true)
                    refreshInbox(silent = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not trigger routine.",
                            retryAction = { triggerCronRoutine(job) },
                        ),
                    )
                }
            }
        }
    }

    fun cancelCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val result = restClient.cancelCronJob(machine, job.id, job.effectiveProfile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(
                            result.detail.ifBlank {
                                if (result.cancelled) "Cancelled running execution." else "No active run to cancel."
                            },
                        ),
                    )
                }
                if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Cancel request failed.",
                            retryAction = { cancelCronRoutine(job) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.deleteCronJob(machine, job.id, job.effectiveProfile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Deleted '${job.displayTitle}'."),
                    )
                }
                if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not delete routine.",
                            retryAction = { deleteCronRoutine(job) },
                        ),
                    )
                }
            }
        }
    }

    fun openCronJobRuns(job: CronJobItem) {
        val machine = currentMachine ?: return
        _state.update {
            it.copy(
                selectedJobForRuns = job,
                selectedJobRuns = emptyList(),
                isLoadingRuns = true,
                notice = null,
            )
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            try {
                val response = restClient.getCronJobRuns(
                    machine = machine,
                    jobId = job.id,
                    profile = job.effectiveProfile,
                    limit = 25,
                )
                _state.update(epoch) {
                    val selected = it.selectedJobForRuns
                    if (selected == null ||
                        selected.id != job.id ||
                        selected.effectiveProfile != job.effectiveProfile
                    ) {
                        return@update it
                    }
                    it.copy(
                        selectedJobRuns = response.runs,
                        isLoadingRuns = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    val selected = it.selectedJobForRuns
                    if (selected == null ||
                        selected.id != job.id ||
                        selected.effectiveProfile != job.effectiveProfile
                    ) {
                        return@update it
                    }
                    it.copy(
                        isLoadingRuns = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load run history.",
                            retryAction = { openCronJobRuns(job) },
                        ),
                    )
                }
            }
        }
    }

    fun closeCronJobRuns() {
        _state.update { it.copy(selectedJobForRuns = null, selectedJobRuns = emptyList(), isLoadingRuns = false) }
    }

    // ── Pillar 1B: Automation Blueprints ─────────────────────────────────────────────────────────

    private suspend fun refreshBlueprints(machine: MachineEntity) {
        val epoch = coordinateEpoch.get()
        _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val response = restClient.listCronBlueprints(machine, profile = profile)
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    blueprints = response.blueprints,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Failed to load automation blueprints.",
                        retryAction = ::refreshCurrentTab,
                    ),
                )
            }
        }
    }

    fun setBlueprintCategoryFilter(category: String?) {
        _state.update { it.copy(blueprintCategoryFilter = category) }
    }

    fun instantiateBlueprint(
        blueprintKey: String,
        values: Map<String, String>,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val jsonValues = JsonObject(
                    values
                        .filterValues { it.isNotBlank() }
                        .mapValues { (_, v) -> JsonPrimitive(v.trim()) },
                )
                val created = restClient.instantiateCronBlueprint(
                    machine = machine,
                    profile = profile,
                    blueprintKey = blueprintKey,
                    values = jsonValues,
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Scheduled blueprint '${created.displayTitle}'."),
                        selectedTab = RoutinesHubTab.CRON,
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshCronJobs(machine, silent = true)
                    onComplete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not instantiate blueprint.",
                            retryAction = { instantiateBlueprint(blueprintKey, values, onComplete) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 1C: Execution Inbox (WS `inbox.list` / `inbox.read` + 3-tier archived inference) ───

    fun selectGatewayInboxFilter(filter: GatewayInboxFilter) {
        _state.update { it.copy(gatewayInboxFilter = filter) }
    }

    fun updateGatewayInboxSearchQuery(query: String) {
        _state.update { it.copy(gatewayInboxSearchQuery = query) }
    }

    fun toggleGatewayInboxSortOrder() {
        _state.update { current ->
            val next = if (current.gatewayInboxSortOrder == InboxSortOrder.NEWEST) {
                InboxSortOrder.OLDEST
            } else {
                InboxSortOrder.NEWEST
            }
            current.copy(gatewayInboxSortOrder = next)
        }
    }

    fun toggleGatewayInboxGroupByJob() {
        _state.update { it.copy(gatewayInboxGroupByJob = !it.gatewayInboxGroupByJob) }
    }

    fun toggleGatewayInboxGroupExpanded(groupId: String) {
        if (groupId.isBlank()) return
        _state.update { current ->
            val next = if (groupId in current.gatewayInboxExpandedGroupIds) {
                current.gatewayInboxExpandedGroupIds - groupId
            } else {
                current.gatewayInboxExpandedGroupIds + groupId
            }
            current.copy(gatewayInboxExpandedGroupIds = next)
        }
    }

    fun dismissGatewayInboxStatus() {
        lastGatewayInboxUndo = null
        _state.update { it.copy(gatewayInboxStatusMessage = null, canUndoGatewayInboxAction = false) }
    }

    private suspend fun refreshInbox(
        silent: Boolean = false,
        forceArchivedSync: Boolean = false,
    ) {
        val epoch = coordinateEpoch.get()
        val machine = currentMachine ?: return
        if (!silent) {
            _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        }
        try {
            val activeProfile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val targetProfiles = buildList {
                uiState.value.profiles.forEach { p ->
                    val trimmed = p.profileName.trim()
                    if (trimmed.isNotEmpty()) add(trimmed)
                }
                add(activeProfile)
            }.distinctBy { it.lowercase() }

            val previousEntriesByProfile = _state.value.gatewayInboxEntries.groupBy {
                it.profileName.trim().lowercase()
            }

            val outcomes = coroutineScope {
                targetProfiles.map { profileName ->
                    async {
                        try {
                            val result = gatewaySessionEngine.sendRpc<InboxListParams, InboxListResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.INBOX_LIST,
                                params = InboxListParams(profile = profileName, limit = GATEWAY_INBOX_LIMIT),
                            )
                            Triple(profileName, result.items, null as Throwable?)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (err: Throwable) {
                            Triple(profileName, null, err)
                        }
                    }
                }.map { it.await() }
            }

            val mergedEntries = ArrayList<GatewayInboxEntry>()
            val failedProfiles = ArrayList<String>()
            var firstError: Throwable? = null
            for ((profileName, items, err) in outcomes) {
                val lowerProfile = profileName.lowercase()
                val prevMap = previousEntriesByProfile[lowerProfile]
                    ?.associateBy { it.item.sessionId }
                    .orEmpty()
                if (items != null) {
                    items.forEach { item ->
                        mergedEntries.add(
                            GatewayInboxEntry(
                                profileName = profileName,
                                item = item,
                                isArchived = prevMap[item.sessionId]?.isArchived,
                            ),
                        )
                    }
                } else {
                    failedProfiles.add(profileName)
                    if (firstError == null) firstError = err
                    previousEntriesByProfile[lowerProfile]?.let(mergedEntries::addAll)
                }
            }

            // If every profile failed on a non-silent refresh, surface the error clearly.
            if (failedProfiles.size == targetProfiles.size && firstError != null) {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        failedInboxProfiles = failedProfiles,
                        notice = if (silent) {
                            it.notice
                        } else {
                            GatewayErrorMapper.map(
                                throwable = firstError,
                                fallbackMessage = "Failed to load inbox.",
                                retryAction = ::refreshCurrentTab,
                            )
                        },
                    )
                }
                return
            }

            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    gatewayInboxEntries = mergedEntries,
                    inboxItems = mergedEntries.filter { entry -> entry.isArchived != true }.map { entry -> entry.item },
                    unreadInboxCount = mergedEntries.count { entry -> entry.isArchived != true && entry.item.unread },
                    failedInboxProfiles = failedProfiles,
                )
            }

            if (_state.value.selectedTab == RoutinesHubTab.INBOX && isEpochCurrent(epoch)) {
                syncGatewayInboxArchivedStates(
                    machine = machine,
                    entries = mergedEntries,
                    epoch = epoch,
                    force = forceArchivedSync,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = if (silent) {
                        it.notice
                    } else {
                        GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load inbox.",
                            retryAction = ::refreshCurrentTab,
                        )
                    },
                )
            }
        }
    }

    private suspend fun syncGatewayInboxArchivedStates(
        machine: MachineEntity,
        entries: List<GatewayInboxEntry>,
        epoch: Long,
        force: Boolean,
    ) {
        if (entries.isEmpty()) return
        if (force) {
            probedSessionInfoKeysThisEpoch.clear()
        }
        val nowMs = System.currentTimeMillis()
        val updatedByKey = HashMap<Pair<String, String>, Boolean?>(entries.size)
        val entriesByProfile = entries.groupBy { it.profileName.ifBlank { "default" } }
        val profilesToSync = ArrayList<Pair<String, List<GatewayInboxEntry>>>()

        for ((profileName, profileEntries) in entriesByProfile) {
            if (!isEpochCurrent(epoch)) return
            val cacheKey = machine.machineId to profileName.lowercase()
            val lastSyncMs = lastArchivedSyncByProfile[cacheKey] ?: 0L
            if (!force && nowMs - lastSyncMs < ARCHIVED_SYNC_TTL_MS && profileEntries.all { it.isArchived != null }) {
                profileEntries.forEach { updatedByKey[profileName.lowercase() to it.item.sessionId] = it.isArchived }
                continue
            }
            lastArchivedSyncByProfile[cacheKey] = nowMs
            profilesToSync.add(profileName to profileEntries)
        }

        if (profilesToSync.isNotEmpty()) {
            val semaphore = Semaphore(BULK_RPC_CONCURRENCY)
            val profileResults = coroutineScope {
                profilesToSync.map { (profileName, _) ->
                    async {
                        if (!isEpochCurrent(epoch)) return@async null
                        // Tier 1: Room SessionSummaryDao warm cache
                        val cachedById = try {
                            sessionSummaryDao?.listForProfile(machine.machineId, profileName, includeArchived = true)
                                ?.associate { it.sessionId to it.isArchived }
                                .orEmpty()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            emptyMap()
                        }

                        // Tier 2: canonical session.list(limit=200, scope="stored", picker=true)
                        val listResult = semaphore.withPermit {
                            if (!isEpochCurrent(epoch)) return@withPermit null
                            try {
                                gatewaySessionEngine.listSessionsWithLegacyFallback(
                                    machineId = machine.machineId,
                                    params = CanonicalListParams(
                                        profile = profileName,
                                        scope = "stored",
                                        limit = GATEWAY_INBOX_LIMIT,
                                        picker = true,
                                    ),
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                null
                            }
                        }
                        Triple(profileName, cachedById, listResult)
                    }
                }.awaitAll()
            }
            if (!isEpochCurrent(epoch)) return

            for (index in profilesToSync.indices) {
                val (profileName, profileEntries) = profilesToSync[index]
                val result = profileResults[index] ?: continue
                val cachedById = result.second
                val listResult = result.third
                val lowerProfile = profileName.lowercase()

                for (entry in profileEntries) {
                    val cached = cachedById[entry.item.sessionId]
                    updatedByKey[lowerProfile to entry.item.sessionId] = cached ?: entry.isArchived
                }

                if (listResult != null) {
                    val storedIds = listResult.sessions.map { it.effectiveSessionId }.toHashSet()
                    val isCompleteList = listResult.sessions.isNotEmpty() &&
                        listResult.sessions.size < GATEWAY_INBOX_LIMIT &&
                        listResult.nextCursor.isNullOrBlank()
                    val unpinnedMinTs = listResult.sessions
                        .filter { it.pinned != true }
                        .mapNotNull { it.lastActiveAt ?: it.startedAt }
                        .minOrNull()

                    for (entry in profileEntries) {
                        val key = lowerProfile to entry.item.sessionId
                        when {
                            entry.item.sessionId in storedIds -> updatedByKey[key] = false
                            entry.item.running -> updatedByKey[key] = false
                            isCompleteList -> updatedByKey[key] = true
                            unpinnedMinTs != null && entry.item.deliveredAt > unpinnedMinTs -> updatedByKey[key] = true
                        }
                    }
                }
            }

            // Tier 3: bounded <=6 session.info probes per refresh with -32601 circuit breaker & 4000 profile strip
            if (machine.machineId !in sessionInfoUnsupportedMachines) {
                val probeCandidates = ArrayList<Triple<String, String, Pair<String, String>>>(MAX_SESSION_INFO_PROBES_PER_REFRESH)
                val seenCandidateKeys = HashSet<Pair<String, String>>()
                for ((profileName, profileEntries) in profilesToSync) {
                    if (probeCandidates.size >= MAX_SESSION_INFO_PROBES_PER_REFRESH) break
                    val lowerProfile = profileName.lowercase()
                    for (entry in profileEntries) {
                        if (probeCandidates.size >= MAX_SESSION_INFO_PROBES_PER_REFRESH) break
                        val key = lowerProfile to entry.item.sessionId
                        if (updatedByKey[key] != null) continue
                        if (key in probedSessionInfoKeysThisEpoch) continue
                        if (!seenCandidateKeys.add(key)) continue
                        probeCandidates.add(Triple(profileName, entry.item.sessionId, key))
                    }
                }

                if (probeCandidates.isNotEmpty() && isEpochCurrent(epoch)) {
                    // Run the first probe as a canary to detect -32601 (unsupported) or 4000 (omitProfile)
                    // once before fanning out the remaining bounded probes concurrently.
                    val first = probeCandidates.first()
                    if (probedSessionInfoKeysThisEpoch.add(first.third)) {
                        val firstOutcome = gatewaySessionEngine.getSessionInfoWithFallback(
                            machineId = machine.machineId,
                            sessionId = first.second,
                            profile = first.first,
                            omitProfile = machine.machineId in sessionInfoOmitProfileMachines,
                        )
                        when (firstOutcome) {
                            SessionInfoProbeOutcome.MethodNotFound -> {
                                sessionInfoUnsupportedMachines.add(machine.machineId)
                            }
                            is SessionInfoProbeOutcome.Found -> {
                                if (firstOutcome.profileRejected) {
                                    sessionInfoOmitProfileMachines.add(machine.machineId)
                                }
                                updatedByKey[first.third] = firstOutcome.result.archived
                            }
                            is SessionInfoProbeOutcome.Failed -> Unit
                        }
                    }

                    val remainingCandidates = probeCandidates.drop(1)
                    if (remainingCandidates.isNotEmpty() &&
                        isEpochCurrent(epoch) &&
                        machine.machineId !in sessionInfoUnsupportedMachines
                    ) {
                        val toProbe = remainingCandidates.filter { probedSessionInfoKeysThisEpoch.add(it.third) }
                        if (toProbe.isNotEmpty()) {
                            val omitProfileSnapshot = machine.machineId in sessionInfoOmitProfileMachines
                            val probeOutcomes = coroutineScope {
                                toProbe.map { (profileName, sessionId, key) ->
                                    async {
                                        semaphore.withPermit {
                                            if (!isEpochCurrent(epoch) || machine.machineId in sessionInfoUnsupportedMachines) {
                                                return@withPermit null
                                            }
                                            key to gatewaySessionEngine.getSessionInfoWithFallback(
                                                machineId = machine.machineId,
                                                sessionId = sessionId,
                                                profile = profileName,
                                                omitProfile = omitProfileSnapshot || machine.machineId in sessionInfoOmitProfileMachines,
                                            )
                                        }
                                    }
                                }.awaitAll()
                            }
                            for (pair in probeOutcomes) {
                                val (key, outcome) = pair ?: continue
                                when (outcome) {
                                    SessionInfoProbeOutcome.MethodNotFound -> {
                                        sessionInfoUnsupportedMachines.add(machine.machineId)
                                    }
                                    is SessionInfoProbeOutcome.Found -> {
                                        if (outcome.profileRejected) {
                                            sessionInfoOmitProfileMachines.add(machine.machineId)
                                        }
                                        updatedByKey[key] = outcome.result.archived
                                    }
                                    is SessionInfoProbeOutcome.Failed -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }

        _state.update(epoch) { current ->
            val refreshed = current.gatewayInboxEntries.map { entry ->
                val key = entry.profileName.lowercase() to entry.item.sessionId
                val inferred = updatedByKey[key]
                if (inferred != null && inferred != entry.isArchived) entry.copy(isArchived = inferred) else entry
            }
            current.copy(
                gatewayInboxEntries = refreshed,
                inboxItems = refreshed.filter { it.isArchived != true }.map { it.item },
                unreadInboxCount = refreshed.count { it.isArchived != true && it.item.unread },
            )
        }
    }

    fun openGatewayInboxEntry(entry: GatewayInboxEntry) {
        val machine = currentMachine ?: return
        val epoch = coordinateEpoch.get()
        val entryProfile = entry.profileName.ifBlank {
            machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        }
        val toMarkRead = ArrayList<GatewayInboxEntry>()
        if (entry.item.unread) {
            toMarkRead.add(entry)
        }
        if (_state.value.gatewayInboxGroupByJob) {
            val targetJobKey = entry.item.jobId.trim().ifBlank { stripBotDisplayPrefix(entry.item.jobName) }.lowercase()
            if (targetJobKey.isNotEmpty()) {
                val olderUnread = _state.value.gatewayInboxEntries.filter { other ->
                    val otherKey = other.item.jobId.trim().ifBlank { stripBotDisplayPrefix(other.item.jobName) }.lowercase()
                    other.item.sessionId != entry.item.sessionId &&
                        other.profileName.equals(entryProfile, ignoreCase = true) &&
                        otherKey == targetJobKey &&
                        !other.item.running &&
                        other.isArchived != true &&
                        other.item.unread &&
                        (other.item.deliveredAt < entry.item.deliveredAt ||
                            (other.item.deliveredAt == entry.item.deliveredAt && other.item.sessionId < entry.item.sessionId))
                }
                toMarkRead.addAll(olderUnread)
            }
        }
        if (toMarkRead.isEmpty()) return

        viewModelScope.launch {
            val prevMap = toMarkRead.associate {
                (it.profileName.lowercase() to it.item.sessionId) to it.item.unread
            }
            val settledOlderCount = toMarkRead.count { it.item.sessionId != entry.item.sessionId }
            val semaphore = Semaphore(BULK_RPC_CONCURRENCY)
            val updatedKeys = coroutineScope {
                toMarkRead.map { target ->
                    val profile = target.profileName.ifBlank { entryProfile }
                    async {
                        semaphore.withPermit {
                            try {
                                gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                                    machineId = machine.machineId,
                                    method = GatewayMethods.INBOX_READ,
                                    params = InboxReadParams(profile = profile, sessionId = target.item.sessionId, read = true),
                                )
                                profile.lowercase() to target.item.sessionId
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull().toHashSet()
            }
            if (updatedKeys.isEmpty()) return@launch
            val undoBatch = if (settledOlderCount > 0) {
                GatewayInboxUndoBatch.Read(
                    machineId = machine.machineId,
                    entries = toMarkRead.map { it.profileName.ifBlank { entryProfile } to it.item.sessionId }
                        .filter { (p, s) -> (p.lowercase() to s) in updatedKeys },
                    previousUnreadByKey = prevMap,
                )
            } else {
                null
            }
            lastGatewayInboxUndo = undoBatch
            _state.update(epoch) { current ->
                val nextEntries = current.gatewayInboxEntries.map { existing ->
                    if ((existing.profileName.lowercase() to existing.item.sessionId) in updatedKeys) {
                        existing.copy(item = existing.item.copy(unread = false))
                    } else {
                        existing
                    }
                }
                current.copy(
                    gatewayInboxEntries = nextEntries,
                    inboxItems = nextEntries.filter { it.isArchived != true }.map { it.item },
                    unreadInboxCount = nextEntries.count { it.isArchived != true && it.item.unread },
                    gatewayInboxStatusMessage = if (settledOlderCount > 0) {
                        "Settled $settledOlderCount older ${if (settledOlderCount == 1) "run" else "runs"}"
                    } else {
                        current.gatewayInboxStatusMessage
                    },
                    canUndoGatewayInboxAction = undoBatch != null,
                )
            }
        }
    }

    fun archiveGatewayInboxEntries(
        entries: List<GatewayInboxEntry>,
        archived: Boolean,
    ) {
        val machine = currentMachine ?: return
        val actionable = entries.filter { !it.item.running }
        if (actionable.isEmpty()) {
            if (entries.isNotEmpty()) {
                _state.update {
                    it.copy(
                        gatewayInboxStatusMessage = "Running routine sessions cannot be archived.",
                        canUndoGatewayInboxAction = false,
                    )
                }
            }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val defaultProfile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val semaphore = Semaphore(BULK_RPC_CONCURRENCY)
            val succeeded = coroutineScope {
                actionable.map { entry ->
                    val profile = entry.profileName.ifBlank { defaultProfile }
                    async {
                        val ok = semaphore.withPermit {
                            gatewaySessionEngine.mutateSessionArchiveWithRetry(
                                machineId = machine.machineId,
                                profileName = profile,
                                sessionId = entry.item.sessionId,
                                archived = archived,
                                maxRetries = 3,
                            )
                        }
                        if (ok) entry.copy(profileName = profile) else null
                    }
                }.awaitAll().filterNotNull()
            }
            if (succeeded.isEmpty()) {
                _state.update(epoch) {
                    it.copy(
                        gatewayInboxStatusMessage = "Could not ${if (archived) "archive" else "restore"} routine session.",
                        canUndoGatewayInboxAction = false,
                    )
                }
                return@launch
            }
            val prevUnread = LinkedHashMap<Pair<String, String>, Boolean>(succeeded.size)
            for (entry in succeeded) {
                prevUnread[entry.profileName.lowercase() to entry.item.sessionId] = entry.item.unread
            }

            coroutineScope {
                val dao = sessionSummaryDao
                if (dao != null) {
                    val nowMs = System.currentTimeMillis()
                    succeeded.groupBy { it.profileName }.forEach { (profile, rows) ->
                        launch {
                            try {
                                dao.setArchivedForSessions(
                                    machineId = machine.machineId,
                                    profileName = profile,
                                    sessionIds = rows.map { it.item.sessionId },
                                    isArchived = archived,
                                    updatedAtEpochMs = nowMs,
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                Unit
                            }
                        }
                    }
                }
                if (archived) {
                    succeeded.filter { it.item.unread }.forEach { entry ->
                        launch {
                            semaphore.withPermit {
                                try {
                                    gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                                        machineId = machine.machineId,
                                        method = GatewayMethods.INBOX_READ,
                                        params = InboxReadParams(
                                            profile = entry.profileName,
                                            sessionId = entry.item.sessionId,
                                            read = true,
                                        ),
                                    )
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Throwable) {
                                    Unit
                                }
                            }
                        }
                    }
                }
            }

            val succeededKeys = succeeded.map { it.profileName.lowercase() to it.item.sessionId }.toHashSet()
            val batch = GatewayInboxUndoBatch.Archived(
                machineId = machine.machineId,
                entries = succeeded.map { it.profileName to it.item.sessionId },
                previousArchived = !archived,
                previousUnreadByKey = prevUnread,
            )
            lastGatewayInboxUndo = batch
            val verb = if (archived) "Archived" else "Restored"
            _state.update(epoch) { current ->
                val nextEntries = current.gatewayInboxEntries.map { existing ->
                    if ((existing.profileName.lowercase() to existing.item.sessionId) in succeededKeys) {
                        existing.copy(
                            isArchived = archived,
                            item = if (archived) existing.item.copy(unread = false) else existing.item,
                        )
                    } else {
                        existing
                    }
                }
                current.copy(
                    gatewayInboxEntries = nextEntries,
                    inboxItems = nextEntries.filter { it.isArchived != true }.map { it.item },
                    unreadInboxCount = nextEntries.count { it.isArchived != true && it.item.unread },
                    gatewayInboxStatusMessage = "$verb ${succeeded.size} ${if (succeeded.size == 1) "session" else "sessions"}",
                    canUndoGatewayInboxAction = true,
                )
            }
        }
    }

    fun undoLastGatewayInboxAction() {
        val batch = lastGatewayInboxUndo ?: return
        lastGatewayInboxUndo = null
        val epoch = coordinateEpoch.get()
        _state.update(epoch) { it.copy(gatewayInboxStatusMessage = null, canUndoGatewayInboxAction = false) }
        viewModelScope.launch {
            val semaphore = Semaphore(BULK_RPC_CONCURRENCY)
            when (batch) {
                is GatewayInboxUndoBatch.Read -> {
                    val restoredPairs = coroutineScope {
                        batch.entries.map { (profile, sid) ->
                            val key = profile.lowercase() to sid
                            val prevUnread = batch.previousUnreadByKey[key] ?: true
                            async {
                                semaphore.withPermit {
                                    try {
                                        gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                                            machineId = batch.machineId,
                                            method = GatewayMethods.INBOX_READ,
                                            params = InboxReadParams(profile = profile, sessionId = sid, read = !prevUnread),
                                        )
                                        key to prevUnread
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                    val restoredUnread = HashMap<Pair<String, String>, Boolean>(restoredPairs.size)
                    for ((key, prevUnread) in restoredPairs) {
                        restoredUnread[key] = prevUnread
                    }
                    _state.update(epoch) { current ->
                        val nextEntries = current.gatewayInboxEntries.map { existing ->
                            val key = existing.profileName.lowercase() to existing.item.sessionId
                            val targetUnread = restoredUnread[key]
                            if (targetUnread != null) existing.copy(item = existing.item.copy(unread = targetUnread)) else existing
                        }
                        current.copy(
                            gatewayInboxEntries = nextEntries,
                            inboxItems = nextEntries.filter { it.isArchived != true }.map { it.item },
                            unreadInboxCount = nextEntries.count { it.isArchived != true && it.item.unread },
                            gatewayInboxStatusMessage = "Undone",
                            canUndoGatewayInboxAction = false,
                        )
                    }
                }
                is GatewayInboxUndoBatch.Archived -> {
                    val restoredEntries = coroutineScope {
                        batch.entries.map { (profile, sid) ->
                            async {
                                val ok = semaphore.withPermit {
                                    gatewaySessionEngine.mutateSessionArchiveWithRetry(
                                        machineId = batch.machineId,
                                        profileName = profile,
                                        sessionId = sid,
                                        archived = batch.previousArchived,
                                        maxRetries = 3,
                                    )
                                }
                                if (ok) profile to sid else null
                            }
                        }.awaitAll().filterNotNull()
                    }
                    val restoredKeys = restoredEntries.map { (profile, sid) -> profile.lowercase() to sid }.toHashSet()
                    if (restoredEntries.isNotEmpty()) {
                        coroutineScope {
                            val dao = sessionSummaryDao
                            if (dao != null) {
                                val nowMs = System.currentTimeMillis()
                                restoredEntries.groupBy { it.first }.forEach { (profile, rows) ->
                                    launch {
                                        try {
                                            dao.setArchivedForSessions(
                                                machineId = batch.machineId,
                                                profileName = profile,
                                                sessionIds = rows.map { it.second },
                                                isArchived = batch.previousArchived,
                                                updatedAtEpochMs = nowMs,
                                            )
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Throwable) {
                                            Unit
                                        }
                                    }
                                }
                            }
                            restoredEntries.forEach { (profile, sid) ->
                                val key = profile.lowercase() to sid
                                val prevUnread = batch.previousUnreadByKey[key]
                                if (prevUnread != null) {
                                    launch {
                                        semaphore.withPermit {
                                            try {
                                                gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                                                    machineId = batch.machineId,
                                                    method = GatewayMethods.INBOX_READ,
                                                    params = InboxReadParams(profile = profile, sessionId = sid, read = !prevUnread),
                                                )
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Throwable) {
                                                Unit
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    _state.update(epoch) { current ->
                        val nextEntries = current.gatewayInboxEntries.map { existing ->
                            val key = existing.profileName.lowercase() to existing.item.sessionId
                            if (key in restoredKeys) {
                                existing.copy(
                                    isArchived = batch.previousArchived,
                                    item = existing.item.copy(
                                        unread = batch.previousUnreadByKey[key] ?: existing.item.unread,
                                    ),
                                )
                            } else {
                                existing
                            }
                        }
                        current.copy(
                            gatewayInboxEntries = nextEntries,
                            inboxItems = nextEntries.filter { it.isArchived != true }.map { it.item },
                            unreadInboxCount = nextEntries.count { it.isArchived != true && it.item.unread },
                            gatewayInboxStatusMessage = "Undone",
                            canUndoGatewayInboxAction = false,
                        )
                    }
                }
            }
        }
    }

    fun markInboxItemRead(
        sessionId: String,
        read: Boolean = true,
        profileOverride: String? = null,
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            try {
                val profile = profileOverride?.takeIf { it.isNotBlank() }
                    ?: machine.activeProfileName.takeIf { it.isNotBlank() }
                    ?: "default"
                val result = gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.INBOX_READ,
                    params = InboxReadParams(profile = profile, sessionId = sessionId, read = read),
                )
                _state.update(epoch) { current ->
                    val updatedEntries = current.gatewayInboxEntries.map { entry ->
                        if (entry.item.sessionId == result.sessionId &&
                            entry.profileName.equals(profile, ignoreCase = true)
                        ) {
                            entry.copy(item = entry.item.copy(unread = result.unread))
                        } else {
                            entry
                        }
                    }
                    current.copy(
                        gatewayInboxEntries = updatedEntries,
                        inboxItems = updatedEntries.filter { it.isArchived != true }.map { it.item },
                        unreadInboxCount = updatedEntries.count { it.isArchived != true && it.item.unread },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not update inbox state.",
                            retryAction = { markInboxItemRead(sessionId, read, profileOverride) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 2: Native Kanban Board (`/api/plugins/kanban/*`) ──────────────────────────────────

    private suspend fun refreshKanban(
        machine: MachineEntity,
        boardOverride: String? = null,
        silent: Boolean = false,
    ) {
        val epoch = coordinateEpoch.get()
        if (!silent) {
            _state.update(epoch) {
                it.copy(
                    isLoading = true,
                    notice = it.notice?.takeUnless { n -> n.isError },
                    kanbanUnavailableReason = null,
                )
            }
        }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val boardsResp = restClient.listKanbanBoards(machine, profile = profile)
            val resolvedBoard = boardOverride
                ?: _state.value.activeBoardSlug.takeIf { slug ->
                    boardsResp.boards.any { it.slug == slug }
                }
                ?: boardsResp.current.ifBlank { "default" }

            coroutineScope {
                val workflowDeferred = async {
                    runCatching { restClient.getKanbanWorkflow(machine, profile = profile) }.getOrNull()
                }
                val snapshotDeferred = async {
                    restClient.getKanbanBoard(machine, board = resolvedBoard, profile = profile)
                }
                val workflow = workflowDeferred.await()
                val snapshot = snapshotDeferred.await()
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        kanbanBoards = boardsResp.boards,
                        activeBoardSlug = resolvedBoard,
                        kanbanWorkflow = workflow ?: it.kanbanWorkflow,
                        kanbanColumns = snapshot.columns,
                        kanbanAssignees = snapshot.assignees,
                        kanbanUnavailableReason = null,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (netEx: GatewayNetworkException) {
            val http = netEx.error as? GatewayNetworkError.HttpStatus
            if (http != null && (http.statusCode == 404 || http.statusCode == 503)) {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        kanbanUnavailableReason = "Kanban plugin is not enabled on this Hermes host.",
                    )
                }
            } else {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        notice = GatewayErrorMapper.map(
                            throwable = netEx,
                            fallbackMessage = "Failed to load Kanban board.",
                            retryAction = ::refreshCurrentTab,
                        ),
                    )
                }
            }
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Failed to load Kanban board.",
                        retryAction = ::refreshCurrentTab,
                    ),
                )
            }
        }
    }

    fun selectKanbanBoard(slug: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { current ->
                val boardChanged = current.activeBoardSlug != slug
                current.copy(
                    isBusy = true,
                    isLoading = if (boardChanged) true else current.isLoading,
                    notice = null,
                    activeBoardSlug = slug,
                    kanbanColumns = if (boardChanged) emptyList() else current.kanbanColumns,
                    kanbanAssignees = if (boardChanged) emptyList() else current.kanbanAssignees,
                    selectedTaskDetail = if (boardChanged) null else current.selectedTaskDetail,
                    selectedTaskLog = if (boardChanged) null else current.selectedTaskLog,
                )
            }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.switchKanbanBoard(machine, slug = slug, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, activeBoardSlug = slug) }
                if (isEpochCurrent(epoch)) refreshKanban(machine, boardOverride = slug)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        isLoading = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not switch board.",
                            retryAction = { selectKanbanBoard(slug) },
                        ),
                    )
                }
            }
        }
    }

    fun createKanbanBoard(
        slug: String,
        name: String,
        description: String,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val normalizedSlug = slug.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-")
        if (normalizedSlug.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Board slug is required.")) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val created = restClient.createKanbanBoard(
                    machine = machine,
                    profile = profile,
                    request = KanbanCreateBoardRequest(
                        slug = normalizedSlug,
                        name = name.trim().takeIf { it.isNotBlank() },
                        description = description.trim().takeIf { it.isNotBlank() },
                        switch = true,
                    ),
                )
                val nextBoard = created.current.ifBlank { normalizedSlug }
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        activeBoardSlug = nextBoard,
                        notice = HubNotice.info("Created board '$nextBoard'."),
                    )
                }
                if (isEpochCurrent(epoch)) {
                    refreshKanban(machine, boardOverride = nextBoard, silent = true)
                    onComplete()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not create board.",
                            retryAction = { createKanbanBoard(slug, name, description, onComplete) },
                        ),
                    )
                }
            }
        }
    }

    fun ensureKanbanBoardsLoaded() {
        val machine = currentMachine ?: return
        if (_state.value.kanbanBoards.isNotEmpty()) return
        viewModelScope.launch {
            refreshKanban(machine, silent = true)
        }
    }

    fun openKanbanCardFromInbox(
        boardSlug: String?,
        taskId: String,
    ) {
        val machine = currentMachine ?: return
        val cleanTaskId = taskId.trim()
        if (cleanTaskId.isEmpty()) return
        val targetBoard = boardSlug?.trim()?.takeIf { it.isNotEmpty() }
            ?: _state.value.activeBoardSlug
        _state.update {
            it.copy(
                selectedTab = RoutinesHubTab.KANBAN,
                activeBoardSlug = targetBoard,
                notice = null,
            )
        }
        nextCoordinateEpoch()
        tabRefreshJob?.cancel()
        tabRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            refreshKanban(machine, boardOverride = targetBoard, silent = false)
            if (isEpochCurrent(epoch)) {
                openKanbanTaskDetail(cleanTaskId, boardOverride = targetBoard)
            }
        }
    }

    fun createKanbanTask(
        title: String,
        body: String,
        assignee: String?,
        priority: Int,
        boardOverride: String? = null,
        openAfterCreate: Boolean = false,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Task title is required.")) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = boardOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: _state.value.activeBoardSlug
                val created = restClient.createKanbanTask(
                    machine = machine,
                    board = board,
                    profile = profile,
                    request = KanbanCreateTaskRequest(
                        title = trimmedTitle,
                        body = body.trim().takeIf { it.isNotBlank() },
                        assignee = assignee?.trim()?.takeIf { it.isNotBlank() },
                        priority = priority,
                    ),
                )
                val createdId = created.task?.id?.trim()?.takeIf { it.isNotEmpty() }
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        activeBoardSlug = board,
                        selectedTab = if (openAfterCreate) RoutinesHubTab.KANBAN else it.selectedTab,
                        notice = HubNotice.info(
                            created.warning?.takeIf { w -> w.isNotBlank() }
                                ?: "Added task '${created.task?.title ?: trimmedTitle}'.",
                        ),
                    )
                }
                if (isEpochCurrent(epoch)) {
                    onComplete()
                    refreshKanban(machine, boardOverride = board, silent = !openAfterCreate)
                    if (openAfterCreate && createdId != null && isEpochCurrent(epoch)) {
                        openKanbanTaskDetail(createdId, boardOverride = board)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not create task.",
                            retryAction = {
                                createKanbanTask(
                                    title = title,
                                    body = body,
                                    assignee = assignee,
                                    priority = priority,
                                    boardOverride = boardOverride,
                                    openAfterCreate = openAfterCreate,
                                    onComplete = onComplete,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun moveKanbanTask(taskId: String, targetStatus: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val updated = restClient.updateKanbanTask(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                    request = KanbanUpdateTaskRequest(status = targetStatus),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Moved task to '$targetStatus'."),
                        selectedTaskDetail = it.selectedTaskDetail?.let { detail ->
                            if (detail.task?.id == taskId && updated.task != null) {
                                detail.copy(task = updated.task)
                            } else {
                                detail
                            }
                        },
                    )
                }
                if (isEpochCurrent(epoch)) refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not move task.",
                            retryAction = { moveKanbanTask(taskId, targetStatus) },
                        ),
                    )
                }
            }
        }
    }

    fun updateKanbanTaskDetails(
        taskId: String,
        title: String,
        body: String,
        assignee: String?,
        priority: Int,
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                restClient.updateKanbanTask(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                    request = KanbanUpdateTaskRequest(
                        title = title.trim(),
                        body = body.trim(),
                        assignee = assignee?.trim().orEmpty(),
                        priority = priority,
                    ),
                )
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Saved task changes.")) }
                if (isEpochCurrent(epoch)) {
                    openKanbanTaskDetail(taskId)
                    refreshKanban(machine, boardOverride = board, silent = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not update task.",
                            retryAction = { updateKanbanTaskDetails(taskId, title, body, assignee, priority) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteKanbanTask(taskId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                restClient.deleteKanbanTask(machine, taskId = taskId, board = board, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        selectedTaskDetail = null,
                        selectedTaskLog = null,
                        notice = HubNotice.info("Deleted task."),
                    )
                }
                if (isEpochCurrent(epoch)) refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not delete task.",
                            retryAction = { deleteKanbanTask(taskId) },
                        ),
                    )
                }
            }
        }
    }

    fun openKanbanTaskDetail(
        taskId: String,
        boardOverride: String? = null,
    ) {
        val machine = currentMachine ?: return
        _state.update { it.copy(isLoadingTaskDetail = true, selectedTaskLog = null, notice = null) }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = boardOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: _state.value.activeBoardSlug
                val detail = restClient.getKanbanTaskDetail(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                )
                _state.update(epoch) {
                    if (!it.isLoadingTaskDetail) return@update it
                    it.copy(
                        selectedTaskDetail = detail,
                        isLoadingTaskDetail = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    if (!it.isLoadingTaskDetail) return@update it
                    it.copy(
                        isLoadingTaskDetail = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load task details.",
                            retryAction = { openKanbanTaskDetail(taskId, boardOverride) },
                        ),
                    )
                }
            }
        }
    }

    fun closeKanbanTaskDetail() {
        _state.update {
            it.copy(
                selectedTaskDetail = null,
                selectedTaskLog = null,
                isLoadingTaskDetail = false,
                isLoadingTaskLog = false,
            )
        }
    }

    fun addKanbanComment(taskId: String, commentBody: String, onSuccess: () -> Unit = {}) {
        val machine = currentMachine ?: return
        val trimmed = commentBody.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                restClient.addKanbanTaskComment(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                    body = trimmed,
                )
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Comment added.")) }
                if (isEpochCurrent(epoch)) {
                    onSuccess()
                    openKanbanTaskDetail(taskId)
                    refreshKanban(machine, boardOverride = board, silent = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to post comment.",
                            retryAction = { addKanbanComment(taskId, commentBody, onSuccess) },
                        ),
                    )
                }
            }
        }
    }

    fun loadKanbanTaskLog(taskId: String) {
        val machine = currentMachine ?: return
        _state.update { it.copy(isLoadingTaskLog = true, notice = null) }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val log = restClient.getKanbanTaskLog(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                )
                _state.update(epoch) { it.copy(selectedTaskLog = log, isLoadingTaskLog = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isLoadingTaskLog = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load task worker log.",
                            retryAction = { loadKanbanTaskLog(taskId) },
                        ),
                    )
                }
            }
        }
    }

    fun dispatchKanbanBoard() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val result = restClient.dispatchKanbanBoard(machine, board = board, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(
                            if (result.spawnedCount > 0) {
                                "Dispatched ${result.spawnedCount} ready task(s)."
                            } else {
                                "Dispatch tick completed (no new tasks spawned)."
                            },
                        ),
                    )
                }
                if (isEpochCurrent(epoch)) refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Dispatch failed.",
                            retryAction = ::dispatchKanbanBoard,
                        ),
                    )
                }
            }
        }
    }

    // ── Phase 3B: Show-Once Browser Workflow Capture ("Teach Routine", browser_record_v1) ────────

    fun loadTeachBrowserSessions() {
        val machine = currentMachine ?: return
        _state.update {
            it.copy(
                isLoadingTeachSessions = true,
                teachRoutineUnavailableReason = null,
            )
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            try {
                val resp = restClient.listBrowserSessions(machine = machine, profile = "all")
                _state.update(epoch) {
                    it.copy(
                        isLoadingTeachSessions = false,
                        teachBrowserSessions = resp.sessions,
                        teachRoutineUnavailableReason = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                val httpErr = netEx.error as? GatewayNetworkError.HttpStatus
                if (httpErr != null && httpErr.statusCode in setOf(404, 405, 501)) {
                    _state.update(epoch) {
                        it.copy(
                            isLoadingTeachSessions = false,
                            teachBrowserSessions = emptyList(),
                            teachRoutineUnavailableReason = "Live browser capture requires a Hermes Gateway host with browser_stream_v1 or the hylo-browser plugin enabled.",
                        )
                    }
                } else {
                    _state.update(epoch) {
                        it.copy(
                            isLoadingTeachSessions = false,
                            teachRoutineUnavailableReason = netEx.message ?: "Unable to inspect remote browser sessions.",
                        )
                    }
                }
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isLoadingTeachSessions = false,
                        teachRoutineUnavailableReason = err.message ?: "Unable to inspect remote browser sessions.",
                    )
                }
            }
        }
    }

    fun startTeachBrowserSession(
        profileName: String,
        startUrl: String,
        goalHint: String,
        onLaunched: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val cleanProfile = profileName.trim().ifBlank {
            machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        }
        val cleanUrl = startUrl.trim()
        val cleanGoal = goalHint.trim()
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) {
                it.copy(
                    isBusy = true,
                    notice = null,
                    teachRoutineUnavailableReason = null,
                )
            }
            try {
                val created = restClient.createBrowserSession(
                    machine = machine,
                    profile = cleanProfile,
                    url = cleanUrl.takeIf { it.isNotEmpty() },
                    goal = cleanGoal.takeIf { it.isNotEmpty() },
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        activeTeachBrowserSession = created,
                        teachGoalHint = cleanGoal,
                        teachTargetProfile = cleanProfile,
                        teachBrowserSessions = (listOf(created) + it.teachBrowserSessions)
                            .distinctBy { s -> s.sessionId },
                    )
                }
                if (isEpochCurrent(epoch)) onLaunched()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                val httpErr = netEx.error as? GatewayNetworkError.HttpStatus
                val reason = if (httpErr != null && httpErr.statusCode in setOf(404, 405, 501)) {
                    "This host does not expose browser session creation (POST /api/browser/sessions or hylo-browser plugin); attach to an existing browser session below or start one from a chat turn."
                } else {
                    netEx.message ?: "Unable to start remote browser session."
                }
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        teachRoutineUnavailableReason = reason,
                    )
                }
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        teachRoutineUnavailableReason = err.message ?: "Unable to start remote browser session.",
                    )
                }
            }
        }
    }

    fun attachTeachBrowserSession(
        session: BrowserSessionDescriptor,
        goalHint: String = "",
        onAttached: () -> Unit = {},
    ) {
        val cleanProfile = session.profile.trim().ifBlank {
            currentMachine?.activeProfileName?.takeIf { it.isNotBlank() } ?: "default"
        }
        _state.update {
            it.copy(
                activeTeachBrowserSession = session,
                teachGoalHint = goalHint.trim(),
                teachTargetProfile = cleanProfile,
                notice = null,
            )
        }
        onAttached()
    }

    fun dismissTeachBrowserSession() {
        _state.update { it.copy(activeTeachBrowserSession = null) }
    }

    fun synthesizeRecordedWorkflow(
        recordingId: String,
        origin: String,
        steps: List<BrowserRecordedStep>,
        profileName: String,
        goalHint: String,
    ) {
        val machine = currentMachine ?: return
        val cleanProfile = profileName.trim().ifBlank {
            machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        }
        val cleanGoal = goalHint.trim()
        val scrubbedSteps = steps.map { BrowserRecordRedactor.scrubStep(it, fallbackOrigin = origin) }
        val safeRecordingId = recordingId.trim().ifBlank { "rec_local" }

        _state.update {
            it.copy(
                activeTeachBrowserSession = null,
                isSynthesizingDraftSkill = true,
                notice = null,
            )
        }

        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val resolved = try {
                val remote = restClient.synthesizeBrowserRecording(
                    machine = machine,
                    recordingId = safeRecordingId,
                    request = BrowserRecordingSynthesizeRequest(
                        profile = cleanProfile,
                        titleHint = cleanGoal.takeIf { it.isNotEmpty() },
                        goalHint = cleanGoal.takeIf { it.isNotEmpty() },
                        steps = scrubbedSteps,
                    ),
                    profile = cleanProfile,
                )
                val sanitized = BrowserRecordRedactor.sanitizeDraftMarkdown(
                    markdown = remote.skillMarkdown,
                    fallbackOrigin = origin,
                )
                val sanitizedSteps = (remote.steps.ifEmpty { scrubbedSteps })
                    .map { BrowserRecordRedactor.scrubStep(it, fallbackOrigin = origin) }
                val allPlaceholders = (remote.placeholders + sanitized.placeholders +
                    sanitizedSteps.mapNotNull { it.redactedPlaceholder }).distinct()
                val extraWarnings = if (sanitized.redactedRawSecretCount > 0) {
                    listOf(
                        "Hylo scrubbed ${sanitized.redactedRawSecretCount} credential token(s) from the synthesized draft.",
                    )
                } else {
                    emptyList()
                }
                remote.copy(
                    skillMarkdown = sanitized.sanitizedMarkdown,
                    steps = sanitizedSteps,
                    placeholders = allPlaceholders,
                    warnings = (remote.warnings + extraWarnings).distinct(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                val httpErr = netEx.error as? GatewayNetworkError.HttpStatus
                if (httpErr != null && httpErr.statusCode in setOf(400, 404, 405, 501)) {
                    BrowserRecordRedactor.synthesizeLocalFallbackDraft(
                        recordingId = safeRecordingId,
                        origin = origin,
                        steps = scrubbedSteps,
                        goalHint = cleanGoal.takeIf { it.isNotEmpty() },
                    )
                } else {
                    _state.update(epoch) {
                        it.copy(
                            isSynthesizingDraftSkill = false,
                            notice = GatewayErrorMapper.map(
                                throwable = netEx,
                                fallbackMessage = "Could not synthesize workflow draft.",
                                retryAction = {
                                    synthesizeRecordedWorkflow(recordingId, origin, steps, profileName, goalHint)
                                },
                            ),
                        )
                    }
                    return@launch
                }
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isSynthesizingDraftSkill = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not synthesize workflow draft.",
                            retryAction = {
                                synthesizeRecordedWorkflow(recordingId, origin, steps, profileName, goalHint)
                            },
                        ),
                    )
                }
                return@launch
            }

            _state.update(epoch) {
                it.copy(
                    isSynthesizingDraftSkill = false,
                    activeDraftSkill = DraftSkillReviewState(
                        recordingId = resolved.recordingId.ifBlank { safeRecordingId },
                        origin = origin,
                        profileName = cleanProfile,
                        skillName = resolved.skillName.ifBlank { "browser-workflow" },
                        skillCategory = resolved.skillCategory.ifBlank { "browser" },
                        skillMarkdown = resolved.skillMarkdown,
                        suggestedRoutineName = resolved.suggestedRoutineName.ifBlank { "Browser Routine" },
                        suggestedSchedule = resolved.suggestedSchedule.ifBlank { "every 1 day" },
                        suggestedPrompt = resolved.suggestedPrompt.ifBlank {
                            "Run the `${resolved.skillName}` skill and report results."
                        },
                        steps = resolved.steps,
                        placeholders = resolved.placeholders,
                        warnings = resolved.warnings,
                    ),
                )
            }
        }
    }

    fun dismissDraftSkillReview() {
        _state.update { it.copy(activeDraftSkill = null, isSynthesizingDraftSkill = false) }
    }

    fun saveDraftSkill(
        skillName: String,
        skillCategory: String,
        skillMarkdown: String,
        alsoCreateRoutine: Boolean,
        routineName: String,
        routineSchedule: String,
        routinePrompt: String,
        routineDeliver: String,
    ) {
        val machine = currentMachine ?: return
        val draft = _state.value.activeDraftSkill ?: return
        val cleanSkillName = skillName.trim()
        if (cleanSkillName.isEmpty()) {
            _state.update { it.copy(notice = HubNotice.error("Skill name cannot be blank.")) }
            return
        }
        val cleanSchedule = routineSchedule.trim()
        if (alsoCreateRoutine && cleanSchedule.isEmpty()) {
            _state.update { it.copy(notice = HubNotice.error("Schedule expression is required when creating a routine.")) }
            return
        }
        val sanitized = BrowserRecordRedactor.sanitizeDraftMarkdown(
            markdown = skillMarkdown,
            fallbackOrigin = draft.origin,
        )
        if (sanitized.sanitizedMarkdown.trim().isEmpty()) {
            _state.update { it.copy(notice = HubNotice.error("SKILL.md content cannot be blank.")) }
            return
        }

        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.createSkill(
                    machine = machine,
                    profile = draft.profileName,
                    name = cleanSkillName,
                    content = sanitized.sanitizedMarkdown,
                    category = skillCategory.trim().ifBlank { "browser" },
                )
                if (alsoCreateRoutine) {
                    val cleanPrompt = routinePrompt.trim().ifBlank {
                        "Run the `$cleanSkillName` skill and summarize the outcome."
                    }
                    val createdJob = restClient.createCronJob(
                        machine = machine,
                        profile = draft.profileName,
                        request = CronJobCreateRequest(
                            schedule = cleanSchedule,
                            prompt = cleanPrompt,
                            name = routineName.trim().ifBlank { cleanSkillName },
                            deliver = routineDeliver.trim().ifBlank { "local" },
                            skills = listOf(cleanSkillName),
                        ),
                    )
                    _state.update(epoch) {
                        it.copy(
                            isBusy = false,
                            activeDraftSkill = null,
                            notice = HubNotice.info("Saved skill '$cleanSkillName' and scheduled '${createdJob.displayTitle}'."),
                        )
                    }
                    if (isEpochCurrent(epoch)) refreshCronJobs(machine, silent = true)
                } else {
                    _state.update(epoch) {
                        it.copy(
                            isBusy = false,
                            activeDraftSkill = null,
                            notice = HubNotice.info("Saved skill '$cleanSkillName' to @${draft.profileName}."),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to save drafted skill.",
                            retryAction = {
                                saveDraftSkill(
                                    skillName = skillName,
                                    skillCategory = skillCategory,
                                    skillMarkdown = skillMarkdown,
                                    alsoCreateRoutine = alsoCreateRoutine,
                                    routineName = routineName,
                                    routineSchedule = routineSchedule,
                                    routinePrompt = routinePrompt,
                                    routineDeliver = routineDeliver,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun saveManualTemplate(template: SavedRoutineTemplate) {
        val repo = routineTemplatesRepository ?: return
        viewModelScope.launch {
            repo.saveTemplate(template)
            _state.update {
                it.copy(notice = HubNotice.info("Saved template '${template.name.trim()}'."))
            }
        }
    }

    fun deleteManualTemplate(templateId: String) {
        val repo = routineTemplatesRepository ?: return
        viewModelScope.launch {
            repo.deleteTemplate(templateId)
        }
    }

    fun stageCronDraft(
        name: String,
        prompt: String,
        profileName: String = "default",
        schedule: String = "every 1h",
    ) {
        val scrubbed = RoutineTemplateEngine.scrubPromptForRoutine(prompt)
        _state.update {
            it.copy(
                selectedTab = RoutinesHubTab.CRON,
                pendingCronDraft = PendingCronDraft(
                    name = name.trim(),
                    prompt = scrubbed.scrubbedText,
                    profileName = profileName.trim().ifBlank { "default" },
                    schedule = schedule.trim().ifBlank { "every 1h" },
                ),
            )
        }
    }

    fun consumePendingCronDraft() {
        _state.update { it.copy(pendingCronDraft = null) }
    }

    companion object {
        const val GATEWAY_INBOX_LIMIT: Int = 200
        const val ARCHIVED_SYNC_TTL_MS: Long = 15_000L
        const val MAX_SESSION_INFO_PROBES_PER_REFRESH: Int = 6
        const val BULK_RPC_CONCURRENCY: Int = 6
    }
}
