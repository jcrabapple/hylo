@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.host

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.core.protocol.LearningGraphNode
import app.pixelmark.hylo.core.protocol.LearningMemoryEntry
import app.pixelmark.hylo.core.protocol.LearningNodeReadResponse
import app.pixelmark.hylo.ui.chat.LiveBrowserSheet

@Composable
internal fun RuntimeAndMemoryPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    modifier: Modifier = Modifier,
) {
    val subModeScrollState = rememberScrollState()
    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(subModeScrollState)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RuntimeSubMode.entries.forEach { mode ->
                    val icon = when (mode) {
                        RuntimeSubMode.SUBAGENTS -> Icons.Rounded.Memory
                        RuntimeSubMode.PROCESSES -> Icons.Rounded.Terminal
                        RuntimeSubMode.MEMORY -> Icons.Rounded.Psychology
                        RuntimeSubMode.BROWSERS -> Icons.Rounded.Language
                    }
                    HostSubModePill(
                        label = mode.label,
                        selected = uiState.runtimeSubMode == mode,
                        icon = icon,
                        onClick = { viewModel.selectRuntimeSubMode(mode) },
                        modifier = Modifier.testTag("${HostControlTestTags.SUBMODE_PREFIX}${mode.name}"),
                    )
                }
            }
            if (subModeScrollState.canScrollForward) {
                Box(
                    modifier = Modifier.matchParentSize(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .fillMaxHeight()
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.surface,
                                    ),
                                ),
                            ),
                    )
                }
            }
        }

        when (uiState.runtimeSubMode) {
            RuntimeSubMode.SUBAGENTS -> SubagentsSubPane(uiState = uiState, viewModel = viewModel)
            RuntimeSubMode.PROCESSES -> BackgroundProcessesSubPane(uiState = uiState, viewModel = viewModel)
            RuntimeSubMode.MEMORY -> MemoryLearningGraphSubPane(uiState = uiState, viewModel = viewModel)
            RuntimeSubMode.BROWSERS -> BrowsersSubPane(uiState = uiState, viewModel = viewModel)
        }
    }
}

@Composable
private fun SubagentsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    var steerTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingInterruptTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "delegation_controls") {
            val status = uiState.delegationStatus
            val paused = status?.paused == true
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Subagent Command Center",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (paused) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = if (paused) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        ) {
                            val badgeText = when {
                                paused -> "Paused"
                                (status?.active?.size ?: 0) > 0 -> "Active"
                                else -> "Ready"
                            }
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }

                    if (status != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SubagentStatChip("Active: ${formatHostInt(status.active.size)}")
                            SubagentStatChip("Depth cap: ${formatHostInt(status.maxSpawnDepth)}")
                            SubagentStatChip("Max concurrent: ${formatHostInt(status.maxConcurrentChildren)}")
                        }
                    } else {
                        Text(
                            text = "Inspect, tail, steer, or interrupt delegated subagents",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    OutlinedButton(
                        onClick = viewModel::toggleDelegationPaused,
                        enabled = !uiState.isBusy,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Icon(
                            imageVector = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (paused) "Resume Spawns" else "Pause Spawns")
                    }
                }
            }
        }

        if (uiState.activeSubagentSnapshots.isEmpty() && uiState.subagentRoster.isEmpty()) {
            item(key = "subagents_empty") {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                        Text("No active subagents", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Delegated workers running on your host will appear here in real time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(uiState.activeSubagentSnapshots, key = { it.subagentId }) { sub ->
                val sessionId = sub.ownerAgentSessionId
                    ?: uiState.subagentRoster.firstOrNull { sess ->
                        sess.tasks.any { it.subagentId == sub.subagentId }
                    }?.sessionId
                    ?: ""
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${HostControlTestTags.SUBAGENT_CARD_PREFIX}${sub.subagentId}"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = sub.subagentId,
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ) {
                                Text(
                                    text = sub.status ?: "running",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        val goalText = sub.goal
                        if (!goalText.isNullOrBlank()) {
                            Text(
                                text = goalText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = buildString {
                                if (!sub.model.isNullOrBlank()) append(sub.model)
                                if (sub.toolCount != null) {
                                    if (isNotEmpty()) append(" · ")
                                    append("${sub.toolCount} tools")
                                }
                                if (!sub.lastTool.isNullOrBlank()) {
                                    if (isNotEmpty()) append(" · last: ")
                                    append(sub.lastTool)
                                }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { viewModel.tailSubagent(sessionId, sub.subagentId) },
                                enabled = sessionId.isNotBlank() && !uiState.isBusy,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Tail")
                            }
                            OutlinedButton(
                                onClick = { steerTarget = sessionId to sub.subagentId },
                                enabled = sessionId.isNotBlank() && !uiState.isBusy,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Steer")
                            }
                            OutlinedButton(
                                onClick = { pendingInterruptTarget = sessionId to sub.subagentId },
                                enabled = sessionId.isNotBlank() && !uiState.isBusy,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Interrupt")
                            }
                        }
                    }
                }
            }
        }
    }

    val interruptTarget = pendingInterruptTarget
    if (interruptTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingInterruptTarget = null },
            title = { Text("Interrupt subagent?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Stop running subagent '${interruptTarget.second}' immediately?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                val haptics = rememberHyloHaptics()
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingInterruptTarget = null
                        viewModel.interruptSubagent(interruptTarget.first, interruptTarget.second)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Interrupt") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingInterruptTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    uiState.selectedSubagentTail?.let { tail ->
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        HyloBottomSheet(onDismissRequest = viewModel::closeSubagentTail, sheetState = sheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Tail · ${tail.subagentId}",
                    style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LineChunkedTextPreview(
                        text = if (tail.available && tail.text.isNotBlank()) tail.text else "(No output available)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    steerTarget?.let { (sessionId, subagentId) ->
        var steerMessage by remember { mutableStateOf("") }
        val haptics = rememberHyloHaptics()
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        HyloBottomSheet(onDismissRequest = { steerTarget = null }, sheetState = sheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Steer $subagentId", style = MaterialTheme.typography.titleLargeEmphasized)
                OutlinedTextField(
                    value = steerMessage,
                    onValueChange = { steerMessage = it },
                    label = { Text("Instruction to inject") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    OutlinedButton(onClick = { steerTarget = null }) { Text("Cancel") }
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            viewModel.steerSubagent(sessionId, subagentId, steerMessage)
                            steerTarget = null
                        },
                        enabled = steerMessage.isNotBlank(),
                    ) { Text("Send Steer") }
                }
            }
        }
    }
}

@Composable
private fun BackgroundProcessesSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    var pendingKillTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (uiState.backgroundProcesses.isEmpty()) {
            item(key = "processes_empty") {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                        Text("No background processes", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Long-running commands spawned by Hermes tools appear here with live output tailing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(uiState.backgroundProcesses, key = { "${it.sessionId}_${it.pid}_${it.command}" }) { proc ->
                val liveChunk = uiState.liveProcessOutputs[proc.sessionId]
                    ?: proc.pid?.toString()?.let { uiState.liveProcessOutputs[it] }
                val outputText = liveChunk ?: proc.outputTail ?: proc.outputPreview
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${HostControlTestTags.PROCESS_CARD_PREFIX}${proc.sessionId}"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = proc.command.ifBlank { proc.sessionId },
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = proc.status.ifBlank { "running" },
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = buildString {
                                append(proc.sessionId)
                                proc.pid?.let { append(" · PID $it") }
                                proc.effectiveUptimeSeconds?.let { append(" · ${it}s") }
                                proc.exitCode?.let { append(" · exit $it") }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (outputText.isNotBlank()) {
                            Surface(
                                shape = HyloShapeTokens.Small,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = outputText.takeLast(1200),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            val ownerSessionId = uiState.processOwnerSessions[proc.sessionId]
                                ?: proc.ownerTaskId?.takeIf { it.isNotBlank() }
                                ?: uiState.selectedSubagentSessionId?.takeIf { it.isNotBlank() }
                                ?: uiState.subagentRoster.firstOrNull()?.sessionId?.takeIf { it.isNotBlank() }
                                ?: proc.sessionId
                            OutlinedButton(
                                onClick = { pendingKillTarget = ownerSessionId to proc.sessionId },
                                enabled = !uiState.isBusy,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Kill")
                            }
                        }
                    }
                }
            }
        }
    }

    val killTarget = pendingKillTarget
    if (killTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingKillTarget = null },
            title = { Text("Terminate background process?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Kill background process '${killTarget.second}' immediately?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                val haptics = rememberHyloHaptics()
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        pendingKillTarget = null
                        viewModel.killBackgroundProcess(killTarget.first, killTarget.second)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Kill") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingKillTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}

private enum class MemoryListFilter(val label: String) {
    ALL("All"),
    MEMORY("Memory"),
    SKILLS("Skills"),
}

@Composable
private fun SubagentStatChip(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun MemoryLearningGraphSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    val graph = uiState.learningGraph
    val memStatus = uiState.memoryStatus
    val curator = uiState.curatorStatus
    val query = uiState.learningSearchQuery.trim()
    var selectedFilter by rememberSaveable { mutableStateOf(MemoryListFilter.ALL) }
    var openedMemoryEntry by remember { mutableStateOf<LearningMemoryEntry?>(null) }

    val (memoryGraphNodes, skillGraphNodes, standaloneMemoryEntries) = remember(graph) {
        val allNodes = graph?.nodes.orEmpty()
        val memNodes = allNodes.filter { it.kind.equals("memory", ignoreCase = true) }
        val skillNodes = allNodes.filterNot { it.kind.equals("memory", ignoreCase = true) }
        val memoryLabels = memNodes.mapTo(HashSet()) { it.label.trim().lowercase() }
        val standaloneEntries = graph?.memory.orEmpty().filterNot { entry ->
            entry.title.isNotBlank() && entry.title.trim().lowercase() in memoryLabels
        }
        Triple(memNodes, skillNodes, standaloneEntries)
    }

    val totalMemoryCount = memoryGraphNodes.size + standaloneMemoryEntries.size
    val totalSkillCount = skillGraphNodes.size

    val filteredMemoryNodes = remember(memoryGraphNodes, query) {
        if (query.isBlank()) {
            memoryGraphNodes
        } else {
            memoryGraphNodes.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.category.contains(query, ignoreCase = true) ||
                    it.kind.contains(query, ignoreCase = true)
            }
        }
    }
    val filteredMemoryEntries = remember(standaloneMemoryEntries, query) {
        if (query.isBlank()) {
            standaloneMemoryEntries
        } else {
            standaloneMemoryEntries.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.body.contains(query, ignoreCase = true) ||
                    it.source.contains(query, ignoreCase = true)
            }
        }
    }
    val filteredSkillNodes = remember(skillGraphNodes, query) {
        if (query.isBlank()) {
            skillGraphNodes
        } else {
            skillGraphNodes.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.category.contains(query, ignoreCase = true) ||
                    it.kind.contains(query, ignoreCase = true)
            }
        }
    }

    val visibleMemoryNodes = if (selectedFilter == MemoryListFilter.SKILLS) emptyList() else filteredMemoryNodes
    val visibleMemoryEntries = if (selectedFilter == MemoryListFilter.SKILLS) emptyList() else filteredMemoryEntries
    val visibleSkillNodes = if (selectedFilter == MemoryListFilter.MEMORY) emptyList() else filteredSkillNodes

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "memory_summary_card") {
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Memory & Learning Graph", style = MaterialTheme.typography.titleSmallEmphasized)
                        }
                        Text(
                            text = memStatus?.active ?: "built-in",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    if (graph != null) {
                        Text(
                            text = "${formatHostInt(graph.stats.nodes)} nodes · ${formatHostInt(graph.stats.memoryNodes)} memory · ${formatHostInt(graph.stats.learnedSkills)} skills · ${formatHostInt(graph.stats.relatedEdges)} edges",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (memStatus != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                Triple("MEMORY.md", memStatus.builtinFiles.memory, "host_memory_file_memory_md"),
                                Triple("USER.md", memStatus.builtinFiles.user, "host_memory_file_user_md"),
                            ).forEach { (fileName, byteSize, tag) ->
                                Surface(
                                    onClick = { viewModel.openBuiltinMemoryFile(fileName) },
                                    shape = HyloShapeTokens.Medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(tag),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fileName,
                                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = HyloMonoFontFamily),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = formatHostByteSize(byteSize.toLong()),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit $fileName",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (memStatus.providers.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                HostOptionPill(
                                    label = "built-in",
                                    selected = memStatus.active == "built-in" || memStatus.active.isBlank(),
                                    onClick = { viewModel.selectMemoryProvider("built-in") },
                                )
                                memStatus.providers.forEach { provider ->
                                    HostOptionPill(
                                        label = provider.name,
                                        selected = memStatus.active == provider.name,
                                        onClick = { viewModel.selectMemoryProvider(provider.name) },
                                    )
                                }
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::toggleCuratorPaused,
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(if (curator?.paused == true) "Resume Curator" else "Pause Curator")
                        }
                        FilledTonalButton(
                            onClick = viewModel::runCuratorNow,
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text("Run Curator") }
                        var showResetMemoryConfirm by remember { mutableStateOf(false) }
                        OutlinedButton(
                            onClick = { showResetMemoryConfirm = true },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text("Reset Memory") }
                        if (showResetMemoryConfirm) {
                            var selectedResetTarget by rememberSaveable { mutableStateOf("memory") }
                            AlertDialog(
                                onDismissRequest = { showResetMemoryConfirm = false },
                                title = { Text("Reset memory for @${uiState.activeProfileName}?") },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            "This permanently clears the selected memory store for @${uiState.activeProfileName} and cannot be undone.",
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            listOf(
                                                "memory" to "MEMORY.md",
                                                "user" to "USER.md",
                                                "all" to "All memory",
                                            ).forEach { (targetValue, targetLabel) ->
                                                FilterChip(
                                                    selected = selectedResetTarget == targetValue,
                                                    onClick = { selectedResetTarget = targetValue },
                                                    label = { Text(targetLabel) },
                                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                                )
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            showResetMemoryConfirm = false
                                            viewModel.resetMemoryStore(selectedResetTarget)
                                        },
                                    ) {
                                        Text(
                                            text = "Reset",
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showResetMemoryConfirm = false }) {
                                        Text("Cancel")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        val curatorAction = uiState.activeOpsAction
        if (curatorAction != null && curatorAction.name.contains("curator", ignoreCase = true)) {
            item(key = "memory_curator_output") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${curatorAction.name} · ${if (curatorAction.running) "running" else "exit ${curatorAction.exitCode ?: 0}"}",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                        HorizontalDivider()
                        Text(
                            text = curatorAction.lines.takeLast(30).joinToString("\n").ifBlank { "(Waiting for curator output…)" },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                    }
                }
            }
        }

        item(key = "learning_search") {
            OutlinedTextField(
                value = uiState.learningSearchQuery,
                onValueChange = viewModel::setLearningSearchQuery,
                placeholder = { Text("Search memory & skills…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (uiState.learningSearchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { viewModel.setLearningSearchQuery("") },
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
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "learning_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MemoryListFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        MemoryListFilter.ALL -> totalMemoryCount + totalSkillCount
                        MemoryListFilter.MEMORY -> totalMemoryCount
                        MemoryListFilter.SKILLS -> totalSkillCount
                    }
                    HostOptionPill(
                        label = "${filter.label} (${formatHostInt(count)})",
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        modifier = Modifier.testTag("${HostControlTestTags.MEMORY_FILTER_PREFIX}${filter.name}"),
                    )
                }
            }
        }

        if (visibleMemoryNodes.isEmpty() && visibleMemoryEntries.isEmpty() && visibleSkillNodes.isEmpty()) {
            item(key = "learning_empty_results") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (query.isNotBlank()) "No memory or skills match \"$query\"." else "No items in this category yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                    )
                }
            }
        }

        itemsIndexed(
            items = visibleMemoryNodes,
            key = { _, node -> "mem_node_${node.id}" },
        ) { _, node ->
            LearningGraphNodeRow(
                node = node,
                onClick = { viewModel.openLearningNode(node.id) },
            )
        }

        itemsIndexed(
            items = visibleMemoryEntries,
            key = { idx, entry -> "mem_entry_${idx}_${entry.fingerprint.ifBlank { entry.title.hashCode().toString() }}" },
        ) { idx, entry ->
            LearningMemoryEntryRow(
                entry = entry,
                testTag = "${HostControlTestTags.MEMORY_ENTRY_PREFIX}${entry.fingerprint.ifBlank { idx.toString() }}",
                onClick = { openedMemoryEntry = entry },
            )
        }

        itemsIndexed(
            items = visibleSkillNodes,
            key = { _, node -> "skill_node_${node.id}" },
        ) { _, node ->
            LearningGraphNodeRow(
                node = node,
                onClick = { viewModel.openLearningNode(node.id) },
            )
        }
    }

    openedMemoryEntry?.let { entry ->
        MemoryEntryDetailSheet(
            entry = entry,
            onDismiss = { openedMemoryEntry = null },
        )
    }

    uiState.openedLearningNode?.let { node ->
        LearningNodeEditorSheet(
            node = node,
            isBusy = uiState.isBusy,
            onDismiss = viewModel::closeLearningNode,
            onSave = { content -> viewModel.saveLearningNode(node.id, content) },
            onDelete = { viewModel.deleteLearningNode(node.id) },
        )
    }

    uiState.openedMemoryFile?.let { file ->
        BuiltinMemoryFileEditorSheet(
            file = file,
            isBusy = uiState.isBusy,
            onDismiss = viewModel::closeBuiltinMemoryFile,
            onSave = { updated -> viewModel.saveBuiltinMemoryFile(file.filename, file.path, updated) },
        )
    }
}

@Composable
private fun BuiltinMemoryFileEditorSheet(
    file: OpenedMemoryFile,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by rememberSaveable(file.path, file.content) { mutableStateOf(file.content) }
    var showDiscardConfirm by rememberSaveable(file.path) { mutableStateOf(false) }
    val isDirty = draft != file.content
    val haptics = rememberHyloHaptics()
    val requestDismiss = {
        if (isDirty) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(onDismissRequest = requestDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = requestDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Text(
                    text = file.filename,
                    style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onSave(draft)
                    },
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("host_memory_file_editor_save"),
                ) {
                    Text("Save")
                }
            }
            if (showDiscardConfirm) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Discard unsaved edits?", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { showDiscardConfirm = false },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text("Keep")
                            }
                            TextButton(
                                onClick = {
                                    showDiscardConfirm = false
                                    onDismiss()
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text("Discard", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = file.path,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    minLines = 8,
                    maxLines = 20,
                    placeholder = { Text("Markdown notes for ${file.filename}…") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("host_memory_file_editor_input"),
                )
            }
        }
    }
}

@Composable
private fun LearningGraphNodeRow(
    node: LearningGraphNode,
    onClick: () -> Unit,
) {
    val isMemory = node.kind.equals("memory", ignoreCase = true)
    val badgeText = node.kind.ifBlank { "node" }.replaceFirstChar { it.uppercase() }
    val cleanCategory = node.category.trim().takeIf { cat ->
        cat.isNotBlank() &&
            !cat.equals(node.kind, ignoreCase = true) &&
            !(cat.equals("skills", ignoreCase = true) && node.kind.equals("skill", ignoreCase = true)) &&
            !(cat.equals("general", ignoreCase = true) && node.useCount > 0)
    }
    val usageLabel = when {
        node.useCount == 1 -> "1 use"
        node.useCount > 1 -> "${formatHostInt(node.useCount)} uses"
        cleanCategory == null -> "Unused"
        else -> null
    }
    val subtitle = listOfNotNull(cleanCategory, usageLabel).joinToString(" · ")

    Surface(
        color = MaterialTheme.colorScheme.surface,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${HostControlTestTags.MEMORY_NODE_PREFIX}${node.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.label.ifBlank { node.id },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = if (isMemory) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (isMemory) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun LearningMemoryEntryRow(
    entry: LearningMemoryEntry,
    testTag: String,
    onClick: () -> Unit,
) {
    val heading = entry.title.ifBlank {
        entry.body.lineSequence().firstOrNull().orEmpty().take(80).ifBlank { "Memory entry" }
    }
    val preview = if (entry.title.isNotBlank() && entry.body.isNotBlank()) {
        entry.body.replace('\n', ' ').trim()
    } else {
        ""
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (preview.isNotBlank()) {
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = entry.source.ifBlank { "memory" },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = "Memory",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun MemoryEntryDetailSheet(
    entry: LearningMemoryEntry,
    onDismiss: () -> Unit,
) {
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
            Text(
                text = entry.title.ifBlank { "Memory Entry" },
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                text = entry.source.ifBlank { "memory" },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = HyloShapeTokens.Medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = entry.body.ifBlank { "(Empty memory entry)" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Close") }
            }
        }
    }
}

@Composable
private fun LearningNodeEditorSheet(
    node: LearningNodeReadResponse,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var content by rememberSaveable(node.id, node.content) { mutableStateOf(node.content) }
    var showDeleteConfirm by rememberSaveable(node.id) { mutableStateOf(false) }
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
            Text(node.label.ifBlank { node.id }, style = MaterialTheme.typography.titleLargeEmphasized)
            Text(
                text = "${node.kind} · ${node.id}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                minLines = 6,
                maxLines = 16,
                modifier = Modifier.fillMaxWidth(),
            )
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) { Text("Close") }
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onSave(content)
                        },
                        enabled = !isBusy,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) { Text("Save") }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete memory node?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Permanently delete '${node.label.ifBlank { node.id }}' from the learning graph?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun BrowsersSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    var activeStreamSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeStreamOrigin by rememberSaveable { mutableStateOf("") }
    var activeStreamProfile by rememberSaveable { mutableStateOf("") }
    var activeStreamInteractive by rememberSaveable { mutableStateOf(false) }
    var pendingCloseSession by remember { mutableStateOf<BrowserSessionDescriptor?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 8.dp,
            end = 16.dp,
            bottom = 8.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val unavailable = uiState.browsersUnavailableReason
        if (!unavailable.isNullOrBlank()) {
            item(key = "browsers_unavailable") {
                Surface(
                    shape = HyloShapeTokens.LargeIncreased,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                        Text("Live browsers unavailable", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = unavailable,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else if (uiState.browserSessions.isEmpty()) {
            item(key = "browsers_empty") {
                Surface(
                    shape = HyloShapeTokens.LargeIncreased,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                        Text("No active browser sessions", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Persistent teammate browsers started with browser_exec will appear here for live peek or takeover.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(uiState.browserSessions, key = { it.sessionId }) { browser ->
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${HostControlTestTags.BROWSER_SESSION_CARD_PREFIX}${browser.sessionId}"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = browser.title.ifBlank { browser.sessionId },
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = browser.url.ifBlank { browser.sessionId },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = "@${browser.profile}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }

                        val idleText = browser.idleSeconds?.let { " · idle ${it.toInt()}s" }.orEmpty()
                        Text(
                            text = "${browser.status} · ${browser.viewportWidth}×${browser.viewportHeight}$idleText",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    activeStreamSessionId = browser.sessionId
                                    activeStreamOrigin = browser.url.ifBlank { browser.sessionId }
                                    activeStreamProfile = browser.profile
                                    activeStreamInteractive = false
                                },
                                enabled = !uiState.isBusy,
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Peek", style = MaterialTheme.typography.labelLargeEmphasized)
                            }
                            FilledTonalButton(
                                onClick = {
                                    activeStreamSessionId = browser.sessionId
                                    activeStreamOrigin = browser.url.ifBlank { browser.sessionId }
                                    activeStreamProfile = browser.profile
                                    activeStreamInteractive = true
                                },
                                enabled = !uiState.isBusy,
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Take Control", style = MaterialTheme.typography.labelLargeEmphasized)
                            }
                            IconButton(
                                onClick = { pendingCloseSession = browser },
                                enabled = !uiState.isBusy,
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Close browser session ${browser.sessionId}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val streamSessionId = activeStreamSessionId
    val machine = uiState.machine
    if (streamSessionId != null && machine != null) {
        LiveBrowserSheet(
            machine = machine,
            browserSessionId = streamSessionId,
            initialOrigin = activeStreamOrigin.ifBlank { streamSessionId },
            initialReason = null,
            initialInteractive = activeStreamInteractive,
            streamClientFactory = viewModel.browserStreamClientFactory,
            profileName = activeStreamProfile.takeIf { it.isNotBlank() },
            onDismiss = {
                activeStreamSessionId = null
                activeStreamOrigin = ""
                activeStreamProfile = ""
                activeStreamInteractive = false
            },
        )
    }

    val closeTarget = pendingCloseSession
    if (closeTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingCloseSession = null },
            title = { Text("Close browser session?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Close remote browser '${closeTarget.sessionId}' for @${closeTarget.profile}?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingCloseSession = null
                        viewModel.closeBrowserSession(closeTarget.sessionId)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Close") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingCloseSession = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}
