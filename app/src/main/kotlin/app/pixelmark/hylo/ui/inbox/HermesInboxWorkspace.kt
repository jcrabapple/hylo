@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.inbox

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemListRow
import app.pixelmark.hylo.core.database.entity.InboxListItem
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.prefs.InboxSortOrder
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloPullToRefreshBox
import app.pixelmark.hylo.core.designsystem.component.HyloRichSegmentedCard
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.ui.routines.GatewayInboxEntry
import app.pixelmark.hylo.ui.routines.GatewayInboxFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

object InboxWorkspaceTestTags {
    const val WORKSPACE_ROOT = "inbox_workspace_root"
    const val LANE_PREFIX = "inbox_lane_"
    const val SEARCH_INPUT = "inbox_search_input"
    const val FILTER_CHIP_PREFIX = "inbox_filter_chip_"
    const val ITEM_CARD_PREFIX = "inbox_item_card_"
    const val PAIR_BANNER_BUTTON = "inbox_pair_banner_button"
    const val OPEN_RULES_BUTTON = "inbox_open_rules_button"
    const val WIDE_TWO_PANE = "inbox_wide_two_pane"
    const val SNACKBAR_HOST = "inbox_snackbar_host"
    const val SYNC_ERROR_BANNER = "inbox_sync_error_banner"
    const val SYNC_ERROR_RETRY_BUTTON = "inbox_sync_error_retry_button"
    const val SYNC_ERROR_DISMISS_BUTTON = "inbox_sync_error_dismiss_button"
    const val BULK_SELECTION_DOCK = "inbox_bulk_selection_dock"
    const val GROUP_TOGGLE_PREFIX = "inbox_group_toggle_"
    const val AUTO_ARCHIVE_HEADER_CARD = "inbox_auto_archive_header_card"
}

enum class InboxWorkspaceLane(
    val wireKey: String,
    val label: String,
) {
    INBOX(wireKey = InboxItemEntity.LANE_RESULTS, label = "Inbox"),
    DIGESTS(wireKey = InboxItemEntity.LANE_DELIVERY, label = "Digests"),
    ACTIVITY(wireKey = InboxItemEntity.LANE_ACTIVITY, label = "Activity"),
}

enum class InboxWorkspaceFilter(
    val key: String,
    val label: String,
) {
    ALL(key = "all", label = "All"),
    UNREAD(key = "unread", label = "Unread"),
    ATTENTION(key = "attention", label = "Attention"),
    KANBAN(key = "kanban", label = "Kanban"),
    FILES(key = "files", label = "Files"),
    STARRED(key = "starred", label = "Starred"),
    SNOOZED(key = "snoozed", label = "Snoozed"),
    ARCHIVE(key = "archive", label = "Archive"),
    LATEST_PER_JOB(key = "latest_per_job", label = "Latest per job"),
}

@Immutable
data class HermesInboxWorkspaceState(
    val server: InboxServerEntity? = null,
    val items: List<InboxListItem> = emptyList(),
    val feedRows: List<InboxFeedRow> = emptyList(),
    val hasMoreItems: Boolean = false,
    val selectedItemId: Long? = null,
    val selectedItem: InboxItemEntity? = null,
    val isLoadingFullBody: Boolean = false,
    val isRefreshing: Boolean = false,
    val activeLane: InboxWorkspaceLane = InboxWorkspaceLane.INBOX,
    val activeFilter: InboxWorkspaceFilter = InboxWorkspaceFilter.ALL,
    val activityLatestPerJob: Boolean = true,
    val groupByJob: Boolean = true,
    val sortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    val expandedGroupIds: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val selectedRemoteIds: Set<Long> = emptySet(),
    val autoArchiveDays: Int? = null,
    val autoArchiveLocked: Boolean = false,
    val selectedDigestCategory: String? = null,
    val availableDigestCategories: List<String> = emptyList(),
    val selectedProfileFilter: String? = null,
    val availableProfiles: List<String> = emptyList(),
    val profileUnreadCounts: Map<String, Int> = emptyMap(),
    val searchQuery: String = "",
    val inboxUnreadCount: Int = 0,
    val digestsUnreadCount: Int = 0,
    val attentionCount: Int = 0,
    val isMutedAll: Boolean = false,
    val isQuietActive: Boolean = false,
    val syncError: String? = null,
    val statusMessage: String? = null,
    val canUndoLastAction: Boolean = false,
    val profiles: List<AgentProfileEntity> = emptyList(),
    val fallbackGatewayItems: List<InboxItem> = emptyList(),
    val gatewayInboxEntries: List<GatewayInboxEntry> = emptyList(),
    val gatewayInboxFilter: GatewayInboxFilter = GatewayInboxFilter.ALL,
    val gatewayInboxSearchQuery: String = "",
    val gatewayInboxSortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    val gatewayInboxGroupByJob: Boolean = true,
    val gatewayInboxExpandedGroupIds: Set<String> = emptySet(),
    val failedInboxProfiles: List<String> = emptyList(),
    val gatewayInboxStatusMessage: String? = null,
    val canUndoGatewayInboxAction: Boolean = false,
    val activeProfileName: String = "default",
    val knownCronJobs: List<CronJobItem> = emptyList(),
    val activeKanbanBoardSlug: String? = null,
    val notificationProvenanceByItemId: Map<Long, String> = emptyMap(),
)

/**
 * Stateless Material 3 Expressive Hermes Inbox workspace supporting:
 * - Unpaired mode: shared Built-in Gateway Routine Inbox with search, grouping, and 2-way archive.
 * - Paired mode: compact 48.dp status bar, tonal FTS search pill, unified One Door filter rail,
 *   toggleable `cron`-only job grouping, contextual multi-select bulk dock, 8s Undo Snackbar,
 *   and adaptive `< 840.dp` modal reader vs `>= 840.dp` 2-pane layout.
 */
@Composable
fun HermesInboxWorkspace(
    state: HermesInboxWorkspaceState,
    modifier: Modifier = Modifier,
    onSelectLane: (InboxWorkspaceLane) -> Unit = {},
    onSelectFilter: (InboxWorkspaceFilter) -> Unit = {},
    onSelectDigestCategory: (String?) -> Unit = {},
    onSelectProfileFilter: (String?) -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onRefresh: () -> Unit = {},
    onSelectItem: (InboxListItem) -> Unit = {},
    onDismissSelectedItem: () -> Unit = {},
    onToggleRead: (InboxListItem) -> Unit = {},
    onToggleStar: (InboxListItem) -> Unit = {},
    onSnoozeUntil: (InboxListItem, Double?) -> Unit = { _, _ -> },
    onToggleArchive: (InboxListItem) -> Unit = {},
    onUndoLastItemAction: () -> Unit = {},
    onDismissStatus: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onMarkAllRead: () -> Unit = {},
    onSetGroupByJob: (Boolean) -> Unit = {},
    onSetSortOrder: (InboxSortOrder) -> Unit = {},
    onToggleGroupExpanded: (String) -> Unit = {},
    onEnterSelectionMode: (Long) -> Unit = {},
    onToggleItemSelection: (Long) -> Unit = {},
    onSelectAllVisible: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onBulkSetRead: (Boolean) -> Unit = {},
    onBulkSetArchived: (Boolean) -> Unit = {},
    onBulkSnooze: (Double?) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onDiscussInChat: (InboxItemEntity) -> Unit = {},
    onExecuteAction: ((InboxItemAction) -> Unit)? = null,
    onOpenRules: () -> Unit = {},
    onOpenJobRules: ((InboxItemEntity) -> Unit)? = null,
    onOpenPairing: () -> Unit = {},
    onOpenFallbackGatewayItem: (InboxItem) -> Unit = {},
    onToggleFallbackGatewayItemRead: (InboxItem) -> Unit = {},
    onSelectGatewayFilter: ((GatewayInboxFilter) -> Unit)? = null,
    onGatewaySearchQueryChange: ((String) -> Unit)? = null,
    onToggleGatewaySortOrder: (() -> Unit)? = null,
    onToggleGatewayGroupByJob: (() -> Unit)? = null,
    onToggleGatewayGroupExpanded: ((String) -> Unit)? = null,
    onOpenGatewayEntry: ((GatewayInboxEntry) -> Unit)? = null,
    onToggleGatewayEntryRead: ((GatewayInboxEntry) -> Unit)? = null,
    onArchiveGatewayEntry: ((GatewayInboxEntry, Boolean) -> Unit)? = null,
    onUndoGatewayAction: (() -> Unit)? = null,
    onDismissGatewayStatus: (() -> Unit)? = null,
    onOpenExternalUrl: ((String) -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(InboxWorkspaceTestTags.WORKSPACE_ROOT),
    ) {
        val server = state.server
        val snackbarHostState = remember { SnackbarHostState() }
        val density = LocalDensity.current
        var measuredDockHeightPx by remember { mutableIntStateOf(0) }
        val floatingBarInset = LocalHyloFloatingBarInset.current
        var preferBuiltInGatewayInbox by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(server?.serverUrl) {
            if (server != null) {
                preferBuiltInGatewayInbox = false
            }
        }
        val showBuiltInGateway = server == null || preferBuiltInGatewayInbox
        val activeStatusMessage = if (showBuiltInGateway) {
            state.gatewayInboxStatusMessage ?: state.statusMessage
        } else {
            state.statusMessage
        }
        val activeCanUndo = if (showBuiltInGateway) {
            if (state.gatewayInboxStatusMessage != null) state.canUndoGatewayInboxAction else state.canUndoLastAction
        } else {
            state.canUndoLastAction
        }
        val latestOnUndo by rememberUpdatedState(
            if (showBuiltInGateway && state.gatewayInboxStatusMessage != null && onUndoGatewayAction != null) {
                onUndoGatewayAction
            } else {
                onUndoLastItemAction
            },
        )
        val latestOnDismissStatus by rememberUpdatedState(
            if (showBuiltInGateway && state.gatewayInboxStatusMessage != null && onDismissGatewayStatus != null) {
                onDismissGatewayStatus
            } else {
                onDismissStatus
            },
        )
        val undoLabel = stringResource(R.string.inbox_action_undo)
        LaunchedEffect(activeStatusMessage, activeCanUndo) {
            val message = activeStatusMessage?.takeIf { it.isNotBlank() }
            if (message == null) {
                snackbarHostState.currentSnackbarData?.dismiss()
            } else {
                val timerJob = if (activeCanUndo) {
                    launch {
                        delay(8_000L)
                        snackbarHostState.currentSnackbarData?.dismiss()
                    }
                } else {
                    null
                }
                try {
                    val result = snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel = if (activeCanUndo) undoLabel else null,
                        withDismissAction = !activeCanUndo,
                        duration = if (activeCanUndo) SnackbarDuration.Indefinite else SnackbarDuration.Short,
                    )
                    when (result) {
                        SnackbarResult.ActionPerformed -> latestOnUndo()
                        SnackbarResult.Dismissed -> latestOnDismissStatus()
                    }
                } finally {
                    timerJob?.cancel()
                }
            }
        }

        val dockInsetDp: Dp = if (!showBuiltInGateway && state.isSelectionMode && measuredDockHeightPx > 0) {
            with(density) { measuredDockHeightPx.toDp() } + 12.dp
        } else {
            0.dp
        }

        if (showBuiltInGateway) {
            BuiltInGatewayInboxPane(
                fallbackGatewayItems = state.fallbackGatewayItems,
                activeProfileName = state.activeProfileName,
                activeKanbanBoardSlug = state.activeKanbanBoardSlug,
                isRefreshing = state.isRefreshing,
                pairedServer = server,
                entries = state.gatewayInboxEntries,
                filter = state.gatewayInboxFilter,
                searchQuery = state.gatewayInboxSearchQuery,
                sortOrder = state.gatewayInboxSortOrder,
                groupByJob = state.gatewayInboxGroupByJob,
                expandedGroupIds = state.gatewayInboxExpandedGroupIds,
                failedProfiles = state.failedInboxProfiles,
                statusMessage = state.gatewayInboxStatusMessage,
                canUndoAction = state.canUndoGatewayInboxAction,
                showInternalSnackbar = false,
                onRefresh = onRefresh,
                onOpenPairing = onOpenPairing,
                onSwitchToPairedServer = { preferBuiltInGatewayInbox = false },
                onOpenFallbackGatewayItem = onOpenFallbackGatewayItem,
                onToggleFallbackGatewayItemRead = onToggleFallbackGatewayItemRead,
                onExecuteAction = onExecuteAction,
                onSelectFilter = onSelectGatewayFilter,
                onSearchQueryChange = onGatewaySearchQueryChange,
                onToggleSortOrder = onToggleGatewaySortOrder,
                onToggleGroupByJob = onToggleGatewayGroupByJob,
                onToggleGroupExpanded = onToggleGatewayGroupExpanded,
                onOpenEntry = onOpenGatewayEntry,
                onToggleEntryRead = onToggleGatewayEntryRead,
                onArchiveEntry = onArchiveGatewayEntry,
                onUndoAction = onUndoGatewayAction,
                onDismissStatus = onDismissGatewayStatus,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PairedHermesInboxPane(
                server = server,
                state = state,
                dockBottomPadding = if (state.isSelectionMode && measuredDockHeightPx > 0) {
                    with(density) { measuredDockHeightPx.toDp() } + 24.dp
                } else {
                    0.dp
                },
                onSelectLane = onSelectLane,
                onSelectFilter = onSelectFilter,
                onSelectDigestCategory = onSelectDigestCategory,
                onSelectProfileFilter = onSelectProfileFilter,
                onSearchQueryChange = onSearchQueryChange,
                onRefresh = onRefresh,
                onDismissError = onDismissError,
                onSelectItem = onSelectItem,
                onDismissSelectedItem = onDismissSelectedItem,
                onToggleRead = onToggleRead,
                onToggleStar = onToggleStar,
                onSnoozeUntil = onSnoozeUntil,
                onToggleArchive = onToggleArchive,
                onMarkAllRead = onMarkAllRead,
                onSetGroupByJob = onSetGroupByJob,
                onSetSortOrder = onSetSortOrder,
                onToggleGroupExpanded = onToggleGroupExpanded,
                onEnterSelectionMode = onEnterSelectionMode,
                onToggleItemSelection = onToggleItemSelection,
                onBulkSetRead = onBulkSetRead,
                onBulkSetArchived = onBulkSetArchived,
                onBulkSnooze = onBulkSnooze,
                onLoadMore = onLoadMore,
                onSelectAllVisible = onSelectAllVisible,
                onClearSelection = onClearSelection,
                onDockHeightChanged = { measuredDockHeightPx = it },
                onDiscussInChat = onDiscussInChat,
                onExecuteAction = onExecuteAction,
                onOpenRules = onOpenRules,
                onOpenJobRules = onOpenJobRules,
                onOpenPairing = onOpenPairing,
                onSwitchToBuiltInGatewayInbox = { preferBuiltInGatewayInbox = true },
                onOpenExternalUrl = onOpenExternalUrl,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val isCompactReaderOpen = !showBuiltInGateway && state.selectedItemId != null
        val readerDockInsetDp: Dp = if (isCompactReaderOpen) 76.dp else 0.dp
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = floatingBarInset + dockInsetDp + readerDockInsetDp)
                .testTag(InboxWorkspaceTestTags.SNACKBAR_HOST),
        )
    }
}

// ── Paired State ─────────────────────────────────────────────────────────────────────────────────

@Composable
private fun PairedHermesInboxPane(
    server: InboxServerEntity,
    state: HermesInboxWorkspaceState,
    dockBottomPadding: Dp,
    onSelectLane: (InboxWorkspaceLane) -> Unit,
    onSelectFilter: (InboxWorkspaceFilter) -> Unit,
    onSelectDigestCategory: (String?) -> Unit,
    onSelectProfileFilter: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit,
    onSelectItem: (InboxListItem) -> Unit,
    onDismissSelectedItem: () -> Unit,
    onToggleRead: (InboxListItem) -> Unit,
    onToggleStar: (InboxListItem) -> Unit,
    onSnoozeUntil: (InboxListItem, Double?) -> Unit,
    onToggleArchive: (InboxListItem) -> Unit,
    onMarkAllRead: () -> Unit,
    onSetGroupByJob: (Boolean) -> Unit,
    onSetSortOrder: (InboxSortOrder) -> Unit,
    onToggleGroupExpanded: (String) -> Unit,
    onEnterSelectionMode: (Long) -> Unit,
    onToggleItemSelection: (Long) -> Unit,
    onBulkSetRead: (Boolean) -> Unit,
    onBulkSetArchived: (Boolean) -> Unit,
    onBulkSnooze: (Double?) -> Unit,
    onLoadMore: () -> Unit,
    onSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onDockHeightChanged: (Int) -> Unit,
    onDiscussInChat: (InboxItemEntity) -> Unit,
    onExecuteAction: ((InboxItemAction) -> Unit)?,
    onOpenRules: () -> Unit,
    onOpenJobRules: ((InboxItemEntity) -> Unit)?,
    onOpenPairing: () -> Unit,
    onSwitchToBuiltInGatewayInbox: () -> Unit,
    onOpenExternalUrl: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val floatingBarInset = LocalHyloFloatingBarInset.current
    val explicitSelectedItem: InboxItemEntity? = remember(state.selectedItem, state.selectedItemId, state.items) {
        state.selectedItem ?: state.selectedItemId?.let { id ->
            state.items.firstOrNull { it.remoteId == id }?.toReaderPlaceholderEntity()
        }
    }

    if (state.isSelectionMode) {
        BackHandler(onBack = onClearSelection)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideMode = maxWidth >= 840.dp
        val firstItem = state.items.firstOrNull()
        LaunchedEffect(isWideMode, state.selectedItemId, firstItem?.remoteId) {
            if (isWideMode && state.selectedItemId == null && firstItem != null) {
                onSelectItem(firstItem)
            }
        }
        val activeReaderItem: InboxItemEntity? = if (isWideMode) {
            explicitSelectedItem ?: firstItem?.toReaderPlaceholderEntity()
        } else {
            explicitSelectedItem
        }

        val listPaneContent: @Composable (Modifier) -> Unit = { paneModifier ->
            Box(modifier = paneModifier) {
                InboxListPane(
                    server = server,
                    state = state,
                    dockBottomPadding = dockBottomPadding,
                    selectedRemoteId = if (isWideMode) activeReaderItem?.remoteId else explicitSelectedItem?.remoteId,
                    onSelectLane = onSelectLane,
                    onSelectFilter = onSelectFilter,
                    onSelectDigestCategory = onSelectDigestCategory,
                    onSelectProfileFilter = onSelectProfileFilter,
                    onSearchQueryChange = onSearchQueryChange,
                    onRefresh = onRefresh,
                    onDismissError = onDismissError,
                    onSelectItem = onSelectItem,
                    onToggleRead = onToggleRead,
                    onToggleArchive = onToggleArchive,
                    onSnoozeUntil = onSnoozeUntil,
                    onMarkAllRead = onMarkAllRead,
                    onSetGroupByJob = onSetGroupByJob,
                    onSetSortOrder = onSetSortOrder,
                    onToggleGroupExpanded = onToggleGroupExpanded,
                    onEnterSelectionMode = onEnterSelectionMode,
                    onToggleItemSelection = onToggleItemSelection,
                    onLoadMore = onLoadMore,
                    onExecuteAction = onExecuteAction,
                    onOpenRules = onOpenRules,
                    onOpenPairing = onOpenPairing,
                    onSwitchToBuiltInGatewayInbox = onSwitchToBuiltInGatewayInbox,
                    modifier = Modifier.fillMaxSize(),
                )
                if (state.isSelectionMode) {
                    val allVisibleCount = remember(state.feedRows, state.items) {
                        if (state.feedRows.isNotEmpty()) {
                            state.feedRows.sumOf { row ->
                                when (row) {
                                    is InboxFeedRow.Single -> 1
                                    is InboxFeedRow.JobGroup -> row.allItems.size
                                }
                            }
                        } else {
                            state.items.size
                        }
                    }
                    InboxBulkSelectionDock(
                        selectedCount = state.selectedRemoteIds.size,
                        allSelected = allVisibleCount > 0 && state.selectedRemoteIds.size >= allVisibleCount,
                        isArchiveView = state.activeFilter == InboxWorkspaceFilter.ARCHIVE,
                        onSelectAllOrClear = {
                            if (allVisibleCount > 0 && state.selectedRemoteIds.size >= allVisibleCount) {
                                onClearSelection()
                            } else {
                                onSelectAllVisible()
                            }
                        },
                        onMarkRead = { onBulkSetRead(true) },
                        onMarkUnread = { onBulkSetRead(false) },
                        onSnoozeUntil = onBulkSnooze,
                        onArchiveOrRestore = {
                            onBulkSetArchived(state.activeFilter != InboxWorkspaceFilter.ARCHIVE)
                        },
                        onClose = onClearSelection,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .padding(bottom = floatingBarInset)
                            .onSizeChanged { size -> onDockHeightChanged(size.height) },
                    )
                }
            }
        }

        if (!isWideMode) {
            if (activeReaderItem != null) {
                val readerActions = remember(
                    activeReaderItem,
                    state.knownCronJobs,
                    state.activeKanbanBoardSlug,
                    onExecuteAction,
                ) {
                    if (onExecuteAction != null) {
                        InboxItemActionResolver.resolve(
                            item = activeReaderItem,
                            knownCronJobs = state.knownCronJobs,
                            activeBoardSlug = state.activeKanbanBoardSlug,
                        )
                    } else {
                        emptyList()
                    }
                }
                BackHandler(onBack = onDismissSelectedItem)
                InboxItemReaderScreen(
                    item = activeReaderItem,
                    showBackButton = true,
                    isLoadingFullBody = state.isLoadingFullBody,
                    notificationProvenance = state.notificationProvenanceByItemId[activeReaderItem.remoteId],
                    profiles = state.profiles,
                    onBack = onDismissSelectedItem,
                    onToggleStar = onToggleStar,
                    onSnoozeUntil = onSnoozeUntil,
                    onToggleArchive = onToggleArchive,
                    onToggleRead = onToggleRead,
                    onDiscussInChat = onDiscussInChat,
                    directActions = readerActions,
                    onExecuteAction = onExecuteAction,
                    onOpenJobRules = onOpenJobRules,
                    onOpenExternalUrl = onOpenExternalUrl,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                listPaneContent(Modifier.fillMaxSize())
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(InboxWorkspaceTestTags.WIDE_TWO_PANE),
            ) {
                listPaneContent(
                    Modifier
                        .width(380.dp)
                        .fillMaxHeight(),
                )
                VerticalDivider(
                    thickness = 1.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    if (activeReaderItem != null) {
                        val readerActions = remember(
                            activeReaderItem,
                            state.knownCronJobs,
                            state.activeKanbanBoardSlug,
                            onExecuteAction,
                        ) {
                            if (onExecuteAction != null) {
                                InboxItemActionResolver.resolve(
                                    item = activeReaderItem,
                                    knownCronJobs = state.knownCronJobs,
                                    activeBoardSlug = state.activeKanbanBoardSlug,
                                )
                            } else {
                                emptyList()
                            }
                        }
                        InboxItemReaderScreen(
                            item = activeReaderItem,
                            showBackButton = false,
                            isLoadingFullBody = state.isLoadingFullBody,
                            notificationProvenance = state.notificationProvenanceByItemId[activeReaderItem.remoteId],
                            profiles = state.profiles,
                            onToggleStar = onToggleStar,
                            onSnoozeUntil = onSnoozeUntil,
                            onToggleArchive = onToggleArchive,
                            onToggleRead = onToggleRead,
                            onDiscussInChat = onDiscussInChat,
                            directActions = readerActions,
                            onExecuteAction = onExecuteAction,
                            onOpenJobRules = onOpenJobRules,
                            onOpenExternalUrl = onOpenExternalUrl,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        InboxEmptyReaderPane(
                            activeLane = state.activeLane,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxListPane(
    server: InboxServerEntity,
    state: HermesInboxWorkspaceState,
    dockBottomPadding: Dp,
    selectedRemoteId: Long?,
    onSelectLane: (InboxWorkspaceLane) -> Unit,
    onSelectFilter: (InboxWorkspaceFilter) -> Unit,
    onSelectDigestCategory: (String?) -> Unit,
    onSelectProfileFilter: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit,
    onSelectItem: (InboxListItem) -> Unit,
    onToggleRead: (InboxListItem) -> Unit,
    onToggleArchive: (InboxListItem) -> Unit,
    onSnoozeUntil: (InboxListItem, Double?) -> Unit,
    onMarkAllRead: () -> Unit,
    onSetGroupByJob: (Boolean) -> Unit,
    onSetSortOrder: (InboxSortOrder) -> Unit,
    onToggleGroupExpanded: (String) -> Unit,
    onEnterSelectionMode: (Long) -> Unit,
    onToggleItemSelection: (Long) -> Unit,
    onLoadMore: () -> Unit,
    onExecuteAction: ((InboxItemAction) -> Unit)?,
    onOpenRules: () -> Unit,
    onOpenPairing: () -> Unit,
    onSwitchToBuiltInGatewayInbox: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    var overflowExpanded by remember { mutableStateOf(false) }
    val rawServerSyncError = server.lastSyncError?.takeIf { it.isNotBlank() }
    var dismissedServerSyncError by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(rawServerSyncError) {
        if (rawServerSyncError != dismissedServerSyncError) {
            dismissedServerSyncError = null
        }
    }

    val nowSec = System.currentTimeMillis() / 1000.0
    val muteAllUntil = server.muteAllUntilEpochSec
    val isMuted = state.isMutedAll ||
        (muteAllUntil != null && muteAllUntil > nowSec)
    val isQuiet = state.isQuietActive || server.dndHard
    val totalUnread = state.inboxUnreadCount
    val isActivityView = state.activeLane == InboxWorkspaceLane.ACTIVITY
    val visibleUnread = remember(state.items) { state.items.count { !it.read && !it.archived } }
    val hasActiveRefinements = state.searchQuery.isNotBlank() ||
        state.activeFilter != InboxWorkspaceFilter.ALL ||
        state.selectedDigestCategory != null ||
        state.selectedProfileFilter != null
    val markReadTargetCount = if (hasActiveRefinements) visibleUnread else totalUnread
    val markReadLabel = if (hasActiveRefinements) {
        stringResource(R.string.inbox_menu_mark_visible_read, markReadTargetCount)
    } else {
        stringResource(R.string.inbox_menu_mark_inbox_read, markReadTargetCount)
    }

    HyloPullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 6.dp,
                end = 16.dp,
                bottom = 12.dp + LocalHyloFloatingBarInset.current + dockBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            // Compact 48.dp Top Bar
            item(key = "inbox_top_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isActivityView) {
                        IconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onSelectLane(InboxWorkspaceLane.INBOX)
                            },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag("${InboxWorkspaceTestTags.LANE_PREFIX}INBOX"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.inbox_cd_back_to_inbox),
                                tint = colorScheme.onSurface,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (isActivityView) R.string.inbox_title_activity else R.string.inbox_title_inbox,
                                ),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!isActivityView && (isMuted || isQuiet)) {
                                Surface(
                                    shape = HyloShapeTokens.Full,
                                    color = colorScheme.tertiaryContainer,
                                    contentColor = colorScheme.onTertiaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isMuted) {
                                                Icons.Rounded.NotificationsOff
                                            } else {
                                                Icons.Rounded.NotificationsPaused
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = stringResource(
                                                if (isMuted) R.string.inbox_badge_muted else R.string.inbox_badge_quiet,
                                            ),
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        val statusText = when {
                            isActivityView -> pluralStringResource(
                                R.plurals.inbox_events_count,
                                state.items.size,
                                state.items.size,
                            )
                            state.activeFilter == InboxWorkspaceFilter.SNOOZED ->
                                stringResource(R.string.inbox_status_snoozed_count, state.items.size)
                            state.activeFilter == InboxWorkspaceFilter.ARCHIVE ->
                                stringResource(R.string.inbox_status_archived_count, state.items.size)
                            hasActiveRefinements ->
                                stringResource(R.string.inbox_status_shown_unread, state.items.size, visibleUnread)
                            else -> {
                                val base = if (totalUnread > 0) {
                                    stringResource(R.string.inbox_badge_unread_count, totalUnread)
                                } else {
                                    stringResource(R.string.inbox_status_all_caught_up)
                                }
                                if (state.attentionCount > 0) {
                                    stringResource(R.string.inbox_status_attention_suffix, base, state.attentionCount)
                                } else {
                                    base
                                }
                            }
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (!isActivityView && !hasActiveRefinements && state.attentionCount > 0) {
                                colorScheme.error
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!isActivityView) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onSelectLane(InboxWorkspaceLane.ACTIVITY)
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = colorScheme.surfaceContainerHigh,
                                    contentColor = colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag("${InboxWorkspaceTestTags.LANE_PREFIX}ACTIVITY"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = stringResource(R.string.inbox_cd_activity_history),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onOpenRules()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isMuted || isQuiet) {
                                    colorScheme.tertiaryContainer
                                } else {
                                    colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (isMuted || isQuiet) {
                                    colorScheme.onTertiaryContainer
                                } else {
                                    colorScheme.onSurface
                                },
                            ),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(InboxWorkspaceTestTags.OPEN_RULES_BUTTON),
                        ) {
                            Icon(
                                imageVector = if (isMuted) {
                                    Icons.Rounded.NotificationsOff
                                } else {
                                    Icons.Rounded.NotificationsActive
                                },
                                contentDescription = stringResource(R.string.inbox_cd_notification_rules),
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Box {
                            IconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    overflowExpanded = true
                                },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.inbox_cd_inbox_options),
                                    tint = colorScheme.onSurfaceVariant,
                                )
                            }
                            HyloSegmentedDropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false },
                            ) {
                                if (!isActivityView &&
                                    state.activeFilter != InboxWorkspaceFilter.ARCHIVE &&
                                    state.activeFilter != InboxWorkspaceFilter.SNOOZED
                                ) {
                                    HyloSegmentedMenuItem(
                                        text = markReadLabel,
                                        icon = Icons.Rounded.DoneAll,
                                        enabled = markReadTargetCount > 0,
                                        onClick = {
                                            overflowExpanded = false
                                            onMarkAllRead()
                                        },
                                    )
                                }
                                HyloSegmentedMenuItem(
                                    text = stringResource(
                                        if (state.groupByJob) {
                                            R.string.inbox_menu_group_by_job_on
                                        } else {
                                            R.string.inbox_menu_group_by_job_off
                                        },
                                    ),
                                    icon = if (state.groupByJob) Icons.Rounded.Check else Icons.Rounded.ViewAgenda,
                                    onClick = {
                                        overflowExpanded = false
                                        onSetGroupByJob(!state.groupByJob)
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(
                                        if (state.sortOrder == InboxSortOrder.NEWEST) {
                                            R.string.inbox_menu_sort_oldest_first
                                        } else {
                                            R.string.inbox_menu_sort_newest_first
                                        },
                                    ),
                                    icon = Icons.Rounded.SwapVert,
                                    onClick = {
                                        overflowExpanded = false
                                        val next = if (state.sortOrder == InboxSortOrder.NEWEST) {
                                            InboxSortOrder.OLDEST
                                        } else {
                                            InboxSortOrder.NEWEST
                                        }
                                        onSetSortOrder(next)
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.inbox_menu_sync_now),
                                    icon = Icons.Rounded.Refresh,
                                    onClick = {
                                        overflowExpanded = false
                                        onRefresh()
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.inbox_menu_notification_rules),
                                    icon = Icons.Rounded.Tune,
                                    onClick = {
                                        overflowExpanded = false
                                        onOpenRules()
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.inbox_menu_builtin_gateway),
                                    icon = Icons.Rounded.Inbox,
                                    onClick = {
                                        overflowExpanded = false
                                        onSwitchToBuiltInGatewayInbox()
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.inbox_menu_server_pairing),
                                    icon = Icons.Rounded.Link,
                                    onClick = {
                                        overflowExpanded = false
                                        onOpenPairing()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Optional inline sync error banner with Retry & Dismiss recovery
            val visibleServerSyncError = rawServerSyncError?.takeUnless { it == dismissedServerSyncError }
            val syncErr = state.syncError?.takeIf { it.isNotBlank() } ?: visibleServerSyncError
            if (syncErr != null) {
                item(key = "inbox_sync_error") {
                    Surface(
                        shape = HyloShapeTokens.Large,
                        color = colorScheme.errorContainer.copy(alpha = 0.7f),
                        contentColor = colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .testTag(InboxWorkspaceTestTags.SYNC_ERROR_BANNER),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = syncErr,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        dismissedServerSyncError = rawServerSyncError
                                        onDismissError()
                                    },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(InboxWorkspaceTestTags.SYNC_ERROR_DISMISS_BUTTON),
                                ) {
                                    Text(stringResource(R.string.inbox_action_dismiss), style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                                TextButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        dismissedServerSyncError = null
                                        onRefresh()
                                    },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(InboxWorkspaceTestTags.SYNC_ERROR_RETRY_BUTTON),
                                ) {
                                    Text(stringResource(R.string.inbox_action_retry), style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            }
                        }
                    }
                }
            }

            // Tonal BasicTextField FTS Search Pill
            item(key = "inbox_search_pill") {
                InboxSearchPill(
                    query = state.searchQuery,
                    placeholder = stringResource(
                        if (isActivityView) {
                            R.string.inbox_search_activity_placeholder
                        } else {
                            R.string.inbox_search_inbox_placeholder
                        },
                    ),
                    onQueryChange = onSearchQueryChange,
                    onClear = { onSearchQueryChange("") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 5.dp),
                )
            }

            // Single Unified Filter Rail: Lanes | Divider | Context Chips | Profiles ▾
            item(key = "inbox_unified_filter_rail") {
                InboxUnifiedFilterRail(
                    state = state,
                    onSelectLane = onSelectLane,
                    onSelectFilter = onSelectFilter,
                    onSelectDigestCategory = onSelectDigestCategory,
                    onSelectProfileFilter = onSelectProfileFilter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 7.dp),
                )
            }

            // Phase 2 Archive-header-only auto-archive status card (gated on server exposing autoArchiveDays).
            val archiveDays = state.autoArchiveDays ?: server.autoArchiveDays
            if (state.activeFilter == InboxWorkspaceFilter.ARCHIVE && archiveDays != null) {
                item(key = "inbox_auto_archive_header") {
                    Surface(
                        shape = HyloShapeTokens.Large,
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .testTag(InboxWorkspaceTestTags.AUTO_ARCHIVE_HEADER_CARD),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (archiveDays > 0) {
                                    pluralStringResource(R.plurals.inbox_auto_archive_days, archiveDays, archiveDays)
                                } else {
                                    stringResource(R.string.inbox_auto_archive_off)
                                },
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    if (state.autoArchiveLocked) {
                                        R.string.inbox_auto_archive_locked
                                    } else {
                                        R.string.inbox_auto_archive_readonly
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            val effectiveFeedRows = if (state.feedRows.isNotEmpty()) {
                state.feedRows
            } else {
                state.items.map { InboxFeedRow.Single(it) }
            }

            if (effectiveFeedRows.isEmpty()) {
                item(key = "inbox_empty") {
                    Surface(
                        shape = HyloShapeTokens.LargeIncreased,
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = when (state.activeLane) {
                                    InboxWorkspaceLane.DIGESTS -> Icons.Rounded.AutoStories
                                    InboxWorkspaceLane.ACTIVITY -> Icons.Rounded.Bolt
                                    InboxWorkspaceLane.INBOX -> Icons.Rounded.Inbox
                                },
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = if (hasActiveRefinements) {
                                    stringResource(R.string.inbox_gateway_empty_no_matches)
                                } else {
                                    stringResource(R.string.inbox_empty_lane_clear, state.activeLane.label)
                                },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(
                                    if (hasActiveRefinements) {
                                        R.string.inbox_empty_refine_hint
                                    } else {
                                        R.string.inbox_empty_pull_hint
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (hasActiveRefinements) {
                                TextButton(
                                    onClick = {
                                        onSearchQueryChange("")
                                        onSelectFilter(InboxWorkspaceFilter.ALL)
                                        onSelectDigestCategory(null)
                                        onSelectProfileFilter(null)
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(R.string.inbox_action_clear_filters))
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = effectiveFeedRows,
                    key = { _, row -> row.stableKey },
                ) { idx, row ->
                    when (row) {
                        is InboxFeedRow.Single -> {
                            val item = row.item
                            val inlineActions = remember(
                                item,
                                state.knownCronJobs,
                                state.activeKanbanBoardSlug,
                                onExecuteAction,
                            ) {
                                if (onExecuteAction == null) {
                                    emptyList()
                                } else {
                                    val resolved = InboxItemActionResolver.resolve(
                                        item = item,
                                        knownCronJobs = state.knownCronJobs,
                                        activeBoardSlug = state.activeKanbanBoardSlug,
                                    )
                                    if (InboxItemActionResolver.shouldShowInlineCardActions(item, resolved)) {
                                        resolved
                                    } else {
                                        emptyList()
                                    }
                                }
                            }
                            SwipeableInboxItemCard(
                                item = item,
                                index = idx,
                                count = effectiveFeedRows.size,
                                isSelected = if (state.isSelectionMode) {
                                    item.remoteId in state.selectedRemoteIds
                                } else {
                                    selectedRemoteId == item.remoteId
                                },
                                isSelectionMode = state.isSelectionMode,
                                disableSwipe = state.isSelectionMode,
                                profiles = state.profiles,
                                suppressUnreadDot = isActivityView ||
                                    state.activeFilter == InboxWorkspaceFilter.SNOOZED ||
                                    state.activeFilter == InboxWorkspaceFilter.ARCHIVE,
                                nowSec = nowSec,
                                inlineActions = inlineActions,
                                onExecuteAction = onExecuteAction,
                                onClick = {
                                    if (state.isSelectionMode) {
                                        onToggleItemSelection(item.remoteId)
                                    } else {
                                        onSelectItem(item)
                                    }
                                },
                                onLongClick = { onEnterSelectionMode(item.remoteId) },
                                onToggleRead = { onToggleRead(item) },
                                onToggleArchive = { onToggleArchive(item) },
                                onSnoozeUntil = { until -> onSnoozeUntil(item, until) },
                            )
                        }

                        is InboxFeedRow.JobGroup -> {
                            val latest = row.latestItem
                            val inlineActions = remember(
                                latest,
                                state.knownCronJobs,
                                state.activeKanbanBoardSlug,
                                onExecuteAction,
                            ) {
                                if (onExecuteAction == null) {
                                    emptyList()
                                } else {
                                    val resolved = InboxItemActionResolver.resolve(
                                        item = latest,
                                        knownCronJobs = state.knownCronJobs,
                                        activeBoardSlug = state.activeKanbanBoardSlug,
                                    )
                                    if (InboxItemActionResolver.shouldShowInlineCardActions(latest, resolved)) {
                                        resolved
                                    } else {
                                        emptyList()
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SwipeableInboxItemCard(
                                    item = latest,
                                    index = idx,
                                    count = effectiveFeedRows.size,
                                    isSelected = if (state.isSelectionMode) {
                                        latest.remoteId in state.selectedRemoteIds
                                    } else {
                                        selectedRemoteId == latest.remoteId
                                    },
                                    isSelectionMode = state.isSelectionMode,
                                    disableSwipe = true,
                                    groupUnreadBadge = row.unreadCount.takeIf { it > 0 && !isActivityView },
                                    profiles = state.profiles,
                                    suppressUnreadDot = isActivityView ||
                                        state.activeFilter == InboxWorkspaceFilter.SNOOZED ||
                                        state.activeFilter == InboxWorkspaceFilter.ARCHIVE,
                                    nowSec = nowSec,
                                    inlineActions = inlineActions,
                                    onExecuteAction = onExecuteAction,
                                    onClick = {
                                        if (state.isSelectionMode) {
                                            onToggleItemSelection(latest.remoteId)
                                        } else {
                                            onSelectItem(latest)
                                        }
                                    },
                                    onLongClick = { onEnterSelectionMode(latest.remoteId) },
                                    onToggleRead = { onToggleRead(latest) },
                                    onToggleArchive = { onToggleArchive(latest) },
                                    onSnoozeUntil = { until -> onSnoozeUntil(latest, until) },
                                )
                                val groupStateDesc = stringResource(
                                    if (row.isExpanded) R.string.inbox_state_expanded else R.string.inbox_state_collapsed,
                                )
                                Surface(
                                    shape = HyloShapeTokens.Large,
                                    color = colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp)
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .clickable(role = Role.Button) {
                                            haptics(HyloHapticEvent.TICK)
                                            onToggleGroupExpanded(row.groupId)
                                        }
                                        .semantics {
                                            stateDescription = groupStateDesc
                                        }
                                        .testTag("${InboxWorkspaceTestTags.GROUP_TOGGLE_PREFIX}${row.groupId}"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        val otherCount = row.otherRuns.size
                                        Text(
                                            text = pluralStringResource(R.plurals.inbox_other_runs, otherCount, otherCount),
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                        Icon(
                                            imageVector = if (row.isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = stringResource(
                                                if (row.isExpanded) {
                                                    R.string.inbox_cd_collapse_other_runs
                                                } else {
                                                    R.string.inbox_cd_expand_other_runs
                                                },
                                            ),
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                if (row.isExpanded) {
                                    row.otherRuns.forEachIndexed { subIdx, older ->
                                        Box(modifier = Modifier.padding(start = 16.dp)) {
                                            SwipeableInboxItemCard(
                                                item = older,
                                                index = subIdx,
                                                count = row.otherRuns.size,
                                                isSelected = if (state.isSelectionMode) {
                                                    older.remoteId in state.selectedRemoteIds
                                                } else {
                                                    selectedRemoteId == older.remoteId
                                                },
                                                isSelectionMode = state.isSelectionMode,
                                                disableSwipe = state.isSelectionMode,
                                                profiles = state.profiles,
                                                suppressUnreadDot = isActivityView ||
                                                    state.activeFilter == InboxWorkspaceFilter.SNOOZED ||
                                                    state.activeFilter == InboxWorkspaceFilter.ARCHIVE,
                                                nowSec = nowSec,
                                                onExecuteAction = null,
                                                onClick = {
                                                    if (state.isSelectionMode) {
                                                        onToggleItemSelection(older.remoteId)
                                                    } else {
                                                        onSelectItem(older)
                                                    }
                                                },
                                                onLongClick = { onEnterSelectionMode(older.remoteId) },
                                                onToggleRead = { onToggleRead(older) },
                                                onToggleArchive = { onToggleArchive(older) },
                                                onSnoozeUntil = { until -> onSnoozeUntil(older, until) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.hasMoreItems) {
                    item(key = "inbox_load_more_sentinel") {
                        LaunchedEffect(state.items.size) {
                            onLoadMore()
                        }
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxSearchPill(
    query: String,
    placeholder: String = "Search inbox",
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
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            val searchInboxCd = stringResource(R.string.inbox_cd_search_inbox)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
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
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = searchInboxCd }
                        .testTag(InboxWorkspaceTestTags.SEARCH_INPUT),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = stringResource(R.string.inbox_cd_clear_inbox_search),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxUnifiedFilterRail(
    state: HermesInboxWorkspaceState,
    onSelectLane: (InboxWorkspaceLane) -> Unit,
    onSelectFilter: (InboxWorkspaceFilter) -> Unit,
    onSelectDigestCategory: (String?) -> Unit,
    onSelectProfileFilter: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    var profileMenuExpanded by remember { mutableStateOf(false) }
    var typeMenuExpanded by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val activeChipColors = FilterChipDefaults.filterChipColors(
        containerColor = colorScheme.surfaceContainerHigh,
        labelColor = colorScheme.onSurfaceVariant,
        iconColor = colorScheme.onSurfaceVariant,
        selectedContainerColor = colorScheme.primaryContainer,
        selectedLabelColor = colorScheme.onPrimaryContainer,
        selectedLeadingIconColor = colorScheme.onPrimaryContainer,
    )
    val refineChipColors = FilterChipDefaults.filterChipColors(
        containerColor = colorScheme.surfaceContainerHigh,
        labelColor = colorScheme.onSurfaceVariant,
        iconColor = colorScheme.onSurfaceVariant,
        selectedContainerColor = colorScheme.secondaryContainer,
        selectedLabelColor = colorScheme.onSecondaryContainer,
        selectedLeadingIconColor = colorScheme.onSecondaryContainer,
    )
    val attentionChipColors = FilterChipDefaults.filterChipColors(
        containerColor = colorScheme.errorContainer.copy(alpha = 0.42f),
        labelColor = colorScheme.onErrorContainer,
        selectedContainerColor = colorScheme.errorContainer,
        selectedLabelColor = colorScheme.onErrorContainer,
    )

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.activeLane == InboxWorkspaceLane.ACTIVITY) {
            listOf(
                InboxWorkspaceFilter.LATEST_PER_JOB,
                InboxWorkspaceFilter.ATTENTION,
                InboxWorkspaceFilter.STARRED,
                InboxWorkspaceFilter.ARCHIVE,
            ).forEach { filter ->
                val isSelected = if (filter == InboxWorkspaceFilter.LATEST_PER_JOB) {
                    state.activityLatestPerJob
                } else {
                    state.activeFilter == filter
                }
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        if (filter == InboxWorkspaceFilter.LATEST_PER_JOB) {
                            onSelectFilter(InboxWorkspaceFilter.LATEST_PER_JOB)
                        } else {
                            onSelectFilter(if (isSelected) InboxWorkspaceFilter.ALL else filter)
                        }
                    },
                    shape = HyloShapeTokens.Full,
                    colors = if (filter == InboxWorkspaceFilter.ATTENTION) attentionChipColors else refineChipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        selectedBorderColor = Color.Transparent,
                    ),
                    label = {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}${filter.key}"),
                )
            }
        } else {
            // One Door unified Inbox rail: scope + composable Type dropdown + More (no counts on chips).
            listOf(
                InboxWorkspaceFilter.ALL,
                InboxWorkspaceFilter.UNREAD,
            ).forEach { filter ->
                val isSelected = state.activeFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onSelectFilter(filter)
                    },
                    shape = HyloShapeTokens.Full,
                    colors = activeChipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        selectedBorderColor = Color.Transparent,
                    ),
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    label = {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}${filter.key}"),
                )
            }

            // Type: All ▾ dropdown chip
            val selectedType = state.selectedDigestCategory?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
            val typeOptions = listOf(
                "digest" to stringResource(R.string.inbox_type_digest),
                "report" to stringResource(R.string.inbox_type_report),
                "briefing" to stringResource(R.string.inbox_type_briefing),
                "kanban" to stringResource(R.string.inbox_type_kanban),
                "files" to stringResource(R.string.inbox_type_files),
                "routine" to stringResource(R.string.inbox_type_routine),
            )
            val selectedTypeLabel = typeOptions.firstOrNull { it.first == selectedType }?.second
                ?: selectedType?.replaceFirstChar { it.uppercase() }
                ?: stringResource(R.string.inbox_type_all)
            Box {
                FilterChip(
                    selected = selectedType != null,
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        typeMenuExpanded = true
                    },
                    shape = HyloShapeTokens.Full,
                    colors = refineChipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedType != null,
                        borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        selectedBorderColor = Color.Transparent,
                    ),
                    label = {
                        Text(
                            text = stringResource(R.string.inbox_type_chip, selectedTypeLabel),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}type"),
                )
                HyloSegmentedDropdownMenu(
                    expanded = typeMenuExpanded,
                    onDismissRequest = { typeMenuExpanded = false },
                ) {
                    HyloSegmentedMenuItem(
                        text = stringResource(R.string.inbox_type_all_types),
                        icon = if (selectedType == null) Icons.Rounded.Check else null,
                        onClick = {
                            typeMenuExpanded = false
                            onSelectDigestCategory(null)
                        },
                    )
                    typeOptions.forEach { (key, label) ->
                        HyloSegmentedMenuItem(
                            text = label,
                            icon = if (selectedType == key) Icons.Rounded.Check else null,
                            onClick = {
                                typeMenuExpanded = false
                                onSelectDigestCategory(key)
                            },
                        )
                    }
                }
            }

            // Starred chip
            val isStarredSelected = state.activeFilter == InboxWorkspaceFilter.STARRED
            FilterChip(
                selected = isStarredSelected,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onSelectFilter(if (isStarredSelected) InboxWorkspaceFilter.ALL else InboxWorkspaceFilter.STARRED)
                },
                shape = HyloShapeTokens.Full,
                colors = refineChipColors,
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isStarredSelected,
                    borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
                    selectedBorderColor = Color.Transparent,
                ),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.inbox_filter_starred),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}${InboxWorkspaceFilter.STARRED.key}"),
            )

            // Active secondary scope chip (Attention / Snoozed / Archive) shown directly when picked
            val secondaryScope = state.activeFilter.takeIf {
                it == InboxWorkspaceFilter.ATTENTION ||
                    it == InboxWorkspaceFilter.SNOOZED ||
                    it == InboxWorkspaceFilter.ARCHIVE
            }
            if (secondaryScope != null) {
                FilterChip(
                    selected = true,
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onSelectFilter(InboxWorkspaceFilter.ALL)
                    },
                    shape = HyloShapeTokens.Full,
                    colors = if (secondaryScope == InboxWorkspaceFilter.ATTENTION) attentionChipColors else refineChipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = true,
                        borderColor = Color.Transparent,
                        selectedBorderColor = Color.Transparent,
                    ),
                    label = {
                        Text(
                            text = secondaryScope.label,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.inbox_cd_clear_filter, secondaryScope.label),
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}${secondaryScope.key}"),
                )
            }

            // More ▾ dropdown for Attention, Snoozed, Archive
            Box {
                FilterChip(
                    selected = false,
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        moreMenuExpanded = true
                    },
                    shape = HyloShapeTokens.Full,
                    colors = refineChipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = false,
                        borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        selectedBorderColor = Color.Transparent,
                    ),
                    label = {
                        Text(
                            text = stringResource(R.string.inbox_filter_more),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}more"),
                )
                HyloSegmentedDropdownMenu(
                    expanded = moreMenuExpanded,
                    onDismissRequest = { moreMenuExpanded = false },
                ) {
                    listOf(
                        InboxWorkspaceFilter.ATTENTION to Icons.Rounded.ErrorOutline,
                        InboxWorkspaceFilter.SNOOZED to Icons.Rounded.Snooze,
                        InboxWorkspaceFilter.ARCHIVE to Icons.Rounded.Archive,
                    ).forEach { (filter, icon) ->
                        val isSelected = state.activeFilter == filter
                        HyloSegmentedMenuItem(
                            text = filter.label,
                            icon = if (isSelected) Icons.Rounded.Check else icon,
                            onClick = {
                                moreMenuExpanded = false
                                onSelectFilter(if (isSelected) InboxWorkspaceFilter.ALL else filter)
                            },
                        )
                    }
                }
            }
        }

        // Profiles ▾ dropdown
        if (state.availableProfiles.size > 1 || state.selectedProfileFilter != null) {
            val isProfileSelected = state.selectedProfileFilter != null
            Box {
                FilterChip(
                    selected = isProfileSelected,
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        profileMenuExpanded = true
                    },
                    shape = HyloShapeTokens.Full,
                    colors = refineChipColors,
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isProfileSelected,
                        borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        selectedBorderColor = Color.Transparent,
                    ),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PersonOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = state.selectedProfileFilter?.let {
                                stringResource(R.string.inbox_profile_handle, it)
                            } ?: stringResource(R.string.inbox_filter_profiles),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("${InboxWorkspaceTestTags.FILTER_CHIP_PREFIX}profiles"),
                )
                HyloSegmentedDropdownMenu(
                    expanded = profileMenuExpanded,
                    onDismissRequest = { profileMenuExpanded = false },
                ) {
                    HyloSegmentedMenuItem(
                        text = stringResource(R.string.inbox_filter_all_profiles),
                        icon = if (state.selectedProfileFilter == null) Icons.Rounded.Check else Icons.Rounded.PersonOutline,
                        onClick = {
                            profileMenuExpanded = false
                            onSelectProfileFilter(null)
                        },
                    )
                    state.availableProfiles.forEach { profileName ->
                        val selected = state.selectedProfileFilter.equals(profileName, ignoreCase = true)
                        val unreadForProfile = state.profileUnreadCounts[profileName.trim().lowercase(Locale.ROOT)] ?: 0
                        val labelText = if (unreadForProfile > 0) {
                            stringResource(R.string.inbox_profile_handle_unread, profileName, unreadForProfile)
                        } else {
                            stringResource(R.string.inbox_profile_handle, profileName)
                        }
                        HyloSegmentedMenuItem(
                            text = labelText,
                            icon = if (selected) Icons.Rounded.Check else null,
                            onClick = {
                                profileMenuExpanded = false
                                onSelectProfileFilter(profileName)
                            },
                        )
                    }
                }
            }
        }

        if (state.activeFilter != InboxWorkspaceFilter.ALL ||
            state.selectedDigestCategory != null ||
            state.selectedProfileFilter != null
        ) {
            FilterChip(
                selected = false,
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onSelectFilter(InboxWorkspaceFilter.ALL)
                    onSelectDigestCategory(null)
                    onSelectProfileFilter(null)
                },
                shape = HyloShapeTokens.Full,
                colors = refineChipColors,
                border = null,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.inbox_action_reset),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableInboxItemCard(
    item: InboxListItem,
    index: Int,
    count: Int,
    isSelected: Boolean,
    isSelectionMode: Boolean = false,
    disableSwipe: Boolean = false,
    groupUnreadBadge: Int? = null,
    profiles: List<AgentProfileEntity>,
    suppressUnreadDot: Boolean = false,
    nowSec: Double = System.currentTimeMillis() / 1_000.0,
    inlineActions: List<InboxItemAction> = emptyList(),
    onExecuteAction: ((InboxItemAction) -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onToggleRead: () -> Unit,
    onToggleArchive: () -> Unit,
    onSnoozeUntil: (Double?) -> Unit = {},
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val coroutineScope = rememberCoroutineScope()
    var thresholdHapticFired by remember { mutableStateOf(false) }
    var cardMenuExpanded by remember { mutableStateOf(false) }
    var cardSnoozeExpanded by remember { mutableStateOf(false) }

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

    val cardShape = HyloShapeTokens.segmentedItemShape(
        index = index,
        count = count,
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = !disableSwipe,
        enableDismissFromEndToStart = !disableSwipe,
        onDismiss = { direction ->
            when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics(HyloHapticEvent.TICK)
                    onToggleRead()
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptics(HyloHapticEvent.CONFIRM)
                    onToggleArchive()
                }
                SwipeToDismissBoxValue.Settled -> Unit
            }
            coroutineScope.launch {
                dismissState.reset()
            }
        },
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isReadSwipe = direction == SwipeToDismissBoxValue.StartToEnd
            val isArchiveSwipe = direction == SwipeToDismissBoxValue.EndToStart
            val trackColor = when {
                isReadSwipe -> colorScheme.primaryContainer
                isArchiveSwipe -> colorScheme.secondaryContainer
                else -> Color.Transparent
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .background(trackColor)
                    .padding(horizontal = 16.dp),
                contentAlignment = if (isReadSwipe) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (isReadSwipe) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (item.read) {
                                    Icons.Rounded.MarkEmailUnread
                                } else {
                                    Icons.Rounded.MarkEmailRead
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (item.read) R.string.inbox_action_unread else R.string.inbox_action_read,
                                ),
                                style = MaterialTheme.typography.labelMediumEmphasized,
                            )
                        }
                    }
                } else if (isArchiveSwipe) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = colorScheme.secondary,
                        contentColor = colorScheme.onSecondary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (item.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (item.archived) R.string.inbox_action_unarchive else R.string.inbox_action_archive,
                                ),
                                style = MaterialTheme.typography.labelMediumEmphasized,
                            )
                        }
                    }
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        val matchedProfile = remember(profiles, item.profileName) {
            profiles.firstOrNull { it.profileName.equals(item.profileName, ignoreCase = true) }
        }
        val badgeShape = remember(matchedProfile, item.profileName) {
            if (matchedProfile != null) {
                AgentShapeId.fromIdOrDefault(matchedProfile.shapeId)
            } else {
                AgentShapeId.defaultForProfile(item.profileName)
            }
        }
        val isAttention = item.attention || item.status.equals("failed", ignoreCase = true)
        val snoozedUntil = item.snoozedUntilEpochSec
        val isSnoozed = snoozedUntil != null && snoozedUntil > nowSec
        val showUnreadStyle = !suppressUnreadDot && !item.read
        val timestamp = remember(item.tsEpochSec) { formatInboxEpochTimestamp(item.tsEpochSec) }
        val sourceLabel = remember(item.source, item.category, item.groupLabel) {
            formatInboxSourceCategoryPill(item.source, item.category, item.groupLabel)
        }
        val diffCounts: Pair<Int, Int>? = remember(item) {
            when (item) {
                is InboxItemListRow -> {
                    val added = item.diffAddedN ?: 0
                    val removed = item.diffRemovedN ?: 0
                    if (added > 0 || removed > 0) added to removed else null
                }
                is InboxItemEntity -> {
                    val parsed = parseInboxDiffOrNull(item.diffJson)
                    if (parsed != null && (parsed.addedN > 0 || parsed.removedN > 0)) {
                        parsed.addedN to parsed.removedN
                    } else {
                        null
                    }
                }
            }
        }

        val containerColor = when {
            isSelected -> colorScheme.primaryContainer.copy(alpha = 0.34f)
            showUnreadStyle -> colorScheme.surfaceContainerHigh
            else -> colorScheme.surfaceContainerLow
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 1.dp,
                            color = colorScheme.primary.copy(alpha = 0.55f),
                            shape = cardShape,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            HyloRichSegmentedCard(
                index = index,
                count = count,
                containerColor = containerColor,
                contentColor = colorScheme.onSurface,
                modifier = Modifier
                    .clip(cardShape)
                    .combinedClickable(
                        onClick = {
                            haptics(HyloHapticEvent.TAP)
                            onClick()
                        },
                        onLongClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onLongClick()
                        },
                    )
                    .then(
                        if (!isSelectionMode) {
                            Modifier.semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction(
                                        label = if (item.read) "Mark unread" else "Mark read",
                                    ) {
                                        onToggleRead()
                                        true
                                    },
                                    CustomAccessibilityAction(
                                        label = if (item.archived) "Unarchive" else "Archive",
                                    ) {
                                        onToggleArchive()
                                        true
                                    },
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .testTag("${InboxWorkspaceTestTags.ITEM_CARD_PREFIX}${item.remoteId}"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Metadata header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isSelectionMode && isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.inbox_cd_selected),
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        } else if (showUnreadStyle || isAttention) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isAttention) colorScheme.error else colorScheme.primary,
                                    ),
                            )
                        }
                        AgentPolygonBadge(
                            shapeId = badgeShape,
                            monogram = item.profileName.firstOrNull()?.toString() ?: "H",
                            visualSize = 18.dp,
                        )
                        Text(
                            text = stringResource(
                                R.string.inbox_profile_handle,
                                item.profileName.ifBlank { stringResource(R.string.inbox_default_profile) },
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = sourceLabel,
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = if (isAttention) colorScheme.error else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (groupUnreadBadge != null && groupUnreadBadge > 0) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primary,
                                contentColor = colorScheme.onPrimary,
                            ) {
                                Text(
                                    text = stringResource(R.string.inbox_badge_unread_count, groupUnreadBadge),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                        if (item.starred) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = stringResource(R.string.inbox_cd_starred),
                                tint = colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (isSnoozed) {
                            Icon(
                                imageVector = Icons.Rounded.Snooze,
                                contentDescription = stringResource(R.string.inbox_cd_snoozed),
                                tint = colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (timestamp.isNotEmpty()) {
                            Text(
                                text = timestamp,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        if (!isSelectionMode) {
                            Box {
                                IconButton(
                                    onClick = { cardMenuExpanded = true },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.inbox_cd_item_actions),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                HyloSegmentedDropdownMenu(
                                    expanded = cardMenuExpanded,
                                    onDismissRequest = { cardMenuExpanded = false },
                                ) {
                                    HyloSegmentedMenuItem(
                                        text = stringResource(
                                            if (item.read) R.string.inbox_action_mark_unread else R.string.inbox_action_mark_read,
                                        ),
                                        icon = if (item.read) Icons.Rounded.MarkEmailUnread else Icons.Rounded.MarkEmailRead,
                                        onClick = {
                                            cardMenuExpanded = false
                                            onToggleRead()
                                        },
                                    )
                                    HyloSegmentedMenuItem(
                                        text = stringResource(R.string.inbox_action_snooze_ellipsis),
                                        icon = Icons.Rounded.Snooze,
                                        onClick = {
                                            cardMenuExpanded = false
                                            cardSnoozeExpanded = true
                                        },
                                    )
                                    HyloSegmentedMenuItem(
                                        text = stringResource(
                                            if (item.archived) R.string.inbox_action_restore else R.string.inbox_action_archive,
                                        ),
                                        icon = if (item.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                        onClick = {
                                            cardMenuExpanded = false
                                            onToggleArchive()
                                        },
                                    )
                                    HyloSegmentedMenuItem(
                                        text = stringResource(R.string.inbox_action_select),
                                        icon = Icons.Rounded.Check,
                                        onClick = {
                                            cardMenuExpanded = false
                                            onLongClick()
                                        },
                                    )
                                }
                                InboxSnoozePresetsMenu(
                                    expanded = cardSnoozeExpanded,
                                    isSnoozed = isSnoozed,
                                    onDismiss = { cardSnoozeExpanded = false },
                                    onSelectEpochSec = { until ->
                                        cardSnoozeExpanded = false
                                        onSnoozeUntil(until)
                                    },
                                )
                            }
                        }
                    }

                    // Calm non-color-only "Back from snooze" badge
                    if (item.wokeAtEpochSec != null && !item.read) {
                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Snooze,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = stringResource(R.string.inbox_back_from_snooze),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // Title
                    Text(
                        text = item.title.ifBlank { stringResource(R.string.inbox_untitled_delivery) },
                        style = if (!item.read) {
                            MaterialTheme.typography.titleSmallEmphasized
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    // Summary snippet
                    if (item.summary.isNotBlank()) {
                        Text(
                            text = item.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Compact 1-tap quick action pills on actionable alerts (PRs, Kanban, failures)
                    if (inlineActions.isNotEmpty() && onExecuteAction != null) {
                        InboxInlineCardActionsRow(
                            actions = inlineActions,
                            onActionClick = onExecuteAction,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }

                    // Optional compact diff/cost footer
                    val costLabel = formatInboxItemCostAndTokens(item.costUsd, item.tokensIn, item.tokensOut)
                    if (diffCounts != null || costLabel != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (diffCounts != null) {
                                Text(
                                    text = stringResource(R.string.inbox_diff_summary, diffCounts.first, diffCounts.second),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = colorScheme.primary,
                                )
                            }
                            if (costLabel != null) {
                                Text(
                                    text = costLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun InboxListItem.toReaderPlaceholderEntity(): InboxItemEntity = when (this) {
    is InboxItemEntity -> this
    is InboxItemListRow -> InboxItemEntity(
        localId = localId,
        machineId = machineId,
        remoteId = remoteId,
        source = source,
        lane = lane,
        category = category,
        title = title,
        summary = summary,
        body = null,
        status = status,
        attention = attention,
        groupKey = groupKey,
        groupLabel = groupLabel,
        profileName = profileName,
        tsEpochSec = tsEpochSec,
        read = read,
        starred = starred,
        archived = archived,
        snoozedUntilEpochSec = snoozedUntilEpochSec,
        costUsd = costUsd,
        tokensIn = tokensIn,
        tokensOut = tokensOut,
        hasFullBody = hasFullBody,
        wokeAtEpochSec = wokeAtEpochSec,
        effectiveSortSec = effectiveSortSec,
    )
}

@Composable
private fun InboxEmptyReaderPane(
    activeLane: InboxWorkspaceLane,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surfaceContainerLowest,
        contentColor = colorScheme.onSurface,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AgentPolygonAvatar(
                    shapeId = AgentShapeId.CLOVER_4,
                    contentDescription = null,
                    visualSize = 56.dp,
                    content = {
                        Icon(
                            imageVector = when (activeLane) {
                                InboxWorkspaceLane.DIGESTS -> Icons.Rounded.AutoStories
                                InboxWorkspaceLane.ACTIVITY -> Icons.Rounded.Bolt
                                InboxWorkspaceLane.INBOX -> Icons.Rounded.Inbox
                            },
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                        )
                    },
                )
                Text(
                    text = stringResource(R.string.inbox_empty_reader_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.inbox_empty_reader_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun InboxBulkSelectionDock(
    selectedCount: Int,
    allSelected: Boolean,
    isArchiveView: Boolean,
    onSelectAllOrClear: () -> Unit,
    onMarkRead: () -> Unit,
    onMarkUnread: () -> Unit,
    onSnoozeUntil: (Double?) -> Unit,
    onArchiveOrRestore: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    var snoozeExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(InboxWorkspaceTestTags.BULK_SELECTION_DOCK),
        shape = HyloShapeTokens.ExtraLarge,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.inbox_bulk_selected_count, selectedCount),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = onSelectAllOrClear,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(
                            text = stringResource(
                                if (allSelected) R.string.inbox_action_clear_selection else R.string.inbox_action_select_all,
                            ),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.inbox_cd_exit_selection),
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalButton(
                    onClick = onMarkRead,
                    enabled = selectedCount > 0,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.inbox_action_read), style = MaterialTheme.typography.labelMediumEmphasized)
                }
                FilledTonalButton(
                    onClick = onMarkUnread,
                    enabled = selectedCount > 0,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.MarkEmailUnread, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.inbox_action_unread), style = MaterialTheme.typography.labelMediumEmphasized)
                }
                Box {
                    FilledTonalButton(
                        onClick = { snoozeExpanded = true },
                        enabled = selectedCount > 0,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(Icons.Rounded.Snooze, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.inbox_action_snooze), style = MaterialTheme.typography.labelMediumEmphasized)
                    }
                    InboxSnoozePresetsMenu(
                        expanded = snoozeExpanded,
                        isSnoozed = false,
                        onDismiss = { snoozeExpanded = false },
                        onSelectEpochSec = { until ->
                            snoozeExpanded = false
                            onSnoozeUntil(until)
                        },
                    )
                }
                Button(
                    onClick = onArchiveOrRestore,
                    enabled = selectedCount > 0,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (isArchiveView) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isArchiveView) R.string.inbox_action_restore else R.string.inbox_action_archive,
                        ),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                }
            }
        }
    }
}
