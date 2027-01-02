@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.color.HyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import java.util.Locale

internal fun resolveSubagentRows(
    tool: ToolCallItem,
    liveSubagents: List<SubagentSnapshot>,
): List<DelegateSubtaskItem> {
    val baseTasks = tool.delegateMeta?.tasks.orEmpty()
    val merged = if (baseTasks.isNotEmpty()) {
        baseTasks.map { task ->
            val match = liveSubagents.firstOrNull { snap ->
                (task.subagentId != null && snap.subagentId == task.subagentId) ||
                    (task.childSessionId != null && snap.childSessionId == task.childSessionId) ||
                    (!snap.goal.isNullOrBlank() && snap.goal.equals(task.goal, ignoreCase = true))
            }
            if (match == null) {
                task
            } else {
                task.copy(
                    subagentId = task.subagentId ?: match.subagentId.takeIf { it.isNotBlank() },
                    childSessionId = task.childSessionId ?: match.childSessionId,
                    model = task.model ?: match.model,
                    status = mapSnapshotStatus(match.status, fallback = task.status),
                    summary = match.lastTool?.takeIf { it.isNotBlank() && isSnapshotRunning(match.status) }
                        ?: task.summary
                        ?: match.lastTool,
                    toolCount = match.toolCount ?: task.toolCount,
                    depth = (match.depth ?: task.depth).coerceAtLeast(0),
                )
            }
        }
    } else {
        val fallbackGoal = tool.argSummary.takeIf { it.isNotBlank() } ?: "Delegated task"
        val matchingLive = liveSubagents.filter { !it.goal.isNullOrBlank() }
        if (matchingLive.isNotEmpty() && tool.isRunning) {
            matchingLive.map { snap ->
                DelegateSubtaskItem(
                    key = snap.subagentId.ifBlank { snap.childSessionId ?: fallbackGoal },
                    goal = snap.goal?.takeIf { it.isNotBlank() } ?: fallbackGoal,
                    subagentId = snap.subagentId.takeIf { it.isNotBlank() },
                    childSessionId = snap.childSessionId,
                    model = snap.model,
                    status = mapSnapshotStatus(snap.status, fallback = tool.status),
                    summary = snap.lastTool,
                    toolCount = snap.toolCount,
                    depth = (snap.depth ?: 0).coerceAtLeast(0),
                )
            }
        } else {
            listOf(
                DelegateSubtaskItem(
                    key = tool.id,
                    goal = fallbackGoal,
                    status = tool.status,
                    summary = tool.outputPreview,
                    durationSeconds = tool.durationSeconds,
                ),
            )
        }
    }

    val knownIds = merged.mapNotNull { it.subagentId }.toSet()
    val childExtras = liveSubagents
        .filter { snap -> snap.parentId != null && snap.parentId in knownIds && snap.subagentId !in knownIds }
        .map { snap ->
            DelegateSubtaskItem(
                key = snap.subagentId,
                goal = snap.goal?.takeIf { it.isNotBlank() } ?: "Nested subagent",
                subagentId = snap.subagentId.takeIf { it.isNotBlank() },
                childSessionId = snap.childSessionId,
                model = snap.model,
                status = mapSnapshotStatus(snap.status, fallback = ToolExecutionStatus.RUNNING),
                summary = snap.lastTool,
                toolCount = snap.toolCount,
                depth = (snap.depth ?: 1).coerceAtLeast(1),
            )
        }
    return merged + childExtras
}

private fun isSnapshotRunning(status: String?): Boolean {
    val norm = status?.trim()?.lowercase(Locale.ROOT).orEmpty()
    return norm == "running" || norm == "queued" || norm == "active" || norm == "starting"
}

private fun mapSnapshotStatus(
    raw: String?,
    fallback: ToolExecutionStatus,
): ToolExecutionStatus = when (raw?.trim()?.lowercase(Locale.ROOT)) {
    "running", "active", "starting" -> ToolExecutionStatus.RUNNING
    "queued", "pending" -> ToolExecutionStatus.GENERATING
    "completed", "done", "ok", "finished" -> ToolExecutionStatus.COMPLETED
    "failed", "error", "interrupted", "cancelled", "stopped" -> ToolExecutionStatus.FAILED
    else -> fallback
}

private fun subagentStatusColor(
    status: ToolExecutionStatus,
    colorScheme: ColorScheme,
    semanticColors: HyloSemanticColors,
): Color = when (status) {
    ToolExecutionStatus.RUNNING, ToolExecutionStatus.GENERATING -> colorScheme.primary
    ToolExecutionStatus.COMPLETED -> semanticColors.success
    ToolExecutionStatus.FAILED -> colorScheme.error
}

/**
 * Quiet, collapsible inline timeline for `delegate_task` subagent runs.
 * Tapping a subtask peeks its live status/summary; tapping the peek opens [SubagentInspectorSheet]
 * directly in chat without leaving the conversation.
 */
@Composable
internal fun InlineSubagentTimeline(
    tool: ToolCallItem,
    liveSubagents: List<SubagentSnapshot>,
    onLoadSubagentTail: (suspend (String) -> SubagentTailResult?)? = null,
    onStopSubagent: ((String) -> Unit)? = null,
    onSteerSubagent: ((String, String) -> Unit)? = null,
    onOpenChildSession: ((String, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val rows = remember(tool, liveSubagents) { resolveSubagentRows(tool, liveSubagents) }
    if (rows.isEmpty()) return

    val colorScheme = MaterialTheme.colorScheme
    val semanticColors = LocalHyloSemanticColors.current
    val metaInk = colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    val railColor = colorScheme.outlineVariant.copy(alpha = 0.65f)
    val anyLive = rows.any { it.status == ToolExecutionStatus.RUNNING || it.status == ToolExecutionStatus.GENERATING }

    var groupExpanded by rememberSaveable("subagent_group_${tool.id}") { mutableStateOf(anyLive) }
    var expandedRowKey by rememberSaveable("subagent_row_${tool.id}") { mutableStateOf<String?>(null) }
    var inspectedTaskKey by rememberSaveable("subagent_inspect_${tool.id}") { mutableStateOf<String?>(null) }

    val chevronRotation by animateFloatAsState(
        targetValue = if (groupExpanded) 180f else 0f,
        animationSpec = HyloMotion.effectsFast(),
        label = "subagent_group_chevron",
    )

    val groupStateDesc = stringResource(
        if (groupExpanded) R.string.chat_subagent_expanded else R.string.chat_subagent_collapsed,
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.58f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) {
                        groupExpanded = !groupExpanded
                        if (groupExpanded && expandedRowKey == null && rows.size == 1) {
                            expandedRowKey = rows.first().key
                        }
                    }
                    .semantics {
                        stateDescription = groupStateDesc
                    }
                    .padding(horizontal = 12.dp)
                    .testTag("${ChatTestTags.CHAT_SUBAGENT_GROUP_PREFIX}${tool.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = if (anyLive) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = pluralStringResource(R.plurals.chat_subagent_count, rows.size, rows.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (anyLive) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(14.dp),
                        contentDescription = stringResource(R.string.chat_subagent_running_cd),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = metaInk,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = groupExpanded,
                enter = chatSmoothExpandEnter(),
                exit = chatSmoothExpandExit(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        rows.forEachIndexed { idx, task ->
                            key(task.key) {
                                val rowExpanded = expandedRowKey == task.key
                                val isLive = task.status == ToolExecutionStatus.RUNNING ||
                                    task.status == ToolExecutionStatus.GENERATING
                                val tint = subagentStatusColor(task.status, colorScheme, semanticColors)
                                val nestedIndent = (task.depth.coerceAtMost(3) * 12).dp
                                val hasPrevious = idx > 0
                                val hasNext = idx < rows.lastIndex

                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Canvas(modifier = Modifier.matchParentSize()) {
                                        val inset = 14.dp.toPx()
                                        val x = if (layoutDirection == LayoutDirection.Ltr) inset else size.width - inset
                                        val iconTop = 14.dp.toPx()
                                        val iconBottom = 34.dp.toPx()
                                        if (hasPrevious) {
                                            drawLine(railColor, Offset(x, 0f), Offset(x, iconTop), strokeWidth = 1.dp.toPx())
                                        }
                                        if (hasNext) {
                                            drawLine(railColor, Offset(x, iconBottom), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                                        }
                                    }

                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                .clip(HyloShapeTokens.Small)
                                                .clickable(role = Role.Button) {
                                                    expandedRowKey = if (rowExpanded) null else task.key
                                                }
                                                .padding(start = 6.dp, end = 4.dp)
                                                .testTag("${ChatTestTags.CHAT_SUBAGENT_ROW_PREFIX}${task.key}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier.size(16.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (isLive) {
                                                    HyloLoadingIndicator(
                                                        modifier = Modifier.size(13.dp),
                                                        contentDescription = stringResource(R.string.chat_subagent_status_running_cd),
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = if (task.status == ToolExecutionStatus.FAILED) {
                                                            Icons.Rounded.Close
                                                        } else {
                                                            Icons.Rounded.Check
                                                        },
                                                        contentDescription = null,
                                                        tint = tint,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                            Text(
                                                text = task.goal,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                color = colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(start = nestedIndent),
                                            )
                                            if (isLive && task.subagentId != null && onStopSubagent != null) {
                                                IconButton(
                                                    onClick = { onStopSubagent(task.subagentId) },
                                                    modifier = Modifier
                                                        .size(HyloMotion.MinimumTouchTarget)
                                                        .testTag("${ChatTestTags.CHAT_SUBAGENT_STOP_PREFIX}${task.subagentId}"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Stop,
                                                        contentDescription = stringResource(R.string.chat_subagent_stop_cd),
                                                        tint = colorScheme.error,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            Icon(
                                                imageVector = if (rowExpanded) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = metaInk,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }

                                        AnimatedVisibility(
                                            visible = rowExpanded,
                                            enter = chatSmoothExpandEnter(),
                                            exit = chatSmoothExpandExit(),
                                        ) {
                                            val metaText = formatSubagentMeta(task)
                                            val previewLine = task.summary?.takeIf { it.isNotBlank() }
                                                ?: stringResource(
                                                    if (isLive) {
                                                        R.string.chat_subagent_running_background
                                                    } else {
                                                        R.string.chat_subagent_tap_to_inspect
                                                    },
                                                )
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 30.dp + nestedIndent, end = 6.dp, bottom = 6.dp)
                                                    .clip(HyloShapeTokens.Small)
                                                    .clickable(role = Role.Button) {
                                                        inspectedTaskKey = task.key
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Text(
                                                    text = previewLine,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (task.status == ToolExecutionStatus.FAILED) {
                                                        colorScheme.error
                                                    } else {
                                                        colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    if (metaText.isNotEmpty()) {
                                                        Text(
                                                            text = metaText,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = HyloMonoFontFamily,
                                                                fontFeatureSettings = "tnum",
                                                            ),
                                                            color = metaInk,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                    }
                                                    Text(
                                                        text = stringResource(R.string.chat_subagent_inspect),
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                        ),
                                                        color = colorScheme.primary,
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
    }

    val inspectedTask = inspectedTaskKey?.let { key -> rows.firstOrNull { it.key == key } }
    if (inspectedTask != null) {
        SubagentInspectorSheet(
            task = inspectedTask,
            onLoadTail = onLoadSubagentTail,
            onStop = onStopSubagent,
            onSteer = onSteerSubagent,
            onOpenChildSession = onOpenChildSession,
            onDismiss = { inspectedTaskKey = null },
        )
    }
}

@Composable
private fun formatSubagentMeta(task: DelegateSubtaskItem): String = listOfNotNull(
    task.model?.substringAfterLast('/')?.takeIf { it.isNotBlank() },
    task.durationSeconds?.let { String.format(Locale.US, "%.1fs", it) },
    task.toolCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.chat_subagent_tools_count, it, it) },
).joinToString(" · ")

@Composable
internal fun SubagentInspectorSheet(
    task: DelegateSubtaskItem,
    onLoadTail: (suspend (String) -> SubagentTailResult?)?,
    onStop: ((String) -> Unit)?,
    onDismiss: () -> Unit,
    onSteer: ((String, String) -> Unit)? = null,
    onOpenChildSession: ((String, String) -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val colorScheme = MaterialTheme.colorScheme
    val metaInk = colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    val isLive = task.status == ToolExecutionStatus.RUNNING || task.status == ToolExecutionStatus.GENERATING
    val latestLoadTail by rememberUpdatedState(onLoadTail)

    var tailResult by remember(task.subagentId) { mutableStateOf<SubagentTailResult?>(null) }
    var isLoadingTail by remember(task.subagentId) { mutableStateOf(task.subagentId != null && onLoadTail != null) }
    var steerDraft by rememberSaveable(task.subagentId ?: task.key) { mutableStateOf("") }

    LaunchedEffect(task.subagentId, isLive) {
        val subId = task.subagentId ?: return@LaunchedEffect
        val loader = latestLoadTail ?: return@LaunchedEffect
        while (true) {
            val loaded = loader(subId)
            if (loaded != null) {
                tailResult = loaded
            }
            isLoadingTail = false
            if (!isLive) break
            delay(2_500L)
        }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_SUBAGENT_INSPECTOR_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.chat_subagent_transcript_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = task.goal,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_subagent_transcript_close_cd),
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val statusWord = stringResource(
                    when (task.status) {
                        ToolExecutionStatus.GENERATING -> R.string.chat_subagent_status_queued
                        ToolExecutionStatus.RUNNING -> R.string.chat_subagent_status_running
                        ToolExecutionStatus.COMPLETED -> R.string.chat_subagent_status_completed
                        ToolExecutionStatus.FAILED -> R.string.chat_subagent_status_failed
                    },
                )
                val meta = formatSubagentMeta(task)
                Text(
                    text = if (meta.isEmpty()) {
                        statusWord
                    } else {
                        stringResource(R.string.chat_subagent_status_with_meta, statusWord, meta)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    color = metaInk,
                    modifier = Modifier.weight(1f),
                )
                if (!task.childSessionId.isNullOrBlank() && onOpenChildSession != null) {
                    FilledTonalButton(
                        onClick = {
                            val childId = task.childSessionId
                            onDismiss()
                            onOpenChildSession(childId, task.goal)
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("chat_subagent_open_session"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.chat_subagent_open_session), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (isLive && task.subagentId != null && onStop != null) {
                    OutlinedButton(
                        onClick = { onStop(task.subagentId) },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            tint = colorScheme.error,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.chat_subagent_stop),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.error,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant.copy(alpha = 0.55f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_subagent_task_heading),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                                letterSpacing = 0.6.sp,
                            ),
                            color = metaInk,
                        )
                        SelectionContainer {
                            Text(
                                text = task.goal,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface,
                            )
                        }
                    }
                }

                when {
                    isLoadingTail -> {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(16.dp),
                                contentDescription = stringResource(R.string.chat_subagent_loading_transcript_cd),
                            )
                            Text(
                                text = stringResource(R.string.chat_subagent_loading_transcript),
                                style = MaterialTheme.typography.bodySmall,
                                color = metaInk,
                            )
                        }
                    }
                    !tailResult?.text.isNullOrBlank() -> {
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = tailResult!!.text.trim(),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        lineHeight = 17.5.sp,
                                    ),
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }
                    !task.summary.isNullOrBlank() -> {
                        MarkdownContent(
                            markdown = task.summary,
                            keyPrefix = "subagent_summary_${task.key}",
                            linkPreviewsEnabled = false,
                        )
                    }
                    else -> {
                        Text(
                            text = stringResource(
                                if (isLive) {
                                    R.string.chat_subagent_waiting_output
                                } else {
                                    R.string.chat_subagent_no_output
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = metaInk,
                        )
                    }
                }
            }

            if (isLive && task.subagentId != null && onSteer != null) {
                HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant.copy(alpha = 0.55f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = steerDraft,
                        onValueChange = { steerDraft = it },
                        placeholder = { Text(stringResource(R.string.chat_subagent_steer_placeholder)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_subagent_steer_input"),
                    )
                    Button(
                        onClick = {
                            val message = steerDraft.trim()
                            if (message.isNotEmpty()) {
                                onSteer(task.subagentId, message)
                                steerDraft = ""
                            }
                        },
                        enabled = steerDraft.isNotBlank(),
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("chat_subagent_steer_send"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.chat_subagent_steer_action))
                    }
                }
            }
        }
    }
}
