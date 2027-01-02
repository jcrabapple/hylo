package app.pixelmark.hylo.ui.host

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.jvm.Volatile
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.addGitWorktree
import app.pixelmark.hylo.core.network.cancelHermesUpdate
import app.pixelmark.hylo.core.network.checkHermesUpdate
import app.pixelmark.hylo.core.network.closeBrowserSession
import app.pixelmark.hylo.core.network.commitGitChanges
import app.pixelmark.hylo.core.network.createGitPr
import app.pixelmark.hylo.core.network.createManagedDirectory
import app.pixelmark.hylo.core.network.deleteEnvVar
import app.pixelmark.hylo.core.network.deleteLearningNode
import app.pixelmark.hylo.core.network.deleteManagedPath
import app.pixelmark.hylo.core.network.getBackgroundActionStatus
import app.pixelmark.hylo.core.network.getConfigIssues
import app.pixelmark.hylo.core.network.getConfigSchema
import app.pixelmark.hylo.core.network.getCuratorStatus
import app.pixelmark.hylo.core.network.getFsDefaultCwd
import app.pixelmark.hylo.core.network.getGatewayConfig
import app.pixelmark.hylo.core.network.getGitBranches
import app.pixelmark.hylo.core.network.getGitReviewDiff
import app.pixelmark.hylo.core.network.getGitReviewList
import app.pixelmark.hylo.core.network.getGitShipInfo
import app.pixelmark.hylo.core.network.getGitStatus
import app.pixelmark.hylo.core.network.getGitWorktrees
import app.pixelmark.hylo.core.network.getHostLogs
import app.pixelmark.hylo.core.network.getLearningGraph
import app.pixelmark.hylo.core.network.getMemoryStatus
import app.pixelmark.hylo.core.network.getRawConfigYaml
import app.pixelmark.hylo.core.network.getUsageAnalytics
import app.pixelmark.hylo.core.network.listBrowserSessions
import app.pixelmark.hylo.core.network.listCronJobs
import app.pixelmark.hylo.core.network.listEnvVars
import app.pixelmark.hylo.core.network.listEventTriggers
import app.pixelmark.hylo.core.network.listFsDirectory
import app.pixelmark.hylo.core.network.listGitPrs
import app.pixelmark.hylo.core.network.pushGitBranch
import app.pixelmark.hylo.core.network.readFsTextFile
import app.pixelmark.hylo.core.network.readLearningNode
import app.pixelmark.hylo.core.network.removeGitWorktree
import app.pixelmark.hylo.core.network.resetMemoryStore
import app.pixelmark.hylo.core.network.revealEnvVar
import app.pixelmark.hylo.core.network.revertGitFile
import app.pixelmark.hylo.core.network.runCuratorNow
import app.pixelmark.hylo.core.network.runHostDoctor
import app.pixelmark.hylo.core.network.runHostSecurityAudit
import app.pixelmark.hylo.core.network.selectHermesUpdateChannel
import app.pixelmark.hylo.core.network.selectMemoryProvider
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.network.setCuratorPaused
import app.pixelmark.hylo.core.network.setEnvVar
import app.pixelmark.hylo.core.network.stageGitFile
import app.pixelmark.hylo.core.network.startHermesUpdate
import app.pixelmark.hylo.core.network.switchGitBranch
import app.pixelmark.hylo.core.network.unstageGitFile
import app.pixelmark.hylo.core.network.updateGatewayConfig
import app.pixelmark.hylo.core.network.updateLearningNode
import app.pixelmark.hylo.core.network.updateRawConfigYaml
import app.pixelmark.hylo.core.network.uploadManagedFileStream
import app.pixelmark.hylo.core.network.writeFsTextFile
import app.pixelmark.hylo.core.protocol.DelegationPauseParams
import app.pixelmark.hylo.core.protocol.DelegationPauseResult
import app.pixelmark.hylo.core.protocol.DelegationStatusResult
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GitWorktreeAddBody
import app.pixelmark.hylo.core.protocol.ProcessKillParams
import app.pixelmark.hylo.core.protocol.ProcessKillResult
import app.pixelmark.hylo.core.protocol.ProcessListResult
import app.pixelmark.hylo.core.protocol.ProfileRpcParams
import app.pixelmark.hylo.core.protocol.SessionScopedRpcParams
import app.pixelmark.hylo.core.protocol.SubagentIdParams
import app.pixelmark.hylo.core.protocol.SubagentInterruptResult
import app.pixelmark.hylo.core.protocol.SubagentListResult
import app.pixelmark.hylo.core.protocol.SubagentRosterResult
import app.pixelmark.hylo.core.protocol.SubagentSteerParams
import app.pixelmark.hylo.core.protocol.SubagentSteerResult
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import app.pixelmark.hylo.ui.common.HubNotice
import app.pixelmark.hylo.ui.common.HubRecoveryAction
import app.pixelmark.hylo.ui.common.ProxyAuthFormReducer
import app.pixelmark.hylo.ui.common.ProxyAuthFormState
import app.pixelmark.hylo.ui.common.ProxyAuthPreset
import app.pixelmark.hylo.ui.common.ProxyAuthValidationResult
import app.pixelmark.hylo.ui.common.ProxyAuthValidator
import javax.inject.Inject

private class LocalUploadValidationException(message: String) : IOException(message)

@HiltViewModel
class HostControlViewModel private constructor(
    private val machineDao: MachineDao,
    private val restClient: HermesGatewayRestClient,
    private val gatewaySessionEngine: GatewaySessionEngine,
    val browserStreamClientFactory: BrowserStreamClientFactory?,
    private val appContext: Context?,
    private val preferencesRepository: HyloPreferencesRepository?,
    private val credentialVault: CredentialVault?,
    @Suppress("UNUSED_PARAMETER") unusedConstructorTag: Boolean,
) : ViewModel() {

    @Inject
    constructor(
        machineDao: MachineDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        browserStreamClientFactory: BrowserStreamClientFactory,
        @ApplicationContext context: Context,
        preferencesRepository: HyloPreferencesRepository,
        credentialVault: CredentialVault,
    ) : this(
        machineDao = machineDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        browserStreamClientFactory = browserStreamClientFactory,
        appContext = context,
        preferencesRepository = preferencesRepository,
        credentialVault = credentialVault,
        unusedConstructorTag = false,
    )

    internal constructor(
        machineDao: MachineDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        appContext: Context? = null,
        preferencesRepository: HyloPreferencesRepository? = null,
        credentialVault: CredentialVault? = null,
    ) : this(
        machineDao = machineDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        browserStreamClientFactory = null,
        appContext = appContext,
        preferencesRepository = preferencesRepository,
        credentialVault = credentialVault,
        unusedConstructorTag = true,
    )

    private val primaryMachineFlow = machineDao.observePrimaryMachine()
    private val _state = MutableStateFlow(HostControlUiState())

    val uiState: StateFlow<HostControlUiState> = combine(
        primaryMachineFlow,
        _state,
    ) { machine, local ->
        val activeProfile = machine?.activeProfileName?.takeIf { it.isNotBlank() } ?: "default"
        local.copy(
            machine = machine,
            activeProfileName = activeProfile,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HostControlUiState(),
    )

    @Volatile
    private var currentMachine: MachineEntity? = null
    private var actionPollJob: Job? = null
    private var subagentRefreshJob: Job? = null
    private var processRefreshJob: Job? = null
    private var logRefreshJob: Job? = null
    private var sectionRefreshJob: Job? = null
    private var proxyAuthJob: Job? = null
    private val coordinateEpoch = AtomicLong(0L)

    private fun nextCoordinateEpoch(): Long = coordinateEpoch.incrementAndGet()

    private fun isEpochCurrent(epoch: Long): Boolean = coordinateEpoch.get() == epoch

    /**
     * Epoch-gated state update (APP-02): drops writes from async host RPCs that started before a
     * machine/profile/tab/sub-mode change. Overloads the flow `update` name so existing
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
                    if (previousMachineId != null && previousMachineId != nextMachineId) {
                        nextCoordinateEpoch()
                        actionPollJob?.cancel()
                        subagentRefreshJob?.cancel()
                        processRefreshJob?.cancel()
                        logRefreshJob?.cancel()
                        sectionRefreshJob?.cancel()
                        proxyAuthJob?.cancel()
                        _state.update { current ->
                            HostControlUiState(
                                selectedTab = current.selectedTab,
                                workspaceSubMode = current.workspaceSubMode,
                                runtimeSubMode = current.runtimeSubMode,
                                configSubMode = current.configSubMode,
                                opsSubMode = current.opsSubMode,
                            )
                        }
                    } else if (previousProfile != null && previousProfile != nextProfile) {
                        nextCoordinateEpoch()
                        actionPollJob?.cancel()
                        subagentRefreshJob?.cancel()
                        processRefreshJob?.cancel()
                        logRefreshJob?.cancel()
                        sectionRefreshJob?.cancel()
                        _state.update {
                            it.copy(
                                currentPath = "",
                                defaultCwd = "",
                                directoryEntries = emptyList(),
                                directoryError = null,
                                openFile = null,
                                subagentRoster = emptyList(),
                                delegationStatus = null,
                                activeSubagentSnapshots = emptyList(),
                                selectedSubagentTail = null,
                                selectedSubagentSessionId = null,
                                backgroundProcesses = emptyList(),
                                processOwnerSessions = emptyMap(),
                                liveProcessOutputs = emptyMap(),
                                gitStatus = null,
                                gitReviewFiles = emptyList(),
                                gitBranches = emptyList(),
                                gitWorktrees = emptyList(),
                                gitShipInfo = null,
                                gitPrs = emptyList(),
                                activeDiffFile = null,
                                activeDiffText = null,
                                browserSessions = emptyList(),
                                browsersUnavailableReason = null,
                                notificationCronJobs = emptyList(),
                                notificationEventTriggers = emptyList(),
                                activeOpsAction = null,
                                usageAnalytics = null,
                                logLines = emptyList(),
                                updateCheck = null,
                                memoryStatus = null,
                                learningGraph = null,
                                curatorStatus = null,
                                openedLearningNode = null,
                                configValues = JsonObject(emptyMap()),
                                configIssues = emptyList(),
                                rawConfigYaml = "",
                                rawConfigPath = "",
                                envVars = emptyMap(),
                                revealedEnvValues = emptyMap(),
                                notice = null,
                                isBusy = false,
                                isLoading = false,
                            )
                        }
                    }
                    previousMachineId = nextMachineId
                    previousProfile = nextProfile
                    currentMachine = machine
                    if (machine != null) {
                        refreshActiveSection(machine)
                    }
                }
        }

        // Sync WS-backed Subagents & Processes when WebSocket connects.
        viewModelScope.launch {
            gatewaySessionEngine.connectionState
                .map { it is ConnectionStatus.Connected }
                .distinctUntilChanged()
                .collect { connected ->
                    val machine = currentMachine
                    if (connected && machine != null && _state.value.selectedTab == HostControlTab.RUNTIME) {
                        refreshRuntimeSubmode(machine, silent = true)
                    }
                }
        }

        // Live terminal output & subagent push events.
        viewModelScope.launch {
            gatewaySessionEngine.events.collect { envelope ->
                when (val ev = envelope.event) {
                    is GatewayEvent.AgentTerminalOutput -> {
                        val pid = ev.payload.processId
                        if (pid.isNotBlank()) {
                            _state.update { current ->
                                val prev = current.liveProcessOutputs[pid].orEmpty()
                                val combined = (prev + ev.payload.chunk).takeLast(12_000)
                                current.copy(liveProcessOutputs = current.liveProcessOutputs + (pid to combined))
                            }
                        }
                    }
                    is GatewayEvent.TerminalClose -> {
                        val pid = ev.payload.processId
                        if (pid.isNotBlank()) {
                            _state.update { current ->
                                current.copy(liveProcessOutputs = current.liveProcessOutputs - pid)
                            }
                        }
                        val machine = currentMachine ?: return@collect
                        if (_state.value.selectedTab == HostControlTab.RUNTIME) {
                            processRefreshJob?.cancel()
                            processRefreshJob = viewModelScope.launch {
                                delay(350L)
                                refreshProcesses(machine, silent = true)
                            }
                        }
                    }
                    is GatewayEvent.SubagentActivity -> {
                        val machine = currentMachine ?: return@collect
                        if (_state.value.selectedTab == HostControlTab.RUNTIME) {
                            subagentRefreshJob?.cancel()
                            subagentRefreshJob = viewModelScope.launch {
                                delay(350L)
                                refreshSubagents(machine, silent = true)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun selectTab(tab: HostControlTab) {
        nextCoordinateEpoch()
        // Clear any revealed secret values whenever navigating away from Config/.env.
        _state.update {
            it.copy(
                selectedTab = tab,
                notice = null,
                revealedEnvValues = if (tab == HostControlTab.CONFIG && it.configSubMode == ConfigSubMode.ENV) {
                    it.revealedEnvValues
                } else {
                    emptyMap()
                },
            )
        }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshActiveSection(machine) }
    }

    fun selectWorkspaceSubMode(mode: WorkspaceSubMode) {
        nextCoordinateEpoch()
        _state.update { it.copy(workspaceSubMode = mode, notice = null) }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch {
            when (mode) {
                WorkspaceSubMode.FILES -> refreshWorkspaceFiles(machine)
                WorkspaceSubMode.GIT -> refreshGitState(machine)
            }
        }
    }

    fun selectRuntimeSubMode(mode: RuntimeSubMode) {
        nextCoordinateEpoch()
        _state.update { it.copy(runtimeSubMode = mode, notice = null) }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshRuntimeSubmode(machine) }
    }

    fun selectConfigSubMode(mode: ConfigSubMode) {
        nextCoordinateEpoch()
        _state.update {
            it.copy(
                configSubMode = mode,
                notice = null,
                revealedEnvValues = if (mode == ConfigSubMode.ENV) it.revealedEnvValues else emptyMap(),
            )
        }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshConfigSubmode(machine) }
    }

    fun selectOpsSubMode(mode: OpsSubMode) {
        nextCoordinateEpoch()
        _state.update { it.copy(opsSubMode = mode, notice = null) }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshOpsSubmode(machine) }
    }

    fun refreshCurrentSection() {
        nextCoordinateEpoch()
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshActiveSection(machine) }
    }

    fun clearBanner() {
        _state.update { it.copy(notice = null) }
    }

    private suspend fun refreshActiveSection(machine: MachineEntity) {
        when (_state.value.selectedTab) {
            HostControlTab.WORKSPACE -> when (_state.value.workspaceSubMode) {
                WorkspaceSubMode.FILES -> refreshWorkspaceFiles(machine)
                WorkspaceSubMode.GIT -> refreshGitState(machine)
            }
            HostControlTab.RUNTIME -> refreshRuntimeSubmode(machine)
            HostControlTab.CONFIG -> refreshConfigSubmode(machine)
            HostControlTab.OPS -> refreshOpsSubmode(machine)
        }
    }

    // ── Pillar 3A: Workspace Files ───────────────────────────────────────────────────────────────

    private suspend fun ensureWorkspacePath(machine: MachineEntity): String {
        val epoch = coordinateEpoch.get()
        val existing = _state.value.currentPath
        if (existing.isNotBlank()) return existing
        val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        val cwdResp = restClient.getFsDefaultCwd(machine, profile = profile)
        val resolved = cwdResp.cwd.ifBlank { "/" }
        _state.update(epoch) { it.copy(currentPath = resolved, defaultCwd = resolved) }
        return resolved
    }

    private suspend fun refreshWorkspaceFiles(
        machine: MachineEntity,
        pathOverride: String? = null,
    ) {
        val epoch = coordinateEpoch.get()
        _state.update(epoch) {
            it.copy(
                isLoading = true,
                notice = it.notice?.takeUnless { n -> n.isError },
                directoryError = null,
            )
        }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val targetPath = pathOverride?.takeIf { it.isNotBlank() } ?: ensureWorkspacePath(machine)
            val listResp = restClient.listFsDirectory(machine, path = targetPath, profile = profile)
            val sortedEntries = listResp.entries.sortedWith(
                compareByDescending<app.pixelmark.hylo.core.protocol.FsListEntry> { it.isDirectory }
                    .thenBy { it.name.lowercase() },
            )
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    currentPath = targetPath,
                    directoryEntries = sortedEntries,
                    directoryError = listResp.error,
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
                        fallbackMessage = "Failed to list workspace directory.",
                        retryAction = { refreshCurrentSection() },
                    ),
                )
            }
        }
    }

    fun browseDirectory(path: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch { refreshWorkspaceFiles(machine, pathOverride = path) }
    }

    fun navigateUpDirectory() {
        val current = _state.value.currentPath.trimEnd('/')
        if (current.isBlank() || current == "/") return
        val parent = current.substringBeforeLast('/', missingDelimiterValue = "").ifBlank { "/" }
        browseDirectory(parent)
    }

    fun navigateHomeDirectory() {
        val home = _state.value.defaultCwd.trim()
        if (home.isNotBlank()) {
            browseDirectory(home)
        } else {
            refreshCurrentSection()
        }
    }

    fun openTextFile(path: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val fileResp = restClient.readFsTextFile(machine, path = path, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, openFile = fileResp) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not open file.",
                            retryAction = { openTextFile(path) },
                        ),
                    )
                }
            }
        }
    }

    fun closeTextFile() {
        _state.update { it.copy(openFile = null) }
    }

    fun saveTextFile(path: String, content: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val written = restClient.writeFsTextFile(machine, path = path, content = content, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        openFile = it.openFile?.copy(text = content, byteSize = written.byteSize),
                        notice = HubNotice.info("Saved ${written.path.substringAfterLast('/')} (${written.byteSize} B)."),
                    )
                }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not save file.",
                            retryAction = { saveTextFile(path, content) },
                        ),
                    )
                }
            }
        }
    }

    fun createNewWorkspaceFile(fileName: String, initialContent: String = "") {
        val trimmed = fileName.trim()
        val sanitized = sanitizeWorkspaceEntryName(trimmed)
        if (trimmed.isBlank() || trimmed.startsWith("/") || trimmed.contains("..") || sanitized == null || sanitized != trimmed) {
            _state.update { it.copy(notice = HubNotice.error("Invalid file name.")) }
            return
        }
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Workspace path is still loading. Try again.")) }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val fullPath = "$base/$sanitized"
        saveTextFile(fullPath, initialContent)
    }

    fun createWorkspaceDirectory(folderName: String) {
        val machine = currentMachine ?: return
        val trimmed = folderName.trim()
        val sanitized = sanitizeWorkspaceEntryName(trimmed)
        if (trimmed.isBlank() || trimmed.startsWith("/") || trimmed.contains("..") || sanitized == null || sanitized != trimmed) {
            _state.update { it.copy(notice = HubNotice.error("Invalid folder name.")) }
            return
        }
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Workspace path is still loading. Try again.")) }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val fullPath = "$base/$sanitized"
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.createManagedDirectory(machine, path = fullPath)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Created folder '$sanitized'.")) }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not create folder.",
                            retryAction = { createWorkspaceDirectory(folderName) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteWorkspacePath(path: String, recursive: Boolean = false) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.deleteManagedPath(machine, path = path, recursive = recursive)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Deleted ${path.substringAfterLast('/')}.")) }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Delete failed.",
                            retryAction = { deleteWorkspacePath(path, recursive) },
                        ),
                    )
                }
            }
        }
    }

    fun uploadDocumentUriToWorkspace(context: Context, uri: Uri) {
        val machine = currentMachine ?: return
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Workspace path is still loading. Try again.")) }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val appContext = context.applicationContext
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val (safeName, mimeType, declaredLength) = withContext(Dispatchers.IO) {
                    val resolver = appContext.contentResolver
                    val rawFileName = resolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameIndex) else null
                    }?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "upload.bin"
                    val hasTraversalSegment = rawFileName.split('/', '\\').any { it == ".." }
                    val fileName = if (hasTraversalSegment) {
                        throw LocalUploadValidationException("Invalid upload filename.")
                    } else {
                        sanitizeWorkspaceEntryName(rawFileName)
                            ?: throw LocalUploadValidationException("Invalid upload filename.")
                    }
                    val resolvedMime = resolver.getType(uri) ?: "application/octet-stream"
                    val sizeFromQuery = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                    } ?: -1L
                    val sizeFromFd = runCatching {
                        resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                    }.getOrNull() ?: -1L
                    val length = when {
                        sizeFromQuery >= 0L -> sizeFromQuery
                        sizeFromFd >= 0L -> sizeFromFd
                        else -> -1L
                    }
                    val maxBytes = 25L * 1024L * 1024L
                    if (length > maxBytes) {
                        throw LocalUploadValidationException("Selected file exceeds 25 MB upload limit.")
                    }
                    Triple(fileName, resolvedMime, length)
                }
                val remotePath = "$base/$safeName"
                restClient.uploadManagedFileStream(
                    machine = machine,
                    remotePath = remotePath,
                    fileName = safeName,
                    contentLengthBytes = declaredLength,
                    mimeType = mimeType,
                    maxBytes = 25L * 1024L * 1024L,
                    streamProvider = {
                        appContext.contentResolver.openInputStream(uri)
                            ?: throw LocalUploadValidationException("Unable to open selected file.")
                    },
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(
                            if (declaredLength >= 0L) {
                                "Uploaded '$safeName' ($declaredLength bytes)."
                            } else {
                                "Uploaded '$safeName'."
                            },
                        ),
                    )
                }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (validation: LocalUploadValidationException) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.error(
                            message = validation.message ?: "File upload failed.",
                            recoveryAction = HubRecoveryAction.NONE,
                        ),
                    )
                }
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "File upload failed.",
                            retryAction = { uploadDocumentUriToWorkspace(appContext, uri) },
                        ),
                    )
                }
            }
        }
    }

    fun uploadFileToWorkspace(fileName: String, bytes: ByteArray, mimeType: String = "application/octet-stream") {
        val machine = currentMachine ?: return
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Workspace path is still loading. Try again.")) }
            return
        }
        val hasTraversalSegment = fileName.split('/', '\\').any { it == ".." }
        val safeName = if (hasTraversalSegment) null else sanitizeWorkspaceEntryName(fileName)
        if (safeName == null) {
            _state.update { it.copy(notice = HubNotice.error("Invalid upload filename.")) }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val remotePath = "$base/$safeName"
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.uploadManagedFileStream(
                    machine = machine,
                    remotePath = remotePath,
                    fileName = safeName,
                    bytes = bytes,
                    mimeType = mimeType,
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Uploaded '$safeName' (${bytes.size} bytes)."),
                    )
                }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "File upload failed.",
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 3B: Git Review, Diff, Commit, Push, PR & Worktrees ────────────────────────────────

    private suspend fun refreshGitState(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) {
            _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        }
        try {
            val targetPath = ensureWorkspacePath(machine)
            val status = restClient.getGitStatus(machine, path = targetPath)
            if (status == null) {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        gitStatus = null,
                        gitReviewFiles = emptyList(),
                        gitBranches = emptyList(),
                        gitWorktrees = emptyList(),
                        gitShipInfo = null,
                        gitPrs = emptyList(),
                    )
                }
                return
            }
            coroutineScope {
                val reviewDeferred = async {
                    runCatching { restClient.getGitReviewList(machine, path = targetPath) }.getOrNull()
                }
                val branchesDeferred = async {
                    runCatching { restClient.getGitBranches(machine, path = targetPath) }.getOrNull()
                }
                val worktreesDeferred = async {
                    runCatching { restClient.getGitWorktrees(machine, path = targetPath) }.getOrNull()
                }
                val shipDeferred = async {
                    runCatching { restClient.getGitShipInfo(machine, path = targetPath) }.getOrNull()
                }
                val prsDeferred = async {
                    runCatching { restClient.listGitPrs(machine, path = targetPath) }.getOrNull()
                }
                val review = reviewDeferred.await()
                val branches = branchesDeferred.await()
                val worktrees = worktreesDeferred.await()
                val ship = shipDeferred.await()
                val prs = prsDeferred.await()
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        gitStatus = status,
                        gitReviewFiles = review?.files.orEmpty(),
                        gitBranches = branches?.branches.orEmpty(),
                        gitWorktrees = worktrees?.worktrees.orEmpty(),
                        gitShipInfo = ship,
                        gitPrs = prs?.prs.orEmpty(),
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Failed to load git status.",
                        retryAction = { refreshCurrentSection() },
                    ),
                )
            }
        }
    }

    fun openGitDiff(filePath: String, staged: Boolean) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val diffResp = restClient.getGitReviewDiff(
                    machine = machine,
                    path = repoPath,
                    file = filePath,
                    staged = staged,
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        activeDiffFile = filePath,
                        activeDiffText = diffResp.diff.ifBlank { "(No diff lines)" },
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
                            fallbackMessage = "Could not load diff.",
                            retryAction = { openGitDiff(filePath, staged) },
                        ),
                    )
                }
            }
        }
    }

    fun closeGitDiff() {
        _state.update { it.copy(activeDiffFile = null, activeDiffText = null) }
    }

    fun stageGit(file: String? = null) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.stageGitFile(machine, path = repoPath, file = file)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(if (file == null) "Staged all changes." else "Staged $file."),
                    )
                }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Stage failed.",
                            retryAction = { stageGit(file) },
                        ),
                    )
                }
            }
        }
    }

    fun unstageGit(file: String? = null) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.unstageGitFile(machine, path = repoPath, file = file)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(if (file == null) "Unstaged all changes." else "Unstaged $file."),
                    )
                }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unstage failed.",
                            retryAction = { unstageGit(file) },
                        ),
                    )
                }
            }
        }
    }

    fun revertGitFile(file: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.revertGitFile(machine, path = repoPath, file = file)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Reverted $file.")) }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Revert failed.",
                            retryAction = { revertGitFile(file) },
                        ),
                    )
                }
            }
        }
    }

    fun commitGit(
        message: String,
        push: Boolean = false,
        onSuccess: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val trimmed = message.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Commit message is required.")) }
            return
        }
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.commitGitChanges(machine, path = repoPath, message = trimmed, push = push)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(if (push) "Committed & pushed changes." else "Committed staged changes."),
                    )
                }
                onSuccess()
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Commit failed.",
                            retryAction = { commitGit(message, push, onSuccess) },
                        ),
                    )
                }
            }
        }
    }

    fun pushGit() {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.pushGitBranch(machine, path = repoPath)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Pushed current branch.")) }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Push failed.",
                            retryAction = { pushGit() },
                        ),
                    )
                }
            }
        }
    }

    fun createGitPr() {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val created = restClient.createGitPr(machine, path = repoPath)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Created PR: ${created.url}")) }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "PR creation failed.",
                            retryAction = { createGitPr() },
                        ),
                    )
                }
            }
        }
    }

    fun switchBranch(branch: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val resp = restClient.switchGitBranch(machine, path = repoPath, branch = branch)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Switched to '${resp.branch}'.")) }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Branch switch failed.",
                            retryAction = { switchBranch(branch) },
                        ),
                    )
                }
            }
        }
    }

    fun addWorktree(name: String, branch: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val created = restClient.addGitWorktree(
                    machine = machine,
                    request = GitWorktreeAddBody(
                        path = repoPath,
                        name = name.trim().takeIf { it.isNotBlank() },
                        branch = branch.trim().takeIf { it.isNotBlank() },
                    ),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Added worktree '${created.branch}' at ${created.path}."),
                    )
                }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Worktree creation failed.",
                            retryAction = { addWorktree(name, branch) },
                        ),
                    )
                }
            }
        }
    }

    fun removeWorktree(worktreePath: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.removeGitWorktree(machine, path = repoPath, worktreePath = worktreePath)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Removed worktree.")) }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Worktree removal failed.",
                            retryAction = { removeWorktree(worktreePath) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 4A & 4B: Runtime (Subagents, Processes, Memory & Learning Graph) ──────────────────

    private suspend fun refreshRuntimeSubmode(machine: MachineEntity, silent: Boolean = false) {
        when (_state.value.runtimeSubMode) {
            RuntimeSubMode.SUBAGENTS -> refreshSubagents(machine, silent)
            RuntimeSubMode.PROCESSES -> refreshProcesses(machine, silent)
            RuntimeSubMode.MEMORY -> refreshMemory(machine, silent)
            RuntimeSubMode.BROWSERS -> refreshBrowserSessions(machine, silent)
        }
    }

    private suspend fun refreshBrowserSessions(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) {
            _state.update(epoch) {
                it.copy(
                    isLoading = true,
                    notice = it.notice?.takeUnless { n -> n.isError },
                    browsersUnavailableReason = null,
                )
            }
        }
        try {
            val resp = restClient.listBrowserSessions(machine, profile = "all")
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    browserSessions = resp.sessions,
                    browsersUnavailableReason = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            val httpStatus = (err as? GatewayNetworkException)?.error as? GatewayNetworkError.HttpStatus
            if (httpStatus != null && (httpStatus.statusCode == 404 || httpStatus.statusCode == 501)) {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        browserSessions = emptyList(),
                        browsersUnavailableReason = "Live browser control requires a Hermes Gateway host with browser_stream_v1 or the hylo-browser plugin enabled.",
                        notice = null,
                    )
                }
            } else {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        notice = if (silent) {
                            it.notice
                        } else {
                            GatewayErrorMapper.map(
                                throwable = err,
                                fallbackMessage = "Failed to load browser sessions.",
                                retryAction = { refreshCurrentSection() },
                            )
                        },
                    )
                }
            }
        }
    }

    fun closeBrowserSession(sessionId: String) {
        val machine = currentMachine ?: return
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.closeBrowserSession(machine = machine, sessionId = sessionId)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        browserSessions = it.browserSessions.filterNot { s -> s.sessionId == sessionId },
                        notice = HubNotice.info("Closed browser session '$sessionId'."),
                    )
                }
                refreshBrowserSessions(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not close browser session.",
                            retryAction = { closeBrowserSession(sessionId) },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshSubagents(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            coroutineScope {
                val rosterDeferred = async {
                    try {
                        Result.success(
                            gatewaySessionEngine.sendRpc<ProfileRpcParams, SubagentRosterResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.SUBAGENT_ROSTER,
                                params = ProfileRpcParams(profile = profile),
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Throwable) {
                        Result.failure(err)
                    }
                }
                val delegationDeferred = async {
                    try {
                        Result.success(
                            gatewaySessionEngine.sendRpc<ProfileRpcParams, DelegationStatusResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.DELEGATION_STATUS,
                                params = ProfileRpcParams(profile = profile),
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Throwable) {
                        Result.failure(err)
                    }
                }
                val rosterRes = rosterDeferred.await()
                val delegationRes = delegationDeferred.await()
                if (rosterRes.isFailure && delegationRes.isFailure) {
                    throw (rosterRes.exceptionOrNull() ?: delegationRes.exceptionOrNull()!!)
                }
                val roster = rosterRes.getOrNull()?.sessions
                val delegation = delegationRes.getOrNull()

                val detailed = mutableListOf<app.pixelmark.hylo.core.protocol.SubagentSnapshot>()
                delegation?.active?.let { detailed.addAll(it) }
                roster.orEmpty().take(4).forEach { sess ->
                    try {
                        gatewaySessionEngine.sendRpc<SessionScopedRpcParams, SubagentListResult>(
                            machineId = machine.machineId,
                            method = GatewayMethods.SUBAGENT_LIST,
                            params = SessionScopedRpcParams(sessionId = sess.sessionId, profile = profile),
                        ).subagents.forEach { snap ->
                            if (detailed.none { it.subagentId == snap.subagentId }) {
                                detailed.add(snap.copy(ownerAgentSessionId = snap.ownerAgentSessionId ?: sess.sessionId))
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                    }
                }

                _state.update(epoch) {
                    if (currentMachine?.machineId != machine.machineId) return@update it
                    it.copy(
                        isLoading = false,
                        subagentRoster = roster ?: it.subagentRoster,
                        delegationStatus = delegation ?: it.delegationStatus,
                        activeSubagentSnapshots = detailed,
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
                            fallbackMessage = "Failed to load subagents.",
                            retryAction = { refreshCurrentSection() },
                        )
                    },
                )
            }
        }
    }

    fun tailSubagent(sessionId: String, subagentId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val tail = gatewaySessionEngine.sendRpc<SubagentIdParams, SubagentTailResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.SUBAGENT_TAIL,
                    params = SubagentIdParams(sessionId = sessionId, subagentId = subagentId, profile = profile),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        selectedSubagentTail = tail,
                        selectedSubagentSessionId = sessionId,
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
                            fallbackMessage = "Could not tail subagent.",
                            retryAction = { tailSubagent(sessionId, subagentId) },
                        ),
                    )
                }
            }
        }
    }

    fun closeSubagentTail() {
        _state.update { it.copy(selectedSubagentTail = null, selectedSubagentSessionId = null) }
    }

    fun steerSubagent(sessionId: String, subagentId: String, text: String) {
        val machine = currentMachine ?: return
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val result = gatewaySessionEngine.sendRpc<SubagentSteerParams, SubagentSteerResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.SUBAGENT_STEER,
                    params = SubagentSteerParams(
                        sessionId = sessionId,
                        subagentId = subagentId,
                        text = trimmed,
                        profile = profile,
                    ),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Steer ${result.status} for ${result.subagentId}."),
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
                            fallbackMessage = "Could not steer subagent.",
                            retryAction = { steerSubagent(sessionId, subagentId, text) },
                        ),
                    )
                }
            }
        }
    }

    fun interruptSubagent(sessionId: String, subagentId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = gatewaySessionEngine.sendRpc<SubagentIdParams, SubagentInterruptResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.SUBAGENT_INTERRUPT,
                    params = SubagentIdParams(sessionId = sessionId, subagentId = subagentId, profile = profile),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info(if (res.found) "Interrupted $subagentId." else "Subagent already finished."),
                    )
                }
                refreshSubagents(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Interrupt failed.",
                            retryAction = { interruptSubagent(sessionId, subagentId) },
                        ),
                    )
                }
            }
        }
    }

    fun toggleDelegationPaused() {
        val machine = currentMachine ?: return
        val nextPaused = !(_state.value.delegationStatus?.paused ?: false)
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = gatewaySessionEngine.sendRpc<DelegationPauseParams, DelegationPauseResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.DELEGATION_PAUSE,
                    params = DelegationPauseParams(paused = nextPaused, profile = profile),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        delegationStatus = it.delegationStatus?.copy(paused = res.paused),
                        notice = HubNotice.info(if (res.paused) "Paused new delegations." else "Resumed delegations."),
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
                            fallbackMessage = "Could not toggle delegation.",
                            retryAction = { toggleDelegationPaused() },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshProcesses(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val agentsRes = try {
                Result.success(
                    gatewaySessionEngine.sendRpc<ProfileRpcParams, ProcessListResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.AGENTS_LIST,
                        params = ProfileRpcParams(profile = profile),
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                Result.failure(err)
            }

            val processes = mutableListOf<app.pixelmark.hylo.core.protocol.ProcessEntry>()
            val ownerSessions = mutableMapOf<String, String>()
            agentsRes.getOrNull()?.processes?.let { processes.addAll(it) }

            var anyRosterSucceeded = false
            // Also enrich via process.list for known roster session IDs when available.
            _state.value.subagentRoster.take(3).forEach { sess ->
                try {
                    val res = gatewaySessionEngine.sendRpc<SessionScopedRpcParams, ProcessListResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.PROCESS_LIST,
                        params = SessionScopedRpcParams(sessionId = sess.sessionId, profile = profile),
                    )
                    anyRosterSucceeded = true
                    res.processes.forEach { proc ->
                        ownerSessions[proc.sessionId] = sess.sessionId
                        if (processes.none { it.sessionId == proc.sessionId && it.pid == proc.pid }) {
                            processes.add(proc)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                }
            }
            if (agentsRes.isFailure && !anyRosterSucceeded && processes.isEmpty()) {
                throw agentsRes.exceptionOrNull()!!
            }

            val activeProcessKeys = buildSet {
                processes.forEach { proc ->
                    proc.pid?.let { add(it.toString()) }
                    proc.sessionId.takeIf { it.isNotBlank() }?.let { add(it) }
                    proc.ownerTaskId?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
            _state.update(epoch) {
                if (currentMachine?.machineId != machine.machineId) return@update it
                it.copy(
                    isLoading = false,
                    backgroundProcesses = processes,
                    processOwnerSessions = ownerSessions,
                    liveProcessOutputs = it.liveProcessOutputs.filterKeys { key -> key in activeProcessKeys },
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
                            fallbackMessage = "Failed to load processes.",
                            retryAction = { refreshCurrentSection() },
                        )
                    },
                )
            }
        }
    }

    fun killBackgroundProcess(sessionId: String, processId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = gatewaySessionEngine.sendRpc<ProcessKillParams, ProcessKillResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.PROCESS_KILL,
                    params = ProcessKillParams(
                        sessionId = sessionId,
                        processId = processId,
                        profile = profile,
                    ),
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Process $processId: ${res.status}."),
                    )
                }
                refreshProcesses(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Kill process failed.",
                            retryAction = { killBackgroundProcess(sessionId, processId) },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshMemory(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            coroutineScope {
                val memDeferred = async {
                    try {
                        Result.success(restClient.getMemoryStatus(machine, profile))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Throwable) {
                        Result.failure(err)
                    }
                }
                val graphDeferred = async {
                    try {
                        Result.success(restClient.getLearningGraph(machine, profile))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Throwable) {
                        Result.failure(err)
                    }
                }
                val curatorDeferred = async {
                    try {
                        Result.success(restClient.getCuratorStatus(machine, profile))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Throwable) {
                        Result.failure(err)
                    }
                }
                val memRes = memDeferred.await()
                val graphRes = graphDeferred.await()
                val curatorRes = curatorDeferred.await()
                if (memRes.isFailure && graphRes.isFailure && curatorRes.isFailure) {
                    throw (memRes.exceptionOrNull() ?: graphRes.exceptionOrNull() ?: curatorRes.exceptionOrNull()!!)
                }
                _state.update(epoch) {
                    if (currentMachine?.machineId != machine.machineId) return@update it
                    it.copy(
                        isLoading = false,
                        memoryStatus = memRes.getOrNull() ?: it.memoryStatus,
                        learningGraph = graphRes.getOrNull() ?: it.learningGraph,
                        curatorStatus = curatorRes.getOrNull() ?: it.curatorStatus,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Failed to load memory & learning graph.",
                        retryAction = { refreshCurrentSection() },
                    ),
                )
            }
        }
    }

    fun setLearningSearchQuery(query: String) {
        _state.update { it.copy(learningSearchQuery = query) }
    }

    fun selectMemoryProvider(provider: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val resp = restClient.selectMemoryProvider(machine, profile, provider)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Memory provider set to '${resp.active}'.")) }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Provider switch failed.",
                            retryAction = { selectMemoryProvider(provider) },
                        ),
                    )
                }
            }
        }
    }

    fun openLearningNode(nodeId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val node = restClient.readLearningNode(machine, nodeId = nodeId, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, openedLearningNode = node) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not load node.",
                            retryAction = { openLearningNode(nodeId) },
                        ),
                    )
                }
            }
        }
    }

    fun closeLearningNode() {
        _state.update { it.copy(openedLearningNode = null) }
    }

    fun saveLearningNode(nodeId: String, content: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.updateLearningNode(machine, nodeId = nodeId, content = content, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        openedLearningNode = it.openedLearningNode?.copy(content = content),
                        notice = HubNotice.info("Updated memory entry."),
                    )
                }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Save failed.",
                            retryAction = { saveLearningNode(nodeId, content) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteLearningNode(nodeId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.deleteLearningNode(machine, nodeId = nodeId, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        openedLearningNode = null,
                        notice = HubNotice.info("Removed learning node."),
                    )
                }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Delete failed.",
                            retryAction = { deleteLearningNode(nodeId) },
                        ),
                    )
                }
            }
        }
    }

    fun toggleCuratorPaused() {
        val machine = currentMachine ?: return
        val nextPaused = !(_state.value.curatorStatus?.paused ?: false)
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = restClient.setCuratorPaused(machine, profile, nextPaused)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        curatorStatus = it.curatorStatus?.copy(paused = res.paused),
                        notice = HubNotice.info(if (res.paused) "Paused memory curator." else "Resumed memory curator."),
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
                            fallbackMessage = "Curator update failed.",
                            retryAction = { toggleCuratorPaused() },
                        ),
                    )
                }
            }
        }
    }

    fun runCuratorNow() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val started = restClient.runCuratorNow(machine, profile)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Started memory curator.")) }
                startPollingAction(machine, started.name.ifBlank { "curator-run" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Curator run failed.",
                            retryAction = { runCuratorNow() },
                        ),
                    )
                }
            }
        }
    }

    fun resetMemoryStore(target: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = restClient.resetMemoryStore(machine, profile, target)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = HubNotice.info("Reset memory: ${res.deleted.joinToString().ifBlank { target }}."),
                    )
                }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Memory reset failed.",
                            retryAction = { resetMemoryStore(target) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 4C: Schema-Driven Config, Raw YAML & `.env` Secrets ───────────────────────────────

    private suspend fun refreshConfigSubmode(machine: MachineEntity) {
        val epoch = coordinateEpoch.get()
        val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        try {
            when (_state.value.configSubMode) {
                ConfigSubMode.SCHEMA -> coroutineScope {
                    val schemaDeferred = async { restClient.getConfigSchema(machine, profile) }
                    val configDeferred = async { restClient.getGatewayConfig(machine, profile) }
                    val issuesDeferred = async { runCatching { restClient.getConfigIssues(machine, profile) }.getOrNull() }
                    val schema = schemaDeferred.await()
                    val config = configDeferred.await()
                    val issues = issuesDeferred.await()?.issues.orEmpty()
                    val categories = schema.categoryOrder.ifEmpty {
                        schema.fields.values.map { it.category }.distinct().sorted()
                    }
                    _state.update(epoch) {
                        it.copy(
                            isLoading = false,
                            configSchemaFields = schema.fields,
                            configCategoryOrder = categories,
                            selectedConfigCategory = it.selectedConfigCategory?.takeIf { c -> c in categories },
                            configValues = config,
                            configIssues = issues,
                        )
                    }
                }
                ConfigSubMode.RAW_YAML -> {
                    val raw = restClient.getRawConfigYaml(machine, profile)
                    _state.update(epoch) {
                        it.copy(
                            isLoading = false,
                            rawConfigYaml = raw.yaml,
                            rawConfigPath = raw.path,
                        )
                    }
                }
                ConfigSubMode.ENV -> {
                    val envMap = restClient.listEnvVars(machine, profile)
                    _state.update(epoch) { it.copy(isLoading = false, envVars = envMap) }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Failed to load host configuration.",
                        retryAction = { refreshCurrentSection() },
                    ),
                )
            }
        }
    }

    fun selectConfigCategory(category: String?) {
        _state.update { it.copy(selectedConfigCategory = category) }
    }

    fun refreshNotificationRoutines() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isLoadingNotificationRoutines = true) }
            try {
                coroutineScope {
                    val jobsDeferred = async {
                        runCatching { restClient.listCronJobs(machine, profile = "all") }.getOrNull()
                    }
                    val triggersDeferred = async {
                        runCatching { restClient.listEventTriggers(machine, profile = "all").triggers }.getOrNull()
                    }
                    val jobs = jobsDeferred.await()
                    val triggers = triggersDeferred.await()
                    _state.update(epoch) { current ->
                        current.copy(
                            isLoadingNotificationRoutines = false,
                            notificationCronJobs = jobs ?: current.notificationCronJobs,
                            notificationEventTriggers = triggers ?: current.notificationEventTriggers,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.update(epoch) { it.copy(isLoadingNotificationRoutines = false) }
            }
        }
    }

    fun updateSchemaConfigField(dotKey: String, value: JsonElement) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val nestedPatch = buildNestedJsonObject(dotKey.split('.'), value)
                restClient.updateGatewayConfig(machine, profile = profile, partialConfig = nestedPatch)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Saved '$dotKey'.")) }
                refreshConfigSubmode(machine)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not update config.",
                            retryAction = { updateSchemaConfigField(dotKey, value) },
                        ),
                    )
                }
            }
        }
    }

    fun saveRawConfigYaml(yamlText: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.updateRawConfigYaml(machine, profile = profile, yamlText = yamlText)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        rawConfigYaml = yamlText,
                        notice = HubNotice.info("Saved raw config.yaml."),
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
                            fallbackMessage = "Invalid YAML or write failed.",
                            retryAction = { saveRawConfigYaml(yamlText) },
                        ),
                    )
                }
            }
        }
    }

    fun setEnvSearchQuery(query: String) {
        _state.update { it.copy(envSearchQuery = query) }
    }

    fun saveEnvSecret(key: String, value: String, onComplete: () -> Unit = {}) {
        val machine = currentMachine ?: return
        val trimmedKey = key.trim()
        if (trimmedKey.isBlank()) {
            _state.update { it.copy(notice = HubNotice.error("Environment variable name is required.")) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.setEnvVar(machine, profile = profile, key = trimmedKey, value = value)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        revealedEnvValues = it.revealedEnvValues - trimmedKey,
                        notice = HubNotice.info("Saved secret '$trimmedKey'."),
                    )
                }
                refreshConfigSubmode(machine)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not save secret.",
                        ),
                    )
                }
            }
        }
    }

    fun deleteEnvSecret(key: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.deleteEnvVar(machine, profile = profile, key = key)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        revealedEnvValues = it.revealedEnvValues - key,
                        notice = HubNotice.info("Removed '$key'."),
                    )
                }
                refreshConfigSubmode(machine)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not remove secret.",
                            retryAction = { deleteEnvSecret(key) },
                        ),
                    )
                }
            }
        }
    }

    fun revealEnvSecret(key: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val revealed = restClient.revealEnvVar(machine, profile = profile, key = key)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        revealedEnvValues = it.revealedEnvValues + (key to revealed.value),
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
                            fallbackMessage = "Reveal failed.",
                            retryAction = { revealEnvSecret(key) },
                        ),
                    )
                }
            }
        }
    }

    fun hideRevealedEnvSecret(key: String) {
        _state.update { it.copy(revealedEnvValues = it.revealedEnvValues - key) }
    }

    fun clearRevealedEnvValues() {
        _state.update { it.copy(revealedEnvValues = emptyMap()) }
    }

    // ── Pillar 4D: Analytics, Live Logs, Doctor, Security Audit & Update ─────────────────────────

    private suspend fun refreshOpsSubmode(machine: MachineEntity) {
        val epoch = coordinateEpoch.get()
        val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        _state.update(epoch) { it.copy(isLoading = true, notice = it.notice?.takeUnless { n -> n.isError }) }
        try {
            when (_state.value.opsSubMode) {
                OpsSubMode.ANALYTICS -> {
                    val usage = restClient.getUsageAnalytics(machine, profile = profile, days = _state.value.analyticsDays)
                    _state.update(epoch) { it.copy(isLoading = false, usageAnalytics = usage) }
                }
                OpsSubMode.LOGS -> {
                    val logs = restClient.getHostLogs(
                        machine = machine,
                        profile = profile,
                        file = _state.value.selectedLogFile,
                        lines = 200,
                        level = _state.value.selectedLogLevel,
                        search = _state.value.logSearchQuery,
                    )
                    _state.update(epoch) { it.copy(isLoading = false, logLines = logs.lines) }
                }
                OpsSubMode.MAINTENANCE -> {
                    val update = restClient.checkHermesUpdate(machine, profile = profile, force = false)
                    _state.update(epoch) {
                        if (currentMachine?.machineId != machine.machineId) return@update it
                        it.copy(isLoading = false, updateCheck = update)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update(epoch) {
                it.copy(
                    isLoading = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Failed to load ops data.",
                        retryAction = { refreshCurrentSection() },
                    ),
                )
            }
        }
    }

    fun setAnalyticsDays(days: Int) {
        nextCoordinateEpoch()
        _state.update { it.copy(analyticsDays = days) }
        val machine = currentMachine ?: return
        logRefreshJob?.cancel()
        logRefreshJob = viewModelScope.launch { refreshOpsSubmode(machine) }
    }

    fun setLogFilter(file: String? = null, level: String? = null, search: String? = null) {
        nextCoordinateEpoch()
        _state.update {
            it.copy(
                selectedLogFile = file ?: it.selectedLogFile,
                selectedLogLevel = level ?: it.selectedLogLevel,
                logSearchQuery = search ?: it.logSearchQuery,
            )
        }
        val machine = currentMachine ?: return
        logRefreshJob?.cancel()
        logRefreshJob = viewModelScope.launch {
            if (search != null) {
                delay(250L)
            }
            if (currentMachine?.machineId == machine.machineId) {
                refreshOpsSubmode(machine)
            }
        }
    }

    fun runDoctor() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val started = restClient.runHostDoctor(machine, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Running Hermes Doctor…")) }
                startPollingAction(machine, started.name.ifBlank { "doctor" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Doctor launch failed.",
                            retryAction = { runDoctor() },
                        ),
                    )
                }
            }
        }
    }

    fun runSecurityAudit() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val started = restClient.runHostSecurityAudit(machine, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Running Security Audit…")) }
                startPollingAction(machine, started.name.ifBlank { "security-audit" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Security audit launch failed.",
                            retryAction = { runSecurityAudit() },
                        ),
                    )
                }
            }
        }
    }

    fun forceCheckHermesUpdate() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val check = restClient.checkHermesUpdate(machine, profile = profile, force = true)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        updateCheck = check,
                        notice = HubNotice.info(
                            if (check.updateAvailable) {
                                "Update available (${check.behind ?: 1} behind)."
                            } else {
                                "Hermes ${check.currentVersion} is up to date."
                            },
                        ),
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
                            fallbackMessage = "Update check failed.",
                            retryAction = { forceCheckHermesUpdate() },
                        ),
                    )
                }
            }
        }
    }

    fun applyHermesUpdate() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val started = restClient.startHermesUpdate(machine)
                if (!started.ok) {
                    _state.update(epoch) {
                        it.copy(
                            isBusy = false,
                            notice = GatewayErrorMapper.mapRawErrorMessage(
                                raw = started.message ?: started.error,
                                fallbackMessage = "Update could not start.",
                                recoveryAction = HubRecoveryAction.RETRY,
                                retryAction = { applyHermesUpdate() },
                            ),
                        )
                    }
                    return@launch
                }
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Hermes update started.")) }
                startPollingAction(machine, started.name.ifBlank { "hermes-update" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Update failed to start.",
                            retryAction = { applyHermesUpdate() },
                        ),
                    )
                }
            }
        }
    }

    fun cancelHermesUpdate() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                restClient.cancelHermesUpdate(machine)
                _state.update(epoch) { it.copy(isBusy = false, notice = HubNotice.info("Cancelled update.")) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not cancel update.",
                            retryAction = { cancelHermesUpdate() },
                        ),
                    )
                }
            }
        }
    }

    fun selectUpdateChannel(channel: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, notice = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val check = restClient.selectHermesUpdateChannel(machine, profile = profile, channel = channel)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        updateCheck = check,
                        notice = HubNotice.info("Switched update channel to '$channel'."),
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
                            fallbackMessage = "Channel switch failed.",
                            retryAction = { selectUpdateChannel(channel) },
                        ),
                    )
                }
            }
        }
    }

    private fun startPollingAction(machine: MachineEntity, actionName: String) {
        actionPollJob?.cancel()
        actionPollJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            var consecutiveFailures = 0
            var lastError: Throwable? = null
            repeat(60) {
                val status = try {
                    restClient.getBackgroundActionStatus(machine, actionName = actionName, lines = 120)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: Throwable) {
                    lastError = err
                    consecutiveFailures++
                    if (consecutiveFailures >= 10) {
                        if (currentMachine?.machineId == machine.machineId) {
                            _state.update(epoch) { current ->
                                current.copy(
                                    activeOpsAction = current.activeOpsAction?.copy(running = false),
                                    notice = GatewayErrorMapper.map(
                                        throwable = lastError,
                                        fallbackMessage = "Lost connection while polling $actionName.",
                                        retryAction = { startPollingAction(machine, actionName) },
                                    ),
                                )
                            }
                        }
                        return@launch
                    }
                    delay(1_500L)
                    return@repeat
                }
                consecutiveFailures = 0
                if (currentMachine?.machineId != machine.machineId) {
                    return@launch
                }
                _state.update(epoch) { it.copy(activeOpsAction = status) }
                if (!status.running) {
                    if (actionName.contains("curator", ignoreCase = true)) {
                        refreshMemory(machine, silent = true)
                    }
                    return@launch
                }
                delay(1_200L)
            }
            // Poll budget exhausted without a terminal status: never leave `running` stuck true.
            _state.update(epoch) { current ->
                if (currentMachine?.machineId != machine.machineId) return@update current
                current.copy(
                    activeOpsAction = current.activeOpsAction?.copy(running = false),
                    notice = current.notice
                        ?: HubNotice.info("Background action '$actionName' is still running. Check logs for status."),
                )
            }
        }
    }

    // ── Proxy Authentication Management ──────────────────────────────────────────────────────────

    fun openProxyAuthSheet() {
        val machine = currentMachine ?: uiState.value.machine ?: return
        val vault = credentialVault
        proxyAuthJob?.cancel()
        proxyAuthJob = viewModelScope.launch {
            val existingHeaders = if (vault != null) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        vault.getCredentials(machine.machineId)?.customHeaders.orEmpty()
                    }
                }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
            _state.update { current ->
                current.copy(
                    isProxyAuthSheetOpen = true,
                    proxyAuthForm = ProxyAuthFormState.fromHeaders(existingHeaders),
                    isSavingProxyAuth = false,
                )
            }
        }
    }

    fun dismissProxyAuthSheet() {
        if (_state.value.isSavingProxyAuth) return
        proxyAuthJob?.cancel()
        proxyAuthJob = null
        _state.update { current ->
            current.copy(
                isProxyAuthSheetOpen = false,
                proxyAuthForm = ProxyAuthFormState(),
                isSavingProxyAuth = false,
            )
        }
    }

    fun onProxyAuthPresetSelected(preset: ProxyAuthPreset) {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.selectPreset(current.proxyAuthForm, preset))
        }
    }

    fun onProxyCfClientIdChanged(value: String) {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.updateCfClientId(current.proxyAuthForm, value))
        }
    }

    fun onProxyCfClientSecretChanged(value: String) {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.updateCfClientSecret(current.proxyAuthForm, value))
        }
    }

    fun onToggleProxyCfSecretVisibility() {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.toggleCfSecretVisibility(current.proxyAuthForm))
        }
    }

    fun onProxyPangolinTokenIdChanged(value: String) {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.updatePangolinTokenId(current.proxyAuthForm, value))
        }
    }

    fun onProxyPangolinTokenChanged(value: String) {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.updatePangolinToken(current.proxyAuthForm, value))
        }
    }

    fun onToggleProxyPangolinTokenVisibility() {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.togglePangolinTokenVisibility(current.proxyAuthForm))
        }
    }

    fun onAddProxyCustomHeader() {
        _state.update { current ->
            current.copy(proxyAuthForm = ProxyAuthFormReducer.addCustomHeaderRow(current.proxyAuthForm))
        }
    }

    fun onProxyCustomHeaderNameChanged(rowId: Long, name: String) {
        _state.update { current ->
            current.copy(
                proxyAuthForm = ProxyAuthFormReducer.updateCustomHeaderName(current.proxyAuthForm, rowId, name),
            )
        }
    }

    fun onProxyCustomHeaderValueChanged(rowId: Long, value: String) {
        _state.update { current ->
            current.copy(
                proxyAuthForm = ProxyAuthFormReducer.updateCustomHeaderValue(current.proxyAuthForm, rowId, value),
            )
        }
    }

    fun onToggleProxyCustomHeaderVisibility(rowId: Long) {
        _state.update { current ->
            current.copy(
                proxyAuthForm = ProxyAuthFormReducer.toggleCustomHeaderVisibility(current.proxyAuthForm, rowId),
            )
        }
    }

    fun onRemoveProxyCustomHeader(rowId: Long) {
        _state.update { current ->
            current.copy(
                proxyAuthForm = ProxyAuthFormReducer.removeCustomHeaderRow(current.proxyAuthForm, rowId),
            )
        }
    }

    fun saveProxyAuthHeaders() {
        val machine = currentMachine ?: uiState.value.machine ?: return
        val vault = credentialVault ?: run {
            _state.update {
                it.copy(
                    proxyAuthForm = it.proxyAuthForm.copy(
                        generalError = "Credential vault is unavailable.",
                    ),
                )
            }
            return
        }
        val snapshot = _state.value
        if (snapshot.isSavingProxyAuth) return

        val isHttps = ProxyAuthValidator.isHttpsUrl(machine.baseUrl)
        if (!isHttps && snapshot.proxyAuthForm.preset != ProxyAuthPreset.NONE) {
            _state.update { current ->
                current.copy(
                    proxyAuthForm = current.proxyAuthForm.copy(
                        generalError = "Proxy authentication headers require HTTPS and cannot be saved for http:// hosts.",
                    ),
                )
            }
            return
        }

        val headersToSave = when (
            val validation = ProxyAuthValidator.validateAndBuild(
                state = snapshot.proxyAuthForm,
                isHttps = isHttps,
            )
        ) {
            is ProxyAuthValidationResult.Invalid -> {
                _state.update { current ->
                    current.copy(proxyAuthForm = validation.updatedState)
                }
                return
            }
            is ProxyAuthValidationResult.Valid -> validation.headers
        }

        proxyAuthJob?.cancel()
        proxyAuthJob = viewModelScope.launch {
            _state.update { it.copy(isSavingProxyAuth = true) }
            try {
                withContext(Dispatchers.IO) {
                    vault.saveCustomHeaders(machine.machineId, headersToSave)
                }
                gatewaySessionEngine.connect(machineId = machine.machineId, force = true)
                _state.update { current ->
                    current.copy(
                        isProxyAuthSheetOpen = false,
                        proxyAuthForm = ProxyAuthFormState(),
                        isSavingProxyAuth = false,
                        notice = HubNotice.info(
                            if (headersToSave.isEmpty()) {
                                "Proxy headers cleared. Reconnecting host…"
                            } else {
                                "Proxy headers updated. Reconnecting host…"
                            },
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isSavingProxyAuth = false) }
                throw cancelled
            } catch (failure: Throwable) {
                _state.update { current ->
                    current.copy(
                        isSavingProxyAuth = false,
                        proxyAuthForm = current.proxyAuthForm.copy(
                            generalError = failure.message ?: "Failed to save proxy headers.",
                        ),
                    )
                }
            }
        }
    }

    fun clearProxyAuthHeaders() {
        val machine = currentMachine ?: uiState.value.machine ?: return
        val vault = credentialVault ?: return
        if (_state.value.isSavingProxyAuth) return

        proxyAuthJob?.cancel()
        proxyAuthJob = viewModelScope.launch {
            _state.update { it.copy(isSavingProxyAuth = true) }
            try {
                withContext(Dispatchers.IO) {
                    vault.saveCustomHeaders(machine.machineId, emptyMap())
                }
                gatewaySessionEngine.connect(machineId = machine.machineId, force = true)
                _state.update { current ->
                    current.copy(
                        isProxyAuthSheetOpen = false,
                        proxyAuthForm = ProxyAuthFormState(),
                        isSavingProxyAuth = false,
                        notice = HubNotice.info("Proxy headers cleared. Reconnecting host…"),
                    )
                }
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isSavingProxyAuth = false) }
                throw cancelled
            } catch (failure: Throwable) {
                _state.update { current ->
                    current.copy(
                        isSavingProxyAuth = false,
                        proxyAuthForm = current.proxyAuthForm.copy(
                            generalError = failure.message ?: "Failed to clear proxy headers.",
                        ),
                    )
                }
            }
        }
    }

    override fun onCleared() {
        actionPollJob?.cancel()
        subagentRefreshJob?.cancel()
        processRefreshJob?.cancel()
        logRefreshJob?.cancel()
        sectionRefreshJob?.cancel()
        proxyAuthJob?.cancel()
        super.onCleared()
    }

    companion object {
        internal fun sanitizeWorkspaceEntryName(rawName: String): String? {
            val cleaned = rawName.trim()
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .filter { ch -> ch.code >= 0x20 && ch.code != 0x7F }
                .trim()
            if (cleaned.isBlank() || cleaned == "." || cleaned == "..") return null
            if (cleaned.contains('/') || cleaned.contains('\\')) return null
            return cleaned
        }
        fun buildNestedJsonObject(segments: List<String>, leaf: JsonElement): JsonObject {
            if (segments.isEmpty()) return JsonObject(emptyMap())
            if (segments.size == 1) {
                return buildJsonObject { put(segments.first(), leaf) }
            }
            return buildJsonObject {
                put(segments.first(), buildNestedJsonObject(segments.drop(1), leaf))
            }
        }

        fun lookupDotPath(root: JsonObject, dotKey: String): JsonElement? {
            var current: JsonElement = root
            for (segment in dotKey.split('.')) {
                val obj = current as? JsonObject ?: return null
                current = obj[segment] ?: return null
            }
            return current
        }

        fun parseConfigFieldValue(type: String, rawText: String): JsonElement {
            val trimmed = rawText.trim()
            return when (type.lowercase()) {
                "bool", "boolean" -> JsonPrimitive(trimmed.equals("true", ignoreCase = true))
                "int", "integer" -> trimmed.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(trimmed)
                "float", "number" -> trimmed.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(trimmed)
                "list", "array", "object", "dict", "json" -> {
                    if (trimmed.isEmpty()) {
                        JsonPrimitive("")
                    } else {
                        runCatching { HyloJson.parseToJsonElement(trimmed) }.getOrElse { JsonPrimitive(rawText) }
                    }
                }
                else -> {
                    if ((trimmed.startsWith("[") && trimmed.endsWith("]")) ||
                        (trimmed.startsWith("{") && trimmed.endsWith("}"))
                    ) {
                        runCatching { HyloJson.parseToJsonElement(trimmed) }.getOrElse { JsonPrimitive(rawText) }
                    } else {
                        JsonPrimitive(rawText)
                    }
                }
            }
        }
    }
}
