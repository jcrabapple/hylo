package app.pixelmark.hylo.ui.shell

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.network.ClientCertRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.demo.DemoActionCopy
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.demo.DemoModeController
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncScheduler
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.system.widget.WidgetInboxCache
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.host.SystemReliabilityAction
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.settings.AppSettingsSubScreen
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

data class PendingSystemActionEvent(
    val eventId: Long,
    val action: HyloSystemAction,
)

private data class LocalShellOverlayState(
    val destination: TopLevelDestination = TopLevelDestination.CHATS,
    val isAgentSwitcherOpen: Boolean = false,
    val isAppearanceSheetOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val settingsSubScreen: AppSettingsSubScreen? = null,
    val settingsErrorMessage: String? = null,
    val isMachineSheetOpen: Boolean = false,
    val isQuickPhrasesSheetOpen: Boolean = false,
    val onboardingOverlay: OnboardingOverlayRequest? = null,
    val isExitDemoDialogOpen: Boolean = false,
    val isExitingDemo: Boolean = false,
    val exitDemoErrorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StudioDeckViewModel internal constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val preferencesRepository: HyloPreferencesRepository,
    private val connectionStateFlow: StateFlow<ConnectionStatus>,
    private val connectAction: (String) -> Unit,
    private val reconnectAction: () -> Unit,
    private val disconnectAction: () -> Unit = {},
    private val onClearMachineCredentials: suspend (String) -> Unit = {},
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val appContext: Context? = null,
    private val onPurgeMachineRuntimeState: (String) -> Unit = {},
    private val chatDraftsRepository: ChatDraftsRepository? = null,
    private val quickPhrasesRepository: QuickPhrasesRepository? = null,
    private val messageFavoritesRepository: MessageFavoritesRepository? = null,
    private val startKeepAliveService: (Context) -> Boolean = HyloTeammateKeepAliveService::start,
    private val demoModeController: DemoModeController? = null,
    private val clientCertRegistry: ClientCertRegistry? = null,
    private val pendingAttentionCountFlow: Flow<Int> = flowOf(0),
    private val onUnpairInboxServer: (suspend (String) -> Unit)? = null,
    private val onDisableInboxPush: ((String) -> Unit)? = null,
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        preferencesRepository: HyloPreferencesRepository,
        chatDraftsRepository: ChatDraftsRepository,
        quickPhrasesRepository: QuickPhrasesRepository,
        messageFavoritesRepository: MessageFavoritesRepository,
        gatewaySessionEngine: GatewaySessionEngine,
        credentialVault: CredentialVault,
        liveUpdateManager: HyloLiveUpdateManager,
        demoModeController: DemoModeController,
        clientCertRegistry: ClientCertRegistry,
        hermesInboxRepository: app.pixelmark.hylo.ui.inbox.HermesInboxRepository,
        inboxPushTransport: app.pixelmark.hylo.system.notifications.InboxPushTransport,
        savedStateHandle: SavedStateHandle,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        preferencesRepository = preferencesRepository,
        connectionStateFlow = gatewaySessionEngine.connectionState,
        connectAction = { machineId -> gatewaySessionEngine.connect(machineId = machineId, force = false) },
        reconnectAction = { gatewaySessionEngine.reconnect() },
        disconnectAction = { gatewaySessionEngine.disconnect() },
        onClearMachineCredentials = { machineId ->
            credentialVault.deleteCredentials(machineId)
            credentialVault.deleteInboxCredentials(machineId)
        },
        savedStateHandle = savedStateHandle,
        appContext = context,
        onPurgeMachineRuntimeState = { machineId ->
            gatewaySessionEngine.clearMachineWatermarks(machineId)
            liveUpdateManager.clearMachineState(machineId)
        },
        chatDraftsRepository = chatDraftsRepository,
        quickPhrasesRepository = quickPhrasesRepository,
        messageFavoritesRepository = messageFavoritesRepository,
        demoModeController = demoModeController,
        clientCertRegistry = clientCertRegistry,
        pendingAttentionCountFlow = gatewaySessionEngine.pendingServerRequests
            .map { it.size }
            .distinctUntilChanged(),
        onUnpairInboxServer = { machineId ->
            try {
                hermesInboxRepository.unpairServer(machineId)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // Best-effort remote revoke during local host deletion.
            }
        },
        onDisableInboxPush = { _ ->
            try {
                inboxPushTransport.unregisterDistributor(context)
            } catch (_: Throwable) {
                // Best-effort distributor cleanup during local host deletion.
            }
        },
    )

    internal constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        preferencesRepository: HyloPreferencesRepository,
        gatewaySessionEngine: GatewaySessionEngine,
        credentialVault: CredentialVault,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        preferencesRepository = preferencesRepository,
        connectionStateFlow = gatewaySessionEngine.connectionState,
        connectAction = { machineId -> gatewaySessionEngine.connect(machineId = machineId, force = false) },
        reconnectAction = { gatewaySessionEngine.reconnect() },
        disconnectAction = { gatewaySessionEngine.disconnect() },
        onClearMachineCredentials = { machineId -> credentialVault.deleteCredentials(machineId) },
        savedStateHandle = savedStateHandle,
        onPurgeMachineRuntimeState = { machineId ->
            gatewaySessionEngine.clearMachineWatermarks(machineId)
        },
    )

    private val initialDestination = savedStateHandle.get<String>(KEY_DESTINATION)
        ?.let { raw -> TopLevelDestination.entries.firstOrNull { it.name == raw } }
        ?: TopLevelDestination.CHATS

    private val overlayState = MutableStateFlow(LocalShellOverlayState(destination = initialDestination))
    private val overlayRequestCounter = AtomicLong(0L)

    private val machinesFlow = machineDao.observeMachines()
    private val primaryMachineFlow = machineDao.observePrimaryMachine()

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId == null) {
                flowOf(emptyList<AgentProfileEntity>())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    val uiState: StateFlow<StudioDeckUiState> = combine(
        combine(machinesFlow, primaryMachineFlow, profilesFlow) { machines, primary, profiles ->
            Triple(machines, primary ?: machines.firstOrNull(), profiles)
        },
        preferencesRepository.preferences,
        connectionStateFlow,
        overlayState,
        pendingAttentionCountFlow,
    ) { (machines, primaryMachine, profiles), preferences, connectionStatus, overlay, pendingAttentionCount ->
        val resolvedDestination = if (!preferences.showInboxTabInNav && overlay.destination == TopLevelDestination.INBOX) {
            TopLevelDestination.ROUTINES
        } else {
            overlay.destination
        }
        StudioDeckUiState(
            isInitialLoadComplete = true,
            machines = machines,
            primaryMachine = primaryMachine,
            profiles = profiles,
            preferences = preferences,
            connectionStatus = connectionStatus,
            currentDestination = resolvedDestination,
            pendingAttentionCount = pendingAttentionCount,
            isAgentSwitcherOpen = overlay.isAgentSwitcherOpen,
            isAppearanceSheetOpen = overlay.isAppearanceSheetOpen,
            isSettingsOpen = overlay.isSettingsOpen,
            settingsSubScreen = overlay.settingsSubScreen,
            settingsErrorMessage = overlay.settingsErrorMessage,
            isMachineSheetOpen = overlay.isMachineSheetOpen,
            isQuickPhrasesSheetOpen = overlay.isQuickPhrasesSheetOpen,
            onboardingOverlay = overlay.onboardingOverlay,
            isExitDemoDialogOpen = overlay.isExitDemoDialogOpen,
            isExitingDemo = overlay.isExitingDemo,
            exitDemoErrorMessage = overlay.exitDemoErrorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StudioDeckUiState(currentDestination = initialDestination),
    )

    val quickPhrases: StateFlow<List<QuickPhrase>> =
        (quickPhrasesRepository?.phrases ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    val machineStarredMessages: StateFlow<List<StarredMessageRecord>> = primaryMachineFlow
        .map { it?.machineId.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            val repo = messageFavoritesRepository
            if (machineId.isBlank() || repo == null) {
                flowOf(emptyList())
            } else {
                repo.observeForMachine(machineId)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun unstarMessage(record: StarredMessageRecord) {
        val repo = messageFavoritesRepository ?: return
        viewModelScope.launch {
            repo.removeFavorite(
                machineId = record.machineId,
                profileName = record.profileName,
                sessionId = record.sessionId,
                messageId = record.messageId,
            )
        }
    }

    init {
        viewModelScope.launch {
            primaryMachineFlow
                .map { it?.machineId }
                .distinctUntilChanged()
                .collect { primaryMachineId ->
                    if (!primaryMachineId.isNullOrBlank()) {
                        val currentStatus = connectionStateFlow.value
                        val alreadyReauthForSameMachine = currentStatus is ConnectionStatus.ReauthRequired &&
                            currentStatus.machineId == primaryMachineId
                        if (!alreadyReauthForSameMachine) {
                            connectAction(primaryMachineId)
                        }
                    }
                }
        }
    }

    private val systemReliabilityMutex = Mutex()

    fun selectDestination(destination: TopLevelDestination) {
        savedStateHandle[KEY_DESTINATION] = destination.name
        overlayState.update {
            it.copy(
                destination = destination,
                isSettingsOpen = false,
                settingsSubScreen = null,
                settingsErrorMessage = null,
            )
        }
    }

    private companion object {
        const val KEY_DESTINATION: String = "studio_destination"
    }

    fun openAgentSwitcher() {
        overlayState.update { it.copy(isAgentSwitcherOpen = true) }
    }

    fun dismissAgentSwitcher() {
        overlayState.update { it.copy(isAgentSwitcherOpen = false) }
    }

    fun openAppearanceSheet() {
        overlayState.update { it.copy(isAppearanceSheetOpen = true) }
    }

    fun dismissAppearanceSheet() {
        overlayState.update { it.copy(isAppearanceSheetOpen = false) }
    }

    fun openSettings(subScreen: AppSettingsSubScreen? = null) {
        overlayState.update { it.copy(isSettingsOpen = true, settingsSubScreen = subScreen) }
    }

    fun selectSettingsSubScreen(subScreen: AppSettingsSubScreen?) {
        overlayState.update { it.copy(settingsSubScreen = subScreen) }
    }

    fun dismissSettings() {
        overlayState.update {
            it.copy(
                isSettingsOpen = false,
                settingsSubScreen = null,
                settingsErrorMessage = null,
            )
        }
    }

    fun clearSettingsError() {
        overlayState.update { it.copy(settingsErrorMessage = null) }
    }

    fun openMachineDiagnosticsSheet() {
        overlayState.update { it.copy(isMachineSheetOpen = true) }
    }

    fun dismissMachineDiagnosticsSheet() {
        overlayState.update { it.copy(isMachineSheetOpen = false) }
    }

    fun openQuickPhrasesSheet() {
        overlayState.update { it.copy(isQuickPhrasesSheetOpen = true) }
    }

    fun dismissQuickPhrasesSheet() {
        overlayState.update { it.copy(isQuickPhrasesSheetOpen = false) }
    }

    fun saveQuickPhrase(phrase: QuickPhrase) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.savePhrase(phrase)
        }
    }

    fun deleteQuickPhrase(id: String) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.deletePhrase(id)
        }
    }

    fun togglePinQuickPhrase(id: String) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.togglePinned(id)
        }
    }

    fun moveQuickPhrase(id: String, moveUp: Boolean) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.movePhrase(id, moveUp)
        }
    }

    fun requestAddMachine() {
        if (uiState.value.isDemoModeActive) {
            overlayState.update {
                it.copy(
                    isMachineSheetOpen = false,
                    isExitDemoDialogOpen = true,
                    exitDemoErrorMessage = null,
                )
            }
            return
        }
        val nextId = overlayRequestCounter.incrementAndGet()
        overlayState.update {
            it.copy(
                isMachineSheetOpen = false,
                onboardingOverlay = OnboardingOverlayRequest.AddNewMachine(requestId = nextId),
            )
        }
    }

    fun requestExitDemo() {
        if (!uiState.value.isDemoModeActive) return
        overlayState.update {
            it.copy(
                isMachineSheetOpen = false,
                isExitDemoDialogOpen = true,
                exitDemoErrorMessage = null,
            )
        }
    }

    fun dismissExitDemoDialog() {
        if (overlayState.value.isExitingDemo) return
        overlayState.update {
            it.copy(
                isExitDemoDialogOpen = false,
                exitDemoErrorMessage = null,
            )
        }
    }

    fun confirmExitDemo() {
        if (overlayState.value.isExitingDemo) return
        viewModelScope.launch {
            overlayState.update {
                it.copy(
                    isExitingDemo = true,
                    exitDemoErrorMessage = null,
                )
            }
            try {
                val controller = demoModeController
                if (controller != null) {
                    controller.exitDemoMode()
                } else {
                    removeDemoRowsFallback()
                }
                savedStateHandle[KEY_DESTINATION] = TopLevelDestination.CHATS.name
                overlayState.value = LocalShellOverlayState(destination = TopLevelDestination.CHATS)
            } catch (cancelled: CancellationException) {
                overlayState.update { it.copy(isExitingDemo = false) }
                throw cancelled
            } catch (_: Throwable) {
                overlayState.update {
                    it.copy(
                        isExitingDemo = false,
                        exitDemoErrorMessage = DemoActionCopy.EXIT_FAILED,
                    )
                }
            }
        }
    }

    private suspend fun removeDemoRowsFallback() {
        val machineId = DemoModeConstants.DEMO_MACHINE_ID
        disconnectAction()
        onClearMachineCredentials(machineId)
        machineDao.deleteAndPromoteNextPrimary(machineId)
        preferencesRepository.clearPinnedTodayBoard()
        preferencesRepository.clearCachedLivingBriefJson()
        preferencesRepository.clearAllChatDisplayOverrides()
        preferencesRepository.clearAllRoutineAlertOverrides()
        preferencesRepository.clearLastActiveSession(machineId)
        chatDraftsRepository?.clearDraftsForMachine(machineId)
        messageFavoritesRepository?.clearForMachine(machineId)
        onPurgeMachineRuntimeState(machineId)
        preferencesRepository.setDemoModeActive(false)
    }

    fun requestReauth(machine: MachineEntity?) {
        val nextId = overlayRequestCounter.incrementAndGet()
        overlayState.update {
            it.copy(
                isMachineSheetOpen = false,
                onboardingOverlay = OnboardingOverlayRequest.ReauthMachine(
                    requestId = nextId,
                    machine = machine,
                ),
            )
        }
    }

    fun dismissOnboardingOverlay() {
        overlayState.update { it.copy(onboardingOverlay = null) }
    }

    fun onOnboardingComplete() {
        dismissOnboardingOverlay()
        if (uiState.value.isDemoModeActive) return
        viewModelScope.launch {
            preferencesRepository.markPostConnectionPermissionPromptPending()
        }
    }

    fun selectAgentProfile(profileName: String) {
        val targetMachineId = uiState.value.primaryMachine?.machineId ?: return
        overlayState.update { it.copy(isAgentSwitcherOpen = false) }
        viewModelScope.launch {
            machineDao.updateActiveProfile(
                machineId = targetMachineId,
                profileName = profileName,
            )
        }
    }

    fun switchPrimaryMachine(machineId: String) {
        overlayState.update { it.copy(isMachineSheetOpen = false) }
        viewModelScope.launch {
            machineDao.switchPrimaryMachine(machineId)
            connectAction(machineId)
        }
    }

    fun updateMachineClientCertAlias(machineId: String, alias: String?) {
        if (machineId.isBlank() || DemoModeConstants.isDemoMachineId(machineId)) return
        val normalized = alias?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            val target = machineDao.getMachineById(machineId) ?: return@launch
            machineDao.updateClientCertAlias(
                machineId = machineId,
                clientCertAlias = normalized,
            )
            clientCertRegistry?.setPairedHostAlias(
                machineId = machineId,
                baseUrl = target.baseUrl,
                alias = normalized,
            )
            if (uiState.value.primaryMachine?.machineId == machineId) {
                reconnectAction()
            }
        }
    }

    fun removeMachine(machineId: String) {
        if (machineId.isBlank()) return
        if (DemoModeConstants.isDemoMachineId(machineId)) {
            confirmExitDemo()
            return
        }
        overlayState.update { it.copy(isMachineSheetOpen = false) }
        viewModelScope.launch {
            val activeConnectedId = when (val status = connectionStateFlow.value) {
                is ConnectionStatus.Connected -> status.machineId
                is ConnectionStatus.Connecting -> status.machineId
                is ConnectionStatus.Reconnecting -> status.machineId
                is ConnectionStatus.ReauthRequired -> status.machineId
                ConnectionStatus.Disconnected -> null
            }
            val wasPrimary = uiState.value.primaryMachine?.machineId == machineId
            val isLastMachine = uiState.value.machines.size <= 1
            if (activeConnectedId == machineId || wasPrimary) {
                disconnectAction()
            }
            if (isLastMachine) {
                onDisableInboxPush?.invoke(machineId)
            }
            onUnpairInboxServer?.invoke(machineId)
            onClearMachineCredentials(machineId)
            clientCertRegistry?.removePairedMachine(machineId)
            machineDao.deleteAndPromoteNextPrimary(machineId)
            if (wasPrimary || isLastMachine) {
                preferencesRepository.clearPinnedTodayBoard()
                preferencesRepository.clearCachedLivingBriefJson()
                preferencesRepository.clearAllChatDisplayOverrides()
                preferencesRepository.clearAllRoutineAlertOverrides()
            }
            preferencesRepository.clearLastActiveSession(machineId)
            chatDraftsRepository?.clearDraftsForMachine(machineId)
            messageFavoritesRepository?.clearForMachine(machineId)
            onPurgeMachineRuntimeState(machineId)
            appContext?.let { ctx ->
                WidgetInboxCache.clearMachine(ctx, machineId)
                HyloWidgetUpdater.refreshAllWidgetsAsync(ctx)
            }
        }
    }

    fun reconnect() {
        reconnectAction()
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setPaletteSource(source: PaletteSourceMode) {
        viewModelScope.launch {
            preferencesRepository.setPaletteSource(source)
        }
    }

    fun setAmoledDark(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAmoledDark(enabled)
        }
    }

    private val systemActionSeq = AtomicLong(0L)
    private val _pendingSystemAction = MutableStateFlow<PendingSystemActionEvent?>(null)
    val pendingSystemAction: StateFlow<PendingSystemActionEvent?> = _pendingSystemAction.asStateFlow()

    fun submitSystemAction(action: HyloSystemAction) {
        _pendingSystemAction.value = PendingSystemActionEvent(
            eventId = systemActionSeq.incrementAndGet(),
            action = action,
        )
    }

    fun consumeSystemAction(eventId: Long) {
        val current = _pendingSystemAction.value
        if (current != null && current.eventId == eventId) {
            _pendingSystemAction.value = null
        }
    }

    fun setCalmerMotion(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setCalmerMotion(enabled)
        }
    }

    fun setLinkPreviewsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLinkPreviewsEnabled(enabled)
        }
    }

    fun setCronNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setCronNotificationsEnabled(enabled)
        }
    }

    fun setAppMode(mode: AppExperienceMode) {
        viewModelScope.launch {
            preferencesRepository.setAppMode(mode)
        }
    }

    fun setShowInboxTabInNav(show: Boolean) {
        if (!show && overlayState.value.destination == TopLevelDestination.INBOX) {
            savedStateHandle[KEY_DESTINATION] = TopLevelDestination.ROUTINES.name
            overlayState.update { it.copy(destination = TopLevelDestination.ROUTINES) }
        }
        viewModelScope.launch {
            preferencesRepository.setShowInboxTabInNav(show)
        }
    }

    fun applyChatSettingsAction(action: ChatSettingsAction) {
        viewModelScope.launch {
            when (action) {
                is ChatSettingsAction.SetChatStyle -> preferencesRepository.setChatStyle(action.style)
                ChatSettingsAction.OpenQuickPhrases -> openQuickPhrasesSheet()
                is ChatSettingsAction.SetResumeLastChat ->
                    preferencesRepository.setResumeLastChatEnabled(action.enabled)
                is ChatSettingsAction.SetDismissKeyboardOnSend ->
                    preferencesRepository.setDismissKeyboardOnSend(action.enabled)
                is ChatSettingsAction.SetShowWorkspaceLocationInHeader ->
                    preferencesRepository.setShowWorkspaceLocationInHeader(action.enabled)
                is ChatSettingsAction.SetStreamReplies ->
                    preferencesRepository.setStreamReplies(action.enabled)
                is ChatSettingsAction.SetDefaultShowToolCalls ->
                    preferencesRepository.setDefaultShowToolCalls(action.enabled)
                is ChatSettingsAction.SetDefaultShowThinking ->
                    preferencesRepository.setDefaultShowThinking(action.enabled)
                is ChatSettingsAction.SetDefaultFoldFinishedTurns ->
                    preferencesRepository.setDefaultFoldFinishedTurns(action.enabled)
                is ChatSettingsAction.SetDefaultLinkPreviews ->
                    preferencesRepository.setLinkPreviewsEnabled(action.enabled)
                is ChatSettingsAction.SetDefaultShowMemoryUpdates ->
                    preferencesRepository.setDefaultShowMemoryUpdates(action.enabled)
                is ChatSettingsAction.SetOpenLinksInApp ->
                    preferencesRepository.setOpenLinksInApp(action.enabled)
                is ChatSettingsAction.SetShowRoomActivityEmoji ->
                    preferencesRepository.setShowRoomActivityEmoji(action.enabled)
                is ChatSettingsAction.SetShowConversationMinimap ->
                    preferencesRepository.setShowConversationMinimap(action.enabled)
                is ChatSettingsAction.SetReadingFontFamily ->
                    preferencesRepository.setReadingFontFamily(action.family)
                is ChatSettingsAction.SetReadingTextScalePercent ->
                    preferencesRepository.setReadingTextScalePercent(action.percent)
                is ChatSettingsAction.SetReadingLineSpacing ->
                    preferencesRepository.setReadingLineSpacing(action.spacing)
                is ChatSettingsAction.SetReadingParagraphSpacing ->
                    preferencesRepository.setReadingParagraphSpacing(action.spacing)
                is ChatSettingsAction.SetReadingCodeScalePercent ->
                    preferencesRepository.setReadingCodeScalePercent(action.percent)
                is ChatSettingsAction.SetReadingWrapCodeLines ->
                    preferencesRepository.setReadingWrapCodeLines(action.wrap)
                is ChatSettingsAction.SetReadingWideTextSpacing ->
                    preferencesRepository.setReadingWideTextSpacing(action.wide)
                ChatSettingsAction.ResetReadingTypography ->
                    preferencesRepository.resetReadingTypography()
                is ChatSettingsAction.SetTtsSpeechRate ->
                    preferencesRepository.setTtsSpeechRate(action.rate)
                is ChatSettingsAction.SetTtsVoiceName ->
                    preferencesRepository.setTtsVoiceName(action.voiceName)
                is ChatSettingsAction.SetTtsAutoStopOnDictation ->
                    preferencesRepository.setTtsAutoStopOnDictation(action.enabled)
                is ChatSettingsAction.SetUserProfile ->
                    preferencesRepository.setUserProfile(
                        displayName = action.displayName,
                        avatarFilePath = action.avatarFilePath,
                    )
            }
        }
    }

    fun applyNotificationSettingsAction(action: NotificationSettingsAction) {
        viewModelScope.launch {
            when (action) {
                is NotificationSettingsAction.SetChatRepliesEnabled ->
                    preferencesRepository.setChatRepliesNotificationsEnabled(action.enabled)
                is NotificationSettingsAction.SetChatApprovalsEnabled ->
                    preferencesRepository.setChatApprovalsNotificationsEnabled(action.enabled)
                is NotificationSettingsAction.SetChatBubblesEnabled ->
                    preferencesRepository.setChatBubblesEnabled(action.enabled)
                is NotificationSettingsAction.SetRoutineNotificationMode ->
                    preferencesRepository.setRoutineNotificationMode(action.mode)
                is NotificationSettingsAction.SetRoutineApprovalsEnabled ->
                    preferencesRepository.setRoutineApprovalsNotificationsEnabled(action.enabled)
                is NotificationSettingsAction.SetRoutineAlertOverride ->
                    preferencesRepository.setRoutineAlertOverride(action.routineKey, action.override)
                NotificationSettingsAction.ClearAllRoutineAlertOverrides ->
                    preferencesRepository.clearAllRoutineAlertOverrides()
            }
        }
    }

    fun applySystemReliabilityAction(action: SystemReliabilityAction) {
        viewModelScope.launch {
            systemReliabilityMutex.withLock {
                if (uiState.value.isDemoModeActive) {
                    when (action) {
                        is SystemReliabilityAction.SetKeepTeammateAlertsLive -> {
                            overlayState.update {
                                it.copy(
                                    settingsErrorMessage = if (action.enabled) {
                                        DemoActionCopy.KEEP_ALIVE_DISABLED
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                        is SystemReliabilityAction.SetBackgroundPeriodicSyncEnabled -> {
                            appContext?.let { HyloBackgroundSyncScheduler.cancel(it) }
                            overlayState.update {
                                it.copy(
                                    settingsErrorMessage = if (action.enabled) {
                                        DemoActionCopy.GENERIC_FALLBACK
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                    return@withLock
                }
                when (action) {
                    is SystemReliabilityAction.SetKeepTeammateAlertsLive -> {
                        if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
                            try {
                                preferencesRepository.setKeepTeammateAlertsLiveEnabled(false)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                // Best-effort guard reset on Play builds.
                            }
                            appContext?.let { HyloTeammateKeepAliveService.markStopRequestedAndStop(it) }
                            overlayState.update {
                                it.copy(
                                    settingsErrorMessage = if (action.enabled) {
                                        "Persistent keep-alive service is not available in the Google Play build. Periodic background sync remains active."
                                    } else {
                                        null
                                    },
                                )
                            }
                            return@withLock
                        }
                        try {
                            preferencesRepository.setKeepTeammateAlertsLiveEnabled(action.enabled)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (err: Throwable) {
                            overlayState.update {
                                it.copy(
                                    settingsErrorMessage = err.message
                                        ?: "Could not save keep-alive preference.",
                                )
                            }
                            return@withLock
                        }
                        val ctx = appContext ?: return@withLock
                        if (action.enabled) {
                            val started = startKeepAliveService(ctx)
                            if (started) {
                                overlayState.update { it.copy(settingsErrorMessage = null) }
                            } else {
                                try {
                                    preferencesRepository.setKeepTeammateAlertsLiveEnabled(false)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Throwable) {
                                    // Keep error surfaced below even if revert write fails.
                                }
                                overlayState.update {
                                    it.copy(
                                        settingsErrorMessage = "Could not start keep-alive service. Check Android background or notification restrictions.",
                                    )
                                }
                            }
                        } else {
                            HyloTeammateKeepAliveService.markStopRequestedAndStop(ctx)
                            overlayState.update { it.copy(settingsErrorMessage = null) }
                        }
                    }

                    is SystemReliabilityAction.SetBackgroundPeriodicSyncEnabled -> {
                        try {
                            preferencesRepository.setBackgroundPeriodicSyncEnabled(action.enabled)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (err: Throwable) {
                            overlayState.update {
                                it.copy(
                                    settingsErrorMessage = err.message
                                        ?: "Could not save background sync preference.",
                                )
                            }
                            return@withLock
                        }
                        val ctx = appContext ?: return@withLock
                        try {
                            HyloBackgroundSyncScheduler.reconcile(ctx, action.enabled)
                            overlayState.update { it.copy(settingsErrorMessage = null) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (err: Throwable) {
                            overlayState.update {
                                it.copy(
                                    settingsErrorMessage = err.message
                                        ?: "Could not update background sync schedule.",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun updateChatDisplayOverrides(
        sessionKey: String,
        overrides: ChatDisplayOverrides,
    ) {
        viewModelScope.launch {
            preferencesRepository.setChatDisplayOverrides(sessionKey, overrides)
        }
    }

    fun clearChatDisplayOverrides(sessionKey: String) {
        viewModelScope.launch {
            preferencesRepository.clearChatDisplayOverrides(sessionKey)
        }
    }

    fun toggleStarredModel(starKey: String) {
        viewModelScope.launch {
            preferencesRepository.toggleStarredModel(starKey)
        }
    }

    fun dismissPostConnectionPermissionPrompt() {
        viewModelScope.launch {
            preferencesRepository.setPostConnectionPermissionPromptDismissed(true)
        }
    }

    fun clearPostConnectionPermissionPromptPending() {
        viewModelScope.launch {
            preferencesRepository.clearPostConnectionPermissionPromptPending()
        }
    }
}
