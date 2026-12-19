@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.host

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Output
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Stream
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloGroupedRowContainer
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.component.HyloSplitSwitchDivider
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.ConfigIssueItem
import app.pixelmark.hylo.core.protocol.ConfigSchemaField
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater

private val CONFIG_SUPER_SECTIONS: List<Pair<String, List<String>>> = listOf(
    "Core" to listOf("general", "agent", "sessions", "display", "memory", "compression"),
    "Tools & Automation" to listOf(
        "terminal", "browser", "delegation", "tool_loop_guardrails", "tool_output",
        "curator", "kanban", "tools", "web", "x_search", "vision", "worktrees",
        "lsp", "loops", "desktop", "bot_desktop", "webapp", "attachments",
    ),
    "Models & Providers" to listOf("model_catalog", "openrouter", "bedrock", "vertex", "moa", "auxiliary"),
    "Voice & Channels" to listOf("voice", "tts", "stt", "wake_word", "discord", "slack", "matrix", "mattermost"),
    "System & Security" to listOf(
        "security", "secrets", "vault", "proxy", "gateway", "monitoring",
        "logging", "database", "local_runtime", "hosted_rooms", "streaming", "updates",
    ),
)

private val KNOWN_ACRONYMS = setOf("ai", "api", "cli", "id", "json", "llm", "lsp", "mcp", "rpc", "stt", "tts", "ui", "url", "yaml")

@Composable
internal fun ConfigAndEnvPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    modifier: Modifier = Modifier,
    onOpenAppearanceSheet: () -> Unit = {},
    linkPreviewsEnabled: Boolean = true,
    onLinkPreviewsChange: (Boolean) -> Unit = {},
    cronNotificationsEnabled: Boolean = true,
    onCronNotificationsChange: (Boolean) -> Unit = {},
    appMode: AppExperienceMode = AppExperienceMode.CLASSIC,
    onAppModeChange: (AppExperienceMode) -> Unit = {},
    userPreferences: UserPreferences = UserPreferences(
        linkPreviewsEnabled = linkPreviewsEnabled,
        cronNotificationsEnabled = cronNotificationsEnabled,
        appMode = appMode,
    ),
    onChatSettingsAction: (ChatSettingsAction) -> Unit = {},
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConfigSubMode.entries.forEach { mode ->
                val selected = uiState.configSubMode == mode
                val icon = when (mode) {
                    ConfigSubMode.SCHEMA -> Icons.Rounded.Tune
                    ConfigSubMode.RAW_YAML -> Icons.Rounded.Code
                    ConfigSubMode.ENV -> Icons.Rounded.Lock
                }
                HostSubModePill(
                    label = mode.label,
                    selected = selected,
                    icon = icon,
                    onClick = {
                        if (mode == ConfigSubMode.SCHEMA && selected && uiState.selectedConfigCategory != null) {
                            viewModel.selectConfigCategory(null)
                        } else {
                            viewModel.selectConfigSubMode(mode)
                        }
                    },
                    modifier = Modifier.testTag("${HostControlTestTags.SUBMODE_PREFIX}${mode.name}"),
                )
            }
        }

        when (uiState.configSubMode) {
            ConfigSubMode.SCHEMA -> SchemaConfigSubPane(
                uiState = uiState,
                viewModel = viewModel,
                onOpenAppearanceSheet = onOpenAppearanceSheet,
                linkPreviewsEnabled = linkPreviewsEnabled,
                onLinkPreviewsChange = onLinkPreviewsChange,
                cronNotificationsEnabled = cronNotificationsEnabled,
                onCronNotificationsChange = onCronNotificationsChange,
                appMode = appMode,
                onAppModeChange = onAppModeChange,
                userPreferences = userPreferences,
                onChatSettingsAction = onChatSettingsAction,
                onNotificationSettingsAction = onNotificationSettingsAction,
            )
            ConfigSubMode.RAW_YAML -> RawYamlConfigSubPane(uiState = uiState, viewModel = viewModel)
            ConfigSubMode.ENV -> EnvSecretsSubPane(uiState = uiState, viewModel = viewModel)
        }
    }
}

@Composable
private fun SchemaConfigSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenAppearanceSheet: () -> Unit,
    linkPreviewsEnabled: Boolean,
    onLinkPreviewsChange: (Boolean) -> Unit,
    cronNotificationsEnabled: Boolean,
    onCronNotificationsChange: (Boolean) -> Unit,
    appMode: AppExperienceMode,
    onAppModeChange: (AppExperienceMode) -> Unit,
    userPreferences: UserPreferences,
    onChatSettingsAction: (ChatSettingsAction) -> Unit,
    onNotificationSettingsAction: (NotificationSettingsAction) -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showIssuesSheet by rememberSaveable { mutableStateOf(false) }
    var showAppModeSheet by rememberSaveable { mutableStateOf(false) }
    var editingDotKey by rememberSaveable { mutableStateOf<String?>(null) }

    val haptics = rememberHyloHaptics()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val calmerMotion = LocalHyloCalmerMotion.current
    val trimmedQuery = searchQuery.trim()
    val activeCategory = uiState.selectedConfigCategory?.takeIf { trimmedQuery.isBlank() }

    var batteryOptimizationIgnored by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryOptimizationIgnored =
                    HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var categoryBackProgress by remember { mutableFloatStateOf(0f) }
    var categoryBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    if (activeCategory != null) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { backEvent ->
                    categoryBackEdge = backEvent.swipeEdge
                    categoryBackProgress = backEvent.progress.coerceIn(0f, 1f)
                }
                categoryBackProgress = 0f
                viewModel.selectConfigCategory(null)
            } catch (_: CancellationException) {
                categoryBackProgress = 0f
            }
        }
    } else if (categoryBackProgress != 0f) {
        categoryBackProgress = 0f
    }

    val orderedCategories = remember(uiState.configCategoryOrder, uiState.configSchemaFields) {
        val present = uiState.configSchemaFields.values
            .map { it.category.ifBlank { "general" } }
            .toSet()
        val prioritized = uiState.configCategoryOrder.filter { it in present }
        val extra = (present - prioritized.toSet()).sorted()
        prioritized + extra
    }

    val fieldsByCategory = remember(uiState.configSchemaFields) {
        uiState.configSchemaFields.entries
            .groupBy { it.value.category.ifBlank { "general" } }
            .mapValues { (_, list) -> list.sortedBy { it.key } }
    }

    val groupedSections = remember(orderedCategories) {
        val assigned = LinkedHashSet<String>()
        val result = ArrayList<Pair<String, List<String>>>()
        for ((sectionTitle, members) in CONFIG_SUPER_SECTIONS) {
            val presentMembers = members.filter { it in orderedCategories }
            if (presentMembers.isNotEmpty()) {
                result.add(sectionTitle to presentMembers)
                assigned.addAll(presentMembers)
            }
        }
        val remaining = orderedCategories.filterNot { it in assigned }
        if (remaining.isNotEmpty()) {
            result.add("Other" to remaining)
        }
        result
    }

    val searchMatches = remember(uiState.configSchemaFields, trimmedQuery) {
        if (trimmedQuery.isBlank()) {
            emptyList()
        } else {
            uiState.configSchemaFields.entries
                .filter { (dotKey, field) ->
                    dotKey.contains(trimmedQuery, ignoreCase = true) ||
                        humanizeSettingTitle(dotKey, field.category).contains(trimmedQuery, ignoreCase = true) ||
                        humanizeConfigCategory(field.category).contains(trimmedQuery, ignoreCase = true) ||
                        field.description.contains(trimmedQuery, ignoreCase = true)
                }
                .sortedBy { it.key }
        }
    }

    val matchesAppAppearance = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings Appearance Theme palette AMOLED dark mode & calmer motion color".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAppAndroid16 = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings Android 16 System Live Updates Settings notifications alerts Pin Home Widget Pin Teammates widget Pin Living Brief widget Pin Quick Studio widget Pin Recent Chats widget Keep teammate alerts live Background widget inbox sync".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAppLinkPreviews = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings Link previews in chat Show rich preview cards for HTTPS URLs shared in messages".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAppNotifications = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings Notifications Alerts Chat replies Chat approvals Routine alerts Routine approvals Silent Cron triggers".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAppBatteryOptimization = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings Battery optimization Unrestricted background Doze keep alive live connection recommended".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAppMode = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings App Mode Bot Mode Classic Mode bot-first active agent chat list".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesChatSettings = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings Chat Style Standard Bubbles Keyboard Dismiss keyboard Header Workspace location project Replies Stream replies In New Chats Tool calls Thinking Fold finished turns Link previews Memory updates skills Open links in Hylo browser Activity emoji".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAppAbout = remember(trimmedQuery) {
        trimmedQuery.isNotBlank() &&
            "App settings About Hylo version privacy policy legal open source licenses fonts github mit".contains(
                trimmedQuery,
                ignoreCase = true,
            )
    }

    val matchesAnyAppSetting =
        matchesAppMode ||
            matchesChatSettings ||
            matchesAppAppearance ||
            matchesAppAndroid16 ||
            matchesAppLinkPreviews ||
            matchesAppNotifications ||
            matchesAppBatteryOptimization ||
            matchesAppAbout

    val spatialSpec = HyloMotion.spatialDefault<IntOffset>()
    val fadeSpec = HyloMotion.effectsFast<Float>()
    AnimatedContent(
        targetState = activeCategory,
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
        label = "config_category_drilldown",
        modifier = Modifier.fillMaxSize(),
    ) { animatedCategory ->
    if (animatedCategory == APP_ANDROID16_CATEGORY_KEY) {
        Android16SystemSubScreen(
            viewModel = viewModel,
            userPreferences = userPreferences,
            onBack = {
                haptics(HyloHapticEvent.TICK)
                viewModel.selectConfigCategory(null)
            },
            calmerMotion = calmerMotion,
            categoryBackEdge = categoryBackEdge,
            categoryBackProgress = categoryBackProgress,
        )
    } else if (animatedCategory == APP_CHAT_SETTINGS_CATEGORY_KEY) {
        ChatSettingsSubScreen(
            preferences = userPreferences,
            onAction = { action ->
                onChatSettingsAction(action)
                if (action is ChatSettingsAction.SetDefaultLinkPreviews) {
                    onLinkPreviewsChange(action.enabled)
                }
            },
            onBack = {
                haptics(HyloHapticEvent.TICK)
                viewModel.selectConfigCategory(null)
            },
            calmerMotion = calmerMotion,
            categoryBackEdge = categoryBackEdge,
            categoryBackProgress = categoryBackProgress,
        )
    } else if (animatedCategory == APP_NOTIFICATIONS_CATEGORY_KEY) {
        NotificationSettingsSubScreen(
            preferences = userPreferences,
            cronJobs = uiState.notificationCronJobs,
            eventTriggers = uiState.notificationEventTriggers,
            isLoadingRoutines = uiState.isLoadingNotificationRoutines,
            onAction = { action ->
                onNotificationSettingsAction(action)
                if (action is NotificationSettingsAction.SetRoutineNotificationMode) {
                    onCronNotificationsChange(
                        action.mode != app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode.OFF,
                    )
                }
            },
            onBack = {
                haptics(HyloHapticEvent.TICK)
                viewModel.selectConfigCategory(null)
            },
            calmerMotion = calmerMotion,
            categoryBackEdge = categoryBackEdge,
            categoryBackProgress = categoryBackProgress,
        )
    } else if (animatedCategory == APP_ABOUT_CATEGORY_KEY) {
        AboutHyloSubScreen(
            openLinksInApp = userPreferences.openLinksInApp,
            onBack = {
                haptics(HyloHapticEvent.TICK)
                viewModel.selectConfigCategory(null)
            },
            calmerMotion = calmerMotion,
            categoryBackEdge = categoryBackEdge,
            categoryBackProgress = categoryBackProgress,
        )
    } else if (animatedCategory != null) {
        val categoryFields = fieldsByCategory[animatedCategory].orEmpty()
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
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            viewModel.selectConfigCategory(null)
                        },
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
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HyloCategoryIconBadge(
                        categoryKey = animatedCategory,
                        icon = configCategoryIcon(animatedCategory),
                        size = 34.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = humanizeConfigCategory(animatedCategory),
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${categoryFields.size} ${if (categoryFields.size == 1) "setting" else "settings"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (categoryFields.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No settings available in this section.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val subGroups = remember(categoryFields, animatedCategory) {
                    if (categoryFields.size <= 12) {
                        listOf(null to categoryFields)
                    } else {
                        val grouped = categoryFields.groupBy { (dotKey, _) ->
                            val parts = dotKey.split('.')
                            val catSeg = animatedCategory.substringBefore('_')
                            val trimmed = if (parts.size > 1 && (parts.first() == animatedCategory || parts.first() == catSeg)) {
                                parts.drop(1)
                            } else {
                                parts
                            }
                            if (trimmed.size > 1) trimmed.first() else "general"
                        }
                        if (grouped.size <= 1) {
                            listOf(null to categoryFields)
                        } else {
                            grouped.entries
                                .sortedWith(compareBy<Map.Entry<String, List<Map.Entry<String, ConfigSchemaField>>>> {
                                    if (it.key == "general") "" else it.key
                                })
                                .map { (subKey, list) -> humanizeConfigToken(subKey) to list }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = 8.dp,
                        end = 16.dp,
                        bottom = 8.dp + LocalHyloFloatingBarInset.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(subGroups, key = { it.first ?: "_all" }) { (groupTitle, groupFields) ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (groupTitle != null) {
                                Text(
                                    text = groupTitle.uppercase(),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                            HyloSegmentedCardGroup {
                                groupFields.forEach { (dotKey, field) ->
                                    val currentVal = HostControlViewModel.lookupDotPath(uiState.configValues, dotKey)
                                    HyloSegmentedCardItem {
                                        SettingFieldRow(
                                            title = humanizeSettingTitle(dotKey, animatedCategory),
                                            dotKey = dotKey,
                                            field = field,
                                            currentValue = currentVal,
                                            isBusy = uiState.isBusy,
                                            onToggleBoolean = { checked ->
                                                viewModel.updateSchemaConfigField(dotKey, JsonPrimitive(checked))
                                            },
                                            onOpenEditor = { editingDotKey = dotKey },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search settings…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 6.dp)
                    .testTag(HostControlTestTags.CONFIG_SEARCH_INPUT),
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.CONFIG_MENU_LIST),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 6.dp,
                    end = 16.dp,
                    bottom = 8.dp + LocalHyloFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

            if (uiState.configIssues.isNotEmpty()) {
                item(key = "config_issues_summary") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) { showIssuesSheet = true }
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag(HostControlTestTags.CONFIG_ISSUES_BANNER),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                val count = uiState.configIssues.size
                                Text(
                                    text = "$count config ${if (count == 1) "warning" else "warnings"}",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                )
                                Text(
                                    text = "Tap to review warnings",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                            )
                        }
                    }
                }
            }

            if (trimmedQuery.isNotBlank()) {
                if (matchesAnyAppSetting) {
                    item(key = "app_settings_search") {
                        AppSettingsGroup(
                            showAppMode = matchesAppMode,
                            appMode = appMode,
                            showAppearance = matchesAppAppearance,
                            showAndroid16 = matchesAppAndroid16,
                            showLinkPreviews = matchesAppLinkPreviews,
                            showChatSettings = matchesChatSettings,
                            showNotifications = matchesAppNotifications,
                            showBatteryOptimization = matchesAppBatteryOptimization,
                            showAbout = matchesAppAbout,
                            batteryOptimizationIgnored = batteryOptimizationIgnored,
                            userPreferences = userPreferences,
                            onOpenAppModeSheet = { showAppModeSheet = true },
                            onOpenAppearanceSheet = onOpenAppearanceSheet,
                            onOpenAndroid16System = {
                                searchQuery = ""
                                viewModel.selectConfigCategory(APP_ANDROID16_CATEGORY_KEY)
                            },
                            onOpenChatSettings = {
                                searchQuery = ""
                                viewModel.selectConfigCategory(APP_CHAT_SETTINGS_CATEGORY_KEY)
                            },
                            onOpenNotifications = {
                                searchQuery = ""
                                viewModel.selectConfigCategory(APP_NOTIFICATIONS_CATEGORY_KEY)
                            },
                            onOpenAbout = {
                                searchQuery = ""
                                viewModel.selectConfigCategory(APP_ABOUT_CATEGORY_KEY)
                            },
                            onOpenBatteryOptimizationSettings = {
                                HyloLiveUpdateManager.openBatteryOptimizationSettings(context)
                            },
                            linkPreviewsEnabled = linkPreviewsEnabled,
                            onLinkPreviewsChange = onLinkPreviewsChange,
                        )
                    }
                }
                if (searchMatches.isEmpty() && !matchesAnyAppSetting) {
                    item(key = "config_search_empty") {
                        HyloSegmentedCardGroup {
                            HyloSegmentedCardItem {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "No settings match \"$trimmedQuery\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(
                                        onClick = { searchQuery = "" },
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    ) {
                                        Text("Clear search")
                                    }
                                }
                            }
                        }
                    }
                } else if (searchMatches.isNotEmpty()) {
                    item(key = "config_search_results") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "MATCHES (${searchMatches.size})",
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            HyloSegmentedCardGroup {
                                searchMatches.forEach { (dotKey, field) ->
                                    val currentVal = HostControlViewModel.lookupDotPath(uiState.configValues, dotKey)
                                    HyloSegmentedCardItem {
                                        SettingFieldRow(
                                            title = "${humanizeConfigCategory(field.category)} · ${humanizeSettingTitle(dotKey, field.category)}",
                                            dotKey = dotKey,
                                            field = field,
                                            currentValue = currentVal,
                                            isBusy = uiState.isBusy,
                                            onToggleBoolean = { checked ->
                                                viewModel.updateSchemaConfigField(dotKey, JsonPrimitive(checked))
                                            },
                                            onOpenEditor = { editingDotKey = dotKey },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "app_settings_section") {
                    AppSettingsGroup(
                        showAppMode = true,
                        appMode = appMode,
                        showAppearance = true,
                        showAndroid16 = true,
                        showLinkPreviews = true,
                        showChatSettings = true,
                        showNotifications = true,
                        showBatteryOptimization = true,
                        showAbout = true,
                        batteryOptimizationIgnored = batteryOptimizationIgnored,
                        userPreferences = userPreferences,
                        onOpenAppModeSheet = { showAppModeSheet = true },
                        onOpenAppearanceSheet = onOpenAppearanceSheet,
                        onOpenAndroid16System = {
                            viewModel.selectConfigCategory(APP_ANDROID16_CATEGORY_KEY)
                        },
                        onOpenChatSettings = {
                            viewModel.selectConfigCategory(APP_CHAT_SETTINGS_CATEGORY_KEY)
                        },
                        onOpenNotifications = {
                            viewModel.selectConfigCategory(APP_NOTIFICATIONS_CATEGORY_KEY)
                        },
                        onOpenAbout = {
                            viewModel.selectConfigCategory(APP_ABOUT_CATEGORY_KEY)
                        },
                        onOpenBatteryOptimizationSettings = {
                            HyloLiveUpdateManager.openBatteryOptimizationSettings(context)
                        },
                        linkPreviewsEnabled = linkPreviewsEnabled,
                        onLinkPreviewsChange = onLinkPreviewsChange,
                    )
                }
                if (groupedSections.isEmpty()) {
                    item(key = "config_menu_empty") {
                        HyloSegmentedCardGroup {
                            HyloSegmentedCardItem {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (uiState.isLoading) "Loading configuration schema…" else "No settings loaded yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(groupedSections, key = { it.first }) { (sectionTitle, categories) ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = sectionTitle.uppercase(),
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            HyloSegmentedCardGroup {
                                categories.forEach { category ->
                                    val fields = fieldsByCategory[category].orEmpty()
                                    val configuredCount = fields.count { (dotKey, _) ->
                                        val value = HostControlViewModel.lookupDotPath(uiState.configValues, dotKey)
                                        value != null && value !is JsonNull
                                    }
                                    HyloSegmentedCardItem {
                                        CategoryMenuRow(
                                            category = category,
                                            totalCount = fields.size,
                                            configuredCount = configuredCount,
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                viewModel.selectConfigCategory(category)
                                            },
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
    }
    }

    if (showIssuesSheet) {
        ConfigIssuesSheet(
            issues = uiState.configIssues,
            onDismiss = { showIssuesSheet = false },
        )
    }

    if (showAppModeSheet) {
        AppModePickerSheet(
            appMode = appMode,
            onSelectMode = { mode ->
                showAppModeSheet = false
                onAppModeChange(mode)
            },
            onDismiss = { showAppModeSheet = false },
        )
    }

    val targetKey = editingDotKey
    val targetField = targetKey?.let { uiState.configSchemaFields[it] }
    if (targetKey != null && targetField != null) {
        EditSchemaSettingSheet(
            dotKey = targetKey,
            field = targetField,
            currentValue = HostControlViewModel.lookupDotPath(uiState.configValues, targetKey),
            isBusy = uiState.isBusy,
            onSave = { value ->
                editingDotKey = null
                viewModel.updateSchemaConfigField(targetKey, value)
            },
            onDismiss = { editingDotKey = null },
        )
    }
}

@Composable
private fun AppSettingsGroup(
    showAppMode: Boolean,
    appMode: AppExperienceMode,
    showAppearance: Boolean,
    showAndroid16: Boolean,
    showLinkPreviews: Boolean,
    showChatSettings: Boolean,
    showNotifications: Boolean,
    showBatteryOptimization: Boolean,
    showAbout: Boolean = false,
    batteryOptimizationIgnored: Boolean,
    userPreferences: UserPreferences,
    onOpenAppModeSheet: () -> Unit,
    onOpenAppearanceSheet: () -> Unit,
    onOpenAndroid16System: () -> Unit,
    onOpenChatSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAbout: () -> Unit = {},
    onOpenBatteryOptimizationSettings: () -> Unit,
    linkPreviewsEnabled: Boolean,
    onLinkPreviewsChange: (Boolean) -> Unit,
) {
    val haptics = rememberHyloHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "APP SETTINGS",
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        HyloSegmentedCardGroup {
            if (showAppMode) {
                HyloSegmentedCardItem {
                    AppSettingsNavigationRow(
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
                }
            }
            if (showAppearance) {
                HyloSegmentedCardItem {
                    AppSettingsNavigationRow(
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
                }
            }
            if (showAndroid16) {
                HyloSegmentedCardItem {
                    AppSettingsNavigationRow(
                        categoryKey = "updates",
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Android 16 System",
                        subtitle = "Live Updates, alerts & home widgets",
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onOpenAndroid16System()
                        },
                        modifier = Modifier.testTag(HostControlTestTags.APP_ANDROID16_ROW),
                    )
                }
            }
            if (showBatteryOptimization) {
                HyloSegmentedCardItem {
                    BatteryOptimizationSettingsRow(
                        batteryOptimizationIgnored = batteryOptimizationIgnored,
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onOpenBatteryOptimizationSettings()
                        },
                        modifier = Modifier.testTag(HostControlTestTags.APP_BATTERY_OPTIMIZATION_ROW),
                    )
                }
            }
            if (showLinkPreviews) {
                HyloSegmentedCardItem {
                    AppSettingsSwitchRow(
                        categoryKey = "general",
                        icon = Icons.Rounded.Link,
                        title = "Link previews in chat",
                        subtitle = "Show rich preview cards for HTTPS links shared in messages",
                        checked = linkPreviewsEnabled,
                        onCheckedChange = onLinkPreviewsChange,
                        testTag = HostControlTestTags.APP_LINK_PREVIEWS_SWITCH,
                    )
                }
            }
            if (showChatSettings) {
                HyloSegmentedCardItem {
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
                }
            }
            if (showNotifications) {
                HyloSegmentedCardItem {
                    AppSettingsNavigationRow(
                        categoryKey = "updates",
                        icon = Icons.Rounded.Notifications,
                        title = "Notifications",
                        subtitle = formatNotificationSettingsSummary(userPreferences),
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onOpenNotifications()
                        },
                        modifier = Modifier.testTag(HostControlTestTags.APP_NOTIFICATIONS_ROW),
                    )
                }
            }
            if (showAbout) {
                HyloSegmentedCardItem {
                    AppSettingsNavigationRow(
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
    }
}

@Composable
private fun AppSettingsSwitchRow(
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val haptics = rememberHyloHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { next ->
                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HyloCategoryIconBadge(
            categoryKey = categoryKey,
            icon = icon,
            size = 36.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HyloSplitSwitchDivider()
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun Android16SystemSubScreen(
    viewModel: HostControlViewModel,
    userPreferences: UserPreferences,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberHyloHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var notificationsGranted by remember {
        mutableStateOf(HyloLiveUpdateManager.canPostNotifications(context))
    }
    var batteryOptimizationIgnored by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = HyloLiveUpdateManager.canPostNotifications(context)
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

    val showPinFallback: () -> Unit = {
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                "Your launcher does not support in-app widget pinning. Long-press your home screen and choose Widgets -> Hylo.",
            )
        }
    }

    val keepLiveSubtitle = if (userPreferences.keepTeammateAlertsLiveEnabled) {
        val base = "Active · Low-priority notification keeps teammate alerts and browser handoffs instant in the background."
        if (!batteryOptimizationIgnored) "$base (Unrestricted battery above recommended.)" else base
    } else {
        "Runs a quiet low-priority notification to keep the gateway socket open for instant approvals, browser handoffs, and routine alerts."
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
                            contentDescription = "Back to settings categories",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HyloCategoryIconBadge(
                        categoryKey = "updates",
                        icon = Icons.Rounded.NotificationsActive,
                        size = 34.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = "Android 16 System",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Live Updates, alerts & home widgets",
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
                    .testTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 8.dp + LocalHyloFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "android16_notifications") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "NOTIFICATIONS & LIVE UPDATES",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        HyloSegmentedCardGroup {
                            HyloSegmentedCardItem {
                                if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    AppSettingsNavigationRow(
                                        categoryKey = "security",
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "Enable Notifications",
                                        subtitle = "Allow Android 16 Live Updates and background approval alerts",
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        },
                                    )
                                } else {
                                    AppSettingsNavigationRow(
                                        categoryKey = "security",
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "Notifications",
                                        subtitle = "Enabled for Live Updates and background approval alerts",
                                        onClick = null,
                                        trailingIcon = Icons.Rounded.Check,
                                        trailingTint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            HyloSegmentedCardItem {
                                AppSettingsNavigationRow(
                                    categoryKey = "updates",
                                    icon = Icons.Rounded.NotificationsActive,
                                    title = "Live Updates Settings",
                                    subtitle = "Manage promoted Live Updates in Android system settings",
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

                item(key = "android16_reliability") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "BACKGROUND RELIABILITY",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        HyloSegmentedCardGroup {
                            HyloSegmentedCardItem {
                                BatteryOptimizationSettingsRow(
                                    batteryOptimizationIgnored = batteryOptimizationIgnored,
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        HyloLiveUpdateManager.openBatteryOptimizationSettings(context)
                                    },
                                    modifier = Modifier.testTag(HostControlTestTags.APP_SYSTEM_BATTERY_OPTIMIZATION_ROW),
                                )
                            }
                            if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
                                HyloSegmentedCardItem {
                                    AppSettingsSwitchRow(
                                        categoryKey = "updates",
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "Keep teammate alerts live",
                                        subtitle = keepLiveSubtitle,
                                        checked = userPreferences.keepTeammateAlertsLiveEnabled,
                                        onCheckedChange = { next ->
                                            viewModel.applySystemReliabilityAction(
                                                SystemReliabilityAction.SetKeepTeammateAlertsLive(next),
                                            )
                                        },
                                        testTag = HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH,
                                    )
                                }
                            } else {
                                HyloSegmentedCardItem {
                                    AppSettingsNavigationRow(
                                        categoryKey = "updates",
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "Keep teammate alerts live",
                                        subtitle = "Unavailable in Google Play builds. Background widget & inbox sync below keeps alerts updated periodically.",
                                        onClick = null,
                                        trailingIcon = null,
                                        modifier = Modifier.testTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_UNAVAILABLE_ROW),
                                    )
                                }
                            }
                            HyloSegmentedCardItem {
                                AppSettingsSwitchRow(
                                    categoryKey = "sessions",
                                    icon = Icons.Rounded.Sync,
                                    title = "Background widget & inbox sync",
                                    subtitle = "Refreshes pinned Living Brief widgets and routine inbox roughly every 15 minutes when idle.",
                                    checked = userPreferences.backgroundPeriodicSyncEnabled,
                                    onCheckedChange = { next ->
                                        viewModel.applySystemReliabilityAction(
                                            SystemReliabilityAction.SetBackgroundPeriodicSyncEnabled(next),
                                        )
                                    },
                                    testTag = HostControlTestTags.APP_BACKGROUND_SYNC_SWITCH,
                                )
                            }
                        }
                    }
                }

                item(key = "android16_widgets") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "HOME SCREEN",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        HyloSegmentedCardGroup {
                            HyloSegmentedCardItem {
                                AppSettingsNavigationRow(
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
                            }
                            HyloSegmentedCardItem {
                                AppSettingsNavigationRow(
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
                            }
                            HyloSegmentedCardItem {
                                AppSettingsNavigationRow(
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
                            }
                            HyloSegmentedCardItem {
                                AppSettingsNavigationRow(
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
private fun BatteryOptimizationSettingsRow(
    batteryOptimizationIgnored: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppSettingsNavigationRow(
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
    categoryKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    trailingTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .defaultMinSize(minHeight = 60.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HyloCategoryIconBadge(
            categoryKey = categoryKey,
            icon = icon,
            size = 36.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = trailingTint,
            )
        }
    }
}

@Composable
private fun CategoryMenuRow(
    category: String,
    totalCount: Int,
    configuredCount: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 58.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("${HostControlTestTags.CONFIG_CATEGORY_ROW_PREFIX}$category"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HyloCategoryIconBadge(
            categoryKey = category,
            icon = configCategoryIcon(category),
            size = 36.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = humanizeConfigCategory(category),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (configuredCount > 0) {
                    "$configuredCount of $totalCount set"
                } else {
                    "$totalCount ${if (totalCount == 1) "setting" else "settings"}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingFieldRow(
    title: String,
    dotKey: String,
    field: ConfigSchemaField,
    currentValue: JsonElement?,
    isBusy: Boolean,
    onToggleBoolean: (Boolean) -> Unit,
    onOpenEditor: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val isBoolean = field.type.equals("bool", ignoreCase = true) ||
        field.type.equals("boolean", ignoreCase = true)
    val primitive = currentValue as? JsonPrimitive
    val isUnset = currentValue == null || currentValue is JsonNull ||
        (primitive?.isString == true && primitive.content.isBlank())

    val checked = primitive?.booleanOrNull
        ?: (primitive?.contentOrNull?.equals("true", ignoreCase = true) == true)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isBoolean) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = !isBusy,
                        role = Role.Switch,
                        onValueChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onToggleBoolean(next)
                        },
                    )
                } else {
                    Modifier.clickable(onClick = onOpenEditor)
                },
            )
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("${HostControlTestTags.CONFIG_FIELD_ROW_PREFIX}$dotKey"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isBoolean) {
                val subtitle = field.description.takeIf { it.isNotBlank() }
                    ?: if (primitive?.booleanOrNull == true) "Enabled" else "Disabled"
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = formatConfigSummaryValue(currentValue),
                    style = if (!isUnset && currentValue is JsonPrimitive) {
                        MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily)
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                    color = if (isUnset) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isBoolean) {
            HyloSplitSwitchDivider()
            Switch(
                checked = checked,
                enabled = !isBusy,
                onCheckedChange = null,
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Edit $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ConfigIssuesSheet(
    issues: List<ConfigIssueItem>,
    onDismiss: () -> Unit,
) {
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Config Warnings (${issues.size})",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(issues) { issue ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = issue.message,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            issue.hint?.takeIf { it.isNotBlank() }?.let { hint ->
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
private fun EditSchemaSettingSheet(
    dotKey: String,
    field: ConfigSchemaField,
    currentValue: JsonElement?,
    isBusy: Boolean,
    onSave: (JsonElement) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val isBoolean = field.type.equals("bool", ignoreCase = true) ||
        field.type.equals("boolean", ignoreCase = true)
    val primitive = currentValue as? JsonPrimitive
    val initialDraft = remember(dotKey, currentValue) {
        when (currentValue) {
            null, is JsonNull -> ""
            is JsonPrimitive -> currentValue.content
            else -> currentValue.toString()
        }
    }
    var draft by rememberSaveable(dotKey, currentValue?.toString()) { mutableStateOf(initialDraft) }
    var optionQuery by rememberSaveable(dotKey) { mutableStateOf("") }
    val haptics = rememberHyloHaptics()

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(HostControlTestTags.CONFIG_EDIT_SHEET),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "schema_edit_content") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
            Text(
                text = humanizeSettingTitle(dotKey, field.category),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = HyloShapeTokens.Full,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = dotKey,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (field.type.isNotBlank()) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = field.type.lowercase(),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (field.description.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = field.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            when {
                isBoolean -> {
                    val checked = primitive?.booleanOrNull
                        ?: (primitive?.contentOrNull?.equals("true", ignoreCase = true) == true)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (checked) "Enabled" else "Disabled",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                            Switch(
                                checked = checked,
                                enabled = !isBusy,
                                onCheckedChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    onSave(JsonPrimitive(next))
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) { Text("Close") }
                    }
                }

                field.options.isNotEmpty() -> {
                    if (field.searchable || field.options.size > 8) {
                        OutlinedTextField(
                            value = optionQuery,
                            onValueChange = { optionQuery = it },
                            placeholder = { Text("Filter options…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val trimmedOptionQuery = optionQuery.trim()
                    val filteredOptions = remember(field.options, trimmedOptionQuery) {
                        if (trimmedOptionQuery.isBlank()) {
                            field.options
                        } else {
                            field.options.filter { it.contains(trimmedOptionQuery, ignoreCase = true) }
                        }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        HyloSegmentedCardGroup {
                            filteredOptions.forEach { option ->
                                val selected = initialDraft == option
                                HyloSegmentedCardItem(
                                    onClick = {
                                        haptics(HyloHapticEvent.CONFIRM)
                                        onSave(JsonPrimitive(option))
                                    },
                                    enabled = !isBusy,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = option,
                                            style = if (selected) {
                                                MaterialTheme.typography.titleSmallEmphasized
                                            } else {
                                                MaterialTheme.typography.bodyMedium
                                            },
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (field.clearable) {
                            TextButton(
                                onClick = { onSave(JsonNull) },
                                enabled = !isBusy,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) { Text("Clear value") }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) { Text("Cancel") }
                    }
                }

                else -> {
                    val lowerType = field.type.lowercase()
                    val isInteger = lowerType in setOf("int", "integer")
                    val isFloat = lowerType in setOf("float", "number")
                    val isNumeric = isInteger || isFloat
                    val sliderBounds = remember(dotKey, isNumeric) {
                        if (!isNumeric) {
                            null
                        } else {
                            val lastSeg = dotKey.lowercase().substringAfterLast('.')
                            when {
                                lastSeg == "temperature" || lastSeg.endsWith("_temperature") -> 0f..2f
                                lastSeg == "top_p" || lastSeg == "ratio" || lastSeg == "threshold" ||
                                    lastSeg.endsWith("_ratio") || lastSeg.endsWith("_threshold") -> 0f..1f
                                else -> null
                            }
                        }
                    }
                    if (isNumeric) {
                        if (sliderBounds != null) {
                            val currentSliderValue = (draft.trim().toFloatOrNull() ?: sliderBounds.start)
                                .coerceIn(sliderBounds.start, sliderBounds.endInclusive)
                            var lastSteppedValue by remember(dotKey) { mutableFloatStateOf(currentSliderValue) }
                            Slider(
                                value = currentSliderValue,
                                onValueChange = { raw ->
                                    val snapped = (raw * 20f).roundToInt() / 20f
                                    val bounded = snapped.coerceIn(sliderBounds.start, sliderBounds.endInclusive)
                                    if (bounded != lastSteppedValue) {
                                        lastSteppedValue = bounded
                                        haptics(HyloHapticEvent.TICK)
                                        draft = formatNumericConfigDraft(bounded.toDouble(), isInteger = isInteger)
                                    }
                                },
                                valueRange = sliderBounds,
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (isInteger) "Step by 1" else "Step by 0.1",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    draft = stepNumericConfigDraft(
                                        currentDraft = draft,
                                        delta = if (isInteger) -1.0 else -0.1,
                                        isInteger = isInteger,
                                        bounds = sliderBounds,
                                    )
                                },
                                enabled = !isBusy,
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease value")
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    draft = stepNumericConfigDraft(
                                        currentDraft = draft,
                                        delta = if (isInteger) 1.0 else 0.1,
                                        isInteger = isInteger,
                                        bounds = sliderBounds,
                                    )
                                },
                                enabled = !isBusy,
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase value")
                            }
                        }
                    }
                    val keyboardType = when (lowerType) {
                        "int", "integer" -> KeyboardType.Number
                        "float", "number" -> KeyboardType.Decimal
                        else -> KeyboardType.Text
                    }
                    val multiLine = lowerType in setOf("list", "array", "object", "dict", "json") ||
                        currentValue is JsonArray ||
                        currentValue is JsonObject ||
                        draft.contains('\n') ||
                        draft.length > 60
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = !multiLine,
                        minLines = if (multiLine) 2 else 1,
                        maxLines = if (multiLine) 6 else 1,
                        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(HostControlTestTags.CONFIG_EDIT_INPUT),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (field.clearable) {
                            TextButton(
                                onClick = { onSave(JsonNull) },
                                enabled = !isBusy,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) { Text("Clear") }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) { Text("Cancel") }
                        Button(
                            onClick = {
                                haptics(HyloHapticEvent.CONFIRM)
                                onSave(HostControlViewModel.parseConfigFieldValue(field.type, draft))
                            },
                            enabled = !isBusy && draft != initialDraft,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(HostControlTestTags.CONFIG_EDIT_SAVE),
                        ) { Text("Save") }
                    }
                }
            }
        }
    }
}
}
}

@Composable
private fun AppModePickerSheet(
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
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        onClick = onClick,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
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

private fun humanizeConfigToken(raw: String): String {
    if (raw.isBlank()) return ""
    return raw.split('_', '-')
        .filter { it.isNotBlank() }
        .joinToString(" ") { word ->
            val lower = word.lowercase()
            when {
                lower == "openrouter" -> "OpenRouter"
                lower == "moa" -> "MoA"
                lower == "webapp" -> "Web App"
                lower in KNOWN_ACRONYMS -> lower.uppercase()
                else -> lower.replaceFirstChar { it.uppercase() }
            }
        }
}

private fun humanizeConfigCategory(category: String): String = when (category.lowercase()) {
    "tts" -> "Text-to-Speech"
    "stt" -> "Speech-to-Text"
    "tool_loop_guardrails" -> "Tool Loop Guardrails"
    "tool_output" -> "Tool Output"
    "model_catalog" -> "Model Catalog"
    "openrouter" -> "OpenRouter"
    "moa" -> "MoA"
    "webapp" -> "Web App"
    else -> humanizeConfigToken(category).ifBlank { "General" }
}

private fun humanizeSettingTitle(dotKey: String, category: String): String {
    val parts = dotKey.split('.').filter { it.isNotBlank() }
    if (parts.isEmpty()) return dotKey
    val catPrefix = category.lowercase().substringBefore('_')
    val remainder = if (parts.size > 1 && (parts.first().equals(category, ignoreCase = true) ||
            parts.first().equals(catPrefix, ignoreCase = true))
    ) {
        parts.drop(1)
    } else {
        parts
    }
    return remainder.joinToString(" · ") { humanizeConfigToken(it) }
}

private fun formatConfigSummaryValue(value: JsonElement?): String = when (value) {
    null, is JsonNull -> "Not set"
    is JsonPrimitive -> {
        val raw = value.content
        when {
            value.isString && raw.isBlank() -> "Not set"
            value.booleanOrNull != null -> if (value.booleanOrNull == true) "Enabled" else "Disabled"
            raw.length > 48 -> "${raw.take(45)}…"
            else -> raw
        }
    }
    is JsonArray -> if (value.isEmpty()) "Empty list" else "${value.size} item${if (value.size == 1) "" else "s"}"
    is JsonObject -> if (value.isEmpty()) "Empty object" else "${value.size} key${if (value.size == 1) "" else "s"}"
}

private fun configCategoryIcon(category: String): ImageVector = when (category.lowercase()) {
    "general" -> Icons.Rounded.Settings
    "agent" -> Icons.Rounded.SmartToy
    "terminal" -> Icons.Rounded.Terminal
    "display" -> Icons.Rounded.Palette
    "delegation" -> Icons.Rounded.Group
    "memory" -> Icons.Rounded.Psychology
    "compression" -> Icons.Rounded.Memory
    "security" -> Icons.Rounded.Security
    "browser" -> Icons.Rounded.Language
    "voice" -> Icons.Rounded.Mic
    "tts" -> Icons.Rounded.GraphicEq
    "stt" -> Icons.Rounded.Hearing
    "logging" -> Icons.Rounded.Code
    "discord", "matrix", "mattermost" -> Icons.Rounded.Forum
    "auxiliary", "tools" -> Icons.Rounded.Build
    "curator" -> Icons.Rounded.AutoAwesome
    "tool_loop_guardrails" -> Icons.Rounded.Shield
    "sessions" -> Icons.Rounded.History
    "updates" -> Icons.Rounded.SystemUpdate
    "model_catalog" -> Icons.Rounded.Widgets
    "openrouter" -> Icons.Rounded.Hub
    "bedrock" -> Icons.Rounded.Cloud
    "vertex" -> Icons.Rounded.CloudQueue
    "moa" -> Icons.Rounded.Groups
    "kanban" -> Icons.Rounded.ViewKanban
    "tool_output" -> Icons.Rounded.Output
    "web" -> Icons.Rounded.Public
    "x_search" -> Icons.Rounded.Search
    "vision" -> Icons.Rounded.Visibility
    "worktrees" -> Icons.Rounded.AccountTree
    "lsp" -> Icons.Rounded.Code
    "loops" -> Icons.Rounded.Loop
    "desktop", "bot_desktop" -> Icons.Rounded.DesktopWindows
    "webapp" -> Icons.Rounded.Web
    "attachments" -> Icons.Rounded.AttachFile
    "wake_word" -> Icons.Rounded.RecordVoiceOver
    "slack" -> Icons.Rounded.Tag
    "secrets" -> Icons.Rounded.Key
    "vault" -> Icons.Rounded.Lock
    "proxy" -> Icons.Rounded.Dns
    "gateway" -> Icons.Rounded.Router
    "monitoring" -> Icons.Rounded.MonitorHeart
    "database" -> Icons.Rounded.Storage
    "local_runtime" -> Icons.Rounded.Computer
    "hosted_rooms" -> Icons.Rounded.MeetingRoom
    "streaming" -> Icons.Rounded.Stream
    else -> Icons.Rounded.Tune
}

@Composable
private fun RawYamlConfigSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    var yamlDraft by rememberSaveable { mutableStateOf(uiState.rawConfigYaml) }
    var baseYaml by rememberSaveable { mutableStateOf(uiState.rawConfigYaml) }
    var showSaveRawConfirm by rememberSaveable { mutableStateOf(false) }
    var showReloadRawConfirm by rememberSaveable { mutableStateOf(false) }
    val isDirty = yamlDraft != baseYaml
    val hasRemoteConflict = isDirty && uiState.rawConfigYaml != baseYaml

    LaunchedEffect(uiState.rawConfigYaml) {
        when {
            uiState.rawConfigYaml == yamlDraft -> baseYaml = uiState.rawConfigYaml
            yamlDraft == baseYaml || yamlDraft.isBlank() -> {
                yamlDraft = uiState.rawConfigYaml
                baseYaml = uiState.rawConfigYaml
            }
            else -> Unit // remote changed while editing: keep draft and surface conflict below
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = 8.dp + LocalHyloFloatingBarInset.current,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = uiState.rawConfigPath.ifBlank { "config.yaml" } + if (isDirty) " (unsaved)" else "",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = {
                    if (isDirty) {
                        showReloadRawConfirm = true
                    } else {
                        viewModel.refreshCurrentSection()
                    }
                },
                enabled = !uiState.isBusy,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) { Text("Reload") }
            Button(
                onClick = { showSaveRawConfirm = true },
                enabled = !uiState.isBusy && yamlDraft.isNotBlank() && !hasRemoteConflict,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(HostControlTestTags.CONFIG_RAW_SAVE),
            ) { Text("Save YAML") }
        }

        if (hasRemoteConflict) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "config.yaml changed on the host since you loaded it. Reload before saving to avoid overwriting those changes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        OutlinedTextField(
            value = yamlDraft,
            onValueChange = { yamlDraft = it },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.CONFIG_RAW_INPUT),
        )
    }

    if (showReloadRawConfirm) {
        AlertDialog(
            onDismissRequest = { showReloadRawConfirm = false },
            title = { Text("Discard unsaved YAML?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Reload config.yaml from the host and discard your unsaved edits?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReloadRawConfirm = false
                        yamlDraft = uiState.rawConfigYaml
                        baseYaml = uiState.rawConfigYaml
                        viewModel.refreshCurrentSection()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Reload") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showReloadRawConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    if (showSaveRawConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveRawConfirm = false },
            title = { Text("Overwrite config.yaml?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Writing raw YAML replaces the host configuration file on disk.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveRawConfirm = false
                        viewModel.saveRawConfigYaml(yamlDraft)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Save YAML") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSaveRawConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EnvSecretsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    // Enforce Android FLAG_SECURE whenever viewing or editing `.env` secrets.
    val activityWindow = LocalContext.current.findActivity()?.window
    EnforceWindowFlagSecure(activityWindow)

    var editingKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddEnvSheet by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteEnvKey by rememberSaveable { mutableStateOf<String?>(null) }

    val query = uiState.envSearchQuery.trim()
    val sortedEntries = remember(uiState.envVars, query) {
        uiState.envVars.entries
            .filter { (key, meta) ->
                query.isBlank() ||
                    key.contains(query, ignoreCase = true) ||
                    meta.description.contains(query, ignoreCase = true) ||
                    meta.providerLabel.contains(query, ignoreCase = true)
            }
            .sortedWith(compareByDescending<Map.Entry<String, app.pixelmark.hylo.core.protocol.EnvVarEntry>> { it.value.isSet }.thenBy { it.key })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.Top,
    ) {
        item(key = "env_security_header") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Protected .env Vault",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "Screen capture is blocked (FLAG_SECURE) while editing secrets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = { showAddEnvSheet = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag(HostControlTestTags.ENV_ADD_BUTTON),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }

        item(key = "env_search") {
            OutlinedTextField(
                value = uiState.envSearchQuery,
                onValueChange = viewModel::setEnvSearchQuery,
                placeholder = { Text("Search .env keys…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (uiState.envSearchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { viewModel.setEnvSearchQuery("") },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            )
        }

        itemsIndexed(
            items = sortedEntries,
            key = { _, entry -> entry.key },
        ) { idx, (key, entry) ->
            val revealed = uiState.revealedEnvValues[key]
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${HostControlTestTags.ENV_ROW_PREFIX}$key"),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = key,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (entry.isSet) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (entry.isSet) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ) {
                                Text(
                                    text = if (entry.isSet) "set" else "unset",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }

                        if (entry.description.isNotBlank()) {
                            Text(
                                text = entry.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (entry.isSet) {
                            Text(
                                text = revealed ?: entry.redactedValue ?: "••••••••",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { editingKey = key },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) { Text(if (entry.isSet) "Update" else "Set") }

                            if (entry.isSet) {
                                OutlinedButton(
                                    onClick = {
                                        if (revealed != null) {
                                            viewModel.hideRevealedEnvSecret(key)
                                        } else {
                                            viewModel.revealEnvSecret(key)
                                        }
                                    },
                                    enabled = !uiState.isBusy,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        if (revealed != null) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (revealed != null) "Hide" else "Reveal")
                                }

                                OutlinedButton(
                                    onClick = { pendingDeleteEnvKey = key },
                                    enabled = !uiState.isBusy,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Remove")
                                }
                            }
                        }
                    }
                    if (idx < sortedEntries.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }
    }

    val envToDelete = pendingDeleteEnvKey
    if (envToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteEnvKey = null },
            title = { Text("Remove .env secret?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Remove '$envToDelete' from host environment secrets?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                val haptics = rememberHyloHaptics()
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingDeleteEnvKey = null
                        viewModel.deleteEnvSecret(envToDelete)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteEnvKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    if (showAddEnvSheet || editingKey != null) {
        EnvSecretEditorSheet(
            initialKey = editingKey.orEmpty(),
            isKeyEditable = editingKey == null,
            isBusy = uiState.isBusy,
            onDismiss = {
                showAddEnvSheet = false
                editingKey = null
            },
            onSave = { k, v ->
                viewModel.saveEnvSecret(k, v) {
                    showAddEnvSheet = false
                    editingKey = null
                }
            },
        )
    }
}

@Composable
private fun EnvSecretEditorSheet(
    initialKey: String,
    isKeyEditable: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (key: String, value: String) -> Unit,
) {
    var keyDraft by remember(initialKey) { mutableStateOf(initialKey) }
    var valueDraft by remember { mutableStateOf("") }
    var showValue by remember { mutableStateOf(false) }
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        secure = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (isKeyEditable) "Add .env Variable" else "Update $initialKey",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                enabled = isKeyEditable,
                label = { Text("Variable Name (e.g. OPENAI_API_KEY)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.ENV_KEY_INPUT),
            )
            OutlinedTextField(
                value = valueDraft,
                onValueChange = { valueDraft = it },
                label = { Text("Secret Value") },
                singleLine = true,
                visualTransformation = if (showValue) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.ENV_VALUE_INPUT),
            )
            OutlinedButton(
                onClick = { showValue = !showValue },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Icon(
                    if (showValue) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (showValue) "Mask input" else "Show input")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onSave(keyDraft, valueDraft)
                    },
                    enabled = !isBusy && keyDraft.isNotBlank() && valueDraft.isNotBlank(),
                    modifier = Modifier.testTag(HostControlTestTags.ENV_SAVE_BUTTON),
                ) { Text("Save Secret") }
            }
        }
    }
}

private fun stepNumericConfigDraft(
    currentDraft: String,
    delta: Double,
    isInteger: Boolean,
    bounds: ClosedFloatingPointRange<Float>?,
): String {
    val current = currentDraft.trim().toDoubleOrNull() ?: 0.0
    val stepped = current + delta
    val clamped = if (bounds != null) {
        stepped.coerceIn(bounds.start.toDouble(), bounds.endInclusive.toDouble())
    } else {
        stepped
    }
    return formatNumericConfigDraft(clamped, isInteger = isInteger)
}

private fun formatNumericConfigDraft(
    value: Double,
    isInteger: Boolean,
): String {
    if (isInteger) return value.roundToInt().toString()
    return java.math.BigDecimal.valueOf((value * 100.0).roundToInt().toLong(), 2)
        .stripTrailingZeros()
        .toPlainString()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
