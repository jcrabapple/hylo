@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.inbox

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloGroupedRowContainer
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
    val items: List<InboxItemEntity> = emptyList(),
    val selectedItemId: Long? = null,
    val selectedItem: InboxItemEntity? = null,
    val isLoadingFullBody: Boolean = false,
    val isRefreshing: Boolean = false,
    val activeLane: InboxWorkspaceLane = InboxWorkspaceLane.INBOX,
    val activeFilter: InboxWorkspaceFilter = InboxWorkspaceFilter.ALL,
    val activityLatestPerJob: Boolean = true,
    val selectedDigestCategory: String? = null,
    val availableDigestCategories: List<String> = emptyList(),
    val selectedProfileFilter: String? = null,
    val availableProfiles: List<String> = emptyList(),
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
    val activeProfileName: String = "default",
    val knownCronJobs: List<CronJobItem> = emptyList(),
    val activeKanbanBoardSlug: String? = null,
    val notificationProvenanceByItemId: Map<Long, String> = emptyMap(),
)

/**
 * Stateless Material 3 Expressive Hermes Inbox workspace supporting:
 * - Unpaired mode: clean promo/setup card + optional fallback native Gateway [InboxItem] list.
 * - Paired mode: compact 48.dp status bar, tonal FTS search pill, unified lane/filter/profile rail,
 *   swipe-enabled grouped cards, and adaptive `< 840.dp` modal reader vs `>= 840.dp` 2-pane layout.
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
    onSelectItem: (InboxItemEntity) -> Unit = {},
    onDismissSelectedItem: () -> Unit = {},
    onToggleRead: (InboxItemEntity) -> Unit = {},
    onToggleStar: (InboxItemEntity) -> Unit = {},
    onSnoozeUntil: (InboxItemEntity, Double?) -> Unit = { _, _ -> },
    onToggleArchive: (InboxItemEntity) -> Unit = {},
    onUndoLastItemAction: () -> Unit = {},
    onDismissStatus: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onMarkAllRead: () -> Unit = {},
    onDiscussInChat: (InboxItemEntity) -> Unit = {},
    onExecuteAction: ((InboxItemAction) -> Unit)? = null,
    onOpenRules: () -> Unit = {},
    onOpenJobRules: ((InboxItemEntity) -> Unit)? = null,
    onOpenPairing: () -> Unit = {},
    onOpenFallbackGatewayItem: (InboxItem) -> Unit = {},
    onToggleFallbackGatewayItemRead: (InboxItem) -> Unit = {},
    onOpenExternalUrl: ((String) -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(InboxWorkspaceTestTags.WORKSPACE_ROOT),
    ) {
        val server = state.server
        val snackbarHostState = remember { SnackbarHostState() }
        val latestOnUndoLastItemAction by rememberUpdatedState(onUndoLastItemAction)
        val latestOnDismissStatus by rememberUpdatedState(onDismissStatus)
        val floatingBarInset = LocalHyloFloatingBarInset.current
        var preferBuiltInGatewayInbox by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(server?.serverUrl) {
            if (server != null) {
                preferBuiltInGatewayInbox = false
            }
        }
        LaunchedEffect(state.statusMessage, state.canUndoLastAction) {
            val message = state.statusMessage?.takeIf { it.isNotBlank() }
            if (message == null) {
                snackbarHostState.currentSnackbarData?.dismiss()
            } else {
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = if (state.canUndoLastAction) "Undo" else null,
                    withDismissAction = !state.canUndoLastAction,
                    duration = SnackbarDuration.Short,
                )
                when (result) {
                    SnackbarResult.ActionPerformed -> latestOnUndoLastItemAction()
                    SnackbarResult.Dismissed -> latestOnDismissStatus()
                }
            }
        }

        if (server == null || preferBuiltInGatewayInbox) {
            BuiltInGatewayInboxPane(
                fallbackGatewayItems = state.fallbackGatewayItems,
                activeProfileName = state.activeProfileName,
                activeKanbanBoardSlug = state.activeKanbanBoardSlug,
                isRefreshing = state.isRefreshing,
                pairedServer = server,
                onRefresh = onRefresh,
                onOpenPairing = onOpenPairing,
                onSwitchToPairedServer = { preferBuiltInGatewayInbox = false },
                onOpenFallbackGatewayItem = onOpenFallbackGatewayItem,
                onToggleFallbackGatewayItemRead = onToggleFallbackGatewayItemRead,
                onExecuteAction = onExecuteAction,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PairedHermesInboxPane(
                server = server,
                state = state,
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

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = floatingBarInset)
                .testTag(InboxWorkspaceTestTags.SNACKBAR_HOST),
        )
    }
}

// ── Built-in Hermes Agent Gateway Inbox (Default & Optional Switch Target) ───────────────────────

@Composable
private fun BuiltInGatewayInboxPane(
    fallbackGatewayItems: List<InboxItem>,
    activeProfileName: String,
    activeKanbanBoardSlug: String?,
    isRefreshing: Boolean,
    pairedServer: InboxServerEntity?,
    onRefresh: () -> Unit,
    onOpenPairing: () -> Unit,
    onSwitchToPairedServer: () -> Unit,
    onOpenFallbackGatewayItem: (InboxItem) -> Unit,
    onToggleFallbackGatewayItemRead: (InboxItem) -> Unit,
    onExecuteAction: ((InboxItemAction) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    var unreadOnly by rememberSaveable { mutableStateOf(false) }

    val unreadCount = remember(fallbackGatewayItems) {
        fallbackGatewayItems.count { it.unread }
    }
    val visibleItems = remember(fallbackGatewayItems, unreadOnly) {
        if (unreadOnly) fallbackGatewayItems.filter { it.unread } else fallbackGatewayItems
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = 16.dp + LocalHyloFloatingBarInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item(key = "builtin_gateway_inbox_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Routine Inbox",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (unreadCount > 0) {
                                "$unreadCount unread · Built-in Hermes Agent inbox"
                            } else {
                                "All caught up · Built-in Hermes Agent inbox"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (pairedServer != null) {
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onSwitchToPairedServer()
                            },
                            shape = HyloShapeTokens.Full,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Hermes Inbox",
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                maxLines = 1,
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onOpenPairing()
                            },
                            shape = HyloShapeTokens.Full,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(InboxWorkspaceTestTags.PAIR_BANNER_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Connect Server",
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (fallbackGatewayItems.isNotEmpty()) {
                item(key = "builtin_gateway_inbox_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = !unreadOnly,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                unreadOnly = false
                            },
                            label = {
                                Text(
                                    text = "All (${fallbackGatewayItems.size})",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                        FilterChip(
                            selected = unreadOnly,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                unreadOnly = true
                            },
                            label = {
                                Text(
                                    text = if (unreadCount > 0) "Unread ($unreadCount)" else "Unread",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }
            }

            if (visibleItems.isEmpty()) {
                item(key = "builtin_gateway_inbox_empty") {
                    Surface(
                        shape = HyloShapeTokens.ExtraLarge,
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AgentPolygonAvatar(
                                shapeId = AgentShapeId.CLOVER_4,
                                contentDescription = null,
                                visualSize = 52.dp,
                                containerColor = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer,
                                content = {
                                    Icon(
                                        imageVector = Icons.Rounded.Inbox,
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp),
                                    )
                                },
                            )
                            Text(
                                text = if (unreadOnly && fallbackGatewayItems.isNotEmpty()) {
                                    "No unread deliveries"
                                } else {
                                    "Routine Inbox is clear"
                                },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = if (unreadOnly && fallbackGatewayItems.isNotEmpty()) {
                                    "All ${fallbackGatewayItems.size} routine deliveries have been read."
                                } else {
                                    "Scheduled runs delivered to your Hermes Agent inbox will appear here for review."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (unreadOnly && fallbackGatewayItems.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        unreadOnly = false
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text("Show all deliveries")
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = visibleItems,
                    key = { idx, item -> "gw_inbox_${item.jobId}_${item.sessionId}_${item.deliveredAt}#$idx" },
                ) { idx, item ->
                    val gatewayActions = remember(item, activeProfileName, activeKanbanBoardSlug, onExecuteAction) {
                        if (onExecuteAction != null) {
                            InboxItemActionResolver.resolveForGatewayItem(
                                item = item,
                                activeProfile = activeProfileName,
                                activeBoardSlug = activeKanbanBoardSlug,
                            )
                        } else {
                            emptyList()
                        }
                    }
                    FallbackGatewayInboxCard(
                        item = item,
                        index = idx,
                        count = visibleItems.size,
                        actions = gatewayActions,
                        onOpen = { onOpenFallbackGatewayItem(item) },
                        onToggleRead = { onToggleFallbackGatewayItemRead(item) },
                        onExecuteAction = onExecuteAction,
                    )
                }
            }

            if (pairedServer == null) {
                item(key = "hermes_inbox_optional_footer") {
                    Surface(
                        shape = HyloShapeTokens.LargeIncreased,
                        color = colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Optional: Self-hosted Hermes Inbox Server",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = "Running a separate hermes-inbox server? Pair it for Digests, Quiet Hours, per-job rules, and UnifiedPush.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onOpenPairing()
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Pair Hermes Inbox Server",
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

@Composable
private fun FallbackGatewayInboxCard(
    item: InboxItem,
    index: Int,
    count: Int,
    actions: List<InboxItemAction> = emptyList(),
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onExecuteAction: ((InboxItemAction) -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    HyloGroupedRowContainer(
        index = index,
        count = count,
        outerRadius = 22.dp,
        innerRadius = 6.dp,
        containerColor = if (item.unread) {
            colorScheme.secondaryContainer.copy(alpha = 0.42f)
        } else {
            colorScheme.surfaceContainerLow
        },
        contentColor = colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.jobName.ifBlank { item.jobId.ifBlank { "Cron Delivery" } },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.running) {
                    Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                        Text(
                            text = "running",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                } else if (item.unread) {
                    Surface(shape = CircleShape, color = colorScheme.primary) {
                        Text(
                            text = "new",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (item.preview.isNotBlank()) {
                Text(
                    text = item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (actions.isNotEmpty() && onExecuteAction != null) {
                InboxInlineCardActionsRow(
                    actions = actions,
                    onActionClick = onExecuteAction,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onOpen,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Session", style = MaterialTheme.typography.labelMediumEmphasized)
                }
                FilledTonalButton(
                    onClick = onToggleRead,
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colorScheme.surfaceContainerHigh,
                        contentColor = colorScheme.onSurface,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MarkEmailRead,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (item.unread) "Mark read" else "Mark unread",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                }
            }
        }
    }
}

// ── Paired State ─────────────────────────────────────────────────────────────────────────────────

@Composable
private fun PairedHermesInboxPane(
    server: InboxServerEntity,
    state: HermesInboxWorkspaceState,
    onSelectLane: (InboxWorkspaceLane) -> Unit,
    onSelectFilter: (InboxWorkspaceFilter) -> Unit,
    onSelectDigestCategory: (String?) -> Unit,
    onSelectProfileFilter: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit,
    onSelectItem: (InboxItemEntity) -> Unit,
    onDismissSelectedItem: () -> Unit,
    onToggleRead: (InboxItemEntity) -> Unit,
    onToggleStar: (InboxItemEntity) -> Unit,
    onSnoozeUntil: (InboxItemEntity, Double?) -> Unit,
    onToggleArchive: (InboxItemEntity) -> Unit,
    onMarkAllRead: () -> Unit,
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
    val explicitSelectedItem = remember(state.selectedItem, state.selectedItemId, state.items) {
        state.selectedItem ?: state.selectedItemId?.let { id ->
            state.items.firstOrNull { it.remoteId == id }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideMode = maxWidth >= 840.dp
        val activeReaderItem = if (isWideMode) {
            explicitSelectedItem ?: state.items.firstOrNull()
        } else {
            explicitSelectedItem
        }

        val listPaneContent: @Composable (Modifier) -> Unit = { paneModifier ->
            InboxListPane(
                server = server,
                state = state,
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
                onMarkAllRead = onMarkAllRead,
                onExecuteAction = onExecuteAction,
                onOpenRules = onOpenRules,
                onOpenPairing = onOpenPairing,
                onSwitchToBuiltInGatewayInbox = onSwitchToBuiltInGatewayInbox,
                modifier = paneModifier,
            )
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
    selectedRemoteId: Long?,
    onSelectLane: (InboxWorkspaceLane) -> Unit,
    onSelectFilter: (InboxWorkspaceFilter) -> Unit,
    onSelectDigestCategory: (String?) -> Unit,
    onSelectProfileFilter: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit,
    onSelectItem: (InboxItemEntity) -> Unit,
    onToggleRead: (InboxItemEntity) -> Unit,
    onToggleArchive: (InboxItemEntity) -> Unit,
    onMarkAllRead: () -> Unit,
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
        "Mark visible as read ($markReadTargetCount)"
    } else {
        "Mark Inbox as read ($markReadTargetCount)"
    }

    PullToRefreshBox(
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
                bottom = 12.dp + LocalHyloFloatingBarInset.current,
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
                                contentDescription = "Back to Inbox",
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
                                text = if (isActivityView) "Activity" else "Inbox",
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
                                            text = if (isMuted) "Muted" else "Quiet",
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        val statusText = when {
                            isActivityView -> "${state.items.size} ${if (state.items.size == 1) "event" else "events"}"
                            state.activeFilter == InboxWorkspaceFilter.SNOOZED -> "${state.items.size} snoozed"
                            state.activeFilter == InboxWorkspaceFilter.ARCHIVE -> "${state.items.size} archived"
                            hasActiveRefinements -> "${state.items.size} shown · $visibleUnread unread"
                            else -> buildString {
                                append(if (totalUnread > 0) "$totalUnread unread" else "All caught up")
                                if (state.attentionCount > 0) {
                                    append(" · ${state.attentionCount} attention")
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
                                    contentDescription = "Activity history",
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
                                contentDescription = "Notification Rules",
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
                                    contentDescription = "Inbox options",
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
                                    text = "Sync now",
                                    icon = Icons.Rounded.Refresh,
                                    onClick = {
                                        overflowExpanded = false
                                        onRefresh()
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = "Notification rules",
                                    icon = Icons.Rounded.Tune,
                                    onClick = {
                                        overflowExpanded = false
                                        onOpenRules()
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = "Built-in Gateway inbox",
                                    icon = Icons.Rounded.Inbox,
                                    onClick = {
                                        overflowExpanded = false
                                        onSwitchToBuiltInGatewayInbox()
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = "Server pairing",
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
                                    Text("Dismiss", style = MaterialTheme.typography.labelLargeEmphasized)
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
                                    Text("Retry", style = MaterialTheme.typography.labelLargeEmphasized)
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
                    placeholder = if (isActivityView) "Search activity" else "Search inbox",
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

            if (state.items.isEmpty()) {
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
                                    "No matching deliveries"
                                } else {
                                    "${state.activeLane.label} is clear"
                                },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = if (hasActiveRefinements) {
                                    "Try clearing your search or filter chips."
                                } else {
                                    "Pull down to sync new deliveries from Hermes Inbox."
                                },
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
                                    Text("Clear filters")
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = state.items,
                    key = { _, item -> "inbox_item_${item.machineId}_${item.remoteId}" },
                ) { idx, item ->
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
                        count = state.items.size,
                        isSelected = selectedRemoteId == item.remoteId,
                        profiles = state.profiles,
                        suppressUnreadDot = isActivityView ||
                            state.activeFilter == InboxWorkspaceFilter.SNOOZED ||
                            state.activeFilter == InboxWorkspaceFilter.ARCHIVE,
                        nowSec = nowSec,
                        inlineActions = inlineActions,
                        onExecuteAction = onExecuteAction,
                        onClick = { onSelectItem(item) },
                        onToggleRead = { onToggleRead(item) },
                        onToggleArchive = { onToggleArchive(item) },
                    )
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
                        .semantics { contentDescription = "Search inbox" }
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
                        contentDescription = "Clear inbox search",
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
                "digest" to "Digest",
                "report" to "Report",
                "briefing" to "Briefing",
                "kanban" to "Kanban",
                "files" to "Files",
                "routine" to "Routine",
            )
            val selectedTypeLabel = typeOptions.firstOrNull { it.first == selectedType }?.second
                ?: selectedType?.replaceFirstChar { it.uppercase() }
                ?: "All"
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
                            text = "Type: $selectedTypeLabel",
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
                        text = "All types",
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
                        text = "Starred",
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
                            contentDescription = "Clear ${secondaryScope.label} filter",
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
                            text = "More",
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
                            text = state.selectedProfileFilter?.let { "@$it" } ?: "Profiles",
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
                        text = "All profiles",
                        icon = if (state.selectedProfileFilter == null) Icons.Rounded.Check else Icons.Rounded.PersonOutline,
                        onClick = {
                            profileMenuExpanded = false
                            onSelectProfileFilter(null)
                        },
                    )
                    state.availableProfiles.forEach { profileName ->
                        val selected = state.selectedProfileFilter.equals(profileName, ignoreCase = true)
                        HyloSegmentedMenuItem(
                            text = "@$profileName",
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
                        text = "Reset",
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

@Composable
private fun SwipeableInboxItemCard(
    item: InboxItemEntity,
    index: Int,
    count: Int,
    isSelected: Boolean,
    profiles: List<AgentProfileEntity>,
    suppressUnreadDot: Boolean = false,
    nowSec: Double = System.currentTimeMillis() / 1_000.0,
    inlineActions: List<InboxItemAction> = emptyList(),
    onExecuteAction: ((InboxItemAction) -> Unit)? = null,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleArchive: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val coroutineScope = rememberCoroutineScope()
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

    val cardShape = HyloShapeTokens.segmentedItemShape(
        index = index,
        count = count,
        outerRadius = 22.dp,
        innerRadius = 6.dp,
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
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
                                text = if (item.read) "Unread" else "Read",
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
                                text = if (item.archived) "Unarchive" else "Archive",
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
        val diffSummary = remember(item.diffJson) { parseInboxDiffOrNull(item.diffJson) }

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
            HyloGroupedRowContainer(
                index = index,
                count = count,
                outerRadius = 22.dp,
                innerRadius = 6.dp,
                containerColor = containerColor,
                contentColor = colorScheme.onSurface,
                onClick = {
                    haptics(HyloHapticEvent.TAP)
                    onClick()
                },
                modifier = Modifier.testTag("${InboxWorkspaceTestTags.ITEM_CARD_PREFIX}${item.remoteId}"),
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
                        if (showUnreadStyle || isAttention) {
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
                            text = "@${item.profileName.ifBlank { "default" }}",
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
                        if (item.starred) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "Starred",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (isSnoozed) {
                            Icon(
                                imageVector = Icons.Rounded.Snooze,
                                contentDescription = "Snoozed",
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
                    }

                    // Title
                    Text(
                        text = item.title.ifBlank { "Untitled delivery" },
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
                    if (diffSummary != null || costLabel != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (diffSummary != null && (diffSummary.addedN > 0 || diffSummary.removedN > 0)) {
                                Text(
                                    text = "+${diffSummary.addedN} / -${diffSummary.removedN}",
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
                    text = "Select a delivery to read",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "HTML digests, Markdown reports, run diffs, and one-tap chat handoffs appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
