@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.BackEventCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.ConnectionDiagnosticsReport
import app.pixelmark.hylo.core.network.DiagnosticStageId
import app.pixelmark.hylo.core.network.DiagnosticStageResult
import app.pixelmark.hylo.core.network.DiagnosticStageStatus
import app.pixelmark.hylo.ui.host.HostControlTestTags
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object ConnectionDiagnosticsTestTags {
    const val ROOT = "connection_diagnostics_root"
    const val SHEET = "connection_diagnostics_sheet"
    const val HOST_CARD = "connection_diagnostics_host_card"
    const val CHANGE_HOST_BUTTON = "connection_diagnostics_change_host"
    const val HOST_PICKER_SHEET = "connection_diagnostics_host_picker"
    const val HOST_PICKER_ROW_PREFIX = "connection_diagnostics_host_row_"
    const val STAGE_CARD_PREFIX = "connection_diagnostics_stage_"
    const val REMEDIATION_BOX_PREFIX = "connection_diagnostics_remediation_"
    const val SIGN_IN_AGAIN_BUTTON = "connection_diagnostics_sign_in_again"
    const val COPY_SUMMARY_BUTTON = "connection_diagnostics_copy_summary"
    const val RERUN_BUTTON = "connection_diagnostics_rerun"
    const val EMPTY_STATE = "connection_diagnostics_empty"
}

@Composable
fun ConnectionDiagnosticsSubScreen(
    state: ConnectionDiagnosticsUiState,
    onSelectMachine: (String) -> Unit,
    onRunCheck: () -> Unit,
    onSignInAgain: (MachineEntity) -> Unit,
    onBack: () -> Unit,
    calmerMotion: Boolean = false,
    categoryBackEdge: Int = BackEventCompat.EDGE_LEFT,
    categoryBackProgress: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val detailScale = 1f - (0.04f * categoryBackProgress)
    val detailCornerDp = (28f * categoryBackProgress).dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!calmerMotion && categoryBackProgress > 0f) {
                    val direction = if (categoryBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    translationX = direction * size.width * 0.08f * categoryBackProgress
                    scaleX = detailScale
                    scaleY = detailScale
                    shape = RoundedCornerShape(detailCornerDp)
                    clip = true
                }
            }
            .testTag(HostControlTestTags.CONNECTION_DIAGNOSTICS_SCREEN),
    ) {
        Surface(
            color = colorScheme.surface,
            contentColor = colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(HostControlTestTags.CONFIG_CATEGORY_BACK),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to settings",
                        tint = colorScheme.onSurface,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Connection Diagnostics",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Client-side saved host checks",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        ConnectionDiagnosticsContent(
            state = state,
            onSelectMachine = onSelectMachine,
            onRunCheck = onRunCheck,
            onSignInAgain = onSignInAgain,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    }
}

@Composable
fun ConnectionDiagnosticsSheet(
    state: ConnectionDiagnosticsUiState,
    onSelectMachine: (String) -> Unit,
    onRunCheck: () -> Unit,
    onSignInAgain: (MachineEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Expanded)
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(ConnectionDiagnosticsTestTags.SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Connection Diagnostics",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Client-side saved host checks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close connection diagnostics",
                    )
                }
            }

            ConnectionDiagnosticsContent(
                state = state,
                onSelectMachine = onSelectMachine,
                onRunCheck = onRunCheck,
                onSignInAgain = { machine ->
                    onDismiss()
                    onSignInAgain(machine)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(540.dp),
            )
        }
    }
}

@Composable
fun ConnectionDiagnosticsContent(
    state: ConnectionDiagnosticsUiState,
    onSelectMachine: (String) -> Unit,
    onRunCheck: () -> Unit,
    onSignInAgain: ((MachineEntity) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val coroutineScope = rememberCoroutineScope()
    var showHostPicker by rememberSaveable { mutableStateOf(false) }
    var copiedRecently by remember { mutableStateOf(false) }

    val selectedMachine = state.selectedMachine
    val report = state.report

    LaunchedEffect(selectedMachine?.machineId) {
        copiedRecently = false
    }

    val displayedStages: List<DiagnosticStageResult> = report?.stages ?: listOf(
        DiagnosticStageResult(stage = DiagnosticStageId.REACHABILITY, status = DiagnosticStageStatus.PENDING),
        DiagnosticStageResult(stage = DiagnosticStageId.SIGN_IN, status = DiagnosticStageStatus.PENDING),
        DiagnosticStageResult(stage = DiagnosticStageId.LIVE_STREAM, status = DiagnosticStageStatus.PENDING),
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(ConnectionDiagnosticsTestTags.ROOT),
    ) {
        if (selectedMachine == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
                    .testTag(ConnectionDiagnosticsTestTags.EMPTY_STATE),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "No saved hosts",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Pair a Hermes Gateway host first to run client-side reachability, sign-in, and WebSocket checks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "saved_host_header") {
                    SavedHostHeaderCard(
                        machine = selectedMachine,
                        canChangeHost = state.machines.size > 1,
                        onChangeHostClick = {
                            haptics(HyloHapticEvent.TICK)
                            showHostPicker = true
                        },
                    )
                }

                items(
                    items = displayedStages,
                    key = { it.stage.name },
                ) { stageResult ->
                    DiagnosticStageCard(
                        result = stageResult,
                        onSignInAgain = if (stageResult.suggestsReauth && onSignInAgain != null) {
                            {
                                haptics(HyloHapticEvent.TAP)
                                onSignInAgain(selectedMachine)
                            }
                        } else {
                            null
                        },
                    )
                }
            }

            // Sticky bottom action bar matching Stitch design
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            val currentReport = report ?: return@OutlinedButton
                            haptics(HyloHapticEvent.TICK)
                            copyDiagnosticsSummaryToClipboard(context, currentReport)
                            copiedRecently = true
                            coroutineScope.launch {
                                delay(1_800L)
                                copiedRecently = false
                            }
                        },
                        enabled = report != null,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(ConnectionDiagnosticsTestTags.COPY_SUMMARY_BUTTON),
                    ) {
                        Icon(
                            imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (copiedRecently) "Copied" else "Copy Summary",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    val isRunning = report?.isRunning == true
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.TAP)
                            onRunCheck()
                        },
                        enabled = !isRunning,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(ConnectionDiagnosticsTestTags.RERUN_BUTTON),
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Checking…",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (report == null) "Run Check" else "Re-run Check",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showHostPicker && state.machines.isNotEmpty()) {
        HostPickerSheet(
            machines = state.machines,
            selectedMachineId = selectedMachine?.machineId,
            onSelectMachine = { id ->
                showHostPicker = false
                onSelectMachine(id)
            },
            onDismiss = { showHostPicker = false },
        )
    }
}

@Composable
private fun SavedHostHeaderCard(
    machine: MachineEntity,
    canChangeHost: Boolean,
    onChangeHostClick: () -> Unit,
) {
    val safeUrl = remember(machine.baseUrl) {
        ConnectionDiagnosticsReport.sanitizeUrlForSummary(machine.baseUrl)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ConnectionDiagnosticsTestTags.HOST_CARD),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = machine.displayName.ifBlank { safeUrl },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = safeUrl,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canChangeHost) {
                TextButton(
                    onClick = onChangeHostClick,
                    modifier = Modifier.testTag(ConnectionDiagnosticsTestTags.CHANGE_HOST_BUTTON),
                ) {
                    Text(
                        text = "Change host",
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStageCard(
    result: DiagnosticStageResult,
    onSignInAgain: (() -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isFailed = result.status == DiagnosticStageStatus.FAILED
    val containerColor = if (isFailed) {
        colorScheme.errorContainer.copy(alpha = 0.25f)
    } else {
        colorScheme.surfaceContainerLow
    }
    val borderColor = if (isFailed) {
        colorScheme.error.copy(alpha = 0.45f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ConnectionDiagnosticsTestTags.STAGE_CARD_PREFIX}${result.stage.name}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (result.status) {
                        DiagnosticStageStatus.PASSED -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Passed",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )

                        DiagnosticStageStatus.FAILED -> Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = "Failed",
                            tint = colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )

                        DiagnosticStageStatus.CHECKING -> CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )

                        DiagnosticStageStatus.SKIPPED -> Icon(
                            imageVector = Icons.Rounded.RemoveCircleOutline,
                            contentDescription = "Skipped",
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )

                        DiagnosticStageStatus.PENDING -> Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Pending",
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Text(
                        text = "${result.stage.number}. ${result.stage.title}",
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val statusColor = when (result.status) {
                            DiagnosticStageStatus.PASSED,
                            DiagnosticStageStatus.CHECKING -> colorScheme.primary
                            DiagnosticStageStatus.FAILED -> colorScheme.error
                            DiagnosticStageStatus.SKIPPED,
                            DiagnosticStageStatus.PENDING -> colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = result.status.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = statusColor,
                        )
                        val trailingMetric = when {
                            isFailed && !result.statusBadge.isNullOrBlank() -> result.statusBadge
                            result.elapsedMs != null -> "${result.elapsedMs} ms"
                            else -> null
                        }
                        if (trailingMetric != null) {
                            Text(
                                text = trailingMetric,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = if (isFailed) colorScheme.error else colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Text(
                    text = result.endpointSummaryLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = if (isFailed) {
                        colorScheme.onErrorContainer.copy(alpha = 0.85f)
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(start = 28.dp),
                )
            }

            val remediationText = result.remediation
            if (isFailed && !remediationText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceContainerLowest.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${ConnectionDiagnosticsTestTags.REMEDIATION_BOX_PREFIX}${result.stage.name}"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        result.failureCategory?.let { category ->
                            Text(
                                text = category.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.error,
                            )
                        }
                        Text(
                            text = remediationText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onErrorContainer,
                        )
                        if (onSignInAgain != null) {
                            FilledTonalButton(
                                onClick = onSignInAgain,
                                modifier = Modifier.testTag(ConnectionDiagnosticsTestTags.SIGN_IN_AGAIN_BUTTON),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sign in again")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HostPickerSheet(
    machines: List<MachineEntity>,
    selectedMachineId: String?,
    onSelectMachine: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Expanded)
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(ConnectionDiagnosticsTestTags.HOST_PICKER_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Select saved host",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            machines.forEach { machine ->
                val isSelected = machine.machineId == selectedMachineId
                val safeUrl = ConnectionDiagnosticsReport.sanitizeUrlForSummary(machine.baseUrl)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.RadioButton) {
                            onSelectMachine(machine.machineId)
                        }
                        .testTag("${ConnectionDiagnosticsTestTags.HOST_PICKER_ROW_PREFIX}${machine.machineId}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = machine.displayName.ifBlank { safeUrl },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = safeUrl,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

internal fun copyDiagnosticsSummaryToClipboard(
    context: Context,
    report: ConnectionDiagnosticsReport,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(
        "Hylo Connection Diagnostics",
        report.toRedactedSummary(),
    )
    clipboard.setPrimaryClip(clip)
}
