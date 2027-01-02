@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.settings

import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.host.SystemReliabilityAction

import android.Manifest
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSplitSwitchDivider
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import app.pixelmark.hylo.ui.inbox.InboxConnectionAndPushCard
import app.pixelmark.hylo.ui.inbox.InboxHubBindings
import app.pixelmark.hylo.ui.inbox.InboxPairingSheet
import app.pixelmark.hylo.ui.inbox.JobRuleBottomSheet
import app.pixelmark.hylo.ui.inbox.NotificationControlPlanePane
import app.pixelmark.hylo.ui.inbox.formatInboxJobRuleBadgeLabel
import app.pixelmark.hylo.ui.inbox.inboxJobRuleBadgeStyle
import app.pixelmark.hylo.ui.inbox.resolveOrDraftJobRule

internal data class RoutineNotificationListEntry(
    val routineKey: String,
    val title: String,
    val profileName: String,
    val metadataLine: String,
    val isEventTrigger: Boolean,
    val cronJob: CronJobItem? = null,
)

@Composable
internal fun NotificationSettingsSubScreen(
    preferences: UserPreferences,
    cronJobs: List<CronJobItem>,
    eventTriggers: List<EventTriggerItem>,
    isLoadingRoutines: Boolean,
    onAction: (NotificationSettingsAction) -> Unit,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
    inboxBindings: InboxHubBindings? = null,
    onSystemReliabilityAction: (SystemReliabilityAction) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme

    var showInboxPairingSheet by rememberSaveable { mutableStateOf(false) }
    var notificationsGranted by remember {
        mutableStateOf(HyloLiveUpdateManager.canPostNotifications(context))
    }
    var bubbleStatusLabel by remember {
        mutableStateOf(HyloLiveUpdateManager.bubblePreferenceStatusLabel(context))
    }
    var batteryOptimizationIgnored by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = HyloLiveUpdateManager.canPostNotifications(context)
                bubbleStatusLabel = HyloLiveUpdateManager.bubblePreferenceStatusLabel(context)
                batteryOptimizationIgnored =
                    HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsGranted = granted
    }

    var routineSearch by rememberSaveable { mutableStateOf("") }
    var editingRoutine by remember { mutableStateOf<RoutineNotificationListEntry?>(null) }
    var editingJobRule by remember { mutableStateOf<InboxJobRuleEntity?>(null) }
    var showLocalFallbackSection by rememberSaveable { mutableStateOf(false) }
    val isPairedInbox = inboxBindings?.isPaired == true

    val routineEntries = remember(cronJobs, eventTriggers) {
        buildList {
            cronJobs.forEach { job ->
                val profile = job.effectiveProfile
                add(
                    RoutineNotificationListEntry(
                        routineKey = RoutineNotificationKey.cron(profile, job.id),
                        title = job.displayTitle,
                        profileName = profile,
                        metadataLine = buildString {
                            append("@").append(profile)
                            if (job.scheduleDisplay.isNotBlank()) {
                                append(" · ").append(job.scheduleDisplay)
                            }
                            append(" · ").append(job.deliverDisplay)
                        },
                        isEventTrigger = false,
                        cronJob = job,
                    ),
                )
            }
            eventTriggers.forEach { trigger ->
                val profile = trigger.effectiveProfile
                add(
                    RoutineNotificationListEntry(
                        routineKey = RoutineNotificationKey.trigger(profile, trigger.id),
                        title = trigger.displayTitle,
                        profileName = profile,
                        metadataLine = "@$profile · ${trigger.sourceDisplayLabel.lowercase()} · ${trigger.deliver}",
                        isEventTrigger = true,
                    ),
                )
            }
        }.sortedWith(compareBy<RoutineNotificationListEntry> { it.profileName.lowercase() }.thenBy { it.title.lowercase() })
    }

    val filteredRoutineEntries = remember(routineEntries, routineSearch) {
        val q = routineSearch.trim()
        if (q.isEmpty()) {
            routineEntries
        } else {
            routineEntries.filter { entry ->
                entry.title.contains(q, ignoreCase = true) ||
                    entry.profileName.contains(q, ignoreCase = true) ||
                    entry.metadataLine.contains(q, ignoreCase = true)
            }
        }
    }

    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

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
            color = colorScheme.surface,
            contentColor = colorScheme.onSurface,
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
                        contentDescription = "Back to settings categories",
                        tint = colorScheme.onSurface,
                    )
                }
                HyloCategoryIconBadge(
                    categoryKey = "updates",
                    icon = Icons.Rounded.Notifications,
                    size = 34.dp,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Notifications & background",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Alerts, permissions & background reliability",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = 16.dp + LocalHyloFloatingBarInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item(key = "notif_permission_banner") {
                    HyloSegmentedListGroup {
                        NotificationNavRow(
                            categoryKey = "security",
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Allow Hylo notifications",
                            subtitle = "Required by Android to post chat replies, approvals & routine alerts",
                            index = 0,
                            count = 1,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                        )
                    }
                }
            }

            item(key = "notif_live_chats_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NotificationSectionLabel("LIVE ACTIVE CHATS")
                    val bubblesSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    val showBubbleSettings = bubblesSupported && preferences.chatBubblesEnabled
                    val liveCount = if (showBubbleSettings) 4 else 3
                    HyloSegmentedListGroup {
                        NotificationSwitchRow(
                            categoryKey = "general",
                            icon = Icons.Rounded.Forum,
                            title = "Chat replies",
                            subtitle = "Notify when an agent replies or finishes a side task in an active chat while Hylo is backgrounded",
                            checked = preferences.chatRepliesNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                onAction(NotificationSettingsAction.SetChatRepliesEnabled(enabled))
                            },
                            index = 0,
                            count = liveCount,
                            testTag = HostControlTestTags.NOTIF_CHAT_REPLIES_SWITCH,
                        )
                        NotificationSwitchRow(
                            categoryKey = "security",
                            icon = Icons.Rounded.Security,
                            title = "Chat approvals & prompts",
                            subtitle = "Alert when an active chat waits for command approval, clarification, credentials, or browser takeover",
                            checked = preferences.chatApprovalsNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                onAction(NotificationSettingsAction.SetChatApprovalsEnabled(enabled))
                            },
                            index = 1,
                            count = liveCount,
                            testTag = HostControlTestTags.NOTIF_CHAT_APPROVALS_SWITCH,
                        )
                        NotificationSwitchRow(
                            categoryKey = "general",
                            icon = Icons.Rounded.ChatBubbleOutline,
                            title = "Enable chat bubbles",
                            subtitle = if (bubblesSupported) {
                                "Show active chats as floating Android Conversation bubbles and allow opening any chat as a bubble"
                            } else {
                                "Requires Android 11 or newer"
                            },
                            checked = bubblesSupported && preferences.chatBubblesEnabled,
                            enabled = bubblesSupported,
                            onCheckedChange = { enabled ->
                                onAction(NotificationSettingsAction.SetChatBubblesEnabled(enabled))
                            },
                            index = 2,
                            count = liveCount,
                            testTag = HostControlTestTags.NOTIF_CHAT_BUBBLES_SWITCH,
                        )
                        if (showBubbleSettings) {
                            NotificationNavRow(
                                categoryKey = "general",
                                icon = Icons.Rounded.NotificationsActive,
                                title = "Android bubble settings",
                                subtitle = bubbleStatusLabel,
                                index = 3,
                                count = liveCount,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    HyloLiveUpdateManager.openAppBubbleSettings(context)
                                },
                                modifier = Modifier.testTag(HostControlTestTags.NOTIF_CHAT_BUBBLES_SYSTEM_ROW),
                            )
                        }
                    }
                }
            }

            item(key = "notif_background_reliability_section") {
                val keepLiveSubtitle = if (preferences.keepTeammateAlertsLiveEnabled) {
                    val base = "Active · Low-priority notification keeps teammate alerts and browser handoffs instant in the background."
                    if (!batteryOptimizationIgnored) "$base (Unrestricted battery above recommended.)" else base
                } else {
                    "Runs a quiet low-priority notification to keep the gateway socket open for instant approvals, browser handoffs, and routine alerts."
                }
                val reliabilityCount = if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NotificationSectionLabel("BACKGROUND RELIABILITY")
                    HyloSegmentedListGroup {
                        BatteryOptimizationSettingsRow(
                            index = 0,
                            count = reliabilityCount,
                            batteryOptimizationIgnored = batteryOptimizationIgnored,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                HyloLiveUpdateManager.openBatteryOptimizationSettings(context)
                            },
                            modifier = Modifier.testTag(HostControlTestTags.APP_SYSTEM_BATTERY_OPTIMIZATION_ROW),
                        )
                        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
                            AppSettingsSwitchRow(
                                index = 1,
                                count = reliabilityCount,
                                categoryKey = "updates",
                                icon = Icons.Rounded.NotificationsActive,
                                title = "Keep teammate alerts live",
                                subtitle = keepLiveSubtitle,
                                checked = preferences.keepTeammateAlertsLiveEnabled,
                                onCheckedChange = { next ->
                                    onSystemReliabilityAction(
                                        SystemReliabilityAction.SetKeepTeammateAlertsLive(next),
                                    )
                                },
                                testTag = HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH,
                            )
                        }
                        AppSettingsSwitchRow(
                            index = if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) 2 else 1,
                            count = reliabilityCount,
                            categoryKey = "sessions",
                            icon = Icons.Rounded.Sync,
                            title = "Background widget & inbox sync",
                            subtitle = "Refreshes pinned Living Brief widgets and routine inbox roughly every 15 minutes when idle.",
                            checked = preferences.backgroundPeriodicSyncEnabled,
                            onCheckedChange = { next ->
                                onSystemReliabilityAction(
                                    SystemReliabilityAction.SetBackgroundPeriodicSyncEnabled(next),
                                )
                            },
                            testTag = HostControlTestTags.APP_BACKGROUND_SYNC_SWITCH,
                        )
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= 36) {
                item(key = "notif_system_alerts_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NotificationSectionLabel("SYSTEM ALERTS")
                        HyloSegmentedListGroup {
                            NotificationNavRow(
                                categoryKey = "updates",
                                icon = Icons.Rounded.NotificationsActive,
                                title = "Live Updates Settings",
                                subtitle = "Manage promoted Live Updates in Android system settings",
                                index = 0,
                                count = 1,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    runCatching {
                                        context.startActivity(
                                            HyloLiveUpdateManager.buildPromotedNotificationsSettingsIntent(context),
                                        )
                                    }
                                },
                                modifier = Modifier.testTag(HostControlTestTags.APP_LIVE_UPDATES_ROW),
                            )
                        }
                    }
                }
            }

            if (inboxBindings != null && inboxBindings.isPaired) {
                item(key = "notif_hermes_inbox_control_plane") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotificationSectionLabel("HERMES INBOX & SCHEDULED RULES")
                        NotificationControlPlanePane(
                            blockedChannels = inboxBindings.blockedChannels,
                            muteAllUntilEpochSec = inboxBindings.server?.muteAllUntilEpochSec,
                            schedules = inboxBindings.schedules,
                            quietBreakthrough = inboxBindings.server?.quietBreakthrough ?: "critical",
                            dndHard = inboxBindings.server?.dndHard == true,
                            heldDigestCount = inboxBindings.server?.heldDigestCount ?: 0,
                            nextDigestAtEpochSec = inboxBindings.server?.nextDigestAtEpochSec,
                            isDigestBusy = inboxBindings.uiState.isBusy,
                            auditEvents = inboxBindings.notificationEvents,
                            server = inboxBindings.server,
                            isFossFlavor = inboxBindings.isFossFlavor,
                            installedDistributors = inboxBindings.installedDistributors,
                            activeDistributor = inboxBindings.activeDistributor,
                            pushRegistered = inboxBindings.server?.pushEnabled == true,
                            onOpenChannelSettings = inboxBindings.onOpenChannelSettings,
                            onMuteDurationSeconds = { sec -> inboxBindings.onMuteAll(sec) },
                            onMuteUntil8Am = { sec -> inboxBindings.onMuteAll(sec) },
                            onResumeAlerts = { inboxBindings.onMuteAll(null) },
                            onSelectBreakthrough = inboxBindings.onSetQuietBreakthrough,
                            onToggleHardDnd = inboxBindings.onSetHardDnd,
                            onEditQuietWindow = inboxBindings.onUpdateQuietWindow,
                            onDeliverDigestNow = inboxBindings.onDeliverDigestNow,
                            onToggleSchedule = { scheduleId, enabled ->
                                inboxBindings.schedules.firstOrNull { it.scheduleId == scheduleId }?.let { sched ->
                                    inboxBindings.onToggleDigestSchedule(sched, enabled)
                                }
                            },
                            onPairServer = { showInboxPairingSheet = true },
                            onUnpairServer = inboxBindings.onUnpairServer,
                            onSelectDistributor = inboxBindings.onSelectPushDistributor,
                            onDisablePush = inboxBindings.onDisablePush,
                            errorMessage = inboxBindings.uiState.errorMessage,
                            statusMessage = inboxBindings.uiState.statusMessage,
                            onDismissError = inboxBindings.onDismissError,
                            onDismissStatus = inboxBindings.onDismissStatus,
                        )
                    }
                }
            }

            if (!isPairedInbox) {
                item(key = "notif_routines_policy_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NotificationSectionLabel("ROUTINES & TRIGGERS")
                        val modes = RoutineNotificationMode.entries
                        val policyCount = modes.size + 1
                        HyloSegmentedListGroup {
                            modes.forEachIndexed { index, mode ->
                                val selected = preferences.routineNotificationMode == mode
                                RoutineModeRadioRow(
                                    mode = mode,
                                    selected = selected,
                                    index = index,
                                    count = policyCount,
                                    onSelect = {
                                        haptics(HyloHapticEvent.TICK)
                                        onAction(NotificationSettingsAction.SetRoutineNotificationMode(mode))
                                    },
                                    modifier = Modifier.testTag("${HostControlTestTags.NOTIF_ROUTINE_MODE_PREFIX}${mode.name}"),
                                )
                            }
                            NotificationSwitchRow(
                                categoryKey = "agent",
                                icon = Icons.Rounded.Shield,
                                title = "Routine approvals & prompts",
                                subtitle = "Handled separately from live chats — alert when a routine or trigger pauses for human approval",
                                checked = preferences.routineApprovalsNotificationsEnabled,
                                onCheckedChange = { enabled ->
                                    onAction(NotificationSettingsAction.SetRoutineApprovalsEnabled(enabled))
                                },
                                index = modes.size,
                                count = policyCount,
                                testTag = HostControlTestTags.NOTIF_ROUTINE_APPROVALS_SWITCH,
                            )
                        }
                    }
                }
            }

            item(key = "notif_per_routine_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NotificationSectionLabel("PER-ROUTINE ALERTS")
                        if (preferences.routineAlertOverrides.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onAction(NotificationSettingsAction.ClearAllRoutineAlertOverrides)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(HostControlTestTags.NOTIF_ROUTINE_RESET_OVERRIDES),
                            ) {
                                Text("Reset overrides")
                            }
                        }
                    }

                    if (routineEntries.size >= 4 || routineSearch.isNotBlank()) {
                        OutlinedTextField(
                            value = routineSearch,
                            onValueChange = { routineSearch = it },
                            placeholder = { Text("Filter routines…") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = if (routineSearch.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { routineSearch = "" },
                                        modifier = Modifier.defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear routine filter")
                                    }
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    HyloSegmentedListGroup {
                        if (isLoadingRoutines && routineEntries.isEmpty()) {
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                                colors = HyloSegmentedListDefaults.colors(),
                                modifier = Modifier.hyloSegmentedListItem(index = 0, count = 1),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Loading routines from host…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else if (filteredRoutineEntries.isEmpty()) {
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                                colors = HyloSegmentedListDefaults.colors(),
                                modifier = Modifier.hyloSegmentedListItem(index = 0, count = 1),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (routineEntries.isEmpty()) {
                                            "No scheduled routines or event triggers on this host yet."
                                        } else {
                                            "No routines match \"$routineSearch\"."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            filteredRoutineEntries.forEachIndexed { index, entry ->
                                val override = preferences.routineAlertOverrideFor(entry.routineKey)
                                val effective = preferences.effectiveRoutineBehavior(entry.routineKey)
                                val pairedCronJob = entry.cronJob?.takeIf { isPairedInbox && !entry.isEventTrigger }
                                val pairedRule = pairedCronJob?.let { job ->
                                    inboxBindings?.findJobRule(entry.profileName, job.id)
                                }
                                PerRoutineNotificationRow(
                                    entry = entry,
                                    override = override,
                                    effective = effective,
                                    globalMode = preferences.routineNotificationMode,
                                    isPairedCronRule = pairedCronJob != null,
                                    pairedJobRule = pairedRule,
                                    index = index,
                                    count = filteredRoutineEntries.size,
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        if (pairedCronJob != null && inboxBindings != null) {
                                            editingJobRule = inboxBindings.resolveOrDraftJobRule(pairedCronJob)
                                        } else {
                                            editingRoutine = entry
                                        }
                                    },
                                    modifier = Modifier.testTag(
                                        "${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}${entry.routineKey}",
                                    ),
                                )
                            }
                        }
                    }
                    Text(
                        text = if (isPairedInbox) {
                            "Scheduled routine alerts sync with Hermes Inbox across both Settings and the Routines tab. Event trigger alerts use local device overrides."
                        } else {
                            "Tip: You can also tap the bell icon on any routine card in the Routines tab to customize its alerts."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            if (isPairedInbox) {
                item(key = "notif_routines_approvals_and_fallback_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val modes = RoutineNotificationMode.entries
                        val fallbackCount = 2 + if (showLocalFallbackSection) modes.size else 0
                        HyloSegmentedListGroup {
                            NotificationSwitchRow(
                                categoryKey = "agent",
                                icon = Icons.Rounded.Shield,
                                title = "Routine approvals & prompts",
                                subtitle = "Handled separately from live chats — alert when a routine or trigger pauses for human approval",
                                checked = preferences.routineApprovalsNotificationsEnabled,
                                onCheckedChange = { enabled ->
                                    onAction(NotificationSettingsAction.SetRoutineApprovalsEnabled(enabled))
                                },
                                index = 0,
                                count = fallbackCount,
                                testTag = HostControlTestTags.NOTIF_ROUTINE_APPROVALS_SWITCH,
                            )
                            val fallbackModeTitle = routineNotificationModeCopy(preferences.routineNotificationMode).first
                            SegmentedListItem(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    showLocalFallbackSection = !showLocalFallbackSection
                                },
                                shapes = ListItemDefaults.segmentedShapes(index = 1, count = fallbackCount),
                                colors = HyloSegmentedListDefaults.colors(),
                                leadingContent = {
                                    HyloCategoryIconBadge(
                                        categoryKey = "general",
                                        icon = Icons.Rounded.Bolt,
                                        size = 36.dp,
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = "On-device default for webhook triggers & unpaired fallback · $fallbackModeTitle",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = if (showLocalFallbackSection) {
                                            Icons.Rounded.KeyboardArrowUp
                                        } else {
                                            Icons.Rounded.KeyboardArrowDown
                                        },
                                        contentDescription = if (showLocalFallbackSection) {
                                            "Collapse local fallback & event triggers"
                                        } else {
                                            "Expand local fallback & event triggers"
                                        },
                                        tint = colorScheme.onSurfaceVariant,
                                    )
                                },
                                modifier = Modifier
                                    .hyloSegmentedListItem(
                                        index = 1,
                                        count = fallbackCount,
                                        minHeight = 60.dp,
                                    )
                                    .testTag(HostControlTestTags.NOTIF_LOCAL_FALLBACK_TOGGLE),
                            ) {
                                Text(
                                    text = "Local fallback & event triggers",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = colorScheme.onSurface,
                                )
                            }
                            if (showLocalFallbackSection) {
                                modes.forEachIndexed { modeIdx, mode ->
                                    val selected = preferences.routineNotificationMode == mode
                                    RoutineModeRadioRow(
                                        mode = mode,
                                        selected = selected,
                                        index = 2 + modeIdx,
                                        count = fallbackCount,
                                        onSelect = {
                                            haptics(HyloHapticEvent.TICK)
                                            onAction(NotificationSettingsAction.SetRoutineNotificationMode(mode))
                                        },
                                        modifier = Modifier.testTag("${HostControlTestTags.NOTIF_ROUTINE_MODE_PREFIX}${mode.name}"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (inboxBindings != null && !inboxBindings.isPaired) {
                item(key = "notif_optional_hermes_inbox_server") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NotificationSectionLabel("OPTIONAL: HERMES INBOX SERVER")
                        InboxConnectionAndPushCard(
                            server = null,
                            isFossFlavor = inboxBindings.isFossFlavor,
                            installedDistributors = inboxBindings.installedDistributors,
                            activeDistributor = inboxBindings.activeDistributor,
                            pushRegistered = false,
                            onPairServer = { showInboxPairingSheet = true },
                            onUnpairServer = inboxBindings.onUnpairServer,
                            onSelectDistributor = inboxBindings.onSelectPushDistributor,
                            onDisablePush = inboxBindings.onDisablePush,
                        )
                    }
                }
            }

            item(key = "notif_android_channels_section") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NotificationSectionLabel("ANDROID NOTIFICATION CHANNELS")
                    val channels = buildList {
                        add(
                            Triple(
                                HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES,
                                "Chat Replies channel",
                                "Customize sound, vibration & importance for live chat replies",
                            ),
                        )
                        add(
                            Triple(
                                HyloLiveUpdateManager.CHANNEL_APPROVALS,
                                "Chat Approvals channel",
                                "Customize alerts for active chat approval & prompt requests",
                            ),
                        )
                        add(
                            Triple(
                                HyloLiveUpdateManager.CHANNEL_ROUTINES,
                                "Routine Updates channel",
                                "Customize sound & priority for scheduled routine and trigger alerts",
                            ),
                        )
                        add(
                            Triple(
                                HyloLiveUpdateManager.CHANNEL_ROUTINE_APPROVALS,
                                "Routine Approvals channel",
                                "Customize alerts when a background routine waits for approval",
                            ),
                        )
                        if (inboxBindings?.isPaired == true) {
                            add(
                                Triple(
                                    InboxNotificationChannels.ALERTS_FAILURES,
                                    "Inbox Alerts & Failures channel",
                                    "High-priority failed runs, overdue jobs, and urgent notes",
                                ),
                            )
                            add(
                                Triple(
                                    InboxNotificationChannels.DIGESTS,
                                    "Scheduled Digests channel",
                                    "Scheduled digest rollups and Quiet Hours wake-up summaries",
                                ),
                            )
                        }
                    }
                    HyloSegmentedListGroup {
                        channels.forEachIndexed { index, (channelId, title, subtitle) ->
                            NotificationNavRow(
                                categoryKey = "updates",
                                icon = Icons.Rounded.NotificationsActive,
                                title = title,
                                subtitle = subtitle,
                                index = index,
                                count = channels.size,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    runCatching {
                                        context.startActivity(
                                            HyloLiveUpdateManager.buildChannelSettingsIntent(context, channelId),
                                        )
                                    }.onFailure {
                                        runCatching {
                                            context.startActivity(
                                                HyloLiveUpdateManager.buildAppNotificationsSettingsIntent(context),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    val targetRoutine = editingRoutine
    if (targetRoutine != null) {
        RoutineAlertOverrideSheet(
            routineTitle = targetRoutine.title,
            profileName = targetRoutine.profileName,
            globalMode = preferences.routineNotificationMode,
            currentOverride = preferences.routineAlertOverrideFor(targetRoutine.routineKey),
            onSelectOverride = { nextOverride ->
                editingRoutine = null
                onAction(
                    NotificationSettingsAction.SetRoutineAlertOverride(
                        routineKey = targetRoutine.routineKey,
                        override = nextOverride,
                    ),
                )
            },
            onDismiss = { editingRoutine = null },
        )
    }

    val ruleTarget = editingJobRule
    if (ruleTarget != null && inboxBindings != null && inboxBindings.isPaired) {
        JobRuleBottomSheet(
            rule = ruleTarget,
            onDismiss = { editingJobRule = null },
            onSave = { request ->
                inboxBindings.onUpdateJobRule(ruleTarget.profileName, ruleTarget.jobId, request)
                editingJobRule = null
            },
        )
    }

    if (showInboxPairingSheet && inboxBindings != null) {
        InboxPairingSheet(
            onDismiss = {
                showInboxPairingSheet = false
                inboxBindings.onDismissError()
            },
            onSubmit = { submission ->
                inboxBindings.onPairServer(submission) {
                    showInboxPairingSheet = false
                }
            },
            isSubmitting = inboxBindings.uiState.isBusy,
            errorMessage = inboxBindings.uiState.errorMessage,
        )
    }
}

@Composable
internal fun RoutineAlertOverrideSheet(
    routineTitle: String,
    profileName: String,
    globalMode: RoutineNotificationMode,
    currentOverride: RoutineAlertOverride?,
    onSelectOverride: (RoutineAlertOverride?) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Routine Notifications",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                Text(
                    text = "@$profileName · $routineTitle",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (globalMode == RoutineNotificationMode.OFF) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Routine run notifications are currently set to Off globally. Your choice here will apply once you switch Routine alerts to Selected, Failures only, or All.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            val defaultEffectLabel = when (globalMode) {
                RoutineNotificationMode.OFF -> "Off"
                RoutineNotificationMode.SELECTED_ONLY -> "Silent"
                RoutineNotificationMode.FAILURES_ONLY -> "Failures only"
                RoutineNotificationMode.ALL -> "Always notify"
            }

            val overrideOptions = listOf<Triple<RoutineAlertOverride?, String, String>>(
                Triple(
                    null,
                    "Use global default ($defaultEffectLabel)",
                    "Follow your default Routine alerts setting",
                ),
                Triple(
                    RoutineAlertOverride.ALWAYS,
                    "Always notify",
                    "Notify whenever this routine finishes or fails",
                ),
                Triple(
                    RoutineAlertOverride.FAILURES_ONLY,
                    "Failures only",
                    "Stay silent on normal runs; alert only if this routine errors",
                ),
                Triple(
                    RoutineAlertOverride.SILENT,
                    "Silent",
                    "Never send run notifications for this routine",
                ),
            )
            HyloSegmentedListGroup {
                overrideOptions.forEachIndexed { index, (option, title, subtitle) ->
                    val selected = currentOverride == option
                    SegmentedListItem(
                        selected = selected,
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onSelectOverride(option)
                        },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = overrideOptions.size,
                        ),
                        colors = HyloSegmentedListDefaults.colors(),
                        leadingContent = {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.hyloSegmentedListItem(
                            index = index,
                            count = overrideOptions.size,
                            minHeight = 56.dp,
                        ),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}

@Composable
internal fun RoutineGlobalPolicySheet(
    currentMode: RoutineNotificationMode,
    routineApprovalsEnabled: Boolean,
    onSelectMode: (RoutineNotificationMode) -> Unit,
    onToggleRoutineApprovals: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Routine Alert Settings",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                Text(
                    text = "Live active chat replies & approvals are managed separately in Host > Config > Notifications.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val modes = RoutineNotificationMode.entries
            HyloSegmentedListGroup {
                modes.forEachIndexed { index, mode ->
                    RoutineModeRadioRow(
                        mode = mode,
                        selected = currentMode == mode,
                        index = index,
                        count = modes.size,
                        onSelect = {
                            haptics(HyloHapticEvent.TICK)
                            onSelectMode(mode)
                        },
                    )
                }
            }

            HyloSegmentedListGroup {
                NotificationSwitchRow(
                    categoryKey = "agent",
                    icon = Icons.Rounded.Shield,
                    title = "Routine approvals & prompts",
                    subtitle = "Alert when a routine or trigger pauses for human approval",
                    checked = routineApprovalsEnabled,
                    onCheckedChange = onToggleRoutineApprovals,
                    index = 0,
                    count = 1,
                    testTag = "routines_sheet_approvals_switch",
                )
            }

            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}

@Composable
private fun RoutineModeRadioRow(
    mode: RoutineNotificationMode,
    selected: Boolean,
    index: Int,
    count: Int,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, subtitle) = routineNotificationModeCopy(mode)
    SegmentedListItem(
        selected = selected,
        onClick = onSelect,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            RadioButton(
                selected = selected,
                onClick = null,
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = modifier.hyloSegmentedListItem(
            index = index,
            count = count,
            minHeight = 60.dp,
        ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun PerRoutineNotificationRow(
    entry: RoutineNotificationListEntry,
    override: RoutineAlertOverride?,
    effective: RoutineAlertOverride,
    globalMode: RoutineNotificationMode,
    isPairedCronRule: Boolean = false,
    pairedJobRule: InboxJobRuleEntity? = null,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillLabel = if (isPairedCronRule) {
        formatInboxJobRuleBadgeLabel(pairedJobRule)
    } else {
        formatRoutineAlertBadgeLabel(override = override, effective = effective, globalMode = globalMode)
    }
    val (pillBg, pillFg, pillIcon) = if (isPairedCronRule) {
        inboxJobRuleBadgeStyle(pairedJobRule)
    } else {
        routineAlertBadgeStyle(effective)
    }
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(HyloShapeTokens.Medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (entry.isEventTrigger) Icons.Rounded.Bolt else Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        supportingContent = {
            Text(
                text = entry.metadataLine,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Surface(
                shape = CircleShape,
                color = pillBg,
                contentColor = pillFg,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = pillIcon,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        maxLines = 1,
                    )
                }
            }
        },
        modifier = modifier.hyloSegmentedListItem(
            index = index,
            count = count,
            minHeight = 60.dp,
        ),
    ) {
        Text(
            text = entry.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NotificationSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun NotificationSwitchRow(
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
    testTag: String,
    enabled: Boolean = true,
) {
    val haptics = rememberHyloHaptics()
    SegmentedListItem(
        checked = checked,
        onCheckedChange = { next ->
            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
            onCheckedChange(next)
        },
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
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
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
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
                    enabled = enabled,
                    onCheckedChange = null,
                )
            }
        },
        modifier = Modifier
            .hyloSegmentedListItem(
                index = index,
                count = count,
                minHeight = 60.dp,
            )
            .testTag(testTag),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}

@Composable
private fun NotificationNavRow(
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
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
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = modifier.hyloSegmentedListItem(
            index = index,
            count = count,
            minHeight = 60.dp,
        ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

internal fun routineNotificationModeCopy(mode: RoutineNotificationMode): Pair<String, String> = when (mode) {
    RoutineNotificationMode.SELECTED_ONLY ->
        "Selected routines only" to "Silent by default — only routines you explicitly enable will notify"
    RoutineNotificationMode.FAILURES_ONLY ->
        "Failures only" to "Notify when any routine fails, plus routines set to Always notify"
    RoutineNotificationMode.ALL ->
        "All routines" to "Notify on every finished or failed routine unless muted"
    RoutineNotificationMode.OFF ->
        "Off" to "Never send routine completion or failure notifications"
}

internal fun formatNotificationSettingsSummary(prefs: UserPreferences): String {
    val chatsPart = when {
        prefs.chatRepliesNotificationsEnabled && prefs.chatApprovalsNotificationsEnabled -> "Chats: On"
        prefs.chatRepliesNotificationsEnabled -> "Chats: Replies"
        prefs.chatApprovalsNotificationsEnabled -> "Chats: Approvals"
        else -> "Chats: Off"
    }
    val enabledCount = prefs.routineAlertOverrides.values.count {
        it == RoutineAlertOverride.ALWAYS || it == RoutineAlertOverride.FAILURES_ONLY
    }
    val routinesPart = when (prefs.routineNotificationMode) {
        RoutineNotificationMode.OFF -> "Routines: Off"
        RoutineNotificationMode.SELECTED_ONLY ->
            if (enabledCount > 0) "Routines: Selected ($enabledCount)" else "Routines: Silent"
        RoutineNotificationMode.FAILURES_ONLY -> "Routines: Failures"
        RoutineNotificationMode.ALL -> "Routines: All"
    }
    return "$chatsPart · $routinesPart"
}

internal fun formatRoutineAlertBadgeLabel(
    override: RoutineAlertOverride?,
    effective: RoutineAlertOverride,
    globalMode: RoutineNotificationMode,
): String {
    if (globalMode == RoutineNotificationMode.OFF) return "Off"
    val base = when (effective) {
        RoutineAlertOverride.ALWAYS -> "Notify"
        RoutineAlertOverride.FAILURES_ONLY -> "Errors"
        RoutineAlertOverride.SILENT -> "Silent"
    }
    return if (override == null) base else "$base*"
}

@Composable
internal fun routineAlertBadgeStyle(
    effective: RoutineAlertOverride,
): Triple<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color, ImageVector> {
    val cs = MaterialTheme.colorScheme
    return when (effective) {
        RoutineAlertOverride.ALWAYS -> Triple(
            cs.primaryContainer,
            cs.onPrimaryContainer,
            Icons.Rounded.NotificationsActive,
        )
        RoutineAlertOverride.FAILURES_ONLY -> Triple(
            cs.tertiaryContainer,
            cs.onTertiaryContainer,
            Icons.Rounded.ErrorOutline,
        )
        RoutineAlertOverride.SILENT -> Triple(
            cs.surfaceContainerHighest,
            cs.onSurfaceVariant,
            Icons.Rounded.NotificationsOff,
        )
    }
}
