@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.chat

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure
import app.pixelmark.hylo.core.network.PendingConnectionOperation
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.protocol.ApprovalAccessLevel
import app.pixelmark.hylo.core.protocol.ApprovalChoice
import app.pixelmark.hylo.core.protocol.ApprovalKind
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.BrowserHandoffRequestParams
import app.pixelmark.hylo.core.protocol.ClarifyQuestion
import app.pixelmark.hylo.core.protocol.ClarifyRequestParams
import app.pixelmark.hylo.core.protocol.ClarifyResult
import app.pixelmark.hylo.core.protocol.ConnectionAnswer
import app.pixelmark.hylo.core.protocol.ConnectionAnswerStatus
import app.pixelmark.hylo.core.protocol.ConnectionAnswerTarget
import app.pixelmark.hylo.core.protocol.ConnectionOperationTarget
import app.pixelmark.hylo.core.protocol.ConnectionSettleReasons
import app.pixelmark.hylo.core.protocol.ConnectionTargetKinds
import app.pixelmark.hylo.core.protocol.ConnectionTargetLaunchKinds
import app.pixelmark.hylo.core.protocol.ConnectionTargetStates
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.ValueResult
import app.pixelmark.hylo.core.protocol.VaultSaveLoginAnswer

/**
 * Renders the active front inline `server_request` card (`ApprovalCard` or `ClarifyCard`)
 * directly above the Floating Composer Dock (`W2-D8`, `docs/creative/DIRECTION-wave2-chat.md` §5).
 */
@Composable
fun ServerRequestDeck(
    inlineRequests: List<PendingServerRequest>,
    onRespondApproval: (requestId: String, result: ApprovalResult) -> Unit,
    onRespondClarify: (requestId: String, result: ClarifyResult) -> Unit,
    modifier: Modifier = Modifier,
    inlineConnectionOperations: List<PendingConnectionOperation> = emptyList(),
    onRespondConnection: (opId: String, answer: ConnectionAnswer) -> Unit = { _, _ -> },
    onWakeConnection: (opId: String) -> Unit = {},
    onTakeBrowserControl: (request: PendingServerRequest, params: BrowserHandoffRequestParams) -> Unit = { _, _ -> },
    onCancelBrowserHandoff: (requestId: String) -> Unit = {},
    onDeclineUnsupported: (requestId: String) -> Unit = {},
    profileName: String = "default",
) {
    val totalCount = inlineRequests.size + inlineConnectionOperations.size
    val frontRequest = inlineRequests.firstOrNull()
    if (frontRequest == null) {
        val frontConnection = inlineConnectionOperations.firstOrNull() ?: return
        ConnectionOperationCard(
            operation = frontConnection,
            queueIndex = 0,
            queueTotal = totalCount,
            onRespond = { answer -> onRespondConnection(frontConnection.opId, answer) },
            onWakeAndRefresh = { onWakeConnection(frontConnection.opId) },
            modifier = modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        return
    }

    when (val payload = frontRequest.payload) {
        is ServerRequestPayload.Approval -> {
            ApprovalCard(
                requestId = frontRequest.id,
                params = payload.params,
                queueIndex = 0,
                queueTotal = totalCount,
                profileName = profileName,
                onRespond = { result -> onRespondApproval(frontRequest.id, result) },
                modifier = modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }

        is ServerRequestPayload.Clarify -> {
            ClarifyCard(
                requestId = frontRequest.id,
                params = payload.params,
                queueIndex = 0,
                queueTotal = totalCount,
                onRespond = { result -> onRespondClarify(frontRequest.id, result) },
                modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        is ServerRequestPayload.BrowserHandoff -> {
            BrowserHandoffCard(
                requestId = frontRequest.id,
                params = payload.params,
                queueIndex = 0,
                queueTotal = totalCount,
                onTakeControl = { onTakeBrowserControl(frontRequest, payload.params) },
                onCancel = { onCancelBrowserHandoff(frontRequest.id) },
                modifier = modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }

        is ServerRequestPayload.Unsupported -> {
            UnsupportedServerRequestCard(
                requestId = frontRequest.id,
                method = frontRequest.method,
                queueIndex = 0,
                queueTotal = totalCount,
                onDecline = { onDeclineUnsupported(frontRequest.id) },
                modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        else -> Unit
    }
}

@Composable
private fun UnsupportedServerRequestCard(
    requestId: String,
    method: String,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
    queueIndex: Int = 0,
    queueTotal: Int = 1,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.SERVER_REQ_UNSUPPORTED_CARD),
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.chat_request_unsupported_title),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (queueTotal > 1) {
                    QueueCounterBadge(index = queueIndex, total = queueTotal)
                }
            }
            Text(
                text = stringResource(R.string.chat_request_unsupported_body, method),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.SERVER_REQ_UNSUPPORTED_DECLINE_BUTTON),
                ) {
                    Text(stringResource(R.string.chat_request_decline))
                }
            }
        }
    }
}

/**
 * Interactive M3E card for `browser.handoff` requests (`Teammate Mode Phase 2`): gives a single
 * **Take Control** tap to open the `FLAG_SECURE` live browser sheet, or **Cancel** to decline.
 */
@Composable
fun BrowserHandoffCard(
    requestId: String,
    params: BrowserHandoffRequestParams,
    onTakeControl: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    queueIndex: Int = 0,
    queueTotal: Int = 1,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    var remainingSeconds by remember(requestId, params.expiresAtEpochSeconds) {
        mutableLongStateOf(
            params.expiresAtEpochSeconds?.let { (it - (System.currentTimeMillis() / 1_000L)).coerceAtLeast(0L) } ?: -1L,
        )
    }

    LaunchedEffect(requestId, params.expiresAtEpochSeconds) {
        val expiresAt = params.expiresAtEpochSeconds ?: return@LaunchedEffect
        while (true) {
            val left = (expiresAt - (System.currentTimeMillis() / 1_000L)).coerceAtLeast(0L)
            remainingSeconds = left
            if (left <= 0L) break
            delay(1_000L)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.SERVER_REQ_BROWSER_HANDOFF_CARD),
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.chat_request_browser_handoff),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (queueTotal > 1) {
                    QueueCounterBadge(index = queueIndex, total = queueTotal)
                }
                if (remainingSeconds >= 0L) {
                    val mins = remainingSeconds / 60L
                    val secs = remainingSeconds % 60L
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = String.format(java.util.Locale.US, "%d:%02d", mins, secs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Surface(
                    shape = HyloShapeTokens.ExtraSmall,
                    color = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                ) {
                    val fallbackCategory = stringResource(R.string.chat_request_browser_category_fallback)
                    Text(
                        text = params.category.ifBlank { fallbackCategory }.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            if (params.reason.isNotBlank()) {
                Text(
                    text = params.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            if (params.displayOrigin.isNotBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = colorScheme.surfaceContainerLowest,
                    contentColor = colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = params.displayOrigin,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onCancel()
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.BROWSER_HANDOFF_CANCEL_BUTTON),
                ) {
                    Text(stringResource(R.string.chat_request_cancel), style = MaterialTheme.typography.labelLargeEmphasized)
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.TAP)
                        onTakeControl()
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.BROWSER_HANDOFF_TAKE_CONTROL_BUTTON),
                ) {
                    Text(stringResource(R.string.chat_request_take_control), style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

/**
 * Source of the arming timestamp for the `Always` guard. A composition local so tests can move the
 * clock without waiting; production reads the monotonic clock.
 */
val LocalApprovalArmClock: ProvidableCompositionLocal<() -> Long> =
    compositionLocalOf { { SystemClock.elapsedRealtime() } }

/**
 * Interactive M3E Approval Card (`command` / `access` / `network`) with a mandatory 2-step
 * `"Tap again to save rule"` arming guard on `Always` (`W2-D8`, `DIRECTION-wave2-chat.md` §5.A).
 */
@Composable
fun ApprovalCard(
    requestId: String,
    params: ApprovalRequestParams,
    onRespond: (ApprovalResult) -> Unit,
    modifier: Modifier = Modifier,
    queueIndex: Int = 0,
    queueTotal: Int = 1,
    alwaysArmTimeoutMs: Long = DEFAULT_ALWAYS_ARM_TIMEOUT_MS,
    profileName: String = "default",
) {
    val colorScheme = MaterialTheme.colorScheme
    val isHighRisk = remember(params) { params.isHighRiskApproval() }
    val kind = params.kind ?: ApprovalKind.COMMAND
    val supportsDenyReason = kind == ApprovalKind.ACCESS || kind == ApprovalKind.NETWORK

    var alwaysArmed by remember(requestId) { mutableStateOf(false) }
    var showFullPayload by remember(requestId) { mutableStateOf(false) }
    var denyReason by rememberSaveable(requestId) { mutableStateOf("") }
    // Read at click time: a tap confirming `Always` within ALWAYS_CONFIRM_MIN_INTERVAL_MS of arming is
    // a double-tap, not a deliberate second step.
    var armedAtMs by remember(requestId) { mutableLongStateOf(0L) }
    val armClock = LocalApprovalArmClock.current
    val haptics = rememberHyloHaptics()

    LaunchedEffect(alwaysArmed, requestId) {
        if (alwaysArmed) {
            delay(alwaysArmTimeoutMs)
            alwaysArmed = false
        }
    }

    val availableChoices = remember(params) {
        val base = params.choices.ifEmpty {
            listOf(
                ApprovalChoice.ONCE,
                ApprovalChoice.SESSION,
                ApprovalChoice.ALWAYS,
                ApprovalChoice.DENY,
            )
        }
        base.filter { choice ->
            when (choice) {
                ApprovalChoice.ALWAYS -> params.allowPermanent != false
                ApprovalChoice.SESSION -> params.allowSession != false
                else -> true
            }
        }.ifEmpty { listOf(ApprovalChoice.ONCE, ApprovalChoice.DENY) }
    }

    val payloadSummary = remember(params, kind) {
        when (kind) {
            ApprovalKind.ACCESS -> {
                val mode = if (params.access == ApprovalAccessLevel.READ_WRITE) "read + write" else "read"
                "${params.path.orEmpty()} ($mode)"
            }
            ApprovalKind.NETWORK -> params.host.orEmpty()
            ApprovalKind.SCHEDULE -> params.label?.takeIf { it.isNotBlank() }
                ?: params.command.ifBlank { params.description.ifBlank { "Schedule routine" } }
            ApprovalKind.SCHEDULE_EDIT -> params.label?.takeIf { it.isNotBlank() }
                ?: params.command.ifBlank { params.description.ifBlank { "Edit schedule" } }
            ApprovalKind.COMMAND -> params.command.ifBlank { params.description }
        }
    }

    val borderColor = if (isHighRisk) {
        colorScheme.error.copy(alpha = 0.65f)
    } else {
        colorScheme.outlineVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.SERVER_REQ_APPROVAL_CARD),
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = when (kind) {
                        ApprovalKind.COMMAND -> Icons.Rounded.Terminal
                        ApprovalKind.NETWORK -> Icons.Rounded.Language
                        ApprovalKind.ACCESS -> Icons.Rounded.Shield
                        ApprovalKind.SCHEDULE, ApprovalKind.SCHEDULE_EDIT -> Icons.Rounded.Schedule
                    },
                    contentDescription = null,
                    tint = if (isHighRisk) colorScheme.error else colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = when (kind) {
                        ApprovalKind.SCHEDULE -> stringResource(R.string.chat_request_schedule_approval)
                        ApprovalKind.SCHEDULE_EDIT -> stringResource(R.string.chat_request_schedule_edit_approval)
                        ApprovalKind.COMMAND, ApprovalKind.ACCESS, ApprovalKind.NETWORK -> stringResource(R.string.chat_request_approval_needed)
                    },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )

                if (queueTotal > 1) {
                    QueueCounterBadge(index = queueIndex, total = queueTotal)
                }

                val badgeContainer = if (isHighRisk) {
                    colorScheme.errorContainer
                } else {
                    colorScheme.secondaryContainer
                }
                val badgeContent = if (isHighRisk) {
                    colorScheme.onErrorContainer
                } else {
                    colorScheme.onSecondaryContainer
                }
                val badgeLabel = if (isHighRisk) {
                    "HIGH RISK"
                } else {
                    kind.name
                }
                Surface(
                    shape = HyloShapeTokens.ExtraSmall,
                    color = badgeContainer,
                    contentColor = badgeContent,
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            val subtitle = params.description.ifBlank {
                params.toolName?.let { "Tool: $it" }.orEmpty()
            }
            if (subtitle.isNotBlank() && subtitle != payloadSummary) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            if (payloadSummary.isNotBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(10.dp)
                            .then(
                                if (showFullPayload) {
                                    Modifier
                                        .heightIn(max = 220.dp)
                                        .verticalScroll(rememberScrollState())
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        Text(
                            text = payloadSummary,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurface,
                            maxLines = if (showFullPayload) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (payloadSummary.lines().size > 4 || payloadSummary.length > 180) {
                            TextButton(
                                onClick = { showFullPayload = !showFullPayload },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showFullPayload) {
                                            R.string.chat_request_show_less
                                        } else {
                                            R.string.chat_request_show_full
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                )
                            }
                        }
                    }
                }
            }

            if (supportsDenyReason) {
                OutlinedTextField(
                    value = denyReason,
                    onValueChange = { denyReason = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.chat_request_deny_reason_placeholder)) },
                    shape = HyloShapeTokens.Small,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.APPROVAL_DENY_REASON_INPUT),
                )
            }

            AnimatedVisibility(
                visible = alwaysArmed,
                enter = HyloMotion.disclosureEnter(),
                exit = HyloMotion.disclosureExit(),
            ) {
                val scopeSummary = remember(params, profileName) {
                    params.standingRuleScopeSummary(profileName)
                }
                val cleanProfile = profileName.trim().ifBlank { "default" }
                val previewBg = if (isHighRisk) {
                    colorScheme.errorContainer.copy(alpha = 0.55f)
                } else {
                    colorScheme.secondaryContainer.copy(alpha = 0.65f)
                }
                val previewFg = if (isHighRisk) {
                    colorScheme.onErrorContainer
                } else {
                    colorScheme.onSecondaryContainer
                }
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = previewBg,
                    contentColor = previewFg,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isHighRisk) {
                            colorScheme.error.copy(alpha = 0.45f)
                        } else {
                            colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ChatTestTags.APPROVAL_ALWAYS_SCOPE_PREVIEW),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (isHighRisk) colorScheme.error else colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(
                                    if (isHighRisk) {
                                        R.string.chat_request_high_risk_rule_preview
                                    } else {
                                        R.string.chat_request_standing_rule_preview
                                    },
                                ),
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = previewFg,
                            )
                            Text(
                                text = stringResource(R.string.chat_request_always_allow_scope, scopeSummary),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = previewFg,
                            )
                            Text(
                                text = stringResource(R.string.chat_request_rule_saved_note, cleanProfile),
                                style = MaterialTheme.typography.labelSmall,
                                color = previewFg.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isCompactButtons = maxWidth < 380.dp || alwaysArmed
                if (isCompactButtons) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (rowChoices in availableChoices.chunked(2)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (choice in rowChoices) {
                                    ApprovalActionButton(
                                        choice = choice,
                                        alwaysArmed = alwaysArmed,
                                        onTrigger = { selectedChoice ->
                                            handleApprovalTap(
                                                choice = selectedChoice,
                                                alwaysArmed = alwaysArmed,
                                                alwaysConfirmReady = alwaysArmed && (armClock() - armedAtMs) >= ALWAYS_CONFIRM_MIN_INTERVAL_MS,
                                                onArmAlways = {
                                                    haptics(HyloHapticEvent.TICK)
                                                    armedAtMs = armClock()
                                                    alwaysArmed = true
                                                },
                                                denyReason = denyReason.takeIf { supportsDenyReason },
                                                onRespond = { result ->
                                                    haptics(
                                                        if (result.choice == ApprovalChoice.DENY) {
                                                            HyloHapticEvent.REJECT
                                                        } else {
                                                            HyloHapticEvent.CONFIRM
                                                        },
                                                    )
                                                    onRespond(result)
                                                },
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (choice in availableChoices) {
                            ApprovalActionButton(
                                choice = choice,
                                alwaysArmed = alwaysArmed,
                                onTrigger = { selectedChoice ->
                                    handleApprovalTap(
                                        choice = selectedChoice,
                                        alwaysArmed = alwaysArmed,
                                        alwaysConfirmReady = alwaysArmed && (armClock() - armedAtMs) >= ALWAYS_CONFIRM_MIN_INTERVAL_MS,
                                        onArmAlways = {
                                            haptics(HyloHapticEvent.TICK)
                                            armedAtMs = armClock()
                                            alwaysArmed = true
                                        },
                                        denyReason = denyReason.takeIf { supportsDenyReason },
                                        onRespond = { result ->
                                            haptics(
                                                if (result.choice == ApprovalChoice.DENY) {
                                                    HyloHapticEvent.REJECT
                                                } else {
                                                    HyloHapticEvent.CONFIRM
                                                },
                                            )
                                            onRespond(result)
                                        },
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun handleApprovalTap(
    choice: ApprovalChoice,
    alwaysArmed: Boolean,
    alwaysConfirmReady: Boolean,
    onArmAlways: () -> Unit,
    denyReason: String?,
    onRespond: (ApprovalResult) -> Unit,
) {
    when (choice) {
        ApprovalChoice.ALWAYS -> {
            if (!alwaysArmed) {
                onArmAlways()
            } else if (alwaysConfirmReady) {
                // Still inside the double-tap window after arming: not a deliberate confirmation.
                onRespond(ApprovalResult(choice = ApprovalChoice.ALWAYS))
            }
        }

        ApprovalChoice.DENY -> {
            onRespond(
                ApprovalResult(
                    choice = ApprovalChoice.DENY,
                    reason = denyReason?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
        }

        ApprovalChoice.ONCE, ApprovalChoice.SESSION -> {
            onRespond(ApprovalResult(choice = choice))
        }
    }
}

@Composable
private fun ApprovalActionButton(
    choice: ApprovalChoice,
    alwaysArmed: Boolean,
    onTrigger: (ApprovalChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    when (choice) {
        ApprovalChoice.ONCE -> {
            FilledTonalButton(
                onClick = { onTrigger(ApprovalChoice.ONCE) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                ),
                shape = HyloShapeTokens.Full,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.APPROVAL_BTN_ONCE),
            ) {
                Text(stringResource(R.string.chat_request_once), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }

        ApprovalChoice.SESSION -> {
            OutlinedButton(
                onClick = { onTrigger(ApprovalChoice.SESSION) },
                shape = HyloShapeTokens.Full,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.APPROVAL_BTN_SESSION),
            ) {
                Text(stringResource(R.string.chat_request_session), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }

        ApprovalChoice.ALWAYS -> {
            if (alwaysArmed) {
                Button(
                    onClick = { onTrigger(ApprovalChoice.ALWAYS) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                    ),
                    shape = HyloShapeTokens.Full,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.APPROVAL_BTN_ALWAYS),
                ) {
                    Text(
                        text = stringResource(R.string.chat_request_tap_again_save_rule),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                    )
                }
            } else {
                OutlinedButton(
                    onClick = { onTrigger(ApprovalChoice.ALWAYS) },
                    shape = HyloShapeTokens.Full,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.APPROVAL_BTN_ALWAYS),
                ) {
                    Text(stringResource(R.string.chat_request_always), style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }

        ApprovalChoice.DENY -> {
            TextButton(
                onClick = { onTrigger(ApprovalChoice.DENY) },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = colorScheme.error,
                ),
                shape = HyloShapeTokens.Full,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.APPROVAL_BTN_DENY),
            ) {
                Text(stringResource(R.string.chat_request_deny), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}

/**
 * Interactive 1-5 question `ClarifyCard` (`W2-D8`, `DIRECTION-wave2-chat.md` §5.B).
 */
@Composable
fun ClarifyCard(
    requestId: String,
    params: ClarifyRequestParams,
    onRespond: (ClarifyResult) -> Unit,
    modifier: Modifier = Modifier,
    queueIndex: Int = 0,
    queueTotal: Int = 1,
) {
    val questions = remember(params.questions) {
        params.questions.take(5).ifEmpty {
            listOf(ClarifyQuestion(qid = "q1", question = "Additional detail needed"))
        }
    }
    var stepIndex by rememberSaveable(requestId) { mutableIntStateOf(0) }
    var selectedByQid by rememberSaveable(requestId) { mutableStateOf(emptyMap<String, List<String>>()) }
    var customTextByQid by rememberSaveable(requestId) { mutableStateOf(emptyMap<String, String>()) }

    val safeStep = stepIndex.coerceIn(0, questions.lastIndex)
    val activeQuestion = questions[safeStep]
    val activeSelected = selectedByQid[activeQuestion.qid].orEmpty().toSet()
    val activeCustomText = customTextByQid[activeQuestion.qid].orEmpty()
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.SERVER_REQ_CLARIFY_CARD),
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_request_agent_question),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (queueTotal > 1) {
                    QueueCounterBadge(index = queueIndex, total = queueTotal)
                }
                Text(
                    text = stringResource(R.string.chat_request_step_counter, safeStep + 1, questions.size),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        onRespond(ClarifyResult(outcome = "cancelled"))
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CLARIFY_CANCEL_BUTTON),
                ) {
                    Text(stringResource(R.string.chat_request_cancel), style = MaterialTheme.typography.labelMedium)
                }
            }

            Text(
                text = activeQuestion.question,
                style = MaterialTheme.typography.bodyLargeEmphasized,
                color = colorScheme.onSurface,
            )

            val choices = activeQuestion.choices.orEmpty()
            if (choices.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    choices.forEachIndexed { idx, choice ->
                        val isChecked = choice in activeSelected
                        ClarifyToggleChip(
                            label = choice,
                            checked = isChecked,
                            multiSelect = activeQuestion.multiSelect,
                            testTag = "${ChatTestTags.CLARIFY_CHIP_PREFIX}${activeQuestion.qid}_$idx",
                            onToggle = {
                                val updated = if (activeQuestion.multiSelect) {
                                    if (isChecked) activeSelected - choice else activeSelected + choice
                                } else {
                                    if (isChecked) emptySet() else setOf(choice)
                                }
                                selectedByQid = selectedByQid + (activeQuestion.qid to updated.toList())
                            },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = activeCustomText,
                onValueChange = { next ->
                    customTextByQid = customTextByQid + (activeQuestion.qid to next)
                },
                singleLine = true,
                placeholder = {
                    Text(
                        stringResource(
                            if (choices.isEmpty()) {
                                R.string.chat_request_type_answer_placeholder
                            } else {
                                R.string.chat_request_other_placeholder
                            },
                        ),
                    )
                },
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CLARIFY_OTHER_INPUT),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (safeStep > 0) {
                    TextButton(
                        onClick = { stepIndex = (safeStep - 1).coerceAtLeast(0) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CLARIFY_BACK_BUTTON),
                    ) {
                        Text(stringResource(R.string.chat_request_back), style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                val isLastStep = safeStep == questions.lastIndex
                Button(
                    onClick = {
                        if (!isLastStep) {
                            stepIndex = safeStep + 1
                        } else {
                            val compiledAnswers = LinkedHashMap<String, String?>()
                            for (q in questions) {
                                val picked = selectedByQid[q.qid].orEmpty().toList()
                                val custom = customTextByQid[q.qid]?.trim().orEmpty()
                                val merged = buildList {
                                    addAll(picked)
                                    if (custom.isNotEmpty()) add(custom)
                                }.joinToString(", ").takeIf { it.isNotEmpty() }
                                compiledAnswers[q.qid] = merged
                            }
                            onRespond(
                                ClarifyResult(
                                    answers = compiledAnswers,
                                    outcome = "submitted",
                                ),
                            )
                        }
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CLARIFY_NEXT_SUBMIT_BUTTON),
                ) {
                    Text(
                        text = stringResource(
                            if (isLastStep) R.string.chat_request_submit_answers else R.string.chat_request_next,
                        ),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClarifyToggleChip(
    label: String,
    checked: Boolean,
    multiSelect: Boolean,
    testTag: String,
    onToggle: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val cornerRadius by animateDpAsState(
        targetValue = if (checked) 24.dp else 16.dp,
        animationSpec = HyloMotion.spatialFast(),
        label = "clarify_chip_corner_morph",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val containerColor = if (checked) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainer
    }
    val contentColor = if (checked) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurface
    }

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) colorScheme.primary else colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clip(shape)
            .toggleable(
                value = checked,
                role = if (multiSelect) Role.Checkbox else Role.RadioButton,
                onValueChange = { onToggle() },
            )
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = if (checked) {
                    MaterialTheme.typography.labelLargeEmphasized
                } else {
                    MaterialTheme.typography.labelLarge
                },
                softWrap = true,
            )
        }
    }
}

/**
 * Screenshot-protected (`FLAG_SECURE`) modal sheet for `sudo`, `secret`, `vault.code`,
 * `vault.unlock_prompt`, and `vault.save_login` (`W2-D8`, `W2-D10`,
 * `docs/creative/DIRECTION-wave2-chat.md` §5.C).
 *
 * Applies `WindowManager.LayoutParams.FLAG_SECURE` to the Activity window on mount and clears it
 * reliably in `onDispose`, while wiping ephemeral credential fields immediately on submit/cancel.
 */
@Composable
fun SecretVaultSheet(
    request: PendingServerRequest,
    onSubmitValue: (requestId: String, result: ValueResult) -> Unit,
    onCancelRequest: (requestId: String) -> Unit,
) {
    val activityWindow = LocalContext.current.findActivity()?.window
    EnforceWindowFlagSecure(activityWindow)

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val presentation = remember(request.id, request.payload) {
        resolveSecretVaultCopy(request.payload)
    }

    var identifierInput by remember(request.id) { mutableStateOf("") }
    val secretFieldState = remember(request.id) { TextFieldState(initialText = "") }
    var secretVisible by remember(request.id) { mutableStateOf(false) }

    fun clearEphemeralSecrets() {
        identifierInput = ""
        secretFieldState.clearText()
        secretVisible = false
    }

    fun submitCurrent() {
        val secretValue = secretFieldState.text.toString()
        if (presentation.isDualLogin) {
            if (identifierInput.trim().isEmpty() || secretValue.isEmpty()) return
            val result = VaultSaveLoginAnswer(
                identifier = identifierInput.trim(),
                password = secretValue,
            ).toValueResult()
            clearEphemeralSecrets()
            onSubmitValue(request.id, result)
        } else {
            val cleaned = if (presentation.isOtpCode) secretValue.trim() else secretValue
            if (cleaned.isEmpty()) return
            val result = ValueResult(value = cleaned)
            clearEphemeralSecrets()
            onSubmitValue(request.id, result)
        }
    }

    fun cancelCurrent() {
        clearEphemeralSecrets()
        onCancelRequest(request.id)
    }

    HyloBottomSheet(
        onDismissRequest = ::cancelCurrent,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        secure = true,
        modifier = Modifier.testTag(ChatTestTags.SECRET_VAULT_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AgentPolygonAvatar(
                    shapeId = AgentShapeId.PENTAGON,
                    contentDescription = stringResource(R.string.chat_request_protected_credential_cd),
                    visualSize = 40.dp,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = presentation.title,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = stringResource(R.string.chat_request_flag_secure_badge),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Text(
                text = presentation.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!presentation.contextMonoLine.isNullOrBlank()) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = presentation.contextMonoLine,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (presentation.isDualLogin) {
                OutlinedTextField(
                    value = identifierInput,
                    onValueChange = { identifierInput = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.chat_request_username_or_email)) },
                    shape = HyloShapeTokens.Small,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.SECRET_VAULT_PRIMARY_INPUT),
                )
            }

            val secretTag = if (presentation.isDualLogin) {
                ChatTestTags.SECRET_VAULT_SECONDARY_INPUT
            } else {
                ChatTestTags.SECRET_VAULT_PRIMARY_INPUT
            }

            if (presentation.isOtpCode) {
                OutlinedSecureTextField(
                    state = secretFieldState,
                    label = { Text(presentation.secretFieldLabel) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    textObfuscationMode = TextObfuscationMode.Visible,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = KeyboardActionHandler { submitCurrent() },
                    shape = HyloShapeTokens.Small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(secretTag),
                )
            } else {
                OutlinedSecureTextField(
                    state = secretFieldState,
                    label = { Text(presentation.secretFieldLabel) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    textObfuscationMode = if (secretVisible) {
                        TextObfuscationMode.Visible
                    } else {
                        TextObfuscationMode.Hidden
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { secretVisible = !secretVisible },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = if (secretVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(
                                    if (secretVisible) {
                                        R.string.chat_request_hide_secret_cd
                                    } else {
                                        R.string.chat_request_show_secret_cd
                                    },
                                ),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = KeyboardActionHandler { submitCurrent() },
                    shape = HyloShapeTokens.Small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(secretTag),
                )
            }

            val canSubmit = if (presentation.isDualLogin) {
                identifierInput.trim().isNotEmpty() && secretFieldState.text.isNotEmpty()
            } else {
                secretFieldState.text.isNotEmpty()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = ::cancelCurrent,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.SECRET_VAULT_CANCEL_BUTTON),
                ) {
                    Text(stringResource(R.string.chat_request_cancel), style = MaterialTheme.typography.labelLargeEmphasized)
                }

                Button(
                    onClick = ::submitCurrent,
                    enabled = canSubmit,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1.4f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.SECRET_VAULT_SUBMIT_BUTTON),
                ) {
                    Text(
                        text = presentation.primaryCta,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private data class SecretVaultCopy(
    val title: String,
    val body: String,
    val secretFieldLabel: String,
    val primaryCta: String,
    val contextMonoLine: String? = null,
    val isOtpCode: Boolean = false,
    val isDualLogin: Boolean = false,
)

private fun resolveSecretVaultCopy(payload: ServerRequestPayload): SecretVaultCopy = when (payload) {
    is ServerRequestPayload.Sudo -> SecretVaultCopy(
        title = "Sudo password",
        body = "Sent once to the active gateway session. Never cached or written to disk.",
        secretFieldLabel = "Sudo password",
        primaryCta = "Authenticate",
        contextMonoLine = payload.params.command.takeIf { it.isNotBlank() },
    )

    is ServerRequestPayload.Secret -> SecretVaultCopy(
        title = "Secret required",
        body = "Requested by the active tool run. Masked and redacted from all logs.",
        secretFieldLabel = payload.params.envVar.ifBlank { "Secret value" },
        primaryCta = "Submit secret",
        contextMonoLine = listOfNotNull(
            payload.params.envVar.takeIf { it.isNotBlank() },
            payload.params.prompt.takeIf { it.isNotBlank() },
        ).joinToString(" · ").takeIf { it.isNotBlank() },
    )

    is ServerRequestPayload.VaultCode -> {
        val targetLabel = payload.params.site?.takeIf { it.isNotBlank() }
            ?: payload.params.hint?.takeIf { it.isNotBlank() }
            ?: "this site"
        SecretVaultCopy(
            title = "Verification code",
            body = "Enter the one-time 2FA code for $targetLabel.",
            secretFieldLabel = "2FA code",
            primaryCta = "Verify code",
            contextMonoLine = payload.params.hint?.takeIf { it.isNotBlank() },
            isOtpCode = true,
        )
    }

    is ServerRequestPayload.VaultUnlock -> {
        val backendName = payload.params.displayName.ifBlank {
            payload.params.backend.ifBlank { "host vault" }
        }
        SecretVaultCopy(
            title = "Unlock vault",
            body = "Enter your $backendName passphrase to unlock host credentials.",
            secretFieldLabel = "Vault passphrase",
            primaryCta = "Unlock",
        )
    }

    is ServerRequestPayload.VaultSaveLogin -> {
        val host = payload.params.site.ifBlank {
            payload.params.origin.ifBlank { "this host" }
        }
        SecretVaultCopy(
            title = "Save host login",
            body = "Saves credentials in the host vault for $host. Hylo keeps no local copy.",
            secretFieldLabel = "Password",
            primaryCta = "Save & continue",
            contextMonoLine = payload.params.origin.takeIf { it.isNotBlank() },
            isDualLogin = true,
        )
    }

    else -> SecretVaultCopy(
        title = "Secret required",
        body = "Sent once to the active gateway session.",
        secretFieldLabel = "Secret",
        primaryCta = "Submit",
    )
}

@Composable
private fun QueueCounterBadge(
    index: Int,
    total: Int,
) {
    Surface(
        shape = HyloShapeTokens.ExtraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = stringResource(R.string.chat_request_queue_counter, index + 1, total),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Interactive M3E approval card for `manage_connections` operations (`connection.request` /
 * `connection.update` / `connection.respond`).
 *
 * - Displays every target's `kind`, `action`, `state`, description/error details, OAuth `connect_url`,
 *   and full MCP `launch` details (`stdio` command line or `remote` URL, env names, `cwd`).
 * - Renders `required_env` fields ephemerally in memory (never saved to drafts/history), applying
 *   `WindowManager.LayoutParams.FLAG_SECURE` whenever any secret field is present and wiping all
 *   secret buffers on submit or dispose.
 */
@Composable
fun ConnectionOperationCard(
    operation: PendingConnectionOperation,
    onRespond: (ConnectionAnswer) -> Unit,
    onWakeAndRefresh: () -> Unit = {},
    modifier: Modifier = Modifier,
    queueIndex: Int = 0,
    queueTotal: Int = 1,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    val urlOpener = LocalHyloUrlOpener.current

    if (operation.hasSecretFields) {
        val activityWindow = LocalContext.current.findActivity()?.window
        EnforceWindowFlagSecure(activityWindow)
    }

    var remainingSeconds by remember(operation.opId, operation.deadlineAtEpochSeconds) {
        mutableLongStateOf(
            if (operation.deadlineAtEpochSeconds > 0.0) {
                (operation.deadlineAtEpochSeconds.toLong() - (System.currentTimeMillis() / 1_000L))
                    .coerceAtLeast(0L)
            } else {
                -1L
            },
        )
    }

    LaunchedEffect(operation.opId, operation.deadlineAtEpochSeconds) {
        if (operation.deadlineAtEpochSeconds <= 0.0) return@LaunchedEffect
        val deadlineEpochSec = operation.deadlineAtEpochSeconds.toLong()
        while (true) {
            val left = (deadlineEpochSec - (System.currentTimeMillis() / 1_000L)).coerceAtLeast(0L)
            remainingSeconds = left
            if (left <= 0L) break
            delay(1_000L)
        }
    }

    // Ephemeral in-memory maps keyed by "<targetName>\u0000<envName>". Never persisted to savedState/drafts.
    val plainEnvValues = remember(operation.opId) { mutableStateMapOf<String, String>() }
    val secretFieldStates = remember(operation.opId) { mutableStateMapOf<String, TextFieldState>() }
    val secretVisibleFlags = remember(operation.opId) { mutableStateMapOf<String, Boolean>() }

    fun clearTargetSecrets(targetName: String) {
        val prefix = "$targetName\u0000"
        secretFieldStates.entries
            .filter { it.key.startsWith(prefix) }
            .forEach { it.value.clearText() }
        secretVisibleFlags.keys
            .filter { it.startsWith(prefix) }
            .forEach { secretVisibleFlags[it] = false }
    }

    fun clearAllSecrets() {
        secretFieldStates.values.forEach { it.clearText() }
        secretFieldStates.clear()
        secretVisibleFlags.clear()
        plainEnvValues.clear()
    }

    DisposableEffect(operation.opId) {
        onDispose { clearAllSecrets() }
    }

    val primaryKind = operation.targets.firstOrNull()?.kind
    val headerIcon = when (primaryKind) {
        ConnectionTargetKinds.MCP -> Icons.Rounded.Terminal
        ConnectionTargetKinds.CONNECTOR -> Icons.Rounded.Link
        else -> Icons.Rounded.Extension
    }
    val headerTitle = if (operation.targets.isEmpty() && operation.display != null) {
        "Connections"
    } else {
        "Connection approval"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.SERVER_REQ_CONNECTION_CARD),
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (queueTotal > 1) {
                    QueueCounterBadge(index = queueIndex, total = queueTotal)
                }
                if (remainingSeconds >= 0L) {
                    val mins = remainingSeconds / 60L
                    val secs = remainingSeconds % 60L
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = if (remainingSeconds <= 30L) {
                            colorScheme.errorContainer
                        } else {
                            colorScheme.secondaryContainer
                        },
                        contentColor = if (remainingSeconds <= 30L) {
                            colorScheme.onErrorContainer
                        } else {
                            colorScheme.onSecondaryContainer
                        },
                    ) {
                        Text(
                            text = String.format(java.util.Locale.US, "%d:%02d", mins, secs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (operation.hasSecretFields) {
                Surface(
                    shape = HyloShapeTokens.ExtraSmall,
                    color = colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = stringResource(R.string.chat_request_flag_secure_secrets_badge),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            if (operation.targets.isEmpty()) {
                val suggested = operation.display?.suggested.orEmpty()
                Text(
                    text = if (suggested.isNotEmpty()) {
                        stringResource(R.string.chat_request_suggested_connections, suggested.joinToString(", "))
                    } else {
                        stringResource(R.string.chat_request_review_connections_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    operation.targets.forEach { target ->
                        ConnectionTargetItemCard(
                            opId = operation.opId,
                            target = target,
                            plainEnvValues = plainEnvValues,
                            secretFieldStates = secretFieldStates,
                            secretVisibleFlags = secretVisibleFlags,
                            onApprove = { envMap ->
                                haptics(HyloHapticEvent.CONFIRM)
                                clearTargetSecrets(target.name)
                                onRespond(
                                    ConnectionAnswer(
                                        targets = listOf(
                                            ConnectionAnswerTarget(
                                                name = target.name,
                                                status = ConnectionAnswerStatus.APPROVED,
                                                env = envMap.takeIf { it.isNotEmpty() },
                                            ),
                                        ),
                                    ),
                                )
                            },
                            onSkip = {
                                haptics(HyloHapticEvent.REJECT)
                                clearTargetSecrets(target.name)
                                onRespond(
                                    ConnectionAnswer(
                                        targets = listOf(
                                            ConnectionAnswerTarget(
                                                name = target.name,
                                                status = ConnectionAnswerStatus.SKIPPED,
                                            ),
                                        ),
                                    ),
                                )
                            },
                            onOpenConnectUrl = { rawUrl ->
                                haptics(HyloHapticEvent.TAP)
                                GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)?.let { safeUrl ->
                                    urlOpener?.invoke(safeUrl)
                                }
                            },
                        )
                    }
                }
            }

            val showRefresh = operation.targets.any {
                !it.connectUrl.isNullOrBlank() || it.state == ConnectionTargetStates.INITIATED
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showRefresh) {
                    TextButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onWakeAndRefresh()
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CONNECTION_REFRESH_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.chat_request_refresh), style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                if (showRefresh) {
                    Spacer(modifier = Modifier.weight(1f))
                }

                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        clearAllSecrets()
                        onRespond(
                            ConnectionAnswer(
                                targets = emptyList(),
                                settledBy = ConnectionSettleReasons.CONTINUE,
                            ),
                        )
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CONNECTION_CONTINUE_BUTTON),
                ) {
                    Text(
                        text = stringResource(
                            if (operation.targets.all { it.isResolvedState }) {
                                R.string.chat_request_continue
                            } else {
                                R.string.chat_request_dismiss
                            },
                        ),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionTargetItemCard(
    opId: String,
    target: ConnectionOperationTarget,
    plainEnvValues: MutableMap<String, String>,
    secretFieldStates: MutableMap<String, TextFieldState>,
    secretVisibleFlags: MutableMap<String, Boolean>,
    onApprove: (env: Map<String, String>) -> Unit,
    onSkip: () -> Unit,
    onOpenConnectUrl: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var showFullLaunch by remember(opId, target.name) { mutableStateOf(false) }

    val (stateBg, stateFg) = when (target.state) {
        ConnectionTargetStates.CONNECTED -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        ConnectionTargetStates.INITIATED -> colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
        ConnectionTargetStates.FAILED,
        ConnectionTargetStates.EXPIRED,
        -> colorScheme.errorContainer to colorScheme.onErrorContainer
        ConnectionTargetStates.SKIPPED -> colorScheme.surfaceContainerHighest to colorScheme.onSurfaceVariant
        else -> colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
    }

    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainer,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ChatTestTags.CONNECTION_TARGET_ROW_PREFIX}${target.name}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = target.displayName,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ConnectionChipBadge(
                    label = target.kind.uppercase(),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurfaceVariant,
                )
                ConnectionChipBadge(
                    label = target.action.uppercase(),
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                )
                ConnectionChipBadge(
                    label = target.state.replace('_', ' ').uppercase(),
                    containerColor = stateBg,
                    contentColor = stateFg,
                )
            }

            target.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            target.instructions?.takeIf { it.isNotBlank() }?.let { instr ->
                Text(
                    text = instr,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            target.discoveryError?.takeIf { it.isNotBlank() }?.let { discErr ->
                Text(
                    text = discErr,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.error,
                )
            }

            target.detail?.takeIf { it.isNotBlank() }?.let { detailText ->
                Text(
                    text = detailText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (target.state == ConnectionTargetStates.FAILED) {
                        colorScheme.error
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                )
            }

            target.launch?.let { launch ->
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (launch.kind == ConnectionTargetLaunchKinds.REMOTE) {
                                    R.string.chat_request_remote_url
                                } else {
                                    R.string.chat_request_stdio_command
                                },
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.primary,
                        )
                        Text(
                            text = launch.target,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.onSurface,
                            maxLines = if (showFullLaunch) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (launch.target.lines().size > 4 || launch.target.length > 160) {
                            TextButton(
                                onClick = { showFullLaunch = !showFullLaunch },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showFullLaunch) {
                                            R.string.chat_request_show_less
                                        } else {
                                            R.string.chat_request_show_full
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                )
                            }
                        }
                        val cwd = launch.cwd?.takeIf { it.isNotBlank() }
                        if (cwd != null) {
                            Text(
                                text = stringResource(R.string.chat_request_cwd_line, cwd),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                        val envNames = launch.env.orEmpty().filter { it.isNotBlank() }
                        if (envNames.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.chat_request_env_line, envNames.joinToString(", ")),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            val envFields = target.requiredEnv.orEmpty()
            if (envFields.isNotEmpty() && !target.isResolvedState) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    envFields.forEach { field ->
                        val fieldKey = "${target.name}\u0000${field.name}"
                        val labelText = if (field.required) "${field.name} *" else "${field.name} (optional)"
                        if (field.secret) {
                            val state = secretFieldStates.getOrPut(fieldKey) {
                                TextFieldState(initialText = field.default)
                            }
                            val visible = secretVisibleFlags[fieldKey] == true
                            OutlinedSecureTextField(
                                state = state,
                                label = { Text(labelText) },
                                supportingText = field.prompt?.takeIf { it.isNotBlank() }?.let { promptText ->
                                    { Text(promptText) }
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                textObfuscationMode = if (visible) {
                                    TextObfuscationMode.Visible
                                } else {
                                    TextObfuscationMode.Hidden
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { secretVisibleFlags[fieldKey] = !visible },
                                        modifier = Modifier.defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = if (visible) {
                                                Icons.Rounded.VisibilityOff
                                            } else {
                                                Icons.Rounded.Visibility
                                            },
                                            contentDescription = stringResource(
                                                if (visible) {
                                                    R.string.chat_request_hide_field_cd
                                                } else {
                                                    R.string.chat_request_show_field_cd
                                                },
                                                field.name,
                                            ),
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Next,
                                ),
                                shape = HyloShapeTokens.Small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("${ChatTestTags.CONNECTION_ENV_INPUT_PREFIX}${target.name}_${field.name}"),
                            )
                        } else {
                            val currentValue = plainEnvValues.getOrPut(fieldKey) { field.default }
                            OutlinedTextField(
                                value = currentValue,
                                onValueChange = { plainEnvValues[fieldKey] = it },
                                singleLine = true,
                                label = { Text(labelText) },
                                supportingText = field.prompt?.takeIf { it.isNotBlank() }?.let { promptText ->
                                    { Text(promptText) }
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Next,
                                ),
                                shape = HyloShapeTokens.Small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("${ChatTestTags.CONNECTION_ENV_INPUT_PREFIX}${target.name}_${field.name}"),
                            )
                        }
                    }
                }
            }

            if (!target.isResolvedState) {
                val missingRequiredEnv = envFields.any { field ->
                    if (!field.required) return@any false
                    val fieldKey = "${target.name}\u0000${field.name}"
                    val current = if (field.secret) {
                        secretFieldStates[fieldKey]?.text?.toString() ?: field.default
                    } else {
                        plainEnvValues[fieldKey] ?: field.default
                    }
                    current.isBlank()
                }
                val connectUrl = target.connectUrl?.takeIf { it.isNotBlank() }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (connectUrl != null) {
                        FilledTonalButton(
                            onClick = { onOpenConnectUrl(connectUrl) },
                            shape = HyloShapeTokens.Full,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CONNECTION_TARGET_OPEN_URL_PREFIX}${target.name}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.chat_request_authorize), style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }

                    if (target.supportsDirectApprove) {
                        val approveLabel = if (
                            target.state == ConnectionTargetStates.FAILED ||
                            target.state == ConnectionTargetStates.EXPIRED
                        ) {
                            "Try again"
                        } else {
                            "Approve"
                        }
                        FilledTonalButton(
                            onClick = {
                                val collected = LinkedHashMap<String, String>()
                                envFields.forEach { field ->
                                    val fieldKey = "${target.name}\u0000${field.name}"
                                    val value = if (field.secret) {
                                        secretFieldStates[fieldKey]?.text?.toString() ?: field.default
                                    } else {
                                        plainEnvValues[fieldKey] ?: field.default
                                    }
                                    if (value.isNotEmpty()) {
                                        collected[field.name] = value
                                    }
                                }
                                onApprove(collected)
                            },
                            enabled = !missingRequiredEnv,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colorScheme.primaryContainer,
                                contentColor = colorScheme.onPrimaryContainer,
                            ),
                            shape = HyloShapeTokens.Full,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CONNECTION_TARGET_APPROVE_PREFIX}${target.name}"),
                        ) {
                            Text(approveLabel, style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }

                    if (target.canSkip) {
                        TextButton(
                            onClick = onSkip,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = colorScheme.error,
                            ),
                            shape = HyloShapeTokens.Full,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("${ChatTestTags.CONNECTION_TARGET_SKIP_PREFIX}${target.name}"),
                        ) {
                            Text(stringResource(R.string.chat_request_skip), style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionChipBadge(
    label: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = HyloShapeTokens.ExtraSmall,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private const val DEFAULT_ALWAYS_ARM_TIMEOUT_MS: Long = 4_000L
private const val ALWAYS_CONFIRM_MIN_INTERVAL_MS: Long = 400L
