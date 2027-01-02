@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.pixelmark.hylo.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.pixelmark.hylo.R
import app.pixelmark.hylo.ui.common.HubNoticeBanner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloCenteredSegmentedMenu
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloPullToRefreshBox
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSpotlightDim
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

/**
 * Wave 2 Atelier Switchboard Chats Roster (`W2-D3`, `W2-D9`,
 * `docs/creative/DIRECTION-wave2-chat.md` §1).
 *
 * - Unsegmented flat session rows (`68.dp` min height, `68.dp`-inset `0.5.dp` hairlines) scaling
 *   cleanly across 40+ sessions without card clutter.
 * - Swipe-to-Pin (right) and Swipe-to-Archive (left) pill reveal; destructive Delete is strictly
 *   excluded from swipe and guarded by an `AlertDialog`.
 * - Single primary `New chat` FAB anchored bottom-end (teammate/agent access lives in the
 *   Teammates strip, top-right Agent Switcher, and Agents hub).
 */
internal val LocalChatsHubRecompositionObserver = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun ChatsHubScreen(
    uiState: ChatsHubUiState,
    selectedSessionId: String?,
    isTwoPaneBench: Boolean,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearchQuery: () -> Unit,
    onOpenSession: (SessionSummaryEntity) -> Unit,
    onTogglePin: (SessionSummaryEntity) -> Unit,
    onArchiveSession: (SessionSummaryEntity) -> Unit,
    onRenameSession: (sessionId: String, profileName: String, newTitle: String) -> Unit,
    onDeleteSession: (sessionId: String, profileName: String) -> Unit,
    onLoadOlderSessions: () -> Unit,
    onCreateNewChat: (profileOverride: String?) -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleShowCronSessions: () -> Unit = {},
    onToggleShowBotSessions: () -> Unit = {},
    onToggleShowChannelsOnly: () -> Unit = {},
    onToggleShowOtherProfiles: () -> Unit = {},
    onToggleShowArchivedSessions: () -> Unit = {},
    onUnarchiveSession: (SessionSummaryEntity) -> Unit = {},
    onRefresh: () -> Unit = {},
    onDismissStatusNotice: () -> Unit = {},
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
    onOpenAttentionItem: (AttentionSessionItem) -> Unit = {},
    onEnterSelectionMode: (SessionSummaryEntity) -> Unit = {},
    onToggleSessionSelected: (SessionSummaryEntity) -> Unit = {},
    onSelectAllSessions: () -> Unit = {},
    onExitSelectionMode: () -> Unit = {},
    onBulkArchiveSelected: (archive: Boolean) -> Unit = {},
    onBulkDeleteSelected: () -> Unit = {},
    onPruneEmptySessions: () -> Unit = {},
    onOpenTeammate: (AgentProfileEntity) -> Unit = {},
    onToggleBotPinned: (String) -> Unit = {},
    onToggleBotHidden: (String) -> Unit = {},
    onToggleBotCollapsed: (String) -> Unit = {},
    onToggleShowHiddenBots: () -> Unit = {},
    onToggleShowAttentionOnly: () -> Unit = {},
    onFocusBotSessions: (String?) -> Unit = {},
    onViewBotRoutines: (String) -> Unit = {},
    onSelectAppMode: (AppExperienceMode) -> Unit = {},
    todayDeps: PinnedBoardHostDeps? = null,
    onOpenTodaySheet: () -> Unit = {},
    onDismissTodaySheet: () -> Unit = {},
    onRefreshTodayBoard: () -> Unit = {},
    onUnpinTodayBoard: () -> Unit = {},
    onRepinTodayBoard: (boardId: String, profileName: String) -> Unit = { _, _ -> },
    onTodayBoardLoaded: () -> Unit = {},
    onSendTodayPrompt: (String) -> Unit = {},
    starredMessages: List<StarredMessageRecord> = emptyList(),
    onOpenStarredMessage: (StarredMessageRecord) -> Unit = {},
    onUnstarMessage: (StarredMessageRecord) -> Unit = {},
    unreadInboxCount: Int = 0,
    latestUnreadInboxTitle: String? = null,
    latestUnreadInboxAttention: Boolean = false,
    onOpenInbox: () -> Unit = {},
    onSelectFolderFilter: (String?) -> Unit = {},
    onToggleTagFilter: (String) -> Unit = {},
    onSelectProjectFilter: (String?) -> Unit = {},
    onClearOrganizationFilters: () -> Unit = {},
    onCreateFolder: (name: String, parentFolderId: String?) -> Unit = { _, _ -> },
    onRenameFolder: (folderId: String, newName: String) -> Unit = { _, _ -> },
    onMoveFolderOrder: (folderId: String, direction: Int) -> Unit = { _, _ -> },
    onDeleteFolder: (folderId: String) -> Unit = {},
    onCreateTag: (name: String) -> Unit = {},
    onRenameTag: (tagId: String, newName: String) -> Unit = { _, _ -> },
    onDeleteTag: (tagId: String) -> Unit = {},
    onAssignSessionFolder: (SessionSummaryEntity, String?) -> Unit = { _, _ -> },
    onToggleSessionTag: (SessionSummaryEntity, String) -> Unit = { _, _ -> },
    onBulkAssignFolderSelected: (String?) -> Unit = {},
    onBulkApplyTagSelected: (tagId: String, attach: Boolean) -> Unit = { _, _ -> },
    onOpenSessionWithQuery: ((SessionSummaryEntity, String?) -> Unit)? = null,
) {
    LocalChatsHubRecompositionObserver.current?.invoke()
    val containerColor = if (isTwoPaneBench) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }

    var sessionPendingRename by remember { mutableStateOf<SessionSummaryEntity?>(null) }
    var sessionPendingDelete by remember { mutableStateOf<SessionSummaryEntity?>(null) }
    var sessionPendingOrganize by remember { mutableStateOf<SessionSummaryEntity?>(null) }
    var showBulkOrganizeSheet by rememberSaveable { mutableStateOf(false) }
    var showOrganizationManagerSheet by rememberSaveable { mutableStateOf(false) }
    var showBulkDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showPruneEmptyConfirm by rememberSaveable { mutableStateOf(false) }
    var showStarredSheet by rememberSaveable { mutableStateOf(false) }

    val folderNameById = remember(uiState.folders) {
        uiState.folders.associate { it.folderId to it.name }
    }
    val tagNameById = remember(uiState.tags) {
        uiState.tags.associate { it.tagId to it.name }
    }
    val fabHaptics = rememberHyloHaptics()
    val floatingBarInset = LocalHyloFloatingBarInset.current
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()

    val isBotModeRoot = uiState.appMode == AppExperienceMode.BOT_FIRST &&
        uiState.focusedBotProfile == null
    val isBotDrillDown = uiState.appMode == AppExperienceMode.BOT_FIRST &&
        uiState.focusedBotProfile != null

    val openSessionForwardingQuery: (SessionSummaryEntity) -> Unit = { session ->
        val activeQuery = uiState.searchQuery.trim().takeIf { it.isNotEmpty() }
        if (onOpenSessionWithQuery != null) {
            onOpenSessionWithQuery(session, activeQuery)
        } else {
            onOpenSession(session)
        }
    }

    if (isBotDrillDown) {
        BackHandler(enabled = true) { onFocusBotSessions(null) }
    }

    Surface(
        // Two-pane: the workspace only pads the status bar, so the roster and its FAB clear the
        // system navigation bar here. Compact sits in a Scaffold whose navigation bar consumes it.
        modifier = modifier
            .then(if (isTwoPaneBench) Modifier.navigationBarsPadding() else Modifier)
            .fillMaxSize()
            .testTag(ChatTestTags.CHATS_ROSTER_PANE),
        color = containerColor,
    ) {
        if (isBotModeRoot) {
            BotModeChatsContent(
                uiState = uiState,
                containerColor = containerColor,
                snackbarHostState = snackbarHostState,
                onSearchQueryChanged = onSearchQueryChanged,
                onClearSearchQuery = onClearSearchQuery,
                onRefresh = onRefresh,
                onDismissStatusNotice = onDismissStatusNotice,
                onReconnect = onReconnect,
                onSignInAgain = onSignInAgain,
                onOpenAttentionItem = onOpenAttentionItem,
                onOpenTeammate = onOpenTeammate,
                onOpenSession = openSessionForwardingQuery,
                onCreateNewChat = onCreateNewChat,
                onTogglePinSession = onTogglePin,
                onArchiveSession = { session ->
                    onArchiveSession(session)
                    snackbarScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            message = "Archived \"${session.title.ifBlank { "thread" }}\"",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            onUnarchiveSession(session)
                        }
                    }
                },
                onUnarchiveSession = onUnarchiveSession,
                onRequestRenameSession = { sessionPendingRename = it },
                onRequestDeleteSession = { sessionPendingDelete = it },
                onToggleBotPinned = onToggleBotPinned,
                onToggleBotHidden = onToggleBotHidden,
                onToggleBotCollapsed = onToggleBotCollapsed,
                onToggleShowHiddenBots = onToggleShowHiddenBots,
                onToggleShowCronSessions = onToggleShowCronSessions,
                onToggleShowChannelsOnly = onToggleShowChannelsOnly,
                onToggleShowArchivedSessions = onToggleShowArchivedSessions,
                onToggleShowAttentionOnly = onToggleShowAttentionOnly,
                onFocusBotSessions = onFocusBotSessions,
                onViewBotRoutines = onViewBotRoutines,
                onSelectAppMode = onSelectAppMode,
                showTodayEntry = uiState.showTodayEntry,
                todayLiveDot = uiState.todayBoardRefreshedThisSession,
                onOpenToday = onOpenTodaySheet,
                starredCount = starredMessages.size,
                onOpenStarred = { showStarredSheet = true },
                unreadInboxCount = unreadInboxCount,
                latestUnreadInboxTitle = latestUnreadInboxTitle,
                latestUnreadInboxAttention = latestUnreadInboxAttention,
                onOpenInbox = onOpenInbox,
                onSelectFolderFilter = onSelectFolderFilter,
                onToggleTagFilter = onToggleTagFilter,
                onSelectProjectFilter = onSelectProjectFilter,
                onClearOrganizationFilters = onClearOrganizationFilters,
                onOpenOrganizationManager = { showOrganizationManagerSheet = true },
                onRequestOrganizeSession = { sessionPendingOrganize = it },
            )
        } else {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (isBotDrillDown && !uiState.isSelectionMode) {
                    val focusedProfileKey = uiState.focusedBotProfile.orEmpty()
                    val focusedProfileEntity = uiState.profiles.firstOrNull {
                        it.profileName == focusedProfileKey
                    }
                    BotDrillDownHeader(
                        profile = focusedProfileEntity,
                        botDisplayName = uiState.focusedBotDisplayName
                            ?: focusedProfileEntity?.displayLabel()
                            ?: focusedProfileKey,
                        profileName = focusedProfileKey,
                        onBack = { onFocusBotSessions(null) },
                        onOpenRoutines = { onViewBotRoutines(focusedProfileKey) },
                    )
                }

                if (uiState.isSelectionMode) {
                    ChatsSelectionHeaderBar(
                        selectedCount = uiState.selectedSessionKeys.size,
                        onSelectAll = onSelectAllSessions,
                        onExitSelectionMode = onExitSelectionMode,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                    )
                } else {
                    ChatsSearchPill(
                        query = uiState.searchQuery,
                        isSearchingRemote = uiState.isSearchingRemote,
                        onQueryChange = onSearchQueryChanged,
                        onClear = onClearSearchQuery,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                    )
                }

                ChatsFilterChipRow(
                    showTodayEntry = uiState.showTodayEntry,
                    todayLiveDot = uiState.todayBoardRefreshedThisSession,
                    onOpenToday = onOpenTodaySheet,
                    showCronSessions = uiState.showCronSessions,
                    showChannelsOnly = uiState.showChannelsOnly,
                    showOtherProfiles = uiState.showOtherProfiles,
                    showOtherProfilesChip = !isBotDrillDown,
                    showArchivedSessions = uiState.showArchivedSessions,
                    emptySessionsCount = if (!uiState.isSelectionMode && !uiState.showArchivedSessions) {
                        uiState.emptySessionsCount
                    } else {
                        0
                    },
                    onToggleCron = onToggleShowCronSessions,
                    onToggleChannelsOnly = onToggleShowChannelsOnly,
                    onToggleOtherProfiles = onToggleShowOtherProfiles,
                    onToggleArchived = onToggleShowArchivedSessions,
                    onRequestPruneEmpty = { showPruneEmptyConfirm = true },
                    starredCount = starredMessages.size,
                    onOpenStarred = { showStarredSheet = true },
                    folders = uiState.folders,
                    tags = uiState.tags,
                    availableProjects = uiState.availableProjects,
                    selectedFolderId = uiState.selectedFolderId,
                    selectedTagIds = uiState.selectedTagIds,
                    selectedProjectId = uiState.selectedProjectId,
                    onOpenOrganizationManager = { showOrganizationManagerSheet = true },
                    onSelectFolderFilter = onSelectFolderFilter,
                    onToggleTagFilter = onToggleTagFilter,
                    onSelectProjectFilter = onSelectProjectFilter,
                    onClearOrganizationFilters = onClearOrganizationFilters,
                    modifier = Modifier.padding(bottom = 4.dp),
                )

                if (unreadInboxCount > 0 && !uiState.isSelectionMode && uiState.searchQuery.isBlank()) {
                    ChatsUnreadInboxStrip(
                        unreadCount = unreadInboxCount,
                        latestTitle = latestUnreadInboxTitle,
                        hasAttention = latestUnreadInboxAttention,
                        onOpenInbox = onOpenInbox,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                uiState.notice?.let { notice ->
                    HubNoticeBanner(
                        notice = notice,
                        onDismiss = onDismissStatusNotice,
                        onReconnect = onReconnect,
                        onSignInAgain = onSignInAgain,
                        onRetryFallback = onRefresh,
                        dismissContentDescription = stringResource(R.string.chat_dismiss_status_notice_cd),
                        modifier = Modifier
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
                    if (uiState.sessions.isEmpty() && uiState.isLoading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(36.dp),
                                contentDescription = stringResource(R.string.chat_hub_loading_sessions_cd),
                            )
                        }
                    } else if (uiState.sessions.isEmpty()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (
                                !isBotDrillDown &&
                                uiState.teammates.isNotEmpty() &&
                                !uiState.isSelectionMode &&
                                uiState.searchQuery.isBlank()
                            ) {
                                TeammatesQuickStrip(
                                    teammates = uiState.teammates,
                                    openingProfileName = uiState.openingTeammateProfile,
                                    onOpenTeammate = onOpenTeammate,
                                    onStartNewChatWithProfile = onCreateNewChat,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                                )
                            }
                            ChatsEmptyRosterStage(
                                uiState = uiState,
                                isBotDrillDown = isBotDrillDown,
                                onOpenAgentSwitcher = onOpenAgentSwitcher,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 140.dp + floatingBarInset),
                        ) {
                        if (uiState.attentionItems.isNotEmpty() && !uiState.isSelectionMode) {
                            item(key = "needs_attention_strip") {
                                ChatsAttentionStrip(
                                    items = uiState.attentionItems,
                                    onOpenAttentionItem = onOpenAttentionItem,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        }

                        if (
                            !isBotDrillDown &&
                            uiState.teammates.isNotEmpty() &&
                            !uiState.isSelectionMode &&
                            uiState.searchQuery.isBlank()
                        ) {
                            item(key = "teammates_strip") {
                                TeammatesQuickStrip(
                                    teammates = uiState.teammates,
                                    openingProfileName = uiState.openingTeammateProfile,
                                    onOpenTeammate = onOpenTeammate,
                                    onStartNewChatWithProfile = onCreateNewChat,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                                )
                            }
                        }

                        if (uiState.pinnedSessions.isNotEmpty() && !uiState.isSelectionMode) {
                            item(key = "pinned_header") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp, bottom = 8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.chat_hub_pinned_heading),
                                        style = MaterialTheme.typography.labelSmallEmphasized,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                                    )
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag(ChatTestTags.CHATS_PINNED_STRIP),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                    ) {
                                        items(
                                            items = uiState.pinnedSessions,
                                            key = { "pin_${it.profileName}_${it.sessionId}" },
                                            contentType = { "pinned_chip" },
                                        ) { pinned ->
                                            PinnedSessionChip(
                                                session = pinned,
                                                shapeId = resolveProfileShape(pinned.profileName, uiState.profiles),
                                                seedColorArgb = resolveProfileSeedColor(pinned.profileName, uiState.profiles),
                                                onClick = { openSessionForwardingQuery(pinned) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(
                            items = uiState.sessions,
                            key = { "row_${it.profileName}_${it.sessionId}" },
                            contentType = { "session_row" },
                        ) { session ->
                            val compositeKey = chatsSessionCompositeKey(session.profileName, session.sessionId)
                            val isSelected = isTwoPaneBench && session.sessionId == selectedSessionId
                            val isBatchChecked = compositeKey in uiState.selectedSessionKeys
                            val snippet = uiState.searchSnippetsByKey[compositeKey]
                            val rowFolderName = session.folderId?.let { folderNameById[it] }
                            val rowTagNames = uiState.tagIdsBySessionKey[compositeKey]
                                .orEmpty()
                                .mapNotNull { tagNameById[it] }
                            SwipeableUnsegmentedSessionRow(
                                session = session,
                                shapeId = resolveProfileShape(session.profileName, uiState.profiles),
                                seedColorArgb = resolveProfileSeedColor(session.profileName, uiState.profiles),
                                isSelected = isSelected,
                                isSelectionMode = uiState.isSelectionMode,
                                isBatchChecked = isBatchChecked,
                                searchSnippet = snippet,
                                folderName = rowFolderName,
                                tagNames = rowTagNames,
                                baseBackgroundColor = containerColor,
                                onClick = {
                                    if (uiState.isSelectionMode) {
                                        onToggleSessionSelected(session)
                                    } else {
                                        openSessionForwardingQuery(session)
                                    }
                                },
                                onTogglePin = { onTogglePin(session) },
                                onArchive = {
                                    if (session.isArchived) {
                                        onUnarchiveSession(session)
                                    } else {
                                        onArchiveSession(session)
                                        snackbarScope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            val result = snackbarHostState.showSnackbar(
                                                message = "Archived \"${session.title.ifBlank { "thread" }}\"",
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Short,
                                            )
                                            if (result == SnackbarResult.ActionPerformed) {
                                                onUnarchiveSession(session)
                                            }
                                        }
                                    }
                                },
                                onRequestOrganize = { sessionPendingOrganize = session },
                                onRequestRename = { sessionPendingRename = session },
                                onRequestDelete = { sessionPendingDelete = session },
                                onEnterSelectionMode = { onEnterSelectionMode(session) },
                            )
                        }

                        if (uiState.hasMoreStoredSessions) {
                            item(key = "load_older_footer") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    OutlinedButton(
                                        onClick = onLoadOlderSessions,
                                        enabled = !uiState.isLoadingOlder,
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(ChatTestTags.CHATS_LOAD_OLDER_BUTTON),
                                    ) {
                                        if (uiState.isLoadingOlder) {
                                            HyloLoadingIndicator(
                                                modifier = Modifier.size(18.dp),
                                                contentDescription = stringResource(R.string.chat_hub_loading_older_cd),
                                            )
                                            Spacer(modifier = Modifier.size(8.dp))
                                        }
                                        Text(
                                            text = stringResource(R.string.chat_hub_load_older),
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }

            if (uiState.isSelectionMode) {
                ChatsBatchSelectionBar(
                    selectedCount = uiState.selectedSessionKeys.size,
                    showArchivedSessions = uiState.showArchivedSessions,
                    isBusy = uiState.isBulkOperating,
                    onRequestOrganize = { showBulkOrganizeSheet = true },
                    onArchiveOrRestore = { onBulkArchiveSelected(!uiState.showArchivedSessions) },
                    onRequestDelete = { showBulkDeleteConfirm = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .padding(bottom = floatingBarInset),
                )
            } else {
                FloatingActionButton(
                    onClick = {
                        if (!uiState.isCreatingSession) {
                            fabHaptics(HyloHapticEvent.TAP)
                            onCreateNewChat(if (isBotDrillDown) uiState.focusedBotProfile else null)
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
                    if (uiState.isCreatingSession) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(22.dp),
                            contentDescription = stringResource(R.string.chat_hub_starting_new_chat_cd),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AddComment,
                            contentDescription = stringResource(R.string.chat_hub_new_chat_cd),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 16.dp,
                        end = if (uiState.isSelectionMode) 16.dp else 88.dp,
                        bottom = (if (uiState.isSelectionMode) 88.dp else 16.dp) + floatingBarInset,
                    ),
            )
        }
        }
    }

    if (uiState.isTodaySheetOpen && uiState.pinnedTodayBoardId != null && todayDeps != null) {
        TodayLivingBoardSheet(
            boardId = uiState.pinnedTodayBoardId,
            profileName = uiState.pinnedTodayBoardProfile ?: uiState.activeProfileName,
            target = uiState.pinnedTodayBoardTarget,
            deps = todayDeps,
            isRefreshing = uiState.isTodayBoardRefreshing,
            onRefresh = onRefreshTodayBoard,
            onUnpin = {
                val unpinnedId = uiState.pinnedTodayBoardId
                val unpinnedProfile = uiState.pinnedTodayBoardProfile ?: uiState.activeProfileName
                onUnpinTodayBoard()
                snackbarScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = "Unpinned from Today",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        onRepinTodayBoard(unpinnedId, unpinnedProfile)
                    }
                }
            },
            onDismiss = onDismissTodaySheet,
            onSendPrompt = onSendTodayPrompt,
            onBoardLoaded = onTodayBoardLoaded,
        )
    }

    if (showStarredSheet) {
        StarredMessagesSheet(
            title = "Starred replies",
            subtitle = if (starredMessages.isEmpty()) {
                "Star replies inside any chat to keep them handy here"
            } else {
                "${starredMessages.size} starred across this host"
            },
            favorites = starredMessages,
            showSessionTitle = true,
            isMessageLoadedInCurrentThread = null,
            onJumpToMessage = null,
            onOpenSession = { record ->
                showStarredSheet = false
                onOpenStarredMessage(record)
            },
            onUnstar = onUnstarMessage,
            onDismiss = { showStarredSheet = false },
        )
    }

    if (showOrganizationManagerSheet) {
        ChatFoldersAndTagsManagerSheet(
            folders = uiState.folders,
            tags = uiState.tags,
            onDismiss = { showOrganizationManagerSheet = false },
            onCreateFolder = onCreateFolder,
            onRenameFolder = onRenameFolder,
            onMoveFolderOrder = onMoveFolderOrder,
            onDeleteFolder = onDeleteFolder,
            onCreateTag = onCreateTag,
            onRenameTag = onRenameTag,
            onDeleteTag = onDeleteTag,
        )
    }

    sessionPendingOrganize?.let { target ->
        val liveTarget = uiState.sessions.firstOrNull {
            it.profileName == target.profileName && it.sessionId == target.sessionId
        } ?: target
        val targetKey = chatsSessionCompositeKey(liveTarget.profileName, liveTarget.sessionId)
        SessionOrganizationSheet(
            title = liveTarget.title.ifBlank { "Organize chat" },
            folders = uiState.folders,
            tags = uiState.tags,
            currentFolderId = liveTarget.folderId,
            currentTagIds = uiState.tagIdsBySessionKey[targetKey].orEmpty(),
            onDismiss = { sessionPendingOrganize = null },
            onSelectFolder = { folderId -> onAssignSessionFolder(liveTarget, folderId) },
            onToggleTag = { tagId, _ -> onToggleSessionTag(liveTarget, tagId) },
            onCreateFolder = { name -> onCreateFolder(name, null) },
            onCreateTag = onCreateTag,
        )
    }

    if (showBulkOrganizeSheet && uiState.isSelectionMode) {
        val selectedSessions = uiState.sessions.filter {
            chatsSessionCompositeKey(it.profileName, it.sessionId) in uiState.selectedSessionKeys
        }
        val commonFolderId = selectedSessions
            .map { it.folderId }
            .distinct()
            .singleOrNull()
        val commonTagIds = selectedSessions
            .map { uiState.tagIdsBySessionKey[chatsSessionCompositeKey(it.profileName, it.sessionId)].orEmpty() }
            .reduceOrNull { acc, next -> acc intersect next }
            .orEmpty()
        SessionOrganizationSheet(
            title = "Organize ${uiState.selectedSessionKeys.size} selected chats",
            folders = uiState.folders,
            tags = uiState.tags,
            currentFolderId = commonFolderId,
            currentTagIds = commonTagIds,
            onDismiss = { showBulkOrganizeSheet = false },
            onSelectFolder = { folderId ->
                showBulkOrganizeSheet = false
                onBulkAssignFolderSelected(folderId)
            },
            onToggleTag = { tagId, currentlyAttached ->
                onBulkApplyTagSelected(tagId, !currentlyAttached)
            },
            onCreateFolder = { name -> onCreateFolder(name, null) },
            onCreateTag = onCreateTag,
        )
    }

    val renameTarget = sessionPendingRename
    if (renameTarget != null) {
        RenameSessionDialog(
            initialTitle = renameTarget.title,
            onConfirm = { updatedTitle ->
                sessionPendingRename = null
                onRenameSession(renameTarget.sessionId, renameTarget.profileName, updatedTitle)
            },
            onDismiss = { sessionPendingRename = null },
        )
    }

    val deleteTarget = sessionPendingDelete
    if (deleteTarget != null) {
        DeleteSessionConfirmDialog(
            sessionTitle = deleteTarget.title.ifBlank { deleteTarget.sessionId },
            onConfirmDelete = {
                sessionPendingDelete = null
                onDeleteSession(deleteTarget.sessionId, deleteTarget.profileName)
            },
            onDismiss = { sessionPendingDelete = null },
        )
    }

    if (showBulkDeleteConfirm) {
        val count = uiState.selectedSessionKeys.size
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = {
                Text(
                    text = pluralStringResource(R.plurals.chat_hub_bulk_delete_title, count, count),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_hub_bulk_delete_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBulkDeleteConfirm = false
                        onBulkDeleteSelected()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHATS_DELETE_CONFIRM_BUTTON),
                ) {
                    Text(stringResource(R.string.chat_hub_delete), style = MaterialTheme.typography.labelLargeEmphasized)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBulkDeleteConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_hub_cancel))
                }
            },
        )
    }

    if (showPruneEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showPruneEmptyConfirm = false },
            title = {
                Text(
                    text = pluralStringResource(
                        R.plurals.chat_hub_prune_empty_title,
                        uiState.emptySessionsCount,
                        uiState.emptySessionsCount,
                    ),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_hub_prune_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPruneEmptyConfirm = false
                        onPruneEmptySessions()
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_hub_clean_up), style = MaterialTheme.typography.labelLargeEmphasized)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPruneEmptyConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_hub_cancel))
                }
            },
        )
    }
}

/**
 * Centered editorial empty stage rendered in the right Active Chat pane on `>= 600.dp` when no
 * thread is currently selected (`docs/creative/DIRECTION-wave2-chat.md` §1.A).
 */
@Composable
fun TwoPaneEmptyChatStage(
    activeAgentDisplayName: String,
    activeAgentShapeId: AgentShapeId,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(ChatTestTags.CHATS_TWO_PANE_EMPTY_STAGE),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AgentPolygonAvatar(
                    shapeId = activeAgentShapeId,
                    contentDescription = stringResource(R.string.chat_hub_agent_emblem_cd, activeAgentDisplayName),
                    monogram = activeAgentDisplayName.take(1).uppercase(),
                    visualSize = 64.dp,
                    active = false,
                    morphOnActive = false,
                )
                Text(
                    text = stringResource(R.string.chat_hub_select_thread_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.chat_hub_select_thread_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun ChatsUnreadInboxStrip(
    unreadCount: Int,
    latestTitle: String?,
    hasAttention: Boolean,
    onOpenInbox: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val containerColor = if (hasAttention) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
    }
    val contentColor = if (hasAttention) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        onClick = {
            haptics(HyloHapticEvent.TICK)
            onOpenInbox()
        },
        shape = HyloShapeTokens.Large,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .testTag("chats_unread_inbox_strip"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Inbox,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pluralStringResource(R.plurals.chat_hub_unread_inbox, unreadCount, unreadCount),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!latestTitle.isNullOrBlank()) {
                    Text(
                        text = latestTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = stringResource(R.string.chat_hub_open),
                style = MaterialTheme.typography.labelMediumEmphasized,
            )
        }
    }
}

@Composable
internal fun ChatsSearchPill(
    query: String,
    isSearchingRemote: Boolean,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val searchFieldState = remember { TextFieldState(initialText = query) }
    var lastExternalQuery by remember { mutableStateOf(query) }
    val pendingEchoedQueries = remember { ArrayDeque<String>() }
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(query) {
        val echoIdx = pendingEchoedQueries.indexOf(query)
        if (echoIdx >= 0) {
            repeat(echoIdx + 1) { pendingEchoedQueries.removeFirst() }
            lastExternalQuery = query
            return@LaunchedEffect
        }
        lastExternalQuery = query
        if (searchFieldState.text.toString() != query) {
            pendingEchoedQueries.clear()
            searchFieldState.setTextAndPlaceCursorAtEnd(query)
        }
    }
    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { latest ->
            if (latest != lastExternalQuery || pendingEchoedQueries.isNotEmpty()) {
                while (pendingEchoedQueries.size >= 64) {
                    pendingEchoedQueries.removeFirst()
                }
                pendingEchoedQueries.addLast(latest)
            }
            latestOnQueryChange(latest)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        shape = HyloShapeTokens.Full,
        color = colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isSearchingRemote) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(20.dp),
                    contentDescription = stringResource(R.string.chat_hub_searching_history_cd),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val searchPlaceholder = stringResource(R.string.chat_hub_search_placeholder)
                if (query.isEmpty()) {
                    Text(
                        text = searchPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                BasicTextField(
                    state = searchFieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = searchPlaceholder
                        }
                        .testTag(ChatTestTags.CHATS_SEARCH_INPUT),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHATS_SEARCH_CLEAR),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_hub_clear_search_cd),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatsFilterChipRow(
    showTodayEntry: Boolean,
    todayLiveDot: Boolean,
    onOpenToday: () -> Unit,
    showCronSessions: Boolean,
    showChannelsOnly: Boolean = false,
    showOtherProfiles: Boolean,
    showArchivedSessions: Boolean,
    emptySessionsCount: Int,
    onToggleCron: () -> Unit,
    onToggleChannelsOnly: () -> Unit = {},
    onToggleOtherProfiles: () -> Unit,
    onToggleArchived: () -> Unit,
    onRequestPruneEmpty: () -> Unit,
    modifier: Modifier = Modifier,
    showOtherProfilesChip: Boolean = true,
    starredCount: Int = 0,
    onOpenStarred: () -> Unit = {},
    folders: List<ChatFolderEntity> = emptyList(),
    tags: List<ChatTagEntity> = emptyList(),
    availableProjects: List<CachedGatewayProject> = emptyList(),
    selectedFolderId: String? = null,
    selectedTagIds: Set<String> = emptySet(),
    selectedProjectId: String? = null,
    onOpenOrganizationManager: () -> Unit = {},
    onSelectFolderFilter: (String?) -> Unit = {},
    onToggleTagFilter: (String) -> Unit = {},
    onSelectProjectFilter: (String?) -> Unit = {},
    onClearOrganizationFilters: () -> Unit = {},
) {
    val haptics = rememberHyloHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val filterPillColors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        AnimatedVisibility(
            visible = showTodayEntry,
            enter = expandHorizontally(HyloMotion.spatialFast()) + fadeIn(HyloMotion.effectsFast()),
            exit = shrinkHorizontally(HyloMotion.spatialFast()) + fadeOut(HyloMotion.effectsFast()),
        ) {
            TodayEntryPill(
                showLiveDot = todayLiveDot,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenToday()
                },
            )
        }
        buildList {
            add(
                Triple("Channels", showChannelsOnly, Icons.Rounded.Forum) to
                    (onToggleChannelsOnly to ChatTestTags.CHATS_FILTER_CHANNELS),
            )
            add(
                Triple("Cron", showCronSessions, Icons.Rounded.Schedule) to
                    (onToggleCron to ChatTestTags.CHATS_FILTER_CRON),
            )
            if (showOtherProfilesChip) {
                add(
                    Triple("Other profiles", showOtherProfiles, Icons.Rounded.Group) to
                        (onToggleOtherProfiles to ChatTestTags.CHATS_FILTER_OTHER_PROFILES),
                )
            }
            add(
                Triple("Archived", showArchivedSessions, Icons.Rounded.Archive) to
                    (onToggleArchived to ChatTestTags.CHATS_FILTER_ARCHIVED),
            )
            add(
                Triple(if (starredCount > 0) "Starred ($starredCount)" else "Starred", false, Icons.Rounded.StarOutline) to
                    (onOpenStarred to ChatTestTags.CHATS_FILTER_STARRED),
            )
        }.forEach { (descriptor, actionAndTag) ->
            val (label, selected, icon) = descriptor
            val (onClick, tag) = actionAndTag
            FilterChip(
                selected = selected,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onClick()
                },
                shape = HyloShapeTokens.Full,
                colors = filterPillColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Check else icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.testTag(tag),
            )
        }
        FilterChip(
            selected = false,
            onClick = {
                haptics(HyloHapticEvent.TICK)
                onOpenOrganizationManager()
            },
            shape = HyloShapeTokens.Full,
            colors = filterPillColors,
            border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = false,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
            label = {
                Text(
                    text = stringResource(R.string.chat_hub_folders),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            modifier = Modifier
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .testTag(ChatTestTags.CHATS_MANAGE_ORGANIZATION_CHIP),
        )
        if (selectedFolderId != null || selectedTagIds.isNotEmpty() || selectedProjectId != null) {
            FilterChip(
                selected = true,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onClearOrganizationFilters()
                },
                shape = HyloShapeTokens.Full,
                colors = filterPillColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = true,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                label = {
                    Text(
                        text = stringResource(R.string.chat_hub_clear_filters),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_FILTER_CLEAR_ORG),
            )
        }
        folders.forEach { folder ->
            val selected = selectedFolderId == folder.folderId
            FilterChip(
                selected = selected,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onSelectFolderFilter(folder.folderId)
                },
                shape = HyloShapeTokens.Full,
                colors = filterPillColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                label = {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("${ChatTestTags.CHATS_FILTER_FOLDER_PREFIX}${folder.folderId}"),
            )
        }
        tags.forEach { tag ->
            val selected = tag.tagId in selectedTagIds
            FilterChip(
                selected = selected,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onToggleTagFilter(tag.tagId)
                },
                shape = HyloShapeTokens.Full,
                colors = filterPillColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                label = {
                    Text(
                        text = stringResource(R.string.chat_hub_tag_chip, tag.name),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Label,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("${ChatTestTags.CHATS_FILTER_TAG_PREFIX}${tag.tagId}"),
            )
        }
        availableProjects.forEach { project ->
            val selected = selectedProjectId == project.projectId
            FilterChip(
                selected = selected,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onSelectProjectFilter(project.projectId)
                },
                shape = HyloShapeTokens.Full,
                colors = filterPillColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                label = {
                    Text(
                        text = project.projectName,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Workspaces,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("${ChatTestTags.CHATS_FILTER_PROJECT_PREFIX}${project.projectId}"),
            )
        }
        if (emptySessionsCount > 0) {
            FilterChip(
                selected = false,
                onClick = {
                    haptics(HyloHapticEvent.TAP)
                    onRequestPruneEmpty()
                },
                shape = HyloShapeTokens.Full,
                colors = filterPillColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = false,
                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                label = {
                    Text(
                        text = stringResource(R.string.chat_hub_clean_count, emptySessionsCount),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.testTag(ChatTestTags.CHATS_PRUNE_EMPTY_CHIP),
            )
        }
    }
}

@Composable
internal fun ChatsAttentionStrip(
    items: List<AttentionSessionItem>,
    onOpenAttentionItem: (AttentionSessionItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasHighRisk = items.any { it.isHighRisk }
    val containerColor = if (hasHighRisk) colorScheme.errorContainer else colorScheme.tertiaryContainer
    val contentColor = if (hasHighRisk) colorScheme.onErrorContainer else colorScheme.onTertiaryContainer
    val borderColor = if (hasHighRisk) colorScheme.error.copy(alpha = 0.55f) else colorScheme.outlineVariant

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(ChatTestTags.CHATS_ATTENTION_STRIP),
        shape = HyloShapeTokens.LargeIncreased,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.chat_hub_needs_attention_count, items.size),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    modifier = Modifier.weight(1f),
                )
            }
            for (item in items) {
                Surface(
                    onClick = { onOpenAttentionItem(item) },
                    shape = HyloShapeTokens.Medium,
                    color = colorScheme.surface.copy(alpha = 0.72f),
                    contentColor = colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${ChatTestTags.CHATS_ATTENTION_ITEM_PREFIX}${item.requestId}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = if (item.isHighRisk) colorScheme.error else colorScheme.primary,
                            contentColor = if (item.isHighRisk) colorScheme.onError else colorScheme.onPrimary,
                        ) {
                            Text(
                                text = item.badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.summary,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatsSelectionHeaderBar(
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onExitSelectionMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        shape = HyloShapeTokens.Full,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_hub_selected_count, selectedCount),
                style = MaterialTheme.typography.titleSmallEmphasized,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onSelectAll,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SelectAll,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(4.dp))
                Text(stringResource(R.string.chat_hub_all), style = MaterialTheme.typography.labelLargeEmphasized)
            }
            IconButton(
                onClick = onExitSelectionMode,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(ChatTestTags.CHATS_BATCH_CANCEL_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.chat_hub_cancel_multi_select_cd),
                )
            }
        }
    }
}

@Composable
private fun ChatsBatchSelectionBar(
    selectedCount: Int,
    showArchivedSessions: Boolean,
    isBusy: Boolean,
    onRequestOrganize: () -> Unit,
    onArchiveOrRestore: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHATS_SELECTION_BAR),
        shape = HyloShapeTokens.ExtraLarge,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = onRequestOrganize,
                enabled = selectedCount > 0 && !isBusy,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_BATCH_ORGANIZE_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = stringResource(R.string.chat_hub_organize_selected_cd),
                    modifier = Modifier.size(18.dp),
                )
            }
            FilledTonalButton(
                onClick = onArchiveOrRestore,
                enabled = selectedCount > 0 && !isBusy,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_BATCH_ARCHIVE_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Archive,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(
                        if (showArchivedSessions) R.string.chat_hub_restore_count else R.string.chat_hub_archive_count,
                        selectedCount,
                    ),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
            Button(
                onClick = onRequestDelete,
                enabled = selectedCount > 0 && !isBusy,
                shape = HyloShapeTokens.Full,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.errorContainer,
                    contentColor = colorScheme.onErrorContainer,
                ),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_BATCH_DELETE_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.chat_hub_delete_count, selectedCount),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

@Composable
private fun TeammatesQuickStrip(
    teammates: List<TeammateChipState>,
    openingProfileName: String?,
    onOpenTeammate: (AgentProfileEntity) -> Unit,
    onStartNewChatWithProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val activeProfileName = teammates.firstOrNull { it.isActiveProfile }?.profile?.profileName
    LaunchedEffect(activeProfileName) {
        if (activeProfileName != null && teammates.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.chat_hub_teammates_heading),
            style = MaterialTheme.typography.labelSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                .semantics { heading() },
        )
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ChatTestTags.CHATS_TEAMMATES_STRIP),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            items(
                items = teammates,
                key = { "teammate_${it.profile.profileName}" },
                contentType = { "teammate_chip" },
            ) { teammate ->
                TeammateQuickChip(
                    teammate = teammate,
                    isOpening = openingProfileName == teammate.profile.profileName,
                    onClick = { onOpenTeammate(teammate.profile) },
                    onLongClick = { onStartNewChatWithProfile(teammate.profile.profileName) },
                )
            }
        }
    }
}

@Composable
private fun TeammateQuickChip(
    teammate: TeammateChipState,
    isOpening: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val profile = teammate.profile
    val (avatarContainer, avatarContent) = rememberAgentAvatarColors(seedColorArgb = profile.seedColorArgb)
    val haptics = rememberHyloHaptics()
    val containerColor = if (teammate.isActiveProfile) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainerHigh
    }
    val contentColor = if (teammate.isActiveProfile) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurface
    }
    val borderWidth = if (teammate.isActiveProfile) 1.5.dp else 1.dp
    val borderColor = when {
        teammate.pendingAttentionCount > 0 -> colorScheme.error.copy(alpha = 0.75f)
        teammate.isActiveProfile -> colorScheme.primary
        else -> colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    val profileDisplayName = profile.displayLabel()
    val a11ySummary = buildString {
        append("Open DM with $profileDisplayName")
        if (teammate.isRunning) append(", active")
        if (teammate.pendingAttentionCount > 0) {
            append(", ${teammate.pendingAttentionCount} pending alert")
        }
        if (teammate.unreadInboxCount > 0) {
            append(", ${teammate.unreadInboxCount} unread routine update")
        }
    }

    Surface(
        shape = HyloShapeTokens.Full,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(borderWidth, borderColor),
        modifier = Modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clip(HyloShapeTokens.Full)
            .combinedClickable(
                role = Role.Button,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onClick()
                },
                onLongClick = {
                    haptics(HyloHapticEvent.TICK)
                    onLongClick()
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = a11ySummary
                customActions = listOf(
                    CustomAccessibilityAction("Open DM") {
                        onClick()
                        true
                    },
                    CustomAccessibilityAction("Start new chat with $profileDisplayName") {
                        onLongClick()
                        true
                    },
                )
            }
            .testTag("${ChatTestTags.CHATS_TEAMMATE_CHIP_PREFIX}${profile.profileName}"),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AgentPolygonAvatar(
                shapeId = AgentShapeId.fromIdOrDefault(profile.shapeId),
                contentDescription = null,
                monogram = profileDisplayName.take(1).uppercase(),
                active = teammate.isRunning,
                visualSize = 28.dp,
                containerColor = avatarContainer,
                contentColor = avatarContent,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = profileDisplayName,
                style = if (teammate.isActiveProfile) {
                    MaterialTheme.typography.labelLargeEmphasized
                } else {
                    MaterialTheme.typography.labelLarge
                },
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 128.dp),
            )
            if (teammate.isActiveProfile && !isOpening) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (isOpening) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(16.dp),
                    contentDescription = stringResource(R.string.chat_hub_opening_teammate_cd, profileDisplayName),
                )
            } else if (teammate.totalBadgeCount > 0) {
                val badgeBg = if (teammate.pendingAttentionCount > 0) {
                    colorScheme.error
                } else {
                    colorScheme.primary
                }
                val badgeFg = if (teammate.pendingAttentionCount > 0) {
                    colorScheme.onError
                } else {
                    colorScheme.onPrimary
                }
                Surface(
                    shape = CircleShape,
                    color = badgeBg,
                    contentColor = badgeFg,
                ) {
                    Text(
                        text = if (teammate.totalBadgeCount > 9) {
                            stringResource(R.string.chat_hub_badge_overflow)
                        } else {
                            teammate.totalBadgeCount.toString()
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PinnedSessionChip(
    session: SessionSummaryEntity,
    shapeId: AgentShapeId,
    seedColorArgb: Int?,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val (avatarContainer, avatarContent) = rememberAgentAvatarColors(seedColorArgb = seedColorArgb)
    val titleText = session.title.ifBlank { "New chat" }
    val metaText = session.gitBranch?.takeIf { it.isNotBlank() }
        ?: formatRelativeTime(session.lastActiveAtEpochMs)

    Surface(
        onClick = onClick,
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .widthIn(min = 148.dp, max = 216.dp)
            .heightIn(min = 56.dp)
            .testTag("${ChatTestTags.CHATS_PINNED_CHIP_PREFIX}${session.sessionId}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AgentPolygonAvatar(
                shapeId = shapeId,
                contentDescription = null,
                monogram = session.profileName.take(1).uppercase(),
                active = session.isRunning,
                visualSize = 24.dp,
                containerColor = avatarContainer,
                contentColor = avatarContent,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (session.isRunning) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colorScheme.tertiary),
                )
            }
        }
    }
}

@Composable
private fun SwipeableUnsegmentedSessionRow(
    session: SessionSummaryEntity,
    shapeId: AgentShapeId,
    seedColorArgb: Int?,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isBatchChecked: Boolean,
    searchSnippet: String?,
    folderName: String?,
    tagNames: List<String>,
    baseBackgroundColor: Color,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onArchive: () -> Unit,
    onRequestOrganize: () -> Unit,
    onRequestRename: () -> Unit,
    onRequestDelete: () -> Unit,
    onEnterSelectionMode: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val coroutineScope = rememberCoroutineScope()
    val spotlightKey = "session_${session.profileName}_${session.sessionId}"
    var contextMenuOpen by remember { mutableStateOf(false) }
    var thresholdHapticFired by remember { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        initialValue = SwipeToDismissBoxValue.Settled,
        positionalThreshold = { totalDistance -> totalDistance * 0.35f },
    )

    val progress = dismissState.progress
    val targetValue = dismissState.targetValue
    LaunchedEffect(targetValue, progress >= 0.35f) {
        if (targetValue != SwipeToDismissBoxValue.Settled && progress >= 0.35f) {
            if (!thresholdHapticFired) {
                thresholdHapticFired = true
                haptics(HyloHapticEvent.GESTURE_THRESHOLD)
            }
        } else if (targetValue == SwipeToDismissBoxValue.Settled) {
            thresholdHapticFired = false
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = !isSelectionMode,
            enableDismissFromEndToStart = !isSelectionMode,
            onDismiss = { direction ->
                when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> onTogglePin()
                    SwipeToDismissBoxValue.EndToStart -> onArchive()
                    SwipeToDismissBoxValue.Settled -> Unit
                }
                if (direction != SwipeToDismissBoxValue.Settled) {
                    coroutineScope.launch {
                        dismissState.reset()
                    }
                }
            },
            modifier = Modifier.hyloSpotlightDim(spotlightKey),
            backgroundContent = {
                val direction = dismissState.dismissDirection
                val isPinSwipe = direction == SwipeToDismissBoxValue.StartToEnd
                val isArchiveSwipe = direction == SwipeToDismissBoxValue.EndToStart
                val trackColor = when {
                    isPinSwipe -> MaterialTheme.colorScheme.primaryContainer
                    isArchiveSwipe -> MaterialTheme.colorScheme.secondaryContainer
                    else -> Color.Transparent
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(HyloShapeTokens.Large)
                        .background(trackColor)
                        .padding(horizontal = 16.dp),
                    contentAlignment = if (isPinSwipe) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    if (isPinSwipe) {
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(
                                        if (session.isPinned) R.string.chat_hub_unpin else R.string.chat_hub_pin,
                                    ),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            }
                        }
                    } else if (isArchiveSwipe) {
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Archive,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(
                                        if (session.isArchived) R.string.chat_hub_unarchive else R.string.chat_hub_archive,
                                    ),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            }
                        }
                    }
                }
            },
        ) {
            UnsegmentedSessionRowContent(
                session = session,
                shapeId = shapeId,
                seedColorArgb = seedColorArgb,
                isSelected = isSelected,
                isSelectionMode = isSelectionMode,
                isBatchChecked = isBatchChecked,
                searchSnippet = searchSnippet,
                folderName = folderName,
                tagNames = tagNames,
                baseBackgroundColor = baseBackgroundColor,
                onClick = onClick,
                onLongClick = {
                    if (!isSelectionMode) {
                        haptics(HyloHapticEvent.LONG_PRESS)
                        contextMenuOpen = true
                    } else {
                        onClick()
                    }
                },
                onTogglePin = onTogglePin,
                onRequestOrganize = onRequestOrganize,
                onRequestRename = onRequestRename,
                onArchive = onArchive,
                onRequestDelete = onRequestDelete,
            )
        }

        val menuTitle = session.title.ifBlank { "New chat" }
        val menuSubtitle = buildString {
            append(stringResource(R.string.chat_hub_profile_handle, session.profileName))
            if (session.messageCount > 0) {
                append(" · ")
                append(
                    pluralStringResource(
                        R.plurals.chat_hub_message_count,
                        session.messageCount,
                        session.messageCount,
                    ),
                )
            }
        }
        HyloCenteredSegmentedMenu(
            expanded = contextMenuOpen,
            onDismissRequest = { contextMenuOpen = false },
            title = menuTitle,
            subtitle = menuSubtitle,
            spotlightKey = spotlightKey,
            modifier = Modifier.testTag(ChatTestTags.CHATS_SESSION_CONTEXT_MENU),
        ) {
            HyloSegmentedMenuItem(
                text = if (session.isPinned) "Unpin" else "Pin",
                icon = Icons.Rounded.PushPin,
                onClick = {
                    contextMenuOpen = false
                    onTogglePin()
                },
            )
            HyloSegmentedMenuItem(
                text = "Folder & tags",
                icon = Icons.Rounded.FolderOpen,
                onClick = {
                    contextMenuOpen = false
                    onRequestOrganize()
                },
            )
            HyloSegmentedMenuItem(
                text = "Rename",
                icon = Icons.Rounded.Edit,
                onClick = {
                    contextMenuOpen = false
                    onRequestRename()
                },
            )
            HyloSegmentedMenuItem(
                text = if (session.isArchived) "Unarchive" else "Archive",
                icon = Icons.Rounded.Archive,
                onClick = {
                    contextMenuOpen = false
                    onArchive()
                },
            )
            HyloSegmentedMenuItem(
                text = "Select multiple",
                icon = Icons.Rounded.Checklist,
                onClick = {
                    contextMenuOpen = false
                    onEnterSelectionMode()
                },
            )
            HyloSegmentedMenuItem(
                text = "Delete",
                icon = Icons.Rounded.DeleteOutline,
                isDestructive = true,
                onClick = {
                    contextMenuOpen = false
                    onRequestDelete()
                },
            )
        }
    }
}

@Composable
private fun UnsegmentedSessionRowContent(
    session: SessionSummaryEntity,
    shapeId: AgentShapeId,
    seedColorArgb: Int?,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isBatchChecked: Boolean,
    searchSnippet: String?,
    folderName: String?,
    tagNames: List<String>,
    baseBackgroundColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRequestOrganize: () -> Unit,
    onRequestRename: () -> Unit,
    onArchive: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val (rowAvatarContainer, rowAvatarContent) = rememberAgentAvatarColors(seedColorArgb = seedColorArgb)
    val rowBackground = when {
        isSelectionMode && isBatchChecked -> colorScheme.secondaryContainer.copy(alpha = 0.45f)
        isSelected -> colorScheme.primaryContainer.copy(alpha = 0.28f)
        else -> baseBackgroundColor
    }
    val calmerMotion = LocalHyloCalmerMotion.current
    val pulseAlpha = if (session.isRunning && !calmerMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "live_session_pulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "live_session_pulse_alpha",
        )
        animated
    } else {
        1f
    }

    val rowInteractionModifier = if (isSelectionMode) {
        Modifier.toggleable(
            value = isBatchChecked,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .then(rowInteractionModifier)
            .semantics {
                if (!isSelectionMode) {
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
                            onArchive()
                            true
                        },
                        CustomAccessibilityAction("Delete") {
                            onRequestDelete()
                            true
                        },
                    )
                }
            }
            .testTag("${ChatTestTags.CHATS_SESSION_ROW_PREFIX}${session.sessionId}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 68.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Leading 40.dp slot: Checkbox in batch selection mode, else AgentPolygonAvatar (`W2-D3`)
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelectionMode) {
                    Checkbox(
                        checked = isBatchChecked,
                        onCheckedChange = null,
                    )
                } else {
                    AgentPolygonAvatar(
                        shapeId = shapeId,
                        contentDescription = null,
                        monogram = session.profileName.take(1).uppercase(),
                        active = session.isRunning,
                        morphOnActive = true,
                        visualSize = 36.dp,
                        containerColor = rowAvatarContainer,
                        contentColor = rowAvatarContent,
                        modifier = Modifier.size(40.dp),
                    )
                    if (session.isRunning) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(rowBackground),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .graphicsLayer { alpha = pulseAlpha }
                                    .clip(CircleShape)
                                    .background(colorScheme.tertiary),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val newChatFallback = stringResource(R.string.chat_hub_new_chat_fallback)
                    Text(
                        text = session.title.ifBlank { newChatFallback },
                        style = if (session.isRunning || isSelected) {
                            MaterialTheme.typography.titleMediumEmphasized
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    if (session.isRunning) {
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = colorScheme.tertiaryContainer,
                            contentColor = colorScheme.onTertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.chat_hub_live_badge),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    } else {
                        Text(
                            text = formatRelativeTime(session.lastActiveAtEpochMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!searchSnippet.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.chat_hub_match_snippet, searchSnippet),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("${ChatTestTags.CHATS_SEARCH_SNIPPET_PREFIX}${session.sessionId}"),
                    )
                } else {
                    val noMessagesYet = stringResource(R.string.chat_hub_no_messages_yet)
                    val previewLine = session.preview
                        .ifBlank { session.lastReply }
                        .ifBlank { noMessagesYet }
                    Text(
                        text = previewLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                        text = stringResource(R.string.chat_hub_profile_handle, session.profileName),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.chat_hub_message_count,
                            session.messageCount,
                            session.messageCount,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = colorScheme.onSurfaceVariant,
                    )
                    val branch = session.gitBranch?.takeIf { it.isNotBlank() }
                    if (branch != null) {
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = branch,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                SessionOrganizationBadges(
                    folderName = folderName,
                    tagNames = tagNames,
                    projectName = session.projectName,
                )
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = colorScheme.outlineVariant.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 68.dp),
        )
    }
}

@Composable
private fun ChatsEmptyRosterStage(
    uiState: ChatsHubUiState,
    isBotDrillDown: Boolean,
    onOpenAgentSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val (emptyAvatarContainer, emptyAvatarContent) = rememberAgentAvatarColors(
            seedColorArgb = resolveProfileSeedColor(uiState.activeProfileName, uiState.profiles),
        )
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AgentPolygonAvatar(
                shapeId = uiState.activeAgentShapeId,
                contentDescription = stringResource(R.string.chat_hub_agent_emblem_cd, uiState.activeAgentDisplayName),
                visualSize = 68.dp,
                active = false,
                morphOnActive = false,
                monogram = uiState.activeAgentDisplayName.take(1).uppercase(),
                containerColor = emptyAvatarContainer,
                contentColor = emptyAvatarContent,
            )

            if (uiState.searchQuery.isNotBlank()) {
                Text(
                    text = stringResource(R.string.chat_hub_no_matching_sessions_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.chat_hub_no_matching_sessions_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else if (isBotDrillDown) {
                val botLabel = uiState.focusedBotDisplayName ?: uiState.focusedBotProfile.orEmpty()
                Text(
                    text = stringResource(R.string.chat_hub_no_sessions_with_bot_title, botLabel),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.chat_hub_no_sessions_with_bot_body, botLabel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = stringResource(R.string.chat_hub_ready_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(
                        R.string.chat_hub_ready_body,
                        uiState.activeAgentDisplayName,
                        uiState.activeProfileName,
                        uiState.machineDisplayName,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                FilledTonalButton(
                    onClick = onOpenAgentSwitcher,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                    shape = HyloShapeTokens.Full,
                ) {
                    Text(
                        text = stringResource(R.string.chat_hub_switch_agent),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@Composable
internal fun RenameSessionDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftTitle by rememberSaveable(initialTitle) { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.chat_hub_rename_thread_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            OutlinedTextField(
                value = draftTitle,
                onValueChange = { draftTitle = it },
                singleLine = true,
                label = { Text(stringResource(R.string.chat_hub_session_title_label)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val trimmed = draftTitle.trim()
                        if (trimmed.isNotEmpty()) {
                            onConfirm(trimmed)
                        }
                    },
                ),
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_RENAME_INPUT),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(draftTitle) },
                enabled = draftTitle.trim().isNotEmpty(),
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_RENAME_CONFIRM_BUTTON),
            ) {
                Text(
                    text = stringResource(R.string.chat_hub_save),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun DeleteSessionConfirmDialog(
    sessionTitle: String,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.chat_hub_delete_session_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.chat_hub_delete_session_body, sessionTitle),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHATS_DELETE_CONFIRM_BUTTON),
            ) {
                Text(
                    text = stringResource(R.string.action_delete),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

private fun resolveProfileShape(
    profileName: String,
    profiles: List<AgentProfileEntity>,
): AgentShapeId {
    val found = profiles.firstOrNull { it.profileName == profileName }
    return AgentShapeId.fromIdOrDefault(
        found?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(profileName),
    )
}

private fun resolveProfileSeedColor(
    profileName: String,
    profiles: List<AgentProfileEntity>,
): Int? = profiles.firstOrNull { it.profileName == profileName }?.seedColorArgb

/**
 * Unified agent avatar color strategy (C3): every avatar surface (shell top bar, agent switcher,
 * active chat top bar, chats hub) derives `primary`/`onPrimary` from the profile seed through
 * `HyloPaletteEngine`, falling back to the Material primary container pair.
 */
@Composable
internal fun rememberAgentAvatarColors(
    seedColorArgb: Int?,
    fallbackContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    fallbackContent: Color = MaterialTheme.colorScheme.onPrimaryContainer,
): Pair<Color, Color> {
    if (seedColorArgb == null) return fallbackContainer to fallbackContent
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val scheme = remember(seedColorArgb, isDark) {
        HyloPaletteEngine.buildColorScheme(
            seed = Color(seedColorArgb),
            darkTheme = isDark,
            amoledBlack = false,
        )
    }
    return scheme.primary to scheme.onPrimary
}

internal fun formatRelativeTime(
    epochMs: Long,
    nowMs: Long = System.currentTimeMillis(),
): String {
    if (epochMs <= 0L) return "now"
    val diffSec = ((nowMs - epochMs) / 1_000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "now"
        diffSec < 3_600L -> "${diffSec / 60L}m"
        diffSec < 86_400L -> "${diffSec / 3_600L}h"
        diffSec < 604_800L -> "${diffSec / 86_400L}d"
        else -> "${diffSec / 604_800L}w"
    }
}
