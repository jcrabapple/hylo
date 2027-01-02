@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.shell

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloFloatingBottomBar
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloNavBarItem
import app.pixelmark.hylo.core.designsystem.component.HyloSpotlightMenuState
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.LocalHyloSpotlightMenuState
import app.pixelmark.hylo.core.designsystem.component.hyloBackdropSource
import app.pixelmark.hylo.core.designsystem.component.rememberHyloBackdropState
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.shape.full
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.ui.agents.AgentsStudioScreen
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.chat.ChatThreadScreen
import app.pixelmark.hylo.ui.chat.ChatThreadUiState
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import app.pixelmark.hylo.ui.chat.ChatsHubScreen
import app.pixelmark.hylo.ui.chat.ChatsHubUiState
import app.pixelmark.hylo.ui.chat.ChatsHubViewModel
import app.pixelmark.hylo.ui.chat.ComposerKeyShortcut
import app.pixelmark.hylo.ui.chat.classifyComposerKeyShortcut
import app.pixelmark.hylo.ui.chat.GatewayMediaScope
import app.pixelmark.hylo.ui.chat.LocalChatReadingTypography
import app.pixelmark.hylo.ui.common.LocalUserProfile
import app.pixelmark.hylo.ui.chat.LocalGatewayMediaScope
import app.pixelmark.hylo.ui.chat.LocalHyloUrlOpener
import app.pixelmark.hylo.ui.chat.LocalLinkPreviewsEnabled
import app.pixelmark.hylo.ui.chat.LocalPairedGatewayOrigin
import app.pixelmark.hylo.ui.common.ClientCertPickerLauncher
import app.pixelmark.hylo.ui.chat.PinnedBoardHostDeps
import app.pixelmark.hylo.ui.chat.PinnedBoardsChatBindings
import app.pixelmark.hylo.ui.chat.QuickPhrasesSheet
import app.pixelmark.hylo.ui.chat.TwoPaneEmptyChatStage
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import app.pixelmark.hylo.ui.chat.rememberAgentAvatarColors
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.host.HostControlScreen
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.host.SystemReliabilityAction
import app.pixelmark.hylo.ui.inbox.HyloInboxHubHost
import app.pixelmark.hylo.ui.inbox.InboxHubBindings
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.routines.RoutinesHubScreen
import app.pixelmark.hylo.ui.routines.RoutinesHubTab
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import app.pixelmark.hylo.ui.settings.AppSettingsScreen
import app.pixelmark.hylo.ui.settings.AppSettingsSubScreen

/**
 * Adaptive four-hub Studio Deck shell (`D15`, `D16`, `docs/creative/DIRECTION-wave1-m3e.md` §5.B-§5.D).
 *
 * - Compact widths (`< 600dp`): bottom [ShortNavigationBar] (`studio_short_nav`).
 * - Medium & Expanded widths (`>= 600dp`): left [WideNavigationRail] (`studio_wide_rail`) with
 *   expand/collapse toggle and Settings shortcut.
 * - Detached 3-slot top bar safe down to `320dp` viewports with `>= 48.dp` accessible touch targets.
 * - Inline non-blocking tonal connection status banner keeping cached hubs interactive.
 */
@Composable
fun StudioDeckShell(
    uiState: StudioDeckUiState,
    onSelectDestination: (TopLevelDestination) -> Unit,
    onSelectAgentProfile: (String) -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onDismissAgentSwitcher: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onDismissAppearanceSheet: () -> Unit,
    onOpenMachineSheet: () -> Unit,
    onDismissMachineSheet: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onSelectSettingsSubScreen: ((AppSettingsSubScreen?) -> Unit)? = null,
    onDismissSettings: () -> Unit = {},
    onSystemReliabilityAction: (SystemReliabilityAction) -> Unit = {},
    onClearSettingsError: () -> Unit = {},
    onSelectPrimaryMachine: (String) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteSourceChange: (PaletteSourceMode) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
    onCalmerMotionChange: (Boolean) -> Unit,
    onReconnect: () -> Unit,
    onRequestReauth: (MachineEntity?) -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestExitDemo: () -> Unit = {},
    onConfirmExitDemo: () -> Unit = {},
    onDismissExitDemoDialog: () -> Unit = {},
    onLinkPreviewsChange: (Boolean) -> Unit = {},
    onCronNotificationsChange: (Boolean) -> Unit = {},
    onShowInboxTabInNavChange: (Boolean) -> Unit = {},
    onAppModeChange: (AppExperienceMode) -> Unit = {},
    onChatSettingsAction: (ChatSettingsAction) -> Unit = {},
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit = {},
    onUpdateChatDisplayOverrides: (String, ChatDisplayOverrides) -> Unit = { _, _ -> },
    onClearChatDisplayOverrides: (String) -> Unit = {},
    onToggleStarModel: (String) -> Unit = {},
    chatsHubViewModel: ChatsHubViewModel? = null,
    chatThreadViewModel: ChatThreadViewModel? = null,
    agentsStudioViewModel: AgentsStudioViewModel? = null,
    routinesViewModel: RoutinesViewModel? = null,
    hostControlViewModel: HostControlViewModel? = null,
    inboxBindings: InboxHubBindings? = null,
    onLaunchExternalUrl: ((String) -> Unit)? = null,
    onRemoveMachine: ((String) -> Unit)? = null,
    onUpdateMachineClientCert: ((String, String?) -> Unit)? = null,
    clientCertPickerLauncher: ClientCertPickerLauncher = ClientCertPickerLauncher.AndroidKeyChain,
    quickPhrases: List<QuickPhrase> = emptyList(),
    onDismissQuickPhrasesSheet: () -> Unit = {},
    onSaveQuickPhrase: (QuickPhrase) -> Unit = {},
    onDeleteQuickPhrase: (String) -> Unit = {},
    onTogglePinQuickPhrase: (String) -> Unit = {},
    onMoveQuickPhrase: (id: String, moveUp: Boolean) -> Unit = { _, _ -> },
    starredMessages: List<StarredMessageRecord> = emptyList(),
    onUnstarMessage: (StarredMessageRecord) -> Unit = {},
    onOpenAsBubble: (
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
    ) -> Boolean = { _, _, _, _, _ -> false },
    onDismissPermissionPrompt: () -> Unit = {},
    onClearPermissionPromptPending: () -> Unit = {},
) {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val useWideRail = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(
        WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
    )
    val isExpandedWindow = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(
        WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND,
    )

    val context = LocalContext.current
    val latestOnLaunchExternalUrl by rememberUpdatedState(onLaunchExternalUrl)
    val latestOpenLinksInApp by rememberUpdatedState(uiState.preferences.openLinksInApp)
    val effectiveLaunchUrl: (String) -> Unit = remember(context) {
        { rawUrl ->
            val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)
            if (safeUrl != null) {
                val customLauncher = latestOnLaunchExternalUrl
                if (customLauncher != null) {
                    customLauncher(safeUrl)
                } else {
                    openSafeHyloUrl(
                        context = context,
                        rawUrl = safeUrl,
                        openInApp = latestOpenLinksInApp,
                    )
                }
            }
        }
    }

    val onOpenBotChatFromStudio: (String, String, String, String, String) -> Unit =
        { machineId, profileName, sessionId, title, model ->
            chatThreadViewModel?.openExistingSession(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                fallbackTitle = title,
                fallbackModel = model,
            )
            onSelectDestination(TopLevelDestination.CHATS)
        }
    val onOpenBotRoutines: (String) -> Unit = { profileName ->
        routinesViewModel?.openRoutinesForProfile(profileName)
        onSelectDestination(TopLevelDestination.ROUTINES)
    }

    val haptics = rememberHyloHaptics()
    var isModeGuideOpen by remember { mutableStateOf(false) }
    val calmerMotion = LocalHyloCalmerMotion.current
    val spotlightMenuState = remember { HyloSpotlightMenuState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isIgnoringBatteryOptimizations by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context))
    }
    var notificationsGranted by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.canPostNotifications(context))
    }
    var permissionPromptDismissedLocally by remember { mutableStateOf(false) }
    var hadNotificationRationaleBeforeLaunch by remember { mutableStateOf(false) }
    val notificationsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val isNowGranted = granted || HyloLiveUpdateManager.canPostNotifications(context)
        notificationsGranted = isNowGranted
        if (!isNowGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context.findHostActivity()
            val shouldShowAfter = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            if (!hadNotificationRationaleBeforeLaunch && !shouldShowAfter) {
                runCatching {
                    context.startActivity(
                        HyloLiveUpdateManager.buildAppNotificationsSettingsIntent(context),
                    )
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBatteryOptimizations =
                    HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context)
                notificationsGranted =
                    HyloLiveUpdateManager.canPostNotifications(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val needsBatteryOptimization = !isIgnoringBatteryOptimizations
    val needsNotificationPermission =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted
    LaunchedEffect(
        uiState.hasPairedMachine,
        uiState.preferences.postConnectionPermissionPromptPending,
        needsBatteryOptimization,
        needsNotificationPermission,
    ) {
        if (uiState.hasPairedMachine &&
            uiState.preferences.postConnectionPermissionPromptPending &&
            !needsBatteryOptimization &&
            !needsNotificationPermission
        ) {
            onClearPermissionPromptPending()
        }
    }
    val showPostConnectionPermissionPrompt =
        uiState.hasPairedMachine &&
            uiState.preferences.postConnectionPermissionPromptPending &&
            !uiState.preferences.postConnectionPermissionPromptDismissed &&
            !permissionPromptDismissedLocally &&
            (needsBatteryOptimization || needsNotificationPermission)
    val onRequestNotificationsPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context.findHostActivity()
            hadNotificationRationaleBeforeLaunch = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val onOpenBatteryOptimizationSettings: () -> Unit = {
        HyloLiveUpdateManager.openBatteryOptimizationSettings(context)
    }
    val handleDismissPermissionPrompt: () -> Unit = {
        permissionPromptDismissedLocally = true
        onDismissPermissionPrompt()
    }

    val activeThreadVm = chatThreadViewModel
    val compactHasActiveSession = if (
        !useWideRail &&
        uiState.currentDestination == TopLevelDestination.CHATS &&
        activeThreadVm != null
    ) {
        remember(activeThreadVm) {
            activeThreadVm.uiState.map { it.hasActiveSession }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false).value
    } else {
        false
    }
    val compactThreadBackEnabled = !useWideRail &&
        uiState.currentDestination == TopLevelDestination.CHATS &&
        compactHasActiveSession

    if (compactThreadBackEnabled && activeThreadVm != null) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { /* consume predictive back progress */ }
                activeThreadVm.closeActiveSession()
            } catch (_: CancellationException) {
                // Back gesture cancelled; keep the active session open.
            }
        }
    }

    val isInActiveAgentRoom = if (
        uiState.currentDestination == TopLevelDestination.AGENTS &&
        agentsStudioViewModel != null
    ) {
        remember(agentsStudioViewModel) {
            agentsStudioViewModel.uiState.map { it.activeRoom != null }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false).value
    } else {
        false
    }
    if (isInActiveAgentRoom && agentsStudioViewModel != null) {
        BackHandler(onBack = { agentsStudioViewModel.closeRoom() })
    }

    val visibleDestinations = uiState.visibleDestinations
    val shellRoutinesInboxSnapshot = if (routinesViewModel != null) {
        val observed by routinesViewModel.uiState.collectAsStateWithLifecycle()
        observed
    } else {
        null
    }
    val shellUnreadInboxCount = if (inboxBindings?.isPaired == true) {
        inboxBindings.totalUnreadCount
    } else {
        shellRoutinesInboxSnapshot?.unreadInboxCount ?: 0
    }
    val shellInboxHasAttention = if (inboxBindings?.isPaired == true) {
        inboxBindings.latestUnreadExplicitItem?.attention == true
    } else {
        false
    }
    val navBadgeFor: (TopLevelDestination) -> Pair<Int, Boolean> = { dest ->
        when (dest) {
            TopLevelDestination.CHATS -> uiState.pendingAttentionCount to (uiState.pendingAttentionCount > 0)
            TopLevelDestination.INBOX -> shellUnreadInboxCount to shellInboxHasAttention
            TopLevelDestination.ROUTINES -> if (!uiState.preferences.showInboxTabInNav) {
                shellUnreadInboxCount to shellInboxHasAttention
            } else {
                0 to false
            }
            TopLevelDestination.AGENTS,
            TopLevelDestination.HOST,
            -> 0 to false
        }
    }

    CompositionLocalProvider(
        LocalHyloSpotlightMenuState provides spotlightMenuState,
        LocalHyloUrlOpener provides effectiveLaunchUrl,
        LocalChatReadingTypography provides uiState.preferences.readingTypography,
        LocalUserProfile provides uiState.preferences.userProfile,
        LocalLinkPreviewsEnabled provides uiState.preferences.linkPreviewsEnabled,
        LocalPairedGatewayOrigin provides uiState.primaryMachine?.baseUrl,
        LocalGatewayMediaScope provides GatewayMediaScope(
            machineId = uiState.primaryMachine?.machineId,
            profile = uiState.primaryMachine?.activeProfileName?.takeIf { it.isNotBlank() },
        ),
    ) {
    if (useWideRail) {
        val railState = rememberWideNavigationRailState()
        val coroutineScope = rememberCoroutineScope()
        val isRailExpanded = railState.targetValue == WideNavigationRailValue.Expanded

        Surface(
            modifier = modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (
                        classifyComposerKeyShortcut(
                            key = event.key,
                            type = event.type,
                            isCtrlPressed = event.isCtrlPressed,
                            isMetaPressed = event.isMetaPressed,
                            isShiftPressed = event.isShiftPressed,
                            isAltPressed = event.isAltPressed,
                        ) == ComposerKeyShortcut.TOGGLE_SIDEBAR
                    ) {
                        coroutineScope.launch {
                            if (railState.targetValue == WideNavigationRailValue.Expanded) {
                                railState.collapse()
                            } else {
                                railState.expand()
                            }
                        }
                        true
                    } else {
                        false
                    }
                },
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                WideNavigationRail(
                    modifier = Modifier.testTag(StudioDeckTestTags.WIDE_RAIL),
                    state = railState,
                    colors = WideNavigationRailDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    header = {
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    railState.toggle()
                                }
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(StudioDeckTestTags.RAIL_TOGGLE_BUTTON),
                        ) {
                            Icon(
                                imageVector = if (isRailExpanded) {
                                    Icons.AutoMirrored.Filled.MenuOpen
                                } else {
                                    Icons.Default.Menu
                                },
                                contentDescription = if (isRailExpanded) {
                                    "Collapse navigation rail"
                                } else {
                                    "Expand navigation rail"
                                },
                            )
                        }
                    },
                ) {
                    visibleDestinations.forEach { destination ->
                        val selected = !uiState.isSettingsOpen && uiState.currentDestination == destination
                        val (badgeCount, hasAttention) = navBadgeFor(destination)
                        WideNavigationRailItem(
                            selected = selected,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onSelectDestination(destination)
                            },
                            icon = {
                                val iconVector = if (selected) {
                                    destination.selectedIcon
                                } else {
                                    destination.unselectedIcon
                                }
                                if (badgeCount > 0 || hasAttention) {
                                    BadgedBox(
                                        badge = {
                                            val badgeContainerColor = if (hasAttention) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                            val badgeContentColor = if (hasAttention) {
                                                MaterialTheme.colorScheme.onError
                                            } else {
                                                MaterialTheme.colorScheme.onPrimary
                                            }
                                            if (badgeCount > 0) {
                                                Badge(
                                                    containerColor = badgeContainerColor,
                                                    contentColor = badgeContentColor,
                                                ) {
                                                    Text(
                                                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                                                        maxLines = 1,
                                                    )
                                                }
                                            } else {
                                                Badge(containerColor = badgeContainerColor)
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = iconVector,
                                            contentDescription = null,
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = iconVector,
                                        contentDescription = null,
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = destination.label,
                                    style = if (selected) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                                )
                            },
                            railExpanded = isRailExpanded,
                            modifier = Modifier.testTag(
                                "${StudioDeckTestTags.NAV_ITEM_PREFIX}${destination.name}",
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    WideNavigationRailItem(
                        selected = uiState.isSettingsOpen,
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onOpenSettings()
                        },
                        icon = {
                            Icon(
                                imageVector = if (uiState.isSettingsOpen) {
                                    Icons.Rounded.Settings
                                } else {
                                    Icons.Outlined.Settings
                                },
                                contentDescription = null,
                            )
                        },
                        label = {
                            Text(
                                text = "Settings",
                                style = if (uiState.isSettingsOpen) {
                                    MaterialTheme.typography.labelLargeEmphasized
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                            )
                        },
                        railExpanded = isRailExpanded,
                        modifier = Modifier.testTag(StudioDeckTestTags.RAIL_SETTINGS_BUTTON),
                    )
                }

                if (uiState.isSettingsOpen) {
                    val hostSettingsState = if (hostControlViewModel != null) {
                        val observed by hostControlViewModel.uiState.collectAsStateWithLifecycle()
                        observed
                    } else {
                        null
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (uiState.isDemoModeActive) {
                            DemoModeIndicator(
                                onExitClick = onRequestExitDemo,
                                modifier = Modifier
                                    .widthIn(max = 800.dp)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                        AppSettingsScreen(
                            userPreferences = uiState.preferences,
                            onBack = onDismissSettings,
                            onOpenAppearanceSheet = onOpenAppearanceSheet,
                            onAppModeChange = onAppModeChange,
                            onChatSettingsAction = onChatSettingsAction,
                            onNotificationSettingsAction = onNotificationSettingsAction,
                            onSystemReliabilityAction = onSystemReliabilityAction,
                            onLinkPreviewsChange = onLinkPreviewsChange,
                            onCronNotificationsChange = onCronNotificationsChange,
                            onShowInboxTabInNavChange = onShowInboxTabInNavChange,
                            notificationCronJobs = hostSettingsState?.notificationCronJobs.orEmpty(),
                            notificationEventTriggers = hostSettingsState?.notificationEventTriggers.orEmpty(),
                            isLoadingNotificationRoutines = hostSettingsState?.isLoadingNotificationRoutines ?: false,
                            onRefreshNotificationRoutines = {
                                hostControlViewModel?.refreshNotificationRoutines()
                            },
                            errorMessage = uiState.settingsErrorMessage,
                            onDismissError = onClearSettingsError,
                            activeSubScreen = uiState.settingsSubScreen,
                            onSelectSubScreen = onSelectSettingsSubScreen,
                            inboxBindings = inboxBindings,
                            isDemoModeActive = uiState.isDemoModeActive,
                            onExitDemoClick = onRequestExitDemo,
                            modifier = Modifier
                                .widthIn(max = 800.dp)
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                } else {
                StudioMainWorkspace(
                    uiState = uiState,
                    useWideRail = true,
                    isExpandedWindow = isExpandedWindow,
                    chatsHubViewModel = chatsHubViewModel,
                    chatThreadViewModel = chatThreadViewModel,
                    agentsStudioViewModel = agentsStudioViewModel,
                    routinesViewModel = routinesViewModel,
                    hostControlViewModel = hostControlViewModel,
                    inboxBindings = inboxBindings,
                    onOpenBotChat = onOpenBotChatFromStudio,
                    onLaunchExternalUrl = effectiveLaunchUrl,
                    outerHorizontalPadding = 24.dp,
                    centerHubTitleSymmetrically = true,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onOpenAgentSwitcher = onOpenAgentSwitcher,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onOpenSettings = onOpenSettings,
                    onOpenNotificationSettings = {
                        onOpenSettings()
                        onSelectSettingsSubScreen?.invoke(AppSettingsSubScreen.NOTIFICATIONS)
                    },
                    onOpenModeGuide = { isModeGuideOpen = true },
                    onReconnect = onReconnect,
                    onRequestReauth = onRequestReauth,
                    onRequestAddMachine = onRequestAddMachine,
                    onRequestExitDemo = onRequestExitDemo,
                    onLinkPreviewsChange = onLinkPreviewsChange,
                    onCronNotificationsChange = onCronNotificationsChange,
                    onSelectDestination = onSelectDestination,
                    onSelectAgentProfile = onSelectAgentProfile,
                    onAppModeChange = onAppModeChange,
                    onChatSettingsAction = onChatSettingsAction,
                    onNotificationSettingsAction = onNotificationSettingsAction,
                    onUpdateChatDisplayOverrides = onUpdateChatDisplayOverrides,
                    onClearChatDisplayOverrides = onClearChatDisplayOverrides,
                    onToggleStarModel = onToggleStarModel,
                    onOpenBotRoutines = onOpenBotRoutines,
                    starredMessages = starredMessages,
                    onUnstarMessage = onUnstarMessage,
                    onOpenAsBubble = onOpenAsBubble,
                    showPostConnectionPermissionPrompt = showPostConnectionPermissionPrompt,
                    needsBatteryOptimization = needsBatteryOptimization,
                    needsNotificationPermission = needsNotificationPermission,
                    onRequestNotificationsPermission = onRequestNotificationsPermission,
                    onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                    onDismissPermissionPrompt = handleDismissPermissionPrompt,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                }
            }
        }
    } else if (uiState.isSettingsOpen) {
        val hostSettingsState = if (hostControlViewModel != null) {
            val observed by hostControlViewModel.uiState.collectAsStateWithLifecycle()
            observed
        } else {
            null
        }
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .navigationBarsPadding(),
            ) {
                if (uiState.isDemoModeActive) {
                    DemoModeIndicator(
                        onExitClick = onRequestExitDemo,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                AppSettingsScreen(
                    userPreferences = uiState.preferences,
                    onBack = onDismissSettings,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onAppModeChange = onAppModeChange,
                    onChatSettingsAction = onChatSettingsAction,
                    onNotificationSettingsAction = onNotificationSettingsAction,
                    onSystemReliabilityAction = onSystemReliabilityAction,
                    onLinkPreviewsChange = onLinkPreviewsChange,
                    onCronNotificationsChange = onCronNotificationsChange,
                    onShowInboxTabInNavChange = onShowInboxTabInNavChange,
                    notificationCronJobs = hostSettingsState?.notificationCronJobs.orEmpty(),
                    notificationEventTriggers = hostSettingsState?.notificationEventTriggers.orEmpty(),
                    isLoadingNotificationRoutines = hostSettingsState?.isLoadingNotificationRoutines ?: false,
                    onRefreshNotificationRoutines = {
                        hostControlViewModel?.refreshNotificationRoutines()
                    },
                    errorMessage = uiState.settingsErrorMessage,
                    onDismissError = onClearSettingsError,
                    activeSubScreen = uiState.settingsSubScreen,
                    onSelectSubScreen = onSelectSettingsSubScreen,
                    inboxBindings = inboxBindings,
                    isDemoModeActive = uiState.isDemoModeActive,
                    onExitDemoClick = onRequestExitDemo,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    } else if (
        !useWideRail &&
        uiState.currentDestination == TopLevelDestination.CHATS &&
        compactHasActiveSession &&
        activeThreadVm != null
    ) {
        val compactThreadVm = activeThreadVm
        val chatThreadState by compactThreadVm.uiState.collectAsStateWithLifecycle()
        // W2-D9: Compact (< 600dp) Active Chat hides ShortNavigationBar so 100% of viewport serves
        // prose + Floating M3E Composer Dock, returning to Roster on Back.
        var lastBannerStatus by remember {
            mutableStateOf<ConnectionStatus>(ConnectionStatus.Disconnected)
        }
        if (uiState.connectionStatus !is ConnectionStatus.Connected) {
            lastBannerStatus = uiState.connectionStatus
        }

        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            val compactPrefs = uiState.preferences
            val compactSessionKey = chatThreadState.sessionSettingsKey
            val compactDisplaySettings = compactPrefs.resolveChatDisplay(compactSessionKey)
            val compactDisplayOverrides = compactSessionKey?.let {
                compactPrefs.chatDisplayOverrides[it]
            } ?: ChatDisplayOverrides()
            ChatThreadScreen(
                uiState = chatThreadState,
                genUiRepository = compactThreadVm.genUiBoardRepository,
                genUiLivingRegistry = compactThreadVm.genUiLivingBoardRegistry,
                isExpandedWidth = false,
                showBackButton = true,
                linkPreviewsEnabled = compactPrefs.linkPreviewsEnabled,
                chatStyle = compactPrefs.chatStyle,
                dismissKeyboardOnSend = compactPrefs.dismissKeyboardOnSend,
                showWorkspaceLocationInHeader = compactPrefs.showWorkspaceLocationInHeader,
                streamReplies = compactPrefs.streamReplies,
                showConversationMinimap = compactPrefs.showConversationMinimap,
                displaySettings = compactDisplaySettings,
                currentDisplayOverrides = compactDisplayOverrides,
                onUpdateDisplayOverrides = { overrides ->
                    compactSessionKey?.let { onUpdateChatDisplayOverrides(it, overrides) }
                },
                onResetDisplayOverrides = {
                    compactSessionKey?.let { onClearChatDisplayOverrides(it) }
                },
                onFlushDraft = compactThreadVm::flushCurrentDraft,
                ttsSpeechRate = compactPrefs.ttsSpeechRate,
                ttsVoiceName = compactPrefs.ttsVoiceName,
                ttsAutoStopOnDictation = compactPrefs.ttsAutoStopOnDictation,
                onApplyQuickPhrase = compactThreadVm::applyQuickPhrase,
                onClearArmedInstruction = compactThreadVm::clearArmedInstruction,
                onSaveQuickPhrase = compactThreadVm::saveQuickPhrase,
                onDeleteQuickPhrase = compactThreadVm::deleteQuickPhrase,
                onTogglePinQuickPhrase = compactThreadVm::togglePinQuickPhrase,
                onMoveQuickPhrase = compactThreadVm::moveQuickPhrase,
                onToggleStarMessage = compactThreadVm::toggleStarMessage,
                onUnstarMessage = compactThreadVm::unstarMessage,
                onConsumePendingScrollTarget = compactThreadVm::consumePendingScrollTarget,
                onOpenFindBar = compactThreadVm::openFindBar,
                onCloseFindBar = compactThreadVm::closeFindBar,
                onFindQueryChanged = compactThreadVm::updateFindQuery,
                onPreviousFindMatch = compactThreadVm::stepToPreviousFindMatch,
                onNextFindMatch = compactThreadVm::stepToNextFindMatch,
                canOpenAsBubble = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && compactPrefs.chatBubblesEnabled,
                canSaveAsRoutine = routinesViewModel != null,
                onSaveTaskAsTemplate = { template -> routinesViewModel?.saveManualTemplate(template) },
                onScheduleTaskAsCron = { name, prompt, profileName ->
                    routinesViewModel?.stageCronDraft(
                        name = name,
                        prompt = prompt,
                        profileName = profileName,
                    )
                    onSelectDestination(TopLevelDestination.ROUTINES)
                },
                onOpenAsBubble = {
                    val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                    if (sid.isNullOrBlank() || chatThreadState.machineId.isBlank()) {
                        false
                    } else {
                        onOpenAsBubble(
                            chatThreadState.machineId,
                            chatThreadState.profileName,
                            sid,
                            chatThreadState.sessionTitle,
                            chatThreadState.modelLabel,
                        )
                    }
                },
                onNavigateBack = compactThreadVm::closeActiveSession,
                onDraftChanged = compactThreadVm::onDraftChanged,
                onSendPrompt = compactThreadVm::sendPrompt,
                onRetryOutbox = compactThreadVm::retryPendingOutbox,
                onStopTurn = compactThreadVm::stopTurn,
                onSteerTurn = { compactThreadVm.steerTurn() },
                onUndoLastTurn = compactThreadVm::undoLastTurn,
                onLoadOlderTranscript = compactThreadVm::loadOlderTranscript,
                onRetryLoadTranscript = compactThreadVm::retryLoadTranscript,
                onSteerQueuedAdmission = compactThreadVm::steerQueuedAdmission,
                onReplaceQueuedAdmission = compactThreadVm::replaceQueuedAdmission,
                onResumeHeldQueue = compactThreadVm::resumeHeldQueue,
                onAttachPhotos = compactThreadVm::attachPhotos,
                onAttachCameraPhoto = compactThreadVm::attachCameraPhoto,
                onAttachFiles = compactThreadVm::attachFiles,
                onOpenRoutineDeliverySession = { sid, title ->
                    compactThreadVm.openExistingSession(
                        machineId = chatThreadState.machineId,
                        profileName = chatThreadState.profileName,
                        sessionId = sid,
                        fallbackTitle = title,
                        fallbackModel = chatThreadState.modelLabel,
                    )
                },
                onMarkRoutineDeliveryRead = compactThreadVm::markRoutineDeliveryRead,
                onMarkAllRoutineDeliveriesRead = compactThreadVm::markAllRoutineDeliveriesRead,
                onRemoveAttachment = compactThreadVm::removeDraftAttachment,
                onRenameSession = { newTitle ->
                    val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                    if (!sid.isNullOrBlank()) {
                        chatsHubViewModel?.renameSession(sid, chatThreadState.profileName, newTitle)
                        compactThreadVm.updateLocalTitle(newTitle)
                    }
                },
                onArchiveSession = {
                    val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                    if (!sid.isNullOrBlank()) {
                        chatsHubViewModel?.archiveSessionById(
                            sessionId = sid,
                            profileName = chatThreadState.profileName,
                            machineId = chatThreadState.machineId,
                        )
                    }
                    compactThreadVm.closeActiveSession()
                },
                onDeleteSession = {
                    val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
                    if (!sid.isNullOrBlank()) {
                        chatsHubViewModel?.deleteSession(sid, chatThreadState.profileName)
                    }
                    compactThreadVm.closeActiveSession()
                },
                onOpenAgentSwitcher = onOpenAgentSwitcher,
                onLoadModelOptions = { compactThreadVm.loadAvailableModels(refresh = false) },
                onRefreshModelOptions = { compactThreadVm.loadAvailableModels(refresh = true) },
                onSelectSessionModel = compactThreadVm::selectSessionModel,
                onSelectSessionModelImmediate = compactThreadVm::switchModelImmediatelyFromStall,
                onTryFallbackModel = compactThreadVm::tryFallbackModelNow,
                onClearPendingDeferredSwitch = compactThreadVm::clearPendingDeferredSwitch,
                onSelectReasoningEffort = compactThreadVm::selectReasoningEffort,
                starredModels = compactPrefs.starredModels,
                onToggleStarModel = onToggleStarModel,
                onLoadSubagentTail = compactThreadVm::loadSubagentTail,
                onStopSubagent = compactThreadVm::interruptSubagent,
                onSteerSubagent = compactThreadVm::steerSubagent,
                onOpenChildSession = { childId, title ->
                    val machineId = uiState.primaryMachine?.machineId.orEmpty()
                    if (machineId.isNotBlank()) {
                        compactThreadVm.openExistingSession(
                            machineId = machineId,
                            profileName = chatThreadState.profileName,
                            sessionId = childId,
                            fallbackTitle = title,
                            fallbackModel = "",
                        )
                    }
                },
                onApplySlashSuggestion = compactThreadVm::applySlashSuggestion,
                onRewindToUserMessage = { rowId, prefill ->
                    compactThreadVm.rewindToUserMessage(rowId = rowId, prefillText = prefill)
                },
                onRegenerateLastTurn = compactThreadVm::regenerateLastTurn,
                onLoadContextBreakdown = compactThreadVm::loadContextBreakdown,
                onCompactContext = compactThreadVm::compressSession,
                onBranchSession = { compactThreadVm.branchSession() },
                onBranchFromMessage = { rowId, promptText ->
                    compactThreadVm.branchSession(fromRowId = rowId, prefillText = promptText)
                },
                onLoadCheckpoints = compactThreadVm::loadCheckpoints,
                onLoadCheckpointDiff = compactThreadVm::loadCheckpointDiff,
                onRestoreCheckpoint = compactThreadVm::restoreCheckpoint,
                onExportMarkdown = compactThreadVm::exportSessionMarkdown,
                onConsumeExportedMarkdown = compactThreadVm::consumeExportedMarkdown,
                onLoadFullToolOutput = compactThreadVm::loadFullToolOutput,
                onDismissStatusNotice = compactThreadVm::dismissStatusNotice,
                onReconnect = onReconnect,
                onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                onConfirmExpensiveModelSwitch = compactThreadVm::confirmPendingExpensiveModelSwitch,
                onDismissExpensiveModelSwitch = compactThreadVm::dismissPendingExpensiveModelSwitch,
                onRespondApproval = compactThreadVm::respondApproval,
                onRespondClarify = compactThreadVm::respondClarify,
                onDeclineUnsupportedRequest = compactThreadVm::declineUnsupportedServerRequest,
                onRespondSecret = compactThreadVm::respondSecretValue,
                onRejectSecret = compactThreadVm::rejectSecretRequest,
                onRespondBrowserHandoff = compactThreadVm::respondBrowserHandoff,
                onRespondConnection = compactThreadVm::respondConnectionOperation,
                onWakeConnection = compactThreadVm::wakeAndRefreshConnectionOperation,
                browserStreamClientFactory = compactThreadVm.browserStreamClientFactory,
                pinnedBoards = rememberPinnedBoardsChatBindings(
                    chatsHubViewModel = chatsHubViewModel,
                    agentsStudioViewModel = agentsStudioViewModel,
                    chatThreadState = chatThreadState,
                    chatThreadViewModel = compactThreadVm,
                    useWideRail = false,
                    onSelectDestination = onSelectDestination,
                    onSelectAgentProfile = onSelectAgentProfile,
                ),
                onConsumeBrowserHandoffAutoOpen = compactThreadVm::consumeBrowserHandoffAutoOpen,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars),
                connectionBannerContent = {
                    if (uiState.isDemoModeActive) {
                        DemoModeIndicator(
                            onExitClick = onRequestExitDemo,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    } else {
                        AnimatedVisibility(
                            visible = uiState.connectionStatus !is ConnectionStatus.Connected,
                            enter = HyloMotion.disclosureEnter(),
                            exit = HyloMotion.disclosureExit(),
                        ) {
                            InlineConnectionStatusBanner(
                                status = lastBannerStatus,
                                onReconnect = onReconnect,
                                onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                },
            )
        }
    } else {
        val compactInActiveRoom = uiState.currentDestination == TopLevelDestination.AGENTS &&
            isInActiveAgentRoom
        val density = LocalDensity.current
        val shellBackdropState = rememberHyloBackdropState()
        var floatingBarHeightPx by remember { mutableIntStateOf(0) }
        val floatingBarInset = if (compactInActiveRoom) {
            0.dp
        } else if (floatingBarHeightPx > 0) {
            with(density) { floatingBarHeightPx.toDp() }
        } else {
            88.dp
        }

        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            val visibleDestinations = uiState.visibleDestinations
    val shellRoutinesInboxSnapshot = if (routinesViewModel != null) {
        val observed by routinesViewModel.uiState.collectAsStateWithLifecycle()
        observed
    } else {
        null
    }
    val shellUnreadInboxCount = if (inboxBindings?.isPaired == true) {
        inboxBindings.totalUnreadCount
    } else {
        shellRoutinesInboxSnapshot?.unreadInboxCount ?: 0
    }
    val shellInboxHasAttention = if (inboxBindings?.isPaired == true) {
        inboxBindings.latestUnreadExplicitItem?.attention == true
    } else {
        false
    }
    val navBadgeFor: (TopLevelDestination) -> Pair<Int, Boolean> = { dest ->
        when (dest) {
            TopLevelDestination.CHATS -> uiState.pendingAttentionCount to (uiState.pendingAttentionCount > 0)
            TopLevelDestination.INBOX -> shellUnreadInboxCount to shellInboxHasAttention
            TopLevelDestination.ROUTINES -> if (!uiState.preferences.showInboxTabInNav) {
                shellUnreadInboxCount to shellInboxHasAttention
            } else {
                0 to false
            }
            TopLevelDestination.AGENTS,
            TopLevelDestination.HOST,
            -> 0 to false
        }
    }

    CompositionLocalProvider(LocalHyloFloatingBarInset provides floatingBarInset) {
                StudioMainWorkspace(
                    uiState = uiState,
                    useWideRail = false,
                    isExpandedWindow = false,
                    hideCompactChromeForRoom = compactInActiveRoom,
                    chatsHubViewModel = chatsHubViewModel,
                    chatThreadViewModel = chatThreadViewModel,
                    agentsStudioViewModel = agentsStudioViewModel,
                    routinesViewModel = routinesViewModel,
                    hostControlViewModel = hostControlViewModel,
                    inboxBindings = inboxBindings,
                    onOpenBotChat = onOpenBotChatFromStudio,
                    onLaunchExternalUrl = effectiveLaunchUrl,
                    outerHorizontalPadding = 16.dp,
                    centerHubTitleSymmetrically = false,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onOpenAgentSwitcher = onOpenAgentSwitcher,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onOpenSettings = onOpenSettings,
                    onOpenNotificationSettings = {
                        onOpenSettings()
                        onSelectSettingsSubScreen?.invoke(AppSettingsSubScreen.NOTIFICATIONS)
                    },
                    onOpenModeGuide = { isModeGuideOpen = true },
                    onReconnect = onReconnect,
                    onRequestReauth = onRequestReauth,
                    onRequestAddMachine = onRequestAddMachine,
                    onRequestExitDemo = onRequestExitDemo,
                    onLinkPreviewsChange = onLinkPreviewsChange,
                    onCronNotificationsChange = onCronNotificationsChange,
                    onSelectDestination = onSelectDestination,
                    onSelectAgentProfile = onSelectAgentProfile,
                    onAppModeChange = onAppModeChange,
                    onChatSettingsAction = onChatSettingsAction,
                    onNotificationSettingsAction = onNotificationSettingsAction,
                    onUpdateChatDisplayOverrides = onUpdateChatDisplayOverrides,
                    onClearChatDisplayOverrides = onClearChatDisplayOverrides,
                    onToggleStarModel = onToggleStarModel,
                    onOpenBotRoutines = onOpenBotRoutines,
                    starredMessages = starredMessages,
                    onUnstarMessage = onUnstarMessage,
                    onOpenAsBubble = onOpenAsBubble,
                    showPostConnectionPermissionPrompt = showPostConnectionPermissionPrompt,
                    needsBatteryOptimization = needsBatteryOptimization,
                    needsNotificationPermission = needsNotificationPermission,
                    onRequestNotificationsPermission = onRequestNotificationsPermission,
                    onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                    onDismissPermissionPrompt = handleDismissPermissionPrompt,
                    modifier = Modifier
                        .fillMaxSize()
                        .hyloBackdropSource(
                            state = shellBackdropState,
                            contentKey = uiState.currentDestination,
                        ),
                )
            }

            if (!compactInActiveRoom) {
                val navItems = remember(
                    visibleDestinations,
                    uiState.pendingAttentionCount,
                    shellUnreadInboxCount,
                    shellInboxHasAttention,
                    uiState.preferences.showInboxTabInNav,
                ) {
                    visibleDestinations.map { dest ->
                        val (badgeCount, hasAttention) = navBadgeFor(dest)
                        HyloNavBarItem(
                            key = dest.name,
                            label = dest.label,
                            selectedIcon = dest.selectedIcon,
                            unselectedIcon = dest.unselectedIcon,
                            testTag = "${StudioDeckTestTags.NAV_ITEM_PREFIX}${dest.name}",
                            badgeCount = badgeCount,
                            hasAttention = hasAttention,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { floatingBarHeightPx = it.height },
                ) {
                    HyloFloatingBottomBar(
                        items = navItems,
                        selectedIndex = visibleDestinations.indexOf(uiState.currentDestination)
                            .coerceAtLeast(0),
                        onSelectIndex = { idx ->
                            visibleDestinations.getOrNull(idx)?.let(onSelectDestination)
                        },
                        modifier = Modifier.testTag(StudioDeckTestTags.SHORT_NAV),
                        backdropState = shellBackdropState,
                    )
                }
            }
            }
        }
    }

    if (uiState.isAgentSwitcherOpen) {
        val openTeammateFromSwitcher: ((app.pixelmark.hylo.core.database.entity.AgentProfileEntity) -> Unit)? =
            if (chatsHubViewModel != null || agentsStudioViewModel != null) {
                { profile ->
                    onDismissAgentSwitcher()
                    if (chatsHubViewModel != null) {
                        chatsHubViewModel.openTeammateThread(profile) { target ->
                            onOpenBotChatFromStudio(
                                target.machineId,
                                target.profileName,
                                target.sessionId,
                                target.title,
                                target.model,
                            )
                        }
                    } else {
                        agentsStudioViewModel?.openCanonicalBotChat(profile, onOpenBotChatFromStudio)
                    }
                }
            } else {
                null
            }
        AgentSwitcherSheet(
            machineId = uiState.primaryMachine?.machineId.orEmpty(),
            activeProfileName = uiState.activeProfileName,
            profiles = uiState.profiles,
            preferences = uiState.preferences,
            onSelectAgentProfile = onSelectAgentProfile,
            onThemeModeChange = onThemeModeChange,
            onPaletteSourceChange = onPaletteSourceChange,
            onAmoledDarkChange = onAmoledDarkChange,
            onCalmerMotionChange = onCalmerMotionChange,
            onLinkPreviewsChange = onLinkPreviewsChange,
            onOpenTeammateDm = openTeammateFromSwitcher,
            onDismiss = onDismissAgentSwitcher,
        )
    }

    if (uiState.isAppearanceSheetOpen) {
        AppearanceSheet(
            preferences = uiState.preferences,
            onThemeModeChange = onThemeModeChange,
            onPaletteSourceChange = onPaletteSourceChange,
            onAmoledDarkChange = onAmoledDarkChange,
            onCalmerMotionChange = onCalmerMotionChange,
            onLinkPreviewsChange = onLinkPreviewsChange,
            onDismiss = onDismissAppearanceSheet,
        )
    }

    if (isModeGuideOpen) {
        ChatModeGuideSheet(
            activeMode = uiState.preferences.appMode,
            onSelectAppMode = onAppModeChange,
            onDismiss = { isModeGuideOpen = false },
        )
    }

    if (uiState.isMachineSheetOpen) {
        MachineDiagnosticsSheet(
            machines = uiState.machines,
            primaryMachine = uiState.primaryMachine,
            connectionStatus = uiState.connectionStatus,
            isDemoModeActive = uiState.isDemoModeActive,
            onSelectPrimaryMachine = onSelectPrimaryMachine,
            onReconnect = onReconnect,
            onRequestReauth = onRequestReauth,
            onRequestAddMachine = onRequestAddMachine,
            onRequestExitDemo = onRequestExitDemo,
            onRemoveMachine = onRemoveMachine,
            onUpdateMachineClientCert = onUpdateMachineClientCert,
            clientCertPickerLauncher = clientCertPickerLauncher,
            onDismiss = onDismissMachineSheet,
        )
    }

    if (uiState.isExitDemoDialogOpen) {
        ExitDemoConfirmDialog(
            isExiting = uiState.isExitingDemo,
            errorMessage = uiState.exitDemoErrorMessage,
            onConfirm = onConfirmExitDemo,
            onDismiss = onDismissExitDemoDialog,
        )
    }

    if (uiState.isQuickPhrasesSheetOpen) {
        QuickPhrasesSheet(
            phrases = quickPhrases,
            onSelectPhrase = null,
            onSavePhrase = onSaveQuickPhrase,
            onDeletePhrase = onDeleteQuickPhrase,
            onTogglePin = onTogglePinQuickPhrase,
            onMovePhrase = onMoveQuickPhrase,
            onDismiss = onDismissQuickPhrasesSheet,
        )
    }
    }
}

@Composable
private fun StudioMainWorkspace(
    uiState: StudioDeckUiState,
    useWideRail: Boolean,
    isExpandedWindow: Boolean,
    chatsHubViewModel: ChatsHubViewModel?,
    chatThreadViewModel: ChatThreadViewModel?,
    agentsStudioViewModel: AgentsStudioViewModel?,
    routinesViewModel: RoutinesViewModel?,
    hostControlViewModel: HostControlViewModel?,
    inboxBindings: InboxHubBindings? = null,
    onOpenBotChat: (String, String, String, String, String) -> Unit,
    onLaunchExternalUrl: (String) -> Unit,
    outerHorizontalPadding: Dp,
    centerHubTitleSymmetrically: Boolean,
    onOpenMachineSheet: () -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit = onOpenSettings,
    onOpenModeGuide: () -> Unit,
    onReconnect: () -> Unit,
    onRequestReauth: (MachineEntity?) -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestExitDemo: () -> Unit = {},
    hideCompactChromeForRoom: Boolean = false,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
    onCronNotificationsChange: (Boolean) -> Unit = {},
    onSelectDestination: (TopLevelDestination) -> Unit = {},
    onSelectAgentProfile: (String) -> Unit = {},
    onAppModeChange: (AppExperienceMode) -> Unit = {},
    onChatSettingsAction: (ChatSettingsAction) -> Unit = {},
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit = {},
    onUpdateChatDisplayOverrides: (String, ChatDisplayOverrides) -> Unit = { _, _ -> },
    onClearChatDisplayOverrides: (String) -> Unit = {},
    onToggleStarModel: (String) -> Unit = {},
    onOpenBotRoutines: (String) -> Unit = {},
    starredMessages: List<StarredMessageRecord> = emptyList(),
    onUnstarMessage: (StarredMessageRecord) -> Unit = {},
    onOpenAsBubble: (
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
    ) -> Boolean = { _, _, _, _, _ -> false },
    showPostConnectionPermissionPrompt: Boolean = false,
    needsBatteryOptimization: Boolean = false,
    needsNotificationPermission: Boolean = false,
    onRequestNotificationsPermission: () -> Unit = {},
    onOpenBatteryOptimizationSettings: () -> Unit = {},
    onDismissPermissionPrompt: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        if (!hideCompactChromeForRoom) {
            val isBotModeChats = uiState.currentDestination == TopLevelDestination.CHATS &&
                uiState.preferences.appMode == AppExperienceMode.BOT_FIRST
            val showModeGuideButton = uiState.currentDestination == TopLevelDestination.CHATS
            val showAgentAvatar = !isBotModeChats
            val topBarSubtitle = if (isBotModeChats) {
                "Bot Mode"
            } else {
                uiState.activeAgentDisplayName
            }
            DetachedStudioTopBar(
                machineName = uiState.primaryMachine?.displayName ?: "No host",
                connectionStatus = uiState.connectionStatus,
                hubTitle = uiState.currentDestination.label,
                activeAgentDisplayName = topBarSubtitle,
                activeAgentShapeId = uiState.activeAgentShapeId,
                activeAgentSeedColorArgb = uiState.profiles
                    .firstOrNull { it.profileName == uiState.activeProfileName }
                    ?.seedColorArgb,
                centerTitleSymmetrically = centerHubTitleSymmetrically,
                showAgentAvatar = showAgentAvatar,
                showModeGuideButton = showModeGuideButton,
                onMachinePillClick = onOpenMachineSheet,
                onAgentAvatarClick = onOpenAgentSwitcher,
                onSettingsClick = onOpenSettings,
                onModeGuideClick = onOpenModeGuide,
                modifier = Modifier.padding(horizontal = outerHorizontalPadding, vertical = 8.dp),
            )
        }

        var lastBannerStatus by remember {
            mutableStateOf<ConnectionStatus>(ConnectionStatus.Disconnected)
        }
        if (uiState.connectionStatus !is ConnectionStatus.Connected) {
            lastBannerStatus = uiState.connectionStatus
        }

        if (uiState.isDemoModeActive) {
            DemoModeIndicator(
                onExitClick = onRequestExitDemo,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else {
            AnimatedVisibility(
                visible = uiState.connectionStatus !is ConnectionStatus.Connected,
                enter = HyloMotion.disclosureEnter(),
                exit = HyloMotion.disclosureExit(),
            ) {
                InlineConnectionStatusBanner(
                    status = lastBannerStatus,
                    onReconnect = onReconnect,
                    onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }

        val calmerMotion = LocalHyloCalmerMotion.current
        AnimatedVisibility(
            visible = !uiState.isDemoModeActive && !hideCompactChromeForRoom && showPostConnectionPermissionPrompt,
            enter = if (calmerMotion) {
                EnterTransition.None
            } else {
                expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast())
            },
            exit = if (calmerMotion) {
                ExitTransition.None
            } else {
                shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast())
            },
        ) {
            PostConnectionPermissionPromptBanner(
                needsBatteryOptimization = needsBatteryOptimization,
                needsNotificationPermission = needsNotificationPermission,
                onRequestNotificationsPermission = onRequestNotificationsPermission,
                onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                onDismiss = onDismissPermissionPrompt,
                modifier = Modifier.padding(horizontal = outerHorizontalPadding, vertical = 4.dp),
            )
        }

        val launchTemplatePrompt: (String, String, Boolean) -> Unit = { profileName, prompt, sendImmediately ->
            val hub = chatsHubViewModel
            if (hub != null) {
                val targetMachineId = uiState.primaryMachine?.machineId.orEmpty()
                if (targetMachineId.isNotBlank()) {
                    chatThreadViewModel?.openPendingNewSession(
                        machineId = targetMachineId,
                        profileName = profileName,
                    )
                }
                onSelectDestination(TopLevelDestination.CHATS)
                hub.createNewChat(
                    profileOverride = profileName,
                    onError = { chatThreadViewModel?.cancelPendingNewSession() },
                ) { machineId, resolvedProfile, snapshot ->
                    chatThreadViewModel?.openCreatedSession(
                        machineId = machineId,
                        profileName = resolvedProfile,
                        snapshot = snapshot,
                        draftTextOverride = if (sendImmediately) "" else prompt,
                    )
                    if (sendImmediately) {
                        chatThreadViewModel?.sendPrompt(textOverride = prompt)
                    }
                }
            }
        }

        if (uiState.currentDestination == TopLevelDestination.CHATS) {
            val chatsHubState = if (chatsHubViewModel != null) {
                val observed by chatsHubViewModel.uiState.collectAsStateWithLifecycle()
                observed
            } else {
                remember(
                    uiState.primaryMachine,
                    uiState.activeProfileName,
                    uiState.activeAgentDisplayName,
                    uiState.activeAgentShapeId,
                    uiState.preferences.appMode,
                    uiState.profiles,
                ) {
                    ChatsHubUiState(
                        machineId = uiState.primaryMachine?.machineId.orEmpty(),
                        machineDisplayName = uiState.primaryMachine?.displayName ?: "Hermes host",
                        activeProfileName = uiState.activeProfileName,
                        activeAgentDisplayName = uiState.activeAgentDisplayName,
                        activeAgentShapeId = uiState.activeAgentShapeId,
                        appMode = uiState.preferences.appMode,
                        profiles = uiState.profiles,
                    )
                }
            }
            StudioChatsHubWorkspace(
                useWideRail = useWideRail,
                isExpandedWindow = isExpandedWindow,
                preferences = uiState.preferences,
                chatsHubState = chatsHubState,
                chatsHubViewModel = chatsHubViewModel,
                chatThreadViewModel = chatThreadViewModel,
                agentsStudioViewModel = agentsStudioViewModel,
                routinesViewModel = routinesViewModel,
                inboxBindings = inboxBindings,
                onOpenInbox = {
                    if (uiState.preferences.showInboxTabInNav) {
                        onSelectDestination(TopLevelDestination.INBOX)
                    } else {
                        routinesViewModel?.selectTab(RoutinesHubTab.INBOX)
                        onSelectDestination(TopLevelDestination.ROUTINES)
                    }
                },
                onOpenAgentSwitcher = onOpenAgentSwitcher,
                onSelectDestination = onSelectDestination,
                onSelectAgentProfile = onSelectAgentProfile,
                onSelectAppMode = onAppModeChange,
                onUpdateChatDisplayOverrides = onUpdateChatDisplayOverrides,
                onClearChatDisplayOverrides = onClearChatDisplayOverrides,
                onToggleStarModel = onToggleStarModel,
                onViewBotRoutines = onOpenBotRoutines,
                starredMessages = starredMessages,
                onUnstarMessage = onUnstarMessage,
                onOpenAsBubble = onOpenAsBubble,
                onReconnect = onReconnect,
                onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else if (uiState.currentDestination == TopLevelDestination.INBOX && routinesViewModel != null) {
            val routinesState by routinesViewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(routinesViewModel, inboxBindings?.isPaired) {
                if (inboxBindings?.isPaired != true) {
                    routinesViewModel.requestInboxRefresh()
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                HyloInboxHubHost(
                    routinesUiState = routinesState,
                    routinesViewModel = routinesViewModel,
                    onOpenSession = onOpenBotChat,
                    onLaunchTemplatePrompt = launchTemplatePrompt,
                    inboxBindings = inboxBindings,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenKanbanTask = { boardSlug, taskId ->
                        onSelectDestination(TopLevelDestination.ROUTINES)
                        routinesViewModel.openKanbanCardFromInbox(
                            boardSlug = boardSlug,
                            taskId = taskId,
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else if (uiState.currentDestination == TopLevelDestination.AGENTS && agentsStudioViewModel != null) {
            val agentsStudioState by agentsStudioViewModel.uiState.collectAsStateWithLifecycle()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                AgentsStudioScreen(
                    uiState = agentsStudioState,
                    viewModel = agentsStudioViewModel,
                    onOpenBotChat = onOpenBotChat,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                    linkPreviewsEnabled = uiState.preferences.linkPreviewsEnabled,
                    chatStyle = uiState.preferences.chatStyle,
                    dismissKeyboardOnSend = uiState.preferences.dismissKeyboardOnSend,
                    showRoomActivityEmoji = uiState.preferences.showRoomActivityEmoji,
                    pinnedBoardDeps = chatThreadViewModel?.let {
                        PinnedBoardHostDeps(it.genUiBoardRepository, it.genUiLivingBoardRegistry)
                    },
                    onSendPinnedBoardPrompt = { profile, prompt ->
                        agentsStudioViewModel.openCanonicalBotChat(profile) { machineId, profileName, sessionId, title, model ->
                            onOpenBotChat(machineId, profileName, sessionId, title, model)
                            chatThreadViewModel?.sendPrompt(textOverride = prompt)
                        }
                    },
                    onReconnect = onReconnect,
                    onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                    modifier = Modifier
                        .widthIn(max = 800.dp)
                        .fillMaxSize(),
                )
            }
        } else if (uiState.currentDestination == TopLevelDestination.ROUTINES && routinesViewModel != null) {
            val routinesState by routinesViewModel.uiState.collectAsStateWithLifecycle()
            DisposableEffect(routinesViewModel) {
                onDispose { routinesViewModel.clearRevealedTriggerSecret() }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                RoutinesHubScreen(
                    uiState = routinesState,
                    viewModel = routinesViewModel,
                    onOpenSession = onOpenBotChat,
                    onLaunchTemplatePrompt = launchTemplatePrompt,
                    onReconnect = onReconnect,
                    onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                    inboxBindings = inboxBindings,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    showInboxTab = !uiState.preferences.showInboxTabInNav,
                    modifier = Modifier
                        .then(
                            if (
                                routinesState.selectedTab == RoutinesHubTab.KANBAN ||
                                routinesState.selectedTab == RoutinesHubTab.CRON ||
                                routinesState.selectedTab == RoutinesHubTab.INBOX
                            ) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .widthIn(max = 800.dp)
                                    .fillMaxSize()
                            },
                        ),
                )
            }
        } else if (uiState.currentDestination == TopLevelDestination.HOST && hostControlViewModel != null) {
            val hostControlState by hostControlViewModel.uiState.collectAsStateWithLifecycle()
            DisposableEffect(hostControlViewModel) {
                onDispose { hostControlViewModel.clearRevealedEnvValues() }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                HostControlScreen(
                    uiState = hostControlState,
                    viewModel = hostControlViewModel,
                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                    onOpenMachineSheet = onOpenMachineSheet,
                    onRequestAddMachine = onRequestAddMachine,
                    onLaunchExternalUrl = onLaunchExternalUrl,
                    linkPreviewsEnabled = uiState.preferences.linkPreviewsEnabled,
                    onLinkPreviewsChange = onLinkPreviewsChange,
                    cronNotificationsEnabled = uiState.preferences.cronNotificationsEnabled,
                    onCronNotificationsChange = onCronNotificationsChange,
                    appMode = uiState.preferences.appMode,
                    onAppModeChange = onAppModeChange,
                    userPreferences = uiState.preferences,
                    onChatSettingsAction = onChatSettingsAction,
                    onNotificationSettingsAction = onNotificationSettingsAction,
                    onReconnect = onReconnect,
                    onSignInAgain = { onRequestReauth(uiState.primaryMachine) },
                    modifier = Modifier
                        .widthIn(max = 800.dp)
                        .fillMaxSize(),
                )
            }
        } else {
            StudioHubEmptyStage(
                uiState = uiState,
                onOpenAgentSwitcher = onOpenAgentSwitcher,
                onOpenAppearanceSheet = onOpenAppearanceSheet,
                onRequestAddMachine = onRequestAddMachine,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = outerHorizontalPadding),
            )
        }
    }
}

private data class WideChatPaneSelection(
    val activeSessionId: String? = null,
    val hasActiveSession: Boolean = false,
)

@Composable
private fun StudioChatsHubWorkspace(
    useWideRail: Boolean,
    isExpandedWindow: Boolean,
    chatsHubState: ChatsHubUiState,
    chatsHubViewModel: ChatsHubViewModel?,
    chatThreadViewModel: ChatThreadViewModel?,
    onOpenAgentSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
    agentsStudioViewModel: AgentsStudioViewModel? = null,
    routinesViewModel: RoutinesViewModel? = null,
    inboxBindings: InboxHubBindings? = null,
    onOpenInbox: () -> Unit = {},
    preferences: app.pixelmark.hylo.core.database.prefs.UserPreferences = app.pixelmark.hylo.core.database.prefs.UserPreferences(),
    onSelectDestination: (TopLevelDestination) -> Unit = {},
    onSelectAgentProfile: (String) -> Unit = {},
    onSelectAppMode: (AppExperienceMode) -> Unit = {},
    onUpdateChatDisplayOverrides: (String, ChatDisplayOverrides) -> Unit = { _, _ -> },
    onClearChatDisplayOverrides: (String) -> Unit = {},
    onToggleStarModel: (String) -> Unit = {},
    onViewBotRoutines: (String) -> Unit = {},
    starredMessages: List<StarredMessageRecord> = emptyList(),
    onUnstarMessage: (StarredMessageRecord) -> Unit = {},
    onOpenAsBubble: (
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
    ) -> Boolean = { _, _, _, _, _ -> false },
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
) {
    val todayDeps = remember(chatThreadViewModel) {
        chatThreadViewModel?.let { PinnedBoardHostDeps(it.genUiBoardRepository, it.genUiLivingBoardRegistry) }
    }
    val onSendTodayPrompt: (String) -> Unit = { prompt ->
        val profileName = chatsHubState.pinnedTodayBoardProfile ?: chatsHubState.activeProfileName
        val profile = chatsHubState.profiles.firstOrNull { it.profileName == profileName }
        if (profile != null) {
            chatsHubViewModel?.dismissTodaySheet()
            chatsHubViewModel?.openTeammateThread(profile) { target ->
                chatThreadViewModel?.openExistingSession(
                    machineId = target.machineId,
                    profileName = target.profileName,
                    sessionId = target.sessionId,
                    fallbackTitle = target.title,
                    fallbackModel = target.model,
                )
                chatThreadViewModel?.sendPrompt(textOverride = prompt)
            }
        }
    }
    val openSessionWithOptionalQuery: (app.pixelmark.hylo.core.database.entity.SessionSummaryEntity, String?) -> Unit = { session, searchQuery ->
        chatsHubViewModel?.markSessionRead(session)
        if (
            chatsHubState.appMode == AppExperienceMode.BOT_FIRST &&
            session.profileName.isNotBlank() &&
            session.profileName != chatsHubState.activeProfileName
        ) {
            onSelectAgentProfile(session.profileName)
        }
        chatThreadViewModel?.openExistingSession(
            machineId = session.machineId,
            profileName = session.profileName,
            sessionId = session.sessionId,
            fallbackTitle = session.title,
            fallbackModel = session.model,
            initialFindQuery = searchQuery,
        )
    }
    val onOpenSession: (app.pixelmark.hylo.core.database.entity.SessionSummaryEntity) -> Unit = { session ->
        openSessionWithOptionalQuery(
            session,
            chatsHubState.searchQuery.trim().takeIf { it.isNotEmpty() },
        )
    }
    val onOpenTeammate: (AgentProfileEntity) -> Unit = { profile ->
        chatsHubViewModel?.openTeammateThread(profile) { target ->
            if (
                chatsHubState.appMode == AppExperienceMode.BOT_FIRST &&
                target.profileName.isNotBlank() &&
                target.profileName != chatsHubState.activeProfileName
            ) {
                onSelectAgentProfile(target.profileName)
            }
            chatThreadViewModel?.openExistingSession(
                machineId = target.machineId,
                profileName = target.profileName,
                sessionId = target.sessionId,
                fallbackTitle = target.title,
                fallbackModel = target.model,
            )
        }
    }
    val wideChatSelection = if (useWideRail && chatThreadViewModel != null) {
        val initialSelection = remember(chatThreadViewModel) {
            val current = chatThreadViewModel.uiState.value
            WideChatPaneSelection(
                activeSessionId = current.activeSessionId,
                hasActiveSession = current.hasActiveSession,
            )
        }
        remember(chatThreadViewModel) {
            chatThreadViewModel.uiState
                .map { state ->
                    WideChatPaneSelection(
                        activeSessionId = state.activeSessionId,
                        hasActiveSession = state.hasActiveSession,
                    )
                }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = initialSelection).value
    } else {
        WideChatPaneSelection()
    }
    val onCreateNewChat: (String?) -> Unit = { profileOverride ->
        val hub = chatsHubViewModel
        val targetMachineId = chatsHubState.machineId.ifBlank {
            chatThreadViewModel?.uiState?.value?.machineId.orEmpty()
        }
        val targetProfileName = (profileOverride ?: chatsHubState.activeProfileName)
            .trim()
            .ifBlank { app.pixelmark.hylo.core.database.entity.MachineEntity.DEFAULT_PROFILE_NAME }
        if (hub != null && targetMachineId.isNotBlank() && !chatsHubState.isCreatingSession) {
            if (
                chatsHubState.appMode == AppExperienceMode.BOT_FIRST &&
                targetProfileName != chatsHubState.activeProfileName
            ) {
                onSelectAgentProfile(targetProfileName)
            }
            chatThreadViewModel?.openPendingNewSession(
                machineId = targetMachineId,
                profileName = targetProfileName,
            )
            hub.createNewChat(
                profileOverride = profileOverride,
                onError = {
                    chatThreadViewModel?.cancelPendingNewSession()
                },
            ) { machineId, profileName, snapshot ->
                if (
                    chatsHubState.appMode == AppExperienceMode.BOT_FIRST &&
                    profileName.isNotBlank() &&
                    profileName != chatsHubState.activeProfileName
                ) {
                    onSelectAgentProfile(profileName)
                }
                chatThreadViewModel?.attachPendingCreatedSession(
                    machineId = machineId,
                    profileName = profileName,
                    snapshot = snapshot,
                )
            }
        }
    }
    val onArchiveFromRoster: (app.pixelmark.hylo.core.database.entity.SessionSummaryEntity) -> Unit = { session ->
        chatsHubViewModel?.archiveSession(session) { archivedId ->
            val currentThread = chatThreadViewModel?.uiState?.value
            if (currentThread?.activeSessionId == archivedId || currentThread?.storedSessionId == archivedId) {
                chatThreadViewModel.closeActiveSession()
            }
        }
    }
    val onRenameFromRoster: (String, String, String) -> Unit = { sessionId, profileName, newTitle ->
        chatsHubViewModel?.renameSession(sessionId, profileName, newTitle)
        val currentThread = chatThreadViewModel?.uiState?.value
        if (currentThread?.activeSessionId == sessionId || currentThread?.storedSessionId == sessionId) {
            chatThreadViewModel.updateLocalTitle(newTitle)
        }
    }
    val onDeleteFromRoster: (String, String) -> Unit = { sessionId, profileName ->
        chatsHubViewModel?.deleteSession(sessionId, profileName) { deletedId ->
            val currentThread = chatThreadViewModel?.uiState?.value
            if (currentThread?.activeSessionId == deletedId || currentThread?.storedSessionId == deletedId) {
                chatThreadViewModel.closeActiveSession()
            }
        }
    }
    val onOpenAttentionItem: (app.pixelmark.hylo.ui.chat.AttentionSessionItem) -> Unit = { item ->
        chatThreadViewModel?.openExistingSession(
            machineId = item.machineId,
            profileName = item.profileName,
            sessionId = item.sessionId,
            fallbackTitle = item.title,
            fallbackModel = "",
        )
    }
    val onBulkSessionsClosed: (Set<String>) -> Unit = { closedIds ->
        val currentThread = chatThreadViewModel?.uiState?.value
        if (currentThread?.activeSessionId in closedIds || currentThread?.storedSessionId in closedIds) {
            chatThreadViewModel?.closeActiveSession()
        }
    }

    val routinesInboxSnapshot = if (routinesViewModel != null) {
        val observed by routinesViewModel.uiState.collectAsStateWithLifecycle()
        observed
    } else {
        null
    }
    val effectiveUnreadInboxCount = if (inboxBindings?.isPaired == true) {
        inboxBindings.totalUnreadCount
    } else {
        routinesInboxSnapshot?.unreadInboxCount ?: 0
    }
    val effectiveLatestUnreadInboxTitle = if (inboxBindings?.isPaired == true) {
        inboxBindings.latestUnreadExplicitItem?.title
    } else {
        routinesInboxSnapshot?.inboxItems?.firstOrNull { it.unread }?.let { item ->
            item.jobName.ifBlank { item.jobId.ifBlank { "Routine Delivery" } }
        }
    }
    val effectiveLatestUnreadInboxAttention = if (inboxBindings?.isPaired == true) {
        inboxBindings.latestUnreadExplicitItem?.attention == true
    } else {
        false
    }

    if (useWideRail) {
        // W2-D9 & DIRECTION-wave2-chat.md §1.A: Two-pane split inside WideNavigationRail workspace
        // (320.dp Roster bench on 600..839.dp, 360.dp on >= 840.dp + 1.dp outlineVariant seam + Active Chat canvas).
        Column(modifier = modifier.fillMaxSize()) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val targetRosterWidth = if (isExpandedWindow) 360.dp else 320.dp
                val rosterPaneWidth = if (maxWidth >= targetRosterWidth + 160.dp) {
                    targetRosterWidth
                } else {
                    (maxWidth * 0.45f).coerceAtLeast(220.dp)
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    ChatsHubScreen(
                        uiState = chatsHubState,
                        selectedSessionId = wideChatSelection.activeSessionId,
                        isTwoPaneBench = true,
                        onSearchQueryChanged = { chatsHubViewModel?.onSearchQueryChanged(it) },
                        onClearSearchQuery = { chatsHubViewModel?.clearSearchQuery() },
                        onToggleShowCronSessions = { chatsHubViewModel?.toggleShowCronSessions() },
                        onToggleShowBotSessions = { chatsHubViewModel?.toggleShowBotSessions() },
                        onToggleShowChannelsOnly = { chatsHubViewModel?.toggleShowChannelsOnly() },
                        onToggleShowOtherProfiles = { chatsHubViewModel?.toggleShowOtherProfiles() },
                        onToggleShowArchivedSessions = { chatsHubViewModel?.toggleShowArchivedSessions() },
                        onOpenSession = onOpenSession,
                        onOpenSessionWithQuery = openSessionWithOptionalQuery,
                        onTogglePin = { chatsHubViewModel?.togglePin(it) },
                        onArchiveSession = onArchiveFromRoster,
                        onUnarchiveSession = { chatsHubViewModel?.unarchiveSession(it) },
                        onRenameSession = onRenameFromRoster,
                        onDeleteSession = onDeleteFromRoster,
                        onLoadOlderSessions = { chatsHubViewModel?.loadOlderSessions() },
                        onCreateNewChat = onCreateNewChat,
                        onOpenAgentSwitcher = onOpenAgentSwitcher,
                        onRefresh = { chatsHubViewModel?.refreshRoster() },
                        onDismissStatusNotice = { chatsHubViewModel?.dismissStatusNotice() },
                        onReconnect = onReconnect,
                        onSignInAgain = onSignInAgain,
                        onOpenAttentionItem = onOpenAttentionItem,
                        onEnterSelectionMode = { chatsHubViewModel?.enterSelectionMode(it) },
                        onToggleSessionSelected = { chatsHubViewModel?.toggleSessionSelected(it) },
                        onSelectAllSessions = { chatsHubViewModel?.selectAllVisibleSessions() },
                        onExitSelectionMode = { chatsHubViewModel?.exitSelectionMode() },
                        onBulkArchiveSelected = { archive ->
                            chatsHubViewModel?.bulkArchiveSelected(
                                archive = archive,
                                onSessionsClosed = onBulkSessionsClosed,
                            )
                        },
                        onBulkDeleteSelected = {
                            chatsHubViewModel?.bulkDeleteSelected(
                                onSessionsClosed = onBulkSessionsClosed,
                            )
                        },
                        onPruneEmptySessions = { chatsHubViewModel?.pruneEmptySessions() },
                        onOpenTeammate = onOpenTeammate,
                        onToggleBotPinned = { chatsHubViewModel?.toggleBotPinned(it) },
                        onToggleBotHidden = { chatsHubViewModel?.toggleBotHidden(it) },
                        onToggleBotCollapsed = { chatsHubViewModel?.toggleBotCollapsed(it) },
                        onToggleShowHiddenBots = { chatsHubViewModel?.toggleShowHiddenBots() },
                        onToggleShowAttentionOnly = { chatsHubViewModel?.toggleShowAttentionOnly() },
                        onFocusBotSessions = { chatsHubViewModel?.focusBotSessions(it) },
                        onViewBotRoutines = onViewBotRoutines,
                        onSelectAppMode = onSelectAppMode,
                        todayDeps = todayDeps,
                        onOpenTodaySheet = { chatsHubViewModel?.openTodaySheet() },
                        onDismissTodaySheet = { chatsHubViewModel?.dismissTodaySheet() },
                        onRefreshTodayBoard = { chatsHubViewModel?.refreshTodayBoard() },
                        onUnpinTodayBoard = { chatsHubViewModel?.unpinTodayBoard() },
                        onRepinTodayBoard = { boardId, profile -> chatsHubViewModel?.repinTodayBoard(boardId, profile) },
                        onTodayBoardLoaded = { chatsHubViewModel?.onTodayBoardLoaded() },
                        onSendTodayPrompt = onSendTodayPrompt,
                        starredMessages = starredMessages,
                        onOpenStarredMessage = { record ->
                            chatThreadViewModel?.openExistingSession(
                                machineId = record.machineId,
                                profileName = record.profileName,
                                sessionId = record.sessionId,
                                fallbackTitle = record.sessionTitle,
                                fallbackModel = "",
                            )
                            chatThreadViewModel?.requestScrollToStarredMessage(
                                messageId = record.messageId,
                                rowId = record.rowId,
                            )
                        },
                        onUnstarMessage = onUnstarMessage,
                        unreadInboxCount = effectiveUnreadInboxCount,
                        latestUnreadInboxTitle = effectiveLatestUnreadInboxTitle,
                        latestUnreadInboxAttention = effectiveLatestUnreadInboxAttention,
                        onOpenInbox = onOpenInbox,
                        onSelectFolderFilter = { chatsHubViewModel?.selectFolderFilter(it) },
                        onToggleTagFilter = { chatsHubViewModel?.toggleTagFilter(it) },
                        onSelectProjectFilter = { chatsHubViewModel?.selectProjectFilter(it) },
                        onClearOrganizationFilters = { chatsHubViewModel?.clearOrganizationFilters() },
                        onCreateFolder = { name, parentId -> chatsHubViewModel?.createFolder(name, parentId) },
                        onRenameFolder = { id, newName -> chatsHubViewModel?.renameFolder(id, newName) },
                        onMoveFolderOrder = { id, dir -> chatsHubViewModel?.moveFolderOrder(id, dir) },
                        onDeleteFolder = { chatsHubViewModel?.deleteFolder(it) },
                        onCreateTag = { chatsHubViewModel?.createTag(it) },
                        onRenameTag = { id, newName -> chatsHubViewModel?.renameTag(id, newName) },
                        onDeleteTag = { chatsHubViewModel?.deleteTag(it) },
                        onAssignSessionFolder = { session, folderId ->
                            chatsHubViewModel?.assignSessionFolder(session, folderId)
                        },
                        onToggleSessionTag = { session, tagId ->
                            chatsHubViewModel?.toggleSessionTag(session, tagId)
                        },
                        onBulkAssignFolderSelected = { chatsHubViewModel?.bulkAssignFolderToSelected(it) },
                        onBulkApplyTagSelected = { tagId, attach ->
                            chatsHubViewModel?.bulkApplyTagToSelected(tagId, attach)
                        },
                        modifier = Modifier
                            .width(rosterPaneWidth)
                            .fillMaxHeight(),
                    )

                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.fillMaxHeight(),
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        if (wideChatSelection.hasActiveSession && chatThreadViewModel != null) {
                            StudioWideChatThreadPane(
                                chatThreadViewModel = chatThreadViewModel,
                                chatsHubViewModel = chatsHubViewModel,
                                agentsStudioViewModel = agentsStudioViewModel,
                                routinesViewModel = routinesViewModel,
                                preferences = preferences,
                                useWideRail = useWideRail,
                                onSelectDestination = onSelectDestination,
                                onSelectAgentProfile = onSelectAgentProfile,
                                onUpdateChatDisplayOverrides = onUpdateChatDisplayOverrides,
                                onClearChatDisplayOverrides = onClearChatDisplayOverrides,
                                onToggleStarModel = onToggleStarModel,
                                onOpenAgentSwitcher = onOpenAgentSwitcher,
                                onOpenAsBubble = onOpenAsBubble,
                                onReconnect = onReconnect,
                                onSignInAgain = onSignInAgain,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            TwoPaneEmptyChatStage(
                                activeAgentDisplayName = chatsHubState.activeAgentDisplayName,
                                activeAgentShapeId = chatsHubState.activeAgentShapeId,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    } else {
        ChatsHubScreen(
            uiState = chatsHubState,
            selectedSessionId = null,
            isTwoPaneBench = false,
            onSearchQueryChanged = { chatsHubViewModel?.onSearchQueryChanged(it) },
            onClearSearchQuery = { chatsHubViewModel?.clearSearchQuery() },
            onToggleShowCronSessions = { chatsHubViewModel?.toggleShowCronSessions() },
            onToggleShowBotSessions = { chatsHubViewModel?.toggleShowBotSessions() },
            onToggleShowChannelsOnly = { chatsHubViewModel?.toggleShowChannelsOnly() },
            onToggleShowOtherProfiles = { chatsHubViewModel?.toggleShowOtherProfiles() },
            onToggleShowArchivedSessions = { chatsHubViewModel?.toggleShowArchivedSessions() },
            onOpenSession = onOpenSession,
            onOpenSessionWithQuery = openSessionWithOptionalQuery,
            onTogglePin = { chatsHubViewModel?.togglePin(it) },
            onArchiveSession = onArchiveFromRoster,
            onUnarchiveSession = { chatsHubViewModel?.unarchiveSession(it) },
            onRenameSession = onRenameFromRoster,
            onDeleteSession = onDeleteFromRoster,
            onLoadOlderSessions = { chatsHubViewModel?.loadOlderSessions() },
            onCreateNewChat = onCreateNewChat,
            onOpenAgentSwitcher = onOpenAgentSwitcher,
            onRefresh = { chatsHubViewModel?.refreshRoster() },
            onDismissStatusNotice = { chatsHubViewModel?.dismissStatusNotice() },
            onReconnect = onReconnect,
            onSignInAgain = onSignInAgain,
            onOpenAttentionItem = onOpenAttentionItem,
            onEnterSelectionMode = { chatsHubViewModel?.enterSelectionMode(it) },
            onToggleSessionSelected = { chatsHubViewModel?.toggleSessionSelected(it) },
            onSelectAllSessions = { chatsHubViewModel?.selectAllVisibleSessions() },
            onExitSelectionMode = { chatsHubViewModel?.exitSelectionMode() },
            onBulkArchiveSelected = { archive ->
                chatsHubViewModel?.bulkArchiveSelected(
                    archive = archive,
                    onSessionsClosed = onBulkSessionsClosed,
                )
            },
            onBulkDeleteSelected = {
                chatsHubViewModel?.bulkDeleteSelected(
                    onSessionsClosed = onBulkSessionsClosed,
                )
            },
            onPruneEmptySessions = { chatsHubViewModel?.pruneEmptySessions() },
            onOpenTeammate = onOpenTeammate,
            onToggleBotPinned = { chatsHubViewModel?.toggleBotPinned(it) },
            onToggleBotHidden = { chatsHubViewModel?.toggleBotHidden(it) },
            onToggleBotCollapsed = { chatsHubViewModel?.toggleBotCollapsed(it) },
            onToggleShowHiddenBots = { chatsHubViewModel?.toggleShowHiddenBots() },
            onToggleShowAttentionOnly = { chatsHubViewModel?.toggleShowAttentionOnly() },
            onFocusBotSessions = { chatsHubViewModel?.focusBotSessions(it) },
            onViewBotRoutines = onViewBotRoutines,
            onSelectAppMode = onSelectAppMode,
            todayDeps = todayDeps,
            onOpenTodaySheet = { chatsHubViewModel?.openTodaySheet() },
            onDismissTodaySheet = { chatsHubViewModel?.dismissTodaySheet() },
            onRefreshTodayBoard = { chatsHubViewModel?.refreshTodayBoard() },
            onUnpinTodayBoard = { chatsHubViewModel?.unpinTodayBoard() },
            onRepinTodayBoard = { boardId, profile -> chatsHubViewModel?.repinTodayBoard(boardId, profile) },
            onTodayBoardLoaded = { chatsHubViewModel?.onTodayBoardLoaded() },
            onSendTodayPrompt = onSendTodayPrompt,
            starredMessages = starredMessages,
            onOpenStarredMessage = { record ->
                chatThreadViewModel?.openExistingSession(
                    machineId = record.machineId,
                    profileName = record.profileName,
                    sessionId = record.sessionId,
                    fallbackTitle = record.sessionTitle,
                    fallbackModel = "",
                )
                chatThreadViewModel?.requestScrollToStarredMessage(
                    messageId = record.messageId,
                    rowId = record.rowId,
                )
            },
            onUnstarMessage = onUnstarMessage,
            unreadInboxCount = effectiveUnreadInboxCount,
            latestUnreadInboxTitle = effectiveLatestUnreadInboxTitle,
            latestUnreadInboxAttention = effectiveLatestUnreadInboxAttention,
            onOpenInbox = onOpenInbox,
            onSelectFolderFilter = { chatsHubViewModel?.selectFolderFilter(it) },
            onToggleTagFilter = { chatsHubViewModel?.toggleTagFilter(it) },
            onSelectProjectFilter = { chatsHubViewModel?.selectProjectFilter(it) },
            onClearOrganizationFilters = { chatsHubViewModel?.clearOrganizationFilters() },
            onCreateFolder = { name, parentId -> chatsHubViewModel?.createFolder(name, parentId) },
            onRenameFolder = { id, newName -> chatsHubViewModel?.renameFolder(id, newName) },
            onMoveFolderOrder = { id, dir -> chatsHubViewModel?.moveFolderOrder(id, dir) },
            onDeleteFolder = { chatsHubViewModel?.deleteFolder(it) },
            onCreateTag = { chatsHubViewModel?.createTag(it) },
            onRenameTag = { id, newName -> chatsHubViewModel?.renameTag(id, newName) },
            onDeleteTag = { chatsHubViewModel?.deleteTag(it) },
            onAssignSessionFolder = { session, folderId ->
                chatsHubViewModel?.assignSessionFolder(session, folderId)
            },
            onToggleSessionTag = { session, tagId ->
                chatsHubViewModel?.toggleSessionTag(session, tagId)
            },
            onBulkAssignFolderSelected = { chatsHubViewModel?.bulkAssignFolderToSelected(it) },
            onBulkApplyTagSelected = { tagId, attach ->
                chatsHubViewModel?.bulkApplyTagToSelected(tagId, attach)
            },
            modifier = modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun StudioWideChatThreadPane(
    chatThreadViewModel: ChatThreadViewModel,
    chatsHubViewModel: ChatsHubViewModel?,
    agentsStudioViewModel: AgentsStudioViewModel?,
    routinesViewModel: RoutinesViewModel?,
    preferences: app.pixelmark.hylo.core.database.prefs.UserPreferences,
    useWideRail: Boolean,
    onSelectDestination: (TopLevelDestination) -> Unit,
    onSelectAgentProfile: (String) -> Unit,
    onUpdateChatDisplayOverrides: (String, ChatDisplayOverrides) -> Unit,
    onClearChatDisplayOverrides: (String) -> Unit,
    onToggleStarModel: (String) -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onOpenAsBubble: (
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
    ) -> Boolean,
    onReconnect: () -> Unit,
    onSignInAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chatThreadState by chatThreadViewModel.uiState.collectAsStateWithLifecycle()
    val wideSessionKey = chatThreadState.sessionSettingsKey
    val wideDisplaySettings = preferences.resolveChatDisplay(wideSessionKey)
    val wideDisplayOverrides = wideSessionKey?.let {
        preferences.chatDisplayOverrides[it]
    } ?: ChatDisplayOverrides()
    ChatThreadScreen(
        uiState = chatThreadState,
        genUiRepository = chatThreadViewModel.genUiBoardRepository,
        genUiLivingRegistry = chatThreadViewModel.genUiLivingBoardRegistry,
        isExpandedWidth = true,
        showBackButton = false,
        linkPreviewsEnabled = preferences.linkPreviewsEnabled,
        chatStyle = preferences.chatStyle,
        dismissKeyboardOnSend = preferences.dismissKeyboardOnSend,
        showWorkspaceLocationInHeader = preferences.showWorkspaceLocationInHeader,
        streamReplies = preferences.streamReplies,
        showConversationMinimap = preferences.showConversationMinimap,
        displaySettings = wideDisplaySettings,
        currentDisplayOverrides = wideDisplayOverrides,
        onUpdateDisplayOverrides = { overrides ->
            wideSessionKey?.let { onUpdateChatDisplayOverrides(it, overrides) }
        },
        onResetDisplayOverrides = {
            wideSessionKey?.let { onClearChatDisplayOverrides(it) }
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
        canOpenAsBubble = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && preferences.chatBubblesEnabled,
        canSaveAsRoutine = routinesViewModel != null,
        onSaveTaskAsTemplate = { template -> routinesViewModel?.saveManualTemplate(template) },
        onScheduleTaskAsCron = { name, prompt, profileName ->
            routinesViewModel?.stageCronDraft(
                name = name,
                prompt = prompt,
                profileName = profileName,
            )
            onSelectDestination(TopLevelDestination.ROUTINES)
        },
        onOpenAsBubble = {
            val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
            if (sid.isNullOrBlank() || chatThreadState.machineId.isBlank()) {
                false
            } else {
                onOpenAsBubble(
                    chatThreadState.machineId,
                    chatThreadState.profileName,
                    sid,
                    chatThreadState.sessionTitle,
                    chatThreadState.modelLabel,
                )
            }
        },
        onNavigateBack = chatThreadViewModel::closeActiveSession,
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
                machineId = chatThreadState.machineId,
                profileName = chatThreadState.profileName,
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
                chatsHubViewModel?.renameSession(sid, chatThreadState.profileName, newTitle)
                chatThreadViewModel.updateLocalTitle(newTitle)
            }
        },
        onArchiveSession = {
            val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
            if (!sid.isNullOrBlank()) {
                chatsHubViewModel?.archiveSessionById(
                    sessionId = sid,
                    profileName = chatThreadState.profileName,
                    machineId = chatThreadState.machineId,
                )
            }
            chatThreadViewModel.closeActiveSession()
        },
        onDeleteSession = {
            val sid = chatThreadState.storedSessionId ?: chatThreadState.activeSessionId
            if (!sid.isNullOrBlank()) {
                chatsHubViewModel?.deleteSession(sid, chatThreadState.profileName)
            }
            chatThreadViewModel.closeActiveSession()
        },
        onOpenAgentSwitcher = onOpenAgentSwitcher,
        onLoadModelOptions = { chatThreadViewModel.loadAvailableModels(refresh = false) },
        onRefreshModelOptions = { chatThreadViewModel.loadAvailableModels(refresh = true) },
        onSelectSessionModel = chatThreadViewModel::selectSessionModel,
        onSelectSessionModelImmediate = chatThreadViewModel::switchModelImmediatelyFromStall,
        onTryFallbackModel = chatThreadViewModel::tryFallbackModelNow,
        onClearPendingDeferredSwitch = chatThreadViewModel::clearPendingDeferredSwitch,
        onSelectReasoningEffort = chatThreadViewModel::selectReasoningEffort,
        starredModels = preferences.starredModels,
        onToggleStarModel = onToggleStarModel,
        onLoadSubagentTail = chatThreadViewModel::loadSubagentTail,
        onStopSubagent = chatThreadViewModel::interruptSubagent,
        onSteerSubagent = chatThreadViewModel::steerSubagent,
        onOpenChildSession = { childId, title ->
            val machineId = chatThreadState.machineId
            if (machineId.isNotBlank()) {
                chatThreadViewModel.openExistingSession(
                    machineId = machineId,
                    profileName = chatThreadState.profileName,
                    sessionId = childId,
                    fallbackTitle = title,
                    fallbackModel = "",
                )
            }
        },
        onApplySlashSuggestion = chatThreadViewModel::applySlashSuggestion,
        onRewindToUserMessage = { rowId, prefill ->
            chatThreadViewModel.rewindToUserMessage(rowId = rowId, prefillText = prefill)
        },
        onRegenerateLastTurn = chatThreadViewModel::regenerateLastTurn,
        onLoadContextBreakdown = chatThreadViewModel::loadContextBreakdown,
        onCompactContext = chatThreadViewModel::compressSession,
        onBranchSession = { chatThreadViewModel.branchSession() },
        onBranchFromMessage = { rowId, promptText ->
            chatThreadViewModel.branchSession(fromRowId = rowId, prefillText = promptText)
        },
        onLoadCheckpoints = chatThreadViewModel::loadCheckpoints,
        onLoadCheckpointDiff = chatThreadViewModel::loadCheckpointDiff,
        onRestoreCheckpoint = chatThreadViewModel::restoreCheckpoint,
        onExportMarkdown = chatThreadViewModel::exportSessionMarkdown,
        onConsumeExportedMarkdown = chatThreadViewModel::consumeExportedMarkdown,
        onLoadFullToolOutput = chatThreadViewModel::loadFullToolOutput,
        onDismissStatusNotice = chatThreadViewModel::dismissStatusNotice,
        onReconnect = onReconnect,
        onSignInAgain = onSignInAgain,
        onConfirmExpensiveModelSwitch = chatThreadViewModel::confirmPendingExpensiveModelSwitch,
        onDismissExpensiveModelSwitch = chatThreadViewModel::dismissPendingExpensiveModelSwitch,
        onRespondApproval = chatThreadViewModel::respondApproval,
        onRespondClarify = chatThreadViewModel::respondClarify,
        onDeclineUnsupportedRequest = chatThreadViewModel::declineUnsupportedServerRequest,
        onRespondSecret = chatThreadViewModel::respondSecretValue,
        onRejectSecret = chatThreadViewModel::rejectSecretRequest,
        onRespondBrowserHandoff = chatThreadViewModel::respondBrowserHandoff,
        onRespondConnection = chatThreadViewModel::respondConnectionOperation,
        onWakeConnection = chatThreadViewModel::wakeAndRefreshConnectionOperation,
        browserStreamClientFactory = chatThreadViewModel.browserStreamClientFactory,
        pinnedBoards = rememberPinnedBoardsChatBindings(
            chatsHubViewModel = chatsHubViewModel,
            agentsStudioViewModel = agentsStudioViewModel,
            chatThreadState = chatThreadState,
            chatThreadViewModel = chatThreadViewModel,
            useWideRail = useWideRail,
            onSelectDestination = onSelectDestination,
            onSelectAgentProfile = onSelectAgentProfile,
        ),
        onConsumeBrowserHandoffAutoOpen = chatThreadViewModel::consumeBrowserHandoffAutoOpen,
        modifier = modifier,
    )
}

@Composable
private fun DetachedStudioTopBar(
    machineName: String,
    connectionStatus: ConnectionStatus,
    hubTitle: String,
    activeAgentDisplayName: String,
    activeAgentShapeId: app.pixelmark.hylo.core.designsystem.component.AgentShapeId,
    activeAgentSeedColorArgb: Int?,
    centerTitleSymmetrically: Boolean,
    showAgentAvatar: Boolean,
    showModeGuideButton: Boolean,
    onMachinePillClick: () -> Unit,
    onAgentAvatarClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onModeGuideClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
    ) {
        val leadingButtonCount = 1 + if (showModeGuideButton) 1 else 0
        val trailingButtonCount = 1 + if (showAgentAvatar) 1 else 0
        val leadingWidth = (leadingButtonCount * 48).dp
        val trailingWidth = (trailingButtonCount * 48).dp
        val balancedSidePadding = maxOf(leadingWidth, trailingWidth) + 4.dp
        val useBalancedPadding =
            centerTitleSymmetrically || maxWidth >= balancedSidePadding * 2 + 112.dp
        val titleStartPadding = if (useBalancedPadding) {
            balancedSidePadding
        } else {
            leadingWidth + 4.dp
        }
        val titleEndPadding = if (useBalancedPadding) {
            balancedSidePadding
        } else {
            trailingWidth + 4.dp
        }

        Row(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MachineConnectionPill(
                machineName = machineName,
                connectionStatus = connectionStatus,
                onClick = onMachinePillClick,
                modifier = Modifier.testTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL),
            )

            if (showModeGuideButton) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                        positioning = TooltipAnchorPosition.Below,
                    ),
                    tooltip = {
                        PlainTooltip {
                            Text("How Classic & Bot Mode work")
                        }
                    },
                    state = rememberTooltipState(),
                ) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onModeGuideClick()
                                },
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = "Chat mode guide"
                            }
                            .testTag(StudioDeckTestTags.TOP_BAR_MODE_GUIDE_BUTTON),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(start = titleStartPadding, end = titleEndPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = hubTitle,
                modifier = Modifier.testTag(StudioDeckTestTags.HUB_TITLE),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.testTag(StudioDeckTestTags.TOP_BAR_ACTIVE_AGENT_SUBTITLE),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Text(
                    text = activeAgentDisplayName,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                    positioning = TooltipAnchorPosition.Below,
                ),
                tooltip = {
                    PlainTooltip {
                        Text("Settings")
                    }
                },
                state = rememberTooltipState(),
            ) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onSettingsClick()
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            contentDescription = "Settings"
                        }
                        .testTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            if (showAgentAvatar) {
                val (topBarAvatarContainer, topBarAvatarContent) = rememberAgentAvatarColors(
                    seedColorArgb = activeAgentSeedColorArgb,
                )
                AgentPolygonAvatar(
                    shapeId = activeAgentShapeId,
                    contentDescription = "Active agent: $activeAgentDisplayName. Switch agent",
                    modifier = Modifier.testTag(StudioDeckTestTags.TOP_BAR_AVATAR),
                    monogram = activeAgentDisplayName.take(1).uppercase(),
                    active = false,
                    visualSize = 40.dp,
                    containerColor = topBarAvatarContainer,
                    contentColor = topBarAvatarContent,
                    onClick = onAgentAvatarClick,
                )
            }
        }
    }
}

@Composable
private fun MachineConnectionPill(
    machineName: String,
    connectionStatus: ConnectionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetDotColor = when (connectionStatus) {
        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.tertiary
        is ConnectionStatus.Connecting,
        is ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.secondary
        ConnectionStatus.Disconnected,
        is ConnectionStatus.ReauthRequired -> MaterialTheme.colorScheme.error
    }
    val dotColor by animateColorAsState(
        targetValue = targetDotColor,
        animationSpec = HyloMotion.effectsFast(),
        label = "machine_status_dot_color",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (connectionStatus is ConnectionStatus.Connected) 1f else 0.88f,
        animationSpec = HyloMotion.spatialFast(),
        label = "machine_status_dot_scale",
    )
    val statusWord = when (connectionStatus) {
        is ConnectionStatus.Connected -> "connected"
        is ConnectionStatus.Connecting -> "connecting"
        is ConnectionStatus.Reconnecting -> "reconnecting"
        is ConnectionStatus.ReauthRequired -> "re-authentication required"
        ConnectionStatus.Disconnected -> "offline"
    }

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "Gateway host $machineName, $statusWord"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(40.dp)) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }
}

@Composable
private fun DemoModeIndicator(
    onExitClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .semantics {
                contentDescription = "Demo mode. Offline simulated workspace."
            }
            .testTag(StudioDeckTestTags.DEMO_MODE_INDICATOR),
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Demo mode · Offline",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onExitClick,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .semantics {
                        contentDescription = "Exit demo and clear demo data"
                    }
                    .testTag(StudioDeckTestTags.EXIT_DEMO_BUTTON),
            ) {
                Text(
                    text = "Exit demo",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ExitDemoConfirmDialog(
    isExiting: Boolean,
    errorMessage: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val keepFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { keepFocusRequester.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = { if (!isExiting) onDismiss() },
        modifier = Modifier.testTag(StudioDeckTestTags.EXIT_DEMO_DIALOG),
        title = {
            Text(
                text = "Exit demo mode?",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This clears all demo chats, boards, routines, inbox items, edits, and settings from this device. Your real gateway data is not affected. Hylo returns to gateway setup.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (isExiting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentDescription = "Clearing demo data",
                        )
                        Text(
                            text = "Clearing demo data...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isExiting,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(StudioDeckTestTags.EXIT_DEMO_CONFIRM_BUTTON),
            ) {
                Text("Exit demo")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isExiting,
                modifier = Modifier
                    .focusRequester(keepFocusRequester)
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(StudioDeckTestTags.EXIT_DEMO_CANCEL_BUTTON),
            ) {
                Text("Keep demo")
            }
        },
    )
}

@Composable
private fun InlineConnectionStatusBanner(
    status: ConnectionStatus,
    onReconnect: () -> Unit,
    onSignInAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReauth = status is ConnectionStatus.ReauthRequired
    val containerColor = when (status) {
        is ConnectionStatus.ReauthRequired -> MaterialTheme.colorScheme.errorContainer
        is ConnectionStatus.Connecting,
        is ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.secondaryContainer
        ConnectionStatus.Disconnected,
        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when (status) {
        is ConnectionStatus.ReauthRequired -> MaterialTheme.colorScheme.onErrorContainer
        is ConnectionStatus.Connecting,
        is ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.onSecondaryContainer
        ConnectionStatus.Disconnected,
        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = if (isReauth) LiveRegionMode.Assertive else LiveRegionMode.Polite
            }
            .testTag(StudioDeckTestTags.CONNECTION_BANNER),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (status is ConnectionStatus.Connecting || status is ConnectionStatus.Reconnecting) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(24.dp),
                    color = contentColor,
                    contentDescription = "Reconnecting gateway",
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                val headline = when (status) {
                    is ConnectionStatus.ReauthRequired -> status.reason.ifBlank {
                        "Session expired. Sign in again."
                    }
                    is ConnectionStatus.Reconnecting -> "Reconnecting (attempt ${status.attempt})"
                    is ConnectionStatus.Connecting -> "Connecting to gateway..."
                    ConnectionStatus.Disconnected -> "Gateway offline"
                    is ConnectionStatus.Connected -> "Connected"
                }
                Text(
                    text = headline,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
                val detail = when (status) {
                    is ConnectionStatus.Reconnecting -> status.lastError
                    ConnectionStatus.Disconnected -> "Cached agents and settings remain available."
                    else -> null
                }
                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                isReauth -> {
                    Button(
                        onClick = onSignInAgain,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(StudioDeckTestTags.BANNER_REAUTH_BUTTON),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Text(
                            text = "Sign in again",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }

                status is ConnectionStatus.Reconnecting || status is ConnectionStatus.Disconnected -> {
                    FilledTonalButton(
                        onClick = onReconnect,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(StudioDeckTestTags.BANNER_RECONNECT_BUTTON),
                    ) {
                        Text(
                            text = "Reconnect",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PostConnectionPermissionPromptBanner(
    needsBatteryOptimization: Boolean,
    needsNotificationPermission: Boolean,
    onRequestNotificationsPermission: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitleText = when {
        needsNotificationPermission && needsBatteryOptimization ->
            "Allow alerts and set App Info → Battery → Unrestricted for reliable live updates."
        needsNotificationPermission ->
            "Enable live alerts for streaming replies, approvals, and routines."
        else ->
            "Open App Info → Battery → Unrestricted for reliable live alerts."
    }
    val actionButtonColors = ButtonDefaults.textButtonColors(
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (needsNotificationPermission) {
                        Icons.Rounded.NotificationsActive
                    } else {
                        Icons.Rounded.BatteryAlert
                    },
                    contentDescription = null,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(20.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Background setup",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(StudioDeckTestTags.PERMISSION_PROMPT_DISMISS_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss setup prompt",
                    )
                }
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                if (needsNotificationPermission) {
                    TextButton(
                        onClick = onRequestNotificationsPermission,
                        colors = actionButtonColors,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .semantics {
                                contentDescription = "Enable notification alerts"
                            }
                            .testTag(StudioDeckTestTags.PERMISSION_PROMPT_NOTIFICATIONS_BUTTON),
                    ) {
                        Text(
                            text = "Allow alerts",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
                if (needsBatteryOptimization) {
                    TextButton(
                        onClick = onOpenBatteryOptimizationSettings,
                        colors = actionButtonColors,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .semantics {
                                contentDescription = "Open battery optimization settings"
                            }
                            .testTag(StudioDeckTestTags.PERMISSION_PROMPT_BATTERY_BUTTON),
                    ) {
                        Text(
                            text = "Battery settings",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
private fun StudioHubEmptyStage(
    uiState: StudioDeckUiState,
    onOpenAgentSwitcher: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val machineName = uiState.primaryMachine?.displayName ?: "Hermes host"
    val destination = uiState.currentDestination

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val activeSeed = uiState.profiles
            .firstOrNull { it.profileName == uiState.activeProfileName }
            ?.seedColorArgb
        val (hubAvatarContainer, hubAvatarContent) = rememberAgentAvatarColors(seedColorArgb = activeSeed)
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
        AgentPolygonAvatar(
            shapeId = destination.emptyHubShape,
            contentDescription = "${destination.label} hub emblem",
            visualSize = 68.dp,
            active = false,
            morphOnActive = false,
            monogram = destination.label.take(1),
            containerColor = hubAvatarContainer,
            contentColor = hubAvatarContent,
        )

        when (destination) {
            TopLevelDestination.CHATS -> Unit

            TopLevelDestination.INBOX -> {
                Text(
                    text = "Inbox is all caught up",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Routine deliveries, briefings, and digests from $machineName appear here once connected.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            TopLevelDestination.AGENTS -> {
                val syncedCount = uiState.profiles.size
                Text(
                    text = if (syncedCount == 1) "1 profile synced" else "$syncedCount profiles synced",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Active workspace uses ${uiState.activeAgentDisplayName} (${uiState.activeAgentModelLabel}). Tap to inspect or switch.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                SegmentedListItem(
                    onClick = onOpenAgentSwitcher,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    leadingContent = {
                        AgentPolygonAvatar(
                            shapeId = uiState.activeAgentShapeId,
                            contentDescription = null,
                            monogram = uiState.activeAgentDisplayName.take(1).uppercase(),
                            active = false,
                            visualSize = 44.dp,
                            containerColor = hubAvatarContainer,
                            contentColor = hubAvatarContent,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = "@${uiState.activeProfileName} • ${uiState.activeAgentModelLabel}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                    content = {
                        Text(
                            text = uiState.activeAgentDisplayName,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                    },
                )

                FilledTonalButton(
                    onClick = onOpenAgentSwitcher,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                    shape = MaterialTheme.shapes.full,
                ) {
                    Text(
                        text = "Open switcher",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            TopLevelDestination.ROUTINES -> {
                Text(
                    text = "Schedules stand by",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Cron jobs, blueprints, and Kanban pipelines from $machineName unlock in Wave 4.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "hermes-gateway-v1",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            TopLevelDestination.HOST -> {
                Text(
                    text = machineName,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 18.sp,
                        maxFontSize = 24.sp,
                        stepSize = 2.sp,
                    ),
                )
                Text(
                    text = "Gateway ${uiState.connectionStatusSummary}. Appearance, motion, and host security live here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                val baseUrl = uiState.primaryMachine?.baseUrl
                if (!baseUrl.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = baseUrl,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SegmentedListItem(
                        onClick = onOpenAppearanceSheet,
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag(StudioDeckTestTags.HOST_APPEARANCE_ROW),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        leadingContent = {
                            Icon(imageVector = Icons.Default.Tune, contentDescription = null)
                        },
                        supportingContent = {
                            Text(
                                text = "Palette source, AMOLED dark plane, and Calmer motion",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        },
                        content = {
                            Text(
                                text = "Appearance & motion",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        },
                    )

                    SegmentedListItem(
                        onClick = onRequestAddMachine,
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag(StudioDeckTestTags.HOST_ADD_MACHINE_ROW),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        leadingContent = {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null)
                        },
                        supportingContent = {
                            Text(
                                text = "Pair another Hermes Gateway Webapp host",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            Icon(imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        },
                        content = {
                            Text(
                                text = "Add machine",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun MachineDiagnosticsSheet(
    machines: List<MachineEntity>,
    primaryMachine: MachineEntity?,
    connectionStatus: ConnectionStatus,
    isDemoModeActive: Boolean = false,
    onSelectPrimaryMachine: (String) -> Unit,
    onReconnect: () -> Unit,
    onRequestReauth: (MachineEntity?) -> Unit,
    onRequestAddMachine: () -> Unit,
    onRequestExitDemo: () -> Unit = {},
    onRemoveMachine: ((String) -> Unit)? = null,
    onUpdateMachineClientCert: ((String, String?) -> Unit)? = null,
    clientCertPickerLauncher: ClientCertPickerLauncher = ClientCertPickerLauncher.AndroidKeyChain,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val haptics = rememberHyloHaptics()
    var isModeGuideOpen by remember { mutableStateOf(false) }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Gateway machines",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                machines.forEachIndexed { index, machine ->
                    val isPrimary = machine.machineId == primaryMachine?.machineId
                    SegmentedListItem(
                        selected = isPrimary,
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onSelectPrimaryMachine(machine.machineId)
                        },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = machines.size,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        supportingContent = {
                            val isDemoMachine = DemoModeConstants.isDemoMachineId(machine.machineId)
                            val isCloudPass = machine.authKind == AuthKind.NOUS_CLOUD_PASS
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (isDemoMachine) {
                                    Text(
                                        text = "Offline simulated workspace",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    if (isCloudPass) {
                                        Text(
                                            text = "Hermes Cloud · Nous Portal",
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(
                                        text = machine.baseUrl,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            if (isPrimary) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Active machine",
                                )
                            }
                        },
                        content = {
                            Text(
                                text = machine.displayName,
                                style = if (isPrimary) {
                                    MaterialTheme.typography.titleMediumEmphasized
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                            )
                        },
                    )
                }
            }

            if (isDemoModeActive || DemoModeConstants.isDemoMachineId(primaryMachine?.machineId)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onRequestExitDemo()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("machine_sheet_exit_demo_button"),
                ) {
                    Text(
                        text = "Exit demo",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            } else {
                if (primaryMachine != null && onUpdateMachineClientCert != null) {
                    val savedAlias = primaryMachine.clientCertAlias?.trim()?.takeIf { it.isNotEmpty() }
                    SegmentedListItem(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            val (host, port) = ClientCertPickerLauncher.parseHostAndPort(primaryMachine.baseUrl)
                            clientCertPickerLauncher.launch(
                                context = context,
                                host = host,
                                port = port,
                                preselectedAlias = savedAlias,
                                onAliasSelected = { selected ->
                                    if (!selected.isNullOrBlank()) {
                                        onUpdateMachineClientCert(primaryMachine.machineId, selected)
                                    }
                                },
                            )
                        },
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(StudioDeckTestTags.MACHINE_SHEET_CLIENT_CERT_ROW),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        supportingContent = {
                            if (savedAlias != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = savedAlias,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag(StudioDeckTestTags.MACHINE_SHEET_CLIENT_CERT_ALIAS),
                                    )
                                    Text(
                                        text = "Tap to replace · Cleared or changed certs reconnect automatically.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            } else {
                                Text(
                                    text = "None selected · Choose from Android KeyChain for mTLS hosts.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        },
                        trailingContent = {
                            if (savedAlias != null) {
                                IconButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        onUpdateMachineClientCert(primaryMachine.machineId, null)
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        )
                                        .testTag(StudioDeckTestTags.MACHINE_SHEET_CLIENT_CERT_CLEAR_BUTTON),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear client certificate",
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Key,
                                    contentDescription = "Select client certificate",
                                )
                            }
                        },
                        content = {
                            Text(
                                text = "Client certificate (mTLS)",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (connectionStatus is ConnectionStatus.ReauthRequired) {
                        Button(
                            onClick = {
                                onDismiss()
                                onRequestReauth(primaryMachine)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text(
                                text = "Sign in again",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onReconnect()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text(
                                text = "Reconnect",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onRequestAddMachine()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(
                            text = "Add machine",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }

                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onRequestAddMachine()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(StudioDeckTestTags.MACHINE_SHEET_NOUS_PORTAL_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Nous Portal & Cloud Agents",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }

                if (primaryMachine != null && onRemoveMachine != null) {
                    OutlinedButton(
                        onClick = { showRemoveConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(
                            text = "Remove host (${primaryMachine.displayName})",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showRemoveConfirm && primaryMachine != null && onRemoveMachine != null) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = {
                Text(
                    text = "Remove host?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "This removes ${primaryMachine.displayName} and clears its stored credentials from this device.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveConfirm = false
                        onRemoveMachine(primaryMachine.machineId)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Remove host")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemoveConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

/** Builds the Pin / Unpin bindings handed to in-transcript GenUI boards (`P5-D1`). */
@Composable
private fun rememberPinnedBoardsChatBindings(
    chatsHubViewModel: ChatsHubViewModel?,
    agentsStudioViewModel: AgentsStudioViewModel?,
    chatThreadState: ChatThreadUiState,
    chatThreadViewModel: ChatThreadViewModel,
    useWideRail: Boolean,
    onSelectDestination: (TopLevelDestination) -> Unit,
    onSelectAgentProfile: (String) -> Unit,
): PinnedBoardsChatBindings? {
    val hub = chatsHubViewModel ?: return null
    val hubState by hub.uiState.collectAsStateWithLifecycle()
    val profileName = chatThreadState.profileName
    val teammateBoardId = hubState.profiles
        .firstOrNull { it.profileName == profileName }
        ?.pinnedBoardId
    val todayBoardId = hubState.pinnedTodayBoardId
    return remember(
        hub,
        agentsStudioViewModel,
        chatThreadViewModel,
        profileName,
        teammateBoardId,
        todayBoardId,
        useWideRail,
        onSelectDestination,
        onSelectAgentProfile,
    ) {
        PinnedBoardsChatBindings(
            pinnedTodayBoardId = todayBoardId,
            pinnedTeammateBoardId = teammateBoardId,
            teammateLabel = profileName,
            onPinToTeammate = { blockId ->
                hub.pinBoardToTeammate(blockId, profileName)
            },
            onPinToToday = { blockId ->
                hub.pinBoardToToday(blockId, profileName)
            },
            onUnpinFromTeammate = { hub.unpinBoardFromTeammate(profileName) },
            onUnpinFromToday = { hub.unpinTodayBoard() },
            onOpenTodayBoard = {
                if (!useWideRail) {
                    chatThreadViewModel.closeActiveSession()
                }
                onSelectDestination(TopLevelDestination.CHATS)
                hub.openTodaySheet()
            },
            onOpenTeammateLivingBoard = {
                onSelectAgentProfile(profileName)
                agentsStudioViewModel?.requestExpandLivingBoard(profileName)
                onSelectDestination(TopLevelDestination.AGENTS)
            },
        )
    }
}
