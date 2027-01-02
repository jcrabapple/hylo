package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.pixelmark.hylo.MainActivity
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.component.HyloSpotlightMenuState
import app.pixelmark.hylo.core.designsystem.component.LocalHyloSpotlightMenuState
import app.pixelmark.hylo.ui.common.LocalUserProfile
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.system.intent.HyloBubbleChatArgs
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import javax.inject.Inject

/**
 * Dedicated unexported Activity embedded inside Android Conversation Bubbles (`BubbleMetadata`).
 *
 * Strictly validates the internal HMAC-free random token extra on launch and `onNewIntent` before
 * rendering any session content, and tracks bubble visibility independently of
 * `ForegroundActivityTracker` so only the visible bubbled session suppresses notifications.
 */
@AndroidEntryPoint
class HyloBubbleChatActivity : ComponentActivity() {

    @Inject
    lateinit var chatLinkPreviewRepository: ChatLinkPreviewRepository

    @Inject
    lateinit var gatewayMediaLoader: AuthenticatedGatewayMediaLoader

    @Inject
    lateinit var gatewaySessionEngine: GatewaySessionEngine

    @Inject
    lateinit var liveUpdateManager: HyloLiveUpdateManager

    @Inject
    lateinit var preferencesRepository: HyloPreferencesRepository

    private val chatThreadViewModel: ChatThreadViewModel by viewModels()
    private val chatsHubViewModel: ChatsHubViewModel by viewModels()

    private val activeArgsState = mutableStateOf<HyloBubbleChatArgs?>(null)
    private var visibleBubbleKey: Pair<String, String>? = null
    private var isStarted: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = resolveAuthorizedLaunch(this, intent)
        if (args == null) {
            finish()
            return
        }
        activeArgsState.value = args
        ensureGatewayConnected(args.machineId)
        enableEdgeToEdge()

        setContent {
            val currentArgs by activeArgsState
            val launchArgs = currentArgs ?: return@setContent
            val preferences by preferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = UserPreferences())
            val chatThreadState by chatThreadViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(launchArgs.machineId, launchArgs.profileName, launchArgs.sessionId) {
                chatThreadViewModel.openExistingSession(
                    machineId = launchArgs.machineId,
                    profileName = launchArgs.profileName,
                    sessionId = launchArgs.sessionId,
                    fallbackTitle = launchArgs.title,
                    fallbackModel = launchArgs.model,
                )
            }

            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (preferences.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val activeSeedArgb = chatThreadState.availableProfiles
                .firstOrNull { it.profileName == chatThreadState.profileName }
                ?.seedColorArgb
            val paletteSource = when (preferences.paletteSource) {
                PaletteSourceMode.AGENT_SEED -> {
                    if (activeSeedArgb != null) PaletteSource.AgentSeed(activeSeedArgb)
                    else PaletteSource.Signature
                }
                PaletteSourceMode.DYNAMIC_WALLPAPER -> PaletteSource.Dynamic
                PaletteSourceMode.HYLO_SIGNATURE -> PaletteSource.Signature
            }
            val spotlightMenuState = remember { HyloSpotlightMenuState() }
            val sessionKey = chatThreadState.sessionSettingsKey
            val displaySettings = preferences.resolveChatDisplay(sessionKey)
            val displayOverrides = sessionKey?.let {
                preferences.chatDisplayOverrides[it]
            } ?: ChatDisplayOverrides()
            val mediaScope = remember(
                chatThreadState.machineId,
                chatThreadState.profileName,
                chatThreadState.storedSessionId,
                chatThreadState.activeSessionId,
                launchArgs.machineId,
                launchArgs.profileName,
                launchArgs.sessionId,
            ) {
                GatewayMediaScope(
                    machineId = chatThreadState.machineId.ifBlank { launchArgs.machineId },
                    profile = chatThreadState.profileName.ifBlank { launchArgs.profileName },
                    sessionId = chatThreadState.storedSessionId?.takeIf { it.isNotBlank() }
                        ?: chatThreadState.activeSessionId?.takeIf { it.isNotBlank() }
                        ?: launchArgs.sessionId,
                )
            }

            val latestOpenLinksInApp by rememberUpdatedState(preferences.openLinksInApp)
            val bubbleUrlOpener = remember {
                { rawUrl: String ->
                    GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)?.let { safeUrl ->
                        openSafeHyloUrl(
                            context = this@HyloBubbleChatActivity,
                            rawUrl = safeUrl,
                            openInApp = latestOpenLinksInApp,
                        )
                    }
                    Unit
                }
            }

            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = paletteSource,
                amoledBlack = preferences.amoledDark,
                calmerMotion = preferences.calmerMotion,
            ) {
                CompositionLocalProvider(
                    LocalChatLinkPreviewFetcher provides chatLinkPreviewRepository,
                    LocalLinkPreviewImageLoader provides chatLinkPreviewRepository.previewImageLoader,
                    LocalGatewayMediaLoader provides gatewayMediaLoader,
                    LocalHyloSpotlightMenuState provides spotlightMenuState,
                    LocalHyloUrlOpener provides bubbleUrlOpener,
                    LocalChatReadingTypography provides preferences.readingTypography,
                    LocalUserProfile provides preferences.userProfile,
                    LocalLinkPreviewsEnabled provides preferences.linkPreviewsEnabled,
                    LocalPairedGatewayOrigin provides chatThreadState.activeMachine?.baseUrl,
                    LocalGatewayMediaScope provides mediaScope,
                ) {
                    ChatThreadScreen(
                        uiState = chatThreadState,
                        genUiRepository = chatThreadViewModel.genUiBoardRepository,
                        genUiLivingRegistry = chatThreadViewModel.genUiLivingBoardRegistry,
                        isExpandedWidth = false,
                        showBackButton = false,
                        canOpenAsBubble = false,
                        linkPreviewsEnabled = preferences.linkPreviewsEnabled,
                        chatStyle = preferences.chatStyle,
                        dismissKeyboardOnSend = preferences.dismissKeyboardOnSend,
                        showWorkspaceLocationInHeader = preferences.showWorkspaceLocationInHeader,
                        streamReplies = preferences.streamReplies,
                        displaySettings = displaySettings,
                        currentDisplayOverrides = displayOverrides,
                        onUpdateDisplayOverrides = { overrides ->
                            sessionKey?.let { key ->
                                lifecycleScope.launch {
                                    preferencesRepository.setChatDisplayOverrides(key, overrides)
                                }
                            }
                        },
                        onResetDisplayOverrides = {
                            sessionKey?.let { key ->
                                lifecycleScope.launch {
                                    preferencesRepository.clearChatDisplayOverrides(key)
                                }
                            }
                        },
                        onFlushDraft = chatThreadViewModel::flushCurrentDraft,
                        ttsSpeechRate = preferences.ttsSpeechRate,
                        ttsVoiceName = preferences.ttsVoiceName,
                        ttsAutoStopOnDictation = preferences.ttsAutoStopOnDictation,
                        onApplyQuickPhrase = chatThreadViewModel::applyQuickPhrase,
                        onClearArmedInstruction = chatThreadViewModel::clearArmedInstruction,
                        onSaveQuickPhrase = chatThreadViewModel::saveQuickPhrase,
                        onDeleteQuickPhrase = chatThreadViewModel::deleteQuickPhrase,
                        onTogglePinQuickPhrase = chatThreadViewModel::togglePinQuickPhrase,
                        onMoveQuickPhrase = chatThreadViewModel::moveQuickPhrase,
                        onToggleStarMessage = chatThreadViewModel::toggleStarMessage,
                        onUnstarMessage = chatThreadViewModel::unstarMessage,
                        onConsumePendingScrollTarget = chatThreadViewModel::consumePendingScrollTarget,
                        onOpenFindBar = chatThreadViewModel::openFindBar,
                        onCloseFindBar = chatThreadViewModel::closeFindBar,
                        onFindQueryChanged = chatThreadViewModel::updateFindQuery,
                        onPreviousFindMatch = chatThreadViewModel::stepToPreviousFindMatch,
                        onNextFindMatch = chatThreadViewModel::stepToNextFindMatch,
                        onNavigateBack = { finish() },
                        onDraftChanged = chatThreadViewModel::onDraftChanged,
                        onSendPrompt = chatThreadViewModel::sendPrompt,
                        onRetryOutbox = chatThreadViewModel::retryPendingOutbox,
                        onStopTurn = chatThreadViewModel::stopTurn,
                        onSteerTurn = { chatThreadViewModel.steerTurn() },
                        onUndoLastTurn = chatThreadViewModel::undoLastTurn,
                        onLoadOlderTranscript = chatThreadViewModel::loadOlderTranscript,
                        onRetryLoadTranscript = chatThreadViewModel::retryLoadTranscript,
                        onSteerQueuedAdmission = chatThreadViewModel::steerQueuedAdmission,
                        onReplaceQueuedAdmission = chatThreadViewModel::replaceQueuedAdmission,
                        onResumeHeldQueue = chatThreadViewModel::resumeHeldQueue,
                        onAttachPhotos = chatThreadViewModel::attachPhotos,
                        onAttachCameraPhoto = chatThreadViewModel::attachCameraPhoto,
                        onAttachFiles = chatThreadViewModel::attachFiles,
                        onOpenRoutineDeliverySession = { sid, title ->
                            chatThreadViewModel.openExistingSession(
                                machineId = chatThreadState.machineId.ifBlank { launchArgs.machineId },
                                profileName = chatThreadState.profileName.ifBlank { launchArgs.profileName },
                                sessionId = sid,
                                fallbackTitle = title,
                                fallbackModel = chatThreadState.modelLabel,
                            )
                        },
                        onMarkRoutineDeliveryRead = chatThreadViewModel::markRoutineDeliveryRead,
                        onMarkAllRoutineDeliveriesRead = chatThreadViewModel::markAllRoutineDeliveriesRead,
                        onRemoveAttachment = chatThreadViewModel::removeDraftAttachment,
                        onRenameSession = { newTitle ->
                            val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                            if (!sid.isNullOrBlank()) {
                                chatsHubViewModel.renameSession(sid, chatThreadState.profileName, newTitle)
                                chatThreadViewModel.updateLocalTitle(newTitle)
                            }
                        },
                        onArchiveSession = {
                            val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                            if (!sid.isNullOrBlank()) {
                                chatsHubViewModel.archiveSessionById(
                                    sessionId = sid,
                                    profileName = chatThreadState.profileName,
                                    machineId = chatThreadState.machineId,
                                )
                            }
                            finish()
                        },
                        onDeleteSession = {
                            val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                            if (!sid.isNullOrBlank()) {
                                chatsHubViewModel.deleteSession(sid, chatThreadState.profileName)
                            }
                            finish()
                        },
                        onOpenAgentSwitcher = {},
                        onLoadModelOptions = { chatThreadViewModel.loadAvailableModels(refresh = false) },
                        onRefreshModelOptions = { chatThreadViewModel.loadAvailableModels(refresh = true) },
                        onSelectSessionModel = chatThreadViewModel::selectSessionModel,
                        onSelectSessionModelImmediate = chatThreadViewModel::switchModelImmediatelyFromStall,
                        onTryFallbackModel = chatThreadViewModel::tryFallbackModelNow,
                        onClearPendingDeferredSwitch = chatThreadViewModel::clearPendingDeferredSwitch,
                        onSelectReasoningEffort = chatThreadViewModel::selectReasoningEffort,
                        starredModels = preferences.starredModels,
                        onToggleStarModel = { starKey ->
                            lifecycleScope.launch {
                                preferencesRepository.toggleStarredModel(starKey)
                            }
                        },
                        onLoadSubagentTail = chatThreadViewModel::loadSubagentTail,
                        onStopSubagent = chatThreadViewModel::interruptSubagent,
                        onApplySlashSuggestion = chatThreadViewModel::applySlashSuggestion,
                        onRewindToUserMessage = { rowId, prefill ->
                            chatThreadViewModel.rewindToUserMessage(rowId = rowId, prefillText = prefill)
                        },
                        onRegenerateLastTurn = chatThreadViewModel::regenerateLastTurn,
                        onLoadContextBreakdown = chatThreadViewModel::loadContextBreakdown,
                        onCompactContext = chatThreadViewModel::compressSession,
                        onBranchSession = { chatThreadViewModel.branchSession() },
                        onLoadCheckpoints = chatThreadViewModel::loadCheckpoints,
                        onRestoreCheckpoint = chatThreadViewModel::restoreCheckpoint,
                        onExportSession = { format, delivery ->
                            chatThreadViewModel.exportSession(format = format, delivery = delivery)
                        },
                        onConsumeExportedTranscript = chatThreadViewModel::consumeExportedTranscript,
                        onLoadFullToolOutput = chatThreadViewModel::loadFullToolOutput,
                        onDismissStatusNotice = chatThreadViewModel::dismissStatusNotice,
                        onReconnect = {
                            gatewaySessionEngine.connect(
                                machineId = chatThreadState.machineId.ifBlank { launchArgs.machineId },
                                force = true,
                            )
                        },
                        onSignInAgain = {
                            startActivity(
                                Intent(this@HyloBubbleChatActivity, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                            )
                        },
                        onConfirmExpensiveModelSwitch = chatThreadViewModel::confirmPendingExpensiveModelSwitch,
                        onDismissExpensiveModelSwitch = chatThreadViewModel::dismissPendingExpensiveModelSwitch,
                        onRespondApproval = chatThreadViewModel::respondApproval,
                        onRespondClarify = chatThreadViewModel::respondClarify,
                        onRespondSecret = chatThreadViewModel::respondSecretValue,
                        onRejectSecret = chatThreadViewModel::rejectSecretRequest,
                        onRespondBrowserHandoff = chatThreadViewModel::respondBrowserHandoff,
                        onRespondConnection = chatThreadViewModel::respondConnectionOperation,
                        onWakeConnection = chatThreadViewModel::wakeAndRefreshConnectionOperation,
                        browserStreamClientFactory = chatThreadViewModel.browserStreamClientFactory,
                        onConsumeBrowserHandoffAutoOpen = chatThreadViewModel::consumeBrowserHandoffAutoOpen,
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars),
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val args = resolveAuthorizedLaunch(this, intent) ?: return
        setIntent(intent)
        activeArgsState.value = args
        ensureGatewayConnected(args.machineId)
        if (isStarted) {
            updateVisibleBubbleSession(args.machineId, args.sessionId)
        }
    }

    override fun onStart() {
        super.onStart()
        isStarted = true
        val args = activeArgsState.value ?: return
        if (::liveUpdateManager.isInitialized) {
            updateVisibleBubbleSession(args.machineId, args.sessionId)
        }
    }

    override fun onStop() {
        isStarted = false
        if (!isChangingConfigurations && ::liveUpdateManager.isInitialized) {
            visibleBubbleKey?.let { (machineId, sessionId) ->
                liveUpdateManager.setBubbleSessionVisible(machineId, sessionId, visible = false)
            }
            visibleBubbleKey = null
        }
        super.onStop()
    }

    private fun updateVisibleBubbleSession(machineId: String, sessionId: String) {
        val nextKey = machineId.trim() to sessionId.trim()
        val prevKey = visibleBubbleKey
        if (prevKey != null && prevKey != nextKey) {
            liveUpdateManager.setBubbleSessionVisible(prevKey.first, prevKey.second, visible = false)
        }
        visibleBubbleKey = nextKey
        liveUpdateManager.setBubbleSessionVisible(nextKey.first, nextKey.second, visible = true)
    }

    private fun ensureGatewayConnected(machineId: String) {
        if (!::gatewaySessionEngine.isInitialized || machineId.isBlank()) return
        val status = gatewaySessionEngine.connectionState.value
        val activeMachineId = when (status) {
            is ConnectionStatus.Connected -> status.machineId
            is ConnectionStatus.Connecting -> status.machineId
            is ConnectionStatus.Reconnecting -> status.machineId
            is ConnectionStatus.ReauthRequired -> status.machineId
            ConnectionStatus.Disconnected -> null
        }
        if (activeMachineId != machineId) {
            gatewaySessionEngine.connect(machineId = machineId, force = false)
        }
    }

    companion object {
        internal fun resolveAuthorizedLaunch(
            context: Context,
            intent: Intent?,
        ): HyloBubbleChatArgs? = HyloSystemIntents.parseBubbleChatIntent(context, intent)
    }
}
