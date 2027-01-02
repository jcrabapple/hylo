@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.host

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloExpandableSection
import app.pixelmark.hylo.core.designsystem.component.HyloRichSegmentedCard
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure
import app.pixelmark.hylo.ui.common.ProxyAuthEditorSection
import app.pixelmark.hylo.ui.common.ProxyAuthPreset
import app.pixelmark.hylo.ui.common.ProxyAuthValidator
import java.util.Locale

@Composable
internal fun OpsAndAnalyticsPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
    modifier: Modifier = Modifier,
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
            OpsSubMode.entries.forEach { mode ->
                val icon = when (mode) {
                    OpsSubMode.ANALYTICS -> Icons.Rounded.DataUsage
                    OpsSubMode.LOGS -> Icons.Rounded.Description
                    OpsSubMode.MAINTENANCE -> Icons.Rounded.Build
                }
                HostSubModePill(
                    label = mode.label,
                    selected = uiState.opsSubMode == mode,
                    icon = icon,
                    onClick = { viewModel.selectOpsSubMode(mode) },
                    modifier = Modifier.testTag("${HostControlTestTags.SUBMODE_PREFIX}${mode.name}"),
                )
            }
        }

        when (uiState.opsSubMode) {
            OpsSubMode.ANALYTICS -> AnalyticsSubPane(uiState = uiState, viewModel = viewModel)
            OpsSubMode.LOGS -> LiveLogsSubPane(uiState = uiState, viewModel = viewModel)
            OpsSubMode.MAINTENANCE -> MaintenanceAndControlsSubPane(
                uiState = uiState,
                viewModel = viewModel,
                onOpenMachineSheet = onOpenMachineSheet,
                onRequestAddMachine = onRequestAddMachine,
            )
        }
    }
}

@Composable
private fun AnalyticsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    val usage = uiState.usageAnalytics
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
        item(key = "analytics_window") {
            HyloConnectedButtonGroup(
                items = listOf(7, 30, 90),
                selectedItem = uiState.analyticsDays,
                onSelect = viewModel::setAnalyticsDays,
                labelProvider = { "${it}d" },
            )
        }

        if (usage != null) {
            item(key = "analytics_kpis") {
                val totals = usage.totals
                val hasActualCost = totals.totalActualCost > 0.0
                val cost = if (hasActualCost) totals.totalActualCost else totals.totalEstimatedCost
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Usage Summary (${usage.periodDays} days)",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnalyticsMetricTile(
                                label = "Tokens",
                                value = formatCompactTokens(totals.totalInput + totals.totalOutput),
                                modifier = Modifier.weight(1f),
                            )
                            AnalyticsMetricTile(
                                label = if (hasActualCost) "Actual Cost" else "Est. Cost",
                                value = String.format(Locale.US, "$%.2f", cost),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnalyticsMetricTile(
                                label = "Sessions",
                                value = formatHostInt(totals.totalSessions),
                                modifier = Modifier.weight(1f),
                            )
                            AnalyticsMetricTile(
                                label = "API Calls",
                                value = formatHostInt(totals.totalApiCalls),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (usage.byModel.isNotEmpty()) {
                val topModels = usage.byModel.take(10)
                val maxModelTokens = topModels.maxOfOrNull { (it.inputTokens + it.outputTokens).coerceAtLeast(1L) } ?: 1L
                item(key = "analytics_models_header") {
                    Text(
                        text = "By Model",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                itemsIndexed(
                    items = topModels,
                    key = { idx, row -> "${idx}_${row.provider}_${row.model}" },
                ) { idx, row ->
                    val rowTokens = row.inputTokens + row.outputTokens
                    val fraction = (rowTokens.toFloat() / maxModelTokens.toFloat()).coerceIn(0.03f, 1f)
                    val sessionsText = "${formatHostInt(row.sessions)} ${if (row.sessions == 1) "session" else "sessions"}"
                    val callsText = "${formatHostInt(row.apiCalls)} ${if (row.apiCalls == 1) "call" else "calls"}"
                    val rowCost = if (row.actualCost > 0.0) row.actualCost else row.estimatedCost
                    HyloRichSegmentedCard(
                        index = idx,
                        count = topModels.size,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = row.model.ifBlank { "unknown" },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "$sessionsText · $callsText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = formatCompactTokens(rowTokens),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (rowCost >= 0.005) {
                                        Text(
                                            text = String.format(Locale.US, "$%.2f", rowCost),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(HyloShapeTokens.Full)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(3.dp)
                                        .clip(HyloShapeTokens.Full)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
                                )
                            }
                        }
                    }
                }
            }

            if (usage.tools.isNotEmpty()) {
                item(key = "analytics_tools") {
                    var toolsExpanded by remember { mutableStateOf(true) }
                    var showAllTools by remember { mutableStateOf(false) }
                    val visibleTools = if (showAllTools) usage.tools else usage.tools.take(8)
                    HyloExpandableSection(
                        title = "Top Tools",
                        itemCount = usage.tools.size,
                        expanded = toolsExpanded,
                        onToggleExpand = { toolsExpanded = !toolsExpanded },
                    ) {
                        visibleTools.forEach { tool ->
                            HyloSegmentedCardItem {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = tool.tool,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${formatHostInt(tool.count)} (${String.format(Locale.US, "%.0f", tool.percentage)}%)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (usage.tools.size > 8) {
                            HyloSegmentedCardItem {
                                TextButton(
                                    onClick = { showAllTools = !showAllTools },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(HostControlTestTags.OPS_TOP_TOOLS_TOGGLE),
                                ) {
                                    Text(
                                        text = if (showAllTools) {
                                            "Show top 8"
                                        } else {
                                            "Show all ${formatHostInt(usage.tools.size)} tools"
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

@Composable
private fun AnalyticsMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
            )
        }
    }
}

@Composable
private fun LiveLogsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("agent", "gateway", "errors", "mcp", "update").forEach { file ->
                HostOptionPill(
                    label = file,
                    selected = uiState.selectedLogFile == file,
                    onClick = { viewModel.setLogFilter(file = file) },
                )
            }
        }

        HyloConnectedButtonGroup(
            items = listOf("ALL", "INFO", "WARNING", "ERROR"),
            selectedItem = uiState.selectedLogLevel,
            onSelect = { level -> viewModel.setLogFilter(level = level) },
            labelProvider = { it },
        )

        OutlinedTextField(
            value = uiState.logSearchQuery,
            onValueChange = { viewModel.setLogFilter(search = it) },
            placeholder = { Text("Filter log lines…") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (uiState.logSearchQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { viewModel.setLogFilter(search = "") },
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear filter")
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = HyloShapeTokens.Full,
            modifier = Modifier.fillMaxWidth(),
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag(HostControlTestTags.LOG_LINES_BOX),
        ) {
            if (uiState.logLines.isEmpty()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "No matching log lines in '${uiState.selectedLogFile}'.",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        top = 12.dp,
                        end = 12.dp,
                        bottom = 12.dp + LocalHyloFloatingBarInset.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(uiState.logLines.size) { index ->
                        Text(
                            text = uiState.logLines[index],
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintenanceAndControlsSubPane(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
    onOpenMachineSheet: () -> Unit,
    onRequestAddMachine: () -> Unit,
) {
    val update = uiState.updateCheck
    var showApplyUpdateConfirm by remember { mutableStateOf(false) }
    var pendingChannelSwitch by remember { mutableStateOf<String?>(null) }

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
        // Diagnostics & Security Audit Card
        item(key = "ops_diagnostics") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Diagnostics & Security", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        text = "Run live host checks and security audits with streaming action output.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val haptics = rememberHyloHaptics()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                viewModel.runDoctor()
                            },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_DOCTOR_BUTTON),
                        ) {
                            Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run Doctor")
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                viewModel.runSecurityAudit()
                            },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_AUDIT_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Security Audit")
                        }
                    }
                }
            }
        }

        // Hermes Update Card
        item(key = "ops_update") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Hermes Update", style = MaterialTheme.typography.titleMediumEmphasized)
                    }

                    if (update != null) {
                        Text(
                            text = buildString {
                                append("Version ${update.currentVersion.ifBlank { "unknown" }}")
                                if (!update.channelSelectable && !update.channel.isNullOrBlank()) {
                                    append(" · Channel: ${update.channel}")
                                }
                                if (update.updateAvailable) append(" · Update available")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (update.channelSelectable) {
                            HyloConnectedButtonGroup(
                                items = listOf("stable", "canary", "main"),
                                selectedItem = update.channel.orEmpty(),
                                onSelect = { target ->
                                    if (target != update.channel.orEmpty()) {
                                        pendingChannelSwitch = target
                                    }
                                },
                                labelProvider = { it },
                            )
                        }
                    }

                    val haptics = rememberHyloHaptics()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptics(HyloHapticEvent.TAP)
                                viewModel.forceCheckHermesUpdate()
                            },
                            enabled = !uiState.isBusy,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_UPDATE_CHECK_BUTTON),
                        ) { Text("Check for Updates") }

                        if (update?.canApply == true && update.updateAvailable) {
                            Button(
                                onClick = {
                                    haptics(HyloHapticEvent.TAP)
                                    showApplyUpdateConfirm = true
                                },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(HostControlTestTags.OPS_UPDATE_APPLY_BUTTON),
                            ) { Text("Apply Update") }
                        }

                        if (uiState.activeOpsAction?.name == "hermes-update" && uiState.activeOpsAction.running) {
                            OutlinedButton(
                                onClick = viewModel::cancelHermesUpdate,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) { Text("Cancel Update") }
                        }
                    }
                }
            }
        }

        // Live action output tail (Doctor / Audit / Update / Curator)
        uiState.activeOpsAction?.let { action ->
            item(key = "ops_action_output") {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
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
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "${action.name} · ${if (action.running) "running" else "exit ${action.exitCode ?: 0}"}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                                )
                            }
                        }
                        HorizontalDivider()
                        Text(
                            text = action.lines.takeLast(40).joinToString("\n").ifBlank { "(Waiting for output…)" },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        )
                    }
                }
            }
        }

        // Paired Hosts shortcuts (preserves Wave 1 Host controls)
        item(key = "ops_host_shortcuts") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Paired Hosts", style = MaterialTheme.typography.titleMediumEmphasized)
                    uiState.machine?.let { machine ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = machine.displayName.ifBlank { machine.baseUrl },
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = machine.baseUrl,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenMachineSheet,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag(HostControlTestTags.OPS_MANAGE_HOSTS_BUTTON),
                        ) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Manage Hosts")
                        }
                        OutlinedButton(
                            onClick = onRequestAddMachine,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Host")
                        }
                        if (uiState.machine != null) {
                            OutlinedButton(
                                onClick = viewModel::openProxyAuthSheet,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(HostControlTestTags.OPS_PROXY_AUTH_BUTTON),
                            ) {
                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Proxy Auth")
                            }
                        }
                    }
                }
            }
        }
    }

    val channelTarget = pendingChannelSwitch
    if (channelTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingChannelSwitch = null },
            title = { Text("Switch update channel?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "Switch Hermes on this host to the '$channelTarget' update channel?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                val haptics = rememberHyloHaptics()
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        pendingChannelSwitch = null
                        viewModel.selectUpdateChannel(channelTarget)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Switch") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingChannelSwitch = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    if (showApplyUpdateConfirm) {
        AlertDialog(
            onDismissRequest = { showApplyUpdateConfirm = false },
            title = { Text("Apply Hermes host update?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    text = "This updates Hermes on the remote host and may briefly restart the gateway.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                val haptics = rememberHyloHaptics()
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        showApplyUpdateConfirm = false
                        viewModel.applyHermesUpdate()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Apply Update") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showApplyUpdateConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }

    if (uiState.isProxyAuthSheetOpen) {
        HostProxyAuthBottomSheet(
            uiState = uiState,
            viewModel = viewModel,
        )
    }
}

@Composable
private fun HostProxyAuthBottomSheet(
    uiState: HostControlUiState,
    viewModel: HostControlViewModel,
) {
    val activityWindow = LocalContext.current.findHostActivity()?.window
    EnforceWindowFlagSecure(activityWindow)

    val haptics = rememberHyloHaptics()
    val machine = uiState.machine
    val baseUrl = machine?.baseUrl.orEmpty()
    val isCleartextUrl = ProxyAuthValidator.isCleartextHttpUrl(baseUrl)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = viewModel::dismissProxyAuthSheet,
        sheetState = sheetState,
        secure = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag(HostControlTestTags.PROXY_AUTH_SHEET),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Proxy Authentication",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            if (baseUrl.isNotBlank()) {
                Text(
                    text = baseUrl,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            ProxyAuthEditorSection(
                state = uiState.proxyAuthForm,
                isCleartextUrl = isCleartextUrl,
                enabled = !uiState.isSavingProxyAuth,
                onSelectPreset = viewModel::onProxyAuthPresetSelected,
                onCfClientIdChanged = viewModel::onProxyCfClientIdChanged,
                onCfClientSecretChanged = viewModel::onProxyCfClientSecretChanged,
                onToggleCfSecretVisibility = viewModel::onToggleProxyCfSecretVisibility,
                onPangolinTokenIdChanged = viewModel::onProxyPangolinTokenIdChanged,
                onPangolinTokenChanged = viewModel::onProxyPangolinTokenChanged,
                onTogglePangolinTokenVisibility = viewModel::onToggleProxyPangolinTokenVisibility,
                onAddCustomHeader = viewModel::onAddProxyCustomHeader,
                onCustomHeaderNameChanged = viewModel::onProxyCustomHeaderNameChanged,
                onCustomHeaderValueChanged = viewModel::onProxyCustomHeaderValueChanged,
                onToggleCustomHeaderVisibility = viewModel::onToggleProxyCustomHeaderVisibility,
                onRemoveCustomHeader = viewModel::onRemoveProxyCustomHeader,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        viewModel.clearProxyAuthHeaders()
                    },
                    enabled = !uiState.isSavingProxyAuth,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(HostControlTestTags.PROXY_AUTH_CLEAR_BUTTON),
                ) {
                    Text(
                        text = "Clear headers",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }

                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        viewModel.saveProxyAuthHeaders()
                    },
                    enabled = !uiState.isSavingProxyAuth &&
                        (!isCleartextUrl || uiState.proxyAuthForm.preset == ProxyAuthPreset.NONE),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(HostControlTestTags.PROXY_AUTH_SAVE_BUTTON),
                ) {
                    Text(
                        text = if (uiState.isSavingProxyAuth) "Saving…" else "Save & reconnect",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

private fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000 -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
    else -> tokens.toString()
}
