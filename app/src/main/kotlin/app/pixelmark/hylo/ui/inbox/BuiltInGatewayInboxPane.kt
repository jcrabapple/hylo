package app.pixelmark.hylo.ui.inbox

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.prefs.InboxSortOrder
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloPullToRefreshBox
import app.pixelmark.hylo.core.designsystem.component.HyloRichSegmentedCard
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.ui.routines.GatewayInboxEntry
import app.pixelmark.hylo.ui.routines.GatewayInboxFeedRow
import app.pixelmark.hylo.ui.routines.GatewayInboxFilter
import app.pixelmark.hylo.ui.routines.RoutinesTestTags
import app.pixelmark.hylo.ui.routines.groupGatewayInboxEntries
import app.pixelmark.hylo.ui.routines.stripBotDisplayPrefix
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

internal const val GATEWAY_INBOX_LOADED_LIMIT: Int = 200

object BuiltInGatewayInboxTestTags {
    const val SEARCH_INPUT = "gateway_inbox_search_input"
    const val FAILED_PROFILES_BANNER = "gateway_inbox_failed_profiles_banner"
    const val GROUP_TOGGLE_PREFIX = "gateway_inbox_group_toggle_"
    const val LOADED_CAP_NOTE = "gateway_inbox_loaded_cap_note"
    const val ARCHIVE_BUTTON_PREFIX = "gateway_inbox_archive_"
}

/**
 * Shared Built-in Hermes Agent Gateway Routine Inbox composable used both when no standalone
 * `hermes-inbox` server is paired and inside `RoutinesHubScreen`'s Inbox tab.
 *
 * Intentionally excludes local-only snooze and client-side auto-archive in v1.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BuiltInGatewayInboxPane(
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
    entries: List<GatewayInboxEntry> = emptyList(),
    filter: GatewayInboxFilter = GatewayInboxFilter.ALL,
    searchQuery: String = "",
    sortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    groupByJob: Boolean = true,
    expandedGroupIds: Set<String> = emptySet(),
    failedProfiles: List<String> = emptyList(),
    statusMessage: String? = null,
    canUndoAction: Boolean = false,
    showInternalSnackbar: Boolean = false,
    showHeader: Boolean = true,
    showPairingFooter: Boolean = true,
    onSelectFilter: ((GatewayInboxFilter) -> Unit)? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    onToggleSortOrder: (() -> Unit)? = null,
    onToggleGroupByJob: (() -> Unit)? = null,
    onToggleGroupExpanded: ((String) -> Unit)? = null,
    onOpenEntry: ((GatewayInboxEntry) -> Unit)? = null,
    onToggleEntryRead: ((GatewayInboxEntry) -> Unit)? = null,
    onArchiveEntry: ((GatewayInboxEntry, Boolean) -> Unit)? = null,
    onUndoAction: (() -> Unit)? = null,
    onDismissStatus: (() -> Unit)? = null,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val floatingBarInset = LocalHyloFloatingBarInset.current

    // Local fallbacks for callers that only supply raw InboxItem list.
    var localFilter by rememberSaveable { mutableStateOf(GatewayInboxFilter.ALL) }
    var localSearchQuery by rememberSaveable { mutableStateOf("") }
    var localSortOrder by rememberSaveable { mutableStateOf(InboxSortOrder.NEWEST) }
    var localGroupByJob by rememberSaveable { mutableStateOf(true) }
    var localExpandedIds by rememberSaveable { mutableStateOf(setOf<String>()) }

    val effectiveFilter = if (onSelectFilter != null) filter else localFilter
    val effectiveQuery = if (onSearchQueryChange != null) searchQuery else localSearchQuery
    val effectiveSort = if (onToggleSortOrder != null) sortOrder else localSortOrder
    val effectiveGroup = if (onToggleGroupByJob != null) groupByJob else localGroupByJob
    val effectiveExpanded = if (onToggleGroupExpanded != null) expandedGroupIds else localExpandedIds

    val sourceEntries = remember(entries, fallbackGatewayItems, activeProfileName) {
        if (entries.isNotEmpty()) {
            entries
        } else {
            fallbackGatewayItems.map { item ->
                GatewayInboxEntry(
                    profileName = activeProfileName.ifBlank { "default" },
                    item = item,
                    isArchived = null,
                )
            }
        }
    }

    val unreadCount = remember(sourceEntries) {
        sourceEntries.count { it.item.unread && it.isArchived != true }
    }
    val archivedCount = remember(sourceEntries) {
        sourceEntries.count { it.isArchived == true }
    }
    val hasAnyCappedProfile = remember(sourceEntries) {
        sourceEntries.groupBy { it.profileName.trim().lowercase(Locale.ROOT) }
            .values
            .any { it.size >= GATEWAY_INBOX_LOADED_LIMIT }
    }

    val filteredEntries = remember(sourceEntries, effectiveFilter, effectiveQuery) {
        val q = effectiveQuery.trim().lowercase(Locale.ROOT)
        sourceEntries.filter { entry ->
            val filterMatch = when (effectiveFilter) {
                GatewayInboxFilter.ALL -> entry.isArchived != true
                GatewayInboxFilter.UNREAD -> entry.isArchived != true && entry.item.unread
                GatewayInboxFilter.ARCHIVED -> entry.isArchived == true
            }
            if (!filterMatch) return@filter false
            if (q.isEmpty()) return@filter true
            val title = stripBotDisplayPrefix(entry.item.jobName).lowercase(Locale.ROOT)
            title.contains(q) ||
                entry.item.preview.lowercase(Locale.ROOT).contains(q) ||
                entry.item.jobId.lowercase(Locale.ROOT).contains(q) ||
                entry.profileName.lowercase(Locale.ROOT).contains(q)
        }
    }

    val feedRows = remember(filteredEntries, effectiveGroup, effectiveSort, effectiveExpanded) {
        groupGatewayInboxEntries(
            entries = filteredEntries,
            groupByJob = effectiveGroup,
            sortOrder = effectiveSort,
            expandedGroupIds = effectiveExpanded,
        )
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.inbox_action_undo)
    val latestOnUndo by rememberUpdatedState(onUndoAction)
    val latestOnDismissStatus by rememberUpdatedState(onDismissStatus)
    LaunchedEffect(showInternalSnackbar, statusMessage, canUndoAction) {
        if (!showInternalSnackbar) return@LaunchedEffect
        val message = statusMessage?.takeIf { it.isNotBlank() }
        if (message == null) {
            snackbarHostState.currentSnackbarData?.dismiss()
        } else {
            val timerJob = if (canUndoAction) {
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
                    actionLabel = if (canUndoAction) undoLabel else null,
                    withDismissAction = !canUndoAction,
                    duration = if (canUndoAction) SnackbarDuration.Indefinite else SnackbarDuration.Short,
                )
                when (result) {
                    SnackbarResult.ActionPerformed -> latestOnUndo?.invoke()
                    SnackbarResult.Dismissed -> latestOnDismissStatus?.invoke()
                }
            } finally {
                timerJob?.cancel()
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        HyloPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 16.dp + floatingBarInset + if (showInternalSnackbar && statusMessage != null) 64.dp else 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showHeader) {
                    item(key = "builtin_gateway_inbox_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.inbox_gateway_title),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (unreadCount > 0) {
                                        stringResource(R.string.inbox_gateway_subtitle_unread, unreadCount)
                                    } else {
                                        stringResource(R.string.inbox_gateway_subtitle_caught_up)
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
                                        text = stringResource(R.string.inbox_gateway_hermes_inbox_button),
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
                                        text = stringResource(R.string.inbox_gateway_connect_server_button),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                if (failedProfiles.isNotEmpty()) {
                    item(key = "builtin_gateway_failed_profiles") {
                        Surface(
                            shape = HyloShapeTokens.Large,
                            color = colorScheme.errorContainer.copy(alpha = 0.7f),
                            contentColor = colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .testTag(BuiltInGatewayInboxTestTags.FAILED_PROFILES_BANNER),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(
                                        R.string.inbox_gateway_failed_profiles,
                                        failedProfiles.joinToString(", ") { "@$it" },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onRefresh,
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(R.string.inbox_action_retry), style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            }
                        }
                    }
                }

                if (sourceEntries.isNotEmpty()) {
                    item(key = "builtin_gateway_search") {
                        GatewayInboxSearchPill(
                            query = effectiveQuery,
                            onQueryChange = { next ->
                                if (onSearchQueryChange != null) onSearchQueryChange(next) else localSearchQuery = next
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                        )
                    }

                    item(key = "builtin_gateway_inbox_filters") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = effectiveFilter == GatewayInboxFilter.ALL,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (onSelectFilter != null) onSelectFilter(GatewayInboxFilter.ALL) else localFilter = GatewayInboxFilter.ALL
                                },
                                label = {
                                    Text(
                                        text = stringResource(
                                            R.string.inbox_gateway_filter_all_count,
                                            sourceEntries.count { it.isArchived != true },
                                        ),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                    )
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                            FilterChip(
                                selected = effectiveFilter == GatewayInboxFilter.UNREAD,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (onSelectFilter != null) onSelectFilter(GatewayInboxFilter.UNREAD) else localFilter = GatewayInboxFilter.UNREAD
                                },
                                label = {
                                    Text(
                                        text = if (unreadCount > 0) {
                                            stringResource(R.string.inbox_gateway_filter_unread_count, unreadCount)
                                        } else {
                                            stringResource(R.string.inbox_gateway_filter_unread)
                                        },
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                    )
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                            if (archivedCount > 0 || onArchiveEntry != null || effectiveFilter == GatewayInboxFilter.ARCHIVED) {
                                FilterChip(
                                    selected = effectiveFilter == GatewayInboxFilter.ARCHIVED,
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        if (onSelectFilter != null) onSelectFilter(GatewayInboxFilter.ARCHIVED) else localFilter = GatewayInboxFilter.ARCHIVED
                                    },
                                    label = {
                                        Text(
                                            text = if (archivedCount > 0) {
                                                stringResource(R.string.inbox_gateway_filter_archived_count, archivedCount)
                                            } else {
                                                stringResource(R.string.inbox_gateway_filter_archived)
                                            },
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                            maxLines = 1,
                                        )
                                    },
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                )
                            }
                            FilterChip(
                                selected = effectiveGroup,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (onToggleGroupByJob != null) onToggleGroupByJob() else localGroupByJob = !localGroupByJob
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.ViewAgenda,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.inbox_gateway_group_by_job),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                    )
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                            FilterChip(
                                selected = effectiveSort == InboxSortOrder.OLDEST,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (onToggleSortOrder != null) {
                                        onToggleSortOrder()
                                    } else {
                                        localSortOrder = if (localSortOrder == InboxSortOrder.NEWEST) {
                                            InboxSortOrder.OLDEST
                                        } else {
                                            InboxSortOrder.NEWEST
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapVert,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = effectiveSort.label,
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        maxLines = 1,
                                    )
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                        }
                    }
                }

                if (hasAnyCappedProfile) {
                    item(key = "builtin_gateway_loaded_cap_note") {
                        Text(
                            text = stringResource(R.string.inbox_gateway_loaded_cap_note, GATEWAY_INBOX_LOADED_LIMIT),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag(BuiltInGatewayInboxTestTags.LOADED_CAP_NOTE),
                        )
                    }
                }

                if (feedRows.isEmpty()) {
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
                                    text = when {
                                        effectiveQuery.isNotBlank() -> stringResource(R.string.inbox_gateway_empty_no_matches)
                                        effectiveFilter == GatewayInboxFilter.UNREAD && sourceEntries.isNotEmpty() ->
                                            stringResource(R.string.inbox_gateway_empty_no_unread)
                                        effectiveFilter == GatewayInboxFilter.ARCHIVED ->
                                            stringResource(R.string.inbox_gateway_empty_no_archived)
                                        else -> stringResource(R.string.inbox_gateway_empty_clear)
                                    },
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = when {
                                        effectiveQuery.isNotBlank() -> stringResource(R.string.inbox_gateway_empty_search_hint)
                                        effectiveFilter == GatewayInboxFilter.UNREAD && sourceEntries.isNotEmpty() ->
                                            stringResource(R.string.inbox_gateway_empty_all_read, sourceEntries.size)
                                        effectiveFilter == GatewayInboxFilter.ARCHIVED ->
                                            stringResource(R.string.inbox_gateway_empty_archived_hint)
                                        else -> stringResource(R.string.inbox_gateway_empty_default_hint)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                if (effectiveFilter != GatewayInboxFilter.ALL || effectiveQuery.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            if (onSelectFilter != null) onSelectFilter(GatewayInboxFilter.ALL) else localFilter = GatewayInboxFilter.ALL
                                            if (onSearchQueryChange != null) onSearchQueryChange("") else localSearchQuery = ""
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    ) {
                                        Text(stringResource(R.string.inbox_gateway_show_all_deliveries))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = feedRows,
                        key = { idx, row -> "${row.stableKey}#$idx" },
                    ) { idx, row ->
                        when (row) {
                            is GatewayInboxFeedRow.Single -> {
                                val entry = row.entry
                                val actions = remember(entry.item, entry.profileName, activeKanbanBoardSlug, onExecuteAction) {
                                    if (onExecuteAction != null) {
                                        InboxItemActionResolver.resolveForGatewayItem(
                                            item = entry.item,
                                            activeProfile = entry.profileName,
                                            activeBoardSlug = activeKanbanBoardSlug,
                                        )
                                    } else {
                                        emptyList()
                                    }
                                }
                                GatewayInboxCard(
                                    entry = entry,
                                    index = idx,
                                    count = feedRows.size,
                                    groupUnreadBadge = null,
                                    actions = actions,
                                    onOpen = {
                                        if (onOpenEntry != null) onOpenEntry(entry) else onOpenFallbackGatewayItem(entry.item)
                                    },
                                    onToggleRead = {
                                        if (onToggleEntryRead != null) onToggleEntryRead(entry) else onToggleFallbackGatewayItemRead(entry.item)
                                    },
                                    onArchive = onArchiveEntry?.let { cb ->
                                        { cb(entry, entry.isArchived != true) }
                                    },
                                    onExecuteAction = onExecuteAction,
                                )
                            }

                            is GatewayInboxFeedRow.JobGroup -> {
                                val latest = row.latest
                                val actions = remember(latest.item, latest.profileName, activeKanbanBoardSlug, onExecuteAction) {
                                    if (onExecuteAction != null) {
                                        InboxItemActionResolver.resolveForGatewayItem(
                                            item = latest.item,
                                            activeProfile = latest.profileName,
                                            activeBoardSlug = activeKanbanBoardSlug,
                                        )
                                    } else {
                                        emptyList()
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    GatewayInboxCard(
                                        entry = latest,
                                        index = idx,
                                        count = feedRows.size,
                                        groupUnreadBadge = row.unreadCount.takeIf { it > 0 },
                                        actions = actions,
                                        onOpen = {
                                            if (onOpenEntry != null) onOpenEntry(latest) else onOpenFallbackGatewayItem(latest.item)
                                        },
                                        onToggleRead = {
                                            if (onToggleEntryRead != null) onToggleEntryRead(latest) else onToggleFallbackGatewayItemRead(latest.item)
                                        },
                                        onArchive = onArchiveEntry?.let { cb ->
                                            { cb(latest, latest.isArchived != true) }
                                        },
                                        onExecuteAction = onExecuteAction,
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
                                                if (onToggleGroupExpanded != null) {
                                                    onToggleGroupExpanded(row.groupId)
                                                } else {
                                                    localExpandedIds = if (row.groupId in localExpandedIds) {
                                                        localExpandedIds - row.groupId
                                                    } else {
                                                        localExpandedIds + row.groupId
                                                    }
                                                }
                                            }
                                            .semantics {
                                                stateDescription = groupStateDesc
                                            }
                                            .testTag("${BuiltInGatewayInboxTestTags.GROUP_TOGGLE_PREFIX}${row.groupId}"),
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
                                        row.otherRuns.forEachIndexed { subIdx, olderEntry ->
                                            Box(modifier = Modifier.padding(start = 16.dp)) {
                                                GatewayInboxCard(
                                                    entry = olderEntry,
                                                    index = subIdx,
                                                    count = row.otherRuns.size,
                                                    groupUnreadBadge = null,
                                                    actions = emptyList(),
                                                    onOpen = {
                                                        if (onOpenEntry != null) onOpenEntry(olderEntry) else onOpenFallbackGatewayItem(olderEntry.item)
                                                    },
                                                    onToggleRead = {
                                                        if (onToggleEntryRead != null) onToggleEntryRead(olderEntry) else onToggleFallbackGatewayItemRead(olderEntry.item)
                                                    },
                                                    onArchive = onArchiveEntry?.let { cb ->
                                                        { cb(olderEntry, olderEntry.isArchived != true) }
                                                    },
                                                    onExecuteAction = null,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showPairingFooter && pairedServer == null) {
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
                                        text = stringResource(R.string.inbox_gateway_optional_server_title),
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.inbox_gateway_optional_server_body),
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
                                        text = stringResource(R.string.inbox_gateway_pair_server_button),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showInternalSnackbar) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .padding(bottom = floatingBarInset),
            )
        }
    }
}

@Composable
private fun GatewayInboxSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val searchFieldState = remember { TextFieldState(initialText = query) }
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(query) {
        if (searchFieldState.text.toString() != query) {
            searchFieldState.setTextAndPlaceCursorAtEnd(query)
        }
    }
    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { latest ->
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
            val searchRoutineDesc = stringResource(R.string.inbox_cd_search_routine_deliveries)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.inbox_gateway_search_placeholder),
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
                        .semantics { contentDescription = searchRoutineDesc }
                        .testTag(BuiltInGatewayInboxTestTags.SEARCH_INPUT),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = stringResource(R.string.inbox_cd_clear_routine_search),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GatewayInboxCard(
    entry: GatewayInboxEntry,
    index: Int,
    count: Int,
    groupUnreadBadge: Int?,
    actions: List<InboxItemAction>,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onArchive: (() -> Unit)?,
    onExecuteAction: ((InboxItemAction) -> Unit)?,
) {
    val item = entry.item
    val colorScheme = MaterialTheme.colorScheme
    val fallbackTitle = stringResource(R.string.inbox_cron_delivery)
    val displayTitle = remember(item.jobName, item.jobId, fallbackTitle) {
        stripBotDisplayPrefix(item.jobName).ifBlank { item.jobId.ifBlank { fallbackTitle } }
    }
    val timestamp = remember(item.deliveredAt) {
        formatInboxEpochTimestamp(item.deliveredAt)
    }

    HyloRichSegmentedCard(
        index = index,
        count = count,
        containerColor = if (item.unread && entry.isArchived != true) {
            colorScheme.secondaryContainer.copy(alpha = 0.42f)
        } else {
            colorScheme.surfaceContainerLow
        },
        contentColor = colorScheme.onSurface,
        modifier = Modifier.testTag("${RoutinesTestTags.INBOX_ITEM_PREFIX}${item.sessionId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (entry.profileName.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.inbox_profile_handle, entry.profileName),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (item.running) {
                    Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                        Text(
                            text = stringResource(R.string.inbox_badge_running),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                } else if (groupUnreadBadge != null && groupUnreadBadge > 0) {
                    Surface(shape = CircleShape, color = colorScheme.primary) {
                        Text(
                            text = stringResource(R.string.inbox_badge_unread_count, groupUnreadBadge),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                } else if (item.unread && entry.isArchived != true) {
                    Surface(shape = CircleShape, color = colorScheme.primary) {
                        Text(
                            text = stringResource(R.string.inbox_badge_new),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (timestamp.isNotEmpty()) {
                Text(
                    text = timestamp,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colorScheme.onSurfaceVariant,
                )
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
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                    Text(stringResource(R.string.inbox_action_open_session), style = MaterialTheme.typography.labelMediumEmphasized)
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
                        text = stringResource(
                            if (item.unread) R.string.inbox_action_mark_read else R.string.inbox_action_mark_unread,
                        ),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                }
                if (onArchive != null) {
                    FilledTonalButton(
                        onClick = onArchive,
                        enabled = !item.running,
                        shape = HyloShapeTokens.Full,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("${BuiltInGatewayInboxTestTags.ARCHIVE_BUTTON_PREFIX}${item.sessionId}"),
                    ) {
                        Icon(
                            imageVector = if (entry.isArchived == true) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (entry.isArchived == true) R.string.inbox_action_restore else R.string.inbox_action_archive,
                            ),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                        )
                    }
                }
            }
        }
    }
}
