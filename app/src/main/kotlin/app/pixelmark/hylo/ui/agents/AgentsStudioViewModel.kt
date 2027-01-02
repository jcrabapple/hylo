package app.pixelmark.hylo.ui.agents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.addCredentialPoolEntry
import app.pixelmark.hylo.core.network.cancelGatewayOAuthSession
import app.pixelmark.hylo.core.network.cancelMcpOAuthFlow
import app.pixelmark.hylo.core.network.compileApprovalRules
import app.pixelmark.hylo.core.network.createApprovalRule
import app.pixelmark.hylo.core.network.createMcpServer
import app.pixelmark.hylo.core.network.createProfile
import app.pixelmark.hylo.core.network.createSkill
import app.pixelmark.hylo.core.network.deleteApprovalRule
import app.pixelmark.hylo.core.network.deleteCredentialPoolEntry
import app.pixelmark.hylo.core.network.deleteMcpServer
import app.pixelmark.hylo.core.network.deleteProfile
import app.pixelmark.hylo.core.network.disconnectGatewayOAuthProvider
import app.pixelmark.hylo.core.network.exportProfile
import app.pixelmark.hylo.core.network.getAuxiliaryModels
import app.pixelmark.hylo.core.network.getBackgroundActionStatus
import app.pixelmark.hylo.core.network.getCredentialPool
import app.pixelmark.hylo.core.network.getGatewayConfig
import app.pixelmark.hylo.core.network.getMoaConfig
import app.pixelmark.hylo.core.network.getModelInfo
import app.pixelmark.hylo.core.network.getModelOptions
import app.pixelmark.hylo.core.network.getPluginsHub
import app.pixelmark.hylo.core.network.getProfileSoul
import app.pixelmark.hylo.core.network.getSkillContent
import app.pixelmark.hylo.core.network.getSkillHubOfficial
import app.pixelmark.hylo.core.network.getSkillHubUpdates
import app.pixelmark.hylo.core.network.importProfile
import app.pixelmark.hylo.core.network.installHubSkill
import app.pixelmark.hylo.core.network.listApprovalRules
import app.pixelmark.hylo.core.network.listGatewayOAuthProviders
import app.pixelmark.hylo.core.network.listInstalledSkills
import app.pixelmark.hylo.core.network.listMcpServers
import app.pixelmark.hylo.core.network.listToolsets
import app.pixelmark.hylo.core.network.pollGatewayOAuthSession
import app.pixelmark.hylo.core.network.pollMcpOAuthFlow
import app.pixelmark.hylo.core.network.renameProfile
import app.pixelmark.hylo.core.network.searchSkillHub
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.network.setActiveProfileOnHost
import app.pixelmark.hylo.core.network.setAgentPluginEnabledRest
import app.pixelmark.hylo.core.network.setModelAssignment
import app.pixelmark.hylo.core.network.simulateApprovalRule
import app.pixelmark.hylo.core.network.startGatewayOAuthLogin
import app.pixelmark.hylo.core.network.startMcpOAuthFlow
import app.pixelmark.hylo.core.network.testMcpServer
import app.pixelmark.hylo.core.network.toggleMcpServer
import app.pixelmark.hylo.core.network.toggleSkill
import app.pixelmark.hylo.core.network.toggleToolset
import app.pixelmark.hylo.core.network.uninstallHubSkill
import app.pixelmark.hylo.core.network.updateApprovalRule
import app.pixelmark.hylo.core.network.updateGatewayConfig
import app.pixelmark.hylo.core.network.updateHubSkills
import app.pixelmark.hylo.core.network.updateMoaConfig
import app.pixelmark.hylo.core.network.updateProfileDescription
import app.pixelmark.hylo.core.network.updateProfileModel
import app.pixelmark.hylo.core.network.updateProfileSoul
import app.pixelmark.hylo.core.network.updateSkillContent
import app.pixelmark.hylo.core.network.lockSkill
import app.pixelmark.hylo.core.protocol.AgentPluginHubItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleSimulateRequest
import app.pixelmark.hylo.core.protocol.AuxiliaryTaskSlot
import app.pixelmark.hylo.core.protocol.CredentialPoolAddRequest
import app.pixelmark.hylo.core.protocol.CredentialPoolProvider
import app.pixelmark.hylo.core.protocol.DEFAULT_TIER0_PROTECTED_FLOOR
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GatewayOAuthProvidersListResponse
import app.pixelmark.hylo.core.protocol.GroupsApproveParams
import app.pixelmark.hylo.core.protocol.GroupsApproveResult
import app.pixelmark.hylo.core.protocol.GroupsContextParams
import app.pixelmark.hylo.core.protocol.GroupsContextResult
import app.pixelmark.hylo.core.protocol.GroupsContinueParams
import app.pixelmark.hylo.core.protocol.GroupsCreateParams
import app.pixelmark.hylo.core.protocol.GroupsCreateResult
import app.pixelmark.hylo.core.protocol.GroupsDisbandParams
import app.pixelmark.hylo.core.protocol.GroupsDiscardParams
import app.pixelmark.hylo.core.protocol.GroupsListParams
import app.pixelmark.hylo.core.protocol.GroupsListResult
import app.pixelmark.hylo.core.protocol.GroupsLogParams
import app.pixelmark.hylo.core.protocol.GroupsLogResult
import app.pixelmark.hylo.core.protocol.GroupsMembersUpdateParams
import app.pixelmark.hylo.core.protocol.GroupsRetryParams
import app.pixelmark.hylo.core.protocol.GroupsSendParams
import app.pixelmark.hylo.core.protocol.GroupsSendPayload
import app.pixelmark.hylo.core.protocol.GroupsSendResult
import app.pixelmark.hylo.core.protocol.GroupsStateParams
import app.pixelmark.hylo.core.protocol.GroupsStateResult
import app.pixelmark.hylo.core.protocol.GroupsStopParams
import app.pixelmark.hylo.core.protocol.GroupsStopResult
import app.pixelmark.hylo.core.protocol.InstalledSkillItem
import app.pixelmark.hylo.core.protocol.McpOAuthFlowSnapshot
import app.pixelmark.hylo.core.protocol.McpServerCreateRequest
import app.pixelmark.hylo.core.protocol.McpServersStatusParams
import app.pixelmark.hylo.core.protocol.McpServersStatusResult
import app.pixelmark.hylo.core.protocol.MoaConfigResponse
import app.pixelmark.hylo.core.protocol.MoaConfigUpdateRequest
import app.pixelmark.hylo.core.protocol.MoaModelSlot
import app.pixelmark.hylo.core.protocol.ModelInfoResponse
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ModelOptionsParams
import app.pixelmark.hylo.core.protocol.ModelOptionsResult
import app.pixelmark.hylo.core.protocol.ModelSetRequest
import app.pixelmark.hylo.core.protocol.PluginsManageParams
import app.pixelmark.hylo.core.protocol.PluginsManageResult
import app.pixelmark.hylo.core.protocol.ProfileCanonicalSession
import app.pixelmark.hylo.core.protocol.ProfileCreateRequest
import app.pixelmark.hylo.core.protocol.ProfilesListParams
import app.pixelmark.hylo.core.protocol.ProfilesListResult
import app.pixelmark.hylo.core.protocol.ReloadMcpParams
import app.pixelmark.hylo.core.protocol.ReloadMcpResult
import app.pixelmark.hylo.core.protocol.RoomContext
import app.pixelmark.hylo.core.protocol.RoomDescriptor
import app.pixelmark.hylo.core.protocol.RoomDriverStatus
import app.pixelmark.hylo.core.protocol.RoomEvent
import app.pixelmark.hylo.core.protocol.RoomMemberInput
import app.pixelmark.hylo.core.protocol.RoomPendingAction
import app.pixelmark.hylo.core.protocol.SkillHubMeta
import app.pixelmark.hylo.core.protocol.SkillHubUpdateEntry
import app.pixelmark.hylo.core.protocol.ToolsetSummaryItem
import app.pixelmark.hylo.core.protocol.UsageBarsParams
import app.pixelmark.hylo.core.protocol.UsageBarsResult
import app.pixelmark.hylo.core.protocol.decodeNousJwtClaims
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.ui.chat.CanonicalTeammateCoordinator
import app.pixelmark.hylo.ui.chat.PinnedBoardsManager
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import app.pixelmark.hylo.ui.common.HubNotice
import app.pixelmark.hylo.ui.common.HubRecoveryAction
import app.pixelmark.hylo.core.genui.state.toGenUiGatewayTarget
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

private suspend inline fun <T> runCatchingNonCancellation(
    crossinline block: suspend () -> T,
): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (err: Throwable) {
    Result.failure(err)
}

private data class StudioWorkingState(
    val selectedTab: AgentsStudioTab = AgentsStudioTab.AGENTS,
    val selectedCapabilitiesSubTab: CapabilitiesSubTab = CapabilitiesSubTab.SKILLS,
    val canonicalSessionsByProfile: Map<String, ProfileCanonicalSession> = emptyMap(),
    val isLoadingProfiles: Boolean = false,
    val isMutatingProfile: Boolean = false,
    val soulEditor: SoulEditorState? = null,
    val guardrailsEditor: GuardrailsEditorState? = null,
    val lastExportedArchivePath: String? = null,

    val rooms: List<RoomDescriptor> = emptyList(),
    val isLoadingRooms: Boolean = false,
    val isMutatingRoom: Boolean = false,
    val activeRoom: RoomDescriptor? = null,
    val activeRoomDriverStatus: RoomDriverStatus? = null,
    val activeRoomContext: RoomContext? = null,
    val activeRoomEvents: List<RoomEvent> = emptyList(),
    val activeRoomCursor: Long = 0L,
    val activeRoomThreadId: String = "main",
    val roomDraftText: String = "",
    val isSendingRoomMessage: Boolean = false,

    val isLoadingModels: Boolean = false,
    val isSavingModels: Boolean = false,
    val modelProviders: List<ModelOptionProvider> = emptyList(),
    val activeModelId: String = "",
    val activeProviderSlug: String = "",
    val modelInfo: ModelInfoResponse? = null,
    val auxiliaryTasks: List<AuxiliaryTaskSlot> = emptyList(),
    val moaConfig: MoaConfigResponse? = null,
    val moaLoadFailed: Boolean = false,
    val fallbackProviders: List<FallbackProviderEntry> = emptyList(),
    val fallbacksLoadFailed: Boolean = false,
    val credentialPool: List<CredentialPoolProvider> = emptyList(),
    val usageBars: UsageBarsResult? = null,
    val quotaRings: List<QuotaRingMetric> = emptyList(),
    val pendingModelConfirm: PendingRoutingModelConfirm? = null,
    val nousGatewayAccount: NousGatewayAccountState = NousGatewayAccountState(),

    val isLoadingSkills: Boolean = false,
    val installedSkills: List<InstalledSkillItem> = emptyList(),
    val featuredHubSkills: List<SkillHubMeta> = emptyList(),
    val skillHubSearchQuery: String = "",
    val skillHubSearchResults: List<SkillHubMeta> = emptyList(),
    val isSearchingSkillHub: Boolean = false,
    val availableSkillUpdates: List<SkillHubUpdateEntry> = emptyList(),
    val skillEditor: SkillEditorState? = null,
    val activeBackgroundActionLabel: String? = null,

    val isLoadingToolsets: Boolean = false,
    val toolsets: List<ToolsetSummaryItem> = emptyList(),

    val isLoadingPlugins: Boolean = false,
    val plugins: List<AgentPluginHubItem> = emptyList(),

    val isLoadingMcp: Boolean = false,
    val mcpServers: List<MergedMcpServerEntry> = emptyList(),
    val activeMcpOAuthFlow: McpOAuthFlowSnapshot? = null,
    val isReloadingMcp: Boolean = false,

    val notice: HubNotice? = null,
    val isPinnedBoardRefreshing: Boolean = false,
    val livingBoardExpandProfile: String? = null,
    val livingBoardExpandToken: Int = 0,
)

private class StudioCredentialVaultHolder(val vault: CredentialVault?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AgentsStudioViewModel private constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val restClient: HermesGatewayRestClient,
    private val gatewaySessionEngine: GatewaySessionEngine,
    vaultHolder: StudioCredentialVaultHolder,
    private val pinnedBoardsManager: PinnedBoardsManager?,
    private val sessionSummaryDao: SessionSummaryDao?,
) : ViewModel() {

    private val credentialVault: CredentialVault? = vaultHolder.vault

    @Inject
    constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        credentialVault: CredentialVault,
        pinnedBoardsManager: PinnedBoardsManager,
        sessionSummaryDao: SessionSummaryDao,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        vaultHolder = StudioCredentialVaultHolder(credentialVault),
        pinnedBoardsManager = pinnedBoardsManager,
        sessionSummaryDao = sessionSummaryDao,
    )

    internal constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        pinnedBoardsManager: PinnedBoardsManager? = null,
        sessionSummaryDao: SessionSummaryDao? = null,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        vaultHolder = StudioCredentialVaultHolder(null),
        pinnedBoardsManager = pinnedBoardsManager,
        sessionSummaryDao = sessionSummaryDao,
    )

    private val working = MutableStateFlow(StudioWorkingState())
    private val teammateCoordinator = if (sessionSummaryDao != null) {
        CanonicalTeammateCoordinator(
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            gatewaySessionEngine = gatewaySessionEngine,
            sessionSummaryDao = sessionSummaryDao,
        )
    } else {
        CanonicalTeammateCoordinator(
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            gatewaySessionEngine = gatewaySessionEngine,
        )
    }
    private val currentPrimaryMachine = AtomicReference<MachineEntity?>(null)
    private var mcpOAuthPollJob: Job? = null
    private var nousGatewayLoginJob: Job? = null
    private var bgActionPollJob: Job? = null
    private var profilesRefreshJob: Job? = null
    private var roomsRefreshJob: Job? = null
    private var roomOpenJob: Job? = null
    private var roomIncrementalJob: Job? = null
    private var modelsRefreshJob: Job? = null
    private var pickerUsageJob: Job? = null
    private var skillsRefreshJob: Job? = null
    private var skillSearchJob: Job? = null
    private var toolsetsRefreshJob: Job? = null
    private var pluginsRefreshJob: Job? = null
    private var mcpRefreshJob: Job? = null
    private var guardrailsRefreshJob: Job? = null
    private val pinnedBoardRefreshLock = Any()
    private var pinnedBoardRefreshJob: Job? = null
    private val coordinateEpoch = AtomicLong(0L)

    private fun nextCoordinateEpoch(): Long = coordinateEpoch.incrementAndGet()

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

    private fun cancelMachineScopedJobs() {
        mcpOAuthPollJob?.cancel()
        nousGatewayLoginJob?.cancel()
        bgActionPollJob?.cancel()
        profilesRefreshJob?.cancel()
        roomsRefreshJob?.cancel()
        roomOpenJob?.cancel()
        roomIncrementalJob?.cancel()
        modelsRefreshJob?.cancel()
        pickerUsageJob?.cancel()
        skillsRefreshJob?.cancel()
        skillSearchJob?.cancel()
        toolsetsRefreshJob?.cancel()
        pluginsRefreshJob?.cancel()
        mcpRefreshJob?.cancel()
        guardrailsRefreshJob?.cancel()
        synchronized(pinnedBoardRefreshLock) {
            pinnedBoardRefreshJob?.cancel()
            pinnedBoardRefreshJob = null
        }
    }

    private val primaryMachineFlow = machineDao.observePrimaryMachine()

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    val uiState: StateFlow<AgentsStudioUiState> = combine(
        primaryMachineFlow,
        profilesFlow,
        working,
    ) { machine, profiles, work ->
        val activeProfileName = machine?.activeProfileName
            ?.takeIf { it.isNotBlank() }
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val activeEntity = profiles.firstOrNull { it.profileName == activeProfileName }
            ?: profiles.firstOrNull()
        val displayName = activeEntity?.displayLabel()
            ?: AgentProfileEntity.formatDefaultProfileDisplayName(activeProfileName)
        val shapeId = AgentShapeId.fromIdOrDefault(
            activeEntity?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(activeProfileName),
        )

        AgentsStudioUiState(
            machineId = machine?.machineId.orEmpty(),
            machineDisplayName = machine?.displayName ?: "Hermes host",
            activeProfileName = activeProfileName,
            activeAgentDisplayName = displayName,
            activeAgentShapeId = shapeId,
            profiles = profiles,
            canonicalSessionsByProfile = work.canonicalSessionsByProfile,
            selectedTab = work.selectedTab,
            selectedCapabilitiesSubTab = work.selectedCapabilitiesSubTab,
            isLoadingProfiles = work.isLoadingProfiles,
            isMutatingProfile = work.isMutatingProfile,
            soulEditor = work.soulEditor,
            guardrailsEditor = work.guardrailsEditor,
            lastExportedArchivePath = work.lastExportedArchivePath,
            rooms = work.rooms,
            isLoadingRooms = work.isLoadingRooms,
            isMutatingRoom = work.isMutatingRoom,
            activeRoom = work.activeRoom,
            activeRoomDriverStatus = work.activeRoomDriverStatus,
            activeRoomContext = work.activeRoomContext,
            activeRoomEvents = work.activeRoomEvents,
            activeRoomCursor = work.activeRoomCursor,
            activeRoomThreadId = work.activeRoomThreadId,
            roomDraftText = work.roomDraftText,
            isSendingRoomMessage = work.isSendingRoomMessage,
            isLoadingModels = work.isLoadingModels,
            isSavingModels = work.isSavingModels,
            modelProviders = work.modelProviders,
            activeModelId = work.activeModelId.ifBlank { activeEntity?.modelName.orEmpty() },
            activeProviderSlug = work.activeProviderSlug.ifBlank { activeEntity?.providerName.orEmpty() },
            modelInfo = work.modelInfo,
            auxiliaryTasks = work.auxiliaryTasks,
            moaConfig = work.moaConfig,
            fallbackProviders = work.fallbackProviders,
            credentialPool = work.credentialPool,
            usageBars = work.usageBars,
            quotaRings = work.quotaRings,
            pendingModelConfirm = work.pendingModelConfirm,
            nousGatewayAccount = work.nousGatewayAccount,
            isLoadingSkills = work.isLoadingSkills,
            installedSkills = work.installedSkills,
            featuredHubSkills = work.featuredHubSkills,
            skillHubSearchQuery = work.skillHubSearchQuery,
            skillHubSearchResults = work.skillHubSearchResults,
            isSearchingSkillHub = work.isSearchingSkillHub,
            availableSkillUpdates = work.availableSkillUpdates,
            skillEditor = work.skillEditor,
            activeBackgroundActionLabel = work.activeBackgroundActionLabel,
            isLoadingToolsets = work.isLoadingToolsets,
            toolsets = work.toolsets,
            isLoadingPlugins = work.isLoadingPlugins,
            plugins = work.plugins,
            isLoadingMcp = work.isLoadingMcp,
            mcpServers = work.mcpServers,
            activeMcpOAuthFlow = work.activeMcpOAuthFlow,
            isReloadingMcp = work.isReloadingMcp,
            notice = work.notice,
            pinnedBoardTarget = machine?.toGenUiGatewayTarget(profileOverride = activeProfileName),
            isPinnedBoardRefreshing = work.isPinnedBoardRefreshing,
            livingBoardExpandProfile = work.livingBoardExpandProfile,
            livingBoardExpandToken = work.livingBoardExpandToken,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AgentsStudioUiState(),
    )

    init {
        viewModelScope.launch {
            var previousCoords: Pair<String, String>? = null
            primaryMachineFlow
                .distinctUntilChanged { a, b ->
                    a?.machineId == b?.machineId &&
                        a?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME } ==
                        b?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                }
                .collect { machine ->
                    currentPrimaryMachine.set(machine)
                    val nextCoords = machine?.let { it.machineId to activeProfileSlug(it) }
                    if (previousCoords != null && previousCoords != nextCoords) {
                        nextCoordinateEpoch()
                        cancelMachineScopedJobs()
                        working.update { prev ->
                            StudioWorkingState(
                                selectedTab = prev.selectedTab,
                                selectedCapabilitiesSubTab = prev.selectedCapabilitiesSubTab,
                                // A deep-linked `Living Board` expand request can race the profile switch.
                                livingBoardExpandProfile = prev.livingBoardExpandProfile,
                                livingBoardExpandToken = prev.livingBoardExpandToken,
                            )
                        }
                    }
                    previousCoords = nextCoords
                    if (machine != null) {
                        refreshVisibleTab()
                    }
                }
        }

        // Re-sync live WS-backed data (canonical Bot Chat, Rooms, Quotas, MCP live status) once connected.
        viewModelScope.launch {
            gatewaySessionEngine.connectionState
                .map { status -> (status as? ConnectionStatus.Connected)?.machineId }
                .distinctUntilChanged()
                .collect { connectedMachineId ->
                    if (!connectedMachineId.isNullOrBlank()) {
                        refreshVisibleTab()
                        if (working.value.selectedTab == AgentsStudioTab.ROOMS &&
                            working.value.activeRoom != null
                        ) {
                            refreshActiveRoomIncremental()
                        }
                    }
                }
        }

        // Listen for `groups.changed` WS push events to incrementally refresh open Group Rooms.
        viewModelScope.launch {
            gatewaySessionEngine.controlEvents.collect { envelope ->
                val evt = envelope.event
                refreshPinnedBoardIfEventTouchesActiveProfile(evt)
                if (evt is GatewayEvent.GroupsChanged &&
                    working.value.selectedTab == AgentsStudioTab.ROOMS
                ) {
                    val activeRoomId = working.value.activeRoom?.roomId
                    val touched = evt.payload.roomIds
                    if (activeRoomId != null && (touched == null || activeRoomId in touched)) {
                        refreshActiveRoomIncremental()
                    } else {
                        refreshRooms()
                    }
                }
            }
        }
    }

    fun selectTab(tab: AgentsStudioTab) {
        nextCoordinateEpoch()
        working.update { it.copy(selectedTab = tab, notice = null) }
        refreshTab(tab)
    }

    // ── Phase 5: pinned Living Board in `ActiveAgentHeroCard` (`P5-D2`) ────────────────────────

    /** Deep link `OpenLivingBoard(isTodayBoard = false)`: expand the hero card's `Living Board` drawer. */
    fun requestExpandLivingBoard(profileName: String) {
        working.update {
            it.copy(
                livingBoardExpandProfile = profileName,
                livingBoardExpandToken = it.livingBoardExpandToken + 1,
            )
        }
    }

    /** Refreshes [profile]'s pinned board in place; never clears a `Ready` state. */
    fun refreshPinnedBoard(profile: AgentProfileEntity) {
        val manager = pinnedBoardsManager ?: return
        val boardId = profile.pinnedBoardId?.takeIf { it.isNotBlank() } ?: return
        val machine = currentPrimaryMachine.get() ?: return
        val target = machine.toGenUiGatewayTarget(profileOverride = profile.profileName)
        synchronized(pinnedBoardRefreshLock) {
            if (pinnedBoardRefreshJob?.isActive == true) return
            working.update { it.copy(isPinnedBoardRefreshing = true) }
            pinnedBoardRefreshJob = viewModelScope.launch {
                val epoch = coordinateEpoch.get()
                try {
                    manager.refreshPinnedBoard(target, boardId, profile.profileName)
                } finally {
                    synchronized(pinnedBoardRefreshLock) {
                        pinnedBoardRefreshJob = null
                        working.update(epoch) { it.copy(isPinnedBoardRefreshing = false) }
                    }
                }
            }
        }
    }

    fun onPinnedBoardLoaded(profile: AgentProfileEntity) {
        val manager = pinnedBoardsManager ?: return
        val boardId = profile.pinnedBoardId?.takeIf { it.isNotBlank() } ?: return
        val machine = currentPrimaryMachine.get() ?: return
        viewModelScope.launch {
            manager.onPinnedBoardLoaded(
                target = machine.toGenUiGatewayTarget(profileOverride = profile.profileName),
                blockId = boardId,
                profileName = profile.profileName,
            )
        }
    }

    fun unpinProfileBoard(profile: AgentProfileEntity) {
        val manager = pinnedBoardsManager ?: return
        val machineId = currentPrimaryMachine.get()?.machineId ?: profile.machineId
        viewModelScope.launch { manager.unpinFromTeammate(machineId, profile.profileName) }
    }

    private fun refreshPinnedBoardIfEventTouchesActiveProfile(event: GatewayEvent) {
        if (pinnedBoardsManager == null) return
        val machine = currentPrimaryMachine.get() ?: return
        val activeName = machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        if (!PinnedBoardsManager.eventTouchesProfile(event, activeName)) return
        viewModelScope.launch {
            val profile = agentProfileDao.getProfile(machine.machineId, activeName) ?: return@launch
            if (!profile.pinnedBoardId.isNullOrBlank()) refreshPinnedBoard(profile)
        }
    }

    fun selectCapabilitiesSubTab(subTab: CapabilitiesSubTab) {
        nextCoordinateEpoch()
        working.update { it.copy(selectedCapabilitiesSubTab = subTab, notice = null) }
        refreshCapabilitiesSubTab(subTab)
    }

    fun dismissNotice() {
        working.update { it.copy(notice = null) }
    }

    fun refreshVisibleTab() {
        refreshTab(working.value.selectedTab)
    }

    private fun refreshTab(tab: AgentsStudioTab) {
        when (tab) {
            AgentsStudioTab.AGENTS -> refreshProfiles()
            AgentsStudioTab.ROOMS -> refreshRooms()
            AgentsStudioTab.MODELS -> refreshModelRouting(forceModelRefresh = false)
            AgentsStudioTab.CAPABILITIES -> refreshCapabilitiesSubTab(working.value.selectedCapabilitiesSubTab)
        }
    }

    // ── Pillar 1: Agents / Profiles CRUD, SOUL.md, Identity, Export/Import & Bot Chat ───────────

    fun refreshProfiles() {
        profilesRefreshJob?.cancel()
        profilesRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val expectedCoords = machine.machineId to activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingProfiles = true) }
            try {
                val listed = if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                    runCatchingNonCancellation {
                        gatewaySessionEngine.sendRpc<ProfilesListParams, ProfilesListResult>(
                            machineId = machine.machineId,
                            method = GatewayMethods.PROFILES_LIST,
                            params = ProfilesListParams(includeSessions = true),
                        )
                    }.getOrElse {
                        restClient.listProfiles(
                            machineId = machine.machineId,
                            baseUrl = machine.baseUrl,
                            allowPrivateCleartext = machine.allowPrivateCleartext,
                        )
                    }
                } else {
                    restClient.listProfiles(
                        machineId = machine.machineId,
                        baseUrl = machine.baseUrl,
                        allowPrivateCleartext = machine.allowPrivateCleartext,
                    )
                }
                if (!matchesActiveMachine(expectedCoords.first)) return@launch
                if (listed.profiles.isNotEmpty()) {
                    agentProfileDao.syncDescriptorsForMachine(
                        machineId = machine.machineId,
                        descriptors = listed.profiles,
                    )
                }
                val canonicalByProfile = listed.profiles
                    .mapNotNull { desc -> desc.canonicalSession?.let { desc.name to it } }
                    .toMap()
                working.update(epoch) {
                    if (!matchesActiveMachine(expectedCoords.first)) return@update it
                    it.copy(
                        isLoadingProfiles = false,
                        canonicalSessionsByProfile = canonicalByProfile,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveMachine(expectedCoords.first)) return@update it
                    it.copy(
                        isLoadingProfiles = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to refresh agents.",
                            retryAction = ::refreshProfiles,
                        ),
                    )
                }
            }
        }
    }

    fun createAgent(
        name: String,
        description: String = "",
        soul: String = "",
        cloneFrom: String? = null,
        provider: String? = null,
        model: String? = null,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true, notice = null) }
            try {
                val res = restClient.createProfile(
                    machine = machine,
                    request = ProfileCreateRequest(
                        name = cleanName,
                        description = description.trim().takeIf { it.isNotEmpty() },
                        soul = soul.trim().takeIf { it.isNotEmpty() },
                        cloneFrom = cloneFrom?.trim()?.takeIf { it.isNotEmpty() },
                        provider = provider?.trim()?.takeIf { it.isNotEmpty() },
                        model = model?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
                refreshProfiles()
                val createdName = res.name.ifBlank { cleanName }
                val warningTail = res.warnings.firstOrNull()?.let { " ($it)" }.orEmpty()
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = HubNotice.info("Created agent @$createdName$warningTail"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to create agent.",
                            retryAction = {
                                createAgent(
                                    name = name,
                                    description = description,
                                    soul = soul,
                                    cloneFrom = cloneFrom,
                                    provider = provider,
                                    model = model,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    fun renameAgent(
        profileName: String,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (profileName.isBlank() || trimmed.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true, notice = null) }
            try {
                val res = restClient.renameProfile(machine, profileName, trimmed)
                val updatedSlug = res.name.ifBlank { profileName }
                if (machine.activeProfileName == profileName && updatedSlug != profileName) {
                    machineDao.updateActiveProfile(machine.machineId, updatedSlug)
                }
                refreshProfiles()
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = HubNotice.info("Renamed agent to ${res.displayName ?: updatedSlug}"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to rename agent.",
                            retryAction = { renameAgent(profileName, newName) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteAgent(profileName: String) {
        if (profileName.isBlank() || profileName == MachineEntity.DEFAULT_PROFILE_NAME) {
            working.update {
                it.copy(
                    notice = HubNotice.error("The default profile cannot be deleted."),
                )
            }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true, notice = null) }
            try {
                restClient.deleteProfile(machine, profileName)
                if (machine.activeProfileName == profileName) {
                    machineDao.updateActiveProfile(machine.machineId, MachineEntity.DEFAULT_PROFILE_NAME)
                }
                refreshProfiles()
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = HubNotice.info("Deleted agent @$profileName"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to delete agent.",
                            retryAction = { deleteAgent(profileName) },
                        ),
                    )
                }
            }
        }
    }

    fun setActiveAgent(profileName: String) {
        if (profileName.isBlank()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            machineDao.updateActiveProfile(machine.machineId, profileName)
            runCatching { restClient.setActiveProfileOnHost(machine, profileName) }
        }
    }

    fun updateAgentIdentity(
        profileName: String,
        seedColorArgb: Int,
        shapeId: AgentShapeId,
    ) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            agentProfileDao.updateAppearance(
                machineId = machine.machineId,
                profileName = profileName,
                seedColorArgb = seedColorArgb,
                shapeId = shapeId.name,
            )
            working.update(epoch) {
                it.copy(
                    notice = HubNotice.info("Updated @$profileName badge & palette"),
                )
            }
        }
    }

    fun updateAgentDescription(
        profileName: String,
        description: String,
    ) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true) }
            try {
                restClient.updateProfileDescription(machine, profileName, description.trim())
                refreshProfiles()
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = HubNotice.info("Updated description for @$profileName"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update description.",
                            retryAction = { updateAgentDescription(profileName, description) },
                        ),
                    )
                }
            }
        }
    }

    fun updateAgentDefaultModel(
        profileName: String,
        provider: String,
        model: String,
    ) {
        val cleanModel = model.trim()
        val cleanProvider = provider.trim()
        if (cleanModel.isEmpty() || cleanProvider.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true) }
            try {
                restClient.updateProfileModel(machine, profileName, cleanProvider, cleanModel)
                refreshProfiles()
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = HubNotice.info("Set @$profileName default model to $cleanModel"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update profile model.",
                            retryAction = { updateAgentDefaultModel(profileName, provider, model) },
                        ),
                    )
                }
            }
        }
    }

    fun openSoulEditor(profile: AgentProfileEntity) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) {
                it.copy(
                    soulEditor = SoulEditorState(
                        profileName = profile.profileName,
                        displayName = profile.displayName,
                        isLoading = true,
                        machineId = machine.machineId,
                    ),
                )
            }
            try {
                val res = restClient.getProfileSoul(machine, profile.profileName)
                working.update(epoch) { state ->
                    if (state.soulEditor?.profileName != profile.profileName ||
                        (state.soulEditor.machineId.isNotBlank() && state.soulEditor.machineId != machine.machineId)
                    ) {
                        return@update state
                    }
                    state.copy(
                        soulEditor = state.soulEditor.copy(
                            content = res.content,
                            existsOnHost = res.exists,
                            isLoading = false,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        soulEditor = null,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to read SOUL.md.",
                            retryAction = { openSoulEditor(profile) },
                        ),
                    )
                }
            }
        }
    }

    fun onSoulContentChanged(nextContent: String) {
        working.update { state ->
            val editor = state.soulEditor ?: return@update state
            state.copy(soulEditor = editor.copy(content = nextContent))
        }
    }

    fun saveSoulEditor() {
        val editor = working.value.soulEditor ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            if (editor.machineId.isNotBlank() && machine.machineId != editor.machineId) {
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.error("Switched host since opening SOUL.md; aborting save"),
                    )
                }
                return@launch
            }
            working.update(epoch) { it.copy(soulEditor = editor.copy(isSaving = true)) }
            try {
                restClient.updateProfileSoul(machine, editor.profileName, editor.content)
                working.update(epoch) {
                    it.copy(
                        soulEditor = null,
                        notice = HubNotice.info("Saved SOUL.md for @${editor.profileName}"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        soulEditor = editor.copy(isSaving = false),
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to save SOUL.md.",
                            retryAction = ::saveSoulEditor,
                        ),
                    )
                }
            }
        }
    }

    fun dismissSoulEditor() {
        working.update { it.copy(soulEditor = null) }
    }

    // ── Phase 4: Deterministic Standing Approval Rules (approval_rules_v1) ──────────────────────

    fun openGuardrails(profile: AgentProfileEntity) {
        guardrailsRefreshJob?.cancel()
        guardrailsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) {
                it.copy(
                    guardrailsEditor = GuardrailsEditorState(
                        profileName = profile.profileName,
                        displayName = profile.displayLabel(),
                        machineId = machine.machineId,
                        isLoading = true,
                    ),
                )
            }
            loadGuardrailsForProfile(machine = machine, profileName = profile.profileName, epoch = epoch)
        }
    }

    fun refreshGuardrails() {
        val editor = working.value.guardrailsEditor ?: return
        guardrailsRefreshJob?.cancel()
        guardrailsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                if (current.profileName != editor.profileName) return@update state
                state.copy(
                    guardrailsEditor = current.copy(
                        isLoading = true,
                        errorMessage = null,
                    ),
                )
            }
            loadGuardrailsForProfile(machine = machine, profileName = editor.profileName, epoch = epoch)
        }
    }

    fun dismissGuardrails() {
        guardrailsRefreshJob?.cancel()
        working.update { it.copy(guardrailsEditor = null) }
    }

    fun toggleApprovalRule(rule: ApprovalRuleItem) {
        val editor = working.value.guardrailsEditor ?: return
        if (rule.id.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            if (editor.machineId.isNotBlank() && machine.machineId != editor.machineId) {
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.error("Switched host since opening Guardrails; aborting rule update"),
                    )
                }
                return@launch
            }
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                state.copy(guardrailsEditor = current.copy(isMutating = true, errorMessage = null))
            }
            try {
                val nextEnabled = !rule.enabled
                val res = restClient.updateApprovalRule(
                    machine = machine,
                    profileName = editor.profileName,
                    ruleId = rule.id,
                    request = rule.toUpsertRequest(enabledOverride = nextEnabled),
                )
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    val updatedRule = res.rule ?: rule.copy(enabled = nextEnabled)
                    val nextRules = res.rules ?: current.rules.map { item ->
                        if (item.id == rule.id) updatedRule else item
                    }
                    state.copy(
                        guardrailsEditor = current.copy(
                            isMutating = false,
                            rules = nextRules,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                handleGuardrailsMutationError(
                    profileName = editor.profileName,
                    fallbackMessage = "Failed to update approval rule",
                    err = err,
                    epoch = epoch,
                )
            }
        }
    }

    fun deleteApprovalRule(rule: ApprovalRuleItem) {
        val editor = working.value.guardrailsEditor ?: return
        if (rule.id.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            if (editor.machineId.isNotBlank() && machine.machineId != editor.machineId) {
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.error("Switched host since opening Guardrails; aborting rule deletion"),
                    )
                }
                return@launch
            }
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                state.copy(guardrailsEditor = current.copy(isMutating = true, errorMessage = null))
            }
            try {
                val res = restClient.deleteApprovalRule(
                    machine = machine,
                    profileName = editor.profileName,
                    ruleId = rule.id,
                )
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    val nextRules = res.rules ?: current.rules.filterNot { it.id == rule.id }
                    state.copy(
                        guardrailsEditor = current.copy(
                            isMutating = false,
                            rules = nextRules,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                handleGuardrailsMutationError(
                    profileName = editor.profileName,
                    fallbackMessage = "Failed to delete approval rule",
                    err = err,
                    epoch = epoch,
                )
            }
        }
    }

    fun onGuardrailsCompileInputChanged(nextInput: String) {
        working.update { state ->
            val current = state.guardrailsEditor ?: return@update state
            state.copy(
                guardrailsEditor = current.copy(
                    compileInput = nextInput,
                    errorMessage = null,
                ),
            )
        }
    }

    fun compilePlainEnglishRules() {
        val editor = working.value.guardrailsEditor ?: return
        val trimmed = editor.compileInput.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                state.copy(
                    guardrailsEditor = current.copy(
                        isCompiling = true,
                        errorMessage = null,
                    ),
                )
            }
            try {
                val res = restClient.compileApprovalRules(
                    machine = machine,
                    profileName = editor.profileName,
                    plainEnglish = trimmed,
                )
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    state.copy(
                        guardrailsEditor = current.copy(
                            isCompiling = false,
                            compiledProposals = res.proposedRules,
                            compileWarnings = res.warnings,
                            compileRejectedTier0 = res.resolvedRejectedTier0(),
                            errorMessage = null,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    state.copy(
                        guardrailsEditor = current.copy(
                            isCompiling = false,
                            unavailableReason = if (err.isApprovalRulesUnsupported()) {
                                APPROVAL_RULES_UNAVAILABLE_COPY
                            } else {
                                current.unavailableReason
                            },
                            errorMessage = if (err.isApprovalRulesUnsupported()) {
                                null
                            } else {
                                err.message ?: "Failed to compile rule preview"
                            },
                        ),
                    )
                }
            }
        }
    }

    fun saveCompiledRule(proposalIndex: Int) {
        val editor = working.value.guardrailsEditor ?: return
        val proposal = editor.compiledProposals.getOrNull(proposalIndex) ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            if (editor.machineId.isNotBlank() && machine.machineId != editor.machineId) {
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.error("Switched host since opening Guardrails; aborting save"),
                    )
                }
                return@launch
            }
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                state.copy(guardrailsEditor = current.copy(isMutating = true, errorMessage = null))
            }
            try {
                val res = restClient.createApprovalRule(
                    machine = machine,
                    profileName = editor.profileName,
                    request = proposal.toUpsertRequest(),
                )
                var needsReload = false
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    val remainingProposals = current.compiledProposals.filterIndexed { idx, _ ->
                        idx != proposalIndex
                    }
                    val returnedRules = res.rules
                    val savedRule = res.rule
                    val nextRules = when {
                        returnedRules != null -> returnedRules
                        savedRule != null -> {
                            if (savedRule.id.isNotBlank() && current.rules.any { it.id == savedRule.id }) {
                                current.rules.map { if (it.id == savedRule.id) savedRule else it }
                            } else {
                                current.rules + savedRule
                            }
                        }
                        else -> {
                            needsReload = true
                            current.rules
                        }
                    }
                    state.copy(
                        guardrailsEditor = current.copy(
                            isMutating = false,
                            rules = nextRules,
                            compiledProposals = remainingProposals,
                            compileWarnings = if (remainingProposals.isEmpty()) emptyList() else current.compileWarnings,
                            compileRejectedTier0 = if (remainingProposals.isEmpty()) emptyList() else current.compileRejectedTier0,
                            compileInput = if (remainingProposals.isEmpty()) "" else current.compileInput,
                            errorMessage = null,
                        ),
                    )
                }
                if (needsReload) {
                    loadGuardrailsForProfile(machine = machine, profileName = editor.profileName, epoch = epoch)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                handleGuardrailsMutationError(
                    profileName = editor.profileName,
                    fallbackMessage = "Failed to save standing rule",
                    err = err,
                    epoch = epoch,
                )
            }
        }
    }

    fun dismissCompiledRule(proposalIndex: Int) {
        working.update { state ->
            val current = state.guardrailsEditor ?: return@update state
            val remaining = current.compiledProposals.filterIndexed { idx, _ -> idx != proposalIndex }
            state.copy(
                guardrailsEditor = current.copy(
                    compiledProposals = remaining,
                    compileWarnings = if (remaining.isEmpty()) emptyList() else current.compileWarnings,
                    compileRejectedTier0 = if (remaining.isEmpty()) emptyList() else current.compileRejectedTier0,
                ),
            )
        }
    }

    fun simulateApprovalRule(
        kind: String,
        target: String,
        access: String? = null,
        context: String = ApprovalRuleItem.CONTEXT_INTERACTIVE,
    ) {
        val editor = working.value.guardrailsEditor ?: return
        val cleanTarget = target.trim()
        if (cleanTarget.isEmpty()) return
        val normalizedKind = kind.trim().lowercase()
        val request = when (normalizedKind) {
            ApprovalRuleItem.KIND_ACCESS -> ApprovalRuleSimulateRequest(
                kind = ApprovalRuleItem.KIND_ACCESS,
                path = cleanTarget,
                access = access?.takeIf { it.isNotBlank() } ?: "read",
                context = context,
            )
            ApprovalRuleItem.KIND_NETWORK -> ApprovalRuleSimulateRequest(
                kind = ApprovalRuleItem.KIND_NETWORK,
                host = cleanTarget,
                context = context,
            )
            ApprovalRuleItem.KIND_TOOL -> ApprovalRuleSimulateRequest(
                kind = ApprovalRuleItem.KIND_TOOL,
                toolName = cleanTarget,
                context = context,
            )
            else -> ApprovalRuleSimulateRequest(
                kind = ApprovalRuleItem.KIND_COMMAND,
                command = cleanTarget,
                context = context,
            )
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                state.copy(
                    guardrailsEditor = current.copy(
                        isSimulating = true,
                        errorMessage = null,
                    ),
                )
            }
            try {
                val res = restClient.simulateApprovalRule(
                    machine = machine,
                    profileName = editor.profileName,
                    request = request,
                )
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    state.copy(
                        guardrailsEditor = current.copy(
                            isSimulating = false,
                            simulationResult = res,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) { state ->
                    val current = state.guardrailsEditor ?: return@update state
                    if (current.profileName != editor.profileName) return@update state
                    state.copy(
                        guardrailsEditor = current.copy(
                            isSimulating = false,
                            unavailableReason = if (err.isApprovalRulesUnsupported()) {
                                APPROVAL_RULES_UNAVAILABLE_COPY
                            } else {
                                current.unavailableReason
                            },
                            errorMessage = if (err.isApprovalRulesUnsupported()) {
                                null
                            } else {
                                err.message ?: "Failed to simulate rule evaluation"
                            },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun loadGuardrailsForProfile(
        machine: MachineEntity,
        profileName: String,
        epoch: Long,
    ) {
        try {
            val res = restClient.listApprovalRules(machine = machine, profileName = profileName)
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                if (current.profileName != profileName ||
                    (current.machineId.isNotBlank() && current.machineId != machine.machineId)
                ) {
                    return@update state
                }
                state.copy(
                    guardrailsEditor = current.copy(
                        isLoading = false,
                        unavailableReason = null,
                        errorMessage = null,
                        tier0Summary = res.resolvedTier0Summary(),
                        rules = res.rules,
                    ),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            working.update(epoch) { state ->
                val current = state.guardrailsEditor ?: return@update state
                if (current.profileName != profileName ||
                    (current.machineId.isNotBlank() && current.machineId != machine.machineId)
                ) {
                    return@update state
                }
                if (err.isApprovalRulesUnsupported()) {
                    state.copy(
                        guardrailsEditor = current.copy(
                            isLoading = false,
                            unavailableReason = APPROVAL_RULES_UNAVAILABLE_COPY,
                            errorMessage = null,
                            tier0Summary = DEFAULT_TIER0_PROTECTED_FLOOR,
                            rules = emptyList(),
                        ),
                    )
                } else {
                    state.copy(
                        guardrailsEditor = current.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Could not load standing approval rules.",
                        ),
                    )
                }
            }
        }
    }

    private fun handleGuardrailsMutationError(
        profileName: String,
        fallbackMessage: String,
        err: Throwable,
        epoch: Long,
    ) {
        working.update(epoch) { state ->
            val current = state.guardrailsEditor ?: return@update state
            if (current.profileName != profileName) return@update state
            state.copy(
                guardrailsEditor = current.copy(
                    isMutating = false,
                    unavailableReason = if (err.isApprovalRulesUnsupported()) {
                        APPROVAL_RULES_UNAVAILABLE_COPY
                    } else {
                        current.unavailableReason
                    },
                    errorMessage = if (err.isApprovalRulesUnsupported()) {
                        null
                    } else {
                        err.message ?: fallbackMessage
                    },
                ),
            )
        }
    }

    private fun Throwable.isApprovalRulesUnsupported(): Boolean {
        val httpErr = (this as? GatewayNetworkException)?.error as? GatewayNetworkError.HttpStatus
            ?: return false
        return httpErr.statusCode in setOf(404, 501, 503)
    }

    fun exportAgent(profileName: String) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true) }
            try {
                val res = restClient.exportProfile(machine, profileName)
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        lastExportedArchivePath = res.archive,
                        notice = HubNotice.info("Exported @$profileName to ${res.archive}"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to export profile.",
                            retryAction = { exportAgent(profileName) },
                        ),
                    )
                }
            }
        }
    }

    fun importAgent(
        archivePath: String,
        targetName: String? = null,
    ) {
        val cleanArchive = archivePath.trim()
        if (cleanArchive.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingProfile = true) }
            try {
                val res = restClient.importProfile(machine, cleanArchive, targetName)
                refreshProfiles()
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = HubNotice.info("Imported agent @${res.name}"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to import profile.",
                            retryAction = { importAgent(archivePath, targetName) },
                        ),
                    )
                }
            }
        }
    }

    /**
     * Resolves an agent's canonical Bot Chat session from `profiles.list(include_sessions = true)`
     * or Room cache, or creates one cleanly via [CanonicalTeammateCoordinator], then invokes [onOpenBotChat].
     */
    fun openCanonicalBotChat(
        profile: AgentProfileEntity,
        onOpenBotChat: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    ) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val existingCanonical = working.value.canonicalSessionsByProfile[profile.profileName]
            val hasFastId = existingCanonical?.resolvedId?.isNotBlank() == true ||
                existingCanonical?.id?.isNotBlank() == true ||
                !profile.canonicalSessionId.isNullOrBlank()
            if (!hasFastId) {
                working.update(epoch) { it.copy(isMutatingProfile = true) }
            }
            try {
                val target = teammateCoordinator.resolveOrCreateCanonicalThread(
                    machineId = machine.machineId,
                    profile = profile,
                    knownCanonical = existingCanonical,
                )
                working.update(epoch) { it.copy(isMutatingProfile = false) }
                onOpenBotChat(
                    target.machineId,
                    target.profileName,
                    target.sessionId,
                    target.title,
                    target.model,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingProfile = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to open Bot Chat.",
                            retryAction = { openCanonicalBotChat(profile, onOpenBotChat) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 2: Multi-Bot Group Rooms (`groups.*` JSON-RPC) ────────────────────────────────────

    fun refreshRooms() {
        roomsRefreshJob?.cancel()
        roomsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingRooms = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsListParams, GroupsListResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_LIST,
                    params = GroupsListParams(
                        profile = profile,
                        includeDisbanded = false,
                        limit = 100,
                    ),
                )
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        rooms = res.rooms,
                        isLoadingRooms = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingRooms = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load group rooms.",
                            retryAction = ::refreshRooms,
                        ),
                    )
                }
            }
        }
    }

    fun createRoom(
        name: String,
        members: List<RoomMemberInput>,
    ) {
        val cleanName = name.trim()
        val validationError = validateRoomMembers(members)
        if (cleanName.isEmpty() || validationError != null) {
            working.update {
                it.copy(
                    notice = HubNotice.error(validationError ?: "Room name cannot be empty"),
                )
            }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingRoom = true, notice = null) }
            try {
                val roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val created = gatewaySessionEngine.sendRpc<GroupsCreateParams, GroupsCreateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_CREATE,
                    params = GroupsCreateParams(
                        roomId = roomId,
                        name = cleanName,
                        members = members,
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update(epoch) { state ->
                    state.copy(
                        isMutatingRoom = false,
                        rooms = listOf(created.room) + state.rooms.filterNot { it.roomId == created.room.roomId },
                        notice = HubNotice.info("Created room '${created.room.name}'"),
                    )
                }
                if (isEpochCurrent(epoch)) openRoom(created.room.roomId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingRoom = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to create room.",
                            retryAction = { createRoom(name, members) },
                        ),
                    )
                }
            }
        }
    }

    fun openRoom(roomId: String) {
        if (roomId.isBlank()) return
        roomOpenJob?.cancel()
        roomOpenJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) {
                it.copy(
                    isLoadingRooms = true,
                    activeRoom = it.rooms.firstOrNull { r -> r.roomId == roomId } ?: RoomDescriptor(roomId = roomId),
                    activeRoomEvents = emptyList(),
                    activeRoomCursor = 0L,
                    activeRoomDriverStatus = null,
                    activeRoomContext = null,
                )
            }
            try {
                val stateRes = gatewaySessionEngine.sendRpc<GroupsStateParams, GroupsStateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_STATE,
                    params = GroupsStateParams(roomId = roomId, profile = profile),
                )
                var nextSince = 0L
                val collectedEvents = mutableListOf<RoomEvent>()
                var pages = 0
                do {
                    val logRes = gatewaySessionEngine.sendRpc<GroupsLogParams, GroupsLogResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.GROUPS_LOG,
                        params = GroupsLogParams(roomId = roomId, sinceSeq = nextSince, limit = 200, profile = profile),
                    )
                    collectedEvents += logRes.events
                    val candidateCursor = logRes.cursor.takeIf { it > 0L }
                        ?: logRes.events.maxOfOrNull { it.seq }
                        ?: nextSince
                    val progressed = candidateCursor > nextSince
                    nextSince = candidateCursor
                    pages++
                } while (logRes.hasMore && progressed && pages < 5)

                working.update(epoch) { state ->
                    if (state.activeRoom?.roomId != roomId || !matchesActiveCoordinates(machine.machineId, profile)) {
                        return@update state
                    }
                    state.copy(
                        isLoadingRooms = false,
                        activeRoom = stateRes.room,
                        activeRoomDriverStatus = stateRes.driverStatus,
                        activeRoomContext = stateRes.context,
                        activeRoomEvents = mergeRoomEvents(emptyList(), collectedEvents),
                        activeRoomCursor = nextSince,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingRooms = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to open room.",
                            retryAction = { openRoom(roomId) },
                        ),
                    )
                }
            }
        }
    }

    fun closeRoom() {
        working.update {
            it.copy(
                activeRoom = null,
                activeRoomDriverStatus = null,
                activeRoomContext = null,
                activeRoomEvents = emptyList(),
                activeRoomCursor = 0L,
                roomDraftText = "",
            )
        }
    }

    fun onRoomDraftChanged(nextDraft: String) {
        working.update { it.copy(roomDraftText = nextDraft) }
    }

    fun refreshActiveRoomIncremental() {
        if (working.value.selectedTab != AgentsStudioTab.ROOMS) return
        val roomId = working.value.activeRoom?.roomId?.takeIf { it.isNotBlank() } ?: return
        val startCursor = working.value.activeRoomCursor
        roomIncrementalJob?.cancel()
        roomIncrementalJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            runCatchingNonCancellation {
                val stateRes = gatewaySessionEngine.sendRpc<GroupsStateParams, GroupsStateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_STATE,
                    params = GroupsStateParams(roomId = roomId, profile = profile),
                )
                var nextSince = startCursor
                val deltaEvents = mutableListOf<RoomEvent>()
                var pages = 0
                do {
                    val logRes = gatewaySessionEngine.sendRpc<GroupsLogParams, GroupsLogResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.GROUPS_LOG,
                        params = GroupsLogParams(roomId = roomId, sinceSeq = nextSince, limit = 200, profile = profile),
                    )
                    deltaEvents += logRes.events
                    val candidateCursor = logRes.cursor.takeIf { it > 0L }
                        ?: logRes.events.maxOfOrNull { it.seq }
                        ?: nextSince
                    val progressed = candidateCursor > nextSince
                    nextSince = candidateCursor
                    pages++
                } while (logRes.hasMore && progressed && pages < 5)

                working.update(epoch) { state ->
                    if (state.activeRoom?.roomId != roomId || !matchesActiveCoordinates(machine.machineId, profile)) {
                        return@update state
                    }
                    val merged = mergeRoomEvents(state.activeRoomEvents, deltaEvents)
                    state.copy(
                        activeRoom = stateRes.room,
                        activeRoomDriverStatus = stateRes.driverStatus,
                        activeRoomContext = stateRes.context,
                        activeRoomEvents = merged,
                        activeRoomCursor = maxOf(state.activeRoomCursor, nextSince),
                    )
                }
            }
        }
    }

    fun sendRoomMessage(textOverride: String? = null) {
        val state = working.value
        val roomId = state.activeRoom?.roomId?.takeIf { it.isNotBlank() } ?: return
        val text = (textOverride ?: state.roomDraftText).trim()
        if (text.isEmpty()) return
        val threadId = state.activeRoomThreadId.ifBlank { "main" }

        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            if (textOverride == null) {
                working.update(epoch) { it.copy(roomDraftText = "", isSendingRoomMessage = true) }
            } else {
                working.update(epoch) { it.copy(isSendingRoomMessage = true) }
            }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsSendParams, GroupsSendResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_SEND,
                    params = GroupsSendParams(
                        roomId = roomId,
                        eventId = UUID.randomUUID().toString(),
                        payload = GroupsSendPayload(
                            text = text,
                            threadId = threadId,
                        ),
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update(epoch) { cur ->
                    if (cur.activeRoom?.roomId != roomId) return@update cur
                    val merged = mergeRoomEvents(cur.activeRoomEvents, listOf(res.event))
                    cur.copy(
                        isSendingRoomMessage = false,
                        activeRoomEvents = merged,
                        activeRoomCursor = maxOf(cur.activeRoomCursor, res.event.seq),
                    )
                }
                refreshActiveRoomIncremental()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) { cur ->
                    cur.copy(
                        isSendingRoomMessage = false,
                        roomDraftText = if (textOverride == null && cur.roomDraftText.isBlank()) text else cur.roomDraftText,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to send room message.",
                            retryAction = { sendRoomMessage(textOverride) },
                        ),
                    )
                }
            }
        }
    }

    fun updateActiveRoomMembers(members: List<RoomMemberInput>) {
        val room = working.value.activeRoom ?: return
        val validationError = validateRoomMembers(members)
        if (validationError != null) {
            working.update { it.copy(notice = HubNotice.error(validationError)) }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingRoom = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsMembersUpdateParams, GroupsCreateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_MEMBERS_UPDATE,
                    params = GroupsMembersUpdateParams(
                        roomId = room.roomId,
                        eventId = UUID.randomUUID().toString(),
                        expectedRevision = room.revision,
                        members = members,
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update(epoch) { cur ->
                    cur.copy(
                        isMutatingRoom = false,
                        activeRoom = res.room,
                        rooms = cur.rooms.map { if (it.roomId == res.room.roomId) res.room else it },
                        notice = HubNotice.info("Updated room members (${res.room.members.size})"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingRoom = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update room members.",
                            retryAction = { updateActiveRoomMembers(members) },
                        ),
                    )
                }
            }
        }
    }

    fun updateActiveRoomContext(
        purpose: String,
        notes: String,
        routing: String,
        leadMemberId: String? = null,
    ) {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingRoom = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsContextParams, GroupsContextResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_CONTEXT,
                    params = GroupsContextParams(
                        roomId = room.roomId,
                        eventId = UUID.randomUUID().toString(),
                        purpose = purpose.trim(),
                        notes = notes.trim(),
                        routing = routing,
                        leadMemberId = leadMemberId?.takeIf { it.isNotBlank() },
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update(epoch) { cur ->
                    cur.copy(
                        isMutatingRoom = false,
                        activeRoomContext = res.context,
                        notice = HubNotice.info("Updated room routing (${res.context.routing})"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingRoom = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update room context.",
                            retryAction = { updateActiveRoomContext(purpose, notes, routing, leadMemberId) },
                        ),
                    )
                }
            }
        }
    }

    fun stopActiveRoom() {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            runCatchingNonCancellation {
                gatewaySessionEngine.sendRpc<GroupsStopParams, GroupsStopResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_STOP,
                    params = GroupsStopParams(
                        roomId = room.roomId,
                        cancelId = UUID.randomUUID().toString(),
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to stop room.",
                            retryAction = ::stopActiveRoom,
                        ),
                    )
                }
            }
        }
    }

    fun continueRoomDiscussion(discussionEventId: String) {
        val room = working.value.activeRoom ?: return
        if (discussionEventId.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            runCatchingNonCancellation {
                gatewaySessionEngine.sendRpc<GroupsContinueParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_CONTINUE,
                    params = GroupsContinueParams(
                        roomId = room.roomId,
                        discussionEventId = discussionEventId,
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to continue discussion.",
                            retryAction = { continueRoomDiscussion(discussionEventId) },
                        ),
                    )
                }
            }
        }
    }

    fun approveRoomAction(
        action: RoomPendingAction,
        allow: Boolean,
    ) {
        val room = working.value.activeRoom ?: return
        val reqId = action.requestId?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            try {
                gatewaySessionEngine.sendRpc<GroupsApproveParams, GroupsApproveResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_APPROVE,
                    params = GroupsApproveParams(
                        roomId = room.roomId,
                        memberId = action.memberId,
                        taskId = action.taskId,
                        executionGeneration = action.executionGeneration.coerceAtLeast(1L),
                        choice = if (allow) "once" else "deny",
                        requestId = reqId,
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to respond to room approval.",
                            retryAction = { approveRoomAction(action, allow) },
                        ),
                    )
                }
            }
        }
    }

    fun retryRoomAction(action: RoomPendingAction) {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            runCatchingNonCancellation {
                gatewaySessionEngine.sendRpc<GroupsRetryParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_RETRY,
                    params = GroupsRetryParams(
                        roomId = room.roomId,
                        taskId = action.taskId,
                        memberId = action.memberId,
                        executionGeneration = action.executionGeneration.coerceAtLeast(1L),
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Retry failed.",
                            retryAction = { retryRoomAction(action) },
                        ),
                    )
                }
            }
        }
    }

    fun discardRoomAction(action: RoomPendingAction) {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            runCatchingNonCancellation {
                gatewaySessionEngine.sendRpc<GroupsDiscardParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_DISCARD,
                    params = GroupsDiscardParams(
                        roomId = room.roomId,
                        memberId = action.memberId,
                        taskId = action.taskId,
                        executionGeneration = action.executionGeneration.coerceAtLeast(1L),
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Discard failed.",
                            retryAction = { discardRoomAction(action) },
                        ),
                    )
                }
            }
        }
    }

    fun disbandRoom(roomId: String) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isMutatingRoom = true) }
            try {
                gatewaySessionEngine.sendRpc<GroupsDisbandParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_DISBAND,
                    params = GroupsDisbandParams(
                        roomId = roomId,
                        cancelId = UUID.randomUUID().toString(),
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update(epoch) { cur ->
                    cur.copy(
                        isMutatingRoom = false,
                        rooms = cur.rooms.filterNot { it.roomId == roomId },
                        activeRoom = if (cur.activeRoom?.roomId == roomId) null else cur.activeRoom,
                        notice = HubNotice.info("Room disbanded"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isMutatingRoom = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to disband room.",
                            retryAction = { disbandRoom(roomId) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 3: Model & Routing Studio + Live Quota Rings ──────────────────────────────────────

    fun refreshModelRouting(forceModelRefresh: Boolean = false) {
        modelsRefreshJob?.cancel()
        pickerUsageJob?.cancel()
        modelsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingModels = true) }
            try {
                coroutineScope {
                    val optionsDeferred = async {
                        val rpcAttempt = if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                            runCatchingNonCancellation {
                                gatewaySessionEngine.sendRpc<ModelOptionsParams, ModelOptionsResult>(
                                    machineId = machine.machineId,
                                    method = GatewayMethods.MODEL_OPTIONS,
                                    params = ModelOptionsParams(
                                        profile = profile,
                                        refresh = if (forceModelRefresh) true else null,
                                    ),
                                )
                            }
                        } else {
                            null
                        }
                        if (rpcAttempt != null && rpcAttempt.isSuccess) {
                            rpcAttempt
                        } else {
                            runCatchingNonCancellation { restClient.getModelOptions(machine, profile, refresh = forceModelRefresh) }
                        }
                    }
                    val infoDeferred = async {
                        runCatchingNonCancellation { restClient.getModelInfo(machine, profile) }
                    }
                    val auxDeferred = async {
                        runCatchingNonCancellation { restClient.getAuxiliaryModels(machine, profile) }
                    }
                    val moaDeferred = async {
                        runCatchingNonCancellation { restClient.getMoaConfig(machine, profile) }
                    }
                    val poolDeferred = async {
                        runCatchingNonCancellation { restClient.getCredentialPool(machine, profile) }
                    }
                    val configDeferred = async {
                        runCatchingNonCancellation { restClient.getGatewayConfig(machine, profile) }
                    }
                    val usageBarsDeferred = async {
                        runCatchingNonCancellation {
                            gatewaySessionEngine.sendRpc<UsageBarsParams, UsageBarsResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.USAGE_BARS,
                                params = UsageBarsParams(profile = profile),
                            )
                        }
                    }
                    val oauthProvidersDeferred = async {
                        runCatchingNonCancellation { restClient.listGatewayOAuthProviders(machine, profile) }
                    }
                    val phoneNousLabelDeferred = async {
                        resolvePhoneNousAccountLabel()
                    }

                    val optionsRes = optionsDeferred.await()
                    val infoRes = infoDeferred.await()
                    val auxRes = auxDeferred.await()
                    val moaRes = moaDeferred.await()
                    val poolRes = poolDeferred.await()
                    val configRes = configDeferred.await()
                    val usageBarsRes = usageBarsDeferred.await()
                    val oauthProviders = oauthProvidersDeferred.await().getOrNull()
                    val phoneAccountLabel = phoneNousLabelDeferred.await()

                    val options = optionsRes.getOrNull()
                    val info = infoRes.getOrNull()
                    val aux = auxRes.getOrNull()
                    val moa = moaRes.getOrNull()
                    val pool = poolRes.getOrNull()
                    val config = configRes.getOrNull()
                    val usageBars = usageBarsRes.getOrNull()

                    val sortedProviders = options?.providers?.sortedWith(
                        compareByDescending<ModelOptionProvider> { it.isCurrent == true }
                            .thenByDescending { it.authenticated == true }
                            .thenBy { it.name.lowercase() },
                    )
                    val fallbacks = config?.let(::parseFallbackProviders)
                    val firstError = listOfNotNull(
                        optionsRes.exceptionOrNull(),
                        infoRes.exceptionOrNull(),
                        moaRes.exceptionOrNull(),
                        configRes.exceptionOrNull(),
                    ).firstOrNull()

                    working.update(epoch) { state ->
                        if (!matchesActiveCoordinates(machine.machineId, profile)) return@update state
                        val nextProviders = sortedProviders ?: state.modelProviders
                        val nextUsageBars = usageBars ?: state.usageBars
                        val nextRings = if (usageBars != null || sortedProviders != null) {
                            buildQuotaRings(nextUsageBars, nextProviders)
                        } else {
                            state.quotaRings
                        }
                        val nextNousAccount = mergeGatewayOAuthProviders(
                            response = oauthProviders,
                            previous = state.nousGatewayAccount,
                            phoneAccountLabel = phoneAccountLabel,
                            usageBarsPlanName = nextUsageBars?.planName,
                        )
                        state.copy(
                            isLoadingModels = false,
                            modelProviders = nextProviders,
                            activeModelId = options?.model?.takeIf { it.isNotBlank() }
                                ?: info?.model?.takeIf { it.isNotBlank() }
                                ?: state.activeModelId,
                            activeProviderSlug = options?.provider?.takeIf { it.isNotBlank() }
                                ?: info?.provider?.takeIf { it.isNotBlank() }
                                ?: state.activeProviderSlug,
                            modelInfo = info ?: state.modelInfo,
                            auxiliaryTasks = aux?.tasks ?: state.auxiliaryTasks,
                            moaConfig = moa ?: state.moaConfig,
                            moaLoadFailed = moaRes.isFailure,
                            fallbackProviders = fallbacks ?: state.fallbackProviders,
                            fallbacksLoadFailed = configRes.isFailure,
                            credentialPool = pool?.providers ?: state.credentialPool,
                            usageBars = nextUsageBars,
                            quotaRings = nextRings,
                            nousGatewayAccount = nextNousAccount,
                            notice = if (optionsRes.isFailure && infoRes.isFailure) {
                                firstError?.let {
                                    GatewayErrorMapper.map(
                                        throwable = it,
                                        fallbackMessage = "Unable to load model routing studio.",
                                        retryAction = { refreshModelRouting(forceModelRefresh) },
                                    )
                                } ?: HubNotice.error(
                                    message = "Unable to load model routing studio.",
                                    recoveryAction = HubRecoveryAction.RETRY,
                                    retryAction = { refreshModelRouting(forceModelRefresh) },
                                )
                            } else {
                                state.notice
                            },
                        )
                    }
                    val needsOnDemandUsage = (sortedProviders ?: working.value.modelProviders)
                        .any { provider ->
                            val usage = provider.usage
                            usage != null && usage.onDemand == true && usage.windows.isEmpty()
                        }
                    if (needsOnDemandUsage && matchesActiveCoordinates(machine.machineId, profile)) {
                        pickerUsageJob?.cancel()
                        pickerUsageJob = viewModelScope.launch {
                            val usageAttempt = if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                                runCatchingNonCancellation {
                                    gatewaySessionEngine.sendRpc<ModelOptionsParams, ModelOptionsResult>(
                                        machineId = machine.machineId,
                                        method = GatewayMethods.MODEL_OPTIONS,
                                        params = ModelOptionsParams(
                                            profile = profile,
                                            pickerUsage = true,
                                        ),
                                    )
                                }
                            } else {
                                null
                            }
                            val usageRes = if (usageAttempt != null && usageAttempt.isSuccess) {
                                usageAttempt
                            } else {
                                runCatchingNonCancellation {
                                    restClient.getModelOptions(machine, profile, pickerUsage = true)
                                }
                            }
                            val usageProviders = usageRes.getOrNull()?.providers.orEmpty()
                            if (usageProviders.isEmpty()) return@launch
                            working.update(epoch) { state ->
                                if (!matchesActiveCoordinates(machine.machineId, profile)) return@update state
                                val mergedProviders = mergeOnDemandUsage(state.modelProviders, usageProviders)
                                state.copy(
                                    modelProviders = mergedProviders,
                                    quotaRings = buildQuotaRings(state.usageBars, mergedProviders),
                                )
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load model routing studio.",
                            retryAction = { refreshModelRouting(forceModelRefresh) },
                        ),
                    )
                }
            }
        }
    }

    fun startGatewayNousLogin(onLaunchAuthUrl: (String) -> Unit) {
        if (working.value.nousGatewayAccount.isStartingLogin) return
        nousGatewayLoginJob?.cancel()
        nousGatewayLoginJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { work ->
                work.copy(
                    nousGatewayAccount = work.nousGatewayAccount.copy(
                        isStartingLogin = true,
                        activeSessionId = null,
                        userCode = null,
                        launchUrl = null,
                        errorMessage = null,
                    ),
                )
            }
            try {
                val start = restClient.startGatewayOAuthLogin(
                    machine = machine,
                    providerId = "nous",
                    profile = profile,
                )
                val safeLaunchUrl = start.launchUrl?.takeIf {
                    it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true)
                }
                working.update(epoch) { work ->
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                    work.copy(
                        nousGatewayAccount = work.nousGatewayAccount.copy(
                            supported = true,
                            isStartingLogin = true,
                            activeSessionId = start.sessionId,
                            userCode = start.userCode?.trim()?.takeIf { it.isNotEmpty() },
                            launchUrl = safeLaunchUrl,
                            errorMessage = null,
                        ),
                    )
                }
                if (safeLaunchUrl != null) {
                    onLaunchAuthUrl(safeLaunchUrl)
                }
                if (start.sessionId.isBlank()) {
                    working.update(epoch) { work ->
                        work.copy(
                            nousGatewayAccount = work.nousGatewayAccount.copy(
                                isStartingLogin = false,
                                errorMessage = "Gateway did not return an OAuth session id.",
                            ),
                        )
                    }
                    return@launch
                }

                var consecutiveErrors = 0
                repeat(180) {
                    val pollResult = runCatchingNonCancellation {
                        restClient.pollGatewayOAuthSession(
                            machine = machine,
                            providerId = "nous",
                            sessionId = start.sessionId,
                            profile = profile,
                            waitSeconds = 5,
                        )
                    }
                    val poll = pollResult.getOrNull()
                    if (poll == null) {
                        val err = pollResult.exceptionOrNull()
                        val httpStatus = (err as? GatewayNetworkException)?.error as? GatewayNetworkError.HttpStatus
                        val isTerminalHttp = httpStatus != null && httpStatus.statusCode in setOf(400, 404, 410)
                        if (isTerminalHttp || ++consecutiveErrors >= 5) {
                            working.update(epoch) { work ->
                                if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                                work.copy(
                                    nousGatewayAccount = work.nousGatewayAccount.copy(
                                        isStartingLogin = false,
                                        activeSessionId = null,
                                        userCode = null,
                                        launchUrl = null,
                                        errorMessage = err?.message ?: "Nous Portal sign-in failed.",
                                    ),
                                )
                            }
                            return@launch
                        }
                        delay(maxOf(1_000L, start.pollInterval.coerceAtLeast(1) * 1_000L))
                        return@repeat
                    }
                    consecutiveErrors = 0
                    val normalizedStatus = poll.status.trim().lowercase()
                    when {
                        normalizedStatus in setOf("completed", "complete", "approved", "authorized", "success") -> {
                            working.update(epoch) { work ->
                                if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                                work.copy(
                                    nousGatewayAccount = work.nousGatewayAccount.copy(
                                        supported = true,
                                        loggedIn = true,
                                        accountEmail = poll.accountEmail?.trim()?.takeIf { it.isNotEmpty() }
                                            ?: work.nousGatewayAccount.accountEmail,
                                        grantExpiring = false,
                                        isStartingLogin = false,
                                        activeSessionId = null,
                                        userCode = null,
                                        launchUrl = null,
                                        errorMessage = null,
                                    ),
                                    notice = HubNotice.info("Connected Nous Portal subscription"),
                                )
                            }
                            refreshModelRouting(forceModelRefresh = true)
                            return@launch
                        }

                        normalizedStatus in setOf("failed", "error", "expired", "cancelled", "denied") -> {
                            working.update(epoch) { work ->
                                if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                                work.copy(
                                    nousGatewayAccount = work.nousGatewayAccount.copy(
                                        isStartingLogin = false,
                                        activeSessionId = null,
                                        userCode = null,
                                        launchUrl = null,
                                        errorMessage = poll.errorMessage ?: "Nous Portal sign-in ${poll.status}",
                                    ),
                                )
                            }
                            return@launch
                        }

                        else -> {
                            val delayMs = when {
                                poll.retryAfter != null -> poll.retryAfter!!.coerceAtLeast(1) * 1_000L
                                normalizedStatus == "slow_down" -> maxOf(start.pollInterval + 2, 5) * 1_000L
                                else -> 250L
                            }
                            delay(delayMs)
                        }
                    }
                }

                working.update(epoch) { work ->
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                    work.copy(
                        nousGatewayAccount = work.nousGatewayAccount.copy(
                            isStartingLogin = false,
                            activeSessionId = null,
                            userCode = null,
                            launchUrl = null,
                            errorMessage = "Timed out waiting for Nous Portal approval.",
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) { work ->
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                    work.copy(
                        nousGatewayAccount = work.nousGatewayAccount.copy(
                            isStartingLogin = false,
                            activeSessionId = null,
                            userCode = null,
                            launchUrl = null,
                            errorMessage = err.message ?: "Unable to start Nous Portal sign-in.",
                        ),
                    )
                }
            }
        }
    }

    fun cancelGatewayNousLogin() {
        val sessionId = working.value.nousGatewayAccount.activeSessionId
        nousGatewayLoginJob?.cancel()
        nousGatewayLoginJob = null
        working.update { work ->
            work.copy(
                nousGatewayAccount = work.nousGatewayAccount.copy(
                    isStartingLogin = false,
                    activeSessionId = null,
                    userCode = null,
                    launchUrl = null,
                    errorMessage = null,
                ),
            )
        }
        if (!sessionId.isNullOrBlank()) {
            viewModelScope.launch {
                val machine = resolveMachine() ?: return@launch
                runCatching {
                    restClient.cancelGatewayOAuthSession(machine, sessionId, activeProfileSlug(machine))
                }
            }
        }
    }

    fun disconnectGatewayNousAccount() {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { work ->
                work.copy(
                    nousGatewayAccount = work.nousGatewayAccount.copy(
                        isDisconnecting = true,
                        errorMessage = null,
                    ),
                )
            }
            try {
                restClient.disconnectGatewayOAuthProvider(
                    machine = machine,
                    providerId = "nous",
                    profile = profile,
                )
                working.update(epoch) { work ->
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                    work.copy(
                        nousGatewayAccount = work.nousGatewayAccount.copy(
                            loggedIn = false,
                            accountEmail = null,
                            planName = null,
                            grantExpiresAt = null,
                            grantExpiring = false,
                            isDisconnecting = false,
                            errorMessage = null,
                        ),
                        notice = HubNotice.info("Disconnected Nous Portal subscription"),
                    )
                }
                refreshModelRouting(forceModelRefresh = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) { work ->
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update work
                    work.copy(
                        nousGatewayAccount = work.nousGatewayAccount.copy(
                            isDisconnecting = false,
                            errorMessage = err.message ?: "Unable to disconnect Nous Portal account.",
                        ),
                    )
                }
            }
        }
    }

    fun assignModel(
        scope: String,
        provider: String,
        model: String,
        task: String = "",
        confirmExpensive: Boolean = false,
    ) {
        val cleanProvider = provider.trim()
        val cleanModel = model.trim()
        if (cleanProvider.isEmpty() || cleanModel.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isSavingModels = true, pendingModelConfirm = null) }
            try {
                val res = restClient.setModelAssignment(
                    machine = machine,
                    profile = profile,
                    request = ModelSetRequest(
                        scope = scope,
                        provider = cleanProvider,
                        model = cleanModel,
                        task = task,
                        confirmExpensiveModel = confirmExpensive,
                        profile = profile,
                    ),
                )
                if (res.confirmRequired == true) {
                    working.update(epoch) {
                        it.copy(
                            isSavingModels = false,
                            pendingModelConfirm = PendingRoutingModelConfirm(
                                scope = scope,
                                provider = cleanProvider,
                                model = cleanModel,
                                task = task,
                                message = res.confirmMessage ?: "Confirm switching to $cleanModel?",
                                machineId = machine.machineId,
                                profileName = profile,
                            ),
                        )
                    }
                    return@launch
                }
                refreshModelRouting(forceModelRefresh = false)
                if (scope == "main") {
                    refreshProfiles()
                }
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = HubNotice.info(
                            if (scope == "main") {
                                "Profile default model set to $cleanModel"
                            } else {
                                "Updated auxiliary model for ${task.ifBlank { "all tasks" }}"
                            },
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to assign model.",
                            retryAction = { assignModel(scope, provider, model, task, confirmExpensive) },
                        ),
                    )
                }
            }
        }
    }

    fun confirmPendingModelAssignment() {
        val pending = working.value.pendingModelConfirm ?: return
        val activeMachine = currentPrimaryMachine.get()
        if (activeMachine != null &&
            ((pending.machineId.isNotBlank() && activeMachine.machineId != pending.machineId) ||
                (pending.profileName.isNotBlank() && activeProfileSlug(activeMachine) != pending.profileName))
        ) {
            working.update {
                it.copy(
                    pendingModelConfirm = null,
                    notice = HubNotice.error("Switched host or profile before confirming model change"),
                )
            }
            return
        }
        assignModel(
            scope = pending.scope,
            provider = pending.provider,
            model = pending.model,
            task = pending.task,
            confirmExpensive = true,
        )
    }

    fun dismissPendingModelAssignment() {
        working.update { it.copy(pendingModelConfirm = null) }
    }

    fun resetAuxiliaryModel(task: String) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isSavingModels = true, pendingModelConfirm = null) }
            try {
                restClient.setModelAssignment(
                    machine = machine,
                    profile = profile,
                    request = ModelSetRequest(
                        scope = "auxiliary",
                        provider = "auto",
                        model = "auto",
                        task = task,
                        confirmExpensiveModel = false,
                        profile = profile,
                    ),
                )
                refreshModelRouting(forceModelRefresh = false)
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = HubNotice.info("Reset ${task.ifBlank { "auxiliary" }} to Auto"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to reset auxiliary model.",
                            retryAction = { resetAuxiliaryModel(task) },
                        ),
                    )
                }
            }
        }
    }

    fun saveMoaConfig(
        enabled: Boolean,
        referenceModels: List<MoaModelSlot>,
        aggregator: MoaModelSlot,
        degradedPolicy: String = "loud",
    ) {
        if (working.value.moaLoadFailed) {
            working.update {
                it.copy(
                    notice = HubNotice.error(
                        message = "Reload model routing before saving MoA configuration",
                        recoveryAction = HubRecoveryAction.RETRY,
                        retryAction = { refreshModelRouting(forceModelRefresh = false) },
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            val current = working.value.moaConfig
            working.update(epoch) { it.copy(isSavingModels = true) }
            try {
                val updated = restClient.updateMoaConfig(
                    machine = machine,
                    profile = profile,
                    request = MoaConfigUpdateRequest(
                        defaultPreset = current?.defaultPreset ?: "default",
                        activePreset = current?.activePreset.orEmpty(),
                        referenceModels = referenceModels,
                        aggregator = aggregator,
                        degradedReferencePolicy = degradedPolicy,
                        enabled = enabled,
                        profile = profile,
                    ),
                )
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        moaConfig = updated,
                        notice = HubNotice.info(
                            if (updated.enabled) "Saved Mixture-of-Agents routing" else "Disabled MoA routing",
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to save MoA configuration.",
                            retryAction = { saveMoaConfig(enabled, referenceModels, aggregator, degradedPolicy) },
                        ),
                    )
                }
            }
        }
    }

    fun saveFallbackProviders(entries: List<FallbackProviderEntry>) {
        if (working.value.fallbacksLoadFailed) {
            working.update {
                it.copy(
                    notice = HubNotice.error(
                        message = "Reload model routing before updating fallback providers",
                        recoveryAction = HubRecoveryAction.RETRY,
                        retryAction = { refreshModelRouting(forceModelRefresh = false) },
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isSavingModels = true) }
            try {
                val serialized = JsonArray(
                    entries.map { entry ->
                        JsonObject(
                            mapOf(
                                "provider" to JsonPrimitive(entry.provider.trim()),
                                "model" to JsonPrimitive(entry.model.trim()),
                            ),
                        )
                    },
                )
                restClient.updateGatewayConfig(
                    machine = machine,
                    profile = profile,
                    partialConfig = JsonObject(mapOf("fallback_providers" to serialized)),
                )
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        fallbackProviders = entries,
                        notice = HubNotice.info("Updated fallback routing (${entries.size})"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update fallback providers.",
                            retryAction = { saveFallbackProviders(entries) },
                        ),
                    )
                }
            }
        }
    }

    fun addCredentialPoolKey(
        provider: String,
        apiKey: String,
        label: String? = null,
    ) {
        val cleanProvider = provider.trim()
        val cleanKey = apiKey.trim()
        if (cleanProvider.isEmpty() || cleanKey.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isSavingModels = true) }
            try {
                restClient.addCredentialPoolEntry(
                    machine = machine,
                    profile = profile,
                    request = CredentialPoolAddRequest(
                        provider = cleanProvider,
                        apiKey = cleanKey,
                        label = label?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
                val refreshed = restClient.getCredentialPool(machine, profile)
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        credentialPool = refreshed.providers,
                        notice = HubNotice.info("Added credential to $cleanProvider pool"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to add credential.",
                        ),
                    )
                }
            }
        }
    }

    fun deleteCredentialPoolKey(
        provider: String,
        index: Int,
    ) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isSavingModels = true) }
            try {
                restClient.deleteCredentialPoolEntry(machine, profile, provider, index)
                val refreshed = restClient.getCredentialPool(machine, profile)
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        credentialPool = refreshed.providers,
                        notice = HubNotice.info("Removed credential #$index from $provider"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isSavingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to remove credential.",
                            retryAction = { deleteCredentialPoolKey(provider, index) },
                        ),
                    )
                }
            }
        }
    }

    // ── Pillar 4: Skills Hub, Toolsets, Plugins & MCP + OAuth Manager ────────────────────────────

    private fun refreshCapabilitiesSubTab(subTab: CapabilitiesSubTab) {
        when (subTab) {
            CapabilitiesSubTab.SKILLS -> refreshSkills()
            CapabilitiesSubTab.TOOLSETS -> refreshToolsets()
            CapabilitiesSubTab.PLUGINS -> refreshPlugins()
            CapabilitiesSubTab.MCP -> refreshMcpServers()
        }
    }

    fun refreshSkills() {
        skillsRefreshJob?.cancel()
        skillsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingSkills = true) }
            try {
                coroutineScope {
                    val installedDef = async {
                        runCatchingNonCancellation { restClient.listInstalledSkills(machine, profile) }
                    }
                    val officialDef = async {
                        runCatchingNonCancellation { restClient.getSkillHubOfficial(machine, profile).skills }
                    }
                    val updatesDef = async {
                        runCatchingNonCancellation { restClient.getSkillHubUpdates(machine, profile).updates }
                    }
                    val installedRes = installedDef.await()
                    val officialRes = officialDef.await()
                    val updatesRes = updatesDef.await()
                    val allFailed = installedRes.isFailure && officialRes.isFailure && updatesRes.isFailure
                    val err = installedRes.exceptionOrNull()
                        ?: officialRes.exceptionOrNull()
                        ?: updatesRes.exceptionOrNull()
                    working.update(epoch) { state ->
                        if (!matchesActiveCoordinates(machine.machineId, profile)) return@update state
                        state.copy(
                            isLoadingSkills = false,
                            installedSkills = installedRes.getOrNull() ?: state.installedSkills,
                            featuredHubSkills = officialRes.getOrNull() ?: state.featuredHubSkills,
                            availableSkillUpdates = updatesRes.getOrNull() ?: state.availableSkillUpdates,
                            notice = if (allFailed) {
                                err?.let {
                                    GatewayErrorMapper.map(
                                        throwable = it,
                                        fallbackMessage = "Unable to load skills.",
                                        retryAction = ::refreshSkills,
                                    )
                                } ?: HubNotice.error(
                                    message = "Unable to load skills.",
                                    recoveryAction = HubRecoveryAction.RETRY,
                                    retryAction = ::refreshSkills,
                                )
                            } else {
                                state.notice
                            },
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingSkills = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load skills.",
                            retryAction = ::refreshSkills,
                        ),
                    )
                }
            }
        }
    }

    fun onSkillHubSearchQueryChanged(query: String) {
        working.update { it.copy(skillHubSearchQuery = query) }
        if (query.trim().isEmpty()) {
            skillSearchJob?.cancel()
            working.update { it.copy(skillHubSearchResults = emptyList(), isSearchingSkillHub = false) }
        }
    }

    fun executeSkillHubSearch() {
        val query = working.value.skillHubSearchQuery.trim()
        if (query.isEmpty()) {
            skillSearchJob?.cancel()
            working.update { it.copy(skillHubSearchResults = emptyList(), isSearchingSkillHub = false) }
            return
        }
        skillSearchJob?.cancel()
        skillSearchJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isSearchingSkillHub = true) }
            try {
                val res = restClient.searchSkillHub(machine, profile, query = query, limit = 25)
                working.update(epoch) { state ->
                    if (!matchesActiveCoordinates(machine.machineId, profile) ||
                        state.skillHubSearchQuery.trim() != query
                    ) {
                        return@update state
                    }
                    state.copy(
                        isSearchingSkillHub = false,
                        skillHubSearchResults = res.results,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) { state ->
                    if (!matchesActiveCoordinates(machine.machineId, profile) ||
                        state.skillHubSearchQuery.trim() != query
                    ) {
                        return@update state
                    }
                    state.copy(
                        isSearchingSkillHub = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Skill search failed.",
                            retryAction = ::executeSkillHubSearch,
                        ),
                    )
                }
            }
        }
    }

    fun toggleSkill(skillName: String, enabled: Boolean) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { state ->
                state.copy(
                    installedSkills = state.installedSkills.map {
                        if (it.name == skillName) it.copy(enabled = enabled) else it
                    },
                )
            }
            runCatching {
                restClient.toggleSkill(machine, profile, skillName, enabled)
            }.onFailure { err ->
                refreshSkills()
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to toggle skill.",
                            retryAction = { toggleSkill(skillName, enabled) },
                        ),
                    )
                }
            }
        }
    }

    fun lockSkill(skillName: String, locked: Boolean) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            runCatchingNonCancellation {
                restClient.lockSkill(machine, profile, skillName, locked)
                working.update(epoch) { state ->
                    state.copy(
                        installedSkills = state.installedSkills.map {
                            if (it.name == skillName) it.copy(locked = locked) else it
                        },
                    )
                }
            }.onFailure { err ->
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to lock skill.",
                            retryAction = { lockSkill(skillName, locked) },
                        ),
                    )
                }
            }
        }
    }

    fun openSkillEditor(skillName: String) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) {
                it.copy(
                    skillEditor = SkillEditorState(
                        skillName = skillName,
                        isNew = false,
                        isLoading = true,
                        machineId = machine.machineId,
                        profileName = profile,
                    ),
                )
            }
            try {
                val res = restClient.getSkillContent(machine, profile, skillName)
                working.update(epoch) { state ->
                    if (state.skillEditor?.skillName != skillName ||
                        (state.skillEditor.machineId.isNotBlank() &&
                            !matchesActiveCoordinates(state.skillEditor.machineId, state.skillEditor.profileName))
                    ) {
                        return@update state
                    }
                    state.copy(
                        skillEditor = state.skillEditor.copy(
                            content = res.content,
                            isLoading = false,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        skillEditor = null,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to read SKILL.md.",
                            retryAction = { openSkillEditor(skillName) },
                        ),
                    )
                }
            }
        }
    }

    fun openNewSkillEditor() {
        val activeMachine = currentPrimaryMachine.get()
        working.update {
            it.copy(
                skillEditor = SkillEditorState(
                    skillName = "",
                    content = "---\nname: my-skill\ndescription: Short description\n---\n\n# Instructions\n",
                    isNew = true,
                    isLoading = false,
                    machineId = activeMachine?.machineId.orEmpty(),
                    profileName = activeMachine?.let(::activeProfileSlug).orEmpty(),
                ),
            )
        }
    }

    fun onSkillEditorChanged(
        name: String? = null,
        content: String? = null,
        category: String? = null,
    ) {
        working.update { state ->
            val ed = state.skillEditor ?: return@update state
            state.copy(
                skillEditor = ed.copy(
                    skillName = name ?: ed.skillName,
                    content = content ?: ed.content,
                    category = category ?: ed.category,
                ),
            )
        }
    }

    fun saveSkillEditor() {
        val editor = working.value.skillEditor ?: return
        val cleanName = editor.skillName.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            if ((editor.machineId.isNotBlank() && machine.machineId != editor.machineId) ||
                (editor.profileName.isNotBlank() && profile != editor.profileName)
            ) {
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.error("Switched host or profile since opening SKILL.md; aborting save"),
                    )
                }
                return@launch
            }
            working.update(epoch) { it.copy(skillEditor = editor.copy(isSaving = true)) }
            try {
                if (editor.isNew) {
                    restClient.createSkill(
                        machine = machine,
                        profile = profile,
                        name = cleanName,
                        content = editor.content,
                        category = editor.category.trim().takeIf { it.isNotEmpty() },
                    )
                } else {
                    restClient.updateSkillContent(
                        machine = machine,
                        profile = profile,
                        name = cleanName,
                        content = editor.content,
                    )
                }
                refreshSkills()
                working.update(epoch) {
                    it.copy(
                        skillEditor = null,
                        notice = HubNotice.info("Saved SKILL.md for $cleanName"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        skillEditor = editor.copy(isSaving = false),
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to save skill.",
                            retryAction = ::saveSkillEditor,
                        ),
                    )
                }
            }
        }
    }

    fun dismissSkillEditor() {
        working.update { it.copy(skillEditor = null) }
    }

    fun installHubSkill(identifier: String) {
        if (identifier.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val started = restClient.installHubSkill(machine, profile, identifier)
                pollBackgroundAction(machine, started.name, "Installing $identifier", epoch) {
                    refreshSkills()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Skill install failed.",
                            retryAction = { installHubSkill(identifier) },
                        ),
                    )
                }
            }
        }
    }

    fun uninstallSkill(skillName: String) {
        if (skillName.isBlank()) return
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val started = restClient.uninstallHubSkill(machine, profile, skillName)
                pollBackgroundAction(machine, started.name, "Removing $skillName", epoch) {
                    refreshSkills()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Skill uninstall failed.",
                            retryAction = { uninstallSkill(skillName) },
                        ),
                    )
                }
            }
        }
    }

    fun updateAllHubSkills() {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val started = restClient.updateHubSkills(machine, profile)
                pollBackgroundAction(machine, started.name.ifBlank { "skills-update" }, "Updating skills", epoch) {
                    refreshSkills()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Skill update failed.",
                            retryAction = ::updateAllHubSkills,
                        ),
                    )
                }
            }
        }
    }

    private fun pollBackgroundAction(
        machine: MachineEntity,
        actionName: String,
        label: String,
        epoch: Long,
        onComplete: () -> Unit,
    ) {
        bgActionPollJob?.cancel()
        bgActionPollJob = viewModelScope.launch {
            working.update(epoch) { it.copy(activeBackgroundActionLabel = label) }
            try {
                repeat(20) {
                    val status = runCatching {
                        restClient.getBackgroundActionStatus(machine, actionName)
                    }.getOrNull()
                    if (status == null || !status.running) {
                        val exitCode = status?.exitCode
                        val failed = exitCode != null && exitCode != 0
                        working.update(epoch) {
                            it.copy(
                                activeBackgroundActionLabel = null,
                                notice = if (failed) {
                                    HubNotice.error("$label failed (exit $exitCode)")
                                } else {
                                    HubNotice.info("$label complete")
                                },
                            )
                        }
                        if (isEpochCurrent(epoch)) onComplete()
                        return@launch
                    }
                    delay(1_000L)
                }
                working.update(epoch) { it.copy(activeBackgroundActionLabel = null) }
                if (isEpochCurrent(epoch)) onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }

    fun refreshToolsets() {
        toolsetsRefreshJob?.cancel()
        toolsetsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingToolsets = true) }
            try {
                val items = restClient.listToolsets(machine, profile)
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingToolsets = false,
                        toolsets = items,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingToolsets = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load toolsets.",
                            retryAction = ::refreshToolsets,
                        ),
                    )
                }
            }
        }
    }

    fun toggleToolset(toolsetName: String, enabled: Boolean) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { state ->
                state.copy(
                    toolsets = state.toolsets.map {
                        if (it.name == toolsetName) it.copy(enabled = enabled) else it
                    },
                )
            }
            runCatching {
                restClient.toggleToolset(machine, profile, toolsetName, enabled)
            }.onFailure { err ->
                refreshToolsets()
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to toggle toolset.",
                            retryAction = { toggleToolset(toolsetName, enabled) },
                        ),
                    )
                }
            }
        }
    }

    fun refreshPlugins() {
        pluginsRefreshJob?.cancel()
        pluginsRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingPlugins = true) }
            try {
                val plugins = runCatchingNonCancellation {
                    gatewaySessionEngine.sendRpc<PluginsManageParams, PluginsManageResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.PLUGINS_MANAGE,
                        params = PluginsManageParams(profile = profile, action = "list"),
                    ).plugins
                }.getOrElse {
                    restClient.getPluginsHub(machine, profile).plugins
                }
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingPlugins = false,
                        plugins = plugins,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingPlugins = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load plugins.",
                            retryAction = ::refreshPlugins,
                        ),
                    )
                }
            }
        }
    }

    fun togglePlugin(plugin: AgentPluginHubItem, enabled: Boolean) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { state ->
                state.copy(
                    plugins = state.plugins.map {
                        if (it.name == plugin.name) {
                            it.copy(
                                enabled = enabled,
                                runtimeStatus = if (enabled) "enabled" else "disabled",
                            )
                        } else {
                            it
                        }
                    },
                )
            }
            try {
                runCatching {
                    gatewaySessionEngine.sendRpc<PluginsManageParams, PluginsManageResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.PLUGINS_MANAGE,
                        params = PluginsManageParams(
                            profile = profile,
                            action = "toggle",
                            name = plugin.name,
                            key = plugin.key.takeIf { it.isNotBlank() },
                            enable = enabled,
                        ),
                    )
                }.getOrElse {
                    restClient.setAgentPluginEnabledRest(machine, plugin.name, enabled)
                }
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.info("${if (enabled) "Enabled" else "Disabled"} plugin ${plugin.name}"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                refreshPlugins()
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update plugin.",
                            retryAction = { togglePlugin(plugin, enabled) },
                        ),
                    )
                }
            }
        }
    }

    fun refreshMcpServers() {
        mcpRefreshJob?.cancel()
        mcpRefreshJob = viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { it.copy(isLoadingMcp = true) }
            try {
                coroutineScope {
                    val configsDef = async {
                        restClient.listMcpServers(machine, profile).servers
                    }
                    val statusDef = async {
                        runCatchingNonCancellation {
                            gatewaySessionEngine.sendRpc<McpServersStatusParams, McpServersStatusResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.MCP_SERVERS_STATUS,
                                params = McpServersStatusParams(profile = profile),
                            ).servers
                        }.getOrDefault(emptyList())
                    }
                    val configs = configsDef.await()
                    val statusesByName = statusDef.await().associateBy { it.name }
                    val existingByName = working.value.mcpServers.associateBy { it.name }
                    val merged = configs.map { cfg ->
                        val prev = existingByName[cfg.name]
                        MergedMcpServerEntry(
                            config = cfg,
                            liveStatus = statusesByName[cfg.name],
                            lastTestTools = prev?.lastTestTools,
                            lastTestError = prev?.lastTestError,
                        )
                    }
                    working.update(epoch) {
                        if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                        it.copy(
                            isLoadingMcp = false,
                            mcpServers = merged,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    if (!matchesActiveCoordinates(machine.machineId, profile)) return@update it
                    it.copy(
                        isLoadingMcp = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load MCP servers.",
                            retryAction = ::refreshMcpServers,
                        ),
                    )
                }
            }
        }
    }

    fun addMcpServer(
        name: String,
        isHttp: Boolean,
        urlOrCommand: String,
        argsText: String = "",
        authMode: String = "none",
        bearerToken: String = "",
    ) {
        val cleanName = name.trim()
        val cleanTarget = urlOrCommand.trim()
        if (cleanName.isEmpty() || cleanTarget.isEmpty()) return
        val parsedArgs = argsText.trim()
            .takeIf { it.isNotEmpty() }
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }

        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                restClient.createMcpServer(
                    machine = machine,
                    profile = profile,
                    request = McpServerCreateRequest(
                        name = cleanName,
                        url = if (isHttp) cleanTarget else null,
                        command = if (!isHttp) cleanTarget else null,
                        args = if (!isHttp) parsedArgs else null,
                        auth = if (isHttp) authMode else null,
                        bearerToken = if (isHttp && authMode == "header") {
                            bearerToken.trim().takeIf { it.isNotEmpty() }
                        } else {
                            null
                        },
                        profile = profile,
                    ),
                )
                refreshMcpServers()
                working.update(epoch) {
                    it.copy(
                        notice = HubNotice.info("Added MCP server '$cleanName'"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to add MCP server.",
                        ),
                    )
                }
            }
        }
    }

    fun toggleMcpServer(serverName: String, enabled: Boolean) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { state ->
                state.copy(
                    mcpServers = state.mcpServers.map { entry ->
                        if (entry.name == serverName) {
                            entry.copy(config = entry.config.copy(enabled = enabled))
                        } else {
                            entry
                        }
                    },
                )
            }
            runCatching {
                restClient.toggleMcpServer(machine, profile, serverName, enabled)
            }.onFailure { err ->
                refreshMcpServers()
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to toggle MCP server.",
                            retryAction = { toggleMcpServer(serverName, enabled) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteMcpServer(serverName: String) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                restClient.deleteMcpServer(machine, profile, serverName)
                working.update(epoch) { state ->
                    state.copy(
                        mcpServers = state.mcpServers.filterNot { it.name == serverName },
                        notice = HubNotice.info("Removed MCP server '$serverName'"),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to delete MCP server.",
                            retryAction = { deleteMcpServer(serverName) },
                        ),
                    )
                }
            }
        }
    }

    fun testMcpServer(serverName: String) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update(epoch) { state ->
                state.copy(
                    notice = state.notice?.takeUnless { n -> n.isError },
                    mcpServers = state.mcpServers.map {
                        if (it.name == serverName) it.copy(isTesting = true, lastTestError = null) else it
                    },
                )
            }
            try {
                val res = restClient.testMcpServer(machine, profile, serverName, refresh = true)
                val failedNotice = if (res.ok) {
                    null
                } else {
                    GatewayErrorMapper.mapRawErrorMessage(
                        raw = res.error?.let { "$serverName test failed: $it" },
                        fallbackMessage = "$serverName test failed: unreachable",
                        recoveryAction = HubRecoveryAction.RETRY,
                        retryAction = { testMcpServer(serverName) },
                    )
                }
                working.update(epoch) { state ->
                    state.copy(
                        mcpServers = state.mcpServers.map {
                            if (it.name == serverName) {
                                it.copy(
                                    isTesting = false,
                                    lastTestTools = if (res.ok) res.tools else null,
                                    lastTestError = failedNotice?.message,
                                )
                            } else {
                                it
                            }
                        },
                        notice = if (res.ok) {
                            HubNotice.info("$serverName ready (${res.tools.size} tools)")
                        } else {
                            failedNotice
                        },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                val mapped = GatewayErrorMapper.map(
                    throwable = err,
                    fallbackMessage = "MCP test failed.",
                    retryAction = { testMcpServer(serverName) },
                )
                working.update(epoch) { state ->
                    state.copy(
                        mcpServers = state.mcpServers.map {
                            if (it.name == serverName) {
                                it.copy(isTesting = false, lastTestError = mapped.message)
                            } else {
                                it
                            }
                        },
                        notice = mapped,
                    )
                }
            }
        }
    }

    fun reloadMcpServers() {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            working.update(epoch) { it.copy(isReloadingMcp = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<ReloadMcpParams, ReloadMcpResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.RELOAD_MCP,
                    params = ReloadMcpParams(confirm = true),
                )
                refreshMcpServers()
                working.update(epoch) {
                    it.copy(
                        isReloadingMcp = false,
                        notice = HubNotice.info(
                            res.message?.takeIf { m -> m.isNotBlank() } ?: "MCP servers reloaded",
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        isReloadingMcp = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to reload MCP.",
                            retryAction = ::reloadMcpServers,
                        ),
                    )
                }
            }
        }
    }

    fun startMcpOAuth(
        serverName: String,
        onLaunchAuthUrl: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val epoch = coordinateEpoch.get()
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val snapshot = restClient.startMcpOAuthFlow(machine, profile, serverName)
                working.update(epoch) { it.copy(activeMcpOAuthFlow = snapshot) }
                val authUrl = snapshot.authorizationUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                if (authUrl != null && isEpochCurrent(epoch)) {
                    onLaunchAuthUrl(authUrl)
                }
                if (snapshot.flowId.isNotBlank()) {
                    startMcpOAuthPolling(machine, profile, snapshot.flowId, epoch)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update(epoch) {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to start MCP OAuth.",
                            retryAction = { startMcpOAuth(serverName, onLaunchAuthUrl) },
                        ),
                    )
                }
            }
        }
    }

    private fun startMcpOAuthPolling(
        machine: MachineEntity,
        profile: String?,
        flowId: String,
        epoch: Long,
    ) {
        mcpOAuthPollJob?.cancel()
        mcpOAuthPollJob = viewModelScope.launch {
            repeat(45) {
                delay(2_000L)
                val poll = runCatching {
                    restClient.pollMcpOAuthFlow(machine, profile, flowId)
                }.getOrNull() ?: return@repeat
                working.update(epoch) { it.copy(activeMcpOAuthFlow = poll) }
                val normalizedStatus = poll.status.lowercase()
                if (normalizedStatus in setOf("complete", "completed", "approved", "authorized", "success")) {
                    working.update(epoch) {
                        it.copy(
                            activeMcpOAuthFlow = null,
                            notice = HubNotice.info("Authorized MCP server '${poll.serverName}'"),
                        )
                    }
                    if (isEpochCurrent(epoch)) refreshMcpServers()
                    return@launch
                }
                if (normalizedStatus in setOf("error", "failed", "expired", "cancelled")) {
                    working.update(epoch) {
                        it.copy(
                            activeMcpOAuthFlow = null,
                            notice = GatewayErrorMapper.mapRawErrorMessage(
                                raw = poll.error,
                                fallbackMessage = "MCP OAuth ${poll.status}",
                            ),
                        )
                    }
                    return@launch
                }
            }
        }
    }

    fun cancelMcpOAuth() {
        val flow = working.value.activeMcpOAuthFlow ?: return
        mcpOAuthPollJob?.cancel()
        working.update { it.copy(activeMcpOAuthFlow = null) }
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            runCatching {
                restClient.cancelMcpOAuthFlow(machine, activeProfileSlug(machine), flow.flowId)
            }
        }
    }

    // ── Pure Helpers ─────────────────────────────────────────────────────────────────────────────

    private suspend fun resolvePhoneNousAccountLabel(): String? {
        val creds = runCatchingNonCancellation {
            credentialVault?.getNousPortalCredentials()
        }.getOrNull() ?: return null
        if (!creds.hasAuthCredentials) return null
        val fromClaims = creds.accessToken?.let { decodeNousJwtClaims(it).displayLabel }
            ?.takeIf { it.isNotBlank() }
        return creds.accountLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?: fromClaims
            ?: creds.userId?.trim()?.takeIf { it.isNotEmpty() }
    }

    private suspend fun resolveMachine(): MachineEntity? =
        currentPrimaryMachine.get() ?: machineDao.getPrimaryMachine().also { currentPrimaryMachine.set(it) }

    private fun matchesActiveMachine(machineId: String): Boolean {
        val active = currentPrimaryMachine.get() ?: return true
        return active.machineId == machineId
    }

    private fun matchesActiveCoordinates(machineId: String, profileName: String): Boolean {
        val active = currentPrimaryMachine.get() ?: return true
        return active.machineId == machineId && activeProfileSlug(active) == profileName
    }

    private fun activeProfileSlug(machine: MachineEntity): String =
        machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

    companion object {
        const val MAX_ACTIVE_ROOM_EVENTS: Int = 300
        const val MIN_ROOM_MEMBERS: Int = 2
        const val MAX_ROOM_MEMBERS: Int = 6
        private const val APPROVAL_RULES_UNAVAILABLE_COPY: String =
            "Standing approval rules require a Hermes Gateway host with approval_rules_v1 enabled."

        fun validateRoomMembers(members: List<RoomMemberInput>): String? {
            if (members.size < MIN_ROOM_MEMBERS || members.size > MAX_ROOM_MEMBERS) {
                return "Group rooms require $MIN_ROOM_MEMBERS to $MAX_ROOM_MEMBERS agents."
            }
            val seenHandles = HashSet<String>()
            for (member in members) {
                val cleanHandle = member.handle.trim().removePrefix("@").lowercase()
                if (cleanHandle.isEmpty()) {
                    return "Every member needs a handle."
                }
                if (cleanHandle == "all" || cleanHandle == "everyone") {
                    return "Handles cannot be @all or @everyone."
                }
                if (!seenHandles.add(cleanHandle)) {
                    return "Duplicate handle @$cleanHandle."
                }
            }
            return null
        }

        fun mergeRoomEvents(
            existing: List<RoomEvent>,
            incoming: List<RoomEvent>,
        ): List<RoomEvent> {
            if (incoming.isEmpty()) return existing.takeLast(MAX_ACTIVE_ROOM_EVENTS)
            val byKey = LinkedHashMap<String, RoomEvent>(existing.size + incoming.size)
            for (evt in existing) {
                val key = if (evt.seq > 0L) "seq_${evt.seq}" else "id_${evt.eventId}"
                byKey[key] = evt
            }
            for (evt in incoming) {
                val key = if (evt.seq > 0L) "seq_${evt.seq}" else "id_${evt.eventId}"
                byKey[key] = evt
            }
            return byKey.values.sortedBy { it.seq }.takeLast(MAX_ACTIVE_ROOM_EVENTS)
        }

        fun parseFallbackProviders(config: JsonObject?): List<FallbackProviderEntry> {
            val raw = config?.get("fallback_providers") as? JsonArray ?: return emptyList()
            return raw.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val provider = (obj["provider"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val model = (obj["model"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (provider.isEmpty() && model.isEmpty()) {
                    null
                } else {
                    FallbackProviderEntry(provider = provider, model = model)
                }
            }
        }

        fun mergeOnDemandUsage(
            existingProviders: List<ModelOptionProvider>,
            usageProviders: List<ModelOptionProvider>,
        ): List<ModelOptionProvider> {
            val usageBySlug = usageProviders
                .mapNotNull { row ->
                    val slug = row.slug.trim().lowercase(Locale.ROOT)
                    val usage = row.usage ?: return@mapNotNull null
                    if (slug.isEmpty()) null else slug to usage
                }
                .toMap()
            if (usageBySlug.isEmpty()) return existingProviders
            return existingProviders.map { provider ->
                val fresh = usageBySlug[provider.slug.trim().lowercase(Locale.ROOT)] ?: return@map provider
                provider.copy(usage = fresh)
            }
        }

        fun cleanProviderQuotaName(name: String, slug: String): String {
            val base = name.trim().ifBlank { slug.trim() }
            return base
                .replace(Regex("""\s+plan$""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { slug }
        }

        fun formatQuotaWindowLabel(label: String): String {
            val trimmed = label.trim()
            if (trimmed.isEmpty()) return "Usage"
            return trimmed
                .replace(Regex("""\s+(window|allowance)$""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { trimmed }
        }

        fun formatUsedPercentLabel(usedPercent: Double, precision: Int?): String {
            val clamped = if (usedPercent.isFinite()) usedPercent.coerceIn(0.0, 100.0) else 0.0
            val p = (precision ?: 0).coerceIn(0, 1)
            val rounded = if (p == 0) {
                clamped.roundToInt().toDouble()
            } else {
                (clamped * 10.0).roundToInt() / 10.0
            }
            return if (p >= 1 && abs(rounded - rounded.roundToInt()) >= 0.05) {
                String.format(Locale.US, "%.1f%%", rounded)
            } else {
                "${rounded.roundToInt()}%"
            }
        }

        fun formatQuotaResetLabel(iso: String?, zoneId: ZoneId = ZoneId.systemDefault()): String {
            val clean = iso?.trim().orEmpty()
            if (clean.isEmpty()) return ""
            val instant = runCatching { OffsetDateTime.parse(clean).toInstant() }.getOrNull()
                ?: runCatching { Instant.parse(clean) }.getOrNull()
                ?: return ""
            return DateTimeFormatter.ofPattern("MMM d", Locale.US).format(instant.atZone(zoneId))
        }

        private fun formatQuotaResetMillis(epochMs: Long?, zoneId: ZoneId = ZoneId.systemDefault()): String {
            if (epochMs == null || epochMs <= 0L) return ""
            return DateTimeFormatter.ofPattern("MMM d", Locale.US)
                .format(Instant.ofEpochMilli(epochMs).atZone(zoneId))
        }

        fun buildQuotaRings(
            usageBars: UsageBarsResult?,
            providers: List<ModelOptionProvider>,
        ): List<QuotaRingMetric> {
            val rings = mutableListOf<QuotaRingMetric>()
            for (provider in providers) {
                val groupName = cleanProviderQuotaName(provider.name, provider.slug)
                provider.planUsage?.gauges.orEmpty().forEachIndexed { idx, gauge ->
                    val usedFraction = (1.0 - gauge.leftFraction).toFloat().coerceIn(0f, 1f)
                    val leftPct = (gauge.leftFraction * 100.0).roundToInt().coerceIn(0, 100)
                    rings += QuotaRingMetric(
                        id = "plan_${provider.slug}_$idx",
                        label = formatQuotaWindowLabel(gauge.label.ifBlank { "Allowance" }),
                        valueLabel = "$leftPct% left",
                        progress = usedFraction,
                        subtitle = provider.name,
                        isWarning = usedFraction >= 0.85f,
                        groupLabel = groupName,
                        resetLabel = formatQuotaResetMillis(gauge.resetsAtMs),
                        showProgressBar = true,
                        isUsedPercent = false,
                    )
                }
                val usage = provider.usage
                val warnThreshold = ((usage?.warnUsedPercent ?: 85.0) / 100.0).toFloat().coerceIn(0f, 1f)
                val windows = usage?.windows.orEmpty()
                windows.forEachIndexed { idx, win ->
                    val usedFrac = (win.usedPercent / 100.0).toFloat().coerceIn(0f, 1f)
                    rings += QuotaRingMetric(
                        id = "win_${provider.slug}_$idx",
                        label = formatQuotaWindowLabel(win.label),
                        valueLabel = formatUsedPercentLabel(win.usedPercent, usage?.precision),
                        progress = usedFrac,
                        subtitle = win.scope,
                        isWarning = usedFrac >= warnThreshold,
                        groupLabel = groupName,
                        resetLabel = formatQuotaResetLabel(win.resetsAt),
                        showProgressBar = true,
                        isUsedPercent = true,
                    )
                }
                if (
                    windows.isEmpty() &&
                    usage?.onDemand == true &&
                    usage.unavailable == true &&
                    usage.showUnavailable == true
                ) {
                    rings += QuotaRingMetric(
                        id = "unavailable_${provider.slug}",
                        label = "Usage",
                        valueLabel = "Unavailable",
                        progress = 0f,
                        subtitle = provider.name,
                        groupLabel = groupName,
                        showProgressBar = false,
                        isUnavailable = true,
                    )
                }
            }
            if (usageBars != null && usageBars.available) {
                val nousReset = usageBars.renewsDisplay?.trim().orEmpty()
                usageBars.planBar?.let { bar ->
                    val fraction = bar.fillFraction.toFloat().coerceIn(0f, 1f)
                    val pct = bar.pctUsed ?: (fraction * 100f).roundToInt()
                    rings += QuotaRingMetric(
                        id = "nous_plan",
                        label = usageBars.planName?.ifBlank { "Plan" } ?: "Plan",
                        valueLabel = bar.remainingDisplay.ifBlank { "${100 - pct}% left" },
                        progress = fraction,
                        subtitle = nousReset,
                        isWarning = fraction >= 0.85f,
                        groupLabel = "Nous",
                        resetLabel = nousReset,
                        showProgressBar = true,
                    )
                }
                usageBars.topupBar?.let { bar ->
                    val fraction = bar.fillFraction.toFloat().coerceIn(0f, 1f)
                    rings += QuotaRingMetric(
                        id = "nous_topup",
                        label = "Top-up",
                        valueLabel = bar.remainingDisplay.ifBlank { "${(fraction * 100f).roundToInt()}%" },
                        progress = fraction,
                        subtitle = bar.totalDisplay,
                        groupLabel = "Nous",
                        resetLabel = nousReset,
                        showProgressBar = false,
                    )
                }
            }
            return rings.distinctBy { it.id }.take(12)
        }

        private fun mergeGatewayOAuthProviders(
            response: GatewayOAuthProvidersListResponse?,
            previous: NousGatewayAccountState,
            phoneAccountLabel: String? = null,
            usageBarsPlanName: String? = null,
        ): NousGatewayAccountState {
            val resolvedPhoneLabel = phoneAccountLabel?.trim()?.takeIf { it.isNotEmpty() }
                ?: previous.phoneAccountLabel
            val provider = response?.providers?.firstOrNull { it.id.equals("nous", ignoreCase = true) }
                ?: return if (response != null) {
                    previous.copy(supported = false, phoneAccountLabel = resolvedPhoneLabel)
                } else {
                    previous.copy(phoneAccountLabel = resolvedPhoneLabel)
                }
            val st = provider.status
            val preservedEmail = if (st.loggedIn) {
                st.accountEmail?.trim()?.takeIf { it.isNotEmpty() } ?: previous.accountEmail
            } else {
                null
            }
            val resolvedPlan = usageBarsPlanName?.trim()?.takeIf { it.isNotEmpty() }
                ?: st.resolvedPlanLabel
            return previous.copy(
                supported = true,
                loggedIn = st.loggedIn,
                accountEmail = preservedEmail,
                planName = resolvedPlan,
                grantExpiresAt = st.grantExpiresAt?.trim()?.takeIf { it.isNotEmpty() },
                grantExpiring = st.grantExpiring,
                disconnectable = provider.disconnectable,
                disconnectHint = provider.disconnectHint?.trim()?.takeIf { it.isNotEmpty() },
                phoneAccountLabel = resolvedPhoneLabel,
                tokenPreview = st.tokenPreview?.trim()?.takeIf { it.isNotEmpty() },
                sourceLabel = st.sourceLabel?.trim()?.takeIf { it.isNotEmpty() },
                inheritedFromDefault = st.inherited,
                errorMessage = if (st.loggedIn) null else st.error ?: previous.errorMessage,
            )
        }
    }
}
