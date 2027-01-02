@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloPullToRefreshBox
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.ui.common.HubNoticeBanner

@Composable
internal fun BotModeChatsContent(
    uiState: ChatsHubUiState,
    containerColor: Color,
    snackbarHostState: SnackbarHostState,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearchQuery: () -> Unit,
    onRefresh: () -> Unit,
    onDismissStatusNotice: () -> Unit,
    onOpenAttentionItem: (AttentionSessionItem) -> Unit,
    onOpenTeammate: (AgentProfileEntity) -> Unit,
    onOpenSession: (SessionSummaryEntity) -> Unit,
    onCreateNewChat: (profileOverride: String?) -> Unit,
    onTogglePinSession: (SessionSummaryEntity) -> Unit,
    onArchiveSession: (SessionSummaryEntity) -> Unit,
    onUnarchiveSession: (SessionSummaryEntity) -> Unit,
    onRequestRenameSession: (SessionSummaryEntity) -> Unit,
    onRequestDeleteSession: (SessionSummaryEntity) -> Unit,
    onToggleBotPinned: (String) -> Unit,
    onToggleBotHidden: (String) -> Unit,
    onToggleBotCollapsed: (String) -> Unit,
    onToggleShowHiddenBots: () -> Unit,
    onToggleShowCronSessions: () -> Unit,
    onToggleShowArchivedSessions: () -> Unit,
    onToggleShowAttentionOnly: () -> Unit,
    onFocusBotSessions: (String?) -> Unit,
    onViewBotRoutines: (String) -> Unit,
    onSelectAppMode: (AppExperienceMode) -> Unit,
    modifier: Modifier = Modifier,
    onToggleShowChannelsOnly: () -> Unit = {},
    showTodayEntry: Boolean = false,
    todayLiveDot: Boolean = false,
    onOpenToday: () -> Unit = {},
    starredCount: Int = 0,
    onOpenStarred: () -> Unit = {},
    unreadInboxCount: Int = 0,
    latestUnreadInboxTitle: String? = null,
    latestUnreadInboxAttention: Boolean = false,
    onOpenInbox: () -> Unit = {},
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
    onSelectFolderFilter: (String?) -> Unit = {},
    onToggleTagFilter: (String) -> Unit = {},
    onSelectProjectFilter: (String?) -> Unit = {},
    onClearOrganizationFilters: () -> Unit = {},
    onOpenOrganizationManager: () -> Unit = {},
    onRequestOrganizeSession: (SessionSummaryEntity) -> Unit = {},
) {
    val floatingBarInset = LocalHyloFloatingBarInset.current
    val haptics = rememberHyloHaptics()
    var actionSheetGroup by remember { mutableStateOf<BotRosterGroup?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showNewChatBotPicker by remember { mutableStateOf(false) }
    var sessionMenuTarget by remember { mutableStateOf<SessionSummaryEntity?>(null) }

    val folderNameById = remember(uiState.folders) {
        uiState.folders.associate { it.folderId to it.name }
    }
    val tagNameById = remember(uiState.tags) {
        uiState.tags.associate { it.tagId to it.name }
    }

    val hasActiveFilter = uiState.showHiddenBots ||
        uiState.showCronSessions ||
        uiState.showChannelsOnly ||
        uiState.showArchivedSessions ||
        uiState.showAttentionOnly ||
        uiState.hasActiveOrganizationFilter

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChatsSearchPill(
                    query = uiState.searchQuery,
                    isSearchingRemote = uiState.isSearchingRemote,
                    onQueryChange = onSearchQueryChanged,
                    onClear = onClearSearchQuery,
                    modifier = Modifier.weight(1f),
                )
                AnimatedVisibility(
                    visible = showTodayEntry,
                    enter = expandHorizontally(HyloMotion.spatialFast()) + fadeIn(HyloMotion.effectsFast()),
                    exit = shrinkHorizontally(HyloMotion.spatialFast()) + fadeOut(HyloMotion.effectsFast()),
                ) {
                    Box {
                        FilledTonalIconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onOpenToday()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier
                                .size(HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.BOT_MODE_TODAY_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dashboard,
                                contentDescription = stringResource(R.string.chat_bot_open_today_cd),
                            )
                        }
                        if (todayLiveDot) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary),
                            )
                        }
                    }
                }
                Box {
                    FilledTonalIconButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onOpenStarred()
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.BOT_MODE_STARRED_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.StarOutline,
                            contentDescription = stringResource(R.string.chat_bot_starred_replies_cd),
                        )
                    }
                    if (starredCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary),
                        )
                    }
                }
                Box {
                    FilledTonalIconButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            showFilterSheet = true
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (hasActiveFilter) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (hasActiveFilter) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ),
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.BOT_MODE_FILTER_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = stringResource(R.string.chat_bot_filter_cd),
                        )
                    }
                    if (hasActiveFilter) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }

            if (unreadInboxCount > 0 && uiState.searchQuery.isBlank()) {
                ChatsUnreadInboxStrip(
                    unreadCount = unreadInboxCount,
                    latestTitle = latestUnreadInboxTitle,
                    hasAttention = latestUnreadInboxAttention,
                    onOpenInbox = onOpenInbox,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            val notice = uiState.notice
            if (notice != null && notice.message.isNotBlank()) {
                HubNoticeBanner(
                    notice = notice,
                    onDismiss = onDismissStatusNotice,
                    onReconnect = onReconnect,
                    onSignInAgain = onSignInAgain,
                    onRetryFallback = onRefresh,
                    dismissContentDescription = stringResource(R.string.chat_dismiss_status_notice_cd),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag(ChatTestTags.CHATS_STATUS_BANNER),
                )
            }

            HyloPullToRefreshBox(
                isRefreshing = uiState.isManualRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (uiState.botGroups.isEmpty() && uiState.isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(36.dp),
                            contentDescription = stringResource(R.string.chat_bot_loading_cd),
                        )
                    }
                } else if (uiState.botGroups.isEmpty()) {
                    BotModeEmptyState(
                        searchQuery = uiState.searchQuery,
                        hiddenBotCount = uiState.hiddenBotCount,
                        hasActiveFilter = hasActiveFilter,
                        onClearSearch = onClearSearchQuery,
                        onShowHiddenBots = onToggleShowHiddenBots,
                        onOpenFilters = { showFilterSheet = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(containerColor)
                            .testTag(ChatTestTags.BOT_MODE_LIST),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 140.dp + floatingBarInset),
                    ) {
                        if (uiState.attentionItems.isNotEmpty()) {
                            item(key = "bot_mode_attention") {
                                ChatsAttentionStrip(
                                    items = uiState.attentionItems,
                                    onOpenAttentionItem = onOpenAttentionItem,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        }

                        uiState.botGroups.forEach { group ->
                            val profile = group.profile
                            item(key = "bot_header_${profile.profileName}") {
                                BotTreeHeaderRow(
                                    group = group,
                                    onOpenBotThread = { onOpenTeammate(profile) },
                                    onLongClick = {
                                        haptics(HyloHapticEvent.LONG_PRESS)
                                        actionSheetGroup = group
                                    },
                                    onToggleCollapse = {
                                        haptics(HyloHapticEvent.TICK)
                                        onToggleBotCollapsed(profile.profileName)
                                    },
                                    onTogglePin = { onToggleBotPinned(profile.profileName) },
                                    onToggleHide = { onToggleBotHidden(profile.profileName) },
                                )
                            }

                            if (!group.isCollapsed && group.recentSessions.isNotEmpty()) {
                                val showMoreRow = group.remainingSessionCount > 0 && uiState.searchQuery.isBlank()
                                itemsIndexed(
                                    items = group.recentSessions,
                                    key = { _, sess -> "bot_sess_${profile.profileName}_${sess.sessionId}" },
                                    contentType = { _, _ -> "bot_session_row" },
                                ) { idx, session ->
                                    val continueTrunkBelow = showMoreRow || idx < group.recentSessions.lastIndex
                                    BotTreeSessionRow(
                                        session = session,
                                        continueTrunkBelow = continueTrunkBelow,
                                        onClick = { onOpenSession(session) },
                                        onLongClick = {
                                            haptics(HyloHapticEvent.LONG_PRESS)
                                            sessionMenuTarget = session
                                        },
                                        onTogglePin = { onTogglePinSession(session) },
                                        onRequestRename = { onRequestRenameSession(session) },
                                        onArchiveOrRestore = {
                                            if (session.isArchived) {
                                                onUnarchiveSession(session)
                                            } else {
                                                onArchiveSession(session)
                                            }
                                        },
                                        onRequestDelete = { onRequestDeleteSession(session) },
                                        folderName = session.folderId?.let { folderNameById[it] },
                                        tagNames = uiState.tagIdsBySessionKey[
                                            chatsSessionCompositeKey(session.profileName, session.sessionId),
                                        ].orEmpty().mapNotNull { tagNameById[it] },
                                        onRequestOrganize = { onRequestOrganizeSession(session) },
                                    )
                                }
                                if (showMoreRow) {
                                    item(key = "bot_more_${profile.profileName}") {
                                        BotTreeMoreSessionsRow(
                                            profileName = profile.profileName,
                                            remainingCount = group.remainingSessionCount,
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                onFocusBotSessions(profile.profileName)
                                            },
                                        )
                                    }
                                }
                            }

                            item(key = "bot_spacer_${profile.profileName}") {
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }

                        if (uiState.hiddenBotCount > 0 && !uiState.showHiddenBots) {
                            item(key = "bot_mode_hidden_footer") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    TextButton(
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onToggleShowHiddenBots()
                                        },
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(ChatTestTags.BOT_MODE_HIDDEN_FOOTER),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Visibility,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = pluralStringResource(
                                                R.plurals.chat_bot_hidden_show,
                                                uiState.hiddenBotCount,
                                                uiState.hiddenBotCount,
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                haptics(HyloHapticEvent.TAP)
                val visibleBots = uiState.profiles.filter { uiState.showHiddenBots || !it.isHidden }
                if (visibleBots.size <= 1) {
                    onCreateNewChat(visibleBots.firstOrNull()?.profileName)
                } else {
                    showNewChatBotPicker = true
                }
            },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + floatingBarInset)
                .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                .testTag(ChatTestTags.CHATS_FAB_NEW_CHAT),
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.chat_bot_new_chat_cd),
                modifier = Modifier.size(24.dp),
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 88.dp, bottom = 16.dp + floatingBarInset),
        )
    }

    actionSheetGroup?.let { group ->
        BotActionSheet(
            group = group,
            onDismiss = { actionSheetGroup = null },
            onNewSession = {
                actionSheetGroup = null
                onCreateNewChat(group.profile.profileName)
            },
            onAllSessions = {
                actionSheetGroup = null
                onFocusBotSessions(group.profile.profileName)
            },
            onViewRoutines = {
                actionSheetGroup = null
                onViewBotRoutines(group.profile.profileName)
            },
            onTogglePin = {
                actionSheetGroup = null
                onToggleBotPinned(group.profile.profileName)
            },
            onToggleHide = {
                actionSheetGroup = null
                onToggleBotHidden(group.profile.profileName)
            },
        )
    }

    if (showFilterSheet) {
        BotModeFilterSheet(
            uiState = uiState,
            onDismiss = { showFilterSheet = false },
            onSelectAppMode = { mode ->
                showFilterSheet = false
                onSelectAppMode(mode)
            },
            onToggleShowHiddenBots = onToggleShowHiddenBots,
            onToggleShowCronSessions = onToggleShowCronSessions,
            onToggleShowChannelsOnly = onToggleShowChannelsOnly,
            onToggleShowArchivedSessions = onToggleShowArchivedSessions,
            onToggleShowAttentionOnly = onToggleShowAttentionOnly,
            onSelectFolderFilter = onSelectFolderFilter,
            onToggleTagFilter = onToggleTagFilter,
            onSelectProjectFilter = onSelectProjectFilter,
            onClearOrganizationFilters = onClearOrganizationFilters,
            onOpenOrganizationManager = {
                showFilterSheet = false
                onOpenOrganizationManager()
            },
        )
    }

    if (showNewChatBotPicker) {
        NewChatBotPickerSheet(
            profiles = uiState.profiles.filter { uiState.showHiddenBots || !it.isHidden },
            onDismiss = { showNewChatBotPicker = false },
            onSelectBot = { profileName ->
                showNewChatBotPicker = false
                onCreateNewChat(profileName)
            },
        )
    }

    sessionMenuTarget?.let { session ->
        BotSessionQuickActionSheet(
            session = session,
            onDismiss = { sessionMenuTarget = null },
            onTogglePin = {
                sessionMenuTarget = null
                onTogglePinSession(session)
            },
            onOrganize = {
                sessionMenuTarget = null
                onRequestOrganizeSession(session)
            },
            onRename = {
                sessionMenuTarget = null
                onRequestRenameSession(session)
            },
            onArchiveOrRestore = {
                sessionMenuTarget = null
                if (session.isArchived) {
                    onUnarchiveSession(session)
                } else {
                    onArchiveSession(session)
                }
            },
            onDelete = {
                sessionMenuTarget = null
                onRequestDeleteSession(session)
            },
        )
    }
}

@Composable
internal fun BotDrillDownHeader(
    profile: AgentProfileEntity?,
    botDisplayName: String,
    profileName: String,
    onBack: () -> Unit,
    onOpenRoutines: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f || isSystemInDarkTheme()
    val seedArgb = profile?.seedColorArgb ?: colorScheme.primary.hashCode()
    val shapeId = profile?.let { AgentShapeId.fromIdOrDefault(it.shapeId) } ?: AgentShapeId.DEFAULT
    val agentScheme = remember(seedArgb, isDark) {
        HyloPaletteEngine.buildColorScheme(
            seed = Color(seedArgb),
            darkTheme = isDark,
            amoledBlack = false,
        )
    }

    Surface(
        color = colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.BOT_MODE_DRILLDOWN_HEADER),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(ChatTestTags.BOT_MODE_DRILLDOWN_BACK),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.chat_bot_back_to_all_cd),
                    )
                }
                AgentPolygonAvatar(
                    shapeId = shapeId,
                    contentDescription = null,
                    monogram = botDisplayName.take(1).uppercase(),
                    visualSize = 32.dp,
                    containerColor = agentScheme.primary,
                    contentColor = agentScheme.onPrimary,
                    modifier = Modifier.size(34.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = botDisplayName,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.chat_bot_handle, profileName),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onOpenRoutines,
                    shape = HyloShapeTokens.Full,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.chat_bot_routines), style = MaterialTheme.typography.labelMediumEmphasized)
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
    }
}

@Composable
private fun BotTreeHeaderRow(
    group: BotRosterGroup,
    onOpenBotThread: () -> Unit,
    onLongClick: () -> Unit,
    onToggleCollapse: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleHide: () -> Unit,
) {
    val profile = group.profile
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f || isSystemInDarkTheme()
    val agentScheme = remember(profile.seedColorArgb, isDark) {
        HyloPaletteEngine.buildColorScheme(
            seed = Color(profile.seedColorArgb),
            darkTheme = isDark,
            amoledBlack = false,
        )
    }
    val displayName = profile.displayLabel()
    val hasSessions = group.recentSessions.isNotEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
            .padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(HyloShapeTokens.Medium)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onOpenBotThread,
                    onLongClick = onLongClick,
                )
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(if (profile.isPinned) "Unpin bot" else "Pin bot") {
                            onTogglePin()
                            true
                        },
                        CustomAccessibilityAction(if (profile.isHidden) "Show bot" else "Hide bot") {
                            onToggleHide()
                            true
                        },
                    )
                }
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .testTag("${ChatTestTags.BOT_MODE_ROW_PREFIX}${profile.profileName}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AgentPolygonAvatar(
                shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId),
                contentDescription = null,
                monogram = displayName.take(1).uppercase(),
                active = group.isRunning,
                visualSize = 36.dp,
                containerColor = agentScheme.primary,
                contentColor = agentScheme.onPrimary,
                modifier = Modifier.size(38.dp),
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (profile.isHidden) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = colorScheme.surfaceContainerHighest,
                        contentColor = colorScheme.onSurfaceVariant,
                    ) {
                        Text(
                            text = stringResource(R.string.chat_bot_hidden_badge),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (profile.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = stringResource(R.string.chat_bot_pinned_bot_cd),
                    tint = colorScheme.tertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (group.hasUnread || group.pendingAttentionCount > 0 || group.isRunning) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colorScheme.primary),
                )
            }
            if (group.latestActivityMs > 0L) {
                Text(
                    text = formatRelativeTime(group.latestActivityMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }

        if (hasSessions) {
            IconButton(
                onClick = onToggleCollapse,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag("${ChatTestTags.BOT_MODE_COLLAPSE_PREFIX}${profile.profileName}"),
            ) {
                Icon(
                    imageVector = if (group.isCollapsed) {
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    contentDescription = stringResource(
                        if (group.isCollapsed) {
                            R.string.chat_bot_expand_sessions_cd
                        } else {
                            R.string.chat_bot_collapse_sessions_cd
                        },
                        displayName,
                    ),
                    tint = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BotTreeSessionRow(
    session: SessionSummaryEntity,
    continueTrunkBelow: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRequestRename: () -> Unit,
    onArchiveOrRestore: () -> Unit,
    onRequestDelete: () -> Unit,
    folderName: String? = null,
    tagNames: List<String> = emptyList(),
    onRequestOrganize: () -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val trunkColor = colorScheme.outlineVariant.copy(alpha = 0.72f)
    val isUnread = session.lastReadAtEpochMs > 0L && session.lastActiveAtEpochMs > session.lastReadAtEpochMs
    val title = session.title.ifBlank { session.preview }.ifBlank { "Untitled chat" }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(if (session.isPinned) "Unpin" else "Pin") {
                        onTogglePin()
                        true
                    },
                    CustomAccessibilityAction("Folder and tags") {
                        onRequestOrganize()
                        true
                    },
                    CustomAccessibilityAction("Rename") {
                        onRequestRename()
                        true
                    },
                    CustomAccessibilityAction(if (session.isArchived) "Unarchive" else "Archive") {
                        onArchiveOrRestore()
                        true
                    },
                    CustomAccessibilityAction("Delete") {
                        onRequestDelete()
                        true
                    },
                )
            }
            .padding(start = 16.dp, end = 16.dp)
            .testTag("${ChatTestTags.BOT_MODE_SESSION_PREFIX}${session.sessionId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .fillMaxHeight()
                .drawBehind {
                    drawTreeBranch(
                        trunkX = 19.dp.toPx(),
                        branchEndX = 33.dp.toPx(),
                        strokeColor = trunkColor,
                        strokeWidthPx = 1.5.dp.toPx(),
                        continueTrunkBelow = continueTrunkBelow,
                    )
                },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 42.dp)
                .padding(start = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (session.isRunning || isUnread) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                    )
                }
                if (session.isPinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = stringResource(R.string.chat_bot_pinned_cd),
                        tint = colorScheme.tertiary,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val channelLabel = SessionCategoryClassifier.externalChannelLabel(
                    source = session.source,
                    sessionId = session.sessionId,
                )
                if (channelLabel != null) {
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        modifier = Modifier.testTag("${ChatTestTags.CHATS_CHANNEL_BADGE_PREFIX}${session.sessionId}"),
                    ) {
                        Text(
                            text = channelLabel,
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = formatRelativeTime(session.lastActiveAtEpochMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            SessionOrganizationBadges(
                folderName = folderName,
                tagNames = tagNames,
                projectName = session.projectName,
            )
        }
    }
}

@Composable
private fun BotTreeMoreSessionsRow(
    profileName: String,
    remainingCount: Int,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val trunkColor = colorScheme.outlineVariant.copy(alpha = 0.72f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 14.dp)
            .testTag("${ChatTestTags.BOT_MODE_MORE_SESSIONS_PREFIX}$profileName"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .fillMaxHeight()
                .drawBehind {
                    drawTreeBranch(
                        trunkX = 19.dp.toPx(),
                        branchEndX = 33.dp.toPx(),
                        strokeColor = trunkColor,
                        strokeWidthPx = 1.5.dp.toPx(),
                        continueTrunkBelow = false,
                    )
                },
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 40.dp)
                .padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = pluralStringResource(
                    R.plurals.chat_bot_more_sessions,
                    remainingCount,
                    remainingCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun DrawScope.drawTreeBranch(
    trunkX: Float,
    branchEndX: Float,
    strokeColor: Color,
    strokeWidthPx: Float,
    continueTrunkBelow: Boolean,
) {
    val centerY = size.height * 0.5f
    val cornerRadius = (branchEndX - trunkX).coerceAtMost(size.height * 0.35f).coerceAtLeast(4f)
    if (continueTrunkBelow) {
        drawLine(
            color = strokeColor,
            start = Offset(trunkX, 0f),
            end = Offset(trunkX, size.height),
            strokeWidth = strokeWidthPx,
            cap = StrokeCap.Round,
        )
        val branchPath = Path().apply {
            moveTo(trunkX, (centerY - cornerRadius).coerceAtLeast(0f))
            quadraticTo(trunkX, centerY, trunkX + cornerRadius, centerY)
            lineTo(branchEndX, centerY)
        }
        drawPath(
            path = branchPath,
            color = strokeColor,
            style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
        )
    } else {
        val branchPath = Path().apply {
            moveTo(trunkX, 0f)
            lineTo(trunkX, (centerY - cornerRadius).coerceAtLeast(0f))
            quadraticTo(trunkX, centerY, trunkX + cornerRadius, centerY)
            lineTo(branchEndX, centerY)
        }
        drawPath(
            path = branchPath,
            color = strokeColor,
            style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun BotModeEmptyState(
    searchQuery: String,
    hiddenBotCount: Int,
    hasActiveFilter: Boolean,
    onClearSearch: () -> Unit,
    onShowHiddenBots: () -> Unit,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = when {
                searchQuery.isNotBlank() -> stringResource(R.string.chat_bot_empty_search, searchQuery)
                hasActiveFilter -> stringResource(R.string.chat_bot_empty_filters)
                hiddenBotCount > 0 -> stringResource(R.string.chat_bot_empty_hidden)
                else -> stringResource(R.string.chat_bot_empty_none)
            },
            style = MaterialTheme.typography.titleMediumEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (searchQuery.isNotBlank()) {
                OutlinedButton(onClick = onClearSearch, shape = HyloShapeTokens.Full) {
                    Text(stringResource(R.string.chat_bot_clear_search))
                }
            } else if (hiddenBotCount > 0) {
                OutlinedButton(onClick = onShowHiddenBots, shape = HyloShapeTokens.Full) {
                    Text(stringResource(R.string.chat_bot_show_hidden_bots))
                }
            } else if (hasActiveFilter) {
                OutlinedButton(onClick = onOpenFilters, shape = HyloShapeTokens.Full) {
                    Text(stringResource(R.string.chat_bot_filters))
                }
            }
        }
    }
}

@Composable
private fun BotActionSheet(
    group: BotRosterGroup,
    onDismiss: () -> Unit,
    onNewSession: () -> Unit,
    onAllSessions: () -> Unit,
    onViewRoutines: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleHide: () -> Unit,
) {
    val profile = group.profile
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f || isSystemInDarkTheme()
    val agentScheme = remember(profile.seedColorArgb, isDark) {
        HyloPaletteEngine.buildColorScheme(
            seed = Color(profile.seedColorArgb),
            darkTheme = isDark,
            amoledBlack = false,
        )
    }
    val displayName = profile.displayLabel()

    HyloBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(ChatTestTags.BOT_MODE_ACTION_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AgentPolygonAvatar(
                    shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId),
                    contentDescription = null,
                    monogram = displayName.take(1).uppercase(),
                    visualSize = 40.dp,
                    containerColor = agentScheme.primary,
                    contentColor = agentScheme.onPrimary,
                    modifier = Modifier.size(42.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        text = stringResource(R.string.chat_bot_handle, profile.profileName),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            HyloSegmentedListGroup {
                BotActionRow(
                    icon = Icons.Rounded.AddComment,
                    title = "New session",
                    onClick = onNewSession,
                    index = 0,
                    count = 5,
                )
                BotActionRow(
                    icon = Icons.Rounded.Forum,
                    title = "All sessions (${group.totalSessionCount})",
                    onClick = onAllSessions,
                    index = 1,
                    count = 5,
                )
                BotActionRow(
                    icon = Icons.Rounded.Schedule,
                    title = "View routines",
                    onClick = onViewRoutines,
                    index = 2,
                    count = 5,
                )
                BotActionRow(
                    icon = Icons.Rounded.PushPin,
                    title = if (profile.isPinned) "Unpin bot" else "Pin bot",
                    onClick = onTogglePin,
                    index = 3,
                    count = 5,
                )
                BotActionRow(
                    icon = if (profile.isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    title = if (profile.isHidden) "Unhide bot" else "Hide bot",
                    onClick = onToggleHide,
                    index = 4,
                    count = 5,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BotActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    index: Int,
    count: Int,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
        },
        modifier = Modifier.hyloSegmentedListItem(
            index = index,
            count = count,
            minHeight = 52.dp,
        ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
        )
    }
}

@Composable
private fun BotModeFilterSheet(
    uiState: ChatsHubUiState,
    onDismiss: () -> Unit,
    onSelectAppMode: (AppExperienceMode) -> Unit,
    onToggleShowHiddenBots: () -> Unit,
    onToggleShowCronSessions: () -> Unit,
    onToggleShowArchivedSessions: () -> Unit,
    onToggleShowAttentionOnly: () -> Unit,
    onToggleShowChannelsOnly: () -> Unit = {},
    onSelectFolderFilter: (String?) -> Unit = {},
    onToggleTagFilter: (String) -> Unit = {},
    onSelectProjectFilter: (String?) -> Unit = {},
    onClearOrganizationFilters: () -> Unit = {},
    onOpenOrganizationManager: () -> Unit = {},
) {
    HyloBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(ChatTestTags.BOT_MODE_FILTER_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_bot_view_filters_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            HyloConnectedButtonGroup(
                items = listOf(AppExperienceMode.CLASSIC, AppExperienceMode.BOT_FIRST),
                selectedItem = uiState.appMode,
                onSelect = onSelectAppMode,
                labelProvider = {
                    when (it) {
                        AppExperienceMode.CLASSIC -> "Classic Mode"
                        AppExperienceMode.BOT_FIRST -> "Bot Mode"
                    }
                },
            )

            HyloSegmentedListGroup {
                FilterSwitchRow(
                    icon = Icons.Rounded.Visibility,
                    title = "Show hidden bots",
                    subtitle = if (uiState.hiddenBotCount > 0) "${uiState.hiddenBotCount} hidden" else "None hidden",
                    checked = uiState.showHiddenBots,
                    onCheckedChange = { onToggleShowHiddenBots() },
                    index = 0,
                    count = 5,
                )
                FilterSwitchRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Unread & attention only",
                    subtitle = "Focus on bots with new activity or pending approvals",
                    checked = uiState.showAttentionOnly,
                    onCheckedChange = { onToggleShowAttentionOnly() },
                    index = 1,
                    count = 5,
                )
                FilterSwitchRow(
                    icon = Icons.Rounded.Forum,
                    title = "Channel chats only",
                    subtitle = "Show only Telegram, Discord, Slack & other channel threads",
                    checked = uiState.showChannelsOnly,
                    onCheckedChange = { onToggleShowChannelsOnly() },
                    index = 2,
                    count = 5,
                )
                FilterSwitchRow(
                    icon = Icons.Rounded.Schedule,
                    title = "Show cron sessions",
                    subtitle = "Include scheduled routine runs under each bot",
                    checked = uiState.showCronSessions,
                    onCheckedChange = { onToggleShowCronSessions() },
                    index = 3,
                    count = 5,
                )
                FilterSwitchRow(
                    icon = Icons.Rounded.Archive,
                    title = "Show archived sessions",
                    subtitle = "Browse archived threads under each bot",
                    checked = uiState.showArchivedSessions,
                    onCheckedChange = { onToggleShowArchivedSessions() },
                    index = 4,
                    count = 5,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chat_bot_org_heading),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (uiState.hasActiveOrganizationFilter) {
                        TextButton(
                            onClick = onClearOrganizationFilters,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text(stringResource(R.string.chat_bot_clear))
                        }
                    }
                    TextButton(
                        onClick = onOpenOrganizationManager,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHATS_MANAGE_ORGANIZATION_CHIP),
                    ) {
                        Text(stringResource(R.string.chat_bot_manage))
                    }
                }
            }

            if (uiState.folders.isNotEmpty() || uiState.tags.isNotEmpty() || uiState.availableProjects.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    uiState.folders.forEach { folder ->
                        val selected = uiState.selectedFolderId == folder.folderId
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectFolderFilter(folder.folderId) },
                            label = { Text(folder.name) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CHATS_FILTER_FOLDER_PREFIX}${folder.folderId}"),
                        )
                    }
                    uiState.tags.forEach { tag ->
                        val selected = tag.tagId in uiState.selectedTagIds
                        FilterChip(
                            selected = selected,
                            onClick = { onToggleTagFilter(tag.tagId) },
                            label = { Text(stringResource(R.string.chat_bot_tag_chip, tag.name)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Label,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CHATS_FILTER_TAG_PREFIX}${tag.tagId}"),
                        )
                    }
                    uiState.availableProjects.forEach { project ->
                        val selected = uiState.selectedProjectId == project.projectId
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectProjectFilter(project.projectId) },
                            label = { Text(project.projectName) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Workspaces,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CHATS_FILTER_PROJECT_PREFIX}${project.projectId}"),
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.chat_bot_org_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FilterSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
        modifier = Modifier.hyloSegmentedListItem(
            index = index,
            count = count,
            minHeight = 56.dp,
        ),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmallEmphasized)
    }
}

@Composable
private fun NewChatBotPickerSheet(
    profiles: List<AgentProfileEntity>,
    onDismiss: () -> Unit,
    onSelectBot: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f || isSystemInDarkTheme()
    val sortedProfiles = remember(profiles) {
        profiles.sortedWith(
            compareBy<AgentProfileEntity>(
                { !it.isPinned },
                { it.profileName != "default" },
                { it.displayLabel().lowercase() },
            ),
        )
    }

    HyloBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(ChatTestTags.BOT_MODE_NEW_CHAT_PICKER),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_bot_new_chat_with_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((sortedProfiles.size.coerceAtMost(6) * 58).dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    items = sortedProfiles,
                    key = { it.profileName },
                    contentType = { "bot_new_chat_profile" },
                ) { profile ->
                    val agentScheme = remember(profile.seedColorArgb, isDark) {
                        HyloPaletteEngine.buildColorScheme(
                            seed = Color(profile.seedColorArgb),
                            darkTheme = isDark,
                            amoledBlack = false,
                        )
                    }
                    val displayName = profile.displayLabel()
                    Surface(
                        shape = HyloShapeTokens.Large,
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        onClick = { onSelectBot(profile.profileName) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AgentPolygonAvatar(
                                shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId),
                                contentDescription = null,
                                monogram = displayName.take(1).uppercase(),
                                visualSize = 32.dp,
                                containerColor = agentScheme.primary,
                                contentColor = agentScheme.onPrimary,
                                modifier = Modifier.size(34.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.chat_bot_handle, profile.profileName),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                            if (profile.isPinned) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = stringResource(R.string.chat_bot_pinned_cd),
                                    tint = colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun BotSessionQuickActionSheet(
    session: SessionSummaryEntity,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onOrganize: () -> Unit,
    onRename: () -> Unit,
    onArchiveOrRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    HyloBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val sessionActionsFallback = stringResource(R.string.chat_bot_session_actions_fallback)
            Text(
                text = session.title.ifBlank { session.preview }.ifBlank { sessionActionsFallback },
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            HyloSegmentedListGroup {
                BotActionRow(
                    icon = if (session.isPinned) Icons.Rounded.Check else Icons.Rounded.PushPin,
                    title = if (session.isPinned) "Unpin session" else "Pin session",
                    onClick = onTogglePin,
                    index = 0,
                    count = 5,
                )
                BotActionRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Folder & tags",
                    onClick = onOrganize,
                    index = 1,
                    count = 5,
                )
                BotActionRow(
                    icon = Icons.Rounded.Edit,
                    title = "Rename session",
                    onClick = onRename,
                    index = 2,
                    count = 5,
                )
                BotActionRow(
                    icon = if (session.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    title = if (session.isArchived) "Restore session" else "Archive session",
                    onClick = onArchiveOrRestore,
                    index = 3,
                    count = 5,
                )
                BotActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Delete session",
                    onClick = onDelete,
                    index = 4,
                    count = 5,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
