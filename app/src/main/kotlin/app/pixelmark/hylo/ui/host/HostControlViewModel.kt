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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import app.pixelmark.hylo.BuildConfig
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
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncScheduler
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import javax.inject.Inject

@HiltViewModel
class HostControlViewModel private constructor(
    private val machineDao: MachineDao,
    private val restClient: HermesGatewayRestClient,
    private val gatewaySessionEngine: GatewaySessionEngine,
    val browserStreamClientFactory: BrowserStreamClientFactory?,
    private val appContext: Context?,
    private val preferencesRepository: HyloPreferencesRepository?,
    private val startKeepAliveService: (Context) -> Boolean = HyloTeammateKeepAliveService::start,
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
    ) : this(
        machineDao = machineDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        browserStreamClientFactory = browserStreamClientFactory,
        appContext = context,
        preferencesRepository = preferencesRepository,
        startKeepAliveService = HyloTeammateKeepAliveService::start,
        unusedConstructorTag = false,
    )

    internal constructor(
        machineDao: MachineDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        appContext: Context? = null,
        preferencesRepository: HyloPreferencesRepository? = null,
        startKeepAliveService: (Context) -> Boolean = HyloTeammateKeepAliveService::start,
    ) : this(
        machineDao = machineDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        browserStreamClientFactory = null,
        appContext = appContext,
        preferencesRepository = preferencesRepository,
        startKeepAliveService = startKeepAliveService,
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
                                errorMessage = null,
                                bannerMessage = null,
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
                errorMessage = null,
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
        _state.update { it.copy(workspaceSubMode = mode, errorMessage = null) }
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
        _state.update { it.copy(runtimeSubMode = mode, errorMessage = null) }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshRuntimeSubmode(machine) }
    }

    fun selectConfigSubMode(mode: ConfigSubMode) {
        nextCoordinateEpoch()
        _state.update {
            it.copy(
                configSubMode = mode,
                errorMessage = null,
                revealedEnvValues = if (mode == ConfigSubMode.ENV) it.revealedEnvValues else emptyMap(),
            )
        }
        val machine = currentMachine ?: return
        sectionRefreshJob?.cancel()
        sectionRefreshJob = viewModelScope.launch { refreshConfigSubmode(machine) }
    }

    fun selectOpsSubMode(mode: OpsSubMode) {
        nextCoordinateEpoch()
        _state.update { it.copy(opsSubMode = mode, errorMessage = null) }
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
        _state.update { it.copy(bannerMessage = null, errorMessage = null) }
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
        _state.update(epoch) { it.copy(isLoading = true, errorMessage = null, directoryError = null) }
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
                    errorMessage = err.message ?: "Failed to list workspace directory.",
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val fileResp = restClient.readFsTextFile(machine, path = path, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, openFile = fileResp) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not open file.") }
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val written = restClient.writeFsTextFile(machine, path = path, content = content, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        openFile = it.openFile?.copy(text = content, byteSize = written.byteSize),
                        bannerMessage = "Saved ${written.path.substringAfterLast('/')} (${written.byteSize} B).",
                    )
                }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not save file.") }
            }
        }
    }

    fun createNewWorkspaceFile(fileName: String, initialContent: String = "") {
        val trimmed = fileName.trim()
        val sanitized = sanitizeWorkspaceEntryName(trimmed)
        if (trimmed.isBlank() || trimmed.startsWith("/") || trimmed.contains("..") || sanitized == null || sanitized != trimmed) {
            _state.update { it.copy(errorMessage = "Invalid file name.") }
            return
        }
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(errorMessage = "Workspace path is still loading. Try again.") }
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
            _state.update { it.copy(errorMessage = "Invalid folder name.") }
            return
        }
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(errorMessage = "Workspace path is still loading. Try again.") }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val fullPath = "$base/$sanitized"
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                restClient.createManagedDirectory(machine, path = fullPath)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Created folder '$sanitized'.") }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not create folder.") }
            }
        }
    }

    fun deleteWorkspacePath(path: String, recursive: Boolean = false) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                restClient.deleteManagedPath(machine, path = path, recursive = recursive)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Deleted ${path.substringAfterLast('/')}.") }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Delete failed.") }
            }
        }
    }

    fun uploadDocumentUriToWorkspace(context: Context, uri: Uri) {
        val machine = currentMachine ?: return
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(errorMessage = "Workspace path is still loading. Try again.") }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val appContext = context.applicationContext
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val (safeName, mimeType, declaredLength) = withContext(Dispatchers.IO) {
                    val resolver = appContext.contentResolver
                    val rawFileName = resolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameIndex) else null
                    }?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "upload.bin"
                    val hasTraversalSegment = rawFileName.split('/', '\\').any { it == ".." }
                    val fileName = if (hasTraversalSegment) {
                        throw IOException("Invalid upload filename.")
                    } else {
                        sanitizeWorkspaceEntryName(rawFileName) ?: throw IOException("Invalid upload filename.")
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
                        throw IOException("Selected file exceeds 25 MB upload limit.")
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
                            ?: throw IOException("Unable to open selected file.")
                    },
                )
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        bannerMessage = if (declaredLength >= 0L) {
                            "Uploaded '$safeName' ($declaredLength bytes)."
                        } else {
                            "Uploaded '$safeName'."
                        },
                    )
                }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "File upload failed.") }
            }
        }
    }

    fun uploadFileToWorkspace(fileName: String, bytes: ByteArray, mimeType: String = "application/octet-stream") {
        val machine = currentMachine ?: return
        val rawCurrent = _state.value.currentPath.trim()
        if (rawCurrent.isBlank()) {
            _state.update { it.copy(errorMessage = "Workspace path is still loading. Try again.") }
            return
        }
        val hasTraversalSegment = fileName.split('/', '\\').any { it == ".." }
        val safeName = if (hasTraversalSegment) null else sanitizeWorkspaceEntryName(fileName)
        if (safeName == null) {
            _state.update { it.copy(errorMessage = "Invalid upload filename.") }
            return
        }
        val base = rawCurrent.trimEnd('/')
        val remotePath = "$base/$safeName"
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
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
                        bannerMessage = "Uploaded '$safeName' (${bytes.size} bytes).",
                    )
                }
                refreshWorkspaceFiles(machine, pathOverride = _state.value.currentPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "File upload failed.") }
            }
        }
    }

    // ── Pillar 3B: Git Review, Diff, Commit, Push, PR & Worktrees ────────────────────────────────

    private suspend fun refreshGitState(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) {
            _state.update(epoch) { it.copy(isLoading = true, errorMessage = null) }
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
                    errorMessage = err.message ?: "Failed to load git status.",
                )
            }
        }
    }

    fun openGitDiff(filePath: String, staged: Boolean) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not load diff.") }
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                restClient.stageGitFile(machine, path = repoPath, file = file)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        bannerMessage = if (file == null) "Staged all changes." else "Staged $file.",
                    )
                }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Stage failed.") }
            }
        }
    }

    fun unstageGit(file: String? = null) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                restClient.unstageGitFile(machine, path = repoPath, file = file)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        bannerMessage = if (file == null) "Unstaged all changes." else "Unstaged $file.",
                    )
                }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Unstage failed.") }
            }
        }
    }

    fun revertGitFile(file: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                restClient.revertGitFile(machine, path = repoPath, file = file)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Reverted $file.") }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Revert failed.") }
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
            _state.update { it.copy(errorMessage = "Commit message is required.") }
            return
        }
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                restClient.commitGitChanges(machine, path = repoPath, message = trimmed, push = push)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        bannerMessage = if (push) "Committed & pushed changes." else "Committed staged changes.",
                    )
                }
                onSuccess()
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Commit failed.") }
            }
        }
    }

    fun pushGit() {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                restClient.pushGitBranch(machine, path = repoPath)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Pushed current branch.") }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Push failed.") }
            }
        }
    }

    fun createGitPr() {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val created = restClient.createGitPr(machine, path = repoPath)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Created PR: ${created.url}") }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "PR creation failed.") }
            }
        }
    }

    fun switchBranch(branch: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val resp = restClient.switchGitBranch(machine, path = repoPath, branch = branch)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Switched to '${resp.branch}'.") }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Branch switch failed.") }
            }
        }
    }

    fun addWorktree(name: String, branch: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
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
                        bannerMessage = "Added worktree '${created.branch}' at ${created.path}.",
                    )
                }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Worktree creation failed.") }
            }
        }
    }

    fun removeWorktree(worktreePath: String) {
        val machine = currentMachine ?: return
        val repoPath = _state.value.currentPath
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                restClient.removeGitWorktree(machine, path = repoPath, worktreePath = worktreePath)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Removed worktree.") }
                refreshGitState(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Worktree removal failed.") }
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
            _state.update(epoch) { it.copy(isLoading = true, errorMessage = null, browsersUnavailableReason = null) }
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
                        errorMessage = null,
                    )
                }
            } else {
                _state.update(epoch) {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (silent) it.errorMessage else (err.message ?: "Failed to load browser sessions."),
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                restClient.closeBrowserSession(machine = machine, sessionId = sessionId)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        browserSessions = it.browserSessions.filterNot { s -> s.sessionId == sessionId },
                        bannerMessage = "Closed browser session '$sessionId'.",
                    )
                }
                refreshBrowserSessions(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.message ?: "Could not close browser session.",
                    )
                }
            }
        }
    }

    private suspend fun refreshSubagents(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) _state.update(epoch) { it.copy(isLoading = true, errorMessage = null) }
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
                    errorMessage = if (silent) it.errorMessage else (err.message ?: "Failed to load subagents."),
                )
            }
        }
    }

    fun tailSubagent(sessionId: String, subagentId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not tail subagent.") }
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                        bannerMessage = "Steer ${result.status} for ${result.subagentId}.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not steer subagent.") }
            }
        }
    }

    fun interruptSubagent(sessionId: String, subagentId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                        bannerMessage = if (res.found) "Interrupted $subagentId." else "Subagent already finished.",
                    )
                }
                refreshSubagents(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Interrupt failed.") }
            }
        }
    }

    fun toggleDelegationPaused() {
        val machine = currentMachine ?: return
        val nextPaused = !(_state.value.delegationStatus?.paused ?: false)
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                        bannerMessage = if (res.paused) "Paused new delegations." else "Resumed delegations.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not toggle delegation.") }
            }
        }
    }

    private suspend fun refreshProcesses(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) _state.update(epoch) { it.copy(isLoading = true, errorMessage = null) }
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
                    errorMessage = if (silent) it.errorMessage else (err.message ?: "Failed to load processes."),
                )
            }
        }
    }

    fun killBackgroundProcess(sessionId: String, processId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                        bannerMessage = "Process $processId: ${res.status}.",
                    )
                }
                refreshProcesses(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Kill process failed.") }
            }
        }
    }

    private suspend fun refreshMemory(machine: MachineEntity, silent: Boolean = false) {
        val epoch = coordinateEpoch.get()
        if (!silent) _state.update(epoch) { it.copy(isLoading = true, errorMessage = null) }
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
                    errorMessage = err.message ?: "Failed to load memory & learning graph.",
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val resp = restClient.selectMemoryProvider(machine, profile, provider)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Memory provider set to '${resp.active}'.") }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Provider switch failed.") }
            }
        }
    }

    fun openLearningNode(nodeId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val node = restClient.readLearningNode(machine, nodeId = nodeId, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, openedLearningNode = node) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not load node.") }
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.updateLearningNode(machine, nodeId = nodeId, content = content, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        openedLearningNode = it.openedLearningNode?.copy(content = content),
                        bannerMessage = "Updated memory entry.",
                    )
                }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Save failed.") }
            }
        }
    }

    fun deleteLearningNode(nodeId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.deleteLearningNode(machine, nodeId = nodeId, profile = profile)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        openedLearningNode = null,
                        bannerMessage = "Removed learning node.",
                    )
                }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Delete failed.") }
            }
        }
    }

    fun toggleCuratorPaused() {
        val machine = currentMachine ?: return
        val nextPaused = !(_state.value.curatorStatus?.paused ?: false)
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = restClient.setCuratorPaused(machine, profile, nextPaused)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        curatorStatus = it.curatorStatus?.copy(paused = res.paused),
                        bannerMessage = if (res.paused) "Paused memory curator." else "Resumed memory curator.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Curator update failed.") }
            }
        }
    }

    fun runCuratorNow() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val started = restClient.runCuratorNow(machine, profile)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Started memory curator.") }
                startPollingAction(machine, started.name.ifBlank { "curator-run" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Curator run failed.") }
            }
        }
    }

    fun resetMemoryStore(target: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val res = restClient.resetMemoryStore(machine, profile, target)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Reset memory: ${res.deleted.joinToString().ifBlank { target }}.",
                    )
                }
                refreshMemory(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Memory reset failed.") }
            }
        }
    }

    // ── Pillar 4C: Schema-Driven Config, Raw YAML & `.env` Secrets ───────────────────────────────

    private suspend fun refreshConfigSubmode(machine: MachineEntity) {
        val epoch = coordinateEpoch.get()
        val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
        _state.update(epoch) { it.copy(isLoading = true, errorMessage = null) }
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
                            selectedConfigCategory = it.selectedConfigCategory?.takeIf { c ->
                                c == APP_ANDROID16_CATEGORY_KEY ||
                                    c == APP_CHAT_SETTINGS_CATEGORY_KEY ||
                                    c == APP_NOTIFICATIONS_CATEGORY_KEY ||
                                    c == APP_ABOUT_CATEGORY_KEY ||
                                    c in categories
                            },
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
                    errorMessage = err.message ?: "Failed to load host configuration.",
                )
            }
        }
    }

    fun selectConfigCategory(category: String?) {
        _state.update { it.copy(selectedConfigCategory = category) }
        if (category == APP_NOTIFICATIONS_CATEGORY_KEY) {
            refreshNotificationRoutines()
        }
    }

    fun applySystemReliabilityAction(action: SystemReliabilityAction) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            when (action) {
                is SystemReliabilityAction.SetKeepTeammateAlertsLive -> {
                    if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
                        runCatching { preferencesRepository?.setKeepTeammateAlertsLiveEnabled(false) }
                        appContext?.let { HyloTeammateKeepAliveService.stop(it) }
                        _state.update(epoch) {
                            it.copy(
                                errorMessage = if (action.enabled) {
                                    "Persistent keep-alive service is not available in the Google Play build. Periodic background sync remains active."
                                } else {
                                    null
                                },
                            )
                        }
                        return@launch
                    }
                    runCatching { preferencesRepository?.setKeepTeammateAlertsLiveEnabled(action.enabled) }
                    val ctx = appContext ?: return@launch
                    if (action.enabled) {
                        val started = startKeepAliveService(ctx)
                        if (started) {
                            _state.update(epoch) { it.copy(errorMessage = null) }
                        } else {
                            runCatching { preferencesRepository?.setKeepTeammateAlertsLiveEnabled(false) }
                            _state.update(epoch) {
                                it.copy(
                                    errorMessage = "Could not start keep-alive service. Check Android background or notification restrictions.",
                                )
                            }
                        }
                    } else {
                        HyloTeammateKeepAliveService.stop(ctx)
                        _state.update(epoch) { it.copy(errorMessage = null) }
                    }
                }

                is SystemReliabilityAction.SetBackgroundPeriodicSyncEnabled -> {
                    runCatching { preferencesRepository?.setBackgroundPeriodicSyncEnabled(action.enabled) }
                    val ctx = appContext ?: return@launch
                    runCatching { HyloBackgroundSyncScheduler.reconcile(ctx, action.enabled) }
                }
            }
        }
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val nestedPatch = buildNestedJsonObject(dotKey.split('.'), value)
                restClient.updateGatewayConfig(machine, profile = profile, partialConfig = nestedPatch)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Saved '$dotKey'.") }
                refreshConfigSubmode(machine)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not update config.") }
            }
        }
    }

    fun saveRawConfigYaml(yamlText: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.updateRawConfigYaml(machine, profile = profile, yamlText = yamlText)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        rawConfigYaml = yamlText,
                        bannerMessage = "Saved raw config.yaml.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Invalid YAML or write failed.") }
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
            _state.update { it.copy(errorMessage = "Environment variable name is required.") }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.setEnvVar(machine, profile = profile, key = trimmedKey, value = value)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        revealedEnvValues = it.revealedEnvValues - trimmedKey,
                        bannerMessage = "Saved secret '$trimmedKey'.",
                    )
                }
                refreshConfigSubmode(machine)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not save secret.") }
            }
        }
    }

    fun deleteEnvSecret(key: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.deleteEnvVar(machine, profile = profile, key = key)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        revealedEnvValues = it.revealedEnvValues - key,
                        bannerMessage = "Removed '$key'.",
                    )
                }
                refreshConfigSubmode(machine)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not remove secret.") }
            }
        }
    }

    fun revealEnvSecret(key: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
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
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Reveal failed.") }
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
        _state.update(epoch) { it.copy(isLoading = true, errorMessage = null) }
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
                    errorMessage = err.message ?: "Failed to load ops data.",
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
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val started = restClient.runHostDoctor(machine, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Running Hermes Doctor…") }
                startPollingAction(machine, started.name.ifBlank { "doctor" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Doctor launch failed.") }
            }
        }
    }

    fun runSecurityAudit() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val started = restClient.runHostSecurityAudit(machine, profile = profile)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Running Security Audit…") }
                startPollingAction(machine, started.name.ifBlank { "security-audit" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Security audit launch failed.") }
            }
        }
    }

    fun forceCheckHermesUpdate() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val check = restClient.checkHermesUpdate(machine, profile = profile, force = true)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        updateCheck = check,
                        bannerMessage = if (check.updateAvailable) {
                            "Update available (${check.behind ?: 1} behind)."
                        } else {
                            "Hermes ${check.currentVersion} is up to date."
                        },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Update check failed.") }
            }
        }
    }

    fun applyHermesUpdate() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val started = restClient.startHermesUpdate(machine)
                if (!started.ok) {
                    _state.update(epoch) {
                        it.copy(
                            isBusy = false,
                            errorMessage = started.message ?: started.error ?: "Update could not start.",
                        )
                    }
                    return@launch
                }
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Hermes update started.") }
                startPollingAction(machine, started.name.ifBlank { "hermes-update" })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Update failed to start.") }
            }
        }
    }

    fun cancelHermesUpdate() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                restClient.cancelHermesUpdate(machine)
                _state.update(epoch) { it.copy(isBusy = false, bannerMessage = "Cancelled update.") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Could not cancel update.") }
            }
        }
    }

    fun selectUpdateChannel(channel: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            _state.update(epoch) { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val check = restClient.selectHermesUpdateChannel(machine, profile = profile, channel = channel)
                _state.update(epoch) {
                    it.copy(
                        isBusy = false,
                        updateCheck = check,
                        bannerMessage = "Switched update channel to '$channel'.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update(epoch) { it.copy(isBusy = false, errorMessage = err.message ?: "Channel switch failed.") }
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
                                    errorMessage = lastError.message ?: "Lost connection while polling $actionName.",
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
                    bannerMessage = current.bannerMessage
                        ?: "Background action '$actionName' is still running. Check logs for status.",
                )
            }
        }
    }

    override fun onCleared() {
        actionPollJob?.cancel()
        subagentRefreshJob?.cancel()
        processRefreshJob?.cancel()
        logRefreshJob?.cancel()
        sectionRefreshJob?.cancel()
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
