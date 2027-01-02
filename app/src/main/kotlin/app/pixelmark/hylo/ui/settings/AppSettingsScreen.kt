@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.settings

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSplitSwitchDivider
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBanner
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBannerTone
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.host.SystemReliabilityAction
import app.pixelmark.hylo.ui.inbox.InboxHubBindings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class AppSettingsSubScreen {
    HOME_WIDGETS,
    CHAT,
    NOTIFICATIONS,
    ABOUT,
}

object AppSettingsTestTags {
    const val ROOT = "app_settings_root"
    const val BACK_BUTTON = "app_settings_back_button"
    const val MENU_LIST = "app_settings_menu_list"
    const val ERROR_BANNER = "app_settings_error_banner"
}

@Composable
fun AppSettingsScreen(
    userPreferences: UserPreferences,
    onBack: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onAppModeChange: (AppExperienceMode) -> Unit,
    onChatSettingsAction: (ChatSettingsAction) -> Unit,
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit,
    onSystemReliabilityAction: (SystemReliabilityAction) -> Unit,
    modifier: Modifier = Modifier,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
    onCronNotificationsChange: (Boolean) -> Unit = {},
    onShowInboxTabInNavChange: (Boolean) -> Unit = {},
    notificationCronJobs: List<CronJobItem> = emptyList(),
    notificationEventTriggers: List<EventTriggerItem> = emptyList(),
    isLoadingNotificationRoutines: Boolean = false,
    onRefreshNotificationRoutines: () -> Unit = {},
    errorMessage: String? = null,
    onDismissError: () -> Unit = {},
    initialSubScreen: AppSettingsSubScreen? = null,
    activeSubScreen: AppSettingsSubScreen? = null,
    onSelectSubScreen: ((AppSettingsSubScreen?) -> Unit)? = null,
    inboxBindings: InboxHubBindings? = null,
    isDemoModeActive: Boolean = false,
    onExitDemoClick: () -> Unit = {},
) {
    val haptics = rememberHyloHaptics()
    val calmerMotion = LocalHyloCalmerMotion.current

    var localSubScreen by rememberSaveable { mutableStateOf(initialSubScreen) }
    val currentSubScreen = if (onSelectSubScreen != null) activeSubScreen else localSubScreen
    val setSubScreen: (AppSettingsSubScreen?) -> Unit = { next ->
        if (onSelectSubScreen != null) {
            onSelectSubScreen(next)
        } else {
            localSubScreen = next
        }
    }
    var showAppModeSheet by rememberSaveable { mutableStateOf(false) }
    var showUserProfileSheet by rememberSaveable { mutableStateOf(false) }

    var categoryBackProgress by remember { mutableFloatStateOf(0f) }
    var categoryBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    LaunchedEffect(currentSubScreen) {
        if (currentSubScreen == null && categoryBackProgress != 0f) {
            categoryBackProgress = 0f
        }
    }

    if (currentSubScreen != null) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { backEvent ->
                    categoryBackEdge = backEvent.swipeEdge
                    categoryBackProgress = backEvent.progress.coerceIn(0f, 1f)
                }
                categoryBackProgress = 0f
                setSubScreen(null)
            } catch (_: CancellationException) {
                categoryBackProgress = 0f
            }
        }
    } else {
        BackHandler(enabled = true, onBack = onBack)
    }

    val spatialSpec = HyloMotion.spatialDefault<IntOffset>()
    val fadeSpec = HyloMotion.effectsFast<Float>()

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(AppSettingsTestTags.ROOT),
    ) {
        if (!errorMessage.isNullOrBlank()) {
            HyloStatusBanner(
                message = errorMessage,
                tone = HyloStatusBannerTone.ERROR,
                onDismiss = onDismissError,
                dismissContentDescription = "Dismiss message",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag(AppSettingsTestTags.ERROR_BANNER),
            )
        }

        AnimatedContent(
            targetState = currentSubScreen,
            transitionSpec = {
                if (calmerMotion) {
                    fadeIn(animationSpec = fadeSpec) togetherWith
                        fadeOut(animationSpec = fadeSpec)
                } else if (targetState != null && initialState == null) {
                    (slideInHorizontally(animationSpec = spatialSpec) { it / 5 } +
                        fadeIn(animationSpec = fadeSpec)) togetherWith
                        (slideOutHorizontally(animationSpec = spatialSpec) { -it / 8 } +
                            fadeOut(animationSpec = fadeSpec))
                } else {
                    (slideInHorizontally(animationSpec = spatialSpec) { -it / 8 } +
                        fadeIn(animationSpec = fadeSpec)) togetherWith
                        (slideOutHorizontally(animationSpec = spatialSpec) { it / 5 } +
                            fadeOut(animationSpec = fadeSpec))
                }
            },
            label = "app_settings_subscreen_drilldown",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { subScreen ->
            when (subScreen) {
                AppSettingsSubScreen.HOME_WIDGETS -> {
                    HomeWidgetsSubScreen(
                        onBack = {
                            haptics(HyloHapticEvent.TICK)
                            setSubScreen(null)
                        },
                        calmerMotion = calmerMotion,
                        categoryBackEdge = categoryBackEdge,
                        categoryBackProgress = categoryBackProgress,
                    )
                }

                AppSettingsSubScreen.CHAT -> {
                    ChatSettingsSubScreen(
                        preferences = userPreferences,
                        onAction = onChatSettingsAction,
                        onBack = {
                            haptics(HyloHapticEvent.TICK)
                            setSubScreen(null)
                        },
                        calmerMotion = calmerMotion,
                        categoryBackEdge = categoryBackEdge,
                        categoryBackProgress = categoryBackProgress,
                    )
                }

                AppSettingsSubScreen.NOTIFICATIONS -> {
                    NotificationSettingsSubScreen(
                        preferences = userPreferences,
                        cronJobs = notificationCronJobs,
                        eventTriggers = notificationEventTriggers,
                        isLoadingRoutines = isLoadingNotificationRoutines,
                        onAction = { action ->
                            onNotificationSettingsAction(action)
                            if (action is NotificationSettingsAction.SetRoutineNotificationMode) {
                                onCronNotificationsChange(
                                    action.mode != RoutineNotificationMode.OFF,
                                )
                            }
                        },
                        onSystemReliabilityAction = onSystemReliabilityAction,
                        onBack = {
                            haptics(HyloHapticEvent.TICK)
                            setSubScreen(null)
                        },
                        calmerMotion = calmerMotion,
                        categoryBackEdge = categoryBackEdge,
                        categoryBackProgress = categoryBackProgress,
                        inboxBindings = inboxBindings,
                    )
                }

                AppSettingsSubScreen.ABOUT -> {
                    AboutHyloSubScreen(
                        openLinksInApp = userPreferences.openLinksInApp,
                        onBack = {
                            haptics(HyloHapticEvent.TICK)
                            setSubScreen(null)
                        },
                        calmerMotion = calmerMotion,
                        categoryBackEdge = categoryBackEdge,
                        categoryBackProgress = categoryBackProgress,
                    )
                }

                null -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        onBack()
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        )
                                        .testTag(AppSettingsTestTags.BACK_BUTTON),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Close settings",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = "Settings",
                                        style = MaterialTheme.typography.titleLargeEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Local Android preferences for Hylo",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag(AppSettingsTestTags.MENU_LIST),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                top = 8.dp,
                                end = 16.dp,
                                bottom = 16.dp + LocalHyloFloatingBarInset.current,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (isDemoModeActive) {
                                item(key = "offline_demo_section") {
                                    OfflineDemoSettingsCard(
                                        onExitDemoClick = onExitDemoClick,
                                    )
                                }
                            }
                            item(key = "user_profile_card") {
                                UserProfileSettingsCard(
                                    userProfile = userPreferences.userProfile,
                                    onClick = { showUserProfileSheet = true },
                                )
                            }
                            item(key = "app_settings_group") {
                                AppSettingsGroup(
                                    appMode = userPreferences.appMode,
                                    userPreferences = userPreferences,
                                    onOpenAppModeSheet = { showAppModeSheet = true },
                                    onOpenAppearanceSheet = onOpenAppearanceSheet,
                                    onOpenChatSettings = {
                                        setSubScreen(AppSettingsSubScreen.CHAT)
                                    },
                                    onOpenNotifications = {
                                        onRefreshNotificationRoutines()
                                        setSubScreen(AppSettingsSubScreen.NOTIFICATIONS)
                                    },
                                    onOpenHomeWidgets = {
                                        setSubScreen(AppSettingsSubScreen.HOME_WIDGETS)
                                    },
                                    onOpenAbout = {
                                        setSubScreen(AppSettingsSubScreen.ABOUT)
                                    },
                                )
                            }
                            item(key = "navigation_settings_group") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "NAVIGATION",
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                    HyloSegmentedListGroup {
                                        AppSettingsSwitchRow(
                                            index = 0,
                                            count = 1,
                                            categoryKey = "general",
                                            icon = Icons.Rounded.Inbox,
                                            title = "Show Inbox in navigation bar",
                                            subtitle = "Pin Inbox to the bottom bar and rail. When off, find it under Routines.",
                                            checked = userPreferences.showInboxTabInNav,
                                            onCheckedChange = onShowInboxTabInNavChange,
                                            testTag = HostControlTestTags.APP_SHOW_INBOX_NAV_SWITCH,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAppModeSheet) {
        AppModePickerSheet(
            appMode = userPreferences.appMode,
            onSelectMode = { mode ->
                showAppModeSheet = false
                onAppModeChange(mode)
            },
            onDismiss = { showAppModeSheet = false },
        )
    }

    if (showUserProfileSheet) {
        UserProfileEditorSheet(
            userProfile = userPreferences.userProfile,
            onSave = { displayName, avatarFilePath ->
                showUserProfileSheet = false
                onChatSettingsAction(
                    ChatSettingsAction.SetUserProfile(
                        displayName = displayName,
                        avatarFilePath = avatarFilePath,
                    ),
                )
            },
            onDismiss = { showUserProfileSheet = false },
        )
    }
}

@Composable
internal fun AppSettingsGroup(
    appMode: AppExperienceMode,
    userPreferences: UserPreferences,
    onOpenAppModeSheet: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onOpenChatSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenHomeWidgets: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "APP SETTINGS",
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        HyloSegmentedListGroup {
            val rowCount = 6
            AppSettingsNavigationRow(
                index = 0,
                count = rowCount,
                categoryKey = "agent",
                icon = Icons.Rounded.SmartToy,
                title = "App Mode",
                subtitle = if (appMode == AppExperienceMode.BOT_FIRST) {
                    "Bot Mode — All bots with recent sessions"
                } else {
                    "Classic Mode — Active agent chat list"
                },
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenAppModeSheet()
                },
                modifier = Modifier.testTag(HostControlTestTags.APP_MODE_ROW),
            )
            AppSettingsNavigationRow(
                index = 1,
                count = rowCount,
                categoryKey = "display",
                icon = Icons.Rounded.Palette,
                title = "Appearance",
                subtitle = "Theme, palette, AMOLED dark & calmer motion",
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenAppearanceSheet()
                },
                modifier = Modifier.testTag(HostControlTestTags.APP_APPEARANCE_ROW),
            )
            val chatStyleSummary = if (userPreferences.chatStyle == ChatStyle.BUBBLES) {
                "Bubbles"
            } else {
                "Standard"
            }
            val repliesSummary = if (userPreferences.streamReplies) {
                "Streaming"
            } else {
                "Full replies"
            }
            AppSettingsNavigationRow(
                index = 2,
                count = rowCount,
                categoryKey = "general",
                icon = Icons.Rounded.Forum,
                title = "Chat",
                subtitle = "$chatStyleSummary · $repliesSummary",
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenChatSettings()
                },
                modifier = Modifier.testTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW),
            )
            AppSettingsNavigationRow(
                index = 3,
                count = rowCount,
                categoryKey = "updates",
                icon = Icons.Rounded.Notifications,
                title = "Notifications & background",
                subtitle = formatNotificationSettingsSummary(userPreferences),
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenNotifications()
                },
                modifier = Modifier.testTag(HostControlTestTags.APP_NOTIFICATIONS_ROW),
            )
            AppSettingsNavigationRow(
                index = 4,
                count = rowCount,
                categoryKey = "updates",
                icon = Icons.Rounded.Widgets,
                title = "Home screen widgets",
                subtitle = "Pin Teammates, Living Brief, Quick Studio & Recent Chats",
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenHomeWidgets()
                },
                modifier = Modifier.testTag(HostControlTestTags.APP_HOME_WIDGETS_ROW),
            )
            AppSettingsNavigationRow(
                index = 5,
                count = rowCount,
                categoryKey = "display",
                icon = Icons.Rounded.Info,
                title = "About Hylo",
                subtitle = "Version ${BuildConfig.VERSION_NAME} · Privacy & licenses",
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenAbout()
                },
                modifier = Modifier.testTag(HostControlTestTags.APP_ABOUT_ROW),
            )
        }
    }
}

@Composable
internal fun AppSettingsSwitchRow(
    index: Int,
    count: Int,
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val haptics = rememberHyloHaptics()
    SegmentedListItem(
        checked = checked,
        onCheckedChange = { next ->
            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
            onCheckedChange(next)
        },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        modifier = Modifier
            .hyloSegmentedListItem(index = index, count = count, minHeight = 60.dp)
            .testTag(testTag),
        leadingContent = {
            HyloCategoryIconBadge(
                categoryKey = categoryKey,
                icon = icon,
                size = 36.dp,
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HyloSplitSwitchDivider()
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                )
            }
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun HomeWidgetsSubScreen(
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val showPinFallback: () -> Unit = {
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                "Your launcher does not support in-app widget pinning. Long-press your home screen and choose Widgets -> Hylo.",
            )
        }
    }

    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!calmerMotion && categoryBackProgress > 0f) {
                        val direction = if (categoryBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                        translationX = direction * size.width * 0.08f * categoryBackProgress
                        scaleX = detailScale
                        scaleY = detailScale
                        shape = RoundedCornerShape(detailCornerDp)
                        clip = true
                    }
                },
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(HostControlTestTags.CONFIG_CATEGORY_BACK),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to settings",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HyloCategoryIconBadge(
                        categoryKey = "updates",
                        icon = Icons.Rounded.Widgets,
                        size = 34.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = "Home screen widgets",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Pin Hylo widgets to your launcher",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.HOME_WIDGETS_SCREEN),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 8.dp + LocalHyloFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "home_widgets_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "HOME SCREEN",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        HyloSegmentedListGroup {
                            AppSettingsNavigationRow(
                                index = 0,
                                count = 4,
                                categoryKey = "agent",
                                icon = Icons.Rounded.Group,
                                title = "Pin Teammates widget",
                                subtitle = "Up to 4 teammates with live status dots and unread counts.",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (!HyloWidgetUpdater.requestPinTeammatesWidget(context)) showPinFallback()
                                },
                                modifier = Modifier.testTag(HostControlTestTags.APP_PIN_TEAMMATES_WIDGET_ROW),
                            )
                            AppSettingsNavigationRow(
                                index = 1,
                                count = 4,
                                categoryKey = "updates",
                                icon = Icons.Rounded.Dashboard,
                                title = "Pin Living Brief widget",
                                subtitle = "Cached KPIs and checklist lines from your pinned board.",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (!HyloWidgetUpdater.requestPinLivingBriefWidget(context)) showPinFallback()
                                },
                                modifier = Modifier.testTag(HostControlTestTags.APP_PIN_LIVING_BRIEF_WIDGET_ROW),
                            )
                            AppSettingsNavigationRow(
                                index = 2,
                                count = 4,
                                categoryKey = "general",
                                icon = Icons.Rounded.Widgets,
                                title = "Pin Quick Studio widget",
                                subtitle = "One-tap launcher for new chats, Agents, Routines, and Host.",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (!HyloWidgetUpdater.requestPinQuickWidget(context)) showPinFallback()
                                },
                                modifier = Modifier.testTag(HostControlTestTags.APP_PIN_WIDGET_ROW),
                            )
                            AppSettingsNavigationRow(
                                index = 3,
                                count = 4,
                                categoryKey = "general",
                                icon = Icons.Rounded.Forum,
                                title = "Pin Recent Chats widget",
                                subtitle = "Resume your 3 latest conversations from the home screen.",
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (!HyloWidgetUpdater.requestPinRecentChatsWidget(context)) showPinFallback()
                                },
                                modifier = Modifier.testTag(HostControlTestTags.APP_PIN_RECENT_CHATS_WIDGET_ROW),
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

@Composable
internal fun BatteryOptimizationSettingsRow(
    index: Int,
    count: Int,
    batteryOptimizationIgnored: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppSettingsNavigationRow(
        index = index,
        count = count,
        categoryKey = if (batteryOptimizationIgnored) "updates" else "security",
        icon = if (batteryOptimizationIgnored) {
            Icons.Rounded.BatteryChargingFull
        } else {
            Icons.Rounded.BatteryAlert
        },
        title = "Battery optimization",
        subtitle = if (batteryOptimizationIgnored) {
            "Unrestricted — recommended for reliable live gateway sessions"
        } else {
            "Recommended: open App Info → Battery → Unrestricted for reliable live alerts"
        },
        onClick = onClick,
        trailingIcon = if (batteryOptimizationIgnored) {
            Icons.Rounded.Check
        } else {
            Icons.AutoMirrored.Filled.KeyboardArrowRight
        },
        trailingTint = if (batteryOptimizationIgnored) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier,
    )
}

@Composable
private fun AppSettingsNavigationRow(
    index: Int,
    count: Int,
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    trailingTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    val colors = HyloSegmentedListDefaults.colors()
    val itemModifier = modifier.hyloSegmentedListItem(index = index, count = count, minHeight = 60.dp)
    val leading: @Composable () -> Unit = {
        HyloCategoryIconBadge(
            categoryKey = categoryKey,
            icon = icon,
            size = 36.dp,
        )
    }
    val supporting: @Composable () -> Unit = {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val trailing: (@Composable () -> Unit)? = trailingIcon?.let { vector ->
        {
            Icon(
                imageVector = vector,
                contentDescription = null,
                tint = trailingTint,
            )
        }
    }
    val titleContent: @Composable () -> Unit = {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    if (onClick != null) {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = colors,
            modifier = itemModifier,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = titleContent,
        )
    } else {
        SegmentedListItem(
            shapes = shapes,
            colors = colors,
            modifier = itemModifier,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = titleContent,
        )
    }
}

@Composable
internal fun AppModePickerSheet(
    appMode: AppExperienceMode,
    onSelectMode: (AppExperienceMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(HostControlTestTags.APP_MODE_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "App Mode",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                text = "Choose how the Chats tab organizes your agents and conversations.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppModePreviewCard(
                    title = "Classic Mode",
                    subtitle = "Active agent chat list & quick teammates strip",
                    selected = appMode == AppExperienceMode.CLASSIC,
                    isBotPreview = false,
                    onClick = {
                        haptics(HyloHapticEvent.TOGGLE_ON)
                        onSelectMode(AppExperienceMode.CLASSIC)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(HostControlTestTags.APP_MODE_CLASSIC_CARD),
                )
                AppModePreviewCard(
                    title = "Bot Mode",
                    subtitle = "All bots upfront with recent sessions & pin/hide",
                    selected = appMode == AppExperienceMode.BOT_FIRST,
                    isBotPreview = true,
                    onClick = {
                        haptics(HyloHapticEvent.TOGGLE_ON)
                        onSelectMode(AppExperienceMode.BOT_FIRST)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(HostControlTestTags.APP_MODE_BOT_CARD),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AppModePreviewCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isBotPreview: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val borderColor = if (selected) colorScheme.primary else colorScheme.outlineVariant
    val containerColor = if (selected) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLow

    Surface(
        shape = HyloShapeTokens.LargeIncreased,
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.selectable(
            selected = selected,
            role = Role.RadioButton,
            onClick = onClick,
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isBotPreview) {
                        repeat(2) { idx ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (idx == 0) colorScheme.primary else colorScheme.tertiary),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(if (idx == 0) 48.dp else 40.dp)
                                        .height(6.dp)
                                        .clip(HyloShapeTokens.Full)
                                        .background(colorScheme.onSurface.copy(alpha = 0.7f)),
                                )
                            }
                            if (idx == 0) {
                                repeat(2) {
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 16.dp)
                                            .fillMaxWidth(0.75f)
                                            .height(5.dp)
                                            .clip(HyloShapeTokens.Full)
                                            .background(colorScheme.onSurfaceVariant.copy(alpha = 0.45f)),
                                    )
                                }
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(3) { chipIdx ->
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(10.dp)
                                        .clip(HyloShapeTokens.Full)
                                        .background(
                                            if (chipIdx == 0) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                                        ),
                                )
                            }
                        }
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (it == 1) 0.7f else 0.9f)
                                    .height(7.dp)
                                    .clip(HyloShapeTokens.Full)
                                    .background(colorScheme.onSurfaceVariant.copy(alpha = 0.45f)),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    modifier = Modifier.weight(1f),
                )
                RadioButton(
                    selected = selected,
                    onClick = null,
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OfflineDemoSettingsCard(
    onExitDemoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Offline demo",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "All content is simulated and stored only on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onExitDemoClick,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("settings_exit_demo_button"),
                ) {
                    Text(
                        text = "Exit demo",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}
