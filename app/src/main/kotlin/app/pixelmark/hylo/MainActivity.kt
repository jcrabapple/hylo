package app.pixelmark.hylo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.database.prefs.LastActiveSessionRecord
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.component.HyloContainedLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.security.AppLockController
import app.pixelmark.hylo.security.AppLockUiState
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.intent.StartNewChatSource
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.InboxPushTransport
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.chat.AuthenticatedGatewayMediaLoader
import app.pixelmark.hylo.ui.chat.CameraCaptureStorage
import app.pixelmark.hylo.ui.chat.ChatLinkPreviewRepository
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import app.pixelmark.hylo.ui.chat.ChatsHubViewModel
import app.pixelmark.hylo.ui.chat.LocalChatLinkPreviewFetcher
import app.pixelmark.hylo.ui.chat.LocalGatewayMediaLoader
import app.pixelmark.hylo.ui.chat.LocalLinkPreviewImageLoader
import app.pixelmark.hylo.ui.chat.voice.LocalHyloTtsEngine
import app.pixelmark.hylo.ui.chat.voice.TtsEngine
import app.pixelmark.hylo.ui.host.ConfigSubMode
import app.pixelmark.hylo.ui.host.HostControlTab
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.host.SecurityPrivacySettingsAction
import app.pixelmark.hylo.ui.common.EnforceCurrentWindowsFlagSecure
import app.pixelmark.hylo.ui.security.AppLockShieldScreen
import app.pixelmark.hylo.ui.inbox.HermesInboxViewModel
import app.pixelmark.hylo.ui.inbox.InboxFilterChip
import app.pixelmark.hylo.ui.inbox.InboxWorkspaceLane
import app.pixelmark.hylo.ui.inbox.rememberInboxHubBindings
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.onboarding.OnboardingScreen
import app.pixelmark.hylo.ui.onboarding.OnboardingViewModel
import app.pixelmark.hylo.ui.routines.RoutinesHubTab
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import app.pixelmark.hylo.ui.shell.OnboardingOverlayRequest
import app.pixelmark.hylo.ui.shell.routePhaseFiveAction
import app.pixelmark.hylo.ui.shell.StudioDeckShell
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import javax.inject.Inject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val _authBounceEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val authBounceEvents: SharedFlow<Unit> = _authBounceEvents.asSharedFlow()

    @Inject
    lateinit var chatLinkPreviewRepository: ChatLinkPreviewRepository

    @Inject
    lateinit var gatewayMediaLoader: AuthenticatedGatewayMediaLoader

    @Inject
    lateinit var liveUpdateManager: HyloLiveUpdateManager

    @Inject
    lateinit var inboxPushTransport: InboxPushTransport

    @Inject
    lateinit var appLockController: AppLockController

    @Inject
    lateinit var localTtsEngine: TtsEngine

    private val studioDeckViewModel: StudioDeckViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val launchedFromHistory = ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        val hasExplicitIncomingDeepLink = !launchedFromHistory && (
            isAuthCompleteIntent(intent) || HyloSystemIntents.parseSystemAction(this, intent) != null
        )
        val allowColdStartResume = savedInstanceState == null &&
            !launchedFromHistory &&
            !hasExplicitIncomingDeepLink
        if (savedInstanceState == null && !launchedFromHistory) {
            handleIncomingIntent(intent)
        }

        setContent {
            CompositionLocalProvider(
                LocalChatLinkPreviewFetcher provides chatLinkPreviewRepository,
                LocalLinkPreviewImageLoader provides chatLinkPreviewRepository.previewImageLoader,
                LocalGatewayMediaLoader provides gatewayMediaLoader,
                LocalHyloTtsEngine provides localTtsEngine,
            ) {
                HyloAppRoot(
                    studioDeckViewModel = studioDeckViewModel,
                    allowColdStartResume = allowColdStartResume,
                    onOpenAsBubble = liveUpdateManager::openSessionAsBubble,
                    inboxPushTransport = inboxPushTransport,
                    appLockController = appLockController,
                    onFlushDeferredActions = ::flushDeferredIncomingActions,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            handleIncomingIntent(intent)
        }
    }

    private fun handleIncomingIntent(candidate: Intent?) {
        handleAuthBounceIntent(candidate)
        val systemAction = HyloSystemIntents.parseSystemAction(this, candidate)
        if (systemAction != null) {
            // Clear consumed action/extras so configuration changes never replay it.
            HyloSystemIntents.clearConsumedSystemAction(candidate)
            val immediate = appLockController.enqueueOrReturnImmediate(systemAction)
            if (immediate != null) {
                studioDeckViewModel.submitSystemAction(immediate)
            }
        }
    }

    private fun handleAuthBounceIntent(candidate: Intent?) {
        if (isAuthCompleteIntent(candidate)) {
            // Clear the consumed deep-link data so rotation never replays stale auth bounce state.
            candidate?.data = null
            if (appLockController.enqueueOrReturnImmediateAuthBounce()) {
                _authBounceEvents.tryEmit(Unit)
            }
        }
    }

    private fun flushDeferredIncomingActions() {
        if (appLockController.consumeDeferredAuthBounce()) {
            _authBounceEvents.tryEmit(Unit)
        }
        appLockController.drainDeferredSystemActions().forEach { action ->
            studioDeckViewModel.submitSystemAction(action)
        }
    }

    companion object {
        const val AUTH_COMPLETE_SCHEME: String = "hylo"
        const val AUTH_COMPLETE_HOST: String = "auth-complete"

        fun isAuthCompleteIntent(intent: Intent?): Boolean {
            if (intent == null || intent.action != Intent.ACTION_VIEW) return false
            val uri = intent.data ?: return false
            return uri.scheme.equals(AUTH_COMPLETE_SCHEME, ignoreCase = true) &&
                uri.host.equals(AUTH_COMPLETE_HOST, ignoreCase = true)
        }
    }
}

@Composable
fun HyloAppRoot(
    studioDeckViewModel: StudioDeckViewModel = hiltViewModel(),
    allowColdStartResume: Boolean = false,
    onOpenAsBubble: (
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
    ) -> Boolean = { _, _, _, _, _ -> false },
    inboxPushTransport: InboxPushTransport? = null,
    appLockController: AppLockController? = null,
    onFlushDeferredActions: () -> Unit = {},
) {
    val deckState by studioDeckViewModel.uiState.collectAsStateWithLifecycle()
    val quickPhrases by studioDeckViewModel.quickPhrases.collectAsStateWithLifecycle()
    val starredMessages by studioDeckViewModel.machineStarredMessages.collectAsStateWithLifecycle()
    val pendingSystemAction by studioDeckViewModel.pendingSystemAction.collectAsStateWithLifecycle()
    val appLockState by if (appLockController != null) {
        appLockController.state.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(AppLockUiState(isInitialized = true, isLocked = false)) }
    }

    LaunchedEffect(
        appLockController,
        deckState.isInitialLoadComplete,
        deckState.preferences.appLockEnabled,
        deckState.preferences.appLockTimeout,
    ) {
        if (appLockController != null && deckState.isInitialLoadComplete) {
            appLockController.syncPreferences(
                appLockEnabled = deckState.preferences.appLockEnabled,
                appLockTimeout = deckState.preferences.appLockTimeout,
            )
        }
    }

    LaunchedEffect(appLockState.isInitialized, appLockState.isLocked) {
        if (appLockState.isInitialized && !appLockState.isLocked) {
            onFlushDeferredActions()
        }
    }

    val isAppLocked = appLockController != null &&
        deckState.isInitialLoadComplete &&
        (appLockState.isLocked || (!appLockState.isInitialized && deckState.preferences.appLockEnabled))

    val shouldEnforceRootSecure = deckState.isInitialLoadComplete && (
        deckState.preferences.hideFromRecentsEnabled ||
            deckState.preferences.appLockEnabled ||
            isAppLocked
    )
    if (shouldEnforceRootSecure) {
        EnforceCurrentWindowsFlagSecure()
    }

    val systemDark = isSystemInDarkTheme()
    val darkTheme = deckState.resolveDarkTheme(systemDark)

    val onboardingOverlay = deckState.onboardingOverlay
    val showOnboarding = deckState.isInitialLoadComplete &&
        (!deckState.hasPairedMachine || onboardingOverlay != null)

    val effectivePaletteSource = if (showOnboarding) {
        PaletteSource.Signature
    } else {
        deckState.resolvedPaletteSource
    }

    HyloExpressiveTheme(
        darkTheme = darkTheme,
        paletteSource = effectivePaletteSource,
        amoledBlack = deckState.preferences.amoledDark,
        calmerMotion = deckState.preferences.calmerMotion,
    ) {
        when {
            !deckState.isInitialLoadComplete -> {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloContainedLoadingIndicator(
                            modifier = Modifier.size(64.dp),
                            contentDescription = "Loading Hylo workspace",
                        )
                    }
                }
            }

            isAppLocked -> {
                AppLockShieldScreen(
                    onUnlocked = {
                        appLockController?.onUnlockSucceeded()
                        onFlushDeferredActions()
                    },
                    onAuthPromptActiveChange = { active ->
                        if (active) {
                            appLockController?.beginAuthenticationPrompt()
                        } else {
                            appLockController?.endAuthenticationPrompt()
                        }
                    },
                )
            }

            showOnboarding -> {
                val onboardingViewModel: OnboardingViewModel = hiltViewModel()
                val canReturnToDeck = deckState.hasPairedMachine

                LaunchedEffect(onboardingOverlay?.requestId) {
                    when (val req = onboardingOverlay) {
                        is OnboardingOverlayRequest.ReauthMachine -> {
                            onboardingViewModel.applyOverlayRequest(
                                requestId = req.requestId,
                                existingMachine = req.machine,
                            )
                        }
                        is OnboardingOverlayRequest.AddNewMachine -> {
                            onboardingViewModel.applyOverlayRequest(
                                requestId = req.requestId,
                                existingMachine = null,
                            )
                        }
                        null -> {
                            onboardingViewModel.applyOverlayRequest(
                                requestId = null,
                                existingMachine = null,
                            )
                        }
                    }
                }

                LaunchedEffect(pendingSystemAction?.eventId, onboardingOverlay?.requestId) {
                    val event = pendingSystemAction ?: return@LaunchedEffect
                    val pairAction = event.action as? HyloSystemAction.PairGateway ?: return@LaunchedEffect
                    onboardingViewModel.onUrlChanged(pairAction.rawUrl)
                    studioDeckViewModel.consumeSystemAction(event.eventId)
                }

                val dismissOnboarding = {
                    onboardingViewModel.abortOverlayFlows()
                    studioDeckViewModel.dismissOnboardingOverlay()
                }
                if (canReturnToDeck) {
                    BackHandler(onBack = dismissOnboarding)
                }

                OnboardingScreen(
                    viewModel = onboardingViewModel,
                    onOnboardingComplete = {
                        studioDeckViewModel.onOnboardingComplete()
                    },
                    onNavigateBack = if (canReturnToDeck) {
                        dismissOnboarding
                    } else {
                        null
                    },
                )
            }

            else -> {
                val context = LocalContext.current
                val coroutineScope = rememberCoroutineScope()
                val chatsHubViewModel: ChatsHubViewModel = hiltViewModel()
                val chatThreadViewModel: ChatThreadViewModel = hiltViewModel()
                val agentsStudioViewModel: AgentsStudioViewModel = hiltViewModel()
                val routinesViewModel: RoutinesViewModel = hiltViewModel()
                val hermesInboxViewModel: HermesInboxViewModel = hiltViewModel()
                val hostControlViewModel: HostControlViewModel = hiltViewModel()
                val hermesInboxState by hermesInboxViewModel.uiState.collectAsStateWithLifecycle()
                var pendingInboxPairUri by rememberSaveable { mutableStateOf<String?>(null) }

                val lifecycleOwner = LocalLifecycleOwner.current
                androidx.compose.runtime.DisposableEffect(lifecycleOwner, hermesInboxViewModel) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> hermesInboxViewModel.onAppForegrounded()
                            Lifecycle.Event.ON_STOP -> hermesInboxViewModel.onAppBackgrounded()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        hermesInboxViewModel.onAppBackgrounded()
                    }
                }

                val inboxBindings = rememberInboxHubBindings(
                    uiState = hermesInboxState,
                    viewModel = hermesInboxViewModel,
                    pushTransport = inboxPushTransport,
                    pendingPairUri = pendingInboxPairUri,
                    onConsumePendingPairUri = { pendingInboxPairUri = null },
                )
                var coldStartResumeHandled by rememberSaveable {
                    mutableStateOf(!allowColdStartResume)
                }

                LaunchedEffect(
                    coldStartResumeHandled,
                    pendingSystemAction?.eventId,
                    deckState.primaryMachine?.machineId,
                    deckState.preferences.resumeLastChatEnabled,
                    deckState.preferences.lastActiveSession,
                ) {
                    if (coldStartResumeHandled) return@LaunchedEffect
                    if (pendingSystemAction != null) {
                        coldStartResumeHandled = true
                        return@LaunchedEffect
                    }
                    val primaryId = deckState.primaryMachine?.machineId ?: return@LaunchedEffect
                    coldStartResumeHandled = true
                    val target = resolveColdStartResumeTarget(
                        allowColdStartResume = allowColdStartResume,
                        hasPendingSystemAction = false,
                        primaryMachineId = primaryId,
                        preferences = deckState.preferences,
                    ) ?: return@LaunchedEffect
                    if (!chatThreadViewModel.uiState.value.hasActiveSession) {
                        studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                        chatThreadViewModel.openExistingSession(
                            machineId = target.machineId,
                            profileName = target.profileName,
                            sessionId = target.sessionId,
                            fallbackTitle = target.title,
                            fallbackModel = target.model,
                            isAutoResume = true,
                        )
                    }
                }

                LaunchedEffect(
                    pendingSystemAction?.eventId,
                    deckState.primaryMachine?.machineId,
                    deckState.profiles,
                    deckState.connectionStatus,
                ) {
                    val event = pendingSystemAction ?: return@LaunchedEffect
                    when (val action = event.action) {
                        is HyloSystemAction.SelectDestination -> {
                            studioDeckViewModel.selectDestination(action.destination)
                            if (action.configCategory ==
                                app.pixelmark.hylo.system.intent.HyloSystemIntents.ANDROID16_SYSTEM_CATEGORY_KEY
                            ) {
                                studioDeckViewModel.openSettings(
                                    app.pixelmark.hylo.ui.settings.AppSettingsSubScreen.ANDROID_16_SYSTEM,
                                )
                            } else if (!action.configCategory.isNullOrBlank()) {
                                hostControlViewModel.selectTab(HostControlTab.CONFIG)
                                hostControlViewModel.selectConfigSubMode(ConfigSubMode.SCHEMA)
                                hostControlViewModel.selectConfigCategory(action.configCategory)
                            }
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.OpenSession -> {
                            val machineId = action.machineId.ifBlank {
                                deckState.primaryMachine?.machineId.orEmpty()
                            }
                            if (machineId.isBlank()) {
                                return@LaunchedEffect
                            }
                            studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                            chatThreadViewModel.openExistingSession(
                                machineId = machineId,
                                profileName = action.profileName.ifBlank { deckState.activeProfileName },
                                sessionId = action.sessionId,
                                fallbackTitle = action.title,
                                fallbackModel = action.model,
                            )
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.StartNewChat -> {
                            if (action.requiresConfirmation) {
                                return@LaunchedEffect
                            }
                            if (deckState.primaryMachine == null ||
                                deckState.connectionStatus !is ConnectionStatus.Connected
                            ) {
                                return@LaunchedEffect
                            }
                            val appContext = context.applicationContext
                            if (action.appendToActiveChat && !chatThreadViewModel.uiState.value.activeSessionId.isNullOrBlank()) {
                                studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                                if (!action.initialText.isNullOrBlank()) {
                                    val currentDraft = chatThreadViewModel.uiState.value.draftText
                                    val nextDraft = if (currentDraft.isBlank()) {
                                        action.initialText
                                    } else {
                                        "$currentDraft\n\n${action.initialText}"
                                    }
                                    chatThreadViewModel.onDraftChanged(nextDraft)
                                    chatThreadViewModel.flushCurrentDraft()
                                    if (action.textWasTruncated) {
                                        Toast.makeText(
                                            appContext,
                                            "Selection trimmed to 16 KB",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                                action.cachedImagePaths.forEach { path ->
                                    chatThreadViewModel.attachCameraPhoto(File(path))
                                }
                                if (action.sharedImageUris.isNotEmpty()) {
                                    chatThreadViewModel.attachPhotos(action.sharedImageUris)
                                }
                                if (action.sharedFileUris.isNotEmpty()) {
                                    chatThreadViewModel.attachFiles(action.sharedFileUris)
                                }
                                studioDeckViewModel.consumeSystemAction(event.eventId)
                                return@LaunchedEffect
                            }
                            studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                            // Flush any unsent draft from the currently open chat before switching.
                            chatThreadViewModel.flushCurrentDraft()
                            chatsHubViewModel.createNewChat(
                                profileOverride = action.profileOverride,
                                onError = {
                                    cleanupCachedShareImages(appContext, action.cachedImagePaths)
                                },
                            ) { machineId, profileName, snapshot ->
                                chatThreadViewModel.openCreatedSession(
                                    machineId = machineId,
                                    profileName = profileName,
                                    snapshot = snapshot,
                                    draftTextOverride = action.initialText,
                                )
                                if (!action.initialText.isNullOrBlank()) {
                                    chatThreadViewModel.flushCurrentDraft()
                                    if (action.textWasTruncated) {
                                        Toast.makeText(
                                            appContext,
                                            "Selection trimmed to 16 KB",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                                action.cachedImagePaths.forEach { path ->
                                    chatThreadViewModel.attachCameraPhoto(File(path))
                                }
                                if (action.sharedImageUris.isNotEmpty()) {
                                    chatThreadViewModel.attachPhotos(action.sharedImageUris)
                                }
                                if (action.sharedFileUris.isNotEmpty()) {
                                    chatThreadViewModel.attachFiles(action.sharedFileUris)
                                }
                            }
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.PairGateway -> {
                            studioDeckViewModel.requestAddMachine()
                            if (deckState.isDemoModeActive) {
                                studioDeckViewModel.consumeSystemAction(event.eventId)
                            }
                        }

                        is HyloSystemAction.OpenHermesInbox -> {
                            if (deckState.preferences.showInboxTabInNav) {
                                studioDeckViewModel.selectDestination(TopLevelDestination.INBOX)
                            } else {
                                studioDeckViewModel.selectDestination(TopLevelDestination.ROUTINES)
                                routinesViewModel.selectTab(RoutinesHubTab.INBOX)
                            }
                            hermesInboxViewModel.updateSearchQuery("")
                            hermesInboxViewModel.selectProfile(null)
                            hermesInboxViewModel.selectInboxFilter(InboxFilterChip.ALL)
                            val targetLane = when (action.lane?.lowercase()) {
                                "delivery", "digests" -> {
                                    hermesInboxViewModel.selectTypeFilter("digest")
                                    InboxWorkspaceLane.INBOX
                                }
                                "activity" -> {
                                    hermesInboxViewModel.selectTypeFilter(null)
                                    InboxWorkspaceLane.ACTIVITY
                                }
                                else -> {
                                    hermesInboxViewModel.selectTypeFilter(null)
                                    InboxWorkspaceLane.INBOX
                                }
                            }
                            hermesInboxViewModel.selectLane(targetLane)
                            action.remoteItemId?.let { id -> hermesInboxViewModel.openItem(id) }
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.PairHermesInbox -> {
                            if (deckState.preferences.showInboxTabInNav) {
                                studioDeckViewModel.selectDestination(TopLevelDestination.INBOX)
                            } else {
                                studioDeckViewModel.selectDestination(TopLevelDestination.ROUTINES)
                                routinesViewModel.selectTab(RoutinesHubTab.INBOX)
                            }
                            pendingInboxPairUri = action.rawPairUri
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.OpenBrowserHandoff,
                        is HyloSystemAction.OpenTeammate,
                        is HyloSystemAction.OpenLivingBoard,
                        -> {
                            val handled = routePhaseFiveAction(
                                action = action,
                                primaryMachineId = deckState.primaryMachine?.machineId.orEmpty(),
                                availableProfiles = deckState.profiles,
                                deck = studioDeckViewModel,
                                chatsHub = chatsHubViewModel,
                                chatThread = chatThreadViewModel,
                                agents = agentsStudioViewModel,
                            )
                            if (handled) {
                                studioDeckViewModel.consumeSystemAction(event.eventId)
                            }
                        }
                    }
                }

                val shareConfirmationEvent = pendingSystemAction?.takeIf { event ->
                    val startAction = event.action as? HyloSystemAction.StartNewChat
                    startAction?.requiresConfirmation == true && deckState.primaryMachine != null
                }
                if (shareConfirmationEvent != null) {
                    val shareAction = shareConfirmationEvent.action as HyloSystemAction.StartNewChat
                    val shareChatState by chatThreadViewModel.uiState.collectAsStateWithLifecycle()
                    val hasActiveChat = !shareChatState.activeSessionId.isNullOrBlank()
                    var appendToActive by remember(shareConfirmationEvent.eventId) { mutableStateOf(false) }
                    var selectedQuickIntent by remember(shareConfirmationEvent.eventId) { mutableStateOf("as_is") }
                    var selectedProfile by remember(shareConfirmationEvent.eventId) {
                        mutableStateOf(
                            shareAction.profileOverride?.takeIf { it.isNotBlank() }
                                ?: deckState.activeProfileName,
                        )
                    }
                    val dialogTitle = when {
                        appendToActive -> "Add to active chat?"
                        shareAction.source == StartNewChatSource.PROCESS_TEXT -> "Ask @$selectedProfile"
                        else -> "Share to a new chat with @$selectedProfile?"
                    }
                    val quickIntentOptions = listOf(
                        Triple("as_is", "As-is", ""),
                        Triple("summarize", "Summarize", "Summarize this:\n\n"),
                        Triple("explain", "Explain", "Explain this clearly:\n\n"),
                        Triple("review", "Review", "Review this for issues and suggestions:\n\n"),
                        Triple("tasks", "Extract tasks", "Extract action items from this:\n\n"),
                    )
                    AlertDialog(
                        onDismissRequest = {
                            studioDeckViewModel.consumeSystemAction(shareConfirmationEvent.eventId)
                        },
                        title = {
                            Text(dialogTitle)
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!shareAction.initialText.isNullOrBlank()) {
                                    Text(
                                        text = shareAction.initialText,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        quickIntentOptions.forEach { (intentKey, intentLabel, _) ->
                                            FilterChip(
                                                selected = selectedQuickIntent == intentKey,
                                                onClick = { selectedQuickIntent = intentKey },
                                                label = { Text(intentLabel, maxLines = 1, softWrap = false) },
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                    .testTag("incoming_chat_intent_$intentKey"),
                                            )
                                        }
                                    }
                                }
                                if (shareAction.textWasTruncated) {
                                    Text(
                                        text = "Trimmed to 16 KB to fit the composer draft.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (hasActiveChat) {
                                    Text(
                                        text = "Destination",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilterChip(
                                            selected = !appendToActive,
                                            onClick = { appendToActive = false },
                                            label = { Text("New chat", maxLines = 1, softWrap = false) },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                .testTag("incoming_chat_dest_new"),
                                        )
                                        FilterChip(
                                            selected = appendToActive,
                                            onClick = { appendToActive = true },
                                            label = { Text("Active chat", maxLines = 1, softWrap = false) },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                .testTag("incoming_chat_dest_active"),
                                        )
                                    }
                                }
                                if (!appendToActive && deckState.profiles.size > 1) {
                                    Text(
                                        text = "Target agent",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        deckState.profiles.forEach { profile ->
                                            FilterChip(
                                                selected = profile.profileName == selectedProfile,
                                                onClick = { selectedProfile = profile.profileName },
                                                label = { Text(profile.displayLabel()) },
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                    .testTag("incoming_chat_profile_chip_${profile.profileName}"),
                                            )
                                        }
                                    }
                                }
                                if (shareAction.sharedImageUris.isNotEmpty()) {
                                    val count = shareAction.sharedImageUris.size
                                    Text(
                                        text = if (count == 1) {
                                            "1 shared image attached"
                                        } else {
                                            "$count shared images attached"
                                        },
                                    )
                                }
                                if (shareAction.droppedImageCount > 0) {
                                    Text(
                                        text = "${shareAction.droppedImageCount} additional image(s) skipped (max ${HyloSystemIntents.MAX_SHARED_IMAGES})",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (shareAction.sharedFileUris.isNotEmpty()) {
                                    val count = shareAction.sharedFileUris.size
                                    Text(
                                        text = if (count == 1) {
                                            "1 shared file attached"
                                        } else {
                                            "$count shared files attached"
                                        },
                                    )
                                }
                                if (shareAction.droppedFileCount > 0) {
                                    Text(
                                        text = "${shareAction.droppedFileCount} additional file(s) skipped (max ${HyloSystemIntents.MAX_SHARED_FILES})",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (deckState.connectionStatus !is ConnectionStatus.Connected) {
                                    Text(
                                        text = "Connecting to host — chat will open automatically once connected.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    studioDeckViewModel.consumeSystemAction(shareConfirmationEvent.eventId)
                                    val appContext = context.applicationContext
                                    val prefix = quickIntentOptions
                                        .firstOrNull { it.first == selectedQuickIntent }
                                        ?.third
                                        .orEmpty()
                                    val resolvedText = shareAction.initialText?.takeIf { it.isNotBlank() }?.let { raw ->
                                        if (prefix.isNotEmpty()) "$prefix$raw" else raw
                                    }
                                    coroutineScope.launch {
                                        val (cachedPaths, remainingUris) = if (shareAction.sharedImageUris.isNotEmpty()) {
                                            copySharedImageUrisToCache(
                                                context = appContext,
                                                uris = shareAction.sharedImageUris,
                                            )
                                        } else {
                                            emptyList<String>() to emptyList()
                                        }
                                        // Re-queue without confirmation so LaunchedEffect opens the chat
                                        // immediately if connected or as soon as connection establishes.
                                        studioDeckViewModel.submitSystemAction(
                                            shareAction.copy(
                                                initialText = resolvedText,
                                                sharedImageUris = remainingUris,
                                                cachedImagePaths = cachedPaths,
                                                profileOverride = selectedProfile,
                                                appendToActiveChat = appendToActive,
                                                requiresConfirmation = false,
                                            ),
                                        )
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text(if (appendToActive) "Add to chat" else "Start chat")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    studioDeckViewModel.consumeSystemAction(shareConfirmationEvent.eventId)
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text("Cancel")
                            }
                        },
                    )
                }

                StudioDeckShell(
                    uiState = deckState,
                    onSelectDestination = studioDeckViewModel::selectDestination,
                    onSelectAgentProfile = studioDeckViewModel::selectAgentProfile,
                    onOpenAgentSwitcher = studioDeckViewModel::openAgentSwitcher,
                    onDismissAgentSwitcher = studioDeckViewModel::dismissAgentSwitcher,
                    onOpenAppearanceSheet = studioDeckViewModel::openAppearanceSheet,
                    onDismissAppearanceSheet = studioDeckViewModel::dismissAppearanceSheet,
                    onOpenMachineSheet = studioDeckViewModel::openMachineDiagnosticsSheet,
                    onDismissMachineSheet = studioDeckViewModel::dismissMachineDiagnosticsSheet,
                    onSelectPrimaryMachine = studioDeckViewModel::switchPrimaryMachine,
                    onThemeModeChange = studioDeckViewModel::setThemeMode,
                    onPaletteSourceChange = studioDeckViewModel::setPaletteSource,
                    onAmoledDarkChange = studioDeckViewModel::setAmoledDark,
                    onCalmerMotionChange = studioDeckViewModel::setCalmerMotion,
                    onLinkPreviewsChange = studioDeckViewModel::setLinkPreviewsEnabled,
                    onCronNotificationsChange = studioDeckViewModel::setCronNotificationsEnabled,
                    onShowInboxTabInNavChange = studioDeckViewModel::setShowInboxTabInNav,
                    onAppModeChange = studioDeckViewModel::setAppMode,
                    onChatSettingsAction = studioDeckViewModel::applyChatSettingsAction,
                    onNotificationSettingsAction = studioDeckViewModel::applyNotificationSettingsAction,
                    onSecurityPrivacySettingsAction = { action ->
                        if (action is SecurityPrivacySettingsAction.SetAppLockEnabled) {
                            appLockController?.onAppLockSettingConfirmed(action.enabled)
                        }
                        studioDeckViewModel.applySecurityPrivacySettingsAction(action)
                    },
                    onAuthPromptActiveChange = { active ->
                        if (active) {
                            appLockController?.beginAuthenticationPrompt()
                        } else {
                            appLockController?.endAuthenticationPrompt()
                        }
                    },
                    onOpenSettings = { studioDeckViewModel.openSettings() },
                    onSelectSettingsSubScreen = studioDeckViewModel::selectSettingsSubScreen,
                    onDismissSettings = studioDeckViewModel::dismissSettings,
                    onSystemReliabilityAction = studioDeckViewModel::applySystemReliabilityAction,
                    onClearSettingsError = studioDeckViewModel::clearSettingsError,
                    onUpdateChatDisplayOverrides = studioDeckViewModel::updateChatDisplayOverrides,
                    onClearChatDisplayOverrides = studioDeckViewModel::clearChatDisplayOverrides,
                    onToggleStarModel = studioDeckViewModel::toggleStarredModel,
                    onReconnect = studioDeckViewModel::reconnect,
                    onRequestReauth = studioDeckViewModel::requestReauth,
                    onRequestAddMachine = studioDeckViewModel::requestAddMachine,
                    onRequestExitDemo = studioDeckViewModel::requestExitDemo,
                    onConfirmExitDemo = studioDeckViewModel::confirmExitDemo,
                    onDismissExitDemoDialog = studioDeckViewModel::dismissExitDemoDialog,
                    chatsHubViewModel = chatsHubViewModel,
                    chatThreadViewModel = chatThreadViewModel,
                    agentsStudioViewModel = agentsStudioViewModel,
                    routinesViewModel = routinesViewModel,
                    hostControlViewModel = hostControlViewModel,
                    inboxBindings = inboxBindings,
                    onRemoveMachine = studioDeckViewModel::removeMachine,
                    quickPhrases = quickPhrases,
                    onDismissQuickPhrasesSheet = studioDeckViewModel::dismissQuickPhrasesSheet,
                    onSaveQuickPhrase = studioDeckViewModel::saveQuickPhrase,
                    onDeleteQuickPhrase = studioDeckViewModel::deleteQuickPhrase,
                    onTogglePinQuickPhrase = studioDeckViewModel::togglePinQuickPhrase,
                    onMoveQuickPhrase = studioDeckViewModel::moveQuickPhrase,
                    starredMessages = starredMessages,
                    onUnstarMessage = studioDeckViewModel::unstarMessage,
                    onOpenAsBubble = onOpenAsBubble,
                    onDismissPermissionPrompt = studioDeckViewModel::dismissPostConnectionPermissionPrompt,
                    onClearPermissionPromptPending = studioDeckViewModel::clearPostConnectionPermissionPromptPending,
                )
            }
        }
    }
}

private const val MAX_SHARED_IMAGE_CACHE_BYTES: Long = 25L * 1024L * 1024L
internal const val LAST_ACTIVE_SESSION_MAX_AGE_MS: Long = 7L * 24L * 60L * 60L * 1_000L

internal fun resolveColdStartResumeTarget(
    allowColdStartResume: Boolean,
    hasPendingSystemAction: Boolean,
    primaryMachineId: String?,
    preferences: UserPreferences,
    nowEpochMs: Long = System.currentTimeMillis(),
    maxAgeMs: Long = LAST_ACTIVE_SESSION_MAX_AGE_MS,
): LastActiveSessionRecord? {
    if (!allowColdStartResume || hasPendingSystemAction) return null
    if (primaryMachineId.isNullOrBlank() || !preferences.resumeLastChatEnabled) return null
    val last = preferences.lastActiveSession ?: return null
    if (last.machineId != primaryMachineId || last.sessionId.isBlank()) return null
    if (last.updatedAtEpochMs <= 0L) return null
    val ageMs = nowEpochMs - last.updatedAtEpochMs
    if (ageMs !in 0L..maxAgeMs) return null
    return last
}

internal fun cleanupCachedShareImages(
    context: Context,
    paths: List<String>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) {
    if (paths.isEmpty()) return
    val appContext = context.applicationContext
    val pathsCopy = paths.toList()
    scope.launch(ioDispatcher) {
        pathsCopy.forEach { path ->
            CameraCaptureStorage.deleteIfInsideCameraCaptureDir(appContext, path)
        }
    }
}

private suspend fun copySharedImageUrisToCache(
    context: Context,
    uris: List<Uri>,
): Pair<List<String>, List<Uri>> = withContext(Dispatchers.IO) {
    val captureDir = CameraCaptureStorage.cameraCaptureDir(context)
    val cachedPaths = mutableListOf<String>()
    val remainingUris = mutableListOf<Uri>()
    val resolver = context.contentResolver
    uris.forEach { uri ->
        val ext = when (resolver.getType(uri)?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val destFile = File(
            captureDir,
            "hylo_share_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext",
        )
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_SHARED_IMAGE_CACHE_BYTES) {
                            throw IllegalStateException("Shared image exceeds size limit")
                        }
                        output.write(buffer, 0, read)
                    }
                }
                total > 0L
            } ?: false
        }.getOrDefault(false)
        if (copied) {
            cachedPaths += destFile.absolutePath
        } else {
            destFile.delete()
            remainingUris += uri
        }
    }
    cachedPaths to remainingUris
}
