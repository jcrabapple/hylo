@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.chat

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pixelmark.hylo.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.pixelmark.hylo.core.designsystem.color.HyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import java.util.Locale
import kotlin.math.roundToLong

private const val LONG_REASONING_CHAR_THRESHOLD = 480
private const val LONG_REASONING_LINE_THRESHOLD = 8
private const val LONG_TOOL_OUTPUT_CHAR_THRESHOLD = 1_600
private const val LONG_TOOL_OUTPUT_LINE_THRESHOLD = 28
private const val INLINE_TOOL_OUTPUT_MAX_LINES = 24

internal fun isLongToolOutput(text: String): Boolean =
    text.length > LONG_TOOL_OUTPUT_CHAR_THRESHOLD ||
        text.lineSequence().count() > LONG_TOOL_OUTPUT_LINE_THRESHOLD

/**
 * Critically damped expand/collapse transitions for in-chat accordions so disclosures glide
 * smoothly without bouncing surrounding messages inside `LazyColumn`.
 */
@Composable
internal fun chatSmoothExpandEnter(): EnterTransition = HyloMotion.accordionEnter()

@Composable
internal fun chatSmoothExpandExit(): ExitTransition = HyloMotion.accordionExit()

internal fun toolCategoryIcon(name: String): ImageVector {
    val n = name.trim().lowercase(Locale.ROOT)
    return when {
        n == "terminal" || n == "process" || n == "execute_code" || n.contains("shell") || n.contains("bash") ->
            Icons.Rounded.Terminal
        n == "patch" || n == "write_file" || n.contains("edit") || n.contains("diff") ->
            Icons.Rounded.Edit
        n == "read_file" || n.contains("file") ->
            Icons.Rounded.Description
        n == "search_files" || n == "session_search" || n.contains("search") || n.contains("grep") ->
            Icons.Rounded.Search
        n.startsWith("web_") || n.startsWith("browser_") || n.contains("fetch") || n.contains("http") ->
            Icons.Rounded.Language
        n.contains("image") || n.contains("vision") ->
            Icons.Rounded.Image
        n.contains("memory") || n.contains("skill") ->
            Icons.Rounded.Psychology
        isDelegateTaskToolName(n) || isAgentPingToolName(n) ->
            Icons.Rounded.SmartToy
        n.contains("code") ->
            Icons.Rounded.Code
        else -> Icons.Rounded.Build
    }
}

internal fun computeToolTimelineOffsets(tools: List<ToolCallItem>): List<String?> {
    val origin = tools.mapNotNull { it.startedAtMs }.minOrNull() ?: return List(tools.size) { null }
    return tools.map { tool ->
        val started = tool.startedAtMs
        if (started == null || started < origin) {
            null
        } else {
            val tenths = ((started - origin) / 100.0).roundToLong().coerceAtLeast(0L)
            val seconds = tenths / 10L
            when {
                seconds >= 3600L -> "+${seconds / 3600L}h ${(seconds / 60L) % 60L}m"
                seconds >= 60L -> "+${seconds / 60L}m ${seconds % 60L}s"
                else -> "+$seconds.${tenths % 10L}s"
            }
        }
    }
}

internal fun isLongReasoningSection(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.length > LONG_REASONING_CHAR_THRESHOLD) return true
    return trimmed.lineSequence().count() > LONG_REASONING_LINE_THRESHOLD
}

private fun toolStatusColor(
    status: ToolExecutionStatus,
    colorScheme: ColorScheme,
    semanticColors: HyloSemanticColors,
): Color = when (status) {
    ToolExecutionStatus.RUNNING, ToolExecutionStatus.GENERATING -> colorScheme.primary
    ToolExecutionStatus.COMPLETED -> semanticColors.success
    ToolExecutionStatus.FAILED -> colorScheme.error
}

private fun toolStatusLabel(status: ToolExecutionStatus): String = when (status) {
    ToolExecutionStatus.GENERATING -> "Generating"
    ToolExecutionStatus.RUNNING -> "Running"
    ToolExecutionStatus.COMPLETED -> "Completed"
    ToolExecutionStatus.FAILED -> "Failed"
}

private fun formatToolDurationBadge(tool: ToolCallItem): String = when (tool.status) {
    ToolExecutionStatus.GENERATING -> "gen"
    ToolExecutionStatus.RUNNING -> tool.progressPercent?.let { "$it%" } ?: "run"
    ToolExecutionStatus.COMPLETED -> tool.durationSeconds?.let { dur ->
        if (dur < 60.0) {
            String.format(Locale.US, "%.1fs", dur)
        } else {
            val totalSec = dur.roundToLong()
            "${totalSec / 60L}m ${totalSec % 60L}s"
        }
    } ?: "done"
    ToolExecutionStatus.FAILED -> "failed"
}

private fun formatCompactToolTitle(tool: ToolCallItem): String {
    val arg = tool.argSummary.trim()
    return if (arg.isNotEmpty()) "${tool.name} · $arg" else tool.name
}

private fun normalizeSingleLineSnippet(raw: String?): String? = raw
    ?.lineSequence()
    ?.map { it.trim() }
    ?.firstOrNull { it.isNotEmpty() }
    ?.replace(Regex("\\s+"), " ")
    ?.takeIf { it.isNotEmpty() }

/**
 * Formats a compact single-line preview of the currently running tool call(s) for the collapsed
 * tool header row so live activity stays informative without expanding the chat layout.
 */
internal fun formatRunningToolsPreview(runningTools: List<ToolCallItem>): String? {
    if (runningTools.isEmpty()) return null
    if (runningTools.size == 1) {
        val tool = runningTools.single()
        return normalizeSingleLineSnippet(tool.argSummary)
            ?: normalizeSingleLineSnippet(tool.outputPreview)
    }

    val namedTools = runningTools.map { tool ->
        val cleanName = tool.name.trim().takeIf { it.isNotEmpty() && it != "tool_call" }
        val snippet = normalizeSingleLineSnippet(tool.argSummary)
            ?: normalizeSingleLineSnippet(tool.outputPreview)
        cleanName to snippet
    }

    val distinctNames = namedTools.mapNotNull { it.first }.distinct()
    if (distinctNames.size == 1 && namedTools.all { it.first == distinctNames.single() }) {
        val snippets = namedTools.mapNotNull { it.second }
        return if (snippets.isNotEmpty()) {
            "${distinctNames.single()} · ${snippets.joinToString(", ")}"
        } else {
            distinctNames.single()
        }
    }

    val entries = namedTools.mapNotNull { (name, snippet) -> name ?: snippet }
    return entries.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

/**
 * Overlapping mini category icon discs used in collapsed tool/activity summaries.
 */
@Composable
internal fun OverlappingToolKindIcons(
    tools: List<ToolCallItem>,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val icons = remember(tools) {
        tools.map { toolCategoryIcon(it.name) }.distinct().take(3)
    }
    if (icons.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy((-6).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icons.forEach { icon ->
            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.5.dp, colorScheme.surfaceContainer),
                modifier = Modifier.size(22.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
    }
}

/**
 * Quiet vertical connector timeline for all tool calls inside a turn.
 *
 * Shown only when the user expands the collapsed tool summary bar (or opens a folded finished
 * turn); tapping any step opens [ToolDetailsSheet] focused on that tool.
 */
@Composable
internal fun CompactToolTimeline(
    tools: List<ToolCallItem>,
    turnKey: String,
    modifier: Modifier = Modifier,
    onLoadFullToolOutput: ((ToolCallItem) -> Unit)? = null,
) {
    if (tools.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val metaInk = colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    val railColor = colorScheme.outlineVariant.copy(alpha = 0.65f)
    var selectedToolId by rememberSaveable("tool_details_$turnKey") { mutableStateOf<String?>(null) }

    val allOffsets = remember(tools) { computeToolTimelineOffsets(tools) }
    val showOffsets = remember(allOffsets) { allOffsets.any { it != null } }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        tools.forEachIndexed { idx, tool ->
            key(tool.id) {
                val hasPrevious = idx > 0
                val hasNext = idx < tools.lastIndex
                val statusColor = toolStatusColor(tool.status, colorScheme, LocalHyloSemanticColors.current)
                val badge = formatToolDurationBadge(tool)

                Box(modifier = Modifier.fillMaxWidth()) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val inset = 12.dp.toPx()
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

                    Icon(
                        imageVector = toolCategoryIcon(tool.name),
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 5.dp, top = 16.dp)
                            .size(14.dp),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .clip(HyloShapeTokens.Small)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Inspect tool details",
                            ) {
                                selectedToolId = tool.id
                            }
                            .semantics(mergeDescendants = true) {
                                stateDescription = toolStatusLabel(tool.status)
                            }
                            .padding(start = 28.dp, end = 4.dp, top = 12.dp, bottom = 10.dp)
                            .testTag("${ChatTestTags.CHAT_TOOL_TIMELINE_ROW_PREFIX}${tool.id}"),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showOffsets) {
                                Text(
                                    text = allOffsets[idx].orEmpty(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = metaInk,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 38.dp),
                                )
                            }
                            Text(
                                text = formatCompactToolTitle(tool),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (tool.status == ToolExecutionStatus.FAILED) colorScheme.error else metaInk,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = metaInk.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val activeDetailId = selectedToolId
    if (activeDetailId != null) {
        ToolDetailsSheet(
            tools = tools,
            initialToolId = activeDetailId,
            onDismiss = { selectedToolId = null },
            onLoadFullToolOutput = onLoadFullToolOutput,
        )
    }
}

/**
 * Dedicated inspection sheet for all tool calls in a turn, allowing users to read and copy full
 * input arguments, inline diffs, and outputs without bloating the chat timeline.
 */
@Composable
internal fun ToolDetailsSheet(
    tools: List<ToolCallItem>,
    initialToolId: String,
    onDismiss: () -> Unit,
    onLoadFullToolOutput: ((ToolCallItem) -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val colorScheme = MaterialTheme.colorScheme
    val metaInk = colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    val offsets = remember(tools) { computeToolTimelineOffsets(tools) }
    val showOffsets = remember(offsets) { offsets.any { it != null } }
    var expandedIds by rememberSaveable(initialToolId) { mutableStateOf(listOf(initialToolId)) }
    var viewerToolId by rememberSaveable(initialToolId) { mutableStateOf<String?>(null) }
    var viewerSection by rememberSaveable(initialToolId) { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_TOOL_DETAILS_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_tool_details_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Text(
                    text = pluralStringResource(R.plurals.chat_tool_calls_count, tools.size, tools.size),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    color = metaInk,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_tool_details_close_cd),
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant.copy(alpha = 0.55f))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(tools, key = { _, it -> it.id }) { index, tool ->
                    val isExpanded = tool.id in expandedIds
                    val expandStateDesc = stringResource(
                        if (isExpanded) R.string.chat_tool_expanded else R.string.chat_tool_collapsed,
                    )
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (isExpanded) 180f else 0f,
                        animationSpec = HyloMotion.effectsFast(),
                        label = "tool_detail_chevron_${tool.id}",
                    )
                    Surface(
                        shape = HyloShapeTokens.Medium,
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .clickable(role = Role.Button) {
                                        expandedIds = if (isExpanded) {
                                            expandedIds - tool.id
                                        } else {
                                            expandedIds + tool.id
                                        }
                                    }
                                    .semantics {
                                        stateDescription = expandStateDesc
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = toolCategoryIcon(tool.name),
                                    contentDescription = null,
                                    tint = toolStatusColor(tool.status, colorScheme, LocalHyloSemanticColors.current),
                                    modifier = Modifier.size(16.dp),
                                )
                                if (showOffsets) {
                                    Text(
                                        text = offsets[index].orEmpty(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = metaInk,
                                    )
                                }
                                Text(
                                    text = formatCompactToolTitle(tool),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = formatToolDurationBadge(tool),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = if (tool.status == ToolExecutionStatus.FAILED) {
                                        colorScheme.error
                                    } else {
                                        metaInk
                                    },
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = metaInk,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(chevronRotation),
                                )
                            }

                            AnimatedVisibility(
                                visible = isExpanded,
                                enter = chatSmoothExpandEnter(),
                                exit = chatSmoothExpandExit(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    )
                                    val inputContent = tool.inputText?.takeIf { it.isNotBlank() }
                                        ?: tool.argSummary.takeIf { it.isNotBlank() }
                                    if (inputContent != null) {
                                        ToolDetailCodeSection(
                                            label = "Input",
                                            text = inputContent,
                                            openFullViewerTestTag = "${ChatTestTags.TOOL_OPEN_FULL_VIEWER_PREFIX}${tool.id}_input",
                                            onCopy = {
                                                coroutineScope.launch {
                                                    clipboard.setClipEntry(
                                                        ClipData.newPlainText("Tool input", inputContent).toClipEntry(),
                                                    )
                                                }
                                            },
                                            onOpenFullView = {
                                                viewerToolId = tool.id
                                                viewerSection = "Input"
                                            },
                                        )
                                    }
                                    val diffContent = tool.inlineDiff?.takeIf { it.isNotBlank() }
                                    if (diffContent != null) {
                                        ToolDetailCodeSection(
                                            label = "Diff",
                                            text = diffContent,
                                            openFullViewerTestTag = "${ChatTestTags.TOOL_OPEN_FULL_VIEWER_PREFIX}${tool.id}_diff",
                                            onCopy = {
                                                coroutineScope.launch {
                                                    clipboard.setClipEntry(
                                                        ClipData.newPlainText("Tool diff", diffContent).toClipEntry(),
                                                    )
                                                }
                                            },
                                            onOpenFullView = {
                                                viewerToolId = tool.id
                                                viewerSection = "Diff"
                                            },
                                        )
                                    }
                                    val outputContent = tool.effectiveOutput?.takeIf { it.isNotBlank() }
                                    val outputLabel = if (tool.status == ToolExecutionStatus.FAILED) "Error" else "Output"
                                    val showLoadFullOutput = tool.needsFullOutputFetch && onLoadFullToolOutput != null
                                    if (outputContent != null) {
                                        ToolDetailCodeSection(
                                            label = outputLabel,
                                            text = outputContent,
                                            isError = tool.status == ToolExecutionStatus.FAILED,
                                            openFullViewerTestTag = "${ChatTestTags.TOOL_OPEN_FULL_VIEWER_PREFIX}${tool.id}",
                                            loadFullOutputTestTag = "${ChatTestTags.TOOL_LOAD_FULL_OUTPUT_PREFIX}${tool.id}",
                                            showLoadFullOutput = showLoadFullOutput,
                                            isLoadingFullOutput = tool.isLoadingFullOutput,
                                            fullOutputError = tool.fullOutputError,
                                            onLoadFullOutput = onLoadFullToolOutput?.let { callback -> { callback(tool) } },
                                            onCopy = {
                                                coroutineScope.launch {
                                                    clipboard.setClipEntry(
                                                        ClipData.newPlainText(
                                                            if (tool.status == ToolExecutionStatus.FAILED) "Tool error" else "Tool output",
                                                            outputContent,
                                                        ).toClipEntry(),
                                                    )
                                                }
                                            },
                                            onOpenFullView = {
                                                viewerToolId = tool.id
                                                viewerSection = outputLabel
                                            },
                                        )
                                    } else if (showLoadFullOutput || !tool.fullOutputError.isNullOrBlank()) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (showLoadFullOutput) {
                                                ToolLoadFullOutputButton(
                                                    isLoading = tool.isLoadingFullOutput,
                                                    testTag = "${ChatTestTags.TOOL_LOAD_FULL_OUTPUT_PREFIX}${tool.id}",
                                                    onClick = { onLoadFullToolOutput(tool) },
                                                )
                                            }
                                            if (!tool.fullOutputError.isNullOrBlank()) {
                                                Text(
                                                    text = tool.fullOutputError,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    if (
                                        inputContent == null &&
                                        diffContent == null &&
                                        outputContent == null &&
                                        !showLoadFullOutput &&
                                        tool.fullOutputError.isNullOrBlank()
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (tool.isRunning) {
                                                    R.string.chat_tool_waiting_output
                                                } else {
                                                    R.string.chat_tool_no_details
                                                },
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = metaInk,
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

    val activeViewerToolId = viewerToolId
    val activeViewerSection = viewerSection
    if (activeViewerToolId != null && activeViewerSection != null) {
        val viewerTool = tools.firstOrNull { it.id == activeViewerToolId }
        val viewerText = when (activeViewerSection) {
            "Input" -> viewerTool?.inputText?.takeIf { it.isNotBlank() } ?: viewerTool?.argSummary
            "Diff" -> viewerTool?.inlineDiff
            else -> viewerTool?.effectiveOutput
        }?.takeIf { it.isNotBlank() }
        if (viewerTool != null && viewerText != null) {
            FullToolOutputSheet(
                toolName = viewerTool.name,
                sectionLabel = activeViewerSection,
                text = viewerText,
                isError = activeViewerSection == "Error" ||
                    (activeViewerSection == "Output" && viewerTool.status == ToolExecutionStatus.FAILED),
                onDismiss = {
                    viewerToolId = null
                    viewerSection = null
                },
            )
        }
    }
}

@Composable
private fun ToolLoadFullOutputButton(
    isLoading: Boolean,
    testTag: String?,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = !isLoading,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .let { mod -> if (testTag != null) mod.testTag(testTag) else mod },
    ) {
        if (isLoading) {
            HyloLoadingIndicator(
                modifier = Modifier.size(16.dp),
                contentDescription = stringResource(R.string.chat_tool_loading_full_output_cd),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.chat_tool_loading_full_output),
                style = MaterialTheme.typography.labelMedium,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.chat_tool_load_full_output),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun ToolDetailCodeSection(
    label: String,
    text: String,
    isError: Boolean = false,
    openFullViewerTestTag: String? = null,
    loadFullOutputTestTag: String? = null,
    showLoadFullOutput: Boolean = false,
    isLoadingFullOutput: Boolean = false,
    fullOutputError: String? = null,
    onLoadFullOutput: (() -> Unit)? = null,
    onCopy: () -> Unit,
    onOpenFullView: (() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isLong = remember(text) { isLongToolOutput(text) }
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400L)
            copied = false
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = HyloMonoFontFamily,
                    letterSpacing = 0.6.sp,
                ),
                color = if (isError) colorScheme.error else colorScheme.onSurfaceVariant,
            )
            IconButton(
                onClick = {
                    copied = true
                    onCopy()
                },
                modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.chat_tool_copy_section_cd, label),
                    tint = if (copied) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Surface(
            shape = HyloShapeTokens.Small,
            color = colorScheme.surfaceContainerLowest,
            border = BorderStroke(
                1.dp,
                if (isError) colorScheme.error.copy(alpha = 0.4f) else colorScheme.outlineVariant.copy(alpha = 0.5f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = HyloMonoFontFamily,
                        lineHeight = 17.5.sp,
                    ),
                    color = if (isError) colorScheme.error else colorScheme.onSurface,
                    maxLines = if (isLong) INLINE_TOOL_OUTPUT_MAX_LINES else Int.MAX_VALUE,
                    overflow = if (isLong) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        if ((isLong && onOpenFullView != null) || (showLoadFullOutput && onLoadFullOutput != null)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isLong && onOpenFullView != null) {
                    OutlinedButton(
                        onClick = onOpenFullView,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .let { mod ->
                                if (openFullViewerTestTag != null) mod.testTag(openFullViewerTestTag) else mod
                            },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.chat_tool_open_full_view),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                if (showLoadFullOutput && onLoadFullOutput != null) {
                    ToolLoadFullOutputButton(
                        isLoading = isLoadingFullOutput,
                        testTag = loadFullOutputTestTag,
                        onClick = onLoadFullOutput,
                    )
                }
            }
        }
        if (!fullOutputError.isNullOrBlank()) {
            Text(
                text = fullOutputError,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/**
 * Full-height monospace viewer sheet for long tool inputs, diffs, outputs, or errors, with a
 * line-wrap toggle supporting both wrapped reading and horizontal-scrolling raw log inspection.
 */
@Composable
internal fun FullToolOutputSheet(
    toolName: String,
    sectionLabel: String,
    text: String,
    onDismiss: () -> Unit,
    isError: Boolean = false,
    initialWrapLines: Boolean = true,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val colorScheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    var wrapLines by rememberSaveable(toolName, sectionLabel, initialWrapLines) {
        mutableStateOf(initialWrapLines)
    }
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400L)
            copied = false
        }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.TOOL_FULL_OUTPUT_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = toolName,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = sectionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isError) colorScheme.error else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val wrapStateDesc = stringResource(
                    if (wrapLines) R.string.chat_tool_line_wrap_on else R.string.chat_tool_line_wrap_off,
                )
                IconButton(
                    onClick = { wrapLines = !wrapLines },
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .semantics {
                            stateDescription = wrapStateDesc
                        }
                        .testTag(ChatTestTags.TOOL_FULL_OUTPUT_WRAP_TOGGLE),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.WrapText,
                        contentDescription = stringResource(
                            if (wrapLines) {
                                R.string.chat_tool_disable_line_wrap_cd
                            } else {
                                R.string.chat_tool_enable_line_wrap_cd
                            },
                        ),
                        tint = if (wrapLines) colorScheme.primary else colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        copied = true
                        coroutineScope.launch {
                            clipboard.setClipEntry(
                                ClipData.newPlainText("$toolName $sectionLabel", text).toClipEntry(),
                            )
                        }
                    },
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.chat_tool_copy_full_section_cd, sectionLabel),
                        tint = if (copied) colorScheme.primary else colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_tool_close_full_viewer_cd),
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant.copy(alpha = 0.55f))

            val verticalScrollState = rememberScrollState()
            val horizontalScrollState = rememberScrollState()
            Surface(
                shape = HyloShapeTokens.Small,
                color = colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    1.dp,
                    if (isError) colorScheme.error.copy(alpha = 0.4f) else colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(vertical = 12.dp),
            ) {
                val bodyModifier = if (wrapLines) {
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(verticalScrollState)
                        .padding(12.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(verticalScrollState)
                        .horizontalScroll(horizontalScrollState)
                        .padding(12.dp)
                }
                Box(modifier = bodyModifier) {
                    SelectionContainer {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = HyloMonoFontFamily,
                                lineHeight = 18.sp,
                            ),
                            color = if (isError) colorScheme.error else colorScheme.onSurface,
                            softWrap = wrapLines,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Selectable reasoning block that avoids nested-scroll traps inside `LazyColumn`:
 * short thoughts expand inline with `SelectionContainer`; long thoughts show a crisp preview and
 * open [LongSectionDetailsSheet] for comfortable full-screen reading.
 */
@Composable
internal fun AdaptiveReasoningBody(
    turnKey: String,
    reasoningText: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isLong = remember(reasoningText, isStreaming) {
        !isStreaming && isLongReasoningSection(reasoningText)
    }
    var showFullSheet by rememberSaveable("reasoning_sheet_$turnKey") { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .heightIn(min = 24.dp)
                    .background(colorScheme.primary.copy(alpha = 0.42f)),
            )
            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(
                    text = reasoningText.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = if (isLong) 6 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isLong) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clip(HyloShapeTokens.Small)
                    .clickable(role = Role.Button) { showFullSheet = true }
                    .padding(horizontal = 4.dp)
                    .testTag("${ChatTestTags.CHAT_REASONING_OPEN_DETAILS_PREFIX}$turnKey"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.chat_tool_read_full_thought),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }

    if (showFullSheet) {
        LongSectionDetailsSheet(
            title = "Thought process",
            markdownBody = reasoningText.trim(),
            onDismiss = { showFullSheet = false },
            testTag = ChatTestTags.CHAT_REASONING_DETAILS_SHEET,
        )
    }
}

/**
 * Reusable full-height readable details sheet for long Reasoning, Routine, or System sections.
 */
@Composable
internal fun LongSectionDetailsSheet(
    title: String,
    markdownBody: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    testTag: String = ChatTestTags.CHAT_REASONING_DETAILS_SHEET,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val colorScheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    var copied by remember(markdownBody) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400L)
            copied = false
        }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        copied = true
                        coroutineScope.launch {
                            clipboard.setClipEntry(
                                ClipData.newPlainText(title, markdownBody).toClipEntry(),
                            )
                        }
                    },
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.chat_tool_copy_text_cd),
                        tint = if (copied) colorScheme.primary else colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_tool_close_details_cd),
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant.copy(alpha = 0.55f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 14.dp),
            ) {
                MarkdownContent(
                    markdown = markdownBody,
                    keyPrefix = "long_details_${title.hashCode()}",
                    linkPreviewsEnabled = false,
                )
            }
        }
    }
}
