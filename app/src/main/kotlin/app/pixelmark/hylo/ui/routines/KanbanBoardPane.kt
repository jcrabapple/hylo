@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingChromeInsets
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.KanbanColumnSnapshot
import app.pixelmark.hylo.core.protocol.KanbanTaskCard
import app.pixelmark.hylo.core.protocol.KanbanTaskDetailResponse
import app.pixelmark.hylo.core.protocol.KanbanTaskLogResponse
import app.pixelmark.hylo.ui.chat.MarkdownContent

@Composable
internal fun KanbanBoardPane(
    uiState: RoutinesUiState,
    viewModel: RoutinesViewModel,
    onOpenSession: (String, String, String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateTaskSheet by rememberSaveable { mutableStateOf(false) }
    var showCreateBoardSheet by rememberSaveable { mutableStateOf(false) }

    if (!uiState.kanbanUnavailableReason.isNullOrBlank()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.ViewKanban,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                    Text("Kanban Board Unavailable", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        text = uiState.kanbanUnavailableReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    val workflowLabels = remember(uiState.kanbanWorkflow) {
        uiState.kanbanWorkflow?.columns?.associate { it.key to it.label }.orEmpty()
    }
    val assigneeOptions = remember(uiState.profiles, uiState.kanbanAssignees) {
        (uiState.profiles.map { it.profileName } + uiState.kanbanAssignees)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Row 1: Scrollable board selector (hidden when there is only a single board to preserve vertical space)
        if (uiState.kanbanBoards.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                uiState.kanbanBoards.forEach { board ->
                    FilterChip(
                        selected = board.slug == uiState.activeBoardSlug,
                        onClick = { viewModel.selectKanbanBoard(board.slug) },
                        label = { Text("${board.displayTitle} (${board.total})", maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("${RoutinesTestTags.KANBAN_BOARD_CHIP_PREFIX}${board.slug}"),
                    )
                }
            }
        }

        // Row 2: Pinned board action bar (always reachable in 1 tap)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { showCreateTaskSheet = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag(RoutinesTestTags.KANBAN_NEW_TASK_BUTTON),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Task", maxLines = 1, softWrap = false)
            }

            FilledTonalButton(
                onClick = viewModel::dispatchKanbanBoard,
                enabled = !uiState.isBusy,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag(RoutinesTestTags.KANBAN_DISPATCH_BUTTON),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Dispatch", maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = { showCreateBoardSheet = true },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag(RoutinesTestTags.KANBAN_NEW_BOARD_BUTTON),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Board", maxLines = 1, softWrap = false)
            }
        }

        if (uiState.kanbanColumns.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (uiState.isLoading) {
                    HyloLoadingIndicator(contentDescription = "Loading Kanban board")
                } else {
                    Text(
                        text = "No columns loaded for board '${uiState.activeBoardSlug}'.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val laneListState = rememberLazyListState()
            val coroutineScope = rememberCoroutineScope()
            var autoScrolledBoardSlug by rememberSaveable { mutableStateOf("") }
            LaunchedEffect(uiState.activeBoardSlug, uiState.kanbanColumns.map { it.name to it.tasks.size }) {
                if (uiState.kanbanColumns.isNotEmpty() && autoScrolledBoardSlug != uiState.activeBoardSlug) {
                    autoScrolledBoardSlug = uiState.activeBoardSlug
                    val firstNonEmptyIdx = uiState.kanbanColumns.indexOfFirst { it.tasks.isNotEmpty() }
                    if (firstNonEmptyIdx > 0 && uiState.kanbanColumns.first().tasks.isEmpty()) {
                        laneListState.scrollToItem(firstNonEmptyIdx)
                    }
                }
            }

            val activeLaneIndex by remember(laneListState) {
                derivedStateOf { laneListState.firstVisibleItemIndex }
            }
            if (uiState.kanbanColumns.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    uiState.kanbanColumns.forEachIndexed { idx, col ->
                        val colLabel = formatKanbanColumnLabel(col.name, workflowLabels)
                        FilterChip(
                            selected = activeLaneIndex == idx,
                            onClick = {
                                coroutineScope.launch { laneListState.animateScrollToItem(idx) }
                            },
                            label = {
                                Text(
                                    text = "$colLabel (${col.tasks.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                        )
                    }
                }
            }

            LazyRow(
                state = laneListState,
                flingBehavior = rememberSnapFlingBehavior(lazyListState = laneListState),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    uiState.kanbanColumns,
                    key = { index, col -> "${col.name.ifBlank { "col" }}#$index" },
                ) { _, column ->
                    KanbanColumnLane(
                        column = column,
                        displayLabel = formatKanbanColumnLabel(column.name, workflowLabels),
                        workflowLabels = workflowLabels,
                        allowedTargets = uiState.allowedTransitionsFor(column.name),
                        onOpenTask = { task -> viewModel.openKanbanTaskDetail(task.id) },
                        onMoveTask = { task, dst -> viewModel.moveKanbanTask(task.id, dst) },
                    )
                }
            }
        }
    }

    if (showCreateBoardSheet) {
        CreateKanbanBoardSheet(
            isBusy = uiState.isBusy,
            onDismiss = { showCreateBoardSheet = false },
            onCreate = { slug, name, desc ->
                viewModel.createKanbanBoard(slug, name, desc) {
                    showCreateBoardSheet = false
                }
            },
        )
    }

    if (showCreateTaskSheet) {
        CreateKanbanTaskSheet(
            assigneeOptions = assigneeOptions,
            isBusy = uiState.isBusy,
            onDismiss = { showCreateTaskSheet = false },
            onCreate = { title, body, assignee, priority ->
                viewModel.createKanbanTask(title, body, assignee, priority) {
                    showCreateTaskSheet = false
                }
            },
        )
    }

    uiState.selectedTaskDetail?.let { detail ->
        KanbanTaskDetailSheet(
            detail = detail,
            workflowLabels = workflowLabels,
            assigneeOptions = assigneeOptions,
            taskLog = uiState.selectedTaskLog,
            isLoadingLog = uiState.isLoadingTaskLog,
            isBusy = uiState.isBusy,
            allowedMoveTargets = uiState.allowedTransitionsFor(detail.task?.status.orEmpty()),
            onDismiss = viewModel::closeKanbanTaskDetail,
            onMoveStatus = { target ->
                val taskId = detail.task?.id ?: return@KanbanTaskDetailSheet
                viewModel.moveKanbanTask(taskId, target)
            },
            onSaveEdits = { title, body, assignee, priority ->
                val taskId = detail.task?.id ?: return@KanbanTaskDetailSheet
                viewModel.updateKanbanTaskDetails(taskId, title, body, assignee, priority)
            },
            onAddComment = { comment, onSuccess ->
                val taskId = detail.task?.id ?: return@KanbanTaskDetailSheet
                viewModel.addKanbanComment(taskId, comment, onSuccess)
            },
            onLoadLog = {
                val taskId = detail.task?.id ?: return@KanbanTaskDetailSheet
                viewModel.loadKanbanTaskLog(taskId)
            },
            onDelete = {
                val taskId = detail.task?.id ?: return@KanbanTaskDetailSheet
                viewModel.deleteKanbanTask(taskId)
            },
            onOpenSession = { sessionId, title ->
                viewModel.closeKanbanTaskDetail()
                onOpenSession(
                    uiState.machine?.machineId.orEmpty(),
                    detail.task?.assignee ?: uiState.activeProfileName,
                    sessionId,
                    title,
                    detail.task?.modelOverride.orEmpty(),
                )
            },
        )
    }
}

@Composable
internal fun KanbanColumnLane(
    column: KanbanColumnSnapshot,
    displayLabel: String,
    workflowLabels: Map<String, String>,
    allowedTargets: List<String>,
    onOpenTask: (KanbanTaskCard) -> Unit,
    onMoveTask: (KanbanTaskCard, String) -> Unit,
) {
    val chromeInsets = LocalHyloFloatingChromeInsets.current
    val containerBottomClearance = chromeInsets.containerBottomPadding.takeIf { it > 0.dp }
        ?: LocalHyloFloatingBarInset.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(304.dp)
            .fillMaxHeight()
            .padding(bottom = containerBottomClearance)
            .testTag("kanban_column_lane_${column.name}"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = column.tasks.size.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            if (column.tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Empty",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        column.tasks,
                        key = { index, task -> "${task.id.ifBlank { "task" }}#$index" },
                    ) { _, task ->
                        KanbanTaskCardItem(
                            task = task,
                            workflowLabels = workflowLabels,
                            allowedTargets = allowedTargets,
                            onClick = { onOpenTask(task) },
                            onMove = { dst -> onMoveTask(task, dst) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KanbanTaskCardItem(
    task: KanbanTaskCard,
    workflowLabels: Map<String, String>,
    allowedTargets: List<String>,
    onClick: () -> Unit,
    onMove: (String) -> Unit,
) {
    var moveMenuExpanded by rememberSaveable(task.id) { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${RoutinesTestTags.KANBAN_TASK_CARD_PREFIX}${task.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (allowedTargets.isNotEmpty()) {
                    Box {
                        IconButton(
                            onClick = { moveMenuExpanded = true },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = "Move task",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        HyloSegmentedDropdownMenu(
                            expanded = moveMenuExpanded,
                            onDismissRequest = { moveMenuExpanded = false },
                        ) {
                            allowedTargets.forEach { target ->
                                HyloSegmentedMenuItem(
                                    text = "Move to ${formatKanbanColumnLabel(target, workflowLabels)}",
                                    onClick = {
                                        moveMenuExpanded = false
                                        onMove(target)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            val summaryText = task.latestSummary?.takeIf { it.isNotBlank() }
                ?: task.body?.takeIf { it.isNotBlank() }
            if (!summaryText.isNullOrBlank()) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!task.assignee.isNullOrBlank()) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "@${task.assignee}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (task.priority != 0) {
                    val (priorityBg, priorityFg) = kanbanPriorityColors(task.priority)
                    Surface(shape = CircleShape, color = priorityBg) {
                        Text(
                            text = "P${task.priority}",
                            style = MaterialTheme.typography.labelSmall,
                            color = priorityFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (task.commentCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ChatBubbleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = task.commentCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateKanbanBoardSheet(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (slug: String, name: String, description: String) -> Unit,
) {
    var slug by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Create Kanban Board", style = MaterialTheme.typography.titleLargeEmphasized)
            OutlinedTextField(
                value = slug,
                onValueChange = { slug = it },
                label = { Text("Board Slug (e.g. sprint-q2)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description (optional)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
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
                        onCreate(slug, name, description)
                    },
                    enabled = !isBusy && slug.isNotBlank(),
                ) { Text("Create Board") }
            }
        }
    }
}

@Composable
private fun CreateKanbanTaskSheet(
    assigneeOptions: List<String>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (title: String, body: String, assignee: String?, priority: Int) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var assignee by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableIntStateOf(0) }
    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("New Kanban Task", style = MaterialTheme.typography.titleLargeEmphasized)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Task Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RoutinesTestTags.KANBAN_TASK_TITLE_INPUT),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Instructions / Acceptance Criteria") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Assignee", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = assignee.isBlank(),
                    onClick = { assignee = "" },
                    label = { Text("Unassigned") },
                )
                assigneeOptions.forEach { option ->
                    FilterChip(
                        selected = assignee == option,
                        onClick = { assignee = option },
                        label = { Text("@$option") },
                    )
                }
            }
            Text("Priority", style = MaterialTheme.typography.labelMedium)
            HyloConnectedButtonGroup(
                items = listOf(0, 50, 80, 95),
                selectedItem = priority,
                onSelect = { priority = it },
                labelProvider = { value ->
                    when (value) {
                        50 -> "Medium"
                        80 -> "High"
                        95 -> "Urgent"
                        else -> "Normal"
                    }
                },
            )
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
                        onCreate(title, body, assignee.takeIf { it.isNotBlank() }, priority)
                    },
                    enabled = !isBusy && title.isNotBlank(),
                    modifier = Modifier.testTag(RoutinesTestTags.KANBAN_TASK_SUBMIT),
                ) { Text("Create Task") }
            }
        }
    }
}

@Composable
private fun KanbanTaskDetailSheet(
    detail: KanbanTaskDetailResponse,
    workflowLabels: Map<String, String>,
    assigneeOptions: List<String>,
    taskLog: KanbanTaskLogResponse?,
    isLoadingLog: Boolean,
    isBusy: Boolean,
    allowedMoveTargets: List<String>,
    onDismiss: () -> Unit,
    onMoveStatus: (String) -> Unit,
    onSaveEdits: (title: String, body: String, assignee: String?, priority: Int) -> Unit,
    onAddComment: (String, () -> Unit) -> Unit,
    onLoadLog: () -> Unit,
    onDelete: () -> Unit,
    onOpenSession: (sessionId: String, title: String) -> Unit,
) {
    val task = detail.task ?: return
    var isEditing by rememberSaveable(task.id) { mutableStateOf(false) }
    var title by rememberSaveable(task.id, task.title) { mutableStateOf(task.title) }
    var body by rememberSaveable(task.id, task.body) { mutableStateOf(task.body.orEmpty()) }
    var assignee by rememberSaveable(task.id, task.assignee) { mutableStateOf(task.assignee.orEmpty()) }
    var priorityDraft by rememberSaveable(task.id, task.priority) { mutableIntStateOf(task.priority) }
    var commentDraft by rememberSaveable(task.id) { mutableStateOf("") }
    var showDeleteConfirm by rememberSaveable(task.id) { mutableStateOf(false) }
    val allAssignees = remember(assigneeOptions, task.assignee) {
        (assigneeOptions + listOfNotNull(task.assignee?.trim()?.takeIf { it.isNotEmpty() })).distinct()
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = task.id,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(
                    onClick = {
                        if (isEditing) {
                            title = task.title
                            body = task.body.orEmpty()
                            assignee = task.assignee.orEmpty()
                            priorityDraft = task.priority
                            isEditing = false
                        } else {
                            isEditing = true
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    if (!isEditing) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(if (isEditing) "Cancel" else "Edit")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        text = formatKanbanColumnLabel(task.status, workflowLabels),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (!task.assignee.isNullOrBlank()) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "@${task.assignee}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                if (task.priority != 0) {
                    val (priorityBg, priorityFg) = kanbanPriorityColors(task.priority)
                    Surface(shape = CircleShape, color = priorityBg) {
                        Text(
                            text = "P${task.priority}",
                            style = MaterialTheme.typography.labelSmall,
                            color = priorityFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (isEditing) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Body") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Assignee", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = assignee.isBlank(),
                        onClick = { assignee = "" },
                        label = { Text("Unassigned") },
                    )
                    allAssignees.forEach { option ->
                        FilterChip(
                            selected = assignee.equals(option, ignoreCase = true),
                            onClick = { assignee = option },
                            label = { Text("@$option") },
                        )
                    }
                }

                Text("Priority", style = MaterialTheme.typography.labelMedium)
                val presetValues = listOf(0 to "Normal", 50 to "Medium", 80 to "High", 95 to "Urgent")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presetValues.forEach { (value, label) ->
                        FilterChip(
                            selected = priorityDraft == value,
                            onClick = { priorityDraft = value },
                            label = { Text("$label ($value)") },
                        )
                    }
                    if (presetValues.none { it.first == priorityDraft }) {
                        FilterChip(
                            selected = true,
                            onClick = {},
                            label = { Text("P$priorityDraft") },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = {
                            title = task.title
                            body = task.body.orEmpty()
                            assignee = task.assignee.orEmpty()
                            priorityDraft = task.priority
                            isEditing = false
                        },
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSaveEdits(title, body, assignee.takeIf { it.isNotBlank() }, priorityDraft)
                            isEditing = false
                        },
                        enabled = !isBusy && title.isNotBlank(),
                    ) {
                        Text("Save")
                    }
                }
            } else {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )

                val bodyText = task.body?.trim().orEmpty()
                if (bodyText.isNotEmpty()) {
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            SelectionContainer {
                                MarkdownContent(
                                    markdown = bodyText,
                                    keyPrefix = "kanban_body_${task.id}",
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No description provided.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (allowedMoveTargets.isNotEmpty()) {
                Text("Move Column", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    allowedMoveTargets.forEach { target ->
                        OutlinedButton(
                            onClick = { onMoveStatus(target) },
                            enabled = !isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(formatKanbanColumnLabel(target, workflowLabels))
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onLoadLog,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Worker Log")
                }
                val linkedSessionId = task.sessionId
                if (!linkedSessionId.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onOpenSession(linkedSessionId, task.title) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Chat")
                    }
                }
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete")
                }
            }

            if (showDeleteConfirm) {
                AlertDialog(
                    onDismissRequest = { showDeleteConfirm = false },
                    title = { Text("Delete task?", style = MaterialTheme.typography.titleLargeEmphasized) },
                    text = {
                        Text(
                            text = "Permanently delete \"${task.title}\" from this board?",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showDeleteConfirm = false
                                onDelete()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text("Delete")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { showDeleteConfirm = false },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text("Cancel")
                        }
                    },
                )
            }

            if (isLoadingLog) {
                Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    HyloLoadingIndicator(contentDescription = "Loading worker log")
                }
            } else if (taskLog != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (taskLog.exists && taskLog.content.isNotBlank()) {
                            taskLog.content.takeLast(4000)
                        } else {
                            "No worker log recorded yet."
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            HorizontalDivider()

            Text(
                text = "Comments (${detail.comments.size})",
                style = MaterialTheme.typography.titleSmallEmphasized,
            )

            detail.comments.forEach { comment ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = comment.author.ifBlank { "dashboard" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        SelectionContainer {
                            MarkdownContent(
                                markdown = comment.body,
                                keyPrefix = "kanban_comment_${comment.id}",
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it },
                    placeholder = { Text("Add a comment…") },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(RoutinesTestTags.KANBAN_COMMENT_INPUT),
                )
                FilledTonalIconButton(
                    onClick = {
                        val text = commentDraft.trim()
                        if (text.isNotBlank()) {
                            onAddComment(text) { commentDraft = "" }
                        }
                    },
                    enabled = !isBusy && commentDraft.isNotBlank(),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(RoutinesTestTags.KANBAN_COMMENT_SEND),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send comment")
                }
            }
        }
    }
}

internal fun formatKanbanColumnLabel(
    key: String,
    workflowLabels: Map<String, String> = emptyMap(),
): String {
    workflowLabels[key]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val clean = key.trim()
    if (clean.isEmpty()) return ""
    return clean.split('_', '-', ' ')
        .filter { it.isNotBlank() }
        .joinToString(" ") { token ->
            token.replaceFirstChar { c -> c.uppercase() }
        }
}

@Composable
private fun kanbanPriorityColors(priority: Int): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    return when {
        priority >= 80 -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        priority >= 50 -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
}
